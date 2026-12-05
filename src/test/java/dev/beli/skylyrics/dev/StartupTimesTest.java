package dev.beli.skylyrics.dev;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class StartupTimesTest {
	private static final long MS = 1_000_000L;

	@Test
	void eachStepIsTheTimeSinceTheOneBeforeAndTheTotalIsTheirSum() {
		AtomicLong now = new AtomicLong(5_000 * MS);
		StartupTimes t = new StartupTimes(true, now::get);
		now.addAndGet(12 * MS + MS / 2);
		t.step("config");
		now.addAndGet(60 * MS);
		t.step("tracker");
		assertEquals(List.of("startup config 12.5", "startup tracker 60.0", "startup total 72.5"), t.lines());
	}

	@Test
	void switchedOffItReadsNoClockAndSaysNothing() {
		StartupTimes t = new StartupTimes(false, () -> {
			throw new AssertionError("the clock was read");
		});
		t.step("config");
		assertTrue(t.lines().isEmpty());
	}
}
