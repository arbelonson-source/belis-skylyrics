package dev.beli.skylyrics.lyrics;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses LRC text ("[01:23.45]words") into {@link Lyrics}. */
public final class LrcParser {
	// A minus in front is a stamp before the song's start, which some editors write after shifting a file earlier. Three
	// numbers are an hour only with a dot or a comma before the fraction ("01:02:03.50", or "00:01:02,500" as subtitle
	// converters write it); "01:02:03" stays minutes, seconds and hundredths
	private static final Pattern TIME = Pattern.compile("\\[\\s*(-)?(?:(\\d{1,2}):(?=\\d{1,3}:\\d{1,2}[.,]))?(\\d{1,3}):(\\d{1,2})(?:[.:,](\\d+))?\\s*]");
	private static final Pattern OFFSET = Pattern.compile("\\[offset:\\s*([+-]?\\d+)\\s*]", Pattern.CASE_INSENSITIVE);
	// Word-level timing from "enhanced" LRC, e.g. <00:12.34>; with a minus before the start, as on a line (see TIME)
	private static final Pattern WORD_TIME = Pattern.compile("<-?(?:\\d{1,2}:)?\\d{1,3}:\\d{1,2}(?:[.:,]\\d+)?>");
	// A line of enhanced LRC that has no line stamp, only the first word's: "<00:12.34>Hello <00:12.80>world"; groups as in TIME
	private static final Pattern FIRST_WORD_TIME = Pattern.compile("<(-)?(?:(\\d{1,2}):(?=\\d{1,3}:\\d{1,2}[.,]))?(\\d{1,3}):(\\d{1,2})(?:[.:,](\\d+))?>");
	// A whole line like "[Chorus]" or "[Verse 2: Someone]" names a part of the song, it isn't sung
	private static final Pattern SECTION = Pattern.compile("\\[[^\\[\\]]*]");
	// Whole line that is only an instrumental marker: "(Instrumental)", "[music]", "Instrumental". A bare "Music" stays a
	// lyric, since a song can sing just that word; only the bracketed form is a marker
	private static final Pattern MARKER = Pattern.compile(
			"[(\\[（【]\\s*(?:instrumental(?: break| interlude)?|music|musique|musica)\\s*[)\\]）】]|instrumental(?: break| interlude)?",
			Pattern.CASE_INSENSITIVE);
	// Full-width brackets, colon and stop read as plain ones; with a minus (plain or full width) before the start, as TIME takes
	private static final Pattern FULL_WIDTH = Pattern.compile("［[-－]?[\\d：．.:]+］");
	private static final char BOM = 0xFEFF;
	// A timed line of only music notes, like "♪" or "♫ ♫", marks a break in the singing
	private static final String NOTE_CHARS = "[\\s♩♪♫♬\\x{1F3B5}\\x{1F3B6}]";
	private static final Pattern NOTES = Pattern.compile(NOTE_CHARS + "*");
	// "(Intro)", "[Outro]", "(Guitar Solo)": a whole bracketed line naming a part without words
	private static final Pattern PART_MARKER = Pattern.compile(
			"[(\\[（【]\\s*(?:intro|outro|interlude|solo|[\\p{L}]+ solo|instrumental(?: break| interlude)?)\\s*[)\\]）】]", Pattern.CASE_INSENSITIVE);
	// A part tag in front of sung words: "[Chorus] words", "[Verse 1: Someone] words"
	private static final Pattern LEADING_TAG = Pattern.compile(
			"^\\[\\s*(?:pre-?chorus|post-?chorus|chorus|verse|bridge|hook|outro|intro|refrain|interlude|breakdown)(?:\\s*\\d+)?(?:\\s*:[^\\[\\]]*]|\\s*])\\s*(?=\\S)",
			Pattern.CASE_INSENSITIVE);
	// Lyrics copied from websites often use thin, wide or no-break spaces between words, which the floating words
	// would not split on; any run of them becomes one plain space
	private static final Pattern SPACES = Pattern.compile("[\\s\\p{Zs}]+");
	// Embeddings, overrides and isolates would flip a line (RLM, LRM and ALM stay, right-to-left lyrics need them), the
	// same as in Track.clean. The invisible characters that would draw as a box (an emoji's style selector, a zero-width
	// space or word joiner inside a word, a stray byte order mark) go by Track.dropBoxes, as they do from song names
	private static final Pattern INVISIBLE = Pattern.compile("[\\u202A-\\u202E\\u2066-\\u2069]");

