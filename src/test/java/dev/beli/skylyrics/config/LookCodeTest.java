package dev.beli.skylyrics.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.config.SkyLyricsConfig.Animation;
import dev.beli.skylyrics.config.SkyLyricsConfig.Layout;
import dev.beli.skylyrics.config.SkyLyricsConfig.SkyEffect;
import dev.beli.skylyrics.config.SkyLyricsConfig.WorldArrival;
import dev.beli.skylyrics.config.Themes.Theme;

/**
 * A look as a code to send a friend: it brings the whole look and nothing about the player, and whatever a stranger's
 * code says, the settings stay ones the settings screen could have made.
 */
class LookCodeTest {
	/**
	 * Every setting a code may hold, and what a code that leaves it out means. Written out a second time on purpose.
	 * <p>
	 * To add one here, ask first: would you mind a stranger reading it, and a stranger's code changing it? Nothing that
	 * names the player, their account, their songs or what they searched for, no updates choice, and nothing about how the
	 * game plays. A value already here must stay as it is: codes people have sent leave it out and mean this value.
	 */
	private static final Map<String, String> MAY_TRAVEL = new TreeMap<>(Map.ofEntries(
			Map.entry("layout", "WORLD"), Map.entry("arcSplitLong", "false"), Map.entry("placement", "SKY"), Map.entry("size", "1.0"),
			Map.entry("colorMode", "FIXED"), Map.entry("color", "13095156"), Map.entry("twoTone", "false"), Map.entry("toneColor", "16740039"),
			Map.entry("smoothFont", "true"), Map.entry("scriptFont", "false"), Map.entry("boldFont", "true"), Map.entry("roundFont", "false"),
			Map.entry("depth", "true"), Map.entry("shadow", "true"), Map.entry("opacity", "1.0"), Map.entry("uppercase", "false"),
			Map.entry("glow", "0.0"), Map.entry("glowPick", "false"), Map.entry("glowColor", "16748504"), Map.entry("pulse", "true"),
			Map.entry("animation", "WORDS"), Map.entry("karaoke", "true"), Map.entry("growWord", "false"),
			Map.entry("showPrevious", "true"), Map.entry("showNext", "true"),
			Map.entry("sky", "AURORA"), Map.entry("skyStrength", "0.7"), Map.entry("skyColors", "CLASSIC"), Map.entry("skySpeed", "NORMAL"),
			Map.entry("skyPulse", "false"), Map.entry("constellations", "true"), Map.entry("shootingStars", "false"), Map.entry("twinkle", "false"),
			Map.entry("worldWords", "7"), Map.entry("worldFade", "1.2"), Map.entry("worldDistance", "1.0"), Map.entry("worldTilt", "1.0"),
			Map.entry("worldRise", "1.0"), Map.entry("worldFlow", "false"), Map.entry("worldCurve", "1.0"), Map.entry("worldHold", "true"),
			Map.entry("worldNudge", "true"), Map.entry("worldArrival", "POP"), Map.entry("worldLeave", "SHRINK"), Map.entry("worldSoft", "false"),
			Map.entry("worldBig", "true"), Map.entry("worldTint", "true")));

	/** Every other setting: a code never holds it. A new setting goes here or in {@link #MAY_TRAVEL}, so that nobody forgets to choose. */
	private static final java.util.Set<String> STAYS = java.util.Set.of(
			"enabled", "direction", "lazyFollow", "viewLock", "worldClearMiddle", "worldAvoidPlayers", "worldKnock", "worldGlide",
			"worldDeath", "worldTitle", "worldSecond", "syncOffsetMs", "songOffsets", "showPlainLyrics", "showRomaji", "effects", "hat", "hatPulse",
			"crosshair", "crosshairPulse", "height", "distance", "seeThroughBlocks", "layer", "hideInMenus", "titleScreenLyrics",
			"hideWhenPaused", "hideWithF1", "hideInNether", "hideInEnd", "hideUnderwater", "hideInCaves", "showUnderground",
			"hideInMultiplayer", "nowPlayingHud", "hudOnlyOnChange", "barLyrics", "barClock", "barStats", "barPing", "barShow",
			"barPosition", "barSize", "barBackground", "barAccent", "barAccentColor", "barArt", "barSpin", "barEqualiser",
			"barProgress", "recordCard", "cardCorner", "cardLyrics", "cardLines", "preferredPlayer", "spotifyClientId", "demoMode",
			"introSeen", "keysMigrated", "libraryView", "recentSongs", "recentSearches", "updates");

