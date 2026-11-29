package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

/**
 * What real Windows players put in Windows' media controls that a tidy player doesn't: Spotify's ads. The helper is a
 * stand-in that answers with JSON as windows-media.ps1 does, so these run on every system.
 */
class WindowsMediaPlayerQuirksTest {
	private static JsonObject session(int index, String id, String title, String artist, String album, String status, long endMs) {
		JsonObject o = new JsonObject();
		o.addProperty("index", index);
		o.addProperty("id", id);
		o.addProperty("title", title);
		o.addProperty("artist", artist);
		o.addProperty("album", album);
		o.addProperty("status", status);
		o.addProperty("rate", 1.0);
		o.addProperty("positionMs", 5_000);
		o.addProperty("startMs", 0);
		o.addProperty("endMs", endMs);
		o.addProperty("updatedMs", 0);
		o.addProperty("cover", "");
		return o;
	}

	private static JsonObject reply(JsonObject... sessions) {
		JsonArray list = new JsonArray();
		for (JsonObject s : sessions) {
			list.add(s);
		}
		JsonObject o = new JsonObject();
		o.addProperty("ok", true);
		o.add("sessions", list);
		return o;
	}

	private static JsonObject spotifySong(String title) {
		return session(0, "Spotify.exe", title, "Made Up Band", "Made Up Album", "Playing", 200_000);
	}

	/** What the Spotify app puts in the media controls while it plays an ad: "Advertisement", no artist, no album. */
	private static JsonObject spotifyAd() {
		return session(0, "Spotify.exe", "Advertisement", "", "", "Playing", 30_000);
	}

	private static JsonObject vlcPaused() {
		return session(1, "vlc.exe", "VLC Song", "Other Band", "Other Album", "Paused", 180_000);
	}

	private static WindowsMediaSource source(AtomicReference<JsonObject> answer) {
		return new WindowsMediaSource(() -> "", Path.of("unused"), (script, covers) -> List.of("never-started"), 1000, 1000,
				() -> true, System::nanoTime, cmd -> answer.get());
	}

	/** One player as the reader takes it; an ad is read as no song (an empty title) that still plays. */
	private static WindowsMediaSource.Session read(JsonObject session) {
		return WindowsMediaSource.sessions(reply(session), 1_000_000).getFirst();
	}

	/**
	 * While Spotify plays an ad there is no song to show: no lyrics looked up for the advertiser, nothing added to Recently
	 * heard, as the Mac, Linux and Spotify Web readers already do. Spotify stays the player followed (its name on the Status
	 * line), so VLC's paused song doesn't take over for it, and the next song after the ad shows.
	 */
	@Test
	void aSpotifyAdIsNoSongAndKeepsSpotifyFollowed() throws Exception {
		AtomicReference<JsonObject> answer = new AtomicReference<>(reply(spotifySong("Made Up Song"), vlcPaused()));
		WindowsMediaSource source = source(answer);
		assertEquals("Made Up Song", source.poll().track().title());

		answer.set(reply(spotifyAd(), vlcPaused()));
		Snapshot ad = source.poll();
		assertTrue(ad.track().isNone(), "an ad is no song: " + ad.track());
		assertEquals("Spotify", source.displayName(), "Spotify is still the player followed");

		answer.set(reply(spotifySong("Next Made Up Song"), vlcPaused()));
		assertEquals("Next Made Up Song", source.poll().track().title());
	}

	/** The ways a Spotify ad comes, in the Store app too; a real song so named, and another player's, are songs. */
	@Test
	void whatMakesASpotifyAd() {
		assertTrue(read(spotifyAd()).track().isNone(), "Advertisement, no artist, no album");
		assertTrue(read(session(0, "SpotifyAB.SpotifyMusic_zpdnekdrzrea0!Spotify", "Advertisement", "", "", "Playing", 30_000)).track().isNone(),
				"in the Microsoft Store app");
		assertTrue(read(session(0, "Spotify.exe", "Spotify", "", "", "Playing", 30_000)).track().isNone(), "Spotify's own ad: its name as the title");
		assertTrue(read(session(0, "Spotify.exe", "advertisement", "Spotify", "", "Playing", 0)).track().isNone(), "Spotify as the artist, no length");
		assertTrue(read(session(0, "Spotify.exe", "Made Up Advertiser", "Advertisement • 2 of 3", "", "Playing", 28_000)).track().isNone(),
				"the advertiser's name, and Advertisement where the artist goes");

		assertFalse(read(session(0, "Spotify.exe", "Advertisement", "Made Up Band", "Made Up Album", "Playing", 200_000)).track().isNone(),
				"a song called Advertisement, on its album");
		assertFalse(read(session(0, "Spotify.exe", "Made Up Song", "Made Up Band", "", "Playing", 200_000)).track().isNone(),
				"a local file with no album tag");
		assertFalse(read(session(0, "vlc.exe", "Advertisement", "", "", "Playing", 30_000)).track().isNone(), "only Spotify's ads are known");
		assertEquals("Made Up Song", read(spotifySong("Made Up Song")).track().title());
		WindowsMediaSource.Session ad = read(spotifyAd());
		assertTrue(ad.playing(), "but Spotify plays");
		assertEquals("spotify", ad.track().player());
	}
}
