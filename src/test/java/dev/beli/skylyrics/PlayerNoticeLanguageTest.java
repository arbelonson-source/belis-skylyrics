package dev.beli.skylyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.Test;

/**
 * The "can't read your music player" pop-up waits for the player's language. It comes after ten seconds of failed reads,
 * and the mod starts reading before the loading screen, which loads the language only at its end: on a slow start the
 * pop-up came up over the loading screen in English for every player, and it comes only once. The update news already
 * waited the same way.
 */
class PlayerNoticeLanguageTest {
	/** A due failure that counts how often it was taken. */
	private static BooleanSupplier due(AtomicInteger taken) {
		return () -> {
			taken.incrementAndGet();
			return true;
		};
	}

	@Test
	void aDueNoticeIsKeptBackWhileTheLanguageLoadsAndComesAfter() {
		AtomicInteger taken = new AtomicInteger();
		assertFalse(SkyLyricsClient.playerNoticeDue(false, due(taken)), "no pop-up while the game is still in its start English");
		assertEquals(0, taken.get(), "the notice is not used up meanwhile: it comes only once, so it would be lost");
		assertTrue(SkyLyricsClient.playerNoticeDue(true, due(taken)), "it comes once the language is loaded");
		assertEquals(1, taken.get());
	}

	@Test
	void nothingDueShowsNothing() {
		assertFalse(SkyLyricsClient.playerNoticeDue(true, () -> false));
	}

	@Test
	void theLanguageCountsAsLoadedOnceItChangedFromTheStartOne() {
		Object startEnglish = new Object();
		Object players = new Object();
		StartLanguage language = new StartLanguage(startEnglish, false);
		assertFalse(language.loaded(startEnglish), "still the game's start English: the loading screen is up");
		assertTrue(language.loaded(players), "the loading screen loaded the player's language");
		assertTrue(language.loaded(startEnglish), "once loaded it stays loaded, even if the same object came back");
	}

	@Test
	void aLanguageAlreadyThePlayersAtStartIsLoaded() {
		Object players = new Object();
		assertTrue(new StartLanguage(players, true).loaded(players));
	}
}
