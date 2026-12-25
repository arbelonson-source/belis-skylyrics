package dev.beli.skylyrics.render;

import java.util.Arrays;

import org.jspecify.annotations.Nullable;

import dev.beli.skylyrics.lyrics.LyricLine;
import dev.beli.skylyrics.lyrics.Lyrics;

/**
 * How tall the top bar's little equaliser bars are. The mod never hears the music, only knows where the song is, so the
 * bars show what is known and nothing else:
 * <ul>
 * <li>a line with word times: they rise as a word is sung and sink until the next one, over a held word slowly;
 * <li>a line without them, and a song without timed lyrics: a slow wave, which claims no beat;
 * <li>between lines and in breaks: the same wave, low and small;
 * <li>paused: at rest.
 * </ul>
 * Plain maths, kept apart from drawing so it can be tested. A frame looks at the lyrics only when a word or a line is
 * over, and builds nothing.
 */
final class Equaliser {
	/**
	 * Rises begin at least this far apart: {@link Calm#FLASH_GAP_NS}, so the bars never flash more than three times a second,
	 * and a little more, as one rise can show a frame or two later than another. Words sung quicker than that share a rise.
	 */
	private static final long RISE_GAP_NS = Calm.FLASH_GAP_NS + 30_000_000L, SHARE_MS = RISE_GAP_NS / 1_000_000 + 1;
	/** A rise that starts this much after its word (after a seek, or a word that had to wait) counts its time from then. */
	private static final long LATE_MS = 50;
	/** The song's clock may slip back this far before a word's start without the word being over. */
	private static final long SLIP_MS = 300;
	/** The lowest a bar rises to for a word, and how much of its height is left when the next word comes. */
	private static final float LEAST_PEAK = 0.55f, SUNK = 0.25f;
	/** The slow wave: how long one takes, and how far each bar is behind the one before it, as a share of a wave. */
	private static final long WAVE_NS = 3_000_000_000L;
	private static final float WAVE_LAG = 0.14f;
	/** The wave's middle and how far it goes up and down from it, while nobody sings and while somebody does. */
	private static final float QUIET = 0.12f, QUIET_SWING = 0.1f, SUNG = 0.42f, SUNG_SWING = 0.24f;
	/** Where the bars stand with Distortion Effects at 0: up, so that playing doesn't look like paused. */
	private static final float STILL = 0.3f;
	/** How quickly the bars follow (per second): a word, everything else, and the wave as it grows or goes low. */
	private static final float WORD_RATE = 16, RATE = 8, SWELL_RATE = 3;

	private final float[] height = new float[TopBarLayout.BARS];
	/** How far the wave has grown from quiet (0) to somebody singing (1). */
	private float swell;

	/** The line last looked at, and when its singing ends (its start or before for a break: nobody sings). */
	private @Nullable Lyrics lyrics;
	private int line = -1;
	private boolean wordTimed;
	private long sungEnd = Long.MIN_VALUE;

	/** The word the bars rose for last, while it lasts: when it starts and is over in the song, and how high each bar goes. */
	private boolean onWord;
	private long wordAt, wordEnd;
	/** How much of the word's height is left, sinking from 1 while it is sung. */
	private float left;
	private final float[] peak = new float[TopBarLayout.BARS];
	/** When (on the frames' clock) the last rise began. */
	private long roseAt;
	private boolean rose;

	/** How tall bar {@code i} is now: 0 resting, 1 the tallest. */
	float height(int i) {
		return height[i];
	}

	/** All bars down at once and no song kept, as at the start: for while they aren't drawn. */
	void reset() {
		Arrays.fill(height, 0);
		swell = 0;
		lyrics = null;
		onWord = false;
	}

