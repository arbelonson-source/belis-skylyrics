package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.media.Track;

/** A song skipped while its lookup is still going goes to no further lyrics site, even when a site ignores being stopped. */
class SkippedLookupTest {
	private static final String SYNCED = "[00:01.00]A made-up line\n[00:05.00]Another made-up line";
	private static final Track SONG = new Track("Paper Lanterns", "Nova Lane", "Night Roads", 180_000, "", "spotify");
	private static final Track NEXT = new Track("Glass Harbour", "Nova Lane", "Night Roads", 200_000, "", "spotify");

	@TempDir
	Path cache;

	private LyricsService service;

	@AfterEach
	void stop() throws InterruptedException {
		if (service != null) {
			service.shutdownAndWait(5, TimeUnit.SECONDS);
		}
	}

	/** Waits for {@code go} and throws away being stopped (an interrupt), as a site whose answer is already in might. */
	private static void ignoringTheStop(CountDownLatch go) throws IOException {
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
		while (System.nanoTime() - until < 0) {
			try {
				if (go.await(20, TimeUnit.SECONDS)) {
					return;
				}
			} catch (InterruptedException swallowed) {
				// the stop is lost here: nothing after this sees it
			}
		}
		throw new IOException("the test never let the site answer");
	}

	@Test
	void aSongSkippedWhileTheMainSiteAnswersGoesToNoOtherSite() throws Exception {
		CountDownLatch mainAsked = new CountDownLatch(1);
		CountDownLatch answer = new CountDownLatch(1);
		List<String> backupAsked = new CopyOnWriteArrayList<>();
		LyricsSource main = track -> {
			if (track.title().equals(SONG.title())) {
				mainAsked.countDown();
				ignoringTheStop(answer);
			}
			return LrclibClient.Result.NOT_FOUND; // nothing: the backup would be asked next
		};
		LyricsSource backup = track -> {
			backupAsked.add(track.key());
			return new LrclibClient.Result(SYNCED, null, false);
		};
		service = new LyricsService(new FallbackSource(main, backup), cache, attempt -> 30);
		service.load(SONG);
		assertTrue(mainAsked.await(20, TimeUnit.SECONDS), "the lookup started");
		service.load(NEXT); // the player skips to the next song
		answer.countDown();
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
		while (service.state() != LyricsService.State.READY) {
			assertTrue(System.nanoTime() < until, "timed out waiting for the next song's lyrics");
			Thread.sleep(5);
		}
		assertTrue(service.awaitIdle(10, TimeUnit.SECONDS));
		assertEquals(List.of(NEXT.key()), backupAsked, "only the song playing went to the backup");
		assertEquals(NEXT, service.track());
	}
}
