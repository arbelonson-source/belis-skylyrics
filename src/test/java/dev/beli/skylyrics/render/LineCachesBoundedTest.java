package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.lyrics.LyricLine;
import dev.beli.skylyrics.lyrics.Lyrics;

/**
 * Every per-song cache of the lyrics renderer stays small however long the session or the song: the wrapped rows, the
 * letter offsets of a row (both directions), the per-line facts, the Arc layouts and spots are all found by a line's text
 * and are dropped when another song shows. The renderer is driven the way the game drives it (a song handed over through
 * {@code takeLyrics}, then a Draw built and drawn each frame), with every letter 6 wide and nothing drawn anywhere.
 *
 * <p>Limits stated here: a cache holds at most what the shown song's lines come to ({@link #LINES_CACHES} entries per
 * line, {@link #ROWS_PER_LINE} rows per line), a song shown after it starts from empty, and the Arc spots are the line
 * being sung and the one leaving, no more. (The lyrics parser itself never lets a song past 5,000 lines of 500 letters.)
 */
class LineCachesBoundedTest {
	@TempDir
	Path dir;

	/** Per line: its own entry in the wrapped rows, the line facts and the Arc layouts. */
	static final int LINES_CACHES = 1;
	/** A made-up line of about 40 letters wraps into two rows at 6 px a letter in 190 px; three is the stated room. */
	static final int ROWS_PER_LINE = 3;
	/** The blank text a frame asks about when a neighbour line is missing, and one more for the row of it. */
	static final int SLACK = 2;

	private RendererRig rig(SkyLyricsConfig cfg) throws Exception {
		return new RendererRig(cfg, dir);
	}

	/** The size of each per-song cache, by name. */
	private static int[] sizes(RendererRig rig) throws Exception {
		return new int[] {rig.map("wrapCache").size(), rig.map("offsetCache").size(), rig.map("offsetCacheRtl").size(),
				rig.map("infoCache").size(), rig.map("arcCache").size(), rig.map("arcAnchors").size()};
	}

	private static void keepMost(int[] most, RendererRig rig) throws Exception {
		int[] sizes = sizes(rig);
		for (int c = 0; c < most.length; c++) {
			most[c] = Math.max(most[c], sizes[c]);
		}
	}

	private static final String[] NAMES = {"wrapCache", "offsetCache", "offsetCacheRtl", "infoCache", "arcCache", "arcAnchors"};

	@AfterEach
	void defaults() throws Exception {
		RendererRig.forgetConfig();
	}

	private static SkyLyricsConfig cfg(SkyLyricsConfig.Layout layout, SkyLyricsConfig.Animation animation, boolean uppercase) {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.layout = layout;
		cfg.animation = animation;
		cfg.uppercase = uppercase;
		return cfg;
	}

	/** Plays a song through; returns the most each cache held. */
	private static int[] playThrough(RendererRig rig, int lines) throws Exception {
		int[] most = new int[NAMES.length];
		rig.playThrough(lines, () -> keepMost(most, rig));
		return most;
	}

	private static String report(int[] most) {
		StringBuilder out = new StringBuilder();
		for (int c = 0; c < most.length; c++) {
			out.append(NAMES[c]).append('=').append(most[c]).append(' ');
		}
		return out.toString();
	}

	/** The size limits of the per-song caches for a song of {@code lines} lines. */
	private static void assertWithinTheSong(String what, int[] most, int lines) {
		System.out.println(what + ": " + report(most));
		// The caches were really used: the layout asked for every line, so a test that finds them empty proves nothing
		if (what.startsWith("ARC")) {
			assertTrue(most[4] >= lines && most[5] >= 1, what + " arc layouts were made: " + report(most));
		} else {
			assertTrue(most[0] >= lines && most[1] >= lines && most[3] >= lines, what + " rows were wrapped and measured: " + report(most));
		}
		assertTrue(most[0] <= lines * LINES_CACHES + SLACK, what + " wrapped rows: " + report(most));
		assertTrue(most[1] <= lines * ROWS_PER_LINE + SLACK, what + " row offsets: " + report(most));
		assertTrue(most[2] <= lines * ROWS_PER_LINE + SLACK, what + " right-to-left row offsets: " + report(most));
		assertTrue(most[3] <= lines * LINES_CACHES + SLACK, what + " line facts: " + report(most));
		assertTrue(most[4] <= lines * LINES_CACHES + SLACK, what + " arc layouts: " + report(most));
		assertTrue(most[5] <= 2, what + " arc spots (the line sung and the one leaving): " + report(most));
	}

