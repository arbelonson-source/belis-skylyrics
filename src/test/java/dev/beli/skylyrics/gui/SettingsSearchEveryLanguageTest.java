package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.InLanguage;

/**
 * The settings search in every language the mod has: for every row of every tab, as the real screen builds them in
 * that language, typing the row's whole name finds it, and Enter puts the keyboard on it (or on another row of the same
 * name, which is listed). The name is also typed the ways a keyboard may write it: in capitals, without accents, with
 * Hebrew niqqud, in full-width letters (a Japanese or Chinese keyboard) and in half-width katakana.
 */
class SettingsSearchEveryLanguageTest {
	private static final Path LANG = Path.of("src/main/resources/assets/skylyrics/lang");
	private static final String[] TABS = {"lyricsTab", "lookTab", "musicTab", "displayTab", "aboutTab"};

	private record Found(int tab, Controls.Card card, Controls.Row row) {
		String where() {
			return "tab " + tab + " / " + card.title() + " / '" + row.label + "'";
		}
	}

	private static List<String> languages() throws Exception {
		try (Stream<Path> l = Files.list(LANG)) {
			return l.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".json"))
					.map(n -> n.substring(0, n.length() - ".json".length())).sorted().toList();
		}
	}

	/** Every row of the five tabs, built as the screen builds them in the language set now, and put on the screen. */
	private static List<Found> everyRow(SettingsScreenHarness s, dev.beli.skylyrics.media.SpotifyWebSource spotify) throws Exception {
		s.withLyricsService();
		// The Spotify account row's description asks it (signed out, no Client ID)
		java.lang.reflect.Field f = dev.beli.skylyrics.SkyLyricsClient.class.getDeclaredField("spotify");
		f.setAccessible(true);
		f.set(s.get("mod"), spotify);
		// The Performance card's Right now row reads the lyrics' frame rate from it: none drawn yet
		dev.beli.skylyrics.render.LyricsRenderer renderer = SettingsScreenHarness.make(dev.beli.skylyrics.render.LyricsRenderer.class);
		set(renderer, "budget", SettingsScreenHarness.make(Class.forName("dev.beli.skylyrics.render.FrameBudget")));
		set(s.get("mod"), "renderer", renderer);
		List<Found> out = new ArrayList<>();
		List<List<Controls.Card>> tabs = new ArrayList<>();
		for (int t = 0; t < TABS.length; t++) {
			Method m = SkyLyricsScreen.class.getDeclaredMethod(TABS[t]);
			m.setAccessible(true);
			@SuppressWarnings("unchecked")
			List<Controls.Card> cards = (List<Controls.Card>) m.invoke(s.screen);
			tabs.add(cards);
			for (Controls.Card c : cards) {
				for (Controls.Row r : c.rows()) {
					if (!(r instanceof Controls.Paragraph) && !r.label.isBlank()) {
						out.add(new Found(t, c, r));
					}
				}
			}
		}
		tabs.add(List.of());
		s.set("tabs", tabs);
		s.call("layout");
		return out;
	}

	@Test
	void thereAreAllTheLanguages() throws Exception {
		assertEquals(21, languages().size(), languages().toString());
	}

	@Test
	void typingARowsWholeNameAndEnterLandsOnIt() throws Exception {
		List<String> wrong = new ArrayList<>();
		Map<String, List<String>> sameNames = new LinkedHashMap<>();
		int checked = 0;
		Path dir = Files.createTempDirectory("skylyrics-search");
		java.lang.reflect.Field instance = null;
		for (java.lang.reflect.Field f : net.minecraft.client.Minecraft.class.getDeclaredFields()) {
			if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) && f.getType() == net.minecraft.client.Minecraft.class) {
				f.setAccessible(true);
				instance = f;
			}
		}
		Object gameBefore = instance.get(null);
		try {
			for (String code : languages()) {
				checked += checkLanguage(code, dir.resolve("login.json"), instance, wrong, sameNames);
			}
		} finally {
			instance.set(null, gameBefore);
		}
		System.out.println("Settings search: " + checked + " names typed; the same name on several rows: " + sameNames);
		assertTrue(checked > 21 * 50, "only " + checked + " names typed");
		assertTrue(wrong.isEmpty(), wrong.size() + " misses:\n" + String.join("\n", wrong));
	}

	/** Every row's name typed in language {@code code}; how many were typed. */
	private static int checkLanguage(String code, Path login, java.lang.reflect.Field instance, List<String> wrong,
			Map<String, List<String>> sameNames) throws Exception {
		int checked = 0;
		dev.beli.skylyrics.media.SpotifyWebSource spotify = new dev.beli.skylyrics.media.SpotifyWebSource(() -> "", login);
		try (InLanguage lang = InLanguage.of(code); SettingsScreenHarness s = new SettingsScreenHarness()) {
			instance.set(null, game(s));
			List<Found> rows = everyRow(s, spotify);
			assertTrue(rows.size() > 50, code + ": only " + rows.size() + " rows");
			Map<String, Integer> names = new HashMap<>();
			for (Found f : rows) {
				names.merge(key(f.row.label), 1, Integer::sum);
			}
			List<String> same = names.entrySet().stream().filter(e -> e.getValue() > 1).map(Map.Entry::getKey).sorted().toList();
			if (!same.isEmpty()) {
				sameNames.put(code, same);
			}
			for (Found f : rows) {
				if (!f.row.shown() && !f.row.searchWhenHidden()) {
					continue; // waits on another setting and is left out of the search on purpose
				}
				for (Map.Entry<String, String> typed : typings(f.row.label).entrySet()) {
					checked++;
					String problem = tryRow(s, f, typed.getValue());
					if (problem != null) {
						wrong.add(code + " " + f.where() + " typed " + typed.getKey() + " '" + typed.getValue() + "': " + problem);
					}
				}
			}
		} finally {
			spotify.close();
		}
		return checked;
	}

	/**
	 * The harness's game with what the Distance slider reads as it is laid out (its blocks follow the render distance, the
	 * field of view and the window), so it can be on the search results' page.
	 */
	private static net.minecraft.client.Minecraft game(SettingsScreenHarness s) throws Exception {
		java.lang.reflect.Field g = SettingsScreenHarness.class.getDeclaredField("game");
		g.setAccessible(true);
		net.minecraft.client.Minecraft game = (net.minecraft.client.Minecraft) g.get(s);
		net.minecraft.client.Options options = SettingsScreenHarness.make(net.minecraft.client.Options.class);
		set(options, "renderDistance", option(12));
		set(options, "fov", option(70));
		set(game, "options", options);
		Object window = game.getWindow();
		for (String size : new String[] {"width", "framebufferWidth", "screenWidth"}) {
			trySet(window, size, 1280);
		}
		for (String size : new String[] {"height", "framebufferHeight", "screenHeight"}) {
			trySet(window, size, 720);
		}
		return game;
	}

	@SuppressWarnings("unchecked")
	private static net.minecraft.client.OptionInstance<Integer> option(int value) throws Exception {
		net.minecraft.client.OptionInstance<Integer> option = SettingsScreenHarness.make(net.minecraft.client.OptionInstance.class);
		set(option, "value", value);
		return option;
	}

	private static void set(Object on, String name, Object value) throws Exception {
		java.lang.reflect.Field f = null;
		for (Class<?> c = on.getClass(); f == null && c != null; c = c.getSuperclass()) {
			try {
				f = c.getDeclaredField(name);
			} catch (NoSuchFieldException e) {
				// look in its parent
			}
		}
		if (f == null) {
			throw new NoSuchFieldException(name);
		}
		f.setAccessible(true);
		f.set(on, value);
	}

	private static void trySet(Object on, String name, Object value) throws Exception {
		try {
			set(on, name, value);
		} catch (NoSuchFieldException e) {
			// this version's window hasn't got it
		}
	}

	/** Types {@code text} in the search box on the first tab and presses Enter; what went wrong, or null. */
	private static String tryRow(SettingsScreenHarness s, Found f, String text) throws Exception {
		s.set("tab", f.tab);
		s.set("focus", null);
		s.screen.search(text);
		List<Controls.Card> results = s.<List<List<Controls.Card>>>get("tabs").get(5);
		boolean listed = results.stream().anyMatch(c -> c.rows().contains(f.row));
		String problem = null;
		int errors = s.errors().size();
		if (!listed) {
			problem = "not in the results";
		} else {
			s.key(SettingsScreenHarness.ENTER);
			s.release(SettingsScreenHarness.ENTER); // or the next name's Enter is taken for this one held down
			Object at = s.focus();
			if (at != f.row && !(at instanceof Controls.Row r && key(r.label).equals(key(f.row.label)))) {
				problem = "Enter went to " + (at instanceof Controls.Row r ? "'" + r.label + "'" : at) + " (results: "
						+ results.stream().flatMap(c -> c.rows().stream()).map(r -> r.label).toList() + ")";
			}
		}
		if (s.errors().size() > errors) {
			String e = s.errors().get(errors);
			problem = (problem == null ? "" : problem + "; ") + "error: " + e.substring(0, Math.min(400, e.length()));
		}
		s.call("clearSearch");
		s.set("focus", null);
		return problem;
	}

	private static String key(String label) {
		return SettingsSearch.fold(label).strip();
	}

	/** The ways a keyboard may type {@code name}, by what they are. */
	static Map<String, String> typings(String name) {
		Map<String, String> out = new LinkedHashMap<>();
		out.put("as shown", name);
		out.put("in capitals", name.toUpperCase(Locale.ROOT));
		out.put("in small letters", name.toLowerCase(Locale.ROOT));
		out.put("with spaces around", "  " + name + " ");
		String bare = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
		if (!bare.equals(Normalizer.normalize(name, Normalizer.Form.NFD))) {
			out.put("without accents", bare);
		}
		StringBuilder wide = new StringBuilder();
		name.codePoints().forEach(c -> wide.appendCodePoint(c > ' ' && c < 0x7f ? c + 0xfee0 : c));
		if (!wide.toString().equals(name)) {
			out.put("full-width", wide.toString());
		}
		StringBuilder niqqud = new StringBuilder();
		name.codePoints().forEach(c -> {
			niqqud.appendCodePoint(c);
			if (c >= 0x05d0 && c <= 0x05ea) {
				niqqud.append('ָ'); // qamats
			}
		});
		if (!niqqud.toString().equals(name)) {
			out.put("with niqqud", niqqud.toString());
		}
		String half = halfWidthKana(name);
		if (!half.equals(name)) {
			out.put("in half-width katakana", half);
		}
		return out;
	}

	/** Katakana as a half-width keyboard types it: ガ as ｶﾞ. */
	private static String halfWidthKana(String name) {
		Map<Integer, String> back = new HashMap<>();
		for (int c = 0xff66; c <= 0xff9f; c++) {
			String full = Normalizer.normalize(new String(Character.toChars(c)), Normalizer.Form.NFKC);
			back.putIfAbsent(full.codePointAt(0), new String(Character.toChars(c)));
		}
		back.put(0x3099, "ﾞ");
		back.put(0x309a, "ﾟ");
		StringBuilder out = new StringBuilder();
		Normalizer.normalize(name, Normalizer.Form.NFD).codePoints().forEach(c -> {
			String h = Character.UnicodeBlock.of(c) == Character.UnicodeBlock.KATAKANA || c == 0x3099 || c == 0x309a
					? back.get(c) : null;
			out.append(h != null ? h : new String(Character.toChars(c)));
		});
		String result = out.toString();
		return result.equals(Normalizer.normalize(name, Normalizer.Form.NFD)) ? name : result;
	}
}
