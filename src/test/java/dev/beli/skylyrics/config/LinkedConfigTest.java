package dev.beli.skylyrics.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.util.SafeFile;

/**
 * Players who share one settings file between game folders (Prism or MultiMC instances) link config/skylyrics.json to it.
 * A save goes into the shared file and leaves the link a link; else every other instance stops seeing the changes.
 */
class LinkedConfigTest {
	@TempDir
	Path dir;

	/** A link at {@code link} to {@code target}; skipped where this system won't make one (Windows without the right). */
	static void link(Path link, Path target) throws IOException {
		Files.createDirectories(link.getParent());
		try {
			Files.createSymbolicLink(link, target);
		} catch (IOException | UnsupportedOperationException e) {
			Assumptions.abort("no symbolic links here: " + e);
		}
	}

	@Test
	void aSaveWritesTheSharedFileAndKeepsTheLink() throws Exception {
		Path shared = dir.resolve("shared").resolve("skylyrics.json");
		Files.createDirectories(shared.getParent());
		new SkyLyricsConfig().save(shared);
		Path mine = dir.resolve("instance").resolve("config").resolve("skylyrics.json");
		link(mine, shared);

		SkyLyricsConfig cfg = SkyLyricsConfig.load(mine, SafeFile::readText);
		cfg.syncOffsetMs = 400;
		cfg.save(mine);

		assertTrue(Files.isSymbolicLink(mine), "the link is still a link");
		assertEquals(400, SkyLyricsConfig.load(shared, SafeFile::readText).syncOffsetMs, "the shared file has the change");
	}

	@Test
	void profilesShareChangesOnlyAfterTheyLinkToTheSameSettingsFile() throws Exception {
		Path first = dir.resolve("first/config/skylyrics.json");
		Path second = dir.resolve("second/config/skylyrics.json");
		Files.createDirectories(first.getParent());
		Files.createDirectories(second.getParent());
		SkyLyricsConfig firstConfig = new SkyLyricsConfig();
		firstConfig.syncOffsetMs = 400;
		firstConfig.save(first);
		new SkyLyricsConfig().save(second);
		assertEquals(0, SkyLyricsConfig.load(second, SafeFile::readText).syncOffsetMs);

		Path shared = Files.move(first, dir.resolve("skylyrics.json"));
		Files.move(second, second.resolveSibling("skylyrics.original.json"));
		link(first, shared);
		link(second, shared);
		assertEquals(400, SkyLyricsConfig.load(second, SafeFile::readText).syncOffsetMs);

		SkyLyricsConfig updated = SkyLyricsConfig.load(second, SafeFile::readText);
		updated.syncOffsetMs = 250;
		updated.save(second);
		assertTrue(Files.isSymbolicLink(first) && Files.isSymbolicLink(second));
		assertEquals(250, SkyLyricsConfig.load(first, SafeFile::readText).syncOffsetMs);
	}

	@Test
	void aLinkGivenAsARelativePathStillReachesTheSharedFile() throws Exception {
		Path shared = dir.resolve("shared").resolve("skylyrics.json");
		Files.createDirectories(shared.getParent());
		new SkyLyricsConfig().save(shared);
		Path mine = dir.resolve("instance").resolve("config").resolve("skylyrics.json");
		link(mine, Path.of("..", "..", "shared", "skylyrics.json"));

		SkyLyricsConfig cfg = SkyLyricsConfig.load(mine, SafeFile::readText);
		cfg.glow = 0.25f;
		cfg.save(mine);

		assertTrue(Files.isSymbolicLink(mine));
		assertEquals(0.25f, SkyLyricsConfig.load(shared, SafeFile::readText).glow, 1e-6f);
	}

	/** The usual way to start sharing: link every game folder to the shared place first, then start a game. */
	@Test
	void aLinkToASharedFileNotMadeYetGetsTheFileAndStaysALink() throws Exception {
		Path shared = dir.resolve("shared").resolve("skylyrics.json");
		Files.createDirectories(shared.getParent());
		Path mine = dir.resolve("instance").resolve("config").resolve("skylyrics.json");
		link(mine, shared);

		SkyLyricsConfig cfg = SkyLyricsConfig.load(mine, SafeFile::readText);
		cfg.syncOffsetMs = 400;
		cfg.save(mine);

		assertTrue(Files.isSymbolicLink(mine), "the link is still a link");
		assertEquals(400, SkyLyricsConfig.load(shared, SafeFile::readText).syncOffsetMs, "the shared file was made with the change");
	}

