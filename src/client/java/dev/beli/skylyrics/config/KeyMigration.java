package dev.beli.skylyrics.config;

/** The decisions of the one-time library key move (see {@code SkyLyricsClient.moveOffShaderToggle}). */
public final class KeyMigration {
	/** How options.txt saves a binding that is on no key (Escape on it in Controls), on every Minecraft version. */
	static final String UNBOUND = "key.keyboard.unknown";

	private KeyMigration() {
	}

	/** The move runs only when it hasn't run before. */
	public static boolean due(boolean alreadyMigrated) {
		return !alreadyMigrated;
	}

	/**
	 * Move our key to its default only on the first run, when it is on the shader toggle's key and isn't the default.
	 * Keys are as options.txt saves them ({@code key.keyboard.k}). Two bindings on no key share none: a player who took
	 * both off their keys keeps ours off.
	 */
	public static boolean shouldMove(boolean alreadyMigrated, String ourKey, String defaultKey, String shaderToggleKey) {
		return due(alreadyMigrated) && !ourKey.equals(UNBOUND) && ourKey.equals(shaderToggleKey) && !ourKey.equals(defaultKey);
	}
}
