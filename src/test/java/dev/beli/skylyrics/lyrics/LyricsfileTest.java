package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import dev.beli.skylyrics.Fuzz;

/** LRCLIB's "lyricsfile" (YAML with a time for each word) read into enhanced LRC. Made-up words only. */
class LyricsfileTest {
	/** As LRCLIB's own server writes one: lists right below their key, single quotes, the plain text as a block at the end. */
	static final String SERVER_STYLE = """
			version: '1.0'
			metadata:
			  title: A Made-Up Song
			  artist: 'Made Up: Band'
			  duration_ms: 200000
			  instrumental: false
			lines:
			- text: 'Hold the lantern high '
			  start_ms: 8004
			  end_ms: 11900
			  words:
			  - text: 'Hold '
			    start_ms: 8004
			    end_ms: 11000
			  - text: 'the '
			    start_ms: 11000
			    end_ms: 11200
			  - text: 'lantern '
			    start_ms: 11200
			    end_ms: 11400
			  - text: high
			    start_ms: 11400
			    end_ms: 11900
			- text: Over the quiet hill
			  start_ms: 12000
			  end_ms: 16000
			  words:
			  - text: 'Over '
			    start_ms: 12000
			  - text: 'the '
			    start_ms: 12200
			  - text: 'quiet '
			    start_ms: 12400
			  - text: hill
			    start_ms: 12800
			- text: ''
			  start_ms: 16000
			plain: |-
			  Hold the lantern high

			  Over the quiet hill: words
			  - text: not a line
			""";

	private static String file(String lines) {
		return "version: '1.0'\nmetadata:\n  title: x\n  artist: y\nlines:\n" + lines;
	}

	private static LyricLine first(String lines) {
		String lrc = Lyricsfile.toEnhancedLrc(file(lines));
		assertNotNull(lrc, "read as nothing: " + lines);
		return LrcParser.parseSynced(lrc).get(0);
	}

	private static String stamps(LyricLine line) {
		StringBuilder b = new StringBuilder();
		for (int k = 0; k < line.wordStamps(); k++) {
			b.append(line.wordStart(k)).append('@').append(line.wordTime(k)).append(' ');
		}
		return b.append("end ").append(line.wordsEnd()).toString();
	}

	@Test
	void theServersFile() {
		assertEquals("""
				[00:08.004]<00:08.004>Hold <00:11.000>the <00:11.200>lantern <00:11.400>high<00:11.900>
				[00:12.000]<00:12.000>Over <00:12.200>the <00:12.400>quiet <00:12.800>hill
				[00:16.000]
				""", Lyricsfile.toEnhancedLrc(SERVER_STYLE));
		assertEquals(Lyricsfile.toEnhancedLrc(SERVER_STYLE), Lyricsfile.toEnhancedLrc("\uFEFF" + SERVER_STYLE.replace("\n", "\r\n")));
	}

	/** As LRCGET writes one: lists further in, double quotes, "words: []", long texts folded at 80 columns, no plain text. */
	@Test
	void lrcgetsFile() {
		String lrc = Lyricsfile.toEnhancedLrc("""
				---
				version: "1.0"
				metadata:
				  title: A Made-Up Song
				  artist: Made Up Band
				  instrumental: false
				lines:
				  - text: "Paper boats: they're drifting, drifting out past the harbour wall and
				      over the \\"glass\\""
				    words:
				      - text: "Paper boats: they're drifting, drifting out past the harbour "
				        start_ms: 1000
				        end_ms: 3000
				      - text: "wall and over the \\"glass\\""
				        start_ms: 3000
				        end_ms: 5000
				    start_ms: 1000
				    end_ms: 5000
				  - text: A line that nobody has cut into words yet, long enough that it goes on on
				      the next row
				    words: []
				    start_ms: 6000
				    end_ms: 9000
				plain: null
				""");
		Lyrics lyrics = LrcParser.parseSynced(lrc);
		assertEquals("Paper boats: they're drifting, drifting out past the harbour wall and over the \"glass\"", lyrics.get(0).text());
		assertEquals("0@1000 61@3000 end 5000", stamps(lyrics.get(0)));
		assertEquals("A line that nobody has cut into words yet, long enough that it goes on on the next row", lyrics.get(1).text());
		assertEquals(0, lyrics.get(1).wordStamps());
	}

	@Test
	void signsThatMeanSomethingInYaml() {
		LyricLine line = first("""
				- text: ignored, the words are what counts
				  start_ms: 1000
				  words:
				  - text: 'don''t: '
				    start_ms: 1000
				  - text: "#1 \\u00e9t\\xe9 \\\\o/ "  # a comment
				    start_ms: 1500
				  - text: C#m a:b -x   # and another
				    start_ms: 2000
				""");
		assertEquals("don't: #1 été \\o/ C#m a:b -x", line.text());
		assertEquals("0@1000 7@1500 18@2000 end -1", stamps(line));
	}

