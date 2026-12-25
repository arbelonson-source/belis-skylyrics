package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.Tr;

/** Every text of the Tap to sync screen in every language, in the smallest window the game gives (320 x 240): uncut, in its place. */
class TapSyncFitTest {
	private static final int PW = IntroScreen.fit(320, 300);

	@BeforeAll
	static void readTheGameFont() throws IOException {
		TranslationFitTest.readTheGameFont();
		// Without the game's font every letter would count as one it hasn't got
		assertTrue(px("i") == 2 && px("Я") < 9 && px("א") < 9 && px("歌") == 9, "the game's font isn't read: i is " + px("i"));
	}

	private static String text(Map<String, Map<String, String>> all, String lang, String english) {
		String shown = all.get(lang).get(Tr.key(english));
		assertTrue(shown != null, lang + " has no \"" + english + "\"");
		return shown;
	}

	/** As wide as the game draws it; a letter outside its bitmap fonts (kana, Hangul, Chinese) is 8 wide and 1 apart. */
	private static int px(String text) {
		return text.codePoints().map(cp -> {
			int w = TranslationFitTest.width(Character.toString(cp));
			return w < 0 ? 9 : w;
		}).sum();
	}

	private static String joined(List<IntroScreen.Row> rows) {
		return String.join("", rows.stream().map(IntroScreen.Row::text).toList()).replaceAll("\\s", "");
	}

	@Test
	void everyLanguageFits() throws IOException {
		Map<String, Map<String, String>> all = TranslationFitTest.languages();
		List<String> wrong = new ArrayList<>();
		int measured = 0;
		for (String lang : all.keySet()) {
			for (String left : List.of("Skip this line", "Undo", "Try again")) {
				measured += button(wrong, lang, text(all, lang, left), TapSyncScreen.LEFT_W);
			}
			for (String right : List.of("Cancel", "Done")) {
				measured += button(wrong, lang, text(all, lang, right), TapSyncScreen.RIGHT_W);
			}
			// Drawn on one line over the card (TapSyncScreen.drawScreen)
			String prompt = text(all, lang, "Tap when you hear this line:");
			int w = px(prompt);
			if (w > PW - 24) {
				wrong.add(lang + " \"" + prompt + "\" " + w + " for " + (PW - 24));
			}
			// The two hints under the dots, one after the other, above the buttons
			int y = TapSyncScreen.HINTS_Y;
			for (String hint : List.of("Press Space, click, or press A on a controller", "Heard it already? An arrow key shows the next line")) {
				y = wrapped(wrong, lang, text(all, lang, hint), y, TapSyncScreen.HINTS_END) + 2;
				measured++;
			}
			for (String note : List.of("The music is paused", "Too early. Wait until you hear the line", "One tap for each line")) {
				wrapped(wrong, lang, text(all, lang, note), TapSyncScreen.HINTS_Y, TapSyncScreen.HINTS_END);
			}
			wrapped(wrong, lang, text(all, lang, "No more lines to come. Start the song over, or wait for the next one"), TapSyncScreen.WORDS_Y, TapSyncScreen.DOTS_Y);
			// How it went: the words and "Nothing was changed" under them end above the card with the line sung now
			for (String words : List.of("In time now", "This song is in time already", "The old timing is back")) {
				int under = wrapped(wrong, lang, text(all, lang, words), TapSyncScreen.WORDS_Y + 4, TapSyncScreen.HINTS_Y);
				wrapped(wrong, lang, text(all, lang, "Nothing was changed"), under + 3, TapSyncScreen.HINTS_Y);
			}
			for (String words : List.of("Those taps were too far apart to tell", "These lyrics are more than 5 seconds off. They may be for another version of the song")) {
				int under = wrapped(wrong, lang, text(all, lang, words), TapSyncScreen.WORDS_Y + 4, TapSyncScreen.HINTS_END);
				wrapped(wrong, lang, text(all, lang, "Nothing was changed"), under + 3, TapSyncScreen.HINTS_END);
			}
			for (String why : List.of("This song has too few timed lines to tap along to", "This player doesn't say how far into the song it is, so taps can't set the timing",
					"Couldn't reach the lyrics sites. Check your internet, then press Retry.")) {
				wrapped(wrong, lang, text(all, lang, why), TapSyncScreen.WORDS_Y + 4, TapSyncScreen.HINTS_END);
			}
		}
		assertTrue(measured >= 21 * 7, "only " + measured + " texts measured");
		assertEquals(List.of(), wrong);
	}

	private static int button(List<String> wrong, String lang, String label, int width) {
		int w = px(label);
		int room = IntroScreen.bw(width, PW) - 4; // the game scrolls a label wider than its button less 2 on each side
		if (w > room) {
			wrong.add(lang + " button \"" + label + "\" " + w + " for " + room);
		}
		return 1;
	}

	/** Wraps {@code words} as the screen does; returns the y under them. */
	private static int wrapped(List<String> wrong, String lang, String words, int y, int limit) {
		List<IntroScreen.Row> rows = IntroScreen.rows(List.of(words), PW - 32, y, limit, TapSyncFitTest::px);
		if (!joined(rows).equals(words.replaceAll("\\s", ""))) {
			wrong.add(lang + " cut: \"" + words + "\" from " + y + " to " + limit);
		}
		return rows.isEmpty() ? y : rows.get(rows.size() - 1).y() + 11;
	}
}
