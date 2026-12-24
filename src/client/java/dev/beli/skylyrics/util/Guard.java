package dev.beli.skylyrics.util;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A safety net for the places the game calls into the mod every frame or tick. One unexpected RuntimeException
 * there would crash the whole game, so it is caught instead: the first one is logged with its stack trace, later
 * ones only as a count once a minute, and that entry point sits out the next few seconds before it runs again.
 * Every Throwable is caught (exceptions, link errors from a method or class missing in one Minecraft version, a stack
 * overflow from a runaway recursion, an AssertionError) except the JVM's own fatal ones, see {@link #isFatal}.
 */
public final class Guard {
	/** How long an entry point stays off after it threw. */
	public static final long MUTE_NANOS = 5_000_000_000L;
	/** How often the count of repeated errors is logged. */
	public static final long COUNT_EVERY_NANOS = 60_000_000_000L;

	/** Where the messages go; the test swaps it. */
	public interface Sink {
		void first(String what, Throwable error);

		void count(String what, int errors);
	}

	/**
	 * One entry point. The check before each call reads only the two volatile fields, without a lock: Guard is called from
	 * more than one thread, and a feature waiting out its mute (it reads the clock) must not hold up the others. The
	 * logging fields are kept under the state's own lock.
	 */
	private static final class State {
		/** When the mute after the last error ends; read only once {@link #failed} is set. */
		volatile long mutedUntil;
		/** Set (after {@link #mutedUntil}) by the first error; a feature that never threw reads no clock at all. */
		volatile boolean failed;
		boolean logged;
		long lastLog;
		int unreported;
	}

	private static final Logger LOG = LoggerFactory.getLogger("SkyLyrics");
	private static final Guard SHARED = new Guard(System::nanoTime, new Sink() {
		@Override
		public void first(String what, Throwable error) {
			LOG.error(firstMessage(what, error));
		}

		@Override
		public void count(String what, int errors) {
			LOG.error("{} more error(s) in {} in the last minute", errors, what);
		}
	});

	private static volatile java.util.function.Supplier<String> context = () -> "";

	/** Sets where the tag on the first error line comes from (see {@link ErrorContext}); read when the error happens, so a changed layout shows. */
	public static void setContext(java.util.function.Supplier<String> tag) {
		context = tag == null ? () -> "" : tag;
	}

	/** The tag as it reads now, "" if none is set or it fails. */
	public static String contextTag() {
		try {
			String tag = context.get();
			return tag == null ? "" : tag;
		} catch (Throwable t) {
			return "";
		}
	}

	/** The first error of a feature as logged in full: its tag, what failed, and the scrubbed stack trace. */
	public static String firstMessage(String what, Throwable error) {
		String tag = contextTag(); // never throws: the tag must not be what fails
		return (tag.isEmpty() ? "" : tag + " ") + "Error in " + what
				+ "; its drawing pauses for a few seconds (later ones are only counted)\n" + scrubbedTrace(error);
	}

	/** The error with its stack trace and causes as text for the log, minus the player's home folder, tokens and sign-in codes. */
	public static String scrubbedTrace(Throwable error) {
		java.io.StringWriter text = new java.io.StringWriter();
		error.printStackTrace(new java.io.PrintWriter(text));
		return LogText.scrub(text.toString());
	}

	/** Runs a plain body through the two-value {@link #attempt}. */
	private static final BiConsumer<Runnable, Object> RUN = (body, unused) -> body.run();

	private final LongSupplier clock;
	private final Sink sink;
	private final Map<String, State> states = new ConcurrentHashMap<>();

	public Guard(LongSupplier clock, Sink sink) {
		this.clock = clock;
		this.sink = sink;
	}

	/**
	 * Entry points the test hook's {@code skipdraw on} turns off, to time a frame without SkyLyrics' drawing; null in a
	 * player's game (only the test hook sets it), so a guarded call reads one null field and runs as before.
	 */
	private static volatile java.util.Set<String> skipForTest;

