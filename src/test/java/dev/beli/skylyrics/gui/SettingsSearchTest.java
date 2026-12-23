package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SettingsSearchTest {
	@Test
	void everyWordMustBeThereInAnyOrder() {
		assertTrue(SettingsSearch.matches("Glow colour", "glow"));
		assertTrue(SettingsSearch.matches("Glow colour", "COLOUR glow"));
		assertTrue(SettingsSearch.matches("Keep the middle clear", "  mid  "));
		assertFalse(SettingsSearch.matches("Glow colour", "glow size"));
	}

	@Test
	void anEmptySearchFindsNothing() {
		assertFalse(SettingsSearch.matches("Glow colour", ""));
		assertFalse(SettingsSearch.matches("Glow colour", "   "));
	}

	@Test
	void eitherSpellingWorks() {
		assertTrue(SettingsSearch.matches("Glow colour", "color"));
		assertTrue(SettingsSearch.matches("Glow colour", "glow colo"));
		assertTrue(SettingsSearch.matches("Glow colour", "colou"));
		assertTrue(SettingsSearch.matches("Words centred on screen", "centered"));
		assertTrue(SettingsSearch.matches("Words centred on screen", "centre"));
		assertTrue(SettingsSearch.matches("Grey edge", "gray"));
		assertFalse(SettingsSearch.matches("Glow colour", "colors"));
	}

	@Test
	void hebrewWorks() {
		assertTrue(SettingsSearch.matches("צבע הזוהר", "זוהר"));
	}

	@Test
	void pastedHebrewWithVowelMarksFindsTheSameSetting() {
		String label = "הסתרה עם F1";
		String pasted = SettingsSearch.pasted("", "הַסְתָּרָה עִם F1");
		assertTrue(SettingsSearch.matches(label, pasted));
		assertTrue(SettingsSearch.matches(label, "הסתרה עם F1"));
	}

	@Test
	void anEnglishWordFindsAHebrewLabel() {
		// the screen hands over the shown label and its English source together
		assertTrue(SettingsSearch.matches("צבע הזוהר Glow colour", "glow"));
		assertFalse(SettingsSearch.matches("צבע הזוהר", "glow"));
	}

	@Test
	void pastedTextIsFilteredLikeTyping() {
		assertEquals("ab c", SettingsSearch.pasted("ab", " c"));
		assertEquals("glow", SettingsSearch.pasted("", "g\u00a7l\u0001o\u007fw"));
		assertEquals("a b", SettingsSearch.pasted("", "a\n\n  b"));
	}

	@Test
	void oddSpacesAndDirectionMarksAreIgnored() {
		assertTrue(SettingsSearch.matches("Glow colour", "glow\u00a0colour"));
		assertTrue(SettingsSearch.matches("Glow colour", "\u200fglow\u200f"));
		assertTrue(SettingsSearch.matches("Glow\u00a0colour", "glow colour"));
		assertTrue(SettingsSearch.matches("\u05e6\u05d1\u05e2\u200f \u05d4\u05d6\u05d5\u05d4\u05e8", "\u05d6\u05d5\u05d4\u05e8\u3000"));
		assertEquals("a b", SettingsSearch.pasted("", "a\u00a0\u200f\u200bb"));
		assertFalse(SettingsSearch.allowed(0x200f));
	}

	@Test
	void everyKindOfSpaceCountsAsOne() {
		// em space, thin space, ideographic space, line separator and next line: all different from the plain space
		for (String space : new String[] {"\u2003", "\u2009", "\u200a", "\u1680", "\u205f", "\u2028", "\u2029", "\u0085", "\u3000"}) {
			assertTrue(SettingsSearch.matches("Glow colour", "glow" + space + "colour"), "query with U+" + Integer.toHexString(space.charAt(0)));
			assertTrue(SettingsSearch.matches("Glow" + space + "colour", "glow colour"), "text with U+" + Integer.toHexString(space.charAt(0)));
			assertEquals("a b", SettingsSearch.pasted("", "a" + space + "b"), "paste with U+" + Integer.toHexString(space.charAt(0)));
		}
		assertEquals("a b", SettingsSearch.pasted("", "a \u2003 \u2009b"), "a run of odd spaces is one space");
	}

	@Test
	void lettersAKeyboardTypesAnotherWayStillMatch() {
		// Ukrainian labels are written with ’ (Сузір’я, М’які краї, Об’єм); keyboards type ' or ʼ
		assertTrue(SettingsSearch.matches("Сузір’я", "сузір'я"), "' finds ’");
		assertTrue(SettingsSearch.matches("М’які краї", "мʼякі"), "ʼ finds ’");
		assertTrue(SettingsSearch.matches("Об'єм", "об’єм"), "’ finds '");
		// A Swiss keyboard has no ß, and capitals have none either: Grösse and GROSSE find Größe
		assertTrue(SettingsSearch.matches("Größe", "grösse"), "ss finds ß");
		assertTrue(SettingsSearch.matches("Größe", "GROSSE"), "capitals find ß");
		assertTrue(SettingsSearch.matches("Leistengrösse", "größe"), "ß finds ss");
		// French Cœur typed without the joined letters
		assertTrue(SettingsSearch.matches("Cœur", "coeur"), "oe finds œ");
		assertFalse(SettingsSearch.matches("Größe", "grosser"));
	}

	@Test
	void accentsNiqqudAndFinalLettersAreFolded() {
		assertTrue(SettingsSearch.matches("M\u00fasica", "musica"));
		assertTrue(SettingsSearch.matches("Music", "m\u00fasic"));
		assertTrue(SettingsSearch.matches("\u05e9\u05dc\u05d5\u05dd", "\u05e9\u05dc\u05d5\u05de"));
		assertTrue(SettingsSearch.matches("\u05e9\u05dc\u05d5\u05de", "\u05e9\u05dc\u05d5\u05dd"));
		assertTrue(SettingsSearch.matches("\u05e9\u05c1\u05b8\u05dc\u05d5\u05b9\u05dd", "\u05e9\u05dc\u05d5\u05dd"));
	}

	@Test
	void turkishDotlessAndDottedIFindI() {
		// A Turkish keyboard types \u0131 (and \u0130 for the capital of i): as with accents, they find the plain i
		assertTrue(SettingsSearch.matches("Lyrics", "lyr\u0131cs"), "\u0131 finds i");
		assertTrue(SettingsSearch.matches("Lyrics", "LYR\u0130CS"), "\u0130 finds i");
		assertTrue(SettingsSearch.matches("Lyr\u0131cs", "lyrics"), "and i finds \u0131");
		assertTrue(SettingsSearch.matches("Glow", "GLOW"));
		assertFalse(SettingsSearch.matches("Lyrics", "lyr\u0131x"));
	}

	@Test
	void fullWidthLettersFromAJapaneseOrChineseKeyboardFindThePlainOnes() {
		// With the input method in full-width mode, Latin letters and digits come out full width: "ｓｐｏｔｉｆｙ"
		assertTrue(SettingsSearch.matches("Spotify", "ｓｐｏｔｉｆｙ"), "full-width letters find plain ones");
		assertTrue(SettingsSearch.matches("Spotify", "ＳＰＯＴＩＦＹ"), "and full-width capitals");
		assertTrue(SettingsSearch.matches("Opacity 100%", "１００"), "full-width digits find plain ones");
		// Half-width katakana find the usual ones, and the other way round
		assertTrue(SettingsSearch.matches("カラー", "ｶﾗｰ"), "half-width katakana find katakana");
		assertTrue(SettingsSearch.matches("ｶﾗｰ", "カラー"));
		assertFalse(SettingsSearch.matches("Spotify", "ｓｐｏｔｉｆｘ"));
	}
}
