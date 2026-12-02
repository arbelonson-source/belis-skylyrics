package dev.beli.skylyrics.lyrics;

/**
 * One line of lyrics. {@code timeMs} is when the line starts; blank text means an instrumental break.
 * {@code romaji} is the line written in Latin letters (a song with Japanese words, say) when the site gave it, else "".
 */
public record LyricLine(long timeMs, String text, String romaji) {
	public LyricLine(long timeMs, String text) {
		this(timeMs, text, "");
	}

	public boolean isBreak() {
		return text.isBlank();
	}
}
