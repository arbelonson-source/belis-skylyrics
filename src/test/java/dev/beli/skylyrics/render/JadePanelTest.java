package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class JadePanelTest {
	private static final long NOW = 10_000_000_000L;
	/** A panel at the top middle of a 400 wide screen, 5..45 down. */
	private static final float[] MIDDLE = {150, 5, 250, 45};

	@Test
	void barGoesBelowAPanelAtTheTopMiddle() {
		assertEquals(45 + JadePanel.GAP, JadePanel.clearBelow(MIDDLE, NOW - 1_000_000L, NOW, 100, 300));
	}

	@Test
	void barStaysWithoutAPanelOrBesideIt() {
		assertEquals(0, JadePanel.clearBelow(null, 0, NOW, 100, 300), "Jade never drew a panel");
		assertEquals(0, JadePanel.clearBelow(new float[] {2, 5, 60, 45}, NOW, NOW, 100, 300), "a panel in the left corner");
		assertEquals(0, JadePanel.clearBelow(new float[] {300, 5, 380, 45}, NOW, NOW, 100, 300), "touching the bar's edge is no overlap");
	}

	@Test
	void barComesBackWhenJadeStopsDrawingThePanel() {
		assertEquals(0, JadePanel.clearBelow(MIDDLE, NOW - JadePanel.FRESH_NS - 1, NOW, 100, 300));
	}
}
