package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import dev.beli.skylyrics.BadServer;
import dev.beli.skylyrics.BadServer.Mode;
import dev.beli.skylyrics.media.Track;

/**
 * A lyrics site that hangs, answers junk or hangs up half way through its answer must never make the game wait: what the
 * game's thread calls (the snapshot, the state, the lyrics, the per-tick wake, a Retry press, a new song) answers at once
 * with "looking" while the lookup is stuck, and the lookup then ends in the calm state (the "can't reach" or "no lyrics
 * found" row), after which the next lookup works. The "hang" is held until the test lets go; that stands in for the real
 * 10 to 20 s timeouts.
 */
class BadNetworkLyricsTest {
	private static final String HIT = "[{\"trackName\":\"A Made-Up Song\",\"duration\":200,\"syncedLyrics\":\"[00:01.00]A made-up line\",\"instrumental\":false}]";
	private static final Track SONG = new Track("A Made-Up Song", "Made Up Band", "Made Up Album", 200_000, "", "spotify");
	private static final Track OTHER = new Track("Another Made-Up Song", "Made Up Band", "Made Up Album", 200_000, "", "spotify");

	@TempDir
	Path cache;

	private BadServer server;
	private LyricsService service;

	@BeforeEach
	void start() throws Exception {
		server = new BadServer();
	}

	@AfterEach
	void stop() throws Exception {
		if (service != null) {
			service.shutdownAndWait(10, TimeUnit.SECONDS);
		}
		server.close();
	}

	private void waitForState(java.util.function.Predicate<LyricsService.State> done, String what) {
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
		while (!done.test(service.state())) {
			assertTrue(System.nanoTime() < until, "timed out waiting for " + what + ", state " + service.state());
			LockSupport.parkNanos(2_000_000);
		}
	}

	/** Everything the game thread asks of the lyrics, once. */
	private void gameFrame() {
		LyricsService.Snapshot snap = service.snapshot();
		assertNotNull(snap.track());
		service.state();
		service.lyrics();
		service.track();
		service.wake(); // the per-tick call
	}

	@ParameterizedTest
	@EnumSource(value = Mode.class, names = {"HANG", "JUNK", "JUNK_BODY", "HALF_BODY"})
	void lrclibThatGoesBadNeverHoldsTheGameAndEndsCalm(Mode mode) throws Exception {
		server.mode(mode);
		LrclibClient site = new LrclibClient("test", server.url("/api"));
		service = new LyricsService(site, cache, attempt -> 600_000);
		service.load(SONG);
		// A hung site keeps it "looking"; a site that answers junk at once may already have ended it calmly on a fast machine
		LyricsService.State first = service.state();
		assertTrue(first == LyricsService.State.LOADING || mode != Mode.HANG
				&& (first == LyricsService.State.ERROR || first == LyricsService.State.NOT_FOUND), "the song starts looking at once, not " + first);
		assertTrue(server.awaitRequests(1, 20_000), "the lookup reached the server");

		if (mode == Mode.HANG) {
			// The lookup is stuck on the server right now: the game's calls all come back at once, still "looking"
			double worst = BadServer.slowestMs(5_000, this::gameFrame);
			assertTrue(worst < BadServer.CALL_BOUND_MS, "a game call took " + worst + " ms while the site hung");
			assertEquals(LyricsService.State.LOADING, service.state());
			assertTrue(service.lyrics().isEmpty());
			// Retry pressed and a new song, both while stuck, return at once too
			assertTrue(BadServer.slowestMs(1, service::retry) < BadServer.CALL_BOUND_MS, "Retry waited for the hung site");
			assertTrue(BadServer.slowestMs(1, () -> service.load(OTHER)) < BadServer.CALL_BOUND_MS, "a new song waited for the hung site");
			assertTrue(BadServer.slowestMs(1, () -> service.load(SONG)) < BadServer.CALL_BOUND_MS, "going back waited for the hung site");
			assertEquals(LyricsService.State.LOADING, service.state());
			server.release(); // the real client's timeout
		}
		// The answer was junk, or came in half, or the hung connection was dropped: the calm "couldn't reach" / "not found"
		waitForState(s -> s == LyricsService.State.ERROR || s == LyricsService.State.NOT_FOUND, "the calm failure state");
		assertTrue(service.lyrics().isEmpty(), "no half-lyrics are shown");
		double after = BadServer.slowestMs(2_000, this::gameFrame);
		assertTrue(after < BadServer.CALL_BOUND_MS, "a game call took " + after + " ms after the failure");

		// The network is back: Retry finds the lyrics
		server.mode(Mode.GOOD);
		server.good(HIT.getBytes(StandardCharsets.UTF_8), "application/json");
		service.retry();
		waitForState(s -> s == LyricsService.State.READY, "lyrics after the site recovered");
		assertFalse(service.lyrics().isEmpty());
	}

	@ParameterizedTest
	@EnumSource(value = Mode.class, names = {"HANG", "JUNK", "JUNK_BODY", "HALF_BODY"})
	void neteaseThatGoesBadNeverHoldsTheGameAndEndsCalm(Mode mode) throws Exception {
		server.mode(mode);
		service = new LyricsService(new NeteaseClient("test", server.url("/api")), cache, attempt -> 600_000);
		service.load(SONG);
		LyricsService.State first = service.state();
		assertTrue(first == LyricsService.State.LOADING || mode != Mode.HANG
				&& (first == LyricsService.State.ERROR || first == LyricsService.State.NOT_FOUND), "the song starts looking at once, not " + first);
		assertTrue(server.awaitRequests(1, 20_000), "the lookup reached the server");
		if (mode == Mode.HANG) {
			double worst = BadServer.slowestMs(5_000, this::gameFrame);
			assertTrue(worst < BadServer.CALL_BOUND_MS, "a game call took " + worst + " ms while the site hung");
			server.release();
		}
		waitForState(s -> s == LyricsService.State.ERROR || s == LyricsService.State.NOT_FOUND, "the calm failure state");
		assertTrue(service.lyrics().isEmpty());
		assertTrue(BadServer.slowestMs(2_000, this::gameFrame) < BadServer.CALL_BOUND_MS);
	}

	@ParameterizedTest
	@EnumSource(value = Mode.class, names = {"HANG", "JUNK_BODY", "HALF_BODY"})
	void bothSitesBadTogetherStillEndCalm(Mode mode) throws Exception {
		server.mode(mode);
		FallbackSource both = new FallbackSource(new LrclibClient("test", server.url("/api")), new NeteaseClient("test", server.url("/api")));
		service = new LyricsService(both, cache, attempt -> 600_000);
		service.load(SONG);
		assertTrue(server.awaitRequests(1, 20_000), "the lookup reached the server");
		if (mode == Mode.HANG) {
			assertTrue(BadServer.slowestMs(5_000, this::gameFrame) < BadServer.CALL_BOUND_MS);
			server.release();
		}
		waitForState(s -> s == LyricsService.State.ERROR || s == LyricsService.State.NOT_FOUND, "the calm failure state");
		assertTrue(BadServer.slowestMs(2_000, this::gameFrame) < BadServer.CALL_BOUND_MS);
	}
}
