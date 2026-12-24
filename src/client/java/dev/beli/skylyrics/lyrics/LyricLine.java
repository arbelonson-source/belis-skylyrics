package dev.beli.skylyrics.lyrics;

import java.util.Objects;

/**
 * One line of lyrics. {@code timeMs} is when the line starts; blank text means an instrumental break.
 * {@code romaji} is the line written in Latin letters (a song with Japanese words, say) when the site gave it, else "".
 * {@code sungLength} is how much of {@code text} (in chars, from its start) is sung: all of it, except for lines that share
 * a stamp joined as "original / translation" ({@link LrcParser#joinSameStamp}), where only the original is sung and the
 * word timing is spread over it alone.
 * <p>
 * A plain class rather than a record only so it can keep its {@link #latin()} once worked out (the renderer asks for it
 * several times every frame); two lines are still equal when their time, text, romaji and sung length are.
 */
public final class LyricLine {
	private final long timeMs;
	private final String text;
	private final String romaji;
	private final int sungLength;
	/** {@link #latin()} once worked out; null until first asked. Made from the final fields alone, so a race only works it out twice. */
	private String latin;

	public LyricLine(long timeMs, String text, String romaji, int sungLength) {
		this.timeMs = timeMs;
		this.text = text;
		this.romaji = romaji;
		this.sungLength = sungLength < 0 || sungLength > text.length() ? text.length() : sungLength;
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

	/** The part of {@link #text} that is sung: the whole line, or the original of a joined "original / translation" line. */
	public String sungText() {
		return sungLength == text.length() ? text : text.substring(0, sungLength);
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
				&& Objects.equals(romaji, l.romaji);
	}

	@Override
	public int hashCode() {
		return Objects.hash(timeMs, text, romaji, sungLength);
	}

	@Override
	public String toString() {
		return "LyricLine[timeMs=" + timeMs + ", text=" + text + ", romaji=" + romaji + ", sungLength=" + sungLength + "]";
	}
}
