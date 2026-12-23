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
 * What real Linux players send over MPRIS that a tidy player doesn't: Spotify's ads, a file with no tags in mpv or VLC
 * (the title is the file name), and values of another D-Bus type than the spec says.
 */
class MprisPlayerQuirksTest {
	private static final String SPOTIFY = "org.mpris.MediaPlayer2.spotify";
	private static final String VLC = "org.mpris.MediaPlayer2.vlc";
	private static final String MPV = "org.mpris.MediaPlayer2.mpv";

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

	private static Track fileTrack(String bus, Map<String, Variant<?>> meta) {
		MprisSource.Reading r = MprisSource.reading(bus, properties("Playing", meta), () -> 0L);
		assertNotNull(r);
		return r.track();
	}

	/**
	 * mpv and VLC name a file that has no title tag after the file itself ("Band - Song.mp3") and send no artist: shown so
	 * (with ".mp3") and looked up so, it never got lyrics. A player that sends no title at all, only the file's address,
	 * showed nothing.
	 */
	@Test
	void aFileWithNoTagsIsNamedFromItsFileName() {
		Track mpv = fileTrack(MPV, Map.of(
				"xesam:title", new Variant<>("Made Up Band - Made Up Song.mp3"),
				"xesam:url", new Variant<>("file:///home/someone/Music/Made%20Up%20Band%20-%20Made%20Up%20Song.mp3"),
				"mpris:length", new Variant<>(200_000_000L)));
		assertEquals("Made Up Song", mpv.title());
		assertEquals("Made Up Band", mpv.artist());
		assertEquals(200_000, mpv.lengthMs());

		// VLC: an empty artist list, letters outside ASCII escaped in the address
		Track vlc = fileTrack(VLC, Map.of(
				"xesam:title", new Variant<>("Made Up Band – Café Song.flac"),
				"xesam:artist", new Variant<>(new String[] {""}, "as"),
				"xesam:url", new Variant<>("file:///home/someone/Music/Made%20Up%20Band%20%E2%80%93%20Caf%C3%A9%20Song.flac")));
		assertEquals("Café Song", vlc.title());
		assertEquals("Made Up Band", vlc.artist());

		// No title at all, only the address (a plain path here, as older mpv scripts send)
		Track bare = fileTrack(MPV, Map.of("xesam:url", new Variant<>("/home/someone/Music/Made Up Song.ogg")));
		assertEquals("Made Up Song", bare.title());
		assertEquals("", bare.artist());

		// A track number in front is not the artist
		Track numbered = fileTrack(MPV, Map.of(
				"xesam:title", new Variant<>("07 - Made Up Song.opus"),
				"xesam:url", new Variant<>("file:///home/someone/Music/07%20-%20Made%20Up%20Song.opus")));
		assertEquals("Made Up Song", numbered.title());
		assertEquals("", numbered.artist());

		// An address a player didn't escape is still read
		Track unescaped = fileTrack(VLC, Map.of(
				"xesam:title", new Variant<>("Made Up Band - Made Up Song.m4a"),
				"xesam:url", new Variant<>("file:///home/someone/My Music/Made Up Band - Made Up Song.m4a")));
		assertEquals("Made Up Song", unescaped.title());
		assertEquals("Made Up Band", unescaped.artist());
	}

	/** The other dashes the title cleaner splits at (hyphen U+2010, minus sign, full-width hyphen…) split a file name too. */
	@Test
	void aFileNameSplitsAtEveryDashTheTitleCleanerKnows() {
		for (String dash : new String[] {"\u2010", "\u2012", "\u2015", "\u2212", "\uFF0D"}) {
			Track t = fileTrack(MPV, Map.of(
					"xesam:title", new Variant<>("Made Up Band " + dash + " Made Up Song.mp3"),
					"xesam:url", new Variant<>("/home/someone/Music/Made Up Band " + dash + " Made Up Song.mp3")));
			assertEquals("Made Up Song", t.title(), "dash U+" + Integer.toHexString(dash.charAt(0)));
			assertEquals("Made Up Band", t.artist(), "dash U+" + Integer.toHexString(dash.charAt(0)));
		}
	}

