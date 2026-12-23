package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

import org.freedesktop.dbus.types.Variant;
import org.junit.jupiter.api.Test;

/**
 * Which Linux player is followed and how long a reading lives, with stand-in players and a fake clock: no session bus is
 * asked, and no wait is timed.
 */
class MprisPickGapsTest {
	private static final String PREFIX = "org.mpris.MediaPlayer2.";
	private static final String MPV = PREFIX + "mpv";
	private static final String VLC = PREFIX + "vlc";
	private static final String SPOTIFY = PREFIX + "spotify";
	private static final String CHROMIUM = PREFIX + "chromium";

	/**
	 * The players on the bus. A name in {@code stuck} blocks its reads until released; its interrupts are counted. Each
	 * read that begins is counted in {@code entered} first.
	 */
	private static final class Bus implements MprisSource.Reader {
		volatile List<String> names = List.of();
		final Map<String, MprisSource.Reading> readings = new ConcurrentHashMap<>();
		final Map<String, CountDownLatch> stuck = new ConcurrentHashMap<>();
		final Map<String, CountDownLatch> interrupted = new ConcurrentHashMap<>();
		final Map<String, CountDownLatch> entered = new ConcurrentHashMap<>();
		volatile String identity = "";
		/** Moves the clock on each time a browser is asked who it is (after its answer was timed). */
		volatile Runnable onAppProperties = () -> {
		};

		CountDownLatch interrupted(String bus) {
			return interrupted.computeIfAbsent(bus, b -> new CountDownLatch(1));
		}

		/** Opens once a read of {@code bus} has begun (and, when it is stuck, is about to wait). */
		CountDownLatch entered(String bus) {
			return entered.computeIfAbsent(bus, b -> new CountDownLatch(1));
		}

		@Override
		public List<String> names() {
			return names;
		}

		@Override
		public MprisSource.Reading read(String busName) throws Exception {
			entered(busName).countDown();
			CountDownLatch hold = stuck.get(busName);
			if (hold != null) {
				try {
					hold.await(60, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					interrupted(busName).countDown();
					throw e;
				}
			}
			return readings.get(busName);
		}

		@Override
		public Map<String, Variant<?>> appProperties(String busName) {
			onAppProperties.run();
			return Map.of("Identity", new Variant<>(identity));
		}

		void play(String bus, String title) {
			readings.put(bus, song(bus, title, 5_000, true));
		}
	}

	private static MprisSource.Reading song(String bus, String title, long positionMs, boolean playing) {
		return new MprisSource.Reading(bus, new Track(title, "Made Up Band", "", 200_000, "", MprisSource.playerId(bus)), positionMs, playing, "/id");
	}

	private static MprisSource.Reading stopped(String bus) {
		return new MprisSource.Reading(bus, Track.NONE, 0, false, "");
	}

	private static MprisSource.Reading ad(String bus) {
		return new MprisSource.Reading(bus, new Track("", "", "", 0, "", MprisSource.playerId(bus)), 0, true, "/com/spotify/ad/1", 1.0, true);
	}

	private final AtomicLong clock = new AtomicLong();

	private MprisSource source(Bus bus) {
		MprisSource source = new MprisSource(() -> "", bus, (LongSupplier) clock::get);
		source.answerWaitMs = 20_000; // answers are waited for, so a poll sees them all; a stuck player gets a shorter wait below
		return source;
	}

	private static String title(MprisSource source) throws Exception {
		return source.poll().track().title();
	}

	// ---- which player is followed

	@Test
	void thePlayerctldProxyIsNotAPlayerOfItsOwn() throws Exception {
		Bus bus = new Bus();
		bus.names = List.of(PREFIX + "playerctld", MPV);
		bus.play(PREFIX + "playerctld", "Song of playerctld");
		bus.play(MPV, "Song of mpv");
		MprisSource source = source(bus);
		try {
			assertEquals("Song of mpv", title(source));
			assertEquals("mpv", source.displayName());
		} finally {
			source.close();
		}
	}

	@Test
	void aPlayerThatStopsWhileAnotherIsFollowedIsGoneAtOnceNotKeptForABlink() throws Exception {
		Bus bus = new Bus();
		bus.names = List.of(MPV, VLC);
		bus.play(MPV, "Song of mpv");
		bus.play(VLC, "Song of vlc");
		MprisSource source = source(bus);
		try {
			assertEquals("Song of mpv", title(source));
			bus.names = List.of(VLC); // the followed player closes, the other one stops at the same moment
			bus.readings.put(VLC, stopped(VLC));
			assertTrue(source.poll().track().isNone());
		} finally {
			source.close();
		}
	}

