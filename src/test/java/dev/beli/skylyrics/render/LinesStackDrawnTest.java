package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.client.gui.Font;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.config.SkyLyricsConfig.Animation;
import dev.beli.skylyrics.lyrics.LyricLine;
import dev.beli.skylyrics.lyrics.Lyrics;

/**
 * The Lines layout drawn for real (the whole of {@code drawContent}, into a canvas that notes where each row of text
 * lands): the rows of the stack never sit on top of each other, a line taller than the view keeps the words being sung in
 * it, and nothing is left up after the song's last line.
 */
class LinesStackDrawnTest {
	/** One drawn row of text: where its slot starts (units above the anchor are negative), how tall it is, and how visible. */
	private record Row(String text, float top, float height, int alpha) {
		float bottom() {
			return top + height;
		}
	}

	private static final class Notes implements LyricsRenderer.Canvas {
		final List<Row> rows = new ArrayList<>();
		private final float[] tx = new float[64], ty = new float[64], ts = new float[64];
		private int depth;

		Notes() {
			ts[0] = 1;
		}

		@Override
		public void push(float x, float y, float scale, float angle) {
			tx[depth + 1] = tx[depth] + x * ts[depth];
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
			// The row's letters are drawn a unit below the top of its slot
			rows.add(new Row(text.toString(), ty[depth] + (y - 1) * s, 10 * s, argb >>> 24));
		}
	}

	private static final Font FONT = new LinesFrameGarbageTest.SixFont();
	private static final long NOW = 50_000_000_000L, MS = 1_000_000L;
	/** A line of 35 letters is two rows at 190 wide (31 letters of 6), 105 letters of romaji are two rows at 190 / 0.6. */
	private static final String LONG = "Neon skyline over the water tonight";
	private static final String ROMAJI = "Kono yoru wa itsu made mo tsuzuku to shinjite ita no ni kimi wa mou kaette konai to wakatte iru yo ne";

	private static Lyrics song() {
		return new Lyrics(List.of(new LyricLine(1000, LONG, ROMAJI), new LyricLine(5000, "Every word is written in the stars above", ROMAJI),
				new LyricLine(9000, "Paper lanterns drifting slowly home", ROMAJI), new LyricLine(13000, "Silver rivers singing in the dark"),
				new LyricLine(17000, "One more chorus")), true, false);
	}

	/** A renderer holding {@code lyrics}, the way a frame finds it, and the way to draw one frame of its lines. */
	private static final class Frames {
		final LyricsRenderer lyrics = new LyricsRenderer(null, null, null);
		final SkyLyricsConfig cfg;
		final float view;
		final MethodHandle draw, content;

		Frames(SkyLyricsConfig cfg, Lyrics shown, float view) throws Exception {
			this.cfg = cfg;
			this.view = view;
			Field instance = SkyLyricsConfig.class.getDeclaredField("instance");
			instance.setAccessible(true);
			instance.set(null, cfg);
			set("shown", shown);
			set("visibility", 1f);
			MethodHandles.Lookup lookup = MethodHandles.privateLookupIn(LyricsRenderer.class, MethodHandles.lookup());
			Class<?> drawClass = Class.forName("dev.beli.skylyrics.render.LyricsRenderer$Draw");
			draw = lookup.unreflectConstructor(drawClass.getDeclaredConstructor(LyricsRenderer.class, LyricsRenderer.Canvas.class,
							Font.class, SkyLyricsConfig.class, int.class, float.class, float.class))
					.asType(MethodType.methodType(Object.class, LyricsRenderer.class, LyricsRenderer.Canvas.class, Font.class,
							SkyLyricsConfig.class, int.class, float.class, float.class));
			content = lookup.unreflect(LyricsRenderer.class.getDeclaredMethod("drawContent", drawClass, SkyLyricsConfig.class,
							long.class, long.class))
					.asType(MethodType.methodType(void.class, LyricsRenderer.class, Object.class, SkyLyricsConfig.class, long.class,
							long.class));
		}

		private void set(String name, Object value) throws Exception {
			Field f = LyricsRenderer.class.getDeclaredField(name);
			f.setAccessible(true);
			f.set(lyrics, value);
		}

		/** One frame at song time {@code time}, {@code nowMs} after the start of the test's clock. */
		List<Row> frame(long time, long nowMs) throws Throwable {
			Notes notes = new Notes();
			Object d = draw.invokeExact(lyrics, (LyricsRenderer.Canvas) notes, FONT, cfg, 0xFF88CC, 190f, view);
			content.invokeExact(lyrics, d, cfg, time, NOW + nowMs * MS);
			return notes.rows;
		}
	}