	/** Every setting that is saved. */
	private static List<Field> settings() {
		List<Field> out = new ArrayList<>();
		for (Field f : SkyLyricsConfig.class.getDeclaredFields()) {
			if (!Modifier.isStatic(f.getModifiers()) && !Modifier.isTransient(f.getModifiers()) && !f.isSynthetic()) {
				out.add(f);
			}
		}
		assertTrue(out.size() > 90, "only " + out.size() + " settings found");
		return out;
	}

	/** Another value the settings screen could give {@code f} than it has in {@code cfg}. */
	private static void change(Field f, SkyLyricsConfig cfg) throws IllegalAccessException {
		Object now = f.get(cfg);
		Class<?> type = f.getType();
		if (type == boolean.class) {
			f.set(cfg, !(Boolean) now);
		} else if (type == float.class) {
			f.set(cfg, (Float) now >= 0.95f ? (Float) now - 0.15f : (Float) now + 0.05f);
		} else if (type == int.class) {
			f.set(cfg, f.getName().toLowerCase(java.util.Locale.ROOT).contains("color") ? 0x123456 : (Integer) now + 1);
		} else if (type.isEnum()) {
			Object[] all = type.getEnumConstants();
			f.set(cfg, all[(((Enum<?>) now).ordinal() + 1) % all.length]);
		} else if (type == String.class) {
			f.set(cfg, "0123456789abcdef0123456789abcdef");
		} else if (f.getName().equals("songOffsets")) {
			f.set(cfg, new LinkedHashMap<>(Map.of("nova lane - paper moon", 300)));
		} else if (f.getName().equals("recentSearches")) {
			f.set(cfg, new ArrayList<>(List.of("paper moon")));
		} else {
			throw new IllegalStateException("A setting of type " + type + " needs a way to differ: " + f.getName());
		}
	}

	private static SkyLyricsConfig everythingChanged() throws IllegalAccessException {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		for (Field f : settings()) {
			change(f, cfg);
		}
		return cfg;
	}

	private static Map<String, String> values(SkyLyricsConfig cfg, boolean travelling) throws IllegalAccessException {
		Map<String, String> out = new TreeMap<>();
		for (Field f : settings()) {
			if (MAY_TRAVEL.containsKey(f.getName()) == travelling) {
				out.put(f.getName(), String.valueOf(f.get(cfg)));
			}
		}
		return out;
	}

	private static String codeOf(String json) {
		return "SKY1:" + Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
	}

	private static String jsonOf(String code) {
		return new String(Base64.getUrlDecoder().decode(code.substring("SKY1:".length())), StandardCharsets.UTF_8);
	}

	/** What pasting {@code text} makes of a player's settings, which are all changed from the usual. */
	private static SkyLyricsConfig pasted(String text) throws IllegalAccessException {
		SkyLyricsConfig cfg = everythingChanged();
		SkyLyricsConfig look = LookCode.decode(text);
		assertNotNull(look, "not read as a code: " + text);
		LookCode.copy(look, cfg);
		return cfg;
	}

	// ---- What travels -------------------------------------------------------------------------------------------

	@Test
	void aCodeHoldsTheseSettingsAndNoOther() throws IllegalAccessException {
		assertEquals(MAY_TRAVEL.keySet(), new java.util.TreeSet<>(LookCode.names()),
				"the settings a look code holds changed. A code is sent to strangers: read MAY_TRAVEL's comment in this test before you add one");
		assertEquals(MAY_TRAVEL, values(LookCode.usual(), true), "codes already sent would turn into another look");
		assertEquals(LookCode.names().size(), new java.util.HashSet<>(LookCode.names()).size());
	}

	@Test
	void everySettingWasPutOnOneOfTheTwoLists() {
		java.util.Set<String> all = new java.util.TreeSet<>(settings().stream().map(Field::getName).toList());
		java.util.Set<String> listed = new java.util.TreeSet<>(STAYS);
		listed.addAll(MAY_TRAVEL.keySet());
		assertEquals(all, listed, "does a look code hold the new setting? Yes: LookCode's list and MAY_TRAVEL. No: STAYS");
		assertTrue(java.util.Collections.disjoint(STAYS, MAY_TRAVEL.keySet()));
	}

