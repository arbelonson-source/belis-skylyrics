package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.media.Track;

/**
 * A proxy set in Java's settings (or the system's, which Java's default selector reads) must carry the lyrics requests: at a
 * school or a company it is the only way out. The "site" here is an address that does not exist; only the proxy, a socket on
 * this computer, can answer for it.
 */
class LyricsProxyTest {
	private static final Track TRACK = new Track("A Made-Up Song", "Made Up Band", "Made Up Album", 200_000, "", "spotify");

	private ProxySelector before;
	private ServerSocket proxy;
	private final List<String> asked = new CopyOnWriteArrayList<>();

	@BeforeEach
	void start() throws IOException {
		before = ProxySelector.getDefault();
		proxy = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
		Thread t = new Thread(() -> {
			while (!proxy.isClosed()) {
				try (Socket s = proxy.accept()) {
					byte[] buf = new byte[8192];
					int n = s.getInputStream().read(buf);
					String head = new String(buf, 0, Math.max(n, 0), StandardCharsets.US_ASCII);
					asked.add(head.lines().findFirst().orElse(""));
					String body = head.contains("netease") || head.contains("163") ? "{\"code\":200}" : "[]";
					s.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Length: " + body.length() + "\r\nConnection: close\r\n\r\n" + body)
							.getBytes(StandardCharsets.US_ASCII));
				} catch (IOException ignored) {
					// closed
				}
			}
		});
		t.setDaemon(true);
		t.start();
		Proxy p = new Proxy(Proxy.Type.HTTP, new InetSocketAddress(InetAddress.getLoopbackAddress(), proxy.getLocalPort()));
		ProxySelector.setDefault(new ProxySelector() {
			@Override
			public List<Proxy> select(URI uri) {
				return List.of(p);
			}

			@Override
			public void connectFailed(URI uri, SocketAddress sa, IOException ioe) {
			}
		});
	}

	@AfterEach
	void stop() throws IOException {
		ProxySelector.setDefault(before);
		proxy.close();
	}

	@Test
	void lrclibGoesThroughTheProxyJavaIsSetUpWith() throws Exception {
		new LrclibClient("test", "http://lyrics-site.invalid/api").find(TRACK);
		assertTrue(!asked.isEmpty() && asked.get(0).startsWith("GET http://lyrics-site.invalid/api/"), "the proxy was asked: " + asked);
	}

	@Test
	void neteaseGoesThroughTheProxyJavaIsSetUpWith() throws Exception {
		try {
			new NeteaseClient("test", "http://netease-site.invalid/api").find(TRACK);
		} catch (IOException ignored) {
			// the made-up answer may not satisfy it: only the way there counts
		}
		assertTrue(!asked.isEmpty() && asked.get(0).startsWith("GET http://netease-site.invalid/api"), "the proxy was asked: " + asked);
	}
}