	// Control characters would show as boxes (tab becomes a space with the other spaces)
	private static final Pattern CONTROL = Pattern.compile("[\\p{Cc}&&[^\\t]]");
	// What may stand before a line's first stamp and between its stamps: any space (no-break and zero-width ones too, from
	// pages copied off the web), a byte order mark, and the direction marks, embeddings and isolates right-to-left files
	// put in front of every line
	private static final String UNSEEN = "[\\p{javaWhitespace}\\p{Zs}\\u200B\\u2060\\uFEFF\\u200E\\u200F\\u061C\\u202A-\\u202E\\u2066-\\u2069]";
	private static final Pattern LEADING = Pattern.compile("^" + UNSEEN + "+");
	private static final Pattern GAP = Pattern.compile(UNSEEN + "*");
	// Invisible format characters (direction marks, joiners, a soft hyphen): a line of only these, or of a marker with them,
	// has nothing sung in it. In a sung line they stay, right-to-left lyrics need them
	private static final Pattern FORMAT = Pattern.compile("\\p{Cf}+");

	/**
	 * Lyrics come from anyone who can upload to a lyrics site, so one line or one file must not be able to freeze the game.
	 * A sung line is rarely over 100 characters and a long song has a few hundred lines; these are far above that and
	 * only stop hostile or broken text (a line of 2 MB without a space, a file of 100000 lines).
	 */
	static final int MAX_LINE = 500;
	static final int MAX_LINES = 5000;
	/** An [offset:] nudges a file by a few seconds; one past an hour either way is broken, like one too long to read. */
	static final long MAX_OFFSET_MS = 3_600_000;

	private LrcParser() {
	}

	private static boolean isNote(int cp) {
		return cp == '\u2669' || cp == '\u266A' || cp == '\u266B' || cp == '\u266C' || cp == 0x1F3B5 || cp == 0x1F3B6;
	}

	/**
	 * {@code line} without what may stand before its first stamp ({@link #LEADING}): spaces of any kind, a byte order mark,
	 * direction marks. What the parser looks past there, a check of a line's start has to look past too.
	 */
	static String withoutLeadingUnseen(String line) {
		return LEADING.matcher(line).replaceFirst("");
	}

	/** {@code line} without the word stamps of "enhanced" LRC. */
	static String withoutWordStamps(String line) {
		return line.indexOf('<') < 0 ? line : WORD_TIME.matcher(line).replaceAll("");
	}

	/** A whole line that is only notes, blanks or a marker like "(Instrumental)" or "[Chorus]": it has no sung words. */
	static boolean isMarkerOnly(String text) {
		text = FORMAT.matcher(text).replaceAll("");
		return NOTES.matcher(text).matches() || notesAroundWord(text) || PART_MARKER.matcher(text).matches() || SECTION.matcher(text).matches() || MARKER.matcher(text).matches();
	}

	/** "♪ instrumental ♪": the marker word with notes on at least one side and nothing else (plain code: no backtracking on hostile text). */
	static boolean notesAroundWord(String text) {
		int start = 0;
		int end = text.length();
		boolean note = false;
		while (start < end) {
			int cp = text.codePointAt(start);
			if (!Character.isWhitespace(cp) && !isNote(cp)) {
				break;
			}
			note |= isNote(cp);
			start += Character.charCount(cp);
		}
		while (end > start) {
			int cp = text.codePointBefore(end);
			if (!Character.isWhitespace(cp) && !isNote(cp)) {
				break;
			}
			note |= isNote(cp);
			end -= Character.charCount(cp);
		}
		String word = text.substring(start, end);
		return note && (word.equalsIgnoreCase("instrumental") || word.equalsIgnoreCase("music"));
	}

	/** How many tags in front of an [offset:] are looked past ("[ti:Song][ar:Someone][offset:+500]"). */
	private static final int MAX_TAGS_BEFORE_OFFSET = 8;

