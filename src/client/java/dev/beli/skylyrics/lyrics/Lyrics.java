package dev.beli.skylyrics.lyrics;

import java.util.List;

/**
 * Lyrics for one song. Synced lyrics have real timestamps; plain lyrics are spread evenly
 * over the song so they still scroll along.
 */
public final class Lyrics {
	public static final Lyrics NONE = new Lyrics(List.of(), false, false);
	public static final Lyrics INSTRUMENTAL = new Lyrics(List.of(), false, true);

	private final List<LyricLine> lines;
	private final boolean synced;
	private final boolean instrumental;
	private final boolean fromFile;

	public Lyrics(List<LyricLine> lines, boolean synced, boolean instrumental) {
		this(lines, synced, instrumental, false);
	}

	private Lyrics(List<LyricLine> lines, boolean synced, boolean instrumental, boolean fromFile) {
		this.lines = List.copyOf(lines);
		this.synced = synced;
		this.instrumental = instrumental;
		this.fromFile = fromFile;
	}

	/** Whether these lyrics were read from the song's own .lrc file beside it, not found on a lyrics site. */
	public boolean fromFile() {
		return fromFile;
	}

	/** The same lyrics, marked as read from the song's own .lrc file. */
	public Lyrics asFromFile() {
		return new Lyrics(lines, synced, instrumental, true);
	}

	public List<LyricLine> lines() {
		return lines;
	}

	public boolean synced() {
		return synced;
	}

	public boolean instrumental() {
		return instrumental;
	}

	public boolean isEmpty() {
		return lines.isEmpty();
	}

	/** The same lines at the same times, synced or not alike, the same instrumental mark and the same place: the same lyrics read again. */
	public boolean sameAs(Lyrics other) {
		return this == other || fromFile == other.fromFile && sameWords(other);
	}

	/**
	 * The same lines at the same times, synced or not alike, and the same instrumental mark, wherever they were read: what a
	 * player sees is the same (the site's lyrics and the very same ones saved in the song's .lrc).
	 */
	public boolean sameWords(Lyrics other) {
		return this == other || synced == other.synced && instrumental == other.instrumental && lines.equals(other.lines);
	}

	/** Index of the line being sung at {@code timeMs}, or -1 before the first line. */
	public int indexAt(long timeMs) {
		int lo = 0;
		int hi = lines.size() - 1;
		int found = -1;
		while (lo <= hi) {
			int mid = (lo + hi) >>> 1;
			if (lines.get(mid).timeMs() <= timeMs) {
				found = mid;
				lo = mid + 1;
			} else {
				hi = mid - 1;
			}
		}
		return found;
	}

	/** How long past its end a line still counts as the one being sung (a long gap with no marker shows no stale line). */
	static final long STALE_MS = 1_500;

	/**
	 * Index of the line that is being sung at {@code timeMs}, as the top bar and the Record card show it: -1 between lines,
	 * on a break, before the first line and in a long gap after a line's end.
	 */
	public int sungIndexAt(long timeMs) {
		int i = indexAt(timeMs);
		LyricLine line = get(i);
		return line == null || line.isBreak() || timeMs > lineEnd(i) + STALE_MS ? -1 : i;
	}

	/** Lines show this long before they are sung ({@link dev.beli.skylyrics.render.LyricsRenderer#LEAD_MS}). */
	private static final long SHOWN_EARLY_MS = dev.beli.skylyrics.render.LyricsRenderer.LEAD_MS;

	/**
	 * Whether other lyrics can take over without cutting a word short, for lyrics shown at {@code timeMs}: no line is on, the
	 * one on show has only just come up and isn't sung yet, or it is sung to its end.
	 */
	boolean betweenLinesAt(long timeMs) {
		int i = indexAt(timeMs);
		LyricLine line = get(i);
		return line == null || line.isBreak() || timeMs - line.timeMs() <= SHOWN_EARLY_MS || timeMs - SHOWN_EARLY_MS >= sungEnd(i);
	}

	/** The first line with words that comes after the time {@code timeMs} (or the line sung then), or null when none does. */
	public LyricLine nextLineAfter(long timeMs) {
		for (int i = indexAt(timeMs) + 1; i < lines.size(); i++) {
			if (!lines.get(i).isBreak()) {
				return lines.get(i);
			}
		}
		return null;
	}

	public LyricLine get(int index) {
		return index >= 0 && index < lines.size() ? lines.get(index) : null;
	}

	// A line lasts till the next one starts, but the last line gets this long, and none longer than LONGEST_MS
	static final long LAST_MS = 5_000;
	static final long LONGEST_MS = 12_000;
	// Even slow singing gets through a line quicker than this, so the words of a line sung just before a long
	// instrumental part come out as they're sung instead of trickling out across the whole gap
	static final long SLOWEST_MS_PER_CHAR = 220;
	static final long SLOWEST_EXTRA_MS = 1_000;

	/** When line {@code index} is over: the next line's start, within a last-line and longest-line limit. */
	public long lineEnd(int index) {
		long start = get(index).timeMs();
		return Math.min(endOf(index, start + LAST_MS), start + LONGEST_MS);
	}

