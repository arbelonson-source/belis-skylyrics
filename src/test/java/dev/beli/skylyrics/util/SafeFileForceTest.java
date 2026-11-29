package dev.beli.skylyrics.util;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Forcing a finished file, and a folder's names, onto the disk (the updater does it before and after its jar swap). */
class SafeFileForceTest {
	@TempDir
	Path dir;

	@Test
	void forcingAFileKeepsItsBytesAndAMissingFileIsAnErrorNotANewFile() throws Exception {
		byte[] bytes = new byte[200_000];
		for (int i = 0; i < bytes.length; i++) {
			bytes[i] = (byte) (i * 31);
		}
		Path file = Files.write(dir.resolve("a.jar.1.part"), bytes);
		SafeFile.force(file);
		assertArrayEquals(bytes, Files.readAllBytes(file));
		Path missing = dir.resolve("missing.part");
		assertThrows(IOException.class, () -> SafeFile.force(missing));
		assertFalse(Files.exists(missing), "forcing never makes a file");
	}

	@Test
	void forcingAFolderWorksOnLinuxAndMacAndNeverThrows() {
		boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
		boolean done = SafeFile.forceFolder(dir);
		if (!windows) {
			assertTrue(done, "Linux and macOS can force a folder's names");
		}
		assertFalse(SafeFile.forceFolder(dir.resolve("missing")));
	}
}
