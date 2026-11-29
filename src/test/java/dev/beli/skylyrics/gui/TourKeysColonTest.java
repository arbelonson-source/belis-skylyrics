package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.InLanguage;
import dev.beli.skylyrics.config.SkyLyricsConfig.Layout;
import dev.beli.skylyrics.config.Themes;

/** The tour's last page names the keys as "Settings: K", with the colon each language writes (French puts a space before it). */
class TourKeysColonTest {
	@Test
	void frenchPutsASpaceBeforeTheTourKeysColon() throws IOException {
		// Canadian French drops the space before ? and ! but keeps it before a colon, as Minecraft's own fr_ca does ("%s : %s")
		for (String code : List.of("fr_fr", "fr_ca")) {
			try (InLanguage fr = InLanguage.of(code)) {
				IntroPage keys = IntroScreen.content(4, false, Themes.ALL.get(0), Layout.ARC, "J", "K");
				assertEquals(List.of(fr.says("Settings") + " : J", fr.says("Song library") + " : K"), keys.keys(), code);
				assertFalse(keys.spoken().contains(fr.says("Settings") + ": "), code + " says \"" + keys.spoken() + "\"");
			}
		}
		try (InLanguage de = InLanguage.of("de_de")) {
			IntroPage keys = IntroScreen.content(4, false, Themes.ALL.get(0), Layout.ARC, "J", null);
			assertEquals(List.of(de.says("Settings") + ": J", de.says("Song library") + ": -"), keys.keys());
		}
	}

	@Test
	void englishReadsAsBefore() throws IOException {
		try (InLanguage en = InLanguage.of("en_us")) {
			IntroPage keys = IntroScreen.content(4, false, Themes.ALL.get(0), Layout.ARC, "J", "K");
			assertEquals(List.of("Settings: J", "Song library: K"), keys.keys());
		}
	}
}
