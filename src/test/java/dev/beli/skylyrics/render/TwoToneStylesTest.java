package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import java.nio.file.Path;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Two-tone gives every letter of a line its own colour, and its glow its own colour too, so a line needs as many Styles as
 * it has letters, twice. They are the same from frame to frame: each must be built once and then found again, not built
 * anew for every letter of every glow copy of every frame (the frame-time study, finding 3).
 */
class TwoToneStylesTest {
	@TempDir
	Path dir;

	@AfterEach
	void defaults() throws Exception {
		RendererRig.forgetConfig();
	}

	@Test
	void aLineOfColoursIsBuiltOnceNotEveryRound() {
		LyricsRenderer.ColorStyles styles = new LyricsRenderer.ColorStyles();
		// A 40-letter line in Two-tone: 40 face colours and 40 glow colours, asked for in the same order every frame
		for (int round = 0; round < 3; round++) {
			for (int c = 0; c < 80; c++) {
				assertEquals(Style.EMPTY.withColor(0x102030 + c * 0x010203), styles.of(Style.EMPTY, 0x102030 + c * 0x010203));
			}
		}
		assertEquals(80, styles.made, "Styles built for 80 colours asked for three times");
	}

	@Test
	void anotherBaseStillStartsAfresh() {
		LyricsRenderer.ColorStyles styles = new LyricsRenderer.ColorStyles();
		Style bold = Style.EMPTY.withBold(true);
		for (int c = 0; c < 80; c++) {
			styles.of(Style.EMPTY, c);
		}
		for (int c = 0; c < 80; c++) {
			assertEquals(bold.withColor(c), styles.of(bold, c));
		}
	}

	/** Walks every text it is handed, as the game does, counting the letters of the face and of the glow copies. */
	private static final class Walker implements LyricsRenderer.Canvas {
		int faceLetters, glowLetters;

		@Override
		public void push(float x, float y, float scale, float angle) {
		}

		@Override
		public void pop() {
		}

		@Override
		public void letters(float x, float y, FormattedCharSequence seq, boolean shadow, int argb, int behind) {
			seq.accept((i, style, cp) -> {
				if (behind == 0) {
					faceLetters++;
				} else {
					glowLetters++;
				}
				return true;
			});
		}
	}

	private static SkyLyricsConfig twoTone(SkyLyricsConfig.Layout layout) {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.layout = layout;
		cfg.twoTone = true;
		cfg.toneColor = 0x33CCFF;
		cfg.glow = 1f;
		return cfg;
	}

	@Test
	void aTwoToneFrameWithGlowBuildsNoStylesOnceWarm() throws Exception {
		try (RendererRig rig = new RendererRig(twoTone(SkyLyricsConfig.Layout.LINES), dir)) {
			Walker walker = new Walker();
			rig.canvas = walker;
			rig.daylight(0);
			rig.show(RendererRig.song(1, 6));
			long time = 1000L + 2 * 4000L + 1800; // well into the third line, its neighbours in view
			rig.frame(time);
			rig.frame(time);
			LyricsRenderer.ColorStyles styles = (LyricsRenderer.ColorStyles) rig.get("colors");
			int askedBefore = styles.asked, madeBefore = styles.made;
			walker.faceLetters = 0;
			walker.glowLetters = 0;
			rig.frame(time);
			int asked = styles.asked - askedBefore, made = styles.made - madeBefore;
			assertTrue(walker.glowLetters >= 3 * walker.faceLetters,
					"the frame must draw glow copies: " + walker.glowLetters + " glow letters, " + walker.faceLetters + " face letters");
			assertEquals(0, made, "Styles built in a frame the same as the last (" + walker.faceLetters + " letters)");
			// The face asks once per letter and each run's glow once per letter, however many copies the glow has
			assertTrue(asked <= 2 * walker.faceLetters,
					asked + " Style lookups for " + walker.faceLetters + " letters and " + walker.glowLetters + " glow letters");
		}
	}
}
