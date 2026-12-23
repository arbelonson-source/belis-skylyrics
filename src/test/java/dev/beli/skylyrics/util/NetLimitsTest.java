package dev.beli.skylyrics.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import dev.beli.skylyrics.SameOnEveryVersion;

/**
 * What the game's web requests do against a server that misbehaves, end to end over a real socket: one that accepts and says
 * nothing, one that trickles an endless body, one that sends an endless body at full speed. Every wait must end, and a big
 * body must be cut while it is read, not after it is all in memory.
 */
@SameOnEveryVersion
class NetLimitsTest {
	private ServerSocket server;
	private volatile boolean stop;
	private final AtomicLong written = new AtomicLong();

	@AfterEach
	void close() throws IOException {
		stop = true;
		if (server != null) {
			server.close();
		}
	}

	private interface Behaviour {
		void serve(Socket s, OutputStream out) throws Exception;
	}

	private URI start(Behaviour behaviour) throws IOException {
		server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
		Thread t = new Thread(() -> {
			while (!stop) {
				try {
					Socket s = server.accept();
					Thread h = new Thread(() -> {
						try (s) {
							InputStream in = s.getInputStream();
							// the request's head
							int run = 0;
							while (run < 4) {
								int c = in.read();
								if (c < 0) {
									return;
								}
								run = c == (run % 2 == 0 ? '\r' : '\n') ? run + 1 : c == '\r' ? 1 : 0;
							}
							behaviour.serve(s, s.getOutputStream());
						} catch (Exception ignored) {
							// the client hung up: that is the point
						}
					});
					h.setDaemon(true);
					h.start();
				} catch (IOException e) {
					return;
				}
			}
		});
		t.setDaemon(true);
		t.start();
		return URI.create("http://127.0.0.1:" + server.getLocalPort() + "/x");
	}

	private static HttpClient client() {
		return HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).followRedirects(HttpClient.Redirect.NEVER).build();
	}

	private static final byte[] CHUNKED = "HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\nContent-Type: application/json\r\n\r\n"
			.getBytes(StandardCharsets.US_ASCII);

	@Test
	void aServerThatAcceptsAndSaysNothingEndsTheRequestAtItsTimeLimit() throws Exception {
		URI uri = start((s, out) -> Thread.sleep(30_000));
		HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofMillis(700)).GET().build();
		assertTimeoutPreemptively(Duration.ofSeconds(8), () ->
				assertThrows(HttpTimeoutException.class, () -> Net.getFromSite(client(), request)));
	}

	@Test
	void aServerThatTricklesOneByteAtATimeIsCutOffAtTheBodyLimit() throws Exception {
		URI uri = start((s, out) -> {
			out.write(CHUNKED);
			while (true) {
				out.write("1\r\n{\r\n".getBytes(StandardCharsets.US_ASCII));
				out.flush();
				written.incrementAndGet();
				Thread.sleep(50);
			}
		});
		HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(2)).GET().build();
		assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
			HttpResponse<InputStream> response = Net.getFromSite(client(), request);
			try (InputStream in = response.body()) {
				Net.closeAfter(in, Duration.ofMillis(700));
				assertThrows(IOException.class, () -> Net.readText(in, 2 * 1024 * 1024));
			}
		}, "the trickle held the reader");
	}

	@Test
	void anEndlessBodyAtFullSpeedIsCutAtTheCapWhileItIsRead() throws Exception {
		byte[] chunk = ("10000\r\n" + "x".repeat(0x10000) + "\r\n").getBytes(StandardCharsets.US_ASCII);
		URI uri = start((s, out) -> {
			out.write(CHUNKED);
			while (true) {
				out.write(chunk);
				written.addAndGet(0x10000);
			}
		});
		HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(2)).GET().build();
		assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
			HttpResponse<InputStream> response = Net.getFromSite(client(), request);
			try (InputStream in = response.body()) {
				assertThrows(IOException.class, () -> Net.readText(in, 1024 * 1024));
			}
		});
		Thread.sleep(300);
		assertTrue(written.get() < 64L * 1024 * 1024, "the server could write " + written.get() + " bytes: the reply was not cut while read");
	}

	@Test
	void everyRequestAsksForPlainBodiesAndNeverForCompressedOnes() throws Exception {
		java.util.concurrent.atomic.AtomicReference<String> head = new java.util.concurrent.atomic.AtomicReference<>("");
		server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
		Thread t = new Thread(() -> {
			try (Socket s = server.accept()) {
				byte[] buf = new byte[4096];
				int n = s.getInputStream().read(buf);
				head.set(new String(buf, 0, Math.max(n, 0), StandardCharsets.US_ASCII));
				s.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\n\r\n[]".getBytes(StandardCharsets.US_ASCII));
			} catch (IOException ignored) {
				// test over
			}
		});
		t.setDaemon(true);
		t.start();
		HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.getLocalPort() + "/x")).GET().build();
		try (InputStream in = Net.getFromSite(client(), request).body()) {
			assertEquals("[]", Net.readText(in, 100));
		}
		assertTrue(head.get().startsWith("GET /x"), head.get());
		assertTrue(!head.get().toLowerCase(java.util.Locale.ROOT).contains("accept-encoding"), "asked for compression: " + head.get());
	}
}
