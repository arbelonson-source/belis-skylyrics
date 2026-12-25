package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.beli.skylyrics.render.PhotoPlan.Step;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The photo key: one press is one clean picture, and the player's own F1 is the same afterwards whatever happens. */
class PhotoPlanTest {
	private static final long FRAME = 16_000_000L;

	/** The steps of the next {@code frames} frames, {@code frameNs} apart, with a world on screen and no menu. */
	private static List<Step> play(PhotoPlan plan, int frames, long frameNs, boolean shaders) {
		List<Step> steps = new ArrayList<>();
		for (int i = 0; i < frames; i++) {
			steps.add(plan.next(true, shaders, false, i * frameNs));
		}
		return steps;
	}

	private static int shots(List<Step> steps) {
		return (int) steps.stream().filter(s -> s == Step.SHOOT).count();
	}

	@Test
	void nothingHappensUntilTheKeyIsPressed() {
		PhotoPlan plan = new PhotoPlan();
		assertFalse(plan.waiting());
		assertEquals(0, shots(play(plan, 100, FRAME, false)));
	}

	@Test
	void onePressTakesOnePicture() {
		for (boolean shaders : new boolean[] {false, true}) {
			PhotoPlan plan = new PhotoPlan();
			plan.press(0);
			assertTrue(plan.waiting());
			assertEquals(1, shots(play(plan, 200, FRAME, shaders)), "shaders " + shaders);
			assertFalse(plan.waiting(), "shaders " + shaders);
		}
	}

	@Test
	void theHudIsAlreadyGoneAFrameBeforeThePicture() {
		// 26.1 and later work the HUD out before the world: the first frame still holds the lyrics of the one before it
		PhotoPlan plan = new PhotoPlan();
		plan.press(0);
		assertEquals(List.of(Step.SETTLE, Step.SHOOT, Step.NONE), play(plan, 3, FRAME, false));
	}

	@Test
	void aShaderPackGetsTimeToForgetTheHand() {
		// Packs blend each frame with the ones before it: a picture right after the hand goes would show its ghost
		PhotoPlan plan = new PhotoPlan();
		plan.press(0);
		List<Step> steps = play(plan, 30, FRAME, true);
		assertEquals(PhotoPlan.SETTLE_SHADERS, steps.indexOf(Step.SHOOT));
		assertTrue(steps.subList(0, PhotoPlan.SETTLE_SHADERS).stream().allMatch(s -> s == Step.SETTLE));
	}

	@Test
	void aSlowGameDoesNotWaitLongForAShaderPack() {
		PhotoPlan plan = new PhotoPlan();
		plan.press(0);
		List<Step> steps = play(plan, 30, 200_000_000L, true); // 5 frames a second
		assertEquals(3, steps.indexOf(Step.SHOOT), "0.6 s, the first frame past half a second");
		plan.press(0);
		assertEquals(List.of(Step.SETTLE, Step.SHOOT), play(plan, 2, 1_500_000_000L, true), "still one frame to settle");
	}

	@Test
	void lyricsThatF1HadHiddenAreFadedInBeforeThePicture() {
		PhotoPlan plan = new PhotoPlan();
		plan.press(0);
		assertEquals(Step.SETTLE, plan.next(true, false, false, 0), "F1 still hid them in the last frame");
		for (int i = 1; i <= 20; i++) {
			assertEquals(Step.SETTLE, plan.next(true, false, true, i * FRAME), "frame " + i);
		}
		assertEquals(Step.SHOOT, plan.next(true, false, false, 21 * FRAME));
		// Lyrics that never get there (paused, a cave) don't hold the picture back for good
		plan.press(0);
		int frames = 0;
		while (plan.next(true, false, true, frames * FRAME) == Step.SETTLE) {
			frames++;
		}
		assertEquals(PhotoPlan.SETTLE_NS / FRAME + 1, frames);
	}

	@Test
	void lyricsFadingInAtAFewFramesASecondAreNotCaughtHalfThere() {
		// The lyrics' fade counts a slow frame as 0.1 s at most and takes a third of a second of those: four frames
		for (long frame : new long[] {250_000_000L, 1_000_000_000L}) {
			PhotoPlan plan = new PhotoPlan();
			plan.press(0);
			float shown = 0;
			for (int i = 0; plan.next(true, false, i > 0 && shown < 1, i * frame) == Step.SETTLE; i++) {
				shown = Math.min(1, shown + 0.1f * 3);
			}
			assertEquals(1, shown, frame / 1_000_000 + " ms a frame");
		}
	}

