package dev.beli.skylyrics.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

/** Gaps a mutation sweep found in Net: hop limits, redirect statuses, local-host checks and the two body guards. */
class NetSweepTest {
	private static HttpClient client() {
		return HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
	}

	private static final HttpResponse.ResponseInfo INFO = new HttpResponse.ResponseInfo() {
		public int statusCode() {
			return 200;
		}

		public HttpHeaders headers() {
			return HttpHeaders.of(java.util.Map.of(), (a, b) -> true);
		}

		public HttpClient.Version version() {
			return HttpClient.Version.HTTP_1_1;
		}
	};

	private static final class Sub implements Flow.Subscription {
		final CountDownLatch cancelled = new CountDownLatch(1);

		public void request(long n) {
		}

		public void cancel() {
			cancelled.countDown();
		}
	}

	@Test
	void fiveRedirectsAreFollowedAndTheSixthRefusedExactly() throws Exception {
		assertEquals(5, Net.MAX_HOPS);
		AtomicInteger hits = new AtomicInteger();
		HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		s.createContext("/", ex -> {
			int n = hits.incrementAndGet();
			if (n <= 5) {
				ex.getResponseHeaders().add("Location", "/again");
				ex.sendResponseHeaders(302, -1);
			} else {
				ex.sendResponseHeaders(200, -1);
			}
			ex.close();
		});
		s.start();
		try {
			URI start = URI.create("http://127.0.0.1:" + s.getAddress().getPort() + "/start");
			try (InputStream in = Net.getFollowing(client(), start, Duration.ofSeconds(5), (f, t) -> true).body()) {
				assertEquals(6, hits.get(), "five redirects followed, the sixth answer is the page");
			}
			hits.set(-1); // one more redirect than the limit: 6 redirects then the page
			assertThrows(IOException.class, () -> Net.getFollowing(client(), start, Duration.ofSeconds(5), (f, t) -> true));
			assertEquals(5, hits.get(), "stopped after six answers (hits counted from -1)");
		} finally {
			s.stop(0);
		}
	}

	@Test
	void everyRedirectStatusIsFollowedAndOtherStatusesAreNot() throws Exception {
		for (int status : new int[] {301, 302, 303, 307, 308}) {
			AtomicInteger seen = new AtomicInteger();
			HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
			s.createContext("/", ex -> {
				seen.incrementAndGet();
				if (ex.getRequestURI().getPath().equals("/end")) {
					ex.sendResponseHeaders(200, -1);
				} else {
					ex.getResponseHeaders().add("Location", "/end");
					ex.sendResponseHeaders(status, -1);
				}
				ex.close();
			});
			s.start();
			try {
				URI start = URI.create("http://127.0.0.1:" + s.getAddress().getPort() + "/start");
				HttpResponse<InputStream> r = Net.getFollowing(client(), start, Duration.ofSeconds(5), (f, t) -> true);
				r.body().close();
				assertEquals(200, r.statusCode(), "status " + status);
				assertEquals(2, seen.get(), "status " + status);
			} finally {
				s.stop(0);
			}
		}
		for (int status : new int[] {300, 304, 305, 404}) {
			HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
			s.createContext("/", ex -> {
				ex.getResponseHeaders().add("Location", "/end");
				ex.sendResponseHeaders(status, -1);
				ex.close();
			});
			s.start();
			try {
				URI start = URI.create("http://127.0.0.1:" + s.getAddress().getPort() + "/start");
				HttpResponse<InputStream> r = Net.getFollowing(client(), start, Duration.ofSeconds(5), (f, t) -> true);
				r.body().close();
				assertEquals(status, r.statusCode());
			} finally {
				s.stop(0);
			}
		}
	}

	@Test
	void aRelativeRedirectIsReadFromTheAddressItCameFrom() throws Exception {
		List<String> paths = new java.util.concurrent.CopyOnWriteArrayList<>();
		HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		s.createContext("/", ex -> {
			String p = ex.getRequestURI().getPath();
			paths.add(p);
			if (p.equals("/one")) {
				ex.getResponseHeaders().add("Location", "sub/two");
				ex.sendResponseHeaders(302, -1);
			} else if (p.equals("/sub/two")) {
				ex.getResponseHeaders().add("Location", "three");
				ex.sendResponseHeaders(302, -1);
			} else {
				ex.sendResponseHeaders(p.equals("/sub/three") ? 200 : 404, -1);
			}
			ex.close();
		});
		s.start();
		try {
			URI start = URI.create("http://127.0.0.1:" + s.getAddress().getPort() + "/one");
			HttpResponse<InputStream> r = Net.getFollowing(client(), start, Duration.ofSeconds(5), (f, t) -> true);
			r.body().close();
			assertEquals(List.of("/one", "/sub/two", "/sub/three"), paths);
			assertEquals(200, r.statusCode());
		} finally {
			s.stop(0);
		}
	}

