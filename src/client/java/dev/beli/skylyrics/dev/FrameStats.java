package dev.beli.skylyrics.dev;

import java.util.Arrays;
import java.util.Locale;

/**
 * The test hook's {@code frames <label> <seconds>}: the time between successive rendered frames, kept free of Minecraft so
 * the arithmetic can be tested. The 95th percentile is the nearest rank: sorted, the value 95 % of the frames are at or under.
 */
final class FrameStats {
	static final int MAX_SECONDS = 600;

	private long[] nanos = new long[1024];
	private int count;

	record Plan(String label, int seconds) {
	}

	/** "label seconds": a label of letters, digits, "-", "_" and ".", and 1 to 600 whole seconds. Throws IllegalArgumentException otherwise. */
	static Plan parse(String arg) {
		String[] words = arg.strip().split("\\s+");
		if (words.length != 2) {
			throw new IllegalArgumentException("expected: <label> <seconds>");
		}
		if (!words[0].matches("[A-Za-z0-9_.-]+")) {
			throw new IllegalArgumentException("bad label " + words[0]);
		}
		int seconds;
		try {
			seconds = Integer.parseInt(words[1]);
		} catch (NumberFormatException e) {
			throw new IllegalArgumentException("seconds must be a whole number", e);
		}
		if (seconds < 1 || seconds > MAX_SECONDS) {
			throw new IllegalArgumentException("seconds must be 1 to " + MAX_SECONDS);
		}
		return new Plan(words[0], seconds);
	}

	/** One frame took this many nanoseconds (from the start of the one before to the start of this one). */
	void add(long frameNanos) {
		if (count == nanos.length) {
			nanos = Arrays.copyOf(nanos, count * 2);
		}
		nanos[count++] = frameNanos;
	}

	int count() {
		return count;
	}

	double averageMs() {
		if (count == 0) {
			return 0;
		}
		long sum = 0;
		for (int i = 0; i < count; i++) {
			sum += nanos[i];
		}
		return sum / (double) count / 1_000_000.0;
	}

	double percentile95Ms() {
		if (count == 0) {
			return 0;
		}
		long[] sorted = Arrays.copyOf(nanos, count);
		Arrays.sort(sorted);
		int rank = (int) Math.ceil(0.95 * count); // 1-based nearest rank
		return sorted[rank - 1] / 1_000_000.0;
	}

	double maxMs() {
		long max = 0;
		for (int i = 0; i < count; i++) {
			max = Math.max(max, nanos[i]);
		}
		return max / 1_000_000.0;
	}

	/** The one line a check reads: {@code FRAMES label=x frames=1200 avg_ms=8.31 p95_ms=11.02 max_ms=40.12}. */
	String line(String label) {
		return String.format(Locale.ROOT, "FRAMES label=%s frames=%d avg_ms=%.2f p95_ms=%.2f max_ms=%.2f",
				label, count, averageMs(), percentile95Ms(), maxMs());
	}

	/**
	 * The test hook's {@code memory <label>} line, for a long game that compares its start, middle and end:
	 * {@code MEMORY label=x used_mb=412 max_mb=4096 mod_threads=7 threads=61}. {@code usedBytes} is read after a garbage
	 * collection, so it is what the game keeps, not what it has not cleaned up yet.
	 */
	static String memoryLine(String label, long usedBytes, long maxBytes, int modThreads, int threads) {
		if (!label.matches("[A-Za-z0-9_.-]+")) {
			throw new IllegalArgumentException("bad label " + label);
		}
		return String.format(Locale.ROOT, "MEMORY label=%s used_mb=%d max_mb=%d mod_threads=%d threads=%d",
				label, usedBytes / (1024 * 1024), maxBytes / (1024 * 1024), modThreads, threads);
	}
}
