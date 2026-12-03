package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Some editors write the [offset:] tag in front of a line's first stamp: the line is still sung, and the offset still moves everything. */
class LrcOffsetBesideStampTest {
	@Test
	void anOffsetTagInFrontOfAStampKeepsThatLineAndMovesAllLines() {
		Lyrics l = LrcParser.parseSynced("[offset:+500][00:12.00]first\n[00:20.00]second");
		assertEquals(2, l.lines().size());
		assertEquals(11_500, l.get(0).timeMs());
		assertEquals("first", l.get(0).text());
		assertEquals(19_500, l.get(1).timeMs());
	}

	@Test
	void otherTagsAndASpaceBeforeTheStampAreLookedPastToo() {
		Lyrics l = LrcParser.parseSynced("[ti:Song][offset:-500] [00:12.00]first\n[00:20.00]second");
		assertEquals("first", l.get(0).text());
		assertEquals(12_500, l.get(0).timeMs());
	}

	@Test
	void aTagOnALineOfItsOwnStillTakesNoLine() {
		assertEquals(1, LrcParser.parseSynced("[offset:+500]\n[00:12.00]only").lines().size());
	}
}