	@Test
	void nothingElseEverGetsIntoACode() throws IllegalAccessException {
		String usual = LookCode.encode(new SkyLyricsConfig());
		for (Field f : settings()) {
			if (!MAY_TRAVEL.containsKey(f.getName())) {
				SkyLyricsConfig cfg = new SkyLyricsConfig();
				change(f, cfg);
				assertEquals(usual, LookCode.encode(cfg), f.getName() + " is in the code: " + jsonOf(LookCode.encode(cfg)));
			}
		}
	}

	@Test
	void noTextOrListIsInACodeWhateverItIsCalled() throws NoSuchFieldException {
		// A name, an ID, a song or a search is text: a code has only switches, numbers and choices of our own
		for (String name : LookCode.names()) {
			Class<?> type = SkyLyricsConfig.class.getField(name).getType();
			assertTrue(type == boolean.class || type == int.class || type == float.class || type.isEnum(), name + " is a " + type);
		}
	}

	@Test
	void aCodeThatNamesPrivateSettingsChangesNoneOfThem() throws IllegalAccessException {
		StringBuilder json = new StringBuilder("{\"layout\":\"ARC\"");
		SkyLyricsConfig plain = new SkyLyricsConfig();
		for (Field f : settings()) {
			if (!MAY_TRAVEL.containsKey(f.getName()) && !f.getName().equals("songOffsets") && !f.getName().equals("recentSearches")) {
				Object v = f.get(plain);
				json.append(",\"").append(f.getName()).append("\":").append(v instanceof Boolean || v instanceof Number ? v : "\"" + v + "\"");
			}
		}
		Map<String, String> before = values(everythingChanged(), false);
		SkyLyricsConfig after = pasted(codeOf(json + "}"));
		assertEquals(Layout.ARC, after.layout, "the look itself is taken");
		assertEquals(before, values(after, false));

		after = pasted(codeOf("{\"layout\":\"ARC\",\"spotifyClientId\":\"ffffffffffffffffffffffffffffffff\",\"updates\":\"INSTALL\",\"recentSearches\":[\"x\"]}"));
		assertEquals(before, values(after, false));
	}

	@Test
	void everyLookSettingOfTheThemesTravels() {
		List<String> missing = new ArrayList<>(Themes.LOOK);
		missing.removeAll(LookCode.names());
		assertEquals(List.of(), missing, "a friend's paste would look different: add them to LookCode's list and to MAY_TRAVEL here");
	}

	// ---- There and back -----------------------------------------------------------------------------------------

	@Test
	void everyThemeArrivesAsThatTheme() throws IllegalAccessException {
		for (Theme theme : Themes.ALL) {
			SkyLyricsConfig sender = new SkyLyricsConfig();
			Themes.apply(theme, sender);
			SkyLyricsConfig friend = pasted(LookCode.encode(sender));
			assertSame(theme, Themes.active(friend), theme.id());
			assertTrue(LookCode.same(sender, friend), theme.id());
		}
	}

	@Test
	void everySettingArrivesAsItWas() throws IllegalAccessException, NoSuchFieldException {
		for (String name : LookCode.names()) {
			SkyLyricsConfig sender = new SkyLyricsConfig();
			change(SkyLyricsConfig.class.getField(name), sender);
			assertFalse(LookCode.same(sender, new SkyLyricsConfig()), name + " wasn't changed");
			assertEquals(values(sender, true), values(pasted(LookCode.encode(sender)), true), name);
		}
		SkyLyricsConfig all = everythingChanged();
		SkyLyricsConfig look = LookCode.decode(LookCode.encode(all));
		assertNotNull(look);
		assertEquals(values(all, true), values(look, true));
	}

	@Test
	void aCodeIsShortAndOnlyLettersAndDigits() throws IllegalAccessException {
		// A chat app reads _this_ and *this* as italics and swallows the marks: a code has none of them
		List<SkyLyricsConfig> looks = new ArrayList<>(Themes.ALL.stream().map(Theme::preview).toList());
		for (SkyLyricsConfig look : looks) {
			String code = LookCode.encode(look);
			assertTrue(code.matches("SKY1:[A-Za-z0-9]+"), code);
			assertTrue(code.length() <= 400, code.length() + " letters: " + code);
		}
		String longest = LookCode.encode(everythingChanged());
		assertTrue(longest.matches("SKY1:[A-Za-z0-9]+"), longest);
		assertTrue(longest.length() <= LookCode.MAX_CODE / 2, longest.length() + " letters");
	}

