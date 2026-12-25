package dev.beli.skylyrics.lyrics;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.TreeSet;

import org.jspecify.annotations.Nullable;

import dev.beli.skylyrics.util.LineBreaks;

/**
 * Reads the word times out of LRCLIB's "lyricsfile" (<a href="https://github.com/tranxuanthang/lyricsfile">a draft format</a>
 * written as YAML) and puts them into its synced lyrics as the word stamps of "enhanced" LRC, which {@link LrcParser}
 * already knows: so the saved file keeps its form, and an older SkyLyrics still reads it.
 * <p>
 * Not a YAML reader: only the shape the format's own tools write is read ({@code lines} with {@code text},
 * {@code start_ms}, {@code end_ms} and {@code words}, one key a row, texts plain or in quotes). Anyone can upload one, so
 * anything else (another version, a key twice, tabs, {@code {}} or {@code &}, half a file, far too much of it) reads as
 * nothing, and the synced lyrics stay as they are.
 */
final class Lyricsfile {
	private static final String VERSION = "1.0";
	/** A long song timed word by word is about 100,000 characters. */
	static final int MAX_CHARS = 1 << 20;
	/** In the whole song; a fast one has about 1,500. A line has its own limit, {@link LrcParser#MAX_WORD_STAMPS}. */
	static final int MAX_WORDS = 10_000;
	/** LRC stamps have at most three digits for the minutes. */
	private static final long MAX_MS = 1000 * 60_000L;
	/**
	 * An end that leaves a line less time per letter than this is no sung end (some files end every line a moment after its
	 * start, and the last word would only flash); the fastest rap is slower.
	 */
	private static final int FASTEST_MS_PER_CHAR = 40;
	/** A time that isn't given. */
	private static final long NO_TIME = -1;

	private record Word(String text, long startMs, long endMs) {
	}

	private record Line(String text, long startMs, long endMs, List<Word> words) {
		/** What is shown: the words, or the line's text when it isn't cut into any. */
		String allWords() {
			StringBuilder all = new StringBuilder();
			words.forEach(w -> all.append(w.text()));
			return words.isEmpty() ? text : all.toString();
		}
	}

	/** Not the shape read here. */
	private static final class OddFile extends Exception {
		OddFile(String what) {
			super(what, null, false, false);
		}
	}

	/** From this share of a song's lines timed by word on, the few others in between don't stand out. */
	private static final double MOST = 0.8;
	/** Under this share the words of most lines would still be spread by guess, so word times here and there only look uneven. */
	private static final double ENOUGH = 0.5;

	/**
	 * LRCLIB's synced lyrics with the file's word times. The two are often separate uploads, so there are three ways:
	 * <ul>
	 * <li>the synced lyrics' own lines, with the word stamps of each line the file has too ({@link #merged}), when that times
	 * {@link #MOST} of them;
	 * <li>else the file's lines instead of them, all from one source ({@link #whole}), when it is the same song in full;
	 * <li>else the first way if it times {@link #ENOUGH} of the lines, and otherwise the synced lyrics as they are.
	 * </ul>
	 *
	 * @return {@code synced} itself when the file adds nothing to it
	 */
	static String withWordTimes(String synced, @Nullable String yaml) {
		Lyricsfile file = read(yaml);
		if (file == null) {
			return synced;
		}
		String merged = file.merged(synced);
		double share = timedShare(LrcParser.parseSynced(merged));
		if (share >= MOST) {
			return merged;
		}
		String whole = file.whole(LrcParser.parseSynced(synced));
		if (whole != null && timedShare(LrcParser.parseSynced(whole)) >= MOST) {
			return whole;
		}
		return share >= ENOUGH ? merged : synced;
	}

	/** The file's lines alone as enhanced LRC, or null when it can't be read. */
	static @Nullable String toEnhancedLrc(@Nullable String yaml) {
		Lyricsfile file = read(yaml);
		return file == null ? null : file.write(new long[0], Map.of());
	}

