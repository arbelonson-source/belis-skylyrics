package dev.beli.skylyrics;

import java.nio.file.Path;
import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
//? if fabric {
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
//? if >=26.1 {
/*import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
*///?} else {
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
//?}
//? if >=1.21.6 {
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
//?} else if >=1.21.2 {
/*import net.fabricmc.fabric.api.client.rendering.v1.HudLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.IdentifiedLayer;
*///?} else {
/*import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.DeltaTracker;
*///?}
//? if >=26.1 {
/*import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
*///?} else {
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
//?}
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.loader.api.FabricLoader;
//?}
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.locale.Language;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import dev.beli.skylyrics.util.Steps;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.beli.skylyrics.config.KeyMigration;
import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.dev.DevTestHook;
import dev.beli.skylyrics.gui.IntroScreen;
import dev.beli.skylyrics.gui.LibraryScreen;
import dev.beli.skylyrics.gui.Narration;
import dev.beli.skylyrics.gui.SkyLyricsScreen;
import dev.beli.skylyrics.lyrics.FallbackSource;
import dev.beli.skylyrics.lyrics.LrclibClient;
import dev.beli.skylyrics.lyrics.Lyrics;
import dev.beli.skylyrics.lyrics.LyricsService;
import dev.beli.skylyrics.lyrics.NeteaseClient;
import dev.beli.skylyrics.lyrics.SitesDown;
import dev.beli.skylyrics.media.ChosenSource;
import dev.beli.skylyrics.media.HeardLibrary;
import dev.beli.skylyrics.media.Library;
import dev.beli.skylyrics.media.MacMediaSource;
import dev.beli.skylyrics.media.MediaSource;
import dev.beli.skylyrics.media.MediaTracker;
import dev.beli.skylyrics.media.MprisSource;
import dev.beli.skylyrics.media.SpotifyLibrary;
import dev.beli.skylyrics.media.SpotifyPace;
import dev.beli.skylyrics.media.SpotifyWebSource;
import dev.beli.skylyrics.media.Track;
import dev.beli.skylyrics.media.WindowsMediaSource;
import dev.beli.skylyrics.render.ViewLock;
import dev.beli.skylyrics.render.AlbumArt;
import dev.beli.skylyrics.render.CoverCache;
import dev.beli.skylyrics.render.HatLayer;
import dev.beli.skylyrics.render.LyricsRenderer;
import dev.beli.skylyrics.render.MenuRoom;
import dev.beli.skylyrics.render.NowPlayingHud;
import dev.beli.skylyrics.render.PhotoMode;
import dev.beli.skylyrics.render.RecordCard;
import dev.beli.skylyrics.render.SkyEffects;
import dev.beli.skylyrics.update.Updater;
import dev.beli.skylyrics.util.Guard;
import dev.beli.skylyrics.util.Platform;

//? if fabric {
public final class SkyLyricsClient implements ClientModInitializer {
//?} else {
/*public final class SkyLyricsClient {
*///?}
	public static final String MOD_ID = "skylyrics";
	public static final Logger LOG = LoggerFactory.getLogger("SkyLyrics");

	private static SkyLyricsClient instance;

	private MediaTracker tracker;
	private SpotifyWebSource spotify;
	private Library library;
	private HeardLibrary heard;
	private LyricsService lyrics;
	private AlbumArt art;
	private CoverCache covers;
	private LyricsRenderer renderer;
	/** A world left on any thread, let go of on the game thread. */
	private WorldLeave leaving;
	// A fresh press of the attack key in the world, from the clicks the game attacks with (see AttackPress)
	private final AttackPress attackPress = new AttackPress();
	// Held keys repeat their click; how each of our keys takes that (see KeyPresses.of)
	private final java.util.Map<KeyMapping, KeyPresses> presses = new java.util.HashMap<>();
	// Our screens close on their own key's press; held on, its repeats must not open them straight back
	private final ClosedByKey settingsClosed = new ClosedByKey();
	private final ClosedByKey libraryClosed = new ClosedByKey();
	private SkyEffects sky;
	private NowPlayingHud hud;
	private RecordCard card;
	private DevTestHook testHook;
	//? if <1.21.2 {
	/*// Whether GuiMixin already drew the lyrics / the bar and card this frame (1.21.1 only)
	private boolean lyricsLayered, barLayered;
	*///?}

	private KeyMapping openSettings;
	private KeyMapping openLibrary;
	private KeyMapping toggleLyrics;
	private KeyMapping showNowPlaying;
	private KeyMapping playPause;
	private KeyMapping nextTrack;
	private KeyMapping previousTrack;
	private KeyMapping lyricsLate;
	private KeyMapping lyricsEarly;
	private KeyMapping lockView;
	private KeyMapping sayLineKey;
	private KeyMapping photo;
	private SayLine sayLine;
	/** Whether the library key has been checked against the shader toggle yet. */
	private boolean keysChecked;

