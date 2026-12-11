package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import net.minecraft.client.StringSplitter;
import org.junit.jupiter.api.Test;

/** The wrapping the settings' descriptions and statuses use, with Japanese and Chinese in them and without. */
class WrapLinesCjkTest {
	/** Every character 6 across, but the CJK ones 5.7: a fraction, as the game's unicode letters can be. */
	private static final StringSplitter SPLITTER = new StringSplitter((cp, style) -> cp > 0x2E80 ? 5.7f : 6f);

	@Test
	void textWithNoCjkIsWrappedByTheGameSoALongWordIsStillCut() {
		assertEquals(List.of("abcde", "fghij"), Ui.wrapLines(SPLITTER, "abcdefghij", 30));
	}

	@Test
	void aNewLineInCjkTextStartsANewRow() {
		assertEquals(List.of("夜", "空"), Ui.wrapLines(SPLITTER, "夜\n空", 100));
	}

	@Test
	void aRowIsNeverWiderThanTheRoomByAFraction() {
		assertEquals(List.of("夜", "空"), Ui.wrapLines(SPLITTER, "夜空", 11));
		assertEquals(List.of("夜空"), Ui.wrapLines(SPLITTER, "夜空", 12));
	}

	@Test
	void aMarkThatMayNotStartARowTakesTheLetterBeforeItAlong() {
		for (String mark : new String[] {"。", "、", "，", "．", "」", "』", "）", "】", "！", "？"}) {
			assertEquals(List.of("夜", "空" + mark), Ui.wrapLines(SPLITTER, "夜空" + mark, 12), mark);
		}
	}
}
