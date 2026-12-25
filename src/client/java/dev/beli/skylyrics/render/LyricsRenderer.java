package dev.beli.skylyrics.render;

import java.text.Bidi;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.ToDoubleFunction;

import com.ibm.icu.lang.UCharacter;
import com.ibm.icu.text.ArabicShaping;
import com.ibm.icu.text.ArabicShapingException;
import com.mojang.blaze3d.vertex.PoseStack;
//? if neoforge {
/*import dev.beli.skylyrics.neoforge.WorldRenderContext;
*///?} else if >=26.1 {
/*import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
*///?} else {
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
//?}
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
//? if >=26.1 {
/*import net.minecraft.util.LightCoordsUtil;
*///?} else {
import net.minecraft.client.renderer.LightTexture;
//?}
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import dev.beli.skylyrics.Tr;
import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.config.Themes;
import dev.beli.skylyrics.config.SkyLyricsConfig.Animation;
import dev.beli.skylyrics.config.SkyLyricsConfig.Layout;
import dev.beli.skylyrics.config.SkyLyricsConfig.Placement;
import dev.beli.skylyrics.lyrics.LyricLine;
import dev.beli.skylyrics.lyrics.Lyrics;
import dev.beli.skylyrics.lyrics.LyricsService;
import dev.beli.skylyrics.media.MediaTracker;
import dev.beli.skylyrics.media.TitleCleaner;
import dev.beli.skylyrics.media.Track;
import dev.beli.skylyrics.util.Guard;
import dev.beli.skylyrics.util.TextCut;

/**
 * Draws the lyrics in the world. Text goes through Minecraft's own text pipeline (the same one
 * name tags use), so it works with Sodium, Iris and shader packs without special cases. When
 * {@link ScreenLayer} is active the same layout is drawn over the finished frame instead, at the
 * spot in the sky where it would have been, so shader lighting and clouds leave it alone.
 */
public final class LyricsRenderer {
	private static final float DEG = Mth.DEG_TO_RAD;
	/** How long the Lines layout's change-over to a new line takes, unless the line is over sooner (see {@link #changeProgress}). */
	static final long ANIM_NS = 450_000_000L;
	/** A sliding line comes in from, and leaves to, this share of the line width off to the side. */
	static final float SLIDE_PART = 0.35f;
	/** Lines show a little before their timestamp so the animation has finished when the singing starts. */
	public static final long LEAD_MS = 150;

	/**
	 * The song time the lyrics are shown at, for the song at {@code positionMs}: the general and the song's own timing and
	 * {@link #LEAD_MS} added. The sky, the top bar and the key that has the Narrator read the line all ask here.
	 */
	public static long songTime(long positionMs, SkyLyricsConfig cfg, Track track) {
		return positionMs + cfg.offsetFor(track) + LEAD_MS;
	}
	/** Copies of a word drawn around it for the glow, in the inner and the outer ring. */
	private static final int GLOW_INNER = 6, GLOW_OUTER = 4;
	/** Copies in the one ring that light effects draw. */
	private static final int GLOW_LIGHT = 3;

	/** A word's glow in the Arc layout: the inner ring, with as few copies as {@link #glowCopies} allows for its strength. */
	static void glowRing(Canvas canvas, float x, float y, FormattedCharSequence haloSeq, float glow, float alpha, int halo, boolean light) {
		float strength = glow * alpha;
		int copies = glowCopies(1, strength, light);
		int glowByte = Math.round(strength * 1.28f / copies * 255);
		if (!glowVisible(glowByte)) {
			return;
		}
		for (int k = 0; k < copies; k++) {
			float ang = k * Mth.TWO_PI / copies + Mth.PI / copies;
			canvas.letters(x + Mth.cos(ang) * 0.85f, y + Mth.sin(ang) * 0.85f, haloSeq, false, glowByte << 24 | halo, 3);
		}
	}

	/**
	 * Copies to draw in a glow ring (1 inner, 2 outer) at this strength. A faint glow can't show a rounder
	 * halo, so it gets fewer copies of the same total brightness and no outer ring, which saves frames on
	 * the lines not being sung. Light effects draw just a small inner ring.
	 */
	static int glowCopies(int ring, float strength, boolean light) {
		if (light) {
			return ring == 1 ? GLOW_LIGHT : 0;
		}
		if (ring == 1) {
			return strength >= 0.4f ? GLOW_INNER : 4;
		}
		return strength >= 0.3f ? GLOW_OUTER : 0;
	}
	/** In the WORLD layout, a line's last words stay this long after it's over before they fade too. */
	private static final long WORLD_LINGER_MS = 450;
	/** A line over this long (the top bar's limit) fades out of Lines and Arc, over the second time. */
	static final long STALE_AFTER_MS = 1500, STALE_FADE_MS = 400;
	/** Text with less alpha than this is drawn fully opaque by the game's font code on 1.21.1 to 1.21.5, so it never gets less. */
	static final int MIN_TEXT_ALPHA = 4;

	/** Whether a glow copy of this alpha (0 to 255) is worth drawing: fainter ones are invisible, or on 1.21.1 to 1.21.5 would come out solid. */
	static boolean glowVisible(int alphaByte) {
		return alphaByte >= MIN_TEXT_ALPHA;
	}
	/** A drop this big right after a seek the mod asked for is that seek: just above the tracker's 350 ms of jitter. */
	static final long SEEK_BACK_MS = 400;
	/** A drop seen only through polling (no seek asked for) counts past this, so a lagging player position never wipes the line. */
	static final long SEEK_BACK_UNASKED_MS = 1500;
	/** How long after asking for a seek its new position can arrive: a poll (about a second, more on a slow web API) and a margin. */
	static final long SEEK_WINDOW_NANOS = 3_000_000_000L;
	private static final float ROW_H = 10f;
	/** Title screen: rows of height the lyrics need, the size limits, and the wrap width (in text pixels). */
	private static final float MENU_ROWS = 3.6f * ROW_H, MENU_MAX_SCALE = 1.5f, MENU_MIN_SCALE = 0.55f, MENU_WRAP = 260;
	private static final float SECONDARY = 0.7f;
	static final float GAP = 5f;
	private static final String DOTS = "♪  ♪  ♪";

	/** The arc layout's letters are a bit smaller than the stacked lines': about 3 % of the screen height. */
	private static final float ARC_SIZE = 0.7f;
	/** A sung line leaves in this long, fading as it drifts up, unless the line after it is over sooner (see {@link #changeProgress}). */
	static final long ARC_LEAVE_NS = 230_000_000L;
	/** How far it drifts up meanwhile, and how far a new word rises as it fades in (text units, about 2 % and 0.75 % of the screen height). */
	private static final float ARC_LEAVE_RISE = 7.4f, ARC_APPEAR_RISE = 2.6f;
	/** A word fades in over this long once it's sung, starting this long after, so the old line is gone first. */
	private static final long ARC_WORD_FADE_MS = 300, ARC_WORD_DELAY_MS = 100, ARC_LEAVE_RAMP_MS = 80;
	/** The word being sung is a little whiter, and settles to the normal colour over this long. */
	private static final long ARC_CURRENT_MS = 250;
	private static final float CURRENT_WHITE = 0.3f;
	/** Each line sits this many degrees left or right of where you look, and this many above the crosshair. */
	private static final float ARC_SIDE = 6f, ARC_ABOVE_MIN = 5f, ARC_ABOVE_MAX = 8f;
	private static final int SALT_SIDE = 101, SALT_UP = 102;
	/**
	 * A line further than this many degrees left/right or up/down from where you look (near the screen's edge or
	 * past it; less in a narrower view, see {@link #arcLost}), for this long, moves to where you look now.
	 */
	static final float ARC_LOST_YAW = 35f, ARC_LOST_PITCH = 25f;
	private static final long ARC_LOST_NS = 1_000_000_000L;
	/** A line that moved to a new spot fades in there over this long. */
	private static final long ARC_ARRIVE_NS = 300_000_000L;
	/** Depth copies: the dark one this far down, the light one this far up (text units, about 0.1 and 0.05 em). */
	private static final float DEPTH_DOWN = 1.05f, DEPTH_UP = 0.5f;
	/** The dark copy's brightness by night and by day (against a bright sky it needs to be darker to show). */
	private static final float DEPTH_DARK_NIGHT = 0.66f, DEPTH_DARK_DAY = 0.45f;
	/** The dark copy is a bit more saturated than the face, like a shaded side. */
	private static final float DEPTH_SATURATION = 1.55f;
	/** The next word shows faintly and smaller before it's sung, brightening as its turn comes (reference pictures). */
	private static final float NEXT_ALPHA_MIN = 0.3f, NEXT_ALPHA_MAX = 0.6f, NEXT_SCALE = 0.75f;
	/**
	 * The pale words of Minimal and Retro don't read against the bright noon sky, so near full daylight they are drawn
	 * darker (the saved look is unchanged): not at all up to {@link #NOON_FROM} of daylight, which sunset, night, rain and
	 * painted skies never pass, fully from {@link #NOON_FULL}, blended between so nothing flips.
	 */
	static final float NOON_FROM = 0.85f, NOON_FULL = 0.95f;
	/** How far toward black each look's words go at noon: Minimal's white to near black, Retro's green to a deep green. */
	private static final float MINIMAL_INK = 0.87f, RETRO_INK = 0.77f;
	/** How opaque Retro's next word is at noon: faint letters can't read against that sky, so only its size sets it apart. */
	static final float NEXT_ALPHA_NOON = 0.95f;
	/** From this far into the blend the darkened words go without the drop shadow, which would smear dark letters. */
	private static final float NOON_BARE = 0.75f;
	/**
	 * The noon darkening is for words seen against the bright sky, so it needs the open sky over the camera: none at this
	 * sky light or less (under a roof, in a cave, deep in a forest), fully at 15 (nothing overhead), blended between.
	 */
	static final int OPEN_SKY_FROM = 11;
	/** The light copy is this much brighter than the face. */
	private static final float DEPTH_LIGHT = 1.035f;
	/** How far apart the layers behind the text sit in the world, in text units. */
	private static final float LAYER_STEP = 0.35f;

	private final MediaTracker tracker;
	private final LyricsService service;
	private final AlbumArt art;

	private long lastFrame;
	private final FrameBudget budget = new FrameBudget();
	private boolean wasReloading;
	/** A gap this long between lyrics frames means they weren't drawn for a while, not that the game is slow. */
	private static final long GAP_FORGIVE_NS = 1_000_000_000L;
	/** Fewer glow copies this frame, because the settings ask for it or the game is slow. */
	private boolean light;
	private float visibility;
	/** The lyrics are wanted but not fully there yet; the photo key waits for them. */
	private boolean fadingIn;
	private float daylight;
	/**
	 * How much of the open sky is behind the words (see {@link BehindWords}), 0 to 1, eased like the daylight so a doorway
	 * doesn't flicker.
	 */
	private float skyView = 1;
	/** The sky light behind the words, looked at a few times a second. */
	private final BehindWords behindWords = new BehindWords();
	/** The noon darkening of the look in use, and the settings and time it was worked out for. */
	private float lookInk;
	private @Nullable SkyLyricsConfig lookInkCfg;
	private long lookInkAt;
	/** 0 at night, 1 in the day, from the stars alone (rain and painted skies ignored); for the Time of day colour. */
	private float sunlight;
	/** How strongly a bright painted sky (synthwave, moonlight) shows behind the lyrics, 0 to 1. */
	private float backdrop;
	private boolean hasLyrics;
	private float anchorYaw = Float.NaN;
	private float anchorPitch;
	private boolean following;
	private float cr = -1, cg, cb;

	private Lyrics shown = Lyrics.NONE;
	/** With All caps on, the shown song's lines in capitals and the texts they were made from, by line; see {@link #capitals}. */
	private Lyrics capsOf = Lyrics.NONE;
	private String[] capsFrom = new String[0], caps = new String[0];
	private long frozenTime;
	private final LineClock clock = new LineClock();
	private final Map<String, List<String>> wrapCache = new HashMap<>();
	/** The rows of the romaji lines (see {@link Draw#romajiRows}) and, for the Arc layout, at its own width; dropped with the lines. */
	private final Map<String, List<String>> romajiRowCache = new HashMap<>(), arcRomajiRowCache = new HashMap<>();
	/** {@link #infoCache} for the romaji lines: they are wrapped at their own width, so a line of the same words has other rows. */
	private final Map<String, LineInfo> romajiInfoCache = new HashMap<>();
	/** Where each character of a row starts, in display order (one extra entry: the row's width). */
	private final Map<String, float[]> offsetCache = new HashMap<>();
	/** The same for rows laid out right to left; a map of its own so no key string is built per frame. */
	private final Map<String, float[]> offsetCacheRtl = new HashMap<>();
	/** What depends only on a line's text and its rows (where rows start, word counts, direction); see {@link LineInfo}. */
	private final Map<String, LineInfo> infoCache = new HashMap<>();
	/**
	 * The few colours the words are drawn in, as Styles built once and kept from frame to frame instead of per word,
	 * copy and frame. Render thread only.
	 */
	private final ColorStyles colors = new ColorStyles();
	/** Scratch for {@code Draw.line}, reused so a row doesn't allocate its per-character arrays every frame. Render thread only. */
	private float[] scratchReveal = new float[64], scratchFlare = new float[64], scratchSpread = new float[65];
	/** The instrumental song's note line, translated once per language. */
	private final LangText instrumentalText = new LangText(() -> Tr.t("♪  Instrumental  ♪"));
	private float wrapCacheWidth;
	/** How far left or right an Arc line may reach and stay on the screen (see {@link #arcRoom}); the arc lines were placed for it. */
	private float arcFitRoom = Float.POSITIVE_INFINITY;
	/** Whether the arc lines in the cache were placed with "Long lines: two arcs" on. */
	private boolean arcSplit;
	/** How tall the screen is where an Arc line sits this frame (see {@link #arcView}); a taller line scrolls. */
	private float arcViewTall = Float.POSITIVE_INFINITY;
	/** The view this frame, for when an Arc line counts as lost from it (see {@link #arcLost}): {@link #tanHalfWide} and the FOV slider. */
	private double arcTanHalf = tanHalfWide(70, 16, 9), arcFov = 70;
	private Style wrapCacheStyle = Style.EMPTY;
	/** Width of a few letters when the caches were filled; changes when fonts are reloaded. */
	private float wrapCacheProbe;
	private long wrapCacheEpoch;
	private @Nullable Pending pending;
	private final WorldWords worldWords = new WorldWords();
	/** The World words of this frame when they go on the HUD (see {@link ScreenLayer#worldWordsOnScreen}). */
	private final ScreenWords screenWords = new ScreenWords();
	/** Notices a jump back of the song time (a seek or a restart) between frames of the World words. */
	private final SeekWatch worldSeek = new SeekWatch();

	/** You left a world: let go of its level so the whole thing can be freed while you sit on the title screen. */
	public void onLeaveWorld() {
		wordsLevel = null;
		announced = null;
		SkyEffects.forgetStars();
		WorldWords.forgetPlayers();
		Visibility.forget();
		behindWords.forget();
	}

	/** You joined a world: its first song title floats up again. A dimension change within a world doesn't count. */
	public void onJoinWorld() {
		announced = null;
		resetAnchor();
		// The arc lines' spots belong to the last world's view too
		arcAnchors.clear();
		Visibility.forget();
		behindWords.forget();
	}

	/** Forget where the lyrics were anchored, so the next frame starts them where you look now (Lazy follow). */
	void resetAnchor() {
		anchorYaw = Float.NaN;
		following = false;
	}

	boolean anchorNeedsInit() {
		return FollowAnchor.needsInit(anchorYaw, anchorPitch);
	}

	/** You swung at something; a World word under the crosshair gets knocked. */
	public void swing() {
		worldWords.swing();
	}
	/** Whether the player was dead last frame, so the words start fresh once you respawn. */
	private boolean wasDead;
	/** The world the words were placed in; joining another server or world starts them over there. */
	private @Nullable Object wordsLevel;
	/** The song whose title World words last showed, to show the next one's when it changes. */
	private @Nullable Track announced;
	/** Arc layouts of the lines on show, keyed by line number and text. */
	private final Map<String, List<ArcSlot>> arcCache = new HashMap<>();
	/** Where in the sky each arc line was put, by line number. */
	private final Map<Integer, ArcAnchor> arcAnchors = new HashMap<>();
	@Nullable
	private ArcKey arcKey;

	/** A frame laid out by the world pass, waiting for the HUD pass to draw it on screen. */
	private record Pending(List<Spot> spots, float scale, float wrapWidth, float view, long time, long now) {}

	/** One block of text and where it sits around the camera; {@code arc} is null for the stacked lines. */
	private record Spot(Vector3f offset, Quaternionf orientation, @Nullable ArcShot arc) {}

	/**
	 * An arc line to draw: which line, how far it is through leaving (or -1 while it's being sung), and how far
	 * through fading in at its spot (0..1).
	 */
	private record ArcShot(int index, float leave, float arrive) {}

	/** An arc line's spot in the sky, and since when it's been there or out of view. */
	private static final class ArcAnchor {
		float yaw, pitch;
		/** How far left or right of where you looked it was placed. */
		float side;
		/** How far above the middle height it was placed, in degrees (within the above-range). */
		float up;
		/** Whether it was placed by a compass direction or the view lock, not where you were looking. */
		boolean fixed;
		long placed;
		long lostSince = -1;
	}

	/** One arc layout of a text, for the line number it was made for. */
	private record ArcSlot(int index, ArcText arc) {}

	/** A line cut into words and placed for the arc layout. */
	/** {@code total}: how many of the line's code points are sung, its words' timing is spread over (see {@link #arcWordAt}). */
	private record ArcText(String[] words, float[] widths, int[] firstChar, int[] phraseEnd, int total, List<ArcLayout.Group> groups, boolean rtl, float space) {}

	/**
	 * When an Arc word starting at code point {@code firstChar} is sung, in a line sung from {@code start} to {@code end}
	 * whose first {@code sung} code points are sung: spread by letters, and a word past them (a joined line's translation)
	 * at the end, so it comes in once the original has been sung instead of being sung itself.
	 */
	static long arcWordAt(int firstChar, int sung, long start, long end) {
		return start + (end - start) * Math.min(firstChar, sung) / Math.max(1, sung);
	}

	/**
	 * {@link #arcWordAt(int, int, long, long)} for a line that is over at {@code lineEnd}, capped by {@link #arcWordCap}.
	 */
	static long arcWordAt(int firstChar, int sung, long start, long end, long lineEnd) {
		return arcWordCap(arcWordAt(firstChar, sung, start, end), start, lineEnd);
	}

	/**
	 * An Arc word due at {@code at}, of a line from {@code start} that is over at {@code lineEnd}: it comes in no later than
	 * lets it be fully in when the line starts to leave ({@link #LEAD_MS} before {@code lineEnd}), and never before the line's
	 * start. On back-to-back lines a word sung (or stamped) in the line's last moments, or a joined line's translation that
	 * comes once the original is sung, would otherwise only show as the line fades out. A word with time to spare keeps its
	 * own time.
	 */
	static long arcWordCap(long at, long start, long lineEnd) {
		return Math.max(start, Math.min(at, lineEnd - LEAD_MS - ARC_WORD_DELAY_MS - ARC_WORD_FADE_MS));
	}

	public LyricsRenderer(MediaTracker tracker, LyricsService service, AlbumArt art) {
		this.tracker = tracker;
		this.service = service;
		this.art = art;
	}

	/** Whether the lyrics are (even partly) on screen; used to skip work. */
	/** Whether the lyrics are drawing light effects right now. */
	public boolean lightEffects() {
		return light;
	}

	/** The frame rate as the lyrics see it, smoothed; 0 before the world was first drawn. */
	public float fps() {
		return budget.fps();
	}

	public boolean visible() {
		return visibility > 0.01f;
	}

	/** Whether Elytra mode carries the World words with you (as of the last World frame), so they gather where you look. */
	boolean wordsTravel() {
		return worldWords.carrying();
	}

	/** Whether the song on show is an instrumental, whose note line is drawn like Lines even in the World layout. */
	public boolean instrumental() {
		return shown.instrumental();
	}

	/**
	 * Water, ice and stained glass are drawn after entities, so lyrics drawn before them get painted over
	 * when see-through, or cut holes in them when not. Drawn after them instead, both look right.
	 * Shader packs run their own passes, so with one on the lyrics stay at the earlier, tested spot.
	 */
	/**
	 * On 26.1 the solid and translucent feature passes run, and the submit nodes are cleared, before END_MAIN fires,
	 * so anything submitted there is never drawn. There the words must be submitted at COLLECT_SUBMITS (26.2+ and
	 * the 1.21.x line still draw what END_MAIN submits). 26.4's END_MAIN hands over no way to submit at all, so there the
	 * words are submitted at COLLECT_SUBMITS too, and their text is moved to the phase 26.4 draws after water, ice and
	 * stained glass (see {@link TextAfterWater}).
	 */
	//? if >=26.4 {
	/*private static final boolean LATE_SUBMITS_LOST = true;
	*///?} else if >=26.1 && <26.2 {
	/*private static final boolean LATE_SUBMITS_LOST = true;
	*///?} else {
	private static final boolean LATE_SUBMITS_LOST = false;
	//?}

