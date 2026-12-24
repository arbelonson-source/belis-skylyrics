package dev.beli.skylyrics.neoforge;

//? if neoforge {
/*import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class ControlifyKeysTest {
	// The game's options as Controlify 3.0.1 leaves them on NeoForge: the field its mixin adds holds our key too
	private static final class Options {
		String[] keyMappings = {"jump", "other mod", "skylyrics"};
		private String[] controlify$vanillaKeyMappings = keyMappings.clone();
	}

	@Test
	void ourKeysStopCountingAsTheGamesOwn() throws ReflectiveOperationException {
		Options options = new Options();
		assertTrue(ControlifyKeys.handOver(options, List.of("skylyrics")));
		assertArrayEquals(new String[] {"jump", "other mod"}, options.controlify$vanillaKeyMappings);
		assertArrayEquals(new String[] {"jump", "other mod", "skylyrics"}, options.keyMappings);
	}

	@Test
	void aControlifyThatSavedOnlyTheGamesKeysIsLeftAlone() throws ReflectiveOperationException {
		Options options = new Options();
		options.controlify$vanillaKeyMappings = new String[] {"jump"};
		assertFalse(ControlifyKeys.handOver(options, List.of("skylyrics")));
		assertArrayEquals(new String[] {"jump"}, options.controlify$vanillaKeyMappings);
	}

	@Test
	void withoutControlifyNothingIsChanged() throws ReflectiveOperationException {
		Object options = new Object() {
			final String[] keyMappings = {"skylyrics"};
		};
		assertFalse(ControlifyKeys.handOver(options, List.of("skylyrics")));
	}
}
*///?}
