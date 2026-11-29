package dev.beli.skylyrics.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class KeyMigrationTest {
	// Keys as options.txt saves them (KeyMapping.saveString); our library key's default is N, Iris's shader toggle's is K
	private static final String K = "key.keyboard.k";
	private static final String N = "key.keyboard.n";
	private static final String O = "key.keyboard.o";
	private static final String UNBOUND = "key.keyboard.unknown";

	@Test
	void movesOnceWhenSharingTheShaderKey() {
		assertTrue(KeyMigration.due(false));
		assertTrue(KeyMigration.shouldMove(false, K, N, K));
	}

	@Test
	void neverMovesAgainOnceItRan() {
		assertFalse(KeyMigration.due(true));
		assertFalse(KeyMigration.shouldMove(true, K, N, K));
	}

	@Test
	void leavesOtherKeysAlone() {
		assertFalse(KeyMigration.shouldMove(false, O, N, K));
		assertFalse(KeyMigration.shouldMove(false, N, N, N));
	}

	@Test
	void aLibraryKeyTakenOffItsKeyStaysOffWhenTheShaderToggleIsOffToo() {
		// Two unbound keys are on no key at all, so they share none: the move put the library back on N for a player who
		// had cleared both in Controls, the first time a settings file without keysMigrated was read (an update from
		// 0.6.2, or the file deleted or damaged)
		assertFalse(KeyMigration.shouldMove(false, UNBOUND, N, UNBOUND));
	}

	@Test
	void oldFileWithoutTheFlagGetsTheMoveOnce() {
		SkyLyricsConfig old = SkyLyricsConfig.parse("{\"introSeen\":true}").config();
		assertTrue(KeyMigration.due(old.keysMigrated));
		SkyLyricsConfig saved = SkyLyricsConfig.parse("{\"keysMigrated\":true}").config();
		assertFalse(KeyMigration.due(saved.keysMigrated));
	}

	@Test
	void resetAllKeepsTheFlag() {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.keysMigrated = true;
		cfg.resetToDefaults();
		assertTrue(cfg.keysMigrated);
	}
}
