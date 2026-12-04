package dev.beli.skylyrics.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.config.SkyLyricsConfig.Animation;
import dev.beli.skylyrics.config.SkyLyricsConfig.ColorMode;
import dev.beli.skylyrics.config.SkyLyricsConfig.Placement;
import dev.beli.skylyrics.config.SkyLyricsConfig.SkyEffect;
import dev.beli.skylyrics.config.Themes.Theme;
import dev.beli.skylyrics.render.LyricsFont;

class ThemesTest {
	private static Theme theme(String id) {
		return Themes.ALL.stream().filter(t -> t.id().equals(id)).findFirst().orElseThrow();
	}

	private static SkyLyricsConfig unusual() {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.enabled = false;
		cfg.placement = Placement.FLOATING;
		cfg.height = 40;
		cfg.distance = 30;
		cfg.showPrevious = false;
		cfg.syncOffsetMs = 250;
		cfg.songOffsets.put("song", 120);
		cfg.seeThroughBlocks = false;
		cfg.hideInCaves = true;
		cfg.hideWithF1 = false;
		cfg.nowPlayingHud = false;
		cfg.preferredPlayer = "spotify";
		cfg.demoMode = true;
		return cfg;
	}

	private static Map<String, Object> otherSettings(SkyLyricsConfig cfg) throws IllegalAccessException {
		Map<String, Object> out = new HashMap<>();
		for (Field f : SkyLyricsConfig.class.getDeclaredFields()) {
			if (!Modifier.isStatic(f.getModifiers()) && !Themes.LOOK.contains(f.getName())) {
				Object v = f.get(cfg);
				out.put(f.getName(), v instanceof Map<?, ?> m ? new LinkedHashMap<>(m) : v);
			}
		}
		return out;
	}

	@Test
	void applyingSetsTheLookAndNothingElse() throws IllegalAccessException {
		for (Theme theme : Themes.ALL) {
			SkyLyricsConfig cfg = unusual();
			cfg.glow = 0.35f;
			cfg.uppercase = true;
			cfg.animation = Animation.TYPEWRITER;
			Map<String, Object> before = otherSettings(cfg);
			Themes.apply(theme, cfg);
			assertTrue(Themes.sameLook(theme.preview(), cfg), theme.id());
			assertSame(theme, Themes.active(cfg), theme.id());
			assertEquals(before, otherSettings(cfg), theme.id());
		}
	}

	@Test
	void themesSetTheExpectedLooks() {
		SkyLyricsConfig neon = theme("neon").preview();
		assertTrue(Themes.sameLook(new SkyLyricsConfig(), neon));

		SkyLyricsConfig minimal = theme("minimal").preview();
		assertEquals(0.3f, minimal.glow, 1e-4f);
		assertFalse(minimal.pulse);
		assertTrue(minimal.size < 1);
		assertEquals(Animation.FADE, minimal.animation);
		assertEquals(SkyEffect.OFF, minimal.sky);

		SkyLyricsConfig karaoke = theme("karaoke").preview();
		assertTrue(karaoke.size > 1);
		assertTrue(karaoke.karaoke);
		assertEquals(Animation.RISE, karaoke.animation);

		SkyLyricsConfig retro = theme("retro").preview();
		assertFalse(retro.smoothFont);
		assertEquals(0.3f, retro.glow, 1e-4f);
		assertTrue(retro.shadow);

		SkyLyricsConfig dreamy = theme("dreamy").preview();
		assertTrue(dreamy.smoothFont && dreamy.scriptFont);
		assertEquals(SkyEffect.NEBULA, dreamy.sky);
		assertTrue(dreamy.glow > 0 && dreamy.glow <= 0.5f); // a soft glow; the default look has none

		assertEquals(ColorMode.RAINBOW, theme("rainbow").preview().colorMode);

		SkyLyricsConfig moonlit = theme("moonlit").preview();
		assertEquals(SkyLyricsConfig.Layout.WORLD, moonlit.layout);
		assertEquals(SkyEffect.MOONLIGHT, moonlit.sky);
		assertTrue(moonlit.uppercase);

		SkyLyricsConfig drift = theme("drift").preview();
		assertEquals(SkyLyricsConfig.Layout.WORLD, drift.layout);
		assertTrue(drift.worldFlow);
		assertEquals(ColorMode.ALBUM, drift.colorMode);

		SkyLyricsConfig lilac = theme("lilac").preview();
		assertTrue(lilac.worldFlow);
		assertFalse(lilac.uppercase);
		assertEquals(SkyEffect.OFF, lilac.sky);
		assertTrue(lilac.glowPick);

		SkyLyricsConfig corona = theme("corona").preview();
		assertEquals(SkyEffect.ECLIPSE, corona.sky);
		assertTrue(corona.size > 1 && corona.glow > 0);
	}

	@Test
	void minimalAndRetroNowGiveAFaintGlow() {
		// The sung word of both was hard to read against the noon sky; the faint glow (its dark halo by day) fixes it
		for (String id : new String[] {"minimal", "retro"}) {
			SkyLyricsConfig cfg = new SkyLyricsConfig();
			Themes.apply(theme(id), cfg);
			assertEquals(0.3f, cfg.glow, 1e-4f, id);
			assertSame(theme(id), Themes.active(cfg), id);
		}
	}