	@Test
	void japaneseWordsWithoutSpaces() {
		LyricLine line = first("""
				- text: 紙の舟が揺れる
				  start_ms: 1000
				  end_ms: 4000
				  words:
				  - text: 紙の
				    start_ms: 1000
				  - text: 舟が
				    start_ms: 1800
				  - text: 揺れる
				    start_ms: 2500
				""");
		assertEquals("紙の舟が揺れる", line.text());
		assertEquals("0@1000 2@1800 4@2500 end 4000", stamps(line));
	}

	@Test
	void hebrewWordsInReadingOrder() {
		LyricLine line = first("""
				- text: סירת נייר קטנה
				  start_ms: 1000
				  words:
				  - text: 'סירת '
				    start_ms: 1000
				  - text: 'נייר '
				    start_ms: 1500
				  - text: קטנה
				    start_ms: 2500
				""");
		assertEquals("סירת נייר קטנה", line.text());
		assertEquals("0@1000 5@1500 10@2500 end -1", stamps(line));
	}

	/** Two singers at once: the lines keep their own times, also when the second starts before the first is over. */
	@Test
	void overlappingLines() {
		Lyrics lyrics = LrcParser.parseSynced(Lyricsfile.toEnhancedLrc(file("""
				- text: I will follow
				  start_ms: 10000
				  end_ms: 15000
				  words:
				  - text: 'I will '
				    start_ms: 10000
				  - text: follow
				    start_ms: 14000
				    end_ms: 15000
				- text: follow on
				  start_ms: 12500
				  end_ms: 16500
				  words:
				  - text: 'follow '
				    start_ms: 12500
				  - text: on
				    start_ms: 13000
				    end_ms: 16500
				""")));
		assertEquals(List.of("I will follow", "follow on"), lyrics.lines().stream().map(LyricLine::text).toList());
		assertFalse(lyrics.wordTimed(0), "its last word comes well after the next line took over: timed by letter count, as today");
		assertTrue(lyrics.wordTimed(1));
	}

	@Test
	void aSpaceInFrontOfAWordGoesBeforeItsStamp() {
		assertEquals("0@1000 6@2000 end -1", stamps(first("""
				- text: paper boat
				  start_ms: 1000
				  words:
				  - text: paper
				    start_ms: 1000
				  - text: ' boat'
				    start_ms: 2000
				""")));
	}

	@Test
	void aWordOrALineWithNoTimeYet() {
		Lyrics lyrics = LrcParser.parseSynced(Lyricsfile.toEnhancedLrc(file("""
				- text: not timed yet
				- text: paper boat home
				  start_ms: 1000
				  words:
				  - text: 'paper '
				    start_ms: 1000
				  - text: 'boat '
				    start_ms: null
				  - text: home
				    start_ms: 2000
				""")));
		assertEquals(1, lyrics.lines().size());
		assertEquals("0@1000 11@2000 end -1", stamps(lyrics.get(0)));
	}

	/** Most Japanese songs LRCLIB calls word-timed have each whole line as its only word: that times nothing new. */
	@Test
	void aWholeLineAsItsOneWordIsNoWordTiming() {
		String whole = "- text: 紙の舟が揺れる\n  start_ms: 1000\n  end_ms: 3000\n  words:\n  - text: 紙の舟が揺れる\n    start_ms: 1000\n";
		assertEquals("0@1000 end -1", stamps(first(whole)), "the line's own end is often wrong: it isn't used for a whole line");
		String synced = "[00:01.00]紙の舟が揺れる\n[00:04.00]";
		assertEquals(synced, Lyricsfile.withWordTimes(synced, file(whole)));
		assertEquals("0@1000 end 3000", stamps(first(whole + "    end_ms: 3000\n")), "one held word with its own end");
	}

	@Test
	void anEndThatCannotBeTheSungOneIsLeftOut() {
		String words = "  words:\n  - text: 'paper '\n    start_ms: 1000\n  - text: boat\n    start_ms: 2000\n";
		String next = "- text: next\n  start_ms: 9000\n";
		assertEquals("0@1000 6@2000 end 3500", stamps(first("- start_ms: 1000\n  end_ms: 3500\n" + words + next)));
		assertEquals("0@1000 6@2000 end -1", stamps(first("- start_ms: 1000\n  end_ms: 9000\n" + words + next)), "only where the next line starts");
		assertEquals("0@1000 6@2000 end -1", stamps(first("- start_ms: 1000\n  end_ms: 1150\n" + words + next)), "before the last word");
		assertEquals("0@1000 6@1100 end -1", stamps(first("- start_ms: 1000\n  end_ms: 1150\n" + words.replace("2000", "1100") + next)), "faster than anyone sings");
	}

