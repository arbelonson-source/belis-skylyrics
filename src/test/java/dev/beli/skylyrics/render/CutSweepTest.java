package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.text.BreakIterator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.client.StringSplitter;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Style;
import net.minecraft.server.packs.resources.ResourceManager;
import org.junit.jupiter.api.Test;

/**
 * A song name cut to every possible room, from the whole name down to one unit: the cut never lands inside a character
 * as people see it (skin-tone emoji, family, flags, keycaps, accents, niqqud, harakat, Thai marks), it always ends in
 * "…" in reading order, and a Hebrew or Arabic cut is drawn with the "…" at the visual left end.
 */
class CutSweepTest {
	private static final StringSplitter ONE_EACH = new StringSplitter((cp, style) -> 1);

	private static final List<String> TEXTS = List.of(
		"a👍🏽b👍🏽c", "x👨‍👩‍👧y👨‍👩‍👧z", "🇯🇵🇰🇷🇮🇱 abc", "a🇯🇵🇰🇷b", "1️⃣2️⃣3️⃣ go",
		"café naïve", "việt nam việt",
		"שָׁלוֹם עֲלֵיכֶם שָׁלוֹם", "مَرْحَبًا بِكُمْ مَرْحَبًا", "لا إله إلا الله لا لا",
		"น้ำใจ กี่โมง น้ำใจ กี่โมง", "นี่คือเพลง ที่ฉันรัก");

	private static Set<Integer> boundaries(String text) {
		Set<Integer> out = new HashSet<>();
		BreakIterator it = BreakIterator.getCharacterInstance();
		it.setText(text);
		out.add(0);
		int b;
		while ((b = it.next()) != BreakIterator.DONE) {
			out.add(b);
		}
		return out;
	}

	private static String visual(String cut, boolean rtlGame) {
		Language before = Language.getInstance();
		Language.inject(ClientLanguage.loadFrom(ResourceManager.Empty.INSTANCE, List.of(), rtlGame));
		try {
			StringBuilder out = new StringBuilder();
			NowPlayingHud.visual(cut, Style.EMPTY).accept((i, style, cp) -> {
				out.appendCodePoint(cp);
				return true;
			});
			return out.toString();
		} finally {
			Language.inject(before);
		}
	}

	@Test
	void everyCutKeepsWholeCharactersAndEndsInAnEllipsis() {
		for (String text : TEXTS) {
			Set<Integer> ok = boundaries(text);
			int units = text.codePointCount(0, text.length());
			for (int room = units + 1; room >= 1; room--) {
				String cut = NowPlayingHud.cut(ONE_EACH, Style.EMPTY, text, room);
				assertTrue(cut.endsWith("…"), text + " room " + room + " -> " + cut);
				String body = cut.substring(0, cut.length() - 1);
				assertTrue(text.startsWith(body), text + " room " + room + " -> " + cut);
				assertTrue(ok.contains(body.length()), text + " room " + room + " splits a character: " + cut);
			}
		}
	}

	@Test
	void aCutHebrewOrArabicNameShowsTheEllipsisOnTheVisualLeft() {
		for (String text : List.of("שָׁלוֹם עֲלֵיכֶם שָׁלוֹם", "مَرْحَبًا بِكُمْ مَرْحَبًا", "لا إله إلا الله لا لا")) {
			int units = text.codePointCount(0, text.length());
			for (boolean rtlGame : new boolean[] {false, true}) {
				for (int room = units - 1; room >= 2; room--) {
					String cut = NowPlayingHud.cut(ONE_EACH, Style.EMPTY, text, room);
					String drawn = visual(cut, rtlGame);
					assertTrue(drawn.startsWith("…"), text + " room " + room + " rtlGame " + rtlGame + " drawn " + drawn);
				}
			}
		}
	}
}
