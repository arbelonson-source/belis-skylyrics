package dev.beli.skylyrics.gui;

/**
 * Tells a key's own presses from the repeats the computer sends while it is held, which the game hands a screen as more
 * presses: a held Space would be a row of taps, and so would the Enter that opened the screen when it is held a moment
 * longer. Unlike {@link HeldKey} it doesn't wait for the key to be let go for ever: a press a second after the last one is
 * a new one, as no computer waits longer between repeats, and a controller mod may never say that its A was let go.
 */
final class TapKeys {
	static final long APART_NS = 1_000_000_000L;
	private static final int ANY = Integer.MIN_VALUE, NONE = Integer.MIN_VALUE + 1;
	/** The key that may still be held; {@link #ANY} for the one that opened the screen. */
	private int held = ANY;
	private long last;

	/** For a screen that opens at {@code nanos}. */
	TapKeys(long nanos) {
		last = nanos;
	}

	/** Whether this press of {@code key} is a repeat of one that is still held. */
	boolean repeat(int key, long nanos) {
		boolean repeat = (held == ANY || held == key) && nanos - last < APART_NS;
		if (!repeat) {
			held = key;
		}
		last = nanos;
		return repeat;
	}

	/** {@code key} was let go: its next press is a new one. */
	void released(int key) {
		if (held == key || held == ANY) {
			held = NONE;
		}
	}
}
