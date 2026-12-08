package dev.beli.skylyrics.dev;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class FrameStatsTest {
	private static final long MS = 1_000_000L;

	@Test
	void averageIsTheMeanOfTheFrames() {
		FrameStats stats = new FrameStats();
		stats.add(10 * MS);
		stats.add(20 * MS);
		stats.add(60 * MS);
		assertEquals(3, stats.count());
		assertEquals(30.0, stats.averageMs(), 1e-9);
	}

	@Test
	void percentileIsTheNearestRankNotTheMaximum() {
		FrameStats stats = new FrameStats();
		// 100 frames, added out of order: 1..100 ms. The 95th is the 95th smallest, 95 ms; the maximum is 100.
		for (int i = 100; i >= 1; i--) {
			stats.add(i * MS);
		}
		assertEquals(95.0, stats.percentile95Ms(), 1e-9);
		assertEquals(100.0, stats.maxMs(), 1e-9);
		assertEquals(50.5, stats.averageMs(), 1e-9);
	}

	@Test
	void percentileRoundsTheRankUp() {
		FrameStats stats = new FrameStats();
		for (int i = 1; i <= 21; i++) { // 0.95 * 21 = 19.95, so the 20th frame
			stats.add(i * MS);
		}
		assertEquals(20.0, stats.percentile95Ms(), 1e-9);
		FrameStats one = new FrameStats();
		one.add(7 * MS);
		assertEquals(7.0, one.percentile95Ms(), 1e-9);
	}

	@Test
	void growsPastItsFirstBuffer() {
		FrameStats stats = new FrameStats();
		for (int i = 0; i < 5000; i++) {
			stats.add(4 * MS);
		}
		assertEquals(5000, stats.count());
		assertEquals(4.0, stats.averageMs(), 1e-9);
		assertEquals(4.0, stats.percentile95Ms(), 1e-9);
	}

	@Test
	void noFramesGivesZeros() {
		FrameStats stats = new FrameStats();
		assertEquals("FRAMES label=none frames=0 avg_ms=0.00 p95_ms=0.00 max_ms=0.00", stats.line("none"));
	}

	@Test
	void theLineHasTheLabelAndTwoDecimalsWhateverTheLanguage() {
		java.util.Locale before = java.util.Locale.getDefault();
		java.util.Locale.setDefault(java.util.Locale.GERMANY);
		try {
			FrameStats stats = new FrameStats();
			stats.add(8_310_000L);
			stats.add(11_020_000L);
			assertEquals("FRAMES label=heavy frames=2 avg_ms=9.67 p95_ms=11.02 max_ms=11.02", stats.line("heavy"));
		} finally {
			java.util.Locale.setDefault(before);
		}
	}

	@Test
	void parsesLabelAndSeconds() {
		assertEquals(new FrameStats.Plan("heavy-1", 20), FrameStats.parse("heavy-1 20"));
		assertEquals(new FrameStats.Plan("a.b_c", 600), FrameStats.parse("  a.b_c   600 "));
	}

	@Test
	void rejectsBadArguments() {
		assertThrows(IllegalArgumentException.class, () -> FrameStats.parse(""));
		assertThrows(IllegalArgumentException.class, () -> FrameStats.parse("x"));
		assertThrows(IllegalArgumentException.class, () -> FrameStats.parse("x 0"));
		assertThrows(IllegalArgumentException.class, () -> FrameStats.parse("x 601"));
		assertThrows(IllegalArgumentException.class, () -> FrameStats.parse("x ten"));
		assertThrows(IllegalArgumentException.class, () -> FrameStats.parse("x 5 6"));
		assertThrows(IllegalArgumentException.class, () -> FrameStats.parse("a=b 5"));
		assertThrows(IllegalArgumentException.class, () -> FrameStats.parse("a/b 5"));
	}

	@Test
	void theMemoryLineIsOneLineAScriptCanWaitFor() {
		assertEquals("MEMORY label=start used_mb=412 max_mb=4096 mod_threads=7 threads=61",
				FrameStats.memoryLine("start", 412L * 1024 * 1024 + 5, 4096L * 1024 * 1024, 7, 61));
		assertThrows(IllegalArgumentException.class, () -> FrameStats.memoryLine("two words", 1, 1, 0, 0));
	}
}