	@Test
	void aTaggedFileOrAStreamKeepsWhatThePlayerSays() {
		// Tags: the title and artist stay as they are, whatever the file is called
		Track tagged = fileTrack(MPV, Map.of(
				"xesam:title", new Variant<>("Made Up Song"),
				"xesam:artist", new Variant<>(new String[] {"Made Up Band"}, "as"),
				"xesam:url", new Variant<>("file:///home/someone/Music/track01.mp3")));
		assertEquals("Made Up Song", tagged.title());
		assertEquals("Made Up Band", tagged.artist());
		// A title tag that merely has a dash in it is no file name
		Track dashed = fileTrack(MPV, Map.of(
				"xesam:title", new Variant<>("Made Up Song - Part Two"),
				"xesam:url", new Variant<>("file:///home/someone/Music/track02.mp3")));
		assertEquals("Made Up Song - Part Two", dashed.title());
		assertEquals("", dashed.artist());
		// Only the file name went: an artist tag stays the artist
		Track artistOnly = fileTrack(VLC, Map.of(
				"xesam:title", new Variant<>("Made Up Song.wav"),
				"xesam:artist", new Variant<>(new String[] {"Made Up Band"}, "as"),
				"xesam:url", new Variant<>("file:///home/someone/Music/Made%20Up%20Song.wav")));
		assertEquals("Made Up Song", artistOnly.title());
		assertEquals("Made Up Band", artistOnly.artist());
		// A web stream is not a file: its title stays
		Track stream = fileTrack(MPV, Map.of(
				"xesam:title", new Variant<>("stream.mp3"),
				"xesam:url", new Variant<>("https://radio.example/stream.mp3")));
		assertEquals("stream.mp3", stream.title());
		// A file name without a known media ending keeps it
		Track odd = fileTrack(MPV, Map.of(
				"xesam:title", new Variant<>("Made Up Band - Vol.2"),
				"xesam:url", new Variant<>("file:///home/someone/Music/Made%20Up%20Band%20-%20Vol.2")));
		assertEquals("Vol.2", odd.title());
		assertEquals("Made Up Band", odd.artist());
	}

	/**
	 * The length as int32, int64, uint64 or a double; the artist as a plain string or an empty list; no track id, Rate
	 * or Position in GetAll. All of these are sent by some player and must read as the spec's types would.
	 */
	@Test
	void valuesOfAnotherTypeThanTheSpecSaysAreRead() {
		for (Variant<?> length : List.of(new Variant<>(200_000_000), new Variant<>(200_000_000L),
				new Variant<>(new UInt64(200_000_000L)), new Variant<>(200_000_000.0))) {
			Map<String, Variant<?>> all = Map.of("PlaybackStatus", new Variant<>("Playing"),
					"Metadata", new Variant<>(Map.of("xesam:title", new Variant<>("Made Up Song"),
							"xesam:artist", new Variant<>("Made Up Band"), "mpris:length", length), "a{sv}"));
			MprisSource.Reading r = MprisSource.reading(MPV, all, () -> new Variant<>(new UInt64(5_000_000L)));
			assertNotNull(r);
			assertEquals(200_000, r.track().lengthMs(), "length as " + length.getSig());
			assertEquals("Made Up Band", r.track().artist(), "an artist sent as a plain string");
			assertEquals(5_000, r.positionMs(), "Position asked for on its own, as uint64");
			assertEquals(1.0, r.rate(), "no Rate is normal speed");
			assertEquals("", r.trackId(), "no track id");
		}
		Map<String, Variant<?>> noArtist = Map.of("PlaybackStatus", new Variant<>("Playing"),
				"Metadata", new Variant<>(Map.of("xesam:title", new Variant<>("Made Up Song"),
						"xesam:artist", new Variant<>(new String[0], "as")), "a{sv}"));
		MprisSource.Reading r = MprisSource.reading(MPV, noArtist, () -> 0L);
		assertNotNull(r);
		assertEquals("", r.track().artist());
		assertEquals(0, r.track().lengthMs(), "no length");
	}

	/**
	 * A player with its own library reports the song's file as xesam:url. It reaches the track whole (spaces and other
	 * alphabets still escaped), which is what the lyrics reader looks the song's own .lrc up from.
	 */
	@Test
	void aLocalSongsFileAddressReachesTheTrack() {
		String file = "file:///home/someone/Music/Nova%20Lane%20-%20Paper%20Moon.flac";
		Track mpv = fileTrack(MPV, Map.of(
				"xesam:title", new Variant<>("Paper Moon"),
				"xesam:artist", new Variant<>(new String[] {"Nova Lane"}, "as"),
				"xesam:url", new Variant<>(file)));
		assertEquals(file, mpv.uri());
		assertEquals("Paper Moon", mpv.title());
	}
}
