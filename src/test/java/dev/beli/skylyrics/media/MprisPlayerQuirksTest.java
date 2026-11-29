package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

import org.freedesktop.dbus.DBusPath;
import org.freedesktop.dbus.types.UInt64;
import org.freedesktop.dbus.types.Variant;
import org.junit.jupiter.api.Test;

/**
 * What real Linux players send over MPRIS that a tidy player doesn't: Spotify's ads.
 */
class MprisPlayerQuirksTest {
	private static final String SPOTIFY = "org.mpris.MediaPlayer2.spotify";
	private static final String VLC = "org.mpris.MediaPlayer2.vlc";

	private static Map<String, Variant<?>> properties(String status, Map<String, Variant<?>> meta) {
		return Map.of("PlaybackStatus", new Variant<>(status), "Position", new Variant<>(10_000_000L),
				"Rate", new Variant<>(1.0), "Metadata", new Variant<>(meta, "a{sv}"));
	}

	private static Map<String, Variant<?>> spotifySong(String title) {
		return properties("Playing", Map.of(
				"xesam:title", new Variant<>(title),
				"xesam:artist", new Variant<>(new String[] {"Made Up Band"}, "as"),
				"xesam:album", new Variant<>("Made Up Album"),
				"mpris:length", new Variant<>(new UInt64(200_000_000L)),
				"mpris:trackid", new Variant<>(new DBusPath("/com/spotify/track/1a2b3c")),
				"xesam:url", new Variant<>("https://open.spotify.com/track/1a2b3c")));
	}

	/** What Spotify's desktop app says while it plays an ad: a title (the advertiser's), no artist, length 0. */
	private static Map<String, Variant<?>> spotifyAd() {
		return properties("Playing", Map.of(
				"xesam:title", new Variant<>("Advertisement"),
				"xesam:artist", new Variant<>(new String[] {""}, "as"),
				"xesam:album", new Variant<>(""),
				"mpris:length", new Variant<>(new UInt64(0)),
				"mpris:trackid", new Variant<>(new DBusPath("/com/spotify/ad/0f0f0f")),
				"xesam:url", new Variant<>("https://open.spotify.com/ad/0f0f0f")));
	}

	private static Map<String, Variant<?>> vlc(String status) {
		return properties(status, Map.of(
				"xesam:title", new Variant<>("VLC Song"),
				"xesam:artist", new Variant<>(new String[] {"Other Band"}, "as"),
				"mpris:length", new Variant<>(180_000_000L),
				"mpris:trackid", new Variant<>(new DBusPath("/org/videolan/vlc/playlist/3"))));
	}

	private static MprisSource.Reader reader(List<String> names, Map<String, AtomicReference<Map<String, Variant<?>>>> players) {
		return new MprisSource.Reader() {
			@Override
			public List<String> names() {
				return names;
			}

			@Override
			public MprisSource.Reading read(String busName) {
				return MprisSource.reading(busName, players.get(busName).get(), () -> {
					throw new IllegalStateException("Position is in GetAll");
				});
			}
		};
	}