	/**
	 * The [offset:] tag a line starts with, or comes after only other tags on a line without stamps (some editors write all
	 * the tags on one line), as a matcher on it; null when there is none. A stamped line never sets it: its text is lyrics.
	 */
	private static Matcher offsetAt(String raw) {
		Matcher off = OFFSET.matcher(raw);
		int pos = 0;
		for (int tags = 0; tags < MAX_TAGS_BEFORE_OFFSET && pos < raw.length() && raw.charAt(pos) == '['; tags++) {
			if (off.region(pos, raw.length()).lookingAt()) {
				return off;
			}
			if (TIME.matcher(raw).region(pos, raw.length()).lookingAt()) {
				return null;
			}
			int close = raw.indexOf(']', pos);
			if (close < 0) {
				return null;
			}
			pos = close + 1;
			while (pos < raw.length() && Character.isWhitespace(raw.charAt(pos))) {
				pos++;
			}
		}
		return null;
	}

	public static Lyrics parseSynced(String lrc) {
		if (lrc == null || lrc.isBlank()) {
			return Lyrics.NONE;
		}
		long offset = 0;
		List<LyricLine> lines = new ArrayList<>();
		for (String raw : lines(lrc)) {
			// Nothing on the line can be a stamp, a tag or a word stamp: skip it before any pattern looks at it
			if (raw.indexOf('[') < 0 && raw.indexOf('\uFF3B') < 0 && raw.indexOf('<') < 0) {
				continue;
			}
			raw = FULL_WIDTH.matcher(LEADING.matcher(raw).replaceFirst("")).replaceAll(r -> r.group().replace('［', '[').replace('］', ']').replace('：', ':').replace('．', '.').replace('－', '-'));
			// Only a line that starts with the tag (or has only tags before it) sets it; a broken huge number is ignored instead of losing the lyrics (as is
			// one past an hour, which put every line after the song's end or all on its first milliseconds)
			Matcher off = offsetAt(raw);
			if (off != null) {
				try {
					long value = Long.parseLong(off.group(1));
					if (value >= -MAX_OFFSET_MS && value <= MAX_OFFSET_MS) {
						offset = value;
					}
				} catch (NumberFormatException ignored) {
				}
				// "[offset:+500][00:12.00]words": a stamp right after the tag makes it a sung line as well
				String rest = LEADING.matcher(raw.substring(off.end())).replaceFirst("");
				if (!TIME.matcher(rest).lookingAt() && !FIRST_WORD_TIME.matcher(rest).lookingAt()) {
					continue;
				}
				raw = rest;
			}
			Matcher m = TIME.matcher(raw);
			List<Long> times = new ArrayList<>();
			int end = 0;
			// Some files put spaces between the stamps of a repeated line: "[00:05] [00:30] text"
			while (m.find() && GAP.matcher(raw).region(end, m.start()).matches()) {
				long t = toMillis(m.group(2), m.group(3), m.group(4), m.group(5));
				times.add(m.group(1) != null ? -t : t);
				end = m.end();
			}
			if (times.isEmpty()) {
				Matcher first = FIRST_WORD_TIME.matcher(raw);
				if (!first.lookingAt()) {
					continue;
				}
				long t = toMillis(first.group(2), first.group(3), first.group(4), first.group(5));
				times.add(first.group(1) != null ? -t : t);
			}
			String rest = raw.substring(end);
			String tidied = tidy(TIME.matcher(WORD_TIME.matcher(rest).replaceAll("")).replaceAll(" "));
			String text = LEADING_TAG.matcher(tidied).replaceFirst("");
			int tagCps = tidied.codePointCount(0, tidied.length()) - text.codePointCount(0, text.length());
			if (isMarkerOnly(text)) {
				text = "";
			}
			text = dev.beli.skylyrics.media.Track.cap(text, MAX_LINE);
			LyricLine line = text.isEmpty() ? new LyricLine(times.getFirst(), text) : withWordStamps(times.getFirst(), text, rest, tidied, tagCps);
			if (times.size() > 1 && line.wordStamps() > 0) {
				// A line stamped more than once has its word stamps written for one of its stamps, not always the first
				// ("[00:30.00][00:10.00]<00:10.00>..."): the one nearest its first word stamp
				long first = line.wordTime(0), anchor = times.getFirst();
				for (long t : times) {
					if (Math.abs(t - first) < Math.abs(anchor - first)) {
						anchor = t;
					}
				}
				line = line.withTime(anchor);
			}
			for (long t : times) {
				if (lines.size() >= MAX_LINES) {
					break;
				}
				// The word stamps move along with the line to its other stamps
				lines.add(line.at(t));
			}
			if (lines.size() >= MAX_LINES) {
				break;
			}
		}
		if (lines.isEmpty()) {
			return Lyrics.NONE;
		}
		// A positive [offset:] means lyrics should show earlier
		long shift = -offset;
		List<LyricLine> shifted = new ArrayList<>(lines.size());
		for (LyricLine line : lines) {
			shifted.add(line.at(line.timeMs() + shift));
		}
		shifted.sort(Comparator.comparingLong(LyricLine::timeMs));
		// Lines pushed before the start of the song (by an offset, or stamped there) can't have a negative time (the rest of the mod reads time 0 as the start),
		// but all sitting on 0 would merge them into one line: each distinct time takes the next of 0, 1, 2 ms and keeps its
		// order, while lines that shared a time keep sharing one (an original and its translation still join). The first
		// line that was not pushed back has priority: clamped times stay below its time, so groups that don't fit share the last free ms
		int firstKept = 0;
		while (firstKept < shifted.size() && shifted.get(firstKept).timeMs() < 0) {
			firstKept++;
		}
		long cap = firstKept < shifted.size() ? Math.max(0, shifted.get(firstKept).timeMs() - 1) : Long.MAX_VALUE;
		long clamped = -1;
		long previous = Long.MIN_VALUE;
		for (int i = 0; i < firstKept; i++) {
			if (shifted.get(i).timeMs() != previous) {
				previous = shifted.get(i).timeMs();
				clamped++;
			}
			// Its word stamps stay where they are in the song: only the line's own start had to move
			shifted.set(i, shifted.get(i).withTime(Math.min(clamped, cap)));
		}
		// Stamps with nothing but notes or blanks (some sites do this for songs without words) is an instrumental
		if (shifted.stream().allMatch(LyricLine::isBreak)) {
			return Lyrics.INSTRUMENTAL;
		}
		return new Lyrics(collapseBreaks(joinSameStamp(shifted)), true, false);
	}

