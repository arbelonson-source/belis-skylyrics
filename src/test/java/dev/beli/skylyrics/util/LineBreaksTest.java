package dev.beli.skylyrics.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;
import org.junit.jupiter.api.Test;

class LineBreaksTest {
	/** Wide characters 10 across, everything else 6: close to the game's font, and enough to tell the two apart. */
	private static final ToIntFunction<String> WIDTH = s -> s.codePoints().map(cp -> LineBreaks.hasCjk(new String(Character.toChars(cp))) ? 10 : 6).sum();

	private static final String NOT_AT_START = "、。，．」』）］！？ー・…ぁぃぅぇぉっゃゅょゎァィゥェォッャュョヮヵヶ";
	private static final String NOT_AT_END = "「『（［";

	private static final String JAPANESE = "私たちはこの長い夜をずっと歌い続けて、「あの空」へ届くまで、ゃっ！と叫んだ。ラーメンを食べに行こう？";
	private static final String CHINESE = "这是一个很长很长的句子，用来测试在没有空格的情况下是否能够正确地换行。「你好」（测试）！";
	private static final String KOREAN_WORD = "대한민국의아름다운강산을노래하며우리는끝까지함께걸어갈것입니다";
	private static final String MIXED = "Spotify Web（Premium…）を開いて、お好きな曲を再生してください。";
	private static final String ENGLISH = "Open Spotify in your browser and play any song you like, then come back here";

	private static void checkRows(String text, int maxW, List<String> rows) {
		for (String row : rows) {
			assertTrue(WIDTH.applyAsInt(row) <= maxW, "'" + row + "' is " + WIDTH.applyAsInt(row) + " wide, room " + maxW);
		}
		assertEquals(text.replace(" ", ""), String.join("", rows).replace(" ", ""), "no letter lost");
	}

	private static void checkKinsoku(List<String> rows) {
		for (int i = 1; i < rows.size(); i++) {
			int first = rows.get(i).codePointAt(0);
			assertFalse(NOT_AT_START.indexOf(first) >= 0, "row starts with " + new String(Character.toChars(first)) + ": " + rows);
		}
		for (String row : rows) {
			int last = row.codePointBefore(row.length());
			assertFalse(NOT_AT_END.indexOf(last) >= 0, "row ends with " + new String(Character.toChars(last)) + ": " + rows);
		}
	}

	@Test
	void longJapaneseSentenceWrapsWithinTheWidth() {
		for (int room = 60; room <= 400; room += 7) {
			List<String> rows = LineBreaks.wrap(JAPANESE, room, WIDTH);
			checkRows(JAPANESE, room, rows);
			checkKinsoku(rows);
		}
		assertTrue(LineBreaks.wrap(JAPANESE, 200, WIDTH).size() > 1);
	}

	@Test
	void longChineseSentenceWrapsWithinTheWidth() {
		for (int room = 60; room <= 400; room += 7) {
			List<String> rows = LineBreaks.wrap(CHINESE, room, WIDTH);
			checkRows(CHINESE, room, rows);
			checkKinsoku(rows);
		}
	}

	@Test
	void longKoreanWordIsCutBetweenSyllables() {
		for (int room = 30; room <= 300; room += 11) {
			checkRows(KOREAN_WORD, room, LineBreaks.wrap(KOREAN_WORD, room, WIDTH));
		}
		assertEquals(List.of("한국어 단어"), LineBreaks.wrap("한국어 단어", 200, WIDTH), "a Korean line that fits stays as it is");
		// a Korean word that fits a row is not cut, only moved to the next row
		assertEquals(List.of("대한민국의", "아름다운"), LineBreaks.wrap("대한민국의 아름다운", 60, WIDTH));
	}

	@Test
	void latinWordsInsideCjkStayWhole() {
		for (int room = 80; room <= 400; room += 5) { // narrower than "（Premium…）" and even a Latin word has to be cut
			List<String> rows = LineBreaks.wrap(MIXED, room, WIDTH);
			checkRows(MIXED, room, rows);
			checkKinsoku(rows);
			String all = String.join("\n", rows);
			assertTrue(all.contains("Spotify") && all.contains("Web") && all.contains("Premium"), "Latin words whole at " + room + ": " + rows);
		}
	}

	@Test
	void smallKanaAndMarksNeverStartARow() {
		String text = "きゃっきょうしゅっちょうでっかいぃーっぁ、。きゃっとつっこんでラーメンをたべっちゃった";
		int widest = LineBreaks.pieces(text).stream().mapToInt(WIDTH::applyAsInt).max().orElse(0);
		for (int room = widest; room <= 160; room++) {
			List<String> rows = LineBreaks.wrap(text, room, WIDTH);
			checkRows(text, room, rows);
			checkKinsoku(rows);
		}
	}

	@Test
	void aRoomNarrowerThanAPieceStillStaysInside() {
		for (int room = 10; room < 40; room++) {
			checkRows("す。ゃっ！？ー", room, LineBreaks.wrap("す。ゃっ！？ー", room, WIDTH));
		}
	}

	@Test
	void aChineseRunThatDoesNotFitTheRestOfARowFillsIt() {
		fillsRowOne("在 Spotify", "或你的音乐播放器中播放一首歌，它的歌词就会自动出现。");
	}