	/**
	 * When the singing of line {@code index} is likely done, for spreading its words over its time: its end, or
	 * sooner when that's more time than even slow singing would take for its length (the sung part's: a joined
	 * "original / translation" line is as long to sing as its original).
	 */
	public long sungEnd(int index) {
		LyricLine line = get(index);
		long start = line.timeMs();
		String sung = line.sungText();
		int cps = sung.codePointCount(0, sung.length());
		if (wordTimed(index)) {
			// The last stamped word is sung from its stamp: up to the stamp that ends it, else as long as slow singing of it takes
			int n = line.wordStamps();
			long last = line.wordTime(n - 1);
			long end = line.wordsEnd() >= 0 ? line.wordsEnd() : last + SLOWEST_EXTRA_MS + SLOWEST_MS_PER_CHAR * (cps - line.wordStart(n - 1));
			return Math.max(last + 1, Math.min(lineEnd(index), end));
		}
		long slowest = SLOWEST_EXTRA_MS + SLOWEST_MS_PER_CHAR * cps;
		return Math.min(lineEnd(index), start + slowest);
	}

	/** How far before its line's stamp, or past the line's end, a word stamp may be and still count (more is a broken file). */
	static final long STAMP_SLACK_MS = 1_000;

	/**
	 * Whether line {@code index} is timed by its own word stamps ("enhanced" LRC): it has some, and they lie within the line's
	 * time (give or take {@link #STAMP_SLACK_MS}). Otherwise its words are spread over the line by letter count.
	 */
	public boolean wordTimed(int index) {
		LyricLine line = get(index);
		int n = line == null ? 0 : line.wordStamps();
		return n > 0 && line.wordTime(0) >= line.timeMs() - STAMP_SLACK_MS && line.wordTime(n - 1) <= lineEnd(index) + STAMP_SLACK_MS;
	}

	/** When the last stamped word of line {@code index} is sung; its start for a line not {@link #wordTimed}. */
	public long lastWordTime(int index) {
		LyricLine line = get(index);
		return wordTimed(index) ? line.wordTime(line.wordStamps() - 1) : line.timeMs();
	}

	/**
	 * How much of line {@code index}'s sung part has been sung at song time {@code time}, as a share of its letters: 0 to 1
	 * over the singing, and on past 1 (up to 2) at the same pace after it, so what follows the last letter keeps moving. A
	 * line without word stamps is spread evenly from its start to {@link #sungEnd}; a {@link #wordTimed} one sweeps each
	 * word from its own stamp to the next, so a held word stays lit while held and a fast one comes when sung.
	 */
	public float sungShare(int index, long time) {
		LyricLine line = get(index);
		long start = line.timeMs(), end = sungEnd(index);
		if (time >= end || !wordTimed(index)) {
			return Math.clamp((time - start) / (float) Math.max(1, end - start), 0f, 2f);
		}
		String sung = line.sungText();
		int cps = Math.max(1, sung.codePointCount(0, sung.length()));
		// The points (time, letters sung) the singing passes: the line's start when words come before the first stamp,
		// each stamp, and the end
		long prevTime = line.wordStart(0) > 0 ? Math.min(start, line.wordTime(0)) : line.wordTime(0);
		int prevAt = 0;
		if (time <= prevTime) {
			return 0;
		}
		int n = line.wordStamps();
		for (int k = line.wordStart(0) > 0 ? 0 : 1; k <= n; k++) {
			long t = k < n ? line.wordTime(k) : end;
			int at = k < n ? line.wordStart(k) : cps;
			if (time < t) {
				return (prevAt + (at - prevAt) * (time - prevTime) / (float) Math.max(1, t - prevTime)) / cps;
			}
			prevTime = t;
			prevAt = at;
		}
		return 1;
	}

	/**
	 * When the letter {@code at} (counted in code points, of {@code of} sung ones) of line {@code index} is reached: the
	 * inverse of {@link #sungShare}. A letter past the sung part (a joined line's translation) is reached at the end.
	 */
	public long sungAt(int index, int at, int of) {
		LyricLine line = get(index);
		long start = line.timeMs(), end = sungEnd(index);
		if (!wordTimed(index)) {
			return start + (end - start) * Math.min(at, of) / Math.max(1, of);
		}
		String sung = line.sungText();
		int cps = Math.max(1, sung.codePointCount(0, sung.length()));
		if (at >= of) {
			return end;
		}
		// Counted in the line's own sung letters, should the caller's text be longer or shorter (capitals of an ß, say)
		long c = of == cps ? at : (long) at * cps / Math.max(1, of);
		long prevTime = line.wordStart(0) > 0 ? Math.min(start, line.wordTime(0)) : line.wordTime(0);
		int prevAt = 0;
		int n = line.wordStamps();
		for (int k = line.wordStart(0) > 0 ? 0 : 1; k <= n; k++) {
			long t = k < n ? line.wordTime(k) : end;
			int next = k < n ? line.wordStart(k) : cps;
			if (c < next) {
				return prevTime + (t - prevTime) * (c - prevAt) / Math.max(1, next - prevAt);
			}
			prevTime = t;
			prevAt = next;
		}
		return end;
	}

	/** When the line after {@code index} starts, or {@code fallback} if it's the last line. */
	public long endOf(int index, long fallback) {
		LyricLine next = get(index + 1);
		return next != null ? next.timeMs() : fallback;
	}
}