	//? if >=26.1 {
	/*public void renderEarly(LevelRenderContext context) {
	*///?} else {
	public void renderEarly(WorldRenderContext context) {
	//?}
		if (ScreenLayer.shadersOn() || LATE_SUBMITS_LOST) {
			//? if >=26.4 {
			/*if (!ScreenLayer.shadersOn()) {
				// Their text still goes after water, ice and stained glass, as on the other versions (see TextAfterWater)
				TextAfterWater.run(() -> guardedRender(context));
				return;
			}
			*///?}
			guardedRender(context);
		}
	}

	//? if >=26.1 {
	/*public void renderLate(LevelRenderContext context) {
	*///?} else {
	public void renderLate(WorldRenderContext context) {
	//?}
		if (!ScreenLayer.shadersOn() && !LATE_SUBMITS_LOST) {
			guardedRender(context);
		}
	}

	//? if >=26.1 {
	/*private void guardedRender(LevelRenderContext context) {
		Guard.run("lyrics in the world", () -> {
			PoseStack.Pose mark = context.poseStack().last();
			try {
				render(context);
			} catch (Throwable e) {
				unwindTo(context.poseStack(), mark);
				throw e;
			}
		});
	}
	*///?} else {
	private void guardedRender(WorldRenderContext context) {
		Guard.run("lyrics in the world", () -> {
			PoseStack.Pose mark = context.matrices().last();
			try {
				render(context);
			} catch (Throwable e) {
				unwindTo(context.matrices(), mark);
				throw e;
			}
		});
	}
	//?}

	/** Pops what a failed draw left pushed on the game's pose stack, back to the pose it had on the way in. */
	static void unwindTo(PoseStack pose, PoseStack.Pose mark) {
		//? if >=1.21.5 {
		while (pose.last() != mark && !pose.isEmpty()) {
		//?} else {
		/*while (pose.last() != mark && !pose.clear()) { // before 1.21.5 clear() says whether only the base pose is left
		*///?}
			pose.popPose();
		}
	}

	//? if >=26.1 {
	/*private void render(LevelRenderContext context) {
	*///?} else {
	private void render(WorldRenderContext context) {
	//?}
		pending = null;
		Minecraft mc = Minecraft.getInstance();
		SkyLyricsConfig cfg = SkyLyricsConfig.get();
		//? if >=26.2 {
		/*Camera camera = mc.gameRenderer.mainCamera();
		*///?} else {
		Camera camera = mc.gameRenderer.getMainCamera();
		//?}
		long now = System.nanoTime();
		float dt = step(mc, cfg, now);
		long time = takeLyrics(cfg);

		boolean want = cfg.enabled && hasLyrics
				&& !(cfg.hideWithF1 && ScreenLayer.hudHidden())
				&& !Visibility.hiddenByChoice(mc, cfg, tracker.playing()) && !Visibility.hidden(mc, cfg);
		visibility = approach(visibility, want ? 1 : 0, dt * 3f);
		fadingIn = want && visibility < 1;
		updateColor(cfg, dt, now, shown.indexAt(time));
		updateDaylight(mc, cfg, camera, shown.indexAt(time), now, dt);
		updateAnchor(cfg, camera, dt);
		// Every layout, so the crosshair, sky and hat flashes follow the lines even where nothing here animates them
		clock.frame(visibility > 0.01f && !shown.isEmpty(), shown.instrumental(), shown.indexAt(time), now, ANIM_NS);
		if (visibility <= 0.01f && !shown.isEmpty() && !shown.instrumental()) {
			// Hidden: keep up with the song, so showing the lyrics again isn't mistaken for a line change
			clock.follow(shown.indexAt(time), now, ANIM_NS);
		}
		// Only the Arc layout prunes these; coming back to it must fade each line in afresh, not snap to an old spot
		if (cfg.layout != Layout.ARC) {
			arcAnchors.clear();
		}
		screenWords.clear(); // never draw a frame's words twice, or after the layout changed
		if (cfg.layout == Layout.WORLD && !shown.instrumental()) {
			renderWorldWords(context, mc, cfg, camera, time, now);
			return;
		}
		worldWords.clear();
		worldSeek.reset();
		if (visibility <= 0.01f || shown.isEmpty() && !shown.instrumental()) {
			return;
		}

		boolean sky = cfg.placement == Placement.SKY;
		float angular = rowAngle(sky, cfg.size);
		float wrapWidth = sky ? SKY_WRAP : 190;
		double tanHalf = tanHalfWide(mc.options.fov().get(), mc.getWindow().getWidth(), mc.getWindow().getHeight());
		boolean arcRows = cfg.layout == Layout.ARC && !shown.instrumental();
		float linesView = Float.POSITIVE_INFINITY;
		if (!arcRows) {
			// The stacked lines' rows have to fit across the view at this size
			wrapWidth = rowWidth(wrapWidth, angular, tanHalf);
			// And a line taller than the screen scrolls to the words being sung. Floating, the lines sit a little above the crosshair
			float above = FollowAnchor.floating(cfg.placement, cfg.layout, shown.instrumental()) ? FollowAnchor.floatingPitch(0, cfg.height) : 0;
			linesView = linesView(sky, cfg.size, mc.options.fov().get(), above);
		} else {
			// And so do an Arc line's: a bigger Size or a narrower view cuts the lines into more rows again
			float room = arcRoom(sky, cfg.size, tanHalf);
			if (room != arcFitRoom || cfg.arcSplitLong != arcSplit) {
				arcFitRoom = room;
				arcSplit = cfg.arcSplitLong;
				arcCache.clear();
				arcRomajiRowCache.clear();
			}
			// And a line taller than the screen scrolls to the words being sung
			arcViewTall = arcView(sky, cfg.size, mc.options.fov().get());
			arcTanHalf = tanHalf;
			arcFov = mc.options.fov().get();
		}
		float distance = sky
				? skyDistance(cfg.distance, mc.options.getEffectiveRenderDistance(),
						skyReach(arcRows, cfg.size, mc.options.fov().get(), mc.getWindow().getWidth(), mc.getWindow().getHeight()))
				: floatingDistance(cfg.distance);
		float scale = distance * (float) Math.tan(angular * DEG) / ROW_H;
		wrapAt(mc, cfg, wrapWidth);

		List<Spot> spots = new ArrayList<>();
		if (cfg.layout == Layout.ARC && !shown.instrumental()) {
			for (ArcShot shot : arcShots(cfg, camera, time, now)) {
				ArcAnchor at = arcAnchors.get(shot.index());
				spots.add(spot(at.yaw, at.pitch, distance, shot));
			}
		} else {
			spots.add(spot(anchorYaw, anchorPitch, distance, null));
		}
		if (visibility > 0.5f) {
			for (Spot spot : spots) {
				LyricsInView.check(spot.offset(), 0.3f * wrapWidth * scale, 1.5f * ROW_H * scale);
			}
		}

		if (ScreenLayer.active(cfg) && ScreenLayer.ready()) {
			pending = new Pending(spots, scale, wrapWidth, linesView, time, now);
			return;
		}

		//? if >=26.1 {
		/*PoseStack pose = context.poseStack();
		*///?} else {
		PoseStack pose = context.matrices();
		//?}
		Font.DisplayMode mode = cfg.seeThroughBlocks ? Font.DisplayMode.SEE_THROUGH : Font.DisplayMode.NORMAL;
		//? if >=26.1 {
		/*Draw draw = new Draw(new WorldCanvas(context.submitNodeCollector(), pose, mode), mc.font, cfg, rgb(), wrapWidth, linesView);
		*///?} else {
		Draw draw = new Draw(new WorldCanvas(context.commandQueue(), pose, mode), mc.font, cfg, rgb(), wrapWidth, linesView);
		//?}
		for (Spot spot : spots) {
			if (!LyricsInView.worthDrawing(spot.offset(), 1.2f * wrapWidth * scale, 5f * ROW_H * scale)) {
				continue; // looking away: skip the line and all its glow copies
			}
			pose.pushPose();
			pose.translate(spot.offset().x, spot.offset().y, spot.offset().z);
			pose.mulPose(spot.orientation());
			pose.scale(scale, -scale, scale);
			drawSpot(draw, spot, cfg, time, now);
			pose.popPose();
		}
	}

	/** How many degrees of the view one row of the lyrics is tall at this Size (in the sky a little more than floating). */
	static float rowAngle(boolean sky, float size) {
		return (sky ? 3.4f : 2.6f) * size;
	}

	/**
	 * A row of the stacked lines takes at most this share of the screen's width (the rest is for the glow, a bigger
	 * current word and the lyrics sitting above the crosshair), and is never narrower than this many text units.
	 */
	static final float FIT_SHARE = 0.85f, MIN_WRAP = 60;

	/**
	 * How wide a row of the stacked lines may be, in text units: {@code usual}, or less when the lyrics are so big (a row
	 * {@code angle} degrees tall, see {@link #rowAngle}) or the view so narrow (a low FOV, a square window) that a row
	 * that wide would run off both sides of the screen. {@code tanHalfWide} is from {@link #tanHalfWide}.
	 */
	static float rowWidth(float usual, float angle, double tanHalfWide) {
		// A row u units wide spans u * tan(angle) / ROW_H of its distance; the screen there spans 2 * tanHalfWide of it
		double fits = FIT_SHARE * 2 * tanHalfWide * ROW_H / Math.tan(angle * DEG);
		if (Double.isNaN(fits)) {
			return usual;
		}
		return (float) Math.max(MIN_WRAP, Math.min(usual, fits));
	}

	/**
	 * How far left or right of its middle, in its own units, an Arc line may be drawn and still be on the screen: the
	 * line sits up to {@link #ARC_SIDE} degrees to one side of where you look, and like the stacked lines it keeps to
	 * {@link #FIT_SHARE} of the room there. {@code tanHalfWide} is from {@link #tanHalfWide}.
	 */
	static float arcRoom(boolean sky, float size, double tanHalfWide) {
		double side = Math.atan(tanHalfWide) - ARC_SIDE * DEG;
		double unit = ARC_SIZE * Math.tan(rowAngle(sky, size) * DEG) / ROW_H;
		double room = FIT_SHARE * Math.tan(Math.max(0, side)) / unit;
		return Double.isNaN(room) ? Float.POSITIVE_INFINITY : (float) room;
	}

	/**
	 * How tall the screen is where an Arc line sits, in the line's own units, for {@link ArcLayout#focus(List, float, float)}:
	 * the line's middle is up to {@link #ARC_ABOVE_MAX} degrees above where you look, so its upper half has the rest of the
	 * view's upper half, and like {@link #arcRoom} it keeps to {@link #FIT_SHARE} of that. {@code fovDeg} is the FOV slider
	 * (vertical).
	 */
	static float arcView(boolean sky, float size, double fovDeg) {
		double unit = ARC_SIZE * Math.tan(rowAngle(sky, size) * DEG) / ROW_H;
		double view = 2 * FIT_SHARE * Math.tan(Math.max(0, fovDeg / 2 - ARC_ABOVE_MAX) * DEG) / unit;
		return Double.isNaN(view) ? Float.POSITIVE_INFINITY : (float) view;
	}

	/**
	 * Tangent of half the view's width, from the FOV slider (vertical, in degrees) and the window's size in pixels. The
	 * slider, not the live view: sprinting, Speed or a spyglass would otherwise wrap the lines again as the view changes.
	 */
	static double tanHalfWide(double fovDeg, int width, int height) {
		double aspect = width > 0 && height > 0 ? width / (double) height : 16 / 9.0;
		return Math.tan(fovDeg * DEG / 2) * aspect;
	}

	/**
	 * Time since the last frame, in seconds, keeping up with resource reloads (see {@link #step}) but not the frame rate:
	 * for frames that draw nothing.
	 */
	private float frameTime(Minecraft mc, long now) {
		long gap = lastFrame == 0 ? 0 : now - lastFrame;
		lastFrame = now;
		boolean reloading = loadingScreenUp(mc);
		if (reloading || wasReloading) {
			LyricsFont.fontsReloaded();
		}
		wasReloading = reloading;
		return Math.min(0.1f, gap / 1e9f);
	}

	/** Time since the last frame, in seconds, and whether the effects have to be light this frame. */
	private float step(Minecraft mc, SkyLyricsConfig cfg, long now) {
		long gap = lastFrame == 0 ? 0 : now - lastFrame;
		float dt = Math.min(0.1f, gap / 1e9f);
		lastFrame = now;
		// A resource reload (its loading screen is up), a shader switch or a second without lyrics frames (a reload this
		// path doesn't see, world loading) stalls the game: don't count it as a slow game
		boolean reloading = loadingScreenUp(mc);
		if (reloading || wasReloading) {
			LyricsFont.fontsReloaded();
		}
		if (reloading || wasReloading || gap > GAP_FORGIVE_NS || ScreenLayer.takeShaderFlip()) {
			budget.forgive();
		}
		wasReloading = reloading;
		boolean vsync = mc.options.enableVsync().get();
		if (vsync && (!screenHzRead || now - screenHzAt > SCREEN_HZ_NS)) {
			screenHz = screenHz(mc);
			screenHzRead = true;
			screenHzAt = now;
		}
		budget.update(dt, FrameBudget.target(mc.getFramerateLimitTracker().getFramerateLimit(), vsync, screenHz));
		light = cfg.effects == SkyLyricsConfig.Effects.LIGHT || cfg.effects == SkyLyricsConfig.Effects.AUTO && budget.light();
		return dt;
	}

	/** The screen's refresh rate is read again this often, so moving the window to another screen is noticed within a second. */
	private static final long SCREEN_HZ_NS = 1_000_000_000L;
	private float screenHz;
	private boolean screenHzRead;
	private long screenHzAt;

	/**
	 * The refresh rate of the screen the game is on, for {@link FrameBudget#target}: in fullscreen the screen it fills (at the
	 * mode it set there), in a window the screen it covers most, so a window moved to another screen counts that one. 0 when
	 * it can't be read, which keeps the frame rate limit alone.
	 */
	private static float screenHz(Minecraft mc) {
		try {
			//? if >=26.3 {
			/*com.mojang.blaze3d.platform.VideoMode mode = mc.getWindow().getActiveVideoMode();
			return mode == null ? 0 : mode.getRefreshRate();
			*///?} else {
			com.mojang.blaze3d.platform.Monitor monitor = mc.getWindow().findBestMonitor();
			if (monitor == null) {
				return 0;
			}
			//? if >=26.2 {
			/*long handle = monitor.monitor();
			*///?} else {
			long handle = monitor.getMonitor();
			//?}
			// The screen's mode now, not the one the game noted at start: fullscreen can set another one
			org.lwjgl.glfw.GLFWVidMode mode = handle == 0 ? null : org.lwjgl.glfw.GLFW.glfwGetVideoMode(handle);
			return mode == null ? 0 : mode.refreshRate();
			//?}
		} catch (RuntimeException | LinkageError e) {
			return 0;
		}
	}

	/** Whether the resource loading screen is up. */
	private static boolean loadingScreenUp(Minecraft mc) {
		//? if >=26.2 {
		/*return mc.gui.overlay() != null;
		*///?} else {
		return mc.getOverlay() != null;
		//?}
	}

	/**
	 * Whether {@code next} takes over from the lyrics on show as new ones: the line on show starts over and the World words
	 * are dropped. Not for the same lines only marked as from the song's .lrc now (LRCGET saving what the site gave): the
	 * Music tab says where they came from, and the sky goes on as it was.
	 */
	public static boolean startsOver(Lyrics shown, Lyrics next) {
		return next != shown && !(next.fromFile() && !shown.fromFile() && next.sameWords(shown));
	}

	/** {@code lyrics} as shown: none when they are not timed and the player prefers nothing then (they can't follow the song). */
	public static Lyrics shownKind(Lyrics lyrics, SkyLyricsConfig cfg) {
		return !cfg.showPlainLyrics && !lyrics.synced() && !lyrics.instrumental() ? Lyrics.NONE : lyrics;
	}

	/** Takes up the lyrics to show, sets {@link #hasLyrics}, and returns the song time to show them at. */
	long takeLyrics(SkyLyricsConfig cfg) {
		// One read of the tracker, so the song and its position belong together
		dev.beli.skylyrics.media.Snapshot now = tracker.snapshot();
		Track playing = now.track();
		LyricsService.Snapshot snap = service.snapshot();
		Track loaded = snap.track();
		// The tracker moves to a new song a moment before the lyrics are asked for: never show the old song's lines then
		// (title and artist only: a late album alone doesn't reload the lyrics)
		Lyrics current = shownKind(loaded.title().equals(playing.title()) && loaded.artist().equals(playing.artist()) ? snap.lyrics() : Lyrics.NONE, cfg);
		long time = songTime(tracker.positionMs(now), cfg, playing);
		hasLyrics = !current.isEmpty() || current.instrumental();
		if (hasLyrics) {
			if (current != shown) {
				boolean over = startsOver(shown, current);
				shown = current; // the same lines from another place too, so they are compared only once
				if (over) {
					clock.reset();
					wrapCache.clear();
					romajiRowCache.clear();
					arcRomajiRowCache.clear();
					romajiInfoCache.clear();
					offsetCache.clear();
					offsetCacheRtl.clear();
					infoCache.clear();
					arcCache.clear();
					arcAnchors.clear();
					worldWords.newLyrics();
				}
			}
			frozenTime = time;
		} else {
			time = frozenTime; // fade the old lyrics out where they were instead of jumping
		}
		return time;
	}

	/** Lines are wrapped once and kept; this drops them when the width or the font changes. */
	private void wrapAt(Minecraft mc, SkyLyricsConfig cfg, float wrapWidth) {
		Style wrapStyle = LyricsFont.sky(cfg);
		LyricsFont.checkFonts(mc.font);
		// Remembered until a resource reload, which is what can change it; measured again only then
		float probe = LyricsFont.cachedWidth(mc.font, wrapStyle, "Mw0♪漢א ع");
		long epoch = LyricsFont.reloadCount(); // moves on a reload and on Force Unicode Font / Japanese glyph variants
		if (wrapWidth != wrapCacheWidth || !wrapStyle.equals(wrapCacheStyle) || probe != wrapCacheProbe || epoch != wrapCacheEpoch) {
			wrapCacheProbe = probe;
			wrapCacheEpoch = epoch;
			wrapCache.clear();
			romajiRowCache.clear();
			arcRomajiRowCache.clear();
			romajiInfoCache.clear();
			offsetCache.clear();
			offsetCacheRtl.clear();
			infoCache.clear();
			arcCache.clear();
			wrapCacheWidth = wrapWidth;
			wrapCacheStyle = wrapStyle;
		}
	}

	/**
	 * Title screen: no world is drawn there, so the lines go flat in the gap between the lowest button
	 * ({@code top}) and the copyright text ({@code bottom}), sized to fit it.
	 */
	public void renderMenu(GuiGraphics g, java.util.function.Supplier<MenuSpace> space) {
		Guard.run("lyrics on the title screen", () -> drawMenu(g, space));
	}

	/**
	 * The room the title screen has for its lines: between {@code top} (under the lowest button) and {@code bottom} (above
	 * the copyright text), at most {@code maxWidth} wide. Asked for only on frames that draw a line: finding it walks the buttons.
	 */
	public record MenuSpace(float top, float bottom, float maxWidth) {}

	/** The title screen lyrics' size: what fits the height under the buttons and the width beside them, at most 1.5 x Size. */
	static float menuScale(float height, float maxWidth, float size) {
		return menuScale(height, maxWidth, size, MENU_ROWS);
	}

	/** {@link #menuScale(float, float, float)} for a stack {@code units} tall (see {@link #menuFit}): {@link #MENU_ROWS} when every line is one row. */
	static float menuScale(float height, float maxWidth, float size, float units) {
		return Math.min(Math.min(height / Math.max(units, MENU_ROWS), MENU_MAX_SCALE * size), maxWidth / MENU_WRAP);
	}

	/** Air around the title screen stack beyond its rows: with one row per line it makes the {@link #MENU_ROWS} the room was sized for. */
	private static final float MENU_PAD = MENU_ROWS - (2 * (ROW_H * SECONDARY + GAP) + ROW_H);

	/**
	 * How far the title screen's stack reaches above and below the middle of the line being sung (in its own units, at
	 * scale 1), as it is drawn settled: the line may wrap to two rows or more and carry romaji under it, and a neighbour
	 * may wrap too, so the stack is as tall as its rows are, not always {@link #MENU_ROWS}. Index 0 is above, 1 below.
	 */
	private float[] menuFit(Draw draw, SkyLyricsConfig cfg, int index) {
		float above = 0, below = 0;
		for (int i = index - 1; i <= index + 1; i++) {
			if (!hasSlot(shown, i) || i != index && !(i < index ? cfg.showPrevious : cfg.showNext)) {
				continue;
			}
			float scale = i == index ? 1 : SECONDARY;
			String text = i < 0 || shown.get(i).isBreak() ? DOTS : menuText(cfg, i);
			float height = draw.rows(text).size() * ROW_H * scale;
			if (i < index) {
				above += height + GAP;
			} else if (i > index) {
				below += GAP + height;
			} else {
				above += height / 2;
				below += height / 2;
				if (i >= 0 && romajiShown(cfg, shown.get(i))) { // the intro (-1) has no line, so no romaji
					below += romajiExtra(draw.romajiRows(shown.get(i).latin()).size(), 1, 1);
				}
			}
		}
		return new float[] {above, below};
	}

