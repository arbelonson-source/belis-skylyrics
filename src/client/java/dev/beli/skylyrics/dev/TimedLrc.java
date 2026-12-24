package dev.beli.skylyrics.dev;

import java.util.Locale;

/** Builds the synced test lyrics the test hook swaps in: the given lines in turn, one every {@code stepMs}. */
final class TimedLrc {
	private TimedLrc() {
	}

	/** "a | b | c" as LRC, one line every {@code stepMs} from 0 until {@code lengthMs}, cycling through the lines. */
	static String of(String arg, int stepMs, long lengthMs) {
		if (stepMs <= 0) {
			throw new IllegalArgumentException("step must be above 0 ms: " + stepMs);
		}
		String[] parts = arg.split("\\s*\\|\\s*");
		if (parts.length == 0) {
			// Only bars ("|"): no words, so pauses
			parts = new String[] {""};
		}
		StringBuilder lrc = new StringBuilder();
		long ms = 0;
		for (int i = 0; ms < lengthMs; i++, ms += stepMs) {
			lrc.append(String.format(Locale.ROOT, "[%02d:%02d.%02d]%s%n", ms / 60000, ms / 1000 % 60, ms / 10 % 100, parts[i % parts.length]));
		}
		return lrc.toString();
	}

	/**
	 * Like {@link #of}, but a line written "a / b" becomes two lines with the same stamp, as lyrics that carry a translation
	 * are written: the lyrics then join them back into one line, "a / b", of which only "a" is sung.
	 */
	static String sameStamp(String arg, int stepMs, long lengthMs) {
		StringBuilder lrc = new StringBuilder();
		for (String line : of(arg, stepMs, lengthMs).lines().toList()) {
			int stamp = line.indexOf(']') + 1;
			for (String part : line.substring(stamp).split("\\s+/\\s+")) {
				lrc.append(line, 0, stamp).append(part).append(System.lineSeparator());
			}
		}
		return lrc.toString();
	}
}
