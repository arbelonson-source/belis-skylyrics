package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** A held key is one tap, and a controller whose A is never said to be let go still taps line after line. */
class TapKeysTest {
	private static final long MS = 1_000_000L;
	private static final int ENTER = 257, SPACE = 32;

	@Test
	void aHeldKeyIsOnePress() {
		TapKeys keys = new TapKeys(0);
		assertFalse(keys.repeat(SPACE, 5_000 * MS));
		// The computer's first repeat after 0.66 s, then one every 33 ms
		for (long t = 5_660; t < 9_000; t += 33) {
			assertTrue(keys.repeat(SPACE, t * MS), "repeat at " + t);
		}
		keys.released(SPACE);
		assertFalse(keys.repeat(SPACE, 9_100 * MS), "pressed again at once");
	}

	@Test
	void theEnterThatOpenedTheScreenIsNoTapWhileItIsHeld() {
		TapKeys keys = new TapKeys(0);
		for (long t = 500; t < 4_000; t += 33) {
			assertTrue(keys.repeat(ENTER, t * MS), "repeat at " + t);
		}
		keys.released(ENTER);
		assertFalse(keys.repeat(ENTER, 4_100 * MS));
	}

	@Test
	void theEnterThatOpenedTheScreenAndWasLetGoCountsAtOnce() {
		TapKeys keys = new TapKeys(0);
		keys.released(ENTER);
		assertFalse(keys.repeat(ENTER, 300 * MS));
	}

	@Test
	void aControllerThatNeverSaysItLetGoStillTaps() {
		TapKeys keys = new TapKeys(0);
		for (long t = 3_000; t < 20_000; t += 1_200) {
			assertFalse(keys.repeat(ENTER, t * MS), "tap at " + t);
		}
	}

	@Test
	void anotherKeyIsAnotherPress() {
		TapKeys keys = new TapKeys(0);
		assertFalse(keys.repeat(SPACE, 2_000 * MS));
		assertFalse(keys.repeat(ENTER, 2_100 * MS));
	}
}
