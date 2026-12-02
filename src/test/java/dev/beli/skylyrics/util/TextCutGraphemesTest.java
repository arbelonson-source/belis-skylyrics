package dev.beli.skylyrics.util;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;
import org.junit.jupiter.api.Test;

class TextCutGraphemesTest {
	@Test
	void thaiMarksStayWithTheirLetter() {
		assertEquals(List.of("ที่", "นี่"), TextCut.graphemes("ที่นี่"));
		assertEquals(List.of("ภ", "า", "ษ", "า", "ไ", "ท", "ย"), TextCut.graphemes("ภาษาไทย"));
		assertArrayEquals(new int[] {0, 0, 0, 3, 3, 3}, TextCut.clusterStarts("ที่นี่"));
	}

	@Test
	void devanagariMatrasAndViramaStayWithTheirLetter() {
		String text = "नमस्ते";
		List<String> parts = TextCut.graphemes(text);
		assertEquals(text, String.join("", parts));
		for (String part : parts) {
			int first = part.codePointAt(0);
			// No piece starts with a vowel sign or the virama
			assertFalse(first == 0x094D || first == 0x0947, "piece " + part + " starts with a mark");
		}
		int[] starts = TextCut.clusterStarts(text);
		// न म स ् त े: the virama and the matra belong to the letters before them
		assertEquals(starts[2], starts[3]);
		assertEquals(starts[4], starts[5]);
	}

	@Test
	void emojiWithModifiersJoinersAndFlagsAreOneCharacter() {
		assertEquals(List.of("👍🏽"), TextCut.graphemes("👍🏽"));
		assertEquals(List.of("👨‍👩‍👧"), TextCut.graphemes("👨‍👩‍👧"));
		assertEquals(List.of("🇮🇱"), TextCut.graphemes("🇮🇱"));
		assertEquals(List.of("🇮🇱", "🇯🇵"), TextCut.graphemes("🇮🇱🇯🇵"));
		assertArrayEquals(new int[] {0, 0}, TextCut.clusterStarts("👍🏽"));
		// man, joiner, woman, joiner, girl: five code points, all one character
		assertArrayEquals(new int[] {0, 0, 0, 0, 0}, TextCut.clusterStarts("👨\u200D👩\u200D👧"));
	}

	@Test
	void aLetterWithACombiningAccentIsOneCharacter() {
		assertEquals(List.of("é"), TextCut.graphemes("é"));
		assertEquals(List.of("é"), TextCut.graphemes("é"));
		assertArrayEquals(new int[] {0, 0, 2}, TextCut.clusterStarts("éx"));
	}

	@Test
	void plainTextIsOneCharacterPerCodePointAndHeadIsTheFirstCharacter() {
		assertArrayEquals(new int[] {0, 1, 2}, TextCut.clusterStarts("a b"));
		assertArrayEquals(new int[0], TextCut.clusterStarts(""));
		assertEquals("ที่", TextCut.head("ที่นี่"));
		assertEquals("", TextCut.head(""));
	}
}
