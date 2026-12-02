package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * From 26.4 the game draws F3 in groups (a title, its lines and facts on one background) instead of plain lines, each
 * column drawing its groups top to bottom, so the boxes the bar and the Record card keep clear of come one group at a time
 * (DebugScreenOverlayMixin): a column starts its frame empty and every group it draws adds its box.
 */
class F3GroupsTest {
	@Test
	void everyGroupOfAColumnKeepsItsBoxAndTheOtherColumnIsLeftAlone() {
		DebugText.record(new float[0][], true, 1L);
		DebugText.record(new float[][] {{400, 2, 470, 20}}, false, 1L);
		DebugText.addGroup(true, DebugText.groupBox(2, 2, 120, 40, 1));
		DebugText.addGroup(true, DebugText.groupBox(2, 50, 90, 60, 1));
		float[][] all = DebugText.recent(2L);
		assertNotNull(all);
		// two groups on the left, the one box that was on the right
		assertEquals(3, all.length);
		assertTrue(DebugText.covers(new float[] {10, 60, 20, 70}, all), "the second group's box is kept, not replaced by the next");
		assertTrue(DebugText.covers(new float[] {10, 10, 20, 20}, all), "the first group's box is kept");
		assertTrue(DebugText.covers(new float[] {410, 5, 420, 10}, all), "the right column is untouched");
	}

	@Test
	void aNewFrameForgetsTheLastFramesGroups() {
		DebugText.record(new float[0][], false, 1L);
		DebugText.record(new float[0][], true, 1L);
		DebugText.addGroup(true, DebugText.groupBox(2, 2, 120, 40, 1));
		DebugText.record(new float[0][], true, 2L); // the next frame's start
		float[][] all = DebugText.recent(3L);
		assertNotNull(all);
		assertEquals(0, all.length, "a group that is no longer drawn still counted");
	}

	@Test
	void aGroupsBoxIsOneUnitWiderThanItsTextAllRoundAndShrinksWithF3() {
		float[] box = DebugText.groupBox(2, 2, 120, 40, 1);
		assertEquals(1f, box[0]);
		assertEquals(1f, box[1]);
		assertEquals(123f, box[2]);
		assertEquals(43f, box[3]);
		// F3 drawn at half the size of the rest of the game: its box covers half the units
		float[] half = DebugText.groupBox(2, 2, 120, 40, 0.5f);
		assertEquals(61.5f, half[2]);
		assertEquals(21.5f, half[3]);
	}
}