	/** The text a line is drawn with (see {@link #arrangement}). */
	private String menuText(SkyLyricsConfig cfg, int i) {
		//? if >=26.1 {
		/*return cfg.uppercase ? capitals(i, shown.get(i).drawString()) : shown.get(i).drawString();
		*///?} else {
		return cfg.uppercase ? capitals(i, shown.get(i).text()) : shown.get(i).text();
		//?}
	}

	/** A title screen frame more than this after its last one is a new visit, whose lyrics fade in from nothing. */
	static final long MENU_AWAY_NS = 500_000_000L;
	/** When the title screen last drew a frame of its lyrics (0: never). */
	private long menuFrameAt;

	/**
	 * The title screen lyrics' fade this frame, {@code sinceNs} after the title screen's last frame: on towards shown or
	 * hidden within a visit, but from nothing when the title screen comes (back). The fade is the world's too: quitting
	 * with the lyrics up showed the last line fading out under the buttons with Main menu off, and after a resource
	 * reload (whose loading screen draws the title screen without its lyrics as it fades away) they popped in at full.
	 */
	static float menuFade(float visibility, boolean want, float dt, long sinceNs) {
		return sinceNs < 0 || sinceNs > MENU_AWAY_NS ? 0 : approach(visibility, want ? 1 : 0, dt * 3f);
	}

	/**
	 * Whether the title screen's lyrics are switched off (Lyrics, or Lyrics on the title screen) and have faded out: such a
	 * frame keeps the song, the colour and the frame time in step but counts no frame rate (nothing is drawn) and needs no
	 * room under the buttons. It forgets the last world's count, so settings' "Right now" shows no stale number and the
	 * next world counts afresh.
	 */
	static boolean menuOff(SkyLyricsConfig cfg, float visibility) {
		return !(cfg.enabled && cfg.titleScreenLyrics) && visibility <= 0.01f;
	}

	private void drawMenu(GuiGraphics g, java.util.function.Supplier<MenuSpace> space) {
		Minecraft mc = Minecraft.getInstance();
		SkyLyricsConfig cfg = SkyLyricsConfig.get();
		long now = System.nanoTime();
		float dt;
		if (menuOff(cfg, visibility)) {
			dt = frameTime(mc, now);
			budget.forgive();
			light = cfg.effects == SkyLyricsConfig.Effects.LIGHT;
		} else {
			dt = step(mc, cfg, now);
		}
		long time = takeLyrics(cfg);
		boolean want = cfg.enabled && cfg.titleScreenLyrics && hasLyrics && !(cfg.hideWhenPaused && !tracker.playing());
		visibility = menuFade(visibility, want, dt, now - menuFrameAt);
		menuFrameAt = now;
		updateColor(cfg, dt, now, shown.indexAt(time));
		daylight = approach(daylight, 1, dt * 2f); // menus have no time of day, and the dark halo reads on any backdrop
		if (visibility <= 0.01f || shown.isEmpty() && !shown.instrumental()) {
			return;
		}
		MenuSpace room = space.get();
		float top = room.top(), bottom = room.bottom(), maxWidth = room.maxWidth();
		if (menuScale(bottom - top, maxWidth, cfg.size) < MENU_MIN_SCALE) {
			return;
		}
		wrapAt(mc, cfg, MENU_WRAP);
		// The title screen's lines are sized to fit the room under the buttons: none scrolls
		Draw draw = new Draw(new ScreenCanvas(g, mc.font), mc.font, cfg, rgb(), MENU_WRAP, Float.POSITIVE_INFINITY);
		draw.noInk(); // no noon sky behind the title screen's lines
		draw.openSky();
		// A line that wraps to two rows, or has romaji, makes the stack taller: smaller to fit it whole, and centred in the room
		float scale = menuScale(bottom - top, maxWidth, cfg.size);
		float shift = 0;
		if (!shown.instrumental()) {
			float[] fit = menuFit(draw, cfg, shown.indexAt(time));
			scale = menuScale(bottom - top, maxWidth, cfg.size, fit[0] + fit[1] + MENU_PAD);
			shift = (fit[1] - fit[0]) / 2;
		}
		if (scale < MENU_MIN_SCALE) {
			return;
		}
		g.pose().pushMatrix();
		try {
			g.pose().translate(g.guiWidth() / 2f, (top + bottom) / 2f - shift * scale);
			g.pose().scale(scale, scale);
			drawContent(draw, cfg, time, now);
		} finally {
			draw.canvas.unwind();
			g.pose().popMatrix();
		}
	}

	private static Spot spot(float yaw, float pitch, float distance, @Nullable ArcShot arc) {
		Quaternionf orientation = new Quaternionf().rotationYXZ(Mth.PI - yaw * DEG, -pitch * DEG, 0);
		return new Spot(new Vector3f(0, 0, -1).rotate(orientation).mul(distance), orientation, arc);
	}

	private void drawSpot(Draw draw, Spot spot, SkyLyricsConfig cfg, long time, long now) {
		ArcShot arc = spot.arc();
		if (arc != null) {
			draw.arcLine(arc, time, now);
		} else {
			drawContent(draw, cfg, time, now);
		}
	}

	/** A title without "- Remastered 2011", "(feat. …)" and the like, unless that would leave nothing. */
	static String shownTitle(String title) {
		String clean = TitleCleaner.forSearch(title);
		return clean.isEmpty() ? title : clean;
	}

	/** How the World words come, stay and go by the settings; with Calm motion they fade in and out where they stand, and don't float up. */
	static void tuneWorld(WorldWords words, SkyLyricsConfig cfg) {
		words.arrival(Calm.arrival(cfg.calmMotion, cfg.worldArrival));
		words.leave(Calm.leave(cfg.calmMotion, cfg.worldLeave));
		words.tune(cfg.worldWords, cfg.worldFade, cfg.worldDistance, cfg.worldTilt, cfg.worldRise * Calm.drift(), cfg.worldFlow, cfg.worldHold, cfg.uppercase, cfg.size);
	}

	/** The WORLD layout: cards in the world pass, even when the rest goes on screen, so each keeps its own perspective. */
	//? if >=26.1 {
	/*private void renderWorldWords(LevelRenderContext context, Minecraft mc, SkyLyricsConfig cfg, Camera camera, long time,
	*///?} else {
	private void renderWorldWords(WorldRenderContext context, Minecraft mc, SkyLyricsConfig cfg, Camera camera, long time,
	//?}
			long now) {
		int index = shown.indexAt(time);
		String text = null;
		float sungChars = 0;
		boolean over = false;
		if (sungLine(index)) {
			text = worldText(shown.get(index));
			int total = text.codePointCount(0, text.length());
			sungChars = sungChars(shown, index, time, total);
			over = lineOver(shown, index, time);
		}
		Style style = LyricsFont.world(cfg);
		worldWords.glowColour(cfg.glowPick ? cfg.glowColor : -1);
		worldWords.tone(cfg.twoTone ? cfg.toneColor : -1);
		worldWords.nudge(cfg.worldNudge);
		worldWords.soft(cfg.worldSoft);
		worldWords.big(cfg.worldBig);
		worldWords.players(cfg.worldAvoidPlayers, cfg.worldKnock);
		worldWords.clearMiddle(cfg.worldClearMiddle);
		worldWords.curve(cfg.worldCurve);
		tuneWorld(worldWords, cfg);
		worldWords.travel(cfg.worldGlide);
		worldWords.notices(dev.beli.skylyrics.gui.ToastTime.multiplier());
		worldWords.glide(camera.position(), camera.yRot(), camera.xRot(), mc.player != null
				&& (mc.player.isFallFlying() || mc.player.isAutoSpinAttack() || mc.player.isPassenger() || mc.player.getAbilities().flying), now);
		if (mc.level != wordsLevel) {
			wordsLevel = mc.level;
			worldWords.clear();
		}
		// While you're dead the words drop away and nothing new comes; after respawning they start over
		boolean dead = cfg.worldDeath && mc.player != null && mc.player.isDeadOrDying();
		if (dead) {
			worldWords.fall(now);
		} else if (wasDead) {
			worldWords.clear();
		}
		wasDead = dead;
		// A new song's name floats up first, once the words know which way they gather
		float[] lock = ViewLock.update(cfg, camera.yRot(), camera.xRot());
		float fixedYaw = lock != null ? lock[0] : cfg.direction.yaw;
		float fixedPitch = lock != null ? lock[1] : Float.NaN;
		// One read of the tracker, so the title and the position belong to the same song
		dev.beli.skylyrics.media.Snapshot song = tracker.snapshot();
		Track track = song.track();
		float alpha = visibility * cfg.opacity;
		// Not while the lyrics are still loading (nothing is visible yet, and the title's few seconds would pass unseen)
		if (!dead && !track.isNone() && !sameSong(track, announced) && titleCanShow(hasLyrics, alpha)) {
			announced = track;
			if (cfg.worldTitle) {
				worldWords.announce(shownTitle(track.title()), TitleCleaner.shownArtist(track.artist()), fixedYaw, fixedPitch, camera, mc.font, style, now);
			}
		}
		// The raw song position, not the lyrics time: a timing slider moves the lyrics time without any seek
		long position = tracker.positionMs(song);
		if (worldSeek.step(position, tracker.seekRequestedNanos(), System.nanoTime())) {
			worldWords.rewind(now);
		}
		if (!dead) {
			// Hidden, no word is placed (each costs block lookups); the ones still due come as the words show again
			worldWords.visible(alpha > 0.01f);
			worldWords.update(index, text, sungChars, over, fixedYaw, fixedPitch, camera, mc.level, mc.font, style, now);
		}
		if (alpha <= 0.01f) {
			worldWords.dropSwing();
			return;
		}
		Font.DisplayMode mode = cfg.seeThroughBlocks ? Font.DisplayMode.SEE_THROUGH : Font.DisplayMode.NORMAL;
		int wordsRgb = cfg.worldTint ? SkyTint.tint(rgb(), SkyTint.sky(), SkyTint.AMOUNT) : rgb();
		// The glow follows what is behind the words, as in the other layouts; the shadow and the dark edge follow the day
		float glowDay = glowDay(daylight, skyView);
		if (ScreenLayer.worldWordsOnScreen(cfg)) {
			// With a shader pack the pack's fog and haze would wash the words out in the world: the same cards go to the HUD
			screenWords.clear();
			//? if >=26.1 {
			/*worldWords.render(context.poseStack(), screenWords, camera, mode, style, wordsRgb, alpha, cfg.glow, daylight, glowDay, cfg.size, light, now);
			*///?} else {
			worldWords.render(context.matrices(), screenWords, camera, mode, style, wordsRgb, alpha, cfg.glow, daylight, glowDay, cfg.size, light, now);
			//?}
			return;
		}
		//? if >=26.1 {
		/*worldWords.render(context.poseStack(), context.submitNodeCollector(), camera, mode, style, wordsRgb, alpha, cfg.glow, daylight, glowDay, cfg.size, light, now);
		*///?} else {
		worldWords.render(context.matrices(), context.commandQueue(), camera, mode, style, wordsRgb, alpha, cfg.glow, daylight, glowDay, cfg.size, light, now);
		//?}
	}

	/**
	 * Whether a new song's title can be announced now: its lyrics are in, the words are visible and a world just joined
	 * is no longer behind its loading screen (the world is drawn under it), so the title isn't used up unseen.
	 */
	static boolean titleCanShow(boolean hasLyrics, float alpha) {
		return hasLyrics && alpha > 0.01f && !ViewLock.joining();
	}

	/** Same title and artist as the track already announced; the same Track object is the common case and costs nothing. */
	static boolean sameSong(Track track, @Nullable Track announced) {
		return track == announced
				|| announced != null && track.title().equals(announced.title()) && track.artist().equals(announced.artist());
	}

	/** When a line counts as over, so its World words can go. */
	private long lineEnd(int index) {
		return shown.lineEnd(index);
	}

	/**
	 * The arc lines to draw this frame: the one being sung, plus the previous one while it leaves. Each line gets
	 * its spot in the sky when it starts (where you're looking, give or take a little) and keeps it.
	 */
	private List<ArcShot> arcShots(SkyLyricsConfig cfg, Camera camera, long time, long now) {
		int index = shown.indexAt(time);
		noteIndex(index, now);
		List<ArcShot> shots = new ArrayList<>(2);
		// Gone before the line after it is over too, or a quick line would cut it off half faded
		float leave = changeProgress(now - clock.changedAt(), untilNextMs(shown, index, time), ARC_LEAVE_NS);
		int previous = clock.previous();
		if (previous != index && leave < 1 && sungLine(previous)) {
			shots.add(new ArcShot(previous, leave, arrival(arcAnchor(cfg, camera, previous, now, false), now)));
		}
		if (sungLine(index)) {
			shots.add(new ArcShot(index, -1, arrival(arcAnchor(cfg, camera, index, now, true), now)));
		}
		arcAnchors.keySet().removeIf(i -> i != index && i != previous);
		return shots;
	}

	/**
	 * The words the World layout throws into the world for a line: those sung, so of a joined "original / translation" line
	 * the original alone (the translation has no moment of its own to come out at).
	 */
	static String worldText(LyricLine line) {
		return line.sungText();
	}

	/**
	 * How many of a line's {@code total} letters have been sung at {@code time}: spread over the line's time slot, or for a
	 * line with word stamps ("enhanced" LRC) each word at its own stamp. Plain (unsynced) lyrics have estimated slots too,
	 * so their words come out one by one the same way instead of all at once.
	 */
	static float sungChars(Lyrics lyrics, int index, long time, int total) {
		long start = lyrics.get(index).timeMs(), end = lyrics.sungEnd(index);
		// The next line takes over LEAD_MS early, and the cards of this one are let go then: the words must all be out
		// by then (a little before, for a frame to land in), or the last ones of a short line never show
		long last = Math.min(end, lyrics.lineEnd(index) - LEAD_MS - FLIP_SLACK_MS);
		// A short line is on show for little longer than it takes to sing, so its words start as it comes in
		long first = start - (long) (LEAD_MS * Mth.clamp(1 - (end - start) / (float) FAST_LINE_MS, 0, 1));
		long until = Math.max(last, first + MIN_REVEAL_MS);
		long t = time - LEAD_MS;
		if (!lyrics.wordTimed(index) || t <= first || t >= until) {
			return progress(t, first, until) * total;
		}
		// The words come at their stamps; only after the last word's stamp is the singing squeezed into what is left, so
		// the last word is still out before the line is let go
		long knee = Math.min(Math.max(lyrics.lastWordTime(index), start), Math.min(until, end));
		double sungTime;
		if (knee <= start || knee <= first) {
			sungTime = start + (end - start) * (double) (t - first) / Math.max(1, until - first);
		} else if (t <= knee) {
			sungTime = start + (knee - start) * (double) (t - first) / Math.max(1, knee - first);
		} else {
			sungTime = knee + (end - knee) * (double) (t - knee) / Math.max(1, until - knee);
		}
		return lyrics.sungShare(index, (long) sungTime) * total;
	}

	/**
	 * How far the singing is through line {@code index} at song time {@code time}, for the Lines layout and its Type
	 * animation ({@link Lyrics#sungShare}: by letter count, or by the line's word stamps): the song time is
	 * {@link #LEAD_MS} ahead, which only shows the line early, so it comes off first, as in World and Arc; every layout
	 * lights the same word at the same moment.
	 */
	static float linesSung(Lyrics lyrics, int index, long time) {
		return lyrics.sungShare(index, time - LEAD_MS);
	}

	/** How many code points of a line are sung (see {@link LyricLine#sungText}). */
	static int sungCodePoints(LyricLine line) {
		String sung = line.sungText();
		return sung.codePointCount(0, sung.length());
	}

	/**
	 * How far a word is out while its line leaves, {@code leave} (0 to 1) of the way: its own {@code reveal}, or more
	 * as the leaving goes on, so a word not out yet fades in over {@link #ARC_LEAVE_RAMP_MS} and nothing flashes.
	 */
	static float leaveReveal(float reveal, float leave) {
		return Math.max(reveal, Mth.clamp(leave * (ARC_LEAVE_NS / 1_000_000f) / ARC_LEAVE_RAMP_MS, 0, 1));
	}

	/** Lines shorter than this have their words start before their stamp; the earlier the shorter the line is. */
	static final long FAST_LINE_MS = 1000;
	/** How long before the next line takes over a line's last word is out, and the least time its words get. */
	static final long FLIP_SLACK_MS = 50, MIN_REVEAL_MS = 40;

	/** Whether a line's slot ended a moment ago, so its last words can leave (also for the last line, which has no next one). */
	static boolean lineOver(Lyrics lyrics, int index, long time) {
		return time - LEAD_MS > lyrics.lineEnd(index) + WORLD_LINGER_MS;
	}

	/** Whether a seek asked for at {@code seekAt} (System.nanoTime, 0 for none) is recent enough that its new position may still be arriving. */
	static boolean seekRecent(long seekAt, long nowNanos) {
		return seekAt != 0 && nowNanos - seekAt < SEEK_WINDOW_NANOS;
	}

	/**
	 * Whether the song time jumped back far enough to be a seek or a restart. A seek the mod asked for a moment ago
	 * ({@code seekedRecently}) is certain, so a drop past {@link #SEEK_BACK_MS} counts. Without one, the position can
	 * also snap back through polling alone (a player whose reading lags, the tracker accepts 350 ms off in either
	 * direction), so only a drop past {@link #SEEK_BACK_UNASKED_MS} counts; a late-noticed pause also stays under it.
	 * A pause (the same time again), a line change and a forward jump never count. {@code previousMs} is
	 * {@link Long#MIN_VALUE} when there is no earlier frame.
	 */
	static boolean jumpedBack(long previousMs, long timeMs, boolean seekedRecently) {
		long limit = seekedRecently ? SEEK_BACK_MS : SEEK_BACK_UNASKED_MS;
		return previousMs != Long.MIN_VALUE && previousMs - timeMs > limit;
	}

	private boolean sungLine(int index) {
		return index >= 0 && index < shown.lines().size() && !shown.get(index).isBreak();
	}

	private static float arrival(ArcAnchor anchor, long now) {
		return Mth.clamp((now - anchor.placed) / (float) ARC_ARRIVE_NS, 0, 1);
	}

	/**
	 * The line's spot: where you're looking when it starts, a little above the crosshair, and then it stays put
	 * like the clouds. A line you've turned well away from for a moment comes back to where you look now, so a
	 * long line isn't lost behind you. In the sky it turns with you unless lazy follow is on; with a fixed
	 * compass direction the lines keep to it instead.
	 */
	private ArcAnchor arcAnchor(SkyLyricsConfig cfg, Camera camera, int index, long now, boolean follow) {
		float[] lock = ViewLock.update(cfg, camera.yRot(), camera.xRot());
		boolean fixed = lock != null || cfg.placement == Placement.SKY && cfg.direction != SkyLyricsConfig.Direction.FOLLOW;
		// Height, Direction, Placement or the View lock changed: every line's spot is worked out again from its own side and height
		ArcKey key = ArcKey.of(cfg.placement, cfg.direction, cfg.height, lock);
		if (!key.equals(arcKey)) {
			arcKey = key;
			for (ArcAnchor each : arcAnchors.values()) {
				// A line placed where you were looking keeps that spot while you stay in Follow or Floating; only the rest is aimed again
				if (fixed || each.fixed) {
					aim(each, cfg, camera, lock, fixed);
					each.lostSince = -1;
				}
			}
		}
		ArcAnchor anchor = arcAnchors.get(index);
		if (anchor != null && !fixed && follow) {
			if (arcLost(anchor.yaw - camera.yRot(), anchor.pitch - camera.xRot(), arcTanHalf, arcFov)) {
				if (anchor.lostSince < 0) {
					anchor.lostSince = now;
				} else if (now - anchor.lostSince > ARC_LOST_NS) {
					anchor = null;
				}
			} else {
				anchor.lostSince = -1;
			}
		}
		if (anchor == null) {
			//? if >=26.1 {
			/*long seed = ArcLayout.seed(index, shown.get(index).drawString());
			*///?} else {
			long seed = ArcLayout.seed(index, shown.get(index).text());
			//?}
			anchor = new ArcAnchor();
			anchor.placed = now;
			anchor.side = (ArcLayout.unit(seed, 0, SALT_SIDE) * 2 - 1) * ARC_SIDE;
			anchor.up = ARC_ABOVE_MIN + ArcLayout.unit(seed, 0, SALT_UP) * (ARC_ABOVE_MAX - ARC_ABOVE_MIN);
			aim(anchor, cfg, camera, lock, fixed);
			arcAnchors.put(index, anchor);
		}
		if (lock == null && follow && cfg.placement == Placement.SKY && cfg.direction == SkyLyricsConfig.Direction.FOLLOW
				&& !cfg.lazyFollow) {
			anchor.yaw = camera.yRot() + anchor.side; // turns with you, no waiting
		}
		return anchor;
	}

	/**
	 * Whether an Arc line {@code yawGap} and {@code pitchGap} degrees from where you look counts as lost from view (see
	 * {@link #ARC_LOST_YAW}): the usual limits, or for a view so narrow (a low FOV, a tall window) that a line past them
	 * would already be off the screen, a little inside its edges. {@code tanHalfWide} is from {@link #tanHalfWide} and
	 * {@code fovDeg} is the FOV slider (vertical). The default 70 FOV in a wide window is unchanged.
	 */
	static boolean arcLost(float yawGap, float pitchGap, double tanHalfWide, double fovDeg) {
		return Math.abs(Mth.wrapDegrees(yawGap)) > arcLostYaw(tanHalfWide) || Math.abs(pitchGap) > arcLostPitch(fovDeg);
	}