	/**
	 * The share of the lines whose words have their own times, of those that have words to time: not a line of one word, nor
	 * one the file knows as one phrase (a stamp and no space in it; Japanese files often time each phrase of a line). A
	 * translation under a line is not sung, so its words don't count.
	 */
	private static double timedShare(Lyrics lyrics) {
		int lines = 0, timed = 0;
		for (int i = 0; i < lyrics.lines().size(); i++) {
			LyricLine line = lyrics.get(i);
			if (line.wordStamps() > 1) {
				lines++;
				timed += lyrics.wordTimed(i) ? 1 : 0;
			} else if (line.sungText().indexOf(' ') >= 0 || line.wordStamps() == 0 && LineBreaks.hasCjk(line.sungText())) {
				lines++;
			}
		}
		return lines == 0 ? 0 : timed / (double) lines;
	}

	/**
	 * A text's letters and digits alone, without case and accents: what two spellings of a line have in common. Letter by
	 * letter, unlike {@link dev.beli.skylyrics.media.TitleCleaner#key}, so a place in one text can be found in the other.
	 */
	private static String letters(String text) {
		StringBuilder out = new StringBuilder(text.length());
		text.codePoints().forEach(cp -> letters(out, cp));
		return out.toString();
	}

	private static void letters(StringBuilder out, int cp) {
		if (cp < 0x80) {
			if (Character.isLetterOrDigit(cp)) {
				out.append((char) Character.toLowerCase(cp));
			}
		} else {
			Normalizer.normalize(Character.toString(cp), Normalizer.Form.NFKD).codePoints().filter(Character::isLetterOrDigit)
					.forEach(c -> out.appendCodePoint(Character.toLowerCase(c)));
		}
	}

	// The synced lyrics' lines with the file's word stamps

	/** How far apart the same line may start in the two texts: most start within 0.1 s, and a word stamp belongs to its line's time. */
	private static final long SAME_LINE_MS = 500;

	/**
	 * The synced lyrics with the word stamps of the lines the file has too (the same letters, starting within
	 * {@link #SAME_LINE_MS}). Every line keeps its stamp and its own spelling, and so does a line or a break the file lacks.
	 */
	private String merged(String synced) {
		Map<String, List<LyricLine>> timed = new HashMap<>();
		for (String row : write(new long[0], Map.of()).split("\n")) {
			LyricLine line = onlyLine(row);
			if (line != null && line.wordStamps() > 0) {
				timed.computeIfAbsent(letters(line.text()), t -> new ArrayList<>()).add(line);
			}
		}
		StringJoiner out = new StringJoiner("\n");
		int rows = 0;
		for (String row : synced.split("\\R")) {
			// The parser reads no more lines than that either
			LyricLine line = rows++ < LrcParser.MAX_LINES ? onlyLine(row) : null;
			LyricLine words = line == null || line.wordStamps() > 0 ? null : takeNearest(timed.get(letters(line.text())), line.timeMs());
			if (words != null) {
				String stamped = row.substring(0, row.indexOf(']') + 1) + stamped(line.text(), words);
				LyricLine now = onlyLine(stamped);
				if (now != null && now.timeMs() == line.timeMs() && now.text().equals(line.text())) {
					row = stamped;
				}
			}
			out.add(row);
		}
		return out.toString();
	}

	/** The one line with words that this row of LRC gives, or null when it gives none, several (two stamps) or a break. */
	private static @Nullable LyricLine onlyLine(String row) {
		List<LyricLine> lines = LrcParser.parseSynced(row).lines();
		return lines.size() == 1 && !lines.getFirst().isBreak() ? lines.getFirst() : null;
	}

	/** Takes out the line that starts nearest to {@code startMs} (a chorus comes back several times), or null when none is near. */
	private static @Nullable LyricLine takeNearest(@Nullable List<LyricLine> lines, long startMs) {
		int best = -1;
		for (int i = 0; lines != null && i < lines.size(); i++) {
			long apart = Math.abs(lines.get(i).timeMs() - startMs);
			if (apart <= SAME_LINE_MS && (best < 0 || apart < Math.abs(lines.get(best).timeMs() - startMs))) {
				best = i;
			}
		}
		return best < 0 ? null : lines.remove(best);
	}

