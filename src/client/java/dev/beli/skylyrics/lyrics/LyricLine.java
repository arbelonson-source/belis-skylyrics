package dev.beli.skylyrics.lyrics;

/**
 * One line of lyrics. {@code timeMs} is when the line starts; blank text means an instrumental break.
 * {@code romaji} is the line written in Latin letters (a song with Japanese words, say) when the site gave it, else "".
 */
public record LyricLine(long timeMs, String text, String romaji) {
	public LyricLine(long timeMs, String text) {
		this(timeMs, text, "");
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
