package dev.beli.skylyrics.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.util.SafeFile;

/**
 * A settings file edited by hand with a comma left before a closing brace (a line taken out, or one added at the end):
 * Gson reads comments and single quotes but stops at that comma, so every setting went back to its default.
 */
class ConfigTrailingCommaTest {
	@TempDir
	Path dir;

	@Test
	void aCommaBeforeTheLastBraceKeepsEverySetting() {
		SkyLyricsConfig.Parsed p = SkyLyricsConfig.parse("{\n  \"glow\": 0.4,\n  \"size\": 2.0,\n}\n");
		assertFalse(p.damaged());
		assertEquals(0.4f, p.config().glow, 1e-6f);
		assertEquals(2f, p.config().size, 1e-6f);
	}

	@Test
	void aCommaBeforeACommentAndTheBraceToo() {
		SkyLyricsConfig.Parsed p = SkyLyricsConfig.parse("{\"glow\": 0.4, // mine\n /* and */ # done\n}");
		assertFalse(p.damaged());
		assertEquals(0.4f, p.config().glow, 1e-6f);
	}

	@Test
	void aCommaInsideTheSongTimingsToo() {
		SkyLyricsConfig.Parsed p = SkyLyricsConfig.parse("{\"songOffsets\": {\"a - b\": 300,}, \"glow\": 0.4,}");
		assertFalse(p.damaged());
		assertEquals(300, p.config().songOffsets.get("a - b"));
		assertEquals(0.4f, p.config().glow, 1e-6f);
	}

	@Test
	void textInQuotesIsLeftAsItIs() {
		SkyLyricsConfig.Parsed p = SkyLyricsConfig.parse("{\"preferredPlayer\": \"a,}\", \"spotifyClientId\": 'b\\',}', \"glow\": 0.4,}");
		assertFalse(p.damaged());
		assertEquals("a,}", p.config().preferredPlayer);
		assertEquals("b',}", p.config().spotifyClientId);
		assertEquals(0.4f, p.config().glow, 1e-6f);
	}

	@Test
	void aFileThatStillIsntJsonIsStillDamaged() {
		assertTrue(SkyLyricsConfig.parse("{\"glow\": 0.4,").unreadable());
		assertTrue(SkyLyricsConfig.parse("{\"glow\": 0.4,,}").unreadable());
		assertTrue(SkyLyricsConfig.parse("[1,]").unreadable());
		assertNull(SkyLyricsConfig.withoutTrailingCommas("{\"glow\": 0.4}"));
	}

	@Test
	void aHandEditedFileLoadsWithoutABadCopyAndTheNextSaveIsCleanJson() throws Exception {
		Path file = dir.resolve("skylyrics.json");
		Files.writeString(file, "{\n  \"glow\": 0.4,\n  \"layout\": \"LINES\",\n}\n");
		SkyLyricsConfig cfg = SkyLyricsConfig.load(file, SafeFile::readText, 1, 0);
		assertEquals(0.4f, cfg.glow, 1e-6f);
		assertEquals(SkyLyricsConfig.Layout.LINES, cfg.layout);
		assertFalse(Files.exists(dir.resolve("skylyrics.json.bad")), "nothing was damaged");

		cfg.syncOffsetMs = 300;
		cfg.save(file);
		String saved = Files.readString(file);
		assertNull(SkyLyricsConfig.withoutTrailingCommas(saved), "the save writes plain JSON");
		SkyLyricsConfig back = SkyLyricsConfig.parse(saved).config();
		assertEquals(0.4f, back.glow, 1e-6f);
		assertEquals(SkyLyricsConfig.Layout.LINES, back.layout);
		assertEquals(300, back.syncOffsetMs);
	}

	/** Edited by hand while the game runs: the game's next save keeps the edit, as it keeps another game's changes. */
	@Test
	void anEditMadeWhileTheGameRunsIsKeptByItsNextSave() throws Exception {
		Path file = dir.resolve("skylyrics.json");
		new SkyLyricsConfig().save(file);
		SkyLyricsConfig cfg = SkyLyricsConfig.load(file, SafeFile::readText, 1, 0);
		Files.writeString(file, Files.readString(file).replace("\"glow\": 0.0,", "\"glow\": 0.4,").replaceFirst("\\n}\\s*$", ",\n}\n"));
		assertTrue(SkyLyricsConfig.withoutTrailingCommas(Files.readString(file)) != null, "the edit left a comma before the brace");

		cfg.syncOffsetMs = 300;
		cfg.save(file);

		SkyLyricsConfig back = SkyLyricsConfig.parse(Files.readString(file)).config();
		assertEquals(0.4f, back.glow, 1e-6f, "the hand edit is kept");
		assertEquals(300, back.syncOffsetMs);
		assertEquals(0.4f, cfg.glow, 1e-6f, "and the game now uses it too");
	}
}