	/** At most this many word stamps of a line are read (a sung line has a few dozen words at most); the rest go unused. */
	static final int MAX_WORD_STAMPS = 200;

	/** Stands in for a word stamp while the line is tidied, to see where each lands (a private-use char tidy keeps). */
	private static final char STAMP_MARK = '\uE000';

	/**
	 * The line {@code text} at {@code timeMs} with the word stamps of {@code rest}: the raw line after its line stamps, which
	 * tidied gave {@code tidied}, and {@code text} once {@code tagCps} code points of a leading part tag were taken off.
	 * Each stamp times the word after it; one after the last word ends it. The stamps are put in as marks and tidied with the
	 * line in one go (a hostile line full of stamps costs no more than tidying it); when the marks would change the text
	 * (a stamp inside a colour code, say) the line has no word stamps.
	 */
	private static LyricLine withWordStamps(long timeMs, String text, String rest, String tidied, int tagCps) {
		if (rest.indexOf('<') < 0 || rest.indexOf(STAMP_MARK) >= 0) {
			return new LyricLine(timeMs, text);
		}
		List<Long> times = new ArrayList<>();
		String marked = WORD_TIME.matcher(rest).replaceAll(r -> {
			if (times.size() >= MAX_WORD_STAMPS) {
				return "";
			}
			Matcher parts = FIRST_WORD_TIME.matcher(r.group());
			if (!parts.matches()) {
				return "";
			}
			long t = toMillis(parts.group(2), parts.group(3), parts.group(4), parts.group(5));
			times.add(parts.group(1) != null ? -t : t);
			return String.valueOf(STAMP_MARK);
		});
		if (times.isEmpty()) {
			return new LyricLine(timeMs, text);
		}
		marked = tidy(TIME.matcher(marked).replaceAll(" "));
		// The text without the marks, spaces next to them collapsed as tidy does; each mark's place is the letters before it
		StringBuilder plain = new StringBuilder(marked.length());
		int[] marks = new int[times.size()];
		int n = 0, cps = 0;
		for (int i = 0; i < marked.length(); ) {
			int cp = marked.codePointAt(i);
			i += Character.charCount(cp);
			if (cp == STAMP_MARK) {
				if (n < marks.length) {
					marks[n++] = cps;
				}
			} else if (cp != ' ' || !plain.isEmpty() && plain.charAt(plain.length() - 1) != ' ') {
				plain.appendCodePoint(cp);
				cps++;
			}
		}
		if (!plain.isEmpty() && plain.charAt(plain.length() - 1) == ' ') {
			plain.setLength(plain.length() - 1);
			cps--;
		}
		if (n != times.size() || !plain.toString().equals(tidied)) {
			return new LyricLine(timeMs, text);
		}
		int textCps = text.codePointCount(0, text.length());
		int[] starts = new int[n];
		long[] at = new long[n];
		int kept = 0;
		long wordsEnd = -1;
		for (int k = 0; k < n; k++) {
			int start = Math.max(0, Math.min(marks[k], cps) - tagCps);
			if (start >= textCps) {
				// After the last word: it ends there (unless the line was cut short, and the stamp is past what is shown)
				if (start == textCps && marks[k] <= cps && textCps + tagCps == cps) {
					wordsEnd = times.get(k);
				}
				break;
			}
			if (kept > 0 && starts[kept - 1] == start) {
				at[kept - 1] = times.get(k); // two stamps before one word: the one right before it is its own
				continue;
			}
			starts[kept] = start;
			at[kept] = times.get(k);
			kept++;
		}
		if (kept == 0) {
			return new LyricLine(timeMs, text);
		}
		return new LyricLine(timeMs, text, "", text.length(), java.util.Arrays.copyOf(starts, kept), java.util.Arrays.copyOf(at, kept), wordsEnd);
	}