	public static SkyLyricsClient get() {
		return instance;
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	/** What a new song sets going, one step at a time: one failing step must not cost the song its lyrics or cover. */
	public static void trackChanged(Track track, Runnable cover, Runnable heard, Runnable lyrics, Runnable flash) {
		java.util.function.BiConsumer<String, RuntimeException> failed =
				(step, e) -> LOG.warn("Track change step '{}' failed, going on with the rest: {}", step, dev.beli.skylyrics.util.LogText.of(e));
		// The tracker already shows the new title: the cover goes first, so the last song's is not drawn beside it while the rest runs
		Steps.run("cover", cover, failed);
		Steps.run("heard", heard, failed);
		Steps.run("lyrics", lyrics, failed);
		Steps.run("flash", flash, failed);
	}

	/** Sets what the tracker's news about the song sets going: the cover, the Recently heard list, the lyrics and the bar's song flash. */
	public static void listen(MediaTracker tracker, java.util.function.Consumer<Track> cover, java.util.function.Consumer<Track> heard,
			java.util.function.Consumer<Track> lyrics, Runnable flash) {
		// The tracker has already stored this song and will not call again for it, so one failing step must not cost the song its lyrics or cover
		tracker.onTrackChange(track -> trackChanged(track, () -> cover.accept(track), () -> heard.accept(track), () -> lyrics.accept(track), flash));
		// The same song with a late length, cover or artist: looked up again and remembered with it, but its name was
		// already shown, and showing it again would cover the line being sung
		tracker.onDetailsChange(track -> trackChanged(track, () -> cover.accept(track), () -> heard.accept(track), () -> lyrics.accept(track), () -> { }));
		tracker.onCoverChange(track -> {
			java.util.function.BiConsumer<String, RuntimeException> failed =
					(step, e) -> LOG.warn("Cover change step '{}' failed: {}", step, dev.beli.skylyrics.util.LogText.of(e));
			// The cover only: the lyrics and the song flash are already running for this song
			Steps.run("cover", () -> cover.accept(track), failed);
		});
	}

	//? if fabric {
	@Override
	//?}
	public void onInitializeClient() {
		instance = this;
		SkyLyricsConfig cfg = SkyLyricsConfig.get();
		String version = java.util.Objects.requireNonNullElse(Platform.modVersion(MOD_ID), "dev");
		Path cache = Platform.gameDir().resolve(".cache").resolve(MOD_ID);

		spotify = new SpotifyWebSource(() -> SkyLyricsConfig.get().spotifyClientId, cache.resolve("spotify-login.json"),
				SkyLyricsClient::anyoneLooking);
		library = windows() || mac() ? new SpotifyLibrary(spotify) : new SpotifyLibrary(spotify, MprisSource::openInSpotify);
		heard = new HeardLibrary(cache.resolve("heard.json"), () -> SkyLyricsConfig.get().recentSongs,
				windows() || mac() ? HeardLibrary.NO_OPENER : HeardLibrary.MPRIS);
		MediaSource reader = musicSource(cache);
		String readerName = reader.getClass().getSimpleName();
		// Lyrics come from LRCLIB first, then NetEase (the FallbackSource below)
		Guard.setContext(() -> dev.beli.skylyrics.util.ErrorContext.tag(version, SkyLyricsConfig.get().layout, "LRCLIB+NetEase", readerName));
		MediaSource music = new ChosenSource(reader, spotify, () -> SkyLyricsConfig.get().preferredPlayer);
		tracker = new MediaTracker(music, () -> SkyLyricsConfig.get().demoMode);
		// With Lyrics off nothing shows them or a cover, so no song goes to the lyrics sites or a cover server meanwhile.
		// SitesDown passes every call on; only a test check's "sitesdown on" makes the sites unreachable
		lyrics = new LyricsService(new FallbackSource(new SitesDown(new LrclibClient(version), "LRCLIB"),
				new SitesDown(new NeteaseClient(version), "NetEase")), cache,
				() -> SkyLyricsConfig.get().enabled, () -> SkyLyricsConfig.get().showRomaji, track -> SkyLyricsConfig.get().songOffset(track) != 0);
		art = new AlbumArt(() -> SkyLyricsConfig.get().enabled);
		covers = new CoverCache(cache.resolve("covers"));
		renderer = new LyricsRenderer(tracker, lyrics, art);
		leaving = new WorldLeave(renderer::onLeaveWorld);
		hud = new NowPlayingHud(tracker, lyrics, art);
		card = new RecordCard(tracker, art, hud);

		// The player's name as the Now playing line gives it ("Brave"; to the Linux reader every Chromium-based browser is "chromium"),
		// set by the tracker before it tells of the song
		listen(tracker, art::load, track -> heard.record(track, tracker.sourceName()), lyrics::load, hud::flash);
		tracker.start(500);

		registerKeys();
		sky = new SkyEffects(renderer, lyrics, art, tracker);
		// NeoForge: the same hookups are made by neoforge/SkyLyricsNeoForge from its events, through the methods below
		//? if fabric {
		//? if >=26.1 {
		/*LevelRenderEvents.COLLECT_SUBMITS.register(sky::render);
		LevelRenderEvents.COLLECT_SUBMITS.register(renderer::renderEarly);
		LevelRenderEvents.END_MAIN.register(renderer::renderLate);
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, entityRenderer, layers, context) -> {
		*///?} else {
		//? if >=1.21.9 {
		WorldRenderEvents.BEFORE_ENTITIES.register(sky::render);
		WorldRenderEvents.BEFORE_ENTITIES.register(renderer::renderEarly);
		WorldRenderEvents.END_MAIN.register(renderer::renderLate);
		//?} else {
		/*// Before 1.21.9 the buffers and matrices only exist from here on, so everything is drawn into them
		WorldRenderEvents.AFTER_ENTITIES.register(sky::render);
		WorldRenderEvents.AFTER_ENTITIES.register(renderer::renderEarly);
		WorldRenderEvents.AFTER_ENTITIES.register(renderer::renderLate);
		*///?}
		LivingEntityFeatureRendererRegistrationCallback.EVENT.register((type, entityRenderer, layers, context) -> {
		//?}
			//? if >=1.21.9 {
			if (entityRenderer instanceof AvatarRenderer<?> avatar) {
			//?} else {
			/*if (entityRenderer instanceof PlayerRenderer avatar) {
			*///?}
				Guard.run("hat layer", () -> layers.register(new HatLayer(avatar, renderer)));
			}
		});
		//? if >=26.4 {
		/*// 26.4 hands the HUD pass only the drawing context: the frame's time comes from it
		HudElementRegistry.addFirst(id("lyrics"), g -> renderer.renderHud(g, g.deltaTracker()));
		// Under the sleep fade (it comes right after the boss bars) and so under the action bar text and the chat, which
		// stay readable when the bar sits at the bottom. Attached to the boss bars' slot, so F1 still hides them.
		HudElementRegistry.attachElementAfter(VanillaHudElements.BOSS_BAR, id("now_playing"), g -> hud.render(g, g.deltaTracker()));
		HudElementRegistry.attachElementAfter(VanillaHudElements.BOSS_BAR, id("record_card"), g -> card.render(g, g.deltaTracker()));
		*///?} else if >=1.21.6 {
		HudElementRegistry.addFirst(id("lyrics"), renderer::renderHud);
		// Under the sleep fade (it comes right after the boss bars) and so under the action bar text and the chat, which
		// stay readable when the bar sits at the bottom. Attached to the boss bars' slot, so F1 still hides them.
		HudElementRegistry.attachElementAfter(VanillaHudElements.BOSS_BAR, id("now_playing"), hud::render);
		HudElementRegistry.attachElementAfter(VanillaHudElements.BOSS_BAR, id("record_card"), card::render);
		//?} else if >=1.21.2 {
		/*HudLayerRegistrationCallback.EVENT.register(layers -> {
			layers.attachLayerBefore(IdentifiedLayer.MISC_OVERLAYS, id("lyrics"), renderer::renderHud);
			// Under the sleep fade (it comes right after the boss bars) and so under the action bar text and the chat, which
			// stay readable when the bar sits at the bottom. Attached to the boss bars' slot, so F1 still hides them.
			layers.attachLayerAfter(IdentifiedLayer.BOSS_BAR, id("now_playing"), hud::render);
			layers.attachLayerAfter(IdentifiedLayer.BOSS_BAR, id("record_card"), card::render);
		});
		*///?} else {
		/*// 1.21.1's HUD layers aren't hooked by Fabric, and this callback fires after the chat. GuiMixin draws these before
		// the chat and the action bar text instead, and the callback only draws what the mixin didn't (it didn't apply, or the
		// HUD layers were skipped this frame).
		HudRenderCallback.EVENT.register((g, delta) -> {
			if (!lyricsLayered) {
				renderer.renderHud(g, delta);
			}
			lyricsLayered = false;
		});
		HudRenderCallback.EVENT.register((g, delta) -> {
			if (!barLayered) {
				hud.render(g, delta);
				card.render(g, delta);
			}
			barLayered = false;
		});
		*///?}
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> Guard.run("title screen hookup", () -> {
			if (screen instanceof TitleScreen) {
				if (!cfg.introSeen) {
					client.execute(() -> Guard.run("intro screen", () -> {
						//? if >=26.2 {
						/*if (IntroScreen.shouldOpen(client.gui.screen(), screen)) {
							client.gui.setScreen(new IntroScreen(screen));
						}
						*///?} else {
						if (IntroScreen.shouldOpen(client.screen, screen)) {
							client.setScreen(new IntroScreen(screen));
						}
						//?}
					}));
				}
				//? if >=26.4 {
				/*ScreenEvents.afterExtract(screen).register((s, g) -> renderTitle(s, g));
				*///?} else if >=26.1 {
				/*ScreenEvents.afterExtract(screen).register((s, g, mouseX, mouseY, delta) -> renderTitle(s, g));
				*///?} else {
				ScreenEvents.afterRender(screen).register((s, g, mouseX, mouseY, delta) -> renderTitle(s, g));
				//?}
			}
		}));
		ClientTickEvents.END_CLIENT_TICK.register(this::tick);
		// The attack key's clicks as the game is about to attack with them, before it uses them up; never cancels the attack
		ClientPreAttackCallback.EVENT.register((client, player, clicks) -> {
			Guard.run("attack key clicks", () -> attackPress.clicked(clicks));
			return false;
		});
		// A locked view pins wherever you look first in a new world, never a stale spot from the last one. A leave the game
		// thread hasn't applied yet goes first, so it can't clear the new world's fresh state
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> leaving.joined(() -> {
			Guard.run("view lock on join", ViewLock::joined);
			Guard.run("lyrics on join", renderer::onJoinWorld);
			Guard.run("sky on join", sky::onJoinWorld);
		}));
		// Don't keep the old world's level alive on the title screen. Fabric calls this on the network thread when the
		// connection closes or drops, while a frame may still be drawing the old world's words and stars, and just before
		// Minecraft empties the game thread's task queue: it is only noted here, and the next tick lets go (WorldLeave)
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> leaving.left());
		if (DevTestHook.enabled()) {
			testHook = new DevTestHook();
			ClientTickEvents.END_CLIENT_TICK.register(client -> Guard.run("test hook tick", () -> testHook.tick(client)));
		}
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> shutdown());
		//?}
		Language startsIn = Language.getInstance();
		startLanguage = new StartLanguage(startsIn, startsIn instanceof ClientLanguage);
		Updater.start(cfg.updatesAtStart(), version); // not the defaults of a settings file that could not be read
		if (Platform.isModLoaded("exordium")) {
			LOG.info("Exordium is installed: it redraws the HUD less often, so the lyrics may trail behind when you turn. Turn off Exordium's HUD buffering if they do.");
		}
		LOG.info("Beli's SkyLyrics {} ready (placement {}, demo {}) {}", version, cfg.placement, cfg.demoMode, Guard.contextTag());
	}

	//? if neoforge {
	/*// What NeoForge's events call, in the places Fabric's registrations above point at

	public void clientTick(Minecraft client) {
		tick(client);
	}

	public void attackClicked() {
		Guard.run("attack key clicks", () -> attackPress.clicked(1));
	}

	public void joinedWorld() {
		leaving.joined(() -> {
			Guard.run("view lock on join", ViewLock::joined);
			Guard.run("lyrics on join", renderer::onJoinWorld);
			Guard.run("sky on join", sky::onJoinWorld);
		});
	}

	public void leftWorld() {
		leaving.left();
	}

	public void stopping() {
		shutdown();
	}

	public void titleScreenOpened(Minecraft client, Screen screen) {
		if (!SkyLyricsConfig.get().introSeen) {
			client.execute(() -> Guard.run("intro screen", () -> {
				if (IntroScreen.shouldOpen(client.screen, screen)) {
					client.setScreen(new IntroScreen(screen));
				}
			}));
		}
	}

	public void titleScreenDrawn(Screen screen, GuiGraphics g) {
		renderTitle(screen, g);
	}

	public java.util.Collection<KeyMapping> keyMappings() {
		return presses.keySet();
	}

	public RecordCard card() {
		return card;
	}
	*///?}

	/** Lyrics on the main menu, in the gap under its lowest button (the copyright line at the very bottom is a button too). */
	private void renderTitle(Screen screen, GuiGraphics g) {
		Guard.run("title screen lyrics", () -> drawTitle(screen, g));
	}

	private void drawTitle(Screen screen, GuiGraphics g) {
		// The buttons are walked only on frames that draw a line under them
		renderer.renderMenu(g, () -> titleSpace(screen));
	}

	private static LyricsRenderer.MenuSpace titleSpace(Screen screen) {
		int bottom = screen.height - TITLE_FOOTER;
		java.util.List<int[]> buttons = new java.util.ArrayList<>();
		//? if neoforge {
		/*for (AbstractWidget widget : screen.children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast).toList()) {
		*///?} else if >=26.1 {
		/*for (AbstractWidget widget : Screens.getWidgets(screen)) {
		*///?} else {
		for (AbstractWidget widget : Screens.getButtons(screen)) {
		//?}
			if (widget.visible) {
				buttons.add(new int[] {widget.getX(), widget.getWidth(), widget.getBottom()});
			}
		}
		MenuRoom.Room room = MenuRoom.of(screen.width, bottom, buttons.toArray(new int[0][]));
		return new LyricsRenderer.MenuSpace(room.top() + 4, bottom, room.maxWidth());
	}

	/** Room left at the bottom of the title screen for the version and copyright lines. */
	private static final int TITLE_FOOTER = 12;

	/** True on Windows, where the song comes from Windows' media controls instead of MPRIS. */
	public static boolean windows() {
		return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
	}

	/** True on macOS, where the song comes from asking Spotify and Music directly. */
	public static boolean mac() {
		return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("mac");
	}

	private static MediaSource musicSource(Path cache) {
		if (windows()) {
			return new WindowsMediaSource(() -> SkyLyricsConfig.get().preferredPlayer, cache.resolve("windows"), SkyLyricsClient::anyoneLooking);
		}
		if (mac()) {
			return new MacMediaSource(() -> SkyLyricsConfig.get().preferredPlayer, SkyLyricsClient::anyoneLooking);
		}
		return new MprisSource(() -> SkyLyricsConfig.get().preferredPlayer);
	}

	private void registerKeys() {
		//? if >=1.21.9 {
		KeyMapping.Category category = KeyMapping.Category.register(id("main"));
		//?} else {
		/*String category = "key.category.skylyrics.main";
		*///?}
		openSettings = key("open_settings", InputConstants.KEY_J, category);
		openLibrary = key("library", InputConstants.KEY_N, category);
		toggleLyrics = key("toggle", InputConstants.UNKNOWN.getValue(), category);
		showNowPlaying = key("now_playing", InputConstants.UNKNOWN.getValue(), category);
		playPause = key("play_pause", InputConstants.UNKNOWN.getValue(), category);
		nextTrack = key("next", InputConstants.UNKNOWN.getValue(), category);
		previousTrack = key("previous", InputConstants.UNKNOWN.getValue(), category);
		lyricsLate = key("lyrics_late", InputConstants.UNKNOWN.getValue(), category);
		lyricsEarly = key("lyrics_early", InputConstants.UNKNOWN.getValue(), category);
		lockView = key("lock_view", InputConstants.UNKNOWN.getValue(), category);
		sayLineKey = key("say_line", InputConstants.UNKNOWN.getValue(), category);
		sayLine = new SayLine(presses.get(sayLineKey));
		photo = key("photo", InputConstants.UNKNOWN.getValue(), category);
	}

	/**
	 * The library key was K until 0.6.2, which is also Iris's key for turning shaders on and off, so pressing it did both.
	 * Once, the first launch after the setting file lacks {@code keysMigrated}: if ours still sits on the same key as that
	 * toggle, move ours back to its default. A player who binds K again later keeps it.
	 */
	private static void moveOffShaderToggle(Minecraft client, KeyMapping ours, SkyLyricsConfig cfg) {
		if (!KeyMigration.due(cfg.keysMigrated)) {
			return;
		}
		boolean moved = false;
		for (KeyMapping other : client.options.keyMappings) {
			if (other != ours && other.getName().equals("iris.keybind.toggleShaders")
					&& KeyMigration.shouldMove(false, ours.saveString(), ours.getDefaultKey().getName(), other.saveString())) {
				ours.setKey(ours.getDefaultKey());
				moved = true;
			}
		}
		if (moved) {
			KeyMapping.resetMapping();
			client.options.save();
		}
		cfg.keysMigrated = true;
		cfg.save();
	}

	//? if >=1.21.9 {
	private KeyMapping key(String name, int code, KeyMapping.Category category) {
	//?} else {
	/*private KeyMapping key(String name, int code, String category) {
	*///?}
		//? if neoforge {
		/*// Registered by SkyLyricsNeoForge in the same RegisterKeyMappingsEvent that runs this
		KeyMapping mapping = (
		*///?} else if >=26.1 {
		/*KeyMapping mapping = KeyMappingHelper.registerKeyMapping(
		*///?} else {
		KeyMapping mapping = KeyBindingHelper.registerKeyBinding(
		//?}
				new KeyMapping("key.skylyrics." + name, code, category));
		presses.put(mapping, KeyPresses.of(name));
		return mapping;
	}

	/** How many times the key acts this tick (see {@link KeyPresses#of}). */
	private int acts(KeyMapping key) {
		return presses.get(key).acts(drain(key), key.isDown());
	}

	/** Whether the player's language is loaded yet, for the music player pop-up (see {@link #playerNoticeDue}). */
	private StartLanguage startLanguage;

	/** The update news, kept for chat until a world is open. */
	private Component updateLine;

	/**
	 * The game's client tick. Each part is a feature of its own under its own Guard: an error in one (say, a pop-up) turns
	 * only that part off for a few seconds and leaves the keys, the song and the rest of the tick running.
	 */
	private void tick(Minecraft client) {
		// Its own part, so a paused client tick doesn't keep the old world in memory meanwhile
		Guard.run("leaving a world", leaving::apply);
		Guard.run("tick: song screen", () -> watchScreen(client));
		Guard.run("tick: lyrics and cover upkeep", this::upkeep);
		Guard.run("tick: update news", () -> updateNews(client));
		Guard.run("tick: music player notice", () -> playerNotice(client));
		Guard.run("tick: attack key", () -> attackKey(client));
		Guard.run("tick: settings and library keys", () -> screenKeys(client));
		Guard.run("tick: lyrics keys", () -> lyricsKeys(client));
		Guard.run("tick: player keys", this::playerKeys);
		Guard.run("tick: timing keys", () -> timingKeys(client));
		Guard.run("tick: lock view key", () -> lockViewKey(client));
		Guard.run("tick: photo key", () -> photoKey(client));
	}

	private void watchScreen(Minecraft client) {
		//? if >=26.2 {
		/*Screen screen = client.gui.screen();
		*///?} else {
		Screen screen = client.screen;
		//?}
		// First, so nothing failing below can leave a joined world counted as still loading (it holds the World title back),
		// or the song readers' threads with an old answer to whether a song screen is open
		ViewLock.tick(screen != null);
		songScreen(isSongScreen(screen));
	}

	private void upkeep() {
		// Lyrics just turned back on (key, settings, or the file): the song that came while they were off is looked up now
		lyrics.wake();
		// A .lrc saved beside a local song while it plays (LRCGET, Picard) replaces the site's lyrics within a few seconds
		lyrics.checkLocalFile();
		// Songs whose lyrics an older version saved are asked about again once, after 10 s of them were played
		dev.beli.skylyrics.media.Snapshot now = tracker.snapshot();
		lyrics.played(now.track(), now.playing(), LyricsRenderer.songTime(tracker.positionMs(now), SkyLyricsConfig.get(), now.track()));
		art.wake();
		art.upload();
	}

	private void updateNews(Minecraft client) {
		// The update check runs in the background; its answer pops up once the player's language is loaded (after the loading
		// screen), and is told in chat once a world is open
		Updater.Notice update = Updater.takeNotice();
		if (update != null) {
			boolean blocked = update.needs() != null;
			Component title = Component.literal(blocked ? Tr.t("SkyLyrics %s needs %s", update.version(), update.needs())
					: update.downloaded() ? Tr.t("SkyLyrics %s downloaded", update.version())
					: Tr.t("SkyLyrics %s is out", update.version()));
			Component body = Component.literal(blocked ? Tr.t("Update %s to get it", update.what()) : update.downloaded() ? Tr.t("Restart Minecraft to use it") : Tr.t("Get it from the GitHub page"));
			toast(client, Pop.UPDATE, title, body);
			updateLine = Component.literal(blocked
					? Tr.t("SkyLyrics %s needs %s: update %s to get it", update.version(), update.needs(), update.what())
					: update.downloaded()
					? Tr.t("SkyLyrics %s is downloaded — restart Minecraft to use it", update.version())
					: Tr.t("SkyLyrics %s is out", update.version()));
		}
		if (client.player != null && updateLine != null) {
			Component line = updateLine;
			updateLine = null;
			sayInChat(client, line);
		}
	}

	/** A line in chat, read out too, like Minecraft's own ones (the F3 key messages, Open to LAN). */
	public static void sayInChat(Minecraft client, Component line) {
		//? if >=26.2 {
		/*client.gui.hud.getChat().addClientSystemMessage(line);
		*///?} else if >=26.1 {
		/*client.gui.getChat().addClientSystemMessage(line);
		*///?} else {
		client.gui.getChat().addMessage(line);
		//?}
		narrate(client, line, false);
	}

	private void playerNotice(Minecraft client) {
		if (playerNoticeDue(startLanguage.loaded(Language.getInstance()), tracker::takeReadFailure)) {
			KeyMapping settingsKey = openSettingsKey();
			Component title = Component.literal(tracker.networkDown() ? Tr.t("SkyLyrics can't reach the internet or Spotify") : Tr.t("SkyLyrics can't read your music player"));
			Component body = Component.literal(Tr.t("Open the settings (%s) → Music to see why", settingsKey == null ? "J" : settingsKey.getTranslatedKeyMessage().getString()));
			toast(client, Pop.PLAYER, title, body);
		}
	}

	/**
	 * Whether the "can't read your music player" pop-up comes now: {@code takeFailure} says whether it is due, and takes it
	 * if so (it comes once). It comes ten seconds into failing reads, which on a slow start is still on the loading screen,
	 * before the player's language is loaded: it waits for that, unused, like the update news, or its words were English.
	 */
	static boolean playerNoticeDue(boolean languageLoaded, java.util.function.BooleanSupplier takeFailure) {
		return languageLoaded && takeFailure.getAsBoolean();
	}

	private void attackKey(Minecraft client) {
		// A fresh press of the attack key in the world may knock a World word under the crosshair, a quick click too
		//? if >=26.2 {
		/*boolean inWorld = client.gui.screen() == null && client.player != null;
		*///?} else {
		boolean inWorld = client.screen == null && client.player != null;
		//?}
		if (attackPress.pressed(inWorld, client.options.keyAttack.isDown())) {
			renderer.swing();
		}
	}

	private void screenKeys(Minecraft client) {
		if (!keysChecked) {
			keysChecked = true;
			moveOffShaderToggle(client, openLibrary, SkyLyricsConfig.get());
		}
		if (settingsClosed.opens(drain(openSettings), heldNow(client, openSettings))) {
			//? if >=26.2 {
			/*if (client.gui.screen() == null) {
				client.gui.setScreen(new SkyLyricsScreen(null));
			*///?} else {
			if (client.screen == null) {
				client.setScreen(new SkyLyricsScreen(null));
			//?}
			}
		}
		if (libraryClosed.opens(drain(openLibrary), heldNow(client, openLibrary))) {
			//? if >=26.2 {
			/*if (client.gui.screen() == null) {
				client.gui.setScreen(new LibraryScreen(null));
			*///?} else {
			if (client.screen == null) {
				client.setScreen(new LibraryScreen(null));
			//?}
			}
		}
	}

	private void lyricsKeys(Minecraft client) {
		if (acts(toggleLyrics) > 0) {
			SkyLyricsConfig cfg = SkyLyricsConfig.get();
			cfg.enabled = !cfg.enabled;
			cfg.save();
			String message = cfg.enabled ? "skylyrics.lyrics.on" : "skylyrics.lyrics.off";
			tell(client, Component.translatable(message));
		}
		for (int i = acts(showNowPlaying); i > 0; i--) {
			hud.toggleForced();
		}
	}

	private void playerKeys() {
		if (acts(playPause) > 0) {
			tracker.playPause();
		}
		if (acts(nextTrack) > 0) {
			tracker.next();
		}
		if (acts(previousTrack) > 0) {
			tracker.previous();
		}
	}

	private void timingKeys(Minecraft client) {
		for (int i = acts(lyricsLate); i > 0; i--) {
			nudgeTiming(client, SYNC_STEP_MS);
		}
		for (int i = acts(lyricsEarly); i > 0; i--) {
			nudgeTiming(client, -SYNC_STEP_MS);
		}
	}

	private void lockViewKey(Minecraft client) {
		for (int i = acts(lockView); i > 0; i--) {
			SkyLyricsConfig cfg = SkyLyricsConfig.get();
			String message = ViewLock.press(cfg);
			cfg.save();
			tell(client, Component.translatable(message));
		}
		sayLine.tick(drain(sayLineKey), sayLineKey.isDown(), this::lineToSay, words -> narrate(client, words, true));
	}

	private void photoKey(Minecraft client) {
		if (acts(photo) > 0) {
			PhotoMode.press(client);
		}
	}

	/**
	 * What the key that reads the lyrics out says now, from the same song, lyrics and time the sky draws (the player's
	 * choice of showing unsynced lyrics and the song's timing included).
	 */
	private Component lineToSay() {
		SkyLyricsConfig cfg = SkyLyricsConfig.get();
		dev.beli.skylyrics.media.Snapshot now = tracker.snapshot();
		Track playing = now.track();
		Lyrics words = LyricsRenderer.shownKind(lyrics.snapshot().forSong(playing).lyrics(), cfg);
		return SayLine.phrase(cfg.enabled, playing, words, LyricsRenderer.songTime(tracker.positionMs(now), cfg, playing));
	}

	private static final int SYNC_STEP_MS = 100;

	/** Fixes the timing of just the song playing now, and says so above the hotbar. */
	private void nudgeTiming(Minecraft client, int ms) {
		Track track = tracker.track();
		if (track == Track.NONE) {
			tell(client, Component.translatable("skylyrics.timing.none"));
			return;
		}
		SkyLyricsConfig cfg = SkyLyricsConfig.get();
		cfg.setSongOffset(track, cfg.songOffset(track) + ms);
		cfg.save();
		tell(client, Component.translatable("skylyrics.timing.song", SkyLyricsScreen.seconds(cfg.songOffset(track))));
	}

	/**
	 * Says {@code message} above the hotbar, and to the Narrator, as Minecraft does with its own messages there ("Press
	 * Shift to dismount", "Saved hotbar"); written there alone, a Narrator user heard nothing when a key turned the
	 * lyrics off or moved their timing. The Narrator says a timing's unit as a word ("+0.10 seconds", not "+0.10 s").
	 */
	private static void tell(Minecraft client, Component message) {
		//? if >=26.2 {
		/*client.gui.hud.setOverlayMessage(message, false);
		*///?} else {
		client.gui.setOverlayMessage(message, false);
		//?}
		narrate(client, Narration.spoken(message), true);
	}

	/**
	 * The kinds of pop-up the mod shows, each with a place of its own: a pop-up takes the place of one of its kind still
	 * showing (the music player's, when its reason changes), never one of another kind or Minecraft's own. All in the
	 * place of Minecraft's periodic notices, the update news and "can't read your music player" coming at once on a slow
	 * start left only the second on screen.
	 */
	public enum Pop {
		UPDATE, PLAYER, SCREEN_FAULT;

		final SystemToast.SystemToastId id = new SystemToast.SystemToastId();
	}

	/**
	 * A pop-up in the corner, also read out by the Narrator: Minecraft doesn't read pop-ups, and the one saying the music
	 * player can't be read is told nowhere else.
	 */
	public static void toast(Minecraft client, Pop kind, Component title, Component body) {
		//? if >=26.2 {
		/*SystemToast.addOrUpdate(client.gui.toastManager(), kind.id, title, body);
		*///?} else {
		SystemToast.addOrUpdate(client.getToastManager(), kind.id, title, body);
		//?}
		narrate(client, title.copy().append(", ").append(body), false);
	}

	/**
	 * Hands {@code words} to the Narrator: {@code now} cuts in, as Minecraft's messages above the hotbar do, else they wait
	 * their turn like its lines in chat. Nothing is said with the Narrator off or set to chat only.
	 */
	private static void narrate(Minecraft client, Component words, boolean now) {
		//? if >=1.21.6 {
		if (now) {
			client.getNarrator().saySystemNow(words);
		} else {
			client.getNarrator().saySystemQueued(words);
		}
		//?} else {
		/*if (now) {
			client.getNarrator().sayNow(words);
		} else {
			client.getNarrator().say(words);
		}
		*///?}
	}

	/** Each step on its own, so one that fails neither crashes the game on its way out nor keeps the others from running. */
	private void shutdown() {
		Guard.run("closing: Spotify sign-in", spotify::cancelLogin);
		Guard.run("closing: music reader", tracker::shutdown);
		Guard.run("closing: lyrics", lyrics::shutdown);
		Guard.run("closing: recent songs", () -> heard.flush(2000)); // a write stuck on a network drive must not keep the game open
		Guard.run("closing: Spotify files", () -> spotify.awaitSaved(2000)); // a Sign out just before quitting still removes the sign-in file
		// A save still waiting for the writer, and the open settings screen's, which Minecraft closes after this event
		Guard.run("closing: settings", () -> SkyLyricsConfig.get().close(2000));
		Guard.run("closing: covers on screen", art::close);
		Guard.run("closing: cover files", covers::close);
	}

	public MediaTracker tracker() {
		return tracker;
	}

	/**
	 * Whether anything on screen shows the song, so Spotify Web has to be asked often: Lyrics on (the sky lyrics, the
	 * top bar, the Record card and the title screen lyrics all need it), or one of our screens open. Called off the
	 * render thread; a stale read only costs one poll.
	 */
	private static boolean anyoneLooking() {
		return looking(SkyLyricsConfig.get().enabled);
	}

	/**
	 * The same for a given Lyrics setting. The readers ask on their own thread, so the screen is the one the last game tick
	 * saw ({@link #songScreen}), never the game's own: the first read runs as the mod starts, and on 26.2 and later the
	 * game builds the GUI that holds its screen only after that.
	 */
	static boolean looking(boolean lyricsOn) {
		return SpotifyPace.looking(lyricsOn, songScreenOpen);
	}

	/** Whether one of the mod's screens (settings, song library, tour) was open at the last game tick; see {@link #looking}. */
	private static volatile boolean songScreenOpen;

	/** Called on the game thread each tick, with whether one of the mod's screens is open. */
	static void songScreen(boolean open) {
		songScreenOpen = open;
	}

	private static boolean isSongScreen(@org.jspecify.annotations.Nullable Screen screen) {
		return screen instanceof SkyLyricsScreen || screen instanceof LibraryScreen || screen instanceof IntroScreen
				|| screen instanceof dev.beli.skylyrics.gui.TapSyncScreen;
	}

	public SpotifyWebSource spotify() {
		return spotify;
	}

	public HeardLibrary heard() {
		return heard;
	}

	public Library library() {
		return library;
	}

	public LyricsService lyrics() {
		return lyrics;
	}

	public CoverCache covers() {
		return covers;
	}

	public AlbumArt art() {
		return art;
	}

	/** Our screens call this when their own key closes them, so its repeats while it is still held don't open them again. */
	public void closedWithKey(KeyMapping key) {
		if (key == openSettings) {
			settingsClosed.closed();
		} else if (key == openLibrary) {
			libraryClosed.closed();
		}
	}

	/** Whether the key the mapping is bound to is down on the keyboard right now (never for a mouse button or an unbound key). */
	private static boolean heldNow(Minecraft client, KeyMapping mapping) {
		//? if neoforge {
		/*InputConstants.Key key = mapping.getKey();
		*///?} else if >=26.1 {
		/*InputConstants.Key key = KeyMappingHelper.getBoundKeyOf(mapping);
		*///?} else {
		InputConstants.Key key = KeyBindingHelper.getBoundKeyOf(mapping);
		//?}
		//? if >=26.3 {
		/*return ClosedByKey.asksKeyboard(key.getType() == InputConstants.Type.KEYBOARD, key.getValue()) && InputConstants.isKeyDown(key.getValue());
		*///?} else if >=1.21.9 {
		return ClosedByKey.asksKeyboard(key.getType() == InputConstants.Type.KEYSYM, key.getValue()) && InputConstants.isKeyDown(client.getWindow(), key.getValue());
		//?} else {
		/*return ClosedByKey.asksKeyboard(key.getType() == InputConstants.Type.KEYSYM, key.getValue()) && InputConstants.isKeyDown(client.getWindow().getWindow(), key.getValue());
		*///?}
	}

	/** The key that opens the settings, so the screen can close on it too. */
	public KeyMapping openSettingsKey() {
		return openSettings;
	}

	/** The key that opens the song library, so the screen can close on it too. */
	public KeyMapping libraryKey() {
		return openLibrary;
	}

	public LyricsRenderer renderer() {
		return renderer;
	}

	/** The sky effects, for the dev test hook. */
	public SkyEffects sky() {
		return sky;
	}

	public NowPlayingHud hud() {
		return hud;
	}

	//? if <1.21.2 {
	/*// From GuiMixin, before the HUD's first layer
	public void drawLyricsLayer(GuiGraphics g, DeltaTracker delta) {
		if (renderer != null) {
			renderer.renderHud(g, delta);
			lyricsLayered = true;
		}
	}

	// From GuiMixin, just before the sleep fade, so the fade, the chat and the action bar text stay over the bar and the card
	public void drawBarLayer(GuiGraphics g, DeltaTracker delta) {
		if (hud != null && card != null) {
			// This runs with the HUD hidden too: a photo key's frame must not start the bar and the card fading out
			if (!PhotoMode.framing()) {
				hud.render(g, delta);
				card.render(g, delta);
			}
			barLayered = true;
		}
	}
	*///?}

	private static int drain(KeyMapping key) {
		int clicks = 0;
		while (key.consumeClick()) {
			clicks++;
		}
		return clicks;
	}

}
