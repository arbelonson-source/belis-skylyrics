package dev.beli.skylyrics.render;

/**
 * Takes the sky shapes as quads around the camera (which sits at the origin) and hands each one on
 * wound so its front faces the camera. Render types may cull back faces or not; one correctly wound
 * copy draws exactly once either way, so translucent layers don't double up.
 * Free of Minecraft classes, so the shapes can be checked in plain unit tests.
 */
abstract class SkyCanvas {
	private final float[] qx = new float[4], qy = new float[4], qz = new float[4];
	private final int[] qc = new int[4];
	private int corner;
	/** Sine of the depth below the horizon where shapes have faded out; 0 = no fading. */
	private float horizonFade;
	/** Whether they fade in step with the depth (see {@link #fadeBelowHorizonEvenly}) rather than easing in and out. */
	private boolean fadeEvenly;
	/**
	 * How many quads have come through {@link #vertex}, each worked out afresh: its corners faded below the horizon and
	 * its facing found (and with {@link #at} each corner pushed out onto the sphere, a square root). Quads kept from frame
	 * to frame ({@link KeptQuads}) don't count. Tests check what a frame redoes with it.
	 */
	private int freshQuads;

	/** Starts a frame at a quad's first corner, dropping any corners an error left half given. */
	final void reset() {
		corner = 0;
	}

	/** Receives one corner of a quad that already faces the camera. */
	protected abstract void put(float x, float y, float z, int argb);

	/** Sine of the depth below the horizon where shapes fade out (see {@link #fadeBelowHorizon}); 0 = no fading. */
	final float horizonFade() {
		return horizonFade;
	}

	/** Whether shapes fade in step with the depth below the horizon (see {@link #fadeBelowHorizonEvenly}). */
	final boolean fadesEvenly() {
		return fadeEvenly;
	}

	/** See {@link #freshQuads}. */
	final int freshQuads() {
		return freshQuads;
	}

	/**
	 * Hands on one corner of a quad that is already faded below the horizon and wound to face the camera, as {@link #vertex}
	 * would have handed it on (see {@link KeptQuads}). Only between whole quads, which is how every sky hands them on.
	 */
	final void passOn(float x, float y, float z, int argb) {
		put(x, y, z, argb);
	}

	/**
	 * Fades whatever is drawn next out below the horizon, over {@code degrees} (0 turns it off). Low
	 * shapes then don't paint over distant land seen from up high.
	 */
	final void fadeBelowHorizon(float degrees) {
		horizonFade = (float) Math.sin(Math.toRadians(degrees));
		fadeEvenly = false;
	}

	/**
	 * Like {@link #fadeBelowHorizon}, but each corner keeps a share of its alpha that falls in step with its depth (the sine
	 * of it). Across a flat quad on the sky that is the same as fading its top and bottom alone, so a sky built of pieces
	 * cut from one quad, or of layers side by side with corners in different places, fades just as the one quad would.
	 * Eased in and out, a corner part way down would bend the fade there.
	 */
	final void fadeBelowHorizonEvenly(float degrees) {
		fadeBelowHorizon(degrees);
		fadeEvenly = true;
	}

	/** How much of its alpha a corner {@code below} the horizon (the sine of its depth) keeps, for a {@code fade} of that depth. */
	static float keep(float below, float fade, boolean evenly) {
		return 1 - (evenly ? SkyColors.clamp01(below / fade) : SkyColors.smooth(below / fade));
	}

	/** Adds one corner; every fourth call completes a quad. Corners go round the quad in either direction. */
	final void vertex(float x, float y, float z, int argb) {
		if (horizonFade > 0 && y < 0) {
			float below = -y / (float) Math.sqrt(x * x + y * y + z * z);
			float keep = keep(below, horizonFade, fadeEvenly);
			argb = Math.round((argb >>> 24) * keep) << 24 | argb & 0xFFFFFF;
		}
		qx[corner] = x;
		qy[corner] = y;
		qz[corner] = z;
		qc[corner] = argb;
		if (++corner < 4) {
			return;
		}
		corner = 0;
		freshQuads++;
		if (facesOrigin(qx, qy, qz)) {
			for (int i = 0; i < 4; i++) {
				put(qx[i], qy[i], qz[i], qc[i]);
			}
		} else {
			for (int i = 3; i >= 0; i--) {
				put(qx[i], qy[i], qz[i], qc[i]);
			}
		}
	}

	/**
	 * True when the corners run counter-clockwise as seen from the origin, which is what the GPU calls
	 * the front. Uses the diagonals, so a quad with two equal corners (a fan's tip) still works.
	 */
	static boolean facesOrigin(float[] x, float[] y, float[] z) {
		float ax = x[2] - x[0], ay = y[2] - y[0], az = z[2] - z[0];
		float bx = x[3] - x[1], by = y[3] - y[1], bz = z[3] - z[1];
		float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
		float cx = x[0] + x[1] + x[2] + x[3], cy = y[0] + y[1] + y[2] + y[3], cz = z[0] + z[1] + z[2] + z[3];
		return nx * cx + ny * cy + nz * cz < 0;
	}

	/** A point on the sphere of the given radius, {@code yaw} in Minecraft degrees (0 = south, 90 = west). */
	final void sky(float yawDeg, float elevDeg, float radius, int argb) {
		float yaw = (float) Math.toRadians(yawDeg), elev = (float) Math.toRadians(elevDeg);
		float h = radius * (float) Math.cos(elev);
		vertex(-h * (float) Math.sin(yaw), radius * (float) Math.sin(elev), h * (float) Math.cos(yaw), argb);
	}

	/**
	 * A point near the centre of {@code frame}: {@code a} to the right and {@code b} up, both as tangents
	 * of the angle from the centre, pushed out onto the sphere.
	 */
	final void at(SkyFrame frame, float a, float b, float radius, int argb) {
		float x = frame.dx + a * frame.ux + b * frame.vx;
		float y = frame.dy + a * frame.uy + b * frame.vy;
		float z = frame.dz + a * frame.uz + b * frame.vz;
		float k = radius / (float) Math.sqrt(x * x + y * y + z * z);
		vertex(x * k, y * k, z * k, argb);
	}

	/** The middle of a shape in the sky with its right and up directions, all unit length. */
	static final class SkyFrame {
		float dx, dy, dz, ux, uy, uz, vx, vy, vz;

		/** Centres on a compass direction ({@code yaw} in Minecraft degrees) and height, upright. */
		SkyFrame aim(float yawDeg, float elevDeg) {
			float yaw = (float) Math.toRadians(yawDeg), elev = (float) Math.toRadians(elevDeg);
			float c = (float) Math.cos(elev);
			return aim(-c * (float) Math.sin(yaw), (float) Math.sin(elev), c * (float) Math.cos(yaw));
		}

		/** Centres on a direction, with "up" towards the zenith (the direction must not be straight up). */
		SkyFrame aim(float x, float y, float z) {
			float l = (float) Math.sqrt(x * x + y * y + z * z);
			dx = x / l;
			dy = y / l;
			dz = z / l;
			// right = d x up, up' = right x d
			float h = (float) Math.sqrt(dx * dx + dz * dz);
			ux = -dz / h;
			uy = 0;
			uz = dx / h;
			vx = -dx * dy / h;
			vy = h;
			vz = -dz * dy / h;
			return this;
		}
	}
}