	@Test
	void aSpotifyAdKeptForAMomentStillNeverBeatsASongThatPlays() throws Exception {
		Bus bus = new Bus();
		bus.names = List.of(VLC, SPOTIFY);
		bus.play(VLC, "Song of vlc");
		bus.readings.put(SPOTIFY, ad(SPOTIFY));
		MprisSource source = source(bus);
		try {
			assertEquals("Song of vlc", title(source));
			// the followed player closes; Spotify (listed first now) is slow to answer and the mpv player starts
			bus.names = List.of(SPOTIFY, MPV);
			bus.stuck.put(SPOTIFY, new CountDownLatch(1));
			bus.play(MPV, "Song of mpv");
			source.answerWaitMs = 200;
			try {
				assertEquals("Song of mpv", title(source));
			} finally {
				bus.stuck.get(SPOTIFY).countDown();
			}
		} finally {
			source.close();
		}
	}

	@Test
	void whenNothingPlaysAnymoreNoPlayerIsStillFollowed() throws Exception {
		Bus bus = new Bus();
		bus.names = List.of(MPV);
		bus.readings.put(MPV, song(MPV, "Song of mpv", 5_000, false));
		MprisSource source = source(bus);
		try {
			assertEquals("Song of mpv", title(source));
			bus.names = List.of();
			assertTrue(source.poll().track().isNone());
			bus.names = List.of(VLC, MPV);
			bus.readings.put(VLC, song(VLC, "Song of vlc", 5_000, false));
			assertEquals("Song of vlc", title(source), "no player was followed any more: the first listed");
		} finally {
			source.close();
		}
	}

	@Test
	void anAdShowsAsNothingPlayingAndTheSpeedReachesTheClock() throws Exception {
		Bus bus = new Bus();
		bus.names = List.of(SPOTIFY);
		bus.readings.put(SPOTIFY, ad(SPOTIFY));
		MprisSource source = source(bus);
		try {
			assertSame(Snapshot.NOTHING, source.poll());
		} finally {
			source.close();
		}
		Bus podcast = new Bus();
		podcast.names = List.of(MPV);
		podcast.readings.put(MPV, new MprisSource.Reading(MPV, new Track("Podcast", "Made Up Band", "", 200_000, "", "mpv"), 5_000, true, "/id", 1.5));
		MprisSource fast = source(podcast);
		try {
			assertEquals(1.5, fast.poll().rate());
		} finally {
			fast.close();
		}
	}

	// ---- a player that does not answer

	@Test
	void aReadingOfAPlayerThatStoppedAnsweringLastsFiveSecondsNotLonger() throws Exception {
		Bus bus = new Bus();
		bus.names = List.of(MPV);
		bus.play(MPV, "Song of mpv");
		MprisSource source = source(bus);
		try {
			assertEquals("Song of mpv", title(source));
			bus.stuck.put(MPV, new CountDownLatch(1));
			source.answerWaitMs = 100;
			clock.set(TimeUnit.MILLISECONDS.toNanos(4_999));
			assertEquals("Song of mpv", title(source));
			clock.set(TimeUnit.MILLISECONDS.toNanos(5_000));
			assertEquals("Song of mpv", title(source), "5 s old is the last moment it still counts");
			clock.set(TimeUnit.MILLISECONDS.toNanos(5_001));
			assertTrue(source.poll().track().isNone());
		} finally {
			bus.stuck.values().forEach(CountDownLatch::countDown);
			source.close();
		}
	}

	@Test
	void aPlayerThatAlreadyDidNotAnswerIsNotWaitedForAgainOnEveryPoll() throws Exception {
		Bus bus = new Bus();
		bus.names = List.of(MPV);
		bus.play(MPV, "Song of mpv");
		MprisSource source = source(bus);
		ExecutorService pool = Executors.newSingleThreadExecutor();
		try {
			assertEquals("Song of mpv", title(source));
			bus.stuck.put(MPV, new CountDownLatch(1));
			source.answerWaitMs = 100;
			source.poll(); // asks the stuck player, and waits for it as long as a poll does
			source.answerWaitMs = 600_000; // were it waited for again, this poll would take ten minutes
			Future<Snapshot> second = pool.submit(source::poll);
			assertEquals("Song of mpv", second.get(30, TimeUnit.SECONDS).track().title());
		} finally {
			bus.stuck.values().forEach(CountDownLatch::countDown);
			pool.shutdownNow();
			source.close();
		}
	}

