package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.media.Track;

/** What the lyric sites' clients do with replies of the wrong shape: a failed try (retried, never saved), not "no lyrics". */
class SiteReplyShapeTest {
	private static final Track TRACK = new Track("A Made-Up Song", "Made Up Band", "Made Up Album", 200_000, "", "spotify");

	private HttpServer server;
	private volatile String body = "";
	private volatile int status = 200;

	@BeforeEach
	void start() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/api", this::answer);
		server.start();
	}

	@AfterEach
	void stop() {
		server.stop(0);
	}

	private void answer(HttpExchange ex) throws IOException {
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		ex.sendResponseHeaders(status, bytes.length);
		try (OutputStream out = ex.getResponseBody()) {
			out.write(bytes);
		}
	}

	private String base() {
		return "http://127.0.0.1:" + server.getAddress().getPort() + "/api";
	}

	@Test
	void aSearchAnswerThatIsAnObjectNotAListIsAFailedTryNotNoLyrics() {
		// Mistake caught: LRCLIB's /search answering 200 with an object (an error JSON, a proxy's page) was read as "no hits",
		// so the song was saved as "No lyrics found" for three days
		LrclibClient client = new LrclibClient("test", base());
		status = 200;
		body = "{\"statusCode\":500,\"message\":\"database is down\"}";
		// the exact lookup (/get) gets the same object, which is no lyrics either; only the search shape is under test
		IOException e = assertThrows(IOException.class, () -> client.find(new Track("A Made-Up Song", "", "", 0, "", "spotify")));
		assertTrue(LyricsService.temporary(e), e.toString());
	}
}
