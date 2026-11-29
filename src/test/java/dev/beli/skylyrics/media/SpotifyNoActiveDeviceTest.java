package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import java.util.concurrent.Executor;
import java.util.function.Function;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Spotify open on the computer but left paused a while counts as no active device to Spotify's servers: they answer
 * nothing plays (204), and Play gets 404 "No active device found". The song library then starts its song on a device
 * from Spotify's device list; the play key did nothing at all.
 */
class SpotifyNoActiveDeviceTest {
	private static final String ID = "0123456789abcdef0123456789abcdef";
	private static final long SEC = 1_000_000_000L;
	private static final String NO_DEVICE = "{\"error\":{\"status\":404,\"message\":\"Player command failed: No active device found\","
			+ "\"reason\":\"NO_ACTIVE_DEVICE\"}}";
	private static final String DEVICES = "{\"devices\":[{\"id\":\"phone\",\"type\":\"Smartphone\",\"is_active\":false},"
			+ "{\"id\":\"laptop\",\"type\":\"Computer\",\"is_active\":false}]}";

	private record Reply(int status, String body) {
	}

	/** Answers each Web API request ("PUT /v1/me/player/play?device_id=laptop") from {@code api}. */
	private static final class Net extends HttpClient {
		final List<String> requests = new CopyOnWriteArrayList<>();
		final Function<String, Reply> api;

		Net(Function<String, Reply> api) {
			this.api = api;
		}

		@Override
		@SuppressWarnings("unchecked")
		public <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> handler) {
			Reply reply;
			if (request.uri().getHost().startsWith("accounts")) {
				reply = new Reply(200, "{\"access_token\":\"fresh\",\"expires_in\":3600}");
			} else {
				String what = request.method() + " " + request.uri().getPath()
						+ (request.uri().getRawQuery() == null ? "" : "?" + request.uri().getRawQuery());
				requests.add(what);
				reply = api.apply(what);
			}
			Reply r = reply;
			return (HttpResponse<T>) new HttpResponse<String>() {
				public int statusCode() { return r.status; }
				public HttpRequest request() { return request; }
				public Optional<HttpResponse<String>> previousResponse() { return Optional.empty(); }
				public HttpHeaders headers() { return HttpHeaders.of(Map.of(), (a, b) -> true); }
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

	/** Spotify with no active device: nothing plays, Play without a device is refused, Play on a listed device is taken. */
	private static Reply idle(String what, String devices) {
		if (what.startsWith("GET /v1/me/player/currently-playing")) {
			return new Reply(204, "");
		}
		if (what.equals("GET /v1/me/player/devices")) {
			return new Reply(200, devices);
		}
		if (what.startsWith("PUT /v1/me/player/play?device_id=")) {
			return new Reply(204, "");
		}
		return new Reply(404, NO_DEVICE);
	}

	private static SpotifyWebSource signedIn(Path dir, Net net) throws Exception {
		Path login = dir.resolve("login.json");
		Files.writeString(login, "{\"clientId\":\"" + ID + "\",\"refreshToken\":\"r\",\"scopes\":\"\"}");
		SpotifyWebSource source = new SpotifyWebSource(() -> ID, login);
		source.useHttp(net);
		source.poll(); // the access token, and the first reading: nothing plays
		source.settle(System.nanoTime() - 10 * SEC);
		assertTrue(source.poll().track().isNone());
		return source;
	}

	@Test
	void playWithNoActiveDeviceStartsSpotifyOnTheComputer(@TempDir Path dir) throws Exception {
		Net net = new Net(what -> idle(what, DEVICES));
		SpotifyWebSource source = signedIn(dir, net);
		net.requests.clear();
		source.playPause();
		assertEquals(List.of("PUT /v1/me/player/play", "GET /v1/me/player/devices", "PUT /v1/me/player/play?device_id=laptop"),
				net.requests);
		// Taken: what plays is asked for at once and every second for a moment, as after any press Spotify took
		assertTrue(source.pollDue(System.nanoTime(), true));
		source.poll();
		assertTrue(source.pollDue(System.nanoTime() + 3 * SEC / 2, true));
	}

	@Test
	void withNoDeviceListedNothingMoreIsSent(@TempDir Path dir) throws Exception {
		Net net = new Net(what -> idle(what, "{\"devices\":[]}"));
		SpotifyWebSource source = signedIn(dir, net);
		net.requests.clear();
		source.playPause();
		assertEquals(List.of("PUT /v1/me/player/play", "GET /v1/me/player/devices"), net.requests);
	}

	@Test
	void aPlaySpotifyRefusesForAnotherReasonIsNotSentAgain(@TempDir Path dir) throws Exception {
		// No Premium: 403, which another device can't change
		Net net = new Net(what -> what.startsWith("GET") ? idle(what, DEVICES) : new Reply(403,
				"{\"error\":{\"status\":403,\"message\":\"Player command failed: Premium required\",\"reason\":\"PREMIUM_REQUIRED\"}}"));
		SpotifyWebSource source = signedIn(dir, net);
		net.requests.clear();
		source.playPause();
		assertEquals(List.of("PUT /v1/me/player/play"), net.requests);
	}

	@Test
	void onlyPlayLooksForADevice(@TempDir Path dir) throws Exception {
		// Next, Previous and a seek have nothing to act on when nothing is active
		Net net = new Net(what -> idle(what, DEVICES));
		SpotifyWebSource source = signedIn(dir, net);
		net.requests.clear();
		source.next();
		source.previous();
		source.seek(1000);
		assertEquals(List.of("POST /v1/me/player/next", "POST /v1/me/player/previous", "PUT /v1/me/player/seek?position_ms=1000"),
				net.requests);
	}
}