	@AfterEach
	void defaults() throws Exception {
		Field instance = SkyLyricsConfig.class.getDeclaredField("instance");
		instance.setAccessible(true);
		instance.set(null, null);
	}

	private static SkyLyricsConfig cfg(Animation animation, boolean romaji) {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.layout = SkyLyricsConfig.Layout.LINES;
		cfg.animation = animation;
		cfg.showRomaji = romaji;
		cfg.glow = 0;
		cfg.growWord = false;
		return cfg;
	}

	/** The message for rows that overlap, or null when each one starts below where the one above it ends. */
	private static String overlap(List<Row> rows) {
		List<Row> sorted = new ArrayList<>(rows);
		sorted.sort(Comparator.comparingDouble(Row::top));
		for (int i = 1; i < sorted.size(); i++) {
			Row above = sorted.get(i - 1), below = sorted.get(i);
			if (below.top() < above.bottom() - 0.02f) {
				return "'" + below.text() + "' (from " + below.top() + ") sits on '" + above.text() + "' (to " + above.bottom() + ")";
			}
		}
		return null;
	}

	@Test
	void theRowsOfTheStackAndTheRomajiNeverSitOnEachOther() throws Throwable {
		// Red if a line's room in the stack leaves out one of its rows, or the romaji's: its rows land on the line below
		Frames settled = new Frames(cfg(Animation.TYPEWRITER, true), song(), 200);
		List<Row> rows = settled.frame(7000, 0);
		assertTrue(rows.stream().anyMatch(r -> r.text().startsWith("Kono")), "the romaji shows under the line being sung: " + rows);
		assertTrue(rows.size() >= 8, "the lines before and after, with their rows and romaji, are there: " + rows.size());
		assertEquals(null, overlap(rows));
	}

	@Test
	void theRiseNeverPutsRowsOnTopOfEachOtherOnTheWayToTheNextLine() throws Throwable {
		// Red if the stack is laid out from the finished positions instead of the moving ones: during the glide a line lands on its neighbour
		for (boolean romaji : new boolean[] {false, true}) {
			Frames frames = new Frames(cfg(Animation.RISE, romaji), song(), 200);
			frames.frame(7000, 0); // on the second line, settled
			for (long at = 0; at <= 460; at += 15) {
				List<Row> rows = frames.frame(9000 + 8 + at / 4, 10 + at); // the third line comes in, and the stack glides up
				assertEquals(null, overlap(rows), "romaji " + romaji + ", " + at + " ms into the change");
			}
		}
	}

	@Test
	void aLineTallerThanTheViewKeepsTheRowBeingSungInIt() throws Throwable {
		// Red if the stack ignores that a tall line scrolls (its row being sung leaves the view, at a big Size or a small window)
		String tall = "one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen "
				+ "nineteen twenty twentyone twentytwo twentythree twentyfour twentyfive twentysix twentyseven twentyeight twentynine thirty";
		Lyrics lyrics = new Lyrics(List.of(new LyricLine(0, "Before"), new LyricLine(2000, tall), new LyricLine(30000, "After")), true, false);
		float view = 40;
		Frames frames = new Frames(cfg(Animation.TYPEWRITER, false), lyrics, view);
		int seen = 0;
		for (long time = 2000; time < 8000; time += 250) {
			List<Row> rows = frames.frame(time, 0);
			Row sung = rows.stream().filter(r -> r.alpha() > 200).max(Comparator.comparingDouble(Row::height)).orElseThrow();
			// Its alpha is full, and it is the one at the spot; the rows of the line being sung at the spot's height, all the way through
			Row middle = rows.stream().filter(r -> r.alpha() > 200).min(Comparator.comparingDouble(r -> Math.abs(r.top() + r.height() / 2))).orElseThrow();
			assertTrue(middle.top() >= -view / 2 - 0.02f && middle.bottom() <= view / 2 + 0.02f,
					"a row of the line being sung is in the view at " + time + " ms: " + middle + " in " + view + " (" + sung.text() + ")");
			seen++;
		}
		assertTrue(seen > 10);
	}

	@Test
	void afterTheLastLineNothingIsLeftUp() throws Throwable {
		// Red if the last line, or the one above it, stays up through the outro (the song's end, 17 s start + 5 s + 1.9 s fade)
		Frames frames = new Frames(cfg(Animation.RISE, false), song(), 200);
		assertFalse(frames.frame(18000, 0).isEmpty(), "the last line is up while it is sung");
		assertTrue(frames.frame(17000 + 5000 + 1500 + 400 + 50, 10).isEmpty(), "gone once its time is out");
	}
}