	/** {@code text} with the word stamps of {@code words}, a line of the same letters: each stamp before the letter it times there. */
	private static String stamped(String text, LyricLine words) {
		String theirs = words.text();
		int[] before = new int[words.wordStamps()]; // how many letters come before each stamp
		for (int k = 0; k < before.length; k++) {
			before[k] = letters(theirs.substring(0, theirs.offsetByCodePoints(0, words.wordStart(k)))).length();
		}
		StringBuilder out = new StringBuilder();
		StringBuilder letters = new StringBuilder();
		int open = 0; // where the marks right before a word start ("(oh"): they come with it; -1 inside a word
		int k = 0;
		for (int i = 0; i < text.length(); ) {
			int cp = text.codePointAt(i);
			i += Character.charCount(cp);
			int sofar = letters.length();
			letters(letters, cp);
			if (letters.length() > sofar) {
				int stamp = -1;
				while (k < before.length && before[k] <= sofar) {
					stamp = k++;
				}
				if (stamp >= 0) {
					StringBuilder time = new StringBuilder("<");
					stamp(time, words.wordTime(stamp));
					out.insert(open >= 0 ? open : out.length(), time.append('>'));
				}
				open = -1;
			}
			out.appendCodePoint(cp);
			if (cp == ' ') {
				open = out.length();
			}
		}
		if (words.wordsEnd() >= 0) {
			out.append('<');
			stamp(out, words.wordsEnd());
			out.append('>');
		}
		return out.toString();
	}

	// The file's lines instead of the synced lyrics'

	/**
	 * How many of the synced lyrics' letters the file must have, in order: with fewer a verse or a chorus is missing that shows
	 * today. In LRCLIB's songs the same words written twice share 95 to 100 %, and one with parts missing under 92 %.
	 */
	private static final double KEPT = 0.95;
	/** How many of the file's letters the synced lyrics must have: it may have more, like the "oh"s in the background. */
	private static final double KNOWN = 0.85;
	/** A long rap has about 8,000 letters; the comparison takes longer the longer the texts. */
	private static final int MAX_LETTERS = 20_000;
	/**
	 * How far apart a line both have may start in the same recording. Usually it is under a second; in another cut nearly every
	 * line is off by more, so half of them are enough to tell.
	 */
	private static final long SAME_RECORDING_MS = 1_500;

	/**
	 * The file's own lines, with the breaks {@code shown} (the synced lyrics) has, or null when they are not clearly the same
	 * song in full: a line without a time or out of order, other words or parts missing, or the times of another recording.
	 */
	private @Nullable String whole(Lyrics shown) {
		// Credits a copy from NetEase starts with, which the synced lyrics have lost already
		while (!lines.isEmpty() && LrclibClient.withoutCredits("[00:00.00]" + lines.getFirst().allWords()) == null) {
			lines.removeFirst();
		}
		if (!complete) {
			return null;
		}
		StringJoiner myText = new StringJoiner(" "), sung = new StringJoiner(" "), all = new StringJoiner(" ");
		lines.forEach(l -> myText.add(l.allWords()));
		shown.lines().forEach(l -> {
			sung.add(l.sungText());
			all.add(l.text());
		});
		// A second row on a stamp is mostly a translation, or the line in Latin letters, which the file doesn't have: it goes
		// under the file's line then. The file of a song for two voices has both rows as lines of its own
		boolean bothSung = sameSong(myText.toString(), all.toString());
		if (!bothSung && (sung.length() == all.length() || !sameSong(myText.toString(), sung.toString())) || !sameRecording(shown)) {
			return null;
		}
		return write(shown.lines().stream().filter(LyricLine::isBreak).mapToLong(LyricLine::timeMs).toArray(), bothSung ? Map.of() : secondRows(shown));
	}

	/** {@link #sameWords} for two songs' texts. Words that lost the spaces between them have the right letters, but can't be shown. */
	private static boolean sameSong(String mine, String theirs) {
		return words(mine) >= MOST * words(theirs) && sameWords(letters(mine), letters(theirs));
	}

	private static int words(String text) {
		return text.strip().split("\\s+").length;
	}

	/** How many letters of a line are enough to find it by in the file, whose lines may start and end elsewhere. */
	private static final int START_LETTERS = 4;
	/** How much further away than the nearest line one with the same words may start: past that it is another part of the song. */
	private static final long SAME_PART_MS = 5_000;

