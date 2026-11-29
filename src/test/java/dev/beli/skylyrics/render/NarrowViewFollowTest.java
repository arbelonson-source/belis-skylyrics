package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * A narrow view (a low FOV, a tall window): Lazy follow and an Arc line you have looked away from wait for a turn of a
 * fixed size before they come back to where you look (38 degrees; 35 to the side or 25 up or down for Arc). That suits
 * the default 70 FOV, whose screen reaches 51 degrees to each side and 35 up and down. At FOV 30 it reaches only 25 and
 * 15, so a line could sit off the screen and never come back while you kept looking that way (looking down at what you
 * dig lost an Arc line above the top edge).
 */
class NarrowViewFollowTest {
	private static final double WIDE_70 = LyricsRenderer.tanHalfWide(70, 1920, 1080);
	private static final double WIDE_30 = LyricsRenderer.tanHalfWide(30, 1920, 1080);

	@Test
	void atFov30AnArcLineAboveTheTopOfTheScreenComesBack() {
		// Looking 12 degrees down from where a line was put 6.5 above: it is 18.5 up, past the top edge of a 30 FOV
		// screen (15 up), which on main kept it there for as long as you looked down
		assertTrue(LyricsRenderer.arcLost(0, -18.5f, WIDE_30, 30), "above the top edge at FOV 30");
		assertFalse(LyricsRenderer.arcLost(0, -18.5f, WIDE_70, 70), "well inside the screen at FOV 70");
		// Turned 24 degrees away: the middle of the line is at the side of a 30 FOV screen, which reaches 25.5
		assertTrue(LyricsRenderer.arcLost(24, 0, WIDE_30, 30), "off the side at FOV 30");
		assertFalse(LyricsRenderer.arcLost(24, 0, WIDE_70, 70));
	}

	@Test
	void atFov30LazyFollowStartsBeforeTheLyricsAreOffTheSide() {
		float start = FollowAnchor.lazyStart(WIDE_30);
		assertTrue(start < 25.5f, "starts inside the screen's half width: " + start);
		assertTrue(FollowAnchor.following(false, true, 24, start));
		assertFalse(FollowAnchor.following(false, true, 24, FollowAnchor.lazyStart(WIDE_70)));
		// Still lazy: small looks about leave it where it is, and once following it rests when nearly facing it
		assertFalse(FollowAnchor.following(false, true, 10, start));
		assertFalse(FollowAnchor.following(true, true, 2, start));
	}

	@Test
	void theDefaultViewIsUnchanged() {
		assertEquals(FollowAnchor.LAZY_START, FollowAnchor.lazyStart(WIDE_70), 1e-6f);
		assertEquals(FollowAnchor.LAZY_START, FollowAnchor.lazyStart(LyricsRenderer.tanHalfWide(60, 1920, 1080)), 1e-6f);
		assertEquals(FollowAnchor.LAZY_START, FollowAnchor.lazyStart(LyricsRenderer.tanHalfWide(110, 1920, 1080)), 1e-6f);
		assertEquals(LyricsRenderer.ARC_LOST_YAW, LyricsRenderer.arcLostYaw(WIDE_70), 1e-6f);
		assertEquals(LyricsRenderer.ARC_LOST_PITCH, LyricsRenderer.arcLostPitch(70), 1e-6f);
		assertEquals(LyricsRenderer.ARC_LOST_PITCH, LyricsRenderer.arcLostPitch(60), 1e-6f);
		assertEquals(LyricsRenderer.ARC_LOST_YAW, LyricsRenderer.arcLostYaw(LyricsRenderer.tanHalfWide(110, 1920, 1080)), 1e-6f);
		for (float gap = -34.9f; gap <= 34.9f; gap += 0.5f) {
			assertFalse(LyricsRenderer.arcLost(gap, 0, WIDE_70, 70), "yaw " + gap);
		}
		assertTrue(LyricsRenderer.arcLost(35.1f, 0, WIDE_70, 70));
		assertFalse(LyricsRenderer.arcLost(0, 24.9f, WIDE_70, 70));
		assertTrue(LyricsRenderer.arcLost(0, 25.1f, WIDE_70, 70));
		// Without a game: the default view
		assertEquals(FollowAnchor.LAZY_START, FollowAnchor.lazyStart(FollowAnchor.viewTanHalfWide()), 1e-6f);
	}

	@Test
	void aNewArcLineIsNeverLostAtOnceEvenInAVeryNarrowWindow() {
		// A 30 FOV window three times taller than wide: the screen reaches about 5 degrees to the side
		double narrow = LyricsRenderer.tanHalfWide(30, 400, 1200);
		// A new line sits up to 6 degrees to the side and 8 above where you look
		assertFalse(LyricsRenderer.arcLost(6, -8, narrow, 30));
		assertTrue(FollowAnchor.lazyStart(narrow) > FollowAnchor.LAZY_STOP, "lazy follow can still come to rest");
	}
}
