package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.List;

import net.minecraft.client.Camera;
import net.minecraft.network.chat.Style;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * What the World layout keeps (the words up in the sky, the sentences a line started over from, the line's chunks) stays
 * small however long the session or the line: the words are dropped as they fade or are cut, past the Words setting's
 * limit, when a line starts over, and when another song shows. Driven the way the game drives it (an update for each
 * line as it is sung, a new song through {@code newLyrics}), every letter 4 wide, no world.
 *
 * <p>Limits stated here: up to {@code Words} cards (1 to 10) for lines that fade as the next word comes, a flowing line
 * kept whole holds its own words and no more than the line has, plus up to {@link #LEAVING} cards on their way out and
 * the song's title and artist.
 */
class WorldCachesBoundedTest {
	@BeforeEach
	void measureByLength() throws ReflectiveOperationException {
		WorldWords.measureHook = t -> t.length() * 4.0;
		var captured = ScreenLayer.class.getDeclaredField("captured");
		captured.setAccessible(true);
		captured.setBoolean(null, false);
	}

	@AfterEach
	void done() {
		WorldWords.measureHook = null;
	}

	private static final Camera CAMERA = new Camera();
	private static final long NS = 1_000_000_000L;

	/** The titles and the artist line: two cards. */
	static final int TITLE_CARDS = 2;
	/** Cards already cut or fading that still hang on for the Fade time while newer words take their place. */
	static final int LEAVING = 8;

	private static int size(WorldWords words, String field) throws Exception {
		Field f = WorldWords.class.getDeclaredField(field);
		f.setAccessible(true);
		return ((List<?>) f.get(words)).size();
	}

	/** The most the lists held while lines were sung. */
	private static final class Most {
		int cards, earlier, chunks;

		void note(WorldWords words) throws Exception {
			cards = Math.max(cards, size(words, "cards"));
			earlier = Math.max(earlier, size(words, "earlier"));
			chunks = Math.max(chunks, size(words, "lineChunks"));
		}

		@Override
		public String toString() {
			return "cards " + cards + " earlier sentences " + earlier + " chunks " + chunks;
		}
	}

	private static WorldWords words(int maxCards, boolean flow, boolean hold) {
		WorldWords words = new WorldWords();
		words.seed(12345);
		words.tune(maxCards, 1.2f, 1, 1, 1, flow, hold, false, 1);
		words.players(false, false);
		return words;
	}

	/** Sings one line through: its words come as the sung letters go up, then the line is over. */
	private static long sing(WorldWords words, Most most, int index, String text, long now, long durationNs) throws Exception {
		int steps = Math.max(8, Math.min(120, text.length() / 4));
		for (int s = 0; s <= steps; s++) {
			words.update(index, text, text.length() * (float) s / steps, s == steps, Float.NaN, Float.NaN, CAMERA, null, null, Style.EMPTY,
					now + durationNs * s / steps);
			most.note(words);
		}
		return now + durationNs;
	}

	private static String line(int song, int i) {
		return "Line " + i + " of song " + song + " drifts over silver water tonight";
	}

	/** A 5,000-line song sung through in every way the World layout can be set up. */
	@Test
	void aFiveThousandLineSongHoldsOnlyTheWordsStillUp() throws Exception {
		for (int maxCards : new int[] {1, 7, 10}) {
			for (boolean flow : new boolean[] {false, true}) {
				for (boolean hold : new boolean[] {false, true}) {
					WorldWords words = words(maxCards, flow, hold);
					Most most = new Most();
					long now = NS;
					for (int i = 0; i < 5000; i++) {
						now = sing(words, most, i, line(1, i), now, 3 * NS) + NS;
					}
					String what = "Words " + maxCards + (flow ? " flowing" : " scattered") + (hold ? " held" : " fading") + ": " + most;
					System.out.println(what);
					// A flowing line kept whole holds its own words (this line has 9 words, as many chunks)
					int own = flow && hold ? 12 : 0;
					assertTrue(most.cards >= 1, what + " (words were placed)");
					assertTrue(most.cards <= maxCards + own + LEAVING + TITLE_CARDS, what);
					assertTrue(most.earlier <= 3, what);
					assertTrue(most.chunks <= 12, what);
				}
			}
		}
	}

	/** 300 songs one after another, each with its title announced and its lines sung: nothing is carried from song to song. */
	@Test
	void threeHundredSongsCarryNothingOver() throws Exception {
		for (boolean flow : new boolean[] {false, true}) {
			WorldWords words = words(7, flow, true);
			Most most = new Most();
			long now = NS;
			for (int s = 0; s < 300; s++) {
				words.newLyrics(); // another song shows
				words.announce("Song " + s, "Artist " + s, Float.NaN, Float.NaN, CAMERA, null, Style.EMPTY, now);
				most.note(words);
				assertTrue(size(words, "cards") <= TITLE_CARDS, "song " + s + " started with the last one's words: " + size(words, "cards"));
				for (int i = 0; i < 20; i++) {
					now = sing(words, most, i, line(s, i), now, 3 * NS) + NS;
				}
			}
			String what = (flow ? "flowing" : "scattered") + " 300 songs: " + most;
			System.out.println(what);
			assertTrue(most.cards <= 7 + 12 + LEAVING + TITLE_CARDS, what);
			assertTrue(most.earlier <= 3, what);
		}
	}

	/** One 2,000-letter line: its words go up as they are sung and the line over, the rest are dropped. */
	@Test
	void aTwoThousandLetterLineHoldsNoMoreThanItsWords() throws Exception {
		String text = "drifting ".repeat(223).substring(0, 2000);
		int wordsInLine = 223;
		for (int maxCards : new int[] {1, 7, 10}) {
			for (boolean flow : new boolean[] {false, true}) {
				for (boolean hold : new boolean[] {false, true}) {
					WorldWords words = words(maxCards, flow, hold);
					Most most = new Most();
					long now = sing(words, most, 0, text, NS, 60 * NS);
					sing(words, most, 1, "the end", now + NS, 3 * NS);
					String what = "2000 letters, Words " + maxCards + (flow ? " flowing" : " scattered") + (hold ? " held" : " fading") + ": " + most;
					System.out.println(what);
					assertTrue(most.cards >= 1, what + " (words were placed)");
					assertTrue(most.cards <= (flow && hold ? wordsInLine : maxCards) + LEAVING + TITLE_CARDS, what);
					assertTrue(most.chunks <= wordsInLine, what);
					assertTrue(most.earlier <= wordsInLine, what);
					assertEquals(true, size(words, "cards") <= maxCards + LEAVING + TITLE_CARDS, "the next line starts the card count over: " + size(words, "cards"));
				}
			}
		}
	}

	/** Lines long enough to fill the sky and start over again and again: the sentences started from go with the line. */
	@Test
	void sentencesStartedOverFromGoWithTheirLine() throws Exception {
		String long400 = "drifting ".repeat(45).substring(0, 400);
		WorldWords words = words(7, true, true);
		Most most = new Most();
		long now = NS;
		for (int i = 0; i < 600; i++) {
			now = sing(words, most, i, i + " " + long400, now, 20 * NS) + NS;
		}
		String what = "600 lines of 400 letters, flowing: " + most;
		System.out.println(what);
		assertTrue(most.earlier >= 1, what + " (lines did start over)");
		assertTrue(most.earlier <= 50, what); // one line's own start-overs: 45 words at most
	}
}