	/**
	 * The second rows of {@code shown} (a translation, say), by the file's line each belongs to: the nearest that has the
	 * start of its sung row's words, else (or when that is in another part of the song) the nearest. Two that come to one line are put one after the other.
	 */
	private Map<Integer, String> secondRows(Lyrics shown) {
		List<String> mine = lines.stream().map(l -> letters(l.allWords())).toList();
		Map<Integer, String> rows = new HashMap<>();
		for (LyricLine line : shown.lines()) {
			if (line.sungLength() == line.text().length()) {
				continue;
			}
			String words = letters(line.sungText());
			String start = words.substring(0, Math.min(START_LETTERS, words.length()));
			int best = -1;
			long bestApart = 0;
			for (int i = 0; i < mine.size(); i++) {
				long apart = Math.abs(lines.get(i).startMs() - line.timeMs()) + (mine.get(i).contains(start) ? 0 : SAME_PART_MS);
				if (best < 0 || apart < bestApart) {
					best = i;
					bestApart = apart;
				}
			}
			rows.merge(best, line.text().substring(line.sungLength() + LrcParser.JOINED.length()), (a, b) -> a + " " + b);
		}
		return rows;
	}

	/** Whether the lines two texts share (the same letters) mostly start within {@code apartMs} of each other. Not when they share none. */
	static boolean startTogether(Lyrics one, Lyrics other, long apartMs) {
		Map<String, TreeSet<Long>> starts = new HashMap<>();
		for (LyricLine line : other.lines()) {
			starts.computeIfAbsent(letters(line.sungText()), t -> new TreeSet<>()).add(line.timeMs());
		}
		int shared = 0, together = 0;
		for (LyricLine line : one.lines()) {
			String letters = letters(line.sungText());
			TreeSet<Long> same = letters.isEmpty() ? null : starts.get(letters);
			if (same != null) {
				shared++;
				together += same.subSet(line.timeMs() - apartMs, true, line.timeMs() + apartMs, true).isEmpty() ? 0 : 1;
			}
		}
		return together * 2 > shared;
	}

	/** Whether the lines with the same letters mostly start together ({@link #SAME_RECORDING_MS}), and there are some to tell by. */
	private boolean sameRecording(Lyrics shown) {
		Map<String, TreeSet<Long>> mine = new HashMap<>();
		for (Line line : lines) {
			mine.computeIfAbsent(letters(line.allWords()), t -> new TreeSet<>()).add(line.startMs());
		}
		int sung = 0, same = 0, together = 0;
		for (LyricLine line : shown.lines()) {
			String letters = letters(line.sungText());
			if (letters.isEmpty()) {
				continue;
			}
			sung++;
			TreeSet<Long> starts = mine.get(letters);
			if (starts != null) {
				same++;
				together += starts.subSet(line.timeMs() - SAME_RECORDING_MS, true, line.timeMs() + SAME_RECORDING_MS, true).isEmpty() ? 0 : 1;
			}
		}
		return together * 2 >= same && together * 8 >= sung && together > 0;
	}

	/**
	 * Whether two texts' letters are the same but for a few ({@link #KEPT} and {@link #KNOWN}): Myers' greedy difference, which
	 * stops as soon as too many differ.
	 */
	static boolean sameWords(String mine, String theirs) {
		int n = mine.length(), m = theirs.length();
		if (Math.max(n, m) > MAX_LETTERS) {
			return false;
		}
		int most = (int) Math.ceil(n * (1 - KNOWN) + m * (1 - KEPT));
		int[] far = new int[2 * most + 3]; // how far into mine each diagonal has come; diagonal k is at most + 1 + k
		for (int d = 0; d <= most; d++) {
			for (int k = -d; k <= d; k += 2) {
				int at = most + 1 + k;
				int x = k == -d || k != d && far[at - 1] < far[at + 1] ? far[at + 1] : far[at - 1] + 1;
				while (x < n && x - k < m && mine.charAt(x) == theirs.charAt(x - k)) {
					x++;
				}
				far[at] = x;
				if (x >= n && x - k >= m) {
					double shared = (n + m - d) / 2.0;
					return shared >= KEPT * m && shared >= KNOWN * n;
				}
			}
		}
		return false;
	}

	// Writing the LRC

	/**
	 * A break shorter than this would only flash by. Also how much later than the gap it belongs to the synced lyrics may mark
	 * one, as the two texts can be a little apart.
	 */
	private static final long SHORTEST_BREAK_MS = 1_000;

