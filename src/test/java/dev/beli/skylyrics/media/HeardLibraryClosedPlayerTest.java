package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.Tr;

/** What the song library says when a Recently heard song's player is closed. */
class HeardLibraryClosedPlayerTest {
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

	@Test
	void aClosedPlayerIsNamedAsTheNowPlayingLineNamesIt() {
		HeardLibrary heard = new HeardLibrary(dir.resolve("heard.json"), () -> true, CLOSED);
		try {
			// What MPRIS calls the players (their bus names without org.mpris.MediaPlayer2.), as the heard list keeps them
			heard.record(new Track("Lantern Hours", "Moss & Copper", "Under the Oaks", 200_000, "", "spotify", "spotify:track:0lantern"));
			heard.record(new Track("Beacon Hum", "Lumen Drift", "Signals", 200_000, "", "vlc", "file:///music/beacon.mp3"));
			heard.record(new Track("Moss Carpet", "Moss & Copper", "Under the Oaks", 200_000, "", "io.bassi.Amberol", "file:///music/moss.mp3"));
			// "spotify isn't open" and "io.bassi.Amberol isn't open" were the player's inside name, not the one the player knows
			assertEquals(Tr.t("%s isn't open, so it can't play this", "Spotify"), said(heard, "Lantern Hours"));
			assertEquals(Tr.t("%s isn't open, so it can't play this", "VLC"), said(heard, "Beacon Hum"));
			assertEquals(Tr.t("%s isn't open, so it can't play this", "Amberol"), said(heard, "Moss Carpet"));
		} finally {
			heard.flush();
		}
	}
}
