package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Hide in caves' memory of the last answer ({@link Visibility.Cover}) belongs to the level it was worked out in. The
 * levels here stand in for the game's: every dimension change gives a new one.
 */
class CaveAcrossDimensionsTest {
	private static final long MS = 1_000_000L;

	/** The step the game takes, at a spot with this sky light, out of water. */
	private static Visibility.Step light(int skyLight) {
		return was -> Visibility.underground(was, skyLight, false, 0);
	}

	@Test
	void aCaveYouLeftTheOverworldFromDoesNotHideTheLyricsWhereYouComeBack() {
		Visibility.Cover cover = new Visibility.Cover();
		Object overworld = new Object();
		assertTrue(cover.underground(overworld, 0, light(3)), "in the cave");
		// Through a portal into the Nether, where Hide in caves never asks (no sky light), then back to a new Overworld
		// level, under a partial roof at sky light 7 and 8: never under cover here
		Object back = new Object();
		assertFalse(cover.underground(back, 10_000 * MS, light(8)), "sky light 8 where you came back");
		assertFalse(cover.underground(back, 10_300 * MS, light(7)), "and 7 there");
	}

	@Test
	void theNewLevelIsAskedAtOnceNotAfterTheQuarterSecond() {
		Visibility.Cover cover = new Visibility.Cover();
		assertTrue(cover.underground(new Object(), 0, light(3)));
		assertFalse(cover.underground(new Object(), 1 * MS, light(15)), "a new level 1 ms later is asked, not the last answer");
	}

	@Test
	void walkingOutOfACaveInTheSameLevelKeepsTheHysteresis() {
		Visibility.Cover cover = new Visibility.Cover();
		Object overworld = new Object();
		assertTrue(cover.underground(overworld, 0, light(3)));
		assertTrue(cover.underground(overworld, 300 * MS, light(8)), "the cave mouth at 8 stays hidden");
		assertFalse(cover.underground(overworld, 600 * MS, light(9)), "9 brings them back");
		assertFalse(cover.underground(overworld, 900 * MS, light(8)), "and 8 after open sky doesn't hide them");
	}

	@Test
	void withinTheQuarterSecondTheSameLevelKeepsItsAnswer() {
		Visibility.Cover cover = new Visibility.Cover();
		Object overworld = new Object();
		assertTrue(cover.underground(overworld, 0, light(3)));
		assertTrue(cover.underground(overworld, 100 * MS, light(15)), "not asked again yet");
	}

	@Test
	void forgettingStartsOverInTheSameLevelToo() {
		Visibility.Cover cover = new Visibility.Cover();
		Object overworld = new Object();
		assertTrue(cover.underground(overworld, 0, light(3)));
		cover.forget();
		assertFalse(cover.underground(overworld, 1 * MS, light(8)), "after leaving and joining, 8 is not a cave");
	}
}
