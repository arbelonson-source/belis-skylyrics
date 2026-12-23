package dev.beli.skylyrics.render;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * The sky light of what is behind the lyrics on screen: short rays from the eye toward where the words sit, and the sky
 * light of the last open block before the first block each one meets that hides what is behind it (or, when it meets none
 * within {@link #REACH}, of the last block it reached: 15 under the open sky, 0 in a big dark cave). Standing in the shade
 * of a hall looking out over bright sand, that is the bright view, not the shade at the camera; under a roof looking at
 * the ceiling it is the dark under the ceiling. Asked at most every {@link #CHECK_NS}, like the cave check.
 */
final class BehindWords {
	/** The blocks a ray of {@link #behind} can look at, and their sky light (0 to 15). */
	interface Cells {
		/** Whether the block ends a ray: what is behind it doesn't show (see {@link #endsRay}). */
		boolean solid(int x, int y, int z);

		int skyLight(int x, int y, int z);

		/**
		 * Whether the game has the block at all: in land it has loaded, inside the world. Where it hasn't, the block reads as
		 * air and its light means nothing, so the open sky stands for it.
		 */
		default boolean known(int x, int y, int z) {
			return true;
		}
	}

	/** How far the ray looks, in blocks: past this the words are over the far view, lit as the last block it reached. */
	static final float REACH = 32;
	static final long CHECK_NS = 250_000_000L;
	static final int OPEN_SKY = 15;

	private boolean checked;
	private long checkedAt;
	private float view = 1;

	/** Whether it is time to look again ({@link #CHECK_NS} since the last look); when it is, that look starts now. */
	boolean due(long now) {
		if (checked && now - checkedAt < CHECK_NS) {
			return false;
		}
		checked = true;
		checkedAt = now;
		return true;
	}

	/** How much of the open sky was behind the words at the last look (see {@link #view(Cells, double, double, double, float, float, float)}); 1 before the first. */
	float view() {
		return view;
	}

	/** What the last look found. */
	void view(float seen) {
		view = seen;
	}

	/** Ask again on the next frame (a new world). */
	void forget() {
		checked = false;
	}

	/**
	 * Whether a block ends a ray: one that hides what is behind it (stone, dirt, wood), leaves (a canopy is dark
	 * underneath, though the sky shows through its gaps) and water (a sea's light goes by its depth). Glass, plants, bars
	 * and doors don't: the sky shines through them, and through a window the words are over the view outside.
	 */
	static boolean endsRay(BlockState state) {
		return state.canOcclude() || state.getBlock() instanceof LeavesBlock || !state.getFluidState().isEmpty();
	}

	/** {@link Cells} of a level in the game; one kept and pointed at the level of the frame, so a look builds nothing. */
	static final class LevelCells implements Cells {
		private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		@Nullable ClientLevel level;

		@Override
		public boolean solid(int x, int y, int z) {
			return level != null && endsRay(level.getBlockState(at.set(x, y, z)));
		}

		@Override
		public int skyLight(int x, int y, int z) {
			return level == null ? OPEN_SKY : Visibility.skyLight(level, at.set(x, y, z));
		}

		@Override
		public boolean known(int x, int y, int z) {
			return level != null && level.isLoaded(at.set(x, y, z));
		}
	}

	/** How far the side rays of {@link #view(Cells, double, double, double, float, float, float)} go out, as a share of the middle one's length, at most. */
	static final float SIDE_MAX = 2;

	/**
	 * How much of the open sky ({@link LyricsRenderer#skyView(int)}) is behind words seen from the eye at {@code x, y, z}
	 * with their middle in the direction of yaw and pitch: the average of three rays, to the middle and to either side of
	 * it, {@code side} times the distance out along the words' row (a third of their width each way, so each ray stands for
	 * a third of the words). One ray for words as wide as a whole window row would jump from wall to window and back as you
	 * walk past; three make that a step of a third.
	 */
	static float view(Cells cells, double x, double y, double z, float yaw, float pitch, float side) {
		double rad = Math.PI / 180;
		double flat = Math.cos(pitch * rad);
		double fx = -Math.sin(yaw * rad) * flat, fy = -Math.sin(pitch * rad), fz = Math.cos(yaw * rad) * flat;
		float middle = LyricsRenderer.skyView(behind(cells, x, y, z, fx, fy, fz, REACH));
		if (!(side > 0)) {
			return middle;
		}
		// Along the row: level, to the right of the words' middle as you face them
		double s = Math.min(side, SIDE_MAX);
		double rx = -Math.cos(yaw * rad) * s, rz = -Math.sin(yaw * rad) * s;
		float right = LyricsRenderer.skyView(behind(cells, x, y, z, fx + rx, fy, fz + rz, REACH));
		float left = LyricsRenderer.skyView(behind(cells, x, y, z, fx - rx, fy, fz - rz, REACH));
		return (left + middle + right) / 3;
	}

	/**
	 * The sky light behind words seen from the eye at {@code x, y, z} in the direction of yaw and pitch (degrees, as the
	 * game's camera: yaw 0 south, pitch below 0 up).
	 */
	static int behind(Cells cells, double x, double y, double z, float yaw, float pitch) {
		double rad = Math.PI / 180;
		double flat = Math.cos(pitch * rad);
		return behind(cells, x, y, z, -Math.sin(yaw * rad) * flat, -Math.sin(pitch * rad), Math.cos(yaw * rad) * flat, REACH);
	}

	/**
	 * {@link #behind(Cells, double, double, double, float, float)} along {@code dx, dy, dz}, up to {@code reach} blocks:
	 * block by block along the ray (each block it passes through once, so at most about 3 x reach of them, and never more
	 * than that). When the eye itself is in a solid block, or isn't a place at all (not a number, endless), the sky light
	 * at the eye, as the camera rule had it.
	 */
	static int behind(Cells cells, double x, double y, double z, double dx, double dy, double dz, double reach) {
		double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
		int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
		if (!(length > 0) || !Double.isFinite(length) || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
			return light(cells, bx, by, bz);
		}
		dx /= length;
		dy /= length;
		dz /= length;
		int sx = (int) Math.signum(dx), sy = (int) Math.signum(dy), sz = (int) Math.signum(dz);
		// How far along the ray the next block edge is on each axis, and how far apart those edges are
		double nextX = edge(x, bx, sx, dx), nextY = edge(y, by, sy, dy), nextZ = edge(z, bz, sz, dz);
		double stepX = sx == 0 ? Double.POSITIVE_INFINITY : 1 / Math.abs(dx);
		double stepY = sy == 0 ? Double.POSITIVE_INFINITY : 1 / Math.abs(dy);
		double stepZ = sz == 0 ? Double.POSITIVE_INFINITY : 1 / Math.abs(dz);
		int ax = bx, ay = by, az = bz;
		// A ray crosses at most about 3 x reach block edges; the count is a guard against coordinates too big to step through
		for (int left = (int) Math.ceil(3 * reach) + 3; left > 0; left--) {
			if (cells.solid(bx, by, bz)) {
				return light(cells, ax, ay, az);
			}
			ax = bx;
			ay = by;
			az = bz;
			if (nextX <= nextY && nextX <= nextZ) {
				if (nextX > reach) {
					break;
				}
				bx += sx;
				nextX += stepX;
			} else if (nextY <= nextZ) {
				if (nextY > reach) {
					break;
				}
				by += sy;
				nextY += stepY;
			} else {
				if (nextZ > reach) {
					break;
				}
				bz += sz;
				nextZ += stepZ;
			}
		}
		// Nothing in the way: the words are over what the last block reached sees, the open sky (15) or a big dark cave (0)
		return light(cells, ax, ay, az);
	}

	/** The sky light of a block, or the open sky's where the game doesn't have the block (not loaded, outside the world). */
	private static int light(Cells cells, int x, int y, int z) {
		return cells.known(x, y, z) ? cells.skyLight(x, y, z) : OPEN_SKY;
	}

	private static double edge(double at, int block, int sign, double d) {
		if (sign > 0) {
			return (block + 1 - at) / d;
		}
		return sign < 0 ? (at - block) / -d : Double.POSITIVE_INFINITY;
	}
}