	@Test
	void aPlayerThatLeavesTheBusHasItsStuckReadStopped() throws Exception {
		Bus bus = new Bus();
		bus.names = List.of(MPV);
		bus.stuck.put(MPV, new CountDownLatch(1));
		MprisSource source = source(bus);
		source.answerWaitMs = 100;
		try {
			assertTrue(source.poll().track().isNone());
			// The poll gave up waiting, but on a busy machine the read may not even have begun yet: one cancelled before it
			// begins never runs (see below), so there would be nothing to stop
			assertTrue(bus.entered(MPV).await(30, TimeUnit.SECONDS), "the stuck read never began");
			bus.names = List.of();
			source.poll();
			assertTrue(bus.interrupted(MPV).await(30, TimeUnit.SECONDS), "the read nobody waits for any more was left running");
		} finally {
			bus.stuck.values().forEach(CountDownLatch::countDown);
			source.close();
		}
	}

	@Test
	void standingByStopsTheReadsStillRunning() throws Exception {
		Bus bus = new Bus();
		bus.names = List.of(MPV);
		bus.stuck.put(MPV, new CountDownLatch(1));
		MprisSource source = source(bus);
		source.answerWaitMs = 100;
		try {
			assertTrue(source.poll().track().isNone());
			assertTrue(bus.entered(MPV).await(30, TimeUnit.SECONDS), "the stuck read never began");
			source.standBy();
			assertTrue(bus.interrupted(MPV).await(30, TimeUnit.SECONDS), "the read was left running while Spotify Web is followed");
		} finally {
			bus.stuck.values().forEach(CountDownLatch::countDown);
			source.close();
		}
	}

	/**
	 * A slow machine: the poll stops waiting before the read's thread has even begun it (a Windows test runner, once). The
	 * read is then dropped (by stand-by, or by the player leaving the bus) and must never begin later: begun after Spotify
	 * Web was picked, its old answer would be taken for the song playing now.
	 */
	private void aReadNotBegunWhenDroppedNeverBegins(java.util.function.BiConsumer<Bus, MprisSource> drop) throws Exception {
		Bus bus = new Bus();
		bus.names = List.of(MPV);
		bus.stuck.put(MPV, new CountDownLatch(1));
		MprisSource source = source(bus);
		source.answerWaitMs = 100;
		// One reader thread, kept busy until the read has been dropped: the read waits in line behind it, not yet begun
		CountDownLatch go = new CountDownLatch(1);
		ExecutorService held = Executors.newSingleThreadExecutor();
		held.submit(() -> go.await(30, TimeUnit.SECONDS));
		source.readers = held;
		try {
			assertTrue(source.poll().track().isNone());
			drop.accept(bus, source);
			go.countDown();
			held.shutdown();
			assertTrue(held.awaitTermination(30, TimeUnit.SECONDS), "the reader thread never got to the read");
			assertEquals(1, bus.entered(MPV).getCount(), "the dropped read began after all");
		} finally {
			go.countDown();
			bus.stuck.values().forEach(CountDownLatch::countDown);
			held.shutdownNow();
			source.close();
		}
	}

	@Test
	void aReadNotBegunWhenStandingByNeverBegins() throws Exception {
		aReadNotBegunWhenDroppedNeverBegins((bus, source) -> source.standBy());
	}

	@Test
	void aReadNotBegunWhenItsPlayerLeavesTheBusNeverBegins() throws Exception {
		aReadNotBegunWhenDroppedNeverBegins((bus, source) -> {
			bus.names = List.of();
			try {
				source.poll();
			} catch (Exception e) {
				throw new AssertionError(e);
			}
		});
	}

	@Test
	void aSongKeptForAStoppedPlayerStopsAtTheEndOfTheSong() throws Exception {
		Bus bus = new Bus();
		bus.names = List.of(MPV);
		bus.readings.put(MPV, song(MPV, "Song of mpv", 190_000, true));
		MprisSource source = source(bus);
		try {
			assertEquals("Song of mpv", title(source));
			clock.set(TimeUnit.SECONDS.toNanos(30)); // the player says it stopped 30 s later: the 190 s song ran to its end (200 s)
			bus.readings.put(MPV, stopped(MPV));
			Snapshot s = source.poll();
			assertEquals("Song of mpv", s.track().title());
			assertFalse(s.playing());
			assertEquals(200_000, s.positionMs());
		} finally {
			source.close();
		}
	}

