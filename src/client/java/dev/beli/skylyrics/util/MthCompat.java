package dev.beli.skylyrics.util;

/**
 * Minecraft's Mth.clamp, which 26.4 removed. Same rules as it had: a value below the minimum gives the minimum, and above
 * the maximum the maximum; a minimum above the maximum is not an error (Math.clamp throws on it), the minimum wins.
 * The 26.4 build swaps every call of Mth's clamp for this one (stonecutter.gradle.kts).
 */
public final class MthCompat {
	private MthCompat() {
	}

	public static int clamp(int value, int min, int max) {
		return value < min ? min : Math.min(value, max);
	}

	public static long clamp(long value, long min, long max) {
		return value < min ? min : Math.min(value, max);
	}

	public static float clamp(float value, float min, float max) {
		return value < min ? min : Math.min(value, max);
	}

	public static double clamp(double value, double min, double max) {
		return value < min ? min : Math.min(value, max);
	}
}
