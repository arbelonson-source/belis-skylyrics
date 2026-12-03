package dev.beli.skylyrics.render;

/**
 * Whether vanilla's "Now Playing" music toast is up (1.21.8 and later). The game keeps it in a field typed with a
 * package-private class, which a mixin accessor cannot name, so the toast tells us itself: it is updated every frame it
 * exists ({@code NowPlayingToastMixin}), and it counts as showing while such an update is recent.
 */
public final class MusicToastState {
	/** Longer than a game tick, so a toast updated once per tick (or once per frame) never looks gone between two. */
	static final long WINDOW_NANOS = 500_000_000L;

	private static volatile long lastUpdate;
	private static volatile boolean seen;

	private MusicToastState() {
	}

	/** Called by the toast's update. */
	public static void updated() {
		lastUpdate = System.nanoTime();
		seen = true;
	}

	public static boolean showing() {
		return showing(seen, lastUpdate, System.nanoTime());
	}

	static boolean showing(boolean seen, long lastUpdateNanos, long nowNanos) {
		return seen && nowNanos - lastUpdateNanos <= WINDOW_NANOS;
	}
}
