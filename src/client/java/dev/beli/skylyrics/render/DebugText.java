package dev.beli.skylyrics.render;

import java.util.List;
import java.util.function.ToIntFunction;

import org.jspecify.annotations.Nullable;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.config.SkyLyricsConfig.BarPosition;
import net.minecraft.client.Minecraft;

/**
 * The debug screen's (F3) text as the game drew it last: one box per line (left, top, right, bottom, in GUI units), for
 * its left and its right column, so a bar or a Record card at the bottom can tell whether it would sit on that text, and a
 * bar or card anywhere can keep clear of the lines a player pinned to show with F3 closed (1.21.9 and later). How much F3 shows
 * depends on the game version and the mods (on 1.21.1 its left column nearly fills a GUI scale 3 screen, on 1.21.11 it
 * stops well above a bottom bar at GUI scale 2), so it is measured as the game draws each column, not guessed. From 26.3
 * F3 can be drawn smaller than the rest of the game ({@link #f3Scale}); its lines are then measured in its own units and
 * shrunk to GUI units as the game shrinks them. From 26.4 F3 is drawn in groups (titled boxes of facts and lines) and
 * each group is kept as one box ({@link #groupDrawn}).
 */
public final class DebugText {
	/** The game puts each line this far below the one before, its first 2 down and 2 in from its side of the screen. */
	static final int LINE_H = 9, INSET = 2;

	private static volatile float[][] left = new float[0][], right = new float[0][];
	/** When each column was drawn last and the time before, for {@link DrawnLately}. */
	private static volatile long leftAt, rightAt, leftBefore, rightBefore;

	private DebugText() {
	}

	/**
	 * Called as the game draws one of F3's columns (DebugScreenOverlayMixin), with its lines, the screen's width and the
	 * game's font. It only measures while a bar or a Record card could need it ({@link #measures}).
	 */
	public static void drawn(List<String> lines, boolean leftColumn, int guiWidth, ToIntFunction<String> width) {
		Minecraft mc = Minecraft.getInstance();
		if (!measures(SkyLyricsConfig.get(), NowPlayingHud.f3Open(mc))) {
			return;
		}
		long now = System.nanoTime();
		Frame frame = frame(mc, guiWidth, mc.getWindow().getGuiScaledHeight());
		record((leftColumn ? LEFT : RIGHT).boxes(lines, leftColumn, frame, width, now), leftColumn, now);
	}

	/**
	 * Called as the game starts laying out F3's columns (26.4 and later, DebugScreenOverlayMixin): from 26.4 F3 is drawn in
	 * groups, each a titled box of facts and lines ({@link #groupDrawn}), and the boxes of one frame are kept once it ends
	 * ({@link #groupsDone}). It only collects while a bar or a Record card could need it ({@link #measures}).
	 */
	public static void groupsStarted(int guiWidth) {
		Minecraft mc = Minecraft.getInstance();
		if (measures(SkyLyricsConfig.get(), NowPlayingHud.f3Open(mc))) {
			GROUPS.start(frame(mc, guiWidth, mc.getWindow().getGuiScaledHeight()));
		}
	}

	/**
	 * Called as the game draws one of F3's groups (26.4 and later): its box as the game gives it back (left, top, width and
	 * height of its text, in F3's units), its column, and whether it has a coloured strip at the screen's edge.
	 */
	public static void groupDrawn(boolean leftColumn, int x, int y, int w, int h, boolean accent) {
		GROUPS.add(leftColumn, x, y, w, h, accent);
	}

	/** Called once the game has drawn F3 for this frame (26.4 and later): keeps the groups' boxes it drew. */
	public static void groupsDone() {
		GROUPS.end(System.nanoTime());
	}

	/** F3's groups of the frame being drawn (render thread only). */
	static final Groups GROUPS = new Groups();

	/**
	 * F3's groups as 26.4 draws them, one box each, gathered over a frame and kept for both columns at its end. A column
	 * with the same boxes as the frame before keeps the same array, so {@link #recent} doesn't put them together again.
	 */
	static final class Groups {
		private final java.util.ArrayList<float[]> left = new java.util.ArrayList<>(), right = new java.util.ArrayList<>();
		private float[][] lastLeft = new float[0][], lastRight = new float[0][];
		private @Nullable Frame frame;

