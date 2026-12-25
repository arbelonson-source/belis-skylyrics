package dev.beli.skylyrics.lyrics;

import java.util.Arrays;
import java.util.Objects;

/**
 * One line of lyrics. {@code timeMs} is when the line starts; blank text means an instrumental break.
 * {@code romaji} is the line written in Latin letters (a song with Japanese words, say) when the site gave it, else "".
 * {@code sungLength} is how much of {@code text} (in chars, from its start) is sung: all of it, except for lines that share
 * a stamp joined as "original / translation" ({@link LrcParser#joinSameStamp}), where only the original is sung and the
 * word timing is spread over it alone.
 * <p>
 * A line from "enhanced" LRC also has its word stamps ({@code <mm:ss.xx>} before a word): {@link #wordStart} is where a
 * stamped word starts in {@link #sungText} (in code points) and {@link #wordTime} when it is sung; {@link #wordsEnd} is a
 * last stamp after the final word, when one ends the line ("world<00:14.50>"), else -1. Most lines have none.
 * <p>
 * A plain class rather than a record only so it can keep its {@link #latin()} once worked out (the renderer asks for it
 * several times every frame); two lines are still equal when their time, text, romaji, sung length and word stamps are.
 */
public final class LyricLine {
	private final long timeMs;
	private final String text;
	private final String romaji;
	private final int sungLength;
	/** Code point in {@link #sungText} where each stamped word starts, rising; empty for a line without word stamps. */
	private final int[] wordStarts;
	/** When each stamped word is sung, in song milliseconds like {@link #timeMs}. */
	private final long[] wordTimes;
	private final long wordsEnd;
	/** {@link #latin()} once worked out; null until first asked. Made from the final fields alone, so a race only works it out twice. */
	private String latin;
	/** {@link #translation()} once worked out, kept the same way. */
	private String translation;

	public LyricLine(long timeMs, String text, String romaji, int sungLength) {
		this(timeMs, text, romaji, sungLength, NO_STARTS, NO_TIMES, -1);
	}

	private static final int[] NO_STARTS = new int[0];
	private static final long[] NO_TIMES = new long[0];

	/**
	 * A line with word stamps: {@code wordStarts[k]} (code points into the sung part, rising) is sung at {@code wordTimes[k]};
	 * {@code wordsEnd} ends the last word, or is -1. Stamps past the sung part, or out of order, are left out.
	 */
	public LyricLine(long timeMs, String text, String romaji, int sungLength, int[] wordStarts, long[] wordTimes, long wordsEnd) {
		this.timeMs = timeMs;
		this.text = text;
		this.romaji = romaji;
		this.sungLength = sungLength < 0 || sungLength > text.length() ? text.length() : sungLength;
		if (wordStarts.length == 0 || wordTimes.length == 0) {
			this.wordStarts = NO_STARTS;
			this.wordTimes = NO_TIMES;
			this.wordsEnd = -1;
			return;
		}
		int sungCps = text.codePointCount(0, this.sungLength);
		int n = 0;
		int[] starts = new int[Math.min(wordStarts.length, wordTimes.length)];
		long[] times = new long[starts.length];
		for (int k = 0; k < starts.length; k++) {
			int at = wordStarts[k];
			// A stamp after the last sung letter (on a translation, or past a cut-off line) times nothing sung
			if (at < 0 || at >= sungCps || n > 0 && (at <= starts[n - 1] || wordTimes[k] < times[n - 1])) {
				continue;
			}
			starts[n] = at;
			times[n] = wordTimes[k];
			n++;
		}
		this.wordStarts = n == starts.length ? starts : Arrays.copyOf(starts, n);
		this.wordTimes = n == times.length ? times : Arrays.copyOf(times, n);
		this.wordsEnd = n > 0 && wordsEnd >= times[n - 1] ? wordsEnd : -1;
	}

	public LyricLine(long timeMs, String text, String romaji) {
		this(timeMs, text, romaji, text.length());
	}

	public LyricLine(long timeMs, String text) {
		this(timeMs, text, "");
	}

	public long timeMs() {
		return timeMs;
	}

	public String text() {
		return text;
	}