	@Test
	void aLineOfTooManyWordsKeepsItsTextButNoStamps() {
		StringBuilder many = new StringBuilder("- start_ms: 1000\n  words:\n");
		for (int i = 0; i <= LrcParser.MAX_WORD_STAMPS; i++) {
			many.append("  - text: a\n    start_ms: ").append(1000 + i).append('\n');
		}
		String two = "- start_ms: 9000\n  words:\n  - text: 'b '\n    start_ms: 9000\n  - text: c\n    start_ms: 9500\n";
		Lyrics lyrics = LrcParser.parseSynced(Lyricsfile.toEnhancedLrc(file(many + two)));
		assertEquals("a".repeat(LrcParser.MAX_WORD_STAMPS + 1), lyrics.get(0).text());
		assertEquals(0, lyrics.get(0).wordStamps());
		assertEquals(2, lyrics.get(1).wordStamps());
	}

	private static final String TWO_WORDS = "- text: paper boat\n  start_ms: 1000\n  words:\n  - text: 'paper '\n    start_ms: 1000\n  - text: boat\n    start_ms: 2000\n";

	@Test
	void anUnknownVersionIsNotRead() {
		String good = file(TWO_WORDS);
		assertNotNull(Lyricsfile.toEnhancedLrc(good));
		assertNotNull(Lyricsfile.toEnhancedLrc(good.replace("'1.0'", "1.0")));
		assertNull(Lyricsfile.toEnhancedLrc(good.replace("1.0", "1.1")));
		assertNull(Lyricsfile.toEnhancedLrc(good.replace("1.0", "2.0")));
		assertNull(Lyricsfile.toEnhancedLrc(good.replace("version: '1.0'\n", "")));
		assertNull(Lyricsfile.toEnhancedLrc(good.replace("version:", "version: '1.0'\nversion:")));
	}

