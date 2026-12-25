package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.config.SkyLyricsConfig.Updates;
import dev.beli.skylyrics.update.Updater;
import dev.beli.skylyrics.util.Platform;

/**
 * The About tab's Updates card on each loader: Fabric has the Install / Tell me / Off choice; NeoForge, where the mod
 * does not look for updates, has one line saying where news of them comes from, and starts no check.
 */
class AboutUpdatesTest {
	@Test
	void theUpdatesCardOffersAChoiceOnlyWhereTheModCanLook() throws Exception {
		try (SettingsScreenHarness s = new SettingsScreenHarness()) {
			Method m = SkyLyricsScreen.class.getDeclaredMethod("aboutTab");
			m.setAccessible(true);
			@SuppressWarnings("unchecked")
			List<Controls.Card> cards = (List<Controls.Card>) m.invoke(s.screen);
			List<Controls.Row> rows = cards.stream().filter(c -> c.title().equals("Updates")).findFirst().orElseThrow().rows();
			assertEquals(List.of(Platform.UPDATES ? Controls.Segmented.class : Controls.Paragraph.class),
					rows.stream().map(Object::getClass).toList());
			assertEquals(Platform.UPDATES ? 1 : 0, cards.stream().flatMap(c -> c.rows().stream())
					.filter(r -> r instanceof Controls.Segmented).count(), "no other choice about updates on the tab");
		}
	}

	@Test
	void noCheckIsStartedWhereTheModCannotLook() {
		// Off asks nothing anywhere. The other choices are only tried on NeoForge: on Fabric they would ask GitHub
		for (Updates mode : Platform.UPDATES ? new Updates[] {Updates.OFF} : Updates.values()) {
			assertNull(Updater.start(mode, "0.9.0+1.21.11-neoforge"), "a check was started for " + mode);
		}
	}

	@Test
	void neoForgesOwnUpdateCheckIsNotAskedFor() throws IOException {
		// An updateJSONURL in the manifest would make NeoForge itself ask the network at start
		String manifest = Files.readString(Path.of("src/neoforge/resources/META-INF/neoforge.mods.toml"));
		assertEquals(false, manifest.contains("updateJSONURL"));
	}
}
