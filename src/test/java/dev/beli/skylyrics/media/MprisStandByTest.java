package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.freedesktop.dbus.types.Variant;
import org.junit.jupiter.api.Test;

/**
 * While the demo song or Spotify Web is followed, the Linux reader is not asked. What it kept from before (each player's
 * last answer, a slow player's answer still on its way) is old by the time it is asked again: a player that has stopped
 * meanwhile brought back the song from before, held as if it had only blinked between songs (announced again, its lyrics
 * looked up, for about 2.5 s), and an answer that came in meanwhile was taken for the song playing now.
 */
class MprisStandByTest {
	private static final String BUS = "org.mpris.MediaPlayer2.vlc";

	/** What a player's properties say: {@code title} playing (60 s in), or Stopped. */
	private static Map<String, Variant<?>> properties(String status, String title) {
		Map<String, Variant<?>> meta = Map.of(
				"xesam:title", new Variant<>(title),
				"xesam:artist", new Variant<>(new String[] {"Made Up Band"}, "as"),
				"mpris:length", new Variant<>(200_000_000L),
				"mpris:trackid", new Variant<>(new org.freedesktop.dbus.DBusPath("/song/1")));
		return Map.of("PlaybackStatus", new Variant<>(status), "Position", new Variant<>(60_000_000L),
				"Metadata", new Variant<>(meta, "a{sv}"));
	}

	private static MprisSource source(AtomicReference<String> status) {
		return new MprisSource(() -> "", new MprisSource.Reader() {
			@Override
			public List<String> names() {
				return List.of(BUS);
			}

			@Override
			public MprisSource.Reading read(String busName) {
				return MprisSource.reading(busName, properties(status.get(), "A Made-Up Song"), () -> {
					throw new IllegalStateException("Position is in GetAll");
				});
			}
		});
	}

	/** Polls until a song shows (a busy test machine can miss a poll's wait). */
	private static Snapshot firstSong(MprisSource source) throws Exception {
		Snapshot s = source.poll();
		long giveUp = System.nanoTime() + 20_000_000_000L;
		while (s.track().isNone() && System.nanoTime() < giveUp) {
			Thread.sleep(20);
			s = source.poll();
		}
		return s;
	}

	/** Spotify Web is picked in the Music tab (ChosenSource puts the Linux reader on stand-by), and later the computer's player again. */
	@Test
	void aPlayerThatStoppedMeanwhileDoesNotBringBackTheSongFromBefore() throws Exception {
		AtomicReference<String> status = new AtomicReference<>("Playing");
		MprisSource source = source(status);
		try {
			assertEquals("A Made-Up Song", firstSong(source).track().title());

			source.standBy();
			status.set("Stopped"); // the player stopped while Spotify Web was followed
			Snapshot back = source.poll();
			assertTrue(back.track().isNone(), "the song from before Spotify Web came back: " + back);
		} finally {
			source.close();
		}
	}

	@Test
	void anAnswerThatCameInMeanwhileIsNotTakenForTheSongNow() throws Exception {
		AtomicReference<String> title = new AtomicReference<>("The Song From Before");
		CountDownLatch release = new CountDownLatch(1);
		CountDownLatch firstReadStarted = new CountDownLatch(1);
		CountDownLatch firstReadOver = new CountDownLatch(1);
		AtomicBoolean first = new AtomicBoolean(true);
		MprisSource source = new MprisSource(() -> "", new MprisSource.Reader() {
			@Override
			public List<String> names() {
				return List.of(BUS);
			}

			@Override
			public MprisSource.Reading read(String busName) throws Exception {
				if (!first.getAndSet(false)) {
					return reading(title.get());
				}
				firstReadStarted.countDown();
				try {
					release.await(60, TimeUnit.SECONDS); // busy: answers only after the poll stopped waiting
					return reading(title.get());
				} finally {
					firstReadOver.countDown();
				}
			}

			private MprisSource.Reading reading(String song) {
				return new MprisSource.Reading(BUS, new Track(song, "Made Up Band", "", 200_000, "", "vlc"), 60_000, true, "/song/1");
			}
		});
		source.answerWaitMs = 50;
		try {
			assertTrue(source.poll().track().isNone(), "no answer yet");
			// The player is being asked (on a busy machine the reader thread can start after the poll stopped waiting;
			// a stand-by before that drops the question unasked, and there is no answer from before to test)
			assertTrue(firstReadStarted.await(20, TimeUnit.SECONDS), "the player was asked");
			source.standBy(); // Spotify Web or the demo song is followed now
			release.countDown(); // the slow answer comes in meanwhile: the song from before
			assertTrue(firstReadOver.await(20, TimeUnit.SECONDS));
			title.set("The Song Now"); // ...and the player went on to another song

			assertEquals("The Song Now", firstSong(source).track().title(), "an answer from before the stand-by was taken for the song now");
		} finally {
			release.countDown();
			source.close();
		}
	}

