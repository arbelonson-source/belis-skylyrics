package dev.beli.skylyrics.render;

import dev.beli.skylyrics.lyrics.Lyrics;

/** How tall the top bar's little equaliser bars are, kept apart from drawing so it can be tested. */
final class Equaliser {
	/** The bars pick new heights a few times a second, not every frame. */
	private static final float STEPS_PER_S = 4;

	private final float[] height = new float[TopBarLayout.BARS];

	/** How tall bar {@code i} is now: 0 resting, 1 the tallest. */
	float height(int i) {
		return height[i];
	}

	/** All bars down at once, as at the start. */
	void reset() {
		java.util.Arrays.fill(height, 0);
	}

	/**
	 * One frame.
	 *
	 * @param lyrics the song's lyrics, {@link Lyrics#NONE} while there are none
	 * @param sungMs the song time that is sung now, without the lead the lyrics are shown early by
	 * @param motion Minecraft's Distortion Effects, 0 to 1
	 * @param hideFlashes Minecraft's Hide Lightning Flashes
	 * @param now this frame's {@link System#nanoTime}
	 * @param dt seconds since the frame before
	 */
	void frame(Lyrics lyrics, long sungMs, boolean playing, float motion, boolean hideFlashes, long now, float dt) {
		for (int i = 0; i < height.length; i++) {
			float target = 0;
			if (playing) {
				// Each bar changes on its own beat, a quarter step after the one before
				long n = (long) (now / 1e9 * STEPS_PER_S + i * 0.25f);
				target = 0.15f + 0.85f * hash01(n * 31 + i * 7919);
			}
			height[i] += (target - height[i]) * Math.min(1, dt * 16);
		}
	}

	/** A number from 0 to 1 that looks random but is the same for the same seed. */
	private static float hash01(long seed) {
		long z = seed * 0x9E3779B97F4A7C15L;
		z = (z ^ (z >>> 31)) * 0xBF58476D1CE4E5B9L;
		return ((z ^ (z >>> 29)) >>> 40) / (float) (1L << 24);
	}
}
