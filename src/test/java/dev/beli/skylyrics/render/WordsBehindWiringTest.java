package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.config.SkyLyricsConfig.Layout;
import dev.beli.skylyrics.config.SkyLyricsConfig.Placement;

/**
 * The noon shade as the game works it out each frame ({@code daylightStep}): by what is behind the words, aimed where
 * the words sit, not by the shade at the camera. The places are BehindWordsTest's, built as the test games build them.
 */
class WordsBehindWiringTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@TempDir
	Path dir;

	@AfterEach
	void forget() throws Exception {
		RendererRig.forgetConfig();
	}

	private static SkyLyricsConfig config(Layout layout) {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.layout = layout;
		cfg.placement = Placement.SKY;
		cfg.direction = SkyLyricsConfig.Direction.FOLLOW;
		cfg.viewLock = false;
		return cfg;
	}

	/**
	 * How much of the open sky is behind the words after two seconds of noon frames at 60 fps, singing the first line,
	 * the camera at the test games' eye looking along {@code camYaw}, {@code camPitch} and the Lines' spot at
	 * {@code linesPitch} above the horizon in front of it.
	 */
	private float skyViewAfter(Layout layout, BehindWords.Cells world, float camYaw, float camPitch, float linesPitch) throws Exception {
		SkyLyricsConfig cfg = config(layout);
		try (RendererRig rig = new RendererRig(cfg, dir)) {
			rig.show(RendererRig.song(1, 3));
			rig.set("anchorYaw", camYaw);
			rig.set("anchorPitch", linesPitch);
			for (int frame = 0; frame < 120; frame++) {
				rig.now += 16_666_667L;
				rig.lyrics.daylightStep(world, BehindWordsTest.EYE_X, BehindWordsTest.EYE_Y, BehindWordsTest.EYE_Z, camYaw, camPitch,
						RendererRig.FONT, cfg, 0, rig.now, 1 / 60f, 1, 1);
			}
			return (float) rig.get("skyView");
		}
	}

	@Test
	void fromTheShadeOfAHallTheWordsAreOverTheBrightView() throws Exception {
		BehindWordsTest.Grid hall = BehindWordsTest.hall();
		// The camera rule would say shade (pale words): the camera's own sky light is low
		assertEquals(0f, LyricsRenderer.skyView(hall.atEye()), "the shade at the camera");
		assertEquals(1f, skyViewAfter(Layout.LINES, hall, 0, 0, BehindWordsTest.UP), 1e-4f, "Lines over the sky outside");
		assertEquals(1f, skyViewAfter(Layout.ARC, hall, 0, 0, BehindWordsTest.UP), 1e-4f, "Retro's line over the sky outside");
	}

	/** A hill to the south with a cave 17 wide, 7 tall and 16 deep, the player 2.5 blocks outside its mouth looking in. */
	private static BehindWordsTest.Grid bigCaveMouth() {
		return new BehindWordsTest.Grid().fill(-20, 0, 3, 20, 20, 30, true).fill(-8, 0, 3, 8, 6, 18, false);
	}

	@Test
	void atACaveMouthTheWordsAreOverTheDarkInside() throws Exception {
		BehindWordsTest.Grid mouth = bigCaveMouth();
		// The camera rule would say open sky (dark words): the camera itself is under the sky
		assertEquals(1f, LyricsRenderer.skyView(mouth.atEye()), "the open sky at the camera");
		assertEquals(0f, skyViewAfter(Layout.LINES, mouth, 0, 0, 0), 1e-4f, "Lines at Height 0, over the cave");
		assertEquals(0f, skyViewAfter(Layout.ARC, mouth, 0, 6.5f, 0), 1e-4f, "Retro looking a little down into the cave");
	}

	@Test
	void outsideTheOverworldOnlyTheDaylightCounts() throws Exception {
		SkyLyricsConfig cfg = config(Layout.LINES);
		try (RendererRig rig = new RendererRig(cfg, dir)) {
			rig.show(RendererRig.song(1, 3));
			rig.lyrics.daylightStep(null, 0, 0, 0, 0, 0, RendererRig.FONT, cfg, 0, rig.now, 1, 0, 0);
			assertEquals(1f, (float) rig.get("skyView"));
			assertEquals(0f, (float) rig.get("daylight"));
		}
	}

	/** A low open shed: a roof 3 over the feet, 17 x 17, open all round, the player in its middle. */
	private static BehindWordsTest.Grid shed() {
		return new BehindWordsTest.Grid().fill(-8, 3, -8, 8, 3, 8, true);
	}

	@Test
	void retroBetweenLinesAimsWhereItsNextLineWillSit() throws Exception {
		// Retro under a low shed, looking out level at the bright land: its lines sit just above where you look, over the
		// land. With no line placed yet (the first frame of a line, a gap, a break) the Lines' spot 22 up is the shed's roof
		BehindWordsTest.Grid shed = shed();
		assertEquals(0f, LyricsRenderer.skyView(BehindWords.behind(shed, BehindWordsTest.EYE_X, BehindWordsTest.EYE_Y, BehindWordsTest.EYE_Z, 0,
				BehindWordsTest.UP)), "the Lines' spot is the roof");
		assertEquals(1f, skyViewAfter(Layout.ARC, shed, 0, 0, BehindWordsTest.UP), 1e-4f, "Retro, no line placed yet");
		assertEquals(0f, skyViewAfter(Layout.LINES, shed, 0, 0, BehindWordsTest.UP), 1e-4f, "Lines do sit on the roof");
	}

	@Test
	void wordsDirection() {
		float[] arc = {40, -10};
		// Lines: the Lines' spot; the World words: where you look
		assertArrayEquals(new float[] {5, -22}, LyricsRenderer.wordsDirection(Layout.LINES, false, null, false, 5, -22, 90, 10));
		assertArrayEquals(new float[] {90, 10}, LyricsRenderer.wordsDirection(Layout.WORLD, false, null, false, 5, -22, 90, 10));
		// Arc: the line's own spot when it has one
		assertArrayEquals(arc, LyricsRenderer.wordsDirection(Layout.ARC, false, arc, false, 5, -22, 90, 10));
		assertArrayEquals(arc, LyricsRenderer.wordsDirection(Layout.ARC, false, arc, true, 5, -22, 90, 10));
		// Without one: where a new line is put, 5 to 8 degrees above the look, or by a compass direction or the View lock
		float[] next = LyricsRenderer.wordsDirection(Layout.ARC, false, null, false, 5, -22, 90, 10);
		assertEquals(90, next[0]);
		assertTrue(next[1] <= 10 - 5 && next[1] >= 10 - 8, "a little above the look: " + next[1]);
		assertArrayEquals(new float[] {5, -22}, LyricsRenderer.wordsDirection(Layout.ARC, false, null, true, 5, -22, 90, 10));
		// An instrumental song's note line sits at the Lines' spot in every layout
		for (Layout layout : Layout.values()) {
			assertArrayEquals(new float[] {5, -22}, LyricsRenderer.wordsDirection(layout, true, arc, false, 5, -22, 90, 10), layout.name());
		}
		// A spot that isn't a number yet (the first frame): where you look
		assertArrayEquals(new float[] {90, 10}, LyricsRenderer.wordsDirection(Layout.LINES, false, null, false, Float.NaN, -22, 90, 10));
	}
}
