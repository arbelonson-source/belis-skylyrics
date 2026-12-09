package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.InLanguage;

/**
 * The units the code puts around a number (Timing's "+0.25 s", Linger's "2.5 s", the sliders' "40%") are written as
 * each language writes them, the way Minecraft's own options screens write them there, and not glued on in English.
 */
class UnitsInLanguageTest {
	/** The languages whose Minecraft writes a space before "%": French, German and Spanish (all the regional copies too). */
	private static final Set<String> SPACE_BEFORE_PERCENT = Set.of("de_at", "de_ch", "de_de", "es_ar", "es_cl", "es_ec", "es_es",
			"es_mx", "es_uy", "es_ve", "fr_ca", "fr_fr");

	private static List<String> languages() throws IOException {
		try (Stream<Path> files = Files.list(Path.of("src/main/resources/assets/skylyrics/lang"))) {
			return files.map(f -> f.getFileName().toString().replace(".json", "")).sorted().toList();
		}
	}

	@Test
	void russianAndUkrainianWriteSecondsInTheirOwnLetters() throws IOException {
		try (InLanguage ru = InLanguage.of("ru_ru")) {
			// Like Minecraft's own Russian options ("Задержка чата: %s сек.")
			assertEquals("+0,25 сек.", SkyLyricsScreen.seconds(250));
			assertEquals("-1,50 сек.", SkyLyricsScreen.seconds(-1500));
			assertEquals("0 сек.", SkyLyricsScreen.seconds(0));
			assertEquals("2,5 сек.", SkyLyricsScreen.linger(2.5));
			// The slider asks every frame: the same number is the text made before
			assertSame(SkyLyricsScreen.seconds(250), SkyLyricsScreen.seconds(250));
		}
		try (InLanguage uk = InLanguage.of("uk_ua")) {
			assertEquals("+0,25 с", SkyLyricsScreen.seconds(250));
			assertEquals("-1,50 с", SkyLyricsScreen.seconds(-1500));
			assertEquals("0 с", SkyLyricsScreen.seconds(0));
			assertEquals("2,5 с", SkyLyricsScreen.linger(2.5));
		}
	}

	@Test
	void noCyrillicLanguageShowsALatinUnit() throws IOException {
		for (String code : List.of("ru_ru", "uk_ua")) {
			try (InLanguage game = InLanguage.of(code)) {
				for (String shown : List.of(SkyLyricsScreen.seconds(250), SkyLyricsScreen.seconds(0), SkyLyricsScreen.linger(0.8))) {
					assertFalse(shown.matches(".*[A-Za-z].*"), code + " shows \"" + shown + "\"");
				}
			}
		}
	}

	@Test
	void frenchGermanAndSpanishPutASpaceBeforePercent() throws IOException {
		List<String> codes = languages();
		assertEquals(19, codes.size(), codes.toString());
		for (String code : codes) {
			try (InLanguage game = InLanguage.of(code)) {
				String want = SPACE_BEFORE_PERCENT.contains(code) ? "40 %" : "40%";
				assertEquals(want, SkyLyricsScreen.percent(0.4), code);
				assertEquals(want.replace("40", "100"), SkyLyricsScreen.percent(1), code);
				assertEquals(want.replace("40", "0"), SkyLyricsScreen.percent(0), code);
			}
		}
	}

	@Test
	void englishReadsAsBefore() throws IOException {
		try (InLanguage en = InLanguage.of("en_us")) {
			assertEquals("+0.25 s", SkyLyricsScreen.seconds(250));
			assertEquals("-1.50 s", SkyLyricsScreen.seconds(-1500));
			assertEquals("0 s", SkyLyricsScreen.seconds(0));
			assertEquals("2.5 s", SkyLyricsScreen.linger(2.5));
			assertEquals("40%", SkyLyricsScreen.percent(0.4));
			assertEquals("1.25×", SkyLyricsScreen.times(1.25));
		}
	}

	@Test
	void theNarratorSaysEachLanguagesUnitAsAWord() throws IOException {
		try (InLanguage ru = InLanguage.of("ru_ru")) {
			assertEquals("+0,25 " + ru.says("seconds"), speak(SkyLyricsScreen.seconds(250)));
			assertEquals("2,5 " + ru.says("seconds"), speak(SkyLyricsScreen.linger(2.5)));
		}
		try (InLanguage uk = InLanguage.of("uk_ua")) {
			assertEquals("-1,50 " + uk.says("seconds"), speak(SkyLyricsScreen.seconds(-1500)));
		}
		try (InLanguage fr = InLanguage.of("fr_fr")) {
			// One space between the number and the word, not the shown space and another
			assertEquals("40 " + fr.says("percent"), speak(SkyLyricsScreen.percent(0.4)));
			assertEquals("+0,25 " + fr.says("seconds"), speak(SkyLyricsScreen.seconds(250)));
		}
		try (InLanguage en = InLanguage.of("en_us")) {
			assertEquals("40 percent", speak(SkyLyricsScreen.percent(0.4)));
			assertEquals("+0.25 seconds", speak(SkyLyricsScreen.seconds(250)));
		}
	}

	/** What the Narrator says for a slider's value, as Controls' slider asks it. */
	private static String speak(String value) {
		return Narration.speakable(value, dev.beli.skylyrics.Tr.t("percent"), dev.beli.skylyrics.Tr.t("degrees"),
				dev.beli.skylyrics.Tr.t("times"), dev.beli.skylyrics.Tr.t("seconds"));
	}
}
