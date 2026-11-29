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
import java.util.concurrent.Executor;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Spotify sometimes plays something it doesn't say what it is: an ad ({@code currently_playing_type} "ad") or what it
 * calls "unknown", with no item. Nothing is shown then, but Spotify still says it plays ({@code is_playing}): play/pause
 * must pause it, and the next song must be asked for every second, as while a song plays, not every 4 s.
 */
class SpotifyUnnamedPlayTest {
	private static final String ID = "0123456789abcdef0123456789abcdef";
	private static final long SEC = 1_000_000_000L;
	private static final String SONG = "{\"is_playing\": true, \"progress_ms\": 60000, \"currently_playing_type\": \"track\","
			+ " \"item\": {\"name\": \"Made Up Song\", \"uri\": \"spotify:track:1\", \"duration_ms\": 200000,"
			+ " \"artists\": [{\"name\": \"Made Up Band\"}], \"album\": {\"name\": \"Album\"}}}";

	private static String unnamed(String type, boolean playing) {
		return "{\"timestamp\": 1700000000000, \"context\": null, \"progress_ms\": 12000, \"item\": null,"
				+ " \"currently_playing_type\": \"" + type + "\", \"is_playing\": " + playing + "}";
	}

	private record Reply(int status, String body) {
	}

	/** Answers each Web API request from {@code answers} in turn (the last one again when they run out). */
	private static final class Net extends HttpClient {
		final List<String> requests = new CopyOnWriteArrayList<>();
		final List<String> answers = new CopyOnWriteArrayList<>();

		@Override
		@SuppressWarnings("unchecked")
		public <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> handler) {
			Reply reply;
			if (request.uri().getHost().startsWith("accounts")) {
				reply = new Reply(200, "{\"access_token\":\"fresh\",\"expires_in\":3600}");
			} else {
				String what = request.method() + " " + request.uri().getPath();
				requests.add(what);
				if (!what.startsWith("GET")) {
					reply = new Reply(204, "");
				} else {
					reply = new Reply(200, answers.size() > 1 ? answers.removeFirst() : answers.getFirst());
				}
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

	private static SpotifyWebSource signedIn(Path dir, Net net) throws IOException {
		Path login = dir.resolve("login.json");
		Files.writeString(login, "{\"clientId\":\"" + ID + "\",\"refreshToken\":\"r\",\"scopes\":\"\"}");
		SpotifyWebSource source = new SpotifyWebSource(() -> ID, login);
		source.useHttp(net);
		return source;
	}

	/** Asks Spotify once more, as the next due poll would. */
	private static Snapshot askAgain(SpotifyWebSource source) throws Exception {
		source.settle(System.nanoTime() - 10 * SEC);
		return source.poll();
	}

	@Test
	void whileAnAdPlaysTheNextSongIsAskedForEverySecond(@TempDir Path dir) throws Exception {
		Net net = new Net();
		net.answers.add(SONG);
		net.answers.add(unnamed("ad", true));
		SpotifyWebSource source = signedIn(dir, net);
		assertTrue(source.poll().playing());
		// The ad: nothing to show, and the quick re-asks after a song's end run out
		for (int i = 0; i <= SpotifyWebSource.RECHECK_POLLS + 1; i++) {
			assertTrue(askAgain(source).track().isNone(), "ask " + i);
		}
		long asked = System.nanoTime();
		askAgain(source);
		assertTrue(source.pollDue(asked + 3 * SEC / 2, true), "Spotify still plays: asked again a second later, not 4 s later");
	}

	@Test
	void somethingSpotifyDoesNotNameIsAskedForEverySecondToo(@TempDir Path dir) throws Exception {
		Net net = new Net();
		net.answers.add(unnamed("unknown", true));
		SpotifyWebSource source = signedIn(dir, net);
		source.poll();
		long asked = System.nanoTime();
		assertTrue(askAgain(source).track().isNone());
		assertTrue(source.pollDue(asked + 3 * SEC / 2, true));
	}

	@Test
	void playPauseWhileAnAdPlaysPausesIt(@TempDir Path dir) throws Exception {
		Net net = new Net();
		net.answers.add(unnamed("ad", true));
		SpotifyWebSource source = signedIn(dir, net);
		source.poll();
		askAgain(source);
		net.requests.clear();
		source.playPause();
		assertEquals(List.of("PUT /v1/me/player/pause"), net.requests, "pause, not play: Play did nothing, it already plays");
	}

	@Test
	void playPauseWhileSomethingSpotifyDoesNotNamePlaysPausesIt(@TempDir Path dir) throws Exception {
		Net net = new Net();
		net.answers.add(unnamed("unknown", true));
		SpotifyWebSource source = signedIn(dir, net);
		source.poll();
		askAgain(source);
		net.requests.clear();
		source.playPause();
		assertEquals(List.of("PUT /v1/me/player/pause"), net.requests);
	}

	@Test
	void aPausedAdIsLeftAtTheIdlePaceAndPlayResumesIt(@TempDir Path dir) throws Exception {
		Net net = new Net();
		net.answers.add(unnamed("ad", false));
		SpotifyWebSource source = signedIn(dir, net);
		source.poll();
		long asked = System.nanoTime();
		askAgain(source);
		assertFalse(source.pollDue(asked + 3 * SEC / 2, true), "paused: every 4 s");
		net.requests.clear();
		source.playPause();
		assertEquals(List.of("PUT /v1/me/player/play"), net.requests);
	}

	@Test
	void whenTheAdEndsWithNothingAfterItTheIdlePaceReturns(@TempDir Path dir) throws Exception {
		Net net = new Net();
		net.answers.add(unnamed("ad", true));
		net.answers.add("{\"is_playing\": false, \"item\": null}");
		SpotifyWebSource source = signedIn(dir, net);
		source.poll();
		askAgain(source); // the ad
		long asked = System.nanoTime();
		askAgain(source); // Spotify stopped
		assertFalse(source.pollDue(asked + 3 * SEC / 2, true));
		net.requests.clear();
		source.playPause();
		assertEquals(List.of("PUT /v1/me/player/play"), net.requests);
	}
}
