package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.client.StringSplitter;
import org.junit.jupiter.api.Test;

class UiClipTest {
	@Test
	void aFlagAtTheCutIsDroppedWholeNotHalved() {
		// "ab" + Israeli flag (two regional indicators, four UTF-16 units) + "cd", one unit wide per UTF-16 unit
		assertEquals("ab…", Ui.clipBy("ab🇮🇱cd", 5, String::length));
	}

	@Test
	void anAccentStaysWithItsLetter() {
		// "e" + combining acute, then "x"
		assertEquals("a…", Ui.clipBy("aéxyz", 3, String::length));
	}

	@Test
	void shortTextIsUntouchedAndNoRoomIsEmpty() {
		assertEquals("abc", Ui.clipBy("abc", 5, String::length));
		assertEquals("", Ui.clipBy("abc", 0, String::length));
	}

	@Test
	void theSameCutIsNotWorkedOutAgain() {
		Ui.ClipCache cache = new Ui.ClipCache(8);
		Object lang = new Object();
		Object font = new Object();
		int[] runs = {0};
		java.util.function.Supplier<String> work = () -> {
			runs[0]++;
			return "ab…";
		};
		assertEquals("ab…", cache.get(lang, font, "abcdef", 30, work));
		assertEquals("ab…", cache.get(lang, font, "abcdef", 30, work));
		assertEquals(1, runs[0]);
		cache.get(lang, font, "abcdef", 31, work);
		cache.get(lang, new Object(), "abcdef", 30, work);
		assertEquals(3, runs[0]);
	}

	@Test
	void aNewLanguageObjectDropsTheCuts() {
		Ui.ClipCache cache = new Ui.ClipCache(8);
		Object font = new Object();
		int[] runs = {0};
		java.util.function.Supplier<String> work = () -> {
			runs[0]++;
			return "x";
		};
		cache.get("a", font, "t", 5, work);
		cache.get("b", font, "t", 5, work);
		assertEquals(2, runs[0]);
		assertEquals(1, cache.size());
	}

	@Test
	void aChangedGlyphModeDropsTheCuts() {
		Ui.ClipCache cache = new Ui.ClipCache(8);
		Object lang = new Object();
		Object font = new Object();
		int[] runs = {0};
		java.util.function.Supplier<String> work = () -> {
			runs[0]++;
			return "x";
		};
		cache.get(lang, 0, font, "t", 5, work);
		cache.get(lang, 0, font, "t", 5, work);
		assertEquals(1, runs[0]);
		cache.get(lang, 1, font, "t", 5, work);
		assertEquals(2, runs[0]);
		assertEquals(1, cache.size());
	}

	@Test
	void theCacheStaysBounded() {
		Ui.ClipCache cache = new Ui.ClipCache(4);
		for (int i = 0; i < 20; i++) {
			cache.get("l", "f", "t" + i, 5, () -> "x");
		}
		assertEquals(4, cache.size());
	}

	/** Arabic letters joined into the forms of a word (U+FB50..U+FEFC) are narrower than the same letters standing alone. */
	private static final StringSplitter JOINED_NARROW = new StringSplitter((cp, style) -> cp >= 0xFB50 && cp <= 0xFEFC ? 3 : 6);

	@Test
	void anArabicNameThatFitsAsDrawnIsNotCutShort() {
		// Catches: measuring the letters unjoined (11 letters + 2 spaces = 78) when the game draws them joined (11 * 3 + 2 * 6 = 45):
		// a name that fits a 50 wide card got "…". Mutation: clipDrawn measuring with splitter.stringWidth(t) alone turns this red.
		String name = "كتاب جميل جدا";
		assertEquals(name, Ui.clipDrawn(JOINED_NARROW, name, 50));
		String cut = Ui.clipDrawn(JOINED_NARROW, name + " " + name, 50);
		assertEquals('…', cut.charAt(cut.length() - 1));
		assertTrue(Math.ceil(dev.beli.skylyrics.render.LyricsFont.drawnWidth(JOINED_NARROW, net.minecraft.network.chat.Style.EMPTY, cut)) <= 50, cut);
	}
}
