package dev.beli.skylyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;

import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.util.Guard;

class GuardTest {
	private final AtomicLong now = new AtomicLong(1_000_000_000L);
	private final List<String> log = new ArrayList<>();
	private final Guard guard = new Guard(now::get, new Guard.Sink() {
		@Override
		public void first(String what, Throwable error) {
			log.add("first " + what + " " + error.getMessage());
		}

		@Override
		public void count(String what, int errors) {
			log.add("count " + what + " " + errors);
		}
	});

	private static void boom() {
		throw new IllegalStateException("boom");
	}

	@Test
	void aThrowMutesForFiveSecondsThenRunsAgain() {
		AtomicInteger runs = new AtomicInteger();
		assertFalse(guard.attempt("hud", () -> {
			runs.incrementAndGet();
			boom();
		}));
		assertEquals(1, runs.get());
		now.addAndGet(Guard.MUTE_NANOS - 1);
		assertFalse(guard.attempt("hud", runs::incrementAndGet));
		assertEquals(1, runs.get(), "still muted");
		now.addAndGet(1);
		assertTrue(guard.attempt("hud", runs::incrementAndGet));
		assertEquals(2, runs.get());
	}

	@Test
	void onlyTheFirstErrorIsLoggedInFullThenACountEachMinute() {
		// a throw every 5 s: the first is logged in full, the next eleven are silent
		for (int i = 0; i < 12; i++) {
			guard.attempt("hud", GuardTest::boom);
			now.addAndGet(Guard.MUTE_NANOS);
		}
		assertEquals(List.of("first hud boom"), log);
		// the 13th throw comes a full minute after the first: one count of the 12 errors since the first
		guard.attempt("hud", GuardTest::boom);
		assertEquals(List.of("first hud boom", "count hud 12"), log);
	}

	@Test
	void entryPointsAreMutedSeparately() {
		guard.attempt("a", GuardTest::boom);
		AtomicInteger ran = new AtomicInteger();
		assertTrue(guard.attempt("b", ran::incrementAndGet));
		assertEquals(1, ran.get());
	}

	@Test
	void linkErrorsAreCaughtAndMute() {
		AtomicInteger runs = new AtomicInteger();
		assertFalse(guard.attempt("x", () -> {
			runs.incrementAndGet();
			throw new NoSuchMethodError("gone in this version");
		}));
		assertFalse(guard.attempt("x", runs::incrementAndGet));
		assertEquals(1, runs.get(), "muted after the link error");
		assertEquals(List.of("first x gone in this version"), log);
	}

	@Test
	void theJvmsFatalErrorsAreLetThroughToTheGame() {
		// Minecraft has its own out-of-memory handling; swallowing one here would hide it
		assertThrows(OutOfMemoryError.class, () -> guard.attempt("x", () -> {
			throw new OutOfMemoryError();
		}));
		assertThrows(InternalError.class, () -> guard.attempt("x", () -> {
			throw new InternalError();
		}));
		assertEquals(List.of(), log, "nothing is logged or muted for them");
		AtomicInteger ran = new AtomicInteger();
		assertTrue(guard.attempt("x", ran::incrementAndGet), "the feature is not muted by it");
	}

	@Test
	void everyOtherThrowableIsCaught() {
		// A runaway recursion has unwound by the time it reaches the entry point; an assertion or a checked exception
		// sneaked out of a lambda is just as much a bug in one feature, not a reason to end the game
		assertFalse(guard.attempt("a", () -> {
			throw new StackOverflowError();
		}));
		assertFalse(guard.attempt("b", () -> {
			throw new AssertionError("bad state");
		}));
		assertFalse(guard.attempt("c", () -> sneaky(new java.io.IOException("disk"))));
		assertEquals(3, log.size(), log.toString());
	}

	@SuppressWarnings("unchecked")
	private static <T extends Throwable> void sneaky(Throwable t) throws T {
		throw (T) t;
	}