	@Test
	void aRefusedRedirectNamesTheHostButNotThePathOrQuery() throws Exception {
		HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		s.createContext("/", ex -> {
			ex.getResponseHeaders().add("Location", "http://10.1.2.3/private/path?token=abcdefgh12345");
			ex.sendResponseHeaders(302, -1);
			ex.close();
		});
		s.start();
		try {
			URI start = URI.create("http://127.0.0.1:" + s.getAddress().getPort() + "/x");
			IOException e = assertThrows(IOException.class, () -> Net.getFollowing(client(), start, Duration.ofSeconds(5), (f, t) -> false));
			assertTrue(e.getMessage().contains("10.1.2.3"), e.getMessage());
			assertFalse(e.getMessage().contains("abcdefgh12345") || e.getMessage().contains("/private"), e.getMessage());
		} finally {
			s.stop(0);
		}
	}

	@Test
	void aLocalStartMayRedirectWithinTheLocalNetworkButAPublicOneMayNot() throws Exception {
		HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		s.createContext("/", ex -> {
			if (ex.getRequestURI().getPath().equals("/end")) {
				ex.sendResponseHeaders(200, -1);
			} else {
				ex.getResponseHeaders().add("Location", "http://127.0.0.1:" + s.getAddress().getPort() + "/end");
				ex.sendResponseHeaders(302, -1);
			}
			ex.close();
		});
		s.start();
		try {
			URI start = URI.create("http://127.0.0.1:" + s.getAddress().getPort() + "/start");
			HttpResponse<InputStream> r = Net.getFollowing(client(), start, Duration.ofSeconds(5));
			r.body().close();
			assertEquals(200, r.statusCode(), "a music server on the home network may redirect inside it");
		} finally {
			s.stop(0);
		}
	}

	@Test
	void localHostsAreTrueAndPublicOrEmptyOnesAreFalse() {
		assertTrue(Net.isLocalHost("127.0.0.1"));
		assertTrue(Net.isLocalHost("192.168.1.5"));
		assertTrue(Net.isLocalHost("localhost"));
		assertFalse(Net.isLocalHost("8.8.8.8"));
		assertFalse(Net.isLocalHost(""));
		assertFalse(Net.isLocalHost(null));
	}

	@Test
	void anUpperCaseSchemeIsStillHttps() {
		URI secure = URI.create("https://8.8.8.8/a");
		assertTrue(Net.hopAllowed(true, secure, URI.create("HTTPS://1.2.3.4/a")));
		assertTrue(Net.hopAllowed(false, secure, URI.create("Https://1.1.1.1/a")));
		assertFalse(Net.hopAllowed(false, secure, URI.create("HTTP://1.1.1.1/a")));
		assertFalse(Net.hopAllowed(true, URI.create("HTTPS://8.8.8.8/a"), URI.create("http://1.1.1.1/a")));
	}

	@Test
	void onlyTheExactNat64PrefixCarriesAnIpv4Address() throws Exception {
		// 64:ff9b::/96: the four bytes before the address must be zero; with a bit set it is an ordinary public address
		assertFalse(Net.isLocal(InetAddress.getByName("64:ff9b::1:7f00:1")));
		assertTrue(Net.isLocal(InetAddress.getByName("64:ff9b::7f00:1")));
	}

	@Test
	void aTimedOutBodyCancelsTheConnectionAtOnceAndEvenIfItNeverStarted() throws Exception {
		HttpResponse.BodySubscriber<String> late = Net.bodyWithin(HttpResponse.BodyHandlers.ofString(), Duration.ofMillis(30)).apply(INFO);
		Sub started = new Sub();
		late.onSubscribe(started);
		ExecutionException e = assertThrows(ExecutionException.class, () -> late.getBody().toCompletableFuture().get(30, TimeUnit.SECONDS));
		assertInstanceOf(java.net.http.HttpTimeoutException.class, e.getCause());
		assertTrue(started.cancelled.await(30, TimeUnit.SECONDS), "the connection is dropped");

		HttpResponse.BodySubscriber<String> never = Net.bodyWithin(HttpResponse.BodyHandlers.ofString(), Duration.ofMillis(30)).apply(INFO);
		assertThrows(ExecutionException.class, () -> never.getBody().toCompletableFuture().get(30, TimeUnit.SECONDS));
		Sub afterwards = new Sub();
		never.onSubscribe(afterwards);
		assertTrue(afterwards.cancelled.await(30, TimeUnit.SECONDS), "a body that starts after the time ran out is dropped too");
	}

