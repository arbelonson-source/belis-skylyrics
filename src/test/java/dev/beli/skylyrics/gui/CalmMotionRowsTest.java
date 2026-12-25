package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.config.SkyLyricsConfig.Crosshair;
import dev.beli.skylyrics.config.SkyLyricsConfig.Hat;
import dev.beli.skylyrics.config.SkyLyricsConfig.Layout;

/** With Calm motion on, the rows that only pick a motion or a flash go, so no switch looks live and does nothing. */
class CalmMotionRowsTest {
	@SuppressWarnings("unchecked")
	private static Set<String> shown(SettingsScreenHarness s) throws Exception {
		Set<String> out = new TreeSet<>();
		for (String tab : List.of("lyricsTab", "lookTab", "displayTab")) {
			Method m = SkyLyricsScreen.class.getDeclaredMethod(tab);
			m.setAccessible(true);
			for (Controls.Card card : (List<Controls.Card>) m.invoke(s.screen)) {
				for (Controls.Row row : card.rows()) {
					if (row.shown()) {
						out.add(row.label);
					}
				}
			}
		}
		return out;
	}

	private static Set<String> goneWithCalm(Layout layout) throws Exception {
		try (SettingsScreenHarness s = new SettingsScreenHarness()) {
			s.withLyricsService();
			Field f = SkyLyricsScreen.class.getDeclaredField("cfg");
			f.setAccessible(true);
			SkyLyricsConfig cfg = (SkyLyricsConfig) f.get(s.screen);
			cfg.layout = layout;
			cfg.hat = Hat.HALO;
			cfg.crosshair = Crosshair.DOT;
			cfg.barSpin = true;
			Set<String> before = shown(s);
			assertTrue(before.contains("Calm motion"));
			cfg.calmMotion = true;
			Set<String> after = shown(s);
			assertTrue(after.contains("Calm motion"), "the switch itself stays");
			assertTrue(before.containsAll(after), "and nothing new comes");
			before.removeAll(after);
			return before;
		}
	}

	@Test
	void onlyMotionAndFlashRowsGo() throws Exception {
		Set<String> everywhere = Set.of("Shooting stars", "Sky speed", "Pulse with the lyrics", "Glow with the lyrics",
				"Flash with the lyrics", "Spin like a record");
		Set<String> world = new TreeSet<>(everywhere), lines = new TreeSet<>(everywhere), arc = new TreeSet<>(everywhere);
		world.addAll(Set.of("Arrival", "Leaving", "Float up", "Hit to knock"));
		lines.addAll(Set.of("Animation", "Bigger current word", "Pulse"));
		arc.addAll(Set.of("Bigger current word", "Pulse"));
		assertEquals(world, goneWithCalm(Layout.WORLD));
		assertEquals(lines, goneWithCalm(Layout.LINES));
		assertEquals(arc, goneWithCalm(Layout.ARC));
	}
}
