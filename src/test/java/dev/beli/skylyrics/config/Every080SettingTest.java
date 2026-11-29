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
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.util.SafeFile;

/**
 * Updating from 0.8.0 and going back, for every setting at once: a settings file written by v0.8.0's own writer ({@link
 * Config080#toJson}) with every setting off its default, each choice of every list (Layout, Animation, Sky, Hat...) one by
 * one, and each look of Pick a look as v0.8.0 set it. Each comes back with the same value and meaning in this version, and
 * after this version saved, v0.8.0 reads it all back again without resetting anything.
 */
class Every080SettingTest {
	@TempDir
	Path dir;

	private Path file() {
		return dir.resolve("skylyrics.json");
	}

	private static String resource(String name) throws Exception {
		try (InputStream in = Every080SettingTest.class.getResourceAsStream("/upgrade/" + name)) {
			assertNotNull(in, name);
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	/** The settings fields of a settings class, as its reader and writer take them. */
	private static List<Field> settings(Class<?> type) {
		List<Field> out = new ArrayList<>();
		for (Field f : type.getDeclaredFields()) {
			int mods = f.getModifiers();
			if (!Modifier.isStatic(mods) && !Modifier.isTransient(mods) && !f.isSynthetic()) {
				f.setAccessible(true);
				out.add(f);
			}
		}
		return out;
	}

	/** Every setting off its 0.8.0 default, each to a value v0.8.0's settings screen could set (on its sliders' steps). */
	static Config080 everyOff() throws Exception {
		Config080 c = new Config080();
		c.placement = Config080.Placement.FLOATING;
		c.direction = Config080.Direction.EAST;
		c.layout = Config080.Layout.ARC;
		c.worldWords = 4;
		c.worldFade = 3.4f;
		c.worldDistance = 1.6f;
		c.worldTilt = 0.35f;
		c.worldRise = 1.8f;
		c.worldCurve = 0.4f;
		c.worldArrival = Config080.WorldArrival.TYPE;
		c.worldLeave = Config080.WorldLeave.DISSOLVE;
		c.animation = Config080.Animation.SLIDE;
		c.syncOffsetMs = -2750;
		c.setSongOffset("Midnight Signal", "Aurora Lane", -400);
		c.setSongOffset("Love Me", "Nova Ray", 1450);
		c.colorMode = Config080.ColorMode.EACH_LINE;
		c.color = 0x3FA9F5;
		c.glow = 0.85f;
		c.glowColor = 0x00E5FF;
		c.toneColor = 0xFFC94D;
		c.opacity = 0.55f;
		c.effects = Config080.Effects.LIGHT;
		c.sky = Config080.SkyEffect.COMET;
		c.skyStrength = 0.15f;
		c.skyColors = Config080.SkyColors.LYRICS;
		c.skySpeed = Config080.SkySpeed.FAST;
		c.hat = Config080.Hat.FLOWER_CROWN;
		c.crosshair = Config080.Crosshair.DIAMOND;
		c.size = 2.4f;
		c.height = -5f;
		c.distance = 150f;
		c.layer = Config080.Layer.SCREEN;
		c.barShow = Config080.BarShow.LYRICS_OUT_OF_VIEW;
		c.barPosition = Config080.BarPosition.BOTTOM;
		c.barSize = 1.35f;
		c.barBackground = 0.25f;
		c.barAccent = Config080.BarAccent.LYRICS;
		c.barAccentColor = 0x22CC88;
		c.cardCorner = Config080.CardCorner.TOP_LEFT;
		c.cardLines = 3;
		c.preferredPlayer = "vlc";
		c.spotifyClientId = "0123456789abcdef0123456789abcdef";
		c.libraryView = Config080.LibraryView.SHELF;
		c.recentSearches = new ArrayList<>(List.of("night drive", "Zoë"));
		c.updates = Config080.Updates.OFF;
		Config080 d = new Config080();
		for (Field f : settings(Config080.class)) {
			if (f.getType() == boolean.class) {
				f.setBoolean(c, !f.getBoolean(d)); // every switch the other way
			}
			assertFalse(Objects.equals(f.get(d), f.get(c)), f.getName() + " is still at its default: give it a value here");
		}
		return c;
	}

	/** Whether today's settings hold the same value as v0.8.0's, setting by setting (a list's choice by its name). */
	private static void assertSame080(Config080 old, SkyLyricsConfig now, String when) throws Exception {
		for (Field f : settings(Config080.class)) {
			Field today = SkyLyricsConfig.class.getField(f.getName());
			Object was = f.get(old), is = today.get(now);
			if (was instanceof Enum<?> e) {
				assertEquals(e.name(), ((Enum<?>) is).name(), when + ": " + f.getName());
			} else if (was instanceof Float x) {
				assertEquals(x, (Float) is, 1e-6f, when + ": " + f.getName());
			} else {
				assertEquals(was, is, when + ": " + f.getName());
			}
		}
	}

	/** The same, both v0.8.0's. */
	private static void assertSame080(Config080 a, Config080 b, String when) throws Exception {
		for (Field f : settings(Config080.class)) {
			Object x = f.get(a), y = f.get(b);
			if (x instanceof Float fx) {
				assertEquals(fx, (Float) y, 1e-6f, when + ": " + f.getName());
			} else {
				assertEquals(x, y, when + ": " + f.getName());
			}
		}
	}

	private SkyLyricsConfig open() {
		return SkyLyricsConfig.load(file(), SafeFile::readText);
	}

	/** What v0.8.0 makes of the file on disk now; it must not reset any setting (or keep a .bad copy). */
	private Config080 in080() throws Exception {
		Config080.Parsed parsed = Config080.parse(Files.readString(file()));
		assertFalse(parsed.damaged(), "v0.8.0 would reset settings: " + parsed.describe());
		return parsed.config();
	}

	@Test
	void every080SettingOffItsDefaultComesBackAndStaysFor080() throws Exception {
		Config080 old = everyOff();
		Files.writeString(file(), old.toJson());
		SkyLyricsConfig c = open();
		assertSame080(old, c, "after the update");
		assertFalse(Files.exists(dir.resolve("skylyrics.json.bad")), "no setting was unreadable");
		assertFalse(c.keysMigrated, "the one-time library key move still gets its run");

		c.keysMigrated = true; // what the first start saves
		c.save(file());
		assertSame080(old, open(), "after this version saved");
		assertSame080(old, in080(), "back in 0.8.0");
	}

	@Test
	void everyChoiceOfEveryListMeansTheSameAfterTheUpdateAndBackIn080() throws Exception {
		int choices = 0;
		for (Field f : settings(Config080.class)) {
			if (!f.getType().isEnum()) {
				continue;
			}
			Field today = SkyLyricsConfig.class.getField(f.getName());
			List<String> now = Arrays.stream(today.getType().getEnumConstants()).map(k -> ((Enum<?>) k).name()).toList();
			for (Object k : f.getType().getEnumConstants()) {
				String name = ((Enum<?>) k).name();
				assertTrue(now.contains(name), f.getName() + ": 0.8.0's " + name + " is gone or renamed");
				Config080 old = new Config080();
				f.set(old, k);
				Files.writeString(file(), old.toJson());
				SkyLyricsConfig c = open();
				assertEquals(name, ((Enum<?>) today.get(c)).name(), f.getName());
				c.save(file());
				assertEquals(k, f.get(in080()), f.getName() + " back in 0.8.0");
				choices++;
			}
		}
		assertEquals(92, choices, "the 92 choices of v0.8.0's 20 lists were each tried");
	}

	@Test
	void aChoiceOrSettingAddedAfter080OnlyLeaves080ThatOneSettingAtItsDefault() throws Exception {
		Config080 old = everyOff();
		JsonObject json = JsonParser.parseString(old.toJson()).getAsJsonObject();
		// A sky, a hat and a layout 0.8.0 never had, and settings of new kinds
		json.addProperty("sky", "SOME_NEW_SKY");
		json.addProperty("hat", "SOME_NEW_HAT");
		json.addProperty("layout", "SOME_NEW_LAYOUT");
		JsonObject group = new JsonObject();
		group.addProperty("strength", 0.4);
		json.add("someNewGroup", group);
		JsonArray list = new JsonArray();
		list.add("a");
		json.add("someNewList", list);
		json.addProperty("someNewSwitch", true);
		Files.writeString(file(), json.toString());
		Config080 back = in080();
		Config080 d = new Config080();
		assertEquals(d.sky, back.sky);
		assertEquals(d.hat, back.hat);
		assertEquals(d.layout, back.layout);
		back.sky = old.sky;
		back.hat = old.hat;
		back.layout = old.layout;
		assertSame080(old, back, "every other setting");
	}

	@Test
	void aLookPickedIn080StillShowsAsThatLook() throws Exception {
		// Each look's 23 look settings as v0.8.0's Pick a look set them: its defaults with the look's own values
		JsonObject looks = JsonParser.parseString(resource("themes-0.8.0.json")).getAsJsonObject();
		assertEquals(Themes.ALL.size(), looks.size());
		for (var look : looks.entrySet()) {
			assertEquals(Themes.LOOK.size(), look.getValue().getAsJsonObject().size(), look.getKey());
			JsonObject json = JsonParser.parseString(resource("skylyrics-0.8.0.json")).getAsJsonObject();
			look.getValue().getAsJsonObject().entrySet().forEach(e -> json.add(e.getKey(), e.getValue()));
			Files.writeString(file(), json.toString());
			Themes.Theme shown = Themes.active(open());
			assertNotNull(shown, look.getKey() + " picked in 0.8.0 shows as Custom");
			assertEquals(look.getKey(), shown.id());
		}
		assertNotEquals(0, looks.size());
	}
}
