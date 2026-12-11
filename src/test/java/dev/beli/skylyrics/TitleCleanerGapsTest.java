package dev.beli.skylyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.media.TitleCleaner;
import dev.beli.skylyrics.media.Track;

/** The edges of "Artist【Song】Official MV" and of the Portuguese and Spanish video words, with made-up names. */
class TitleCleanerGapsTest {
	private static Track clean(String title, String channel) {
		return TitleCleaner.clean(new Track(title, channel, "", 200_000, "", "firefox"));
	}

	private static void asItWas(String title, String channel) {
		Track t = clean(title, channel);
		assertEquals(title, t.title(), title);
	}

	@Test
	void everyWordAboutTheVideoMayFollowTheBracket() {
		for (String rest : new String[] {"MV", "M/V", "HD", "4K", "HD MV", "正式版", "首播", "高清版", "超清版", "歌詞版", "官方正式版MV", "Official 4K Video"}) {
			Track t = clean("Mira Vale【Paper Lanterns】" + rest, "x");
			assertEquals("Paper Lanterns", t.title(), rest);
			assertEquals("Mira Vale", t.artist(), rest);
		}
	}

	@Test
	void aBracketThatNamesSomethingElseThanTheSongIsLeftAlone() {
		for (String inside : new String[] {"某劇片尾曲", "某劇片頭曲", "某劇插曲", "某劇主題歌", "Some Drama OST", "翻自某某", "Piano Cover",
				"Acoustic", "Night Remix", "伴奏", "Nightcore", "Miku"}) {
			asItWas("Mira Vale【" + inside + "】MV", "x");
		}
		asItWas("Mira Vale【Paper Lanterns】MV", "Paper Lanterns");
		asItWas("Mira Vale【Paper Lanterns】", "x");
	}

	@Test
	void anEmptyBracketNeverBecomesAnEmptySongName() {
		for (String inside : new String[] {"", " ", "   ", "\u3000"}) {
			// Spaces may be tidied, but the title stays
			String title = clean("Mira Vale【" + inside + "】MV", "x").title();
			assertTrue(title.startsWith("Mira Vale【"), "'" + inside + "' gave '" + title + "'");
		}
	}

	@Test
	void japaneseAndKoreanTitlesAndAutoMadeChannelsAreLeftAlone() {
		for (String artist : new String[] {"ミラ", "みら", "미라"}) {
			asItWas(artist + "【Paper Lanterns】MV", "x");
		}
		asItWas("Mira Vale【Paper Lanterns】MV", "Mira Vale - Topic");
		assertNotEquals("Mira Vale - Night", clean("Mira Vale - Night【Paper Lanterns】MV", "x").artist(), "a dash splits that one");
	}

	@Test
	void anAccentedVideoWordIsDroppedToo() {
		for (String tag : new String[] {"(Vídeo)", "(VÍDEO)", "- Vídeo Oficial", "| Vídeo Oficial"}) {
			assertEquals("Meu Abrigo", clean("Melim - Meu Abrigo " + tag, "Melim").title(), tag);
		}
	}
}
