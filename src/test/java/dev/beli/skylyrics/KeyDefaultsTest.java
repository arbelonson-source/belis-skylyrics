package dev.beli.skylyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * A default key of ours must never land on a key vanilla Minecraft already uses. The vanilla set below is read from
 * the Options class of the 1.21 and 26.x client jars (names of InputConstants.KEY_* so it holds across the
 * different numbering of the versions). Changing one of our defaults is the owner's call; this only stops a default
 * that clashes with vanilla.
 */
class KeyDefaultsTest {
	private static final Set<String> VANILLA = Set.of("KEY_W", "KEY_A", "KEY_S", "KEY_D", "KEY_SPACE", "KEY_LSHIFT",
			"KEY_LCONTROL", "KEY_E", "KEY_F", "KEY_Q", "KEY_T", "KEY_TAB", "KEY_SLASH", "KEY_O", "KEY_P", "KEY_L",
			"KEY_G", "KEY_C", "KEY_X", "KEY_F1", "KEY_F2", "KEY_F3", "KEY_F4", "KEY_F5", "KEY_F11", "KEY_1", "KEY_2",
			"KEY_3", "KEY_4", "KEY_5", "KEY_6", "KEY_7", "KEY_8", "KEY_9", "KEY_ESCAPE", "KEY_ENTER");

	/**
	 * Plain keys other popular mods use by default, from the jars of 60 mods for 1.21.11 (Q84, 2026-12-02): J and N
	 * (JourneyMap, Replay Mod, Simple Voice Chat, VoxelMap), B U Z Y ] (Xaero's Minimap and World Map, Emotecraft), M
	 * (Xaero, Litematica, VoxelMap), K O R (Iris), H (VoxelMap, MiniHUD), C (Ok Zoomer, MiniHUD, Item Scroller), I
	 * (Item Scroller), P (Inventory Sorting).
	 */
	private static final Set<String> OTHER_MODS = Set.of("KEY_J", "KEY_N", "KEY_B", "KEY_U", "KEY_Z", "KEY_Y", "KEY_M",
			"KEY_K", "KEY_O", "KEY_R", "KEY_H", "KEY_C", "KEY_I", "KEY_P", "KEY_X", "KEY_RIGHTBRACKET");

	private static final Pattern KEY_LINE = Pattern.compile("(\\w+) = key\\(\"(\\w+)\", ([\\w.()]+), category\\);");

	private static List<String[]> defaults() throws IOException {
		String client = Files.readString(Path.of("src/client/java/dev/beli/skylyrics/SkyLyricsClient.java"));
		Matcher m = KEY_LINE.matcher(client);
		List<String[]> found = new ArrayList<>();
		while (m.find()) {
			found.add(new String[] {m.group(2), m.group(3)});
		}
		return found;
	}

	@Test
	void everyKeyBindingIsFound() throws IOException {
		assertEquals(11, defaults().size(), "a key binding was added or removed: update this test and the clash table");
	}

	@Test
	void noDefaultKeyIsAVanillaKey() throws IOException {
		for (String[] d : defaults()) {
			String constant = d[1].substring(d[1].lastIndexOf('.') + 1);
			assertFalse(VANILLA.contains(constant), "default of key '" + d[0] + "' is " + constant + ", a vanilla key");
		}
	}

	@Test
	void noDefaultKeyIsAPlainKeyOfAPopularMod() throws IOException {
		for (String[] d : defaults()) {
			String constant = d[1].substring(d[1].lastIndexOf('.') + 1);
			assertFalse(OTHER_MODS.contains(constant), "default of key '" + d[0] + "' is " + constant + ", a key popular mods use");
		}
	}

	@Test
	void defaultsAreEitherUnboundOrALetterOrAFreeFunctionKey() throws IOException {
		for (String[] d : defaults()) {
			boolean unbound = d[1].equals("InputConstants.UNKNOWN.getValue()");
			boolean letter = d[1].matches("InputConstants\\.KEY_[A-Z]");
			boolean functionKey = d[1].matches("InputConstants\\.KEY_F(6|7|8|9|10|12)");
			assertTrue(unbound || letter || functionKey, "default of key '" + d[0] + "' is " + d[1] + ": not unbound, not a letter and not a free function key");
		}
	}
}
