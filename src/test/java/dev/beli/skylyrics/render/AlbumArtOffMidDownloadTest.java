package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.media.Track;

/**
 * Lyrics turned off while a cover is downloading: the download stops at the next game tick, as the lyrics lookup does, so
 * nothing more goes to a cover server (a redirect's next request, the rest of the picture). With Lyrics back on the cover
 * is loaded again. The stand-in server answers the first request with a redirect after a moment; the fake waits for it
 * the way java.net.http does, where an interrupt stops the wait and the request.
 */
class AlbumArtOffMidDownloadTest {
	private final AtomicBoolean on = new AtomicBoolean(true);
	private final List<String> asked = new CopyOnWriteArrayList<>();
	private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "test album art");
		t.setDaemon(true);
		return t;
	});
	/** Whether the next address with "slow" in it waits for {@link #answer}. */
	private final AtomicBoolean stall = new AtomicBoolean(true);
	private final CountDownLatch waiting = new CountDownLatch(1);
	private final CountDownLatch answer = new CountDownLatch(1);

	private AlbumArt art() {
		AlbumArt art = new AlbumArt(worker, (task, delayMs) -> new FutureTask<>(task, null), on::get);
		art.toImage = image -> BlankImages.blank(); // no native memory in unit tests
		art.fetcher = url -> {
			asked.add(url);
			if (url.contains("slow") && stall.getAndSet(false)) {
				waiting.countDown();
				answer.await(); // the redirect's answer
				asked.add("https://cdn.example/moved.jpg"); // following it
			}
			return new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
		};
		return art;
	}

	/** Waits until the worker has done everything handed to it so far. */
	private void settle() throws Exception {
		worker.submit(() -> {
		}).get(10, TimeUnit.SECONDS);
	}

	private static Track song(String title, String art) {
		return new Track(title, "Nova Lane", "", 180_000, art, "spotify");
	}

	/** Puts the cover handed over on show, as the render thread's upload does. */
	private static void upload(AlbumArt art) {
		AlbumArt.Pending cover = art.takeIfCurrent();
		assertNotNull(cover, "a cover was handed over");
		art.markUploaded(cover.gen());
	}

	@AfterEach
	void stop() {
		worker.shutdownNow();
	}

	@Test
	void turningLyricsOffMidDownloadAsksTheCoverServerNothingMore() throws Exception {
		AlbumArt art = art();
		art.load(song("T", "https://img.example/t-slow.jpg"));
		assertTrue(waiting.await(10, TimeUnit.SECONDS));
		on.set(false);
		art.wake(); // the next game tick
		answer.countDown(); // the redirect comes in now
		settle();
		assertEquals(List.of("https://img.example/t-slow.jpg"), asked, "the redirect is not followed once Lyrics are off");
		assertNull(art.takeIfCurrent(), "nor a cover handed over");
		art.wake();
		settle();
		assertEquals(1, asked.size(), "nothing asked while Lyrics stay off");
		on.set(true);
		art.wake();
		settle();
		assertEquals(List.of("https://img.example/t-slow.jpg", "https://img.example/t-slow.jpg"), asked,
				"Lyrics back on: the cover of the song playing is loaded again");
		upload(art);
		assertTrue(art.hasTexture());
	}

	@Test
	void aCorrectedCoverStoppedByLyricsOffLeavesTheSongsFirstCoverOnShow() throws Exception {
		AlbumArt art = art();
		art.load(song("T", "https://img.example/t.jpg"));
		settle();
		upload(art);
		art.load(song("T", "https://img.example/t-large-slow.jpg")); // the player sends a bigger picture a moment later
		assertTrue(waiting.await(10, TimeUnit.SECONDS));
		on.set(false);
		art.wake();
		answer.countDown();
		settle();
		assertEquals(List.of("https://img.example/t.jpg", "https://img.example/t-large-slow.jpg"), asked);
		assertTrue(art.hasTexture(), "T's first cover stays on show");
		on.set(true);
		art.wake();
		settle();
		assertEquals(3, asked.size(), "the bigger picture is loaded once Lyrics are on");
		assertEquals("https://img.example/t-large-slow.jpg", asked.get(2));
		upload(art);
		assertTrue(art.hasTexture());
	}

	@Test
	void aSongThatStartsWhileTheStoppedCoverWaitsGetsItsOwnCover() throws Exception {
		AlbumArt art = art();
		art.load(song("T", "https://img.example/t-slow.jpg"));
		assertTrue(waiting.await(10, TimeUnit.SECONDS));
		on.set(false);
		art.wake();
		answer.countDown();
		settle();
		art.load(song("U", "https://img.example/u.jpg"));
		on.set(true);
		art.wake();
		settle();
		assertEquals(List.of("https://img.example/t-slow.jpg", "https://img.example/u.jpg"), asked, "only the song playing now");
		upload(art);
		assertTrue(art.hasTexture());
	}
}
