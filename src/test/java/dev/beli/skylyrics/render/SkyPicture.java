package dev.beli.skylyrics.render;

import java.util.ArrayList;
import java.util.List;

/**
 * What a sky's quads look like from the camera: they are split into triangles as the GPU splits a quad (corners 0 1 2,
 * then 2 3 0, in the order they are handed on), and a direction is looked along through every triangle it meets, in the
 * order drawn, blended normally over a black sky. Gives how see-through the sky is there and its colour.
 */
final class SkyPicture extends SkyCanvas {
	private final List<float[]> corners = new ArrayList<>();
	private final List<Integer> colours = new ArrayList<>();
	/** Per triangle: its corners (x y z, three times), the middle's direction and the cosine of the angle holding it. */
	private double[][] tris;
	private int[][] triArgb;

	@Override
	protected void put(float x, float y, float z, int argb) {
		corners.add(new float[] {x, y, z});
		colours.add(argb);
		tris = null;
	}

	private void split() {
		List<double[]> t = new ArrayList<>();
		List<int[]> c = new ArrayList<>();
		for (int q = 0; q + 3 < corners.size(); q += 4) {
			for (int[] s : new int[][] {{0, 1, 2}, {2, 3, 0}}) {
				double[] tri = new double[13];
				double mx = 0, my = 0, mz = 0;
				for (int k = 0; k < 3; k++) {
					float[] p = corners.get(q + s[k]);
					double l = Math.sqrt(p[0] * p[0] + p[1] * p[1] + p[2] * p[2]);
					tri[k * 3] = p[0];
					tri[k * 3 + 1] = p[1];
					tri[k * 3 + 2] = p[2];
					mx += p[0] / l;
					my += p[1] / l;
					mz += p[2] / l;
				}
				double ml = Math.sqrt(mx * mx + my * my + mz * mz);
				if (ml < 1e-9) {
					continue;
				}
				tri[9] = mx / ml;
				tri[10] = my / ml;
				tri[11] = mz / ml;
				double least = 1;
				for (int k = 0; k < 3; k++) {
					double l = Math.sqrt(tri[k * 3] * tri[k * 3] + tri[k * 3 + 1] * tri[k * 3 + 1] + tri[k * 3 + 2] * tri[k * 3 + 2]);
					least = Math.min(least, (tri[k * 3] * tri[9] + tri[k * 3 + 1] * tri[10] + tri[k * 3 + 2] * tri[11]) / l);
				}
				tri[12] = least - 1e-6;
				t.add(tri);
				c.add(new int[] {colours.get(q + s[0]), colours.get(q + s[1]), colours.get(q + s[2])});
			}
		}
		tris = t.toArray(new double[0][]);
		triArgb = c.toArray(new int[0][]);
	}

	/** How opaque the sky is looking along {@code d} (a unit direction), then its red, green and blue over black. */
	double[] look(double dx, double dy, double dz) {
		if (tris == null) {
			split();
		}
		double cover = 0, r = 0, g = 0, b = 0;
		for (int n = 0; n < tris.length; n++) {
			double[] t = tris[n];
			if (dx * t[9] + dy * t[10] + dz * t[11] < t[12]) {
				continue;
			}
			double[] w = hit(t, dx, dy, dz);
			if (w == null) {
				continue;
			}
			int[] c = triArgb[n];
			double a = 0, cr = 0, cg = 0, cb = 0;
			for (int k = 0; k < 3; k++) {
				a += w[k] * (c[k] >>> 24) / 255.0;
				cr += w[k] * (c[k] >> 16 & 255);
				cg += w[k] * (c[k] >> 8 & 255);
				cb += w[k] * (c[k] & 255);
			}
			r = cr * a + r * (1 - a);
			g = cg * a + g * (1 - a);
			b = cb * a + b * (1 - a);
			cover = a + cover * (1 - a);
		}
		return new double[] {cover, r, g, b};
	}

	/** Where the ray from the camera along {@code d} meets triangle {@code t}, as weights of its corners; null if it misses. */
	private static double[] hit(double[] t, double dx, double dy, double dz) {
		double e1x = t[3] - t[0], e1y = t[4] - t[1], e1z = t[5] - t[2];
		double e2x = t[6] - t[0], e2y = t[7] - t[1], e2z = t[8] - t[2];
		double px = dy * e2z - dz * e2y, py = dz * e2x - dx * e2z, pz = dx * e2y - dy * e2x;
		double det = e1x * px + e1y * py + e1z * pz;
		if (Math.abs(det) < 1e-12) {
			return null;
		}
		double sx = -t[0], sy = -t[1], sz = -t[2];
		double u = (sx * px + sy * py + sz * pz) / det;
		if (u < 0 || u > 1) {
			return null;
		}
		double qx = sy * e1z - sz * e1y, qy = sz * e1x - sx * e1z, qz = sx * e1y - sy * e1x;
		double v = (dx * qx + dy * qy + dz * qz) / det;
		if (v < 0 || u + v > 1) {
			return null;
		}
		if ((e2x * qx + e2y * qy + e2z * qz) / det <= 0) {
			return null;
		}
		return new double[] {1 - u - v, u, v};
	}

	/** The unit direction at a Minecraft yaw and a height, both in degrees, as the skies lay them out. */
	static double[] direction(double yawDeg, double elevDeg) {
		double yaw = Math.toRadians(yawDeg), elev = Math.toRadians(elevDeg);
		return new double[] {-Math.cos(elev) * Math.sin(yaw), Math.sin(elev), Math.cos(elev) * Math.cos(yaw)};
	}
}
