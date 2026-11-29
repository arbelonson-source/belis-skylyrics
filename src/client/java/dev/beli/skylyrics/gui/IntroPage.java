package dev.beli.skylyrics.gui;

import java.util.ArrayList;
import java.util.List;

/**
 * What one page of the first-run tour says: the heading, its paragraphs, the keys it lists and the choice made on it
 * ("Neon", "Arc"). Kept free of the screen so the same words are drawn and spoken, and can be tested.
 */
record IntroPage(String heading, List<String> paragraphs, List<String> keys, String chosen) {
	/** Everything the page says that stays while the page does: heading, paragraphs and keys. The Narrator reads it once, when the page shows. */
	String spoken() {
		return spokenOn("", "");
	}

	/**
	 * What the Narrator says as the page shows on the screen named {@code screen}: that name, then the page, with where it
	 * is in the tour ({@code place}, "Page 2 of 5", what the dots under it show) after its heading. A heading that is the
	 * screen's own name (the first page's "Beli's SkyLyrics") is said once, not twice in a row.
	 */
	String spokenOn(String screen, String place) {
		List<String> parts = new ArrayList<>();
		parts.add(screen);
		parts.add(heading);
		parts.add(place);
		parts.addAll(paragraphs);
		parts.addAll(keys);
		return Narration.join(parts.toArray(new String[0]));
	}
}
