package dev.beli.skylyrics.render;

import dev.beli.skylyrics.render.SkyCanvas.SkyFrame;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Points on the sky in rows and columns, with their colours; directions are for lyrics facing south.
 * Painted skies build these once; the quads between them are turned to the lyrics' direction and kept (see
 * {@link KeptQuads}) until that direction or the distance changes, so a frame only adds the colours.
 */
final class SkyMesh {
	/** The finished, opaque sky colour in a direction (a unit vector, lyrics facing south). */
	interface Paint {
		int at(float x, float y, float z);
	}

	final int rows, cols;
	/** The grid's points, row by row; a mesh {@link #cut} by a nearer layer has the corners of its cut pieces after them. */
	final float[] x, y, z;
	final int[] rgb;
	/**
	 * For a mesh {@link #cut} by a nearer layer, the quads of the cell between rows i and i + 1 and columns j and j + 1 (cell
	 * {@code i * (cols - 1) + j}) are {@code first[cell]} up to {@code first[cell + 1]}, and {@link #corners} holds four points
	 * of each quad. Null for a whole mesh, where every cell is one quad between its own four grid points.
	 */
	private int[] first, corners;
	/** For domes: each column's yaw (degrees, lyrics facing south) and each row's height; null for other shapes. */
	private float[] columnYaw, rowHeight;
	/** For round patches: the unit direction of the middle and the angular radius (radians) that holds every point. */
	/** Scratch for one draw (the render thread only): which columns are in view. */
	private boolean[] columnShown;
	/** For polar meshes: a round patch (unit direction, angular radius in radians) holding each segment, so one can be skipped alone. */
	private float[] wedgeX, wedgeY, wedgeZ, wedgeRadius;
	private float capX, capY, capZ, capRadius = -1;
	/** Every quad, row by row, as last turned by {@link #keptCos} and {@link #keptSin} and pushed out to {@link #keptR}. */
	private final KeptQuads kept;
	private float keptCos = Float.NaN, keptSin = Float.NaN, keptR = Float.NaN;

	SkyMesh(int rows, int cols) {
		this(rows, cols, rows * cols, (rows - 1) * (cols - 1));
	}

	private SkyMesh(int rows, int cols, int points, int quads) {
		this.rows = rows;
		this.cols = cols;
		x = new float[points];
		y = new float[points];
		z = new float[points];
		rgb = new int[points];
		kept = new KeptQuads(quads);
	}

	/** How many quads the mesh hands on when the whole of it is in view. */
	int quads() {
		return corners == null ? (rows - 1) * (cols - 1) : corners.length / 4;
	}

	/** The first quad of cell {@code cell} (see {@link #first}); the cell's quads run up to the next cell's first. */
	int firstQuad(int cell) {
		return first == null ? cell : first[cell];
	}

	/** The point (an index into {@link #x}, {@link #y}, {@link #z} and {@link #rgb}) at corner {@code m} (0 to 3) of quad {@code q}. */
	int corner(int q, int m) {
		if (corners != null) {
			return corners[q * 4 + m];
		}
		int k = q / (cols - 1) * cols + q % (cols - 1);
		return m == 0 ? k : m == 1 ? k + 1 : m == 2 ? k + cols + 1 : k + cols;
	}