	@Test
	void aRelativeLinkThroughAnotherLinkToAFileNotMadeYetGetsTheFileToo() throws Exception {
		Path shared = dir.resolve("shared").resolve("skylyrics.json");
		Files.createDirectories(shared.getParent());
		Path hop = dir.resolve("hop").resolve("skylyrics.json");
		link(hop, Path.of("..", "shared", "skylyrics.json"));
		Path mine = dir.resolve("instance").resolve("config").resolve("skylyrics.json");
		link(mine, Path.of("..", "..", "hop", "skylyrics.json"));

		SkyLyricsConfig cfg = SkyLyricsConfig.load(mine, SafeFile::readText);
		cfg.glow = 0.25f;
		cfg.save(mine);

		assertTrue(Files.isSymbolicLink(mine) && Files.isSymbolicLink(hop), "both links are still links");
		assertEquals(0.25f, SkyLyricsConfig.load(shared, SafeFile::readText).glow, 1e-6f);
	}

	/** A game killed mid-save leaves its temp file where the save makes it: next to the shared copy, not the link. */
	@Test
	void aKilledSavesTempFileNextToTheSharedCopyIsCleanedUp() throws Exception {
		Path shared = dir.resolve("shared").resolve("skylyrics.json");
		Files.createDirectories(shared.getParent());
		new SkyLyricsConfig().save(shared);
		Path mine = dir.resolve("instance").resolve("config").resolve("skylyrics.json");
		link(mine, shared);
		Path old = shared.resolveSibling("skylyrics.json.123456789.tmp");
		Path fresh = shared.resolveSibling("skylyrics.json.987654321.tmp"); // maybe another game saving right now
		Files.writeString(old, "{");
		Files.writeString(fresh, "{");
		Files.setLastModifiedTime(old, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() - 2 * dev.beli.skylyrics.util.Leftovers.AGE_MS));

		SkyLyricsConfig.load(mine, SafeFile::readText);

		assertTrue(Files.notExists(old), "the day-old temp file next to the shared copy is gone");
		assertTrue(Files.exists(fresh), "a fresh one is left alone");
		assertTrue(Files.isSymbolicLink(mine) && Files.exists(shared));
	}

	/**
	 * A hard link (two names for one file) can't be kept on save, and that is on purpose: keeping it means writing into
	 * the shared file in place, and another game reading it meanwhile, or a crash, would see a half-written file. A save
	 * swaps in a whole new file instead, so nothing ever reads half a file. This game keeps every setting in its own file
	 * now, and the other name keeps its settings whole. (A symbolic link stays shared: see above.)
	 */
	@Test
	void aHardLinkedFileKeepsEverySettingAndTheOtherNameIsNeverHalfWritten() throws Exception {
		Path shared = dir.resolve("shared").resolve("skylyrics.json");
		Files.createDirectories(shared.getParent());
		SkyLyricsConfig first = new SkyLyricsConfig();
		first.glow = 0.25f;
		first.save(shared);
		Path mine = dir.resolve("instance").resolve("config").resolve("skylyrics.json");
		Files.createDirectories(mine.getParent());
		try {
			Files.createLink(mine, shared);
		} catch (IOException | UnsupportedOperationException e) {
			Assumptions.abort("no hard links here: " + e);
		}
		String before = Files.readString(shared);

		SkyLyricsConfig cfg = SkyLyricsConfig.load(mine, SafeFile::readText);
		cfg.syncOffsetMs = 400;
		cfg.save(mine);

		SkyLyricsConfig back = SkyLyricsConfig.load(mine, SafeFile::readText);
		assertEquals(400, back.syncOffsetMs);
		assertEquals(0.25f, back.glow, 1e-6f, "the setting from before the save is kept");
		assertEquals(before, Files.readString(shared), "the other name still holds its whole file");
	}
}