		void start(Frame frame) {
			this.frame = frame;
			left.clear();
			right.clear();
		}

		void add(boolean leftColumn, int x, int y, int w, int h, boolean accent) {
			if (frame != null) {
				(leftColumn ? left : right).add(groupBox(leftColumn, x, y, w, h, accent, frame.width()));
			}
		}

		void end(long now) {
			Frame f = frame;
			if (f == null) {
				return;
			}
			frame = null;
			if (left.isEmpty() && right.isEmpty()) {
				// No group seen this frame (the group hook didn't apply, or a mod draws F3 its own way): that is not an F3
				// with no text, so nothing is recorded and the bar keeps to its estimate of where F3's text is
				return;
			}
			lastLeft = same(lastLeft, inGui(left.toArray(new float[0][]), f.shrink()));
			lastRight = same(lastRight, inGui(right.toArray(new float[0][]), f.shrink()));
			record(lastLeft, true, now);
			record(lastRight, false, now);
		}

		private static float[][] same(float[][] before, float[][] now) {
			return java.util.Arrays.deepEquals(before, now) ? before : now;
		}
	}

	/**
	 * One of 26.4's F3 groups as the game draws it, in F3's units: the game hands back the box of its title and text
	 * ({@code x}, {@code y}, {@code w}, {@code h}) and fills a background one unit wider all round; a group with an accent
	 * colour also has a strip at the very edge of the screen on its side, which the box then reaches.
	 */
	static float[] groupBox(boolean leftColumn, int x, int y, int w, int h, boolean accent, int f3Width) {
		float l = x - 1, r = x + w + 1;
		if (accent) {
			if (leftColumn) {
				l = 0;
			} else {
				r = f3Width;
			}
		}
		return new float[] {l, y - 1, r, y + h + 1};
	}

	/** How long a line's width is trusted while its text stays the same: a font change shows within this. */
	static final long REMEASURE_NS = 100_000_000L;

	/** The left and right column's last widths (render thread only). */
	static final Column LEFT = new Column(), RIGHT = new Column();

	/**
	 * One column's lines as last measured, so a frame of F3 only measures the lines whose text changed (the game has just
	 * measured them all itself): most of F3 stays the same from one frame to the next. Every line is measured again at
	 * least every {@link #REMEASURE_NS}, so a new font can't leave old widths behind.
	 */
	static final class Column {
		private String[] lines = new String[0];
		private int[] widths = new int[0];
		private long measuredAt;
		private @Nullable Frame frame;
		private float[][] boxes = new float[0][];

		/** This column's line boxes for the game's {@code lines} in {@code frame}, the same as {@link DebugText#boxes(int[], boolean, Frame)}. */
		float[][] boxes(List<String> lines, boolean leftColumn, Frame frame, ToIntFunction<String> width, long now) {
			int n = lines.size();
			boolean fresh = this.frame != null && now - measuredAt < REMEASURE_NS && n == this.lines.length;
			if (!fresh) {
				this.lines = new String[n];
				measuredAt = now;
			}
			int[] widths = new int[n];
			boolean same = fresh && frame.equals(this.frame);
			for (int i = 0; i < n; i++) {
				String line = lines.get(i);
				if (fresh && java.util.Objects.equals(line, this.lines[i])) {
					widths[i] = this.widths[i];
					continue;
				}
				widths[i] = line == null || line.isEmpty() ? -1 : width.applyAsInt(line);
				this.lines[i] = line;
				same = same && widths[i] == this.widths[i];
			}
			if (!same) {
				this.boxes = DebugText.boxes(widths, leftColumn, frame);
				this.widths = widths;
				this.frame = frame;
			}
			return this.boxes;
		}
	}

	/**
	 * F3's own screen: its width and height in the units it is drawn in, and how big one of them is in GUI units (1, or
	 * less when F3 is drawn smaller than the rest of the game).
	 */
	record Frame(int width, int height, float shrink) {}

