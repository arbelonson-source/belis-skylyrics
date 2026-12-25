package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;

import com.sun.management.ThreadMXBean;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.lyrics.LrcParser;
import dev.beli.skylyrics.lyrics.Lyrics;

/**
 * The top bar's equaliser says what it knows and no more: with word times it rises as a word is sung, without them it is a
 * slow wave while somebody sings, it lies low when nobody does, and it stands still while the music is paused.
 */
class EqualiserTest {
	/** Made-up lines: one with a held word and two quick ones, a break, a line without word times, a long gap, a last line. */
	private static final Lyrics SONG = lrc("[00:08.00]<00:08.00>Hold <00:11.00>the <00:11.50>lantern<00:13.00>", "[00:14.00]",
			"[00:18.00]Neon rivers over the sleeping town tonight", "[00:23.00]", "[00:40.00]One more line");

	private static Lyrics lrc(String... lines) {
		return LrcParser.parseSynced(String.join("\n", lines));
	}

	/** The equaliser over a stretch of a song, frame by frame: {@code h[frame][bar]}. */
	private static final class Play {
		final Equaliser eq = new Equaliser();
		final int fps;
		final List<float[]> h = new ArrayList<>();
		final List<Long> ms = new ArrayList<>();
		boolean playing = true, hideFlashes;
		float motion = 1;
		/** The frames' clock, which runs on when the song is paused or jumps. */
		double clock = 1e12;

		Play(int fps) {
			this.fps = fps;
		}

		/** Plays from {@code from} to {@code to} (song ms), or stands at {@code from} that long while paused. */
		Play over(Lyrics lyrics, long from, long to) {
			for (int f = 0; f * 1000.0 / fps < to - from; f++) {
				long at = from + (playing ? Math.round(f * 1000.0 / fps) : 0);
				clock += 1e9 / fps;
				eq.frame(lyrics, at, playing, motion, hideFlashes, (long) clock, 1f / fps);
				float[] now = new float[TopBarLayout.BARS];
				for (int i = 0; i < now.length; i++) {
					now[i] = eq.height(i);
					assertTrue(now[i] >= 0 && now[i] <= 1, "bar " + i + " is " + now[i] + " tall at " + at);
				}
				h.add(now);
				ms.add(at);
			}
			return this;
		}

		Play forget() {
			h.clear();
			ms.clear();
			return this;
		}

		float mean(int frame) {
			float sum = 0;
			for (float v : h.get(frame)) {
				sum += v;
			}
			return sum / TopBarLayout.BARS;
		}

		/** The bars' mean height in the first frame at or after {@code at}. */
		float meanAt(long at) {
			for (int f = 0; f < h.size(); f++) {
				if (ms.get(f) >= at) {
					return mean(f);
				}
			}
			throw new AssertionError("never played " + at);
		}

		/** The tallest any bar is. */
		float tallest() {
			float most = 0;
			for (float[] now : h) {
				for (float v : now) {
					most = Math.max(most, v);
				}
			}
			return most;
		}

		/** The most any bar moves from one frame to the next. */
		float step() {
			float most = 0;
			for (int f = 1; f < h.size(); f++) {
				for (int i = 0; i < TopBarLayout.BARS; i++) {
					most = Math.max(most, Math.abs(h.get(f)[i] - h.get(f - 1)[i]));
				}
			}
			return most;
		}

		/** The quickest any bar moves, in whole heights a second. */
		float speed() {
			return step() * fps;
		}

		/** How far bar {@code i} travels between its lowest and its highest. */
		float travel(int i) {
			float lo = 1, hi = 0;
			for (float[] now : h) {
				lo = Math.min(lo, now[i]);
				hi = Math.max(hi, now[i]);
			}
			return hi - lo;
		}

