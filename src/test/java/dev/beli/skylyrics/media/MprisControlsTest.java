package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.freedesktop.dbus.types.Variant;
import org.junit.jupiter.api.Test;

/**
 * A Linux player says which of its controls work: CanSeek, CanGoNext and CanGoPrevious (a browser page with no
 * playlist, a live stream). The reader never read them, so the Now playing card offered a seek bar and skip buttons
 * that did nothing (the player ignores them, as the MPRIS rules allow, and only a debug log line was left).
 */
class MprisControlsTest {
	private static final String BUS = "org.mpris.MediaPlayer2.firefox.instance_1_23";

	private static Map<String, Variant<?>> properties(Map<String, Boolean> can) {
		Map<String, Variant<?>> meta = Map.of(
				"xesam:title", new Variant<>("A Made-Up Song"),
				"xesam:artist", new Variant<>(new String[] {"Made Up Band"}, "as"),
				"mpris:length", new Variant<>(200_000_000L),
				"mpris:trackid", new Variant<>(new org.freedesktop.dbus.DBusPath("/song/1")));
		Map<String, Variant<?>> all = new HashMap<>();
		all.put("PlaybackStatus", new Variant<>("Playing"));
		all.put("Position", new Variant<>(60_000_000L));
		all.put("Metadata", new Variant<>(meta, "a{sv}"));
		can.forEach((name, value) -> all.put(name, new Variant<>(value)));
		return all;
	}

	private static MprisSource.Reading reading(Map<String, Boolean> can) {
		return MprisSource.reading(BUS, properties(can), () -> 0L);
	}

	@Test
	void aPlayerThatCantSeekSaysSo() {
		MprisSource.Reading r = reading(Map.of("CanSeek", false, "CanGoNext", true, "CanGoPrevious", true));
		assertFalse(r.canSeek(), "CanSeek=false was not read");
		assertTrue(r.canGoNext());
		assertTrue(r.canGoPrevious());
	}

	@Test
	void nextAndPreviousAreReadOnTheirOwn() {
		MprisSource.Reading r = reading(Map.of("CanSeek", true, "CanGoNext", false, "CanGoPrevious", true));
		assertTrue(r.canSeek());
		assertFalse(r.canGoNext());
		assertTrue(r.canGoPrevious());
		r = reading(Map.of("CanGoPrevious", false));
		assertFalse(r.canGoPrevious());
		assertTrue(r.canGoNext());
	}

	@Test
	void aPlayerThatDoesntSayCanDoEverything() {
		// Not every player sends them (they were optional in old players): taken as working, as before
		MprisSource.Reading r = reading(Map.of());
		assertTrue(r.canSeek());
		assertTrue(r.canGoNext());
		assertTrue(r.canGoPrevious());
	}

	@Test
	void theKeptReadingKeepsWhatItCan() {
		MprisSource.Reading r = reading(Map.of("CanSeek", false, "CanGoNext", false, "CanGoPrevious", false));
		for (MprisSource.Reading kept : List.of(r.halted(), r.advancedBy(500))) {
			assertFalse(kept.canSeek());
			assertFalse(kept.canGoNext());
			assertFalse(kept.canGoPrevious());
		}
	}

	private static MprisSource source(Map<String, Boolean> can) {
		return new MprisSource(() -> "", new MprisSource.Reader() {
			@Override
			public List<String> names() {
				return List.of(BUS);
			}

			@Override
			public MprisSource.Reading read(String busName) {
				return MprisSource.reading(busName, properties(can), () -> 0L);
			}
		});
	}

	@Test
	void theFollowedPlayersControlsReachTheTracker() throws Exception {
		MprisSource source = source(Map.of("CanSeek", false, "CanGoNext", false, "CanGoPrevious", true));
		MediaTracker tracker = new MediaTracker(source, () -> false);
		try {
			long giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
			while (tracker.track().isNone() && System.nanoTime() < giveUp) {
				tracker.refresh();
				Thread.sleep(50);
			}
			assertEquals("A Made-Up Song", tracker.track().title());
			assertFalse(source.canSeek());
			assertFalse(tracker.canSeek(), "the card would offer a seek bar the player ignores");
			assertFalse(tracker.canGoNext());
			assertTrue(tracker.canGoPrevious());
		} finally {
			tracker.shutdown();
		}
	}

	/** In the game the Linux reader sits inside ChosenSource (Spotify Web or the computer's own player): it must pass them on. */
	@Test
	void theChosenSourcePassesThemOn(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
		MprisSource local = source(Map.of("CanSeek", false, "CanGoNext", false, "CanGoPrevious", false));
		ChosenSource chosen = new ChosenSource(local, new SpotifyWebSource(() -> "", dir.resolve("login.json")), () -> "");
		try {
			long giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
			while (chosen.poll().track().isNone() && System.nanoTime() < giveUp) {
				Thread.sleep(20);
			}
			assertFalse(chosen.canSeek(), "ChosenSource hid that the player can't seek");
			assertFalse(chosen.canGoNext());
			assertFalse(chosen.canGoPrevious());
		} finally {
			chosen.close();
		}
	}

	@Test
	void withNoPlayerFollowedNothingIsHeldBack() throws Exception {
		// The demo song or nothing at all: the buttons are as they always were
		MprisSource source = source(Map.of("CanSeek", false));
		MediaTracker demo = new MediaTracker(source, () -> true);
		try {
			assertTrue(demo.canSeek(), "the demo song can always seek");
			assertTrue(demo.canGoNext());
		} finally {
			demo.shutdown();
		}
		MprisSource none = new MprisSource(() -> "", new MprisSource.Reader() {
			@Override
			public List<String> names() {
				return List.of();
			}

			@Override
			public MprisSource.Reading read(String busName) {
				throw new AssertionError();
			}
		});
		try {
			none.poll();
			assertTrue(none.canSeek());
			assertTrue(none.canGoNext());
			assertTrue(none.canGoPrevious());
		} finally {
			none.close();
		}
	}
}
