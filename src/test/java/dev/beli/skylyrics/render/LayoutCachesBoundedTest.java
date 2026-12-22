package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.lyrics.LyricLine;
import dev.beli.skylyrics.lyrics.Lyrics;

/**
 * The caches the layout code keeps for the whole life of the game (not per song) stay at their stated size however many
 * different rows are drawn: the letters of a row in display order (three of them: default direction, forced right to
 * left, forced left to right: 256 rows each), each row's word ranks and word bounds (64 rows each), the measured widths
 * (256 texts) and the colour styles (768: Two-tone needs one per letter). They are dropped least recently used first
 * (the colour styles all at once when full), so a 5,000-line song, 300 songs in a row or a 2,000-letter line push old
 * rows out instead of growing them.
 */
class LayoutCachesBoundedTest {
	@TempDir
	Path dir;

	static final int DISPLAY = 256, WORDS = 64, WIDTHS = 256, COLOURS = 768;

	@AfterEach
	void defaults() throws Exception {
		RendererRig.forgetConfig();
	}

	/** What the caches held, at most, while a song was drawn. */
	private static final class Most {
		int display, displayRtl, displayLtr, ranks, bounds, widths, colours;

		@Override
		public String toString() {
			return "Display " + display + "/" + displayRtl + "/" + displayLtr + " ranks " + ranks + " bounds " + bounds + " widths " + widths
					+ " colours " + colours;
		}

		void note(RendererRig rig) throws Exception {
			Class<?> display = LyricsRenderer.Display.class;
			this.display = Math.max(this.display, ((Map<?, ?>) RendererRig.staticField(display, "CACHE")).size());
			displayRtl = Math.max(displayRtl, ((Map<?, ?>) RendererRig.staticField(display, "CACHE_RTL")).size());
			displayLtr = Math.max(displayLtr, ((Map<?, ?>) RendererRig.staticField(display, "CACHE_LTR")).size());
			ranks = Math.max(ranks, ((Map<?, ?>) RendererRig.staticField(LyricsRenderer.class, "RANKS")).size());
			bounds = Math.max(bounds, ((Map<?, ?>) RendererRig.staticField(LyricsRenderer.class, "BOUNDS")).size());
			widths = Math.max(widths, ((WidthCache) RendererRig.staticField(LyricsFont.class, "WIDTHS")).size());
			Object styles = rig.get("colors");
			Field count = styles.getClass().getDeclaredField("count");
			count.setAccessible(true);
			colours = Math.max(colours, count.getInt(styles));
		}

		void assertBounded(String what) {
			System.out.println(what + ": " + this);
			assertTrue(display <= DISPLAY && displayRtl <= DISPLAY && displayLtr <= DISPLAY, what + " letters of a row: " + this);
			assertTrue(ranks <= WORDS, what + " word ranks: " + this);
			assertTrue(bounds <= WORDS, what + " word bounds: " + this);
			assertTrue(widths <= WIDTHS, what + " widths: " + this);
			assertTrue(colours <= COLOURS, what + " colours: " + this);
		}
	}

	/** Made-up lines, a third of them in Hebrew (drawn right to left), every one its own text. */
	private static Lyrics mixed(int number, int n) {
		List<LyricLine> lines = new ArrayList<>(n);
		for (int i = 0; i < n; i++) {
			String text = i % 3 == 0 ? "שורה " + i + " של שיר " + number + " נודדת מעל המים" : "Line " + i + " of song " + number + " drifts over silver water";
			lines.add(new LyricLine(1000L + i * 4000L, text));
		}
		return new Lyrics(lines, true, false);
	}

	private SkyLyricsConfig cfg(SkyLyricsConfig.Layout layout, SkyLyricsConfig.Animation animation) {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.layout = layout;
		cfg.animation = animation;
		cfg.twoTone = true;
		cfg.glow = 0.5f;
		cfg.growWord = true; // the word being sung swells: asks for each row's word bounds
		cfg.karaoke = true;
		return cfg;
	}

	/** Plays a song through with the lyrics colour changing every frame, as it does with a changing sky or a colour cycle. */
	private static Most play(RendererRig rig, int lines) throws Exception {
		Most most = new Most();
		int[] frame = {0};
		rig.playThrough(lines, () -> {
			rig.rgb = 0x202020 + (frame[0]++ * 0x1357) % 0xD0D0D0;
			most.note(rig);
		});
		return most;
	}

