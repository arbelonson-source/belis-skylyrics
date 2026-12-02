package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.text.BreakIterator;

import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Style;
import org.junit.jupiter.api.Test;

/**
 * Odd songs on the Record card and the Top bar (NowPlayingHud.clip is what both cut their title and artist with):
 * 500-letter names, emoji and accents, an artist that is missing, and a changed room (a changed GUI scale makes the card
 * and the pill a different width).
 */
class OddSongCardBarTest {
	private static final Font FONT = new LinesFrameGarbageTest.SixFont();
	private static final Style STYLE = Style.EMPTY;

	private static float width(String text) {
		return LyricsFont.cachedWidth(FONT, STYLE, text);
	}

	@Test
	void aFiveHundredLetterNameIsCutToTheRoomWithAnEllipsis() {
		String title = "Title ".repeat(84).substring(0, 500);
		String cut = NowPlayingHud.clip(FONT, STYLE, title, 130);
		assertTrue(cut.endsWith("…"), cut);
		assertTrue(width(cut) <= 130, "fits: " + width(cut));
		assertTrue(cut.length() > 10, "keeps what fits: " + cut);
	}

	/** The card and the bar together cut a long title, artist and the two side lines every frame; none may be cut twice. */
	@Test
	void theCutOfALongNameIsKeptFromFrameToFrame() {
		String title = "T".repeat(500), artist = "A".repeat(500), above = "B".repeat(500), below = "C".repeat(500);
		String[] first = new String[5];
		for (int frame = 0; frame < 5; frame++) {
			String[] now = {NowPlayingHud.clip(FONT, STYLE, title, 130), NowPlayingHud.clip(FONT, STYLE, artist, 130),
					NowPlayingHud.clip(FONT, STYLE, above, 175), NowPlayingHud.clip(FONT, STYLE, below, 175),
					NowPlayingHud.clip(FONT, STYLE, title + " · " + artist, 300)};
			if (frame == 0) {
				first = now;
			}
			for (int i = 0; i < now.length; i++) {
				assertSame(first[i], now[i], "text " + i + " in frame " + frame + " is the cut of the frame before");
			}
		}
	}

	@Test
	void aCutNeverSplitsAnEmojiOrALetterWithItsAccents() {
		String[] names = {"👨‍👩‍👧‍👦".repeat(60), "é".repeat(200), "🇮🇱🇯🇵".repeat(80), "á̂̃b".repeat(100),
				"👍🏽".repeat(100), "x" + "👨‍👩‍👧‍👦".repeat(30) + "y"};
		for (String name : names) {
			for (int room = 20; room < 400; room += 7) {
				String cut = NowPlayingHud.clip(FONT, STYLE, name, room);
				if (cut.equals(name)) {
					continue;
				}
				assertTrue(cut.endsWith("…"), cut);
				String kept = cut.substring(0, cut.length() - 1);
				assertTrue(name.startsWith(kept), "a start of the name");
				BreakIterator it = BreakIterator.getCharacterInstance();
				it.setText(name);
				assertTrue(kept.isEmpty() || it.isBoundary(kept.length()), "cut inside a character at " + kept.length() + " of " + name.length());
				assertTrue(width(cut) <= room, "fits " + room);
			}
		}
	}

	@Test
	void aMissingArtistLeavesNoSeparatorOrBy() {
		assertEquals("", NowPlayingHud.subText("", "", ""));
		assertEquals("no lyrics", NowPlayingHud.subText("", "no lyrics", ""));
		assertTrue(!NowPlayingHud.subText("", "finding lyrics…", "Demo").startsWith(" "));
	}

	/** A changed GUI scale gives the card and the pill another width: the cut follows it, and going back gives the first cut. */
	@Test
	void aNewRoomGivesANewCutNotTheOldOne() {
		String title = "Title ".repeat(84);
		String narrow = NowPlayingHud.clip(FONT, STYLE, title, 100), wide = NowPlayingHud.clip(FONT, STYLE, title, 200);
		assertNotEquals(narrow, wide);
		assertTrue(width(narrow) <= 100 && width(wide) <= 200 && width(wide) > 100);
		assertEquals(narrow, NowPlayingHud.clip(FONT, STYLE, title, 100));
	}
}