	/**
	 * The file's lines as enhanced LRC ({@code [mm:ss.xxx]<mm:ss.xxx>word <mm:ss.xxx>word<mm:ss.xxx>}).
	 *
	 * @param breaks when the synced lyrics have a break, rising: each goes into the gap it falls in here, but not before the
	 *               line in front of it is sung, so a long gap still shows as one (also where the file holds the last word
	 *               right up to the next line: its last word then ends at the break)
	 * @param secondRows what stands under a line, on its stamp, by the line's number (see {@link #secondRows})
	 */
	private String write(long[] breaks, Map<Integer, String> secondRows) {
		StringBuilder out = new StringBuilder();
		int b = 0;
		for (int i = -1; i < lines.size(); i++) {
			long next = i + 1 < lines.size() ? lines.get(i + 1).startMs() : MAX_MS;
			long over = 0;
			if (i >= 0) {
				Line line = lines.get(i);
				long end = sungEnd(line, next);
				write(out, line, end);
				if (secondRows.containsKey(i)) {
					out.append('[');
					stamp(out, line.startMs());
					out.append(']').append(secondRows.get(i)).append('\n');
				}
				long started = Math.max(line.startMs(), line.words().isEmpty() ? 0 : line.words().getLast().startMs()) + SHORTEST_BREAK_MS;
				over = end != NO_TIME ? end : started;
				while (b < breaks.length && breaks[b] < line.startMs()) {
					b++;
				}
				// Some files end the last word where the next line starts, also over a pause: a break marked before that line
				// ends this one, as it does in the synced lyrics' own lines, when that leaves more than a flash of it
				if (b < breaks.length && breaks[b] < next && next - over < SHORTEST_BREAK_MS && next - started >= 2 * SHORTEST_BREAK_MS) {
					over = started;
				}
			}
			// A gap too short for one leaves the break to the next gap
			if (b < breaks.length && breaks[b] < next + SHORTEST_BREAK_MS && next - over >= SHORTEST_BREAK_MS) {
				out.append('[');
				stamp(out, Math.clamp(breaks[b++], over, next - SHORTEST_BREAK_MS));
				out.append("]\n");
			}
		}
		return out.toString();
	}

	/** When the line's last word is over: its own end, else the line's, or {@link #NO_TIME} when neither can be right. */
	private static long sungEnd(Line line, long nextStartMs) {
		long end = line.words().isEmpty() ? NO_TIME : line.words().getLast().endMs();
		if (end == NO_TIME && line.endMs() != nextStartMs) { // else it only says where the next line starts
			end = line.endMs();
		}
		String text = line.allWords();
		return end - line.startMs() >= (long) FASTEST_MS_PER_CHAR * text.codePointCount(0, text.length())
				&& (line.words().isEmpty() || end > line.words().getLast().startMs()) ? end : NO_TIME;
	}

	private static void write(StringBuilder out, Line line, long end) {
		out.append('[');
		stamp(out, line.startMs());
		out.append(']');
		if (line.words().isEmpty()) {
			out.append(line.text()).append('\n');
			return;
		}
		int timed = 0;
		for (Word word : line.words()) {
			timed += word.startMs() != NO_TIME && !word.text().isBlank() ? 1 : 0;
		}
		Word last = line.words().getLast();
		boolean stamps = line.words().size() <= LrcParser.MAX_WORD_STAMPS;
		for (Word word : line.words()) {
			String text = word.text();
			int start = 0;
			while (start < text.length() && (Character.isWhitespace(text.charAt(start)) || Character.isSpaceChar(text.charAt(start)))) {
				start++;
			}
			// The space some files put in front of a word goes before its stamp, which times the word's first letter
			out.append(text, 0, start);
			if (stamps && start < text.length() && word.startMs() != NO_TIME) {
				out.append('<');
				stamp(out, word.startMs());
				out.append('>');
			}
			out.append(text, start, text.length());
		}
		// A whole line as one "word" gets an end only when it has one of its own: the line's is often wrong
		if (stamps && end != NO_TIME && (timed > 1 || last.endMs() != NO_TIME)) {
			out.append('<');
			stamp(out, end);
			out.append('>');
		}
		out.append('\n');
	}

	/** "mm:ss.xxx" */
	private static void stamp(StringBuilder out, long ms) {
		padded(out, ms / 60_000, 2);
		out.append(':');
		padded(out, ms / 1000 % 60, 2);
		out.append('.');
		padded(out, ms % 1000, 3);
	}

	private static void padded(StringBuilder out, long number, int width) {
		String digits = Long.toString(number);
		out.repeat('0', Math.max(0, width - digits.length())).append(digits);
	}

	// Reading the YAML: a cursor on the current row, moved on by nextRow()