	@Test
	void fieldsAddedLaterAreSkipped() {
		String lines = "- text: paper boat\n  singer:\n    name: 'one: two'\n    parts:\n    - 1\n  start_ms: 1000\n  words:\n  - text: 'paper '\n    pitch: [1, 2]\n"
				+ "    start_ms: 1000\n  - text: boat\n    start_ms: 2000\n    notes:\n    - a\n    - b\n";
		assertEquals("0@1000 6@2000 end -1", stamps(first(lines)));
		assertNotNull(Lyricsfile.toEnhancedLrc(file(TWO_WORDS) + "extra-1:\n- text: x\n- y\nplain: |\n  text\n"));
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"start_ms: 1000|start_ms: -5", "start_ms: 1000|start_ms: 1000.5", "start_ms: 1000|start_ms: '1000'", "start_ms: 1000|start_ms: 1e3",
			"start_ms: 1000|start_ms: 99999999999999999999", "start_ms: 1000|start_ms: 60000000", "start_ms: 1000|start_ms: .nan",
			"start_ms: 1000|start_ms: 1000\n  start_ms: 1000", "start_ms: 1000|\tstart_ms: 1000", "start_ms: 1000|start_ms:1000",
			"text: boat|text: &a boat", "text: boat|text: *a", "text: boat|text: !!str boat", "text: boat|text: {a: b}", "text: boat|text: [boat]",
			"text: boat|text: boat: home", "text: boat|text: 'boat", "text: boat|text: 'boat' home", "text: boat|text: \"boat\\n\"",
			"text: boat|text: \"bo\\u2028at\"", "text: boat|text: \"bo\\q\"", "text: boat|text: \"\\uZZZZ\"", "text: boat|text: \"\\UFFFFFFFF\"",
			"text: boat|text: boat\n\n      home", "text: boat|text: - boat", "text: boat|text:\n      boat", "text: boat|text: boat\n    text: boat",
			"words:|words: {", "words:|words: [{text: a, start_ms: 1}]", "words:|words:\n     junk", "lines:|lines: x", "lines:|lines:\nlines:",
			"lines:|  lines:", "lines:|lines", "lines:|---\nlines:", "- text: paper boat|-\n  text: paper boat", "- text: paper boat|-text: paper boat",
			"- text: paper boat|- - text: paper boat"})
	void anythingElseIsNotRead(String change) {
		String[] fromTo = change.split("\\|", 2);
		String good = file(TWO_WORDS);
		assertTrue(good.contains(fromTo[0]), "nothing to change for " + change);
		String odd = good.replaceFirst(java.util.regex.Pattern.quote(fromTo[0]), java.util.regex.Matcher.quoteReplacement(fromTo[1]));
		assertNull(Lyricsfile.toEnhancedLrc(odd), () -> "read " + odd);
	}

	@Test
	void nothingToRead() {
		for (String none : new String[] {null, "", " ", "\n\n", "\uFEFF", "x", "null", "{}", "[]", "-", "- ", ":", "version", "version:", "version: '1.0'", "version: '1.0'\nlines:",
				"version: '1.0'\nlines: []\n", "version: '1.0'\nlines: null\nplain: x\n", "version: '1.0'\nlines:\n- ", "version: '1.0'\nlines:\n- text:"}) {
			assertNull(Lyricsfile.toEnhancedLrc(none), () -> "read " + Fuzz.show(none));
		}
	}

	/** Half a download, or a stray edit: never an exception, and never words the whole file doesn't have. */
	@Test
	void aFileCutAnywhere() {
		for (int end = 0; end <= SERVER_STYLE.length(); end++) {
			String half = SERVER_STYLE.substring(0, end);
			String lrc = Lyricsfile.toEnhancedLrc(half);
			if (lrc != null) {
				assertTrue(LrcParser.parseSynced(lrc).lines().size() <= 3, half);
			}
		}
	}

	@Test
	void damagedFilesNeverBreakTheReader() {
		Fuzz.cases(391, 3000, Duration.ofSeconds(10), (f, i) -> {
			String lrc = Lyricsfile.toEnhancedLrc(f.random.nextInt(8) == 0 ? f.nasty(200) : f.mutate(SERVER_STYLE));
			if (lrc != null) {
				for (LyricLine line : LrcParser.parseSynced(lrc).lines()) {
					assertTrue(line.timeMs() >= 0 && line.wordStamps() <= LrcParser.MAX_WORD_STAMPS);
				}
			}
		});
	}

	@Test
	void hugeFilesAreRefusedQuickly() {
		String word = "  - text: 'la '\n    start_ms: 1000\n";
		String[] files = {
				file("- start_ms: 1000\n  words:\n" + word.repeat(Lyricsfile.MAX_WORDS + 1)),
				file("- text: la\n  start_ms: 1000\n".repeat(LrcParser.MAX_LINES + 1)) + TWO_WORDS,
				file(TWO_WORDS) + "plain: |\n" + "  la la la\n".repeat(200_000),
				file("- text: '" + "a".repeat(2_000_000) + "'\n  start_ms: 1000\n"),
				file("- text: '" + "''".repeat(400_000)),
				file("- text: \"" + "\\\n      ".repeat(100_000)),
				file("- text: a" + "\n      a".repeat(100_000)),
				file("- ".repeat(400_000)), "\n".repeat(1_000_000), " ".repeat(1_000_000), "#\n".repeat(500_000),
				"version: '1.0'\n" + "a:\n".repeat(300_000), "version: '1.0'\nlines:\n" + "-".repeat(1_000_000)};
		for (String file : files) {
			assertNull(assertTimeoutPreemptively(Duration.ofSeconds(10), () -> Lyricsfile.toEnhancedLrc(file)), () -> "read " + file.substring(0, 100));
		}
		// As big as a real file can be is still read
		assertNotNull(Lyricsfile.toEnhancedLrc(file(("- start_ms: 1000\n  words:\n" + word.repeat(100)).repeat(100))));
	}

	// Putting the word times into LRCLIB's synced lyrics

	private static List<String> shown(Lyrics lyrics) {
		return lyrics.lines().stream().map(l -> l.timeMs() + " " + l.text()).toList();
	}

	/** The lyrics with the file's word times, where the lines are those the synced lyrics show without them. */
	private static Lyrics with(String synced, String yaml) {
		Lyrics now = LrcParser.parseSynced(Lyricsfile.withWordTimes(synced, yaml));
		assertEquals(shown(LrcParser.parseSynced(synced)), shown(now));
		return now;
	}

	/** A file of these lines ("12000 paper boats"), their words 400 ms apart, the last one 400 ms long. */
	private static String song(String... lines) {
		StringBuilder b = new StringBuilder();
		for (String line : lines) {
			String[] words = line.split(" ");
			long at = Long.parseLong(words[0]);
			b.append("- start_ms: ").append(at).append("\n  end_ms: ").append(at + 400L * (words.length - 1)).append("\n  words:\n");
			for (int i = 1; i < words.length; i++) {
				b.append("  - text: '").append(words[i]).append(i + 1 < words.length ? " " : "").append("'\n    start_ms: ").append(at + 400L * (i - 1)).append('\n');
			}
		}
		return file(b.toString());
	}

	/**
	 * Most songs with word times have their synced lyrics from another upload: the same words, starting a little earlier or
	 * later, and with breaks the file knows nothing of. The lines and breaks stay, the words get their times.
	 */
	@Test
	void theLinesStayAsTheSyncedLyricsHaveThem() {
		Lyrics lyrics = with("[ti:Made up]\n[00:07.92]Hold the lantern high\r\n[00:11.95]\n[00:12.08] Over the quiet hill \n[00:15.10]\n[00:30.00]Not in the file", SERVER_STYLE);
		assertEquals("0@8004 5@11000 9@11200 17@11400 end 11900", stamps(lyrics.get(0)));
		assertTrue(lyrics.get(1).isBreak());
		assertEquals("0@12000 5@12200 9@12400 15@12800 end -1", stamps(lyrics.get(2)));
		assertTrue(lyrics.wordTimed(0) && lyrics.wordTimed(2));
		assertEquals(0, lyrics.get(4).wordStamps());
	}

	/** Capitals, accents and punctuation differ between two uploads: the synced lyrics' own spelling stays. */
	@Test
	void anotherSpellingOfTheSameWords() {
		String file = song("1000 dont wait cafe (oh paper boat) «ete»");
		LyricLine line = with("[00:01.00]Don't wait... Café, oh PAPER-boat \"été\"!", file).get(0);
		assertEquals("Don't wait... Café, oh PAPER-boat \"été\"!", line.text());
		assertEquals("0@1000 6@1400 14@1800 20@2200 23@2600 29@3000 34@3400 end 3800", stamps(line), "each word from its first letter or the mark right before it");
		assertEquals("0@1000 5@1400 end 1800", stamps(with("[00:01.00](Oh) (paper)", song("1000 oh paper")).get(0)));
	}

	@Test
	void aLineInOtherWordsOrAtAnotherTimeKeepsNoWordTimes() {
		Lyrics lyrics = with("[00:08.00]Hold the candle high\n[00:12.00]Over the quiet hill", SERVER_STYLE);
		assertEquals(0, lyrics.get(0).wordStamps());
		assertEquals(4, lyrics.get(1).wordStamps());
		for (String other : new String[] {"[00:14.00]Hold the lantern high\n[00:18.00]Over the quiet hill", "Hold the lantern high", "[00:08.00]", "x"}) {
			assertEquals(other, Lyricsfile.withWordTimes(other, SERVER_STYLE), "nothing to add");
		}
	}

	@Test
	void aChorusGetsTheTimesOfItsOwnTurn() {
		String again = TWO_WORDS + TWO_WORDS.replace("1000", "61000").replace("2000", "62500");
		Lyrics lyrics = with("[00:01.05]paper boat\n[01:00.90]paper boat\n[02:00.00]paper boat", file(again));
		assertEquals("0@1000 6@2000 end -1", stamps(lyrics.get(0)));
		assertEquals("0@61000 6@62500 end -1", stamps(lyrics.get(1)));
		assertEquals(0, lyrics.get(2).wordStamps());
		// Both turns on one row can't have two sets of times, but the file has the two turns
		Lyrics both = with("[00:01.00][01:01.00]paper boat", file(again));
		assertEquals("0@61000 6@62500 end -1", stamps(both.get(1)));
	}

	@Test
	void anOffsetATranslationAndAPartTag() {
		Lyrics offset = with("[offset:+500]\n[00:01.00]paper boat", file(TWO_WORDS));
		assertEquals(500, offset.get(0).timeMs());
		assertEquals("0@500 6@1500 end -1", stamps(offset.get(0)), "the words move along with their line");
		Lyrics translated = with("[00:01.00]paper boat\n[00:01.00]סירת נייר", file(TWO_WORDS));
		assertEquals("paper boat / סירת נייר", translated.get(0).text());
		assertEquals("0@1000 6@2000 end -1", stamps(translated.get(0)));
		assertEquals("0@1000 6@2000 end -1", stamps(with("[00:01.00][Chorus] paper boat", file(TWO_WORDS)).get(0)));
	}

	@Test
	void wordStampsTheSyncedLyricsHaveThemselvesStay() {
		String own = "[00:01.00]<00:01.10>paper <00:01.70>boat";
		assertEquals(own, Lyricsfile.withWordTimes(own, file(TWO_WORDS)));
	}

	/** Japanese files time each phrase: a line of one phrase has nothing more to time, so it doesn't make the song look half done. */
	@Test
	void aJapaneseSongTimedPhraseByPhrase() {
		String synced = "[00:01.00]紙の舟が\n[00:03.00]揺れる 夜の川\n[00:06.00]星を\n[00:08.00]数えて";
		Lyrics lyrics = with(synced, song("1000 紙の舟が", "3000 揺れる 夜の川", "6000 星を", "8000 数えて"));
		assertEquals("0@3000 4@3400 end 3800", stamps(lyrics.get(1)));
		// Timed character by character, with most lines missing: those would go on by guess beside it
		String half = "[00:01.00]紙の舟が\n[00:03.00]夜の川\n[00:06.00]星を\n[00:08.00]数えて";
		assertEquals(half, Lyricsfile.withWordTimes(half, song("1000 紙の 舟が").replace("'紙の '", "'紙の'")));
	}

	// Two separate uploads of one song, cut into other lines

	private static final String[] FILE_LINES = {"10000 paper boats are drifting", "12500 slowly past the harbour wall", "15500 every lantern turns to follow",
			"18000 till the river takes them all", "40000 oh oh oh", "42000 hold the rope and count the ripples", "45500 one for every light we lost", "49000 in the morning"};
	/** The same words 0.7 s later, two lines of the file on one here, a break in the long gap and one at the end. */
	private static final String OTHER_LINES = "[00:10.70]Paper boats are drifting slowly past the harbour wall\n[00:16.20]Every lantern turns to follow till the river takes them all\n"
			+ "[00:21.50]\n[00:42.70]Hold the rope, and count the ripples, one for every light we lost\n[00:49.70]In the morning\n[00:51.00]";

	@Test
	void aFileCutIntoOtherLinesIsShownWhole() {
		Lyrics lyrics = LrcParser.parseSynced(Lyricsfile.withWordTimes(OTHER_LINES, song(FILE_LINES)));
		assertEquals(List.of("10000 paper boats are drifting", "12500 slowly past the harbour wall", "15500 every lantern turns to follow", "18000 till the river takes them all",
				"21500 ", "40000 oh oh oh", "42000 hold the rope and count the ripples", "45500 one for every light we lost", "49000 in the morning", "51000 "), shown(lyrics));
		for (int i = 0; i < lyrics.lines().size(); i++) {
			assertTrue(lyrics.get(i).isBreak() || lyrics.wordTimed(i), "line " + i);
		}
	}

	private static final String[] JAPANESE_FILE = {"10000 紙の 舟が 揺れている", "12500 港の 壁を ゆっくり 過ぎて", "15500 灯りは みんな ついてゆく", "18000 川が すべてを 抱くまで",
			"30000 綱を 握って 波を 数えて", "33500 失くした 光の 数だけ"};
	/** The same words cut into other lines, each with its Latin letters on the same stamp. */
	private static final String JAPANESE_AND_LATIN = "[00:10.20]紙の舟が揺れている 港の壁をゆっくり過ぎて\n[00:10.20]Kami no fune ga yurete iru, minato no kabe o yukkuri sugite\n"
			+ "[00:15.60]灯りはみんなついてゆく\n[00:15.60]Akari wa minna tsuite yuku\n[00:18.10]川がすべてを抱くまで\n[00:18.10]Kawa ga subete o daku made\n[00:21.50]\n"
			+ "[00:30.10]綱を握って\n[00:30.10]Tsuna o nigitte\n[00:31.20]波を数えて\n[00:31.20]Nami o kazoete\n[00:33.60]失くした光の数だけ\n[00:33.60]Nakushita hikari no kazu dake";

	/** Only the first row of a stamp is sung: the second one isn't missing from the file, and stays under its line. */
	@Test
	void aSecondLanguageOnEachStampStaysUnderTheFilesLines() {
		String file = song(JAPANESE_FILE).replace(" '\n", "'\n");
		Lyrics lyrics = LrcParser.parseSynced(Lyricsfile.withWordTimes(JAPANESE_AND_LATIN, file));
		assertEquals(List.of("10000 紙の舟が揺れている / Kami no fune ga yurete iru, minato no kabe o yukkuri sugite", "12500 港の壁をゆっくり過ぎて",
				"15500 灯りはみんなついてゆく / Akari wa minna tsuite yuku", "18000 川がすべてを抱くまで / Kawa ga subete o daku made", "21500 ",
				"30000 綱を握って波を数えて / Tsuna o nigitte Nami o kazoete", "33500 失くした光の数だけ / Nakushita hikari no kazu dake"), shown(lyrics));
		for (int i = 0; i < lyrics.lines().size(); i++) {
			assertTrue(lyrics.get(i).isBreak() || lyrics.wordTimed(i), "line " + i);
		}
		assertEquals("紙の舟が揺れている", lyrics.get(0).sungText());
		assertEquals("0@10000 2@10400 4@10800 end 11200", stamps(lyrics.get(0)));
	}

	/** A short "ah" the file has beside a line starts nearer to the second row's stamp, but isn't the line it belongs to. */
	@Test
	void theSecondRowGoesToTheLineWithItsWords() {
		String[] lines = java.util.Arrays.copyOf(JAPANESE_FILE, 7);
		System.arraycopy(JAPANESE_FILE, 3, lines, 4, 3);
		lines[3] = "15700 ああ";
		Lyrics lyrics = LrcParser.parseSynced(Lyricsfile.withWordTimes(JAPANESE_AND_LATIN.replace("[00:15.60]", "[00:15.80]"), song(lines).replace(" '\n", "'\n")));
		assertEquals(List.of("15500 灯りはみんなついてゆく / Akari wa minna tsuite yuku", "15700 ああ"), shown(lyrics).subList(2, 4));
	}

	/** A line spelled a little differently in the file: its second row stays there, and doesn't go to a verse a minute later that starts alike. */
	@Test
	void theSecondRowNeverGoesToAnotherPartOfTheSong() {
		String[] lines = java.util.Arrays.copyOf(JAPANESE_FILE, 7);
		lines[6] = "95000 無くした 夢も 抱いて";
		String synced = JAPANESE_AND_LATIN.replace("失くした", "無くした") + "\n[01:35.10]無くした夢も抱いて\n[01:35.10]Nakushita yume mo daite";
		Lyrics lyrics = LrcParser.parseSynced(Lyricsfile.withWordTimes(synced, song(lines).replace(" '\n", "'\n")));
		assertEquals(List.of("33500 失くした光の数だけ / Nakushita hikari no kazu dake", "95000 無くした夢も抱いて / Nakushita yume mo daite"), shown(lyrics).subList(6, 8));
	}

	/** With parts missing or other words in the sung rows the lines stay as they are, whatever the second rows say. */
	@Test
	void aSecondLanguageDoesNotHideThatWordsAreMissing() {
		String[] noVerse = java.util.Arrays.copyOf(JAPANESE_FILE, 5), otherWords = JAPANESE_FILE.clone();
		otherWords[1] = "12500 七つの 山を 急いで 越えて";
		for (String[] lines : new String[][] {noVerse, otherWords}) {
			with(JAPANESE_AND_LATIN, song(lines).replace(" '\n", "'\n"));
		}
	}

	/** Two singers on one stamp, both in the file: each row is a line of its own there, and none comes twice. */
	@Test
	void twoSungRowsOnOneStampAreNotShownTwice() {
		String synced = OTHER_LINES + "\n[00:55.70]Where the river runs\n[00:55.70]Carry me along with you";
		String[] lines = java.util.Arrays.copyOf(FILE_LINES, 10);
		lines[8] = "55000 where the river runs";
		lines[9] = "57500 carry me along with you";
		Lyrics lyrics = LrcParser.parseSynced(Lyricsfile.withWordTimes(synced, song(lines)));
		assertEquals(List.of("55000 where the river runs", "57500 carry me along with you"), shown(lyrics).subList(10, 12));
		assertEquals(12, lyrics.lines().size());
	}

	/** Nothing the player sees today may go missing, or come at the time of another recording. */
	@Test
	void aFileThatIsNotClearlyTheSameSongInFullIsNot() {
		assertFalse(Lyricsfile.withWordTimes(OTHER_LINES, song(FILE_LINES)).equals(OTHER_LINES));
		String[] noVerse = java.util.Arrays.copyOf(FILE_LINES, 7), otherWords = FILE_LINES.clone(), noOrder = FILE_LINES.clone();
		noVerse[6] = "49000 in the morning";
		otherWords[1] = "12500 quickly over seven mountains";
		noOrder[4] = "9000 oh oh oh";
		assertEquals(OTHER_LINES, Lyricsfile.withWordTimes(OTHER_LINES, song(noVerse)), "a line missing");
		assertEquals(OTHER_LINES, Lyricsfile.withWordTimes(OTHER_LINES, song(otherWords)), "other words");
		assertEquals(OTHER_LINES, Lyricsfile.withWordTimes(OTHER_LINES, song(noOrder)), "out of order");
		assertEquals(OTHER_LINES, Lyricsfile.withWordTimes(OTHER_LINES, song(FILE_LINES) + "- text: not timed yet\n"), "a line without a time");
		assertEquals(OTHER_LINES, Lyricsfile.withWordTimes(OTHER_LINES, song(FILE_LINES).replace(" '\n", "'\n")), "the spaces lost");
		String later = OTHER_LINES.replace("[00:4", "[00:5").replace("[00:2", "[00:3").replace("[00:1", "[00:2");
		assertEquals(later, Lyricsfile.withWordTimes(later, song(FILE_LINES)), "another recording, ten seconds later");
	}

	@Test
	void aFileWithCreditsInFrontIsShownWithoutThem() {
		String file = song(FILE_LINES).replace("lines:\n", "lines:\n- start_ms: 0\n  words:\n  - text: '作词 '\n    start_ms: 0\n  - text: ': Somebody'\n    start_ms: 500\n");
		assertEquals(Lyricsfile.withWordTimes(OTHER_LINES, song(FILE_LINES)), Lyricsfile.withWordTimes(OTHER_LINES, file));
	}

	/** Where the synced lyrics mark a break the file's gap shows it, from the last word's end on; no break in the middle of the singing. */
	@Test
	void breaksGoIntoTheFilesGaps() {
		String[][] cases = {
				{"[00:19.00]", "20400 "}, // marked while the last line was still sung
				{"[00:30.00]", "30000 "}, {"[00:39.80]", "39000 "}, {"[00:40.50]", "39000 "}, // the synced lyrics are a little late
				{"[00:12.10]", null}, {"[00:17.60]", null}}; // no gap there
		for (String[] c : cases) {
			String synced = OTHER_LINES.replace("[00:21.50]", c[0]).replace("\n[00:51.00]", "");
			Lyrics lyrics = LrcParser.parseSynced(Lyricsfile.withWordTimes(synced, song(FILE_LINES)));
			assertEquals(c[1] == null ? List.of() : List.of(c[1]), shown(lyrics).stream().filter(l -> l.endsWith(" ")).toList(), c[0]);
		}
		String intro = Lyricsfile.withWordTimes("[00:00.00]\n" + OTHER_LINES, song(FILE_LINES));
		assertEquals("0 ", shown(LrcParser.parseSynced(intro)).getFirst());
	}

	/**
	 * Some files end a line's last word where the next line starts, also over a pause: the file has no gap there, but the break
	 * the synced lyrics mark still shows, as it does when the lines are their own.
	 */
	@Test
	void aBreakStaysWhereTheFileHoldsTheLastWordUpToTheNextLine() {
		String held = song(FILE_LINES).replace("end_ms: 20400", "end_ms: 39990");
		Lyrics lyrics = LrcParser.parseSynced(Lyricsfile.withWordTimes(OTHER_LINES, held));
		assertEquals(List.of("18000 till the river takes them all", "21500 ", "40000 oh oh oh"), shown(lyrics).subList(3, 6));
		assertEquals(21500, lyrics.sungEnd(3), "the last word isn't held through the pause");
		// A word held for a moment up to the next line is no pause: no break that would only flash by
		String tight = song(FILE_LINES).replace("end_ms: 14500", "end_ms: 15490");
		String synced = OTHER_LINES.replace("[00:21.50]", "[00:14.20]").replace("\n[00:51.00]", "");
		Lyrics sung = LrcParser.parseSynced(Lyricsfile.withWordTimes(synced, tight));
		assertEquals(8, sung.lines().size());
		assertTrue(sung.lines().stream().noneMatch(LyricLine::isBreak));
	}

	/** A translation under each line is not sung: a line of one phrase has nothing more to time with one either. */
	@Test
	void aJapaneseSongWithATranslationUnderEachLine() {
		String synced = "[00:01.00]紙の舟が\n[00:01.00]A paper boat\n[00:03.00]揺れる 夜の川\n[00:03.00]Rocking on the river\n[00:06.00]星を\n[00:06.00]The stars\n[00:08.00]数えて\n[00:08.00]Counting them";
		Lyrics lyrics = with(synced, song("1000 紙の舟が", "3000 揺れる 夜の川", "6000 星を", "8000 数えて"));
		assertEquals("揺れる 夜の川 / Rocking on the river", lyrics.get(1).text());
		assertEquals("0@3000 4@3400 end 3800", stamps(lyrics.get(1)));
	}

	@Test
	void sameWordsMayHaveMoreButNotLess() {
		String song = "paperboatsaredriftingslowlypasttheharbourwalleverylanternturnstofollowtilltherivertakesthemallholdtherope";
		assertTrue(Lyricsfile.sameWords(song, song));
		assertTrue(Lyricsfile.sameWords(song + "ohohohohoh", song), "more in the file");
		assertFalse(Lyricsfile.sameWords(song + "ohoh".repeat(8), song), "a lot more");
		assertTrue(Lyricsfile.sameWords(song.substring(0, 100), song));
		assertFalse(Lyricsfile.sameWords(song.substring(0, 94), song), "a line less");
		assertFalse(Lyricsfile.sameWords(new StringBuilder(song).reverse().toString(), song));
		assertFalse(Lyricsfile.sameWords("", song));
		// Long enough for any song, and no longer
		assertTrue(Lyricsfile.sameWords("ab".repeat(10_000), "ab".repeat(10_000)));
		assertFalse(Lyricsfile.sameWords("ab".repeat(10_001), "ab".repeat(10_001)));
	}

	@Test
	void damagedTextsNeverLoseTheLyrics() {
		String synced = "[00:08.00]Hold the lantern high\n[00:12.00]Over the quiet hill\n[00:16.00]";
		Fuzz.cases(392, 2000, Duration.ofSeconds(10), (f, i) -> {
			String text = f.random.nextBoolean() ? synced : f.mutate(synced), yaml = f.random.nextBoolean() ? SERVER_STYLE : f.mutate(SERVER_STYLE);
			long today = letters(LrcParser.parseSynced(text)), now = letters(LrcParser.parseSynced(Lyricsfile.withWordTimes(text, yaml)));
			assertTrue(now >= today * 0.94, () -> Fuzz.show(text) + " with " + Fuzz.show(yaml));
		});
	}

	private static long letters(Lyrics lyrics) {
		return lyrics.lines().stream().flatMapToInt(l -> l.text().codePoints()).filter(Character::isLetterOrDigit).count();
	}

	@Test
	void hugeTextsAreDoneWithQuickly() {
		Fuzz f = new Fuzz(393);
		StringBuilder a = new StringBuilder(), b = new StringBuilder();
		for (int i = 0; i < 19_000; i++) { // as many letters as are compared, all by chance
			a.append((char) ('a' + f.random.nextInt(3)));
			b.append((char) ('a' + f.random.nextInt(3)));
		}
		String yaml = file(TWO_WORDS.repeat(LrcParser.MAX_LINES)), synced = "[00:01.00]paper boat\n".repeat(90_000);
		assertTimeoutPreemptively(Duration.ofSeconds(30), () -> {
			assertFalse(Lyricsfile.sameWords(a.toString(), b.toString()));
			Lyricsfile.withWordTimes(synced, yaml);
		});
	}
}
