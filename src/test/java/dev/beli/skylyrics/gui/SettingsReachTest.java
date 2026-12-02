package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.io.Reader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.Tr;

/**
 * Every row of every settings tab, as the real screen builds them: the keyboard (Tab, arrows, controller-style
 * navigation) has a stop for it, the Narrator has words for it, the settings search finds it by its own name, and
 * every language file has its name (a name only in English is a gap, listed in the failure).
 */
class SettingsReachTest {
	private static final Path LANG = Path.of("src/main/resources/assets/skylyrics/lang");

	private record Found(int tab, Controls.Card card, Controls.Row row) {
		String where() {
			return "tab " + tab + " / " + card.title() + " / '" + row.label + "'";
		}
	}

	private static List<Found> everyRow(SettingsScreenHarness s) throws Exception {
		s.withLyricsService();
		List<Found> out = new ArrayList<>();
		List<List<Controls.Card>> tabs = new ArrayList<>();
		for (int t = 0; t < 5; t++) {
			Method m = SkyLyricsScreen.class.getDeclaredMethod(new String[] {"lyricsTab", "lookTab", "musicTab", "displayTab", "aboutTab"}[t]);
			m.setAccessible(true);
			@SuppressWarnings("unchecked")
			List<Controls.Card> cards = (List<Controls.Card>) m.invoke(s.screen);
			tabs.add(cards);
			for (Controls.Card c : cards) {
				for (Controls.Row r : c.rows()) {
					out.add(new Found(t, c, r));
				}
			}
		}
		tabs.add(List.of());
		s.set("tabs", tabs);
		return out;
	}

	@Test
	void everyRowHasAKeyboardStopANarrationAndASearchHit() throws Exception {
		try (SettingsScreenHarness s = new SettingsScreenHarness()) {
			List<String> wrong = new ArrayList<>();
			List<Found> rows = everyRow(s);
			assertTrue(rows.size() > 50, "only " + rows.size() + " rows found");
			for (int t = 0; t < 5; t++) {
				s.set("tab", t);
				Object ring = s.call("ring");
				@SuppressWarnings("unchecked")
				List<Object> stops = (List<Object>) ring.getClass().getDeclaredMethod("stops").invoke(ring);
				for (Found f : rows) {
					if (f.tab != t) {
						continue;
					}
					if (!stops.contains(f.row)) {
						wrong.add("not a keyboard stop: " + f.where());
					}
				}
			}
			for (Found f : rows) {
				if (f.row instanceof Controls.Paragraph) {
					continue;
				}
				String said;
				try {
					said = f.row.narration();
				} catch (NullPointerException e) {
					// A value read from the running game (render distance): no game here, so its name stands for it
					said = f.row.narratedLabel();
				}
				if (said.isBlank()) {
					wrong.add("no narration: " + f.where());
				}
				String searchable;
				try {
					searchable = f.row.searchText();
				} catch (NullPointerException e) {
					// A description read from the running mod (Spotify's account): not here, so the name stands for it
					searchable = f.row.label;
				}
				if (!f.row.label.isBlank() && !SettingsSearch.matches(f.card.title() + " " + searchable, f.row.label)) {
					wrong.add("search misses its own name: " + f.where());
				}
				if (!f.row.shown() && f.row.searchWhenHidden() == false && f.row instanceof Controls.Toggle) {
					wrong.add("a switch the search never lists when hidden: " + f.where());
				}
			}
			assertTrue(wrong.isEmpty(), wrong.size() + " gaps: " + wrong);
		}
	}

	@Test
	void everyRowNameIsInEveryLanguageFile() throws Exception {
		try (SettingsScreenHarness s = new SettingsScreenHarness()) {
			List<Found> rows = everyRow(s);
			List<String> missing = new ArrayList<>();
			List<Path> files;
			try (Stream<Path> l = Files.list(LANG)) {
				files = l.filter(p -> p.toString().endsWith(".json") && !p.getFileName().toString().equals("en_us.json")).sorted().toList();
			}
			for (Path file : files) {
				JsonObject json;
				try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
					json = new Gson().fromJson(r, JsonObject.class);
				}
				List<String> here = new ArrayList<>();
				for (Found f : rows) {
					if (f.row instanceof Controls.Paragraph || f.row.label.isBlank()) {
						continue;
					}
					if (!json.has(Tr.key(f.row.label)) && !here.contains(f.row.label)) {
						here.add(f.row.label);
					}
				}
				if (!here.isEmpty()) {
					missing.add(file.getFileName() + ": " + here);
				}
			}
			assertTrue(missing.isEmpty(), "row names only in English: " + missing);
		}
	}
}