	private final String yaml;
	/** The current row, without the spaces in front and without its line break. */
	private int from;
	private int to;
	/** The spaces in front of the current row; -1 past the last one. */
	private int indent;
	/** Where the row after the current one starts. */
	private int after;
	private int words;
	private List<Line> lines = List.of();
	/** Whether every line has a time, none before the one in front of it. */
	private boolean complete = true;

	private Lyricsfile(String yaml) {
		this.yaml = yaml;
		this.after = yaml.startsWith("\uFEFF") ? 1 : 0;
	}

	private static @Nullable Lyricsfile read(@Nullable String yaml) {
		if (yaml == null || yaml.length() > MAX_CHARS) {
			return null;
		}
		Lyricsfile file = new Lyricsfile(yaml);
		try {
			file.lines = file.document();
		} catch (OddFile e) {
			return null;
		}
		return file.lines.isEmpty() ? null : file;
	}

	/** Moves to the next row, blank ones and comments too. */
	private void nextRow() {
		if (after >= yaml.length()) {
			from = to = yaml.length();
			indent = -1;
			return;
		}
		int start = after;
		from = start;
		while (from < yaml.length() && yaml.charAt(from) == ' ') {
			from++;
		}
		indent = from - start;
		to = from;
		while (to < yaml.length() && yaml.charAt(to) != '\n' && yaml.charAt(to) != '\r') {
			to++;
		}
		after = to + (yaml.startsWith("\r\n", to) ? 2 : 1);
	}

	private boolean blankRow() {
		for (int i = from; i < to; i++) {
			if (yaml.charAt(i) != ' ' && yaml.charAt(i) != '\t') {
				return false;
			}
		}
		return true;
	}

	/** Moves to the next row that says something. */
	private void next() {
		do {
			nextRow();
		} while (indent >= 0 && (blankRow() || yaml.charAt(from) == '#'));
	}

	private List<Line> document() throws OddFile {
		next();
		if (indent == 0 && row().stripTrailing().equals("---")) {
			next();
		}
		boolean version = false;
		List<Line> lines = null;
		while (indent >= 0 && !(indent == 0 && row().stripTrailing().equals("..."))) {
			if (indent != 0) {
				throw new OddFile("a row that belongs to nothing");
			}
			switch (key()) {
				case "version" -> {
					if (version || !VERSION.equals(text(0))) {
						throw new OddFile("another version");
					}
					version = true;
				}
				case "lines" -> {
					if (lines != null) {
						throw new OddFile("lines twice");
					}
					lines = lines();
				}
				default -> skipValue(0); // "metadata" and "plain" too: nothing in them is needed here
			}
		}
		if (!version || lines == null) {
			throw new OddFile("no version or no lines");
		}
		return lines;
	}

	private String row() {
		return yaml.substring(from, to);
	}

	/** Reads the current row's key, and leaves {@link #from} at what stands after its colon. */
	private String key() throws OddFile {
		int i = from;
		while (i < to && (yaml.charAt(i) == '_' || yaml.charAt(i) == '-' || Character.isLetterOrDigit(yaml.charAt(i)))) {
			i++;
		}
		if (i == from || i >= to || yaml.charAt(i) != ':' || i + 1 < to && yaml.charAt(i + 1) != ' ') {
			throw new OddFile("no key");
		}
		String key = yaml.substring(from, i);
		from = i + 1;
		while (from < to && yaml.charAt(from) == ' ') {
			from++;
		}
		return key;
	}

	private boolean atDash() {
		return from + 1 < to && yaml.charAt(from) == '-' && yaml.charAt(from + 1) == ' ';
	}

	/** Moves past the value of a key at column {@code column}: all that is further in, and a list right below the key. */
	private void skipValue(int column) {
		boolean list = blankRow();
		do {
			nextRow();
		} while (indent >= 0 && (indent > column || blankRow() || list && indent == column && (atDash() || row().equals("-"))));
		if (indent >= 0 && yaml.charAt(from) == '#') {
			next();
		}
	}

