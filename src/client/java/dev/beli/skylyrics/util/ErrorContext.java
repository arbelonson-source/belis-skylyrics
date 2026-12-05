package dev.beli.skylyrics.util;

import java.util.regex.Pattern;

/**
 * The short tag on the first error line of the game log, so a pasted log says which SkyLyrics version, layout, lyrics
 * site and music reader were in use. It is fed only version strings, enum names and class names; a value that holds
 * anything but letters, digits and . + _ - (a path, a name with spaces, a token field) is shown as "?" instead,
 * and the result goes through {@link LogText#scrub} anyway. It never takes a song, an artist or an account.
 */
public final class ErrorContext {
	private static final Pattern PLAIN = Pattern.compile("[A-Za-z0-9.+_-]{1,40}");

	private ErrorContext() {
	}

	/** E.g. {@code [SkyLyrics 0.9.0+1.21.11, layout ARC, lyrics LRCLIB, player MprisSource]}. */
	public static String tag(String version, Enum<?> layout, String lyricsSource, String musicReader) {
		return LogText.scrub("[SkyLyrics " + plain(version) + ", layout " + plain(layout == null ? null : layout.name())
				+ ", lyrics " + plain(lyricsSource) + ", player " + plain(musicReader) + "]");
	}

	private static String plain(String value) {
		return value != null && PLAIN.matcher(value).matches() ? value : "?";
	}
}