	@Test
	void aJapaneseRunThatDoesNotFitTheRestOfARowFillsIt() {
		fillsRowOne("Spotify", "か音楽プレーヤーで曲を再生すると、歌詞が自動で表示されます。");
	}

	@Test
	void aKoreanWordThatFitsARowOfItsOwnMovesThereWhole() {
		// Korean puts spaces between words, so a word is not cut apart just to fill a row (only one wider than a row is)
		String start = "Spotify";
		String run = "또는음악플레이어에서노래를재생하면가사가자동으로나타납니다.";
		String text = start + " " + run;
		for (int room = WIDTH.applyAsInt(run); room < WIDTH.applyAsInt(text); room++) {
			assertEquals(List.of(start, run), LineBreaks.wrap(text, room, WIDTH), "room " + room);
		}
	}

	@Test
	void fullWidthAndCjkPunctuationCountEvenWithNoCjkLetters() {
		assertTrue(LineBreaks.hasCjk("Song（Live）"), "full-width brackets");
		assertTrue(LineBreaks.hasCjk("「Song」"), "corner brackets");
		assertFalse(LineBreaks.hasCjk("Song (Live)"));
	}

	@Test
	void aRunOfHiraganaOnlyOrKatakanaOnlyFillsTheRowToo() {
		fillsRowOne("Spotify", "ゆめのなかでほしをかぞえながらあるいていくよ");
		fillsRowOne("Spotify", "メロディラインハーモニーリズムビートメロディ");
	}

	@Test
	void rowsOfARunHaveNoSpacesPutIntoThem() {
		assertEquals(List.of("夜の空"), LineBreaks.wrap("夜の空", 200, WIDTH));
		assertEquals(List.of("夜の", "空 を"), LineBreaks.wrap("夜の空 を", 26, WIDTH));
	}

	@Test
	void aHalfWidthKanaKeepsItsVoicingMark() {
		assertEquals(List.of("夜ﾞ", "夜"), LineBreaks.pieces("夜ﾞ夜"));
	}

	@Test
	void aPieceWiderThanARowIsCutAsLateAsTheMarksAllow() {
		assertEquals(List.of("す。", "。。"), LineBreaks.wrap("す。。。", 20, WIDTH), "two fit a row exactly");
		assertEquals(List.of("す", "。"), LineBreaks.wrap("す。", 5, WIDTH), "no room for even one: still one at a time");
		assertEquals(List.of("夜", "Hell", "o。"), LineBreaks.wrap("夜Hello。", 30, WIDTH), "the full stop takes its letter with it");
		assertEquals(List.of("夜", "ab", "(cd"), LineBreaks.wrap("夜ab(cd", 18, WIDTH), "an opening bracket goes down with its word");
		assertEquals(List.of("夜", "$", "(c", "d"), LineBreaks.wrap("夜$(cd", 12, WIDTH), "never left at the end of a row");
		assertEquals(List.of("夜", "abc", "de"), LineBreaks.wrap("夜abcde", 18, WIDTH), "a cut may fill the row exactly");
	}

	/** The run fits a row of its own, but not what is left after {@code start}: it begins on the first row and goes on to the next. */
	private static void fillsRowOne(String start, String run) {
		String text = start + " " + run;
		int whole = WIDTH.applyAsInt(run);
		for (int room = whole; room < WIDTH.applyAsInt(text); room++) {
			List<String> rows = LineBreaks.wrap(text, room, WIDTH);
			checkRows(text, room, rows);
			checkKinsoku(rows);
			assertEquals(2, rows.size(), rows.toString());
			assertTrue(rows.get(0).startsWith(start + " "), "the run starts on the first row at " + room + ": " + rows);
			// no more room: the next row's first piece would not have fitted
			String next = LineBreaks.pieces(rows.get(1)).get(0);
			assertTrue(WIDTH.applyAsInt(rows.get(0) + next) > room, "row one is full at " + room + ": " + rows);
		}
	}

	@Test
	void englishAndOtherSpacedTextWrapsAsBefore() {
		String[] lines = {ENGLISH, "A  double  space   and a verylongunbrokenwordthatdoesnotfitanyrowatall here", "Café ñandú über straße — ça va?",
				"short", "", " leading and trailing ", "well-known state-of-the-art re-entry"};
		for (String line : lines) {
			for (int room = 20; room <= 300; room += 3) {
				assertEquals(spacesOnly(line, room), LineBreaks.wrap(line, room, WIDTH), "'" + line + "' at " + room);
			}
		}
	}

	@Test
	void pieceListsOfPlainTextAreWhole() {
		assertEquals(List.of("SKYLINE,"), LineBreaks.pieces("SKYLINE,"));
		assertEquals(List.of("well-known"), LineBreaks.pieces("well-known"));
		assertEquals(List.of("「夜", "空」、"), LineBreaks.pieces("「夜空」、"));
	}

	/** What wrapping at spaces gave before CJK was handled. */
	private static List<String> spacesOnly(String text, int maxW) {
		List<String> out = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.split(" ")) {
			String next = line.isEmpty() ? word : line + " " + word;
			if (WIDTH.applyAsInt(next) > maxW && !line.isEmpty()) {
				out.add(line.toString());
				line = new StringBuilder(word);
			} else {
				line = new StringBuilder(next);
			}
		}
		if (!line.isEmpty()) {
			out.add(line.toString());
		}
		return out;
	}
}
