package dev.beli.skylyrics;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Minecraft saves a key in options.txt under the binding's name, so renaming one loses the player's key on update.
 * These are the names v0.8.0 registered; they stay.
 */
class KeyBindingNamesTest {
	private static final List<String> V080_NAMES = List.of("library", "lock_view", "lyrics_early", "lyrics_late", "next",
			"now_playing", "open_settings", "play_pause", "previous", "toggle");

	@Test
	void everyKeyNameOfV080IsStillRegistered() throws IOException {
		String client = Files.readString(Path.of("src/client/java/dev/beli/skylyrics/SkyLyricsClient.java"));
		assertTrue(client.contains("\"key.skylyrics.\" + name"), "key() no longer builds key.skylyrics.<name>");
		for (String name : V080_NAMES) {
			assertTrue(client.contains("= key(\"" + name + "\","), "key binding '" + name + "' is no longer registered");
		}
	}

	@Test
	void everyKeyNameOfV080HasAnEnglishLabel() throws IOException {
		String en = Files.readString(Path.of("src/main/resources/assets/skylyrics/lang/en_us.json"));
		for (String name : V080_NAMES) {
			assertTrue(en.contains("\"key.skylyrics." + name + "\":"), "no English label for key.skylyrics." + name);
		}
	}
}
