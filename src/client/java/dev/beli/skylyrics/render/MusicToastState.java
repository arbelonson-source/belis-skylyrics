package dev.beli.skylyrics.render;

/**
 * Whether vanilla's "Now Playing" music toast is up (1.21.8 and later). The game keeps it in a field typed with a
 * package-private class, which a mixin accessor cannot name, so the toast tells us itself: it is drawn every frame it is
 * on screen ({@code NowPlayingToastMixin}), and it counts as showing while such a draw is recent.
 */
public final class MusicToastState {
	/** Longer than one frame even at a few frames a second, so a toast that is up never looks gone between two draws. */
	static final long WINDOW_NANOS = 500_000_000L;

	private static volatile long lastDraw;
	private static volatile boolean seen;

	private MusicToastState() {
	}

	/** Called each time the toast is drawn. */
	public static void drawn() {
		lastDraw = System.nanoTime();
		seen = true;
	}

	public static boolean showing() {
		return showing(seen, lastDraw, System.nanoTime());
	}

	static boolean showing(boolean seen, long lastDrawNanos, long nowNanos) {
		return seen && nowNanos - lastDrawNanos <= WINDOW_NANOS;
	}
}
