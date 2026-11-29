package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Lyric files in the shapes found in the wild. */
class LrcFormatsTest {
	private static String dump(Lyrics l) {
		StringBuilder b = new StringBuilder();
		for (LyricLine x : l.lines()) {
			b.append(x.timeMs()).append('=').append(x.text()).append('|');
		}
		return b.toString();
	}

	@Test
	void aCommaBeforeTheFractionIsAFraction() {
		assertEquals("10500=hello|20500=world|", dump(LrcParser.parseSynced("[00:10,50]hello\n[00:20,50]world")));
		assertEquals("10500=hello|", dump(LrcParser.parseSynced("[00:10.50]hello")));
	}

	@Test
	void linesPushedBeforeTheStartKeepTheirOrderAsSeparateLines() {
		Lyrics l = LrcParser.parseSynced("[offset:+2000]\n[00:01.00]one\n[00:01.80]two\n[00:05.00]three");
		assertEquals("0=one|1=two|3000=three|", dump(l));
	}

	@Test
	void syllableTagsInsideAWordAddNoSpace() {
		assertEquals("Hello world", LrcParser.parseSynced("[00:01.00]<00:01.00>Hel<00:01.20>lo <00:01.50>world").get(0).text());
	}

	@Test
	void anHourStampWithACommaBeforeTheFractionIsRead() {
		// Subtitle converters write the hour and a comma, "00:01:02,500"; with a dot it was read, with a comma the line was left out
		assertEquals("62500=hello|3600000=world|", dump(LrcParser.parseSynced("[00:01:02,500]hello\n[01:00:00,00]world")));
		assertEquals("62500=hello|", dump(LrcParser.parseSynced("[00:01:02.500]hello")));
		// Three numbers and no fraction stay minutes, seconds and hundredths
		assertEquals("62030=x|", dump(LrcParser.parseSynced("[01:02:03]x")));
		assertEquals("62500=x|", dump(LrcParser.parseSynced("[01:02,50]x")));
	}
}