	@Test
	void aCodeSentWithTheFirstVersionStaysTheSameLook() {
		// Written out, not made here: this is what is in people's chats. {"layout":"ARC","size":1.15,"color":16033535,
		// "scriptFont":true,"glow":0.4,"animation":"FADE","sky":"NEBULA","worldArrival":"DROP"}
		SkyLyricsConfig look = LookCode.decode("SKY1:eyJsYXlvdXQiOiJBUkMiLCJzaXplIjoxLjE1LCJjb2xvciI6MTYwMzM1MzUsInNjcmlwdEZvbnQiOnRydWUsImdsb3ciOjAuNCwiYW5p"
				+ "bWF0aW9uIjoiRkFERSIsInNreSI6Ik5FQlVMQSIsIndvcmxkQXJyaXZhbCI6IkRST1AifQ");
		assertNotNull(look);
		SkyLyricsConfig same = LookCode.usual();
		same.layout = Layout.ARC;
		same.size = 1.15f;
		same.color = 0xF4A6FF;
		same.scriptFont = true;
		same.glow = 0.4f;
		same.animation = Animation.FADE;
		same.sky = SkyEffect.NEBULA;
		same.worldArrival = WorldArrival.DROP;
		assertTrue(LookCode.same(same, look));
		assertTrue(LookCode.same(LookCode.usual(), LookCode.decode("SKY1:e30")), "a code that holds nothing is the usual look");
	}

	// ---- What people paste --------------------------------------------------------------------------------------

	@Test
	void aCodeIsFoundInTheMessageItCameIn() throws IllegalAccessException {
		SkyLyricsConfig all = everythingChanged();
		for (SkyLyricsConfig look : List.of(Themes.ALL.get(1).preview(), Themes.ALL.get(4).preview(), all, new SkyLyricsConfig())) {
			String code = LookCode.encode(look);
			String body = code.substring(5);
			for (String message : List.of(code, "  " + code + "\n", "try my look: " + code + " it looks so good at night}",
					"`" + code + "`", "\"" + code + "\".", "<" + code + ">", "```\r\n" + code + "\r\n```", code + "==",
					"\u200f" + code + "\u200f", "\ufeff" + code, "\u2068" + code + "\u2069",
					"sky1:" + body, "SKY1: " + body, "SKY1: codes are fun, here: " + code, code + "\n" + LookCode.encode(Themes.ALL.get(2).preview()),
					// a chat app or mail that breaks long words into lines, with a plain, no-break or zero-width space
					"SKY1:" + body.replaceAll("(.{20})", "$1\n"), "SKY1:" + body.replaceAll("(.{31})", "$1\r\n  "),
					"SKY1:" + body.replaceAll("(.{7})", "$1\u200b"), "SKY1:" + body.replaceAll("(.{9})", "$1\u00a0"))) {
				SkyLyricsConfig read = LookCode.decode(message);
				assertNotNull(read, "no code found in: " + message);
				assertEquals(values(look, true), values(read, true), message);
			}
		}
	}

	@Test
	void whatIsNoCodeIsSaidToBeNone() {
		assertNull(LookCode.decode(null));
		for (String text : List.of("", " ", "hello", "SKY1", "SKY1:", "SKY1: ", "SKY1:hello", "SKY1:!!!!", "SKY2:e30", "e30", "{}", "SKY1:{}",
				"0123456789abcdef0123456789abcdef", "https://lrclib.net", codeOf("[]"), codeOf("[{}]"), codeOf("7"), codeOf("null"),
				codeOf("\"}\""), codeOf("{\"size\":}"), codeOf("{\"size\":{\"a\":2}}"), codeOf("size=2}"))) {
			assertNull(LookCode.decode(text), text);
		}
	}

