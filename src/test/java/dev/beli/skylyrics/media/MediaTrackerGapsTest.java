package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

/**
 * Which song the tracker announces and where its clock stands, one reading per poll, with made-up read times so nothing
 * waits on real time. The readings are fed through {@link MediaTracker#refresh} one by one, and a control sent last runs
 * after every one of them.
 */
class MediaTrackerGapsTest {
	private static final long MS = 1_000_000L;

	private static final class Scripted implements MediaSource {
		private final Deque<Snapshot> queue = new ArrayDeque<>();
		private final Deque<String> names = new ArrayDeque<>();
		private Snapshot last = Snapshot.NOTHING;
		private volatile String name = "Scripted";
		final List<Long> seeks = Collections.synchronizedList(new ArrayList<>());
		volatile CountDownLatch barrier = new CountDownLatch(1);
		volatile Throwable failure;

		@Override
		public Throwable failing() {
			return failure;
		}

		synchronized void add(String displayName, Snapshot s) {
			names.add(displayName);
			queue.add(s);
		}

		@Override
		public synchronized Snapshot poll() {
			if (!queue.isEmpty()) {
				last = queue.poll();
				name = names.poll();
			}
			return last;
		}

		@Override
		public void playPause() {
			barrier.countDown();
		}

		@Override
		public void next() {
		}

		@Override
		public void previous() {
		}

		@Override
		public void seek(long positionMs) {
			seeks.add(positionMs);
		}

		@Override
		public String displayName() {
			return name;
		}
	}

	/** A tracker that has taken in every reading; the callbacks fill {@code songs}, {@code details} and {@code covers}. */
	private static final class Run {
		final Scripted source = new Scripted();
		final MediaTracker tracker = new MediaTracker(source, () -> false);
		final List<Track> songs = new CopyOnWriteArrayList<>();
		final List<Track> details = new CopyOnWriteArrayList<>();
		final List<Track> covers = new CopyOnWriteArrayList<>();

		Run() {
			tracker.onTrackChange(songs::add);
			tracker.onDetailsChange(details::add);
			tracker.onCoverChange(covers::add);
		}

		Run feed(Snapshot... readings) throws InterruptedException {
			for (Snapshot r : readings) {
				source.add("Scripted", r);
				tracker.refresh();
			}
			return settle();
		}

		Run feedNamed(String displayName, Snapshot reading) throws InterruptedException {
			source.add(displayName, reading);
			tracker.refresh();
			return this;
		}

		Run settle() throws InterruptedException {
			CountDownLatch reached = new CountDownLatch(1);
			source.barrier = reached;
			tracker.playPause();
			assertTrue(reached.await(30, TimeUnit.SECONDS), "timed out");
			return this;
		}

		void done() {
			tracker.shutdown();
		}
	}

	private static Track song(String title, String artist, long lengthMs) {
		return new Track(title, artist, "", lengthMs, "", "firefox");
	}

	private static Snapshot at(Track t, long positionMs, boolean playing, long readAtMs) {
		return new Snapshot(t, positionMs, playing, readAtMs * MS);
	}

	private static List<String> titles(List<Track> tracks) {
		List<String> out = new ArrayList<>();
		for (Track t : tracks) {
			out.add(t.isNone() ? "(none)" : t.title() + "/" + t.artist());
		}
		return out;
	}

	// ---- which song is announced

	@Test
	void aSongKeptThroughThreeEmptyReadsStaysKeptTheNextTimeToo() throws Exception {
		Track s = song("Made Up Song", "Made Up Band", 200_000);
		Snapshot empty = Snapshot.NOTHING;
		Run run = new Run().feed(at(s, 1000, true, 1000), empty, empty, empty, at(s, 3000, true, 3000), empty, empty, empty);
		try {
			// each run of three empty reads is a hiccup; counted together they would let the song go
			assertEquals(List.of("Made Up Song/Made Up Band"), titles(run.songs));
		} finally {
			run.done();
		}
	}

	@Test
	void aSecondSongWithNoArtistYetIsHeldAPollToo() throws Exception {
		Track a = song("First Song", "Band A", 200_000);
		Run run = new Run().feed(at(a, 1000, true, 1000),
				at(song("Second Song", "", 0), 0, true, 2000),
				at(song("Third Song", "", 0), 0, true, 3000),
				at(song("Third Song", "Band C", 0), 500, true, 3500));
		try {
			// the second title was replaced before its artist came: it is never announced, the third waits its own poll
			assertEquals(List.of("First Song/Band A", "Third Song/Band C"), titles(run.songs));
		} finally {
			run.done();
		}
	}

	@Test
	void aTitleWithNoArtistIsHeldAgainWhenItComesBackLater() throws Exception {
		Track a = song("First Song", "Band A", 200_000);
		Track bare = song("Second Song", "", 0);
		Run run = new Run().feed(at(a, 1000, true, 1000), at(bare, 0, true, 2000),
				at(song("Second Song", "Band B", 0), 500, true, 2500),
				at(a, 1000, true, 3000),
				at(bare, 0, true, 4000));
		try {
			// the earlier wait for this title is over: the new one starts its own wait, so it is not announced yet
			assertEquals(List.of("First Song/Band A", "Second Song/Band B", "First Song/Band A"), titles(run.songs));
		} finally {
			run.done();
		}
	}

