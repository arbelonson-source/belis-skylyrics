package dev.beli.skylyrics.media;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

/**
 * The artist and title version 0.8.0 gave a song from what its player sent. A song's own timing is saved under its artist
 * and title, and since 0.8.0 many a browser video and web radio song is read otherwise ("【MV】Artist - Song", "Song | Artist"
 * on the artist's own channel, "Artist - Song | Official Video", a stream's "Artist - Song", a file named "Band - Song.flac"),
 * so the timing 0.8.0 saved for it is looked for under the name 0.8.0 gave it too. The Linux and Windows readers note each
 * song here as they read it (the Mac and Spotify Web readers name songs as 0.8.0 did). The patterns are 0.8.0's own ({@code git
 * show v0.8.0:src/client/java/dev/beli/skylyrics/media/TitleCleaner.java}): don't change them to match today's
 * {@link TitleCleaner}, they stand for a release that can't change.
 */
public final class SongNames080 {
	private static final Set<String> BROWSERS = Set.of(
			"firefox", "chromium", "chrome", "google-chrome", "brave", "vivaldi", "opera", "edge", "msedge", "zen", "librewolf", "plasma-browser-integration");
	private static final Pattern NOISE = Pattern.compile(
			"\\s*[(\\[][^)\\]]*\\b(official|video|lyrics?|audio|visuali[sz]er|hd|hq|4k|mv|m/v|clip|explicit)\\b[^)\\]]*[)\\]]",
			Pattern.CASE_INSENSITIVE);
	private static final Pattern ARTIST_NOISE = Pattern.compile("(?i)(\\s*-\\s*topic|vevo|\\s+official)$");
	private static final Pattern DASH = Pattern.compile("\\s+[-\u2013\u2014|]\\s+");
	private static final Pattern TOPIC = Pattern.compile("(?i).*\\s-\\s*topic$");
	private static final Pattern VERSION_TAG = Pattern.compile(
			"(?i)(\\d{4}\\s+)?(digital\\s+)?remaster(ed)?(\\s+(\\d{4}|version))?|(\\d{4}\\s+)?(mono|stereo)(\\s+(version|mix))?"
					+ "|live|live (at|from|in) .+|radio edit|(single|album|live|acoustic|demo) version|demo|acoustic|instrumental");

	/** The songs read last whose 0.8.0 name was another, by today's track; a few players at most play at a time. */
	private static final int KEPT = 16;
	private static final Map<Track, Track> NAMED = new LinkedHashMap<>(KEPT, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<Track, Track> eldest) {
			return size() > KEPT;
		}
	};

	private SongNames080() {
	}

	/**
	 * {@code today}, the song a reader made of what the player sent ({@code sent}: its title and artist as they came, before
	 * any reading of file names or video titles), after noting the name 0.8.0 gave it when that was another. Not noted: a
	 * title longer than {@link TitleCleaner#MAX_TEXT} (0.8.0's patterns backtrack a lot on one), and a name 0.8.0 gave this
	 * song's other recording too (see {@link #withoutAKeptBracket}): its timing may be the other's.
	 */
	public static Track note(Track sent, Track today) {
		if (today.isNone() || sent.title().length() > TitleCleaner.MAX_TEXT) {
			return today;
		}
		Track then = read(sent);
		if (then.isNone() || then.title().equals(today.title()) && then.artist().equals(today.artist()) || withoutAKeptBracket(then, today)) {
			return today;
		}
		synchronized (NAMED) {
			NAMED.put(today, then);
		}
		return today;
	}

	/** A bracketed part of a title, in any of the brackets today's reading knows. */
	private static final Pattern BRACKET = Pattern.compile("\\s*[(\\[（［【〔][^)\\]）］】〕]*[)\\]）］】〕]");

	/**
	 * Whether 0.8.0's name is today's without one of its brackets, by the same artist: 0.8.0 dropped "(Official Instrumental)"
	 * or "[Karaoke Video]" whole, where today a track without the singing keeps "(Instrumental)" in its name. 0.8.0 named that
	 * video as the sung song, so its timing may be the sung song's. Today drops every other bracket 0.8.0 did. {@link SongNames090}
	 * asks the same of 0.9.0's name, which dropped "(Official Remix)" whole where today keeps "(Remix)".
	 */
	static boolean withoutAKeptBracket(Track then, Track today) {
		if (!then.artist().equalsIgnoreCase(today.artist())) {
			return false;
		}
		String title = today.title();
		var bracket = BRACKET.matcher(title);
		while (bracket.find()) {
			String without = (title.substring(0, bracket.start()) + " " + title.substring(bracket.end())).replaceAll("\\s+", " ").strip();
			if (without.equalsIgnoreCase(then.title())) {
				return true;
			}
		}
		return false;
	}

	/** The song with the artist and title 0.8.0 gave it, for one a reader {@link #note noted} lately; null when 0.8.0 named it the same. */
	public static @Nullable Track named080(Track today) {
		synchronized (NAMED) {
			return NAMED.get(today);
		}
	}

	/** 0.8.0's TitleCleaner.clean, as it was. */
	private static Track read(Track track) {
		String title = track.title();
		String artist = ARTIST_NOISE.matcher(track.artist()).replaceAll("").trim();

		if (BROWSERS.contains(track.player().toLowerCase(Locale.ROOT))) {
			title = NOISE.matcher(title).replaceAll("").trim();
			String[] parts = DASH.split(title, 2);
			// "Artist - Song" video titles; the channel name is usually not the real artist.
			// "Topic" channels already give the real artist and song.
			if (parts.length == 2 && !parts[0].isBlank() && !parts[1].isBlank()
					&& !TOPIC.matcher(track.artist()).matches() && !VERSION_TAG.matcher(parts[1].trim()).matches()) {
				artist = parts[0].trim();
				title = parts[1].trim();
			}
		}
		return new Track(title, artist, track.album(), track.lengthMs(), track.artUrl(), track.player(), track.uri());
	}
}
