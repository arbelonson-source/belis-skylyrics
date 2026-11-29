package dev.beli.skylyrics;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Ticks of the Attack key as the game sees them: the clicks Fabric's pre-attack event hands over (the game attacks with
 * them), then the mod's tick with whether the key is down by then.
 */
class AttackPressTest {
	private final AttackPress attack = new AttackPress();

	/** One tick in the world: the clicks the game attacked with, and whether the key is down at the tick. */
	private boolean tick(int clicks, boolean down) {
		if (clicks > 0 || down) {
			attack.clicked(clicks); // Fabric only asks while the key is down or has clicks
		}
		return attack.pressed(true, down);
	}

	@Test
	void aClickThatCameAndWentBetweenTwoTicksStillKnocks() {
		// A quick click, or any click at a low frame rate: pressed and let go before the tick looked, but the arm swung
		assertTrue(tick(1, false));
		assertFalse(tick(0, false));
	}

	@Test
	void aPressHeldAcrossTicksKnocksOnce() {
		assertTrue(tick(1, true));
		assertFalse(tick(0, true));
		assertFalse(tick(0, true));
		assertFalse(tick(0, false));
		assertTrue(tick(1, true), "pressed again");
	}

	@Test
	void anAttackKeyOnTheKeyboardKnocksOncePerPressNotOnEveryRepeat() {
		assertTrue(tick(1, true));
		for (int t = 0; t < 20; t++) {
			assertFalse(tick(t % 2 == 0 ? 2 : 1, true), "repeat " + t);
		}
	}

	@Test
	void clicksOutsideTheWorldNeverKnockLater() {
		attack.clicked(1);
		assertFalse(attack.pressed(false, false), "a screen came up in that tick");
		assertFalse(tick(0, false), "the click is not kept for later");
	}
}