	private List<Line> lines() throws OddFile {
		List<Line> lines = new ArrayList<>();
		int dash = list(0);
		while (dash >= 0 && indent == dash && atDash()) {
			int column = item();
			String text = null;
			long start = NO_TIME, end = NO_TIME;
			List<Word> words = null;
			int seen = 0;
			do {
				switch (key()) {
					case "text" -> {
						seen = once(seen, 1);
						text = text(column);
					}
					case "start_ms" -> {
						seen = once(seen, 2);
						start = time();
					}
					case "end_ms" -> {
						seen = once(seen, 4);
						end = time();
					}
					case "words" -> {
						seen = once(seen, 8);
						words = words(column);
					}
					default -> skipValue(column);
				}
			} while (indent == column);
			complete &= start != NO_TIME && (lines.isEmpty() || start >= lines.getLast().startMs());
			// A line not timed yet, or with neither text nor words, isn't in LRCLIB's synced lyrics either
			if (start != NO_TIME && (text != null || words != null && !words.isEmpty())) {
				if (lines.size() >= LrcParser.MAX_LINES) {
					throw new OddFile("too many lines");
				}
				lines.add(new Line(text == null ? "" : text, start, end, words == null ? List.of() : words));
			}
		}
		endOfList(0);
		return lines;
	}

	private List<Word> words(int parent) throws OddFile {
		List<Word> words = new ArrayList<>();
		int dash = list(parent);
		while (dash >= 0 && indent == dash && atDash()) {
			int column = item();
			String text = null;
			long start = NO_TIME, end = NO_TIME;
			int seen = 0;
			do {
				switch (key()) {
					case "text" -> {
						seen = once(seen, 1);
						text = text(column);
					}
					case "start_ms" -> {
						seen = once(seen, 2);
						start = time();
					}
					case "end_ms" -> {
						seen = once(seen, 4);
						end = time();
					}
					default -> skipValue(column);
				}
			} while (indent == column);
			if (++this.words > MAX_WORDS) {
				throw new OddFile("too many words");
			}
			words.add(new Word(text == null ? "" : text, start, end));
		}
		endOfList(parent);
		return words;
	}

	/** After "lines:" or "words:" of a mapping at {@code column}: moves to the list's first dash. @return its column, or -1 for no list */
	private int list(int column) throws OddFile {
		String rest = row().strip();
		boolean none = rest.equals("[]") || isNull(rest);
		if (!none && !rest.isEmpty() && !rest.startsWith("#")) {
			throw new OddFile("a list written another way");
		}
		next();
		return none || indent < column || !atDash() ? -1 : indent;
	}

	/** After a list: only its parent's next key, or one further out, may follow. */
	private void endOfList(int parent) throws OddFile {
		if (indent > parent) {
			throw new OddFile("a row that belongs to nothing");
		}
	}

	/** At a "- key: value" row: moves to the key. @return its column */
	private int item() {
		int dash = from;
		do {
			from++;
		} while (from < to && yaml.charAt(from) == ' ');
		return indent += from - dash;
	}

	private static int once(int seen, int key) throws OddFile {
		if ((seen & key) != 0) {
			throw new OddFile("a key twice");
		}
		return seen | key;
	}

	private static boolean isNull(String value) {
		return value.equals("~") || value.equalsIgnoreCase("null");
	}

	/** The time after a key, or {@link #NO_TIME} when there is none; moves on to the next row. */
	private long time() throws OddFile {
		int i = from;
		long ms = 0;
		while (i < to && yaml.charAt(i) >= '0' && yaml.charAt(i) <= '9' && ms < MAX_MS) {
			ms = ms * 10 + yaml.charAt(i++) - '0';
		}
		boolean number = i > from;
		String rest = yaml.substring(i, to).strip();
		if (ms >= MAX_MS || !(rest.isEmpty() || rest.startsWith("#") && yaml.charAt(i) == ' ' || !number && isNull(rest))) {
			throw new OddFile("a time that isn't one");
		}
		next();
		return number ? ms : NO_TIME;
	}

	/** Characters a text without quotes can't start with. */
	private static final String INDICATORS = ",[]{}#&*!|>'\"%@`";

	/**
	 * The text after a key at column {@code column}, plain or in quotes, on one row or more; null when there is none, or
	 * one written as a block (it is skipped: a line's text matters only when it has no words). Moves on to the next row.
	 */
	private @Nullable String text(int column) throws OddFile {
		if (blankRow()) {
			next();
			if (indent > column) {
				throw new OddFile("a text on the row below");
			}
			return null;
		}
		char first = yaml.charAt(from);
		if (first == '|' || first == '>') {
			skipValue(column);
			return null;
		}
		String text = first == '"' || first == '\'' ? quoted(first, column) : plain(column);
		if (text != null && LINE_BREAK.matcher(text).find()) {
			throw new OddFile("a line break in a text"); // it would become a line of its own in the LRC
		}
		return text;
	}

