package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * A row that only names a part without words ("(Instrumental)", "(Guitar Solo)", "♪ music ♪") is a break in timed lyrics.
 * Untimed lyrics must read it the same way, or the marker floats in the sky as if it were sung.
 */
class PlainMarkerLineTest {
	@Test
	void aMarkerRowBetweenWordsIsABreakAsInTimedLyrics() {
		for (String marker : new String[] {"(Instrumental)", "(Guitar Solo)", "♪ instrumental ♪", "（Instrumental）", "Instrumental break"}) {
			assertTrue(LrcParser.parseSynced("[00:01.00]paper boats\n[00:05.00]" + marker + "\n[00:09.00]drift away").get(1).isBreak(), marker);
			Lyrics plain = LrcParser.parsePlain("paper boats\n" + marker + "\ndrift away", 60_000);
			assertEquals(3, plain.lines().size(), marker);
			assertEquals("paper boats", plain.get(0).text());
			assertTrue(plain.get(1).isBreak(), marker + " shows as a sung line: " + plain.get(1).text());
			assertEquals("drift away", plain.get(2).text());
		}
	}

	@Test
	void aSquareBracketedMarkerRowIsDroppedLikeAPartName() {
		Lyrics plain = LrcParser.parsePlain("paper boats\n[Music]\ndrift away", 60_000);
		// the words on both sides stay: a parser that stopped at the bracket (or read nothing) would also show no "Music"
		assertEquals(List.of("paper boats", "drift away"), plain.lines().stream().map(LyricLine::text).toList());
	}

	@Test
	void untimedTextOfOnlyAMarkerIsAnInstrumentalNotASungLine() {
		for (String marker : new String[] {"(Instrumental)", "Instrumental", "♪ music ♪", "(Instrumental)\n\n(Guitar Solo)"}) {
			Lyrics shown = LyricsService.parse(new LrclibClient.Result(null, marker, false), 180_000);
			assertTrue(shown.isEmpty(), marker + " shows as a sung line");
			assertTrue(shown.instrumental(), marker);
		}
	}

	/** "[Instrumental]" alone is an instrumental as "(Instrumental)" is; a part name alone ("[Chorus]") is not. */
	@Test
	void untimedTextOfOnlyASquareBracketedMarkerIsAnInstrumental() {
		for (String marker : new String[] {"[Instrumental]", "[Music]", "[Verse 1]\n[Instrumental Break]"}) {
			Lyrics shown = LyricsService.parse(new LrclibClient.Result(null, marker, false), 180_000);
			assertTrue(shown.isEmpty(), marker + " shows as a sung line");
			assertTrue(shown.instrumental(), marker);
		}
		for (String parts : new String[] {"[Chorus]", "[Verse 1]\n[Chorus]"}) {
			assertFalse(LrcParser.parsePlain(parts, 60_000).instrumental(), parts);
		}
	}

	@Test
	void wordsThatOnlyMentionAMarkerStay() {
		Lyrics plain = LrcParser.parsePlain("an instrumental of the rain\n(softly) we go\nMusic", 60_000);
		assertEquals(3, plain.lines().size());
		assertEquals("an instrumental of the rain", plain.get(0).text());
		assertEquals("(softly) we go", plain.get(1).text());
		assertEquals("Music", plain.get(2).text()); // a bare word can be sung; only "[Music]" marks a break
		assertFalse(plain.instrumental());
	}

	@Test
	void blankOrUnseenOnlyTextIsStillNoLyrics() {
		assertTrue(LrcParser.parsePlain("\n \n", 60_000).isEmpty());
		assertFalse(LrcParser.parsePlain("\n \n", 60_000).instrumental());
		assertFalse(LrcParser.parsePlain("‏\n‎", 60_000).instrumental());
	}
}
