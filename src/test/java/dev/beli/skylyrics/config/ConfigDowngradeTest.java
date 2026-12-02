package dev.beli.skylyrics.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.beli.skylyrics.util.SafeFile;

/** A settings file from a newer version, or a damaged one: what this version keeps, what it resets, and what the next save writes back. */
class ConfigDowngradeTest {
	@TempDir
	Path dir;

	private Path file() {
		return dir.resolve("skylyrics.json");
	}

	private SkyLyricsConfig load(String text) throws Exception {
		Files.writeString(file(), text);
		return SkyLyricsConfig.load(file(), SafeFile::readText);
	}

	private JsonObject disk() throws Exception {
		return JsonParser.parseString(Files.readString(file())).getAsJsonObject();
	}

	@Test
	void aValueOfAKnownSettingFromANewerVersionComesBackWhenThisVersionSaves() throws Exception {
		SkyLyricsConfig c = load("{\"layout\":\"HOLOGRAM\",\"hat\":\"CROWN_OF_STARS\",\"glow\":0.4,\"future\":{\"a\":[1,2,{\"b\":\"x\"}]}}");
		assertEquals(new SkyLyricsConfig().layout, c.layout, "this version starts on its own default");
		assertEquals(0.4f, c.glow, 1e-6f);
		assertFalse(Files.exists(dir.resolve("skylyrics.json.bad")), "a newer version's value is no damage");
		c.syncOffsetMs = 250; // any other change
		c.save(file());
		JsonObject d = disk();
		assertEquals("HOLOGRAM", d.get("layout").getAsString());
		assertEquals("CROWN_OF_STARS", d.get("hat").getAsString());
		assertEquals("{\"a\":[1,2,{\"b\":\"x\"}]}", d.get("future").toString());
		assertEquals(250, d.get("syncOffsetMs").getAsInt());
	}

	@Test
	void aSettingThePlayerChangesHereReplacesTheNewerVersionsValue() throws Exception {
		SkyLyricsConfig c = load("{\"layout\":\"HOLOGRAM\"}");
		c.layout = SkyLyricsConfig.Layout.values()[0] == c.layout ? SkyLyricsConfig.Layout.values()[1] : SkyLyricsConfig.Layout.values()[0];
		c.save(file());
		assertEquals(c.layout.name(), disk().get("layout").getAsString());
	}

	@Test
	void everyKindOfWrongValueResetsOnlyItsOwnSettingAndTheRestSurvives() throws Exception {
		String good = "\"glow\":0.4,\"syncOffsetMs\":300,\"songOffsets\":{\"a - b\":250},\"recentSearches\":[\"x\"]";
		String[] wrong = {"\"size\":\"abc\"", "\"size\":NaN", "\"size\":1e9", "\"size\":[1]", "\"size\":{}", "\"size\":true", "\"size\":\"1e9\"",
				"\"distance\":\"\"", "\"worldWords\":1e9", "\"worldWords\":\"many\"", "\"color\":\"red\"", "\"enabled\":\"maybe\"", "\"recentSearches\":5"};
		for (String bad : wrong) {
			SkyLyricsConfig c = load("{" + bad + "," + good + "}");
			assertEquals(0.4f, c.glow, 1e-6f, bad);
			assertEquals(300, c.syncOffsetMs, bad);
			assertEquals(250, c.songOffsets.get("a - b"), bad);
			assertTrue(c.size >= 0.3f && c.size <= 3f, bad);
			assertTrue(c.distance >= 8f && c.distance <= 160f, bad);
			assertTrue(c.worldWords >= 1 && c.worldWords <= 10, bad);
		}
	}

	@Test
	void aDamagedFileIsCopiedOnceNoMatterHowOftenItIsLoaded() throws Exception {
		String text = "{\"glow\":0.4,\"size\":\"abc\"}";
		for (int i = 0; i < 4; i++) {
			load(text);
		}
		assertEquals(text, Files.readString(dir.resolve("skylyrics.json.bad")));
		assertFalse(Files.exists(dir.resolve("skylyrics.json.bad.1")), "the same bytes are not copied again");
	}

	@Test
	void copiesOfManyDifferentDamagedFilesStayAtTenAndTheFirstIsNotLostFirst() throws Exception {
		for (int i = 0; i < 25; i++) {
			load("{\"glow\":0.4,\"size\":\"abc" + i + "\"}");
			Files.setLastModifiedTime(dir.resolve(i == 0 ? "skylyrics.json.bad" : "skylyrics.json.bad." + Math.min(i, 9)), java.nio.file.attribute.FileTime.fromMillis(1_000_000L + i));
		}
		try (var list = Files.list(dir)) {
			assertEquals(10, list.filter(p -> p.getFileName().toString().startsWith("skylyrics.json.bad")).count());
		}
	}

	@Test
	void junkAndHalfWrittenFilesLoadAsDefaultsKeepACopyAndAreRepairedByTheNextSave() throws Exception {
		String[] damaged = {"{\"glow\":0.4,\"size\":2.0,\"songOffsets\":{\"a - b\":2", "\u0000\u0000\u0000\u0000", "��{{{", "{\"glow\":", "[]", "null", "42",
				"{\"glow\":0.4}}}}"};
		for (String text : damaged) {
			for (var p : dir.toFile().listFiles()) {
				Files.delete(p.toPath());
			}
			SkyLyricsConfig c = load(text);
			assertEquals(new SkyLyricsConfig().glow, c.glow, 1e-6f, text);
			assertEquals(text, Files.readString(dir.resolve("skylyrics.json.bad")), text);
			c.glow = 0.6f;
			c.save(file());
			assertEquals(0.6f, disk().get("glow").getAsFloat(), 1e-6f, text);
			assertEquals(text, Files.readString(dir.resolve("skylyrics.json.bad")), "the copy is the original: " + text);
		}
	}
}
