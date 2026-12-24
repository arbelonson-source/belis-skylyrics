package dev.beli.skylyrics.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.util.SafeFile;

/**
 * A settings file that is there but can't be read (cut off, emptied, not JSON, not text, far too big) loses the player's
 * settings, but the player isn't new: no first-run tour, and no one-time library key move on top of it. Only a missing file
 * is a first run. The damaged file is still kept as skylyrics.json.bad (an empty one has nothing to keep).
 */
class DamagedFileNotFirstRunTest {
	@TempDir
	Path dir;

	private Path file() {
		return dir.resolve("skylyrics.json");
	}

	private SkyLyricsConfig load() {
		return SkyLyricsConfig.load(file(), SafeFile::readText, 3, 0);
	}

	private static void assertNotNew(SkyLyricsConfig c, String what) {
		assertTrue(c.introSeen, "the first-run tour opens again for " + what);
		assertFalse(KeyMigration.due(c.keysMigrated), "the one-time library key move runs again for " + what);
		assertEquals(SkyLyricsConfig.Updates.NOTIFY, c.updates, "a damaged file never turns on installing: " + what);
	}

	@Test
	void anEmptyOrBlankFileIsNoFirstRun() throws Exception {
		for (String text : new String[] {"", "  \n\t ", "﻿"}) {
			Files.writeString(file(), text);
			assertNotNew(load(), text.length() + " blank chars");
			assertFalse(Files.exists(dir.resolve("skylyrics.json.bad")), "an empty file has nothing to keep a copy of");
		}
	}

	@Test
	void aFileThatIsNotJsonIsNoFirstRunAndIsKept() throws Exception {
		Files.writeString(file(), "not json");
		assertNotNew(load(), "\"not json\"");
		assertTrue(Files.exists(dir.resolve("skylyrics.json.bad")), "the damaged file is kept");
	}

	@Test
	void aSaveCutShortIsNoFirstRun() throws Exception {
		Files.writeString(file(), "{\"glow\": 0.4, \"introSeen\": tr");
		assertNotNew(load(), "a cut-off save");
		assertTrue(Files.exists(dir.resolve("skylyrics.json.bad")));
	}

	@Test
	void jsonThatIsNotAnObjectIsNoFirstRun() throws Exception {
		for (String text : new String[] {"[1, 2]", "null", "7"}) {
			Files.writeString(file(), text);
			assertNotNew(load(), text);
		}
	}

	@Test
	void aFileThatIsNotTextIsNoFirstRunAndIsKept() throws Exception {
		Files.write(file(), new byte[] {'{', (byte) 0xC3, (byte) 0x28, (byte) 0xFF, '}'});
		assertNotNew(load(), "invalid UTF-8");
		assertTrue(Files.exists(dir.resolve("skylyrics.json.bad")), "the damaged file is kept");
	}

	@Test
	void aFileFarTooBigIsNoFirstRunAndIsKept() throws Exception {
		Files.writeString(file(), "{\"introSeen\": true," + " ".repeat((int) SafeFile.MAX_SETTINGS_FILE + 10) + "}");
		assertNotNew(load(), "a file far too big");
		assertTrue(Files.exists(dir.resolve("skylyrics.json.bad")), "the damaged file is kept");
	}

	@Test
	void theDefaultsSavedOverADamagedFileStayNoFirstRunAtTheNextStart() throws Exception {
		Files.writeString(file(), "not json");
		SkyLyricsConfig c = load();
		c.glow = 0.3f;
		c.save(file());
		SkyLyricsConfig next = load();
		assertEquals(0.3f, next.glow, 1e-6f);
		assertTrue(next.introSeen);
		assertFalse(KeyMigration.due(next.keysMigrated));
	}

	@Test
	void aDamagedTourOrKeyFlagCountsAsDone() throws Exception {
		Files.writeString(file(), "{\"glow\": 0.4, \"introSeen\": \"yes\", \"keysMigrated\": 3}");
		SkyLyricsConfig c = load();
		assertEquals(0.4f, c.glow, 1e-6f, "the rest of the file still reads");
		assertTrue(c.introSeen, "an unreadable tour flag opens the tour again");
		assertFalse(KeyMigration.due(c.keysMigrated), "an unreadable key flag moves the library key again");
		assertTrue(Files.exists(dir.resolve("skylyrics.json.bad")));
	}

	@Test
	void aHeldFileThatTurnsOutDamagedStaysNoFirstRun() throws Exception {
		Files.writeString(file(), "not json");
		boolean[] held = {true};
		SkyLyricsConfig c = SkyLyricsConfig.load(file(), f -> {
			if (held[0]) {
				throw new FileSystemException(f.toString(), null, "The process cannot access the file because it is being used by another process");
			}
			return Files.readString(f);
		}, 3, 0);
		var oldMain = SkyLyricsConfig.mainThread;
		SkyLyricsConfig.mainThread = Runnable::run;
		try {
			held[0] = false;
			SkyLyricsConfig.rereadSoon(c, file(), new long[] {1}).join(30_000);
		} finally {
			SkyLyricsConfig.mainThread = oldMain;
		}
		assertFalse(c.saveBlocked);
		assertTrue(c.introSeen, "the tour opens at the next start after the held file read as damaged");
		assertFalse(KeyMigration.due(c.keysMigrated));
	}

	@Test
	void aMissingFileIsStillAFirstRun() {
		SkyLyricsConfig c = load();
		assertFalse(c.introSeen);
		assertTrue(KeyMigration.due(c.keysMigrated));
		assertEquals(SkyLyricsConfig.Updates.INSTALL, c.updates);
	}

	@Test
	void aGoodFileKeepsItsOwnAnswers() throws Exception {
		// A player who closed the game during the tour last time still gets it
		Files.writeString(file(), "{\"glow\": 0.4, \"introSeen\": false, \"keysMigrated\": false}");
		SkyLyricsConfig c = load();
		assertFalse(c.introSeen);
		assertTrue(KeyMigration.due(c.keysMigrated));
	}
}
