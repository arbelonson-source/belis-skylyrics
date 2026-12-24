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
		assertNull(Lyricsfile.toEnhancedLrc(file(whole)));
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

	/** What the lyrics show with the file's word times: always the lines the synced lyrics show without them. */
	private static Lyrics with(String synced, String yaml) {
		Lyrics today = LrcParser.parseSynced(synced), now = LrcParser.parseSynced(Lyricsfile.withWordTimes(synced, yaml));
		assertEquals(today.lines().stream().map(l -> l.timeMs() + " " + l.text()).toList(), now.lines().stream().map(l -> l.timeMs() + " " + l.text()).toList());
		return now;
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

	@Test
	void aLineInOtherWordsOrAtAnotherTimeKeepsNoWordTimes() {
		Lyrics lyrics = with("[00:08.00]Hold the candle high\n[00:12.00]Over the quiet hill", SERVER_STYLE);
		assertEquals(0, lyrics.get(0).wordStamps());
		assertEquals(4, lyrics.get(1).wordStamps());
		for (String other : new String[] {"[00:09.00]Hold the lantern high\n[00:13.00]Over the quiet hill", "[00:08.00]Holdthe lantern high", "Hold the lantern high", "[00:08.00]", "x"}) {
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
		// Both turns on one row: its words can't have two sets of times, so it is left alone
		String both = "[00:01.00][01:01.00]paper boat";
		assertEquals(both, Lyricsfile.withWordTimes(both, file(again)));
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

	@Test
	void damagedFilesNeverChangeTheLines() {
		String synced = "[00:08.00]Hold the lantern high\n[00:12.00]Over the quiet hill\n[00:16.00]";
		Fuzz.cases(392, 2000, Duration.ofSeconds(10), (f, i) -> {
			with(synced, f.mutate(SERVER_STYLE));
			with(f.mutate(synced), SERVER_STYLE);
		});
	}

	@Test
	void hugeSyncedLyricsAreDoneWithQuickly() {
		String yaml = file(TWO_WORDS.repeat(LrcParser.MAX_LINES));
		String synced = "[00:01.00]paper boat\n".repeat(90_000);
		assertTimeoutPreemptively(Duration.ofSeconds(10), () -> Lyricsfile.withWordTimes(synced, yaml));
	}
}
