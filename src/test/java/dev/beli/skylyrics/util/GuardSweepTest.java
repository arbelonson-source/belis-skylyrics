package dev.beli.skylyrics.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

/** Gaps a mutation sweep found in Guard: the count log, a clock that starts below zero, a sink that fails, the answer of test(). */
class GuardSweepTest {
	private static final long S = 1_000_000_000L;
	private final AtomicLong now = new AtomicLong(0);
	private final List<String> log = new ArrayList<>();
	private final Guard guard = new Guard(now::get, new Guard.Sink() {
		public void first(String what, Throwable error) {
			log.add("first " + what);
		}

		public void count(String what, int errors) {
			log.add("count " + what + " " + errors);
		}
	});

	private void fail(String what) {
		guard.attempt(what, () -> {
			throw new IllegalStateException("x");
		});
	}

	@Test
	void aClockBelowZeroDoesNotMuteAnEntryPointThatNeverFailed() {
		// System.nanoTime() may start anywhere, negative included
		AtomicLong clock = new AtomicLong(-100 * S);
		Guard g = new Guard(clock::get, new Guard.Sink() {
			public void first(String what, Throwable error) {
			}

			public void count(String what, int errors) {
			}
		});
		AtomicInteger runs = new AtomicInteger();
		assertTrue(g.attempt("hud", runs::incrementAndGet));
		assertEquals(1, runs.get());
	}

	@Test
	void eachMinuteReportsOnlyTheErrorsSinceTheLastReport() {
		fail("hud"); // t=0, logged in full
		for (int i = 1; i <= 3; i++) {
			now.set(i * 6 * S);
			fail("hud"); // unreported 1..3 (the mute is 5 s)
		}
		now.set(61 * S);
		fail("hud"); // 4 unreported, a minute since the first: count 4
		assertEquals(List.of("first hud", "count hud 4"), log);
		now.set(67 * S);
		fail("hud");
		now.set(73 * S);
		fail("hud");
		assertEquals(List.of("first hud", "count hud 4"), log, "not again until another minute has gone");
		now.set(122 * S);
		fail("hud");
		assertEquals(List.of("first hud", "count hud 4", "count hud 3"), log, "only the 3 since the last report");
	}

	@Test
	void anErrorInsideTheSinkIsSwallowedButAnOutOfMemoryGoesThrough() {
		Guard noisy = new Guard(now::get, new Guard.Sink() {
			public void first(String what, Throwable error) {
				throw new IllegalStateException("log failed");
			}

			public void count(String what, int errors) {
			}
		});
		assertFalse(noisy.attempt("a", () -> {
			throw new IllegalStateException("x");
		}));
		Guard dying = new Guard(now::get, new Guard.Sink() {
			public void first(String what, Throwable error) {
				throw new OutOfMemoryError("sink");
			}

			public void count(String what, int errors) {
			}
		});
		assertThrows(OutOfMemoryError.class, () -> dying.attempt("a", () -> {
			throw new IllegalStateException("x");
		}));
	}

	@Test
	void aBodyThatIsOutOfMemoryIsNotSwallowedButAStackOverflowIs() {
		assertThrows(OutOfMemoryError.class, () -> guard.attempt("a", () -> {
			throw new OutOfMemoryError();
		}));
		assertThrows(InternalError.class, () -> guard.attempt("b", () -> {
			throw new InternalError();
		}));
		assertFalse(guard.attempt("c", () -> {
			throw new StackOverflowError();
		}));
		assertFalse(guard.attempt("d", () -> {
			throw new AssertionError("x");
		}));
		assertFalse(guard.attempt("e", () -> {
			throw new NoSuchMethodError("x");
		}));
	}

	@Test
	void testGivesTheBodysAnswerAndFalseWhenItThrewOrWasMuted() {
		assertTrue(Guard.test("sweep-true", () -> true));
		assertFalse(Guard.test("sweep-false", () -> false));
		assertFalse(Guard.test("sweep-throws", () -> {
			throw new IllegalStateException("x");
		}));
		assertFalse(Guard.test("sweep-throws", () -> true), "muted for a few seconds after it threw");
	}

	@Test
	void entryPointsAreMutedOnlyBySelf() {
		fail("one");
		AtomicInteger runs = new AtomicInteger();
		assertTrue(guard.attempt("two", runs::incrementAndGet));
		assertFalse(guard.attempt("one", runs::incrementAndGet));
		assertEquals(1, runs.get());
	}

	@Test
	void theTraceInTheLogHasNoSecretsOrHomeFolder() {
		Throwable e = new IllegalStateException("bad code=abcdefgh12345 at /home/someone/x");
		String text = Guard.scrubbedTrace(e);
		assertFalse(text.contains("abcdefgh12345"), text);
		assertFalse(text.contains("/home/someone"), text);
		assertTrue(text.contains("IllegalStateException"));
	}

	@Test
	void aSecondFailureOfTheSameEntryPointIsNotLoggedInFull() {
		fail("k");
		now.set(6 * S);
		fail("k");
		assertEquals(List.of("first k"), log);
	}
}
