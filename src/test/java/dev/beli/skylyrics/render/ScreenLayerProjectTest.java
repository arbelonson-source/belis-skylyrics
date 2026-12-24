package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/**
 * With a shader pack the World layout's letters are projected onto the HUD, three points per run of letters (a few hundred
 * a frame): a point lands where the camera sees it (nothing behind the camera), and projecting into a kept vector must give
 * the same point as before and make nothing new.
 */
class ScreenLayerProjectTest {
	private static final float FOV = 70, ASPECT = 16 / 9f;

	/** Projects with a known camera (looking down -z, 70 degrees high, 640x360), then forgets it again. */
	private static void withCamera(Runnable test) throws ReflectiveOperationException {
		try {
			ScreenLayer.capture(new Matrix4f(), new Matrix4f().perspective((float) Math.toRadians(FOV), ASPECT, 0.05f, 100f));
			test.run();
		} finally {
			Field captured = ScreenLayer.class.getDeclaredField("captured");
			captured.setAccessible(true);
			captured.setBoolean(null, false);
		}
	}

	@Test
	void aPointInFrontLandsWhereTheCameraSeesIt() throws ReflectiveOperationException {
		withCamera(() -> {
			double cot = 1 / Math.tan(Math.toRadians(FOV) / 2);
			// x, y, distance in front: straight ahead, right, up, left and down, nearer and further
			float[][] points = {{0, 0, 2}, {1, 0, 2}, {0, 0.5f, 2}, {-0.75f, -0.25f, 4}, {0.3f, -0.2f, 1}};
			for (float[] p : points) {
				Vector3f got = ScreenLayer.project(new Vector3f(p[0], p[1], -p[2]), 640, 360);
				assertNotNull(got, "in front of the camera: " + java.util.Arrays.toString(p));
				double x = 320 + 320 * cot / ASPECT * p[0] / p[2];
				double y = 180 - 180 * cot * p[1] / p[2];
				double perBlock = 180 * cot / p[2];
				assertEquals(x, got.x, 1e-3, "x of " + java.util.Arrays.toString(p));
				assertEquals(y, got.y, 1e-3, "y of " + java.util.Arrays.toString(p));
				assertEquals(perBlock, got.z, 1e-3, "pixels per block of " + java.util.Arrays.toString(p));
			}
			Vector3f centre = ScreenLayer.project(new Vector3f(0, 0, -2), 640, 360);
			assertEquals(320, centre.x, 1e-3);
			assertEquals(180, centre.y, 1e-3);
		});
	}

	@Test
	void aPointBehindTheCameraIsNotDrawn() throws ReflectiveOperationException {
		withCamera(() -> {
			Vector3f out = new Vector3f(9, 9, 9);
			for (float[] p : new float[][] {{0, 0, 2}, {1, 0.5f, 0.5f}, {-0.3f, 0.2f, 10}, {0, 0, 0}}) {
				Vector3f offset = new Vector3f(p[0], p[1], p[2]);
				assertNull(ScreenLayer.project(offset, 640, 360), "behind the camera: " + java.util.Arrays.toString(p));
				assertFalse(ScreenLayer.project(offset, 640, 360, out));
				assertEquals(new Vector3f(9, 9, 9), out, "left as it was");
			}
		});
	}

	@Test
	void projectingIntoAKeptVectorGivesTheSamePoint() throws ReflectiveOperationException {
		withCamera(() -> {
			Vector3f out = new Vector3f(9, 9, 9);
			int onScreen = 0, points = 0;
			for (float x = -1; x <= 1; x += 0.25f) {
				for (float y = -1; y <= 1; y += 0.5f) {
					points++;
					Vector3f offset = new Vector3f(x, y, -2);
					Vector3f want = ScreenLayer.project(offset, 640, 360);
					boolean seen = ScreenLayer.project(offset, 640, 360, out);
					assertEquals(want != null, seen);
					if (want != null) {
						assertEquals(want, out);
						onScreen += want.x >= 0 && want.x <= 640 && want.y >= 0 && want.y <= 360 ? 1 : 0;
					}
				}
			}
			// The whole grid, 2 blocks ahead, is in a 70 degree view: none of it may be lost
			assertEquals(points, onScreen, "grid points on screen");
		});
	}

	// red while every projected point was a new Vector3f
	@Test
	void projectingIntoAKeptVectorMakesNoObject() {
		Vector3f offset = new Vector3f(0.3f, -0.2f, -2), out = new Vector3f();
		ThreadMXBean mx = (ThreadMXBean) ManagementFactory.getThreadMXBean();
		long id = Thread.currentThread().getId();
		int seen = 0;
		for (int i = 0; i < 200_000; i++) {
			seen += ScreenLayer.project(offset, 640 + (i & 1), 360, out) ? 1 : 0;
		}
		long before = mx.getThreadAllocatedBytes(id);
		for (int i = 0; i < 10_000; i++) {
			seen += ScreenLayer.project(offset, 640 + (i & 1), 360, out) ? 1 : 0;
		}
		long used = mx.getThreadAllocatedBytes(id) - before;
		assertEquals(210_000, seen);
		assertTrue(used < 50_000, "allocated " + used + " bytes for 10000 points");
		assertFalse(Float.isNaN(out.x));
	}
}