	public String romaji() {
		return romaji;
	}

	public int sungLength() {
		return sungLength;
	}

	/** How many words have their own stamp; 0 for a line without word stamps (timed by letter count). */
	public int wordStamps() {
		return wordStarts.length;
	}

	/** Where stamped word {@code k} starts in {@link #sungText}, in code points. */
	public int wordStart(int k) {
		return wordStarts[k];
	}

	/** When stamped word {@code k} is sung, in song milliseconds. */
	public long wordTime(int k) {
		return wordTimes[k];
	}

	/** The stamp that ends the last word, or -1 when the line has none. */
	public long wordsEnd() {
		return wordsEnd;
	}

	/** This line at {@code newTimeMs}, its word stamps moved along by as much. */
	public LyricLine at(long newTimeMs) {
		if (newTimeMs == timeMs) {
			return this;
		}
		long shift = newTimeMs - timeMs;
		long[] times = wordTimes.clone();
		for (int k = 0; k < times.length; k++) {
			times[k] += shift;
		}
		return new LyricLine(newTimeMs, text, romaji, sungLength, wordStarts, times, wordsEnd < 0 ? -1 : wordsEnd + shift);
	}

	/** This line starting at {@code newTimeMs}, its word stamps left where they are in the song. */
	public LyricLine withTime(long newTimeMs) {
		return newTimeMs == timeMs ? this : new LyricLine(newTimeMs, text, romaji, sungLength, wordStarts, wordTimes, wordsEnd);
	}

	/** This line with {@code romaji} as its Latin-letter line, all else kept. */
	public LyricLine withRomaji(String romaji) {
		return new LyricLine(timeMs, text, romaji, sungLength, wordStarts, wordTimes, wordsEnd);
	}

	/** This line with {@code text} in place of its own, sung up to {@code sungLength}, its word stamps kept. */
	public LyricLine withText(String text, int sungLength) {
		return new LyricLine(timeMs, text, romaji, sungLength, wordStarts, wordTimes, wordsEnd);
	}

	/** The part of {@link #text} that is sung: the whole line, or the original of a joined "original / translation" line. */
	public String sungText() {
		return sungLength == text.length() ? text : text.substring(0, sungLength);
	}

	/** What a joined "original / translation" line says after the original, "" for a line that is all sung. */
	public String translation() {
		String t = translation;
		if (t == null) {
			int from = sungLength + LrcParser.JOINED.length();
			translation = t = sungLength == 0 || from >= text.length() ? "" : text.substring(from).strip();
		}
		return t;
	}

	/**
	 * The small Latin-letter line to show under this line when Romaji is on: the site's {@link #romaji} when it gave one, else for
	 * a line with Hangul a Revised Romanization worked out here ({@link HangulRomanizer}), else "". Worked out once and kept.
	 */
	public String latin() {
		String l = latin;
		if (l == null) {
			l = !romaji.isEmpty() ? romaji : HangulRomanizer.hasHangul(text) ? HangulRomanizer.romanize(text) : "";
			latin = l;
		}
		return l;
	}

	public boolean isBreak() {
		return text.isBlank();
	}

	@Override
	public boolean equals(Object o) {
		return o == this || o instanceof LyricLine l && timeMs == l.timeMs && sungLength == l.sungLength && Objects.equals(text, l.text)
				&& Objects.equals(romaji, l.romaji) && wordsEnd == l.wordsEnd && Arrays.equals(wordStarts, l.wordStarts)
				&& Arrays.equals(wordTimes, l.wordTimes);
	}

	@Override
	public int hashCode() {
		return Objects.hash(timeMs, text, romaji, sungLength, wordsEnd, Arrays.hashCode(wordStarts), Arrays.hashCode(wordTimes));
	}

	@Override
	public String toString() {
		return "LyricLine[timeMs=" + timeMs + ", text=" + text + ", romaji=" + romaji + ", sungLength=" + sungLength
				+ (wordStarts.length == 0 ? "" : ", wordStarts=" + Arrays.toString(wordStarts) + ", wordTimes=" + Arrays.toString(wordTimes) + ", wordsEnd=" + wordsEnd) + "]";
	}
}
