package dev.beli.skylyrics.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.media.AsRead;
import dev.beli.skylyrics.media.Track;
import dev.beli.skylyrics.util.SafeFile;

/**
 * Updating from 0.9.0: {@code upgrade/skylyrics-0.9.0.json} is a settings file as v0.9.0 writes it (its Gson, its field
 * order, {@code git show v0.9.0:src/client/java/dev/beli/skylyrics/config/SkyLyricsConfig.java}), written by hand with every
 * setting off its default (made-up songs and values). Each comes back as the same setting and survives a save; one unknown,
 * wrong-typed or out-of-range value resets only its own setting (in 0.8.0's file too); and a song's timing 0.9.0 saved is still found where this
 * version names the song otherwise (Portuguese "Clipe Oficial" videos, other scripts' dashes, "Artist【Song】" uploads).
 */
class Every090SettingTest {
	@TempDir
	Path dir;

	/** Timings are compared song by song: their keys are cleaned on load. */
	private static final Set<String> NOT_COMPARED = Set.of("songOffsets");

	/** The settings that came after 0.9.0: its file can't name them. A new setting goes here. */
	private static final Set<String> SINCE_090 = Set.of("arcSplitLong", "worldSecond");

	private static String resource(String name) throws Exception {
		try (InputStream in = Every090SettingTest.class.getResourceAsStream("/upgrade/" + name)) {
			assertNotNull(in, name);
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	private Path file() {
		return dir.resolve("skylyrics.json");
	}

	private SkyLyricsConfig load(String text) throws Exception {
		Files.writeString(file(), text);
		return SkyLyricsConfig.load(file(), SafeFile::readText);
	}

	private static JsonObject tree(SkyLyricsConfig c) {
		return new Gson().toJsonTree(c).getAsJsonObject();
	}

	private static boolean same(JsonElement was, JsonElement is) {
		if (was.isJsonPrimitive() && was.getAsJsonPrimitive().isNumber() && is != null && is.isJsonPrimitive()
				&& is.getAsJsonPrimitive().isNumber()) {
			return Math.abs(was.getAsFloat() - is.getAsFloat()) < 1e-6f;
		}
		return was.equals(is);
	}

	/** Every setting of the old file but {@code except} comes back with the same value. */
	private static void assertKept(JsonObject old, SkyLyricsConfig loaded, String except, String when) {
		JsonObject now = tree(loaded);
		for (var e : old.entrySet()) {
			if (NOT_COMPARED.contains(e.getKey()) || e.getKey().equals(except)) {
				continue;
			}
			JsonElement is = now.get(e.getKey());
			assertNotNull(is, when + ": " + e.getKey() + " is gone");
			assertTrue(same(e.getValue(), is), when + ": " + e.getKey() + " was " + e.getValue() + ", is " + is);
		}
	}

	/** The settings fields, as the reader and writer take them. */
	private static List<Field> settings() {
		List<Field> out = new ArrayList<>();
		for (Field f : SkyLyricsConfig.class.getDeclaredFields()) {
			int mods = f.getModifiers();
			if (!Modifier.isStatic(mods) && !Modifier.isTransient(mods) && !f.isSynthetic()) {
				out.add(f);
			}
		}
		return out;
	}

	private static Track spotify(String title, String artist) {
		return AsRead.linux("org.mpris.MediaPlayer2.spotify", title, artist, "Night Drive", "");
	}

	private static Track firefox(String title, String channel) {
		return AsRead.linux("org.mpris.MediaPlayer2.firefox.instance_1_42", title, channel, "", "");
	}

	@Test
	void theFileChangesEverySettingAndOnlyNamesSettings() throws Exception {
		JsonObject old = JsonParser.parseString(resource("skylyrics-0.9.0.json")).getAsJsonObject();
		JsonObject defaults = tree(new SkyLyricsConfig());
		assertTrue(defaults.keySet().containsAll(SINCE_090), "settings that came after 0.9.0: " + SINCE_090);
		List<String> had = defaults.keySet().stream().filter(k -> !SINCE_090.contains(k)).toList();
		assertEquals(had, List.copyOf(old.keySet()), "the 0.9.0 file names every setting 0.9.0 had (today's less the ones added since), in its writer's order");
		for (String key : old.keySet()) {
			assertFalse(same(defaults.get(key), old.get(key)), key + " is left at its default: it proves nothing");
		}
	}

	@Test
	void everySettingInA090FileComesBackAndSurvivesASave() throws Exception {
		String text = resource("skylyrics-0.9.0.json");
		JsonObject old = JsonParser.parseString(text).getAsJsonObject();
		var parsed = SkyLyricsConfig.parse(text);
		assertFalse(parsed.damaged(), "a file 0.9.0 wrote reads as damaged: " + parsed.badFields());

		SkyLyricsConfig c = load(text);
		assertKept(old, c, "", "loaded");
		assertFalse(Files.exists(dir.resolve("skylyrics.json.bad")), "no copy kept of a good file");
		assertTrue(c.keysMigrated, "the one-time library key move doesn't run again");
		assertTrue(c.introSeen, "the tour isn't shown again");
		assertEquals(5, c.songOffsets.size(), c.songOffsets.toString());
		assertEquals(350, c.songOffset(spotify("Midnight Signal", "Aurora Lane")));
		assertEquals(-1250, c.songOffset(spotify("Café Lights (feat. Mira Sol)", "Zoë Hart")));

		c.glow = 0.7f; // any change, so the save writes
		c.save(file());
		SkyLyricsConfig again = SkyLyricsConfig.load(file(), SafeFile::readText);
		old.addProperty("glow", 0.7f);
		assertKept(old, again, "", "after a save");
		assertEquals(5, again.songOffsets.size(), Files.readString(file()));
		assertEquals(-1250, again.songOffset(spotify("Café Lights (feat. Mira Sol)", "Zoë Hart")));
	}

	@Test
	void aTiming090SavedIsFoundWhereThisVersionNamesTheSongOtherwise() throws Exception {
		SkyLyricsConfig c = load(resource("skylyrics-0.9.0.json"));
		// 0.9.0 kept "(Clipe Oficial)" in the title; today it is video noise
		Track clipe = firefox("Rio Claro - Cidade Azul (Clipe Oficial)", "Rio Claro");
		assertEquals("Cidade Azul", clipe.title());
		assertEquals(-800, c.songOffset(clipe));
		// 0.9.0 didn't take a horizontal bar for the dash between artist and song
		Track bar = firefox("Nova Lane ― Paper Moon", "Label Channel");
		assertEquals("Nova Lane", bar.artist());
		assertEquals(450, c.songOffset(bar));
		// 0.9.0 named a Chinese upload "Artist【Song】Official MV" by its channel and whole title
		Track bracket = firefox("星河樂團【夜空之歌】Official MV", "某某音樂");
		assertEquals("星河樂團", bracket.artist());
		assertEquals(1200, c.songOffset(bracket));
		// The same video in Windows' Chrome
		Track windows = AsRead.windows("chrome.exe", "Rio Claro - Cidade Azul (Clipe Oficial)", "Rio Claro", "");
		assertEquals(-800, c.songOffset(windows));
	}

	@Test
	void aTimingChangedAfterTheUpdateStaysFoundByBothNames() throws Exception {
		SkyLyricsConfig c = load(resource("skylyrics-0.9.0.json"));
		Track clipe = firefox("Rio Claro - Cidade Azul (Clipe Oficial)", "Rio Claro");
		c.setSongOffset(clipe, -600);
		c.save(file());
		SkyLyricsConfig again = SkyLyricsConfig.load(file(), SafeFile::readText);
		assertEquals(-600, again.songOffset(firefox("Rio Claro - Cidade Azul (Clipe Oficial)", "Rio Claro")));
		assertEquals(5, again.songOffsets.size(), "no second timing for the same song: " + again.songOffsets);
	}

	/** A value no version wrote for this setting: an unknown choice, the wrong type, or far out of range. */
	private static List<Map.Entry<String, JsonElement>> badValues(Field f) {
		Class<?> t = f.getType();
		List<Map.Entry<String, JsonElement>> out = new ArrayList<>();
		if (t.isEnum()) {
			out.add(Map.entry("an unknown choice", new JsonPrimitive("FUTURE_CHOICE")));
			out.add(Map.entry("a number", new JsonPrimitive(3)));
		} else if (t == boolean.class) {
			out.add(Map.entry("a number", new JsonPrimitive(5)));
			out.add(Map.entry("a list", JsonParser.parseString("[true]")));
		} else if (t == int.class || t == float.class) {
			out.add(Map.entry("a colour written as text", new JsonPrimitive("#FF8050")));
			out.add(Map.entry("far out of range", new JsonPrimitive(1e12)));
			out.add(Map.entry("far below range", new JsonPrimitive(-1e12)));
		} else if (t == String.class) {
			out.add(Map.entry("an object", JsonParser.parseString("{\"id\":1}")));
		} else if (List.class.isAssignableFrom(t)) {
			out.add(Map.entry("text instead of a list", new JsonPrimitive("paper moon")));
		}
		return out;
	}

	/** In a file 0.9.0 wrote, and in one 0.8.0 wrote ({@link OldSettingsFileTest}'s, which lacks the settings 0.9.0 added). */
	@TestFactory
	List<DynamicTest> oneBadValueResetsOnlyItsOwnSetting() throws Exception {
		List<DynamicTest> tests = new ArrayList<>();
		for (String release : List.of("0.9.0", "0.8.0")) {
			tests.addAll(oneBadValueIn(release));
		}
		return tests;
	}

	private List<DynamicTest> oneBadValueIn(String release) throws Exception {
		String text = resource("skylyrics-" + release + ".json");
		JsonObject old = JsonParser.parseString(text).getAsJsonObject();
		JsonObject defaults = tree(new SkyLyricsConfig());
		int timings = SkyLyricsConfig.parse(text).config().songOffsets.size();
		assertTrue(timings > 0, release);
		List<DynamicTest> tests = new ArrayList<>();
		for (Field f : settings()) {
			String name = f.getName();
			if (NOT_COMPARED.contains(name)) {
				continue; // one bad timing: ConfigRepairTest
			}
			for (var bad : badValues(f)) {
				tests.add(DynamicTest.dynamicTest(release + ": " + name + " as " + bad.getKey(), () -> {
					JsonObject edited = old.deepCopy();
					edited.add(name, bad.getValue());
					SkyLyricsConfig c = load(edited.toString());
					assertKept(old, c, name, name + " = " + bad.getValue());
					assertEquals(timings, c.songOffsets.size(), "the timings stay");
					JsonElement is = tree(c).get(name);
					assertNotNull(is, name);
					if (bad.getKey().startsWith("far")) {
						assertFalse(same(bad.getValue(), is), name + " kept " + bad.getValue());
						assertTrue(!is.isJsonPrimitive() || !is.getAsJsonPrimitive().isNumber() || Float.isFinite(is.getAsFloat()), name + ": " + is);
					} else if (name.equals("updates")) {
						assertEquals("NOTIFY", is.getAsString(), "never installs on a guess");
					} else {
						assertEquals(defaults.get(name), is, name + " falls back to its default");
					}
				}));
			}
		}
		assertTrue(tests.size() > 150, release + " cases: " + tests.size());
		return tests;
	}

	@Test
	void aBadValueIsRepairedOnTheNextSaveAndTheRestStays() throws Exception {
		JsonObject old = JsonParser.parseString(resource("skylyrics-0.9.0.json")).getAsJsonObject();
		JsonObject edited = old.deepCopy();
		edited.addProperty("hat", "FUTURE_HAT");
		edited.addProperty("color", "#FF8050");
		SkyLyricsConfig c = load(edited.toString());
		assertNotEquals(SkyLyricsConfig.Hat.PROPELLER_CAP, c.hat);
		c.glow = 0.7f;
		c.save(file());
		SkyLyricsConfig again = SkyLyricsConfig.load(file(), SafeFile::readText);
		old.addProperty("glow", 0.7f);
		JsonObject disk = JsonParser.parseString(Files.readString(file())).getAsJsonObject();
		assertTrue(disk.get("color").getAsJsonPrimitive().isNumber(), "the colour is a number again: " + disk.get("color"));
		assertEquals("FUTURE_HAT", disk.get("hat").getAsString(), "a choice a newer version may know is kept for it");
		for (String key : old.keySet()) {
			if (!key.equals("hat") && !key.equals("color") && !NOT_COMPARED.contains(key)) {
				assertTrue(same(old.get(key), tree(again).get(key)), key);
			}
		}
	}
}