	// ---- which browser it is

	@Test
	void aBrowserThatTakesTheNameOfOneThatLeftIsAskedWhoItIsAgain() throws Exception {
		Bus bus = new Bus();
		bus.names = List.of(CHROMIUM);
		bus.play(CHROMIUM, "Song of chromium");
		bus.identity = "Brave";
		MprisSource source = source(bus);
		try {
			source.poll();
			assertEquals("Brave", source.displayName());
			bus.names = List.of();
			source.poll();
			bus.names = List.of(CHROMIUM);
			bus.identity = "Vivaldi";
			source.poll();
			assertEquals("Vivaldi", source.displayName());
		} finally {
			source.close();
		}
	}

	@Test
	void aBrowserThatChangedWhileAnotherSourceWasFollowedIsAskedWhoItIsAgain() throws Exception {
		Bus bus = new Bus();
		bus.names = List.of(CHROMIUM);
		bus.play(CHROMIUM, "Song of chromium");
		bus.identity = "Brave";
		MprisSource source = source(bus);
		try {
			source.poll();
			assertEquals("Brave", source.displayName());
			source.standBy(); // Spotify Web is followed for an hour; Brave closes and Vivaldi opens meanwhile
			bus.identity = "Vivaldi";
			source.poll();
			assertEquals("Vivaldi", source.displayName());
		} finally {
			source.close();
		}
	}

	// ---- a seek that has to be worked out from where the song was last read

	private static final class FakePlayer implements MprisSource.Player {
		final List<String> calls = new java.util.concurrent.CopyOnWriteArrayList<>();

		@Override
		public void PlayPause() {
		}

		@Override
		public void Next() {
		}

		@Override
		public void Previous() {
		}

		@Override
		public void SetPosition(org.freedesktop.dbus.DBusPath trackId, long positionUs) {
			calls.add("SetPosition " + trackId.getPath() + " " + positionUs);
		}

		@Override
		public void Seek(long offsetUs) {
			calls.add("Seek " + offsetUs);
		}

		@Override
		public void OpenUri(String uri) {
		}

		@Override
		public boolean isRemote() {
			return true;
		}

		@Override
		public String getObjectPath() {
			return "/org/mpris/MediaPlayer2";
		}
	}

	private List<String> seekAfter(Bus bus, long clockAtSeekMs, long targetMs) throws Exception {
		MprisSource source = source(bus);
		try {
			source.poll();
			clock.set(TimeUnit.MILLISECONDS.toNanos(clockAtSeekMs));
			FakePlayer player = new FakePlayer();
			source.seekPlayer(player, targetMs);
			return player.calls;
		} finally {
			source.close();
		}
	}

	private MprisSource.Reading withTrackId(String bus, long positionMs, boolean playing, double rate, String trackId) {
		return new MprisSource.Reading(bus, new Track("Made Up Song", "Made Up Band", "", 200_000, "", MprisSource.playerId(bus)), positionMs, playing, trackId, rate);
	}

	@Test
	void aPlayerWithNoTrackIdIsSeekedByHowFarTheSongIsFromTheTargetNow() throws Exception {
		Bus bus = new Bus();
		bus.names = List.of(MPV);
		bus.readings.put(MPV, withTrackId(MPV, 5_000, true, 1.0, ""));
		// it was at 5 s when read and has played 2 s since: the song is at 7 s, the target 10 s
		assertEquals(List.of("Seek 3000000"), seekAfter(bus, 2_000, 10_000));
	}

	@Test
	void aPausedSongDoesNotMoveOnWhileASeekIsWorkedOut() throws Exception {
		Bus bus = new Bus();
		bus.names = List.of(MPV);
		bus.readings.put(MPV, withTrackId(MPV, 5_000, false, 1.0, ""));
		assertEquals(List.of("Seek 5000000"), seekAfter(bus, 2_000, 10_000));
	}

	@Test
	void aFasterSongMovesOnFasterWhileASeekIsWorkedOut() throws Exception {
		Bus bus = new Bus();
		bus.names = List.of(MPV);
		bus.readings.put(MPV, withTrackId(MPV, 5_000, true, 1.5, ""));
		// 2 s at 1.5x is 3 s: the song is at 8 s
		assertEquals(List.of("Seek 2000000"), seekAfter(bus, 2_000, 10_000));
	}