	/** How far apart (ms) a romanised line's stamp and a lyric line's may be and still go together (an exact stamp wins first). */
	static final long ROMAJI_SLACK_MS = 250;
	/** At least this share of a romanised line's letters must be Latin for it to count as romaji (a stray kanji or kana is a different text). */
	private static final double ROMAJI_LATIN_SHARE = 0.9;

	/**
	 * The lyrics with a romanisation (NetEase's "romalrc": the same timed lines in Latin letters) matched in, line by line by
	 * time stamp: a romanised line goes to the lyric line with the same stamp, else to the nearest within
	 * {@link #ROMAJI_SLACK_MS}, each used once. A line whose romanisation isn't {@link #isRomaji real romaji} (a credit, a copy of
	 * the line, another script) gets none. The same lyrics come back when nothing matched, and for lyrics with no timing.
	 */
	public static Lyrics withRomaji(Lyrics main, @org.jspecify.annotations.Nullable String romajiLrc) {
		if (romajiLrc == null || romajiLrc.isBlank() || main.isEmpty() || !main.synced()) {
			return main;
		}
		List<LyricLine> theirs = parseSynced(romajiLrc).lines();
		if (theirs.isEmpty()) {
			return main;
		}
		List<LyricLine> mine = main.lines();
		String[] matched = new String[mine.size()];
		boolean[] used = new boolean[theirs.size()];
		boolean any = false;
		// Exact stamps first, so a near stamp never takes the line that belongs to a neighbour; within a pass the closest
		// pairs go first, so an earlier line can't take a romanised line that sits nearer to the next one
		for (long slack : new long[] {0, ROMAJI_SLACK_MS}) {
			List<long[]> pairs = new ArrayList<>(); // {offset, lyric line, romanised line}
			for (int i = 0; i < mine.size(); i++) {
				LyricLine line = mine.get(i);
				if (matched[i] != null || line.isBreak()) {
					continue;
				}
				for (int j = firstAtOrAfter(theirs, line.timeMs() - slack); j < theirs.size() && theirs.get(j).timeMs() <= line.timeMs() + slack; j++) {
					if (!used[j]) {
						pairs.add(new long[] {Math.abs(theirs.get(j).timeMs() - line.timeMs()), i, j});
					}
				}
			}
			pairs.sort(java.util.Comparator.<long[]>comparingLong(x -> x[0]).thenComparingLong(x -> x[1]).thenComparingLong(x -> x[2]));
			boolean[] handled = new boolean[mine.size()]; // each lyric line takes one romanised line per pass
			for (long[] pair : pairs) {
				int i = (int) pair[1], j = (int) pair[2];
				if (handled[i] || used[j]) {
					continue;
				}
				handled[i] = true;
				used[j] = true; // taken even when it is not romaji: a credit at that stamp is not for the next line
				String text = theirs.get(j).text();
				if (isRomaji(text, mine.get(i).text())) {
					matched[i] = text;
					any = true;
				}
			}
		}
		if (!any) {
			return main;
		}
		List<LyricLine> out = new ArrayList<>(mine.size());
		for (int i = 0; i < mine.size(); i++) {
			LyricLine line = mine.get(i);
			out.add(matched[i] == null ? line : line.withRomaji(matched[i]));
		}
		return new Lyrics(out, main.synced(), main.instrumental());
	}

