package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

/**
 * Row cutting of a long Arc line at its exact boundaries: a row exactly as wide as allowed, a cut that can't go
 * narrower, and a two-word group in the middle that is wider than the room.
 */
class ArcRowEdgesTest {
	private static final float SPACE = 3f;

	@Test
	void aRowExactlyAsWideAsAllowedTakesTheWordThatFillsItInTheLongLineCut() {
		int n = 1700; // rows x words squared is far over the exact search, so the plain fill cuts it
		float[] widths = new float[n];
		java.util.Arrays.fill(widths, 10f);
		// Five words side by side, worked out the way the cut works it out
		float five = (float) (5 * 10.0 + ArcLayout.GAP * 4);
		int[] starts = ArcLayout.rows(widths, new boolean[n], null, five);
		assertEquals(0, starts[0]);
		assertEquals(5, starts[1]);
		assertEquals(10, starts[2]);
		assertEquals(340, starts.length);
	}

	private static Object call(String name, Class<?>[] types, Object... args) throws Exception {
		Method m = ArcLayout.class.getDeclaredMethod(name, types);
		m.setAccessible(true);
		return m.invoke(null, args);
	}

	private static float[] edges(ArcLayout.Group g, float half) throws Exception {
		return (float[]) call("edges", new Class<?>[] {ArcLayout.Group.class, float.class}, g, half);
	}

	/** The reach the way it is meant: a lone centred word too wide for the room is left out, a pair of words is not. */
	private static float reach(List<ArcLayout.Group> groups, float[] widths, float room) throws Exception {
		float half = 0;
		for (ArcLayout.Group g : groups) {
			float[] e = edges(g, ArcLayout.width(widths, null, g.from(), g.to(), SPACE) * g.scale() / 2);
			if (g.to() - g.from() == 1 && Math.abs(g.x()) < 1e-3f && (e[1] - e[0]) / 2 > room) {
				continue;
			}
			half = Math.max(half, Math.max(-e[0], e[1]));
		}
		return half;
	}

	@SuppressWarnings("unchecked")
	private static List<ArcLayout.Group> shrunk(List<ArcLayout.Group> groups, float[] widths, float room) throws Exception {
		return (List<ArcLayout.Group>) call("shrunk",
				new Class<?>[] {List.class, float[].class, boolean[].class, float.class, float.class}, groups, widths, null, SPACE, room);
	}

	/** What the fitting should come to, spelled out step by step; counts the cases that tell the two edges apart. */
	private static List<ArcLayout.Group> expected(float[] widths, boolean[] pause, long seed, float room, int[] hits) throws Exception {
		int n = widths.length;
		int[] rank = ArcLayout.straight(n, false);
		int[] rowStarts = ArcLayout.rows(widths, pause, null);
		List<ArcLayout.Group> groups = ArcLayout.place(widths, rowStarts, SPACE, seed, null, rank);
		float total = ArcLayout.width(widths, null, 0, n, ArcLayout.GAP);
		for (int t = 0; t < 8 && rowStarts.length < n; t++) {
			float reach = reach(groups, widths, room);
			if (reach <= room) {
				break;
			}
			int k = (int) Math.min(n, Math.max(rowStarts.length + 1L, (long) Math.ceil(rowStarts.length * (double) reach / Math.max(1e-3f, room))));
			int[] more = ArcLayout.rows(widths, pause, null, total / (k - 0.5f));
			if (more.length <= rowStarts.length) {
				if (more.length == rowStarts.length && !java.util.Arrays.equals(more, rowStarts)) {
					hits[1]++; // a cut as many rows as before, but elsewhere: it must not be taken
				}
				break;
			}
			rowStarts = more;
			groups = ArcLayout.place(widths, rowStarts, SPACE, seed, null, rank);
		}
		return shrunk(groups, widths, room);
	}

	private static void assertSame(List<ArcLayout.Group> want, List<ArcLayout.Group> got, String what) {
		assertEquals(want.size(), got.size(), what);
		for (int i = 0; i < want.size(); i++) {
			ArcLayout.Group a = want.get(i), b = got.get(i);
			assertEquals(a.from(), b.from(), what);
			assertEquals(a.to(), b.to(), what);
			assertEquals(a.x(), b.x(), 1e-4f, what);
			assertEquals(a.y(), b.y(), 1e-4f, what);
			assertEquals(a.scale(), b.scale(), 1e-5f, what);
			assertArrayEquals(a.wordX(), b.wordX(), 1e-4f, what);
		}
	}

