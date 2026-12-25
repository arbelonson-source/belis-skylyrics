package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

/**
 * Tap to sync, with a pretend listener: the song runs at 60 frames a second, each line is sung {@code off} ms before its
 * stamp (after it when below 0), and the listener taps when the line that is shown is sung, sooner or later by a hand's error.
 */
class TapSyncTest {
	private static final long MOST = 5_000;
	private static final long FRAME = 16;

	/** {@code n} made-up lines, the first at {@code first}, one every {@code every} ms. */
	private static Lyrics song(int n, long first, long every) {
		List<LyricLine> lines = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			lines.add(new LyricLine(first + i * every, "made-up line " + i));
		}
		return new Lyrics(lines, true, false);
	}

	/** Plays the song from {@code from}, tapping {@code errors[k]} ms after hearing the k-th line shown (null: no tap on it). */
	private static final class Listener {
		final TapSync sync;
		final Lyrics lyrics;
		final long off;
		long p;
		final List<Integer> shown = new ArrayList<>();
		final List<TapSync.Tap> taps = new ArrayList<>();

		Listener(TapSync sync, Lyrics lyrics, long off, long from) {
			this.sync = sync;
			this.lyrics = lyrics;
			this.off = off;
			this.p = from;
		}

		Listener taps(Long... errors) {
			int k = -1;
			int line = -1;
			while (sync.step() == TapSync.Step.WAITING && p < 400_000) {
				sync.at(p);
				if (sync.line() != line) {
					line = sync.line();
					if (line >= 0) {
						k++;
						shown.add(line);
						if (k >= errors.length) {
							return this;
						}
					}
				}
				if (line >= 0 && errors[k] != null && p >= lyrics.get(line).timeMs() - off + errors[k]) {
					taps.add(sync.tap(p));
					line = -1;
				}
				p += FRAME;
			}
			return this;
		}
	}

	private static Listener play(long general, long own, long off, Long... errors) {
		Lyrics lyrics = song(40, 5_000, 4_000);
		return new Listener(new TapSync(lyrics, general, own, MOST), lyrics, off, 0).taps(errors);
	}

	private static void near(long expected, long actual, long slack, String what) {
		assertTrue(Math.abs(expected - actual) <= slack, what + ": expected about " + expected + ", got " + actual);
	}

	@Test
	void threeSteadyTapsPutTheSongInTime() {
		Listener l = play(0, 0, 1_200, 0L, 0L, 0L);
		assertEquals(TapSync.Step.DONE, l.sync.step());
		assertEquals(3, l.taps.size(), "three taps are enough");
		assertEquals(3, l.sync.agreed());
		near(1_200, l.sync.timing(), 50, "the timing");
	}

	@Test
	void lateLyricsGetATimingAboveZeroAndEarlyOnesBelow() {
		// "Late? Move right" (above 0): the line is sung before its stamp
		assertTrue(play(0, 0, 1_200, 0L, 0L, 0L).sync.timing() > 1_000);
		assertTrue(play(0, 0, -1_200, 0L, 0L, 0L).sync.timing() < -1_000);
		near(-1_200, play(0, 0, -1_200, 0L, 0L, 0L).sync.timing(), 50, "early lyrics");
	}

	@Test
	void anUnevenHandIsEvenedOut() {
		Listener l = play(0, 0, -800, 90L, -60L, 10L);
		assertEquals(TapSync.Step.DONE, l.sync.step());
		near(-810, l.sync.timing(), 50, "the middle tap counts");
	}

	@Test
	void aBitLateOnEveryTapLeavesTheLyricsThatMuchLater() {
		// Within the 150 ms the lyrics are shown ahead, so the line still never comes after its singing
		near(1_080, play(0, 0, 1_200, 120L, 120L, 120L).sync.timing(), 50, "taps 0.12 s late");
	}

	@Test
	void oneWildTapNeedsOneMoreAndIsLeftOut() {
		for (Long[] taps : List.of(new Long[] {1_500L, 0L, 20L, -20L}, new Long[] {0L, 1_400L, 20L, -20L}, new Long[] {0L, 20L, -1_200L, -20L})) {
			Listener l = play(0, 0, 700, taps);
			assertEquals(TapSync.Step.DONE, l.sync.step(), List.of(taps).toString());
			assertEquals(4, l.taps.size(), "a fourth tap in place of the wild one: " + List.of(taps));
			near(700, l.sync.timing(), 50, "the wild tap changes nothing: " + List.of(taps));
		}
	}

	@Test
	void aWildFirstTapSecondsTooEarlyDoesNotHideTheLinesThatFollow() {
		// The first tap by accident, 3 s before its line: the next lines must still be waited for when they are really sung
		Listener l = play(0, 0, -1_000, -3_000L, 0L, 0L, 0L);
		assertEquals(TapSync.Step.DONE, l.sync.step(), "shown " + l.shown);
		near(-1_000, l.sync.timing(), 50, "the timing");
	}

	@Test
	void tapsAllOverThePlaceChangeNothing() {
		Listener l = play(0, 0, 0, 0L, -900L, 900L, -1_800L, 1_800L, 2_700L);
		assertEquals(TapSync.Step.MIXED, l.sync.step(), "taps " + l.taps + " on lines " + l.shown);
		assertEquals(TapSync.MOST_TAPS, l.taps.size(), "taps " + l.taps + " on lines " + l.shown);
		assertNotEquals(3, l.sync.agreed());
	}

	@Test
	void aLineNotTappedMakesWayForTheNext() {
		Listener l = play(0, 0, 500, 0L, null, 0L, 0L);
		assertEquals(TapSync.Step.DONE, l.sync.step());
		assertEquals(3, l.taps.size());
		near(500, l.sync.timing(), 50, "the missed line changes nothing");
		// Nobody taps at all: the lines go by and nothing is ever settled
		Listener idle = play(0, 0, 0, null, null, null, null, null);
		assertEquals(TapSync.Step.WAITING, idle.sync.step());
		assertEquals(0, idle.sync.agreed());
		assertEquals(6, idle.shown.size());
		assertEquals(6, idle.shown.stream().distinct().count(), "a new line each time: " + idle.shown);
	}

	@Test
	void aLineIsWaitedForAsLongAsTheLyricsCanBeOff() {
		for (long off : new long[] {4_900, 2_000, 0, -2_000, -4_900}) {
			Listener l = play(0, 0, off, 0L, 0L, 0L, 0L, 0L, 0L);
			assertEquals(TapSync.Step.DONE.name(), off == 0 ? TapSync.Step.DONE.name() : l.sync.step().name(), "off by " + off);
			if (off != 0) {
				near(off, l.sync.timing(), 50, "off by " + off);
			}
		}
	}

	@Test
	void aDoubleTapCountsOnce() {
		Lyrics lyrics = song(40, 5_000, 4_000);
		TapSync sync = new TapSync(lyrics, 0, 0, MOST);
		sync.at(3_990);
		// The first line shown is the first one still 3 s off
		assertEquals(1, sync.line());
		assertEquals(TapSync.Tap.COUNTED, sync.tap(8_000));
		int next = sync.line();
		assertEquals(TapSync.Tap.DOUBLE, sync.tap(8_120));
		assertEquals(TapSync.Tap.DOUBLE, sync.tap(8_400), "a third right after them too");
		assertEquals(next, sync.line(), "the next line is still waited for");
		assertEquals(1, sync.agreed());
		assertEquals(TapSync.Tap.COUNTED, sync.tap(lyrics.get(next).timeMs() - 1_000));
		assertEquals(2, sync.agreed());
	}

	@Test
	void aTapLongBeforeTheLineIsNoTap() {
		Lyrics lyrics = song(10, 20_000, 4_000);
		TapSync sync = new TapSync(lyrics, 0, 0, MOST);
		sync.at(0);
		assertEquals(0, sync.line(), "the first line, 20 s off");
		assertEquals(TapSync.Tap.EARLY, sync.tap(2_000));
		assertEquals(0, sync.agreed());
		assertEquals(0, sync.line());
		assertEquals(TapSync.Tap.COUNTED, sync.tap(18_800), "a real tap after it counts");
		assertEquals(1, sync.agreed());
	}

	@Test
	void aSongWithATimingOfItsOwnGetsTheNewOneInItsPlace() {
		// Saved 2 s, really 700 ms: the new timing takes the old one's place, it isn't added to it
		near(700, play(0, 2_000, 700, 0L, 0L, 0L).sync.timing(), 50, "with a saved timing");
		near(700, play(0, -2_000, 700, 0L, 0L, 0L).sync.timing(), 50, "with a saved timing the other way");
	}

	@Test
	void theGeneralTimingIsTakenOff() {
		// Every song is moved 300 ms already, so this song's own part is the rest
		near(900, play(300, 0, 1_200, 0L, 0L, 0L).sync.timing(), 50, "general timing and the song's own make 1.2 s");
		near(-1_500, play(300, 400, -1_200, 0L, 0L, 0L).sync.timing(), 50, "both set already");
	}

	@Test
	void aSongInTimeIsLeftAlone() {
		assertEquals(TapSync.Step.ALREADY, play(0, 0, 0, 40L, 60L, 20L).sync.step());
		assertEquals(TapSync.Step.ALREADY, play(200, 500, 700, 40L, 60L, 20L).sync.step(), "in time by its saved timing");
		assertEquals(TapSync.Step.DONE, play(200, 500, 0, 40L, 60L, 20L).sync.step(), "out by its saved timing");
	}

	@Test
	void tapsThatComeAReactionTimeAfterTheLinesLeaveASongInTimeAlone() {
		// Who taps on hearing a line is 0.1 to 0.2 s behind it: saved, that would eat the 150 ms the lines are shown ahead
		assertEquals(TapSync.Step.ALREADY, play(0, 0, 0, 120L, 160L, 190L).sync.step());
		assertEquals(TapSync.Step.ALREADY, play(200, 500, 700, 120L, 160L, 190L).sync.step(), "in time by its saved timing");
		Listener late = play(0, 0, 0, 300L, 300L, 300L);
		assertEquals(TapSync.Step.DONE, late.sync.step(), "0.3 s is more than a reaction");
		near(-300, late.sync.timing(), 50, "the timing");
	}

	@Test
	void lyricsFurtherOffThanCanBeSavedAreSaidToBe() {
		assertEquals(TapSync.Step.TOO_FAR, play(0, 0, 5_500, 0L, 0L, 0L, 0L, 0L).sync.step());
		assertEquals(TapSync.Step.TOO_FAR, play(0, 0, -5_500, 0L, 0L, 0L, 0L, 0L).sync.step());
		// 5.5 s off in all is fine when the general timing has part of it
		near(4_500, play(1_000, 0, 5_500, 0L, 0L, 0L, 0L, 0L).sync.timing(), 50, "with a general timing");
	}

	@Test
	void theTimingIsRoundedToTheSlidersSteps() {
		for (long off : new long[] {1_187, -1_187, 623, -623, 4_990}) {
			int timing = play(0, 0, off, 0L, 0L, 0L, 0L).sync.timing();
			assertEquals(0, timing % 50, "off by " + off + ": " + timing);
			near(off, timing, 50, "off by " + off);
			assertTrue(Math.abs(timing) <= MOST);
		}
	}

	@Test
	void aLongHitchDoesNotSkipALineStillToCome() {
		TapSync sync = new TapSync(song(10, 9_000, 4_000), 0, 0, MOST);
		sync.at(0);
		assertEquals(0, sync.line());
		sync.at(4_500); // the game stood still for 4.5 s
		assertEquals(0, sync.line(), "it is still 4.5 s off");
	}

	@Test
	void skippingShowsTheNextLineAndCountsNothing() {
		TapSync sync = new TapSync(song(10, 5_000, 4_000), 0, 0, MOST);
		sync.at(0);
		assertEquals(0, sync.line());
		sync.skip(0);
		assertEquals(1, sync.line());
		sync.skip(10);
		assertEquals(2, sync.line());
		assertEquals(0, sync.agreed());
		assertEquals(TapSync.Step.WAITING, sync.step());
	}

	@Test
	void breaksAndCrowdedLinesAreNotAskedFor() {
		List<LyricLine> lines = List.of(new LyricLine(4_000, "one"), new LyricLine(8_000, ""), new LyricLine(9_000, "two"),
				new LyricLine(9_300, "right after two"), new LyricLine(9_600, "and after that"), new LyricLine(14_000, "three"),
				new LyricLine(18_000, "four"));
		Lyrics lyrics = new Lyrics(lines, true, false);
		TapSync sync = new TapSync(lyrics, 0, 0, MOST);
		sync.at(0);
		assertEquals(0, sync.line());
		sync.tap(4_000);
		assertEquals(2, sync.line(), "not the break");
		sync.tap(9_000);
		assertEquals(5, sync.line(), "a line with time to read it first");
	}

	@Test
	void wordStampsSayWhenALineIsReallySung() {
		List<LyricLine> lines = new ArrayList<>();
		for (int i = 0; i < 10; i++) {
			long t = 5_000 + i * 4_000;
			lines.add(new LyricLine(t, "made up", "", 7, new int[] {0, 5}, new long[] {t + 600, t + 1_200}, -1));
		}
		Lyrics lyrics = new Lyrics(lines, true, false);
		TapSync sync = new TapSync(lyrics, 0, 0, MOST);
		sync.at(0);
		for (int i = 0; i < 3; i++) {
			sync.tap(lines.get(sync.line()).timeMs() + 600);
		}
		assertEquals(TapSync.Step.ALREADY, sync.step(), "tapped on the first word's own stamp, 0.6 s after the line's");
	}

	@Test
	void theEndOfTheSongWaitsForItToStartOver() {
		Lyrics lyrics = song(5, 2_000, 4_000);
		TapSync sync = new TapSync(lyrics, 0, 0, MOST);
		sync.at(16_500);
		assertEquals(-1, sync.line(), "the last line is only 1.5 s off, too soon to read it");
		assertEquals(TapSync.Tap.NOTHING, sync.tap(18_000));
		sync.at(30_000);
		assertEquals(-1, sync.line());
		sync.at(100);
		assertEquals(1, sync.line(), "from the top again");
		assertEquals(TapSync.Step.WAITING, sync.step());
	}

	@Test
	void aSeekShowsALineThatIsStillToCome() {
		Lyrics lyrics = song(40, 5_000, 4_000);
		TapSync sync = new TapSync(lyrics, 0, 0, MOST);
		sync.at(0);
		sync.tap(4_000);
		sync.at(60_000);
		assertTrue(lyrics.get(sync.line()).timeMs() > 60_000, "on: line " + sync.line());
		sync.at(20_000);
		long due = lyrics.get(sync.line()).timeMs();
		assertTrue(due > 20_000 && due < 30_000, "back: line " + sync.line());
		assertEquals(1, sync.agreed(), "the tap before the seek still counts");
	}

	@Test
	void aBeatTappedAlongToNeverChangesAnything() {
		// Someone who taps to the beat, not to the words: no three taps agree by themselves
		for (long beat = 250; beat <= 2_400; beat += 10) {
			Lyrics lyrics = song(40, 5_000, 4_000);
			TapSync sync = new TapSync(lyrics, 0, 0, MOST);
			for (long p = 0; p < 160_000 && sync.step() == TapSync.Step.WAITING; p += beat) {
				sync.at(p);
				sync.tap(p);
			}
			assertTrue(sync.step() == TapSync.Step.MIXED || beat <= TapSync.DOUBLE_MS && sync.step() == TapSync.Step.WAITING,
					"a beat every " + beat + " ms: " + sync.step());
		}
	}

	@Test
	void nothingIsAskedOfLyricsWithoutTimes() {
		assertTrue(TapSync.canTime(song(3, 1_000, 4_000)));
		assertFalse(TapSync.canTime(song(2, 1_000, 4_000)), "fewer lines than taps");
		assertFalse(TapSync.canTime(new Lyrics(song(20, 1_000, 4_000).lines(), false, false)), "untimed lyrics, spread out");
		assertFalse(TapSync.canTime(Lyrics.NONE));
		assertFalse(TapSync.canTime(Lyrics.INSTRUMENTAL));
		assertFalse(TapSync.canTime(new Lyrics(List.of(new LyricLine(0, ""), new LyricLine(1_000, "a"), new LyricLine(2_000, ""),
				new LyricLine(3_000, "b")), true, false)), "breaks are no lines");
	}

	/** A thousand listeners with an ordinary hand (0.06 s late, give or take 0.07 s) on songs off by up to 4.8 s either way. */
	@Test
	void ordinaryHandsLandWithinATenthOrTwo() {
		Random r = new Random(395);
		int done = 0;
		for (int i = 0; i < 1_000; i++) {
			long off = r.nextInt(9_600) - 4_800;
			Long[] errors = new Long[12];
			for (int k = 0; k < errors.length; k++) {
				errors[k] = r.nextInt(12) == 0 ? null : 60 + (long) (r.nextGaussian() * 70);
			}
			Lyrics lyrics = song(60, 3_000 + r.nextInt(20_000), 2_500 + r.nextInt(3_000));
			Listener l = new Listener(new TapSync(lyrics, 0, 0, MOST), lyrics, off, 0).taps(errors);
			TapSync.Step step = l.sync.step();
			if (step == TapSync.Step.DONE) {
				done++;
				near(off - 60, l.sync.timing(), 200, "listener " + i + " off by " + off);
			} else {
				assertTrue(step == TapSync.Step.ALREADY && Math.abs(off - 60) < 400, "listener " + i + " off by " + off + ": " + step);
			}
		}
		assertTrue(done > 900, "only " + done + " got there");
	}
}
