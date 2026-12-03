package dev.beli.skylyrics.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import dev.beli.skylyrics.util.SafeFile;

/** NaN and Infinity numbers in a hand-edited settings file. */
class ConfigOddFilesTest {
	@TempDir Path dir;

	private SkyLyricsConfig load(String text) throws Exception {
		Path f = dir.resolve("skylyrics.json");
		Files.writeString(f, text);
		return SkyLyricsConfig.load(f, SafeFile::readText);
	}

	@Test
	void aNumberThatIsNotFiniteGoesBackToTheDefault() throws Exception {
		SkyLyricsConfig c = load("{\"height\": NaN, \"distance\": Infinity, \"glow\": -Infinity, \"size\": 2.0, \"worldFade\": NaN, \"barSize\": Infinity}");
		SkyLyricsConfig d = new SkyLyricsConfig();
		assertEquals(d.height, c.height, 1e-6f);
		assertEquals(d.distance, c.distance, 1e-6f);
		assertEquals(d.glow, c.glow, 1e-6f);
		assertEquals(d.worldFade, c.worldFade, 1e-6f);
		assertEquals(d.barSize, c.barSize, 1e-6f);
		assertEquals(2.0f, c.size, 1e-6f);
	}

	/** Mutation: remove the tooBig check in SkyLyricsConfig.load and the 2 MB file is read and its values are used. */
	@Test
	void aFileFarBiggerThanSettingsIsNotReadAndStartsAsDamaged() throws Exception {
		Path f = dir.resolve("skylyrics.json");
		String pad = " ".repeat((int) SafeFile.MAX_SETTINGS_FILE + 1000);
		Files.writeString(f, "{\"size\": 2.0, \"updates\": \"OFF\"," + pad + "\"glow\": 0.5}");
		boolean[] read = {false};
		SkyLyricsConfig c = SkyLyricsConfig.load(f, p -> {
			read[0] = true;
			return SafeFile.readText(p);
		});
		assertFalse(read[0], "an oversized file is not read into memory");
		assertEquals(new SkyLyricsConfig().size, c.size, 1e-6f);
		assertEquals(SkyLyricsConfig.Updates.NOTIFY, c.updates, "a damaged file never turns on installing");
		assertTrue(Files.exists(dir.resolve("skylyrics.json.bad")), "a copy is kept");
		assertTrue(Files.exists(f), "the original stays until the next save");
	}

	/** The biggest file the game can write must stay under the limit, or a full settings file would be thrown away. */
	@Test
	void theBiggestSettingsFileTheGameWritesIsUnderTheLimit() throws Exception {
		SkyLyricsConfig w = new SkyLyricsConfig();
		for (int i = 0; i < 500; i++) {
			w.setSongOffset(new dev.beli.skylyrics.media.Track("\u4e2d".repeat(480) + i, "\u6587".repeat(480) + i, "", 0, "", "x"), 100);
		}
		Path g = dir.resolve("w.json");
		w.save(g);
		assertFalse(SafeFile.tooBig(g, SafeFile.MAX_SETTINGS_FILE), "worst case is " + Files.size(g) + " bytes");
		assertEquals(500, SkyLyricsConfig.load(g, SafeFile::readText).songOffsets.size());
	}
}