	@Test
	void minimalAndRetroWithoutGlowAreStillTheirLook() {
		// What 0.8.0 and 0.9.0 wrote for them (no glow): a player who picked them must not see Custom
		for (String id : new String[] {"minimal", "retro"}) {
			SkyLyricsConfig cfg = new SkyLyricsConfig();
			Themes.apply(theme(id), cfg);
			cfg.glow = 0;
			assertSame(theme(id), Themes.active(cfg), id);
			cfg.glow = 0.5f;
			assertNull(Themes.active(cfg), id);
		}
	}

	@Test
	void flowingWordsOnlyComeWithTheThemeThatAsksForThem() {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		Themes.apply(theme("drift"), cfg);
		assertTrue(cfg.worldFlow);
		Themes.apply(theme("moonlit"), cfg);
		assertFalse(cfg.worldFlow);
	}

	@Test
	void changingAnyLookSettingShowsCustom() {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		assertSame(theme("neon"), Themes.active(cfg));
		cfg.glow = 0.5f;
		assertNull(Themes.active(cfg));

		Themes.apply(theme("retro"), cfg);
		assertSame(theme("retro"), Themes.active(cfg));
		cfg.size = 1.7f;
		assertNull(Themes.active(cfg));
		cfg.size = theme("retro").preview().size;
		assertSame(theme("retro"), Themes.active(cfg));

		cfg.distance = 20;
		cfg.hideInNether = true;
		assertSame(theme("retro"), Themes.active(cfg));

		cfg.color = 0x123456;
		assertNull(Themes.active(cfg));
	}

	@Test
	void pickedGlowColourOnlyCountsWhileTheGlowHasItsOwn() {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.glowColor = 0x00FF00;
		assertSame(theme("neon"), Themes.active(cfg));
		Themes.apply(theme("lilac"), cfg);
		assertSame(theme("lilac"), Themes.active(cfg));
		cfg.glowColor = 0x00FF00;
		assertNull(Themes.active(cfg));
	}

	@Test
	void pickedColourIsIgnoredWhileTheSongPicksTheColour() {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.color = 0x7BD8FF;
		assertNull(Themes.active(cfg)); // Neon has its own fixed colour, so another one is Custom
		Themes.apply(theme("rainbow"), cfg);
		cfg.color = 0xFF7BAC;
		assertSame(theme("rainbow"), Themes.active(cfg));
	}

	@Test
	void everyThemeLooksDifferentAndFitsTheSliders() {
		for (Theme a : Themes.ALL) {
			for (Theme b : Themes.ALL) {
				assertEquals(a == b, Themes.sameLook(a.preview(), b.preview()), a.id() + " vs " + b.id());
			}
			SkyLyricsConfig c = a.preview();
			assertTrue(c.glow >= 0 && c.glow <= 1, a.id());
			assertTrue(c.opacity >= 0.2f && c.opacity <= 1, a.id());
			assertTrue(c.size >= 0.3f && c.size <= 3, a.id());
			assertTrue(c.skyStrength >= 0.1f && c.skyStrength <= 1, a.id());
		}
	}

	@Test
	void activeThemeSurvivesSavingAndLoading() {
		Gson gson = new Gson();
		for (Theme theme : Themes.ALL) {
			SkyLyricsConfig loaded = gson.fromJson(gson.toJson(theme.preview()), SkyLyricsConfig.class);
			assertSame(theme, Themes.active(loaded), theme.id());
		}
	}

	@Test
	void settingsNoThemeSetsSurviveEveryTheme() {
		java.util.List<String> themed = Themes.themed();
		for (String name : new String[] { "karaoke", "shadow", "twoTone", "toneColor" }) {
			assertFalse(themed.contains(name), name);
		}
		for (Theme theme : Themes.ALL) {
			SkyLyricsConfig cfg = new SkyLyricsConfig();
			cfg.karaoke = !cfg.karaoke;
			cfg.shadow = !cfg.shadow;
			cfg.twoTone = !cfg.twoTone;
			cfg.toneColor = 0x123456;
			Themes.apply(theme, cfg);
			assertEquals(!new SkyLyricsConfig().karaoke, cfg.karaoke, theme.id());
			assertEquals(!new SkyLyricsConfig().shadow, cfg.shadow, theme.id());
			assertEquals(!new SkyLyricsConfig().twoTone, cfg.twoTone, theme.id());
			assertEquals(0x123456, cfg.toneColor, theme.id());
		}
	}

	@Test
	void aSettingOneThemeSetsGoesBackWhenAnotherThemeDoesNotSetIt() {
		assertTrue(Themes.themed().containsAll(java.util.List.of("size", "uppercase", "worldFlow", "glowPick", "opacity", "layout")));
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		Themes.apply(theme("lilac"), cfg);
		assertTrue(cfg.worldFlow && cfg.glowPick);
		Themes.apply(theme("karaoke"), cfg);
		assertFalse(cfg.worldFlow);
		assertFalse(cfg.glowPick);
		assertEquals(new SkyLyricsConfig().glowColor, cfg.glowColor);
		assertSame(theme("karaoke"), Themes.active(cfg));
		cfg.size = 1.8f;
		Themes.apply(theme("neon"), cfg);
		assertEquals(1f, cfg.size, 0f);
		assertSame(theme("neon"), Themes.active(cfg));
	}

