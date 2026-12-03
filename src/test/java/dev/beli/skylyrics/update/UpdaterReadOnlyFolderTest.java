package dev.beli.skylyrics.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.config.SkyLyricsConfig.Updates;

/** A mods folder the game may not write to: the player is still told, and the old jar is untouched with nothing left beside it. */
class UpdaterReadOnlyFolderTest {
	private static final String NAME = "belis-skylyrics-0.2.0+1.21.11.jar";
	private static final String URL = "https://github.com/arbelonson-source/belis-skylyrics/releases/download/v0.2.0/" + NAME;
	private static final String LATEST = "{\"tag_name\":\"v0.2.0\",\"assets\":[{\"name\":\"" + NAME + "\",\"browser_download_url\":\"" + URL + "\"}]}";

	@TempDir
	Path game;

	@Test
	void aFolderTheGameCannotWriteToKeepsTheOldJarAndStillTellsThePlayer() throws Exception {
		Assumptions.assumeTrue(Files.getFileStore(game).supportsFileAttributeView("posix"));
		Path mods = Files.createDirectory(game.resolve("mods"));
		Path old = Files.writeString(mods.resolve("belis-skylyrics-0.1.0+1.21.11.jar"), "old");
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (ZipOutputStream out = new ZipOutputStream(bytes)) {
			out.putNextEntry(new ZipEntry("fabric.mod.json"));
			out.write("{\"id\":\"skylyrics\",\"version\":\"0.2.0+1.21.11\"}".getBytes(StandardCharsets.UTF_8));
			out.closeEntry();
		}
		Files.setPosixFilePermissions(mods, PosixFilePermissions.fromString("r-xr-xr-x"));
		try {
			Assumptions.assumeFalse(Files.isWritable(mods), "running as a user who may write anywhere");
			Updater.Notice n = Updater.look(Updates.INSTALL, () -> LATEST, new UpdaterChecksTest.Net(bytes.toByteArray()), old.toRealPath(),
					"0.1.0+1.21.11", "1.21.11", null, id -> null);
			assertNotNull(n);
			assertEquals("0.2.0", n.version());
			assertFalse(n.downloaded(), "nothing was installed, so the player is not told to restart");
			try (var files = Files.list(mods)) {
				assertEquals(List.of(old.getFileName().toString()), files.map(f -> f.getFileName().toString()).toList());
			}
			assertEquals("old", Files.readString(old));
		} finally {
			Files.setPosixFilePermissions(mods, PosixFilePermissions.fromString("rwxr-xr-x"));
		}
	}
}
