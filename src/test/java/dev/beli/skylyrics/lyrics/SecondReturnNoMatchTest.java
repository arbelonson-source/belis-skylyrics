package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.SkyLyricsClient;
import dev.beli.skylyrics.media.MediaSource;
import dev.beli.skylyrics.media.MediaTracker;
import dev.beli.skylyrics.media.Snapshot;
import dev.beli.skylyrics.media.Track;

/**
 * The saved player (Spotify) goes away, a fallback player (VLC) takes over, and Spotify comes back twice: first with the
 * song it had, then, paused, with a song no lyrics site knows. The last song's lines must not stay on show for the new
 * one, neither while it is being looked up nor once the answer is "no lyrics", paused or playing. Wired as the game wires
 * it: the tracker's song news goes through {@link SkyLyricsClient#listen} to {@link LyricsService#load}.
 */
class SecondReturnNoMatchTest {
	private static final String SYNCED_A = "[00:01.00]Paper lanterns over the bay\n[00:05.00]Counting the lights as they go";
	private static final String SYNCED_V = "[00:01.00]Copper wires hum in the rain\n[00:05.00]Nobody answers the phone";

	private static final Track SPOTIFY_A = new Track("Lantern Bay", "Nova Lane", "", 200_000, "", "spotify");
	private static final Track VLC_V = new Track("Copper Rain", "Iron Field", "", 210_000, "", "vlc");
	private static final Track SPOTIFY_B = new Track("Unheard Of", "Nobody Knows", "", 190_000, "", "spotify");

	/** One player reading at a time, as the chosen source gives it: whatever the test set last. */
	private static final class Players implements MediaSource {
		private volatile Snapshot now = Snapshot.NOTHING;

		void show(Track track, boolean playing) {
			now = new Snapshot(track, 1000, playing, System.nanoTime());
		}

		@Override
		public Snapshot poll() {
			return now;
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
			return "Players";
		}
	}

	@TempDir
	Path cache;

	private final Players players = new Players();
	private final List<Track> asked = new CopyOnWriteArrayList<>();
	private MediaTracker tracker;
	private LyricsService service;

	@AfterEach
	void stop() {
		if (tracker != null) {
			tracker.shutdown();
		}
		if (service != null) {
			service.shutdown();
		}
	}

	private static void waitFor(String what, BooleanSupplier done) throws InterruptedException {
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
		while (!done.getAsBoolean()) {
			assertTrue(System.nanoTime() < until, "timed out waiting for " + what);
			Thread.sleep(5);
		}
	}

	/** The player now reads {@code track}; waits until the tracker follows it. */
	private void play(Track track, boolean playing) throws InterruptedException {
		players.show(track, playing);
		tracker.refresh();
		waitFor(track.title() + " followed", () -> tracker.track().sameSong(track) && tracker.playing() == playing);
	}

	/** Waits until {@code track}'s lyrics, with {@code words} in them, are the ones loaded. */
	private void sung(Track track, String words) throws InterruptedException {
		waitFor(track.title() + "'s lyrics", () -> {
			LyricsService.Snapshot s = service.snapshot();
			return s.track().sameSong(track) && s.state() == LyricsService.State.READY && sings(s.lyrics(), words);
		});
	}

	/** Waits until the lookup for {@code track} has said "no lyrics". */
	private LyricsService.Snapshot notFound(Track track) throws InterruptedException {
		waitFor(track.title() + "'s \"no lyrics\"", () -> {
			LyricsService.Snapshot s = service.snapshot();
			return s.track().sameSong(track) && s.state() == LyricsService.State.NOT_FOUND;
		});
		return service.snapshot();
	}

	/** What the sky and the bar draw now: the lyrics for the song the tracker follows. */
	private Lyrics drawn() {
		return service.snapshot().forSong(tracker.track()).lyrics();
	}

	private static boolean sings(Lyrics lyrics, String words) {
		return lyrics.lines().stream().anyMatch(l -> l.text().contains(words));
	}

	@Test
	void theSecondReturnWithNoMatchShowsNoOldLines() throws InterruptedException {
		service = new LyricsService(track -> {
			asked.add(track);
			return switch (track.title()) {
				case "Lantern Bay" -> new LrclibClient.Result(SYNCED_A, null, false);
				case "Copper Rain" -> new LrclibClient.Result(SYNCED_V, null, false);
				default -> LrclibClient.Result.NOT_FOUND;
			};
		}, cache, failures -> 30);
		tracker = new MediaTracker(players, () -> false);
		SkyLyricsClient.listen(tracker, t -> { }, t -> { }, service::load, () -> { });

		play(SPOTIFY_A, true);
		sung(SPOTIFY_A, "Paper lanterns");
		play(VLC_V, true); // Spotify closed: the fallback takes over
		sung(VLC_V, "Copper wires");
		play(SPOTIFY_A, true); // first return, the same song
		sung(SPOTIFY_A, "Paper lanterns");
		assertTrue(sings(drawn(), "Paper lanterns"));
		play(VLC_V, true); // gone again
		sung(VLC_V, "Copper wires");

		// Second return: paused, on a song no site knows
		play(SPOTIFY_B, false);
		Lyrics meanwhile = drawn();
		assertFalse(sings(meanwhile, "Copper wires") || sings(meanwhile, "Paper lanterns"), "an old song's lines were drawn for the new one");

		LyricsService.Snapshot answer = notFound(SPOTIFY_B);
		assertTrue(answer.lyrics().isEmpty(), "the last song's lyrics stayed with \"no lyrics\": " + answer.lyrics().lines());
		assertTrue(drawn().isEmpty());
		assertEquals(SPOTIFY_B.title(), asked.get(asked.size() - 1).title());

		play(SPOTIFY_B, true); // resumed
		assertTrue(drawn().isEmpty(), "lines came back on resume: " + drawn().lines());
		assertEquals(LyricsService.State.NOT_FOUND, service.state());
	}
}
