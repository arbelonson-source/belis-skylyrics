package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.beli.skylyrics.Tr;
import dev.beli.skylyrics.config.Themes;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The first-start tour in every language at the smallest window players use: 640 x 480 at GUI scale 2, a 320 x 240 GUI,
 * measured with the game's own letter widths (see {@link TranslationFitTest}). Positions come from {@link IntroScreen}'s
 * own helpers and constants, so a change to the layout is measured too.
 */
class TourSmallWindowTest {
	private static final int W = 320, H = 240;

	@BeforeAll
	static void readTheGameFont() throws IOException {
		TranslationFitTest.readTheGameFont();
	}

	private static String t(Map<String, Map<String, String>> all, String lang, String english) {
		return TranslationFitTest.text(all, lang, Tr.key(english));
	}

	private static int w(String text) {
		return TranslationFitTest.width(text);
	}

	/** Lines of a page's text as the tour draws them: whole (no "…" cut) and ending above {@code limit}. */
	private static void check(List<String> out, String where, List<String> paragraphs, int y, int limit, int maxW) {
		if (paragraphs.stream().anyMatch(p -> w(p) < 0)) {
			return;
		}
		List<IntroScreen.Row> rows = IntroScreen.rows(paragraphs, maxW, y, limit, TranslationFitTest::width);
		String shown = String.join("", rows.stream().map(IntroScreen.Row::text).toList()).replaceAll("\\s", "");
		if (!shown.equals(String.join("", paragraphs).replaceAll("\\s", ""))) {
			out.add(where + " cut after \"" + (rows.isEmpty() ? "" : rows.get(rows.size() - 1).text()) + "\", room until y=" + limit);
		}
	}

	// Catches: a translation (or a longer English text) that wraps to one line more than the page has room for, so the
	// last line is cut with "…", sits on the look arrows, or pushes the key lines onto the page dots. Red if the page's
	// text starts 20 lower, or a language's text gets 2 more lines.
	@Test
	void everyTourPageKeepsItsTextAboveWhatIsUnderItInEveryLanguageAt320x240() throws IOException {
		Map<String, Map<String, String>> all = TranslationFitTest.languages();
		int pw = IntroScreen.fit(W, 300), ph = IntroScreen.fit(H, 190);
		int py = Math.max(4, (H - ph) / 2);
		int maxW = pw - 40;
		int dots = py + ph - 40;
		List<String> bad = new ArrayList<>();
		for (String lang : all.keySet()) {
			String l = lang.replace(".json", "");
			check(bad, l + " page 1", List.of(t(all, lang, "The lyrics of the song you're playing, floating in the sky and sung along in time."),
					t(all, lang, "Let's set it up. It takes a few seconds.")), py + IntroScreen.vy(50, ph), IntroScreen.textLimit(0, py, ph), maxW);
			// the look arrows start at py + vy(100)
			check(bad, l + " page 2", List.of(t(all, lang, "You can change every part of it later.")), py + IntroScreen.vy(42, ph),
					py + IntroScreen.vy(100, ph), maxW);
			for (String layout : List.of("Words float around you in the world and drift up into the sky.",
					"The line being sung, on a gentle curve across the sky.", "The previous, current and next line, straight and centred.")) {
				check(bad, l + " page 3 \"" + layout.substring(0, 12) + "\"", List.of(t(all, lang, layout)), py + IntroScreen.vy(106, ph),
						IntroScreen.textLimit(2, py, ph), maxW);
			}
			String keys = t(all, lang, "In a world, press these keys. You can change them in Minecraft's Controls settings.");
			List<IntroScreen.Row> rows = IntroScreen.rows(List.of(keys), maxW, py + IntroScreen.vy(40, ph), IntroScreen.textLimit(4, py, ph), TranslationFitTest::width);
			// Drawn like IntroScreen.drawScreen on page 5: the first key line 2 under the text, the second 18 under that, each 11 tall
			int firstKey = rows.get(rows.size() - 1).y() + 15 + 2;
			if (firstKey + 18 + 11 > dots) {
				bad.add(l + " page 5 key lines reach y=" + (firstKey + 18 + 11) + ", the page dots start at " + dots);
			}
			check(bad, l + " page 5", List.of(keys), py + IntroScreen.vy(40, ph), IntroScreen.textLimit(4, py, ph), maxW);
			for (String key : List.of("Settings", "Song library")) {
				if (w(t(all, lang, key)) > pw / 2 - 30) { // the name is clipped to this, right-aligned beside the key's box
					bad.add(l + " page 5 \"" + t(all, lang, key) + "\" is clipped");
				}
			}
			for (String head : List.of("Pick a look", "Where should the lyrics go?", "Where the songs come from", "You're all set")) {
				if (w(t(all, lang, head)) > pw - 24) {
					bad.add(l + " heading \"" + t(all, lang, head) + "\" is wider than the panel");
				}
			}
			for (Themes.Theme theme : Themes.ALL) { // the look's name is clipped to this, centred on page 2
				if (w(t(all, lang, theme.name().get())) > pw - 140 * pw / 300) {
					bad.add(l + " look name \"" + t(all, lang, theme.name().get()) + "\" is clipped");
				}
			}
		}
		assertTrue(bad.isEmpty(), "at 320 x 240 the tour cuts or overlaps: " + bad);
	}