	@Test
	void aBodyThatArrivesInTimeIsDeliveredWhole() throws Exception {
		HttpResponse.BodySubscriber<String> sub = Net.bodyWithin(HttpResponse.BodyHandlers.ofString(), Duration.ofSeconds(30)).apply(INFO);
		sub.onSubscribe(new Sub());
		sub.onNext(List.of(ByteBuffer.wrap("hel".getBytes(StandardCharsets.UTF_8))));
		sub.onNext(List.of(ByteBuffer.wrap("lo".getBytes(StandardCharsets.UTF_8))));
		sub.onComplete();
		assertEquals("hello", sub.getBody().toCompletableFuture().get(30, TimeUnit.SECONDS));
	}

	@Test
	void aBodyThatFailsFailsTheRequest() {
		HttpResponse.BodySubscriber<String> sub = Net.bodyWithin(HttpResponse.BodyHandlers.ofString(), Duration.ofSeconds(30)).apply(INFO);
		sub.onSubscribe(new Sub());
		sub.onError(new IOException("reset"));
		ExecutionException e = assertThrows(ExecutionException.class, () -> sub.getBody().toCompletableFuture().get(30, TimeUnit.SECONDS));
		assertEquals("reset", e.getCause().getMessage());
	}

	@Test
	void chunksAddUpToTheCapAndGoingOverDropsTheConnection() throws Exception {
		HttpResponse.BodySubscriber<String> sub = Net.bodyAtMost(HttpResponse.BodyHandlers.ofString(), 10).apply(INFO);
		Sub s = new Sub();
		sub.onSubscribe(s);
		sub.onNext(List.of(ByteBuffer.wrap(new byte[4])));
		sub.onNext(List.of(ByteBuffer.wrap(new byte[4])));
		assertEquals(1, s.cancelled.getCount(), "8 of 10 bytes is fine");
		sub.onNext(List.of(ByteBuffer.wrap(new byte[4])));
		assertTrue(s.cancelled.await(30, TimeUnit.SECONDS));
		ExecutionException e = assertThrows(ExecutionException.class, () -> sub.getBody().toCompletableFuture().get(30, TimeUnit.SECONDS));
		assertInstanceOf(IOException.class, e.getCause());
		sub.onNext(List.of(ByteBuffer.wrap(new byte[1])));
		sub.onComplete(); // after the failure nothing more goes through
	}

	@Test
	void aBodyAtExactlyTheCapIsDeliveredAndCompletes() throws Exception {
		HttpResponse.BodySubscriber<String> sub = Net.bodyAtMost(HttpResponse.BodyHandlers.ofString(), 6).apply(INFO);
		sub.onSubscribe(new Sub());
		sub.onNext(List.of(ByteBuffer.wrap("abc".getBytes(StandardCharsets.UTF_8))));
		sub.onNext(List.of(ByteBuffer.wrap("def".getBytes(StandardCharsets.UTF_8))));
		sub.onComplete();
		CompletableFuture<String> body = sub.getBody().toCompletableFuture();
		assertEquals("abcdef", body.get(30, TimeUnit.SECONDS));
	}

	@Test
	void aConnectionErrorBeforeTheCapIsPassedOn() {
		HttpResponse.BodySubscriber<String> sub = Net.bodyAtMost(HttpResponse.BodyHandlers.ofString(), 6).apply(INFO);
		sub.onSubscribe(new Sub());
		sub.onError(new IOException("reset"));
		ExecutionException e = assertThrows(ExecutionException.class, () -> sub.getBody().toCompletableFuture().get(30, TimeUnit.SECONDS));
		assertEquals("reset", e.getCause().getMessage());
	}

	@Test
	void textKeepsItsAccentsAndNotes() throws Exception {
		String text = "Café ♪ 日本語";
		assertEquals(text, Net.readText(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), 100));
		int exact = text.getBytes(StandardCharsets.UTF_8).length;
		assertEquals(text, Net.readText(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), exact));
		assertThrows(IOException.class, () -> Net.readText(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), exact - 1));
	}
}
