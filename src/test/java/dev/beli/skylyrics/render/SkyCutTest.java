package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.ToIntFunction;

import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.render.SkyCut.Cover;
import dev.beli.skylyrics.render.SkyCut.Piece;

/**
 * Cutting a painted sky's layer where a nearer layer paints over it (SkyCut): a piece of sky is a flat convex polygon, cut by
 * planes through the origin. The hand-made cases pin each decision with numbers worked out by hand; the sampled ones check
 * every cut against a separate account of what the nearer layer covers (a point of the piece is covered, or it lies in one of
 * the pieces left, never both and never neither), which any change to a plane, a side or a limit breaks somewhere.
 */
class SkyCutTest {
	private static final double EPS = 1e-9;

	// ---- Making and measuring pieces -------------------------------------------------------------------------------

	private static Piece tri(double ax, double ay, double az, double bx, double by, double bz, double cx, double cy, double cz) {
		return Piece.triangle(new float[] {(float) ax, (float) ay, (float) az}, new float[] {(float) bx, (float) by, (float) bz},
				new float[] {(float) cx, (float) cy, (float) cz});
	}

	private static double areas(List<Piece> pieces) {
		double sum = 0;
		for (Piece p : pieces) {
			sum += p.area();
		}
		return sum;
	}

	/** Every corner of {@code p} is the weighted mix of the original triangle's corners that it says it is. */
	private static void assertWeighsTheOriginal(Piece p, Piece original) {
		for (int i = 0; i < p.n; i++) {
			assertEquals(1, p.wa[i] + p.wb[i] + p.wc[i], 1e-9, "weights of corner " + i);
			assertEquals(p.wa[i] * original.x[0] + p.wb[i] * original.x[1] + p.wc[i] * original.x[2], p.x[i], 1e-9, "x of corner " + i);
			assertEquals(p.wa[i] * original.y[0] + p.wb[i] * original.y[1] + p.wc[i] * original.y[2], p.y[i], 1e-9, "y of corner " + i);
			assertEquals(p.wa[i] * original.z[0] + p.wb[i] * original.z[1] + p.wc[i] * original.z[2], p.z[i], 1e-9, "z of corner " + i);
		}
	}

	private static double side(Piece p, int i, double nx, double ny, double nz) {
		return nx * p.x[i] + ny * p.y[i] + nz * p.z[i];
	}

	// ---- Piece: the triangle, its area -----------------------------------------------------------------------------

	@Test
	void aTriangleHasItsCornersAndWeighsEachOfThemWholly() {
		Piece p = tri(1, 2, 3, -4, 5, 6, 7, -8, 9);
		assertEquals(3, p.n);
		assertEquals(1, p.x[0]);
		assertEquals(-4, p.x[1]);
		assertEquals(7, p.x[2]);
		assertEquals(2, p.y[0]);
		assertEquals(5, p.y[1]);
		assertEquals(-8, p.y[2]);
		assertEquals(3, p.z[0]);
		assertEquals(6, p.z[1]);
		assertEquals(9, p.z[2]);
		assertEquals(List.of(1.0, 0.0, 0.0), List.of(p.wa[0], p.wb[0], p.wc[0]));
		assertEquals(List.of(0.0, 1.0, 0.0), List.of(p.wa[1], p.wb[1], p.wc[1]));
		assertEquals(List.of(0.0, 0.0, 1.0), List.of(p.wa[2], p.wb[2], p.wc[2]));
	}

	@Test
	void theAreaIsTwiceTheRealAreaWhateverThePlaneAndOrder() {
		assertEquals(1, tri(0, 0, 0, 1, 0, 0, 0, 1, 0).area(), EPS);
		assertEquals(1, tri(0, 0, 0, 0, 1, 0, 1, 0, 0).area(), EPS, "the other way round");
		assertEquals(1, tri(0, 0, 5, 0, 1, 5, 1, 0, 5).area(), EPS, "far from the origin");
		assertEquals(Math.sqrt(3), tri(1, 0, 0, 0, 1, 0, 0, 0, 1).area(), EPS, "tilted");
		assertEquals(0, tri(0, 0, 0, 1, 1, 1, 2, 2, 2).area(), EPS, "all on a line");
		// a unit square: the fan from its first corner has two triangles, and both count
		Piece square = new Piece(4);
		double[][] at = {{0, 0, 3}, {1, 0, 3}, {1, 1, 3}, {0, 1, 3}};
		for (int i = 0; i < 4; i++) {
			square.x[i] = at[i][0];
			square.y[i] = at[i][1];
			square.z[i] = at[i][2];
		}
		assertEquals(2, square.area(), EPS);
		// a bent quad (one corner off the plane of the others) is the fan of its two triangles all the same
		Piece pentagon = new Piece(5);
		double[][] five = {{0, 0, 3}, {2, 0, 3}, {3, 1, 3}, {1, 3, 3}, {-1, 1, 3}};
		for (int i = 0; i < 5; i++) {
			pentagon.x[i] = five[i][0];
			pentagon.y[i] = five[i][1];
			pentagon.z[i] = five[i][2];
		}
		assertEquals(2 * 7.0, pentagon.area(), EPS, "the shoelace area of that pentagon is 7");
	}

	// ---- Piece.keep ------------------------------------------------------------------------------------------------

	@Test
	void aPieceWhollyOnTheKeptSideIsKeptAsItIsAndNothingIsKeptOfTheOtherSide() {
		Piece p = tri(0, 1, 1, 2, 2, 1, -2, 3, 1);
		assertSame(p, p.keep(0, 1, 0, true));
		assertNull(p.keep(0, 1, 0, false));
		Piece below = tri(0, -1, 1, 2, -2, 1, -2, -3, 1);
		assertSame(below, below.keep(0, 1, 0, false));
		assertNull(below.keep(0, 1, 0, true));
	}

