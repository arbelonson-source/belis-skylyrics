package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;

/**
 * Hand-made .lrc files (the players' own, read since the local file reader) are the parser's worst input: out of order,
 * stamps in odd shapes, tags in odd places. Each test is one thing a file did that a site's copy rarely does.
 */
class LrcBadInputTest {
	private static String dump(Lyrics l) {
		StringBuilder b = new StringBuilder();
		for (LyricLine x : l.lines()) {
			b.append(x.timeMs()).append('=').append(x.text()).append('|');
		}
		return b.toString();
	}

	@Test
	void outOfOrderStampsAreSortedAndEqualOnesKeepTheirFileOrder() {
		assertEquals("10000=a|20000=c|30000=b|", dump(LrcParser.parseSynced("[00:30.00]b\n[00:10.00]a\n[00:20.00]c")));
	}

	@Test
	void stampsOnOneLineAndAfterAnOffsetBothCount() {
		assertEquals("12000=words|90000=words|", dump(LrcParser.parseSynced("[00:12.00][01:30.00]words")));
		// The offset tag after the lyrics moves them as well; a negative one is later
		assertEquals("11500=a|", dump(LrcParser.parseSynced("[00:12.00]a\n[offset:+500]")));
		assertEquals("12500=a|", dump(LrcParser.parseSynced("[00:12.00]a\n[OFFSET: -500 ]")));
	}

	@Test
	void anOffsetOnTheLineOfOtherTagsCounts() {
		assertEquals("11500=a|", dump(LrcParser.parseSynced("[ti:Song][ar:Someone][offset:+500]\n[00:12.00]a")));
		assertEquals("12500=a|", dump(LrcParser.parseSynced("[00:12.00]a\n[by:x] [offset:-500]")));
		// A lyric line is never a tag line, even when its words look like one
		assertEquals("12000=[offset:500] a|", dump(LrcParser.parseSynced("[00:12.00][offset:500] a")));
		assertEquals("12000=sing [offset:500] along|", dump(LrcParser.parseSynced("[00:12.00]sing [offset:500] along")));
	}

	@Test
	void crlfAndABomAndTrailingSpacesLeaveCleanText() {
		assertEquals("1000=a|2000=b|", dump(LrcParser.parseSynced("﻿[00:01.00]a  \r\n[00:02.00]b\t\r\n")));
	}

	@Test
	void utf16TextWithItsMarkLeftIn() {
		// A file read as UTF-16 keeps its mark as one char; parseSynced must look past it like the UTF-8 one
		assertEquals("1000=a|", dump(LrcParser.parseSynced("﻿[00:01.00]a")));
	}

	@Test
	void stampOnlyLinesArePauses() {
		Lyrics l = LrcParser.parseSynced("[00:01.00]a\n[00:05.00]\n[00:06.00]   \n[00:09.00]b");
		assertEquals("1000=a|5000=|9000=b|", dump(l));
	}

	@Test
	void minutesOverFiftyNineAndHours() {
		assertEquals("4530000=a|", dump(LrcParser.parseSynced("[75:30.00]a")));
		assertEquals("3723500=a|", dump(LrcParser.parseSynced("[01:02:03.50]a")));
		assertEquals("60000=a|", dump(LrcParser.parseSynced("[00:60.00]a")));
	}

	@Test
	void enhancedLrcWithoutALineStampAtTheStart() {
		assertEquals("12340=Hello world|", dump(LrcParser.parseSynced("<00:12.34>Hello <00:12.80>world")));
		// Mixed with lines that have both, and a negative first stamp goes to the start like a line stamp does
		assertEquals("0=a|12340=Hello world|20000=next|",
				dump(LrcParser.parseSynced("<-00:00.50>a<00:01.00>\n<00:12.34>Hello <00:12.80>world\n[00:20.00]<00:20.00>next")));
	}

	@Test
	void junkLinesAreDropped() {
		String junk = "\u0000\u0001garbage\n[]\n[:]\n[00:]\n[00:xx]a\n[:12]b\n[00:01.00\nc\n]\n[00:02.00]ok\n[length:03:45]\n[00:03]  [00:04]\n";
		assertEquals("2000=ok|3000=|", dump(LrcParser.parseSynced(junk)));
	}

	@Test
	void metadataTagsAreNotShown() {
		assertSame(Lyrics.NONE, LrcParser.parseSynced("[ti:Song]\n[ar:Someone]\n[al:A]\n[length:03:45]\n[by:x]\n[offset:100]\n[re:x]\n[ve:1]\n[length:03:45]"));
	}
}
