package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.lyrics.LrcParser;
import dev.beli.skylyrics.lyrics.Lyrics;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * "Long lines: two arcs" with a line whose words have their own stamps ("enhanced" LRC): the words light one by one at
 * their stamps along the upper arc and then along the lower one, a held word keeps the next arc waiting, and the last
 * word is in before the line leaves. Made-up lines, drawn by the real renderer with every letter 6 wide.
 */
class ArcTwoArcsWordStampsTest {
	private static final List<String> ENGLISH = List.of("Before", "morning", "came", "I", "folded", "seven", "paper", "boats,",
			"then", "watched", "them", "drifting", "past", "lanterns");
	private static final List<String> HEBREW = List.of("לפני", "הבוקר", "קיפלתי", "שבע", "סירות", "קטנות", "מנייר", "כחול,",
			"ואז", "ראיתי", "אותן", "שטות", "לאט", "במורד", "הנחל");
	private static final long START = 10_000;
	/** From one word to the next: long enough for a word to be fully in and still be the one sung. */
	private static final long STEP = 600;
	/** How long the last word of the upper arc is held. */
	private static final long HELD = 2_600;
	/** A word is fully in this long after its stamp: Arc's lead and delay, then its fade. */
	private static final long IN = LyricsRenderer.LEAD_MS + 100 + 300;

	@TempDir
	Path dir;

	@AfterEach
	void defaults() throws Exception {
		RendererRig.forgetConfig();
	}

	/** Where, how strongly and in what colour a word's front letters were drawn. */
	private record Drawn(float x, float y, int alpha, int rgb) {
	}

	/** Each word drawn in a frame, front text only (no glow or depth copies), by its letters whatever way they are drawn. */
	private static final class Words implements LyricsRenderer.Canvas {
		final Map<String, Drawn> drawn = new HashMap<>();
		private final Deque<float[]> poses = new ArrayDeque<>(List.of(new float[] {0, 0, 1, 0}));

		@Override
		public void push(float x, float y, float scale, float angle) {
			float[] p = poses.peek();
			double turn = Math.toRadians(p[3]);
			poses.push(new float[] {(float) (p[0] + p[2] * (x * Math.cos(turn) - y * Math.sin(turn))),
					(float) (p[1] + p[2] * (x * Math.sin(turn) + y * Math.cos(turn))), p[2] * scale, p[3] + angle});
		}

		@Override
		public void pop() {
			poses.pop();
		}

		@Override
		public void letters(float x, float y, FormattedCharSequence seq, boolean shadow, int argb, int behind) {
			if (behind != 0) {
				return;
			}
			StringBuilder text = new StringBuilder();
			int[] rgb = {0xFFFFFF};
			seq.accept((i, style, cp) -> {
				text.appendCodePoint(cp);
				if (style.getColor() != null) {
					rgb[0] = style.getColor().getValue();
				}
				return true;
			});
			drawn.put(key(text.toString()), new Drawn(poses.peek()[0], poses.peek()[1], argb >>> 24, rgb[0]));
		}

		/** A word's letters in one fixed order, without direction marks: Hebrew is drawn back to front. */
		static String key(String word) {
			return word.codePoints().filter(c -> Character.getType(c) != Character.FORMAT).sorted()
					.collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();
		}

		Drawn of(String word) {
			return drawn.get(key(word));
		}
	}

	/** The words' stamps: {@link #STEP} apart, with the word ending in a comma (where the line is cut) held. */
	private static long[] stamps(List<String> words) {
		long[] at = new long[words.size()];
		long t = START;
		for (int w = 0; w < at.length; w++) {
			at[w] = t;
			t += words.get(w).endsWith(",") ? HELD : STEP;
		}
		return at;
	}

