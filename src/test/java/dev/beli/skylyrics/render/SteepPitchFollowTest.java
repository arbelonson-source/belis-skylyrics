package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.config.SkyLyricsConfig.Direction;
import dev.beli.skylyrics.config.SkyLyricsConfig.Layout;
import dev.beli.skylyrics.config.SkyLyricsConfig.Placement;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.client.Camera;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Floating lyrics (and the sparkles round them) looking steeply up or down. They sit half the Height above the
 * crosshair (at most 15 degrees) at ordinary pitches; looking nearly straight up they were pulled onto the crosshair and
 * at 90 degrees sat 5 below it, as their pitch was held within 85 degrees. Everything here is measured as you see it: in
 * degrees up and to the right of the crosshair on screen, and how far the text leans from upright.
 */
class SteepPitchFollowTest {
	private static final float DEG = (float) Math.PI / 180;

	@AfterEach
	void unlock() {
		ViewLock.release();
	}

	@Test
	void floatingLinesKeepTheirPlaceAboveTheCrosshairLookingStraightUp() throws Exception {
		SkyLyricsConfig cfg = floating(Layout.LINES, 22);
		float[] ordinary = settledLines(cfg, 30, -30);
		assertEquals(11, ordinary[0], 0.05f, "looking 30 up: half the Height above the crosshair");
		assertEquals(0, ordinary[1], 0.05f, "and right above it");
		assertEquals(0, ordinary[2], 0.05f, "upright");
		for (float pitch : new float[] {-60, -75, -80, -85, -89, -90}) {
			float[] steep = settledLines(cfg, 30, pitch);
			assertEquals(ordinary[0], steep[0], 0.05f, "looking " + -pitch + " up: as far above the crosshair as at 30");
			assertEquals(ordinary[1], steep[1], 0.05f, "looking " + -pitch + " up: not off to a side");
			assertEquals(ordinary[2], steep[2], 0.05f, "looking " + -pitch + " up: upright on screen, not leaning or upside down");
			assertTrue(steep[3] > 0, "looking " + -pitch + " up: reading left to right, not mirrored");
		}
	}

	@Test
	void floatingLinesBelowTheCrosshairStayBelowItLookingStraightDown() throws Exception {
		// Height -10: the lines float 5 degrees below where you look
		SkyLyricsConfig cfg = floating(Layout.LINES, -10);
		float[] ordinary = settledLines(cfg, -50, 30);
		assertEquals(-5, ordinary[0], 0.05f, "looking 30 down: 5 below the crosshair");
		for (float pitch : new float[] {60, 80, 85, 89, 90}) {
			float[] steep = settledLines(cfg, -50, pitch);
			assertEquals(ordinary[0], steep[0], 0.05f, "looking " + pitch + " down: still 5 below the crosshair");
			assertEquals(ordinary[1], steep[1], 0.05f, "looking " + pitch + " down: not off to a side");
			assertEquals(ordinary[2], steep[2], 0.05f, "looking " + pitch + " down: upright on screen");
		}
		// The usual Height looking straight down was never held back, and still isn't
		float[] usual = settledLines(floating(Layout.LINES, 22), 0, 90);
		assertEquals(11, usual[0], 0.05f, "Height 22 looking straight down: 11 above the crosshair");
	}

	/** The sparkles gather round the floating lyrics: their middle must go where the lines go, or the two split apart. */
	@Test
	void theSparklesStayRoundFloatingLinesLookingStraightUp() throws Exception {
		SkyLyricsConfig cfg = floating(Layout.LINES, 22);
		LyricsRenderer lyrics = new LyricsRenderer(null, null, null);
		SkyEffects sky = new SkyEffects(lyrics, null, null, null);
		// Every frame on the way up and round, not only once settled
		for (float pitch = -20; pitch >= -90; pitch -= 1) {
			Camera camera = looking(40, pitch);
			step(lyrics, cfg, camera);
			step(sky, cfg, camera);
			sameAnchor(lyrics, sky, "on the way up at " + pitch);
		}
		for (float yaw = 40; yaw <= 220; yaw += 4) {
			Camera camera = looking(yaw, -90);
			step(lyrics, cfg, camera);
			step(sky, cfg, camera);
			sameAnchor(lyrics, sky, "turning round looking straight up, at " + yaw);
		}
		for (int frame = 0; frame < 200; frame++) {
			Camera camera = looking(220, -90);
			step(lyrics, cfg, camera);
			step(sky, cfg, camera);
		}
		float[] middle = onScreen(220, -90, sphere((float) get(sky, "anchorYaw"), (float) get(sky, "anchorPitch")), null);
		assertEquals(11, middle[0], 0.05f, "the sparkles' middle sits where the lines do, 11 above the crosshair");
		assertEquals(0, middle[1], 0.05f, "and right above it");
	}

