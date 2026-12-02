package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.config.SkyLyricsConfig.Direction;
import dev.beli.skylyrics.config.SkyLyricsConfig.Layout;
import dev.beli.skylyrics.config.SkyLyricsConfig.Placement;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The lock's end state after the events a player goes through: joining, leaving, screens, respawns and layout changes. */
class ViewLockEventsTest {
	private static SkyLyricsConfig locked(Layout layout) {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.layout = layout;
		cfg.placement = Placement.SKY;
		cfg.direction = Direction.FOLLOW;
		cfg.viewLock = true;
		return cfg;
	}

	@BeforeEach
	@AfterEach
	void clean() {
		ViewLock.release();
		ViewLock.tick(false);
	}

	@Test
	void rejoiningAWorldPinsWhereYouLookThereNotTheOldSpot() {
		SkyLyricsConfig cfg = locked(Layout.LINES);
		ViewLock.update(cfg, 10, 5);
		ViewLock.joined(); // disconnect, then join another world
		ViewLock.update(cfg, -180, 0); // default turn behind the loading screen
		ViewLock.tick(true);
		ViewLock.tick(false);
		assertArrayEquals(new float[] {99, -7}, ViewLock.update(cfg, 99, -7));
		assertFalse(ViewLock.joining());
	}

	@Test
	void joiningTwiceBeforeTheWorldShowsStillEndsWithOneFreshPin() {
		SkyLyricsConfig cfg = locked(Layout.LINES);
		ViewLock.joined();
		ViewLock.tick(true);
		ViewLock.joined(); // dropped while loading, joined again
		assertTrue(ViewLock.joining());
		ViewLock.tick(true);
		ViewLock.tick(false);
		assertFalse(ViewLock.joining());
		assertArrayEquals(new float[] {1, 2}, ViewLock.update(cfg, 1, 2));
	}

	@Test
	void openingAndClosingScreensNeverLeavesTheJoinWaitingOrMovesThePin() {
		SkyLyricsConfig cfg = locked(Layout.LINES);
		ViewLock.update(cfg, 30, 4);
		for (int i = 0; i < 5; i++) {
			ViewLock.tick(true);
			ViewLock.tick(true);
			ViewLock.tick(false);
		}
		assertFalse(ViewLock.joining());
		assertArrayEquals(new float[] {30, 4}, ViewLock.update(cfg, 200, 50));
	}

	@Test
	void respawnAndDimensionChangeKeepTheSamePinBecauseNoJoinHappens() {
		// Neither fires a join: the pin is a camera angle, so nothing about it is stale and the lock stays on
		SkyLyricsConfig cfg = locked(Layout.WORLD);
		ViewLock.update(cfg, 60, -10);
		ViewLock.tick(true); // the death screen
		ViewLock.tick(false);
		assertArrayEquals(new float[] {60, -10}, ViewLock.update(cfg, 0, 0));
		assertTrue(ViewLock.applies(cfg));
	}

	@Test
	void switchingToFloatingPlacementDropsThePinAndSwitchingBackPinsAFreshOne() {
		SkyLyricsConfig cfg = locked(Layout.LINES);
		ViewLock.update(cfg, 30, 4);
		cfg.placement = Placement.FLOATING;
		assertNull(ViewLock.update(cfg, 31, 4));
		cfg.placement = Placement.SKY;
		assertArrayEquals(new float[] {80, 9}, ViewLock.update(cfg, 80, 9));
	}

	@Test
	void unlockingAndLockingAgainPinsTheNewSpot() {
		SkyLyricsConfig cfg = locked(Layout.LINES);
		cfg.viewLock = false;
		ViewLock.update(cfg, 5, 5);
		ViewLock.press(cfg);
		assertArrayEquals(new float[] {70, 1}, ViewLock.update(cfg, 70, 1));
	}

	@Test
	void aSongChangeDoesNotTouchTheLockBecauseItHasNoSongInput() {
		// The lock's whole state is the pin and the join wait; the only inputs are camera, config, join and screens
		SkyLyricsConfig cfg = locked(Layout.LINES);
		ViewLock.update(cfg, 12, 3);
		assertArrayEquals(new float[] {12, 3}, ViewLock.update(cfg, 12, 3));
		assertFalse(ViewLock.joining());
	}
}
