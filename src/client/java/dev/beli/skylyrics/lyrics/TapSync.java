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
	/** After this many taps (the early ones too) with no {@link #NEEDED} of them agreeing it gives up. */
	static final int MOST_TAPS = 6;
	/** A tap this soon after another is the same one again (a finger that bounced), not the next line. */
	static final long DOUBLE_MS = 600;
	/**
	 * Taps this close to the timing the song has now leave it alone. Who taps on hearing a line reacts 0.1 to 0.2 s after it,
	 * so honest taps on a song in time agree on about -150 ms: saved, the lines would lose the 150 ms they are shown ahead.
	 * For finer steps there are the slider and the timing keys.
	 */
	static final long CLOSE_MS = 200;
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
		/** Longer before the line than the lyrics can be off, so a tap to something else: left out, and the taps start over. */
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
	/** Every tap there has been, the ones left out as too early with them. */
	private int all;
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
		return lyrics.synced() && lyrics.lines().stream().filter(l -> !l.isBreak()).limit(NEEDED).count() == NEEDED;
	}

	/** When line {@code i} is heard by its stamps: its first word's own stamp when it has one, else the line's. */
	private long stamp(int i) {
		LyricLine l = lyrics.get(i);
		return lyrics.wordTimed(i) && l.wordStart(0) == 0 ? l.wordTime(0) : l.timeMs();
	}

	/** The song is at {@code positionMs}, as the player reports it, with no timing added. Called every frame. */
	public void at(long positionMs) {
		if (step != Step.WAITING) {
			return;
		}
		if (last != Long.MIN_VALUE && positionMs < last - SEEK_BACK_MS) {
			after = -1; // the lines before are to come again
			pick(positionMs);
		} else if (line < 0 || positionMs > waitUntil(line)
				|| positionMs > last + SEEK_ON_MS && positionMs > stamp(line) - latestOff()) {
			pick(positionMs);
		}
		last = positionMs;
	}

	/** The player heard the line now. */
	public Tap tap(long positionMs) {
		at(positionMs);
		if (step != Step.WAITING) {
			return Tap.NOTHING;
		}
		if (tapped && Math.abs(positionMs - lastTap) <= DOUBLE_MS) {
			lastTap = positionMs;
			return Tap.DOUBLE;
		}
		if (line < 0) {
			return Tap.NOTHING;
		}
		long off = stamp(line) - positionMs;
		tapped = true;
		lastTap = positionMs;
		all++;
		if (off > general + most + BEYOND_MS) {
			// Taps to the beat would else agree with each other: each first one that isn't too early for its line
			count = 0;
			settle();
			return Tap.EARLY;
		}
		taps[count++] = off;
		settle();
		if (step == Step.WAITING) {
			pick(positionMs);
		}
		return Tap.COUNTED;
	}

	/** The player wants another line than the one shown (it was sung already): the next one. */
	public void skip(long positionMs) {
		at(positionMs);
		if (step == Step.WAITING && line >= 0) {
			pick(positionMs);
		}
	}

	/** Ends it when enough taps agree, or when there have been too many that don't. */
	private void settle() {
		if (agreed() < NEEDED) {
			step = all >= MOST_TAPS ? Step.MIXED : Step.WAITING;
			return;
		}
		found = middle();
		step = Math.abs(found - general) > most ? Step.TOO_FAR : Math.abs(found - now) < CLOSE_MS ? Step.ALREADY : Step.DONE;
	}

	/** Shows the next line there is time to read before it is due; none when the song has no more of them. */
	private void pick(long positionMs) {
		if (line >= 0 && positionMs >= last - SEEK_BACK_MS) {
			after = line;
		}
		long due = positionMs + (count == 0 ? READ_FIRST_MS : READ_MS) + latestOff();
		line = -1;
		for (int i = after + 1; i < lyrics.lines().size(); i++) {
			if (!lyrics.get(i).isBreak() && stamp(i) >= due) {
				line = i;
				return;
			}
		}
	}

	/** How far off the lyrics may be, at the most, by what is known: every tap may be the right one until some agree. */
	private long latestOff() {
		if (count == 0) {
			return now;
		}
		return agreed() > 1 ? middle() : Arrays.stream(taps, 0, count).max().getAsLong();
	}

	/** Until where in the song line {@code i} is waited for: never longer than a timing that can be saved explains. */
	private long waitUntil(int i) {
		long longest = stamp(i) - general + most + BEYOND_MS;
		if (count == 0) {
			return longest;
		}
		return agreed() > 1 ? Math.min(longest, stamp(i) - middle() + WAIT_AGREED_MS)
				: Math.min(longest, stamp(i) - Arrays.stream(taps, 0, count).min().getAsLong() + WAIT_MS);
	}

	/** Where in the taps, put in order, the most that agree start, and how many they are; the closest together of equals. */
	private int[] group(long[] sorted) {
		int from = 0, many = 0;
		long spread = 0;
		for (int i = 0; i < sorted.length; i++) {
			int n = 1;
			while (i + n < sorted.length && sorted[i + n] - sorted[i] <= AGREE_MS) {
				n++;
			}
			long wide = sorted[i + n - 1] - sorted[i];
			if (n > many || n == many && wide < spread) {
				from = i;
				many = n;
				spread = wide;
			}
		}
		return new int[] {from, many};
	}

	private long[] sorted() {
		long[] sorted = Arrays.copyOf(taps, count);
		Arrays.sort(sorted);
		return sorted;
	}

	/** The middle one of the taps that agree (halfway between the middle two of an even number). */
	private long middle() {
		long[] sorted = sorted();
		int[] group = group(sorted);
		int low = group[0] + (group[1] - 1) / 2, high = group[0] + group[1] / 2;
		return Math.floorDiv(sorted[low] + sorted[high], 2L);
	}

	/** The line to tap on, or -1 when the song has no more of them (it has to start over first). */
	public int line() {
		return step == Step.WAITING ? line : -1;
	}

	public Step step() {
		return step;
	}

	/** How many taps agree so far, 0 to {@link #NEEDED}. */
	public int agreed() {
		return Math.min(NEEDED, group(sorted())[1]);
	}

	/** The song's own timing to save, once {@link Step#DONE}: what the taps say less the general timing. */
	public int timing() {
		return step == Step.DONE ? Math.round((found - general) / (float) ROUND_MS) * ROUND_MS : 0;
	}
}