	@Test
	void aNewFloatingArcLineComesAboveTheCrosshairLookingStraightUp() throws Exception {
		SkyLyricsConfig cfg = floating(Layout.ARC, 22);
		float[] ordinary = aimedArc(cfg, 30, -30, 0, 6.5f);
		assertEquals(6.5f, ordinary[0], 0.05f, "looking 30 up: 6.5 above the crosshair");
		for (float pitch : new float[] {-75, -80, -85, -89, -90}) {
			float[] steep = aimedArc(cfg, 30, pitch, 0, 6.5f);
			assertEquals(ordinary[0], steep[0], 0.05f, "looking " + -pitch + " up: as far above the crosshair as at 30");
			assertEquals(ordinary[1], steep[1], 0.05f, "looking " + -pitch + " up: not off to a side");
			assertEquals(ordinary[2], steep[2], 0.05f, "looking " + -pitch + " up: upright");
		}
		// A line put to one side still comes above the crosshair, near it, and readable (it leans a little the way the
		// side's turn does looking up, as it already did at any pitch in between)
		for (float side : new float[] {-6, 6}) {
			float[] up = aimedArc(cfg, 30, -90, side, 8);
			assertTrue(up[0] > 7.5f && up[0] < 8.5f, "a line " + side + " to the side looking straight up is 8 above: " + up[0]);
			assertTrue(Math.abs(up[1]) < 1, "and less than a degree to the side: " + up[1]);
			assertTrue(Math.abs(up[2]) < 7, "and leans no more than its side turn: " + up[2]);
			assertTrue(up[3] > 0, "reading left to right");
		}
		// In the sky with Follow, a new line is aimed where you look the same way
		cfg.placement = Placement.SKY;
		cfg.direction = Direction.FOLLOW;
		assertEquals(6.5f, aimedArc(cfg, 30, -90, 0, 6.5f)[0], 0.05f, "Arc in the sky, Follow: 6.5 above the crosshair");
	}

	/** The ordinary range is untouched: the same pitch as before for every Height wherever the old limit didn't reach. */
	@Test
	void ordinaryPitchesAreUnchanged() throws Exception {
		for (float height : new float[] {-10, 0, 10, 22, 30, 50, 80}) {
			for (float pitch = -70; pitch <= 70; pitch += 2.5f) {
				float before = Math.max(-85, Math.min(85, pitch - Math.min(height, 30) * 0.5f));
				assertEquals(before, LyricsRenderer.followPitch(true, pitch, height), 1e-4f, "Lines at " + pitch + ", Height " + height);
				assertEquals(-height, LyricsRenderer.followPitch(false, pitch, height), 1e-4f, "in the sky the Height alone");
			}
		}
		SkyLyricsConfig cfg = floating(Layout.ARC, 22);
		for (float pitch = -70; pitch <= 70; pitch += 2.5f) {
			for (float side : new float[] {-6, 0, 6}) {
				Object anchor = arcAnchor(side, 7);
				aim(anchor, cfg, looking(30, pitch), null, false);
				assertEquals(30 + side, (float) get(anchor, "yaw"), 1e-4f, "Arc yaw at " + pitch);
				assertEquals(Math.max(-85, Math.min(85, pitch - 7)), (float) get(anchor, "pitch"), 1e-4f, "Arc pitch at " + pitch);
			}
		}
	}

