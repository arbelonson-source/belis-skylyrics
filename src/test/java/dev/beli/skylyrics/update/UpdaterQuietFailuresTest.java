package dev.beli.skylyrics.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import javax.net.ssl.SSLHandshakeException;

import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

import dev.beli.skylyrics.LogCapture;
import dev.beli.skylyrics.config.SkyLyricsConfig.Updates;

/**
 * The update check where the player can do nothing about it: GitHub blocked or answering with a login page, the API rate
 * limit, a release without a jar for this Minecraft. At most one quiet line each, no trace, no notice. The check runs
 * once per game start (no timer), so a failed one is never retried in a loop.
 */
class UpdaterQuietFailuresTest {
	private static final java.util.function.Predicate<java.net.URI> LOCAL = u -> "127.0.0.1".equals(u.getHost());

	private static long updateLines(LogCapture log) {
		return log.lines().stream().filter(l -> l.contains("Update check") || l.contains("has no jar")).count();
	}

	private static HttpServer server(int status, String contentType, String body, String... headers) throws Exception {
		HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		s.createContext("/", ex -> {
			byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
			ex.getResponseHeaders().add("Content-Type", contentType);
			for (int i = 0; i < headers.length; i += 2) {
				ex.getResponseHeaders().add(headers[i], headers[i + 1]);
			}
			ex.sendResponseHeaders(status, bytes.length);
			ex.getResponseBody().write(bytes);
			ex.close();
		});
		s.start();
		return s;
	}

	private static Updater.Notice lookAt(String url, AtomicInteger asked) throws Exception {
		HttpClient api = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
		return Updater.look(Updates.INSTALL, () -> {
			asked.incrementAndGet();
			return Updater.fetchReply(api, url, LOCAL);
		}, api, null, "0.1.0+1.21.11", "1.21.11", null, id -> null);
	}

	@Test
	void aBlockedNetworkIsOneQuietLineEachAndNoNotice() {
		Exception[] failures = {new ConnectException("Connection refused"), new UnknownHostException("api.github.com"),
				new SSLHandshakeException("PKIX path building failed")};
		for (Exception failure : failures) {
			try (LogCapture log = new LogCapture()) {
				AtomicInteger tries = new AtomicInteger();
				Updater.quietly(() -> {
					tries.incrementAndGet();
					throw failure;
				});
				assertEquals(1, tries.get());
				assertEquals(1, updateLines(log), failure + ": " + log.lines());
				assertTrue(log.lines().stream().noneMatch(l -> l.contains("\tat ") || l.contains("Exception in")), log.lines().toString());
			}
		}
		assertNull(Updater.takeNotice());
	}

	@Test
	void aCaptivePortalPageIsNotAReleaseAndSaysNothingLoud() throws Exception {
		HttpServer s = server(200, "text/html", "<html><body>Sign in to the Wi-Fi</body></html>");
		try (LogCapture log = new LogCapture()) {
			AtomicInteger asked = new AtomicInteger();
			assertNull(lookAt("http://127.0.0.1:" + s.getAddress().getPort() + "/", asked));
			assertEquals(1, asked.get());
			assertTrue(updateLines(log) <= 1, log.lines().toString());
		} finally {
			s.stop(0);
		}
	}

	@Test
	void theRateLimitIsOneQuietLineAndNoNoticeWhatTheStatus() throws Exception {
		for (int status : new int[] {403, 429}) {
			HttpServer s = server(status, "application/json", "{\"message\":\"API rate limit exceeded\"}", "X-RateLimit-Remaining", "0",
					"X-RateLimit-Reset", String.valueOf(System.currentTimeMillis() / 1000 + 3600));
			try (LogCapture log = new LogCapture()) {
				AtomicInteger asked = new AtomicInteger();
				assertNull(lookAt("http://127.0.0.1:" + s.getAddress().getPort() + "/", asked));
				assertEquals(1, asked.get(), "one request, no retry");
				assertEquals(1, updateLines(log), status + ": " + log.lines());
			} finally {
				s.stop(0);
			}
		}
	}

	@Test
	void aNewerReleaseWithoutAJarForThisGameIsNoUpdateNotice() throws Exception {
		String json = "{\"tag_name\":\"v0.2.0\",\"assets\":[{\"name\":\"belis-skylyrics-0.2.0+1.21.4.jar\","
				+ "\"browser_download_url\":\"https://github.com/x/y/releases/download/v0.2.0/belis-skylyrics-0.2.0+1.21.4.jar\"}]}";
		HttpServer s = server(200, "application/json", json);
		try (LogCapture log = new LogCapture()) {
			AtomicInteger asked = new AtomicInteger();
			assertNull(lookAt("http://127.0.0.1:" + s.getAddress().getPort() + "/", asked));
			assertEquals(1, updateLines(log), log.lines().toString());
		} finally {
			s.stop(0);
		}
	}
}
