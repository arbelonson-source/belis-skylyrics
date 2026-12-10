package dev.beli.skylyrics.lyrics;

import java.io.IOException;
import java.util.function.BooleanSupplier;

import dev.beli.skylyrics.media.Track;

/** A place to look lyrics up. Blocking; call from a background thread. */
public interface LyricsSource {
	/** The lyrics for a track, or {@link LrclibClient.Result#NOT_FOUND}. Throws when the site can't be reached. */
	LrclibClient.Result find(Track track) throws IOException, InterruptedException;

	/**
	 * The same, for a lookup that can be called off part way. A site that asks more than once (a search, then the lyrics)
	 * asks {@code wanted} before each request, and once it says no, stops like an interrupted lookup: Lyrics turned off,
	 * or the song skipped, send the song out no more, even before the stop (an interrupt) reaches this thread.
	 */
	default LrclibClient.Result find(Track track, BooleanSupplier wanted) throws IOException, InterruptedException {
		return find(track);
	}

	/**
	 * For a song another site already has (as plain words, say): only a copy credited to the track's own artist counts, so
	 * another singer's timing doesn't replace it. A source that can't tell answers as {@link #find(Track, BooleanSupplier)} does.
	 */
	default LrclibClient.Result findByTheArtist(Track track, BooleanSupplier wanted) throws IOException, InterruptedException {
		return find(track, wanted);
	}

	/** Ends the lookup (an {@link InterruptedException}) when it was stopped: interrupted, or no longer {@code wanted}. */
	static void stopUnlessWanted(BooleanSupplier wanted) throws InterruptedException {
		if (Thread.currentThread().isInterrupted() || !wanted.getAsBoolean()) {
			throw new InterruptedException("Lyrics lookup stopped");
		}
	}
}
