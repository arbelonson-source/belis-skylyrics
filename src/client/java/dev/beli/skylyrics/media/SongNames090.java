package dev.beli.skylyrics.media;

import java.util.LinkedHashMap;
import java.util.Map;

import org.jspecify.annotations.Nullable;

/**
 * The artist and title version 0.9.0 gave a song from what its player sent. A song's own timing is saved under its artist
 * and title, and since 0.9.0 some browser videos are read otherwise ("(Clipe Oficial)" goes, "Artist ‐ Song" or "Artist
 * ｜ Song" with a dash or bar 0.9.0 didn't split at, a Chinese "Artist【Song】官方MV"), so the timing 0.9.0
 * saved for it is looked for under the name 0.9.0 gave it too, as {@link SongNames080} does for 0.8.0's names. The Linux,
 * Windows and Mac readers note each song here as they read it, with 0.9.0's own reading of an untagged file's name or a Mac
 * radio line ({@link Readers090}), which they now split at more dashes and by other rules (the Spotify Web reader names songs
 * as 0.9.0 did). 0.9.0's cleaning rules are {@link TitleCleaner090}'s.
 */
public final class SongNames090 {
	/** The songs read last whose 0.9.0 name was another, by today's track; a few players at most play at a time. */
	private static final int KEPT = 16;
	private static final Map<Track, Track> NAMED = new LinkedHashMap<>(KEPT, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<Track, Track> eldest) {
			return size() > KEPT;
		}
	};

	private SongNames090() {
	}

	/**
	 * {@code today}, the song {@link TitleCleaner#clean} made of what the reader read, after noting the name 0.9.0 gave it when
	 * that was another. {@code read} is what 0.9.0's reader handed its cleaner: the player's title and artist after 0.9.0's
	 * reading of a file name or a Mac radio line ({@link Readers090}). Not noted: a name
	 * 0.9.0 gave this song's other recording too ("(Official Remix)" dropped whole, see {@link SongNames080#withoutAKeptBracket}):
	 * its timing may be the other's.
	 */
	public static Track note(Track read, Track today) {
		if (today.isNone()) {
			return today;
		}
		Track then = TitleCleaner090.clean(read);
		if (then.isNone() || then.title().equals(today.title()) && then.artist().equals(today.artist())
				|| SongNames080.withoutAKeptBracket(then, today)) {
			return today;
		}
		synchronized (NAMED) {
			NAMED.put(today, then);
		}
		return today;
	}

	/** The song with the artist and title 0.9.0 gave it, for one a reader {@link #note noted} lately; null when 0.9.0 named it the same. */
	public static @Nullable Track named090(Track today) {
		synchronized (NAMED) {
			return NAMED.get(today);
		}
	}
}
