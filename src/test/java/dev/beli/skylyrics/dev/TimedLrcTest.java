package dev.beli.skylyrics.dev;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.lyrics.LrcParser;
import dev.beli.skylyrics.lyrics.Lyrics;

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
	void aZeroStepIsRefused() {
		assertThrows(IllegalArgumentException.class, () -> TimedLrc.of("x", 0, 1000));
	}

	@Test
	void onlyBarsGivePausesInsteadOfACrash() {
		// "lines |" split into no lines at all, and picking one of none divided by zero
		assertEquals("[00:00.00]%n[00:04.00]%n".formatted(), TimedLrc.of("|", 4000, 8000));
		assertEquals("[00:00.00]%n".formatted(), TimedLrc.of(" | | ", 4000, 4000));
	}

	@Test
	void theRtlCheckLinesComeOutWordForWordAtEightSecondsEach() {
		// .github/checks/rtl282.txt plays these four through "fastlines 8000": Hebrew with English and a number in the
		// middle, Hebrew with "!" typed first and "?" last, Arabic with an English word, and plain English
		String hebrew = "אני שומע את Neon Skyline בפעם ה-3 הלילה הזה ועדיין לא רוצה ללכת הביתה";
		String punct = "!שלום, עולם?";
		String arabic = "نمشي معا تحت ضوء القمر الهادئ فوق جبال Neon البعيدة في الليل";
		String english = "We keep walking home beneath the quiet glowing stars tonight";
		Lyrics lyrics = LrcParser.parseSynced(TimedLrc.of(String.join(" | ", hebrew, punct, arabic, english), 8000, 78_000));
		assertEquals(10, lyrics.lines().size());
		String[] expected = {hebrew, punct, arabic, english};
		for (int i = 0; i < 4; i++) {
			assertEquals(expected[i], lyrics.lines().get(i).text());
			assertEquals(i * 8000L, lyrics.lines().get(i).timeMs());
			assertEquals(i, lyrics.indexAt(i * 8000L + 5000) % 4);
		}
	}
}
