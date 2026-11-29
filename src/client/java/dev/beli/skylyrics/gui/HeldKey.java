package dev.beli.skylyrics.gui;

/**
 * The key that last pressed something on the settings once and is still down: one of their own buttons (Reset all,
 * Preview), a switch, a button or Play on a row, or Enter and Esc in the search box. The game hands a screen a held key's
 * repeats as more presses (that is how a held Backspace keeps deleting), so Enter held on Reset all asked to be pressed
 * again and, from the computer's repeat delay on, reset every setting by itself; held on Preview it showed and hid the
 * preview over and over; held on a switch it flipped it on and off.
 */
final class HeldKey {
	private static final int NONE = Integer.MIN_VALUE;
	private int held = NONE;
	private long shownAt;

	/**
	 * Whether a press of {@code key} is a repeat of the held key that last pressed a button. A press of any other key ends
	 * that: the computer repeats only the last key pressed.
	 */
	boolean isRepeat(int key) {
		if (key == held) {
			return true;
		}
		held = NONE;
		return false;
	}

	/** {@code key} just pressed a button: its repeats press nothing until it is let go. */
	void hold(int key) {
		held = key;
	}

	/** {@code key} was let go. */
	void released(int key) {
		if (key == held) {
			held = NONE;
		}
	}

	/**
	 * The screen was last put up at {@code shownAt} (its System.nanoTime). Shown again since a key was held, after a
	 * button put another screen in front, that one got the key's release: nothing counts as held from before, or the
	 * first press back would do nothing.
	 */
	void shownAt(long shownAt) {
		if (shownAt != this.shownAt) {
			this.shownAt = shownAt;
			held = NONE;
		}
	}
}