	/**
	 * This mesh without what {@code covers} paint over: the nearer layers drawn after it that hide it completely at full
	 * strength. Below full strength every layer is as see-through as the sky is faded, and where two lay on top of each other
	 * the sky there was more opaque than round it, with a hard edge where the nearer one ended. Cut away, each direction has
	 * one layer, so the sky fades evenly, and at full strength nothing changes (what is cut was hidden). The cells' quads
	 * that are cut get pieces in their place, whose new corners take the colours the quad had there; these are worked out
	 * now, so the mesh's colours must stay as they are. The culling by rows, columns, segments or the round patch is kept:
	 * every piece lies in its own cell.
	 */
	@SuppressWarnings("unchecked")
	SkyMesh cut(SkyCut.Cover... covers) {
		int cells = (rows - 1) * (cols - 1);
		List<float[]> extraPlace = new ArrayList<>();
		List<Integer> extraColour = new ArrayList<>();
		int[] starts = new int[cells + 1];
		int[] quadCorners = new int[cells * 4];
		int quads = 0;
		for (int cell = 0; cell < cells; cell++) {
			starts[cell] = quads;
			int a = corner(cell, 0), b = corner(cell, 1), c = corner(cell, 2), d = corner(cell, 3);
			// The two triangles the GPU makes of a quad handed on in this order
			int[][] tris = {{a, b, c}, {c, d, a}};
			List<SkyCut.Piece>[] left = new List[2];
			boolean cutAny = false;
			for (int t = 0; t < 2; t++) {
				left[t] = SkyCut.uncovered(SkyCut.Piece.triangle(point(tris[t][0]), point(tris[t][1]), point(tris[t][2])), covers);
				cutAny |= left[t] != null;
			}
			if (!cutAny) {
				quadCorners = room(quadCorners, quads + 1);
				System.arraycopy(new int[] {a, b, c, d}, 0, quadCorners, quads * 4, 4);
				quads++;
				continue;
			}
			for (int t = 0; t < 2; t++) {
				int[] tri = tris[t];
				if (left[t] == null) {
					// This half is whole: a quad whose last corner repeats
					quadCorners = room(quadCorners, quads + 1);
					System.arraycopy(new int[] {tri[0], tri[1], tri[2], tri[2]}, 0, quadCorners, quads * 4, 4);
					quads++;
					continue;
				}
				for (SkyCut.Piece p : left[t]) {
					// Corners a hair apart (two cuts meeting where a corner was rounded off one of them) are taken as one: a triangle
					// between them and a third would have all but no width, and the camera could not tell which way it faces
					int[] kept = new int[p.n];
					int n = 0;
					for (int v = 0; v < p.n; v++) {
						if (n == 0 || apart(p, kept[n - 1], v)) {
							kept[n++] = v;
						}
					}
					while (n > 1 && !apart(p, kept[n - 1], kept[0])) {
						n--;
					}
					if (n < 3) {
						continue;
					}
					int[] at = new int[n];
					for (int k = 0; k < n; k++) {
						int v = kept[k];
						at[k] = rows * cols + extraPlace.size();
						extraPlace.add(new float[] {(float) p.x[v], (float) p.y[v], (float) p.z[v]});
						// The colour the triangle had there
						extraColour.add(blend(rgb[tri[0]], rgb[tri[1]], rgb[tri[2]], p.wa[v], p.wb[v], p.wc[v]));
					}
					// A fan of quads from the first corner; an odd triangle left at the end repeats its last corner
					for (int v = 1; v + 1 < n; v += 2) {
						quadCorners = room(quadCorners, quads + 1);
						System.arraycopy(new int[] {at[0], at[v], at[v + 1], at[Math.min(v + 2, n - 1)]}, 0, quadCorners, quads * 4, 4);
						quads++;
					}
				}
			}
		}
		starts[cells] = quads;
		SkyMesh out = new SkyMesh(rows, cols, rows * cols + extraPlace.size(), quads);
		System.arraycopy(x, 0, out.x, 0, rows * cols);
		System.arraycopy(y, 0, out.y, 0, rows * cols);
		System.arraycopy(z, 0, out.z, 0, rows * cols);
		System.arraycopy(rgb, 0, out.rgb, 0, rows * cols);
		for (int e = 0; e < extraPlace.size(); e++) {
			float[] p = extraPlace.get(e);
			out.x[rows * cols + e] = p[0];
			out.y[rows * cols + e] = p[1];
			out.z[rows * cols + e] = p[2];
			out.rgb[rows * cols + e] = extraColour.get(e);
		}
		out.first = starts;
		out.corners = Arrays.copyOf(quadCorners, quads * 4);
		out.columnYaw = columnYaw;
		out.rowHeight = rowHeight;
		out.columnShown = columnShown == null ? null : new boolean[columnShown.length];
		out.wedgeX = wedgeX;
		out.wedgeY = wedgeY;
		out.wedgeZ = wedgeZ;
		out.wedgeRadius = wedgeRadius;
		out.capX = capX;
		out.capY = capY;
		out.capZ = capZ;
		out.capRadius = capRadius;
		return out;
	}