	@Test
	void aPlayerWithATrackIdIsToldTheTargetPositionOnThatTrack() throws Exception {
		Bus bus = new Bus();
		bus.names = List.of(MPV);
		bus.readings.put(MPV, withTrackId(MPV, 5_000, true, 1.0, "/org/mpris/MediaPlayer2/track/7"));
		assertEquals(List.of("SetPosition /org/mpris/MediaPlayer2/track/7 10000000"), seekAfter(bus, 2_000, 10_000));
	}

	@Test
	void theSongIsWhereTheAnswerCameInNotWhereTheWholePollEnded() throws Exception {
		Bus bus = new Bus();
		bus.names = List.of(CHROMIUM);
		bus.identity = "Brave";
		bus.readings.put(CHROMIUM, withTrackId(CHROMIUM, 5_000, true, 1.0, ""));
		// the browser answers at 0 s; asking it who it is takes 1 s more, so the poll ends at 1 s
		bus.onAppProperties = () -> clock.addAndGet(TimeUnit.SECONDS.toNanos(1));
		assertEquals(List.of("Seek 3000000"), seekAfter(bus, 2_000, 10_000));
	}

	// ---- the readings themselves

	private static Map<String, Variant<?>> properties(String status, Map<String, Variant<?>> meta, double rate) {
		Map<String, Variant<?>> all = new HashMap<>();
		if (status != null) {
			all.put("PlaybackStatus", new Variant<>(status));
		}
		all.put("Position", new Variant<>(10_000_000L));
		if (rate > 0) {
			all.put("Rate", new Variant<>(rate));
		}
		all.put("Metadata", new Variant<>(meta, "a{sv}"));
		return all;
	}

	private static Map<String, Variant<?>> meta(String title, String artist, String url) {
		Map<String, Variant<?>> meta = new HashMap<>();
		meta.put("xesam:title", new Variant<>(title));
		meta.put("xesam:artist", new Variant<>(new String[] {artist}, "as"));
		meta.put("xesam:url", new Variant<>(url));
		return meta;
	}

	@Test
	void aPlayerThatSaysNothingAboutItsStateIsNotPlaying() {
		MprisSource.Reading r = MprisSource.reading(MPV, properties(null, meta("Song", "Made Up Band", ""), 0), () -> 0L);
		assertFalse(r.playing());
		assertFalse(MprisSource.reading(MPV, properties("Buffering", meta("Song", "Made Up Band", ""), 0), () -> 0L).playing());
		assertTrue(MprisSource.reading(MPV, properties("Playing", meta("Song", "Made Up Band", ""), 0), () -> 0L).playing());
	}

	@Test
	void thePlayersSpeedIsTakenFromItsRateProperty() {
		MprisSource.Reading r = MprisSource.reading(MPV, properties("Playing", meta("Song", "Made Up Band", ""), 1.5), () -> 0L);
		assertEquals(1.5, r.rate());
		assertEquals(1.0, MprisSource.reading(MPV, properties("Playing", meta("Song", "Made Up Band", ""), 0), () -> 0L).rate());
	}

	@Test
	void aFileNameNeverTakesTheArtistTheTagsGave() {
		MprisSource.Reading r = MprisSource.reading(MPV, properties("Playing",
				meta("", "Tagged Artist", "file:///music/Some%20Band%20-%20Some%20Song.mp3"), 0), () -> 0L);
		assertEquals("Tagged Artist", r.track().artist());
	}

	@Test
	void everyKindOfSpotifyAdAddressIsAnAd() {
		assertTrue(MprisSource.spotifyAd("/com/spotify/ad/1", ""));
		assertTrue(MprisSource.spotifyAd("spotify:ad:1", ""));
		assertTrue(MprisSource.spotifyAd("/com/spotify/track/1", "https://open.spotify.com/ad/1"));
		assertTrue(MprisSource.spotifyAd("/com/spotify/track/1", "spotify:ad:1"));
		assertFalse(MprisSource.spotifyAd("/com/spotify/track/1", "https://open.spotify.com/track/1"));
	}

	@Test
	void aPlayerNamedWithSpacesAroundItsBusNameIsStillFound() {
		assertEquals("firefox", MprisSource.playerName("  org.mpris.MediaPlayer2.firefox.instance_1_42 "));
	}
}
