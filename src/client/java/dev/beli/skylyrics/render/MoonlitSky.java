package dev.beli.skylyrics.render;

import dev.beli.skylyrics.render.SkyCanvas.SkyFrame;

/**
 * A moonlit night: deep blue overhead, paler towards the horizon, a big full moon with a soft glow,
 * low clouds drifting slowly round the horizon (silvered where they pass the moon) and sparse stars.
 * <p>
 * Like the synthwave sky it covers the vanilla night, so every mesh paints one finished opaque colour
 * per direction; only the cloud band is worked out again as the clouds drift.
 */
final class MoonlitSky {
	static final float DEG = (float) (Math.PI / 180);

	/** How far each layer sits, as a share of the sky radius. Nearer layers draw over farther ones. */
	static final float DOME = 1f, GLOW_SKY = 0.975f, CLOUDS = 0.95f, STARS = 0.935f, DISC = 0.92f;

	/** The moon hangs left of where the lyrics face, high enough to clear the clouds. */
	static final float MOON_YAW = -32, MOON_ELEV = 25, MOON_RADIUS = 4.5f;
	private static final float TAN_MOON = (float) Math.tan(MOON_RADIUS * DEG);
	private static final SkyFrame MOON_FRAME = new SkyFrame().aim(MOON_YAW, MOON_ELEV);

	// Sky by height: a dusky blue at the horizon to near-black navy overhead
	private static final float[] SKY_AT = {0, 8, 20, 40, 65, 90};
	private static final int[] SKY_RGB = {0x2B4468, 0x1D3153, 0x142341, 0x0E1931, 0x0A1226, 0x070C1D};
	/** Below the horizon everything fades out over this many degrees, like the synthwave sky. */
	static final float HORIZON_FADE = 3;
	private static final float[] DOME_ROWS = {-HORIZON_FADE, 0, 4, 8, 14, 20, 30, 40, 52, 65, 78, 90};
	private static final int DOME_COLUMNS = 36;

	// The moon: a cool cream face with grey seas, a little darker towards its rim
	private static final int MOON_RGB = 0xF3F1E6, SEA_RGB = 0xA9AFBA;
	private static final float SEA_DEPTH = 0.55f, LIMB = 0.18f;
	private static final int DISC_RINGS = 14, DISC_SEGMENTS = 56;

	// Its glow: strong just past the rim, then a wide faint haze out to GLOW_END moon radii
	private static final int GLOW_RGB = 0xAFC3E6;
	private static final float GLOW_NEAR = 0.55f, GLOW_NEAR_REACH = 0.35f, GLOW_FAR = 0.3f, GLOW_FAR_REACH = 1.4f;
	static final float GLOW_END = 4;
	private static final int GLOW_RINGS = 28, GLOW_SEGMENTS = 64;

	// Clouds: a broken band low round the horizon, thickest between CLOUD_LOW and CLOUD_HIGH degrees up
	static final float CLOUD_LOW = 0.5f, CLOUD_HIGH = 9, CLOUD_TOP = 15;
	private static final int CLOUD_FAR_RGB = 0x1B2339, CLOUD_LIT_RGB = 0x9DAACA;
	/** Degrees round the sky per second at normal sky speed: a full turn takes a quarter of an hour. */
	static final float CLOUD_DRIFT = 0.4f;
	/** Clouds this many degrees from the moon catch about a third of its light. */
	private static final float CLOUD_LIT_REACH = 30;
	static final float[] CLOUD_ROWS = {-HORIZON_FADE, 0, 1.5f, 3, 4.5f, 6, 7.5f, 9, 10.5f, 12, 13.5f, CLOUD_TOP};
	static final int CLOUD_COLUMNS = 120;

	static final int STAR_COUNT = 240;
	static final int STAR_RGB = 0xE6EDFF;
	/** No stars this close to the moon's middle, in moon radii: its light washes them out. */
	private static final float STAR_CLEAR = 1.6f;

