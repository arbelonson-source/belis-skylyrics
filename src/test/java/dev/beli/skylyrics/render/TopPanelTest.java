package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class TopPanelTest {
	private static final long NOW = 10_000_000_000L;
	/** A panel at the top middle of a 400 wide screen, 5..45 down. */
	private static final float[] MIDDLE = {150, 5, 250, 45};

	@Test
	void barGoesBelowAPanelAtTheTopMiddle() {
		assertEquals(45 + TopPanel.GAP, TopPanel.clearBelow(MIDDLE, NOW - 1_000_000L, NOW, 100, 300));
	}

	@Test
	void barStaysWithoutAPanelOrBesideIt() {
		assertEquals(0, TopPanel.clearBelow(null, 0, NOW, 100, 300), "no panel was ever drawn a panel");
		assertEquals(0, TopPanel.clearBelow(new float[] {2, 5, 60, 45}, NOW, NOW, 100, 300), "a panel in the left corner");
		assertEquals(0, TopPanel.clearBelow(new float[] {300, 5, 380, 45}, NOW, NOW, 100, 300), "touching the bar's edge is no overlap");
	}

	@Test
	void barComesBackWhenJadeStopsDrawingThePanel() {
		assertEquals(0, TopPanel.clearBelow(MIDDLE, NOW - TopPanel.FRESH_NS - 1, NOW, 100, 300));
	}

	@Test
	void wthitPanelIsScaledByItsOverlayScaleAndTheLowerPanelWins() {
		TopPanel.drawnScaled(TopPanel.Source.WTHIT, 60, 2, 40, 20, 2.5f);
		long now = System.nanoTime();
		// 60..100 x 2..22 in WTHIT's space is 150..250 x 5..55 in GUI units
		assertEquals(55 + TopPanel.GAP, TopPanel.clearBelow(100, 300, now), 0.01f, "WTHIT's panel seen at its scaled size");
		float[][] both = {MIDDLE, {150, 5, 250, 60}};
		assertEquals(60 + TopPanel.GAP, TopPanel.clearBelow(both, new long[] {NOW, NOW}, NOW, 100, 300), "Jade's and WTHIT's: the lower one");
	}
}
