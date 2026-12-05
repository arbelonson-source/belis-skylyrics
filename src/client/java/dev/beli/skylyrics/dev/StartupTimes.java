package dev.beli.skylyrics.dev;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.LongSupplier;

import org.slf4j.Logger;

/**
 * Dev only: how long each of SkyLyrics' own start steps took, logged once as "Test hook: startup &lt;step&gt; &lt;ms&gt;" lines
 * (and "startup total"). Off (every call returns at once, nothing is read or logged) unless the test hook is switched on,
 * so a player's game does nothing different. The clock is passed in so the arithmetic can be tested.
 */
public final class StartupTimes {
	private final boolean on;
	private final LongSupplier clock;
	private final long begin;
	private long last;
	private final List<String> names = new ArrayList<>();
	private final List<Long> nanos = new ArrayList<>();

	StartupTimes(boolean on, LongSupplier clock) {
		this.on = on;
		this.clock = clock;
		this.begin = on ? clock.getAsLong() : 0;
		this.last = begin;
	}

	/** Starts timing now; a no-op object unless the test hook is on. */
	public static StartupTimes begin() {
		return new StartupTimes(TestHookSwitch.enabled(), System::nanoTime);
	}

	/** The step that began after the last call (or after begin) has ended. */
	public void step(String name) {
		if (!on) {
			return;
		}
		long now = clock.getAsLong();
		names.add(name);
		nanos.add(now - last);
		last = now;
	}

	/** One "startup &lt;step&gt; &lt;ms&gt;" line per step, then "startup total &lt;ms&gt;" (the sum from begin to the last step). */
	List<String> lines() {
		List<String> out = new ArrayList<>();
		for (int i = 0; i < names.size(); i++) {
			out.add(String.format(Locale.ROOT, "startup %s %.1f", names.get(i), nanos.get(i) / 1_000_000.0));
		}
		if (on) {
			out.add(String.format(Locale.ROOT, "startup total %.1f", (last - begin) / 1_000_000.0));
		}
		return out;
	}

	/** Logs the lines, and how long the game had been running when the first step began. */
	public void report(Logger log) {
		if (!on) {
			return;
		}
		long sinceJvm = System.currentTimeMillis() - java.lang.management.ManagementFactory.getRuntimeMXBean().getStartTime();
		long inMod = (last - begin) / 1_000_000;
		log.info("Test hook: startup game-running-before-the-mod {} ms", Math.max(0, sinceJvm - inMod));
		for (String line : lines()) {
			log.info("Test hook: {}", line);
		}
	}
}