	/**
	 * The scale the game draws F3 at, from the GUI Scale on its Debug Options screen (F3 + F6; 26.3 and later, before
	 * which F3 always has the game's GUI scale): Unchanged (-1) keeps the GUI scale, Auto (0, as a new game has it) is
	 * half the biggest GUI scale the window allows, any other value is that scale as far as the window allows. F3 is
	 * only ever drawn smaller than the rest of the game, never bigger, so at 1280x720 and GUI scale 3 Auto draws F3 at
	 * scale 1, a third of the bar's size.
	 *
	 * @param option the Debug Options screen's GUI Scale
	 * @param windowScale the window's GUI scale for that option, as the game works it out (Window.calculateScale, with
	 *        Auto's 0 for -1 too)
	 */
	static int f3Scale(int option, int guiScale, int windowScale) {
		int scale = option == -1 ? guiScale : option == 0 ? windowScale / 2 : windowScale;
		return scale > 0 && scale < guiScale ? scale : guiScale;
	}

	/**
	 * F3's frame for F3 drawn at {@code f3Scale} on a screen {@code guiWidth} x {@code guiHeight} in GUI units at GUI scale
	 * {@code guiScale}, in a window {@code windowWidth} x {@code windowHeight} pixels: at a smaller scale the game lays F3
	 * out on the window divided by that scale and shrinks it about the top left corner.
	 */
	static Frame frame(int guiWidth, int guiHeight, int guiScale, int f3Scale, int windowWidth, int windowHeight) {
		if (f3Scale <= 0 || f3Scale >= guiScale) {
			return new Frame(guiWidth, guiHeight, 1);
		}
		return new Frame(windowWidth / f3Scale, windowHeight / f3Scale, f3Scale / (float) guiScale);
	}

	/** F3's frame now, on a screen {@code guiWidth} x {@code guiHeight} in GUI units. */
	static Frame frame(Minecraft mc, int guiWidth, int guiHeight) {
		//? if >=26.3 {
		/*com.mojang.blaze3d.platform.Window window = mc.getWindow();
		int option = mc.options.debugGuiScale().get();
		int guiScale = window.getGuiScale();
		int scale = f3Scale(option, guiScale, window.calculateScale(Math.max(0, option), mc.isEnforceUnicode()));
		return frame(guiWidth, guiHeight, guiScale, scale, window.getWidth(), window.getHeight());
		*///?} else {
		return new Frame(guiWidth, guiHeight, 1);
		//?}
	}

	/** One column's line boxes as the game draws them in F3's {@code frame}, in GUI units. */
	static float[][] boxes(int[] widths, boolean leftColumn, Frame frame) {
		return inGui(boxes(widths, leftColumn, frame.width()), frame.shrink());
	}

	/** Boxes in F3's units (given as the game lays them out) as GUI units: shrunk about the screen's top left corner. */
	static float[][] inGui(float[][] boxes, float shrink) {
		if (shrink != 1) {
			for (float[] box : boxes) {
				for (int i = 0; i < box.length; i++) {
					box[i] *= shrink;
				}
			}
		}
		return boxes;
	}

	/** Keeps one column's line boxes as the game drew them at {@code now}. */
	static void record(float[][] boxes, boolean leftColumn, long now) {
		if (leftColumn) {
			left = boxes;
			leftBefore = leftAt;
			leftAt = now;
		} else {
			right = boxes;
			rightBefore = rightAt;
			rightAt = now;
		}
	}

	/**
	 * Whether F3's text is measured as the game draws it. With F3 open, while a bar or a Record card at the bottom could need
	 * it (at the top they hide for F3 anyway). With F3 closed the game draws only the lines a player pinned to show always
	 * (1.21.9 and later, in the debug options screen), in the top corners, so then for a bar or a card anywhere.
	 */
	static boolean measures(SkyLyricsConfig cfg, boolean f3Open) {
		boolean bar = cfg.nowPlayingHud && (!f3Open || cfg.barPosition == BarPosition.BOTTOM);
		boolean card = cfg.recordCard && (!f3Open || !RecordCard.topCorner(cfg.cardCorner));
		return cfg.enabled && (bar || card);
	}

