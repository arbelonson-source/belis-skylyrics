package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.beli.skylyrics.lyrics.LrcParser;
import dev.beli.skylyrics.lyrics.Lyrics;
import org.junit.jupiter.api.Test;

/**
 * The song time the layouts get is {@link LyricsRenderer#LEAD_MS} ahead, which only shows a line early. Every layout takes
 * it off before working out what's sung, so all of them light the same word at the same moment: World and Arc did, and
 * now Lines (and its Type animation) and the top bar do too.
 */
class KaraokeLeadTest {
	/** A 3-second line, short enough that the slowest-singing cap doesn't shorten it. */
	private static final Lyrics LYRICS = LrcParser.parseSynced(
			"[00:10.00]Over the silver water we go home\n[00:13.00]Under the quiet hill\n[00:20.00]End of the made up song\n");
	private static final long START = 10_000, LEAD = LyricsRenderer.LEAD_MS;

	@Test
	void theLineIsThreeSecondsLong() {
		assertEquals(13_000, LYRICS.sungEnd(0));
	}

	@Test
	void linesStartSweepingWhenTheLineIsSung() {
		assertEquals(0f, LyricsRenderer.linesSung(LYRICS, 0, START + LEAD), 1e-6f, "nothing sung at the line's own stamp");
		assertEquals(0.5f, LyricsRenderer.linesSung(LYRICS, 0, START + LEAD + 1_500), 1e-6f);
		assertEquals(1f, LyricsRenderer.linesSung(LYRICS, 0, 13_000 + LEAD), 1e-6f, "done when its time is up, not 150 ms early");
		assertTrue(LyricsRenderer.linesSung(LYRICS, 0, 13_000 + LEAD - 20) < 1f);
	}

	@Test
	void theBarStartsSweepingWhenTheLineIsSung() {
		assertEquals(0f, NowPlayingHud.barThrough(LYRICS, 0, START + LEAD), 1e-6f);
		assertEquals(0.5f, NowPlayingHud.barThrough(LYRICS, 0, START + LEAD + 1_500), 1e-6f);
		assertTrue(NowPlayingHud.barThrough(LYRICS, 0, 13_000 + LEAD - 20) < 1f);
		assertEquals(1f, NowPlayingHud.barThrough(LYRICS, 0, 13_000 + LEAD), 1e-6f);
	}

	/** Lines, the bar and Arc agree on how far through the line the singing is (Arc words come ARC_WORD_DELAY_MS later still). */
	@Test
	void layoutsAgree() {
		for (long t = START; t <= 13_500; t += 250) {
			float lines = Math.min(1, LyricsRenderer.linesSung(LYRICS, 0, t));
			float bar = NowPlayingHud.barThrough(LYRICS, 0, t);
			assertEquals(lines, bar, 1e-6f, "at " + t);
			// Arc's word timing: the word at a share of the line is sung when the song (less the lead) gets there
			long sungAt = t - LEAD;
			int share = Math.round(lines * 100);
			if (share > 0 && share < 100) {
				long word = LyricsRenderer.arcWordAt(share, 100, START, 13_000);
				assertTrue(Math.abs(word - sungAt) <= 30, "Arc's word at " + share + "% is due at " + word + ", the song is at " + sungAt);
			}
		}
	}
}
