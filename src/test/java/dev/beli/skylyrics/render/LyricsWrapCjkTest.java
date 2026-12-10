package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** A long Japanese or Chinese lyric line (made-up text) is cut into rows that fit, with the closing marks kept off a row's start. */
class LyricsWrapCjkTest {
	@Test
	void aLongJapaneseLyricLineWrapsWithinTheRow() {
		String line = "夜空に浮かぶ小さな星たちが、静かにわたしの名前を呼んでいる。「ありがとう」と言えたなら、きっと明日も笑えるよね？";
		for (float room : new float[] {80, 120, 190, 260}) {
			List<String> rows = LyricsRenderer.wrap(s -> s.codePointCount(0, s.length()) * 10.0, line, room);
			assertTrue(rows.size() > 1);
			for (String row : rows) {
				assertTrue(row.codePointCount(0, row.length()) * 10.0 <= room, row);
			}
			for (int i = 1; i < rows.size(); i++) {
				assertTrue("、。」）！？ー・っゃ".indexOf(rows.get(i).charAt(0)) < 0, "row starts with a mark: " + rows);
			}
			assertEquals(line, String.join("", rows));
		}
	}

	@Test
	void aLongChineseLyricLineWrapsWithinTheRow() {
		String line = "夜空中闪烁着无数细小的星光，轻轻地诉说着我们从未说出口的心事，直到天亮。";
		List<String> rows = LyricsRenderer.wrap(s -> s.codePointCount(0, s.length()) * 10.0, line, 150);
		assertTrue(rows.size() > 1);
		for (int i = 0; i < rows.size(); i++) {
			assertTrue(rows.get(i).codePointCount(0, rows.get(i).length()) * 10.0 <= 150);
			assertTrue(i == 0 || "，。！？」）".indexOf(rows.get(i).charAt(0)) < 0, rows.toString());
		}
	}

	@Test
	void aLyricRowIsFilledFromALongRunAfterASpace() {
		String line = "Spotify 夜空中闪烁着无数细小的星光，轻轻地诉说着我们的心事";
		List<String> rows = LyricsRenderer.wrap(s -> s.codePointCount(0, s.length()) * 10.0, line, 300);
		assertEquals(2, rows.size(), rows.toString());
		assertTrue(rows.get(0).startsWith("Spotify 夜空中"), rows.toString());
	}

	@Test
	void aLineExactlyAsWideAsTheRowStaysAsItIs() {
		assertEquals(List.of("two  spaces"), LyricsRenderer.wrap(s -> s.length() * 10.0, "two  spaces", 110));
	}
}
