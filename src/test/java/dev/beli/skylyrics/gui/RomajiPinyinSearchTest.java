package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import dev.beli.skylyrics.Tr;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** The Lines card's "Romaji / pinyin" switch: the settings search finds it by either word, in English and in a translation. */
class RomajiPinyinSearchTest {
	private static final Path LANG = Path.of("src/main/resources/assets/skylyrics/lang");
	private static final String LABEL = "Romaji / pinyin";
	private static final String HINT = "Latin letters under Japanese, Korean and Chinese lines, if any";

	private static JsonObject read(String file) throws IOException {
		try (Reader r = Files.newBufferedReader(LANG.resolve(file), StandardCharsets.UTF_8)) {
			return new Gson().fromJson(r, JsonObject.class);
		}
	}

	@Test
	void theEnglishRowIsFoundByPinyinAndByRomaji() throws IOException {
		JsonObject en = read("en_us.json");
		assertTrue(LABEL.equals(en.get(Tr.key(LABEL)).getAsString()), "the label is in en_us.json under the key the code makes");
		assertTrue(HINT.equals(en.get(Tr.key(HINT)).getAsString()), "the description is in en_us.json under the key the code makes");
		String text = "Lines " + new Controls.Toggle(LABEL, HINT, () -> false, v -> { }).searchText();
		assertTrue(SettingsSearch.matches(text, "pinyin"), text);
		assertTrue(SettingsSearch.matches(text, "romaji"), text);
		assertTrue(SettingsSearch.matches(text, "chinese"), text);
	}

	@Test
	void aTranslatedRowIsFoundByPinyinToo() throws IOException {
		for (String file : new String[] {"de_de.json", "es_es.json", "fr_fr.json", "pt_br.json", "pt_pt.json", "ru_ru.json", "uk_ua.json", "he_il.json", "ja_jp.json", "zh_cn.json", "ko_kr.json"}) {
			JsonObject lang = read(file);
			String shown = lang.get(Tr.key(LABEL)).getAsString() + " " + lang.get(Tr.key(HINT)).getAsString();
			// the screen adds the English source of the label and the hint to what it searches (Tr.english)
			assertTrue(SettingsSearch.matches(shown + " " + LABEL + " " + HINT, "pinyin"), file);
		}
	}
}