	@Test
	void aPieceOnThePlaneBelongsToBothSides() {
		Piece flat = tri(0, 0, 1, 2, 0, 1, -2, 0, 3);
		assertSame(flat, flat.keep(0, 1, 0, true));
		assertSame(flat, flat.keep(0, 1, 0, false));
	}

	@Test
	void aCornerOnThePlaneIsKeptWithoutAnotherNextToIt() {
		// b is on the plane, a above and c below: the upper part is a, b and where c's edge to a crosses; no crossing on a-b or b-c
		Piece p = tri(0, 1, 1, 2, 0, 1, -2, -1, 1);
		Piece up = p.keep(0, 1, 0, true);
		assertEquals(3, up.n);
		assertEquals(List.of(0.0, 1.0, 1.0), List.of(up.x[0], up.y[0], up.z[0]));
		assertEquals(List.of(2.0, 0.0, 1.0), List.of(up.x[1], up.y[1], up.z[1]));
		assertEquals(List.of(-1.0, 0.0, 1.0), List.of(up.x[2], up.y[2], up.z[2]));
		Piece down = p.keep(0, 1, 0, false);
		assertEquals(3, down.n);
		assertEquals(List.of(2.0, 0.0, 1.0), List.of(down.x[0], down.y[0], down.z[0]));
		assertEquals(List.of(-2.0, -1.0, 1.0), List.of(down.x[1], down.y[1], down.z[1]));
		assertEquals(List.of(-1.0, 0.0, 1.0), List.of(down.x[2], down.y[2], down.z[2]));
	}

	@Test
	void aPieceTouchingThePlaneOnlyAtACornerHasNoPartOnTheOtherSide() {
		Piece p = tri(0, 1, 1, 2, 2, 1, -2, 0, 1);
		assertSame(p, p.keep(0, 1, 0, true));
		assertNull(p.keep(0, 1, 0, false), "one corner on the plane is no piece");
		Piece edge = tri(0, 1, 1, 2, 0, 1, -2, 0, 1);
		assertNull(edge.keep(0, 1, 0, false), "an edge on the plane is no piece");
	}

	@Test
	void aCutCrossesEachEdgeWhereThePlaneIsAndWeighsTheCornersThere() {
		// a above, b and c below: the plane y = 0 halves a-b and c-a
		Piece p = tri(0, 1, 1, 2, -1, 1, -2, -1, 1);
		Piece up = p.keep(0, 1, 0, true);
		assertEquals(3, up.n);
		assertEquals(2, up.area(), EPS);
		assertEquals(List.of(0.0, 1.0, 1.0), List.of(up.x[0], up.y[0], up.z[0]));
		assertEquals(List.of(1.0, 0.0, 1.0), List.of(up.x[1], up.y[1], up.z[1]), "on a-b");
		assertEquals(List.of(-1.0, 0.0, 1.0), List.of(up.x[2], up.y[2], up.z[2]), "on c-a");
		assertEquals(List.of(1.0, 0.0, 0.0), List.of(up.wa[0], up.wb[0], up.wc[0]));
		assertEquals(List.of(0.5, 0.5, 0.0), List.of(up.wa[1], up.wb[1], up.wc[1]));
		assertEquals(List.of(0.5, 0.0, 0.5), List.of(up.wa[2], up.wb[2], up.wc[2]));
		Piece down = p.keep(0, 1, 0, false);
		assertEquals(4, down.n);
		assertEquals(p.area() - 2, down.area(), EPS);
		assertWeighsTheOriginal(down, p);
	}

	@Test
	void aCrossingIsWhereTheDistancesToThePlaneSayNotHalfway() {
		// a is 1 above the plane, b is 3 below: the crossing is a quarter of the way from a to b
		Piece p = tri(0, 1, 1, 4, -3, 1, 8, 5, 1);
		Piece up = p.keep(0, 1, 0, true);
		assertEquals(4, up.n);
		assertEquals(1, up.x[1], EPS);
		assertEquals(0, up.y[1], EPS);
		assertEquals(0.75, up.wa[1], EPS);
		assertEquals(0.25, up.wb[1], EPS);
		assertWeighsTheOriginal(up, p);
		Piece other = p.keep(0, -1, 0, true); // the same plane seen from the other side keeps the lower part
		Piece down = p.keep(0, 1, 0, false);
		assertEquals(down.n, other.n);
		assertEquals(down.area(), other.area(), EPS);
	}

	@Test
	void theTwoPartsOfACutMeetWithoutAGapOrAnOverlap() {
		Random r = new Random(280);
		for (int round = 0; round < 400; round++) {
			Piece p = randomTriangle(r, r.nextDouble() * 6.28, (r.nextDouble() - 0.5) * 3, 0.01 + r.nextDouble());
			double nx = r.nextGaussian(), ny = r.nextGaussian(), nz = r.nextGaussian();
			Piece front = p.keep(nx, ny, nz, true), back = p.keep(nx, ny, nz, false);
			double sum = (front == null ? 0 : front.area()) + (back == null ? 0 : back.area());
			assertEquals(p.area(), sum, 1e-9 * Math.max(1, p.area()), "round " + round);
			if (front != null) {
				assertWeighsTheOriginal(front, p);
				for (int i = 0; i < front.n; i++) {
					assertTrue(side(front, i, nx, ny, nz) >= -1e-6 * Math.sqrt(nx * nx + ny * ny + nz * nz) - 1e-9, "front corner " + i);
				}
			}
			if (back != null) {
				assertWeighsTheOriginal(back, p);
				for (int i = 0; i < back.n; i++) {
					assertTrue(side(back, i, nx, ny, nz) <= 1e-6 * Math.sqrt(nx * nx + ny * ny + nz * nz) + 1e-9, "back corner " + i);
				}
			}
		}
	}

