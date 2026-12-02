package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

}
