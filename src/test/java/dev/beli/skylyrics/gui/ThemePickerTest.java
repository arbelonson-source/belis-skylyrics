package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.KeyEvent;

import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.config.Themes;
import dev.beli.skylyrics.config.Themes.Theme;

class ThemePickerTest {
	private static final List<Theme> ALL = Themes.ALL;

	private static SkyLyricsConfig custom() {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		Themes.apply(ALL.get(0), cfg);
		cfg.size = 3.21f; // no theme uses this
		assertNull(Themes.active(cfg));
		return cfg;
	}

	private static SkyLyricsConfig on(int i) {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		Themes.apply(ALL.get(i), cfg);
		assertSame(ALL.get(i), Themes.active(cfg));
		return cfg;
	}

	@Test
	void customRightGoesToFirst() {
		assertSame(ALL.get(0), assertDoesNotThrow(() -> ThemePicker.step(custom(), true)));
	}

	@Test
	void customLeftGoesToLast() {
		assertSame(ALL.get(ALL.size() - 1), assertDoesNotThrow(() -> ThemePicker.step(custom(), false)));
	}

	@Test
	void realThemeMovesByOneAndWraps() {
		assertSame(ALL.get(2), ThemePicker.step(on(1), true));
		assertSame(ALL.get(0), ThemePicker.step(on(1), false));
		assertSame(ALL.get(0), ThemePicker.step(on(ALL.size() - 1), true));
		assertSame(ALL.get(ALL.size() - 1), ThemePicker.step(on(0), false));
	}

	@Test
	void theSearchFindsTheLookPickerByAnyLooksName() {
		ThemePicker picker = new ThemePicker(new SkyLyricsConfig());
		// what the settings search looks through for this row: its words as shown, then in English
		String text = picker.searchText() + " " + picker.englishSearchText();
		assertTrue(SettingsSearch.matches(text, "dreamy"), "Dreamy");
		for (Theme theme : ALL) {
			assertTrue(SettingsSearch.matches(text, theme.name().get()), theme.name().get());
		}
		assertTrue(SettingsSearch.matches(text, "look"), "its own name still finds it");
	}

	@Test
	void theNarratorSaysTheLooksNameAndPlaceOrCustom() {
		SkyLyricsConfig cfg = on(1);
		String said = new ThemePicker(cfg).narration();
		assertTrue(said.contains(ALL.get(1).name().get()), said);
		assertTrue(said.contains("2") && said.contains(String.valueOf(ALL.size())), said);
		cfg.size = 3.21f;
		assertTrue(new ThemePicker(cfg).narration().contains("Custom"));
	}

	@Test
	void arrowKeysPickEachLookInTurnAndNothingElseDoes() {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		ThemePicker picker = new ThemePicker(cfg);
		Themes.apply(ALL.get(0), cfg);
		for (int i = 1; i < ALL.size(); i++) {
			assertTrue(picker.key(new KeyEvent(InputConstants.KEY_RIGHT, 0, 0)));
			assertSame(ALL.get(i), Themes.active(cfg), "look " + i);
		}
		assertFalse(picker.key(new KeyEvent(InputConstants.KEY_UP, 0, 0)));
	}

	@Test
	void pickingALookAgainBringsEveryValueBackAfterAnEdit() throws ReflectiveOperationException {
		for (Theme theme : ALL) {
			SkyLyricsConfig cfg = new SkyLyricsConfig();
			Themes.apply(theme, cfg);
			cfg.glow = 0.123f;
			cfg.opacity = 0.31f;
			cfg.sky = cfg.sky == SkyLyricsConfig.SkyEffect.AURORA ? SkyLyricsConfig.SkyEffect.OFF : SkyLyricsConfig.SkyEffect.AURORA;
			assertNull(Themes.active(cfg), theme.id());
			Themes.apply(theme, cfg);
			assertSame(theme, Themes.active(cfg), theme.id());
			SkyLyricsConfig want = theme.preview();
			for (String name : Themes.themed()) {
				var f = SkyLyricsConfig.class.getField(name);
				assertEquals(f.get(want), f.get(cfg), theme.id() + " " + name);
			}
		}
	}
}