	/** Sets the entry points that are skipped as if muted (null: none). For the test hook only. */
	public static void skipForTest(java.util.Set<String> names) {
		skipForTest = names == null ? null : java.util.Set.copyOf(names);
	}

	/** The entry points skipped for a test right now, null when none. */
	public static java.util.Set<String> skippedForTest() {
		return skipForTest;
	}

	private static boolean skipped(String what) {
		java.util.Set<String> skip = skipForTest;
		return skip != null && skip.contains(what);
	}

	/** Runs {@code body} unless this entry point is muted; anything it throws (but a fatal error) is logged and mutes it. */
	public static void run(String what, Runnable body) {
		if (skipped(what)) {
			return;
		}
		SHARED.attempt(what, body);
	}

	/**
	 * Like {@link #run}, handing {@code body} two values: a body kept from frame to frame (made once, not written as a
	 * lambda where it runs) with its values passed here makes no new object per call.
	 */
	public static <A, B> void run(String what, BiConsumer<A, B> body, A a, B b) {
		if (skipped(what)) {
			return;
		}
		SHARED.attempt(what, body, a, b);
	}

	/** Like {@link #run}, for a body that answers; false when it threw, was muted or is skipped for a test. */
	public static boolean test(String what, BooleanSupplier body) {
		if (skipped(what)) {
			return false;
		}
		return SHARED.answer(what, body);
	}

	/** True if the body ran without throwing. */
	public boolean attempt(String what, Runnable body) {
		return attempt(what, RUN, body, null);
	}

	/** {@link #attempt(String, Runnable)} for a body that takes two values. */
	public <A, B> boolean attempt(String what, BiConsumer<A, B> body, A a, B b) {
		State state = open(what);
		if (state == null) {
			return false;
		}
		try {
			body.accept(a, b);
			return true;
		} catch (Throwable e) {
			if (isFatal(e)) {
				throw e;
			}
			failed(what, state, e);
			return false;
		}
	}

	/** {@link #attempt(String, Runnable)} for a body that answers: its answer, false when it threw or was muted. */
	public boolean answer(String what, BooleanSupplier body) {
		State state = open(what);
		if (state == null) {
			return false;
		}
		try {
			return body.getAsBoolean();
		} catch (Throwable e) {
			if (isFatal(e)) {
				throw e;
			}
			failed(what, state, e);
			return false;
		}
	}

	/**
	 * The errors that are let through to the game: the JVM is out of memory or broken (OutOfMemoryError, InternalError,
	 * UnknownError). Minecraft has its own handling for running out of memory (it frees what it can and shows its error
	 * screen), and swallowing one here would hide it and leave the game running on a heap that fails again at the next
	 * allocation. A StackOverflowError is not fatal: by the time it reaches the entry point the stack has unwound, so that
	 * one feature is switched off and the rest goes on.
	 */
	public static boolean isFatal(Throwable e) {
		return e instanceof VirtualMachineError && !(e instanceof StackOverflowError);
	}

	/** The entry point's state, or null while it is muted. Takes no lock once the entry point is known. */
	private State open(String what) {
		State state = states.get(what);
		if (state == null) {
			state = states.computeIfAbsent(what, k -> new State());
		}
		if (state.failed && clock.getAsLong() - state.mutedUntil < 0) {
			return null;
		}
		return state;
	}

	private void failed(String what, State state, Throwable e) {
		long now = clock.getAsLong();
		boolean first = false;
		int count = 0;
		synchronized (state) {
			state.mutedUntil = now + MUTE_NANOS;
			state.failed = true;
			if (!state.logged) {
				state.logged = true;
				state.lastLog = now;
				first = true;
			} else {
				state.unreported++;
				if (now - state.lastLog >= COUNT_EVERY_NANOS) {
					count = state.unreported;
					state.unreported = 0;
					state.lastLog = now;
				}
			}
		}
		try {
			if (first) {
				sink.first(what, e);
			} else if (count > 0) {
				sink.count(what, count);
			}
		} catch (Throwable t) {
			if (isFatal(t)) {
				throw t;
			}
			// logging must never be what throws
		}
	}
}