	private static Lyrics song(List<String> words, long[] stamps, long next) {
		StringBuilder lrc = new StringBuilder(stamp('[', stamps[0], ']'));
		for (int w = 0; w < words.size(); w++) {
			lrc.append(stamp('<', stamps[w], '>')).append(words.get(w)).append(' ');
		}
		Lyrics lyrics = LrcParser.parseSynced(lrc.toString().strip() + "\n" + stamp('[', next, ']') + "Done\n");
		assertTrue(lyrics.wordTimed(0), "the line is timed by its word stamps");
		assertEquals(next, lyrics.lineEnd(0));
		return lyrics;
	}

	private static String stamp(char open, long ms, char close) {
		return String.format(Locale.ROOT, "%c%02d:%02d.%02d%c", open, ms / 60_000, ms / 1000 % 60, ms % 1000 / 10, close);
	}

	private static SkyLyricsConfig twoArcs() {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.layout = SkyLyricsConfig.Layout.ARC;
		cfg.karaoke = true;
		cfg.arcSplitLong = true;
		cfg.twoTone = false; // the only colour change is the sung word's
		return cfg;
	}

	/** How far a word's colour is toward white; the word being sung is lighter than the rest. */
	private static int light(Drawn d) {
		return (d.rgb >> 16 & 0xFF) + (d.rgb >> 8 & 0xFF) + (d.rgb & 0xFF);
	}

	private void lightsWordByWord(List<String> words, boolean rtl) throws Exception {
		try (RendererRig rig = new RendererRig(twoArcs(), dir)) {
			Words canvas = new Words();
			rig.canvas = canvas;
			rig.daylight(0);
			long[] stamps = stamps(words);
			int n = words.size(), cut = 1 + words.indexOf(words.stream().filter(w -> w.endsWith(",")).findFirst().orElseThrow());
			long leaves = stamps[n - 1] + 1_200;
			rig.show(song(words, stamps, leaves));
			Drawn[] sung = new Drawn[n];
			long t = START - 200;
			for (int w = 0; w < n; w++) {
				// Just before a word's own time only the words before it are out, however long the one before is held
				for (; t < stamps[w] + LyricsRenderer.LEAD_MS + 90; t += 16) {
					canvas.drawn.clear();
					rig.frame(t);
				}
				Drawn early = canvas.of(words.get(w));
				if (w > 0) {
					assertTrue(early == null || early.alpha < 0.75f * sung[w - 1].alpha,
							"\"" + words.get(w) + "\" waits for its stamp at " + stamps[w] + ": " + early);
				}
				for (; t < stamps[w] + IN + 16; t += 16) {
					canvas.drawn.clear();
					rig.frame(t);
				}
				String when = "\"" + words.get(w) + "\" (word " + w + ") sung at " + stamps[w] + ": " + canvas.drawn;
				sung[w] = canvas.of(words.get(w));
				assertNotNull(sung[w], when);
				assertTrue(sung[w].alpha > 200, "drawn in full: " + when);
				for (int other = 0; other < n; other++) {
					Drawn d = canvas.of(words.get(other));
					if (other < w) {
						assertNotNull(d, "\"" + words.get(other) + "\" stays: " + when);
						assertTrue(d.alpha >= sung[w].alpha - 2, "\"" + words.get(other) + "\" stays in full: " + when);
						assertTrue(light(d) < light(sung[w]) - 20, "only the word being sung is lit, not \"" + words.get(other) + "\": " + when);
					} else if (other > w) {
						assertTrue(d == null || d.alpha < 0.75f * sung[w].alpha, "\"" + words.get(other) + "\" isn't out yet: " + when);
					}
				}
			}
			// The light went along one arc, then along the one below it
			int side = rtl ? -1 : 1;
			for (int w = 1; w < n; w++) {
				float step = side * (sung[w].x - sung[w - 1].x);
				if (w == cut) {
					assertTrue(step < 0, "the lower arc starts back at the line's first side");
					assertTrue(sung[w].y > sung[w - 1].y + 8, "the second arc is below the first: " + sung[w - 1] + " then " + sung[w]);
				} else {
					assertTrue(step > 0, "along one arc from \"" + words.get(w - 1) + "\" to \"" + words.get(w) + "\": " + sung[w - 1] + " then " + sung[w]);
				}
			}
		}
	}

