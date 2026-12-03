package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.net.ssl.SSLSession;
import org.junit.jupiter.api.Test;

/** Liked songs read page by page like the library screen does: fake answers only, never the network. */
class SpotifyLibraryPagingTest {
	private static final int SONGS = 10_000;

	private record Reply(int status, HttpHeaders headers, String body) implements HttpResponse<String> {
		static Reply of(int status, String retryAfter, String body) {
			Map<String, List<String>> h = retryAfter == null ? Map.of() : Map.of("Retry-After", List.of(retryAfter));
			return new Reply(status, HttpHeaders.of(h, (a, b) -> true), body);
		}

		public int statusCode() { return status; }
		public HttpRequest request() { return null; }
		public Optional<HttpResponse<String>> previousResponse() { return Optional.empty(); }
		public HttpHeaders headers() { return headers; }
		public String body() { return body; }
		public Optional<SSLSession> sslSession() { return Optional.empty(); }
		public URI uri() { return URI.create("https://api.spotify.com/"); }
		public java.net.http.HttpClient.Version version() { return java.net.http.HttpClient.Version.HTTP_1_1; }
	}

	/** Spotify's /me/tracks answer for {@code offset}, from a list of {@code SONGS} songs numbered 0... */
	private static String likedPage(int offset) {
		StringBuilder items = new StringBuilder();
		for (int i = offset; i < Math.min(SONGS, offset + SpotifyLibrary.PAGE); i++) {
			items.append(items.length() == 0 ? "" : ",")
					.append("{\"track\":{\"id\":\"s").append(i).append("\",\"uri\":\"spotify:track:s").append(i)
					.append("\",\"name\":\"Song ").append(i).append("\",\"duration_ms\":1000}}");
		}
		return "{\"total\":" + SONGS + ",\"offset\":" + offset + ",\"items\":[" + items + "]}";
	}

	private static int offsetOf(String path) {
		return Integer.parseInt(path.substring(path.indexOf("offset=") + 7));
	}

	/** Reads the whole liked list the way the screen does: next page from {@code Page.next()}, repeats dropped. */
	private static List<LibraryItem> readAll(SpotifyLibrary library) throws Exception {
		List<LibraryItem> shown = new ArrayList<>();
		int next = 0;
		while (next >= 0) {
			SpotifyLibrary.Page<LibraryItem> page = library.liked(next).get(60, TimeUnit.SECONDS);
			shown.addAll(SpotifyLibrary.withoutRepeats(shown, page.items()));
			next = page.next();
		}
		return shown;
	}

	@Test
	void tenThousandLikedSongsPageThroughInOrderAndWaitOutARateLimit() throws Exception {
		List<String> asked = new CopyOnWriteArrayList<>();
		AtomicInteger inFlight = new AtomicInteger();
		AtomicInteger overlap = new AtomicInteger();
		long[] limitedAt = new long[1];
		long[] askedAgainAt = new long[1];
		AtomicInteger limits = new AtomicInteger();
		SpotifyLibrary library = new SpotifyLibrary(null, uri -> false, (method, path, json) -> {
			if (inFlight.incrementAndGet() > 1) {
				overlap.incrementAndGet();
			}
			try {
				asked.add(path);
				int offset = offsetOf(path);
				if (offset == 5000 && limits.getAndIncrement() == 0) {
					limitedAt[0] = System.nanoTime();
					return Reply.of(429, "1", "");
				}
				if (offset == 5000) {
					askedAgainAt[0] = System.nanoTime();
				}
				return Reply.of(200, null, likedPage(offset));
			} finally {
				inFlight.decrementAndGet();
			}
		});
		List<LibraryItem> all = readAll(library);
		assertEquals(SONGS, all.size());
		for (int i = 0; i < SONGS; i++) {
			assertEquals("s" + i, all.get(i).id(), "place " + i);
		}
		assertEquals(SONGS / SpotifyLibrary.PAGE + 1, asked.size(), "every page once, the limited one twice");
		assertEquals(0, overlap.get(), "never two requests at once");
		// Mutation: dropping pause(...) in SpotifyLibrary.get asks again at once and turns this red
		assertTrue(askedAgainAt[0] - limitedAt[0] >= 1_000_000_000L, "asked again before Retry-After was up");
	}

	@Test
	void aPageThatFailsMidListIsAFailureNotAShortListAndTheSameOffsetCanBeAskedAgain() throws Exception {
		AtomicInteger failures = new AtomicInteger();
		SpotifyLibrary library = new SpotifyLibrary(null, uri -> false, (method, path, json) -> {
			int offset = offsetOf(path);
			if (offset == 3000 && failures.getAndIncrement() < 2) {
				if (failures.get() == 1) {
					throw new java.net.ConnectException("dropped");
				}
				return Reply.of(503, null, "");
			}
			return Reply.of(200, null, likedPage(offset));
		});
		int next = 0;
		List<LibraryItem> shown = new ArrayList<>();
		Throwable firstFailure = null;
		Throwable secondFailure = null;
		while (next >= 0) {
			try {
				SpotifyLibrary.Page<LibraryItem> page = library.liked(next).get(60, TimeUnit.SECONDS);
				shown.addAll(SpotifyLibrary.withoutRepeats(shown, page.items()));
				next = page.next();
			} catch (java.util.concurrent.ExecutionException e) {
				// What the screen's list does: keeps what it has and the offset, shows the error, asks again
				assertEquals(3000, next, "the failed page is the one asked again");
				assertEquals(3000, shown.size());
				if (firstFailure == null) {
					firstFailure = e.getCause();
				} else {
					secondFailure = e.getCause();
				}
			}
		}
		assertTrue(firstFailure != null && secondFailure != null);
		assertFalse(SpotifyLibrary.errorText(firstFailure).isEmpty());
		assertFalse(SpotifyLibrary.errorText(secondFailure).isEmpty());
		assertEquals(SONGS, shown.size());
	}

	@Test
	void closingTheListMakesNoMoreRequestsNotEvenTheRetryAfterARateLimit() throws Exception {
		CountDownLatch limited = new CountDownLatch(1);
		List<String> asked = new CopyOnWriteArrayList<>();
		SpotifyLibrary library = new SpotifyLibrary(null, uri -> false, (method, path, json) -> {
			asked.add(path);
			if (offsetOf(path) == 0) {
				limited.countDown();
				return Reply.of(429, "25", "");
			}
			return Reply.of(200, null, likedPage(offsetOf(path)));
		});
		CompletableFuture<?> running = library.liked(0);
		CompletableFuture<?> queued = library.liked(50);
		assertTrue(limited.await(30, TimeUnit.SECONDS));
		queued.cancel(true); // the screen closed: Shelf.cancel; the waiting page first, or the freed worker could start it
		running.cancel(true);
		// The one worker thread is free again at once (no 25 s wait), and afterwards it still answers
		assertEquals(50, library.liked(100).get(15, TimeUnit.SECONDS).items().size());
		// Mutation: pausing with Thread.sleep instead of job.get(...) in pause() keeps the worker 25 s and turns this red;
		// asking again after the pause would add offset=0 a second time, and offset=50 was never wanted
		assertEquals(List.of("/me/tracks?limit=50&offset=0", "/me/tracks?limit=50&offset=100"), asked);
	}
}
