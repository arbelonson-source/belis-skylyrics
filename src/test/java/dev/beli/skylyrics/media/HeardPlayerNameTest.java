package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.Tr;

/**
 * Every Chromium-based browser is "chromium" to the Linux reader (and Firefox's forks "firefox"), so a song heard in Brave
 * was kept as heard in "chromium", and the song library said "Chrome isn't open". A heard song also keeps the name the
 * Now playing line gave its player; a list written before that (no such name) still names its players as before.
 */
class HeardPlayerNameTest {
	@TempDir
	Path dir;

	/** A Linux player that is not running: it can't say what it opens, so nothing can be started in it. */
	private static final HeardLibrary.Opener CLOSED = new HeardLibrary.Opener() {
		@Override
		public boolean available() {
			return true;
		}

		@Override
		public List<String> schemes(String player) {
			return null;
		}

		@Override
		public boolean open(String player, String uri) {
			return false;
		}
	};

	private static String said(HeardLibrary heard, String title) {
		LibraryItem item = heard.liked(0).join().items().stream().filter(i -> i.title().equals(title)).findFirst().orElseThrow();
		return heard.play(item, List.of()).join();
	}

	private static String closed(String player) {
		return Tr.t("%s isn't open, so it can't play this", player);
	}

	@Test
	void aSongHeardInABrowserNamesThatBrowser() throws Exception {
		Files.writeString(dir.resolve("heard.json"), """
				{"songs":[{"title":"Lantern Hours","artist":"Moss & Copper","album":"","lengthMs":200000,"cover":"",\
				"uri":"https://www.youtube.com/watch?v=0lantern","player":"chromium","playerName":"Brave"},\
				{"title":"Beacon Hum","artist":"Lumen Drift","album":"","lengthMs":200000,"cover":"",\
				"uri":"https://www.youtube.com/watch?v=0beacon","player":"firefox","playerName":"LibreWolf"}]}""");
		HeardLibrary heard = new HeardLibrary(dir.resolve("heard.json"), () -> true, CLOSED);
		try {
			assertEquals(closed("Brave"), said(heard, "Lantern Hours"));
			assertEquals(closed("LibreWolf"), said(heard, "Beacon Hum"));
		} finally {
			heard.flush();
		}
	}

	/** A list from before the player's name was kept (0.8.0 and the like): its players are named from their ids. */
	@Test
	void aListFromAnOlderVersionStillNamesItsPlayers() throws Exception {
		Files.writeString(dir.resolve("heard.json"), """
				{"songs":[{"title":"Lantern Hours","artist":"Moss & Copper","album":"Under the Oaks","lengthMs":200000,"cover":"",\
				"uri":"https://www.youtube.com/watch?v=0lantern","player":"chromium"},\
				{"title":"Beacon Hum","artist":"Lumen Drift","album":"Signals","lengthMs":200000,"cover":"",\
				"uri":"file:///music/beacon.mp3","player":"vlc"}]}""");
		HeardLibrary heard = new HeardLibrary(dir.resolve("heard.json"), () -> true, CLOSED);
		try {
			assertEquals(closed("Chrome"), said(heard, "Lantern Hours"));
			assertEquals(closed("VLC"), said(heard, "Beacon Hum"));
		} finally {
			heard.flush();
		}
	}

	@Test
	void theNameTheNowPlayingLineGaveIsKeptWithTheSong() throws Exception {
		Path file = dir.resolve("heard.json");
		HeardLibrary heard = new HeardLibrary(file, () -> true, CLOSED);
		heard.record(new Track("Lantern Hours", "Moss & Copper", "", 200_000, "", "chromium", "https://www.youtube.com/watch?v=0lantern"), "Brave");
		heard.record(new Track("Beacon Hum", "Lumen Drift", "", 200_000, "", "chromium", "https://www.youtube.com/watch?v=0beacon"));
		heard.flush();
		assertEquals(closed("Brave"), said(heard, "Lantern Hours"));
		assertEquals(closed("Chrome"), said(heard, "Beacon Hum"), "no name given: named from the id, as before");
		String json = Files.readString(file);
		// What older versions read is all still there, the name beside it
		assertTrue(json.contains("\"player\":\"chromium\"") && json.contains("\"playerName\":\"Brave\""), json);
		assertEquals(1, json.split("playerName", -1).length - 1, "only a song with a name gets one: " + json);

		// Read back after a restart
		HeardLibrary again = new HeardLibrary(file, () -> true, CLOSED);
		assertEquals(closed("Brave"), said(again, "Lantern Hours"));
		// Heard again with no name, in the same player: the name it had stays; in another browser: that one's name
		again.record(new Track("Lantern Hours", "Moss & Copper", "", 200_000, "", "chromium", ""), "");
		assertEquals(closed("Brave"), said(again, "Lantern Hours"));
		again.record(new Track("Lantern Hours", "Moss & Copper", "", 200_000, "", "chromium", ""), "Edge");
		assertEquals(closed("Edge"), said(again, "Lantern Hours"));
		again.record(new Track("Lantern Hours", "Moss & Copper", "", 200_000, "", "vlc", "file:///music/lantern.mp3"), "");
		assertEquals(closed("VLC"), said(again, "Lantern Hours"), "another player with no name: not the browser's");
		again.flush();
		heard.flush();
	}

	/** The name kept is the tracker's for the song it tells of: set before it tells (what the game hands to record). */
	@Test
	void theTrackerNamesTheNewSongsPlayerBeforeItTellsOfIt() throws Exception {
		java.util.concurrent.atomic.AtomicReference<Track> playing = new java.util.concurrent.atomic.AtomicReference<>(
				new Track("Lantern Hours", "Moss & Copper", "", 200_000, "", "chromium"));
		java.util.concurrent.atomic.AtomicReference<String> name = new java.util.concurrent.atomic.AtomicReference<>("Brave");
		MediaSource source = new MediaSource() {
			@Override
			public Snapshot poll() {
				return new Snapshot(playing.get(), 1000, true, System.nanoTime());
			}

			@Override
			public void playPause() {
			}

			@Override
			public void next() {
			}

			@Override
			public void previous() {
			}

			@Override
			public String displayName() {
				return name.get();
			}

			@Override
			public void close() {
			}
		};
		MediaTracker tracker = new MediaTracker(source, () -> false);
		java.util.concurrent.BlockingQueue<String> told = new java.util.concurrent.LinkedBlockingQueue<>();
		tracker.onTrackChange(t -> told.add(t.title() + " in " + tracker.sourceName()));
		try {
			tracker.refresh();
			assertEquals("Lantern Hours in Brave", told.poll(30, java.util.concurrent.TimeUnit.SECONDS));
			playing.set(new Track("Beacon Hum", "Lumen Drift", "", 200_000, "", "firefox"));
			name.set("LibreWolf");
			tracker.refresh();
			assertEquals("Beacon Hum in LibreWolf", told.poll(30, java.util.concurrent.TimeUnit.SECONDS));
		} finally {
			tracker.shutdown();
		}
	}
}