	/** The first index of {@code sorted} (by time) whose line starts at or after {@code timeMs}. */
	private static int firstAtOrAfter(List<LyricLine> sorted, long timeMs) {
		int lo = 0, hi = sorted.size();
		while (lo < hi) {
			int mid = (lo + hi) >>> 1;
			if (sorted.get(mid).timeMs() < timeMs) {
				lo = mid + 1;
			} else {
				hi = mid;
			}
		}
		return lo;
	}

	/**
	 * Whether {@code romaji} is a romanisation of the lyric line {@code main}: it has letters, nearly all of them Latin
	 * (marks, digits and spaces don't count either way), and it isn't only the line again (in other case or spacing, or
	 * one of the parts of a line joined from an original and a translation).
	 */
	public static boolean isRomaji(String romaji, String main) {
		int letters = 0, latin = 0;
		for (int i = 0; i < romaji.length(); ) {
			int cp = romaji.codePointAt(i);
			i += Character.charCount(cp);
			if (Character.isLetter(cp)) {
				letters++;
				if (Character.UnicodeScript.of(cp) == Character.UnicodeScript.LATIN) {
					latin++;
				}
			}
		}
		if (letters == 0 || latin < letters * ROMAJI_LATIN_SHARE) {
			return false;
		}
		String key = lettersOnly(romaji);
		for (String part : main.split(" / ")) {
			if (key.equals(lettersOnly(part))) {
				return false;
			}
		}
		return !key.equals(lettersOnly(main));
	}

	/** Lower-case letters and digits only, so a copy in another case or spacing still matches. */
	static String lettersOnly(String text) {
		StringBuilder b = new StringBuilder(text.length());
		text.codePoints().filter(Character::isLetterOrDigit).forEach(cp -> b.appendCodePoint(Character.toLowerCase(cp)));
		return b.toString();
	}

	/** Spreads unsynced lyrics evenly across the song so they still move along with it. */
	public static Lyrics parsePlain(String text, long durationMs) {
		if (text == null || text.isBlank()) {
			return Lyrics.NONE;
		}
		List<String> rows = new ArrayList<>();
		// A row like "(Instrumental)" or "♪" was seen: text of nothing else is an instrumental, as timed text of only those is
		boolean marked = false;
		for (String raw : lines(text)) {
			if (rows.size() >= MAX_LINES) {
				break;
			}
			String row = dev.beli.skylyrics.media.Track.cap(tidy(raw), MAX_LINE);
			if (SECTION.matcher(row).matches()) {
				// "[Instrumental]" is dropped like a part name, but marks a break as "(Instrumental)" does; "[Chorus]" doesn't
				marked |= MARKER.matcher(row).matches();
			} else {
				// "[Chorus] words" shows only the words, as on a timed line
				row = LEADING_TAG.matcher(row).replaceFirst("");
				// "(Instrumental)", "(Guitar Solo)", notes: a break, as on a timed line, not words floating in the sky
				if (isMarkerOnly(row)) {
					marked |= !FORMAT.matcher(row).replaceAll("").isBlank();
					row = "";
				}
				rows.add(row);
			}
		}
		// Blank lines before the first words or after the last would only be an empty pause
		while (!rows.isEmpty() && rows.getFirst().isEmpty()) {
			rows.removeFirst();
		}
		while (!rows.isEmpty() && rows.getLast().isEmpty()) {
			rows.removeLast();
		}
		if (rows.isEmpty()) {
			return marked ? Lyrics.INSTRUMENTAL : Lyrics.NONE;
		}
		long length = durationMs > 0 ? durationMs : rows.size() * 3500L;
		long intro = Math.min(8000, length / 12);
		long step = Math.max(1200, (length - intro) / rows.size());
		List<LyricLine> lines = new ArrayList<>(rows.size());
		for (int i = 0; i < rows.size(); i++) {
			lines.add(new LyricLine(intro + i * step, rows.get(i)));
		}
		return new Lyrics(collapseBreaks(lines), false, false);
	}

	/**
	 * More than a line with all its stamps and word stamps can need; the rest of a longer one is dropped before any pattern
	 * sees it, so a 5 MB line costs no more than a long one.
	 */
	static final int MAX_RAW_LINE = 32_768;