		/** The most rises of a tenth of the height or more that come within one second, of any bar (WCAG's flashes). */
		int flashesASecond() {
			int most = 0;
			for (int i = 0; i < TopBarLayout.BARS; i++) {
				List<Integer> starts = new ArrayList<>();
				float low = h.get(0)[i], high = low;
				boolean up = false;
				for (int f = 1; f < h.size(); f++) {
					float v = h.get(f)[i];
					if (up) {
						high = Math.max(high, v);
						if (v < high - 0.1f) {
							up = false;
							low = v;
						}
					} else if (v < low) {
						low = v;
					} else if (v > low + 0.1f) {
						up = true;
						high = v;
						starts.add(f);
					}
				}
				for (int a = 0; a < starts.size(); a++) {
					int n = 0;
					while (a + n < starts.size() && starts.get(a + n) - starts.get(a) < fps) {
						n++;
					}
					most = Math.max(most, n);
				}
			}
			return most;
		}
	}

	@Test
	void theBarsRiseAsAWordIsSungAndFallUntilTheNext() {
		for (int fps : new int[] {30, 60, 144}) {
			Play p = new Play(fps).over(SONG, 6000, 13_000);
			assertTrue(p.meanAt(7950) < 0.25f, "before the first word: " + p.meanAt(7950) + " at " + fps);
			float held = p.meanAt(8200);
			assertTrue(held > 0.55f, "\"Hold\" is being sung: " + held + " at " + fps);
			for (int f = 1; f < p.h.size(); f++) {
				if (p.ms.get(f) > 8250 && p.ms.get(f) < 11_000) {
					assertTrue(p.mean(f) <= p.mean(f - 1) + 1e-4f, "no rise while the word is held, at " + p.ms.get(f) + " at " + fps);
				}
			}
			float middle = p.meanAt(9500), end = p.meanAt(10_950);
			assertTrue(middle < held - 0.1f && end < middle - 0.1f, "it sinks over the held word: " + held + ", " + middle + ", " + end);
			assertTrue(p.meanAt(11_180) > end + 0.25f, "\"the\" lifts them again: " + end + " to " + p.meanAt(11_180));
			assertTrue(p.meanAt(11_680) > p.meanAt(11_490) + 0.15f, "and so does \"lantern\"");
		}
	}

	@Test
	void theBarsLieLowBetweenLinesAndInABreak() {
		Play p = new Play(60).over(SONG, 7000, 13_700).forget().over(SONG, 13_700, 18_000);
		assertTrue(p.tallest() < 0.25f, "after the last word and in the break: " + p.tallest());
		// The line without word times is sung by about 22 s at the latest; its break starts at 23 s
		p.over(SONG, 18_000, 24_000).forget().over(SONG, 24_000, 40_000);
		assertTrue(p.tallest() < 0.25f, "in the long gap: " + p.tallest());
		assertTrue(new Play(60).over(SONG, 0, 7900).tallest() < 0.25f, "before the first line");
	}

	@Test
	void aLineWithoutWordTimesIsASlowWaveThatClaimsNoBeat() {
		Play p = new Play(60).over(SONG, 17_000, 18_700).forget().over(SONG, 18_700, 22_900);
		assertTrue(p.speed() < 1, "no hops: " + p.speed() + " heights a second");
		for (int i = 0; i < TopBarLayout.BARS; i++) {
			assertTrue(p.travel(i) > 0.2f, "bar " + i + " moves: " + p.travel(i));
		}
		assertTrue(p.flashesASecond() <= 1, "a slow wave: " + p.flashesASecond());
	}

	@Test
	void theWaveIsNearlyASineAndHasNoSeam() {
		for (float at = -0.9f; at < 1; at += 0.001f) {
			assertEquals(Math.sin(at * 2 * Math.PI), Equaliser.wave(at), 0.061, "at " + at);
		}
		assertEquals(Equaliser.wave(0.99999f), Equaliser.wave(0), 1e-3f);
	}

