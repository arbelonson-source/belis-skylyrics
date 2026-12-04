package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.Font;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.lyrics.LyricLine;
import dev.beli.skylyrics.lyrics.Lyrics;

/**
 * The title screen's lyrics drawn for real (the whole of {@code drawContent} at the menu's wrap width, into a canvas that
 * notes where each row of text lands), put in the room {@link MenuRoom} leaves under the buttons at the scale
 * {@link LyricsRenderer#menuScale} gives: a line that wraps to two rows, with or without romaji, never reaches past the room.
 */
class MenuStackDrawnTest {
	private record Row(String text, float top, float bottom) {
	}

	/** Notes where each row of text lands, in the units of the stack (the anchor is 0). */
	private static final class Notes implements LyricsRenderer.Canvas {
		final List<Row> rows = new ArrayList<>();
		private final float[] ty = new float[64], ts = new float[64];
		private int depth;

		Notes() {
			ts[0] = 1;
		}

		@Override
		public void push(float x, float y, float scale, float angle) {
			ty[depth + 1] = ty[depth] + y * ts[depth];
			ts[depth + 1] = ts[depth] * scale;
			depth++;
		}

		@Override
		public void pop() {
			depth--;
		}

		@Override
		public void letters(float x, float y, FormattedCharSequence seq, boolean shadow, int argb, int behind) {
			if (behind != 0) {
				return; // the glow's copies
			}
			StringBuilder text = new StringBuilder();
			seq.accept((i, style, cp) -> {
				text.appendCodePoint(cp);
				return true;
			});
			float s = ts[depth];
			float top = ty[depth] + (y - 1) * s; // a row's letters are drawn a unit below the top of its slot
			rows.add(new Row(text.toString(), top, top + 10 * s));
		}
	}

	private static final Font FONT = new LinesFrameGarbageTest.SixFont();
	private static final long NOW = 50_000_000_000L, MS = 1_000_000L;
	/** At 260 wide (43 letters of 6) this is two rows; the romaji is two rows at 260 / 0.6 too. */
	private static final String LONG = "Neon skyline over the water tonight, and every window glows";
	private static final String ROMAJI = "Kono yoru wa itsu made mo tsuzuku to shinjite ita no ni kimi wa mou kaette konai to wakatte iru yo ne, sore demo ima mo";

	private static Lyrics song(boolean romaji) {
		return new Lyrics(List.of(new LyricLine(1000, "Before it starts", romaji ? "Mae" : ""),
				new LyricLine(5000, LONG, romaji ? ROMAJI : ""), new LyricLine(9000, "After it ends", romaji ? "Ato" : "")), true, false);
	}

	@AfterEach
	void defaults() throws Exception {
		Field instance = SkyLyricsConfig.class.getDeclaredField("instance");
		instance.setAccessible(true);
		instance.set(null, null);
	}

	/** The rows of the settled stack with the long line being sung, as the title screen draws it (wrap 260, no scroll), and how far the title screen thinks it reaches {above, below}. */
	private record Stack(List<Row> rows, float[] fit) {
	}

	private static Stack stack(boolean romaji) throws Throwable {
		return stack(romaji, 1);
	}

	/** {@link #stack(boolean)}, with the room measured as if line {@code index} were being sung (-1: the intro before the first line). */
	private static Stack stack(boolean romaji, int index) throws Throwable {
		return stack(romaji, index, true, true);
	}

	private static Stack stack(boolean romaji, int index, boolean previous, boolean next) throws Throwable {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.showPrevious = previous;
		cfg.showNext = next;
		cfg.layout = SkyLyricsConfig.Layout.LINES;
		cfg.showRomaji = romaji;
		cfg.glow = 0;
		cfg.growWord = false;
		Field instance = SkyLyricsConfig.class.getDeclaredField("instance");
		instance.setAccessible(true);
		instance.set(null, cfg);
		LyricsRenderer lyrics = new LyricsRenderer(null, null, null);
		Field shown = LyricsRenderer.class.getDeclaredField("shown");
		shown.setAccessible(true);
		shown.set(lyrics, song(romaji));
		Field visibility = LyricsRenderer.class.getDeclaredField("visibility");
		visibility.setAccessible(true);
		visibility.set(lyrics, 1f);
		MethodHandles.Lookup lookup = MethodHandles.privateLookupIn(LyricsRenderer.class, MethodHandles.lookup());
		Class<?> drawClass = Class.forName("dev.beli.skylyrics.render.LyricsRenderer$Draw");
		MethodHandle draw = lookup.unreflectConstructor(drawClass.getDeclaredConstructor(LyricsRenderer.class, LyricsRenderer.Canvas.class,
						Font.class, SkyLyricsConfig.class, int.class, float.class, float.class))
				.asType(MethodType.methodType(Object.class, LyricsRenderer.class, LyricsRenderer.Canvas.class, Font.class,
						SkyLyricsConfig.class, int.class, float.class, float.class));
		MethodHandle content = lookup.unreflect(LyricsRenderer.class.getDeclaredMethod("drawContent", drawClass, SkyLyricsConfig.class,
						long.class, long.class))
				.asType(MethodType.methodType(void.class, LyricsRenderer.class, Object.class, SkyLyricsConfig.class, long.class, long.class));
		float wrap = (float) staticField("MENU_WRAP");
		Notes first = new Notes();
		Object d = draw.invokeExact(lyrics, (LyricsRenderer.Canvas) first, FONT, cfg, 0xFF88CC, wrap, Float.POSITIVE_INFINITY);
		content.invokeExact(lyrics, d, cfg, 6000L, NOW);
		Notes notes = new Notes(); // a second later: the change of line is over
		d = draw.invokeExact(lyrics, (LyricsRenderer.Canvas) notes, FONT, cfg, 0xFF88CC, wrap, Float.POSITIVE_INFINITY);
		content.invokeExact(lyrics, d, cfg, 7000L, NOW + 2000 * MS);
		MethodHandle fit = lookup.unreflect(LyricsRenderer.class.getDeclaredMethod("menuFit", drawClass, SkyLyricsConfig.class, int.class))
				.asType(MethodType.methodType(float[].class, LyricsRenderer.class, Object.class, SkyLyricsConfig.class, int.class));
		return new Stack(notes.rows, (float[]) fit.invokeExact(lyrics, d, cfg, index));
	}