	/**
	 * The dome, the moon's glow and its face, far to near, each without what a nearer one (the cloud band too) paints over
	 * (see {@link SkyMesh#cut}), so that below full strength the sky is equally see-through everywhere.
	 */
	static final SkyMesh DOME_MESH, GLOW_MESH, DISC_MESH;
	/** The dome and the glow whole, as they were before being cut: what the sky at full strength must still look like. */
	static final SkyMesh DOME_WHOLE, GLOW_WHOLE;
	static final float[] STAR_YAW = new float[STAR_COUNT], STAR_ELEV = new float[STAR_COUNT];
	static final float[] STAR_SIZE = new float[STAR_COUNT], STAR_ALPHA = new float[STAR_COUNT];
	static final int[] STAR_SKY = new int[STAR_COUNT];
	/** Each star's direction (lyrics facing south), to tell whether it is in view. */
	static final float[] STAR_X = new float[STAR_COUNT], STAR_Y = new float[STAR_COUNT], STAR_Z = new float[STAR_COUNT];
	/** Wider than any star (a few pixels across), in radians. */
	static final float STAR_REACH = 0.02f;

	static {
		// The plain gradient: coarse triangles would smear the glow past the edge of the glow's own rings
		DOME_WHOLE = SkyMesh.dome(DOME_ROWS, DOME_COLUMNS, (x, y, z) -> skyColor((float) Math.toDegrees(Math.asin(y))));

		// Just under the moon's rim, then closer together near the rim where the glow falls fastest
		float[] glow = new float[GLOW_RINGS + 2];
		glow[0] = 0.96f * TAN_MOON;
		for (int k = 0; k <= GLOW_RINGS; k++) {
			float t = (float) k / GLOW_RINGS;
			glow[k + 1] = (1 + (GLOW_END - 1) * t * t) * TAN_MOON;
		}
		GLOW_WHOLE = SkyMesh.polar(MOON_FRAME, glow, GLOW_SEGMENTS, MoonlitSky::background);

		// Closer together towards the rim, where the face darkens
		float[] disc = new float[DISC_RINGS + 1];
		for (int k = 0; k <= DISC_RINGS; k++) {
			disc[k] = (float) Math.sin(Math.PI / 2 * k / DISC_RINGS) * TAN_MOON;
		}
		DISC_MESH = SkyMesh.polar(MOON_FRAME, disc, DISC_SEGMENTS, MoonlitSky::face);
		// The cloud band is drawn over the glow, the face over the glow's inner edge, and all of them over the dome (the
		// face also over the glow's hole, which reaches just under the moon's rim)
		SkyCut.Cover band = SkyMesh.dome(CLOUD_ROWS, CLOUD_COLUMNS, (x, y, z) -> 0).belowTop();
		GLOW_MESH = GLOW_WHOLE.cut(band, DISC_MESH.outline());
		DOME_MESH = DOME_WHOLE.cut(GLOW_WHOLE.outline(), band);

		SkyFrame f = new SkyFrame();
		float lo = (float) Math.sin(CLOUD_TOP * DEG), hi = (float) Math.sin(82 * DEG);
		for (int i = 0; i < STAR_COUNT; i++) {
			STAR_YAW[i] = SkyColors.hash(i * 3 + 401) * 360;
			// Even spread over the dome above the clouds
			STAR_ELEV[i] = (float) Math.toDegrees(Math.asin(lo + (hi - lo) * SkyColors.hash(i * 3 + 402)));
			float k = SkyColors.hash(i * 3 + 403);
			STAR_SIZE[i] = 0.8f + 0.7f * k;
			f.aim(STAR_YAW[i], STAR_ELEV[i]);
			STAR_X[i] = f.dx;
			STAR_Y[i] = f.dy;
			STAR_Z[i] = f.dz;
			float r = moonDistance(f.dx, f.dy, f.dz);
			STAR_ALPHA[i] = r < STAR_CLEAR ? 0 : (0.15f + 0.4f * k * k) * (1 - glow(r));
			STAR_SKY[i] = background(f.dx, f.dy, f.dz);
		}
	}

	/**
	 * This sky right behind each constellation star, so they are drawn into it (see {@link Constellations#drawOver}). The
	 * patterns all sit well above the clouds, so the clouds' drift never changes it.
	 */
	static final int[][] CONSTELLATIONS_BEHIND = Constellations.behind(MoonlitSky::background);

