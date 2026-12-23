package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/**
 * With a shader pack the World layout's letters are projected onto the HUD, three points per run of letters (a few hundred
 * a frame): projecting into a kept vector must give the same point as before and make nothing new.
 */
class ScreenLayerProjectTest {
	@Test
	void projectingIntoAKeptVectorGivesTheSamePoint() {
		Vector3f out = new Vector3f(9, 9, 9);
		for (float x = -1; x <= 1; x += 0.25f) {
			for (float y = -1; y <= 1; y += 0.5f) {
				Vector3f offset = new Vector3f(x, y, -2);
				Vector3f want = ScreenLayer.project(offset, 640, 360);
				boolean seen = ScreenLayer.project(offset, 640, 360, out);
				assertEquals(want != null, seen);
				if (want != null) {
					assertEquals(want, out);
				}
			}
		}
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
