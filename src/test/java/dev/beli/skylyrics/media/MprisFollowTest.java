package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

/**
 * Which Linux player is followed as players come and go (closed and started again under a new bus name), play at the same
 * time, and are named in the settings. Fakes only: no real player or session bus is asked.
 */
class MprisFollowTest {
	private static final String PREFIX = "org.mpris.MediaPlayer2.";
	private static final String FIREFOX_42 = PREFIX + "firefox.instance_1_42";
	private static final String FIREFOX_77 = PREFIX + "firefox.instance_1_77";
	private static final String SPOTIFY = PREFIX + "spotify";
	private static final String MPV = PREFIX + "mpv";

	/** The players on the bus, and what each says. */
	private static final class Bus implements MprisSource.Reader {
		final AtomicReference<List<String>> names = new AtomicReference<>(List.of());
		/** Bus name to "playing" (true) or "paused" (false); a name that isn't here has no song. */
		final Map<String, Boolean> songs = new ConcurrentHashMap<>();

		@Override
		public List<String> names() {
			return names.get();
		}

		@Override
		public MprisSource.Reading read(String busName) {
			Boolean playing = songs.get(busName);
			if (playing == null) {
				return null;
			}
			String player = MprisSource.playerId(busName);
			return new MprisSource.Reading(busName, new Track("Song of " + player, "Made Up Band", "", 200_000, "", player), 5000, playing, "/id");
		}
	}

	/** Polls until a song shows (the first polls may only start the reader threads). */
	private static Snapshot pollSong(MprisSource source) throws Exception {
		Snapshot s = source.poll();
		long giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
		while (s.track().isNone() && System.nanoTime() < giveUp) {
			Thread.sleep(20);
			s = source.poll();
		}
		return s;
	}

	private static MprisSource source(Bus bus, String preferred) {
		return new MprisSource(() -> preferred, bus);
	}

	// (a) a player that closes and comes back under another bus name

	@Test
	void aPlayerRestartedUnderANewInstanceNameIsFollowedAgain() throws Exception {
		Bus bus = new Bus();
		MprisSource source = source(bus, "");
		try {
			bus.names.set(List.of(FIREFOX_42));
			bus.songs.put(FIREFOX_42, true);
			assertEquals("Song of firefox", pollSong(source).track().title());

			bus.names.set(List.of()); // closed
			bus.songs.clear();
			assertTrue(source.poll().track().isNone(), "no stale song once the player left the bus");
			assertTrue(source.poll().track().isNone());

			bus.names.set(List.of(FIREFOX_77)); // started again, new suffix
			bus.songs.put(FIREFOX_77, true);
			Snapshot back = pollSong(source);
			assertEquals("Song of firefox", back.track().title());
			assertTrue(back.playing());
		} finally {
			source.close();
		}
	}

	/** The song bar of the tracker: a closed player's song goes after the grace, comes back with the restarted player. */
	@Test
	void theTrackerDropsAClosedPlayersSongAndTakesTheRestartedOne() throws Exception {
		Bus bus = new Bus();
		MprisSource source = source(bus, "");
		MediaTracker tracker = new MediaTracker(source, () -> false);
		tracker.start(20);
		try {
			bus.names.set(List.of(FIREFOX_42));
			bus.songs.put(FIREFOX_42, true);
			waitFor(() -> !tracker.track().isNone(), "the song");
			assertEquals("Song of firefox", tracker.track().title());

			bus.names.set(List.of());
			bus.songs.clear();
			waitFor(() -> tracker.track().isNone(), "the song to leave after the player closed");

			bus.names.set(List.of(FIREFOX_77));
			bus.songs.put(FIREFOX_77, true);
			waitFor(() -> !tracker.track().isNone(), "the song of the restarted player");
			assertEquals("Song of firefox", tracker.track().title());
		} finally {
			tracker.shutdown();
		}
	}

	private static void waitFor(java.util.function.BooleanSupplier done, String what) throws InterruptedException {
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
		while (!done.getAsBoolean()) {
			assertTrue(System.nanoTime() < until, "timed out waiting for " + what);
			Thread.sleep(10);
		}
	}

	// (b) two players playing at once

