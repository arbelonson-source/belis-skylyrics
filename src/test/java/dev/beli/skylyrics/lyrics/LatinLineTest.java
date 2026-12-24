package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;

/**
 * The small Latin-letter line under a lyric line (what the Romaji setting shows): NetEase's romaji when the song has it for the
 * line, else a Revised Romanization worked out for a line with Hangul, else nothing.
 */
class LatinLineTest {
	private static Lyrics merged(String main, String romaji) {
		return LrcParser.withRomaji(LrcParser.parseSynced(main), romaji);
	}

	@Test
	void neteasesRomajiWinsOverTheWorkedOutOne() {
		Lyrics l = merged("[00:10.00]사랑해\n[00:14.00]안녕하세요", "[00:10.00]sa rang hae\n[00:14.00]an nyeong ha se yo");
		assertEquals("sa rang hae", l.get(0).latin());
		assertEquals("an nyeong ha se yo", l.get(1).latin());
	}

	@Test
	void aKoreanSongWithNoRomajiGetsTheWorkedOutOne() {
		Lyrics l = merged("[00:10.00]사랑해\n[00:14.00]안녕하세요", null);
		assertEquals("", l.get(0).romaji(), "nothing came from NetEase");
		assertEquals("saranghae", l.get(0).latin());
		assertEquals("annyeonghaseyo", l.get(1).latin());
	}

	@Test
	void eachLineTakesItsOwnSource() {
		// NetEase has the first line only: the second is worked out
		Lyrics l = merged("[00:10.00]사랑해\n[00:14.00]감사합니다", "[00:10.00]sa rang hae");
		assertEquals("sa rang hae", l.get(0).latin());
		assertEquals("gamsahamnida", l.get(1).latin());
	}

	@Test
	void aLineWithoutHangulHasNoneOfItsOwn() {
		Lyrics l = merged("[00:10.00]La la la\n[00:14.00]あおいそらを\n[00:18.00]사랑해 baby", null);
		assertEquals("", l.get(0).latin());
		assertEquals("", l.get(1).latin());
		assertEquals("saranghae baby", l.get(2).latin(), "the English stays");
	}

	@Test
	void aPauseHasNone() {
		assertEquals("", new LyricLine(1000, "").latin());
		assertEquals("", new LyricLine(1000, "   ").latin());
	}

	@Test
	void aJapaneseSongKeepsExactlyWhatItHad() {
		Lyrics l = merged("[00:12.50]あおいそらをみあげて\n[00:16.00]ひかりのなかへ", "[00:12.50]aoi sora o miagete");
		assertEquals("aoi sora o miagete", l.get(0).latin());
		assertEquals("", l.get(1).latin());
	}

	/** The worked-out romaji is made once and kept with the line: the renderer asks for it several times every frame. */
	@Test
	void theWorkedOutRomajiIsKept() {
		LyricLine line = new LyricLine(1000, "사랑해");
		String first = line.latin();
		assertEquals("saranghae", first);
		assertSame(first, line.latin());
		LyricLine site = new LyricLine(1000, "사랑해", "sa rang hae");
		assertSame(site.latin(), site.latin());
		assertEquals("sa rang hae", site.latin());
	}

	/** Keeping the romaji changes nothing about which lines count as the same. */
	@Test
	void linesStillCompareByWhatTheySay() {
		LyricLine a = new LyricLine(1000, "사랑해"), b = new LyricLine(1000, "사랑해");
		a.latin();
		assertEquals(a, b);
		assertEquals(a.hashCode(), b.hashCode());
		assertEquals(new LyricLine(1000, "사랑해", ""), b);
		org.junit.jupiter.api.Assertions.assertNotEquals(new LyricLine(1000, "사랑해", "sa rang hae"), b);
		org.junit.jupiter.api.Assertions.assertNotEquals(new LyricLine(1001, "사랑해"), b);
	}
}
