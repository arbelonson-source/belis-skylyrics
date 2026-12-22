package dev.beli.skylyrics;

import org.jspecify.annotations.Nullable;

/**
 * Whether the player's language is loaded yet. The mod starts before the loading screen, which loads the player's language
 * only at its end; until then the game's texts are its built-in English, and a pop-up made meanwhile stays in English
 * (the game draws pop-ups over the loading screen). Game thread only.
 */
final class StartLanguage {
	/** The game's language as the mod started, while it is not yet the player's; null once it is. */
	private @Nullable Object start;

	/**
	 * @param now the game's language as the mod starts
	 * @param loaded whether that is already the player's own (another mod may have loaded it early)
	 */
	StartLanguage(Object now, boolean loaded) {
		start = loaded ? null : now;
	}

	/** Whether the player's language is loaded, given the game's language {@code now}: once it changed, it stays so. */
	boolean loaded(Object now) {
		Object s = start;
		if (s == null) {
			return true;
		}
		if (now == s) {
			return false;
		}
		start = null;
		return true;
	}
}
