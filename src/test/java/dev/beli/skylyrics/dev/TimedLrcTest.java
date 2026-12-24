package dev.beli.skylyrics.dev;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class TimedLrcTest {
	@Test
	void linesComeEveryStepInTurn() {
		String lrc = TimedLrc.of("a | b", 250, 1000);
		assertEquals("[00:00.00]a%n[00:00.25]b%n[00:00.50]a%n[00:00.75]b%n".formatted(), lrc);
	}

	@Test
	void theUsualFourSecondsKeepWholeSecondStamps() {
		String lrc = TimedLrc.of("x", 4000, 70000);
		assertEquals("[01:04.00]x", lrc.lines().toList().get(16));
	}

	@Test
	void aTranslatedLineIsTwoLinesOnOneStamp() {
		assertEquals("[00:00.00]a b%n[00:00.00]x y%n[00:04.00]c%n".formatted(), TimedLrc.sameStamp("a b / x y | c", 4000, 8000));
		dev.beli.skylyrics.lyrics.Lyrics lyrics = dev.beli.skylyrics.lyrics.LrcParser.parseSynced(TimedLrc.sameStamp("a b / x y | c", 4000, 8000));
		assertEquals("a b / x y", lyrics.get(0).text());
		assertEquals("a b", lyrics.get(0).sungText());
	}

	@Test
	void aZeroStepIsRefused() {
		assertThrows(IllegalArgumentException.class, () -> TimedLrc.of("x", 0, 1000));
	}

	@Test
	void onlyBarsGivePausesInsteadOfACrash() {
		// "lines |" split into no lines at all, and picking one of none divided by zero
		assertEquals("[00:00.00]%n[00:04.00]%n".formatted(), TimedLrc.of("|", 4000, 8000));
		assertEquals("[00:00.00]%n".formatted(), TimedLrc.of(" | | ", 4000, 4000));
	}
}