	/** Polls until a poll gives what {@code seen} looks for (a fresh read can miss a poll's wait on a busy machine). */
	private static Snapshot pollUntil(MprisSource source, Predicate<Snapshot> seen, String what) throws Exception {
		long giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
		while (true) {
			Snapshot s = source.poll();
			if (seen.test(s)) {
				return s;
			}
			if (System.nanoTime() - giveUp > 0) {
				fail("no poll gave " + what + "; the last one: " + s);
			}
			Thread.sleep(20);
		}
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Variant<?>> metadata(Map<String, Variant<?>> properties) {
		return new HashMap<>((Map<String, Variant<?>>) properties.get("Metadata").getValue());
	}

	private static MprisSource.Reading spotifyReading(Map<String, Variant<?>> meta) {
		MprisSource.Reading r = MprisSource.reading(SPOTIFY, properties("Playing", meta), () -> 0L);
		assertNotNull(r);
		return r;
	}

	@Test
	void theTrackIdOrAddressOfASpotifyAdSaysItIsNoSong() {
		MprisSource.Reading ad = spotifyReading(metadata(spotifyAd()));
		assertTrue(ad.track().isNone(), "an ad is no song: " + ad.track());
		assertTrue(ad.playing(), "but Spotify plays");
		assertEquals("spotify", ad.track().player());
		// The older forms: a spotify: id, or only the address
		Map<String, Variant<?>> old = metadata(spotifyAd());
		old.put("mpris:trackid", new Variant<>("spotify:ad:0f0f0f"));
		old.remove("xesam:url");
		assertTrue(spotifyReading(old).track().isNone(), "a spotify:ad: id");
		Map<String, Variant<?>> urlOnly = metadata(spotifyAd());
		urlOnly.remove("mpris:trackid");
		assertTrue(spotifyReading(urlOnly).track().isNone(), "only the ad's address");
		// A song and a local file are songs
		assertEquals("Made Up Song", spotifyReading(metadata(spotifySong("Made Up Song"))).track().title());
		Map<String, Variant<?>> local = metadata(spotifySong("Made Up Song"));
		local.put("mpris:trackid", new Variant<>(new DBusPath("/com/spotify/local/Made_Up_Band/Made_Up_Song")));
		local.put("xesam:url", new Variant<>("https://open.spotify.com/local/Made+Up+Band/Made+Up+Album/Made+Up+Song/200"));
		assertEquals("Made Up Song", spotifyReading(local).track().title());
	}

	/**
	 * While Spotify plays an ad there is no song to show (no lyrics looked up for the advertiser, nothing added to Recently
	 * heard), as the Mac and Spotify Web readers already do; Spotify stays the player followed, so VLC's paused song
	 * doesn't take over for it, and the next song after the ad shows.
	 */
	@Test
	void aSpotifyAdIsNoSongAndKeepsSpotifyFollowed() throws Exception {
		AtomicReference<Map<String, Variant<?>>> spotify = new AtomicReference<>(spotifySong("Made Up Song"));
		MprisSource source = new MprisSource(() -> "", reader(List.of(SPOTIFY, VLC),
				Map.of(SPOTIFY, spotify, VLC, new AtomicReference<>(vlc("Paused")))));
		source.answerWaitMs = 200;
		try {
			pollUntil(source, s -> "Made Up Song".equals(s.track().title()), "the Spotify song");

			spotify.set(spotifyAd());
			Snapshot during = pollUntil(source, s -> !"Made Up Song".equals(s.track().title()), "something other than the song");
			assertTrue(during.track().isNone(), "the ad showed as a song: " + during.track());
			assertEquals("Spotify", source.displayName(), "Spotify is still the player followed (its buttons)");
			// Not only for the couple of polls a blink between songs is forgiven
			for (int i = 0; i < MprisSource.EMPTY_GRACE_POLLS + 3; i++) {
				Snapshot s = source.poll();
				assertTrue(s.track().isNone(), "poll " + i + " during the ad gave " + s.track());
				assertEquals("Spotify", source.displayName(), "poll " + i + ": another player took over during the ad");
			}

			spotify.set(spotifySong("Next Made Up Song"));
			pollUntil(source, s -> "Next Made Up Song".equals(s.track().title()), "the song after the ad");
		} finally {
			source.close();
		}
	}

	/** An ad never beats a song that plays in another player when Spotify isn't the one followed yet. */
	@Test
	void aSongPlayingElsewhereBeatsASpotifyAd() throws Exception {
		CountDownLatch vlcAnswered = new CountDownLatch(1);
		MprisSource.Reader inner = reader(List.of(SPOTIFY, VLC),
				Map.of(SPOTIFY, new AtomicReference<>(spotifyAd()), VLC, new AtomicReference<>(vlc("Playing"))));
		MprisSource source = new MprisSource(() -> "", new MprisSource.Reader() {
			@Override
			public List<String> names() throws Exception {
				return inner.names();
			}

			@Override
			public MprisSource.Reading read(String busName) throws Exception {
				if (busName.equals(SPOTIFY)) {
					// Never in before VLC: else a poll that only has Spotify's answer follows Spotify, which is not this case
					vlcAnswered.await(20, TimeUnit.SECONDS);
				}
				MprisSource.Reading r = inner.read(busName);
				if (busName.equals(VLC)) {
					vlcAnswered.countDown();
				}
				return r;
			}
		});
		source.answerWaitMs = 200;
		try {
			Snapshot s = pollUntil(source, x -> !x.track().isNone() || "Spotify".equals(source.displayName()), "a player chosen");
			assertEquals("VLC Song", s.track().title(), "the song that plays, not Spotify's ad");
			assertEquals("VLC", source.displayName());
		} finally {
			source.close();
		}
	}
}