	/**
	 * The lines of {@code text}, one at a time as they are asked for (a file read to its {@link #MAX_LINES}th line is not
	 * cut into all its lines first). A line ends at \r\n, \n, a bare \r (old Mac files), or the Unicode line and paragraph
	 * separators.
	 */
	private static Iterable<String> lines(String text) {
		// A byte order mark in front would hide the first timestamp
		String all = text.charAt(0) == BOM ? text.substring(1) : text;
		return () -> new java.util.Iterator<>() {
			private int pos = 0;

			@Override
			public boolean hasNext() {
				return pos <= all.length();
			}

			@Override
			public String next() {
				int end = pos;
				while (end < all.length()) {
					char c = all.charAt(end);
					if (c == '\n' || c == '\r' || c == '\u2028' || c == '\u2029') {
						break;
					}
					end++;
				}
				String line = all.substring(pos, Math.min(end, pos + MAX_RAW_LINE));
				if (end >= all.length()) {
					pos = all.length() + 1;
				} else {
					pos = end + (all.charAt(end) == '\r' && end + 1 < all.length() && all.charAt(end + 1) == '\n' ? 2 : 1);
				}
				return line;
			}
		};
	}

	static String tidy(String text) {
		String visible = dev.beli.skylyrics.media.Track.dropBoxes(INVISIBLE.matcher(dev.beli.skylyrics.media.Track.stripCodes(text)).replaceAll(""));
		return SPACES.matcher(CONTROL.matcher(visible).replaceAll("")).replaceAll(" ").strip();
	}

	/** At most this many different lines share one stamp as one line: an original, its romanization and a translation. */
	static final int MAX_JOINED = 3;
	/** How far apart lines are put when a file stamps many lines alike and nothing comes after them. */
	static final long SPREAD_MS = 3500;

	/**
	 * Lines that share a stamp (an original and its translation, or a repeated stamp) are shown together as one line,
	 * "first / second": the line being sung is found by time alone, so the first of two equal stamps would never show.
	 * A repeat of the same words stays single, and a break stamped with words yields to the words. More than
	 * {@link #MAX_JOINED} different lines on one stamp is a file whose stamps mean nothing (every line at 00:00, say):
	 * those are spread out up to the next stamp instead of becoming one huge line.
	 */
	static List<LyricLine> joinSameStamp(List<LyricLine> lines) {
		List<LyricLine> out = new ArrayList<>(lines.size());
		for (int i = 0; i < lines.size(); ) {
			long t = lines.get(i).timeMs();
			int j = i;
			List<String> texts = new ArrayList<>();
			java.util.Set<String> seen = new java.util.HashSet<>();
			LyricLine original = null;
			for (; j < lines.size() && lines.get(j).timeMs() == t; j++) {
				LyricLine line = lines.get(j);
				if (!line.isBreak() && seen.add(line.text())) {
					texts.add(line.text());
					if (original == null) {
						original = line;
					}
				}
			}
			if (texts.isEmpty()) {
				out.add(lines.get(i));
			} else if (texts.size() <= MAX_JOINED) {
				// Only the first (the original) is sung: the word timing is spread over it, not over its translation, and
				// its word stamps are the line's
				out.add(original.withText(String.join(" / ", texts), texts.getFirst().length()));
			} else {
				long next = j < lines.size() ? lines.get(j).timeMs() : t + texts.size() * SPREAD_MS;
				long step = Math.max(1, (next - t) / texts.size());
				for (int k = 0; k < texts.size(); k++) {
					out.add(new LyricLine(Math.min(t + k * step, Math.max(t, next - 1)), texts.get(k)));
				}
			}
			i = j;
		}
		return out;
	}

	private static List<LyricLine> collapseBreaks(List<LyricLine> lines) {
		List<LyricLine> out = new ArrayList<>(lines.size());
		for (LyricLine line : lines) {
			// Several empty lines in a row are one break
			if (line.isBreak() && !out.isEmpty() && out.getLast().isBreak()) {
				continue;
			}
			out.add(line);
		}
		return out;
	}

	private static long toMillis(String hour, String min, String sec, String frac) {
		long ms = (hour == null ? 0 : Long.parseLong(hour) * 3_600_000L) + Long.parseLong(min) * 60_000L + Long.parseLong(sec) * 1000L;
		if (frac != null) {
			// "5" = 500ms, "45" = 450ms, "456" = 456ms
			String padded = (frac + "00").substring(0, 3);
			ms += Long.parseLong(padded);
		}
		return ms;
	}
}