	/** How far inside the screen's edge a line already counts as lost when the usual limits are past it. */
	static final float ARC_LOST_EDGE = 4f;

	/** {@link #ARC_LOST_YAW} for a view {@code tanHalfWide} wide: never past its side less a margin, nor so near that a new line is lost at once. */
	static float arcLostYaw(double tanHalfWide) {
		double half = Math.toDegrees(Math.atan(tanHalfWide));
		return Double.isNaN(half) ? ARC_LOST_YAW : (float) Math.max(ARC_SIDE + ARC_LOST_EDGE, Math.min(ARC_LOST_YAW, half - ARC_LOST_EDGE));
	}

	/** {@link #ARC_LOST_PITCH} for a view {@code fovDeg} tall, the same way: a new line sits up to {@link #ARC_ABOVE_MAX} above where you look. */
	static float arcLostPitch(double fovDeg) {
		return Double.isNaN(fovDeg) ? ARC_LOST_PITCH
				: (float) Math.max(ARC_ABOVE_MAX + ARC_LOST_EDGE, Math.min(ARC_LOST_PITCH, fovDeg / 2 - ARC_LOST_EDGE));
	}

	/** Puts the anchor where its side and height say, for the settings and the view right now. */
	private static void aim(ArcAnchor anchor, SkyLyricsConfig cfg, Camera camera, @Nullable float[] lock, boolean fixed) {
		anchor.fixed = fixed;
		if (fixed) {
			float[] at = ViewLock.target(lock, cfg.direction, camera.yRot(), cfg.height);
			anchor.yaw = at[0] + anchor.side;
			anchor.pitch = at[1] - (anchor.up - (ARC_ABOVE_MIN + ARC_ABOVE_MAX) / 2);
		} else {
			// Where you look, a little above it: looking straight up too, where the pitch runs on past -90 (see
			// FollowAnchor.floatingPitch)
			anchor.yaw = camera.yRot() + anchor.side;
			anchor.pitch = camera.xRot() - anchor.up;
		}
	}

	/** The settings an arc line's spot was worked out from. NaN stands for no pinned view. */
	record ArcKey(Placement placement, SkyLyricsConfig.Direction direction, float height, float lockYaw, float lockPitch) {
		static ArcKey of(Placement placement, SkyLyricsConfig.Direction direction, float height, @Nullable float[] lock) {
			return new ArcKey(placement, direction, height, lock == null ? Float.NaN : lock[0], lock == null ? Float.NaN : lock[1]);
		}
	}

	/**
	 * The pitch the Lines layout sits at when it follows your view: the Height setting as an angle above the horizon
	 * in the sky, and floating a little above your view (half the Height, at most 15 degrees; see
	 * {@link FollowAnchor#floatingPitch}, which the sparkles go by too).
	 */
	static float followPitch(boolean floating, float camPitch, float height) {
		return floating ? FollowAnchor.floatingPitch(camPitch, height) : -height;
	}

	/** Room round the widest row for the bigger current word, a line popping in and the glow, as a share of its half width. */
	static final float REACH_SLACK = 1.2f;
	/** Rows above and below the middle of a line block that its corners are counted out to (the line and its neighbours). */
	static final float REACH_ROWS = 5;

	/**
	 * Half the width of the widest row the lyrics draw this frame, as the tangent of its angle from their middle: the
	 * stacked lines' rows are {@code wrapWidth} text units at most, an Arc line keeps to {@link #FIT_SHARE} of the room
	 * beside where it sits (see {@link #arcRoom}).
	 */
	static float halfWide(boolean arc, float wrapWidth, float angular, double tanHalfWide) {
		double stacked = wrapWidth / 2 * Math.tan(angular * DEG) / ROW_H;
		double arcLine = FIT_SHARE * Math.tan(Math.max(0, Math.atan(tanHalfWide) - ARC_SIDE * DEG));
		double w = arc ? Math.min(arcLine, FIT_SHARE * tanHalfWide) : stacked;
		return Double.isFinite(w) ? (float) w : FIT_SHARE * 4;
	}

	/**
	 * How many times their distance the farthest corner of the lyrics is from the camera: a block {@code halfWide} (see
	 * {@link #halfWide}) to each side with {@link #REACH_SLACK} to spare, and {@link #REACH_ROWS} rows of {@code angular}
	 * degrees above and below. The lyrics are flat, so their corners lie farther away than their middle.
	 */
	static float reach(float halfWide, float angular) {
		double w = REACH_SLACK * halfWide, h = REACH_ROWS * Math.tan(angular * DEG);
		return (float) Math.sqrt(1 + w * w + h * h);
	}

	/**
	 * How far away the lyrics hang with Placement Sky: the Distance setting, within 0.8 of the render distance (a
	 * server's view distance counts), and near enough that their farthest corner ({@code reach}, see {@link #reach}) stays
	 * in front of the painted skies' nearest layer ({@link SkyEffects#paintedNearest}). Past it they would be hidden by
	 * blocks the sky paints over, and with a shader pack by the sky's own depth (see {@link PaintedSkyType}). The default
	 * Distance (64) is kept at render distance 9 and more
	 * (8 for the stacked lines). Never nearer than 8 blocks, unless even that would reach past the sky (render distance 2
	 * with a big Size and a wide view). The Distance slider reads this too.
	 */
	public static float skyDistance(float distance, int renderDistanceChunks, float reach) {
		float wanted = Math.max(8, Math.min(distance, renderDistanceChunks * 16 * 0.8f));
		return Math.min(wanted, SkyEffects.paintedNearest(renderDistanceChunks) / reach);
	}

	/** How wide a row of the stacked lines in the Sky may be, in text units, before {@link #rowWidth} narrows it for the view. */
	static final float SKY_WRAP = 230;

	/**
	 * {@link #reach} of the lyrics in the Sky: an Arc line ({@code arc}) or the stacked lines, at this Size, FOV slider
	 * (vertical, degrees) and window size in pixels, worked out as the render loop does, which uses it to find
	 * {@link #skyDistance}; the Distance slider reads it to show that distance.
	 */
	public static float skyReach(boolean arc, float size, double fovDeg, int width, int height) {
		float angular = rowAngle(true, size);
		double tanHalf = tanHalfWide(fovDeg, width, height);
		float wrapWidth = arc ? SKY_WRAP : rowWidth(SKY_WRAP, angular, tanHalf);
		return reach(halfWide(arc, wrapWidth, angular, tanHalf), angular);
	}

	/**
	 * How far in front of you the lyrics float with Placement Floating: the Distance slider's range (8 to 160) spread
	 * over 4 to 16 blocks, with the default 64 on the same 10.7 blocks as before, so every step moves the lyrics.
	 */
	public static float floatingDistance(float distance) {
		float d = Mth.clamp(distance, 8, 160);
		return d <= 64 ? Mth.lerp((d - 8) / 56f, 4f, 32f / 3f) : Mth.lerp((d - 64) / 96f, 32f / 3f, 16f);
	}

	/**
	 * How much of the line being sung still shows. It is all of it until the line has been over for a moment (the
	 * top bar lets go of it then too), then it fades out over {@link #STALE_FADE_MS}, so the last lyric doesn't
	 * stay lit through the outro or a long gap with no pause marker. Pauses, unsynced lyrics and the time before the first line are left as they are.
	 */
	static float staleFade(Lyrics lyrics, int index, long time) {
		if (!lyrics.synced() || index < 0 || index >= lyrics.lines().size() || lyrics.get(index).isBreak()) {
			return 1;
		}
		return overFade(lyrics, index, time);
	}

	/** 1 until line {@code index} has been over for {@link #STALE_AFTER_MS}, then down to 0 over {@link #STALE_FADE_MS}. */
	private static float overFade(Lyrics lyrics, int index, long time) {
		long late = time - (lyrics.lineEnd(index) + STALE_AFTER_MS);
		return late <= 0 ? 1 : Mth.clamp(1 - late / (float) STALE_FADE_MS, 0, 1);
	}

	/**
	 * How much of line {@code i} of the Lines layout's stack around {@code center} still shows. The line being sung goes
	 * when it has been over for a while, and the lines around it stay, as the next one is still to come. After the
	 * song's last line (words, or the notes of a closing pause) nothing comes: the whole stack goes with it, so the line
	 * before it doesn't stay up through the outro.
	 */
	static float slotFade(Lyrics lyrics, int center, int i, long time) {
		if (lyrics.synced() && center >= 0 && center == lyrics.lines().size() - 1) {
			return overFade(lyrics, center, time);
		}
		return i == center ? staleFade(lyrics, i, time) : 1;
	}

	/** Whether the lyrics were still fading in when the world was last drawn. */
	boolean fadingIn() {
		return fadingIn;
	}

	/** HUD pass: draws what the world pass laid out, projected to where it sits in the sky. */
	public void renderHud(GuiGraphics g, DeltaTracker delta) {
		Guard.run("lyrics on the HUD", () -> drawHud(g, delta));
	}

	private void drawHud(GuiGraphics g, DeltaTracker delta) {
		if (!screenWords.isEmpty()) {
			screenWords.draw(g, Minecraft.getInstance().font);
		}
		Pending frame = pending;
		pending = null;
		if (frame == null) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		SkyLyricsConfig cfg = SkyLyricsConfig.get();
		Draw draw = new Draw(new ScreenCanvas(g, mc.font), mc.font, cfg, rgb(), frame.wrapWidth(), frame.view());
		for (Spot spot : frame.spots()) {
			Vector3f at = ScreenLayer.project(spot.offset(), g.guiWidth(), g.guiHeight());
			if (at == null) {
				continue; // behind you
			}
			if (!LyricsInView.worthDrawing(spot.offset(), 1.2f * frame.wrapWidth() * frame.scale(), 5f * ROW_H * frame.scale())) {
				continue; // well off to the side
			}
			float size = frame.scale() * at.z;
			g.pose().pushMatrix();
			try {
				g.pose().translate(at.x, at.y);
				g.pose().scale(size, size);
				drawSpot(draw, spot, cfg, frame.time(), frame.now());
			} finally {
				draw.canvas.unwind();
				g.pose().popMatrix();
			}
		}
	}

	private void drawContent(Draw draw, SkyLyricsConfig cfg, long time, long now) {
		if (shown.instrumental()) {
			draw.noInk(); // drawn part dim, part sung: halfway to dark it would be the sky's own tone
			draw.line(instrumentalText.get(), 0, 1, visibility, 0.6f, 1, -1, Float.NaN, Float.NaN);
		} else {
			drawLines(draw, cfg, time, now);
		}
	}

	/** Remembers when the line being sung changed, for the animations between lines. */
	private void noteIndex(int index, long now) {
		clock.note(index, now, ANIM_NS);
	}

	private void drawLines(Draw draw, SkyLyricsConfig cfg, long time, long now) {
		int index = shown.indexAt(time);
		noteIndex(index, now);
		// Over by the time the next line comes, however short this one is: cut off half way, the stack hopped and the old line vanished
		float p = changeProgress(now - clock.changedAt(), untilNextMs(shown, index, time), ANIM_NS);
		boolean stepForward = index == clock.previous() + 1;
		// Lines that change places in one spot: the old romaji goes before the new one comes (a stack that moves keeps each with its line)
		Animation animation = Calm.animation(cfg.calmMotion, cfg.animation);
		float romajiOut = romajiChange(animation, stepForward, true, p), romajiIn = romajiChange(animation, stepForward, false, p);

		switch (animation) {
			case RISE -> {
				if (stepForward) {
					arrangement(draw, cfg, index, time, riseShift(p), visibility, 1, now);
				} else {
					crossfade(draw, cfg, index, time, p, now, romajiOut, romajiIn);
				}
			}
			case FADE -> crossfade(draw, cfg, index, time, p, now, romajiOut, romajiIn);
			case POP -> {
				if (p < 1 && clock.previous() != Integer.MIN_VALUE) {
					arrangement(draw, cfg, clock.previous(), time, 0, visibility * Math.max(0, 1 - p * 2.5f), 1, now, romajiOut);
				}
				float pop = Calm.around(0.8f + 0.2f * easeOutBack(p), 1, Calm.motion());
				arrangement(draw, cfg, index, time, 0, visibility * Math.min(1, p * 2f), pop, now, romajiIn);
			}
			case TYPEWRITER -> arrangement(draw, cfg, index, time, 0, visibility, 1, now);
			case SLIDE -> {
				// The old line slides off one side as the new one glides in from the other, the way the song is going
				float side = (index >= clock.previous() ? 1 : -1) * draw.wrapWidth;
				if (p < 1 && clock.previous() != Integer.MIN_VALUE) {
					slid(draw, cfg, clock.previous(), time, -side * slideOut(p), visibility * (1 - easeInOut(p)), now);
				}
				slid(draw, cfg, index, time, side * slideIn(p), visibility * Math.min(1, p * 1.5f), now);
			}
			case WORDS -> {
				// The old line fades away while the new one's words come in one after another
				if (p < 1 && clock.previous() != Integer.MIN_VALUE) {
					arrangement(draw, cfg, clock.previous(), time, 0, visibility * (1 - easeInOut(Math.min(1, p * 1.6f))), 1, now, romajiOut);
				}
				arrangement(draw, cfg, index, time, 0, visibility, 1, now, romajiIn);
			}
		}
	}

	/**
	 * How long until the line after line {@code index} starts, at lyrics time {@code time}: {@link Long#MAX_VALUE} for the
	 * last line (and for no lines at all), which nothing comes after.
	 */
	static long untilNextMs(Lyrics lyrics, int index, long time) {
		LyricLine next = lyrics.get(index + 1);
		return next == null ? Long.MAX_VALUE : Math.max(0, next.timeMs() - time);
	}

	/**
	 * How far through the change-over to the line now being sung the animation is, 0 to 1, {@code sinceNs} after that
	 * line came in, with {@code untilNextMs} to go until the next one (see {@link #untilNextMs}): {@code animNs} long, or
	 * as long as the line lasts if that is shorter. A quick line gets a quicker change-over, so it is over before the next
	 * line comes instead of being cut off half way (the Rise stack hopped, a fading line vanished or flashed back in).
	 * The time to go is in song time and the time since in real time, so at another playback speed it still ends with the
	 * line.
	 */
	static float changeProgress(long sinceNs, long untilNextMs, long animNs) {
		long since = Math.max(0, sinceNs);
		long length = animNs;
		if (untilNextMs < animNs / 1_000_000L) {
			length = Math.max(1, Math.min(animNs, untilNextMs * 1_000_000L + since));
		}
		return Mth.clamp(since / (float) length, 0, 1);
	}

	/** How many slots down the Rise animation's stack still is, {@code p} into the change (see {@link #changeProgress}). */
	static float riseShift(float p) {
		return 1 - easeInOut(Mth.clamp(p, 0, 1));
	}

	/** A beat after the old line starts fading, the first word of the Words animation starts coming in. */
	static final float WORDS_BEAT = 0.06f;

	/** The time between one word of the Words animation starting to come in and the next, for a line of {@code words} words. */
	static float wordStagger(int words) {
		return Math.min(WORD_STAGGER, 0.7f / Math.max(1, words));
	}

	/** Seconds the Words animation takes to bring in all of a line of {@code words} words, the last one's fade included. */
	static float wordsReveal(int words) {
		return WORDS_BEAT + wordStagger(words) * Math.max(0, words - 1) + WORD_FADE;
	}

	/**
	 * The Words animation's clock for a line of {@code words} words, {@code since} seconds after it came in, that lasts
	 * {@code lineSeconds} (infinite for the last line): seconds into bringing in its words, from the first word's start. A
	 * line too short for its words gets them quicker, all in a moment before the next line comes, since the line it
	 * leaves is drawn whole: the words not in yet flashed in as it faded.
	 */
	static float wordsClock(float since, int words, float lineSeconds) {
		return paced(since, wordsReveal(words), lineSeconds) - WORDS_BEAT;
	}

	/**
	 * {@code since} seconds into a line that lasts {@code lineSeconds} (infinite for the last line), sped up when bringing
	 * in its words takes {@code reveal} seconds, more than the line has: then they are all in a moment before it ends, so
	 * the last frame before the next line has them too.
	 */
	static float paced(float since, float reveal, float lineSeconds) {
		if (!Float.isFinite(lineSeconds)) {
			return since;
		}
		float room = Math.max(lineSeconds * 0.5f, lineSeconds - WORDS_SLACK);
		return since * Math.max(1, reveal / Math.max(1e-3f, room));
	}

	/** How long before the next line a quick line's words are all in, at most half the line (see {@link #paced}). */
	static final float WORDS_SLACK = 0.05f;

	/** Seconds the Arc layout takes to bring in all {@code words} of a line without word timing (Karaoke off, plain lyrics). */
	static float arcReveal(int words) {
		return WORD_STAGGER * Math.max(0, words - 1) + ARC_WORD_FADE_MS / 1000f;
	}

	/** How far in word {@code word} of an Arc line without word timing is, {@code since} seconds (see {@link #paced}) into it. */
	static float arcUntimedShown(float since, int word) {
		return Mth.clamp((since - word * WORD_STAGGER) * 1000f / ARC_WORD_FADE_MS, 0, 1);
	}

	/** How far in word {@code word} (0 for the first) of a line of {@code words} words is, at {@code wordsT} of {@link #wordsClock}. */
	static float wordShown(float wordsT, int word, int words) {
		return Mth.clamp((wordsT - word * wordStagger(words)) / WORD_FADE, 0, 1);
	}

	private void slid(Draw draw, SkyLyricsConfig cfg, int center, long time, float x, float alpha, long now) {
		draw.canvas.push(x, 0, 1, 0);
		arrangement(draw, cfg, center, time, 0, alpha, 1, now);
		draw.canvas.pop();
	}

	/** How far off to the side a sliding line still is, as a share of the line width, {@code p} into the change. */
	static float slideIn(float p) {
		return SLIDE_PART * (1 - easeOutCubic(Mth.clamp(p, 0, 1)));
	}

	/** How far the old line has slid away, as a share of the line width. */
	static float slideOut(float p) {
		return SLIDE_PART * easeInOut(Mth.clamp(p, 0, 1));
	}

	private void crossfade(Draw draw, SkyLyricsConfig cfg, int index, long time, float p, long now, float romajiOut, float romajiIn) {
		float e = easeInOut(p);
		if (p < 1 && clock.previous() != Integer.MIN_VALUE) {
			arrangement(draw, cfg, clock.previous(), time, 0, visibility * (1 - e), 1, now, romajiOut);
		}
		arrangement(draw, cfg, index, time, 0, visibility * e, 1, now, romajiIn);
	}

	/**
	 * Draws the line at {@code center} plus its neighbours. {@code shift} slides everything down by
	 * that many slots (1 = the previous layout, 0 = settled), which makes the scrolling animation.
	 */
	private void arrangement(Draw draw, SkyLyricsConfig cfg, int center, long time, float shift, float alpha, float popScale, long now) {
		arrangement(draw, cfg, center, time, shift, alpha, popScale, now, 1);
	}

