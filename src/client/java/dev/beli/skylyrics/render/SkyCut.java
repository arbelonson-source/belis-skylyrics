package dev.beli.skylyrics.render;

import java.util.ArrayList;
import java.util.List;

/**
 * Cutting away the parts of a painted sky's layer that a nearer layer paints over (see {@link SkyMesh#cut}). Everything
 * here is seen from the camera at the origin: a flat piece of sky is cut by planes through the origin, so that what is
 * left meets the nearer layer's edge exactly as the camera sees it, whatever the two layers' distances. Free of Minecraft
 * classes, so it can be unit tested. Used once, as the skies are built.
 */
final class SkyCut {
	private SkyCut() {}

	/**
	 * How near a plane a corner may be and still count as on it, as a share of the sky's radius (the corners are directions
	 * on the unit sphere). A little more than a float holds of them: a corner that lies on a plane (one of the dome's corners
	 * on a band's side, say) but was rounded off it is taken as on it, so no crossing is put a hair from it, which would leave
	 * a sliver of a triangle with all but no width.
	 */
	private static final double ON = 1e-6;

	/**
	 * A flat convex polygon cut from a mesh's triangle: each corner's place, and its weights of the triangle's three corners
	 * (which give its colour as the GPU would have blended it there).
	 */
	static final class Piece {
		final int n;
		final double[] x, y, z, wa, wb, wc;

		Piece(int n) {
			this.n = n;
			x = new double[n];
			y = new double[n];
			z = new double[n];
			wa = new double[n];
			wb = new double[n];
			wc = new double[n];
		}

		/** The triangle {@code a b c} whole: its corners weigh 1 of themselves. */
		static Piece triangle(float[] a, float[] b, float[] c) {
			Piece p = new Piece(3);
			float[][] at = {a, b, c};
			for (int i = 0; i < 3; i++) {
				p.x[i] = at[i][0];
				p.y[i] = at[i][1];
				p.z[i] = at[i][2];
			}
			p.wa[0] = 1;
			p.wb[1] = 1;
			p.wc[2] = 1;
			return p;
		}

		/** Twice the area, as the length of the summed cross products of the fan from the first corner. */
		double area() {
			double sx = 0, sy = 0, sz = 0;
			for (int i = 1; i + 1 < n; i++) {
				double ax = x[i] - x[0], ay = y[i] - y[0], az = z[i] - z[0];
				double bx = x[i + 1] - x[0], by = y[i + 1] - y[0], bz = z[i + 1] - z[0];
				sx += ay * bz - az * by;
				sy += az * bx - ax * bz;
				sz += ax * by - ay * bx;
			}
			return Math.sqrt(sx * sx + sy * sy + sz * sz);
		}

		/**
		 * The part on the side of the plane through the origin with normal {@code n} where n·p is at least 0 ({@code front})
		 * or at most 0; null if none. Corners on the plane belong to both sides, so the two parts meet without a gap.
		 */
		Piece keep(double nx, double ny, double nz, boolean front) {
			double[] d = new double[n];
			double on = ON * Math.sqrt(nx * nx + ny * ny + nz * nz);
			int kept = 0, strictly = 0;
			for (int i = 0; i < n; i++) {
				double s = nx * x[i] + ny * y[i] + nz * z[i];
				d[i] = Math.abs(s) < on ? 0 : s;
				if (front ? d[i] >= 0 : d[i] <= 0) {
					kept++;
					strictly += d[i] != 0 ? 1 : 0;
				}
			}
			if (kept == n) {
				return this;
			}
			if (strictly == 0) {
				return null;
			}
			Piece out = new Piece(2 * n);
			int m = 0;
			for (int i = 0; i < n; i++) {
				int j = (i + 1) % n;
				if (front ? d[i] >= 0 : d[i] <= 0) {
					m = out.copy(m, this, i, i, 0);
				}
				if (d[i] * d[j] < 0) {
					// Where the edge crosses the plane
					m = out.copy(m, this, i, j, d[i] / (d[i] - d[j]));
				}
			}
			Piece trimmed = new Piece(m);
			for (int i = 0; i < m; i++) {
				trimmed.copy(i, out, i, i, 0);
			}
			return m < 3 || trimmed.area() < 1e-12 ? null : trimmed;
		}

