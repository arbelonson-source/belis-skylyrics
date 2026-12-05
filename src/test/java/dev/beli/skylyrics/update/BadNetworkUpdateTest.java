package dev.beli.skylyrics.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import dev.beli.skylyrics.BadServer;
import dev.beli.skylyrics.BadServer.Mode;

/**
 * The update check runs on its own thread; the game's thread only asks, every tick, whether there is a notice to show
 * ({@link Updater#takeNotice}). While the release server hangs, answers junk or hangs up half way, that question answers
 * at once with "nothing", and the check ends as one quiet failure (no notice, nothing thrown out of it); the next check
 * against a working server reads the release.
 */
class BadNetworkUpdateTest {
	private BadServer server;
	private ExecutorService checker;
	private HttpClient api;

	@BeforeEach
	void start() throws Exception {
		server = new BadServer();
		checker = Executors.newSingleThreadExecutor(r -> {
			Thread t = new Thread(r, "SkyLyrics-update test");
			t.setDaemon(true);
			return t;
		});
		api = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build();
	}

	@AfterEach
	void stop() throws Exception {
		server.close();
		checker.shutdownNow();
		assertTrue(checker.awaitTermination(10, TimeUnit.SECONDS));
	}

	@ParameterizedTest
	@EnumSource(value = Mode.class, names = {"HANG", "JUNK", "JUNK_BODY", "HALF_BODY"})
	void aBadReleaseServerNeverHoldsTheTickAndTheCheckEndsQuietly(Mode mode) throws Exception {
		server.mode(mode);
		AtomicReference<Throwable> out = new AtomicReference<>();
		AtomicReference<String> reply = new AtomicReference<>("untouched");
		// What Updater.start's thread does: the check, with a failure turned into one quiet log line
		Future<?> check = checker.submit(() -> Updater.quietly(() -> {
			try {
				reply.set(Updater.fetchReply(api, server.url("/latest"), uri -> false, Duration.ofSeconds(5)));
			} catch (Throwable t) {
				out.set(t);
				throw t;
			}
		}));
		assertTrue(server.awaitRequests(1, 20_000), "the check reached the server");

		// The game's tick, many times, while the check is stuck or failing
		double worst = BadServer.slowestMs(20_000, () -> assertNull(Updater.takeNotice()));
		assertTrue(worst < BadServer.CALL_BOUND_MS, "takeNotice took " + worst + " ms with the server " + mode);
		if (mode == Mode.HANG) {
			server.release(); // the real client's timeout
		}
		check.get(30, TimeUnit.SECONDS); // quietly(): nothing comes out of the check
		assertNull(Updater.takeNotice());
		if (mode == Mode.JUNK_BODY) {
			assertEquals(8, reply.get().length(), "junk that arrives whole is only text, which the release parser then refuses");
		} else {
			assertTrue(out.get() != null || reply.get() == null, "the failure was seen by the check as a failure: " + reply.get());
		}

		// The server is back: the next check reads the release
		server.mode(Mode.GOOD);
		server.good("{\"tag_name\":\"v9.9.9\"}".getBytes(StandardCharsets.UTF_8), "application/json");
		String body = checker.submit(() -> Updater.fetchReply(api, server.url("/latest"), uri -> false, Duration.ofSeconds(5)))
				.get(30, TimeUnit.SECONDS);
		assertEquals("{\"tag_name\":\"v9.9.9\"}", body);
	}
}
