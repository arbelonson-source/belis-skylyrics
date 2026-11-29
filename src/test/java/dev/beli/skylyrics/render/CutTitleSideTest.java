package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import net.minecraft.client.StringSplitter;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Style;
import net.minecraft.server.packs.resources.ResourceManager;
import org.junit.jupiter.api.Test;

/**
 * Where the "…" of a song name too long for the top bar or the Record card lands, as the game draws the cut name: at
 * the end of the name as it is read. A Hebrew or Arabic name reads from the right, so its "…" must be on the left,
 * also in an English game, and an English name keeps its "…" on the right in a Hebrew game. Both places cut with
 * {@link NowPlayingHud#clip} and draw through {@link NowPlayingHud#visual}, which this goes through with the game's own
 * language object, set to a left-to-right or a right-to-left game.
 */
class CutTitleSideTest {
	/** One unit per letter, so a cut keeps a known number of letters. */
	private static final StringSplitter ONE_EACH = new StringSplitter((cp, style) -> 1);

	/** What is drawn from left to right for {@code title} cut to {@code room} units, in an English or a Hebrew game. */
	private static String drawn(String title, int room, boolean rtlGame) {
		Language before = Language.getInstance();
		Language.inject(ClientLanguage.loadFrom(ResourceManager.Empty.INSTANCE, List.of(), rtlGame));
		try {
			StringBuilder out = new StringBuilder();
			NowPlayingHud.visual(NowPlayingHud.cut(ONE_EACH, Style.EMPTY, title, room), Style.EMPTY).accept((i, style, cp) -> {
				out.appendCodePoint(cp);
				return true;
			});
			return out.toString();
		} finally {
			Language.inject(before);
		}
	}

	@Test
	void aCutHebrewNameEndsOnTheLeftInAnEnglishGame() {
		// "שיר ארוך" and "…" fit 9 units; drawn right to left, the name starts at the right
		assertEquals("…ךורא ריש", drawn("שיר ארוך על הים", 9, false));
	}

	@Test
	void aCutHebrewNameEndsOnTheLeftInAHebrewGame() {
		assertEquals("…ךורא ריש", drawn("שיר ארוך על הים", 9, true));
	}

	@Test
	void aCutEnglishNameEndsOnTheRightInAHebrewGame() {
		assertEquals("Paper La…", drawn("Paper Lanterns Over Water", 9, true));
	}

	@Test
	void aCutEnglishNameEndsOnTheRightInAnEnglishGame() {
		assertEquals("Paper La…", drawn("Paper Lanterns Over Water", 9, false));
	}

	@Test
	void aCutArabicNameEndsOnTheLeftInAnEnglishGame() {
		// The game joins the Arabic letters into other characters, so only the ends are checked
		String seen = drawn("أغنية طويلة جدا في الليل", 9, false);
		assertTrue(seen.startsWith("…") && !seen.endsWith("…"), "drawn as " + seen);
	}

	@Test
	void aHebrewNameStartingWithANumberStillEndsOnTheLeft() {
		// The first letter decides, and a digit is no letter: this name still reads right to left, the "2" at the right
		assertEquals("…םיריש 2", drawn("2 שירים ארוכים", 9, false));
	}
}
