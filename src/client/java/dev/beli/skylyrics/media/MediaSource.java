package dev.beli.skylyrics.media;

/** Somewhere we can read "what's playing" from. Methods are called from a background thread. */
public interface MediaSource extends AutoCloseable {
	/** Current state, or {@link Snapshot#NOTHING} when nothing is playing. May block briefly. */
	Snapshot poll() throws Exception;

	void playPause();

	void next();

	void previous();

	/** Seek to an absolute position. Not every player supports this: see {@link #canSeek}. */
	default void seek(long positionMs) {
	}

	/**
	 * Whether the player followed now says it can jump within its song (a live stream or some web pages can't): if not,
	 * the Now playing card offers no seek bar to click. Asked from the render thread.
	 */
	default boolean canSeek() {
		return true;
	}

	/** Whether the player followed now says it can go to the next song (a single video page can't). */
	default boolean canGoNext() {
		return true;
	}

	/** Whether the player followed now says it can go back a song. */
	default boolean canGoPrevious() {
		return true;
	}

	/**
	 * Why the last read failed, while the source is in a failing streak (including the moments between its retries,
	 * when {@link #poll} returns the last answer without asking); {@code null} when the last read worked.
	 */
	default @org.jspecify.annotations.Nullable Throwable failing() {
		return null;
	}

	/**
	 * Another source is followed for now (Spotify Web was picked): stop whatever this one keeps running between polls,
	 * like the Windows reader's PowerShell. The next poll starts it again.
	 */
	default void standBy() {
	}

	/** Shown in the settings, e.g. "Spotify". */
	String displayName();

	@Override
	default void close() {
	}
}