	/** {@link #arrangement} with the romaji under the line at {@code romajiShare} of its fade (see {@link #romajiChange}). */
	private void arrangement(Draw draw, SkyLyricsConfig cfg, int center, long time, float shift, float alpha, float popScale, long now,
			float romajiShare) {
		if (alpha <= 0.01f) {
			return;
		}
		// through: how far the singing is through the line, 0 to 1, for a line too tall for the view to scroll by
		// sungCps: how many of the text's code points the karaoke fill may light (-1: all of them)
		record Item(String text, float r, float scale, float alpha, float highlight, float sung, float through, int maxChars, float wordsT,
				float flareT, String romaji, int sungCps) {
		}
		List<Item> items = new ArrayList<>();
		for (int i = center - 2; i <= center + 2; i++) {
			float r = (i - center) + shift;
			if (r <= -2 || r >= 2) {
				continue;
			}
			float a = slotAlpha(cfg, r);
			if (a <= 0.01f || !hasSlot(shown, i)) {
				continue;
			}
			String text;
			String romaji = "";
			float sung;
			float through = i < center ? 1 : 0;
			int sungCps = -1;
			if (i < 0) {
				// Before the first line: little notes that fill up until the singing starts. A wait too short for them
				// keeps its place all the same, so the first line waits below it and rises from there
				long first = shown.get(0).timeMs();
				text = DOTS;
				sung = Mth.clamp(time / (float) Math.max(1, first), 0, 1);
				if (!introNotes(first)) {
					a = 0;
				}
			} else {
				LyricLine line = shown.get(i);
				if (line.isBreak()) {
					text = DOTS;
					long end = shown.endOf(i, line.timeMs() + 4000);
					sung = Mth.clamp((time - line.timeMs()) / (float) Math.max(1, end - line.timeMs()), 0, 1);
				} else {
					//? if >=26.1 {
					/*text = cfg.uppercase ? capitals(i, line.drawString()) : line.drawString();
					*///?} else {
					text = cfg.uppercase ? capitals(i, line.text()) : line.text();
					//?}
					if (romajiShown(cfg, line)) {
						romaji = line.latin();
					}
					if (i < center || i == center && (!cfg.karaoke || !shown.synced())) {
						sung = i == center || i < center ? 1 : 0;
					} else if (i == center) {
						sung = linesSung(shown, i, time);
					} else {
						sung = 0;
					}
					if (i == center) {
						// The singing's place even without the karaoke fill, which lights the whole line at once
						through = Mth.clamp(linesSung(shown, i, time), 0, 1);
					}
					if (cfg.karaoke && shown.synced()) {
						// The fill lights only what is sung: a joined line's translation stays unlit
						sungCps = sungCodePoints(line);
					}
				}
			}
			float highlight = Mth.clamp(1 - Math.abs(r), 0, 1);
			float scale = Mth.lerp(highlight, SECONDARY, 1f) * (i == center ? popScale : 1);
			int maxChars = -1;
			Animation animation = Calm.animation(cfg.calmMotion, cfg.animation);
			if (animation == Animation.TYPEWRITER && i == center && clock.last() == center) {
				// How far the singing has got through the line (synced words only; breaks and the wait before the first line have none)
				int letters = text.codePointCount(0, text.length());
				float singing = i >= 0 && !shown.get(i).isBreak() && shown.synced()
						? linesSung(shown, i, time) * Math.min(letters, sungCodePoints(shown.get(i))) / Math.max(1, letters) : 0;
				maxChars = typedChars(now - clock.changedAt(), singing, letters);
			}
			float wordsT = Float.NaN, flareT = Float.NaN;
			if (i == center && clock.last() == center && clock.previous() != Integer.MIN_VALUE) {
				long sinceNs = now - clock.changedAt();
				float since = sinceNs / 1e9f;
				// A quick line brings its words in quicker, so they are all in before it leaves (it leaves drawn whole)
				float lineSeconds = Float.POSITIVE_INFINITY;
				int words = 0;
				if (animation == Animation.WORDS) {
					long until = untilNextMs(shown, i, time);
					lineSeconds = until == Long.MAX_VALUE ? Float.POSITIVE_INFINITY : until / 1e3f + since;
					words = draw.info(text, draw.rows(text)).words;
					wordsT = wordsClock(since, words, lineSeconds); // a beat after the old line starts fading
				}
				if (cfg.pulse) {
					// The flash follows the flash clock (at most three starts a second) and is left out when flashes are hidden
					float flash = Calm.flashSince(Calm.hideFlashes(), clock.flashSince(now));
					// Each word flares as it comes in, at the same pace
					flareT = animation == Animation.WORDS ? wordsClock(flash, words, lineSeconds) : flash;
				}
			}
			float stale = slotFade(shown, center, i, time);
			items.add(new Item(text, r, scale, a * alpha * stale, highlight, sung, through, maxChars, wordsT, flareT, highlight > 0.02f ? romaji : "", sungCps));
		}
		if (items.isEmpty()) {
			return;
		}

		float[] rs = new float[items.size()], heights = new float[items.size()], leans = new float[items.size()];
		// The room each line's romaji takes under it (0 for most), and its rows; kept apart from the line's own height
		float[] extras = new float[items.size()];
		@Nullable List<List<String>> romajiRows = null;
		for (int k = 0; k < items.size(); k++) {
			Item it = items.get(k);
			rs[k] = it.r;
			List<String> rows = draw.rows(it.text);
			heights[k] = rows.size() * ROW_H * it.scale;
			if (heights[k] > draw.view) {
				// Taller than the view: scroll to the words being sung
				LineInfo info = draw.info(it.text, rows);
				leans[k] = linesLean(info.starts, info.total, it.through, ROW_H * it.scale, draw.view);
			} else if (!it.romaji.isEmpty()) {
				// It grows in as the line comes to the middle, and takes its room, so the lines near it move aside; a line
				// too tall to leave room for it in the view goes without
				List<String> rr = draw.romajiRows(it.romaji);
				float extra = romajiExtra(rr.size(), it.scale, it.highlight);
				if (extra > 0 && heights[k] + extra <= draw.view) {
					if (romajiRows == null) {
						romajiRows = new ArrayList<>(java.util.Collections.nCopies(items.size(), List.<String>of()));
					}
					romajiRows.set(k, rr);
					extras[k] = extra;
					heights[k] += extra;
					leans[k] = -extra / 2; // the line stays where it always sat; the romaji hangs below it
				}
			}
		}
		float[] ys = stack(rs, heights, leans);
		for (int k = 0; k < items.size(); k++) {
			Item it = items.get(k);
			draw.line(it.text, null, ys[k] - extras[k] / 2, it.scale, it.alpha, it.highlight, it.sung, it.maxChars, it.wordsT, it.flareT, it.sungCps);
			if (extras[k] > 0 && romajiRows != null) {
				// Smaller and dimmer than the line, in the line's colour, filling as the line is sung
				List<String> rr = romajiRows.get(k);
				float scale = it.scale * ROMAJI_SCALE * Math.min(1, it.highlight);
				float height = rr.size() * ROW_H * scale;
				draw.line(it.romaji, rr, romajiCentre(ys[k], heights[k], height), scale, it.alpha * ROMAJI_ALPHA * Math.min(1, it.highlight) * romajiShare,
						it.highlight, it.sung, -1, Float.NaN, Float.NaN);
			}
		}
	}

	/** Type animation: one letter is typed this often. */
	static final long TYPE_NS = 28_000_000L;

	/**
	 * Type animation: how many letters of a line {@code total} code points long are typed {@code sinceNs} after it came
	 * in, with the singing {@code singing} of the way through it (0 to 1, 0 when the words have no timing). One letter
	 * every {@link #TYPE_NS}, but never behind the singing: a line sung faster than it types keeps up with the words, so
	 * it is all there by the time it is sung, and one joined halfway shows what has been sung already.
	 */
	static int typedChars(long sinceNs, float singing, int total) {
		int typed = (int) Math.min(Integer.MAX_VALUE, Math.max(0, sinceNs) / TYPE_NS);
		return Math.max(typed, (int) Math.ceil(Mth.clamp(singing, 0, 1) * total));
	}

	/** The wait before the first line shows its little notes only when it is at least this long. */
	static final long INTRO_NOTES_MS = 2500;

	/** Whether the wait before a first line at {@code firstMs} shows the little notes that fill up until the singing starts. */
	static boolean introNotes(long firstMs) {
		return firstMs >= INTRO_NOTES_MS;
	}

	/** The romaji line is this much the size of the line it sits under (Lines), or of an Arc word (Arc), and this dim next to it. */
	static final float ROMAJI_SCALE = 0.6f, ARC_ROMAJI_SCALE = 0.55f, ROMAJI_ALPHA = 0.75f;
	/** Air between a Lines line and its romaji, and between the lowest word of an Arc line and its romaji (own units, before scaling). */
	private static final float ROMAJI_PAD = 1.5f, ARC_ROMAJI_PAD = 2f;
	/** How far below its middle a row of an Arc group reaches, with room for letters that hang under the line. */
	private static final float ARC_HALF_ROW = 5f;

	/** Whether the small romaji line is drawn for {@code line}: the setting is on, the line has some, and the layout is Lines or Arc (World is unchanged). */
	static boolean romajiShown(SkyLyricsConfig cfg, LyricLine line) {
		return cfg.showRomaji && cfg.layout != Layout.WORLD && !line.isBreak() && !line.latin().isEmpty();
	}

	/**
	 * The room a Lines line's romaji takes under it: {@code rows} rows of small text and a little air, at the line's
	 * {@code scale}, of which only {@code share} (0 to 1, how far the line is at the middle) is there yet, so the
	 * neighbours move aside as it grows in and never meet it.
	 */
	static float romajiExtra(int rows, float scale, float share) {
		if (rows <= 0 || !(share > 0)) {
			return 0;
		}
		float s = Math.min(1, share);
		return (rows * ROW_H * ROMAJI_SCALE + ROMAJI_PAD) * scale * s;
	}

	/** Whether the old line and the new one of a change share a spot (the old fades where the new comes in), so their romaji would be drawn on top of each other. */
	static boolean changeOverlaps(Animation animation, boolean stepForward) {
		return switch (animation) {
			case WORDS, FADE, POP -> true;
			case RISE -> !stepForward;
			case SLIDE, TYPEWRITER -> false;
		};
	}

	/** The share of a change (see {@link #changeProgress}) in which the old line's romaji fades out, and then the new one's fades in. */
	private static final float ROMAJI_SWAP = 0.4f;

	/**
	 * How much of a line's romaji shows {@code p} into a change of line, as a share of its own fade (1 = as it is once settled).
	 * Where the old line and the new one share a spot ({@link #changeOverlaps}), the old romaji is fully out before the new one
	 * starts in, so the two small lines are never on top of each other (the lines above them are the ordinary crossfade).
	 * {@code leaving} is for the old line's romaji.
	 */
	static float romajiChange(Animation animation, boolean stepForward, boolean leaving, float p) {
		if (!changeOverlaps(animation, stepForward)) {
			return 1;
		}
		return leaving ? Mth.clamp(1 - p / ROMAJI_SWAP, 0, 1) : Mth.clamp((p - ROMAJI_SWAP) / ROMAJI_SWAP, 0, 1);
	}

	/** Where the middle of a romaji {@code height} tall goes in a line's box of {@code boxHeight} centred at {@code boxCentre}: at its foot. */
	static float romajiCentre(float boxCentre, float boxHeight, float height) {
		return boxCentre + boxHeight / 2 - height / 2;
	}

	/**
	 * Where the middle of {@code rows} rows of romaji goes under an Arc line, in the line's units: below the lowest edge of
	 * any of its groups (turned and sized as they are, {@code space} between their words), with a little air.
	 */
	static float arcRomajiCentre(List<ArcLayout.Group> groups, float[] widths, float space, int rows) {
		float bottom = -Float.MAX_VALUE;
		for (ArcLayout.Group g : groups) {
			float half = ArcLayout.width(widths, g.from(), g.to(), space) * g.scale() / 2;
			bottom = Math.max(bottom, g.y() + ARC_HALF_ROW * g.scale() + half * Math.abs(Mth.sin(g.angle() * DEG)));
		}
		return bottom + ARC_ROMAJI_PAD + rows * ROW_H * ARC_ROMAJI_SCALE / 2;
	}

	/**
	 * Whether line {@code i} has a place in the Lines layout's stack: a line of the song, or the wait before the first
	 * line (-1). The wait keeps its place even when it is too short for the notes, so the first line waits below it in
	 * the next line's place, not where the line being sung goes (Rise took it from there down a slot and back up).
	 */
	static boolean hasSlot(Lyrics lyrics, int i) {
		if (i >= 0) {
			return i < lyrics.lines().size();
		}
		return i == -1 && !lyrics.isEmpty();
	}

	/**
	 * Where the middle of each line of the stack sits, relative to the anchor: the lines {@code r} slots from the line
	 * being sung (top to bottom, in order) and {@code heights} tall are stacked with a gap between them, and the stack is
	 * moved so the point r = 0 sits at the anchor.
	 */
	static float[] stack(float[] r, float[] heights) {
		return stack(r, heights, new float[r.length]);
	}

	/**
	 * {@link #stack(float[], float[])} looking at each line {@code lean[k]} below its middle instead of at its middle (see
	 * {@link #linesLean}): the stack is placed so the spot is there, and between two lines the look slides from one's
	 * place to the other's as the stack scrolls.
	 */
	static float[] stack(float[] r, float[] heights, float[] lean) {
		int n = r.length;
		float[] centers = new float[n];
		float y = 0;
		for (int k = 0; k < n; k++) {
			centers[k] = y + heights[k] / 2;
			y += heights[k] + GAP;
		}
		// Where each line is looked at: its middle, moved by its lean
		float look0 = centers[0] + lean[0];
		float focus = look0 - r[0] * (n > 1 ? centers[1] + lean[1] - look0 : 0);
		for (int k = 0; k + 1 < n; k++) {
			float r0 = r[k], r1 = r[k + 1];
			float at0 = centers[k] + lean[k], at1 = centers[k + 1] + lean[k + 1];
			if (r0 <= 0 && r1 >= 0) {
				focus = Mth.lerp(-r0 / (r1 - r0), at0, at1);
				break;
			}
			if (k + 2 == n) {
				focus = at1 - r1 * (at1 - at0);
			}
		}
		for (int k = 0; k < n; k++) {
			centers[k] -= focus;
		}
		return centers;
	}

	/**
	 * How far below its middle a Lines line is looked at (see {@link #stack(float[], float[], float[])}), so that a line
	 * taller than the view ({@code view} units, see {@link #linesView}) scrolls to the words being sung, as a tall Arc line
	 * does: 0 for a line that fits, which stays centred as always. A tall one starts with its top row at the top of the
	 * view, then keeps the row being sung at the spot, sliding along with the singing ({@code through}, 0 to 1 of the way
	 * through the line), and ends with its bottom row at the bottom of the view. {@code starts} are where its rows start
	 * among its {@code total} letters, and {@code rowH} is one row's height.
	 */
	static float linesLean(int[] starts, int total, float through, float rowH, float view) {
		int rows = starts.length;
		float height = rows * rowH;
		// Less than a row of room: the spot is at the screen's edge, where no scroll brings the words in, so it stays as it was
		if (rows == 0 || !(height > view) || !(view >= rowH)) {
			return 0;
		}
		float sung = Mth.clamp(through, 0, 1) * total;
		int row = 0;
		while (row + 1 < rows && starts[row + 1] <= sung) {
			row++;
		}
		int end = row + 1 < rows ? starts[row + 1] : total;
		float into = Mth.clamp((sung - starts[row]) / Math.max(1, end - starts[row]), 0, 1);
		float most = (height - view) / 2;
		return Mth.clamp((row + into + 0.5f) * rowH - height / 2, -most, most);
	}

	/**
	 * How tall the view is where the Lines layout's line sits, in its own units, for {@link #linesLean}: the screen's height
	 * at a row {@link #rowAngle} tall, kept to {@link #FIT_SHARE} of it like the rows' width. Floating, the spot is
	 * {@code above} degrees above (or below) the crosshair, so the room on its short side counts twice; in the sky you look
	 * at the lines themselves. {@code fovDeg} is the FOV slider (vertical).
	 */
	static float linesView(boolean sky, float size, double fovDeg, float above) {
		double unit = Math.tan(rowAngle(sky, size) * DEG) / ROW_H;
		double view = 2 * FIT_SHARE * Math.tan(Math.max(0, fovDeg / 2 - Math.abs(above)) * DEG) / unit;
		return Double.isNaN(view) ? Float.POSITIVE_INFINITY : (float) view;
	}

	static float slotAlpha(SkyLyricsConfig cfg, float r) {
		float prev = cfg.showPrevious ? 0.5f : 0;
		float next = cfg.showNext ? 0.42f : 0;
		if (r <= -1) return prev * (2 + r);
		if (r < 0) return Mth.lerp(r + 1, prev, 1);
		if (r <= 1) return Mth.lerp(r, 1, next);
		return next * (2 - r);
	}

	/** One frame's worth of drawing settings. */
	/** Where the text ends up: in the world, or over the finished screen. */
	interface Canvas {
		/** Moves to (x, y), turns by {@code angle} degrees (clockwise on screen) and scales. */
		void push(float x, float y, float scale, float angle);

		void pop();

		/** Pops whatever a failed draw left pushed, so the pose is back where it was. */
		default void unwind() {
		}

		/**
		 * Copies with a higher {@code behind} sit a hair further back than the real text (0), so glow and depth
		 * layers never flicker through it in the world.
		 */
		void letters(float x, float y, FormattedCharSequence seq, boolean shadow, int argb, int behind);
	}

	private record WorldCanvas(SubmitNodeCollector out, PoseStack pose, Font.DisplayMode mode) implements Canvas {
		@Override
		public void push(float x, float y, float scale, float angle) {
			pose.pushPose();
			pose.translate(x, y, 0);
			if (angle != 0) {
				// The text space has y pointing down, so a positive turn about z is clockwise on screen
				pose.mulPose(new Quaternionf().rotationZ(angle * DEG));
			}
			pose.scale(scale, scale, scale);
		}

		@Override
		public void pop() {
			pose.popPose();
		}

		@Override
		public void letters(float x, float y, FormattedCharSequence seq, boolean shadow, int argb, int behind) {
			if (behind > 0) {
				pose.pushPose();
				pose.translate(0, 0, -LAYER_STEP * behind);
			}
			//? if >=26.1 {
			/*out.submitText(pose, x, y, seq, shadow, mode, LightCoordsUtil.FULL_BRIGHT, argb, 0, 0);
			*///?} else {
			out.submitText(pose, x, y, seq, shadow, mode, LightTexture.FULL_BRIGHT, argb, 0, 0);
			//?}
			if (behind > 0) {
				pose.popPose();
			}
		}
	}

	private record ScreenCanvas(GuiGraphics g, Font font, int[] depth) implements Canvas {
		ScreenCanvas(GuiGraphics g, Font font) {
			this(g, font, new int[1]);
		}

		@Override
		public void unwind() {
			while (depth[0] > 0) {
				depth[0]--;
				g.pose().popMatrix();
			}
		}

		@Override
		public void push(float x, float y, float scale, float angle) {
			depth[0]++;
			g.pose().pushMatrix();
			g.pose().translate(x, y);
			if (angle != 0) {
				g.pose().rotate(angle * DEG); // y points down here too, so positive is clockwise
			}
			g.pose().scale(scale, scale);
		}

		@Override
		public void pop() {
			depth[0]--;
			g.pose().popMatrix();
		}

		@Override
		public void letters(float x, float y, FormattedCharSequence seq, boolean shadow, int argb, int behind) {
			g.pose().pushMatrix();
			try {
				g.pose().translate(x, y);
				g.drawString(font, seq, 0, 0, argb, shadow);
			} finally {
				g.pose().popMatrix();
			}
		}
	}

	/** The Style a run of a row was last drawn in, its colour and its letters' fill (one per run: the game walks it later). */
	private static final class LastStyle {
		@Nullable Style style;
		int color;
		float fill = Float.NaN;
	}

	/**
	 * Styles of one base in many colours, each built once. The depth copies share one colour and the face colour repeats
	 * from word to word and frame to frame, so most words find theirs here. Two-tone gives every letter of a line its own
	 * colour and its glow another, so this holds a few whole lines of them, found by colour. Render thread only.
	 */
	static final class ColorStyles {
		/** Slots (a power of two): a long sung line and its two neighbours in Two-tone ask for about 250 colours. */
		private static final int SIZE = 1024;
		/** Kept under three quarters full, so a lookup finds its colour or an empty slot within a few steps. */
		private static final int MOST = SIZE * 3 / 4;
		private Style base;
		private final int[] rgbs = new int[SIZE];
		private final Style[] styles = new Style[SIZE];
		private int count;
		/** How many Styles were asked for and how many had to be built (for the tests). */
		int asked, made;

		Style of(Style base, int rgb) {
			asked++;
			if (base != this.base) {
				this.base = base;
				clear();
			}
			int i = slot(rgb);
			for (Style found; (found = styles[i]) != null; i = (i + 1) & (SIZE - 1)) {
				if (rgbs[i] == rgb) {
					return found;
				}
			}
			Style made = base.withColor(rgb);
			this.made++;
			if (count == MOST) {
				// Full of colours gone by (a line being sung makes new ones as it fills): start again, as this lives as long as the game
				clear();
				i = slot(rgb);
			}
			rgbs[i] = rgb;
			styles[i] = made;
			count++;
			return made;
		}

		private static int slot(int rgb) {
			return (rgb * 0x9E3779B9) >>> (32 - Integer.numberOfTrailingZeros(SIZE));
		}

		private void clear() {
			Arrays.fill(styles, null);
			count = 0;
		}
	}

	/**
	 * Line {@code index} of the shown song ({@code raw}, its text) in capitals, for All caps. Made once per line while the
	 * song shows: the rows and the arc ask for every line in view every frame, and building it each time made a few
	 * hundred bytes per line per frame. Kept for the shown song's lines only, dropped with it.
	 */
	private String capitals(int index, String raw) {
		if (capsOf != shown) {
			capsOf = shown;
			int n = shown.lines().size();
			capsFrom = new String[n];
			caps = new String[n];
		}
		if (index < 0 || index >= caps.length) {
			return WorldWords.capitals(raw);
		}
		if (capsFrom[index] != raw) {
			capsFrom[index] = raw;
			caps[index] = WorldWords.capitals(raw);
		}
		return caps[index];
	}

	private final class Draw {
		final Canvas canvas;
		final Font font;
		final SkyLyricsConfig cfg;
		final int color;
		final float wrapWidth;
		/** How tall the view is where the Lines layout sits (see {@link #linesView}); a taller line scrolls. */
		final float view;
		final Style base;
		Draw(Canvas canvas, Font font, SkyLyricsConfig cfg, int color, float wrapWidth, float view) {
			this.canvas = canvas;
			this.font = font;
			this.cfg = cfg;
			this.color = color;
			this.wrapWidth = wrapWidth;
			this.view = view;
			this.base = LyricsFont.sky(cfg);
			float blend = noonBlend(daylight, skyView);
			float dark = blend > 0 ? lookInk(cfg) : 0;
			this.noon = dark > 0 ? blend : 0;
			this.ink = blend * dark;
			this.glowDay = glowDay(daylight, skyView);
		}

