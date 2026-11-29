package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.config.SkyLyricsConfig.Layout;
import dev.beli.skylyrics.config.Themes;

/**
 * The tour closed some other way than its own buttons: Minecraft closes the open screen as the game stops, so a game quit
 * halfway through the tour calls its {@code removed()}. And what the Narrator says as a page shows.
 */
class IntroLeaveTest {
	private final List<SkyLyricsConfig> saved = new ArrayList<>();
	private Consumer<SkyLyricsConfig> oldSave;
	private SkyLyricsConfig cfg;
	private IntroScreen tour;

	/** A tour made without its constructor (that needs a running game), on settings of its own that are never written. */
	@BeforeEach
	void tour() throws Exception {
		oldSave = IntroScreen.save;
		IntroScreen.save = saved::add;
		cfg = new SkyLyricsConfig();
		Class<?> unsafe = Class.forName("sun.misc.Unsafe");
		Field theUnsafe = unsafe.getDeclaredField("theUnsafe");
		theUnsafe.setAccessible(true);
		tour = (IntroScreen) unsafe.getMethod("allocateInstance", Class.class).invoke(theUnsafe.get(null), IntroScreen.class);
		set(IntroScreen.class, "cfg", cfg);
		set(IntroScreen.class, "theme", IntroScreen.startLook(cfg));
		set(IntroScreen.class, "fault", new ScreenFault("the tour", () -> { }));
		set(Screen.class, "title", Component.literal("Beli's SkyLyrics"));
	}

	@AfterEach
	void putBack() {
		IntroScreen.save = oldSave;
	}

	private void set(Class<?> owner, String field, Object value) throws ReflectiveOperationException {
		Field f = owner.getDeclaredField(field);
		f.setAccessible(true);
		f.set(tour, value);
	}

	@Test
	void aLookAndLayoutPickedBeforeTheGameClosesAreKeptAndTheTourShowsAgain() {
		Themes.Theme look = Themes.ALL.get(IntroScreen.stepLook(IntroScreen.startLook(cfg), 1));
		tour.pickTheme(1);
		assertSame(look, Themes.active(cfg), "the look picked");
		tour.pickLayout(Layout.LINES);
		assertEquals(List.of(), saved, "nothing is written while the tour is still open");
		tour.removed(); // the game closing
		assertEquals(1, saved.size(), "what was picked in the tour is written once");
		assertSame(cfg, saved.get(0));
		assertEquals(Layout.LINES, cfg.layout);
		assertFalse(cfg.introSeen, "not finished, so the tour opens again at the next start");
		tour.removed();
		assertEquals(1, saved.size(), "nothing new to write the second time");
	}

	@Test
	void aTourClosedWithNothingPickedWritesNothing() {
		tour.removed();
		assertEquals(List.of(), saved);
	}

	@Test
	void theFirstPageSaysTheModsNameOnce() {
		set(0);
		String said = tour.getNarrationMessage().getString();
		assertTrue(said.startsWith("Beli's SkyLyrics, Page 1 of 5, The lyrics of the song"), said);
		assertEquals(said.indexOf("Beli's SkyLyrics"), said.lastIndexOf("Beli's SkyLyrics"), "said twice: " + said);
		// the other pages still give the screen's name, then the page's heading and where it is in the tour
		set(4);
		String keys = tour.getNarrationMessage().getString();
		assertTrue(keys.startsWith("Beli's SkyLyrics, You're all set, Page 5 of 5, "), keys);
	}

	private void set(int page) {
		try {
			set(IntroScreen.class, "page", page);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}
}
