package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FrameBudgetTest {
	private static final int UNCAPPED = 260;

	/** Runs the given seconds of frames at this frame rate. */
	private static void run(FrameBudget budget, float fps, float seconds, int limit) {
		for (float t = 0; t < seconds; t += 1 / fps) {
			budget.update(1 / fps, limit);
		}
	}

	@Test
	void smoothGameKeepsFullEffects() {
		FrameBudget budget = new FrameBudget();
		run(budget, 90, 30, UNCAPPED);
		assertFalse(budget.light());
		assertEquals(90, budget.fps(), 1);
	}

	@Test
	void aShortHitchIsIgnored() {
		FrameBudget budget = new FrameBudget();
		run(budget, 90, 5, UNCAPPED);
		run(budget, 20, 0.5f, UNCAPPED);
		run(budget, 90, 5, UNCAPPED);
		assertFalse(budget.light());
	}

	@Test
	void slowGameGoesLightThenComesBack() {
		FrameBudget budget = new FrameBudget();
		run(budget, 30, 3, UNCAPPED);
		assertTrue(budget.light());
		run(budget, 80, FrameBudget.FIRST_WAIT - 1, UNCAPPED);
		assertTrue(budget.light());
		run(budget, 80, 2, UNCAPPED);
		assertFalse(budget.light());
	}

	@Test
	void slowAgainSoonAfterWaitsLonger() {
		FrameBudget budget = new FrameBudget();
		run(budget, 30, 3, UNCAPPED);
		run(budget, 80, FrameBudget.FIRST_WAIT + 1, UNCAPPED);
		assertFalse(budget.light());
		run(budget, 30, 3, UNCAPPED); // the full effects were too much
		assertTrue(budget.light());
		run(budget, 80, FrameBudget.FIRST_WAIT + 1, UNCAPPED);
		assertTrue(budget.light(), "waits twice as long the second time");
		run(budget, 80, FrameBudget.FIRST_WAIT, UNCAPPED);
		assertFalse(budget.light());
	}

	@Test
	void aCappedGameIsNotSlow() {
		FrameBudget budget = new FrameBudget();
		run(budget, 30, 10, 30); // the player set 30 frames a second, or the game throttles in the background
		assertFalse(budget.light());
	}

	@Test
	void oneLongStallDoesNotGoLight() {
		FrameBudget budget = new FrameBudget();
		run(budget, 90, 5, UNCAPPED);
		for (int i = 0; i < 20; i++) { // a reload or a chunk burst: a single capped frame now and then among smooth ones
			budget.update(0.1f, UNCAPPED);
			budget.update(1 / 90f, UNCAPPED);
			assertEquals(90, budget.fps(), 5, "the stall is left out of the average");
			run(budget, 90, 1, UNCAPPED);
			assertFalse(budget.light());
		}
	}

	@Test
	void stallsEveryOtherFrameAreASlowGame() {
		FrameBudget budget = new FrameBudget();
		run(budget, 90, 5, UNCAPPED);
		for (int i = 0; i < 30; i++) { // 3.3 s of a game that hangs every second frame: about 18 frames a second
			budget.update(1 / 90f, UNCAPPED);
			budget.update(0.1f, UNCAPPED);
		}
		assertTrue(budget.light());
	}

	@Test
	void steadySlowFramesStillGoLight() {
		FrameBudget budget = new FrameBudget();
		run(budget, 90, 5, UNCAPPED);
		run(budget, 10, 2, UNCAPPED); // every frame is a "stall" size, but they keep coming
		assertTrue(budget.light());
	}

	@Test
	void aLateFrameNowAndThenStillBringsTheFullEffectsBack() {
		// VSync on a 60 Hz screen (Minecraft's default): every frame takes a sixtieth of a second, and now and then one
		// misses the screen's refresh and takes two. Each such frame takes the average under 58 for a third of a second,
		// which started the smooth time over, so after one slow moment the full effects never came back
		FrameBudget budget = new FrameBudget();
		run(budget, 60, 5, 120);
		run(budget, 30, 3, 120); // a slow moment: chunks loading
		assertTrue(budget.light());
		for (int i = 0; i < 20; i++) { // a minute of 60 frames a second with one late frame every 3 seconds
			run(budget, 60, 3, 120);
			budget.update(1 / 30f, 120);
		}
		assertFalse(budget.light());
	}

	@Test
	void aLongerDipStillStartsTheSmoothTimeOver() {
		FrameBudget budget = new FrameBudget();
		run(budget, 30, 3, UNCAPPED);
		assertTrue(budget.light());
		for (int i = 0; i < 30; i++) { // never smooth for the whole wait: most of a second slow every 4 seconds
			run(budget, 80, FrameBudget.FIRST_WAIT - 1, UNCAPPED);
			run(budget, 30, 0.8f, UNCAPPED);
		}
		assertTrue(budget.light());
	}

	@Test
	void forgiveClearsTheRelapseDoubling() {
		FrameBudget budget = new FrameBudget();
		run(budget, 30, 3, UNCAPPED);
		run(budget, 80, FrameBudget.FIRST_WAIT + 1, UNCAPPED);
		run(budget, 30, 3, UNCAPPED); // relapse: the wait is now doubled
		assertTrue(budget.light());
		budget.forgive();
		assertFalse(budget.light());
		run(budget, 30, 3, UNCAPPED);
		assertTrue(budget.light());
		run(budget, 80, FrameBudget.FIRST_WAIT + 1, UNCAPPED);
		assertFalse(budget.light(), "back to the first wait");
	}
}