		/**
		 * How much of the day's dark glow this frame has ({@link LyricsRenderer#glowDay(float, float)}).
		 */
		private float glowDay;

		/** Glow as under the open sky: the title screen has no roof, and its dark glow reads on any backdrop. */
		void openSky() {
			glowDay = daylight;
		}

		/** How far into the noon darkening this frame is (0 for looks without it), and how far toward black the words go. */
		private float noon, ink;

		/** Draw the words in their own colours whatever the time of day. */
		void noInk() {
			noon = 0;
			ink = 0;
		}

		// Looked up with get and put, not computeIfAbsent: its lambda captures, so it would be built on every hit too

		List<String> rows(String text) {
			List<String> rows = wrapCache.get(text);
			if (rows == null) {
				rows = wrap(font, base, text, wrapWidth);
				wrapCache.put(text, rows);
			}
			return rows;
		}

		/** The rows of a line's romaji, wrapped as wide as the line's own rows are once it is drawn at {@link #ROMAJI_SCALE}. */
		List<String> romajiRows(String text) {
			List<String> rows = romajiRowCache.get(text);
			if (rows == null) {
				rows = wrap(font, base, text, wrapWidth / ROMAJI_SCALE);
				romajiRowCache.put(text, rows);
			}
			return rows;
		}

		float[] offsets(String row, Display d, boolean rtl) {
			// The same row is laid out differently by line direction (and apart from the default Display.of(row)), so it is part of the key
			Map<String, float[]> cache = rtl ? offsetCacheRtl : offsetCache;
			float[] at = cache.get(row);
			if (at == null) {
				at = new float[d.cps.length + 1];
				for (int v = 1; v <= d.cps.length; v++) {
					at[v] = LyricsFont.width(font, base, new String(d.cps, 0, v));
				}
				cache.put(row, at);
			}
			return at;
		}

		LineInfo info(String text, List<String> rows) {
			LineInfo info = infoCache.get(text);
			if (info == null) {
				info = LineInfo.of(text, rows);
				infoCache.put(text, info);
			}
			return info;
		}

		LineInfo romajiInfo(String text, List<String> rows) {
			LineInfo info = romajiInfoCache.get(text);
			if (info == null) {
				info = LineInfo.of(text, rows);
				romajiInfoCache.put(text, info);
			}
			return info;
		}

		/**
		 * How much bigger each character is drawn (1 = normal): the word being sung swells, then settles. A word that starts at
		 * or past {@code sungLimit} (a joined line's translation) is never sung, so never swells.
		 */
		float @Nullable [] growth(String row, Display d, int charIndex, float sungChars, float highlight, int sungLimit) {
			int n = d.cps.length;
			int[] rank = wordRanks(row);
			int[][] bounds = wordBounds(row);
			int[] first = bounds[0], last = bounds[1];
			int words = first.length;
			if (words == 0) {
				return null;
			}
			float[] byWord = new float[words];
			boolean any = false;
			for (int w = 0; w < words; w++) {
				float start = charIndex + first[w], end = charIndex + last[w] + 1;
				byWord[w] = start >= sungLimit ? 1 : wordGrowth(sungChars, start, end, highlight);
				any |= byWord[w] > 1.001f;
			}
			if (!any) {
				return null;
			}
			float[] grow = new float[n];
			for (int v = 0; v < n; v++) {
				grow[v] = d.cps[v] == ' ' ? 1 : byWord[rank[d.logical[v]]];
			}
			return grow;
		}

		/** The text {@link #word} draws for a word, left to right: what its width is measured on. */
		static String drawn(String word, boolean rtl) {
			int[] cps = Display.of(word, rtl).cps();
			return new String(cps, 0, cps.length);
		}

		/** Cuts a line into words and places them for the arc layout; its first {@code sungCps} code points are sung. */
		ArcText arcText(int index, String text, int sungCps) {
			ArcWords split = arcWords(text);
			List<String> words = split.words();
			int[] cps = text.codePoints().toArray();
			int n = words.size();
			float[] widths = new float[n];
			boolean[] pause = new boolean[n];
			boolean[] part = new boolean[n];
			int[] firstChar = new int[n];
			boolean rtl = WorldWords.rightToLeft(text);
			List<TopBarWords.Piece> pieces = new ArrayList<>(n);
			for (int w = 0; w < n; w++) {
				String word = words.get(w);
				// Measured as drawn: the shaped, mirrored letters, which can be a different width than the word as written
				widths[w] = LyricsFont.width(font, base, drawn(word, rtl));
				pause[w] = endsWithPause(word);
				part[w] = word.equals("/"); // between a line and its translation (LrcParser.joinSameStamp)
				firstChar[w] = split.first()[w];
				pieces.add(new TopBarWords.Piece(word, w == 0 || split.tight() == null || !split.tight()[w - 1]));
			}
			float space = LyricsFont.width(font, base, " ");
			// Cut into more rows when the usual ones would run off the sides of the view
			List<ArcLayout.Group> groups = ArcLayout.layout(cfg.arcSplitLong, widths, pause, part, split.tight(), space,
					ArcLayout.seed(index, text), TopBarWords.visualRanks(pieces), arcFitRoom);
			return new ArcText(words.toArray(String[]::new), widths, firstChar, phraseEnds(split.tight(), pause), Math.max(1, Math.min(sungCps, cps.length)), groups, rtl, space);
		}

		/**
		 * One line of the arc layout. Words appear one at a time as they're sung, fading in as they rise a little;
		 * once sung they hold still until the whole line leaves together, fading as it drifts up.
		 */
		void arcLine(ArcShot shot, long time, long now) {
			int index = shot.index();
			LyricLine line = shown.get(index);
			//? if >=26.1 {
			/*String text = cfg.uppercase ? capitals(index, line.drawString()) : line.drawString();
			*///?} else {
			String text = cfg.uppercase ? capitals(index, line.text()) : line.text();
			//?}
			// Looked up by text, then by line number: no key string is built per frame
			List<ArcSlot> slots = arcCache.computeIfAbsent(text, k -> new ArrayList<>(1));
			ArcText arc = null;
			for (int i = 0; i < slots.size(); i++) {
				if (slots.get(i).index() == index) {
					arc = slots.get(i).arc();
					break;
				}
			}
			if (arc == null) {
				arc = arcText(index, text, sungCodePoints(line));
				slots.add(new ArcSlot(index, arc));
			}
			boolean leaving = shot.leave() >= 0;
			float drift = Calm.drift();
			float leave = leaving ? shot.leave() : 0;
			float alpha = visibility * cfg.opacity * (1 - leave) * shot.arrive() * (leaving ? 1 : staleFade(shown, index, time));
			if (alpha <= 0.01f) {
				return;
			}
			// Without word timing (karaoke off, plain lyrics) the words come in one after another as the line starts
			boolean timed = cfg.karaoke && shown.synced();
			long start = line.timeMs(), end = shown.sungEnd(index), last = shown.lineEnd(index);
			long sungAt = time - LEAD_MS - ARC_WORD_DELAY_MS;
			float since = (now - clock.changedAt()) / 1e9f;
			int dark = depthDark(color, daylight), light = depthLight(color);
			int words = arc.words().length;
			if (!leaving && !timed) {
				// A quick line brings its words in quicker, so they are all in before it leaves (it leaves drawn whole)
				long until = untilNextMs(shown, index, time);
				since = paced(since, arcReveal(words), until == Long.MAX_VALUE ? Float.POSITIVE_INFINITY : until / 1e3f + since);
			}
			boolean rtl = arc.rtl();
			// The one word after those already sung, shown faintly ahead of its time
			int nextWord = -1;
			if (!leaving && timed) {
				for (int w = 0; w < words; w++) {
					if (wordAt(arc, w, shown, index, start, last) > sungAt) {
						nextWord = w;
						break;
					}
				}
			}

			// A giant line has hundreds of rows, nearly all far outside the view: leave those out
			float angular = (cfg.placement == Placement.SKY ? 3.4f : 2.6f) * cfg.size;
			float reach = ArcLayout.reach(ARC_SIZE * (float) Math.tan(angular * DEG) / ROW_H);
			canvas.push(0, -ARC_LEAVE_RISE * drift * easeOutCubic(leave), ARC_SIZE, 0);
			// A line of hundreds of words is many rows tall and comes out from its top row: scroll it to the words being sung
			float sungWord = 0;
			if (leaving) {
				sungWord = words - 1;
			} else if (timed) {
				int w = 0;
				for (int i = 0; i < words && wordAt(arc, i, shown, index, start, last) <= sungAt; i++) {
					w = i;
				}
				long at = wordAt(arc, w, shown, index, start, last);
				long next = w + 1 < words ? wordAt(arc, w + 1, shown, index, start, last) : end;
				sungWord = w + Mth.clamp((sungAt - at) / (float) Math.max(1, next - at), 0, 1);
			} else {
				sungWord = Math.min(words - 1, since / WORD_STAGGER);
			}
			float focus = ArcLayout.focus(arc.groups(), sungWord, arcViewTall);
			for (ArcLayout.Group g : arc.groups()) {
				if (!ArcLayout.worthDrawing(g, reach, focus)) {
					continue;
				}
				canvas.push(g.x(), g.y() - focus, g.scale(), g.angle());
				for (int w = g.from(); w < g.to(); w++) {
					float e = 1, current = 0, ahead = 0;
					if (leaving && timed) {
						// A word not out yet comes in over a moment as the line fades, instead of popping up in full
						e = leaveReveal(Mth.clamp((sungAt - wordAt(arc, w, shown, index, start, last)) / (float) ARC_WORD_FADE_MS, 0, 1), leave);
					} else if (!leaving && timed) {
						long at = wordAt(arc, w, shown, index, start, last);
						int after = arc.phraseEnd()[w];
						long next = after < words ? wordAt(arc, after, shown, index, start, last) : end;
						e = Mth.clamp((sungAt - at) / (float) ARC_WORD_FADE_MS, 0, 1);
						if (sungAt >= at) {
							current = Mth.clamp((next - sungAt) / (float) ARC_CURRENT_MS, 0, 1);
						}
					} else if (!leaving) {
						e = arcUntimedShown(since, w);
					}
					if (w == nextWord) {
						long before = w > 0 ? wordAt(arc, w - 1, shown, index, start, last) : start;
						long at = wordAt(arc, w, shown, index, start, last);
						ahead = Mth.lerp(Mth.clamp((sungAt - before) / (float) Math.max(1, at - before), 0, 1), NEXT_ALPHA_MIN, NEXT_ALPHA_MAX);
						ahead = Mth.lerp(noon, ahead, NEXT_ALPHA_NOON);
					}
					e = easeOutCubic(e);
					if (e <= 0.004f && ahead <= 0) {
						continue;
					}
					float cx = g.wordX()[w - g.from()];
					float y = -GLYPH_MIDDLE + (1 - e) * ARC_APPEAR_RISE * drift;
					// A waiting word is smaller and flat; it grows to full size and gets its depth as it's sung (with Calm motion only the depth)
					float size = ahead > 0 && drift > 0 ? Mth.lerp(e, NEXT_SCALE, 1) : 1;
					canvas.push(cx, 0, size, 0);
					int count = arc.words().length;
					word(arc.words()[w], rtl, -arc.widths()[w] / 2, y, alpha * Math.max(ahead, e),
							mix(toned(count < 2 ? 0 : w / (float) (count - 1)), 0xFFFFFF, CURRENT_WHITE * current),
							dark, light, g.angle(), e > 0.004f);
					canvas.pop();
				}
				canvas.pop();
			}
			// The romaji, small, under the lowest words (a line so tall it scrolls goes without)
			if (focus == 0 && romajiShown(cfg, line) && !arc.groups().isEmpty()) {
				float in = leaving ? 1 : timed ? Mth.clamp((sungAt - start) / (float) ARC_WORD_FADE_MS, 0, 1) : arcUntimedShown(since, 0);
				arcRomaji(line.latin(), arc, alpha * ROMAJI_ALPHA * easeOutCubic(in), dark, light);
			}
			canvas.pop();
		}

		/** The rows of an Arc line's romaji: as wide as the line's own rows may be once it is drawn at {@link #ARC_ROMAJI_SCALE}. */
		private List<String> arcRomajiRows(String text) {
			List<String> rows = arcRomajiRowCache.get(text);
			if (rows == null) {
				float room = Math.min(2 * arcFitRoom * 0.9f, ArcLayout.ROW_WIDTH * 1.3f);
				rows = wrap(font, base, text, room / ARC_ROMAJI_SCALE);
				arcRomajiRowCache.put(text, rows);
			}
			return rows;
		}

		/** An Arc line's romaji, centred under its words in the line's colour at {@code alpha}, smaller than the words. */
		private void arcRomaji(String text, ArcText arc, float alpha, int dark, int light) {
			if (alpha <= 0.01f) {
				return;
			}
			List<String> rows = arcRomajiRows(text);
			if (rows.isEmpty()) {
				return;
			}
			canvas.push(0, arcRomajiCentre(arc.groups(), arc.widths(), arc.space(), rows.size()), ARC_ROMAJI_SCALE, 0);
			int face = toned(0.5f);
			for (int r = 0; r < rows.size(); r++) {
				String row = rows.get(r);
				float width = LyricsFont.width(font, base, drawn(row, false));
				word(row, false, -width / 2, (r - (rows.size() - 1) / 2f) * ROW_H - GLYPH_MIDDLE, alpha, face, dark, light, 0, false);
			}
			canvas.pop();
		}

		/**
		 * One word with its depth: a darker copy just below and a lighter one just above, solid, so the letters look
		 * raised. The offsets point straight down the screen however the word is turned.
		 */
		/** The words' colour {@code along} the line (0 first word, 1 last), fading into the second colour when Two-tone is on. */
		private int toned(float along) {
			return WorldWords.toned(color, cfg.twoTone ? cfg.toneColor : -1, along);
		}

		private void word(String word, boolean rtl, float x, float y, float alpha, int face, int dark, int light, float angle, boolean withDepth) {
			Display d = Display.of(word, rtl);
			int argb = Math.max(4, Math.round(alpha * 255)) << 24 | 0xFFFFFF;
			if (cfg.glow > 0.01f) {
				int halo = mix(glowOf(face), 0x000000, 0.75f * glowDay);
				glowRing(canvas, x, y, colored(d, halo), cfg.glow, alpha, halo, LyricsRenderer.this.light);
			}
			if (cfg.depth && withDepth) {
				float sin = Mth.sin(angle * DEG), cos = Mth.cos(angle * DEG);
				canvas.letters(x + sin * DEPTH_DOWN, y + cos * DEPTH_DOWN, colored(d, dark), false, argb, 2);
				canvas.letters(x - sin * DEPTH_UP, y - cos * DEPTH_UP, colored(d, light), false, argb, 1);
			}
			canvas.letters(x, y, colored(d, mix(face, 0x000000, ink)), cfg.shadow && !cfg.depth && noon < NOON_BARE, argb, 0);
		}

		/**
		 * When Arc word {@code w} of line {@code index} comes in: when it is sung (by letter count, or at its own stamp,
		 * {@link Lyrics#sungAt}), but no later than lets it be fully in when the line starts to leave ({@link #arcWordCap}).
		 */
		private static long wordAt(ArcText arc, int w, Lyrics lyrics, int index, long start, long lineEnd) {
			return arcWordCap(lyrics.sungAt(index, arc.firstChar()[w], arc.total()), start, lineEnd);
		}

		private FormattedCharSequence colored(Display d, int rgb) {
			Style style = colors.of(base, rgb);
			return sink -> {
				for (int v = 0; v < d.cps.length; v++) {
					if (!sink.accept(v, style, d.cps[v])) {
						return false;
					}
				}
				return true;
			};
		}

		/**
		 * @param highlight 1 for the current line, 0 for the dim neighbours
		 * @param sung      0..1, how much of the line has been sung (karaoke fill)
		 * @param maxChars  typewriter limit, or -1
		 * @param wordsT    seconds since the line came in, for the word-by-word fade-in, or NaN
		 * @param flareT    seconds into the glow pulse (per word when words fade in), or NaN
		 */
		void line(String text, float y, float scale, float alpha, float highlight, float sung, int maxChars, float wordsT,
				float flareT) {
			line(text, null, y, scale, alpha, highlight, sung, maxChars, wordsT, flareT);
		}

		/** {@link #line(String, float, float, float, float, float, int, float, float)} with the rows given ({@code null}: wrapped as usual). */
		void line(String text, @Nullable List<String> given, float y, float scale, float alpha, float highlight, float sung, int maxChars,
				float wordsT, float flareT) {
			line(text, given, y, scale, alpha, highlight, sung, maxChars, wordsT, flareT, -1);
		}

		/**
		 * {@link #line(String, List, float, float, float, float, float, int, float, float)} with the karaoke fill spread over the
		 * first {@code sungCps} code points only (-1: the whole text): the rest, a joined line's translation, is never lit and
		 * never swells.
		 */
		void line(String text, @Nullable List<String> given, float y, float scale, float alpha, float highlight, float sung, int maxChars,
				float wordsT, float flareT, int sungCps) {
			alpha *= cfg.opacity;
			if (alpha <= 0.01f) {
				return;
			}
			List<String> rows = given != null ? given : rows(text);
			if (rows.isEmpty()) {
				return; // only a line of nothing but spaces wraps to no rows
			}
			LineInfo info = given != null ? romajiInfo(text, rows) : info(text, rows);
			int[] starts = info.starts;
			int total = info.total, words = info.words;
			int sungLimit = sungCps < 0 ? total : Math.min(sungCps, total);
			float sungChars = sung * sungLimit;
			// What the fill reads: past the sung part nothing more is lit (for a whole line this changes nothing)
			float filled = Math.min(sungChars, sungLimit);
			float stagger = wordStagger(words);

			float day = daylight;
			int bright = mix(mix(color, 0xFFFFFF, 0.55f - 0.08f * day), 0x000000, ink);
			int dim = mix(color, 0x000000, 0.45f - 0.4f * day); // dark words would sink into the dark halo
			int secondary = mix(color, 0xFFFFFF, 0.25f - 0.25f * day);
			int halo = mix(glowOf(color), 0x000000, 0.75f * glowDay);
			// Two-tone: the same shades of the second colour, blended in letter by letter along the line
			int tone = cfg.twoTone ? cfg.toneColor : -1;
			int brightTo = tone < 0 ? bright : mix(mix(tone, 0xFFFFFF, 0.55f - 0.08f * day), 0x000000, ink);
			int dimTo = tone < 0 ? dim : mix(tone, 0x000000, 0.45f - 0.4f * day);
			int secondaryTo = tone < 0 ? secondary : mix(tone, 0xFFFFFF, 0.25f - 0.25f * day);
			int haloTo = tone < 0 ? halo : mix(glowOf(tone), 0x000000, 0.75f * glowDay);
			int letters = total;
			float haloWeight = 1 + 0.9f * glowDay;
			boolean byWord = !Float.isNaN(wordsT);
			// The darkened sung letters go without the drop shadow; the pale ones still to come keep it
			boolean bare = noon >= NOON_BARE && highlight > 0.5f;

			boolean growing = cfg.growWord && !cfg.calmMotion && cfg.karaoke && shown.synced() && highlight > 0.01f && sung > 0;

			canvas.push(0, y, scale, 0);
			float top = -rows.size() * ROW_H / 2;
			boolean rtl = info.rtl;
			int wordIndex = 0;
			for (int r = 0; r < rows.size(); r++) {
				String row = rows.get(r);
				int charIndex = starts[r];
				Display d = Display.of(row, rtl);
				int n = d.cps.length;
				// How visible each character is: typewriter cuts the line off, words fade in one at a time
				if (scratchReveal.length < n) {
					scratchReveal = new float[n * 2];
					scratchFlare = new float[n * 2];
				}
				float[] reveal = scratchReveal;
				float[] flare = scratchFlare;
				int[] rank = wordRanks(row);
				for (int v = 0; v < n; v++) {
					// By character (group), so a typed-in letter brings its vowel and tone marks with it
					int ci = charIndex + d.group[v];
					int word = wordIndex + rank[d.logical[v]];
					float wordStart = byWord ? word * stagger : 0;
					float f = 1;
					if (maxChars >= 0 && ci >= maxChars) {
						f = 0;
					} else if (byWord) {
						f = wordShown(wordsT, word, words);
					}
					reveal[v] = f;
					// Each word flares as it finishes fading in; other animations flare the whole line at once
					flare[v] = Float.isNaN(flareT) ? 0 : pulse(flareT - wordStart - (byWord ? WORD_FADE * 0.6f : 0)) * highlight;
				}
				float[] at = offsets(row, d, rtl);
				float[] grow = growing ? growth(row, d, charIndex, sungChars, highlight, sungLimit) : null;
				if (grow != null) {
					// A bigger word pushes its neighbours aside instead of covering them
					if (scratchSpread.length < n + 1) {
						scratchSpread = new float[n * 2 + 1];
					}
					float[] spread = scratchSpread;
					spread[0] = 0;
					for (int v = 0; v < n; v++) {
						spread[v + 1] = spread[v] + (at[v + 1] - at[v]) * grow[v];
					}
					at = spread;
				}
				float x = -at[n] / 2f;
				float ry = top + r * ROW_H + 1;
				// Draw runs of characters that share the same visibility and size; normally that's the whole row
				for (int from = 0; from < n; ) {
					int to = from + 1;
					boolean sungRun = bare && fillOf(filled, charIndex, d.group[from]) >= 0.5f;
					while (to < n && (reveal[to] == reveal[from] && flare[to] == flare[from] && (grow == null || grow[to] == grow[from])
							&& (!bare || fillOf(filled, charIndex, d.group[to]) >= 0.5f == sungRun)
							|| d.cps[to] == ' ')) {
						to++;
					}
					float f = reveal[from];
					if (f > 0.004f) {
						float sx = x + at[from];
						float e = 1 - (1 - f) * (1 - f);
						float sy = ry + (byWord ? (1 - e) * 3 * Calm.drift() : 0);
						float size = grow == null ? 1 : grow[from];
						if (size != 1) {
							// Grow around the middle of the letters, so the word swells up and down evenly
							float cy = ry + GLYPH_MIDDLE;
							canvas.push(sx, cy, size, 0);
							sx = 0;
							sy -= cy;
						}
						float fl = flare[from];
						int start = charIndex;
						int a0 = from, a1 = to;
						// One-entry cache: a run mostly shares one colour, so find its Style once, not per glyph
						LastStyle last = new LastStyle();
						FormattedCharSequence seq = sink -> {
							for (int v = a0; v < a1; v++) {
								float fill = fillOf(filled, start, d.group[v]);
								Style st;
								if (tone < 0 && last.style != null && fill == last.fill) {
									// Without a second tone the colour depends on the fill alone
									st = last.style;
								} else {
									int c = mix(mix(secondary, mix(dim, bright, fill), highlight), 0xFFFFFF, 0.35f * fl);
									if (tone >= 0) {
										float t = letters < 2 ? 0 : (start + d.group[v]) / (float) (letters - 1);
										int shade = mix(mix(secondaryTo, mix(dimTo, brightTo, fill), highlight), 0xFFFFFF, 0.35f * fl);
										c = mix(c, shade, t);
									}
									if (last.style == null || c != last.color) {
										last.style = colors.of(base, c);
										last.color = c;
									}
									last.fill = fill;
									st = last.style;
								}
								if (!sink.accept(v, st, d.cps[v])) {
									return false;
								}
							}
							return true;
						};
						float ga = (cfg.glow + 0.9f * fl) * alpha * Mth.lerp(glowDay, 0.25f + 0.75f * highlight, 0.7f + 0.3f * highlight)
								* f * haloWeight;
						if (ga > 0.02f) {
							// Two-tone: the glow follows the letters into the second colour; only its strength comes from the copy.
							// Each letter's glow Style is found once here, not again by every copy
							Style[] glowStyles = null;
							if (tone >= 0) {
								glowStyles = new Style[a1 - a0];
								for (int v = a0; v < a1; v++) {
									glowStyles[v - a0] = colors.of(base,
											mix(halo, haloTo, letters < 2 ? 0 : (start + d.group[v]) / (float) (letters - 1)));
								}
							}
							Style[] glowEach = glowStyles;
							FormattedCharSequence glowSeq = sink -> {
								for (int v = a0; v < a1; v++) {
									if (!sink.accept(v, glowEach == null ? base : glowEach[v - a0], d.cps[v])) {
										return false;
									}
								}
								return true;
							};
							// Two rings of copies make the halo; few copies each, as every copy costs as much as the word itself
							for (int ring = 1; ring <= 2; ring++) {
								int copies = glowCopies(ring, ga, light);
								if (copies == 0) {
									continue;
								}
								float radius = ring * 0.85f * (1 + 0.7f * fl);
								int alphaByte = Math.min(255, Math.round(ga * (ring == 1 ? 1.28f : 0.64f) / copies * 255));
								if (!glowVisible(alphaByte)) {
									continue;
								}
								int glowColor = alphaByte << 24 | halo;
								float offset = ring == 1 ? Mth.PI / copies : Mth.PI / 4;
								for (int k = 0; k < copies; k++) {
									float ang = k * Mth.TWO_PI / copies + offset;
									canvas.letters(sx + Mth.cos(ang) * radius, sy + Mth.sin(ang) * radius,
											glowSeq, false, glowColor, 1);
								}
							}
						}
						canvas.letters(sx, sy, seq, cfg.shadow && !sungRun, Math.max(4, Math.round(alpha * f * 255)) << 24 | 0xFFFFFF, 0);
						if (size != 1) {
							canvas.pop();
						}
					}
					from = to;
				}
				wordIndex += info.rowWords[r];
			}
			canvas.pop();
		}
	}

