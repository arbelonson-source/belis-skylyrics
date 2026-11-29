package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.lang.reflect.Field;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A song-library cover whose redirect is refused (into the local network, from https down to http, or out of http
 * altogether) will be refused every time, so it is given up like a cover that isn't there (three tries), not asked for
 * again every two minutes for as long as it is on screen. A redirect loop the same. Network trouble on the way is still
 * tried again for ever and never counted.
 */
class CoverRedirectTest {
	@TempDir
	Path dir;

	private static Field field(Object o, String name) throws Exception {
		Field f = o.getClass().getDeclaredField(name);
		f.setAccessible(true);
		return f;
	}

	private static Object cover(CoverCache cache, String url) throws Exception {
		return ((Map<?, ?>) field(cache, "covers").get(cache)).get(url);
	}

	/**
	 * Asks for the cover {@code times} times, each a retry gap after the last, and waits for each load to end. Returns the
	 * cover's failure count.
	 */
	private static int askRepeatedly(CoverCache cache, String url, int times) throws Exception {
		long later = System.nanoTime();
		for (int i = 0; i < times; i++) {
			later += CoverCache.RETRY_NS * 2;
			cache.get(url, later);
			Object cover = cover(cache, url);
			Field failedAt = field(cover, "failedAt");
			long end = System.nanoTime() + 20_000_000_000L;
			while (failedAt.getLong(cover) == 0 && System.nanoTime() < end) {
				Thread.sleep(5);
			}
			assertNotEquals(0L, failedAt.getLong(cover), "load " + (i + 1) + " never ended");
		}
		return field(cover(cache, url), "failures").getInt(cover(cache, url));
	}

	private static HttpServer redirecting(AtomicInteger asks, String location) throws Exception {
		HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/", ex -> {
			asks.incrementAndGet();
			ex.getResponseHeaders().add("Location", location);
			ex.sendResponseHeaders(302, -1);
			ex.close();
		});
		server.start();
		return server;
	}

	@Test
	void aCoverWhoseRedirectIsRefusedIsGivenUpAfterThreeTries() throws Exception {
		AtomicInteger asks = new AtomicInteger();
		HttpServer server = redirecting(asks, "ftp://127.0.0.1/cover.png"); // refused like one into the LAN or down to http
		CoverCache cache = new CoverCache(dir);
		try {
			String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/cover.png";
			int failures = askRepeatedly(cache, url, 8);
			assertEquals(3, failures, "a refused redirect counts against the cover");
			assertEquals(3, asks.get(), "asked again after it was given up");
		} finally {
			cache.close();
			server.stop(0);
		}
	}

	@Test
	void aCoverCaughtInARedirectLoopIsGivenUpAfterThreeTries() throws Exception {
		AtomicInteger asks = new AtomicInteger();
		HttpServer server = redirecting(asks, "/cover.png");
		CoverCache cache = new CoverCache(dir);
		try {
			String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/cover.png";
			int failures = askRepeatedly(cache, url, 8);
			assertEquals(3, failures, "a redirect loop counts against the cover");
			assertEquals(3 * (dev.beli.skylyrics.util.Net.MAX_HOPS + 1), asks.get(), "asked again after it was given up");
		} finally {
			cache.close();
			server.stop(0);
		}
	}

	@Test
	void aCoverServerThatCantBeReachedIsStillTriedAgainAndNeverCounted() throws Exception {
		int port;
		try (java.net.ServerSocket s = new java.net.ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
			port = s.getLocalPort(); // free again once closed: nothing listens there
		}
		CoverCache cache = new CoverCache(dir);
		try {
			String url = "http://127.0.0.1:" + port + "/cover.png";
			int failures = askRepeatedly(cache, url, 5);
			assertEquals(0, failures, "network trouble doesn't count against the cover");
			assertTrue(cover(cache, url) != null);
		} finally {
			cache.close();
		}
	}
}