	@Test
	void sameTitleAndArtistOnAnotherAlbumIsAnotherSong() throws Exception {
		Track single = new Track("Made Up Song", "Made Up Band", "The Single", 200_000, "", "firefox");
		Track album = new Track("Made Up Song", "Made Up Band", "The Album", 200_000, "", "firefox");
		Run run = new Run().feed(at(single, 1000, true, 1000), at(album, 1000, true, 2000));
		try {
			assertEquals(2, run.songs.size(), titles(run.songs).toString());
			assertEquals("The Album", run.songs.get(1).album());
		} finally {
			run.done();
		}
	}

	@Test
	void aSongThatMovesToAnotherPlayerIsNotLookedUpAgainWhenItsLengthAndCoverArrive() throws Exception {
		Track first = new Track("Made Up Song", "Made Up Band", "", 0, "", "firefox");
		Track moved = new Track("Made Up Song", "Made Up Band", "", 215_000, "https://example.test/cover.png", "chromium");
		Run run = new Run().feed(at(first, 1000, true, 1000), at(moved, 1500, true, 1500));
		try {
			// the same song, so no new lookup and no new cover for it
			assertEquals(1, run.songs.size());
			assertTrue(run.details.isEmpty(), titles(run.details).toString());
			assertTrue(run.covers.isEmpty(), titles(run.covers).toString());
		} finally {
			run.done();
		}
	}

	// ---- the song clock when the player says nothing about where it is

	private static Track longSong() {
		return song("Made Up Song", "Made Up Band", 100_000);
	}

	/** Four playing reads at 0 in a row (a player that never says where it is), 0.5 s apart from t = 0. */
	private static Snapshot[] fourZeros(Track t) {
		return new Snapshot[] {at(t, 0, true, 0), at(t, 0, true, 500), at(t, 0, true, 1000), at(t, 0, true, 1500)};
	}

	private static Run afterFourZeros(Track t, Snapshot... more) throws InterruptedException {
		List<Snapshot> all = new ArrayList<>(List.of(fourZeros(t)));
		all.addAll(List.of(more));
		return new Run().feed(all.toArray(new Snapshot[0]));
	}

	@Test
	void aSongStillReadingZeroAfterItsEndStartsOverWhenItHasRunLongPastIt() throws Exception {
		Track t = longSong();
		// repeat-one: it says "playing at 0" all the time, and 250 s have passed (two and a half rounds of 100 s)
		Run run = afterFourZeros(t, at(t, 0, true, 250_000));
		try {
			Snapshot s = run.tracker.snapshot();
			assertEquals(50_000, s.positionMs());
			assertEquals(250_000 * MS, s.readAtNanos());
			assertTrue(s.playing());
		} finally {
			run.done();
		}
	}

	@Test
	void theStartOverCountsFromTwoSecondsAfterTheSongsEndNotBefore() throws Exception {
		Track t = longSong();
		Run late = afterFourZeros(t, at(t, 0, true, 102_000));
		Run early = afterFourZeros(t, at(t, 0, true, 101_999));
		try {
			assertEquals(2_000, late.tracker.snapshot().positionMs());
			assertEquals(0, early.tracker.snapshot().positionMs(), "just past the end it may still be the next song on its way");
		} finally {
			late.done();
			early.done();
		}
	}

	@Test
	void aPausedSongOfAPlayerWithNoPositionIsNotStartedOverByTheClock() throws Exception {
		Track t = longSong();
		// paused at 2 s, then still paused much later: nothing plays, so nothing starts over
		Run run = afterFourZeros(t, at(t, 0, false, 2_000), at(t, 0, false, 250_000));
		try {
			Snapshot s = run.tracker.snapshot();
			assertFalse(s.playing());
			assertEquals(2_000, s.positionMs());
		} finally {
			run.done();
		}
	}

	@Test
	void aSongWithNoLengthOfAPlayerWithNoPositionKeepsItsNameCurrentThroughTheStartOverCheck() throws Exception {
		Track t = song("Made Up Song", "Made Up Band", 0);
		Run run = afterFourZeros(t);
		try {
			// no length means no end to start over from; the poll still goes through to the end (the player's name is read)
			run.feedNamed("Another Name", at(t, 0, true, 10_000)).settle();
			assertEquals("Another Name", run.tracker.sourceName());
		} finally {
			run.done();
		}
	}

	@Test
	void zerosAfterRealPositionsStillMakeTheClockRunFromWhereTheyBegan() throws Exception {
		Track t = longSong();
		// a normal start (0, then real positions), and later the player begins saying 0 all the time
		Run run = new Run().feed(at(t, 0, true, 0), at(t, 1000, true, 1000),
				at(t, 0, true, 1500), at(t, 0, true, 2000), at(t, 0, true, 2500), at(t, 0, true, 3000));
		try {
			assertEquals(1500 * MS, run.tracker.snapshot().readAtNanos(), "counted on from the first of the zeros, not stuck at the last read");
		} finally {
			run.done();
		}
	}