	private static float staticField(String name) throws Exception {
		Field f = LyricsRenderer.class.getDeclaredField(name);
		f.setAccessible(true);
		return f.getFloat(null);
	}

	/** Vanilla's title screen buttons for a GUI of {@code w} x {@code h}: {x, width, bottom}; the last two rows are Options / Quit. */
	private static int[][] buttons(int w, int h) {
		int y = h / 4 + 48;
		return new int[][] {{w / 2 - 100, 200, y + 20}, {w / 2 - 100, 200, y + 44}, {w / 2 - 100, 200, y + 68},
				{w / 2 - 100, 98, y + 72 + 12 + 20}, {w / 2 + 2, 98, y + 72 + 12 + 20}};
	}

	/** The message when the stack of a long line drawn in the room of a {@code w} x {@code h} GUI sticks out of it, or null (also null when it is not shown at all). */
	private static String sticksOut(int w, int h, boolean romaji) throws Throwable {
		int bottom = h - 12; // the footer
		MenuRoom.Room room = MenuRoom.of(w, bottom, buttons(w, h));
		float top = room.top() + 4;
		Stack drawn = stack(romaji);
		float[] fit = drawn.fit();
		float scale = LyricsRenderer.menuScale(bottom - top, room.maxWidth(), 1f, fit[0] + fit[1] + staticField("MENU_PAD"));
		if (scale < staticField("MENU_MIN_SCALE")) {
			return null; // too little room: the title screen shows no lyrics at all
		}
		float anchor = (top + bottom) / 2 - (fit[1] - fit[0]) / 2 * scale;
		List<Row> rows = drawn.rows();
		assertTrue(rows.size() >= 4, "the long line is two rows, with its neighbours: " + rows);
		for (Row row : rows) {
			float from = anchor + row.top() * scale, to = anchor + row.bottom() * scale;
			if (from < top - 0.01f || to > bottom + 0.01f) {
				return w + "x" + h + (romaji ? " with romaji" : "") + ": '" + row.text() + "' is drawn from " + from + " to " + to
						+ " but the room is " + top + " to " + bottom + " (scale " + scale + ")";
			}
		}
		return null;
	}

	@Test
	void aLongLineStaysInTheRoomUnderTheButtons() throws Throwable {
		// Red if the stack is sized for fewer rows than it has (MENU_ROWS 3.6 -> 2.0, or a stack that is taller than its 36 units)
		int shownCases = 0;
		for (boolean romaji : new boolean[] {false, true}) {
			// 320x240 (640x480 at GUI 2), 320x180 (1280x720 at GUI 4), 640x360 (1920x1080 at GUI 3), and heights between, where the room is small but shown
			int[][] guis = {{320, 240}, {320, 180}, {640, 360}, {427, 240}, {480, 270}, {400, 270}, {400, 280}, {400, 290}, {400, 300}, {427, 320},
					{427, 360}, {512, 288}, {640, 480}, {960, 540}};
			for (int[] gui : guis) {
				assertEquals(null, sticksOut(gui[0], gui[1], romaji));
			}
			for (int h = 240; h <= 400; h += 5) {
				assertEquals(null, sticksOut(427, h, romaji));
				int bottom = h - 12;
				float top = MenuRoom.of(427, bottom, buttons(427, h)).top() + 4;
				float[] fit = stack(romaji).fit();
				if (LyricsRenderer.menuScale(bottom - top, 411, 1f, fit[0] + fit[1] + staticField("MENU_PAD")) >= staticField("MENU_MIN_SCALE")) {
					shownCases++;
				}
			}
		}
		assertTrue(shownCases > 4, "the sweep includes windows whose room is small but big enough to show the lyrics: " + shownCases);
	}

	@Test
	void theIntroBeforeTheFirstLineIsMeasuredToo() throws Throwable {
		// Red if the intro (index -1, before the first line) asks the missing line for its romaji: the title screen's lyrics stop with an error
		float[] fit = stack(true, -1).fit();
		assertTrue(fit[0] >= 0 && fit[1] > 0, "the intro's dots and the first line under them: " + fit[0] + ", " + fit[1]);
	}

	@Test
	void theRoomCountsOnlyTheNeighboursThatAreShown() throws Throwable {
		// Alone, the long line (two rows of 10) reaches half its height each way
		float[] alone = stack(false, 1, false, false).fit();
		assertEquals(10f, alone[0], 1e-3f);
		assertEquals(10f, alone[1], 1e-3f);
		float[] onlyNext = stack(false, 1, false, true).fit();
		assertEquals(10f, onlyNext[0], 1e-3f);
		assertTrue(onlyNext[1] > 10f);
		float[] onlyPrevious = stack(false, 1, true, false).fit();
		assertEquals(10f, onlyPrevious[1], 1e-3f);
		assertTrue(onlyPrevious[0] > 10f);
	}
}