	/** What this round patch (see {@link #polar}) paints over: everything inside its outer ring, as the camera sees it. */
	SkyCut.Cover outline() {
		int n = cols - 1, last = (rows - 1) * cols;
		return SkyCut.round(Arrays.copyOfRange(x, last, last + n), Arrays.copyOfRange(y, last, last + n),
				Arrays.copyOfRange(z, last, last + n), capX, capY, capZ);
	}

	/** What this band round the horizon (see {@link #dome}) paints over: everything below its top row, as the camera sees it. */
	SkyCut.Cover belowTop() {
		return belowRow(rows - 1);
	}

	/** Everything below row {@code i} of this dome (see {@link #dome}), as the camera sees the straight edges between its points. */
	SkyCut.Cover belowRow(int i) {
		int n = cols - 1, at = i * cols;
		return SkyCut.below(Arrays.copyOfRange(x, at, at + n), Arrays.copyOfRange(y, at, at + n), Arrays.copyOfRange(z, at, at + n));
	}

	/** Whether corners {@code i} and {@code j} of {@code p} are more than a millionth of the sky's radius apart. */
	private static boolean apart(SkyCut.Piece p, int i, int j) {
		double dx = p.x[i] - p.x[j], dy = p.y[i] - p.y[j], dz = p.z[i] - p.z[j];
		return dx * dx + dy * dy + dz * dz > 1e-12;
	}

	private float[] point(int k) {
		return new float[] {x[k], y[k], z[k]};
	}

	private static int[] room(int[] a, int quads) {
		return quads * 4 <= a.length ? a : Arrays.copyOf(a, Math.max(quads * 4, a.length * 2));
	}

	/** Each channel of three colours blended by the weights. */
	private static int blend(int a, int b, int c, double wa, double wb, double wc) {
		int r = (int) Math.round((a >> 16 & 255) * wa + (b >> 16 & 255) * wb + (c >> 16 & 255) * wc);
		int g = (int) Math.round((a >> 8 & 255) * wa + (b >> 8 & 255) * wb + (c >> 8 & 255) * wc);
		int bl = (int) Math.round((a & 255) * wa + (b & 255) * wb + (c & 255) * wc);
		return Math.clamp(r, 0, 255) << 16 | Math.clamp(g, 0, 255) << 8 | Math.clamp(bl, 0, 255);
	}

	/** How many times the quads have been turned and kept; tests check that a steady frame turns none. */
	int layouts() {
		return kept.layouts;
	}

	void set(int i, int j, float px, float py, float pz, int color) {
		int k = i * cols + j;
		x[k] = px;
		y[k] = py;
		z[k] = pz;
		rgb[k] = color;
	}

	/** Turned by the yaw (given as cosine and sine) and pushed out to {@code r}. */
	void draw(SkyCanvas c, float cos, float sin, float r, float level) {
		draw(c, cos, sin, r, level, SkyView.ALL);
	}

	/**
	 * Like {@link #draw(SkyCanvas, float, float, float, float)} but leaves out whatever the camera can't see: columns
	 * and rows of a dome, or a whole round patch. What is drawn has exactly the same corners in the same order.
	 */
	void draw(SkyCanvas c, float cos, float sin, float r, float level, SkyView view) {
		if (!capShown(cos, sin, view)) {
			return;
		}
		boolean[] column = columnsInView(cos, sin, view);
		if (!KeptQuads.same(cos, keptCos) || !KeptQuads.same(sin, keptSin) || !KeptQuads.same(r, keptR)
				|| !KeptQuads.same(c.horizonFade(), kept.fade()) || c.fadesEvenly() != kept.fadesEvenly()) {
			turn(cos, sin, r, c.horizonFade(), c.fadesEvenly());
		}
		// What every corner shares is worked out once a frame; the corners themselves were kept
		int alpha = SkyColors.argb(0, level);
		for (int i = 0; i + 1 < rows; i++) {
			if (!rowShown(i, view)) {
				continue;
			}
			for (int j = 0; j + 1 < cols; j++) {
				if (column != null && !column[j]) {
					continue;
				}
				int cell = i * (cols - 1) + j;
				if (first == null) {
					kept.draw(c, cell, alpha, rgb);
					continue;
				}
				for (int q = first[cell]; q < first[cell + 1]; q++) {
					kept.draw(c, q, alpha, rgb);
				}
			}
		}
	}