	@Test
	void twoPlayersPlayingAtOnceAreNotSwappedWhenTheBusListsThemInAnotherOrder() throws Exception {
		Bus bus = new Bus();
		MprisSource source = source(bus, "");
		try {
			bus.songs.put(SPOTIFY, true);
			bus.songs.put(MPV, true);
			bus.names.set(List.of(SPOTIFY, MPV));
			String first = pollSong(source).track().title();
			for (int i = 0; i < 6; i++) {
				bus.names.set(i % 2 == 0 ? List.of(MPV, SPOTIFY) : List.of(SPOTIFY, MPV));
				assertEquals(first, source.poll().track().title(), "poll " + i);
			}
		} finally {
			source.close();
		}
	}

	@Test
	void theFollowedPlayerThatPausesHandsOverOnceAndDoesNotTakeBack() throws Exception {
		Bus bus = new Bus();
		MprisSource source = source(bus, "");
		try {
			bus.songs.put(SPOTIFY, true);
			bus.songs.put(MPV, true);
			bus.names.set(List.of(SPOTIFY, MPV));
			assertEquals("Song of spotify", pollSong(source).track().title());
			bus.songs.put(SPOTIFY, false);
			assertEquals("Song of mpv", source.poll().track().title());
			bus.songs.put(SPOTIFY, true); // plays again: mpv stays, nothing flips back
			for (int i = 0; i < 4; i++) {
				assertEquals("Song of mpv", source.poll().track().title(), "poll " + i);
			}
		} finally {
			source.close();
		}
	}

	// (c) the player named in the settings

	@Test
	void aSavedPlayerNameFindsTheRestartedPlayerAfterARestartOfTheGame() throws Exception {
		Bus bus = new Bus();
		bus.songs.put(SPOTIFY, true);
		bus.songs.put(FIREFOX_77, true); // the game starts anew: no player was followed yet
		bus.names.set(List.of(SPOTIFY, FIREFOX_77));
		MprisSource source = source(bus, "firefox");
		try {
			assertEquals("Song of firefox", pollSong(source).track().title());
		} finally {
			source.close();
		}
	}

	@Test
	void aSavedBusNameWithAnOldInstanceSuffixStillFindsTheNewInstance() throws Exception {
		// what `playerctl -l` prints, as a player would paste it into the settings file
		for (String saved : List.of("firefox.instance_1_42", "org.mpris.MediaPlayer2.firefox.instance_1_42", "Firefox.instance_1_42")) {
			Bus bus = new Bus();
			bus.songs.put(SPOTIFY, true);
			bus.songs.put(FIREFOX_77, true);
			bus.names.set(List.of(SPOTIFY, FIREFOX_77));
			MprisSource source = source(bus, saved);
			try {
				assertEquals("Song of firefox", pollSong(source).track().title(), "saved as " + saved);
			} finally {
				source.close();
			}
		}
	}

	// (e) nothing a player or the bus does stops the reading for good

	@Test
	void aReaderThatThrowsAnErrorForAWhileDoesNotStopTheReadingForGood() throws Exception {
		Bus real = new Bus();
		real.songs.put(MPV, true);
		real.names.set(List.of(MPV));
		java.util.concurrent.atomic.AtomicInteger failing = new java.util.concurrent.atomic.AtomicInteger(3);
		MprisSource source = new MprisSource(() -> "", new MprisSource.Reader() {
			@Override
			public List<String> names() throws Exception {
				if (failing.getAndDecrement() > 0) {
					throw new NoClassDefFoundError("org/freedesktop/dbus/Whatever"); // a library failing, not an Exception
				}
				return real.names();
			}

			@Override
			public MprisSource.Reading read(String busName) throws Exception {
				return real.read(busName);
			}
		});
		MediaTracker tracker = new MediaTracker(source, () -> false);
		List<Track> songs = new CopyOnWriteArrayList<>();
		tracker.onTrackChange(songs::add);
		tracker.start(20);
		try {
			long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
			while (songs.isEmpty() && System.nanoTime() < until) {
				Thread.sleep(10);
			}
			assertEquals("Song of mpv", songs.isEmpty() ? "" : songs.getFirst().title());
		} finally {
			tracker.shutdown();
		}
	}
}