	@Test
	void settingsNoThemeSetsDoNotMakeTheThemeCustom() {
		for (Theme theme : Themes.ALL) {
			SkyLyricsConfig cfg = new SkyLyricsConfig();
			cfg.karaoke = false;
			cfg.shadow = !cfg.shadow;
			Themes.apply(theme, cfg);
			assertSame(theme, Themes.active(cfg), theme.id());
			cfg.glow = cfg.glow > 0.5f ? 0.1f : 0.95f;
			assertNull(Themes.active(cfg), theme.id());
		}
	}

	/** What the Font setting (Bold, Smooth, Round, Handwritten, Minecraft) sets for choice {@code i}, as the settings screen does. */
	private static void pickFont(SkyLyricsConfig cfg, int i) {
		cfg.smoothFont = i != 4;
		cfg.scriptFont = i == 3;
		cfg.roundFont = i == 2;
		if (i < 2) {
			cfg.boldFont = i == 0;
		}
	}

	/** Which Font choice the settings screen shows for these switches. */
	private static int shownFont(SkyLyricsConfig cfg) {
		return !cfg.smoothFont ? 4 : cfg.scriptFont ? 3 : cfg.roundFont ? 2 : cfg.boldFont ? 0 : 1;
	}

	@Test
	void tryingAnotherFontAndGoingBackShowsTheThemeAgain() {
		// Round, Handwritten and Minecraft leave Bold as it was: Minimal, then Bold, then Minecraft again drew Minimal's
		// letters, but the look picker said Custom (and so did Retro and Dreamy)
		for (Theme theme : Themes.ALL) {
			for (int tried = 0; tried < 5; tried++) {
				SkyLyricsConfig cfg = new SkyLyricsConfig();
				Themes.apply(theme, cfg);
				int own = shownFont(cfg);
				pickFont(cfg, tried);
				pickFont(cfg, own);
				assertSame(theme, Themes.active(cfg), theme.id() + " after trying font " + tried);
			}
		}
	}

	@Test
	void switchesThatDrawTheSameLettersAreTheSameLook() {
		for (Theme theme : Themes.ALL) {
			SkyLyricsConfig look = theme.preview();
			for (int bits = 0; bits < 16; bits++) {
				SkyLyricsConfig cfg = theme.preview();
				cfg.smoothFont = (bits & 1) != 0;
				cfg.scriptFont = (bits & 2) != 0;
				cfg.roundFont = (bits & 4) != 0;
				cfg.boldFont = (bits & 8) != 0;
				boolean sameLetters = LyricsFont.sky(cfg).equals(LyricsFont.sky(look)) && LyricsFont.world(cfg).equals(LyricsFont.world(look))
						&& LyricsFont.base(cfg).equals(LyricsFont.base(look));
				String what = theme.id() + " with font switches " + bits;
				if (sameLetters) {
					assertSame(theme, Themes.active(cfg), what);
				} else {
					assertNotSame(theme, Themes.active(cfg), what);
				}
			}
		}
	}

	@Test
	void aSettingTheThemesLayoutDoesNotDrawLeavesTheThemePicked() {
		// Only World words flow and only the Arc has Depth; the settings hide each in the other layouts. Karaoke, then World
		// with Flowing line on, then Lines again looked just like Karaoke but said Custom, with the switch out of sight
		for (Theme theme : Themes.ALL) {
			SkyLyricsConfig look = theme.preview();
			SkyLyricsConfig cfg = new SkyLyricsConfig();
			Themes.apply(theme, cfg);
			cfg.worldFlow = !look.worldFlow;
			assertEquals(look.layout == SkyLyricsConfig.Layout.WORLD ? null : theme, Themes.active(cfg), theme.id() + " flowing");
			cfg.worldFlow = look.worldFlow;
			cfg.depth = !look.depth;
			assertEquals(look.layout == SkyLyricsConfig.Layout.ARC ? null : theme, Themes.active(cfg), theme.id() + " depth");
		}
	}

	@Test
	void everyThemeStatesItsWholeFontChoice() {
		assertTrue(Themes.themed().contains("roundFont"));
		for (Theme theme : Themes.ALL) {
			SkyLyricsConfig cfg = new SkyLyricsConfig();
			cfg.roundFont = true;
			Themes.apply(theme, cfg);
			SkyLyricsConfig look = theme.preview();
			// the fields that pick the font in LyricsFont
			assertEquals(look.smoothFont, cfg.smoothFont, theme.id());
			assertEquals(look.scriptFont, cfg.scriptFont, theme.id());
			assertEquals(look.boldFont, cfg.boldFont, theme.id());
			assertEquals(look.roundFont, cfg.roundFont, theme.id());
			assertFalse(cfg.roundFont, theme.id());
		}
	}
}
