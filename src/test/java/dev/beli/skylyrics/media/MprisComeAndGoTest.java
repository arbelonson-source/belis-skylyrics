package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

/**
 * Players that come and go while the reader follows one: a name that comes back with another song before it answers, and
 * a followed player that stops while another keeps playing. Fakes only: no real player or session bus is asked.
 */
class MprisComeAndGoTest {
	private static final String PREFIX = "org.mpris.MediaPlayer2.";
	private static final String CHROMIUM = PREFIX + "chromium.instance1234";
	private static final String SPOTIFY = PREFIX + "spotify";
	private static final String MPV = PREFIX + "mpv";

	private static MprisSource.Reading playing(String busName, String title, long positionMs, boolean playing) {
		String player = MprisSource.playerId(busName);
		return new MprisSource.Reading(busName, new Track(title, "Made Up Band", "", 200_000, "", player), positionMs, playing, "/id");
	}

	private static Snapshot pollUntilSong(MprisSource source) throws Exception {
		Snapshot s = source.poll();
		long giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
		while (s.track().isNone() && System.nanoTime() < giveUp) {
			Thread.sleep(20);
			s = source.poll();
		}
		return s;
	}

	/** Mistake caught: a bus name that left and came back (a restarted browser) showed the old song until the new one answered. */
	@Test
	void aNameThatCameBackDoesNotShowTheSongItHadBeforeItAnswers() throws Exception {
		AtomicReference<List<String>> names = new AtomicReference<>(List.of(CHROMIUM));
		AtomicReference<CountDownLatch> hold = new AtomicReference<>();
		AtomicReference<String> title = new AtomicReference<>("Old Song");
		MprisSource source = new MprisSource(() -> "", new MprisSource.Reader() {
			@Override
			public List<String> names() {
				return names.get();
			}

			@Override
			public MprisSource.Reading read(String busName) throws Exception {
				CountDownLatch latch = hold.get();
				if (latch != null) {
					latch.await(); // the new process is busy starting
				}
				return playing(busName, title.get(), 5000, true);
			}
		});
		CountDownLatch release = new CountDownLatch(1);
		try {
			source.answerWaitMs = 50;
			assertEquals("Old Song", pollUntilSong(source).track().title());

			names.set(List.of()); // quit
			assertTrue(source.poll().track().isNone());

			title.set("New Song");
			hold.set(release);
			names.set(List.of(CHROMIUM)); // the same name again, not answering yet
			for (int i = 0; i < 3; i++) {
				assertTrue(source.poll().track().isNone(), "poll " + i + " shows the song from before the quit");
			}

			release.countDown();
			assertEquals("New Song", pollUntilSong(source).track().title());
		} finally {
			release.countDown();
			source.close();
		}
	}

	/** Mistake caught: after the grace the followed player that stopped kept the lead, or took it back when it played again. */
	@Test
	void aFollowedPlayerThatStopsHandsOverToTheOneStillPlayingForGood() throws Exception {
		AtomicReference<List<String>> names = new AtomicReference<>(List.of(SPOTIFY, MPV));
		Map<String, Boolean> stopped = new ConcurrentHashMap<>();
		MprisSource source = new MprisSource(() -> "", new MprisSource.Reader() {
			@Override
			public List<String> names() {
				return names.get();
			}

			@Override
			public MprisSource.Reading read(String busName) {
				if (busName.equals(SPOTIFY)) {
					return stopped.containsKey(SPOTIFY)
							? new MprisSource.Reading(busName, Track.NONE, 0, false, "")
							: playing(busName, "Spotify Song", 60_000, true);
				}
				return playing(busName, "Mpv Song", 90_000, true);
			}
		});
		try {
			assertEquals("Spotify Song", pollUntilSong(source).track().title());

			stopped.put(SPOTIFY, true);
			// Spotify's song is kept for the grace, standing still, not as if it played on
			for (int i = 0; i < MprisSource.EMPTY_GRACE_POLLS; i++) {
				Snapshot held = source.poll();
				assertEquals("Spotify Song", held.track().title(), "grace poll " + i);
				assertFalse(held.playing(), "the stopped song is kept standing still, grace poll " + i);
			}
			Snapshot handed = source.poll();
			assertEquals("Mpv Song", handed.track().title());
			assertTrue(handed.playing());
			assertEquals(90_000, handed.positionMs(), 1_000, "the new song's own place, not the old one's");

			stopped.clear(); // Spotify plays again: mpv keeps the lead, nothing flips back
			for (int i = 0; i < 4; i++) {
				assertEquals("Mpv Song", source.poll().track().title(), "poll " + i);
			}
		} finally {
			source.close();
		}
	}
}