	@Test
	void aCornerWithinAMillionthOfThePlaneIsOnItWhateverThePlanesNormalLength() {
		for (double len : new double[] {1, 3, 0.25}) {
			// b lies 5e-7 below the plane y = 0 (in units of the normal's length 1): on it; c lies 2e-6 below: not on it
			double hair = 5e-7, far = 2e-6;
			Piece onIt = tri(0, 1, 1, 2, -hair, 1, -2, -1, 1);
			Piece up = onIt.keep(0, len, 0, true);
			assertEquals(3, up.n, "normal length " + len);
			assertEquals(-hair, up.y[1], 1e-9, "b stays where it is, no crossing a hair from it (normal " + len + ")");
			assertEquals(2, up.x[1], "b itself is a corner of the upper part (normal " + len + ")");
			Piece notOn = tri(0, 1, 1, 2, -far, 1, -2, -1, 1);
			Piece upAgain = notOn.keep(0, len, 0, true);
			assertEquals(3, upAgain.n, "normal length " + len);
			for (int i = 0; i < upAgain.n; i++) {
				assertTrue(upAgain.y[i] >= -1e-12, "no corner of the upper part is below the plane (normal " + len + ")");
				assertTrue(upAgain.x[i] != 2, "b is cut away, its edges crossed instead (normal " + len + ")");
			}
		}
	}

	@Test
	void aPieceWithOnlyCornersOnThePlaneOnTheOtherSideHasNoPartThere() {
		// A quad (from an earlier cut): three corners on the plane y = 0 (one of them 5e-7 off it, as a rounded float leaves it),
		// the fourth above. Nothing of it is below, and three corners that are not quite in line are no sliver of a piece.
		Piece quad = new Piece(4);
		double[][] at = {{2, 0, 1}, {0, 5e-7, 1.5}, {-2, 0, 1}, {0, 1, 1}};
		for (int i = 0; i < 4; i++) {
			quad.x[i] = at[i][0];
			quad.y[i] = at[i][1];
			quad.z[i] = at[i][2];
		}
		assertNull(quad.keep(0, 1, 0, false));
		assertSame(quad, quad.keep(0, 1, 0, true));
	}

	@Test
	void aSliverLeftOfACutIsNoPiece() {
		// a is just over the snap distance above the plane, and the others far below: what is left is a few millionths wide
		Piece sliver = tri(0, 1.1e-6, 1, 1e-4, -1e-2, 1, -1e-4, -1e-2, 1);
		assertNull(sliver.keep(0, 1, 0, true), "twice its area is about 2e-14");
		// a bigger one, twice its area some 2.4e-12, is still a piece
		Piece small = tri(0, 1.1e-6, 1, 1, -1, 1, -1, -1, 1);
		Piece kept = small.keep(0, 1, 0, true);
		assertNotNull(kept);
		assertTrue(kept.area() > 1e-12 && kept.area() < 1e-10, "" + kept.area());
	}

	// ---- round: what a round patch covers ---------------------------------------------------------------------------

	/** A square patch, 1 either way from its middle in the plane z = 4: it covers what the camera sees within a quarter either way of straight ahead. */
	private static Cover square(boolean reversed) {
		float[] rx = {-1, 1, 1, -1}, ry = {-1, -1, 1, 1}, rz = {4, 4, 4, 4};
		if (reversed) {
			reverse(rx);
			reverse(ry);
		}
		return SkyCut.round(rx, ry, rz, 0, 0, 4);
	}

	private static void reverse(float[] a) {
		for (int i = 0, j = a.length - 1; i < j; i++, j--) {
			float t = a[i];
			a[i] = a[j];
			a[j] = t;
		}
	}

	@Test
	void aPieceInsideTheRoundPatchIsAllCoveredAndOneOutsideIsNotAtAll() {
		for (boolean reversed : new boolean[] {false, true}) {
			Cover square = square(reversed);
			List<Piece> inside = square.outside(tri(-0.5, -0.5, 4, 0.5, -0.5, 4, 0, 0.5, 4));
			assertNotNull(inside, "reversed: " + reversed);
			assertTrue(inside.isEmpty(), "all of it is covered");
			assertNull(square.outside(tri(2, 0, 4, 3, 0, 4, 2, 1, 4)), "right of the patch");
			assertNull(square.outside(tri(-3, 0, 4, -2, 1, 4, -2, -1, 4)), "left of it");
			assertNull(square.outside(tri(0, 2, 4, 1, 3, 4, -1, 3, 4)), "above it");
			assertNull(square.outside(tri(0, -2, 4, 1, -3, 4, -1, -3, 4)), "below it");
			assertNull(square.outside(tri(-0.5, -0.5, -4, 0.5, -0.5, -4, 0, 0.5, -4)), "the same piece behind the camera");
		}
	}

	@Test
	void aPieceAcrossThePatchsEdgeKeepsWhatIsOutside() {
		for (boolean reversed : new boolean[] {false, true}) {
			// x, y >= 0 and x + y <= 3 in the plane z = 4: the patch takes the unit square at its corner
			Piece p = tri(0, 0, 4, 3, 0, 4, 0, 3, 4);
			List<Piece> left = square(reversed).outside(p);
			assertNotNull(left);
			assertEquals(7, areas(left), 1e-6, "9 twice, less the unit square's 2; reversed " + reversed);
			for (Piece q : left) {
				assertWeighsTheOriginal(q, p);
				double x = 0, y = 0;
				for (int i = 0; i < q.n; i++) {
					x += q.x[i] / q.n;
					y += q.y[i] / q.n;
				}
				assertTrue(Math.max(Math.abs(x), Math.abs(y)) > 1, "a left piece is outside the square: " + x + ", " + y);
			}
		}
	}