	@Test
	void aTwoWordGroupInTheMiddleWiderThanTheRoomStillMakesTheRowsGetCutNarrower() throws Exception {
		Random rnd = new Random(7);
		int pairs = 0;
		for (int round = 0; round < 4000; round++) {
			int n = 2 + rnd.nextInt(8);
			float[] widths = new float[n];
			for (int i = 0; i < n; i++) {
				widths[i] = 8 + rnd.nextInt(60);
			}
			boolean[] pause = new boolean[n];
			long seed = rnd.nextLong();
			float room = 25 + rnd.nextInt(90);
			int[] hits = new int[2];
			List<ArcLayout.Group> want = expected(widths, pause, seed, room, hits);
			List<ArcLayout.Group> got = ArcLayout.fit(widths, pause, null, SPACE, seed, ArcLayout.straight(n, false), room);
			assertSame(want, got, "round " + round);
			List<ArcLayout.Group> first = ArcLayout.place(widths, ArcLayout.rows(widths, pause, null), SPACE, seed, null,
					ArcLayout.straight(n, false));
			for (ArcLayout.Group g : first) {
				if (g.to() - g.from() == 2 && Math.abs(g.x()) < 1e-3f
						&& (edges(g, ArcLayout.width(widths, null, g.from(), g.to(), SPACE) * g.scale() / 2)[1]) > room) {
					pairs++;
					break;
				}
			}
		}
		assertTrue(pairs > 20, "the search found centred pairs wider than the room: " + pairs);
	}

	@Test
	void aCutThatGivesAsManyRowsAsBeforeIsNotTakenInTheLongLineCut() throws Exception {
		Random rnd = new Random(11);
		int same = 0;
		for (int round = 0; round < 40; round++) {
			int n = 1650 + rnd.nextInt(200);
			float[] widths = new float[n];
			// Every other line is packed almost exactly to the row width, where a slightly narrower cut moves words on
			// without making another row
			float low = round % 2 == 0 ? 9.8f : 4f, spread = round % 2 == 0 ? 0.8f : 26f;
			for (int i = 0; i < n; i++) {
				widths[i] = low + rnd.nextFloat() * spread;
			}
			boolean[] pause = new boolean[n];
			long seed = rnd.nextLong();
			int[] rank = ArcLayout.straight(n, false);
			int[] first = ArcLayout.rows(widths, pause, null);
			List<ArcLayout.Group> groups = ArcLayout.place(widths, first, SPACE, seed, null, rank);
			// A room just under what the first cut reaches, so only one more row asked for; and some roomier and tighter
			float[] shares = {0.9999f, 0.999f, 0.99f, 0.97f, 0.9f, 0.6f};
			for (float share : shares) {
				float room = reach(groups, widths, 1e9f) * share;
				int[] hits = new int[2];
				List<ArcLayout.Group> want = expected(widths, pause, seed, room, hits);
				List<ArcLayout.Group> got = ArcLayout.fit(widths, pause, null, SPACE, seed, rank, room);
				assertSame(want, got, "round " + round + " share " + share);
				same += hits[1];
			}
		}
		assertTrue(same > 0, "the search found a cut with as many rows but elsewhere: " + same);
	}

	@Test
	void aRoomExactlyAsWideAsTheLinesReachIsLeftAloneNotCutAgain() throws Exception {
		Random rnd = new Random(5);
		int cutAgain = 0;
		for (int round = 0; round < 400; round++) {
			int n = 4 + rnd.nextInt(8);
			float[] widths = new float[n];
			for (int i = 0; i < n; i++) {
				widths[i] = 8 + rnd.nextInt(40);
			}
			boolean[] pause = new boolean[n];
			long seed = rnd.nextLong();
			int[] rank = ArcLayout.straight(n, false);
			int[] first = ArcLayout.rows(widths, pause, null);
			List<ArcLayout.Group> groups = ArcLayout.place(widths, first, SPACE, seed, null, rank);
			float room = reach(groups, widths, 1e9f);
			List<ArcLayout.Group> got = ArcLayout.fit(widths, pause, null, SPACE, seed, rank, room);
			assertSame(expected(widths, pause, seed, room, new int[2]), got, "round " + round);
			if (first.length < n) {
				float total = ArcLayout.width(widths, null, 0, n, ArcLayout.GAP);
				cutAgain += ArcLayout.rows(widths, pause, null, total / (first.length + 0.5f)).length > first.length ? 1 : 0;
			}
		}
		assertTrue(cutAgain > 50, "cases where one more row could have been asked for: " + cutAgain);
	}

	private static ArcLayout.Group at(int from, int to, float x, float y) {
		return new ArcLayout.Group(from, to, x, y, 0f, 1f, new float[to - from]);
	}