	/** The reader as the tracker uses it; the play key only tells the test that every poll asked for before it has run. */
	private static final class Wrapped implements MediaSource {
		final MprisSource inner;
		volatile CountDownLatch done = new CountDownLatch(1);

		Wrapped(MprisSource inner) {
			this.inner = inner;
		}

		@Override
		public Snapshot poll() throws Exception {
			return inner.poll();
		}

		@Override
		public void playPause() {
			done.countDown();
		}

		@Override
		public void next() {
		}

		@Override
		public void previous() {
		}

		@Override
		public void standBy() {
			inner.standBy();
		}

		@Override
		public String displayName() {
			return inner.displayName();
		}

		@Override
		public void close() {
			inner.close();
		}
	}

	private static void polls(MediaTracker tracker, Wrapped source, int count) throws InterruptedException {
		CountDownLatch done = new CountDownLatch(1);
		source.done = done;
		for (int i = 0; i < count; i++) {
			tracker.refresh();
		}
		tracker.playPause();
		assertTrue(done.await(30, TimeUnit.SECONDS), "timed out");
	}

	@Test
	void leavingTheDemoRestoresThePreferredPlayer() throws Exception {
		String other = "org.mpris.MediaPlayer2.spotify";
		AtomicBoolean demo = new AtomicBoolean();
		AtomicReference<String> preferredTitle = new AtomicReference<>("Before the demo");
		Wrapped source = new Wrapped(new MprisSource(() -> "vlc", new MprisSource.Reader() {
			@Override
			public List<String> names() {
				return List.of(other, BUS);
			}

			@Override
			public MprisSource.Reading read(String busName) {
				String title = BUS.equals(busName) ? preferredTitle.get() : "Another playing song";
				return MprisSource.reading(busName, properties("Playing", title), () -> {
					throw new IllegalStateException("Position is in GetAll");
				});
			}
		}));
		MediaTracker tracker = new MediaTracker(source, demo::get);
		try {
			polls(tracker, source, 2);
			assertEquals("Before the demo", tracker.track().title());

			demo.set(true);
			long giveUp = System.nanoTime() + 20_000_000_000L;
			while (!DemoSource.PLAYER.equals(tracker.track().player()) && System.nanoTime() < giveUp) {
				tracker.refresh();
				Thread.sleep(20);
			}
			assertEquals(DemoSource.PLAYER, tracker.track().player());
			preferredTitle.set("After the demo");

			demo.set(false);
			polls(tracker, source, 2);
			assertEquals("After the demo", tracker.track().title());
			assertEquals("VLC", tracker.sourceName());
		} finally {
			tracker.shutdown();
		}
	}

	/** What the player sees: the demo song turned off brings back a song that isn't playing any more. */
	@Test
	void turningTheDemoSongOffDoesNotAnnounceTheSongFromBeforeAgain() throws Exception {
		AtomicReference<String> status = new AtomicReference<>("Playing");
		AtomicBoolean demo = new AtomicBoolean();
		Wrapped source = new Wrapped(source(status));
		MediaTracker tracker = new MediaTracker(source, demo::get);
		List<String> announced = new CopyOnWriteArrayList<>();
		tracker.onTrackChange(t -> announced.add(t.title()));
		try {
			long giveUp = System.nanoTime() + 20_000_000_000L;
			while (!"A Made-Up Song".equals(tracker.track().title()) && System.nanoTime() < giveUp) {
				polls(tracker, source, 1);
			}
			assertEquals("A Made-Up Song", tracker.track().title());

			demo.set(true);
			// The play key goes to the demo song now, so wait for the demo song to show instead
			giveUp = System.nanoTime() + 20_000_000_000L;
			while (!DemoSource.PLAYER.equals(tracker.track().player()) && System.nanoTime() < giveUp) {
				tracker.refresh();
				Thread.sleep(20);
			}
			assertEquals(DemoSource.PLAYER, tracker.track().player(), "the demo song plays");
			status.set("Stopped"); // the player was stopped during the demo

			announced.clear();
			demo.set(false);
			polls(tracker, source, 1);
			assertFalse(announced.contains("A Made-Up Song"), "the stopped player's old song was announced again: " + announced);
			assertTrue(tracker.track().isNone(), "showing " + tracker.track().title() + " after the demo, nothing plays");
		} finally {
			tracker.shutdown();
		}
	}
}