	@Test
	void aFeatureThatThrowsEveryFrameLogsOnceAndTheOthersKeepRunning() {
		// The game calls three features every frame; the middle one is broken. Nothing escapes, one log line, the others run
		int[] runs = new int[3];
		for (int frame = 0; frame < 5_000; frame++) {
			guard.attempt("hud", () -> runs[0]++);
			guard.attempt("sky", () -> {
				runs[1]++;
				boom();
			});
			guard.attempt("hat", () -> runs[2]++);
			now.addAndGet(1_000_000L); // a frame is a millisecond: 5 s in all, just short of the retry
		}
		assertEquals(5_000, runs[0], "the others run every frame");
		assertEquals(5_000, runs[2], "the others run every frame");
		assertEquals(1, runs[1], "the broken feature is off after its first failure");
		assertEquals(List.of("first sky boom"), log, "exactly one log line");
		// and it comes back after its pause, still without another line
		now.addAndGet(Guard.MUTE_NANOS);
		assertTrue(guard.attempt("sky", () -> runs[1]++));
		assertEquals(2, runs[1]);
		assertEquals(1, log.size());
	}

	@Test
	void theGameWideGuardWritesOneErrorLineForAFeatureThatKeepsThrowing() {
		try (LogCapture capture = new LogCapture()) {
			int[] ok = {0};
			for (int frame = 0; frame < 2_000; frame++) {
				Guard.run("fault-injection feature", GuardTest::boom);
				Guard.run("fault-injection neighbour", () -> ok[0]++);
				assertFalse(Guard.test("fault-injection answer", () -> {
					throw new IllegalStateException("answering");
				}));
			}
			assertEquals(2_000, ok[0]);
			List<String> errors = capture.lines().stream().filter(l -> l.startsWith("ERROR")).toList();
			assertEquals(2, errors.size(), "one per broken feature, not one per frame: " + errors);
			assertTrue(errors.stream().anyMatch(l -> l.contains("fault-injection feature") && l.contains("boom")), errors.toString());
			assertTrue(errors.stream().anyMatch(l -> l.contains("fault-injection answer")), errors.toString());
		}
	}

	@Test
	void aBrokenLoggerCannotThrow() {
		Guard loud = new Guard(now::get, new Guard.Sink() {
			@Override
			public void first(String what, Throwable error) {
				throw new IllegalArgumentException("log broke");
			}

			@Override
			public void count(String what, int errors) {
			}
		});
		assertFalse(loud.attempt("x", GuardTest::boom));
	}

	@Test
	void aBodyGivenTwoValuesGetsThemAndKeepsTheSameRules() {
		// The sky's and the hat's shapes the game draws later run this way: logged once, then muted for five seconds
		List<String> got = new ArrayList<>();
		BiConsumer<String, Integer> body = (s, n) -> got.add(s + n);
		BiConsumer<String, Integer> broken = (s, n) -> boom();
		assertTrue(guard.attempt("sky", body, "a", 1));
		assertFalse(guard.attempt("sky", broken, "b", 2));
		now.addAndGet(Guard.MUTE_NANOS - 1);
		assertFalse(guard.attempt("sky", body, "c", 3));
		assertEquals(List.of("a1"), got, "still muted");
		now.addAndGet(1);
		assertFalse(guard.attempt("sky", broken, "d", 4));
		now.addAndGet(Guard.MUTE_NANOS);
		assertTrue(guard.attempt("sky", body, "e", 5));
		assertEquals(List.of("a1", "e5"), got);
		assertEquals(List.of("first sky boom"), log, "only the first error in full");
	}