		/** Puts the point {@code t} of the way from corner {@code i} to {@code j} of {@code from} at corner {@code at}; the next free corner. */
		private int copy(int at, Piece from, int i, int j, double t) {
			x[at] = from.x[i] + (from.x[j] - from.x[i]) * t;
			y[at] = from.y[i] + (from.y[j] - from.y[i]) * t;
			z[at] = from.z[i] + (from.z[j] - from.z[i]) * t;
			wa[at] = from.wa[i] + (from.wa[j] - from.wa[i]) * t;
			wb[at] = from.wb[i] + (from.wb[j] - from.wb[i]) * t;
			wc[at] = from.wc[i] + (from.wc[j] - from.wc[i]) * t;
			return at + 1;
		}
	}

	/** A part of the sky that a nearer layer paints over completely. */
	interface Cover {
		/** The parts of {@code p} this leaves uncovered: null when it covers none of it (p stays whole), empty when all. */
		List<Piece> outside(Piece p);
	}

	/**
	 * What a round patch covers: everything inside its outer ring of corners ({@code rx}, {@code ry}, {@code rz}, in order
	 * round its middle, the last not repeating the first), as the camera sees the straight edges between them.
	 */
	static Cover round(float[] rx, float[] ry, float[] rz, float cx, float cy, float cz) {
		int n = rx.length;
		double[][] planes = new double[n][];
		for (int k = 0; k < n; k++) {
			int l = (k + 1) % n;
			double nx = (double) ry[k] * rz[l] - (double) rz[k] * ry[l];
			double ny = (double) rz[k] * rx[l] - (double) rx[k] * rz[l];
			double nz = (double) rx[k] * ry[l] - (double) ry[k] * rx[l];
			// Facing the middle, so inside is where every plane gives at least 0
			double s = nx * cx + ny * cy + nz * cz < 0 ? -1 : 1;
			planes[k] = new double[] {nx * s, ny * s, nz * s};
		}
		return p -> {
			for (double[] pl : planes) {
				if (wholly(p, pl, false)) {
					return null;
				}
			}
			List<Piece> out = new ArrayList<>();
			Piece rest = p;
			for (double[] pl : planes) {
				Piece behind = rest.keep(pl[0], pl[1], pl[2], false);
				if (behind != null) {
					out.add(behind);
				}
				rest = rest.keep(pl[0], pl[1], pl[2], true);
				if (rest == null) {
					break;
				}
			}
			return out;
		};
	}

