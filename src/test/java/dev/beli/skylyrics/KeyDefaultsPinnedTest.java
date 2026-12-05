package dev.beli.skylyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * The two keys that start bound: settings on F6 and the song library on V. J and N (0.8.0 to 0.9.x) clashed with
 * JourneyMap, Replay Mod, Simple Voice Chat and VoxelMap. A player who already played keeps J and N, because Minecraft
 * saves every key binding, defaults included, in options.txt as key_key.skylyrics.&lt;name&gt;:key.keyboard.j under the
 * binding's name; so the names must stay the same (KeyBindingNamesTest) and only these two defaults move.
 */
class KeyDefaultsPinnedTest {
	private static String defaultOf(String name) throws IOException {
		String client = Files.readString(Path.of("src/client/java/dev/beli/skylyrics/SkyLyricsClient.java"));
		Matcher m = Pattern.compile("= key\\(\"" + name + "\", ([\\w.()]+), category\\);").matcher(client);
		assertTrue(m.find(), "key '" + name + "' is no longer registered");
		return m.group(1);
	}

	@Test
	void settingsStartsOnF6() throws IOException {
		assertEquals("InputConstants.KEY_F6", defaultOf("open_settings"));
	}

	@Test
	void libraryStartsOnV() throws IOException {
		assertEquals("InputConstants.KEY_V", defaultOf("library"));
	}

	@Test
	void keyNamesStayTheSameSoOldOptionsLinesStillApply() throws IOException {
		String client = Files.readString(Path.of("src/client/java/dev/beli/skylyrics/SkyLyricsClient.java"));
		assertTrue(client.contains("\"key.skylyrics.\" + name"));
		assertTrue(client.contains("\"key.category.skylyrics.main\""));
		assertTrue(client.contains("KeyMapping.Category.register(id(\"main\"))"));
	}
}