	private final SkyFrame frame = new SkyFrame();
	/** Each star's square, as placed for {@link #starsYaw}, {@link #starsPixel} and {@link #starsRadius}; and its colour this frame. */
	private final KeptQuads starQuads = new KeptQuads(STAR_COUNT);
	private float starsYaw = Float.NaN, starsPixel = Float.NaN, starsRadius = Float.NaN;
	private final int[] starArgb = new int[STAR_COUNT];
	final SkyMesh clouds = SkyMesh.dome(CLOUD_ROWS, CLOUD_COLUMNS, MoonlitSky::background);
	/**
	 * What the clouds' drift leaves alone at each point of their band, worked out once: the sky behind the clouds, the
	 * yaw and height, and how much moonlight a cloud there catches. A repaint then only works out the clouds' noise.
	 */
	private final int[] cloudClear = new int[clouds.rgb.length];
	private final float[] cloudYaw = new float[cloudClear.length], cloudElev = new float[cloudClear.length],
			cloudLit = new float[cloudClear.length];
	private float drift;
	/** The cloud band is repainted in this many bites, one a frame; a bite of clouds this far (degrees) behind is not noticeable. */
	static final int REPAINT_PARTS = 4;
	static final float REPAINT_STEP = 0.05f;
	private final DriftRepaint repaint = new DriftRepaint(REPAINT_STEP, REPAINT_PARTS);

	MoonlitSky() {
		for (int k = 0; k < cloudClear.length; k++) {
			float x = clouds.x[k], y = clouds.y[k], z = clouds.z[k];
			cloudElev[k] = elevation(y);
			cloudYaw[k] = yawOf(x, z);
			cloudClear[k] = clear(x, y, z, cloudElev[k]);
			cloudLit[k] = moonlight(x, y, z);
		}
	}

	/** Repaints the cloud band's rows {@code from} up to (not including) {@code to} with the clouds at {@link #drift}: exactly {@link #background} there. */
	private void repaintClouds(int from, int to) {
		int[] rgb = clouds.rgb;
		for (int k = from * clouds.cols; k < to * clouds.cols; k++) {
			rgb[k] = clouded(cloudClear[k], cloudYaw[k], cloudElev[k], cloudLit[k], drift);
		}
	}

	/** The finished sky colour in a direction (unit vector, lyrics facing south), clouds not drifted. */
	static int background(float x, float y, float z) {
		return background(x, y, z, 0);
	}

	/**
	 * How many times a direction's whole colour has been worked out (an arcsine, an arctangent, an arccosine, a square
	 * root and up to three exponentials, then the clouds' noise). Render thread only; tests count a frame's work with it.
	 */
	static int wholeColours;

	/** The gradient, lit by the moon's glow, under clouds moved {@code drift} degrees round. */
	static int background(float x, float y, float z, float drift) {
		wholeColours++;
		float elev = elevation(y);
		return clouded(clear(x, y, z, elev), yawOf(x, z), elev, moonlight(x, y, z), drift);
	}