	/**
	 * Where each wrapped row starts, counted in the line's own code points (the unit of how far it has been sung). Not the
	 * rows' drawn lengths: shaping merges lam-alef and drops marks, so those run shorter and would put later rows ahead.
	 * {@code wrap} drops the space where it breaks a row (and collapses doubled ones), so the rows are lined up against
	 * the line's text to count those too; a cut inside a long word has no space to count.
	 */
	static int[] rowStarts(String text, List<String> rows) {
		int[] cps = text.codePoints().toArray();
		int[] starts = new int[rows.size()];
		int at = 0;
		for (int r = 0; r < starts.length; r++) {
			while (at < cps.length && cps[at] == ' ') {
				at++;
			}
			starts[r] = at;
			int[] row = rows.get(r).codePoints().toArray();
			for (int i = 0; i < row.length; i++) {
				at++;
				if (row[i] == ' ' && (i + 1 == row.length || row[i + 1] != ' ')) {
					while (at < cps.length && cps[at] == ' ') {
						at++;
					}
				}
			}
		}
		return starts;
	}

	/**
	 * How much of a glyph has been sung, 0 to 1, {@code sungChars} letters into the line: the character it belongs to
	 * ({@code group}, from {@link Display#group}) counts as one letter, so a vowel or tone mark is filled together with its base.
	 */
	static float fillOf(float sungChars, int rowStart, int group) {
		return Mth.clamp(sungChars - (rowStart + group), 0, 1);
	}

	private static final float WORD_STAGGER = 0.07f;
	private static final float WORD_FADE = 0.25f;
	static final float PULSE_RISE = 0.07f;
	private static final float PULSE_FALL = 0.65f;
	/** How much bigger the word being sung gets, and over how many letters it swells and settles. */
	static final float GROW = 0.14f;
	private static final float GROW_RAMP = 1.5f;
	/** From the top of a row of text to the middle of its letters. */
	private static final float GLYPH_MIDDLE = 3.5f;

	/**
	 * How far through its line the singing is: 0 at the start, 1 at the end. It keeps counting a little past 1 so
	 * the last word settles back to its normal size after it's sung; the karaoke fill stops at 1 by itself.
	 */
	static float progress(long time, long start, long end) {
		return Mth.clamp((time - start) / (float) Math.max(1, end - start), 0, 2);
	}

	/**
	 * Size of a word spanning letters {@code start..end} of the line when {@code sungChars} letters have been sung:
	 * it swells as the singing reaches it and settles once the singing has moved on.
	 */
	static float wordGrowth(float sungChars, float start, float end, float highlight) {
		float in = smooth((sungChars - start) / GROW_RAMP), out = smooth((end + GROW_RAMP - sungChars) / GROW_RAMP);
		return 1 + GROW * in * out * highlight;
	}

	private static float smooth(float t) {
		t = Mth.clamp(t, 0, 1);
		return t * t * (3 - 2 * t);
	}

	/** A quick swell and a slower fade, {@code t} seconds after a line starts. */
	static float pulse(float t) {
		if (Float.isNaN(t) || t < 0 || t >= PULSE_RISE + PULSE_FALL) {
			return 0;
		}
		if (t < PULSE_RISE) {
			return t / PULSE_RISE;
		}
		float k = 1 - (t - PULSE_RISE) / PULSE_FALL;
		return k * k;
	}

	/**
	 * A row in display order: right-to-left runs (Hebrew, Arabic) reversed, with each glyph's logical index.
	 * {@code group} is the logical index of the first code point of the character the glyph belongs to (a letter with
	 * its vowel or tone marks, an emoji with its skin tone): whatever is done per letter (karaoke fill, fade, typing)
	 * goes by it, so a mark is never filled or shown apart from its letter. It is {@code logical} itself when no glyph joins another.
	 */
	record Display(int[] cps, int[] logical, int[] group) {
		/**
		 * The same rows and words are drawn every frame, so their layout is kept instead of recomputed. Big enough for
		 * the World cards, the sky rows and every word of the top bar's old and new line at once, since a cache that
		 * cycles past its size misses every time. Render thread only.
		 */
		private static final Map<String, Display> CACHE = new LinkedHashMap<>(256, 0.75f, true) {
			@Override
			protected boolean removeEldestEntry(Map.Entry<String, Display> eldest) {
				return size() > 256;
			}
		};

		static Display of(String row) {
			Display hit = CACHE.get(row);
			if (hit == null) { // not computeIfAbsent: its lambda would be allocated on every hit too
				hit = compute(row, null);
				CACHE.put(row, hit);
			}
			return hit;
		}

		/**
		 * A piece of a line that reads right to left, such as one word of it: its punctuation and numbers belong on the
		 * line's side, which the piece alone (starting with Hebrew, say) would not tell, or a lone "5" would not. The same
		 * goes for a left-to-right line: the comma of "hello שלום," belongs on the right of שלום.
		 */
		static Display of(String row, boolean rtl) {
			Map<String, Display> cache = rtl ? CACHE_RTL : CACHE_LTR;
			Display hit = cache.get(row);
			if (hit == null) { // not computeIfAbsent: its lambda captures rtl, so it would be allocated on every hit
				hit = compute(row, rtl);
				cache.put(row, hit);
			}
			return hit;
		}

		/**
		 * The letters {@link #of(String, boolean)} draws, left to right, worked out afresh: for measuring the many trial
		 * rows of a wrap, which would push the rows being drawn out of the caches.
		 */
		static String shown(String row, boolean rtl) {
			int[] cps = compute(row, rtl).cps;
			return new String(cps, 0, cps.length);
		}

		/** Rows drawn right to left on purpose, kept apart from the default-direction {@link #CACHE}; same size and LRU. */
		private static final Map<String, Display> CACHE_RTL = lru();
		/** Likewise for rows drawn left to right on purpose (the first strong letter would decide by default). */
		private static final Map<String, Display> CACHE_LTR = lru();

		private static Map<String, Display> lru() {
			return new LinkedHashMap<>(256, 0.75f, true) {
				@Override
				protected boolean removeEldestEntry(Map.Entry<String, Display> eldest) {
					return size() > 256;
				}
			};
		}

		/** @param rightBase true for a right-to-left base, false for left-to-right, null for the row's first strong letter */
		private static Display compute(String row, @Nullable Boolean rightBase) {
			int[] cps = row.codePoints().toArray();
			int n = cps.length;
			int[] logical = new int[n];
			for (int i = 0; i < n; i++) {
				logical[i] = i;
			}
			int[] cluster = TextCut.clusterStarts(row);
			// Only text read left to right may skip the reordering: a piece of a right-to-left line with no Hebrew or
			// Arabic of its own ("2024," or "Hi!") still puts its punctuation on the line's side, the left (an empty row has
			// nothing to reorder, and the reordering would refuse it)
			if (n == 0 || rightBase != Boolean.TRUE && !Bidi.requiresBidi(row.toCharArray(), 0, row.length())) {
				return dropMarks(new Display(cps, logical, cluster));
			}
			int[] charToCp = new int[row.length() + 1];
			for (int off = 0, i = 0; off < row.length(); i++) {
				int len = Character.charCount(row.codePointAt(off));
				for (int k = 0; k < len; k++) {
					charToCp[off + k] = i;
				}
				off += len;
			}
			charToCp[row.length()] = n;
			int[] shaped = joinArabic(row).codePoints().toArray();
			Bidi bidi = new Bidi(row, rightBase == null ? Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT
					: rightBase ? Bidi.DIRECTION_RIGHT_TO_LEFT : Bidi.DIRECTION_LEFT_TO_RIGHT);
			int runs = bidi.getRunCount();
			byte[] levels = new byte[runs];
			Integer[] order = new Integer[runs];
			for (int i = 0; i < runs; i++) {
				levels[i] = (byte) bidi.getRunLevel(i);
				order[i] = i;
			}
			Bidi.reorderVisually(levels, 0, order, 0, runs);
			int[] outCps = new int[n];
			int[] outLogical = new int[n];
			int v = 0;
			for (int run : order) {
				int from = charToCp[bidi.getRunStart(run)], to = charToCp[bidi.getRunLimit(run)];
				boolean rtl = (bidi.getRunLevel(run) & 1) == 1;
				for (int i : runOrder(cluster, from, to, rtl)) {
					if (shaped[i] == ' ' && cps[i] != ' ') {
						// The alef of a lam-alef, which is now part of the lam's letter
						continue;
					}
					if (arabicMark(cps[i])) {
						// Vowel marks would need stacking on the letter, which the font can't do; they'd leave a gap
						continue;
					}
					if (directionMark(cps[i])) {
						// Steered the order above; never drawn (the font would show a box)
						continue;
					}
					outCps[v] = rtl ? mirror(shaped[i]) : shaped[i];
					outLogical[v++] = i;
				}
			}
			int[] outGroup = new int[v];
			for (int k = 0; k < v; k++) {
				outGroup[k] = cluster[outLogical[k]];
			}
			return new Display(Arrays.copyOf(outCps, v), Arrays.copyOf(outLogical, v), outGroup);
		}

		/**
		 * The code points {@code from} to {@code to} of a run in the order they are drawn. A right-to-left run is written
		 * backwards by character, not by code point: the last character first, each one's own code points in their order
		 * (a letter, then its marks), so a mark never ends up before its letter.
		 */
		private static int[] runOrder(int[] cluster, int from, int to, boolean rtl) {
			int[] order = new int[to - from];
			int k = 0;
			if (!rtl) {
				for (int i = from; i < to; i++) {
					order[k++] = i;
				}
				return order;
			}
			for (int end = to; end > from; ) {
				int start = Math.max(from, cluster[end - 1]);
				for (int i = start; i < end; i++) {
					order[k++] = i;
				}
				end = start;
			}
			return order;
		}

		/**
		 * Arabic letters take a different form at the start, middle and end of a word so they join up; the font only
		 * has the separate forms, so this picks them. Keeps the length: a lam-alef pair becomes one letter and a space.
		 */
		static String joinArabic(String row) {
			try {
				return new ArabicShaping(ArabicShaping.LETTERS_SHAPE | ArabicShaping.LENGTH_FIXED_SPACES_NEAR).shape(row);
			} catch (ArabicShapingException e) {
				return row;
			}
		}

		/** LRM, RLM, ALM, the embeddings and overrides, and the isolates: invisible, but they steer the order. */
		static boolean directionMark(int cp) {
			return cp == 0x200E || cp == 0x200F || cp == 0x061C
				|| (cp >= 0x202A && cp <= 0x202E) || (cp >= 0x2066 && cp <= 0x2069);
		}

		/** The same display without the direction marks; {@code logical} keeps pointing at the raw text. */
		private static Display dropMarks(Display d) {
			int[] cps = d.cps();
			int v = 0;
			for (int cp : cps) {
				if (!directionMark(cp)) {
					v++;
				}
			}
			if (v == cps.length) {
				return d;
			}
			int[] outCps = new int[v];
			int[] outLogical = new int[v];
			v = 0;
			for (int i = 0; i < cps.length; i++) {
				if (!directionMark(cps[i])) {
					outCps[v] = cps[i];
					outLogical[v++] = d.logical()[i];
				}
			}
			int[] outGroup = new int[outCps.length];
			v = 0;
			for (int i = 0; i < cps.length; i++) {
				if (!directionMark(cps[i])) {
					outGroup[v++] = d.group()[i];
				}
			}
			return new Display(outCps, outLogical, outGroup);
		}

		static boolean arabicMark(int cp) {
			return Character.getType(cp) == Character.NON_SPACING_MARK
				&& Character.UnicodeBlock.of(cp) == Character.UnicodeBlock.ARABIC;
		}

		/** The character a mirrored one is drawn as in a right-to-left run: ( ) [ ] { } < > « » ‹ › ≤ ≥ and the rest of Unicode's list. */
		private static int mirror(int cp) {
			return UCharacter.getMirror(cp);
		}
	}

