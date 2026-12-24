package dev.beli.skylyrics.lyrics;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

import org.jspecify.annotations.Nullable;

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
	}

	/** Not the shape read here. */
	private static final class OddFile extends Exception {
		OddFile(String what) {
			super(what, null, false, false);
		}
	}

	/**
	 * The file's lines as enhanced LRC ({@code [mm:ss.xxx]<mm:ss.xxx>word <mm:ss.xxx>word<mm:ss.xxx>}), or null when it can't
	 * be read or times no word on its own (many files have each whole line as its one "word").
	 */
	static @Nullable String toEnhancedLrc(@Nullable String yaml) {
		if (yaml == null || yaml.length() > MAX_CHARS) {
			return null;
		}
		List<Line> lines;
		try {
			lines = new Lyricsfile(yaml).document();
		} catch (OddFile e) {
			return null;
		}
		StringBuilder out = new StringBuilder();
		boolean timed = false;
		for (int i = 0; i < lines.size(); i++) {
			timed |= write(out, lines.get(i), i + 1 < lines.size() ? lines.get(i + 1).startMs() : NO_TIME);
		}
		return timed ? out.toString() : null;
	}

	/** A line's words with their stamps, and when the line starts in their file. */
	private record Timed(long startMs, String words) {
	}

	/** How far apart the same line may start in the two texts: many songs had them uploaded separately, most within 0.1 s. */
	private static final long SAME_LINE_MS = 500;

	/**
	 * LRCLIB's synced lyrics with the file's word times put in: every line stays as it is, with its own stamp and words, and
	 * one the file has too (the same text, starting within {@link #SAME_LINE_MS}) gets its word stamps. A line the file
	 * lacks or has in other words, or a break only the synced lyrics mark, keeps going by its stamp alone.
	 *
	 * @return {@code synced} itself when the file adds nothing to it
	 */
	static String withWordTimes(String synced, @Nullable String yaml) {
		String lrc = toEnhancedLrc(yaml);
		if (lrc == null) {
			return synced;
		}
		Map<String, List<Timed>> timed = new HashMap<>();
		for (String row : lrc.split("\n")) {
			LyricLine line = onlyLine(row);
			if (line != null && line.wordStamps() > 0) {
				timed.computeIfAbsent(line.text(), t -> new ArrayList<>()).add(new Timed(line.timeMs(), row.substring(row.indexOf(']') + 1)));
			}
		}
		StringJoiner out = new StringJoiner("\n");
		boolean any = false;
		int rows = 0;
		for (String row : synced.split("\\R")) {
			// The parser reads no more lines than that either
			LyricLine line = rows++ < LrcParser.MAX_LINES ? onlyLine(row) : null;
			Timed words = line == null || line.wordStamps() > 0 ? null : takeNearest(timed.get(line.text()), line.timeMs());
			any |= words != null;
			out.add(words == null ? row : row.substring(0, row.indexOf(']') + 1) + words.words());
		}
		return any && sameLines(LrcParser.parseSynced(out.toString()), LrcParser.parseSynced(synced)) ? out.toString() : synced;
	}

	/** The one line with words that this row of LRC gives, or null when it gives none, several (two stamps) or a break. */
	private static @Nullable LyricLine onlyLine(String row) {
		List<LyricLine> lines = LrcParser.parseSynced(row).lines();
		return lines.size() == 1 && !lines.getFirst().isBreak() ? lines.getFirst() : null;
	}

	/** Takes out the line that starts nearest to {@code startMs} (a chorus comes back several times), or null when none is near. */
	private static @Nullable Timed takeNearest(@Nullable List<Timed> lines, long startMs) {
		int best = -1;
		for (int i = 0; lines != null && i < lines.size(); i++) {
			long apart = Math.abs(lines.get(i).startMs() - startMs);
			if (apart <= SAME_LINE_MS && (best < 0 || apart < Math.abs(lines.get(best).startMs() - startMs))) {
				best = i;
			}
		}
		return best < 0 ? null : lines.remove(best);
	}

	/** Whether both show the same lines at the same times, word stamps aside. */
	private static boolean sameLines(Lyrics a, Lyrics b) {
		if (a.lines().size() != b.lines().size()) {
			return false;
		}
		for (int i = 0; i < a.lines().size(); i++) {
			LyricLine mine = a.get(i), theirs = b.get(i);
			if (mine.timeMs() != theirs.timeMs() || mine.sungLength() != theirs.sungLength() || !mine.text().equals(theirs.text())) {
				return false;
			}
		}
		return true;
	}

	// Writing the LRC

	/** @return whether the line got word stamps */
	private static boolean write(StringBuilder out, Line line, long nextStartMs) {
		out.append('[');
		stamp(out, line.startMs());
		out.append(']');
		if (line.words().isEmpty()) {
			out.append(line.text()).append('\n');
			return false;
		}
		int timed = 0;
		for (Word word : line.words()) {
			timed += word.startMs() != NO_TIME && !word.text().isBlank() ? 1 : 0;
		}
		Word last = line.words().getLast();
		// One word (or a whole line as one) with no end of its own says no more than the line's stamp
		boolean stamps = (timed > 1 || timed == 1 && last.endMs() != NO_TIME) && line.words().size() <= LrcParser.MAX_WORD_STAMPS;
		int letters = 0;
		for (Word word : line.words()) {
			String text = word.text();
			letters += text.codePointCount(0, text.length());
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
		if (stamps) {
			// The last word's own end, else the line's, unless that is only where the next line starts
			long end = last.endMs() != NO_TIME ? last.endMs() : line.endMs() != nextStartMs ? line.endMs() : NO_TIME;
			if (end > last.startMs() && end - line.startMs() >= (long) FASTEST_MS_PER_CHAR * letters) {
				out.append('<');
				stamp(out, end);
				out.append('>');
			}
		}
		out.append('\n');
		return stamps;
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

	private Lyricsfile(String yaml) {
		this.yaml = yaml;
		this.after = yaml.startsWith("\uFEFF") ? 1 : 0;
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
