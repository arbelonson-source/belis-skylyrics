package dev.beli.skylyrics.media;

import java.util.regex.Pattern;

/**
 * How version 0.9.0's readers named a song before its title went to the cleaner, where today's readers read it otherwise: an
 * untagged song file's name on Linux and Windows, split only at a spaced "-", "\u2013" or "\u2014", and a Mac radio station's
 * stream line, split at the first " - " ({@code git show v0.9.0:src/client/java/dev/beli/skylyrics/media/MprisSource.java},
 * WindowsMediaSource.java, MacMediaSource.java). {@link SongNames090} is handed this reading, so a song's timing saved under
 * 0.9.0's name is still found. Don't change these to match today's readers: they stand for a release that can't change.
 */
final class Readers090 {
	/** The ending of a sound or video file's name ("Song.flac"). */
	private static final Pattern MEDIA_ENDING = Pattern.compile("(?i)\\.(mp3|flac|ogg|oga|opus|m4a|m4b|aac|alac|wav|wave|wma|ape|wv|mpc|spx|tta"
			+ "|aif|aiff|aifc|dsf|dff|ac3|dts|mka|mkv|mp4|m4v|webm|mov|avi|wmv|flv|mpg|mpeg|ts|3gp)$");
	/** "Band - Song" in a file name. */
	private static final Pattern FILE_DASH = Pattern.compile("\\s+[-\u2013\u2014]\\s+");
	/** "07" in "07 - Song.mp3": a track number, not a band. */
	private static final Pattern TRACK_NUMBER = Pattern.compile("\\d{1,3}");

	private Readers090() {
	}

	/**
	 * {@code read} with the title and artist 0.9.0's Linux reader gave a song it named after its file {@code file} ("Band -
	 * Song.mp3"), {@code artist} being the artist the player sent.
	 */
	static Track linuxFile(Track read, String file, String artist) {
		return split(read, MEDIA_ENDING.matcher(file).replaceFirst("").strip(), artist);
	}

	/** The song 0.9.0's Windows reader made of what a media session sent: {@code sent} itself unless its title ends like a file. */
	static Track windowsFile(Track sent) {
		var ending = MEDIA_ENDING.matcher(sent.title());
		if (!ending.find()) {
			return sent;
		}
		String title = sent.title().substring(0, ending.start()).strip();
		return title.isEmpty() ? sent : split(sent, title, sent.artist());
	}

	/** {@code read} named after a file's name {@code title} (its ending gone): "Band - Song" is "Song" by "Band" when no artist was sent. */
	private static Track split(Track read, String title, String artist) {
		String[] parts = FILE_DASH.split(title, 2);
		if (artist.isEmpty() && parts.length == 2 && !parts[0].isBlank() && !parts[1].isBlank()) {
			title = parts[1].strip();
			if (!TRACK_NUMBER.matcher(parts[0].strip()).matches()) {
				artist = parts[0].strip();
			}
		}
		return new Track(title, artist, read.album(), read.lengthMs(), read.artUrl(), read.player(), read.uri());
	}

	/** The artist and title 0.9.0's Mac reader gave a radio station's stream line {@code stream}: {artist, title}. */
	static String[] macStream(String stream) {
		int dash = stream.indexOf(" - ");
		if (dash > 0 && dash + 3 < stream.length()) {
			return new String[] {stream.substring(0, dash).strip(), stream.substring(dash + 3).strip()};
		}
		return new String[] {"", stream};
	}
}
