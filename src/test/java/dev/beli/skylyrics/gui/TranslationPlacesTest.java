package dev.beli.skylyrics.gui;

import static dev.beli.skylyrics.gui.TranslationFitTest.languages;
import static dev.beli.skylyrics.gui.TranslationFitTest.text;
import static dev.beli.skylyrics.gui.TranslationFitTest.width;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.StringSplitter;
import net.minecraft.network.chat.Style;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.InLanguage;
import dev.beli.skylyrics.Tr;
import dev.beli.skylyrics.config.SkyLyricsConfig.Layout;
import dev.beli.skylyrics.config.Themes;

/**
 * Spots of a fixed size that no other test measured, in every language, with the game's own letter widths (see
 * {@link TranslationFitTest}): the settings' header and sidebar, every page of the first-run tour, and the song
 * library's sign-in card.
 */
class TranslationPlacesTest {
	/** The game's own window at its first size (854 x 480 at GUI scale 2), and 1920 x 1080 at GUI scale 4. */
	private static final int[] USUAL = {427, 480};

	@BeforeAll
	static void readTheGameFont() throws IOException {
		TranslationFitTest.readTheGameFont();
	}

	/** The lang key {@code Tr} gives an English text. */
	private static String key(String english) {
		String slug = english.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
		if (slug.length() > 48) {
			slug = slug.substring(0, 48).replaceAll("_+$", "");
		}
		return "skylyrics.ui." + slug;
	}

	/** Each settings tab's name and the line under it in the header (SkyLyricsScreen.tabName and tabSubtitle). */
	private static final List<String> TAB_NAMES = List.of("Lyrics", "Look", "Music", "Display", "About");
	private static final List<String> TAB_LINES = List.of("Where the lyrics go and how they move", "Colours, glow and style",
			"Your music player and lyrics", "When to show things", "Find any setting by its name", "About this mod");

	@Test
	void everyTabsHeaderIsShownUncutInTheUsualWindows() throws IOException {
		Map<String, Map<String, String>> all = languages();
		List<String> cut = new ArrayList<>();
		int measured = 0;
		for (int screenW : USUAL) {
			// Like SkyLyricsScreen.layout and renderHeader: the text starts beside the sidebar and stops 6 before the Preview button
			int pw = Math.min(440, screenW - 16), px = (screenW - pw) / 2;
			int viewX = px + SkyLyricsScreen.SIDEBAR_W + 12;
			for (String lang : all.keySet()) {
				int preview = width(text(all, lang, key("Preview")));
				if (preview < 0) {
					continue;
				}
				int room = Ui.headerRoom(viewX, px + pw - 12 - (preview + 16));
				List<String> header = new ArrayList<>(TAB_NAMES);
				header.add("Search");
				header.addAll(TAB_LINES);
				for (String english : header) {
					String shown = text(all, lang, key(english));
					int w = width(shown);
					if (w < 0) {
						continue;
					}
					measured++;
					if (w > room) {
						cut.add(screenW + " wide, " + lang + " \"" + shown + "\" " + w + " for " + room);
					}
				}
			}
		}
		assertTrue(measured >= 200, "only " + measured + " texts measured");
		assertTrue(cut.isEmpty(), "the settings header ends these in \"…\" though the English fits: " + cut);
	}

	@Test
	void everyTabsNameEndsInsideItsHighlight() throws IOException {
		Map<String, Map<String, String>> all = languages();
		List<String> over = new ArrayList<>();
		int measured = 0;
		for (String lang : all.keySet()) {
			for (String english : TAB_NAMES) {
				String name = text(all, lang, key(english));
				int w = width(name);
				if (w < 0) {
					continue;
				}
				measured++;
				// SkyLyricsScreen.renderSidebar draws it uncut 28 in; the highlight behind it ends 6 before the sidebar's edge
				if (28 + w > SkyLyricsScreen.SIDEBAR_W - 6 - 4) {
					over.add(lang + " \"" + name + "\" ends at " + (28 + w));
				}
			}
		}
		assertTrue(measured >= 60, "only " + measured + " tab names measured");
		assertTrue(over.isEmpty(), "a tab's name runs out of its highlight in the sidebar: " + over);
	}

	/** The paragraph of the tour's layout page for each layout (IntroScreen.layoutText). */
	private static final List<String> LAYOUT_TEXTS = List.of("Words float around you in the world and drift up into the sky.",
			"The line being sung, on a gentle curve across the sky.", "The previous, current and next line, straight and centred.");

	private static String joined(List<String> texts) {
		return String.join("", texts).replaceAll("\\s", "");
	}