	@Test
	void halfACodeIsNoLook() throws IllegalAccessException {
		// A chat box that stops at its longest message cuts the end off: half a look must not be taken for a whole one
		for (SkyLyricsConfig look : List.of(Themes.ALL.get(3).preview(), everythingChanged())) {
			String code = LookCode.encode(look);
			for (int end = 0; end < code.length(); end++) {
				assertNull(LookCode.decode(code.substring(0, end)), end + " of " + code.length() + " letters were read as a look");
			}
		}
	}

	// ---- What a stranger may send ------------------------------------------------------------------------------

	@Test
	void numbersNoSliderGivesAreHeldInRange() throws IllegalAccessException {
		SkyLyricsConfig cfg = pasted(codeOf("{\"size\":1e30,\"opacity\":-5,\"glow\":1e999,\"skyStrength\":\"NaN\",\"worldFade\":NaN,\"worldTilt\":-Infinity,"
				+ "\"worldWords\":2000000000,\"color\":-1,\"glowColor\":1e10,\"toneColor\":1.5,\"worldDistance\":1e-999999999,\"worldRise\":99999999999999999999999}"));
		assertEquals(3f, cfg.size);
		assertEquals(0.2f, cfg.opacity);
		assertEquals(0f, cfg.glow);
		assertEquals(0.7f, cfg.skyStrength);
		assertEquals(1.2f, cfg.worldFade);
		assertEquals(1f, cfg.worldTilt);
		assertEquals(10, cfg.worldWords);
		assertEquals(0xFFFFFF, cfg.color);
		assertEquals(0xFF8FD8, cfg.glowColor);
		assertEquals(0xFF6EC7, cfg.toneColor);
		assertEquals(0.5f, cfg.worldDistance);
		assertEquals(2f, cfg.worldRise);
	}

	@Test
	void valuesOfTheWrongKindAndNamesNobodyKnowsAreLeftOut() throws IllegalAccessException {
		SkyLyricsConfig cfg = pasted(codeOf("{\"layout\":\"SPIRAL\",\"sky\":7,\"animation\":null,\"pulse\":\"yes\",\"depth\":1,\"size\":\"big\",\"karaoke\":[],"
				+ "\"class\":\"java.lang.Runtime\",\"saveBlocked\":true,\"instance\":1,\"LOG\":0,\"\":2,\"chorus\":\"echo\",\"uppercase\":true}"));
		SkyLyricsConfig usual = LookCode.usual();
		usual.uppercase = true;
		assertEquals(values(usual, true), values(cfg, true), "only CAPITALS was a setting with a value of its kind");
		assertFalse(cfg.saveBlocked);
	}

	@Test
	void aHugePasteIsTurnedDownAtOnce() {
		String mega = "A".repeat(1_000_000);
		String deep = "{\"size\":" + "[".repeat(2900);
		String wide = "{" + "\"size\":2,".repeat(330) + "\"glow\":1}";
		assertTimeout(Duration.ofSeconds(5), () -> {
			assertNull(LookCode.decode(mega));
			assertNull(LookCode.decode("SKY1:" + mega));
			assertNull(LookCode.decode("SKY1:".repeat(200_000)));
			assertNull(LookCode.decode("SKY1:".repeat(3_000)));
			assertNull(LookCode.decode("SKY1:" + " ".repeat(16_000)));
			assertNull(LookCode.decode("SKY1:" + "A".repeat(16_000)));
			assertNull(LookCode.decode(codeOf(deep)));
			assertNull(LookCode.decode(codeOf(deep + "}")));
			LookCode.decode(codeOf(wide)); // the same name over and over: read or not, no error
		});
	}

	@Test
	void randomLettersNeverThrow() {
		java.util.Random random = new java.util.Random(393);
		String letters = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
		String code = LookCode.encode(Themes.ALL.get(4).preview());
		for (int i = 0; i < 2_000; i++) {
			StringBuilder typo = new StringBuilder(code);
			for (int n = random.nextInt(4) + 1; n > 0; n--) {
				typo.setCharAt(5 + random.nextInt(code.length() - 5), letters.charAt(random.nextInt(64)));
			}
			SkyLyricsConfig look = LookCode.decode(typo.toString());
			if (look != null) {
				assertTrue(look.size >= 0.3f && look.size <= 3 && look.opacity >= 0.2f && look.opacity <= 1 && look.sky != null, typo.toString());
			}
		}
	}
}