	@Test
	void aSongWithoutTimedLyricsIsASlowWaveToo() {
		Lyrics plain = new Lyrics(SONG.lines(), false, false);
		for (Lyrics none : new Lyrics[] {Lyrics.NONE, Lyrics.INSTRUMENTAL, plain}) {
			Play p = new Play(60).over(none, 0, 1000).forget().over(none, 1000, 12_000);
			assertTrue(p.speed() < 1, "no hops: " + p.speed());
			assertTrue(p.travel(0) > 0.2f, "it moves: " + p.travel(0));
		}
	}

	@Test
	void pausedTheyStandStill() {
		for (long at : new long[] {8200, 15_000, 19_000}) {
			Play p = new Play(60).over(SONG, at - 1000, at);
			p.playing = false;
			p.forget().over(SONG, at, at + 1500).forget().over(SONG, at, at + 3000);
			assertEquals(0, p.step(), 1e-4f, "still, paused at " + at);
			assertTrue(p.tallest() < 0.01f, "and at rest: " + p.tallest());
		}
	}

	@Test
	void nothingJumpsWhenTheSongOrItsLyricsChange() {
		Lyrics other = lrc("[00:01.00]Quiet harbours in the morning rain", "[00:09.00]<00:09.00>Sail <00:09.80>on<00:10.50>");
		for (int fps : new int[] {60, 240}) {
			// The most the old bars moved in one frame: from one end to the other at 16 a second
			float most = 16f / fps + 1e-4f;
			Play p = new Play(fps).over(SONG, 7500, 8100).over(other, 8100, 9100).over(Lyrics.NONE, 9100, 9600).over(SONG, 11_550, 11_700)
					.over(other, 0, 1500).over(SONG, 18_500, 19_500).over(SONG, 8000, 8500);
			assertTrue(p.step() <= most, "a jump of " + p.step() + " at " + fps + " fps");
		}
	}

	/** Words that come in quicker than three a second share a rise, across lines too. */
	@Test
	void neverMoreThanThreeFlashesASecond() {
		for (int gap : new int[] {90, 125, 170, 200, 250, 300, 333, 340, 400, 700}) {
			StringBuilder song = new StringBuilder();
			long at = 1000;
			for (int line = 0; line < 6; line++) {
				song.append(stamp('[', at, ']'));
				for (int w = 0; w < 7; w++) {
					song.append(stamp('<', at, '>')).append("la").append(w).append(' ');
					at += gap;
				}
				song.append('\n');
			}
			Lyrics fast = LrcParser.parseSynced(song.toString());
			assertTrue(fast.wordTimed(0) && fast.wordTimed(5), "word times in every line");
			for (int fps : new int[] {24, 60, 144}) {
				Play p = new Play(fps).over(fast, 0, at + 500);
				assertTrue(p.flashesASecond() <= 3, p.flashesASecond() + " in a second at " + gap + " ms a word, " + fps + " fps");
				assertTrue(p.tallest() > 0.6f, "they do rise at " + gap + " ms a word: " + p.tallest());
			}
			// Somebody drags the song back and forth over the words
			Play drag = new Play(60);
			for (int k = 0; k < 40; k++) {
				drag.over(fast, 1000 + (k * 7 % 11) * gap, 1000 + (k * 7 % 11) * gap + 120);
			}
			assertTrue(drag.flashesASecond() <= 3, drag.flashesASecond() + " in a second while the song is dragged, " + gap + " ms a word");
		}
	}

	/** A quick run is one swell after the other, not a rise that is cut off as its word ends and lies low until the next may come. */
	@Test
	void quickWordsShareARise() {
		StringBuilder run = new StringBuilder("[00:01.00]");
		for (int w = 0; w < 40; w++) {
			run.append(stamp('<', 1000 + w * 90, '>')).append("la").append(w).append(' ');
		}
		Play p = new Play(60).over(LrcParser.parseSynced(run.toString()), 500, 1200).forget().over(LrcParser.parseSynced(run.toString()), 1200, 4500);
		float sum = 0;
		for (int f = 0; f < p.h.size(); f++) {
			sum += p.mean(f);
		}
		assertTrue(sum / p.h.size() > 0.4f, "a quick run keeps them up: " + sum / p.h.size());
	}