	@Test
	void aGroupIsWorthDrawingUpToTwelveBeyondTheReach() {
		assertTrue(ArcLayout.worthDrawing(at(0, 1, 0, 112), 100, 0));
		assertFalse(ArcLayout.worthDrawing(at(0, 1, 0, 113), 100, 0));
		assertTrue(ArcLayout.worthDrawing(at(0, 1, 0, -112), 100, 0));
		assertFalse(ArcLayout.worthDrawing(at(0, 1, 0, -113), 100, 0));
	}

	@Test
	void aBlockExactlyAsTallAsTheViewHoldsStillAndOneUnitTallerScrolls() {
		List<ArcLayout.Group> two = List.of(at(0, 2, 0, 0), at(2, 4, 0, 38));
		// 38 apart and 12 of letters above and below: 50
		assertEquals(0f, ArcLayout.focus(two, 0, 50));
		assertEquals(19f, ArcLayout.focus(two, 0, 49.9f), 1e-4f);
		assertEquals(0f, ArcLayout.focus(two, 0, 51));
	}

	@Test
	void aLoneGroupNeverScrollsNoMatterHowSmallTheView() {
		assertEquals(0f, ArcLayout.focus(List.of(at(0, 2, 0, 5)), 0, 3));
	}

	private static List<ArcLayout.Group> tall() {
		java.util.ArrayList<ArcLayout.Group> list = new java.util.ArrayList<>();
		for (int i = 0; i < 14; i++) {
			list.add(at(2 * i, 2 * i + 2, 0, i * 20f));
		}
		return list;
	}

	@Test
	void theLastGroupsScrollIsItsOwnAverageNotAnEaseTowardsAGroupThatIsNotThere() {
		// Groups 8..13 are the five before and the group itself: their average height is 10.5 * 20
		assertEquals(210f, ArcLayout.focus(tall(), 27f), 1e-3f);
		assertEquals(210f, ArcLayout.focus(tall(), 26f), 1e-3f);
		// Half way through group 6: between the averages of groups 1..11 and 2..12
		assertEquals(130f, ArcLayout.focus(tall(), 13f), 1e-3f);
	}

	@Test
	void aLongLineCutInThreeWhenItIsMoreThanTwoRowsWide() {
		// 8 words of 50: 432.9 wide, 2.7 rows of 160 so three
		float[] widths = new float[8];
		java.util.Arrays.fill(widths, 50f);
		assertEquals(3, ArcLayout.rows(widths, new boolean[8], null).length);
	}

	@Test
	void twoRowsBreakAfterACommaWhenItIsAsEvenAndAtTheFirstOfTwoEqualCutsOtherwise() {
		float[] widths = {60, 20, 60};
		assertArrayEquals(new int[] {0, 1}, ArcLayout.rows(widths, new boolean[3], null));
		assertArrayEquals(new int[] {0, 2}, ArcLayout.rows(widths, new boolean[] {false, true, false}, null));
		assertArrayEquals(new int[] {0, 1}, ArcLayout.rows(widths, new boolean[] {true, false, false}, null));
	}

	@Test
	void groupsOfOneTwoOrThreeWordsFollowTheSeedsNumberAtQuarterAndFourFifths() {
		int ones = 0, twos = 0, threes = 0;
		for (long seed = 1; seed < 4000; seed++) {
			float u = ArcLayout.unit(seed, 0, 1);
			int size = ArcLayout.groupSize(seed, 0);
			if (u < 0.25f) {
				assertEquals(1, size);
				ones++;
			} else if (u < 0.8f) {
				assertEquals(2, size);
				twos++;
			} else {
				assertEquals(3, size);
				threes++;
			}
		}
		assertTrue(ones > 100 && twos > 100 && threes > 100);
	}

	@Test
	void aWidthOfWordsHasOneGapLessThanWords() {
		assertEquals(38f, ArcLayout.width(new float[] {10, 10, 10}, 0, 3, 4), 1e-4f);
		assertEquals(10f, ArcLayout.width(new float[] {10, 10, 10}, 1, 2, 4), 1e-4f);
		assertEquals(0f, ArcLayout.width(new float[] {10, 10, 10}, 1, 1, 4), 1e-4f);
	}

	@Test
	void aGroupPastTheRoomIsDrawnSmallerSoItsFarEndIsAtTheRoom() throws Exception {
		// 80 wide at 30 to the side: its far end is at 70, the room is 50
		ArcLayout.Group g = at(0, 1, 30, 0);
		List<ArcLayout.Group> out = shrunk(List.of(g), new float[] {80}, 50);
		assertEquals(0.5f, out.get(0).scale(), 1e-4f);
	}
}
