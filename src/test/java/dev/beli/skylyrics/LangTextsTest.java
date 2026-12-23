package dev.beli.skylyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.stream.JsonReader;
import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IllegalFormatException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * What every language file keeps of the English one, whatever its words: the same blanks for the game to fill in, the
 * same colour codes and line breaks, the keys the code asks for, Minecraft's own names for its screens, and no text
 * written for an older English than the one shown today.
 */
class LangTextsTest {
	private static final Path LANG = Path.of("src/main/resources/assets/skylyrics/lang");
	/** The English every text that can change without changing its key was last translated from (see {@link #canChangeInPlace}). */
	private static final Path TRANSLATED_FROM = Path.of("src/test/resources/lang/translated-from.json");

	private static Map<String, String> read(Path file) throws IOException {
		try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			Map<String, String> texts = new LinkedHashMap<>();
			new Gson().fromJson(r, JsonObject.class).entrySet().forEach(e -> texts.put(e.getKey(), e.getValue().getAsString()));
			return texts;
		}
	}

	private static Map<String, String> english() throws IOException {
		return read(LANG.resolve("en_us.json"));
	}

	/** Every language file but the English one, by name. */
	private static Map<String, Map<String, String>> translations() throws IOException {
		Map<String, Map<String, String>> all = new TreeMap<>();
		try (Stream<Path> list = Files.list(LANG)) {
			for (Path f : (Iterable<Path>) list.filter(f -> f.toString().endsWith(".json"))::iterator) {
				String name = f.getFileName().toString();
				if (!name.equals("en_us.json")) {
					all.put(name, read(f));
				}
			}
		}
		assertTrue(all.size() >= 17, "only " + all.size() + " languages");
		return all;
	}

	/** One place to fill in, at the place String.format reads it: %s, %d or %2$s (an index), or %% (a percent sign). */
	private static final Pattern SPEC = Pattern.compile("%(?:(\\d+)\\$)?([sd%])");

	/**
	 * Which argument each blank of {@code text} takes and as what, like "1s", "2d", sorted; a "%" String.format can't read
	 * is "bad %". An unnumbered blank takes the argument after the last unnumbered one, as String.format does.
	 */
	static List<String> blanks(String text) {
		List<String> found = new ArrayList<>();
		int next = 0;
		for (int at = text.indexOf('%'); at >= 0; at = text.indexOf('%', at + 1)) {
			Matcher m = SPEC.matcher(text).region(at, text.length());
			if (!m.lookingAt()) {
				found.add("bad %");
				continue;
			}
			if (m.group(2).equals("%")) {
				at = m.end() - 1;
				continue;
			}
			int index = m.group(1) != null ? Integer.parseInt(m.group(1)) : ++next;
			found.add(index + m.group(2));
			at = m.end() - 1;
		}
		Collections.sort(found);
		return found;
	}

	@Test
	void blanksAreReadAsStringFormatReadsThem() {
		assertEquals(List.of("1s", "2s"), blanks("%s of %s"));
		assertEquals(List.of("1s", "2d"), blanks("%s: %d"));
		assertEquals(List.of("1d", "2s"), blanks("%d: %s"), "the same blanks the other way round take other arguments");
		assertEquals(List.of("1s", "2s"), blanks("%2$s ← %1$s"));
		assertEquals(List.of(), blanks("100%% sure"));
		assertEquals(List.of("bad %"), blanks("50 % de"));
		assertEquals(List.of("bad %"), blanks("100%"));
	}

	@Test
	void everyTextTakesTheSameArgumentsAsItsEnglish() throws IOException {
		Map<String, String> en = english();
		List<String> wrong = new ArrayList<>();
		translations().forEach((file, texts) -> en.forEach((key, english) -> {
			String text = texts.get(key);
			if (text != null && !blanks(english).equals(blanks(text))) {
				wrong.add(file + " " + key + ": " + blanks(text) + " where English has " + blanks(english) + " (\"" + text + "\")");
			}
		}));
		assertEquals(List.of(), wrong, "the game fills these in with the wrong values or none, or can't fill them in at all");
	}

	/** The keys {@code json} names more than once, in the order the second copies come. */
	static List<String> repeatedKeys(Reader json) throws IOException {
		List<String> repeated = new ArrayList<>();
		Set<String> seen = new TreeSet<>();
		try (JsonReader r = new JsonReader(json)) {
			r.beginObject();
			while (r.hasNext()) {
				String key = r.nextName();
				if (!seen.add(key)) {
					repeated.add(key);
				}
				r.skipValue();
			}
			r.endObject();
		}
		return repeated;
	}

	/**
	 * A key written twice in one file shows only its last text (Gson and the game keep the last copy), so an edit to the first
	 * copy is lost without a word, and every test above only ever sees the last one.
	 */
	@Test
	void everyFileNamesEachKeyOnce() throws IOException {
		assertEquals(List.of("skylyrics.ui.pulse"),
				repeatedKeys(new StringReader("{\"skylyrics.ui.pulse\": \"Pulse\", \"skylyrics.ui.zoom\": \"Zoom\", \"skylyrics.ui.pulse\": \"Puls\"}")),
				"a repeated key is found");
		List<String> repeated = new ArrayList<>();
		try (Stream<Path> list = Files.list(LANG)) {
			for (Path f : (Iterable<Path>) list.filter(f -> f.toString().endsWith(".json")).sorted()::iterator) {
				try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
					repeatedKeys(r).forEach(k -> repeated.add(f.getFileName() + " " + k));
				}
			}
		}
		assertEquals(List.of(), repeated, "keys written twice: the game shows only the last copy's text");
	}

	/** Made-up values of the types the English of a text takes, the way the code passes them. */
	private static Object[] argumentsFor(String english) {
		List<String> blanks = blanks(english);
		int most = blanks.stream().mapToInt(b -> Integer.parseInt(b.substring(0, b.length() - 1))).max().orElse(0);
		Object[] args = new Object[most];
		for (String b : blanks) {
			args[Integer.parseInt(b.substring(0, b.length() - 1)) - 1] = b.endsWith("d") ? (Object) 7 : "Neon Skyline";
		}
		return args;
	}

	@Test
	void everyTextFormatsAsTheGameFormatsIt() throws IOException {
		// The game runs every text through String.format, with no arguments too (I18n.get, Tr.t): a stray "%" shows
		// "Format error: ..." instead of the words
		Map<String, String> en = english();
		List<String> broken = new ArrayList<>();
		Map<String, Map<String, String>> all = new TreeMap<>(translations());
		all.put("en_us.json", en);
		all.forEach((file, texts) -> en.forEach((key, english) -> {
			String text = texts.get(key);
			if (text == null) {
				return;
			}
			try {
				String shown = String.format(Locale.ROOT, text, argumentsFor(english));
				if (shown.contains("%") && !text.contains("%%")) {
					broken.add(file + " " + key + " shows \"" + shown + "\"");
				}
			} catch (IllegalFormatException e) {
				broken.add(file + " " + key + ": " + e + " (\"" + text + "\")");
			}
		}));
		assertEquals(List.of(), broken, "the game shows \"Format error\" for these");
	}

	private static final Pattern CODE = Pattern.compile("§.");

	private static List<String> codes(String text) {
		List<String> found = new ArrayList<>();
		Matcher m = CODE.matcher(text);
		while (m.find()) {
			found.add(m.group());
		}
		return found;
	}

	private static int count(String text, String part) {
		int n = 0;
		for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + part.length())) {
			n++;
		}
		return n;
	}

	@Test
	void colourCodesLineBreaksSpacesAndEllipsesStayAsInEnglish() throws IOException {
		Map<String, String> en = english();
		List<String> wrong = new ArrayList<>();
		translations().forEach((file, texts) -> en.forEach((key, english) -> {
			String text = texts.get(key);
			if (text == null) {
				return;
			}
			String at = file + " " + key + " \"" + text + "\": ";
			if (!codes(english).equals(codes(text))) {
				wrong.add(at + "colour codes " + codes(text) + " where English has " + codes(english));
			}
			if (count(english, "\n") != count(text, "\n")) {
				wrong.add(at + count(text, "\n") + " line breaks where English has " + count(english, "\n"));
			}
			if (count(english, "  ") != count(text, "  ")) {
				wrong.add(at + "double spaces differ from English");
			}
			if (english.strip().equals(english) != text.strip().equals(text)) {
				wrong.add(at + "a space at the start or end that English doesn't have, or the other way round");
			}
			if (text.contains("...") && !english.contains("...")) {
				wrong.add(at + "three dots where English has the one-letter \"…\"");
			}
			if (english.endsWith("…") && !text.endsWith("…")) {
				wrong.add(at + "doesn't end in \"…\" like the English (it says something is still going on)");
			}
			if (text.codePoints().anyMatch(c -> c != '\n' && Character.isISOControl(c))) {
				wrong.add(at + "a control character");
			}
		}));
		assertEquals(List.of(), wrong);
	}

	/** A key the mod writes out in its code: a key binding or its category, or a message above the hotbar. */
	private static final Pattern KEY_IN_CODE = Pattern.compile(
			"\"(key\\.skylyrics\\.[a-z_]+|key\\.category\\.skylyrics\\.[a-z_]+|skylyrics\\.(?!ui\\.)[a-z_]+\\.[a-z_]+)\"");
	/** A key binding: {@code key("open_settings", ...)} registers "key.skylyrics.open_settings". */
	private static final Pattern KEY_BINDING = Pattern.compile("\\bkey\\(\"([a-z_]+)\",");
	/** Keys read by their name by someone else: Mod Menu's description of the mod. */
	private static final Set<String> READ_BY_NAME = Set.of("modmenu.descriptionTranslation.skylyrics");

	private static Set<String> keysInCode() throws IOException {
		Set<String> keys = new TreeSet<>();
		try (Stream<Path> files = Files.walk(Path.of("src/client/java"))) {
			for (Path p : (Iterable<Path>) files.filter(f -> f.toString().endsWith(".java"))::iterator) {
				String source = Files.readString(p, StandardCharsets.UTF_8);
				Matcher m = KEY_IN_CODE.matcher(source);
				while (m.find()) {
					keys.add(m.group(1));
				}
				Matcher b = KEY_BINDING.matcher(source);
				while (b.find()) {
					keys.add("key.skylyrics." + b.group(1));
				}
			}
		}
		return keys;
	}

	@Test
	void everyKeyTheCodeAsksForIsInTheEnglishFile() throws IOException {
		Map<String, String> en = english();
		Set<String> asked = keysInCode();
		assertTrue(asked.contains("key.skylyrics.open_settings") && asked.contains("skylyrics.timing.song")
				&& asked.contains("key.category.skylyrics.main"), "the keys in the code weren't found: " + asked);
		List<String> missing = asked.stream().filter(k -> !en.containsKey(k)).toList();
		// The game shows a missing one as the key itself, like "skylyrics.lock.on", in every language
		assertEquals(List.of(), missing, "the game shows these as their raw key");
	}

	@Test
	void noKeyOutsideTheUiTextsIsLeftUnused() throws IOException {
		Set<String> asked = keysInCode();
		List<String> unused = english().keySet().stream()
				.filter(k -> !k.startsWith("skylyrics.ui.") && !asked.contains(k) && !READ_BY_NAME.contains(k)).toList();
		assertEquals(List.of(), unused, "nothing asks for these any more; drop them from every language");
	}

	/** A text's key before Tr.key cuts it at 48 letters. */
	private static String wholeSlug(String english) {
		return english.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
	}

	/**
	 * Whether the English of a text can change while its key stays, so a translation can be left saying the old
	 * English: a key written out in the code, or a long text whose key Tr.key cut at 48 letters (a change past them
	 * keeps the key). Any other change of the English gives it a new key, which every language must then get.
	 */
	static boolean canChangeInPlace(String key, String english) {
		return !key.startsWith("skylyrics.ui.") || wholeSlug(english).length() > 48;
	}

	@Test
	void theRecordOfWhatWasTranslatedKnowsWhichTextsKeepTheirKey() {
		assertTrue(canChangeInPlace("skylyrics.timing.song", "Timing for this song: %s"));
		assertTrue(canChangeInPlace(Tr.key("On macOS the mod asks the Spotify and Music apps what's playing."),
				"On macOS the mod asks the Spotify and Music apps what's playing."));
		assertTrue(!canChangeInPlace(Tr.key("Lyrics colour"), "Lyrics colour"), "a short text changes its key when its English changes");
	}

	@Test
	void noTranslationWasWrittenForAnOlderEnglish() throws IOException {
		Map<String, String> en = english();
		Map<String, String> from = read(TRANSLATED_FROM);
		List<String> stale = new ArrayList<>();
		en.forEach((key, english) -> {
			if (canChangeInPlace(key, english) && !english.equals(from.get(key))) {
				stale.add(key + (from.containsKey(key) ? ": translated from \"" + from.get(key) + "\", English now \"" + english + "\"" : " (new)"));
			}
		});
		from.keySet().stream().filter(k -> !en.containsKey(k)).forEach(k -> stale.add(k + " is no longer in en_us.json"));
		assertEquals(List.of(), stale, "the English of these changed since every language was translated: translate them again in"
				+ " every language file, then put the new English in " + TRANSLATED_FROM);
	}

	/**
	 * What Minecraft itself calls its Controls screen and its Done button in each language (its own lang files,
	 * options.controls and gui.done), which the settings' Controls button, the tour and the footer use too. A regional
	 * file uses its base language's words.
	 */
	private static final Map<String, String[]> MINECRAFTS_WORDS = Map.ofEntries(
			Map.entry("de", new String[] {"Steuerung", "Fertig"}),
			Map.entry("es", new String[] {"Controles", "Hecho"}),
			Map.entry("fr", new String[] {"Contrôles", "Terminé"}),
			Map.entry("he", new String[] {"מקשים", "סיום"}),
			Map.entry("ja", new String[] {"操作設定", "完了"}),
			Map.entry("ko", new String[] {"조작", "완료"}),
			Map.entry("zh", new String[] {"按键控制", "完成"}),
			Map.entry("pt_br", new String[] {"Controles", "Concluído"}),
			Map.entry("pt_pt", new String[] {"Controlos", "Concluído"}),
			Map.entry("ru", new String[] {"Управление", "Готово"}),
			Map.entry("uk", new String[] {"Керування", "Готово"}));

	@Test
	void minecraftsScreensAreCalledByMinecraftsOwnNames() throws IOException {
		List<String> wrong = new ArrayList<>();
		translations().forEach((file, texts) -> {
			String lang = file.substring(0, file.length() - ".json".length());
			String[] words = MINECRAFTS_WORDS.getOrDefault(lang, MINECRAFTS_WORDS.get(lang.substring(0, 2)));
			assertTrue(words != null, "no Minecraft words written down for " + file);
			if (!words[0].equals(texts.get(Tr.key("Controls")))) {
				wrong.add(file + " Controls button \"" + texts.get(Tr.key("Controls")) + "\", Minecraft says \"" + words[0] + "\"");
			}
			String where = texts.get(Tr.key("In a world, press these keys. You can change them in Minecraft's Controls settings."));
			if (where == null || !where.contains(words[0])) {
				wrong.add(file + " the tour sends players to \"" + where + "\", Minecraft's screen is \"" + words[0] + "\"");
			}
			if (!words[1].equals(texts.get(Tr.key("Done")))) {
				wrong.add(file + " Done \"" + texts.get(Tr.key("Done")) + "\", Minecraft says \"" + words[1] + "\"");
			}
		});
		assertEquals(List.of(), wrong);
	}

	private static List<String> wordsFound(Map<String, String> texts, List<String> words) {
		List<String> found = new ArrayList<>();
		for (String word : words) {
			Pattern p = Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(word) + "(?![\\p{L}\\p{N}])",
					Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
			texts.forEach((key, text) -> {
				if (p.matcher(text).find()) {
					found.add(word + " in " + key);
				}
			});
		}
		return found;
	}

	@Test
	void eachPortugueseKeepsItsOwnWords() throws IOException {
		// Words only Brazil says, and their European Portuguese counterparts (tela/ecrã, arquivo/ficheiro, você/tu ...)
		List<String> brazilian = List.of("você", "vocês", "tela", "arquivo", "arquivos", "usuário", "celular", "mídia", "multimídia",
				"salvar", "salvas", "baixar", "baixado", "aperte", "apertar");
		List<String> european = List.of("ecrã", "ficheiro", "ficheiros", "utilizador", "telemóvel", "premir", "prime", "separador",
				"transferir", "transferido", "multimédia", "definições", "teu", "tua", "teus", "tuas", "controlos");
		assertEquals(List.of(), wordsFound(read(LANG.resolve("pt_pt.json")), brazilian), "Brazilian words in the European Portuguese file");
		assertEquals(List.of(), wordsFound(read(LANG.resolve("pt_br.json")), european), "European Portuguese words in the Brazilian file");
	}

	@Test
	void hebrewCallsOpacityAndAutomaticByTheirNames() throws IOException {
		// The slider goes up to fully solid, so "transparency" says the opposite; and "אוטו" alone is a car
		Map<String, String> he = read(LANG.resolve("he_il.json"));
		assertEquals("אטימות", he.get(Tr.key("Opacity")));
		assertEquals("אוטומטי", he.get(Tr.key("Auto")));
	}

	@Test
	void theSpanishEveryCountryGetsHasNoWordsOnlySpainSays() throws IOException {
		// es_es.json is also the Spanish of Mexico, Argentina, Chile ... (see TrTest.regionalCopiesMatchTheirBaseLanguage)
		List<String> spainOnly = List.of("ordenador", "ordenadores", "móvil", "coger", "coge", "cogido", "vosotros", "vosotras",
				"vuestro", "vuestra", "vuestros", "vuestras", "os");
		assertEquals(List.of(), wordsFound(read(LANG.resolve("es_es.json")), spainOnly), "words Latin America says otherwise");
	}

	/** UI texts a shipped language may keep as the English has them (names, units, words the language itself uses): by key. */
	private static final Map<String, Set<String>> KEPT_AS_ENGLISH = Map.of(
			"de_de.json", Set.of("n", "s", "w", "animation", "pop", "position", "neon", "minimal", "karaoke", "retro", "album", "orange",
					"minecraft", "auto", "player", "status", "timing", "version", "links", "demo", "instrumental", "layout", "synthwave",
					"ping", "fps", "normal", "drift", "playlists", "note", "updates", "zoom"),
			"he_il.json", Set.of("fps", "redirect_uri", "client_id", "ctrl_f"),
			"ja_jp.json", Set.of("minecraft", "ping", "fps", "redirect_uri", "client_id", "ctrl_f"),
			"zh_cn.json", Set.of("minecraft", "fps", "redirect_uri", "client_id", "ctrl_f"),
			"ko_kr.json", Set.of("minecraft", "fps", "redirect_uri", "client_id", "ctrl_f"));

	/**
	 * A player in German or Hebrew sees no English the mod could have translated: the first-run tour's every text and every
	 * other UI text is translated, and the few that are the same as the English are the listed ones, so a new text left
	 * in English fails here (TrTest only checks that the key is there, which an English copy also satisfies).
	 */
	@Test
	void germanAndHebrewHaveNoUiTextLeftInEnglish() throws IOException {
		Map<String, String> en = english();
		List<String> left = new ArrayList<>();
		KEPT_AS_ENGLISH.forEach((file, kept) -> {
			try {
				Map<String, String> texts = read(LANG.resolve(file));
				en.forEach((key, english) -> {
					if (key.startsWith("skylyrics.ui.") && english.equals(texts.get(key))
							&& !kept.contains(key.substring("skylyrics.ui.".length()))) {
						left.add(file + " " + key + ": \"" + english + "\"");
					}
				});
			} catch (IOException e) {
				throw new java.io.UncheckedIOException(e);
			}
		});
		assertEquals(List.of(), left, "still English in a language we ship: translate it, or list it in KEPT_AS_ENGLISH if it is a name");
	}

	@Test
	void everyTextOfTheFirstRunTourIsTranslatedInGermanAndHebrew() throws IOException {
		Map<String, String> en = english();
		String tour = Files.readString(Path.of("src/client/java/dev/beli/skylyrics/gui/IntroScreen.java"), StandardCharsets.UTF_8);
		Matcher m = Pattern.compile("\\bt\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(tour);
		List<String> problems = new ArrayList<>();
		int found = 0;
		while (m.find()) {
			found++;
			String english = new Gson().fromJson("\"" + m.group(1) + "\"", String.class);
			String key = Tr.key(english);
			if (!english.equals(en.get(key))) {
				problems.add("en_us.json has no \"" + english + "\"");
				continue;
			}
			for (String file : List.of("de_de.json", "he_il.json", "ja_jp.json", "zh_cn.json", "ko_kr.json")) {
				String text = read(LANG.resolve(file)).get(key);
				if (text == null || text.isBlank() || text.equals(english)) {
					problems.add(file + " does not translate \"" + english + "\"");
				}
			}
		}
		assertTrue(found >= 30, "the tour's texts weren't found: " + found);
		assertEquals(List.of(), problems);
	}
}
