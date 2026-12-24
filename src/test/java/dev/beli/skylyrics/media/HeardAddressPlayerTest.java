package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.Tr;

/**
 * A Recently heard song keeps the address of an earlier time when it is heard again without one; that address must stay
 * with the player that gave it. Heard in Spotify ("spotify:track:…") and later on a player that sends no address (KDE
 * Connect showing the phone, a player without xesam:url), the song was kept as Spotify's address in that other player,
 * which can't open it: "Play" did nothing, though Spotify could have played it.
 */
class HeardAddressPlayerTest {
	@TempDir
	Path dir;

	/** Linux players that run and what each says it opens; a player not listed is not running. */
	private static final class Players implements HeardLibrary.Opener {
		final Map<String, List<String>> running;
		final List<String> opened = new ArrayList<>();

		Players(Map<String, List<String>> running) {
			this.running = running;
		}

		@Override
		public boolean available() {
			return true;
		}

		@Override
		public @Nullable List<String> schemes(String player) {
			return running.get(player);
		}

		@Override
		public boolean open(String player, String uri) {
			opened.add(player + " " + uri);
			return true;
		}
	}

	private static String play(HeardLibrary heard, String title) {
		LibraryItem item = heard.liked(0).join().items().stream().filter(i -> i.title().equals(title)).findFirst().orElseThrow();
		return heard.play(item, List.of()).join();
	}

	@Test
	void aSongHeardAgainWithoutAnAddressStillStartsWhereItsAddressCameFrom() {
		Players players = new Players(Map.of("spotify", List.of("spotify"), "kdeconnect", List.of()));
		HeardLibrary heard = new HeardLibrary(dir.resolve("heard.json"), () -> true, players);
		try {
			heard.record(new Track("Paper Lantern", "Moss & Copper", "Under the Oaks", 200_000, "", "spotify", "spotify:track:0paperlantern"),
					"Spotify");
			heard.record(new Track("Paper Lantern", "Moss & Copper", "Under the Oaks", 200_000, "", "kdeconnect", ""), "KDE Connect");
			assertEquals("", play(heard, "Paper Lantern"));
			assertEquals(List.of("spotify spotify:track:0paperlantern"), players.opened);
		} finally {
			heard.flush();
		}
	}

	/** Spotify closed since: the song names the player that can play it, not the one it was heard on last. */
	@Test
	void aClosedPlayerIsTheOneTheAddressCameFrom() {
		Players players = new Players(Map.of("kdeconnect", List.of()));
		HeardLibrary heard = new HeardLibrary(dir.resolve("heard.json"), () -> true, players);
		try {
			heard.record(new Track("Paper Lantern", "Moss & Copper", "", 200_000, "", "spotify", "spotify:track:0paperlantern"), "Spotify");
			heard.record(new Track("Paper Lantern", "Moss & Copper", "", 200_000, "", "kdeconnect", ""), "KDE Connect");
			assertEquals(Tr.t("%s isn't open, so it can't play this", "Spotify"), play(heard, "Paper Lantern"));
		} finally {
			heard.flush();
		}
	}

	/** Heard again with an address of its own, on another player: that player and its address, as before. */
	@Test
	void aNewAddressGoesWithItsOwnPlayer() {
		Players players = new Players(Map.of("spotify", List.of("spotify"), "vlc", List.of("file")));
		HeardLibrary heard = new HeardLibrary(dir.resolve("heard.json"), () -> true, players);
		try {
			heard.record(new Track("Paper Lantern", "Moss & Copper", "", 200_000, "", "spotify", "spotify:track:0paperlantern"), "Spotify");
			heard.record(new Track("Paper Lantern", "Moss & Copper", "", 200_000, "", "vlc", "file:///music/lantern.flac"), "VLC");
			assertEquals("", play(heard, "Paper Lantern"));
			assertEquals(List.of("vlc file:///music/lantern.flac"), players.opened);
		} finally {
			heard.flush();
		}
	}
}
