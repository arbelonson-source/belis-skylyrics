package dev.beli.skylyrics.lyrics;

import java.util.Arrays;

/**
 * Tap to sync: the player is shown the coming line and taps when they hear it, a few lines in a row, and this works out how
 * far the song's lyrics are off. No screen and no game in here: it is told where the song is ({@link #at}) and when a tap
 * comes ({@link #tap}), and says which line to wait for ({@link #line}) and how it went ({@link #step}).
 * <p>
 * A tap on a line stamped {@code T} while the player reports the song at {@code P} says the timing should be {@code T - P}:
 * above 0 when the line is sung before its stamp (the lyrics are late), below 0 when it is sung after it (they are early),
 * the same sign as the Timing settings. The 150 ms the lyrics are shown ahead of the singing is no part of it: it is added
 * on top of any timing, so the line still comes that much before the tap.
 */
public final class TapSync {
	/** This many taps that agree settle it. */
	public static final int NEEDED = 3;
	/** Taps agree when they lie within this of each other: a hand is off by some 0.1 s, and so are the lines' stamps. */
	static final long AGREE_MS = 400;
	/** After this many taps with no {@link #NEEDED} of them agreeing it gives up. */
	static final int MOST_TAPS = 6;
	/** A tap this soon after another is the same one again (a finger that bounced), not the next line. */
	static final long DOUBLE_MS = 400;
	/** A timing this close to the one the song has now is left alone: less than one press of the timing keys. */
	static final long CLOSE_MS = 100;
	/** What is saved is rounded to this, the step of the "This song" slider. */
	static final int ROUND_MS = 50;
	/** The time to read a line before it is due. The first one gets more, as it may be sung sooner than the lyrics say. */
	static final long READ_MS = 1_200, READ_FIRST_MS = 3_000;
	/** How long a line past its time is still waited for, once some taps, or taps that agree, say when it is due. */
	static final long WAIT_MS = 3_500, WAIT_AGREED_MS = 1_500;
	/** How far past the furthest timing that can be saved a tap still counts, so that a song that is too far off is told so. */
	static final long BEYOND_MS = 1_000;
	/** The position going back, or forward, this much from one call to the next is a seek. */
	static final long SEEK_BACK_MS = 1_500, SEEK_ON_MS = 3_000;

	/** How it stands. Everything but {@code WAITING} is the end of it. */
	public enum Step {
		/** Waiting for a tap (or for the song to come to a line, when {@link #line} is -1). */
		WAITING,
		/** The taps agree: {@link #timing} is the song's own timing to save. */
		DONE,
		/** The taps agree, and with the timing the song has already: nothing to change. */
		ALREADY,
		/** Too many taps that don't agree. */
		MIXED,
		/** The taps agree on more than can be saved: these lyrics belong to another recording of the song. */
		TOO_FAR
	}

	/** What a tap did. */
	public enum Tap {
		COUNTED,
		/** Right after another tap: left out. */
		DOUBLE,
		/** Longer before the line than the lyrics can be off: left out. */
		EARLY,
		/** There is nothing to tap on now. */
		NOTHING
	}

	private final Lyrics lyrics;
	private final long now;
	private final long general;
	private final long most;
	private final long[] taps = new long[MOST_TAPS];
	private int count;
	private int line = -1;
	/** The line that was waited for last, so the next one is picked after it; -1 for none. */
	private int after = -1;
	private long last = Long.MIN_VALUE;
	private long lastTap;
	private boolean tapped;
	private Step step = Step.WAITING;
	private long found;

	/**
	 * For one song: its {@code lyrics}, the general timing ({@code general}), the song's own timing now ({@code own}) and
	 * the most that can be saved for a song, either way.
	 */
	public TapSync(Lyrics lyrics, long general, long own, long most) {
		this.lyrics = lyrics;
		this.general = general;
		this.now = general + own;
		this.most = most;
	}

	/** Whether these lyrics can be tapped along to: they are timed, with lines enough. */
	public static boolean canTime(Lyrics lyrics) {
		return false;
	}

	/** The song is at {@code positionMs}, as the player reports it, with no timing added. Called every frame. */
	public void at(long positionMs) {
	}

	/** The player heard the line now. */
	public Tap tap(long positionMs) {
		return Tap.NOTHING;
	}

	/** The player wants another line than the one shown (it was sung already): the next one. */
	public void skip(long positionMs) {
	}

	/** The line to tap on, or -1 when the song has no more of them (it has to start over first). */
	public int line() {
		return line;
	}

	public Step step() {
		return step;
	}

	/** How many taps agree so far, 0 to {@link #NEEDED}. */
	public int agreed() {
		return 0;
	}

	/** The song's own timing to save, once {@link Step#DONE}: what the taps say less the general timing. */
	public int timing() {
		return 0;
	}
}