	/** A 5,000-line song, played to its end, in every layout and animation: nothing is kept but its own lines. */
	@Test
	void aFiveThousandLineSongKeepsNoMoreThanItsOwnLines() throws Exception {
		for (SkyLyricsConfig.Layout layout : new SkyLyricsConfig.Layout[] {SkyLyricsConfig.Layout.LINES, SkyLyricsConfig.Layout.ARC}) {
			for (SkyLyricsConfig.Animation animation : SkyLyricsConfig.Animation.values()) {
				if (layout == SkyLyricsConfig.Layout.ARC && animation != SkyLyricsConfig.Animation.WORDS) {
					continue; // the animation is a Lines setting; the Arc layout ignores it
				}
				// The full length once per layout; the other animations draw the same caches, so a shorter song shows them
				int lines = animation == SkyLyricsConfig.Animation.WORDS ? 5000 : 600;
				try (RendererRig rig = rig(cfg(layout, animation, false))) {
					rig.show(RendererRig.song(1, lines));
					assertWithinTheSong(layout + "/" + animation + " " + lines + " lines", playThrough(rig, lines), lines);
				}
			}
		}
	}

	/** All caps asks the same caches for the capitals of each line; they stay within the song too. */
	@Test
	void aSongInCapitalsKeepsNoMoreThanItsOwnLines() throws Exception {
		for (SkyLyricsConfig.Layout layout : new SkyLyricsConfig.Layout[] {SkyLyricsConfig.Layout.LINES, SkyLyricsConfig.Layout.ARC}) {
			try (RendererRig rig = rig(cfg(layout, SkyLyricsConfig.Animation.WORDS, true))) {
				rig.show(RendererRig.song(1, 1000));
				assertWithinTheSong(layout + " in capitals", playThrough(rig, 1000), 1000);
			}
		}
	}

	/** 300 songs one after another, each played through: a song starts from empty caches, so nothing builds up with songs. */
	@Test
	void threeHundredSongsInARowLeaveNothingBehind() throws Exception {
		for (SkyLyricsConfig.Layout layout : new SkyLyricsConfig.Layout[] {SkyLyricsConfig.Layout.LINES, SkyLyricsConfig.Layout.ARC}) {
			try (RendererRig rig = rig(cfg(layout, SkyLyricsConfig.Animation.WORDS, false))) {
				int lines = 40;
				int[] most = new int[NAMES.length];
				for (int s = 0; s < 300; s++) {
					rig.show(RendererRig.song(s, lines));
					int[] fresh = sizes(rig);
					for (int c = 0; c < fresh.length; c++) {
						assertEquals(0, fresh[c], layout + " song " + s + ": " + NAMES[c] + " still holds the song before");
					}
					int[] songMost = playThrough(rig, lines);
					for (int c = 0; c < most.length; c++) {
						most[c] = Math.max(most[c], songMost[c]);
					}
				}
				assertWithinTheSong(layout + " 300 songs", most, lines);
			}
		}
	}

	/** A 2,000-letter line (and the short one after it), with spaces and without: the caches hold those two lines and the rows of the long one. */
	@Test
	void aTwoThousandLetterLineIsOneEntryAndItsRows() throws Exception {
		String spaced = "drifting ".repeat(223).substring(0, 2000);
		String solid = "w".repeat(2000);
		for (String text : new String[] {spaced, solid}) {
			Lyrics one = new Lyrics(List.of(new LyricLine(1000, text), new LyricLine(61_000, "the end")), true, false);
			for (SkyLyricsConfig.Layout layout : new SkyLyricsConfig.Layout[] {SkyLyricsConfig.Layout.LINES, SkyLyricsConfig.Layout.ARC}) {
				try (RendererRig rig = rig(cfg(layout, SkyLyricsConfig.Animation.WORDS, false))) {
					rig.show(one);
					int[] most = new int[NAMES.length];
					for (long into = 0; into < 60_000; into += 150) { // sung through, so the view scrolls along its rows
						rig.frame(1000 + into);
						keepMost(most, rig);
					}
					String what = layout + " " + (text == spaced ? "2000 letters with spaces" : "2000 letters in one word");
					System.out.println(what + ": " + report(most));
					assertTrue(layout == SkyLyricsConfig.Layout.ARC ? most[4] >= 1 : most[0] >= 1 && most[1] >= 1, what + " was cached: " + report(most));
					assertTrue(most[0] <= 2 + SLACK, what + ": " + report(most));
					assertTrue(most[3] <= 2 + SLACK, what + ": " + report(most));
					assertTrue(most[4] <= 2 + SLACK, what + ": " + report(most));
					assertTrue(most[5] <= 2, what + ": " + report(most));
					// A row is cached by its own text, and a line has no more rows than letters
					assertTrue(most[1] <= 2000 && most[2] <= 2000, what + ": " + report(most));
				}
			}
		}
	}
}