	/** A 5,000-line song in every layout and animation, in capitals and not: more different rows than the caches have room for. */
	@Test
	void aFiveThousandLineSongPushesOldRowsOut() throws Exception {
		for (SkyLyricsConfig.Layout layout : new SkyLyricsConfig.Layout[] {SkyLyricsConfig.Layout.LINES, SkyLyricsConfig.Layout.ARC}) {
			for (boolean caps : new boolean[] {false, true}) {
				for (SkyLyricsConfig.Animation animation : SkyLyricsConfig.Animation.values()) {
					if (layout == SkyLyricsConfig.Layout.ARC && animation != SkyLyricsConfig.Animation.WORDS) {
						continue;
					}
					int lines = animation == SkyLyricsConfig.Animation.WORDS ? 5000 : 600;
					SkyLyricsConfig cfg = cfg(layout, animation);
					cfg.uppercase = caps;
					try (RendererRig rig = new RendererRig(cfg, dir)) {
						rig.show(mixed(1, lines));
						Most most = play(rig, lines);
						String what = layout + "/" + animation + (caps ? " in capitals " : " ") + lines + " lines";
						most.assertBounded(what);
						if (lines == 5000) {
							// More rows went through than fit, so it is the limit that held them, not a lack of rows
							assertEquals(DISPLAY, most.displayRtl, what + " (letters of a row filled up): " + most);
							assertEquals(DISPLAY, most.displayLtr, what + " (letters of a row filled up): " + most);
							assertEquals(WORDS, most.ranks, what + " (word ranks filled up): " + most);
							assertEquals(WORDS, most.bounds, what + " (word bounds filled up): " + most);
							if (layout == SkyLyricsConfig.Layout.ARC) {
								assertEquals(COLOURS, most.colours, what + " (colours filled up): " + most);
							}
						}
					}
				}
			}
		}
	}

	/** 300 songs one after another: the caches keep to their size, not to the songs. */
	@Test
	void threeHundredSongsPushOldRowsOut() throws Exception {
		for (SkyLyricsConfig.Layout layout : new SkyLyricsConfig.Layout[] {SkyLyricsConfig.Layout.LINES, SkyLyricsConfig.Layout.ARC}) {
			try (RendererRig rig = new RendererRig(cfg(layout, SkyLyricsConfig.Animation.WORDS), dir)) {
				Most all = new Most();
				for (int s = 0; s < 300; s++) {
					rig.show(mixed(s, 40));
					Most most = play(rig, 40);
					all.display = Math.max(all.display, most.display);
					all.displayRtl = Math.max(all.displayRtl, most.displayRtl);
					all.displayLtr = Math.max(all.displayLtr, most.displayLtr);
					all.ranks = Math.max(all.ranks, most.ranks);
					all.bounds = Math.max(all.bounds, most.bounds);
					all.widths = Math.max(all.widths, most.widths);
					all.colours = Math.max(all.colours, most.colours);
				}
				all.assertBounded(layout + " 300 songs");
			}
		}
	}

	/** A 2,000-letter line: its rows are cached (each row's letters once), but only up to the limits, in English and in Hebrew. */
	@Test
	void aTwoThousandLetterLineStaysWithinTheLimits() throws Exception {
		String english = "drifting ".repeat(223).substring(0, 2000);
		String hebrew = "נודדת ".repeat(334).substring(0, 2000);
		String solid = "w".repeat(2000);
		for (String text : new String[] {english, hebrew, solid}) {
			Lyrics one = new Lyrics(List.of(new LyricLine(1000, text), new LyricLine(61_000, "the end")), true, false);
			for (SkyLyricsConfig.Layout layout : new SkyLyricsConfig.Layout[] {SkyLyricsConfig.Layout.LINES, SkyLyricsConfig.Layout.ARC}) {
				try (RendererRig rig = new RendererRig(cfg(layout, SkyLyricsConfig.Animation.WORDS), dir)) {
					rig.show(one);
					Most most = new Most();
					for (long into = 0; into < 60_000; into += 150) {
						rig.rgb = 0x202020 + (int) (into * 7 % 0xD0D0D0);
						rig.frame(1000 + into);
						most.note(rig);
					}
					most.assertBounded(layout + " 2000 letters (" + text.charAt(0) + ")");
				}
			}
		}
	}

	/**
	 * The two that the lyrics rows don't reach but the title cards and the bars do: the letters of a text in the default
	 * direction (a World title or any card word) and the measured widths, here asked for 5,000 different texts each.
	 */
	@Test
	void titlesAndWidthsPushOldOnesOut() throws Exception {
		WorldWords.measureHook = t -> t.length() * 4.0;
		try {
			WorldWords words = new WorldWords();
			words.seed(1);
			words.tune(7, 1.2f, 1, 1, 1, false, true, false, 1);
			net.minecraft.client.Camera camera = new net.minecraft.client.Camera();
			Most most = new Most();
			Class<?> display = LyricsRenderer.Display.class;
			Object widths = RendererRig.staticField(LyricsFont.class, "WIDTHS");
			int wide = 0;
			for (int i = 0; i < 5000; i++) {
				words.announce("Song title number " + i + " drifts", "Artist " + i, Float.NaN, Float.NaN, camera, RendererRig.FONT,
						net.minecraft.network.chat.Style.EMPTY, 1_000_000_000L + i * 1_000_000L);
				most.display = Math.max(most.display, ((Map<?, ?>) RendererRig.staticField(display, "CACHE")).size());
				LyricsFont.cachedWidth(RendererRig.FONT, net.minecraft.network.chat.Style.EMPTY, "A made-up bar text " + i);
				wide = Math.max(wide, ((WidthCache) widths).size());
			}
			System.out.println("5000 titles and widths: Display " + most.display + " widths " + wide);
			assertEquals(DISPLAY, most.display, "letters of a text in the default direction filled up and held");
			assertEquals(WIDTHS, wide, "measured widths filled up and held");
		} finally {
			WorldWords.measureHook = null;
		}
	}
}