	/**
	 * Turns every quad's corners by the yaw (cosine and sine), pushes them out to {@code r} and keeps them, faded as a canvas
	 * with {@code horizonFade} (in step with the depth when {@code evenly}) fades them.
	 */
	private void turn(float cos, float sin, float r, float horizonFade, boolean evenly) {
		kept.begin(horizonFade, evenly);
		if (corners != null) {
			for (int k : corners) {
				turnCorner(k, cos, sin, r);
			}
		}
		for (int i = 0; corners == null && i + 1 < rows; i++) {
			for (int j = 0; j + 1 < cols; j++) {
				int k = i * cols + j;
				turnCorner(k, cos, sin, r);
				turnCorner(k + 1, cos, sin, r);
				turnCorner(k + cols + 1, cos, sin, r);
				turnCorner(k + cols, cos, sin, r);
			}
		}
		// Only once every quad is in, so a placing cut short by an error is done again next frame
		keptCos = cos;
		keptSin = sin;
		keptR = r;
	}

	private void turnCorner(int k, float cos, float sin, float r) {
		kept.corner((x[k] * cos - z[k] * sin) * r, y[k] * r, (z[k] * cos + x[k] * sin) * r, k);
	}

	/** Whether the round patch holding a polar mesh can be on screen (always, for a dome). */
	boolean capShown(float cos, float sin, SkyView view) {
		return capRadius < 0 || view.capVisibleTurned(capX, capY, capZ, cos, sin, capRadius);
	}

	/** Whether the quads between rows {@code i} and {@code i + 1} can be on screen, by their height (always, for a polar mesh). */
	boolean rowShown(int i, SkyView view) {
		return rowHeight == null || view.heightVisible(Math.min(rowHeight[i], rowHeight[i + 1]), Math.max(rowHeight[i], rowHeight[i + 1]));
	}

	/** Which columns (domes) or segments (polar meshes) can be on screen; null when every one is drawn. Scratch, reused by the next call. */
	boolean[] columnsInView(float cos, float sin, SkyView view) {
		if (columnYaw != null) {
			float turn = (float) Math.toDegrees(Math.atan2(sin, cos));
			for (int j = 0; j + 1 < cols; j++) {
				columnShown[j] = view.yawVisible(columnYaw[j] + turn, columnYaw[j + 1] + turn);
			}
			return columnShown;
		}
		if (wedgeRadius != null) {
			for (int j = 0; j + 1 < cols; j++) {
				columnShown[j] = view.capVisibleTurned(wedgeX[j], wedgeY[j], wedgeZ[j], cos, sin, wedgeRadius[j]);
			}
			return columnShown;
		}
		return null;
	}

	/** Whether {@link #draw} would hand on any quad for this view (the same tests, nothing drawn). */
	boolean anyVisible(float cos, float sin, SkyView view) {
		if (!capShown(cos, sin, view)) {
			return false;
		}
		boolean[] column = columnsInView(cos, sin, view);
		boolean anyColumn = column == null;
		for (int j = 0; column != null && j + 1 < cols; j++) {
			anyColumn |= column[j];
		}
		if (!anyColumn) {
			return false;
		}
		for (int i = 0; i + 1 < rows; i++) {
			if (rowShown(i, view)) {
				return true;
			}
		}
		return false;
	}