	/**
	 * What a band round the horizon covers: everything below its top row of corners ({@code tx}, {@code ty}, {@code tz}, at
	 * Minecraft yaws {@code 360 j / n} degrees for j = 0 to n - 1), as the camera sees the straight edges between them, and
	 * between the edges up the band's sides (the meridians at those yaws).
	 */
	static Cover below(float[] tx, float[] ty, float[] tz) {
		int n = tx.length;
		double[][] side = new double[n][], top = new double[n][];
		double highest = -1;
		for (int j = 0; j < n; j++) {
			// Yaw ψ lies at (-sin ψ, ., cos ψ): (cos ψ, 0, sin ψ)·p is below 0 just past it, above 0 just before it
			double yaw = 2 * Math.PI * j / n;
			side[j] = new double[] {Math.cos(yaw), 0, Math.sin(yaw)};
			int l = (j + 1) % n;
			double nx = (double) ty[j] * tz[l] - (double) tz[j] * ty[l];
			double ny = (double) tz[j] * tx[l] - (double) tx[j] * tz[l];
			double nz = (double) tx[j] * ty[l] - (double) ty[j] * tx[l];
			double len = Math.sqrt(nx * nx + ny * ny + nz * nz), s = ny < 0 ? -1 : 1;
			// Facing up, so above the edge is where it gives at least 0
			top[j] = new double[] {nx * s / len, ny * s / len, nz * s / len};
			// The highest an edge's great circle rises
			highest = Math.max(highest, Math.sqrt(Math.max(0, 1 - top[j][1] * top[j][1])));
		}
		double high = highest;
		return p -> {
			// Every corner higher than any edge rises: then so is the whole flat piece, as all that height is one round cone
			boolean over = true;
			for (int i = 0; i < p.n; i++) {
				over &= p.y[i] / Math.sqrt(p.x[i] * p.x[i] + p.y[i] * p.y[i] + p.z[i] * p.z[i]) > high;
			}
			if (over) {
				return null;
			}
			// Column by column, what lies below the edge between the column's two sides is taken away. A piece is cut along the edge
			// first, and only the part below it along the sides, so new corners come only on the edge and below it. Higher up (along
			// the horizon, say), where a piece meets one that was not cut, the two still share every corner: no crack can open there.
			List<Piece> pieces = List.of(p);
			boolean cut = false;
			for (int j = 0; j < n; j++) {
				double[] from = side[j], to = side[(j + 1) % n], edge = top[j];
				List<Piece> next = new ArrayList<>();
				for (Piece piece : pieces) {
					if (wholly(piece, edge, true) || wholly(piece, from, true) || wholly(piece, to, false)) {
						next.add(piece);
						continue;
					}
					cut = true;
					Piece above = piece.keep(edge[0], edge[1], edge[2], true);
					if (above != null) {
						next.add(above);
					}
					Piece under = piece.keep(edge[0], edge[1], edge[2], false);
					Piece before = under == null ? null : under.keep(from[0], from[1], from[2], true);
					if (before != null) {
						next.add(before);
					}
					under = under == null ? null : under.keep(from[0], from[1], from[2], false);
					Piece after = under == null ? null : under.keep(to[0], to[1], to[2], false);
					if (after != null) {
						next.add(after);
					}
				}
				pieces = next;
			}
			return cut ? pieces : null;
		};
	}

	/**
	 * Covers nothing, but splits what crosses the horizon in two there. A quad reaching below the horizon fades in all of it
	 * (it blends its corners, faded below), so above the horizon it was a little see-through; split, the part above is not.
	 */
	static Cover horizon() {
		double[] up = {0, 1, 0};
		return p -> {
			if (wholly(p, up, true) || wholly(p, up, false)) {
				return null;
			}
			List<Piece> out = new ArrayList<>(2);
			Piece above = p.keep(0, 1, 0, true), below = p.keep(0, 1, 0, false);
			if (above != null) {
				out.add(above);
			}
			if (below != null) {
				out.add(below);
			}
			return out;
		};
	}

	/** What {@code cover} covers below the horizon only. */
	static Cover belowHorizon(Cover cover) {
		double[] up = {0, 1, 0};
		return p -> {
			Piece below = wholly(p, up, true) ? null : p.keep(0, 1, 0, false);
			List<Piece> left = below == null ? null : cover.outside(below);
			if (left == null) {
				return null;
			}
			List<Piece> out = new ArrayList<>(left);
			Piece above = p.keep(0, 1, 0, true);
			if (above != null && above != p) {
				out.add(above);
			}
			return out;
		};
	}

	/** Whether every corner of {@code p} lies on the front of the plane ({@code front}, above 0) or behind it (below 0). */
	private static boolean wholly(Piece p, double[] pl, boolean front) {
		double on = ON * Math.sqrt(pl[0] * pl[0] + pl[1] * pl[1] + pl[2] * pl[2]);
		for (int i = 0; i < p.n; i++) {
			double s = pl[0] * p.x[i] + pl[1] * p.y[i] + pl[2] * p.z[i];
			if (front ? s <= on : s >= -on) {
				return false;
			}
		}
		return true;
	}

	/** The parts of {@code p} that none of {@code covers} cover: null when none of them covers any of it. */
	static List<Piece> uncovered(Piece p, Cover... covers) {
		List<Piece> pieces = null;
		for (Cover cover : covers) {
			List<Piece> next = new ArrayList<>();
			boolean cut = false;
			for (Piece piece : pieces == null ? List.of(p) : pieces) {
				List<Piece> left = cover.outside(piece);
				if (left == null) {
					next.add(piece);
				} else {
					cut = true;
					next.addAll(left);
				}
			}
			if (cut || pieces != null) {
				pieces = next;
			}
		}
		return pieces;
	}
}
