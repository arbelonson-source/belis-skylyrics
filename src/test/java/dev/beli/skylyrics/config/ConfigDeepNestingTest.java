package dev.beli.skylyrics.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.util.SafeFile;

/**
 * A settings file nested tens of thousands of lists deep (damaged, or made to break things) is a damaged file, or a
 * damaged setting. On Minecraft 1.21.1 to 1.21.10, whose Gson reads any depth but writes an element out by recursion,
 * the error text for it was a StackOverflowError: the game crashed at every start, or could no longer save its settings.
 * Newer Gson refuses such a file as a whole, which reads as damaged too.
 */
class ConfigDeepNestingTest {
	private static final String DEEP = "[".repeat(20_000) + "]".repeat(20_000);

	@Test
	void aDeeplyNestedOnOffValueGivesTheDefaultInsteadOfCrashing() {
		SkyLyricsConfig.Parsed p = SkyLyricsConfig.parse("{\"enabled\": " + DEEP + ", \"glow\": 0.4}");
		assertEquals(new SkyLyricsConfig().enabled, p.config().enabled);
		assertTrue(p.damaged());
	}

	@Test
	void aFileThatIsOneDeepListIsDamagedInsteadOfCrashing() {
		assertTrue(SkyLyricsConfig.parse(DEEP).unreadable());
	}

	@Test
	void savingOverADeeplyNestedFileStillWritesTheSettings(@TempDir Path dir) throws Exception {
		Path file = dir.resolve("skylyrics.json");
		SkyLyricsConfig c = SkyLyricsConfig.load(file, SafeFile::readText, 1, 0);
		Files.writeString(file, DEEP); // replaced after the load (another program, a damaged disk)
		c.glow = 0.4f;
		c.save(file);
		assertEquals(0.4f, SkyLyricsConfig.parse(Files.readString(file)).config().glow, 1e-6f);
	}

	/**
	 * A setting this version doesn't know (as from a newer version) nested thousands deep: the old Gson loads the file and
	 * keeps that value for the save, whose writing it out was a StackOverflowError, so no setting was ever saved again.
	 */
	@Test
	void aDeeplyNestedSettingThisVersionDoesntKnowDoesntStopSaving(@TempDir Path dir) throws Exception {
		Path file = dir.resolve("skylyrics.json");
		Files.writeString(file, "{\"glow\": 0.25, \"fromLater\": " + DEEP + "}");
		SkyLyricsConfig c = SkyLyricsConfig.load(file, SafeFile::readText, 1, 0);
		c.syncOffsetMs = 300;
		c.save(file);
		SkyLyricsConfig back = SkyLyricsConfig.parse(Files.readString(file)).config();
		assertEquals(300, back.syncOffsetMs, "the change is saved");
		assertEquals(c.glow, back.glow, 1e-6f, "what the file's other settings gave is kept (newer Gson refuses the whole file)");
	}

	@Test
	void aNewerVersionsSettingNestedAFewDeepIsStillKept(@TempDir Path dir) throws Exception {
		Path file = dir.resolve("skylyrics.json");
		String later = "{\"a\":[1,{\"b\":[2,[3]]}],\"c\":\"d\"}";
		Files.writeString(file, "{\"glow\": 0.25, \"fromLater\": " + later + "}");
		SkyLyricsConfig c = SkyLyricsConfig.load(file, SafeFile::readText, 1, 0);
		c.syncOffsetMs = 300;
		c.save(file);
		var saved = com.google.gson.JsonParser.parseString(Files.readString(file)).getAsJsonObject();
		assertEquals(com.google.gson.JsonParser.parseString(later), saved.get("fromLater"));
		assertEquals(300, saved.get("syncOffsetMs").getAsInt());
	}

	@Test
	void nestingIsCountedALevelAtATime() {
		assertFalse(SkyLyricsConfig.nestedDeeperThan(com.google.gson.JsonParser.parseString("5"), 0));
		assertFalse(SkyLyricsConfig.nestedDeeperThan(com.google.gson.JsonParser.parseString("[]"), 1));
		assertTrue(SkyLyricsConfig.nestedDeeperThan(com.google.gson.JsonParser.parseString("[]"), 0));
		assertFalse(SkyLyricsConfig.nestedDeeperThan(com.google.gson.JsonParser.parseString("[1,{\"a\":[]}]"), 3));
		assertTrue(SkyLyricsConfig.nestedDeeperThan(com.google.gson.JsonParser.parseString("[1,{\"a\":[]}]"), 2));
		String deep = "[".repeat(SkyLyricsConfig.MAX_NESTING) + "]".repeat(SkyLyricsConfig.MAX_NESTING);
		assertFalse(SkyLyricsConfig.nestedDeeperThan(com.google.gson.JsonParser.parseString(deep), SkyLyricsConfig.MAX_NESTING));
	}
}