	/**
	 * Tilting up through the old limit and on to straight up, wobbling the mouse there and turning right round: the
	 * lines glide (no frame jumps them across the screen), never flip over, and a wobble barely moves them.
	 */
	@Test
	void lookingUpAndTurningRoundStraightUpNeverFlipsOrJumps() throws Exception {
		SkyLyricsConfig cfg = floating(Layout.LINES, 22);
		LyricsRenderer lyrics = new LyricsRenderer(null, null, null);
		float yaw = 0;
		float pitch = -40;
		float[] last = null;
		for (int frame = 0; frame < 900; frame++) {
			if (frame >= 100 && frame < 200) {
				pitch = -40 - 0.5f * (frame - 99); // up through 74, where the old limit began, to straight up
			} else if (frame >= 300 && frame < 400) {
				yaw = frame % 2 == 0 ? 2 : -2; // a wobbling mouse
			} else if (frame >= 400 && frame < 520) {
				yaw = -2 + 3 * (frame - 399); // turning right round, still straight up
			} else if (frame >= 600 && frame < 780) {
				pitch = -90 + 0.5f * (frame - 599); // and back down to the horizon
			}
			step(lyrics, cfg, looking(yaw, pitch));
			float[] now = onScreen(yaw, pitch, lyrics);
			if (frame < 100) {
				continue; // settling in from where a fresh anchor starts (the Height in the sky)
			}
			if (last != null) {
				float moved = (float) Math.hypot(now[0] - last[0], now[1] - last[1]);
				assertTrue(moved < 1.5f, "frame " + frame + ": jumped " + moved + " degrees across the screen");
			}
			assertTrue(Math.abs(now[2]) < 20, "frame " + frame + ": leaning " + now[2] + " degrees (upside down is 180)");
			assertTrue(now[3] > 0, "frame " + frame + ": mirrored");
			if (frame >= 340 && frame < 400) {
				assertEquals(11, now[0], 0.6f, "frame " + frame + ": a wobble straight up keeps them above the crosshair");
				assertEquals(0, now[1], 0.6f, "frame " + frame + ": and barely sways them sideways");
			}
			last = now;
		}
	}

	private static SkyLyricsConfig floating(Layout layout, float height) {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.layout = layout;
		cfg.placement = Placement.FLOATING;
		cfg.direction = Direction.FOLLOW;
		cfg.height = height;
		cfg.viewLock = false;
		cfg.lazyFollow = false;
		ViewLock.release();
		return cfg;
	}

	/** The Lines layout after following a camera at {@code yaw}, {@code pitch} long enough to settle, as {@link #onScreen}. */
	private static float[] settledLines(SkyLyricsConfig cfg, float yaw, float pitch) throws Exception {
		LyricsRenderer lyrics = new LyricsRenderer(null, null, null);
		for (int frame = 0; frame < 200; frame++) {
			step(lyrics, cfg, looking(yaw, pitch));
		}
		return onScreen(yaw, pitch, lyrics);
	}

	/** A new Arc line {@code side} degrees round and {@code up} above where a camera at {@code yaw}, {@code pitch} looks, as {@link #onScreen}. */
	private static float[] aimedArc(SkyLyricsConfig cfg, float yaw, float pitch, float side, float up) throws Exception {
		Object anchor = arcAnchor(side, up);
		aim(anchor, cfg, looking(yaw, pitch), null, false);
		Object spot = spot((float) get(anchor, "yaw"), (float) get(anchor, "pitch"));
		return onScreen(yaw, pitch, (Vector3f) call(spot, "offset"), (Quaternionf) call(spot, "orientation"));
	}

	private static float[] onScreen(float yaw, float pitch, LyricsRenderer lyrics) throws Exception {
		Object spot = spot((float) get(lyrics, "anchorYaw"), (float) get(lyrics, "anchorPitch"));
		return onScreen(yaw, pitch, (Vector3f) call(spot, "offset"), (Quaternionf) call(spot, "orientation"));
	}

