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
	 * sooner when that's more time than even slow singing would take for its length.
	 */
	public long sungEnd(int index) {
		LyricLine line = get(index);
		long start = line.timeMs();
		long slowest = SLOWEST_EXTRA_MS + SLOWEST_MS_PER_CHAR * line.text().codePointCount(0, line.text().length());
		return Math.min(lineEnd(index), start + slowest);
	}

	/** When the line after {@code index} starts, or {@code fallback} if it's the last line. */
	public long endOf(int index, long fallback) {
		LyricLine next = get(index + 1);
		return next != null ? next.timeMs() : fallback;
	}
}
