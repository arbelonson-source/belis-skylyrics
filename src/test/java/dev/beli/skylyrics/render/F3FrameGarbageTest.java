package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.management.ManagementFactory;

import com.sun.management.ThreadMXBean;
import org.junit.jupiter.api.Test;

/**
 * F3's line boxes, which the bar and the Record card look at every frame: a steady frame builds no new array for them,
 * and they are what they were.
 */
class F3FrameGarbageTest {
	private static final long MS = 1_000_000L;
	private static final float[][] FPS = {{1, 1, 60, 10}, {1, 10, 80, 19}}, SPECS = {{400, 1, 478, 10}};
	private static Object seen;

	private static long bytes(Runnable r) {
		for (int i = 0; i < 200_000; i++) {
			r.run();
		}
		ThreadMXBean mx = (ThreadMXBean) ManagementFactory.getThreadMXBean();
		long id = Thread.currentThread().getId();
		long before = mx.getThreadAllocatedBytes(id);
		for (int i = 0; i < 10_000; i++) {
			r.run();
		}
		return mx.getThreadAllocatedBytes(id) - before;
	}

	@Test
	void f3sLinesArePutTogetherOnlyWhenTheyChange() {
		long now = 5_000 * MS;
		DebugText.record(FPS, true, now - 16 * MS);
		DebugText.record(SPECS, false, now - 16 * MS);
		DebugText.record(FPS, true, now);
		DebugText.record(SPECS, false, now);
		float[][] both = DebugText.recent(now + MS);
		assertArrayEquals(new float[][] {FPS[0], FPS[1], SPECS[0]}, both);
		long used = bytes(() -> seen = DebugText.recent(now + MS));
		System.out.println("F3 lines bytes per 10000 looks: " + used);
		assertTrue(used < 100_000, "allocated " + used + " bytes for 10000 looks at F3's lines");

		// The right column changes: both are put together again
		float[][] more = {{400, 1, 478, 10}, {420, 10, 478, 19}};
		DebugText.record(more, false, now + 2 * MS);
		assertArrayEquals(new float[][] {FPS[0], FPS[1], more[0], more[1]}, DebugText.recent(now + 3 * MS));
		// Only the left column is drawn now
		DebugText.record(FPS, true, now + 400 * MS);
		DebugText.record(FPS, true, now + 416 * MS);
		assertArrayEquals(FPS, DebugText.recent(now + 417 * MS));
		assertEquals(2, DebugText.recent(now + 417 * MS).length);
	}
}
