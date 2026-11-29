package dev.beli.skylyrics.config;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A test fixture: how the released v0.8.0 named a song from what a player sent, the part of its title cleaning that makes
 * a song's artist and title ({@code git show v0.8.0:src/client/java/dev/beli/skylyrics/media/TitleCleaner.java}, its
 * {@code clean(Track)} with its patterns, copied as it is, on strings). With {@link Config080#makeKey} it gives the key
 * v0.8.0 saved a song's timing under. Don't change it to match today's code: it stands for a release that can't change.
 */
final class TitleCleaner080 {
	private static final Set<String> BROWSERS = Set.of(
			"firefox", "chromium", "chrome", "google-chrome", "brave", "vivaldi", "opera", "edge", "msedge", "zen", "librewolf", "plasma-browser-integration");

	/** "(Official Video)", "[Lyrics]", "(4K Remaster)" … */
	private static final Pattern NOISE = Pattern.compile(
			"\\s*[(\\[][^)\\]]*\\b(official|video|lyrics?|audio|visuali[sz]er|hd|hq|4k|mv|m/v|clip|explicit)\\b[^)\\]]*[)\\]]",
			Pattern.CASE_INSENSITIVE);
	private static final Pattern ARTIST_NOISE = Pattern.compile("(?i)(\\s*-\\s*topic|vevo|\\s+official)$");
	private static final Pattern DASH = Pattern.compile("\\s+[-\u2013\u2014|]\\s+");

	private static final Pattern TOPIC = Pattern.compile("(?i).*\\s-\\s*topic$");
	/** "Remastered 2011", "Live at …", "Mono": the part after the dash is not a song name. */
	private static final Pattern VERSION_TAG = Pattern.compile(
			"(?i)(\\d{4}\\s+)?(digital\\s+)?remaster(ed)?(\\s+(\\d{4}|version))?|(\\d{4}\\s+)?(mono|stereo)(\\s+(version|mix))?"
					+ "|live|live (at|from|in) .+|radio edit|(single|album|live|acoustic|demo) version|demo|acoustic|instrumental");

	private TitleCleaner080() {
	}

	/** v0.8.0's player name for an MPRIS bus name: what follows the prefix, cut at its first dot. */
	static String mprisPlayer(String busName) {
		String player = busName.substring("org.mpris.MediaPlayer2.".length());
		int dot = player.indexOf('.');
		if (dot > 0) {
			player = player.substring(0, dot); // "firefox.instance_1_42" -> "firefox"
		}
		return player;
	}

	/** {title, artist} as v0.8.0 named the song: its Track's cleaning, then its TitleCleaner.clean. */
	static String[] clean(String sentTitle, String sentArtist, String player) {
		String trackTitle = Config080.clean080(sentTitle);
		String trackArtist = Config080.clean080(sentArtist);
		String title = trackTitle;
		String artist = ARTIST_NOISE.matcher(trackArtist).replaceAll("").trim();

		if (BROWSERS.contains(player.toLowerCase(Locale.ROOT))) {
			title = NOISE.matcher(title).replaceAll("").trim();
			String[] parts = DASH.split(title, 2);
			// "Artist - Song" video titles; the channel name is usually not the real artist.
			// "Topic" channels already give the real artist and song.
			if (parts.length == 2 && !parts[0].isBlank() && !parts[1].isBlank()
					&& !TOPIC.matcher(trackArtist).matches() && !VERSION_TAG.matcher(parts[1].trim()).matches()) {
				artist = parts[0].trim();
				title = parts[1].trim();
			}
		}
		return new String[] {title, artist};
	}
}