	@Test
	void pressingAgainWhileOneIsOnItsWayStillTakesOne() {
		PhotoPlan plan = new PhotoPlan();
		plan.press(0);
		plan.next(true, true, false, 0);
		plan.press(FRAME);
		List<Step> steps = new ArrayList<>();
		for (int i = 1; i < 40; i++) {
			steps.add(plan.next(true, true, false, i * FRAME));
		}
		assertEquals(1, shots(steps));
		assertEquals(PhotoPlan.SETTLE_SHADERS - 1, steps.indexOf(Step.SHOOT), "the second press must not start the wait again");
	}

	@Test
	void aMenuOrALeftWorldInBetweenDropsThePicture() {
		PhotoPlan plan = new PhotoPlan();
		plan.press(0);
		assertEquals(Step.SETTLE, plan.next(true, false, false, 0));
		assertEquals(Step.NONE, plan.next(false, false, false, FRAME));
		assertFalse(plan.waiting());
		// Back in the world: no late picture
		assertEquals(Step.NONE, plan.next(true, false, false, 2 * FRAME));
		// The next press starts afresh
		plan.press(3 * FRAME);
		assertEquals(Step.SETTLE, plan.next(true, false, false, 3 * FRAME));
		assertEquals(Step.SHOOT, plan.next(true, false, false, 4 * FRAME));
	}

	@Test
	void aPressNobodyCouldActOnIsForgotten() {
		PhotoPlan plan = new PhotoPlan();
		plan.press(0);
		assertEquals(Step.NONE, plan.next(true, false, false, PhotoPlan.FORGET_NS + 1), "a picture seconds after the press surprises");
		assertFalse(plan.waiting());
	}

	@Test
	void aPictureCutShortHalfWayIsForgottenToo() {
		// An error elsewhere can keep the photo key from its frames for seconds: no picture out of nowhere afterwards
		PhotoPlan plan = new PhotoPlan();
		plan.press(0);
		assertEquals(Step.SETTLE, plan.next(true, true, false, 0));
		assertEquals(Step.NONE, plan.next(true, true, false, 5_000_000_000L));
		assertFalse(plan.waiting());
	}

	@Test
	void theClockMayStartAnywhere() {
		// System.nanoTime may be negative, or roll over
		PhotoPlan plan = new PhotoPlan();
		long start = Long.MAX_VALUE - FRAME / 2;
		plan.press(start);
		assertEquals(Step.SETTLE, plan.next(true, false, false, start));
		assertEquals(Step.SHOOT, plan.next(true, false, false, start + FRAME));
	}

	/** One photo frame as the game runs it: the HUD's hidden flag before, while drawing, and after. */
	private static boolean[] frame(PhotoPlan plan, boolean f1, boolean f1WhileDrawing) {
		boolean hidden = f1;
		if (plan.hides(hidden)) {
			hidden = !hidden;
		}
		boolean drawn = hidden;
		if (f1WhileDrawing) {
			hidden = !hidden;
		}
		if (plan.shows(hidden)) {
			hidden = !hidden;
		}
		return new boolean[] {drawn, hidden};
	}

	@Test
	void theHudIsHiddenForThePictureAndF1IsAsThePlayerHadIt() {
		PhotoPlan plan = new PhotoPlan();
		for (boolean f1 : new boolean[] {false, true}) {
			boolean[] after = frame(plan, f1, false);
			assertTrue(after[0], "hidden while drawing, F1 " + f1);
			assertEquals(f1, after[1], "afterwards, F1 " + f1);
		}
	}

	@Test
	void showingTheHudTwiceNeverHidesIt() {
		// The frame failed and both the failure's path and the next frame clean up
		PhotoPlan plan = new PhotoPlan();
		assertTrue(plan.hides(false));
		assertTrue(plan.shows(true));
		assertFalse(plan.shows(false));
		assertFalse(plan.shows(true), "the player's own F1 since then stays");
	}

	@Test
	void aHudAnotherModShowedAgainMeanwhileStaysShown() {
		assertFalse(frame(new PhotoPlan(), false, true)[1]);
	}
}