	private static final java.util.regex.Pattern LINE_BREAK = java.util.regex.Pattern.compile("\\R");

	private @Nullable String plain(int column) throws OddFile {
		char first = yaml.charAt(from);
		if (INDICATORS.indexOf(first) >= 0 || (first == '-' || first == '?' || first == ':') && (from + 1 >= to || yaml.charAt(from + 1) == ' ')) {
			throw new OddFile("a text that isn't one");
		}
		StringBuilder text = new StringBuilder();
		boolean comment = false;
		do {
			int end = to;
			for (int i = from; i < to; i++) {
				char c = yaml.charAt(i);
				if (c == ':' && (i + 1 >= to || yaml.charAt(i + 1) == ' ' || yaml.charAt(i + 1) == '\t')) {
					throw new OddFile("a key in a text");
				}
				if (c == '#' && i > from && (yaml.charAt(i - 1) == ' ' || yaml.charAt(i - 1) == '\t')) {
					end = i;
					comment = true;
					break;
				}
			}
			text.append(text.isEmpty() ? "" : " ").append(yaml.substring(from, end).strip());
			nextRow();
			// A long text goes on further in on the next row; a blank row in it would be a line break
		} while (!comment && indent > column && !blankRow() && yaml.charAt(from) != '#');
		if (indent >= 0 && (blankRow() || yaml.charAt(from) == '#')) {
			next();
		}
		if (indent > column) {
			throw new OddFile("a row that belongs to nothing");
		}
		String plain = text.toString();
		return isNull(plain) ? null : plain;
	}

	private String quoted(char quote, int column) throws OddFile {
		StringBuilder text = new StringBuilder();
		int kept = 0; // up to here the text was escaped, so a row's end doesn't take its spaces
		from++;
		while (true) {
			if (from >= to) {
				// The text goes on on the next row: the break and the spaces around it are one space
				while (text.length() > kept && (text.charAt(text.length() - 1) == ' ' || text.charAt(text.length() - 1) == '\t')) {
					text.setLength(text.length() - 1);
				}
				goOn(column);
				text.append(' ');
				continue;
			}
			char c = yaml.charAt(from++);
			if (c == quote) {
				if (quote == '\'' && from < to && yaml.charAt(from) == '\'') {
					text.append('\'');
					from++;
					continue;
				}
				break;
			}
			if (c != '\\' || quote == '\'') {
				text.append(c);
			} else if (from >= to) {
				goOn(column); // a backslash at a row's end: the text goes on with nothing between
				kept = text.length();
			} else {
				escape(text);
				kept = text.length();
			}
		}
		if (from < to && yaml.charAt(from) != ' ' || !blankRow() && !row().stripLeading().startsWith("#")) {
			throw new OddFile("more after a text");
		}
		next();
		if (indent > column) {
			throw new OddFile("a row that belongs to nothing");
		}
		return text.toString();
	}

	/** Moves to the row a text in quotes goes on on: further in than its key, and not blank (that would be a line break). */
	private void goOn(int column) throws OddFile {
		nextRow();
		if (indent <= column || blankRow()) {
			throw new OddFile("a text with no end");
		}
		while (yaml.charAt(from) == '\t') {
			from++;
		}
	}

	private void escape(StringBuilder text) throws OddFile {
		char c = yaml.charAt(from++);
		switch (c) {
			case '"', '\\', '/', ' ', '\t' -> text.append(c);
			case 't' -> text.append('\t');
			case '_' -> text.append('\u00A0');
			case 'x' -> text.append(hex(2));
			case 'u' -> text.append(hex(4));
			case 'U' -> text.append(hex(8));
			default -> throw new OddFile("an escape no text needs"); // line breaks, control characters
		}
	}

	private String hex(int digits) throws OddFile {
		int cp = 0;
		for (int i = 0; i < digits; i++) {
			int digit = from < to ? Character.digit(yaml.charAt(from), 16) : -1;
			if (digit < 0 || cp > Character.MAX_CODE_POINT >> 4) {
				throw new OddFile("a character that isn't one");
			}
			cp = cp << 4 | digit;
			from++;
		}
		if (!Character.isValidCodePoint(cp)) {
			throw new OddFile("a character that isn't one");
		}
		return Character.toString(cp);
	}
}
