package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;

import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.gui.SkyLyricsScreen;

/** The top bar steps down under the "Game Paused" text the game draws when F3 + Esc pauses without a menu. */
class PauseBarTest {
	@Test
	void onlyAPauseWithoutItsMenuCounts() throws Exception {
		assertTrue(NowPlayingHud.menuLessPause(pauseScreen(false)));
		// The pause menu draws its title lower (y 40) among its buttons, clear of the bar
		assertFalse(NowPlayingHud.menuLessPause(pauseScreen(true)));
		assertFalse(NowPlayingHud.menuLessPause(null));
		assertFalse(NowPlayingHud.menuLessPause(make(ChatScreen.class)));
		assertFalse(NowPlayingHud.menuLessPause(make(DeathScreen.class)));
		assertFalse(NowPlayingHud.menuLessPause(make(SkyLyricsScreen.class)));
	}

	@Test
	void theBarStartsUnderTheTextOnlyWhileItShows() {
		// The text spans y 10 to 19; the bar keeps 3 units below it
		assertEquals(22f, TopBarLayout.pauseClear(true));
		assertEquals(0f, TopBarLayout.pauseClear(false));
		assertTrue(TopBarLayout.pauseClear(true) >= 10 + 9);
	}

	private static PauseScreen pauseScreen(boolean menu) throws Exception {
		PauseScreen screen = make(PauseScreen.class);
		Field f = PauseScreen.class.getDeclaredField("showPauseMenu");
		f.setAccessible(true);
		f.setBoolean(screen, menu);
		return screen;
	}

	/** A screen made without its constructor, which needs a running game. */
	private static <T> T make(Class<T> type) throws Exception {
		Class<?> unsafe = Class.forName("sun.misc.Unsafe");
		Field f = unsafe.getDeclaredField("theUnsafe");
		f.setAccessible(true);
		return type.cast(unsafe.getMethod("allocateInstance", Class.class).invoke(f.get(null), type));
	}
}
