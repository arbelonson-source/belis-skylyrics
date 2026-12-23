package dev.beli.skylyrics.render;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * The sky light of what is behind the lyrics on screen: a short ray from the eye toward where the words sit, and the sky
 * light of the last open block before the first solid one it meets (15 when it meets nothing, the open sky). Standing in
 * the shade of a hall looking out over bright sand, that is the bright view, not the shade at the camera; under a roof
 * looking at the ceiling it is the dark under the ceiling. Asked at most every {@link #CHECK_NS}, like the cave check.
 */
final class BehindWords {
	/** The blocks a ray of {@link #behind} can look at, and their sky light (0 to 15). */
	interface Cells {
		boolean solid(int x, int y, int z);

		int skyLight(int x, int y, int z);
	}

	/** How far the ray looks, in blocks: past this the words are over the far view, lit like the open sky. */
	static final float REACH = 32;
	static final long CHECK_NS = 250_000_000L;
	static final int OPEN_SKY = 15;

	private boolean checked;
	private long checkedAt;
	private int light = OPEN_SKY;

	/** Whether it is time to look again ({@link #CHECK_NS} since the last look); when it is, that look starts now. */
	boolean due(long now) {
		if (checked && now - checkedAt < CHECK_NS) {
			return false;
		}
		checked = true;
		checkedAt = now;
		return true;
	}

	/** The sky light behind the words at the last look; 15, the open sky, before the first. */
	int light() {
		return light;
	}

	/** What the last look found. */
	void light(int skyLight) {
		light = skyLight;
	}

	/** Ask again on the next frame (a new world). */
	void forget() {
		checked = false;
	}

	/**
	 * {@link #behind(Cells, double, double, double, float, float)} in the game: a block that hides what is behind it
	 * (stone, dirt, wood; not glass, leaves, plants or water, which the sky shines through) ends the ray.
	 */
	static int behind(ClientLevel level, Camera camera, float yaw, float pitch) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		Cells cells = new Cells() {
			@Override
			public boolean solid(int x, int y, int z) {
				return level.getBlockState(at.set(x, y, z)).canOcclude();
			}

			@Override
			public int skyLight(int x, int y, int z) {
				return Visibility.skyLight(level, at.set(x, y, z));
			}
		};
		Vec3 eye = camera.position();
		return behind(cells, eye.x, eye.y, eye.z, yaw, pitch);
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
	 * block by block along the ray (each block it passes through once, so at most about 3 x reach of them). When the eye
	 * itself is in a solid block, the sky light there, as the camera rule had it.
	 */
	static int behind(Cells cells, double x, double y, double z, double dx, double dy, double dz, double reach) {
		double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (!(length > 0)) {
			return cells.skyLight((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
		}
		dx /= length;
		dy /= length;
		dz /= length;
		int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
		int sx = (int) Math.signum(dx), sy = (int) Math.signum(dy), sz = (int) Math.signum(dz);
		// How far along the ray the next block edge is on each axis, and how far apart those edges are
		double nextX = edge(x, bx, sx, dx), nextY = edge(y, by, sy, dy), nextZ = edge(z, bz, sz, dz);
		double stepX = sx == 0 ? Double.POSITIVE_INFINITY : 1 / Math.abs(dx);
		double stepY = sy == 0 ? Double.POSITIVE_INFINITY : 1 / Math.abs(dy);
		double stepZ = sz == 0 ? Double.POSITIVE_INFINITY : 1 / Math.abs(dz);
		int ax = bx, ay = by, az = bz;
		while (true) {
			if (cells.solid(bx, by, bz)) {
				return cells.skyLight(ax, ay, az);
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
		return OPEN_SKY;
	}

	private static double edge(double at, int block, int sign, double d) {
		if (sign > 0) {
			return (block + 1 - at) / d;
		}
		return sign < 0 ? (at - block) / -d : Double.POSITIVE_INFINITY;
	}
}
