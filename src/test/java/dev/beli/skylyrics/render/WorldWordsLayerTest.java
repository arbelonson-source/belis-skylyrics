package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.beli.skylyrics.config.SkyLyricsConfig.Layer;
import org.junit.jupiter.api.Test;

/** With a shader pack, Draw on top: Auto puts the World layout's words on the screen layer too (they were washed out by the pack). */
class WorldWordsLayerTest {
	@Test
	void autoWithShadersDrawsWorldWordsOnScreen() {
		assertTrue(ScreenLayer.worldWordsOnScreen(Layer.AUTO, true, false));
	}

	@Test
	void autoWithoutShadersKeepsThemInTheWorld() {
		assertFalse(ScreenLayer.worldWordsOnScreen(Layer.AUTO, false, false));
	}

	@Test
	void anExplicitChoiceKeepsThemInTheWorldEvenWithShaders() {
		assertFalse(ScreenLayer.worldWordsOnScreen(Layer.WORLD, true, false));
		assertFalse(ScreenLayer.worldWordsOnScreen(Layer.WORLD, false, false));
		// Draw on top: Screen never moved the World words, and still doesn't
		assertFalse(ScreenLayer.worldWordsOnScreen(Layer.SCREEN, true, false));
		assertFalse(ScreenLayer.worldWordsOnScreen(Layer.SCREEN, false, false));
	}

	@Test
	void withTheHudHiddenTheyStayInTheWorld() {
		assertFalse(ScreenLayer.worldWordsOnScreen(Layer.AUTO, true, true));
	}

	@Test
	void arcAndLinesAreAsBefore() {
		// Auto: on screen with shaders, in the world without (nothing else asked for the screen)
		assertTrue(ScreenLayer.wanted(Layer.AUTO, false, true, false, false, false));
		assertFalse(ScreenLayer.wanted(Layer.AUTO, false, false, false, false, false));
		// An explicit World stays in the world even with shaders
		assertFalse(ScreenLayer.wanted(Layer.WORLD, false, true, false, false, false));
		assertEquals(true, ScreenLayer.wanted(Layer.SCREEN, false, false, false, false, false));
	}
}
