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
 * is loaded again. The stand-in server answers the first request with a redirect after a moment; the fake asks the way
 * java.net.http does: an interrupt ends the wait for an answer, and no request starts on an interrupted thread (send()
 * refuses it). The second is what stops a redirect whose answer comes in together with the stop: then the wait may end
 * either way, as java.net.http's own wait for the answer may.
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
	/**
	 * Whether the redirect's answer is already in when the stop comes: the worker is past the wait an interrupt ends (checking
	 * where the redirect leads, a name lookup nothing interrupts), so only the interrupt it keeps can stop the next request.
	 */
	private final AtomicBoolean answerAlreadyIn = new AtomicBoolean();

	private AlbumArt art() {
		AlbumArt art = new AlbumArt(worker, (task, delayMs) -> new FutureTask<>(task, null), on::get);
		art.toImage = image -> BlankImages.blank(); // no native memory in unit tests
		art.fetcher = url -> {
			send(url);
			if (url.contains("slow") && stall.getAndSet(false)) {
				waiting.countDown();
				if (answerAlreadyIn.get()) {
					awaitNotInterrupted(answer);
				} else {
					answer.await(); // the redirect's answer
				}
				send("https://cdn.example/moved.jpg"); // following it
			}
			return new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
		};
		return art;
	}

	/** One request, started as java.net.http's HttpClient.send() starts it: never on an interrupted thread. */
	private void send(String url) throws InterruptedException {
		if (Thread.interrupted()) {
			throw new InterruptedException();
		}
		asked.add(url);
	}

	/** Waits the way code an interrupt doesn't stop does: to the end, keeping the interrupt for what comes next. */
	private static void awaitNotInterrupted(CountDownLatch latch) {
		boolean interrupted = false;
		while (true) {
			try {
				latch.await();
				break;
			} catch (InterruptedException e) {
				interrupted = true;
			}
		}
		if (interrupted) {
			Thread.currentThread().interrupt();
		}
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

	/**
	 * GitHub's Windows machine once had the redirect's answer and the stop come together, and the answer won the wait. The
	 * worker here is always past the wait when the stop comes: the next request must still not go.
	 */
	@Test
	void aRedirectWhoseAnswerIsAlreadyInWhenLyricsGoOffIsNotFollowed() throws Exception {
		answerAlreadyIn.set(true);
		AlbumArt art = art();
		art.load(song("T", "https://img.example/t-slow.jpg"));
		assertTrue(waiting.await(10, TimeUnit.SECONDS));
		on.set(false);
		art.wake();
		answer.countDown();
		settle();
		assertEquals(List.of("https://img.example/t-slow.jpg"), asked, "the redirect is not followed once Lyrics are off");
		assertNull(art.takeIfCurrent(), "nor a cover handed over");
		on.set(true);
		art.wake();
		settle();
		assertEquals(List.of("https://img.example/t-slow.jpg", "https://img.example/t-slow.jpg"), asked,
				"Lyrics back on: the cover is loaded again");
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