	@Test
	void aStampedLineLightsAlongTheUpperArcThenTheLower() throws Exception {
		lightsWordByWord(ENGLISH, false);
	}

	@Test
	void aHebrewLineDoesFromRightToLeft() throws Exception {
		lightsWordByWord(HEBREW, true);
	}

	/** The last word stamped 0.3 s before the next line, at the end of the lower arc, is fully in before the line leaves. */
	@Test
	void theLastWordOfTheLowerArcIsInBeforeTheLineLeaves() throws Exception {
		for (List<String> words : List.of(ENGLISH, HEBREW)) {
			try (RendererRig rig = new RendererRig(twoArcs(), dir)) {
				Words canvas = new Words();
				rig.canvas = canvas;
				rig.daylight(0);
				long[] stamps = stamps(words);
				int n = words.size();
				long leaves = stamps[n - 1] + 300;
				rig.show(song(words, stamps, leaves));
				for (long t = START; t < leaves - 10; t += 16) {
					rig.frame(t);
				}
				canvas.drawn.clear();
				rig.frame(leaves - 1);
				Drawn first = canvas.of(words.get(0)), last = canvas.of(words.get(n - 1));
				assertNotNull(first);
				assertNotNull(last);
				assertTrue(first.alpha > 200, "the line is still there: " + first);
				assertTrue(last.alpha >= first.alpha - 2, "\"" + words.get(n - 1) + "\" is drawn at " + last.alpha + " of " + first.alpha);
				assertTrue(last.y > canvas.of(words.get(1)).y, "it is on the lower arc");
			}
		}
	}

	/** A line joined with its translation is cut where the translation starts, not at the space nearest the middle. */
	@Test
	void aTranslationHasTheLowerArcToItself() throws Exception {
		String[][] joined = {
				{"When the night comes down my lamp still burns here", "Cuando cae otra noche yo sigo aquí esperando junto al viejo puerto"},
				{"Paper boats, drifting slowly, down that silver river", "Bateaux de papier qui dérivent lentement sur cette rivière"},
				{"שורה ארוכה שמחכה לך בלילה ליד הנמל הישן", "Someone still waits for you tonight beside that old harbour wall"}};
		for (String[] line : joined) {
			try (RendererRig rig = new RendererRig(twoArcs(), dir)) {
				Words canvas = new Words();
				rig.canvas = canvas;
				rig.daylight(0);
				rig.show(LrcParser.parseSynced("[00:10.00]" + line[0] + "\n[00:10.00]" + line[1] + "\n[00:20.00]Done\n"));
				for (long t = 10_000; t < 19_990; t += 16) {
					rig.frame(t);
				}
				canvas.drawn.clear();
				rig.frame(19_999); // the translation comes in once the original is sung
				String[] sung = line[0].split(" "), translated = line[1].split(" ");
				for (int side = 0; side < 2; side++) { // the ends of an arc rise, so its two halves are compared with those below them
					Drawn above = canvas.of(side == 0 ? sung[0] : sung[sung.length - 1]);
					for (String word : translated) {
						Drawn d = canvas.of(word);
						assertNotNull(d, word);
						if (Math.abs(d.x - above.x) < 25) {
							assertTrue(d.y > above.y + 8, "\"" + word + "\" is on the lower arc: " + d + " under " + above + " in " + String.join(" / ", line));
						}
					}
				}
				assertTrue(canvas.of(translated[0]).x * canvas.of(translated[translated.length - 1]).x < 0, "the translation is one arc, from one side to the other");
				assertTrue(canvas.of(sung[0]).x * canvas.of(sung[sung.length - 1]).x < 0, "the original is one arc too");
			}
		}
	}
}