	/**
	 * Where {@code offset} (from the eye) shows to a camera at {@code yaw}, {@code pitch} (the game's degrees: yaw 0
	 * faces south, pitch -90 looks straight up): {degrees above the crosshair, degrees right of it, degrees the text drawn
	 * with {@code orientation} leans clockwise from upright, how far its letters run to the right (positive reads left
	 * to right)}. The camera's look, up and right are worked out here from the angles alone, as the game does.
	 */
	private static float[] onScreen(float yaw, float pitch, Vector3f offset, Quaternionf orientation) {
		Vector3f look = direction(yaw, pitch);
		Vector3f up = direction(yaw, pitch - 90);
		Vector3f right = new Vector3f(look).cross(up);
		Vector3f d = new Vector3f(offset).normalize();
		float above = (float) Math.toDegrees(Math.atan2(d.dot(up), d.dot(look)));
		float aside = (float) Math.toDegrees(Math.atan2(d.dot(right), d.dot(look)));
		if (orientation == null) {
			return new float[] {above, aside};
		}
		Vector3f textUp = orientation.transform(new Vector3f(0, 1, 0));
		Vector3f textRight = orientation.transform(new Vector3f(1, 0, 0));
		float lean = (float) Math.toDegrees(Math.atan2(textUp.dot(right), textUp.dot(up)));
		return new float[] {above, aside, lean, textRight.dot(right)};
	}

	/** The game's look direction for a yaw and pitch in degrees (as Vec3.directionFromRotation). */
	private static Vector3f direction(float yaw, float pitch) {
		float cp = (float) Math.cos(pitch * DEG);
		return new Vector3f((float) -Math.sin(yaw * DEG) * cp, (float) -Math.sin(pitch * DEG), (float) Math.cos(yaw * DEG) * cp);
	}

	/** The sky effects' spot for their anchor, on their sphere: yaw from the north, elevation above the horizon (see SkyEffects.basis). */
	private static Vector3f sphere(float anchorYaw, float anchorPitch) {
		float yaw = (anchorYaw + 180) * DEG, elev = -anchorPitch * DEG;
		float ce = (float) Math.cos(elev);
		return new Vector3f(ce * (float) Math.sin(yaw), (float) Math.sin(elev), -ce * (float) Math.cos(yaw));
	}

	private static void sameAnchor(LyricsRenderer lyrics, SkyEffects sky, String when) throws Exception {
		assertEquals((float) get(lyrics, "anchorYaw"), (float) get(sky, "anchorYaw"), 1e-3f, "yaw " + when);
		assertEquals((float) get(lyrics, "anchorPitch"), (float) get(sky, "anchorPitch"), 1e-3f, "pitch " + when);
	}

	private static Camera looking(float yaw, float pitch) {
		return new Camera() {
			{
				setRotation(yaw, pitch);
			}
		};
	}

	private static void step(Object anchors, SkyLyricsConfig cfg, Camera camera) throws Exception {
		Method update = anchors.getClass().getDeclaredMethod("updateAnchor", SkyLyricsConfig.class, Camera.class, float.class);
		update.setAccessible(true);
		update.invoke(anchors, cfg, camera, 0.05f);
	}

	private static Object arcAnchor(float side, float up) throws Exception {
		Class<?> type = Class.forName("dev.beli.skylyrics.render.LyricsRenderer$ArcAnchor");
		Constructor<?> make = type.getDeclaredConstructor();
		make.setAccessible(true);
		Object anchor = make.newInstance();
		set(anchor, "side", side);
		set(anchor, "up", up);
		return anchor;
	}

	private static void aim(Object anchor, SkyLyricsConfig cfg, Camera camera, float[] lock, boolean fixed) throws Exception {
		for (Method m : LyricsRenderer.class.getDeclaredMethods()) {
			if (m.getName().equals("aim")) {
				m.setAccessible(true);
				m.invoke(null, anchor, cfg, camera, lock, fixed);
				return;
			}
		}
		throw new AssertionError("no aim method");
	}

	private static Object spot(float yaw, float pitch) throws Exception {
		for (Method m : LyricsRenderer.class.getDeclaredMethods()) {
			if (m.getName().equals("spot") && m.getParameterCount() == 4) {
				m.setAccessible(true);
				return m.invoke(null, yaw, pitch, 40f, null);
			}
		}
		throw new AssertionError("no spot method");
	}

	private static Object call(Object o, String name) throws Exception {
		Method m = o.getClass().getDeclaredMethod(name);
		m.setAccessible(true);
		return m.invoke(o);
	}

	private static Object get(Object o, String name) throws Exception {
		Field f = o.getClass().getDeclaredField(name);
		f.setAccessible(true);
		return f.get(o);
	}

	private static void set(Object o, String name, Object v) throws Exception {
		Field f = o.getClass().getDeclaredField(name);
		f.setAccessible(true);
		f.set(o, v);
	}
}
