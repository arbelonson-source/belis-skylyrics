package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.client.input.MouseButtonEvent;
import org.junit.jupiter.api.Test;

class ClickRescueSequencesTest {
	private static final class Counter implements ClickRescue.Target {
		int clicks;
		int drags;
		int releases;

		@Override
		public boolean click(MouseButtonEvent event) {
			clicks++;
			return true;
		}

		@Override
		public boolean drag(MouseButtonEvent event, double dx, double dy) {
			drags++;
			return true;
		}

		@Override
		public boolean release(MouseButtonEvent event) {
			releases++;
			return true;
		}
	}

	private static void hold(ClickRescue r, Counter c, int frames, double x) {
		for (int i = 0; i < frames; i++) {
			r.poll(x, 5, true, c);
		}
	}

	@Test
	void twoSwallowedClicksInARowAreEachReplayedOnceAndReleasedOnce() {
		ClickRescue r = new ClickRescue();
		Counter c = new Counter();
		r.poll(5, 5, false, c);
		for (int n = 1; n <= 2; n++) {
			hold(r, c, 8, 5);
			r.poll(5, 5, false, c);
			assertEquals(n, c.clicks);
			assertEquals(n, c.releases);
		}
	}

	@Test
	void aReplayedPressDragsWhileMovedAndStopsWhenReleased() {
		ClickRescue r = new ClickRescue();
		Counter c = new Counter();
		r.poll(5, 5, false, c);
		hold(r, c, 4, 5);
		hold(r, c, 1, 9);
		hold(r, c, 3, 9); // not moving: no extra drags
		r.poll(9, 5, false, c);
		r.poll(20, 5, false, c);
		r.poll(30, 5, true, c); // a fresh swallowed press starts clean
		assertEquals(1, c.drags);
		assertEquals(1, c.releases);
		assertEquals(1, c.clicks);
	}

	@Test
	void aDeliveredPressWithItsDeliveredReleaseNeverReplaysEvenAcrossClicks() {
		ClickRescue r = new ClickRescue();
		Counter c = new Counter();
		r.poll(5, 5, false, c);
		for (int n = 0; n < 3; n++) {
			assertTrue(r.pressed(ClickRescue.left()));
			hold(r, c, 6, 5);
			assertTrue(r.released());
			r.poll(5, 5, false, c);
		}
		assertEquals(0, c.clicks);
		assertEquals(0, c.releases);
	}

	@Test
	void aPressThatArrivesWithinTheWaitIsNotReplayed() {
		ClickRescue r = new ClickRescue();
		Counter c = new Counter();
		r.poll(5, 5, false, c);
		hold(r, c, 2, 5);
		assertTrue(r.pressed());
		hold(r, c, 6, 5);
		r.poll(5, 5, false, c);
		assertEquals(0, c.clicks);
	}

	@Test
	void aFreshScreenNeverInheritsAnArmedStateFromTheLastOne() {
		ClickRescue old = new ClickRescue();
		Counter c = new Counter();
		old.poll(5, 5, false, c);
		hold(old, c, 8, 5); // replaying when the screen closes with the button still down
		assertEquals(1, c.clicks);
		ClickRescue next = new ClickRescue();
		Counter d = new Counter();
		hold(next, d, 8, 5); // the held button is the one that was already down: not a new click
		next.poll(5, 5, false, d);
		assertEquals(0, d.clicks);
		assertEquals(0, d.releases);
	}

	@Test
	void aPressDeliveredWhileTheReplayRunsIsDroppedAndItsReleaseToo() {
		ClickRescue r = new ClickRescue();
		Counter c = new Counter();
		r.poll(5, 5, false, c);
		hold(r, c, 8, 5);
		assertFalse(r.pressed());
		assertFalse(r.released());
		r.poll(5, 5, false, c);
		assertEquals(1, c.clicks);
		assertEquals(1, c.releases);
	}
}