	/** Which word (0, 1, 2, …) each code point of the row belongs to; spaces count with the word before. */
	private static final Map<String, int[]> RANKS = new LinkedHashMap<>(64, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, int[]> eldest) {
			return size() > 64;
		}
	};

	private static int[] wordRanks(String row) {
		return RANKS.computeIfAbsent(row, LyricsRenderer::computeWordRanks);
	}

	/** Chinese and Japanese stretches count one word per character. */
	static int[] computeWordRanks(String row) {
		int[] cps = row.codePoints().toArray();
		int[] rank = new int[cps.length];
		int w = -1;
		for (int i = 0; i < cps.length; ) {
			if (cps[i] == ' ') {
				rank[i++] = Math.max(0, w);
				continue;
			}
			int start = i;
			boolean cjk = false;
			while (i < cps.length && cps[i] != ' ') {
				cjk |= WorldWords.cjk(cps[i]);
				i++;
			}
			if (!cjk) {
				w++;
				Arrays.fill(rank, start, i, w);
				continue;
			}
			int at = start;
			for (int[] unit : WorldWords.cjkUnits(cps, start, i)) {
				w++;
				Arrays.fill(rank, at, unit[1], w);
				at = unit[1];
			}
			Arrays.fill(rank, at, i, w);
		}
		return rank;
	}

	/** Each word's first and last letter (logical order), kept per row since the same rows are drawn every frame. */
	private static final Map<String, int[][]> BOUNDS = new LinkedHashMap<>(64, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, int[][]> eldest) {
			return size() > 64;
		}
	};

	private static int[][] wordBounds(String row) {
		return BOUNDS.computeIfAbsent(row, r -> {
			int[] rank = wordRanks(r);
			int[] cps = r.codePoints().toArray();
			int words = wordCount(r);
			int[] first = new int[words], last = new int[words];
			Arrays.fill(first, Integer.MAX_VALUE);
			for (int i = 0; i < cps.length; i++) {
				if (cps[i] != ' ') {
					first[rank[i]] = Math.min(first[rank[i]], i);
					last[rank[i]] = Math.max(last[rank[i]], i);
				}
			}
			return new int[][] {first, last};
		});
	}

	static int wordCount(String row) {
		int[] rank = wordRanks(row);
		boolean any = false;
		for (int i = 0; i < row.length() && !any; i++) {
			any = row.charAt(i) != ' ';
		}
		return any ? rank[rank.length - 1] + 1 : 0;
	}

	/**
	 * Everything about a line that depends only on its text and how it wraps: where each row starts, how many letters
	 * and words it has, its direction. Kept with the wrapped rows so a frame doesn't count them again.
	 */
	static final class LineInfo {
		final int[] starts;
		/** Letters through the last row, so the break spaces are part of what has to be sung. */
		final int total;
		final int words;
		final int[] rowWords;
		final boolean rtl;

		private LineInfo(int[] starts, int total, int words, int[] rowWords, boolean rtl) {
			this.starts = starts;
			this.total = total;
			this.words = words;
			this.rowWords = rowWords;
			this.rtl = rtl;
		}

		static LineInfo of(String text, List<String> rows) {
			int[] starts = rowStarts(text, rows);
			int last = rows.size() - 1;
			int total = last < 0 ? 0 : starts[last] + rows.get(last).codePointCount(0, rows.get(last).length());
			int[] rowWords = new int[rows.size()];
			int words = 0;
			for (int r = 0; r < rowWords.length; r++) {
				rowWords[r] = wordCount(rows.get(r));
				words += rowWords[r];
			}
			return new LineInfo(starts, total, words, rowWords, WorldWords.rightToLeft(text));
		}
	}

	/** Whether a word ends with a mark where a row may nicely end. */
	static boolean endsWithPause(String word) {
		int end = word.length();
		while (end > 0 && Display.directionMark(word.charAt(end - 1))) {
			end--;
		}
		return end > 0 && ",.;:!?…،؟。、，！？".indexOf(word.charAt(end - 1)) >= 0;
	}

	/** A line cut into arc words: each word's text, where it starts (code points), and whether it runs straight into the next. */
	record ArcWords(List<String> words, int[] first, boolean[] tight) {}

	/**
	 * Cuts a line into the words the arc layout places. Words are split at spaces; a stretch with Chinese or Japanese
	 * in it is cut where a row may break ({@link #breakPoints}: mostly single characters, never before a small kana or
	 * 。) into pieces that sit side by side with no gap, so a long line can wrap into rows and its characters come in
	 * one at a time. Other lines are cut exactly at spaces.
	 */
	static ArcWords arcWords(String text) {
		List<String> words = new ArrayList<>();
		List<Integer> first = new ArrayList<>();
		List<Boolean> tight = new ArrayList<>();
		int[] cps = text.codePoints().toArray();
		for (int i = 0; i < cps.length; ) {
			if (cps[i] == ' ') {
				i++;
				continue;
			}
			int start = i;
			while (i < cps.length && cps[i] != ' ') {
				i++;
			}
			boolean cjk = false;
			for (int k = start; k < i && !cjk; k++) {
				cjk = WorldWords.cjk(cps[k]);
			}
			if (!cjk) {
				words.add(new String(cps, start, i - start));
				first.add(start);
				tight.add(false);
				continue;
			}
			List<String> units = breakPoints(new String(cps, start, i - start));
			for (int u = 0, at = start; u < units.size(); u++) {
				words.add(units.get(u));
				first.add(at);
				tight.add(u + 1 < units.size());
				at += units.get(u).codePointCount(0, units.get(u).length());
			}
		}
		boolean[] tightArr = new boolean[tight.size()];
		for (int k = 0; k < tightArr.length; k++) {
			tightArr[k] = tight.get(k);
		}
		return new ArcWords(words, first.stream().mapToInt(Integer::intValue).toArray(), tightArr);
	}

	/**
	 * Where each word's phrase ends (the index after its last word), for the karaoke highlight: the characters of a
	 * Chinese or Japanese run stay lit together up to the next 、 。 or the like, instead of flickering by one at a
	 * time. Every other word is a phrase of its own.
	 */
	static int[] phraseEnds(boolean[] tight, boolean[] pause) {
		int[] end = new int[tight.length];
		for (int w = tight.length - 1; w >= 0; w--) {
			end[w] = tight[w] && !pause[w] && w + 1 < tight.length ? end[w + 1] : w + 1;
		}
		return end;
	}

	static List<String> wrap(Font font, Style style, String text, float maxWidth) {
		return wrap(font.getSplitter(), style, text, maxWidth);
	}

	/**
	 * {@link #wrap(Font, Style, String, float)} on a splitter. Each row is measured as {@link Draw#line} draws it and
	 * centres it: its letters in the line's direction, Arabic joined, without the marks the sky leaves out
	 * ({@link Display}). Joined Arabic letters are far narrower than the same letters standing alone: measured alone, an
	 * Arabic line that fits broke in two, and a long one took more rows than it needs, each much shorter than the room.
	 */
	static List<String> wrap(StringSplitter splitter, Style style, String text, float maxWidth) {
		boolean rtl = WorldWords.rightToLeft(text);
		return wrap(s -> LyricsFont.width(splitter, style, Display.shown(s, rtl)), text, maxWidth);
	}

	/** {@link #wrap(Font, Style, String, float)} with the width measure passed in, so it can be tested without a game. */
	static List<String> wrap(ToDoubleFunction<String> width, String text, float maxWidth) {
		List<String> rows = new ArrayList<>();
		if (width.applyAsDouble(text) <= maxWidth) {
			rows.add(text);
			return rows;
		}
		// Balance the rows: aim for even widths instead of a long row and a one-word orphan
		int rowsNeeded = (int) Math.ceil(width.applyAsDouble(text) / maxWidth);
		float target = (float) Math.min(maxWidth, width.applyAsDouble(text) / rowsNeeded + 12);
		StringBuilder row = new StringBuilder();
		for (String word : text.split(" ")) {
			if (word.isEmpty()) {
				continue;
			}
			List<String> pieces = fitPieces(width, breakPoints(word), maxWidth);
			for (int p = 0; p < pieces.size(); p++) {
				String piece = pieces.get(p);
				String candidate = row.isEmpty() ? piece : row + (p == 0 ? " " : "") + piece;
				if (!row.isEmpty() && width.applyAsDouble(candidate) > target) {
					rows.add(row.toString());
					row.setLength(0);
					row.append(piece);
				} else {
					row.setLength(0);
					row.append(candidate);
				}
			}
		}
		if (!row.isEmpty()) {
			rows.add(row.toString());
		}
		return rows;
	}

	/**
	 * Makes sure no piece is wider than a row. Thai is written without spaces, so its words are found with the
	 * line-break rules; a piece still too wide (a long unbroken word) is cut at the nearest break the rules allow, and
	 * as a last resort between whole characters, never inside a letter with its accents. Pieces that already fit are
	 * left alone, so spaced languages wrap as they always did.
	 */
	private static List<String> fitPieces(ToDoubleFunction<String> width, List<String> pieces, float maxWidth) {
		List<String> out = new ArrayList<>();
		for (String piece : pieces) {
			boolean thai = piece.codePoints().anyMatch(cp -> Character.UnicodeScript.of(cp) == Character.UnicodeScript.THAI);
			if (!thai && width.applyAsDouble(piece) <= maxWidth) {
				out.add(piece);
				continue;
			}
			for (String part : lineBreaks(piece)) {
				String rest = part;
				while (width.applyAsDouble(rest) > maxWidth && rest.length() > 1) {
					String head = TextCut.prefix(rest, s -> width.applyAsDouble(s) <= maxWidth);
					if (head.isEmpty()) {
						head = firstCharacter(rest);
					}
					out.add(head);
					rest = rest.substring(head.length());
				}
				if (!rest.isEmpty()) {
					out.add(rest);
				}
			}
		}
		return out;
	}

	private static String firstCharacter(String text) {
		return TextCut.head(text);
	}

	/** The pieces of a word between the places where the line-break rules (and, for Thai, its dictionary) allow a break. */
	static List<String> lineBreaks(String word) {
		List<String> out = new ArrayList<>();
		BreakIterator it = BreakIterator.getLineInstance(Locale.ROOT);
		it.setText(word);
		for (int from = 0, to = it.next(); to != BreakIterator.DONE; from = to, to = it.next()) {
			out.add(word.substring(from, to));
		}
		return out;
	}

	/**
	 * A word cut where a row may break inside it: Chinese and Japanese are written without spaces, so a row may end
	 * after any of their characters. Other words come back whole.
	 */
	static List<String> breakPoints(String word) {
		return dev.beli.skylyrics.util.LineBreaks.pieces(word);
	}

	/**
	 * Where the words being sung sit around the camera, as yaw and pitch: the Lines' spot ({@code linesYaw},
	 * {@code linesPitch}), or in the Arc layout the line's own spot ({@code arc}, as last frame placed it). An Arc line
	 * with no spot yet (on its first frame, and in a gap or a break between lines) is about to be put where you look, a
	 * little above it, or with a compass direction or the View lock ({@code arcFixed}) by the Lines' spot. The World
	 * words, and a spot that isn't a number, are where you look. An instrumental song's note line sits at the Lines'
	 * spot in every layout.
	 */
	static float[] wordsDirection(Layout layout, boolean instrumental, @Nullable float[] arc, boolean arcFixed,
			float linesYaw, float linesPitch, float camYaw, float camPitch) {
		float yaw = linesYaw, pitch = linesPitch;
		if (layout == Layout.ARC && !instrumental) {
			if (arc != null) {
				yaw = arc[0];
				pitch = arc[1];
			} else if (!arcFixed) {
				yaw = camYaw;
				pitch = camPitch - (ARC_ABOVE_MIN + ARC_ABOVE_MAX) / 2;
			}
		}
		if (layout == Layout.WORLD && !instrumental || !Float.isFinite(yaw) || !Float.isFinite(pitch)) {
			yaw = camYaw;
			pitch = camPitch;
		}
		return new float[] {yaw, pitch};
	}

	/**
	 * How far out to either side of their middle the side rays of {@link BehindWords#view} go for words {@code units}
	 * wide, as a share of the words' distance: a third of their width each way, so each of the three rays stands for a
	 * third of the words. {@code sky} and {@code size} are the Placement and Size; an Arc line's words are drawn smaller.
	 */
	static float sideReach(float units, boolean sky, float size, boolean arc) {
		double unit = Math.tan(rowAngle(sky, size) * DEG) / ROW_H * (arc ? ARC_SIZE : 1);
		float side = (float) (Math.max(0, units) / 3 * unit);
		return Float.isFinite(side) ? side : 0;
	}

	/** How wide the words of line {@code index} are drawn, in text units, at most a whole row; half a row between lines. */
	private float wordsWidth(Font font, SkyLyricsConfig cfg, int index) {
		boolean sky = cfg.placement == Placement.SKY;
		boolean arc = cfg.layout == Layout.ARC && !shown.instrumental();
		float row = arc ? 2 * arcFitRoom : wrapCacheWidth > 0 ? wrapCacheWidth : sky ? SKY_WRAP : 190;
		row = Math.min(row, sky ? SKY_WRAP : 190);
		if (shown.get(index) == null || shown.instrumental()) {
			return row / 2;
		}
		float width = LyricsFont.width(font, LyricsFont.sky(cfg), menuText(cfg, index));
		return width > 0 ? Math.min(row, width) : row / 2;
	}

	/** The world's blocks for {@link BehindWords}, pointed at the frame's level while the daylight is worked out. */
	private final BehindWords.LevelCells levelCells = new BehindWords.LevelCells();

	private void updateDaylight(Minecraft mc, SkyLyricsConfig cfg, Camera camera, int index, long now, float dt) {
		ClientLevel level = mc.level;
		float target = 0;
		float sun = 0;
		boolean overworld = level != null && SkyEffects.overworldSky(level);
		if (overworld) {
			float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
			float height = SkyEffects.sunHeight(level, camera, partial);
			if (camera.getFluidInCamera() == FogType.NONE) {
				target = daylight(height, level.getRainLevel(partial));
			}
			sun = sunUp(height);
		}
		levelCells.level = overworld ? level : null;
		Vec3 eye = camera.position();
		daylightStep(overworld ? levelCells : null, eye.x, eye.y, eye.z, camera.yRot(), camera.xRot(), mc.font, cfg, index, now, dt,
				target, sun);
		levelCells.level = null;
	}

	/**
	 * The daylight, the sun and how much of the open sky is behind the words after a frame of {@code dt} seconds, the
	 * camera's eye at {@code x, y, z} looking along {@code camYaw} and {@code camPitch}. {@code cells} are the blocks of
	 * a world under the overworld's sky, or null (no world, the Nether, the End), where only the daylight counts;
	 * {@code target} is the daylight the sky asks for and {@code sun} how far the sun is up. By what is behind the words,
	 * not the shade at the camera: from the shade of a hall the words may sit over the bright view outside, and under
	 * the open sky over the dark inside of a cave.
	 */
	void daylightStep(BehindWords.@Nullable Cells cells, double x, double y, double z, float camYaw, float camPitch, Font font,
			SkyLyricsConfig cfg, int index, long now, float dt, float target, float sun) {
		float view = 1;
		if (cells != null) {
			if (behindWords.due(now)) {
				ArcAnchor spot = cfg.layout == Layout.ARC ? arcAnchors.get(index) : null;
				boolean fixed = ViewLock.applies(cfg) || cfg.placement == Placement.SKY && cfg.direction != SkyLyricsConfig.Direction.FOLLOW;
				float[] at = wordsDirection(cfg.layout, shown.instrumental(), spot == null ? null : new float[] {spot.yaw, spot.pitch},
						fixed, anchorYaw, anchorPitch, camYaw, camPitch);
				float side = cfg.layout == Layout.WORLD && !shown.instrumental() ? 0
						: sideReach(wordsWidth(font, cfg, index), cfg.placement == Placement.SKY, cfg.size,
								cfg.layout == Layout.ARC && !shown.instrumental());
				behindWords.view(BehindWords.view(cells, x, y, z, at[0], at[1], side));
			}
			view = behindWords.view();
		}
		sunlight = approach(sunlight, sun, dt * 2f);
		skyView = approach(skyView, view, dt * 2f);
		daylight = approach(daylight, Math.max(target, BACKDROP * backdrop), dt * 2f);
	}

	/** A painted sky this bright at full strength makes the lyrics stand out as they do by day: darker shadow, dark halo. */
	static final float BACKDROP = 0.8f;

	/** Set by the sky each frame: how strongly a bright painted sky shows, 0 to 1. */
	public void backdrop(float strength) {
		backdrop = Mth.clamp(strength, 0, 1);
	}

	/**
	 * How much the sun is up (sunHeight -1 midnight, 1 noon): 1 from about a third of the way up the sky, 0 from just
	 * below the horizon, eased in between. It is the old clear-weather daylight (star brightness before 1.21.11, turned
	 * upside down), so clear skies look as they always did.
	 */
	static float sunUp(float sunHeight) {
		float s = Mth.clamp(2 * sunHeight + 0.25f, 0, 1);
		return 1 - (1 - s) * (1 - s);
	}

	/**
	 * 1 under a clear day sky, 0 at night; rain greys the day sky so it counts half. Follows the sun, not the stars
	 * (those are dimmed by rain). A light glow vanishes against a bright sky, so by day the lyrics get a dark halo instead.
	 */
	static float daylight(float sunHeight, float rainLevel) {
		return sunUp(sunHeight) * (1 - 0.5f * Mth.clamp(rainLevel, 0, 1));
	}

	/** How far into the noon darkening a {@code day} of daylight is, 0 to 1. */
	static float noonBlend(float day) {
		return Mth.clamp((day - NOON_FROM) / (NOON_FULL - NOON_FROM), 0, 1);
	}

	/**
	 * {@link #noonBlend(float)} for a camera that sees {@code view} of the open sky ({@link #skyView(int)}): under a roof
	 * or in a cave at noon the screen behind the words is dark, so they keep their own pale colour and their shadow.
	 */
	static float noonBlend(float day, float view) {
		return noonBlend(day) * Mth.clamp(view, 0, 1);
	}

	/**
	 * How much of the day's dark glow the words get with {@code day} of daylight and {@code view} of the open sky behind
	 * them ({@link #skyView}), in every layout: the daylight, but only as far as the words are over the open sky. Over a
	 * ceiling, a wall or the inside of a cave the screen behind them is dark, so the glow is light there, as at night.
	 */
	static float glowDay(float day, float view) {
		return day * Mth.clamp(view, 0, 1);
	}

	/** How much of the open sky a camera with this sky light (0 to 15) sees: 0 up to {@link #OPEN_SKY_FROM}, 1 at 15. */
	static float skyView(int skyLight) {
		return Mth.clamp((skyLight - OPEN_SKY_FROM) / (float) (15 - OPEN_SKY_FROM), 0, 1);
	}

	/** How far toward black the words of {@code look} go at noon; 0 for the looks that read as they are, and for Custom. */
	static float noonInk(Themes.@Nullable Theme look) {
		if (look == null) {
			return 0;
		}
		return switch (look.id()) {
			case "minimal" -> MINIMAL_INK;
			case "retro" -> RETRO_INK;
			default -> 0;
		};
	}

	/** {@link #noonInk} of the look the settings show, looked up a few times a second: matching the looks isn't free. */
	private float lookInk(SkyLyricsConfig cfg) {
		long now = System.nanoTime();
		if (cfg != lookInkCfg || now - lookInkAt > 250_000_000L) {
			lookInk = noonInk(Themes.active(cfg));
			lookInkCfg = cfg;
			lookInkAt = now;
		}
		return lookInk;
	}

	/** How long the Rainbow colour takes to go round all the colours once. */
	static final long RAINBOW_NS = 16_000_000_000L;

	private void updateColor(SkyLyricsConfig cfg, float dt, long now, int line) {
		int target = switch (cfg.colorMode) {
			case ALBUM -> art.color();
			case FIXED -> cfg.color;
			case RAINBOW -> java.awt.Color.HSBtoRGB(SkyClock.cycle(now, RAINBOW_NS), 0.55f, 1f) & 0xFFFFFF;
			case TIME -> timeOfDay(sunlight);
			case EACH_LINE -> lineColor(line);
		};
		float tr = (target >> 16 & 0xFF) / 255f, tg = (target >> 8 & 0xFF) / 255f, tb = (target & 0xFF) / 255f;
		if (cr < 0 || cfg.colorMode == SkyLyricsConfig.ColorMode.RAINBOW) {
			cr = tr;
			cg = tg;
			cb = tb;
			return;
		}
		float k = 1 - (float) Math.exp(-dt * 2.5f);
		cr += (tr - cr) * k;
		cg += (tg - cg) * k;
		cb += (tb - cb) * k;
	}

	static final int NIGHT = 0xB3A1FF, TWILIGHT = 0xFFAD85, DAY = 0xF2F7FF;

	/** The Each line colours, in order: pink, cyan, lilac, mint, amber, blue. */
	static final int[] LINE_COLORS = {0xFF7AD9, 0x7AE7FF, 0xB79CFF, 0x8CFFB5, 0xFFC46B, 0x8FB8FF};

	/** The Each line colour for line {@code index}; before the first line it is the first colour. */
	static int lineColor(int index) {
		return LINE_COLORS[Math.floorMod(Math.max(index, 0), LINE_COLORS.length)];
	}

	/** The Time of day colour for {@code day} from 0 (night) through twilight (0.5) to 1 (full day). */
	static int timeOfDay(float day) {
		day = Mth.clamp(day, 0, 1);
		return day < 0.5f ? mix(NIGHT, TWILIGHT, day * 2) : mix(TWILIGHT, DAY, day * 2 - 1);
	}

	private int rgb() {
		return Math.round(cr * 255) << 16 | Math.round(cg * 255) << 8 | Math.round(cb * 255);
	}

	/** The smoothed lyrics colour as packed RGB. */
	public int color() {
		return rgb();
	}

	/** Seconds since the lyrics last moved to a new line, for things that flare up with them. */
	public float secondsSinceLineChange() {
		return Calm.flashSince(Calm.hideFlashes(), clock.flashSince(System.nanoTime()));
	}

	/** Like {@link #secondsSinceLineChange} but whatever the accessibility options say: when a flash would start (test hook). */
	public float secondsSinceFlashStart() {
		return clock.flashSince(System.nanoTime());
	}

	private void updateAnchor(SkyLyricsConfig cfg, Camera camera, float dt) {
		float camYaw = camera.yRot();
		float camPitch = camera.xRot();
		if (!Float.isFinite(camYaw) || !Float.isFinite(camPitch)) {
			return;
		}
		if (FollowAnchor.needsInit(anchorYaw, anchorPitch)) {
			anchorYaw = camYaw;
			anchorPitch = -cfg.height;
		}
		float targetYaw;
		float targetPitch;
		float speed;
		float[] lock = ViewLock.update(cfg, camYaw, camPitch);
		if (FollowAnchor.floating(cfg.placement, cfg.layout, shown.instrumental()) && lock == null) {
			targetYaw = camYaw;
			targetPitch = followPitch(true, camPitch, cfg.height);
			speed = 5f;
		} else if (lock != null) {
			float[] at = ViewLock.target(lock, cfg.direction, camYaw, cfg.height);
			targetYaw = at[0];
			targetPitch = at[1];
			speed = 3f;
		} else if (cfg.direction == SkyLyricsConfig.Direction.FOLLOW) {
			// Right where you look; lazy follow stays put while you look around a bit and catches up when you turn away
			boolean lazy = FollowAnchor.lazy(cfg.lazyFollow, cfg.layout, shown.instrumental());
			following = FollowAnchor.following(following, lazy, camYaw - anchorYaw);
			targetYaw = following ? camYaw : anchorYaw;
			targetPitch = -cfg.height;
			speed = FollowAnchor.speed(lazy);
		} else {
			targetYaw = cfg.direction.yaw;
			targetPitch = -cfg.height;
			speed = 3f;
		}
		float k = dt == 0 || Float.isInfinite(speed) ? 1 : 1 - (float) Math.exp(-dt * speed);
		anchorYaw += Mth.wrapDegrees(targetYaw - anchorYaw) * k;
		anchorPitch += (targetPitch - anchorPitch) * k;
	}

	private static float approach(float value, float target, float step) {
		return value < target ? Math.min(target, value + step) : Math.max(target, value - step);
	}

	static float easeInOut(float t) {
		return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2;
	}

	private static float easeOutCubic(float t) {
		float u = 1 - t;
		return 1 - u * u * u;
	}

	/** The dark depth copy: darker and a little more saturated than the face, darker still by day. */
	static int depthDark(int face, float day) {
		float[] hsb = java.awt.Color.RGBtoHSB(face >> 16 & 0xFF, face >> 8 & 0xFF, face & 0xFF, null);
		float b = hsb[2] * Mth.lerp(Mth.clamp(day, 0, 1), DEPTH_DARK_NIGHT, DEPTH_DARK_DAY);
		return java.awt.Color.HSBtoRGB(hsb[0], Math.min(1, hsb[1] * DEPTH_SATURATION), b) & 0xFFFFFF;
	}

	/** The light depth copy: the face a touch brighter. */
	static int depthLight(int face) {
		int r = Math.min(255, Math.round((face >> 16 & 0xFF) * DEPTH_LIGHT));
		int g = Math.min(255, Math.round((face >> 8 & 0xFF) * DEPTH_LIGHT));
		int b = Math.min(255, Math.round((face & 0xFF) * DEPTH_LIGHT));
		return r << 16 | g << 8 | b;
	}

	private static float easeOutBack(float t) {
		float c1 = 1.70158f, c3 = c1 + 1;
		return 1 + c3 * (float) Math.pow(t - 1, 3) + c1 * (float) Math.pow(t - 1, 2);
	}

	/** The glow's colour around words of the given colour: a deeper shade of theirs, like neon, or the one picked for it. */
	private static int glowOf(int words) {
		SkyLyricsConfig cfg = SkyLyricsConfig.get();
		return cfg.glowPick ? cfg.glowColor : WorldWords.neon(words);
	}

	static int mix(int a, int b, float t) {
		t = Mth.clamp(t, 0, 1);
		int r = Math.round(Mth.lerp(t, a >> 16 & 0xFF, b >> 16 & 0xFF));
		int g = Math.round(Mth.lerp(t, a >> 8 & 0xFF, b >> 8 & 0xFF));
		int bl = Math.round(Mth.lerp(t, a & 0xFF, b & 0xFF));
		return r << 16 | g << 8 | bl;
	}
}
