package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.KeyEvent;

import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.config.SkyLyricsConfig;

/**
 * Left and Right while typing in the song library's search do nothing (the box has no caret to move). They used to go on
 * to the game, whose own arrow navigation (1.21.1 to 1.21.11) walked the tab bar kept for a controller mod, the screen's
 * only child: the second arrow switched the library to Liked songs and stopped the typing, as it did in the settings.
 */
class LibraryArrowTabTest {
	private Object before;

	/** Made-up settings in place of the player's file (the library reads its view from them). */
	@org.junit.jupiter.api.BeforeEach
	void settingsInstead() throws Exception {
		java.lang.reflect.Field instance = SkyLyricsConfig.class.getDeclaredField("instance");
		instance.setAccessible(true);
		before = instance.get(null);
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		java.lang.reflect.Field blocked = SkyLyricsConfig.class.getDeclaredField("saveBlocked");
		blocked.setAccessible(true);
		blocked.setBoolean(cfg, true);
		cfg.libraryView = SkyLyricsConfig.LibraryView.GRID;
		instance.set(null, cfg);
	}

	@org.junit.jupiter.api.AfterEach
	void settingsBack() throws Exception {
		java.lang.reflect.Field instance = SkyLyricsConfig.class.getDeclaredField("instance");
		instance.setAccessible(true);
		instance.set(null, before);
	}

	@Test
	void leftAndRightWhileTypingAQueryKeepTheSearch() throws Exception {
		try (ControllerNavigationTest.Shelves lib = new ControllerNavigationTest.Shelves()) {
			lib.set("section", LibraryScreen.Section.SEARCH);
			lib.set("typing", true);
			lib.set("query", "lan");
			for (int key : new int[] {InputConstants.KEY_RIGHT, InputConstants.KEY_LEFT}) {
				for (int i = 0; i < 3; i++) {
					lib.screen.keyPressed(new KeyEvent(key, 0, 0));
					lib.screen.keyReleased(new KeyEvent(key, 0, 0));
					String which = (key == InputConstants.KEY_RIGHT ? "Right" : "Left") + " press " + (i + 1);
					assertEquals(LibraryScreen.Section.SEARCH, lib.get("section"), which + " left the search");
					assertTrue((boolean) lib.get("typing"), which + " stopped the typing");
					assertEquals("lan", lib.get("query"), which);
				}
			}
			assertEquals(List.of(), lib.errors());
		}
	}

	@Test
	void leftAndRightWhileTypingWithNothingFoundKeepTheSearch() throws Exception {
		// No songs and no recent searches to walk to: the arrows reached the game the same way
		try (ControllerNavigationTest.Shelves lib = new ControllerNavigationTest.Shelves()) {
			lib.set("section", LibraryScreen.Section.SEARCH);
			lib.set("typing", true);
			lib.set("query", "zzzzqq");
			for (int i = 0; i < 3; i++) {
				lib.screen.keyPressed(new KeyEvent(InputConstants.KEY_RIGHT, 0, 0));
				assertEquals(LibraryScreen.Section.SEARCH, lib.get("section"), "Right press " + (i + 1) + " left the search");
				assertTrue((boolean) lib.get("typing"));
			}
			assertEquals(List.of(), lib.errors());
		}
	}
}
