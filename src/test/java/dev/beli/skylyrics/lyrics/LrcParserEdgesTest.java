package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Edges of the LRC reading and of matching NetEase's romaji lines: where a stamp, an offset or a distance is just in or just out. */
class LrcParserEdgesTest {
	private static String dump(Lyrics l) {
		StringBuilder b = new StringBuilder();
		for (LyricLine x : l.lines()) {
			b.append(x.timeMs()).append('=').append(x.text()).append('|');
		}
		return b.toString();
	}

	private static Lyrics merged(String main, String romaji) {
		return LrcParser.withRomaji(LrcParser.parseSynced(main), romaji);
	}

	@Test
	void anOffsetOfExactlyAnHourStillShiftsTheFile() {
		assertEquals("100000=late|120000=later|", dump(LrcParser.parseSynced("[offset:3600000]\n[61:40.00]late\n[62:00.00]later")));
	}

	@Test
	void aLineStampedExactlyAtTheStartIsNotOneThatWasPushedBack() {
		assertEquals("0=a / b|5000=c|", dump(LrcParser.parseSynced("[-00:01.00]a\n[00:00.00]b\n[00:05.00]c")));
	}

	@Test
	void linesBeforeTheStartStayBelowTheFirstRealLine() {
		assertEquals("0=a / b|1=c|", dump(LrcParser.parseSynced("[-00:02.00]a\n[-00:01.00]b\n[00:00.001]c")));
	}

	@Test
	void manyLinesOnOneStampKeepTheirOrderEvenWhenTheNextStampIsAMillisecondAway() {
		Lyrics l = LrcParser.parseSynced("[00:01.00]a\n[00:01.00]b\n[00:01.00]c\n[00:01.00]d\n[00:01.002]e");
		assertEquals("1000=a|1001=b|1001=c|1001=d|1002=e|", dump(l));
	}

	@Test
	void aNoteOnEachSideOfInstrumentalIsABreakWhateverTheNote() {
		Lyrics l = LrcParser.parseSynced("[00:01.00]🎶 Instrumental 🎶\n[00:05.00]hello");
		assertTrue(l.get(0).isBreak());
		assertEquals("hello", l.get(1).text());
	}

	@Test
	void aRomajiLineTwoHundredFiftyMillisecondsAwayEitherWayGoesToTheLine() {
		String main = "[00:10.00]あおい";
		assertEquals("aoi", merged(main, "[00:10.25]aoi").get(0).romaji());
		assertEquals("aoi", merged(main, "[00:09.75]aoi").get(0).romaji());
		assertEquals("", merged(main, "[00:10.30]aoi").get(0).romaji());
		assertEquals("", merged(main, "[00:09.70]aoi").get(0).romaji());
	}

	@Test
	void aCreditAtTheLinesStampDoesNotKeepItsRealRomajiFromAStampJustAfter() {
		Lyrics l = merged("[00:12.50]あおいそらをみあげて", "[00:12.50] 作词 : 某人\n[00:12.60]aoi sora o miagete");
		assertEquals("aoi sora o miagete", l.get(0).romaji());
	}

	@Test
	void aLineTakesOneRomajiLineAndTheNextLineKeepsItsOwn() {
		Lyrics l = merged("[00:12.50]あお\n[00:12.90]かぜ", "[00:12.60]aoi\n[00:12.70]kaze");
		assertEquals("aoi", l.get(0).romaji());
		assertEquals("kaze", l.get(1).romaji());
	}

	@Test
	void aBreakDoesNotTakeTheRomajiOfTheLineRightAfterIt() {
		Lyrics l = merged("[00:05.00]あ\n[00:13.00]\n[00:13.20]かぜ", "[00:13.10]kaze");
		assertTrue(l.get(1).isBreak());
		assertEquals("", l.get(1).romaji());
		assertEquals("kaze", l.get(2).romaji());
	}

	@Test
	void romajiThatIsOnePartOfAJoinedLineOrTheWholeOfItIsACopy() {
		assertFalse(LrcParser.isRomaji("hello", "Hello / こんにちは"));
		assertFalse(LrcParser.isRomaji("Hello world", "Hello / World"));
	}

	@Test
	void nineLettersInTenBeingLatinIsEnoughForRomaji() {
		assertTrue(LrcParser.isRomaji("aoisoraoo光", "あおいそらを"));
		assertFalse(LrcParser.isRomaji("aoisorao光光", "あおいそらを"));
	}

	@Test
	void aNumberAloneMakesARomajiLineDifferentFromTheLine() {
		assertTrue(LrcParser.isRomaji("Day 2", "Day 1"));
	}
}