	@Test
	void aBodyGivenTwoValuesMakesNoObjectPerCall() {
		// A body kept from frame to frame, as the sky keeps its layers: running it must not make anything each frame
		int[] sum = {0};
		BiConsumer<int[], Integer> body = (s, n) -> s[0] += n;
		Integer one = 1;
		ThreadMXBean mx = (ThreadMXBean) ManagementFactory.getThreadMXBean();
		long id = Thread.currentThread().getId();
		for (int i = 0; i < 200_000; i++) {
			guard.attempt("frame", body, sum, one);
		}
		long before = mx.getThreadAllocatedBytes(id);
		for (int i = 0; i < 10_000; i++) {
			guard.attempt("frame", body, sum, one);
		}
		long used = mx.getThreadAllocatedBytes(id) - before;
		assertEquals(210_000, sum[0]);
		assertTrue(used < 50_000, "allocated " + used + " bytes for 10000 calls");
	}

	private static final java.util.function.BooleanSupplier YES = () -> true;

	// red while Guard.test wraps the answer in a new array and lambda on every call (the crosshair asks every frame)
	@Test
	void anAnsweringBodyMakesNoObjectPerCall() {
		ThreadMXBean mx = (ThreadMXBean) ManagementFactory.getThreadMXBean();
		long id = Thread.currentThread().getId();
		int yes = 0;
		for (int i = 0; i < 200_000; i++) {
			yes += Guard.test("allocation answer", YES) ? 1 : 0;
		}
		long before = mx.getThreadAllocatedBytes(id);
		for (int i = 0; i < 10_000; i++) {
			yes += Guard.test("allocation answer", YES) ? 1 : 0;
		}
		long used = mx.getThreadAllocatedBytes(id) - before;
		assertEquals(210_000, yes);
		assertTrue(used < 50_000, "allocated " + used + " bytes for 10000 calls");
	}

	// red while every call takes one lock shared by all entry points: a muted feature reading the clock on the render
	// thread held up every other feature on every other thread
	@Test
	void aMutedFeatureCheckingItsPauseHoldsUpNoOtherFeature() throws Exception {
		java.util.concurrent.CountDownLatch entered = new java.util.concurrent.CountDownLatch(1);
		java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
		Thread[] slow = new Thread[1];
		Guard shared = new Guard(() -> {
			if (Thread.currentThread() == slow[0]) {
				entered.countDown();
				try {
					release.await(10, java.util.concurrent.TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}
			return now.get();
		}, new Guard.Sink() {
			@Override
			public void first(String what, Throwable error) {
			}

			@Override
			public void count(String what, int errors) {
			}
		});
		assertFalse(shared.attempt("muted", GuardTest::boom));
		slow[0] = new Thread(() -> shared.attempt("muted", () -> {
		}));
		java.util.concurrent.ExecutorService other = java.util.concurrent.Executors.newSingleThreadExecutor();
		try {
			slow[0].start();
			assertTrue(entered.await(10, java.util.concurrent.TimeUnit.SECONDS));
			AtomicInteger ran = new AtomicInteger();
			java.util.concurrent.Future<Boolean> done = other.submit(() -> shared.attempt("other", ran::incrementAndGet));
			boolean finished;
			try {
				finished = done.get(2, java.util.concurrent.TimeUnit.SECONDS);
			} catch (java.util.concurrent.TimeoutException e) {
				finished = false;
			}
			assertTrue(finished, "the other feature waited for the muted one's clock");
			assertEquals(1, ran.get());
		} finally {
			release.countDown();
			slow[0].join(10_000);
			other.shutdownNow();
		}
	}

	// red if the first error's trace reaches the game log with the player's home folder or a token in an exception message
	@Test
	void theLoggedTraceHidesHomeFolderAndTokens() {
		String home = System.getProperty("user.home");
		Exception e = new RuntimeException("can't read " + home + "/.minecraft/x.json?refresh_token=AQ_made_up_code",
				new java.io.IOException("Bearer BQD_made_up_token_123"));
		String text = Guard.scrubbedTrace(e);
		assertFalse(text.contains(home), text);
		assertFalse(text.contains("made_up"), text);
		assertTrue(text.contains("RuntimeException") && text.contains("Caused by") && text.contains("theLoggedTraceHidesHomeFolderAndTokens"), text);
	}
}