	private static String stamp(char open, long ms, char close) {
		return String.format(java.util.Locale.ROOT, "%c%02d:%05.2f%c", open, ms / 60_000, ms % 60_000 / 1000.0, close);
	}

	@Test
	void minecraftsCalmSettingsKeepThemCalm() {
		// Distortion Effects at 0: nothing moves while the music plays, and a pause still shows
		Play still = new Play(60);
		still.motion = 0;
		still.over(SONG, 5000, 6500).forget().over(SONG, 6500, 24_000);
		assertEquals(0, still.step(), 1e-3f, "no motion wanted");
		assertTrue(still.tallest() > 0.1f, "playing doesn't look like paused: " + still.tallest());
		// At a half they move half as far
		Play half = new Play(60);
		half.motion = 0.5f;
		Play full = new Play(60).over(SONG, 7000, 13_000);
		half.over(SONG, 7000, 13_000);
		assertTrue(half.travel(0) < full.travel(0) * 0.7f, half.travel(0) + " of " + full.travel(0));
		Play halfWave = new Play(60);
		halfWave.motion = 0.5f;
		halfWave.over(SONG, 17_000, 18_700).forget().over(SONG, 18_700, 22_900);
		Play fullWave = new Play(60).over(SONG, 17_000, 18_700).forget().over(SONG, 18_700, 22_900);
		assertTrue(halfWave.travel(0) < fullWave.travel(0) * 0.7f, "the wave: " + halfWave.travel(0) + " of " + fullWave.travel(0));
		// Hide Lightning Flashes: no quick rises, word times or not
		Play dim = new Play(60);
		dim.hideFlashes = true;
		dim.over(SONG, 5000, 24_000);
		assertTrue(dim.speed() < 1.5f, "no quick rises: " + dim.speed());
	}

	/** The song's place is read afresh now and then and may slip back a little: the word being sung doesn't start over. */
	@Test
	void aSlipOfTheSongsClockDoesNotStartTheWordAgain() {
		Play p = new Play(60).over(SONG, 10_500, 11_040);
		// Back over the start of "the", and on
		p.over(SONG, 10_960, 11_300);
		assertTrue(p.flashesASecond() <= 1, p.flashesASecond() + " rises for one word");
		// Nor does a longer way back inside a held word lift them again without a new word
		p.over(SONG, 13_500, 15_000).over(SONG, 8000, 10_500).forget().over(SONG, 8300, 10_900);
		assertEquals(0, p.flashesASecond(), "rises without a word");
	}

	/** A line joined with its translation has to cut its text to count the sung letters: once a line, not once a frame. */
	@Test
	void aFrameBuildsNothing() {
		Lyrics joined = lrc("[00:01.00]Over the quiet hill", "[00:01.00]Sobre la colina callada", "[00:30.00]<00:30.00>Hold <00:33.00>on<00:36.00>");
		Equaliser eq = new Equaliser();
		ThreadMXBean mx = (ThreadMXBean) ManagementFactory.getThreadMXBean();
		long id = Thread.currentThread().threadId();
		for (long at : new long[] {2000, 31_000, 50_000}) {
			long used = 0;
			for (int round = 0; round < 2; round++) {
				long before = mx.getThreadAllocatedBytes(id);
				for (int f = 0; f < 20_000; f++) {
					eq.frame(joined, at + f % 500, true, 1, false, 1_000_000_000L + f * 16_666_667L, 1 / 60f);
				}
				used = mx.getThreadAllocatedBytes(id) - before;
			}
			assertTrue(used < 20_000 * 8L, used / 20_000 + " bytes a frame at " + at);
		}
	}
}
