package dev.beli.skylyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class TrTest {
	private static final Pattern CALL = Pattern.compile("\\bt\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
	private static final Path LANG = Path.of("src/main/resources/assets/skylyrics/lang");

	private static Map<String, String> lang(String file) throws IOException {
		try (Reader r = Files.newBufferedReader(LANG.resolve(file), StandardCharsets.UTF_8)) {
			JsonObject o = new Gson().fromJson(r, JsonObject.class);
			Map<String, String> m = new LinkedHashMap<>();
			o.entrySet().forEach(e -> m.put(e.getKey(), e.getValue().getAsString()));
			return m;
		}
	}

	private static String unescape(String s) {
		return new Gson().fromJson("\"" + s + "\"", String.class);
	}

	private static Map<String, String> literals() throws IOException {
		Map<String, String> byKey = new HashMap<>();
		try (Stream<Path> files = Files.walk(Path.of("src/client/java"))) {
			for (Path p : (Iterable<Path>) files.filter(f -> f.toString().endsWith(".java"))::iterator) {
				if (p.endsWith("Tr.java")) {
					continue;
				}
				Matcher m = CALL.matcher(Files.readString(p, StandardCharsets.UTF_8));
				while (m.find()) {
					String english = unescape(m.group(1));
					String key = Tr.key(english);
					String old = byKey.put(key, english);
					assertTrue(old == null || old.equals(english), "key clash: " + old + " / " + english);
				}
			}
		}
		return byKey;
	}

	private static final Pattern FORMAT = Pattern.compile("%(?:\\d+\\$)?[sd%]");

	private static List<String> placeholders(String s) {
		List<String> found = new ArrayList<>();
		Matcher m = FORMAT.matcher(s);
		while (m.find()) {
			found.add(m.group());
		}
		Collections.sort(found);
		return found;
	}

	@Test
	void keysAreSlugs() {
		assertEquals("skylyrics.ui.pulse", Tr.key("Pulse"));
		assertEquals("skylyrics.ui.late_move_right_early_left", Tr.key("Late? Move right. Early? Left"));
		String key = Tr.key("Keeps lyrics bright through shaders, clouds and rain, always");
		String slug = key.substring("skylyrics.ui.".length());
		assertTrue(slug.length() <= 48);
		assertFalse(slug.endsWith("_"));
		assertEquals("keeps_lyrics_bright_through_shaders_clouds_and_r", slug);
	}

	@Test
	void everyTextIsInEnglishFile() throws IOException {
		Map<String, String> en = lang("en_us.json");
		Map<String, String> found = literals();
		assertFalse(found.isEmpty());
		found.forEach((k, english) -> assertEquals(english, en.get(k), k));
	}

	/** Words a screen may draw as they are in every language: names. */
	private static final java.util.Set<String> NAMES = java.util.Set.of("SkyLyrics", "Beli", "Beli's", "GitHub", "LRCLIB");
	/** A text written straight into something drawn, a screen's title, a card, a row or a button, without Tr. */
	private static final Pattern DRAWN = Pattern.compile("(?:Ui\\.visual\\(|Component\\.literal\\(|Component\\.nullToEmpty\\("
			+ "|new (?:Card|Info|Toggle|Cycle|Slider|Segmented|Buttons|Button|Paragraph)\\(|Button\\.builder\\("
			+ "|draw(?:Centered|Word)?String\\(\\s*[\\w.]+\\s*,|Tooltip\\.create\\()\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");

	/**
	 * Texts in {@code source} drawn in English without Tr, one "file:line \"text\"" each. {@code seen} counts the literals
	 * the pattern matched [0] and the words it looked at [1], so a pattern that stops matching shows.
	 */
	private static List<String> drawnInEnglish(String file, String source, int[] seen) {
		List<String> english = new ArrayList<>();
		Matcher m = DRAWN.matcher(source);
		while (m.find()) {
			seen[0]++;
			Matcher word = Pattern.compile("[A-Za-z][A-Za-z']+").matcher(m.group(1));
			while (word.find()) {
				seen[1]++;
				if (!NAMES.contains(word.group())) {
					english.add(file + ":" + source.substring(0, m.start()).lines().count() + " \"" + m.group(1) + "\"");
					break;
				}
			}
		}
		return english;
	}

	@Test
	void noWordIsDrawnWithoutTr() throws IOException {
		List<String> english = new ArrayList<>();
		int[] seen = new int[2];
		try (Stream<Path> files = Files.walk(Path.of("src/client/java"))) {
			for (Path p : (Iterable<Path>) files.filter(f -> f.toString().endsWith(".java"))::iterator) {
				if (p.toString().replace('\\', '/').contains("/skylyrics/dev/")) {
					continue; // the test hook's own screens
				}
				english.addAll(drawnInEnglish(p.getFileName().toString(), Files.readString(p, StandardCharsets.UTF_8), seen));
			}
		}
		// Today every match is a name or a symbol ("Beli's SkyLyrics", "♪", "×"...), so an empty list alone proves nothing:
		// the scan must still find those, and read the names in them as words
		assertTrue(seen[0] >= 5, "the scan matched only " + seen[0] + " drawn texts; has DRAWN stopped matching?");
		assertTrue(seen[1] >= 3, "the scan read only " + seen[1] + " words in drawn texts");
		assertEquals(List.of(), english, "drawn in English in every language; put it through Tr.t");
	}

	/** The scan above reports an English word drawn straight, and lets names and symbols through. */
	@Test
	void theDrawnScanCatchesAnEnglishWord() {
		int[] seen = new int[2];
		String source = "class A {\n\tvoid f() {\n"
				+ "\t\tComponent.literal(\"Beli's SkyLyrics\");\n"
				+ "\t\tComponent.literal(\"\u266a\");\n"
				+ "\t\tButton.builder(\"Play\", b -> {});\n"
				// split, or the 26.4 build's own ".drawString(" -> ".text(" rewrite changes this sample too
				+ "\t\tg." + "drawString(font, \"Next song\", 0, 0, -1);\n"
				+ "\t}\n}\n";
		assertEquals(List.of("A.java:5 \"Play\"", "A.java:6 \"Next song\""), drawnInEnglish("A.java", source, seen));
		assertEquals(4, seen[0]);
	}

	@Test
	void noLeftoverTexts() throws IOException {
		Map<String, String> found = literals();
		lang("en_us.json").keySet().stream().filter(k -> k.startsWith("skylyrics.ui."))
				.forEach(k -> assertTrue(found.containsKey(k), "no longer used: " + k));
	}

	@Test
	void everyLanguageHasSameKeysAndPlaceholders() throws IOException {
		Map<String, String> en = lang("en_us.json");
		List<String> files = new ArrayList<>();
		try (Stream<Path> list = Files.list(LANG)) {
			list.map(f -> f.getFileName().toString()).filter(f -> f.endsWith(".json") && !f.equals("en_us.json"))
					.sorted().forEach(files::add);
		}
		assertTrue(files.contains("he_il.json"), "he_il.json missing");
		assertTrue(files.contains("es_es.json"), "es_es.json missing");
		assertTrue(files.contains("de_de.json"), "de_de.json missing");
		assertTrue(files.contains("fr_fr.json"), "fr_fr.json missing");
		for (String file : files) {
			Map<String, String> tr = lang(file);
			for (String k : en.keySet()) {
				assertTrue(tr.containsKey(k), file + ": missing key " + k);
			}
			for (String k : tr.keySet()) {
				assertTrue(en.containsKey(k), file + ": extra key " + k);
			}
			en.forEach((k, v) -> {
				String t = tr.get(k);
				assertFalse(t.isBlank(), file + ": empty value for " + k);
				assertEquals(placeholders(v), placeholders(t), file + ": placeholders differ for " + k);
			});
		}
	}

	/**
	 * How a regional file writes its base language's file: Swiss German has no ß (it writes ss) and quotes «like this»,
	 * Canadian French puts no space before ? ! and ; (Minecraft's own de_ch and fr_ca do the same); the others are the
	 * same file.
	 */
	static String regional(String file, String base) {
		return switch (file) {
			case "de_ch.json" -> base.replace("ß", "ss").replace("„", "«").replace("“", "»");
			case "fr_ca.json" -> base.replaceAll("[   ]([?!;])", "$1");
			default -> base;
		};
	}

	@Test
	void regionalCopiesMatchTheirBaseLanguage() throws IOException {
		// Minecraft falls back to en_us (not es_es) for es_mx, de_at, fr_ca etc., so each needs the whole file; it must
		// say what its base language says, written the way the region writes it
		List<String> files = new ArrayList<>();
		try (Stream<Path> list = Files.list(LANG)) {
			list.map(f -> f.getFileName().toString()).filter(f -> f.endsWith(".json")).sorted().forEach(files::add);
		}
		int copies = 0;
		for (String file : files) {
			String base = file.substring(0, 2);
			// pt_pt is its own European Portuguese translation since 2026-11-17, so pt_br is no copy of it.
			if (file.equals("pt_br.json")) {
				continue;
			}
			if (file.length() == "es_es.json".length() && !file.equals(base + "_" + base + ".json")
					&& files.contains(base + "_" + base + ".json")) {
				copies++;
				assertEquals(regional(file, Files.readString(LANG.resolve(base + "_" + base + ".json"))),
						Files.readString(LANG.resolve(file)), file + " differs from " + base + "_" + base + ".json");
			}
		}
		assertEquals(9, copies, "de_at, de_ch, es_ar, es_cl, es_ec, es_mx, es_uy, es_ve and fr_ca");
	}

	@Test
	void swissGermanAndCanadianFrenchAreWrittenTheirOwnWay() throws IOException {
		String swiss = Files.readString(LANG.resolve("de_ch.json"));
		assertFalse(swiss.contains("ß"), "Switzerland writes ss, never ß");
		assertFalse(swiss.contains("„") || swiss.contains("“"), "Switzerland quotes «like this»");
		assertTrue(Files.readString(LANG.resolve("de_de.json")).contains("ß"), "Germany still writes ß");
		assertEquals("Grösse", lang("de_ch.json").get("skylyrics.ui.size"));
		assertFalse(Pattern.compile("[   ][?!;]").matcher(Files.readString(LANG.resolve("fr_ca.json"))).find(),
				"Quebec puts no space before ? ! ;");
		assertEquals("Où placer les paroles?", lang("fr_ca.json").get("skylyrics.ui.where_should_the_lyrics_go"));
		assertEquals("Où placer les paroles ?", lang("fr_fr.json").get("skylyrics.ui.where_should_the_lyrics_go"));
	}

	@Test
	void europeanPortugueseIsNotTheBrazilianCopy() throws IOException {
		Map<String, String> br = lang("pt_br.json"), pt = lang("pt_pt.json");
		long differing = br.keySet().stream().filter(k -> !br.get(k).equals(pt.get(k))).count();
		assertTrue(differing >= 100, "pt_pt.json must stay its own European Portuguese translation; only " + differing + " texts differ from pt_br.json");
		assertEquals("Ecr\u00e3", pt.get("skylyrics.ui.display"), "the Display tab is 'Ecra' in Portugal");
		assertNotEquals(br.get("skylyrics.ui.display"), pt.get("skylyrics.ui.display"));
	}

	@Test
	void russianAndUkrainianAreEachTheirOwnLanguage() throws IOException {
		Map<String, String> ru = lang("ru_ru.json"), uk = lang("uk_ua.json");
		long differing = ru.keySet().stream().filter(k -> !ru.get(k).equals(uk.get(k))).count();
		assertTrue(differing >= 400, "uk_ua.json must be its own Ukrainian translation; only " + differing + " texts differ from ru_ru.json");
		// Letters only one of the two alphabets has: Russian ы э ъ ё, Ukrainian і ї є ґ
		Pattern russianOnly = Pattern.compile("[ыэъёЫЭЪЁ]");
		Pattern ukrainianOnly = Pattern.compile("[іїєґІЇЄҐ]");
		uk.forEach((k, v) -> assertFalse(russianOnly.matcher(v).find(), "uk_ua.json has a Russian letter in " + k + ": " + v));
		ru.forEach((k, v) -> assertFalse(ukrainianOnly.matcher(v).find(), "ru_ru.json has a Ukrainian letter in " + k + ": " + v));
		// The button that opens Minecraft's Controls screen, and Done, use Minecraft's own words
		assertEquals("Управление", ru.get("skylyrics.ui.controls"));
		assertEquals("Керування", uk.get("skylyrics.ui.controls"));
		assertEquals("Готово", ru.get("skylyrics.ui.done"));
		assertEquals("Готово", uk.get("skylyrics.ui.done"));
	}

	@Test
	void keysStayTheSameAsBeforeTheRegexesWereCompiledOnce() {
		String[][] golden = {
				{"Hello World", "skylyrics.ui.hello_world"},
				{"  Leading and trailing  ", "skylyrics.ui.leading_and_trailing"},
				{"Don't stop!", "skylyrics.ui.don_t_stop"},
				{"???", "skylyrics.ui."},
				{"", "skylyrics.ui."},
				{"Already_snake", "skylyrics.ui.already_snake"},
				{"Caf\u00e9 \u00dcBER 42", "skylyrics.ui.caf_ber_42"},
				{"A-b/c", "skylyrics.ui.a_b_c"},
				{"__x__", "skylyrics.ui.x"},
				{"Very long text that exceeds forty eight characters in length for sure", "skylyrics.ui.very_long_text_that_exceeds_forty_eight_characte"},
				{"Seven chars then a break: aaaaaaaaaaaaaaaaa bbbbbbbbbbbbbb", "skylyrics.ui.seven_chars_then_a_break_aaaaaaaaaaaaaaaaa_bbbbb"},
				{"Sync offset (ms)", "skylyrics.ui.sync_offset_ms"},
				{"100% done", "skylyrics.ui.100_done"},
		};
		for (String[] g : golden) {
			assertEquals(g[1], Tr.key(g[0]), g[0]);
		}
	}

	@Test
	void everyEnglishBehindOneShownTextIsKept() {
		Tr.remember("\u05de\u05d9\u05dc\u05d9\u05dd test", "Words test");
		Tr.remember("\u05de\u05d9\u05dc\u05d9\u05dd test", "Lyrics test");
		Tr.remember("\u05de\u05d9\u05dc\u05d9\u05dd test", "Lyrics test");
		assertEquals("Lyrics test Words test", Tr.english("\u05de\u05d9\u05dc\u05d9\u05dd test"));
		assertEquals("plain", Tr.english("plain"));
	}
}
