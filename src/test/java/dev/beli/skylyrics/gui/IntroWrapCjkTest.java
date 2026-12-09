package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.function.ToIntFunction;
import org.junit.jupiter.api.Test;

/** The tour's text wrapping on Japanese, which has no spaces to break at. */
class IntroWrapCjkTest {
	private static final ToIntFunction<String> WIDTH = s -> s.codePoints().map(cp -> cp > 0x2E80 ? 8 : 5).sum();

	@Test
	void aLongJapaneseTourSentenceStaysInsideTheCard() {
		String text = "Spotify Web（Premium…）を開いて、お好きな曲を再生すると、歌詞が空に浮かびます。「ライブラリ」からも曲を選べます。";
		for (int room = 90; room <= 280; room += 10) {
			List<String> rows = IntroScreen.wrapBy(text, room, WIDTH);
			for (String row : rows) {
				assertTrue(WIDTH.applyAsInt(row) <= room, row + " is wider than " + room);
			}
			for (int i = 1; i < rows.size(); i++) {
				assertTrue("、。」）！？ー・".indexOf(rows.get(i).charAt(0)) < 0, "row starts with a closing mark: " + rows);
			}
		}
	}

	@Test
	void englishTourTextIsWrappedAtSpacesOnly() {
		List<String> rows = IntroScreen.wrapBy("Play a song and the words appear in the sky above you", 120, WIDTH);
		assertTrue(rows.stream().allMatch(r -> !r.startsWith(" ") && !r.endsWith(" ")));
		assertTrue(String.join(" ", rows).equals("Play a song and the words appear in the sky above you"));
	}
}