	@Test
	void aPieceThatBothCoversAndLeavesGoesThroughEveryEdge() {
		// Across two edges at once (the top right corner) and across all four (a big piece round the patch)
		Piece corner = tri(0, 0, 4, 2, 0, 4, 0, 2, 4);
		assertEquals(corner.area() - 2 * 1.0, areas(square(false).outside(corner)), 1e-6);
		Piece round = tri(-5, -3, 4, 5, -3, 4, 0, 6, 4);
		assertEquals(round.area() - 2 * 4.0, areas(square(false).outside(round)), 1e-6, "all but the 2 x 2 square");
	}

	@Test
	void theRoundPatchCutsAsTheCameraSeesItWhateverItsOutline() {
		Random r = new Random(281);
		// a skew hexagon round a middle that is not its centre, and a triangle; one ring named both ways round
		float[][] hexX = {{-1.0f, -0.4f, 0.9f, 1.2f, 0.3f, -0.8f}, {-1.0f, -0.4f, 0.9f, 1.2f, 0.3f, -0.8f}};
		float[][] hexY = {{0.1f, -1.1f, -0.9f, 0.4f, 1.3f, 1.0f}, {0.1f, -1.1f, -0.9f, 0.4f, 1.3f, 1.0f}};
		float[] hz = {3, 3, 3, 3, 3, 3};
		reverse(hexX[1]);
		reverse(hexY[1]);
		float[][] triX = {{-1, 2, 0}, {0, 2, -1}}, triY = {{-1, -1, 2}, {2, -1, -1}};
		float[] tz = {2, 2, 2};
		List<Object[]> patches = new ArrayList<>();
		for (int w = 0; w < 2; w++) {
			patches.add(new Object[] {SkyCut.round(hexX[w], hexY[w], hz, 0.1f, 0.1f, 3), polygon(hexX[w], hexY[w], hz)});
			patches.add(new Object[] {SkyCut.round(triX[w], triY[w], tz, 0.3f, 0.3f, 2), polygon(triX[w], triY[w], tz)});
		}
		patches.add(new Object[] {square(false), polygon(new float[] {-1, 1, 1, -1}, new float[] {-1, -1, 1, 1}, new float[] {4, 4, 4, 4})});
		for (Object[] patch : patches) {
			Cover cover = (Cover) patch[0];
			double[][] ring = (double[][]) patch[1];
			for (int round = 0; round < 250; round++) {
				Piece p = randomTriangle(r, 0.05, 0.05, 0.02 + 0.5 * r.nextDouble(), 0, 0, 1);
				check("round " + round, p, cover, d -> {
					if (d[2] <= 0.05 * Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2])) {
						return d[2] < 0 ? -1 : 0;
					}
					return inside2d(ring, d[0] / d[2], d[1] / d[2]);
				}, r);
			}
		}
	}

	// ---- below: what a band round the horizon covers ---------------------------------------------------------------------

	/** The top row of a band with {@code n} corners at the given heights, at the yaws Minecraft gives 360 j / n degrees. */
	private static float[][] top(double... elevations) {
		int n = elevations.length;
		float[][] t = new float[3][n];
		for (int j = 0; j < n; j++) {
			double yaw = 2 * Math.PI * j / n;
			t[0][j] = (float) (-Math.cos(elevations[j]) * Math.sin(yaw));
			t[1][j] = (float) Math.sin(elevations[j]);
			t[2][j] = (float) (Math.cos(elevations[j]) * Math.cos(yaw));
		}
		return t;
	}

	private static Cover band(float[][] t) {
		return SkyCut.below(t[0], t[1], t[2]);
	}

	/** The points right above the middle of column {@code j} of an even band of 4 columns at the elevation {@code e}: the edge's great circle rises there. */
	private static Piece aboveColumn(int j, double elevation, double height) {
		double yaw = 2 * Math.PI * (j + 0.5) / 4;
		return tri(-Math.sin(yaw) * Math.cos(elevation), Math.sin(elevation) + height, Math.cos(yaw) * Math.cos(elevation),
				-Math.sin(yaw + 0.1) * Math.cos(elevation), Math.sin(elevation) + height, Math.cos(yaw + 0.1) * Math.cos(elevation),
				-Math.sin(yaw - 0.1) * Math.cos(elevation), Math.sin(elevation) + height + 0.01, Math.cos(yaw - 0.1) * Math.cos(elevation));
	}

	@Test
	void aPieceHigherThanTheBandEverRisesIsNotCoveredAtAll() {
		Cover band = band(top(0.5, 0.5, 0.5, 0.5));
		// the edge between two corners at 0.5 rad rises to about 0.63 of the radius at its middle; the zenith is 1
		assertNull(band.outside(tri(0, 1, 0.01, 0.02, 1, 0, -0.02, 1, -0.01)));
		// a piece above even the highest edge (every corner above 0.72 of the radius), though it is cut by nothing
		assertNull(band.outside(aboveColumn(0, 0.9, 0.0)));
	}

	@Test
	void aPieceUnderTheBandInsideOneColumnIsAllCoveredAndOneAboveItIsNot() {
		Cover band = band(top(0.5, 0.5, 0.5, 0.5));
		List<Piece> under = band.outside(aboveColumn(0, 0.1, 0.0));
		assertNotNull(under);
		assertTrue(under.isEmpty());
		assertNull(band.outside(aboveColumn(1, 0.75, 0.0)), "above every edge: nothing of it is covered");
		assertNull(band.outside(aboveColumn(2, 1.2, 0.0)));
	}

	@Test
	void aPieceAcrossABandsTopEdgeKeepsTheOnesAbove() {
		Cover band = band(top(0.5, 0.5, 0.5, 0.5));
		// one column's middle: the edge is at 0.632 of the radius up there, the piece spans 0.5 to 0.8
		Piece p = tri(-0.6, 0.5, 0.6, -0.6, 0.8, 0.6, -0.5, 0.5, 0.5);
		List<Piece> left = band.outside(p);
		assertNotNull(left);
		assertEquals(1, left.size());
		assertTrue(left.get(0).area() < p.area() && left.get(0).area() > 0);
		assertWeighsTheOriginal(left.get(0), p);
	}

	@Test
	void aBandCoversAcrossItsColumnsSidesToo() {
		float[][] t = top(0.5, 0.5, 0.5, 0.5);
		Cover band = band(t);
		// below the band, over the side between column 0 and column 1 (yaw 90 degrees, at -x)
		Piece p = tri(-1, -0.2, 0.2, -1, -0.2, -0.2, -1, -0.8, 0);
		List<Piece> left = band.outside(p);
		assertNotNull(left);
		assertTrue(left.isEmpty(), "all of it lies below the band's top row, on both sides of the meridian: " + areas(left));
		// the same over the side where the next column's top is far lower: the part over that column is not covered
		Cover jagged = band(top(0.5, 0.1, 0.5, 0.5));
		Piece high = tri(-1, 0.3, 0.2, -1, 0.3, -0.2, -1, -0.8, 0);
		List<Piece> notCovered = jagged.outside(high);
		assertNotNull(notCovered);
		assertFalse(notCovered.isEmpty(), "the high corners are over column 1, whose top is at 0.1 rad");
		assertWeighsTheOriginal(notCovered.get(0), high);
	}

	@Test
	void aBandCutsAsTheCameraSeesItWhateverItsHeightsAndColumns() {
		Random r = new Random(282);
		double[][] heights = {{0.5, 0.5, 0.5, 0.5}, {0.3, 0.3, 0.3, 0.3, 0.3, 0.3, 0.3, 0.3}, {0.2, 0.6, 0.2, 0.6, 0.2, 0.6},
				{0.7, 0.1, 0.35}, {0.45, 0.4, 0.5, 0.35, 0.45, 0.5, 0.4, 0.3, 0.55, 0.4}, {-0.1, 0.2, 0.0, 0.3, 0.1}};
		for (double[] h : heights) {
			float[][] t = top(h);
			Cover band = band(t);
			ToIntFunction<double[]> covered = bandOracle(t);
			for (int round = 0; round < 400; round++) {
				Piece p = randomTriangle(r, 6.28 * r.nextDouble(), (r.nextDouble() - 0.4) * 2.4, 0.01 + 0.9 * r.nextDouble() * r.nextDouble());
				check(h.length + " columns, round " + round, p, band, covered, r);
			}
		}
	}

	/** The elevation (radians) at which the band's top edge passes over the middle of column {@code j}. */
	private static double edgeAt(float[][] t, int j) {
		ToIntFunction<double[]> covered = bandOracle(t);
		double yaw = 2 * Math.PI * (j + 0.5) / t[0].length, lo = -0.5, hi = 1.4;
		for (int i = 0; i < 50; i++) {
			double mid = (lo + hi) / 2;
			double[] d = {-Math.cos(mid) * Math.sin(yaw), Math.sin(mid), Math.cos(mid) * Math.cos(yaw)};
			if (covered.applyAsInt(d) > 0) {
				lo = mid;
			} else {
				hi = mid;
			}
		}
		return lo;
	}

	/** A small piece in column {@code j}'s middle, three corners at these elevations (radians). */
	private static Piece smallAt(int n, int j, double... elevations) {
		double yaw = 2 * Math.PI * (j + 0.5) / n;
		double[] dyaw = {0, 0.03, -0.03};
		double[][] c = new double[3][];
		for (int i = 0; i < 3; i++) {
			c[i] = new double[] {-Math.cos(elevations[i]) * Math.sin(yaw + dyaw[i]), Math.sin(elevations[i]), Math.cos(elevations[i]) * Math.cos(yaw + dyaw[i])};
		}
		return tri(c[0][0], c[0][1], c[0][2], c[1][0], c[1][1], c[1][2], c[2][0], c[2][1], c[2][2]);
	}

	@Test
	void aPieceOverOneColumnIsCutOnlyByThatColumnsEdgeWhateverTheNeighboursHeights() {
		// Columns of different heights: the edge of a neighbour, taken on past its own column, runs over or under this piece, but
		// the piece is only looked at in its own column. Above its edge: left whole, as null; under it: all covered; across it: cut.
		for (double[] h : new double[][] {{0.6, 0.1, 0.6, 0.1}, {0.1, 0.6, 0.1, 0.6}, {0.7, 0.2, 0.5, 0.1, 0.6, 0.3}, {0.05, 0.05, 0.6, 0.05}}) {
			float[][] t = top(h);
			Cover band = band(t);
			for (int j = 0; j < h.length; j++) {
				double edge = edgeAt(t, j);
				String what = h.length + " columns, column " + j + ", edge at " + edge;
				assertNull(band.outside(smallAt(h.length, j, edge + 0.02, edge + 0.03, edge + 0.04)), "above: " + what);
				List<Piece> under = band.outside(smallAt(h.length, j, edge - 0.02, edge - 0.03, edge - 0.04));
				assertNotNull(under, "under: " + what);
				assertTrue(under.isEmpty(), "under: " + what);
				Piece across = smallAt(h.length, j, edge - 0.03, edge + 0.03, edge + 0.04);
				List<Piece> left = band.outside(across);
				assertNotNull(left, "across: " + what);
				assertEquals(1, left.size(), what);
				assertTrue(left.get(0).area() < across.area() && left.get(0).area() > 0, what);
			}
		}
	}

	// ---- horizon, belowHorizon --------------------------------------------------------------------------------------

	@Test
	void theHorizonSplitsWhatCrossesItAndNothingElse() {
		Cover horizon = SkyCut.horizon();
		assertNull(horizon.outside(tri(0, 1, 1, 2, 2, 1, -2, 3, 1)), "wholly above");
		assertNull(horizon.outside(tri(0, -1, 1, 2, -2, 1, -2, -3, 1)), "wholly below");
		Piece across = tri(0, 1, 1, 2, -1, 1, -2, -1, 1);
		List<Piece> parts = horizon.outside(across);
		assertEquals(2, parts.size());
		assertEquals(across.area(), areas(parts), EPS);
		for (int i = 0; i < parts.get(0).n; i++) {
			assertTrue(parts.get(0).y[i] >= -EPS, "the first part is above");
		}
		for (int i = 0; i < parts.get(1).n; i++) {
			assertTrue(parts.get(1).y[i] <= EPS, "the second part is below");
		}
	}

	@Test
	void aPieceOnlyTouchingTheHorizonComesBackWholeAsOnePiece() {
		Cover horizon = SkyCut.horizon();
		Piece above = tri(0, 1, 1, 2, 0, 1, -2, 2, 1);
		assertEquals(List.of(above), horizon.outside(above));
		Piece below = tri(0, -1, 1, 2, 0, 1, -2, -2, 1);
		assertEquals(List.of(below), horizon.outside(below));
		// the same with a corner a hair from the horizon, as a rounded float leaves it
		Piece hair = tri(0, 1, 1, 2, 5e-7, 1, -2, 2, 1);
		List<Piece> parts = horizon.outside(hair);
		assertEquals(1, parts.size(), "no sliver of a piece above the horizon");
		assertSame(hair, parts.get(0));
		Piece hairBelow = tri(0, -1, 1, 2, -5e-7, 1, -2, -2, 1);
		parts = horizon.outside(hairBelow);
		assertEquals(1, parts.size());
		assertSame(hairBelow, parts.get(0));
	}

	@Test
	void theHorizonCoversNothingWhatEverIsCrossed() {
		Random r = new Random(283);
		for (int round = 0; round < 400; round++) {
			Piece p = randomTriangle(r, 6.28 * r.nextDouble(), (r.nextDouble() - 0.5) * 1.2, 0.01 + 0.8 * r.nextDouble());
			if (round % 3 == 0) {
				p.y[r.nextInt(3)] = 0; // a corner on the horizon
			}
			check("horizon, round " + round, p, SkyCut.horizon(), d -> -1, r);
		}
	}

	@Test
	void belowTheHorizonACoverIsCutAndAboveItNothingIsCovered() {
		Cover patch = square(false);
		Cover belowHorizon = SkyCut.belowHorizon(patch);
		// the square patch spans y from -1 to 1 at z = 4: the part of it above the horizon is not covered here
		Piece across = tri(-0.5, -0.5, 4, 0.5, -0.5, 4, 0, 0.5, 4);
		List<Piece> left = belowHorizon.outside(across);
		assertNotNull(left);
		assertEquals(1, left.size(), "what lies above the horizon is left");
		assertTrue(left.get(0).y[0] >= -EPS && left.get(0).y[1] >= -EPS && left.get(0).y[2] >= -EPS);
		assertNull(belowHorizon.outside(tri(-0.5, 0.2, 4, 0.5, 0.2, 4, 0, 0.9, 4)), "above the horizon: nothing covered");
		assertNull(belowHorizon.outside(tri(2, -0.5, 4, 3, -0.5, 4, 2, -0.1, 4)), "below it, but outside the patch");
		List<Piece> covered = belowHorizon.outside(tri(-0.5, -0.9, 4, 0.5, -0.9, 4, 0, -0.1, 4));
		assertNotNull(covered);
		assertTrue(covered.isEmpty(), "below it and inside the patch: all covered");
	}

	@Test
	void aPieceLyingOnTheHorizonIsNotListedTwice() {
		// flat on the horizon and across the square patch: the part off the patch is left, once
		Piece p = tri(-3, 0, 4, 3, 0, 4, 0, 0, 8);
		List<Piece> left = SkyCut.belowHorizon(square(false)).outside(p);
		assertNotNull(left);
		for (Piece q : left) {
			assertWeighsTheOriginal(q, p);
		}
		assertTrue(areas(left) < p.area() - EPS, "the patch covers some of it: " + areas(left) + " of " + p.area());
		assertTrue(areas(left) > 0);
	}

	@Test
	void belowTheHorizonCoversWhatItsCoverDoesThereAndNothingAbove() {
		Random r = new Random(284);
		float[][] t = top(0.3, 0.3, 0.3, 0.3, 0.3, 0.3);
		Cover inner = band(t);
		ToIntFunction<double[]> innerOracle = bandOracle(t);
		Cover belowHorizon = SkyCut.belowHorizon(inner);
		for (int round = 0; round < 500; round++) {
			Piece p = randomTriangle(r, 6.28 * r.nextDouble(), (r.nextDouble() - 0.5) * 1.4, 0.01 + 0.8 * r.nextDouble());
			if (round % 4 == 0) {
				p.y[r.nextInt(3)] = 0;
			}
			check("belowHorizon, round " + round, p, belowHorizon, d -> {
				if (Math.abs(d[1]) < 1e-6 * Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2])) {
					return 0;
				}
				return d[1] > 0 ? -1 : innerOracle.applyAsInt(d);
			}, r);
		}
	}

	// ---- uncovered: several covers one after another ---------------------------------------------------------------------

	@Test
	void whatNoCoverTouchesIsNullAndWhatOneCoversWhollyIsEmpty() {
		Piece away = tri(0, 1, 0.01, 0.02, 1, 0, -0.02, 1, -0.01); // at the zenith: above the band, and far from the patch
		assertNull(SkyCut.uncovered(away, square(false)));
		assertNull(SkyCut.uncovered(away, square(false), band(top(0.5, 0.5, 0.5, 0.5)), SkyCut.belowHorizon(square(false))));
		assertNull(SkyCut.uncovered(away));
		Piece inside = tri(-0.5, -0.5, 4, 0.5, -0.5, 4, 0, 0.5, 4);
		List<Piece> gone = SkyCut.uncovered(inside, square(false));
		assertNotNull(gone);
		assertTrue(gone.isEmpty());
		// the first cover leaves two pieces, the second takes all of one of them and cuts the other
		List<Piece> some = SkyCut.uncovered(inside, square(false), SkyCut.horizon());
		assertNotNull(some);
		assertTrue(some.isEmpty(), "nothing of it was left for the horizon to cut");
	}

	@Test
	void eachCoverCutsWhatTheOnesBeforeItLeft() {
		Piece p = tri(-3, -1.5, 4, 3, -1.5, 4, 0, 3, 4);
		List<Piece> byPatch = SkyCut.uncovered(p, square(false));
		List<Piece> both = SkyCut.uncovered(p, square(false), SkyCut.horizon());
		assertNotNull(byPatch);
		assertNotNull(both);
		assertTrue(both.size() > byPatch.size(), "the horizon splits what is left: " + byPatch.size() + " then " + both.size());
		assertEquals(areas(byPatch), areas(both), 1e-9, "splitting covers nothing more");
		// a cover that touches nothing of what is left keeps it as it is
		Cover behind = SkyCut.round(new float[] {-1, 1, 1, -1}, new float[] {-1, -1, 1, 1}, new float[] {-4, -4, -4, -4}, 0, 0, -4);
		List<Piece> same = SkyCut.uncovered(p, square(false), behind);
		assertNotNull(same);
		assertEquals(areas(byPatch), areas(same), 1e-9);
		for (Piece q : same) {
			assertFalse(q.n < 3);
		}
	}

	@Test
	void severalCoversTogetherLeaveWhatNoneOfThemCovers() {
		Random r = new Random(285);
		float[][] t = top(0.4, 0.6, 0.4, 0.6, 0.4, 0.6, 0.4, 0.6);
		Cover band = band(t);
		ToIntFunction<double[]> bandOracle = bandOracle(t);
		float[] rx = {-0.5f, 0.5f, 0.5f, -0.5f}, ry = {0.3f, 0.3f, 0.9f, 0.9f}, rz = {1, 1, 1, 1};
		Cover patch = SkyCut.round(rx, ry, rz, 0, 0.6f, 1);
		double[][] ring = polygon(rx, ry, rz);
		ToIntFunction<double[]> patchOracle = d -> d[2] <= 1e-3 ? (d[2] < 0 ? -1 : 0) : inside2d(ring, d[0] / d[2], d[1] / d[2]);
		for (int round = 0; round < 400; round++) {
			Piece p = randomTriangle(r, 0.2 * r.nextGaussian(), 0.6 + 0.4 * r.nextGaussian(), 0.02 + 0.5 * r.nextDouble());
			Cover[] covers = round % 2 == 0 ? new Cover[] {band, patch, SkyCut.horizon()} : new Cover[] {SkyCut.horizon(), patch, band};
			List<Piece> pieces = SkyCut.uncovered(p, covers);
			for (int s = 0; s < 80; s++) {
				double[] w = weights(r);
				double[] d = at(p, w);
				int a = bandOracle.applyAsInt(d), b = patchOracle.applyAsInt(d);
				if (a == 0 || b == 0) {
					continue;
				}
				boolean covered = a > 0 || b > 0;
				if (pieces == null) {
					assertFalse(covered, "round " + round + ": nothing is cut, yet a point of it is covered");
					continue;
				}
				int in = 0;
				boolean unsure = false;
				for (Piece q : pieces) {
					int m = inside2d(weightPolygon(q), w[1], w[2]);
					unsure |= m == 0;
					in += m > 0 ? 1 : 0;
				}
				if (!unsure) {
					assertEquals(covered ? 0 : 1, in, "round " + round + ", point " + java.util.Arrays.toString(w));
				}
			}
		}
	}

	// ---- The oracles and the sampling ---------------------------------------------------------------------------------

	private static Piece randomTriangle(Random r, double yaw, double elevation, double size) {
		return randomTriangle(r, yaw, elevation, size, Double.NaN, Double.NaN, Double.NaN);
	}

	/**
	 * A random triangle near the direction of yaw/elevation, or near (x, y, z) when that is given (the yaw and elevation then
	 * its spread), of about {@code size} wide, with no corner near the origin.
	 */
	private static Piece randomTriangle(Random r, double yaw, double elevation, double size, double x, double y, double z) {
		double bx, by, bz;
		if (Double.isNaN(x)) {
			bx = -Math.cos(elevation) * Math.sin(yaw);
			by = Math.sin(elevation);
			bz = Math.cos(elevation) * Math.cos(yaw);
		} else {
			bx = x + yaw * r.nextGaussian();
			by = y + elevation * r.nextGaussian();
			bz = z;
		}
		double len = Math.sqrt(bx * bx + by * by + bz * bz);
		bx /= len;
		by /= len;
		bz /= len;
		while (true) {
			double[][] c = new double[3][];
			boolean ok = true;
			for (int i = 0; i < 3; i++) {
				c[i] = new double[] {bx + size * r.nextGaussian(), by + size * r.nextGaussian(), bz + size * r.nextGaussian()};
				ok &= Math.sqrt(c[i][0] * c[i][0] + c[i][1] * c[i][1] + c[i][2] * c[i][2]) > 0.2;
			}
			if (ok) {
				return tri(c[0][0], c[0][1], c[0][2], c[1][0], c[1][1], c[1][2], c[2][0], c[2][1], c[2][2]);
			}
		}
	}

	/** A random point of a triangle, as the weights of its three corners. */
	private static double[] weights(Random r) {
		double u = r.nextDouble(), v = r.nextDouble();
		if (u + v > 1) {
			u = 1 - u;
			v = 1 - v;
		}
		return new double[] {1 - u - v, u, v};
	}

	private static double[] at(Piece p, double[] w) {
		return new double[] {w[0] * p.x[0] + w[1] * p.x[1] + w[2] * p.x[2], w[0] * p.y[0] + w[1] * p.y[1] + w[2] * p.y[2],
				w[0] * p.z[0] + w[1] * p.z[1] + w[2] * p.z[2]};
	}

	/** The piece's outline in the weights of the original triangle's second and third corners. */
	private static double[][] weightPolygon(Piece q) {
		double[][] poly = new double[q.n][];
		for (int i = 0; i < q.n; i++) {
			poly[i] = new double[] {q.wb[i], q.wc[i]};
		}
		return poly;
	}

	private static double[][] polygon(float[] x, float[] y, float[] z) {
		double[][] ring = new double[x.length][];
		for (int i = 0; i < x.length; i++) {
			ring[i] = new double[] {x[i] / z[i], y[i] / z[i]};
		}
		return ring;
	}

	/** 1 when (px, py) is clearly inside the convex polygon, -1 when clearly outside, 0 within a millionth of an edge. */
	private static int inside2d(double[][] poly, double px, double py) {
		double area = 0;
		for (int i = 0; i < poly.length; i++) {
			double[] a = poly[i], b = poly[(i + 1) % poly.length];
			area += a[0] * b[1] - b[0] * a[1];
		}
		if (Math.abs(area) < 1e-14) {
			return -1;
		}
		double sign = Math.signum(area), nearest = Double.MAX_VALUE;
		for (int i = 0; i < poly.length; i++) {
			double[] a = poly[i], b = poly[(i + 1) % poly.length];
			double ex = b[0] - a[0], ey = b[1] - a[1], len = Math.hypot(ex, ey);
			if (len < 1e-12) {
				continue;
			}
			nearest = Math.min(nearest, sign * (ex * (py - a[1]) - ey * (px - a[0])) / len);
		}
		return nearest > 1e-6 ? 1 : nearest < -1e-6 ? -1 : 0;
	}

	/** 1 where a direction is under the band and in one of its columns for sure, -1 where it is for sure not, 0 near an edge or a side. */
	private static ToIntFunction<double[]> bandOracle(float[][] t) {
		int n = t[0].length;
		double[][] edge = new double[n][];
		for (int j = 0; j < n; j++) {
			int l = (j + 1) % n;
			double nx = (double) t[1][j] * t[2][l] - (double) t[2][j] * t[1][l];
			double ny = (double) t[2][j] * t[0][l] - (double) t[0][j] * t[2][l];
			double nz = (double) t[0][j] * t[1][l] - (double) t[1][j] * t[0][l];
			double len = Math.sqrt(nx * nx + ny * ny + nz * nz), s = ny < 0 ? -1 : 1;
			edge[j] = new double[] {s * nx / len, s * ny / len, s * nz / len};
		}
		return d -> {
			double len = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]), flat = Math.hypot(d[0], d[2]);
			double yaw = Math.atan2(-d[0], d[2]);
			if (yaw < 0) {
				yaw += 2 * Math.PI;
			}
			double column = yaw * n / (2 * Math.PI);
			int j = Math.min(n - 1, (int) Math.floor(column));
			double toSide = Math.min(column - j, j + 1 - column) * 2 * Math.PI / n * flat / len;
			double under = -(edge[j][0] * d[0] + edge[j][1] * d[1] + edge[j][2] * d[2]) / len;
			if (len < 0.05 || toSide < 1e-6 || Math.abs(under) < 1e-7) {
				return 0;
			}
			return under > 0 ? 1 : -1;
		};
	}

	/**
	 * Checks what {@code cover} says of the triangle {@code p} against {@code covered} (1 for sure covered, -1 for sure not, 0
	 * unsure): null means nothing of it is covered; else every sample of it that is covered lies in none of the pieces left
	 * and every other one in exactly one.
	 */
	private static void check(String what, Piece p, Cover cover, ToIntFunction<double[]> covered, Random r) {
		List<Piece> out = cover.outside(p);
		if (out != null) {
			for (Piece q : out) {
				assertTrue(q.n >= 3, what);
				assertWeighsTheOriginal(q, p);
			}
		}
		for (int s = 0; s < 80; s++) {
			double[] w = weights(r);
			int c = covered.applyAsInt(at(p, w));
			if (c == 0) {
				continue;
			}
			String where = what + ", point " + java.util.Arrays.toString(w) + " of " + java.util.Arrays.toString(p.x) + java.util.Arrays.toString(p.y)
					+ java.util.Arrays.toString(p.z);
			if (out == null) {
				assertEquals(-1, c, "nothing is cut, yet a point is covered: " + where);
				continue;
			}
			int in = 0;
			boolean unsure = false;
			for (Piece q : out) {
				int m = inside2d(weightPolygon(q), w[1], w[2]);
				unsure |= m == 0;
				in += m > 0 ? 1 : 0;
			}
			if (!unsure) {
				assertEquals(c > 0 ? 0 : 1, in, (c > 0 ? "a covered point is left: " : "an uncovered point is lost: ") + where);
			}
		}
	}
}
