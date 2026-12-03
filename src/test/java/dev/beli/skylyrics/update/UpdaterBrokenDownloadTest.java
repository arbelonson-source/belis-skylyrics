package dev.beli.skylyrics.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A download that breaks on the way (cut connection, an error page with a 200): the old jar stays and nothing else is left in mods. */
class UpdaterBrokenDownloadTest {
	private static final String NAME = "belis-skylyrics-0.2.0+1.21.11.jar";
	private static final String URL = "https://github.com/arbelonson-source/belis-skylyrics/releases/download/v0.2.0/" + NAME;

	@TempDir
	Path dir;

	private static void assumeNotWindows() {
		Assumptions.assumeFalse(System.getProperty("os.name", "").toLowerCase().contains("win"));
	}

	private void assertOnlyOldJar(Path old) throws IOException {
		try (var files = Files.list(dir)) {
			assertEquals(List.of(old.getFileName().toString()), files.map(f -> f.getFileName().toString()).toList(),
					"only the old jar is left in the mods folder");
		}
		assertEquals("old", Files.readString(old));
	}

	/** Mistake caught: the connection drops half way and the half file is kept (or counted as a complete download). */
	@Test
	void aConnectionCutHalfWayLeavesNoFileAndIsNotAComplete200() throws Exception {
		try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
			Thread t = new Thread(() -> {
				try (Socket s = server.accept()) {
					s.getInputStream().read(new byte[4096]);
					OutputStream out = s.getOutputStream();
					out.write(("HTTP/1.1 200 OK\r\nContent-Length: 5000\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
					out.write(new byte[100]);
					out.flush();
				} catch (IOException ignored) {
				}
			});
			t.setDaemon(true);
			t.start();
			HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
			Path part = dir.resolve("x.part");
			Files.createFile(part);
			String url = "http://127.0.0.1:" + server.getLocalPort() + "/jar";
			boolean complete;
			try {
				complete = Updater.fetch(http, url, part, 1_000_000, u -> true);
			} catch (IOException e) {
				complete = false;
			}
			assertFalse(complete, "100 of 5000 bytes is not a complete download");
			assertFalse(Files.exists(part), "no half file is kept");
		}
	}

	/** Mistake caught: a body that fails while it is read (disk full, cut line) leaves the half download or a moved jar in mods. */
	@Test
	void aBodyThatFailsMidReadKeepsTheOldJarAndLeavesNothingElse() throws Exception {
		assumeNotWindows();
		Path old = Files.writeString(dir.resolve("belis-skylyrics-0.1.0+1.21.11.jar"), "old");
		byte[] half = new byte[300];
		HttpClient net = new UpdaterChecksTest.Net(half) {
			@Override
			@SuppressWarnings("unchecked")
			public <T> java.net.http.HttpResponse<T> send(java.net.http.HttpRequest request, java.net.http.HttpResponse.BodyHandler<T> handler) {
				var ok = super.send(request, handler);
				return (java.net.http.HttpResponse<T>) new ForwardingResponse(ok, new InputStream() {
					int n;

					@Override
					public int read() throws IOException {
						if (n++ >= 300) {
							throw new IOException("Connection reset");
						}
						return 7;
					}
				});
			}
		};
		var asset = new UpdateCheck.Asset(NAME, URL, null);
		assertThrows(IOException.class, () -> Updater.install(net, old, asset));
		assertOnlyOldJar(old);
	}

	/** Mistake caught: an HTML error page answered with 200 and no published checksum is installed as the mod. */
	@Test
	void anErrorPageWithA200IsNotInstalledEvenWithoutAChecksum() throws Exception {
		assumeNotWindows();
		Path old = Files.writeString(dir.resolve("belis-skylyrics-0.1.0+1.21.11.jar"), "old");
		byte[] html = "<html><body>Rate limited, try later</body></html>".getBytes(StandardCharsets.UTF_8);
		var asset = new UpdateCheck.Asset(NAME, URL, null);
		boolean installed;
		try {
			installed = Updater.install(new UpdaterChecksTest.Net(html), old, asset);
		} catch (IOException e) {
			installed = false;
		}
		assertFalse(installed);
		assertOnlyOldJar(old);
		assertTrue(Files.exists(old));
	}

	/** A response that hands out another body than the real one. */
	private static final class ForwardingResponse implements java.net.http.HttpResponse<InputStream> {
		private final java.net.http.HttpResponse<?> real;
		private final InputStream body;

		ForwardingResponse(java.net.http.HttpResponse<?> real, InputStream body) {
			this.real = real;
			this.body = body;
		}

		public int statusCode() { return real.statusCode(); }
		public java.net.http.HttpRequest request() { return real.request(); }
		public java.util.Optional<java.net.http.HttpResponse<InputStream>> previousResponse() { return java.util.Optional.empty(); }
		public java.net.http.HttpHeaders headers() { return real.headers(); }
		public InputStream body() { return body; }
		public java.util.Optional<javax.net.ssl.SSLSession> sslSession() { return java.util.Optional.empty(); }
		public java.net.URI uri() { return real.uri(); }
		public java.net.http.HttpClient.Version version() { return real.version(); }
	}
}
