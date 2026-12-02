package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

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

}
