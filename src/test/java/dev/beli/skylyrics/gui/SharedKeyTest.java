package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

import org.junit.jupiter.api.Test;

/** The settings' key rows (Open settings, J, and the song library's N) say when another control is on the same key. */
class SharedKeyTest {
	/** A stand-in for a KeyMapping: an action and the key it is on. */
	private record Binding(String action, String key) {
	}

	private static final Binding OPEN = new Binding("Open settings", "J");
	private static final Binding LIBRARY = new Binding("Open song library", "N");
	private static final List<Binding> ALL = List.of(new Binding("Jump", "Space"), OPEN, new Binding("Open Map", "J"),
			new Binding("Advancements", "L"), LIBRARY);

	private static String shown(Binding ours, List<Binding> all) {
		return SharedKey.shown(ours.key(), SharedKey.others(ours, all, (a, b) -> Objects.equals(a.key(), b.key()), Binding::action));
	}

	@Test
	void aKeyAnotherControlAlsoUsesSaysSo() {
		assertEquals("J, also used by Open Map", shown(OPEN, ALL));
	}

	@Test
	void everyOtherControlOnTheKeyIsNamed() {
		List<Binding> all = List.of(OPEN, new Binding("Open Map", "J"), new Binding("Emote", "J"));
		assertEquals("J, also used by Open Map, Emote", shown(OPEN, all));
	}

	@Test
	void aKeyOfItsOwnIsJustItsName() {
		assertEquals("N", shown(LIBRARY, ALL));
		// The binding itself is in the game's list too, and is not "another" control
		assertEquals("J", shown(OPEN, List.of(OPEN)));
	}

	/** The screen itself asks Minecraft's own test, as its Controls screen does, for both key rows. */
	@Test
	void theKeyRowsUseIt() throws IOException {
		String screen = Files.readString(Path.of("src/client/java/dev/beli/skylyrics/gui/SkyLyricsScreen.java"), StandardCharsets.UTF_8);
		assertTrue(screen.contains("KeyMapping::same"), "SkyLyricsScreen should find shared keys with KeyMapping.same");
		assertTrue(screen.contains("keyShown(mod.openSettingsKey())"), "the Open settings row should show a shared key");
		assertTrue(screen.contains("keyShown(mod.libraryKey())"), "the Song library row should show a shared key");
	}
}