	/**
	 * One frame.
	 *
	 * @param song the song's lyrics, {@link Lyrics#NONE} while there are none
	 * @param sungMs the song time that is sung now, without the lead the lyrics are shown early by
	 * @param motion Minecraft's Distortion Effects, 0 to 1
	 * @param hideFlashes Minecraft's Hide Lightning Flashes: no quick rises, only the wave
	 * @param now this frame's {@link System#nanoTime}
	 * @param dt seconds since the frame before
	 */
	void frame(Lyrics song, long sungMs, boolean playing, float motion, boolean hideFlashes, long now, float dt) {
		if (!playing) {
			onWord = false;
			swell = 0;
			follow(RATE, dt, 0);
			return;
		}
		if (song != lyrics) {
			lyrics = song;
			line = -1;
			look(song, line);
			onWord = false;
		}
		if (onWord && (hideFlashes || sungMs < wordAt - SLIP_MS || sungMs >= wordEnd)) {
			onWord = false;
		}
		boolean sung = true; // nothing is known of a song without timed lyrics but that it plays
		if (!onWord && song.synced() && !song.isEmpty()) {
			int at = song.indexAt(sungMs);
			if (at != line) {
				line = at;
				look(song, at);
			}
			sung = sungMs < sungEnd;
			if (sung && wordTimed && !hideFlashes) {
				sung = false;
				rise(song, sungMs, now);
			}
		}
		if (onWord) {
			swell = 0;
			float through = Math.clamp((sungMs - wordAt) / (float) (wordEnd - wordAt), 0f, 1f);
			// Only ever down: the song going back inside the word is no new word
			left = Math.min(left, 1 - (1 - SUNK) * through);
			float k = ease(WORD_RATE, dt);
			for (int i = 0; i < height.length; i++) {
				height[i] += (Calm.around(peak[i] * left, STILL, motion) - height[i]) * k;
			}
			return;
		}
		swell += ((sung ? 1 : 0) - swell) * ease(SWELL_RATE, dt);
		if (motion <= 0) {
			follow(RATE, dt, STILL);
			return;
		}
		float middle = QUIET + (SUNG - QUIET) * swell, swing = QUIET_SWING + (SUNG_SWING - QUIET_SWING) * swell;
		float phase = Math.floorMod(now, WAVE_NS) / (float) WAVE_NS;
		float k = ease(RATE, dt);
		for (int i = 0; i < height.length; i++) {
			float to = middle + swing * wave(phase - i * WAVE_LAG);
			height[i] += (Calm.around(to, STILL, motion) - height[i]) * k;
		}
	}

	/** Takes line {@code at} of the song (-1 before the first): whether its words have times, and when its singing ends. */
	private void look(Lyrics song, int at) {
		LyricLine now = song.get(at);
		boolean words = now != null && !now.isBreak();
		wordTimed = words && song.wordTimed(at);
		sungEnd = words ? Math.min(song.sungEnd(at), song.lineEnd(at)) : Long.MIN_VALUE;
	}

	/**
	 * Starts a rise for the word of the line sung at {@code sungMs}, if one is and the last rise is long enough ago; else
	 * the word waits, and rises (as far as there is still something of it to come) once it may.
	 */
	private void rise(Lyrics song, long sungMs, long now) {
		if (rose && now - roseAt < RISE_GAP_NS) {
			return;
		}
		LyricLine words = song.get(line);
		int n = words.wordStamps(), k = -1;
		while (k + 1 < n && words.wordTime(k + 1) <= sungMs) {
			k++;
		}
		if (k < 0 && words.wordStart(0) == 0) {
			return; // the line is up, its first word isn't sung yet
		}
		long start = k < 0 ? words.timeMs() : words.wordTime(k);
		long shared = Math.max(start, sungMs - LATE_MS) + SHARE_MS;
		int next = k + 1;
		while (next < n && words.wordTime(next) < shared) {
			next++;
		}
		wordAt = start;
		wordEnd = Math.max(sungMs + 1, next < n ? Math.min(words.wordTime(next), sungEnd) : sungEnd);
		for (int i = 0; i < peak.length; i++) {
			peak[i] = LEAST_PEAK + (1 - LEAST_PEAK) * hash01((line * 1009L + k) * 31 + i * 7919L);
		}
		left = 1;
		onWord = true;
		rose = true;
		roseAt = now;
	}

	private void follow(float rate, float dt, float target) {
		float k = ease(rate, dt);
		for (int i = 0; i < height.length; i++) {
			height[i] += (target - height[i]) * k;
		}
	}

	/** The share of the way to its target something moves in {@code dt} seconds at {@code rate} a second. */
	private static float ease(float rate, float dt) {
		return Math.min(1, rate * dt);
	}

	/** A sine from two parabolas, which is all a bar a few pixels tall needs: -1 to 1, one wave from {@code at} 0 to 1 ({@code at} above -1). */
	static float wave(float at) {
		float t = at + 1;
		t = 2 * (t - (int) t) - 1;
		return -4 * t * (1 - Math.abs(t));
	}

	/** A number from 0 to 1 that looks random but is the same for the same seed: each word gets its own shape. */
	private static float hash01(long seed) {
		long z = seed * 0x9E3779B97F4A7C15L;
		z = (z ^ (z >>> 31)) * 0xBF58476D1CE4E5B9L;
		return ((z ^ (z >>> 29)) >>> 40) / (float) (1L << 24);
	}
}