	// Catches: the Calm motion button moved, or made to show, where it covers the look's arrows and name or the page dots.
	@Test
	void theCalmMotionButtonHasItsOwnRoomOrIsLeftOut() {
		assertTrue(IntroScreen.calmFits(IntroScreen.fit(H, 190)), "it shows at 320 x 240");
		for (int ph = 100; ph <= 190; ph++) {
			if (IntroScreen.calmFits(ph)) {
				assertTrue(IntroScreen.CALM_Y > IntroScreen.vy(100, ph) + 20 && IntroScreen.CALM_Y > IntroScreen.vy(106, ph) + 9, "covers the look at " + ph);
				assertTrue(IntroScreen.CALM_Y + 20 < ph - 40, "covers the page dots at " + ph);
			}
		}
	}

	/** Vanilla buttons keep 2 clear on each side of their label and scroll (cut) the label when it is wider. */
	private static final int BUTTON_ROOM = 4;

	// Catches: a button label that is wider than its button (a long translation, or a button made narrower), which the
	// game then cuts or scrolls. Red if "All settings" gets a 90 wide button, or "Show me around" 60.
	@Test
	void everyTourButtonShowsItsWholeLabelInEveryLanguageAt320x240() throws IOException {
		Map<String, Map<String, String>> all = TranslationFitTest.languages();
		int pw = IntroScreen.fit(W, 300);
		Object[][] buttons = {
			{"Skip", IntroScreen.SKIP_W}, {"Show me around", IntroScreen.SHOW_W}, {"Back", IntroScreen.BACK_W}, {"Next", IntroScreen.NEXT_W},
			{"All settings", IntroScreen.SETTINGS_W}, {"Done", IntroScreen.DONE_W},
			// the chosen layout reads "> World <"
			{"> World <", IntroScreen.LAYOUT_W}, {"> Arc <", IntroScreen.LAYOUT_W}, {"> Lines <", IntroScreen.LAYOUT_W}};
		List<String> bad = new ArrayList<>();
		for (String lang : all.keySet()) {
			for (Object[] b : buttons) {
				String english = (String) b[0];
				String label = english.startsWith("> ") ? "> " + t(all, lang, english.substring(2, english.length() - 2)) + " <" : t(all, lang, english);
				int room = IntroScreen.bw((Integer) b[1], pw) - BUTTON_ROOM;
				if (w(label) > room) {
					bad.add(lang.replace(".json", "") + " \"" + label + "\" is " + w(label) + " wide in a button with room for " + room);
				}
			}
			// the demo button is pw - 140 wide on the songs page, and so is Calm motion's on the looks page
			for (String demo : List.of("Demo song: on", "Demo song: off", "Calm motion: on", "Calm motion: off")) {
				int room = pw - 2 * IntroScreen.DEMO_MARGIN * pw / 300 - BUTTON_ROOM;
				if (w(t(all, lang, demo)) > room) {
					bad.add(lang.replace(".json", "") + " \"" + t(all, lang, demo) + "\" is cut in its button");
				}
			}
		}
		assertTrue(bad.isEmpty(), "a tour button cuts its label: " + bad);
	}
}