	/**
	 * The boxes of one column's lines as the game draws them: line {@code i} at 2 + 9i down, 2 in from the left edge (or
	 * right-aligned 2 in from the right one), on a background one unit wider than its text all round and 9 tall. A line
	 * of width -1 is empty: the game skips it, but it still takes its row.
	 */
	static float[][] boxes(int[] widths, boolean leftColumn, int guiWidth) {
		int count = 0;
		for (int w : widths) {
			count += w >= 0 ? 1 : 0;
		}
		float[][] out = new float[count][];
		int k = 0;
		for (int i = 0; i < widths.length; i++) {
			int w = widths[i];
			if (w < 0) {
				continue;
			}
			int x = leftColumn ? INSET : guiWidth - INSET - w;
			int y = INSET + LINE_H * i;
			out[k++] = new float[] {x - 1, y - 1, x + w + 1, y + LINE_H - 1};
		}
		return out;
	}

	/**
	 * Both columns' line boxes, or null when the game hasn't drawn F3's text lately: a column it stopped drawing is taken
	 * as gone (F3 closed, or a mod draws F3 its own way), one it drew in its last frame still counts on a slow game
	 * ({@link DrawnLately}). The game draws F3 after the HUD, so the bar and the card always read the last frame's. Don't
	 * change the array it gives.
	 */
	static float @Nullable [][] recent(long now) {
		boolean l = DrawnLately.drawn(now, leftAt, leftBefore), r = DrawnLately.drawn(now, rightAt, rightBefore);
		if (!l && !r) {
			return null;
		}
		float[][] a = l ? left : NONE, b = r ? right : NONE;
		// Each column's boxes stay the same array while its lines do, so both together are put side by side only when one
		// of them changes, not every time the bar and the card look (up to three times a frame)
		Recent kept = recent;
		if (kept != null && kept.a == a && kept.b == b) {
			return kept.both;
		}
		float[][] both = new float[a.length + b.length][];
		System.arraycopy(a, 0, both, 0, a.length);
		System.arraycopy(b, 0, both, a.length, b.length);
		recent = new Recent(a, b, both);
		return both;
	}

	/**
	 * For the test hook ("debug where"): how many boxes of F3's text SkyLyrics saw drawn lately, and how far down each
	 * column's reach in GUI units, or that it saw none.
	 */
	public static String describe() {
		float[][] l = DrawnLately.drawn(System.nanoTime(), leftAt, leftBefore) ? left : null;
		float[][] r = DrawnLately.drawn(System.nanoTime(), rightAt, rightBefore) ? right : null;
		if (l == null && r == null) {
			return "none seen lately";
		}
		return "left " + reach(l) + ", right " + reach(r);
	}

	private static String reach(float @Nullable [][] boxes) {
		if (boxes == null) {
			return "not drawn";
		}
		float bottom = 0, wide = 0;
		for (float[] box : boxes) {
			bottom = Math.max(bottom, box[3]);
			wide = Math.max(wide, box[2] - box[0]);
		}
		return String.format(java.util.Locale.ROOT, "%d boxes down to %.1f, widest %.1f", boxes.length, bottom, wide);
	}

	/** No lines. */
	private static final float[][] NONE = new float[0][];

	/** The columns {@link #recent} last put together, and the boxes it gave: don't change them. */
	private record Recent(float[][] a, float[][] b, float[][] both) {}

	private static volatile @Nullable Recent recent;

	/**
	 * The least top at which something spanning {@code left} to {@code right} keeps {@link TopBarLayout#DODGE_GAP} below
	 * every line box its width reaches, so it sits under them however far down it starts; 0 when it reaches none.
	 */
	static float clearBelow(float[][] lines, float left, float right) {
		float clear = 0;
		for (float[] line : lines) {
			if (line[0] < right && line[2] > left) {
				clear = Math.max(clear, line[3] + TopBarLayout.DODGE_GAP);
			}
		}
		return clear;
	}

	/** Whether any of the line boxes overlaps the box (left, top, right, bottom). */
	static boolean covers(float[] box, float[][] lines) {
		for (float[] line : lines) {
			if (TopBarLayout.overlaps(line, box[0], box[1], box[2] - box[0], box[3] - box[1])) {
				return true;
			}
		}
		return false;
	}
}
