package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.beli.skylyrics.config.SkyLyricsConfig.Layer;
import org.junit.jupiter.api.Test;

class ScreenLayerTest {
	private static boolean wanted(Layer layer, boolean seeThrough, boolean shaders, boolean rain, boolean underground,
			boolean showUnderground) {
		return ScreenLayer.wanted(layer, seeThrough, shaders, rain, underground, showUnderground);
	}

	@Test
	void screenLayerIsAlwaysOnScreen() {
		for (int bits = 0; bits < 32; bits++) {
			assertTrue(wanted(Layer.SCREEN, (bits & 1) != 0, (bits & 2) != 0, (bits & 4) != 0, (bits & 8) != 0, (bits & 16) != 0));
		}
	}

	@Test
	void autoStaysInTheWorldWhenNothingCallsForTheScreen() {
		assertFalse(wanted(Layer.AUTO, false, false, false, false, true));
		assertFalse(wanted(Layer.AUTO, false, false, false, false, false));
	}

	@Test
	void autoGoesOnScreenForSeeThroughShadersOrRain() {
		assertTrue(wanted(Layer.AUTO, true, false, false, false, false));
		assertTrue(wanted(Layer.AUTO, false, true, false, false, false));
		assertTrue(wanted(Layer.AUTO, false, false, true, false, false));
	}

	@Test
	void undergroundMovesAutoOnScreenOnlyWhenAsked() {
		assertTrue(wanted(Layer.AUTO, false, false, false, true, true));
		assertFalse(wanted(Layer.AUTO, false, false, false, true, false));
	}

	@Test
	void rainUnderCoverLeavesTheLyricsToTheBlocks() {
		// Show underground too off and See through blocks off: rock and roofs are meant to hide the lyrics. Rain's fog
		// never reaches you under cover (the game thins it with the sky light where you are, to none under a roof), so
		// rain must not put them on top of the roof
		assertFalse(wanted(Layer.AUTO, false, false, true, true, false));
		// In the open the rain still puts them on screen, and under cover Show underground too still does
		assertTrue(wanted(Layer.AUTO, false, false, true, false, false));
		assertTrue(wanted(Layer.AUTO, false, false, true, true, true));
		assertFalse(wanted(Layer.WORLD, false, false, true, false, false));
	}

	@Test
	void rainOnlyCountsWhereItCanRain() {
		// The server tells everyone when the Overworld's rain starts or stops, and in the Nether and the End the rain
		// level that leaves behind stays put: no rain falls and no fog comes there. In the End, with blocks meant to hide
		// the lyrics, a shower in the Overworld put them on top of every block until you left
		assertFalse(ScreenLayer.raining(0.99f, false, true), "the Nether");
		assertFalse(ScreenLayer.raining(0.01f, false, false), "the End");
		assertFalse(ScreenLayer.raining(0.5f, true, true), "a cave world's ceiling");
		assertTrue(ScreenLayer.raining(0.01f, true, false), "the Overworld");
		assertFalse(ScreenLayer.raining(0, true, false), "the Overworld, dry");
	}

	@Test
	void worldLayerIsNeverOverriddenByShowUnderground() {
		assertFalse(wanted(Layer.WORLD, true, true, true, false, true));
		assertFalse(wanted(Layer.WORLD, false, false, false, true, false));
		assertFalse(wanted(Layer.WORLD, false, false, false, true, true));
	}
}