	/** Marks this as a dome (rows of height in degrees, {@code columns} equal steps of yaw round) so the draw can skip what's out of view. */
	SkyMesh asDome(float[] elevations, int columns) {
		rowHeight = elevations.clone();
		columnYaw = new float[columns + 1];
		columnShown = new boolean[columns];
		for (int j = 0; j <= columns; j++) {
			columnYaw[j] = 360f * j / columns;
		}
		return this;
	}

	/** A full dome: one row per elevation (degrees, bottom to top), {@code columns} steps round. */
	static SkyMesh dome(float[] elevations, int columns, Paint paint) {
		SkyMesh mesh = new SkyMesh(elevations.length, columns + 1).asDome(elevations, columns);
		for (int i = 0; i < elevations.length; i++) {
			double e = Math.toRadians(elevations[i]);
			for (int j = 0; j <= columns; j++) {
				double yaw = 2 * Math.PI * j / columns;
				float px = (float) (-Math.cos(e) * Math.sin(yaw)), py = (float) Math.sin(e), pz = (float) (Math.cos(e) * Math.cos(yaw));
				mesh.set(i, j, px, py, pz, paint.at(px, py, pz));
			}
		}
		return mesh;
	}

	/** Rings (tangents of their angular radius) round the centre of {@code f}. */
	static SkyMesh polar(SkyFrame f, float[] rings, int segments, Paint paint) {
		SkyMesh mesh = new SkyMesh(rings.length, segments + 1);
		for (int i = 0; i < rings.length; i++) {
			for (int j = 0; j <= segments; j++) {
				double a = 2 * Math.PI * j / segments;
				float ta = rings[i] * (float) Math.cos(a), tb = rings[i] * (float) Math.sin(a);
				float px = f.dx + ta * f.ux + tb * f.vx, py = f.dy + ta * f.uy + tb * f.vy, pz = f.dz + ta * f.uz + tb * f.vz;
				float l = (float) Math.sqrt(px * px + py * py + pz * pz);
				mesh.set(i, j, px / l, py / l, pz / l, paint.at(px / l, py / l, pz / l));
			}
		}
		mesh.capAround(f);
		mesh.wedges();
		return mesh;
	}

	/** Remembers, for each segment of a polar mesh, a round patch that holds all of its corners (and so every quad between them). */
	private void wedges() {
		int n = cols - 1;
		wedgeX = new float[n];
		wedgeY = new float[n];
		wedgeZ = new float[n];
		wedgeRadius = new float[n];
		columnShown = new boolean[n];
		for (int j = 0; j < n; j++) {
			float sx = 0, sy = 0, sz = 0;
			for (int i = 0; i < rows; i++) {
				for (int k = i * cols + j; k <= i * cols + j + 1; k++) {
					sx += x[k];
					sy += y[k];
					sz += z[k];
				}
			}
			float l = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
			float least = 1;
			if (l > 1e-3f) {
				sx /= l;
				sy /= l;
				sz /= l;
				for (int i = 0; i < rows; i++) {
					for (int k = i * cols + j; k <= i * cols + j + 1; k++) {
						least = Math.min(least, sx * x[k] + sy * y[k] + sz * z[k]);
					}
				}
			}
			wedgeX[j] = sx;
			wedgeY[j] = sy;
			wedgeZ[j] = sz;
			// A flat quad between corners stays inside a patch smaller than a half sphere; a wider one is never skipped
			float radius = l > 1e-3f ? (float) Math.acos(Math.max(-1, least)) + 0.005f : (float) Math.PI;
			wedgeRadius[j] = radius < 1.5f ? radius : (float) Math.PI;
		}
	}

	/** Remembers the round patch round the middle of {@code f} that holds every point, so it can be skipped whole. */
	private void capAround(SkyFrame f) {
		capX = f.dx;
		capY = f.dy;
		capZ = f.dz;
		float least = 1;
		for (int k = 0; k < x.length; k++) {
			least = Math.min(least, capX * x[k] + capY * y[k] + capZ * z[k]);
		}
		// A hair wider than the farthest point, to be safe against rounding
		capRadius = (float) Math.acos(Math.max(-1, least)) + 0.005f;
	}
}