	@Test
	void threeZerosInARowAreStillBelievedSoAPauseAtTheTopStaysAtTheTop() throws Exception {
		Track t = longSong();
		Run run = new Run().feed(at(t, 0, true, 0), at(t, 0, true, 500), at(t, 0, true, 1000), at(t, 0, false, 10_000));
		try {
			assertEquals(0, run.tracker.snapshot().positionMs());
			assertFalse(run.tracker.snapshot().playing());
		} finally {
			run.done();
		}
	}

	@Test
	void theNextSongOfAPlayerThatReadsPositionsIsNotTreatedLikeOneThatNeverSaysWhere() throws Exception {
		Track first = longSong();
		Track next = song("Another Song", "Made Up Band", 100_000);
		Run run = afterFourZeros(first, at(next, 0, true, 10_000), at(next, 0, false, 11_000));
		try {
			// it starts at 0 and is paused at 0: that is where it is, however long the song before it said nothing
			assertEquals(0, run.tracker.snapshot().positionMs());
			assertFalse(run.tracker.snapshot().playing());
		} finally {
			run.done();
		}
	}

	@Test
	void aChangeOfPlaybackSpeedWithoutASeekIsTakenIn() throws Exception {
		Track t = longSong();
		// 1x for 10 s, then 2x announced right where the clock is: 10 s -> 15 s read at 15 s
		Run run = new Run().feed(new Snapshot(t, 10_000, true, 10_000 * MS, 1.0), new Snapshot(t, 15_000, true, 15_000 * MS, 2.0));
		try {
			assertEquals(2.0, run.tracker.snapshot().rate());
		} finally {
			run.done();
		}
	}

	// ---- the player bar's source name, seeks, the failure countdown

	@Test
	void theSourceNameFollowsTheSourceWhileTheSongIsHeldThroughEmptyReads() throws Exception {
		Track s = song("Made Up Song", "Made Up Band", 200_000);
		Run run = new Run();
		try {
			run.feedNamed("Spotify", at(s, 1000, true, 1000));
			run.feedNamed("mpv", Snapshot.NOTHING).settle();
			assertEquals("mpv", run.tracker.sourceName());
			assertEquals("Made Up Song", run.tracker.track().title());
		} finally {
			run.done();
		}
	}

	@Test
	void aSeekReachesThePlayerWithTheAskedPosition() throws Exception {
		Run run = new Run();
		try {
			run.tracker.seek(42_000);
			run.settle();
			assertEquals(List.of(42_000L), run.source.seeks);
		} finally {
			run.done();
		}
	}

	@Test
	void aSetupStepAfterRealFailuresStopsTheErrorToastCountdown() throws Exception {
		Run run = new Run();
		try {
			java.lang.reflect.Field since = MediaTracker.class.getDeclaredField("failingSince");
			since.setAccessible(true);
			run.source.failure = new java.io.IOException("boom");
			run.tracker.refresh();
			run.settle();
			assertTrue(since.getLong(run.tracker) != Long.MIN_VALUE, "a real failure starts counting");
			// the player now picks a source that only needs setting up (Spotify Web with no Client ID yet): not a failure
			run.source.failure = SpotifyWebSource.notSetUp("");
			run.tracker.refresh();
			run.settle();
			assertEquals(Long.MIN_VALUE, since.getLong(run.tracker), "a setup step is not a read failure");
		} finally {
			run.done();
		}
	}

	@Test
	void theDemoSongStartsFromTheTopWhenItIsSwitchedOn() throws Exception {
		java.util.concurrent.atomic.AtomicBoolean demoOn = new java.util.concurrent.atomic.AtomicBoolean();
		Scripted source = new Scripted();
		MediaTracker tracker = new MediaTracker(source, demoOn::get);
		try {
			java.lang.reflect.Field f = MediaTracker.class.getDeclaredField("demo");
			f.setAccessible(true);
			((DemoSource) f.get(tracker)).seek(50_000); // the demo's clock has got far along while it was off
			demoOn.set(true);
			tracker.refresh(); // the controls would go to the demo now, so wait on the refresh itself
			long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
			while (tracker.track().isNone()) {
				assertTrue(System.nanoTime() < until, "timed out");
				Thread.onSpinWait();
			}
			assertTrue(tracker.snapshot().positionMs() < 5_000, "position " + tracker.snapshot().positionMs());
		} finally {
			tracker.shutdown();
		}
	}

	@Test
	void aReaderThatTimesOutIsTheInternetsFaultNotThePlayers() {
		Exception e = new java.net.SocketTimeoutException("Read timed out");
		assertTrue(MediaTracker.networkFailure(e));
		assertEquals("Can't reach the internet or Spotify", MediaTracker.failureText(e));
	}
}
