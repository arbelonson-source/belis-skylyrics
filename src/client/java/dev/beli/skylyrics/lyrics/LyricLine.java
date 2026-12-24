package dev.beli.skylyrics.lyrics;

/**
 * One line of lyrics. {@code timeMs} is when the line starts; blank text means an instrumental break.
 * {@code romaji} is the line written in Latin letters (a song with Japanese words, say) when the site gave it, else "".
 * {@code sungLength} is how much of {@code text} (in chars, from its start) is sung: all of it, except for lines that share
 * a stamp joined as "original / translation" ({@link LrcParser#joinSameStamp}), where only the original is sung and the
 * word timing is spread over it alone.
 */
public record LyricLine(long timeMs, String text, String romaji, int sungLength) {
	public LyricLine {
		if (sungLength < 0 || sungLength > text.length()) {
			sungLength = text.length();
		}
	}

	public LyricLine(long timeMs, String text) {
		this(timeMs, text, "");
	}

	public LyricLine(long timeMs, String text, String romaji) {
		this(timeMs, text, romaji, text.length());
	}

	/** The part of {@link #text} that is sung: the whole line, or the original of a joined "original / translation" line. */
	public String sungText() {
		return sungLength == text.length() ? text : text.substring(0, sungLength);
	}

	/**
	 * The small Latin-letter line to show under this line when Romaji is on: the site's {@link #romaji} when it gave one, else for
	 * a line with Hangul a Revised Romanization worked out here ({@link HangulRomanizer}), else "".
	 */
	public String latin() {
		if (!romaji.isEmpty()) {
			return romaji;
		}
		return HangulRomanizer.hasHangul(text) ? HangulRomanizer.romanize(text) : "";
	}

	public boolean isBreak() {
		return text.isBlank();
	}
}
