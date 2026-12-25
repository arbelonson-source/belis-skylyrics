package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * What {@link PhotoModeTest} can't see from outside: who asks {@link PhotoMode} about the picture's frames. A class of its
 * own, as the NeoForge node runs tests that start the game's registries from another folder, where there is no src.
 */
class PhotoSourceTest {
	private static String source(String file) throws IOException {
		return Files.readString(Path.of("src/client/java/dev/beli/skylyrics/" + file));
	}

	@Test
	void theBarAndTheCardAreLeftAloneInEveryFrameWithoutTheHud() throws IOException {
		String client = source("SkyLyricsClient.java");
		assertTrue(client.contains("if (!PhotoMode.framing()) {") && !client.contains("PhotoMode.waiting()"),
				"waiting() is over by the picture's own frame, and the bar and the card would start to fade out in it");
	}

	@Test
	void theLyricsAskTheAnswerThatKnowsThePhotoKey() throws IOException {
		String source = source("render/LyricsRenderer.java");
		assertTrue(source.contains("cfg.hideWithF1 && ScreenLayer.hudHidden()"));
		assertFalse(source.contains("hideGui") || source.contains("hud.isHidden()"), "F1 asked past the photo key: the lyrics would miss the picture");
	}
}
