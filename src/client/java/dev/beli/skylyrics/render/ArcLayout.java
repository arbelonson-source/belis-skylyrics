package dev.beli.skylyrics.render;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Where each word of a line goes in the arc layout. The line is cut into a couple of even rows that bend up at the
 * ends like a smile. Each row is split into little groups of one to three words, like sung phrases, and every
 * group gets its own tilt, size and step up or down, so the line tumbles a little. The choices come from a seed
 * made from the line: a line keeps the same shape every frame and the next line gets a different one.
 * Chinese and Japanese runs are the exception: they are one piece of text, so each of their characters sits right
 * beside the next, at one size, turned with the row's curve, with no tilt or step of its own.
 * With "Long lines: two arcs" on, a long line is drawn as two plain arcs instead ({@link #twoArcs}).
 * Pure arithmetic in text units (the font's em is about 10.5 units), so it can be tested without a game.
 */
final class ArcLayout {
	/** Space between groups, a bit wider than a normal space so tilted groups don't touch. */
	static final float GAP = 4.7f;
	/** Lines up to this wide stay on one row; longer ones are cut into rows about {@link #ROW_WIDTH} wide. */
	static final float SINGLE_ROW = 110f;
	static final float ROW_WIDTH = 160f;
	/** From one row to the next. */
	static final float ROW_PITCH = 14f;
	/**
	 * How far a row's ends rise above its middle: this share of the row's width, kept between the limits so short
	 * rows still bend and long ones don't climb too far.
	 */
	static final float RISE = 0.1f, MIN_RISE = 6f, MAX_RISE = 20f;
	/** Groups lean along the curve, but only this much of the way (the rest is their own random tilt). */
	static final float FOLLOW = 0.4f;
	static final float ROLL_LIMIT = 16f;
	/** Each group's own tilt, in degrees: at least the first, at most the second, neighbours leaning opposite ways. */
	private static final float ROLL_MIN = 3f, ROLL_MAX = 10f;
	/** How far a group steps up or down off the curve. */
	static final float STEP = 3.5f;
	static final float MIN_SCALE = 0.75f;
	static final float MAX_SCALE = 1.5f;
	/**
	 * A bigger group pushes the row's width (and so its bend) only this much of its extra width; the gap to its
	 * neighbours makes room for the rest (see {@code gapAfter} in {@code place}), so neighbours never overlap.
	 */
	private static final float PUSH = 0.5f;
	/** The share of a big group's overhang that is added again for the width a tilt takes. */
	private static final float TILT_ROOM = 0.25f;
	/** Two rows split after a comma or full stop count as this much more even, so lines break at a natural pause. */
	private static final float PAUSE_BONUS = 0.85f;
	/** Half the height of a lower-case word, for centring the block. */
	private static final float HALF_HEIGHT = 4f;
	/** Air kept between a row's groups and the row above's, once the row is pushed down to clear them. */
	static final float ROW_MARGIN = 1f;

	/** Above this many steps (rows x words squared) the exact search is skipped for a plain fill; about 15 ms of work. */
	private static final long MAX_DP_STEPS = 5_000_000L;

	private static final int SALT_GROUP = 1, SALT_SIZE = 2, SALT_KIND = 3, SALT_ROLL = 4, SALT_STEP = 5, SALT_FLIP = 6;

	private ArcLayout() {
	}

	/**
	 * Words {@code from..to-1} drawn as one piece: centred on (x, y), turned by {@code angle} degrees (positive turns
	 * clockwise, so the right end goes down) and sized by {@code scale}. {@code wordX} holds each word's centre
	 * relative to the group's centre, before scaling.
	 */
	record Group(int from, int to, float x, float y, float angle, float scale, float[] wordX) {
	}

	/**
	 * How far off the line's middle (as a share of the distance to the line) a group may be and still be drawn. Past about
	 * 68 degrees from the line's centre a row is under half a degree tall, so it can't be read from any view.
	 */
	static final float REACH_TAN = 2.5f;

	/**
	 * How far from the block's middle, in the layout's own units, a group is still drawn. A giant line has hundreds of
	 * rows, and only the ones near the middle can be seen. {@code unitTan} is the tangent of the angle one layout unit
	 * covers seen from the camera (the line's size at its distance, divided by its row height, times the arc size).
	 */
	static float reach(float unitTan) {
		return REACH_TAN / Math.max(1e-6f, unitTan);
	}

	/** Whether a group is close enough to the view's middle (the block's middle moved by {@code focus}) to be worth drawing. */
	static boolean worthDrawing(Group g, float reach, float focus) {
		return Math.abs(g.y() - focus) - HALF_HEIGHT * MAX_SCALE * 2 <= reach;
	}

	/** A block taller than this (units, about nine rows) can't sit in view whole, so it scrolls to follow the words being sung. */
	static final float TALL = 9 * ROW_PITCH;
	/** The scroll averages this many groups either side of the current one, so it glides instead of hopping with each group's own step. */
	private static final int FOCUS_SPAN = 5;

	/**
	 * How far down the block's middle should sit so the words being sung stay in view: 0 for a normal line, and for a tall
	 * one the average height of the groups around the one holding the word at position {@code word}. The position is
	 * fractional (the sung word plus how far through it the singing is), and the result slides between one group's
	 * average and the next one's, so the scroll never hops. Words come out from the top, so without this a line of
	 * hundreds of words would be sung above the view, with only its middle in front of you.
	 */
	static float focus(List<Group> groups, float word) {
		return focus(groups, word, Float.POSITIVE_INFINITY);
	}

	/**
	 * {@link #focus(List, float)} for a view {@code view} units tall (see {@code LyricsRenderer#arcView}): with a big Size
	 * or a low FOV fewer rows than {@link #TALL} fill the screen, and a block taller than the view scrolls too, or the
	 * words at its top would be sung above the screen's top edge.
	 */
	static float focus(List<Group> groups, float word, float view) {
		if (groups.size() < 2) {
			return 0;
		}
		float top = Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
		for (Group g : groups) {
			top = Math.min(top, g.y());
			bottom = Math.max(bottom, g.y());
		}
		// The middles of the top and bottom groups, and their letters above and below them
		if (bottom - top <= TALL && !(bottom - top + 2 * HALF_HEIGHT * MAX_SCALE > view)) {
			return 0;
		}
		int whole = (int) Math.floor(word);
		int lo = 0, hi = groups.size() - 1;
		while (lo < hi) { // the last group starting at or before the word
			int mid = (lo + hi + 1) >>> 1;
			if (groups.get(mid).from() <= whole) {
				lo = mid;
			} else {
				hi = mid - 1;
			}
		}
		Group g = groups.get(lo);
		float t = Math.max(0, Math.min(1, (word - g.from()) / Math.max(1, g.to() - g.from())));
		float here = focusAround(groups, lo);
		return t == 0 || lo + 1 >= groups.size() ? here : here + (focusAround(groups, lo + 1) - here) * t;
	}

	/** The average height of the groups around group {@code index}. */
	private static float focusAround(List<Group> groups, int index) {
		int from = Math.max(0, index - FOCUS_SPAN), to = Math.min(groups.size() - 1, index + FOCUS_SPAN);
		float sum = 0;
		for (int i = from; i <= to; i++) {
			sum += groups.get(i).y();
		}
		return sum / (to - from + 1);
	}

	/** A seed that stays the same for a line and differs between lines. */
	static long seed(int index, String text) {
		return mix(text.hashCode() * 0x9E3779B97F4A7C15L + index);
	}

	/** A number in [0, 1) picked by the seed, the word and what it's for. */
	static float unit(long seed, int word, int salt) {
		long h = mix(seed + word * 0x632BE59BD9B4E019L + salt * 0x85EBCA77C2B2AE63L);
		return (h >>> 40) / (float) (1 << 24);
	}

	private static long mix(long z) {
		z = (z ^ (z >>> 33)) * 0xFF51AFD7ED558CCDL;
		z = (z ^ (z >>> 33)) * 0xC4CEB9FE1A85EC53L;
		return z ^ (z >>> 33);
	}

	/**
	 * Splits words of the given widths into rows of about even width: one row for a short line, otherwise as few
	 * rows of about {@link #ROW_WIDTH} as it takes (at least two). Returns where each row starts.
	 *
	 * @param pause whether a row may end nicely after each word (it ends with a comma, full stop…)
	 */
	static int[] rows(float[] widths, boolean[] pause) {
		return rows(widths, pause, null);
	}

	/**
	 * Like {@link #rows(float[], boolean[])}, with {@code tight[i]} saying word i runs straight into word i+1 with no
	 * gap (neighbouring Chinese or Japanese characters). May be null.
	 */
	static int[] rows(float[] widths, boolean[] pause, boolean @Nullable [] tight) {
		return rows(widths, pause, tight, ROW_WIDTH);
	}

	/**
	 * Like {@link #rows(float[], boolean[], boolean[])}, with rows about {@code rowWidth} wide where that is less than
	 * {@link #ROW_WIDTH}: a line wider than that is never left on one row.
	 */
	static int[] rows(float[] widths, boolean[] pause, boolean @Nullable [] tight, float rowWidth) {
		int n = widths.length;
		if (n == 0) {
			return new int[0];
		}
		float wide = Math.min(ROW_WIDTH, rowWidth);
		float total = width(widths, tight, 0, n, GAP);
		int k = total <= Math.min(SINGLE_ROW, wide) ? 1 : Math.max(2, (int) Math.ceil(total / wide));
		k = Math.min(k, n);
		if (k == 1) {
			return new int[] {0};
		}
		// Row widths from prefix sums, so one candidate row costs O(1) instead of re-adding its words
		double[] sum = new double[n + 1];
		int[] gaps = new int[n + 1];
		for (int i = 0; i < n; i++) {
			sum[i + 1] = sum[i] + widths[i];
			gaps[i + 1] = gaps[i] + (tight == null || !tight[i] ? 1 : 0);
		}
		if ((long) k * n * n > MAX_DP_STEPS) {
			return fill(sum, gaps, n, wide);
		}
		if (k == 2) {
			// The usual case: try every cut, and let one after a comma win when it's nearly as even
			int bestCut = 1;
			float bestScore = Float.MAX_VALUE;
			for (int c = 1; c < n; c++) {
				float score = Math.max(span(sum, gaps, 0, c), span(sum, gaps, c, n)) * (pause[c - 1] ? PAUSE_BONUS : 1);
				if (score < bestScore) {
					bestScore = score;
					bestCut = c;
				}
			}
			return new int[] {0, bestCut};
		}
		// best[r][i]: the smallest widest row when the first i words make r rows
		float[][] best = new float[k + 1][n + 1];
		int[][] cut = new int[k + 1][n + 1];
		for (float[] row : best) {
			Arrays.fill(row, Float.MAX_VALUE);
		}
		best[0][0] = 0;
		for (int r = 1; r <= k; r++) {
			for (int i = r; i <= n; i++) {
				for (int j = r - 1; j < i; j++) {
					if (best[r - 1][j] == Float.MAX_VALUE) {
						continue;
					}
					float w = span(sum, gaps, j, i);
					float worst = Math.max(best[r - 1][j], w);
					if (worst < best[r][i]) {
						best[r][i] = worst;
						cut[r][i] = j;
					}
				}
			}
		}
		int[] starts = new int[k];
		for (int r = k, i = n; r >= 1; r--) {
			starts[r - 1] = cut[r][i];
			i = cut[r][i];
		}
		return starts;
	}

	/** How many times a line too wide for the view is cut again into more rows; one more row each time at the least. */
	private static final int FIT_TRIES = 8;

	/**
	 * Cuts a line into rows and places it ({@link #rows(float[], boolean[], boolean[])}, then
	 * {@link #place(float[], int[], float, long, boolean[], int[])}), and while any group is drawn further than
	 * {@code room} units left or right of the block's middle (a big Size, a low FOV, a narrow window), cuts it again into
	 * more, narrower rows. Words are never cut, so at worst each word gets a row of its own; a word too wide for the room
	 * even on a row of its own (a very long word at a big Size, a long stretch of Thai) is drawn smaller until it fits,
	 * rather than off both sides of the screen. A line that fits comes out exactly as before; an infinite {@code room} is
	 * no limit.
	 */
	static List<Group> fit(float[] widths, boolean[] pause, boolean @Nullable [] tight, float space, long seed, int[] rank,
			float room) {
		int n = widths.length;
		int[] rowStarts = rows(widths, pause, tight);
		List<Group> groups = place(widths, rowStarts, space, seed, tight, rank);
		if (Float.isNaN(room)) {
			return groups;
		}
		float total = width(widths, tight, 0, n, GAP);
		for (int t = 0; t < FIT_TRIES && rowStarts.length < n; t++) {
			float reach = halfWidth(groups, widths, tight, space, room);
			if (reach <= room) {
				break;
			}
			// The drawn width shrinks about as the rows do: that many times more rows, at least one more
			int k = (int) Math.min(n, Math.max(rowStarts.length + 1L, (long) Math.ceil(rowStarts.length * (double) reach / Math.max(1e-3f, room))));
			int[] more = rows(widths, pause, tight, total / (k - 0.5f));
			if (more.length <= rowStarts.length) {
				break; // the cut can't go narrower
			}
			rowStarts = more;
			groups = place(widths, rowStarts, space, seed, tight, rank);
		}
		return shrunk(groups, widths, tight, space, room);
	}

	/**
	 * How far left or right of the block's middle any group is drawn, tilted, in layout units, leaving out a word on a row
	 * of its own that is too wide for {@code room} however the line is cut ({@link #shrunk} makes it fit).
	 */
	private static float halfWidth(List<Group> groups, float[] widths, boolean @Nullable [] tight, float space, float room) {
		float half = 0;
		for (Group g : groups) {
			float[] e = edges(g, width(widths, tight, g.from(), g.to(), space) * g.scale() / 2);
			if (g.to() - g.from() == 1 && Math.abs(g.x()) < 1e-3f && (e[1] - e[0]) / 2 > room) {
				continue;
			}
			half = Math.max(half, Math.max(-e[0], e[1]));
		}
		return half;
	}

	/**
	 * The groups with any still drawn past {@code room} units left or right of the block's middle drawn smaller, about
	 * their own middle, until their far end is at the room: only smaller, so they never run into a neighbour. The same
	 * list when every group fits.
	 */
	private static List<Group> shrunk(List<Group> groups, float[] widths, boolean @Nullable [] tight, float space, float room) {
		List<Group> out = groups;
		for (int i = 0; i < groups.size(); i++) {
			Group g = groups.get(i);
			float[] e = edges(g, width(widths, tight, g.from(), g.to(), space) * g.scale() / 2);
			float across = (e[1] - e[0]) / 2, side = Math.abs(g.x());
			if (side + across <= room || side >= room || across <= 0) {
				continue;
			}
			if (out == groups) {
				out = new ArrayList<>(groups);
			}
			// Its tilted box is in proportion to its size, so this puts its far end right at the room
			float k = (room - side) / across;
			out.set(i, new Group(g.from(), g.to(), g.x(), g.y(), g.angle(), g.scale() * k, g.wordX()));
		}
		return out;
	}

	/** The widest one of the two arcs may be, however much room the screen has, in layout units. */
	static final float ARC_WIDTH = 420f;
	/** The words of the two arcs are drawn down to this size so a half stays on one arc; wider halves take more rows. */
	static final float ARC_MIN_SCALE = 0.8f;
	/** The most rows one half may take; a longer line (a whole paragraph, a huge Size) keeps the usual layout. */
	private static final int ARC_MAX_ROWS = 3;
	/** Extra air between the two halves, so they read as two arcs. */
	static final float HALF_AIR = 8f;
	/** A break counts as near where it is wanted when it is this share of the way off at most (0.5 wanted: 30% to 70%). */
	private static final float NEAR = 0.4f;

	/**
	 * The line as the arc layout draws it: {@link #fit}, or with {@code split} on, {@link #twoArcs} for a line too long
	 * to sit well on one arc. {@code part[i]}: word i is the "/" between a line and its translation.
	 */
	static List<Group> layout(boolean split, float[] widths, boolean[] pause, boolean[] part, boolean @Nullable [] tight,
			float space, long seed, int[] rank, float room) {
		List<Group> arcs = split ? twoArcs(widths, pause, part, tight, space, rank, room) : null;
		return arcs != null ? arcs : fit(widths, pause, tight, space, seed, rank, room);
	}

	/**
	 * Where to cut words {@code from..to-1} into a first piece and {@code after} more like it: the index of the first word
	 * after the cut. Near the even place the start of a translation wins ({@code part}), else a comma or full stop, else a
	 * space, else the nearest place a row may break at all (between the characters of a Chinese or Japanese run, by the
	 * rules the words were cut with). A cut that leaves a piece wider than {@code widest} is only taken when there is no
	 * other.
	 */
	static int splitPoint(float[] widths, boolean[] pause, boolean[] part, boolean @Nullable [] tight, float space,
			int from, int to, int after, float widest) {
		float total = width(widths, tight, from, to, space);
		float share = 1f / (after + 1), near = NEAR * Math.min(share, 1 - share);
		int best = from + 1, bestRank = 5;
		float bestOff = Float.MAX_VALUE, before = 0;
		for (int c = from + 1; c <= to - after; c++) {
			boolean joined = tight != null && tight[c - 1];
			before += widths[c - 1];
			float off = Math.abs(before / total - share);
			boolean fits = before <= widest;
			if (!joined) {
				before += space;
			}
			fits &= total - before <= after * widest;
			int kind = !fits ? 4 : off > near ? 3 : part[c - 1] ? 0 : pause[c - 1] ? 1 : joined ? 3 : 2;
			if (kind < bestRank || kind == bestRank && off < bestOff) {
				best = c;
				bestRank = kind;
				bestOff = off;
			}
		}
		return best;
	}

	/**
	 * A long line as two calm arcs, one above the other: the line is cut in two balanced halves at a natural break
	 * ({@link #splitPoint}) and each half bends along its own curve, every word at the same size, turned with the curve
	 * and with no tilt or step of its own. A half too wide for the screen even a little smaller takes more rows
	 * ({@link #halfRows}). Null when the line isn't long (the usual cut has two rows at most) or is too long for this to
	 * help: its words would be smaller than {@link #ARC_MIN_SCALE}.
	 */
	static @Nullable List<Group> twoArcs(float[] widths, boolean[] pause, boolean[] part, boolean @Nullable [] tight,
			float space, int[] rank, float room) {
		int n = widths.length;
		if (n < 2) {
			return null;
		}
		float most = Float.isNaN(room) ? ARC_WIDTH : Math.min(ARC_WIDTH, 2 * room * 0.95f);
		float wide = most / ARC_MIN_SCALE; // a row this wide just fits at the smallest size
		// A paragraph is left out first: the exact cut into the usual rows is slow for one, and it is made again to draw it
		if (width(widths, tight, 0, n, space) > 2 * ARC_MAX_ROWS * wide || rows(widths, pause, tight).length <= 2) {
			return null;
		}
		int middle = splitPoint(widths, pause, part, tight, space, 0, n, 1, ARC_MAX_ROWS * wide);
		int[] upper = halfRows(widths, pause, part, tight, space, 0, middle, wide),
				lower = halfRows(widths, pause, part, tight, space, middle, n, wide);
		if (upper == null || lower == null) {
			return null;
		}
		int second = upper.length;
		int[] starts = Arrays.copyOf(upper, second + lower.length);
		System.arraycopy(lower, 0, starts, second, lower.length);
		float widest = 1;
		for (int r = 0; r < starts.length; r++) {
			widest = Math.max(widest, width(widths, tight, starts[r], r + 1 < starts.length ? starts[r + 1] : n, space));
		}
		float scale = Math.min(1, most / widest);

		List<Group> out = new ArrayList<>(n);
		List<Float> reach = new ArrayList<>(n);
		float rowY = 0;
		int above = 0; // where the row above starts in out
		for (int r = 0; r < starts.length; r++) {
			int from = starts[r], to = r + 1 < starts.length ? starts[r + 1] : n;
			Integer[] seen = new Integer[to - from];
			for (int i = 0; i < seen.length; i++) {
				seen[i] = from + i;
			}
			Arrays.sort(seen, (a, b) -> Integer.compare(rank[a], rank[b]));
			float[] centre = new float[to - from];
			float x = 0;
			for (int k = 0; k < seen.length; k++) {
				int i = seen[k];
				centre[i - from] = x + widths[i] * scale / 2;
				x += widths[i] * scale;
				if (k + 1 < seen.length) {
					int next = seen[k + 1];
					boolean joined = tight != null && Math.abs(next - i) == 1 && tight[Math.min(i, next)];
					x += joined ? 0 : space * scale;
				}
			}
			float rowWidth = x, half = Math.max(1, rowWidth / 2);
			float curve = rise(rowWidth) / (half * half);
			if (r > 0) {
				rowY += ROW_PITCH + (r == second ? HALF_AIR : 0);
			}
			int rowStart = out.size();
			for (int i = from; i < to; i++) {
				float cx = centre[i - from] - rowWidth / 2;
				float angle = Math.clamp((float) Math.toDegrees(Math.atan(-2 * curve * cx)), -ROLL_LIMIT, ROLL_LIMIT);
				out.add(new Group(i, i + 1, cx, rowY - curve * cx * cx, angle, scale, new float[] {0}));
				reach.add(widths[i] * scale / 2);
			}
			if (r > 0) {
				float down = clearance(out, reach, above, rowStart);
				if (down > 0) {
					for (int i = rowStart; i < out.size(); i++) {
						Group g = out.get(i);
						out.set(i, new Group(g.from(), g.to(), g.x(), g.y() + down, g.angle(), g.scale(), g.wordX()));
					}
					rowY += down;
				}
			}
			above = rowStart;
		}
		return shrunk(centred(out), widths, tight, space, Float.isNaN(room) ? Float.POSITIVE_INFINITY : room);
	}

	/**
	 * Where the rows of one half, words {@code from..to-1}, start: as few rows as it takes for each to be {@code wide} at
	 * most, or null when {@link #ARC_MAX_ROWS} rows can't do it.
	 */
	private static int @Nullable [] halfRows(float[] widths, boolean[] pause, boolean[] part, boolean @Nullable [] tight,
			float space, int from, int to, float wide) {
		int k = Math.max(1, (int) Math.ceil(width(widths, tight, from, to, space) / wide));
		for (; k <= Math.min(ARC_MAX_ROWS, to - from); k++) {
			int[] starts = new int[k];
			boolean fits = true;
			for (int r = 0, at = from; r < k && fits; r++) {
				starts[r] = at;
				int end = r + 1 < k ? splitPoint(widths, pause, part, tight, space, at, to, k - r - 1, wide) : to;
				fits = width(widths, tight, at, end, space) <= wide;
				at = end;
			}
			if (fits) {
				return starts;
			}
		}
		return null;
	}

	/** The block moved up or down so its middle is at 0: the raised ends would otherwise push it up. */
	private static List<Group> centred(List<Group> out) {
		float top = Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
		for (Group g : out) {
			top = Math.min(top, g.y() - HALF_HEIGHT * g.scale());
			bottom = Math.max(bottom, g.y() + HALF_HEIGHT * g.scale());
		}
		float shift = (top + bottom) / 2;
		out.replaceAll(g -> new Group(g.from(), g.to(), g.x(), g.y() - shift, g.angle(), g.scale(), g.wordX()));
		return out;
	}

	/** {@link #width(float[], boolean[], int, int, float)} with {@link #GAP} from prefix sums of the widths and the gaps. */
	private static float span(double[] sum, int[] gaps, int from, int to) {
		return (float) (sum[to] - sum[from] + GAP * (gaps[to - 1] - gaps[from]));
	}

	/**
	 * Cheap cut for a line too long for the exact search: each row takes words until the next one would pass
	 * {@code row} wide (a row has at least one word). Linear in the number of words.
	 */
	private static int[] fill(double[] sum, int[] gaps, int n, float row) {
		int[] starts = new int[Math.min(n, (int) (Math.ceil(span(sum, gaps, 0, n) / row) * 2) + 2)];
		int rows = 0;
		for (int from = 0; from < n; ) {
			if (rows == starts.length) {
				starts = Arrays.copyOf(starts, rows * 2);
			}
			starts[rows++] = from;
			int to = from + 1;
			while (to < n && span(sum, gaps, from, to + 1) <= row) {
				to++;
			}
			from = to;
		}
		return Arrays.copyOf(starts, rows);
	}

	/** Width of words {@code from..to-1} side by side with {@code gap} between them. */
	static float width(float[] widths, int from, int to, float gap) {
		float w = 0;
		for (int i = from; i < to; i++) {
			w += widths[i];
		}
		return w + gap * Math.max(0, to - from - 1);
	}

	/** Width of words {@code from..to-1} with {@code gap} between them, except after a word flagged in {@code tight}. */
	static float width(float[] widths, boolean @Nullable [] tight, int from, int to, float gap) {
		float w = 0;
		for (int i = from; i < to; i++) {
			w += widths[i];
			if (i + 1 < to && (tight == null || !tight[i])) {
				w += gap;
			}
		}
		return w;
	}

	/** How far the ends of a row this wide rise above its middle. */
	static float rise(float rowWidth) {
		return Math.clamp(RISE * rowWidth, MIN_RISE, MAX_RISE);
	}

	/** How many words go in the group starting at word {@code at}: usually two, sometimes one or three. */
	static int groupSize(long seed, int at) {
		float u = unit(seed, at, SALT_GROUP);
		return u < 0.25f ? 1 : u < 0.8f ? 2 : 3;
	}

	/** A group's size: mostly near 1, now and then a clearly bigger phrase or a quick small aside. */
	static float groupScale(long seed, int at) {
		float kind = unit(seed, at, SALT_KIND), u = unit(seed, at, SALT_SIZE);
		float s;
		if (kind < 0.22f) {
			s = 1.25f + 0.25f * u;
		} else if (kind < 0.4f) {
			s = MIN_SCALE + 0.13f * u;
		} else {
			s = 0.92f + 0.2f * u;
		}
		return Math.clamp(s, MIN_SCALE, MAX_SCALE);
	}

	/**
	 * Places every group. The block is centred on (0, 0).
	 *
	 * @param space width of a normal space, between the words of one group
	 * @param rtl   lay the words out right to left (Hebrew, Arabic)
	 */
	static List<Group> place(float[] widths, int[] rowStarts, float space, long seed, boolean rtl) {
		return place(widths, rowStarts, space, seed, rtl, null);
	}

	/** Like {@link #place(float[], int[], float, long, boolean)}; {@code tight[i]}: no space between word i and i+1. */
	static List<Group> place(float[] widths, int[] rowStarts, float space, long seed, boolean rtl,
			boolean @Nullable [] tight) {
		return place(widths, rowStarts, space, seed, tight, straight(widths.length, rtl));
	}

	/** Where each of {@code n} words is seen from the left in a line that is plainly left to right, or plainly right to left. */
	static int[] straight(int n, boolean rtl) {
		int[] rank = new int[n];
		for (int i = 0; i < n; i++) {
			rank[i] = rtl ? n - 1 - i : i;
		}
		return rank;
	}

	/**
	 * Places every group, the words in the order they are seen: {@code rank[i]} is how many words of the line stand left
	 * of word i on screen (see {@link TopBarWords#visualRanks}), so a Hebrew line with an English phrase in it keeps the
	 * phrase reading left to right. A group is cut short where the next word is not right beside the last one on
	 * screen, so each group stays one piece; inside a group and between the groups of a row the words go left to
	 * right by rank. A line that is plainly one direction comes out as before: the groups run from the right (or
	 * left) in the order they are sung. A word joined to a neighbour ({@code tight}) is part of a run: it is a group of
	 * its own that follows the curve, with no gap, size, tilt or step of its own.
	 */
	static List<Group> place(float[] widths, int[] rowStarts, float space, long seed, boolean @Nullable [] tight,
			int[] rank) {
		int n = widths.length;
		List<Group> out = new ArrayList<>();
		int rows = rowStarts.length;
		float flip = unit(seed, 0, SALT_FLIP) < 0.5f ? 1 : -1;
		int groupNo = 0;
		float rowY = 0, above = 0;
		List<Float> reach = new ArrayList<>(); // each placed group's half width on screen, same order as out
		int[] rowFrom = new int[rows]; // where each row's groups start in out
		float[] deepest = new float[rows]; // the lowest any group of rows 0..r reaches
		for (int r = 0; r < rows; r++) {
			int rowStart = out.size();
			int from = rowStarts[r], to = r + 1 < rows ? rowStarts[r + 1] : n;
			// Split the row into groups and measure them
			List<int[]> spans = new ArrayList<>();
			for (int i = from; i < to; ) {
				int end = inRun(tight, i) ? i + 1 : Math.min(to, i + groupSize(seed, i));
				int step = 0;
				for (int k = i + 1; k < end; k++) {
					int d = rank[k] - rank[k - 1];
					if (Math.abs(d) != 1 || step != 0 && d != step || inRun(tight, k)) {
						end = k;
						break;
					}
					step = d;
				}
				spans.add(new int[] {i, end});
				i = end;
			}
			float[] scale = new float[spans.size()];
			float[] advance = new float[spans.size()];
			float[] over = new float[spans.size()]; // how far a group is drawn past its advance, each side
			float rowWidth = GAP * (spans.size() - 1);
			float biggest = 0;
			for (int g = 0; g < spans.size(); g++) {
				int[] s = spans.get(g);
				scale[g] = inRun(tight, s[0]) ? 1 : groupScale(seed, s[0]);
				biggest = Math.max(biggest, scale[g]);
				float inner = width(widths, tight, s[0], s[1], space);
				advance[g] = inner * (1 + (scale[g] - 1) * PUSH);
				over[g] = Math.max(0, inner * scale[g] - advance[g]) / 2;
				rowWidth += advance[g];
			}
			// Big words need more room between the rows, or the row below runs into them
			if (r > 0) {
				rowY += ROW_PITCH * Math.max(1, (above + biggest) / 2);
			}
			above = biggest;
			// The groups' centres, left to right by where they are seen
			Integer[] seen = new Integer[spans.size()];
			for (int g = 0; g < seen.length; g++) {
				seen[g] = g;
			}
			Arrays.sort(seen, (a, b) -> Integer.compare(leftmost(rank, spans.get(a)), leftmost(rank, spans.get(b))));
			// A big group is drawn wider than its advance: the gap to each neighbour grows by what the two stick out
			float[] gapAfter = new float[seen.length];
			for (int k = 0; k + 1 < seen.length; k++) {
				int[] earlier = spans.get(Math.min(seen[k], seen[k + 1]));
				boolean joined = Math.abs(seen[k] - seen[k + 1]) == 1 && tight != null && tight[earlier[1] - 1];
				gapAfter[k] = joined ? 0 : GAP + (over[seen[k]] + over[seen[k + 1]]) * (1 + TILT_ROOM);
				rowWidth += gapAfter[k] - GAP;
			}
			float[] centre = new float[spans.size()];
			float x = -rowWidth / 2;
			for (int k = 0; k < seen.length; k++) {
				int g = seen[k];
				centre[g] = x + advance[g] / 2;
				x += advance[g] + (k + 1 < seen.length ? gapAfter[k] : GAP);
			}
			// y = rowY - curve * x², rising by the row's rise at its ends
			float half = Math.max(1, rowWidth / 2);
			float curve = rise(rowWidth) / (half * half);
			for (int g = 0; g < spans.size(); g++, groupNo++) {
				int[] s = spans.get(g);
				float cx = centre[g];
				boolean run = inRun(tight, s[0]);
				float y = rowY - curve * cx * cx + (run ? 0 : (unit(seed, s[0], SALT_STEP) * 2 - 1) * STEP);
				float tangent = (float) Math.toDegrees(Math.atan(-2 * curve * cx));
				float own = (groupNo % 2 == 0 ? flip : -flip) * (ROLL_MIN + (ROLL_MAX - ROLL_MIN) * unit(seed, s[0], SALT_ROLL));
				float angle = Math.clamp(run ? tangent : FOLLOW * tangent + own, -ROLL_LIMIT, ROLL_LIMIT);
				float inner = width(widths, tight, s[0], s[1], space);
				float[] wordX = new float[s[1] - s[0]];
				// Left to right on screen: ascending words, or descending when the group runs against the line
				boolean back = s[1] - s[0] > 1 && rank[s[0]] > rank[s[0] + 1];
				float wx = -inner / 2;
				for (int k = 0; k < s[1] - s[0]; k++) {
					int i = back ? s[1] - 1 - k : s[0] + k;
					wordX[i - s[0]] = wx + widths[i] / 2;
					// Between two neighbours the gap belongs to the earlier word of the pair, whichever is on the left
					int pair = back ? i - 1 : i;
					wx += widths[i] + (tight != null && pair >= s[0] && pair < s[1] - 1 && tight[pair] ? 0 : space);
				}
				out.add(new Group(s[0], s[1], cx, y, angle, scale[g], wordX));
				reach.add(inner * scale[g] / 2);
			}
			// The step, the tilt and the bend can bring a group of this row up into the row above, or past a short row
			// above into one higher up: push the row down by just what it takes, so a common line keeps its spacing
			rowFrom[r] = rowStart;
			float rowTop = Float.MAX_VALUE, rowBottom = -Float.MAX_VALUE;
			for (int i = rowStart; i < out.size(); i++) {
				float y = out.get(i).y(), v = upDown(out.get(i), reach.get(i));
				rowTop = Math.min(rowTop, y - v);
				rowBottom = Math.max(rowBottom, y + v);
			}
			if (r > 0) {
				// The row above, and higher ones as long as one of them reaches down past this row's top
				int first = r - 1;
				while (first > 0 && deepest[first - 1] + ROW_MARGIN > rowTop) {
					first--;
				}
				float down = clearance(out, reach, rowFrom[first], rowStart);
				if (down > 0) {
					for (int i = rowStart; i < out.size(); i++) {
						Group g = out.get(i);
						out.set(i, new Group(g.from(), g.to(), g.x(), g.y() + down, g.angle(), g.scale(), g.wordX()));
					}
					rowY += down;
					rowBottom += down;
				}
			}
			deepest[r] = r > 0 ? Math.max(deepest[r - 1], rowBottom) : rowBottom;
		}
		return centred(out);
	}

	/** Whether word {@code i} is joined to a neighbour with no gap: part of a Chinese or Japanese run. */
	private static boolean inRun(boolean @Nullable [] tight, int i) {
		return tight != null && (tight[i] || i > 0 && tight[i - 1]);
	}

	/**
	 * How far the groups from {@code lowerFrom} on must move down so that none touches a group of {@code upperFrom ..
	 * lowerFrom-1} (0 if they already clear). A tilted group is taken as a strip with straight top and bottom edges
	 * over the width it covers, so the worst place is one of the two ends of where two groups share their width.
	 */
	private static float clearance(List<Group> groups, List<Float> reach, int upperFrom, int lowerFrom) {
		float down = 0;
		for (int a = upperFrom; a < lowerFrom; a++) {
			Group u = groups.get(a);
			float[] ue = edges(u, reach.get(a));
			for (int b = lowerFrom; b < groups.size(); b++) {
				Group l = groups.get(b);
				float[] le = edges(l, reach.get(b));
				float lo = Math.max(ue[0], le[0]), hi = Math.min(ue[1], le[1]);
				if (lo >= hi) {
					continue;
				}
				for (float x : new float[] {lo, hi}) {
					float bottom = u.y() + (x - u.x()) * ue[2] + ue[3];
					float top = l.y() + (x - l.x()) * le[2] - le[3];
					down = Math.max(down, bottom + ROW_MARGIN - top);
				}
			}
		}
		return down;
	}

	/** How far above and below its centre a group reaches on screen, at the higher or lower of its two ends. */
	private static float upDown(Group g, float halfWidth) {
		double a = Math.toRadians(g.angle());
		float half = HALF_HEIGHT * g.scale();
		float across = halfWidth * (float) Math.cos(a) + half * (float) Math.abs(Math.sin(a));
		return across * (float) Math.abs(Math.tan(a)) + half / (float) Math.cos(a);
	}

	/** A group's left and right end on screen, the slope of its edges, and how far they are above and below its centre line. */
	private static float[] edges(Group g, float halfWidth) {
		double a = Math.toRadians(g.angle());
		float half = HALF_HEIGHT * g.scale();
		float across = halfWidth * (float) Math.cos(a) + half * (float) Math.abs(Math.sin(a));
		return new float[] {g.x() - across, g.x() + across, (float) Math.tan(a), half / (float) Math.cos(a)};
	}

	/** How far left on screen the group {@code span} starts: its smallest word rank. */
	private static int leftmost(int[] rank, int[] span) {
		return Math.min(rank[span[0]], rank[span[1] - 1]);
	}
}