	/** Height above the horizon in degrees of a direction (unit vector). */
	private static float elevation(float y) {
		return (float) Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, y))));
	}

	/** Compass yaw in degrees of a direction (unit vector, lyrics facing south), as the clouds are laid out. */
	private static float yawOf(float x, float z) {
		return (float) Math.toDegrees(Math.atan2(-x, z));
	}

	/** The sky with no cloud in front: the gradient at {@code elev} degrees, lit by the moon's glow. */
	private static int clear(float x, float y, float z, float elev) {
		return SkyColors.mix(skyColor(elev), GLOW_RGB, glow(moonDistance(x, y, z)));
	}

	/** How much of the moon's light a cloud in this direction (unit vector) catches, 0..1. */
	private static float moonlight(float x, float y, float z) {
		float toMoon = x * MOON_FRAME.dx + y * MOON_FRAME.dy + z * MOON_FRAME.dz;
		return (float) Math.exp(-Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, toMoon)))) / CLOUD_LIT_REACH);
	}

	/**
	 * The sky {@code clear} (see {@link #clear}) under the clouds moved {@code drift} degrees round, at {@code yawDeg} and
	 * {@code elevDeg}, where a cloud catches {@code lit} (see {@link #moonlight}) of the moon's light. Only this part
	 * changes as the clouds drift.
	 */
	private static int clouded(int clear, float yawDeg, float elevDeg, float lit, float drift) {
		float d = cloud(yawDeg, elevDeg, drift);
		if (d <= 0) {
			return clear;
		}
		// Thin cloud edges near the moon shine brighter than the thick middles
		float edge = 4 * d * (1 - d);
		int cloud = SkyColors.mix(CLOUD_FAR_RGB, CLOUD_LIT_RGB, lit * (0.7f + 0.6f * edge));
		return SkyColors.mix(clear, cloud, 0.92f * d);
	}

	/** The moon's face in a direction (anywhere on or just past the disc). */
	private static int face(float x, float y, float z) {
		float cos = x * MOON_FRAME.dx + y * MOON_FRAME.dy + z * MOON_FRAME.dz;
		float a = (x * MOON_FRAME.ux + y * MOON_FRAME.uy + z * MOON_FRAME.uz) / cos / TAN_MOON;
		float b = (x * MOON_FRAME.vx + y * MOON_FRAME.vy + z * MOON_FRAME.vz) / cos / TAN_MOON;
		return moonColor(a, b);
	}

	/** Colour of the moon's face at {@code a} right and {@code b} up from its middle, in moon radii. */
	static int moonColor(float a, float b) {
		float r2 = Math.min(1, a * a + b * b);
		float n = 0.6f * SkyColors.noise(a * 1.8f + 4.3f, b * 1.8f + 2.1f, 31)
				+ 0.4f * SkyColors.noise(a * 4.2f + 1.7f, b * 4.2f + 7.9f, 37);
		int rgb = SkyColors.mix(MOON_RGB, SEA_RGB, SEA_DEPTH * SkyColors.smooth((n - 0.48f) / 0.2f));
		return SkyColors.scale(rgb, 1 - LIMB + LIMB * (float) Math.sqrt(1 - r2));
	}

	/** Distance from the moon's middle in moon radii, measured on the flat sky round it like the face. */
	static float moonDistance(float x, float y, float z) {
		float cos = x * MOON_FRAME.dx + y * MOON_FRAME.dy + z * MOON_FRAME.dz;
		if (cos <= 0) {
			return Float.MAX_VALUE;
		}
		return (float) Math.sqrt(Math.max(0, 1 - cos * cos)) / cos / TAN_MOON;
	}

	/** Strength of the glow {@code r} moon radii from the middle: full on the disc, gone by GLOW_END. */
	static float glow(float r) {
		if (r <= 1) {
			return 1;
		}
		if (r >= GLOW_END) {
			return 0;
		}
		float k = r - 1;
		float g = GLOW_NEAR * (float) Math.exp(-k / GLOW_NEAR_REACH) + GLOW_FAR * (float) Math.exp(-k / GLOW_FAR_REACH);
		return Math.min(1, g) * (1 - SkyColors.smooth(k / (GLOW_END - 1)));
	}

	/** How thick the clouds are (0..1) at a yaw and height in degrees, moved {@code drift} degrees round. */
	static float cloud(float yawDeg, float elevDeg, float drift) {
		float band = SkyColors.smooth((elevDeg - CLOUD_LOW) / 2.5f)
				* (1 - SkyColors.smooth((elevDeg - CLOUD_HIGH) / (CLOUD_TOP - 1 - CLOUD_HIGH)));
		if (band <= 0) {
			return 0;
		}
		float u = yawDeg + drift;
		// Both layers repeat after exactly one turn, so the band joins up all the way round
		float n = 0.62f * SkyColors.noise(u / 15, elevDeg / 2.8f, 51, 24)
				+ 0.38f * SkyColors.noise(u / 9, elevDeg / 1.8f, 57, 40);
		return SkyColors.smooth((n - 0.5f) / 0.22f) * band;
	}

	/** Sky colour at a height in degrees (the horizon colour below it). */
	static int skyColor(float elevDeg) {
		return SkyColors.ramp(SKY_AT, SKY_RGB, elevDeg);
	}

	/**
	 * @param baseYaw Minecraft yaw the lyrics face; the moon sits to its left
	 * @param level 0..1, how much of the effect shows
	 * @param time seconds, sped up or slowed down by the sky speed; moves the clouds and twinkles the stars
	 * @param pixel the angle one screen pixel covers, in radians
	 */
	void draw(SkyCanvas c, float radius, float baseYaw, float level, double time, float pixel) {
		draw(c, radius, baseYaw, level, time, pixel, SkyView.ALL);
	}

	/** As above, leaving out the parts of the sky the camera {@code view} can't see. */
	void draw(SkyCanvas c, float radius, float baseYaw, float level, double time, float pixel, SkyView view) {
		float cos = (float) Math.cos(baseYaw * DEG), sin = (float) Math.sin(baseYaw * DEG);
		// Repainting the band costs about half a millisecond, so it waits until the clouds have visibly moved, is done
		// a few rows a frame instead of in one go, and is skipped while no cloud is on screen
		int part = repaint.advance((float) ((time * CLOUD_DRIFT) % 360), clouds.anyVisible(cos, sin, view));
		if (part != DriftRepaint.NONE) {
			drift = repaint.target();
			if (part == DriftRepaint.ALL) {
				repaintClouds(0, CLOUD_ROWS.length);
			} else {
				repaintClouds(part * CLOUD_ROWS.length / REPAINT_PARTS, (part + 1) * CLOUD_ROWS.length / REPAINT_PARTS);
			}
		}
		c.fadeBelowHorizon(HORIZON_FADE);
		DOME_MESH.draw(c, cos, sin, radius * DOME, level, view);
		GLOW_MESH.draw(c, cos, sin, radius * GLOW_SKY, level, view);
		clouds.draw(c, cos, sin, radius * CLOUDS, level, view);
		stars(c, radius * STARS, baseYaw, level, time, pixel, view);
		DISC_MESH.draw(c, cos, sin, radius * DISC, level, view);
		c.fadeBelowHorizon(0);
	}

	/** Small square stars, mixed into the sky colour behind them (so they stay opaque), twinkling. */
	private void stars(SkyCanvas c, float r, float baseYaw, float level, double time, float pixel, SkyView view) {
		float cos = (float) Math.cos(baseYaw * DEG), sin = (float) Math.sin(baseYaw * DEG);
		// In steps, so a moving field of view doesn't place every star again each frame
		pixel = KeptQuads.coarse(pixel);
		if (!KeptQuads.same(baseYaw, starsYaw) || !KeptQuads.same(pixel, starsPixel) || !KeptQuads.same(r, starsRadius)
				|| !KeptQuads.same(c.horizonFade(), starQuads.fade())) {
			placeStars(c, r, baseYaw, pixel);
		}
		for (int i = 0; i < STAR_COUNT; i++) {
			if (STAR_ALPHA[i] == 0 || !view.capVisibleTurned(STAR_X[i], STAR_Y[i], STAR_Z[i], cos, sin, STAR_REACH)) {
				continue;
			}
			float twinkle = 0.7f + 0.3f * (float) Math.sin(SkyClock.phase(time, 0.6 + 0.11 * (i % 9), i * 1.7f));
			starArgb[i] = SkyColors.argb(SkyColors.mix(STAR_SKY[i], STAR_RGB, STAR_ALPHA[i] * twinkle), level);
			starQuads.draw(c, i, starArgb);
		}
	}

	/**
	 * Places every star's square on the sky and keeps it: they stand still where the lyrics face, a few screen pixels
	 * across, so they only move when the direction, the size of a pixel (the field of view, the window) or the distance does.
	 */
	private void placeStars(SkyCanvas c, float r, float baseYaw, float pixel) {
		starQuads.begin(c.horizonFade());
		for (int i = 0; i < STAR_COUNT; i++) {
			float s = STAR_SIZE[i] * pixel;
			frame.aim(baseYaw + STAR_YAW[i], STAR_ELEV[i]);
			starQuads.at(frame, -s, -s, r, i);
			starQuads.at(frame, s, -s, r, i);
			starQuads.at(frame, s, s, r, i);
			starQuads.at(frame, -s, s, r, i);
		}
		// Only once every star is in, so a placing cut short by an error is done again next frame
		starsYaw = baseYaw;
		starsPixel = pixel;
		starsRadius = r;
	}
}
