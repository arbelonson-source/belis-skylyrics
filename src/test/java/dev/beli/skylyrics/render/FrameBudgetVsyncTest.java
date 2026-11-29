package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * With VSync on, the game can't run faster than the screen refreshes, whatever the frame rate limit says. On a screen under
 * 58 Hz the smoothed frame rate then never got past the mark for full effects, so one slow moment left the automatic
 * effects light for the rest of the game, and on a 30 Hz screen they went light at once.
 */
class FrameBudgetVsyncTest {
	/** Minecraft's own frame rate limit out of the box, and the slider's top end ("Unlimited"). */
	private static final int DEFAULT_LIMIT = 120, UNLIMITED = 260;
	private static final int[] SCREENS = {30, 48, 50, 60, 75, 144};

	/** Runs the given seconds of frames at this frame rate. */
	private static void run(FrameBudget budget, float fps, float seconds, int limit) {
		for (float t = 0; t < seconds; t += 1 / fps) {
			budget.update(1 / fps, limit);
		}
	}

	@Test
	void vsyncHoldsTheTargetToTheScreen() {
		for (int hz : SCREENS) {
			assertEquals(Math.min(DEFAULT_LIMIT, hz), FrameBudget.target(DEFAULT_LIMIT, true, hz), hz + " Hz, limit 120");
			assertEquals(hz, FrameBudget.target(UNLIMITED, true, hz), hz + " Hz, unlimited");
		}
	}

	@Test
	void withoutVsyncTheScreenDoesNotCount() {
		for (int hz : SCREENS) {
			assertEquals(DEFAULT_LIMIT, FrameBudget.target(DEFAULT_LIMIT, false, hz), hz + " Hz, limit 120");
			assertEquals(UNLIMITED, FrameBudget.target(UNLIMITED, false, hz), hz + " Hz, unlimited");
		}
	}

	@Test
	void aLimitUnderTheRefreshRateStillCounts() {
		assertEquals(30, FrameBudget.target(30, true, 144));
		assertEquals(60, FrameBudget.target(60, true, 75));
		assertEquals(45, FrameBudget.target(45, true, 48));
		// The game's own throttling (60 out of a world, 10 minimised or away) is in the limit it gives
		assertEquals(60, FrameBudget.target(60, true, 144));
		assertEquals(10, FrameBudget.target(10, true, 50));
	}

	@Test
	void anUnreadableScreenKeepsTheLimit() {
		assertEquals(DEFAULT_LIMIT, FrameBudget.target(DEFAULT_LIMIT, true, 0));
		assertEquals(DEFAULT_LIMIT, FrameBudget.target(DEFAULT_LIMIT, true, -1));
		assertEquals(DEFAULT_LIMIT, FrameBudget.target(DEFAULT_LIMIT, true, Float.NaN));
		assertEquals(UNLIMITED, FrameBudget.target(UNLIMITED, true, Float.POSITIVE_INFINITY));
	}

	@Test
	void anOddRefreshRateIsRounded() {
		assertEquals(60, FrameBudget.target(UNLIMITED, true, 59.94f));
		assertEquals(48, FrameBudget.target(UNLIMITED, true, 47.952f));
		assertEquals(1, FrameBudget.target(UNLIMITED, true, 0.2f), "a screen under 1 Hz is still read as one frame a second");
	}

	@ParameterizedTest(name = "{0} Hz")
	@ValueSource(ints = {30, 48, 50, 60, 75, 144})
	void aGameHeldToTheScreenKeepsFullEffects(int hz) {
		FrameBudget budget = new FrameBudget();
		run(budget, hz, 60, FrameBudget.target(DEFAULT_LIMIT, true, hz));
		assertFalse(budget.light(), hz + " Hz: a minute at the screen's own rate");
	}

	@ParameterizedTest(name = "{0} Hz")
	@ValueSource(ints = {30, 48, 50, 60, 75, 144})
	void fullEffectsComeBackAfterASlowMoment(int hz) {
		for (int limit : new int[] {DEFAULT_LIMIT, UNLIMITED}) {
			int target = FrameBudget.target(limit, true, hz);
			FrameBudget budget = new FrameBudget();
			run(budget, hz, 5, target);
			run(budget, Math.max(10, hz / 4f), 3, target); // a slow moment: chunks loading
			assertTrue(budget.light(), hz + " Hz, limit " + limit + ": light while slow");
			// Back to the screen's rate, with a frame now and then that misses the refresh and takes two, as with VSync
			for (int i = 0; i < 4; i++) {
				run(budget, hz, 3, target);
				budget.update(2f / hz, target);
			}
			assertFalse(budget.light(), hz + " Hz, limit " + limit + ": full effects back after 12 s at the screen's rate");
		}
	}

	@Test
	void withoutVsyncASlowGameStaysLightAsBefore() {
		// VSync off, unlimited: 50 frames a second is the game's own speed, not the screen's, and it stays light as it did
		FrameBudget budget = new FrameBudget();
		int target = FrameBudget.target(UNLIMITED, false, 50);
		run(budget, 80, 5, target);
		run(budget, 20, 3, target);
		assertTrue(budget.light());
		run(budget, 50, 60, target);
		assertTrue(budget.light());
	}

	@ParameterizedTest(name = "{0} Hz")
	@ValueSource(ints = {30, 48, 50, 60, 75, 144})
	void aSlowGameOnASlowScreenStillGoesLight(int hz) {
		int target = FrameBudget.target(DEFAULT_LIMIT, true, hz);
		FrameBudget budget = new FrameBudget();
		run(budget, hz, 5, target);
		float slow = Math.min(40, hz / 2.5f); // well under what the screen allows
		run(budget, slow, 3, target);
		assertTrue(budget.light(), hz + " Hz: " + slow + " frames a second is slow");
	}
}