	@Test
	void everyTourPageShowsAllItsWordsInsideThePanel() throws IOException {
		List<String> wrong = new ArrayList<>();
		int measured = 0;
		for (String file : languages().keySet()) {
			try (InLanguage game = InLanguage.of(file.substring(0, file.length() - ".json".length()))) {
				// The tour is 300 wide from the smallest window up; 240 high, or 180 with Force Unicode Font squeezing it
				for (int screenH : new int[] {240, 180}) {
					int pw = IntroScreen.fit(320, 300), ph = IntroScreen.fit(screenH, 190), py = Math.max(4, (screenH - ph) / 2);
					String at = file + " " + screenH + " high: ";
					for (int page = 0; page < 5; page++) {
						IntroPage words = IntroScreen.content(page, false, null, Layout.ARC, "J", "N");
						if (width(words.heading()) < 0 || words.paragraphs().stream().anyMatch(p -> width(p) < 0)) {
							continue;
						}
						measured++;
						// IntroScreen.heading draws it centred and uncut
						if (width(words.heading()) > pw - 8) {
							wrong.add(at + "heading \"" + words.heading() + "\" " + width(words.heading()) + " for " + (pw - 8));
						}
						int start = switch (page) {
							case 0 -> 50;
							case 1 -> 42;
							case 4 -> 40;
							default -> -1; // page 3 has its own tests (TranslationFitTest, IntroTextRoomTest), page 2 is below
						};
						if (start < 0) {
							continue;
						}
						List<IntroScreen.Row> rows = IntroScreen.rows(words.paragraphs(), pw - 40, py + IntroScreen.vy(start, ph),
								IntroScreen.textLimit(page, py, ph), TranslationFitTest::width);
						if (rows.isEmpty()) {
							wrong.add(at + "page " + page + " shows no text at all");
							continue;
						}
						if (!joined(rows.stream().map(IntroScreen.Row::text).toList()).equals(joined(words.paragraphs()))) {
							wrong.add(at + "page " + page + " ends \"" + rows.getLast().text() + "\"");
						}
						int bottom = rows.getLast().y() + 8;
						// Page 1's text stays above the look's arrows, page 4's leaves room for the two key lines above the page dots
						if (page == 1 && bottom > py + IntroScreen.vy(100, ph)) {
							wrong.add(at + "page 1's text reaches " + bottom + ", the look's arrows start at " + (py + IntroScreen.vy(100, ph)));
						}
						if (page == 4 && rows.getLast().y() + 15 + 2 + 18 + 11 > py + ph - 40) {
							wrong.add(at + "page 4's key lines run into the page dots");
						}
					}
					// Page 2: the chosen layout's words under its buttons
					for (String english : LAYOUT_TEXTS) {
						String layout = Tr.t(english);
						if (width(layout) < 0) {
							continue;
						}
						measured++;
						List<IntroScreen.Row> rows = IntroScreen.rows(List.of(layout), pw - 40, py + IntroScreen.vy(106, ph),
								IntroScreen.textLimit(2, py, ph), TranslationFitTest::width);
						if (rows.isEmpty() || !joined(rows.stream().map(IntroScreen.Row::text).toList()).equals(joined(List.of(layout)))) {
							wrong.add(at + "page 2 ends \"" + (rows.isEmpty() ? "" : rows.getLast().text()) + "\"");
						}
					}
				}
				// Page 1's look name (cut at 160 in a 300 wide panel) and page 4's key names (cut at 120)
				List<String> looks = new ArrayList<>(Themes.ALL.stream().map(t -> t.name().get()).toList());
				looks.add(Tr.t("Custom"));
				for (String look : looks) {
					if (width(look) > 300 - 140) {
						wrong.add(file + " look \"" + look + "\" is cut");
					}
				}
				for (String what : List.of(Tr.t("Settings"), Tr.t("Song library"))) {
					if (width(what) > 300 / 2 - 30) {
						wrong.add(file + " key line \"" + what + "\" is cut");
					}
				}
				// The pages' buttons (IntroScreen.build): the game scrolls a label wider than its button less 2 on each side
				Object[][] buttons = {{"Skip", 80}, {"Show me around", 120}, {"Back", 60}, {"Next", 60}, {"All settings", 100}, {"Done", 60},
						{"Demo song: on", 160}, {"Demo song: off", 160}};
				for (Object[] b : buttons) {
					String label = Tr.t((String) b[0]);
					if (width(label) > (int) b[1] - 4) {
						wrong.add(file + " button \"" + label + "\" " + width(label) + " for " + ((int) b[1] - 4));
					}
				}
				for (String name : List.of(Tr.t("World"), Tr.t("Arc"), Tr.t("Lines"))) {
					if (width("> " + name + " <") > 84 - 4) {
						wrong.add(file + " layout button \"> " + name + " <\" is too wide");
					}
				}
			}
		}
		assertTrue(measured >= 150, "only " + measured + " pages measured");
		assertTrue(wrong.isEmpty(), wrong.size() + " tour texts don't fit, like: " + wrong.subList(0, Math.min(8, wrong.size())));
	}

	@Test
	void theLibrarysSignInCardShowsItsWholeTextOnItsTwoLines() throws IOException {
		Map<String, Map<String, String>> all = languages();
		StringSplitter splitter = new StringSplitter((cp, style) -> Math.max(0, width(Character.toString(cp))));
		List<String> cut = new ArrayList<>();
		int measured = 0;
		for (int screenW : new int[] {320, 427, 480}) {
			// LibraryScreen.renderSignIn: a card up to 300 wide and 20 in from the panel's sides, its text 12 in from the
			// card's edges, and only its first two lines drawn
			int room = Math.min(300, LibraryScreen.panelW(screenW) - 40) - 24;
			for (String lang : all.keySet()) {
				for (String english : List.of("Sign in to Spotify on the Music tab to see your songs here",
						"Sign in to Spotify again so SkyLyrics can see your songs")) {
					String shown = text(all, lang, key(english));
					if (width(shown) < 0) {
						continue;
					}
					measured++;
					int lines = splitter.splitLines(shown, room, Style.EMPTY).size();
					if (lines > 2) {
						cut.add(screenW + " wide, " + lang + " \"" + shown + "\" needs " + lines + " lines of " + room);
					}
				}
			}
		}
		assertTrue(measured >= 40, "only " + measured + " texts measured");
		assertTrue(cut.isEmpty(), "the sign-in card drops the third line of: " + cut);
	}
}
