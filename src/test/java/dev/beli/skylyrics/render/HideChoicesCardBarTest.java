package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;

import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.gui.LibraryScreen;
import dev.beli.skylyrics.gui.SkyLyricsScreen;

/**
 * Hide in menus and Hide when paused hide the top bar and the Record card as they hide the lyrics. The two draw only
 * when the answer of {@link Visibility#hiddenByChoice} is no (their {@code want}), then fade in and out by it
 * ({@link TopBarLayout#fade}), so what is asked here is what they show and what they hide.
 */
class HideChoicesCardBarTest {
	private static SkyLyricsConfig config(boolean inMenus, boolean whenPaused) {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.hideInMenus = inMenus;
		cfg.hideWhenPaused = whenPaused;
		return cfg;
	}

	@Test
	void withHideInMenusOnTheCardAndTheBarGoWhenChatOrAMenuIsOpen() throws Exception {
		SkyLyricsConfig cfg = config(true, false);
		assertTrue(Visibility.hiddenByChoice(cfg, make(ChatScreen.class), true), "chat");
		assertTrue(Visibility.hiddenByChoice(cfg, pauseScreen(true), true), "the pause menu");
		assertTrue(Visibility.hiddenByChoice(cfg, make(LibraryScreen.class), true), "the song library, a menu for the lyrics too");
	}

	@Test
	void withHideInMenusOffTheyStayUnderAMenu() throws Exception {
		SkyLyricsConfig cfg = config(false, false);
		assertFalse(Visibility.hiddenByChoice(cfg, make(ChatScreen.class), true));
		assertFalse(Visibility.hiddenByChoice(cfg, pauseScreen(true), true));
		assertFalse(Visibility.hiddenByChoice(cfg, make(LibraryScreen.class), true));
	}

	@Test
	void hideInMenusKeepsThemForNoScreenFThreeEscTheDeathScreenAndOurSettings() throws Exception {
		SkyLyricsConfig cfg = config(true, false);
		assertFalse(Visibility.hiddenByChoice(cfg, null, true), "no screen");
		// F3 + Esc: "Game Paused" with no menu, and the world in full view
		assertFalse(Visibility.hiddenByChoice(cfg, pauseScreen(false), true), "F3 + Esc");
		assertFalse(Visibility.hiddenByChoice(cfg, make(DeathScreen.class), true), "the death screen");
		// The settings' live preview shows the bar and the card as the lyrics
		assertFalse(Visibility.hiddenByChoice(cfg, make(SkyLyricsScreen.class), true), "the mod's settings");
	}

	@Test
	void withHideWhenPausedOnTheyGoWhenTheMusicIsPaused() throws Exception {
		SkyLyricsConfig cfg = config(false, true);
		assertTrue(Visibility.hiddenByChoice(cfg, null, false), "music paused");
		assertFalse(Visibility.hiddenByChoice(cfg, null, true), "music playing");
		// The game's own pause (F3 + Esc, or the pause menu) is not the music's
		assertFalse(Visibility.hiddenByChoice(cfg, pauseScreen(false), true));
		assertFalse(Visibility.hiddenByChoice(cfg, pauseScreen(true), true));
	}

	@Test
	void withHideWhenPausedOffTheyStayWhenTheMusicIsPaused() {
		assertFalse(Visibility.hiddenByChoice(config(false, false), null, false));
	}

	@Test
	void eachOfTheTwoActsAlone() throws Exception {
		assertFalse(Visibility.hiddenByChoice(config(true, false), null, false), "Hide in menus does not mind the music");
		assertFalse(Visibility.hiddenByChoice(config(false, true), make(ChatScreen.class), true), "Hide when paused does not mind a menu");
	}

	@Test
	void theyFadeOutAndBackInInsteadOfVanishingInOneFrame() {
		long frame = 16_000_000L;
		float alpha = TopBarLayout.fade(1, false, frame, frame);
		assertTrue(alpha > 0 && alpha < 1, "one frame of hiding takes them partway: " + alpha);
		assertTrue(TopBarLayout.fade(alpha, true, frame, frame) > alpha, "and showing again brings them back from there");
	}

	private static PauseScreen pauseScreen(boolean menu) throws Exception {
		PauseScreen screen = make(PauseScreen.class);
		Field f = PauseScreen.class.getDeclaredField("showPauseMenu");
		f.setAccessible(true);
		f.setBoolean(screen, menu);
		return screen;
	}

	/** A screen made without its constructor, which needs a running game. */
	private static <T extends Screen> T make(Class<T> type) throws Exception {
		Class<?> unsafe = Class.forName("sun.misc.Unsafe");
		Field f = unsafe.getDeclaredField("theUnsafe");
		f.setAccessible(true);
		return type.cast(unsafe.getMethod("allocateInstance", Class.class).invoke(f.get(null), type));
	}
}
