package dev.beli.skylyrics;

/**
 * A fresh press of the Attack key in the world, which knocks a World word under the crosshair. The game attacks on the
 * key's clicks, not on whether it is down at a tick: a quick click (or any click at a low frame rate, when the press and
 * the release come in between the same two ticks) still swings the arm, though the key is never down when a tick looks.
 * So the clicks the game is about to attack with count too, once per press like the game's own swing.
 */
final class AttackPress {
	private final KeyPresses presses = new KeyPresses();
	private int clicks;

	/** As the game is about to attack (Fabric's pre-attack event): the Attack key's clicks it attacks with this tick. */
	void clicked(int clicks) {
		this.clicks += clicks;
	}

	/** Once per tick, after the game's own key handling: whether this tick brought a fresh press in the world. */
	boolean pressed(boolean inWorld, boolean down) {
		int c = clicks;
		clicks = 0; // a click the game didn't attack with in the world (a screen came up) is never kept for later
		return presses.fires(inWorld ? c : 0, inWorld && down);
	}
}
