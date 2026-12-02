package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.Authenticator;
import java.net.CookieHandler;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The library's one background thread must not keep Play waiting behind searches, and dropped searches must not run. */
class SpotifyLibraryQueueTest {
	private static final String ID = "0123456789abcdef0123456789abcdef";

	/** A reply: status, Retry-After seconds (or -1) and body. */
	private record Reply(int status, int retryAfter, String body) {
		static Reply ok(String body) {
			return new Reply(200, -1, body);
		}
	}

	private static final class Net extends HttpClient {
		final List<String> requests = new CopyOnWriteArrayList<>();
		final Function<String, Reply> api;

		Net(Function<String, Reply> api) {
			this.api = api;
		}

		@Override
		@SuppressWarnings("unchecked")
		public <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> handler) {
			boolean token = request.uri().getHost().startsWith("accounts");
			String what = request.method() + " " + request.uri().getPath() + (request.uri().getRawQuery() == null ? "" : "?" + request.uri().getRawQuery());
			Reply reply;
			if (token) {
				reply = Reply.ok("{\"access_token\":\"fresh\",\"expires_in\":3600}");
			} else {
				requests.add(what);
				reply = api.apply(what);
			}
			Reply r = reply;
			HttpHeaders headers = HttpHeaders.of(r.retryAfter < 0 ? Map.of() : Map.of("Retry-After", List.of(String.valueOf(r.retryAfter))), (a, b) -> true);
			return (HttpResponse<T>) new HttpResponse<String>() {
				public int statusCode() { return r.status; }
				public HttpRequest request() { return request; }
				public Optional<HttpResponse<String>> previousResponse() { return Optional.empty(); }
				public HttpHeaders headers() { return headers; }
				public String body() { return r.body; }
				public Optional<SSLSession> sslSession() { return Optional.empty(); }
				public URI uri() { return request.uri(); }
				public Version version() { return Version.HTTP_1_1; }
			};
		}

		@Override public Optional<CookieHandler> cookieHandler() { return Optional.empty(); }
		@Override public Optional<Duration> connectTimeout() { return Optional.empty(); }
		@Override public Redirect followRedirects() { return Redirect.NEVER; }
		@Override public Optional<ProxySelector> proxy() { return Optional.empty(); }
		@Override public SSLContext sslContext() { throw new UnsupportedOperationException(); }
		@Override public SSLParameters sslParameters() { return new SSLParameters(); }
		@Override public Optional<Authenticator> authenticator() { return Optional.empty(); }
		@Override public Version version() { return Version.HTTP_1_1; }
		@Override public Optional<Executor> executor() { return Optional.empty(); }

		@Override
		public <T> CompletableFuture<HttpResponse<T>> sendAsync(HttpRequest request, HttpResponse.BodyHandler<T> handler) {
			throw new UnsupportedOperationException();
		}

		@Override
		public <T> CompletableFuture<HttpResponse<T>> sendAsync(HttpRequest request, HttpResponse.BodyHandler<T> handler,
				HttpResponse.PushPromiseHandler<T> push) {
			throw new UnsupportedOperationException();
		}
	}

	private static SpotifyWebSource signedIn(Path dir, Net net) throws IOException {
		Path login = dir.resolve("login.json");
		Files.writeString(login, "{\"clientId\":\"" + ID + "\",\"refreshToken\":\"r\",\"scopes\":\"\"}");
		SpotifyWebSource source = new SpotifyWebSource(() -> ID, login);
		source.useHttp(net);
		return source;
	}

	private static final LibraryItem SONG = new LibraryItem("a", "spotify:track:a", "A", "", "", "", 0, "");

	/**
	 * Behind the searches Play would wait their 30 s Retry-After twice: clearly longer than the 20 s it is given, which in
	 * turn is far more than starting a song takes on any test machine.
	 */
	@Test
	void playDoesNotWaitBehindARateLimitedSearch(@TempDir Path dir) throws Exception {
		Net net = new Net(what -> what.startsWith("GET") ? new Reply(429, 30, "") : new Reply(204, -1, ""));
		SpotifyLibrary library = new SpotifyLibrary(signedIn(dir, net));
		CompletableFuture<?> one = library.search("one", 0); // sleeps out its Retry-After on the search thread
		CompletableFuture<?> two = library.search("two", 0);
		try {
			CompletableFuture<String> play = library.play(SONG, List.of());
			assertEquals("", play.get(20, TimeUnit.SECONDS));
		} finally {
			one.cancel(true); // a dropped search's wait ends at once
			two.cancel(true);
		}
	}

	@Test
	void aSearchWhoseShelfWasDroppedMakesNoRequest(@TempDir Path dir) throws Exception {
		CountDownLatch started = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		Net net = new Net(what -> {
			if (what.contains("q=first")) {
				started.countDown();
				try {
					release.await(10, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}
			return Reply.ok("{\"tracks\":{\"total\":0,\"offset\":0,\"items\":[]}}");
		});
		SpotifyLibrary library = new SpotifyLibrary(signedIn(dir, net));
		library.search("first", 0);
		assertTrue(started.await(30, TimeUnit.SECONDS));
		CompletableFuture<?> dropped = library.search("second", 0);
		CompletableFuture<?> kept = library.search("third", 0);
		dropped.cancel(true);
		release.countDown();
		kept.get(20, TimeUnit.SECONDS);
		assertTrue(net.requests.stream().anyMatch(r -> r.contains("q=third")));
		assertFalse(net.requests.stream().anyMatch(r -> r.contains("q=second")), net.requests.toString());
	}

	@Test
	void ifSpotifyCantListDevicesTheAppOnThisComputerIsStillTried(@TempDir Path dir) throws Exception {
		Net net = new Net(what -> what.startsWith("PUT") ? new Reply(404, -1, "") : new Reply(500, -1, ""));
		AtomicBoolean opened = new AtomicBoolean();
		SpotifyLibrary library = new SpotifyLibrary(signedIn(dir, net), uri -> {
			opened.set(true);
			return true;
		});
		assertEquals("", library.play(SONG, List.of()).get(20, TimeUnit.SECONDS));
		assertTrue(opened.get());
	}

	@Test
	void aJobThatDiesWithAnErrorStillEndsItsFuture(@org.junit.jupiter.api.io.TempDir Path dir) throws Exception {
		SpotifyWebSource spotify = new SpotifyWebSource(() -> ID, dir.resolve("login.json"));
		java.util.concurrent.atomic.AtomicInteger asked = new java.util.concurrent.atomic.AtomicInteger();
		SpotifyLibrary library = new SpotifyLibrary(spotify, uri -> false, (method, path, json) -> {
			if (asked.incrementAndGet() == 1) {
				throw new StackOverflowError("too deep");
			}
			throw new IOException("second job ran");
		});
		CompletableFuture<?> page = library.liked(0);
		try {
			page.get(10, TimeUnit.SECONDS);
			org.junit.jupiter.api.Assertions.fail("the job failed");
		} catch (java.util.concurrent.ExecutionException e) {
			assertTrue(e.getCause() instanceof StackOverflowError);
		} catch (java.util.concurrent.TimeoutException e) {
			org.junit.jupiter.api.Assertions.fail("the list would stay loading for ever: the job's Error left its future open");
		}
		// And the next job still runs
		try {
			library.liked(0).get(10, TimeUnit.SECONDS);
			org.junit.jupiter.api.Assertions.fail("the second job failed too");
		} catch (java.util.concurrent.ExecutionException e) {
			assertEquals("second job ran", e.getCause().getMessage());
		}
	}
}
