package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.media.Track;

/**
 * Lyrics turned off while a lyrics site is still being asked about a song: that site asks nothing more either (LRCLIB's
 * searches after its exact lookup, NetEase's lyrics after its search), also in the moment before the next game tick
 * stops the lookup. The made-up sites here turn Lyrics off while they answer, as a player can at any moment.
 */
class LyricsOffMidSiteTest {
	private static final Track SONG = new Track("Paper Lanterns", "Nova Lane", "Night Roads", 180_000, "", "spotify");
	private static final String LRCLIB_HIT = "[{\"trackName\":\"Paper Lanterns\",\"artistName\":\"Nova Lane\",\"duration\":180,"
			+ "\"syncedLyrics\":\"[00:01.00]A made-up line\",\"instrumental\":false}]";
	private static final String NETEASE_SEARCH = "{\"result\":{\"songs\":[{\"id\":7,\"name\":\"Paper Lanterns\",\"duration\":180000,"
			+ "\"artists\":[{\"name\":\"Nova Lane\"}],\"album\":{\"name\":\"Night Roads\"}}]},\"code\":200}";
	private static final String NETEASE_LYRIC = "{\"lrc\":{\"version\":1,\"lyric\":\"[00:01.00]A made-up line\"},\"code\":200}";

	@TempDir
	Path cache;

	private final AtomicBoolean on = new AtomicBoolean(true);
	/** Counts down with each request the sites answer; the one that brings it to 0 turns Lyrics off first. */
	private final AtomicInteger answersUntilOff = new AtomicInteger();
	private final List<String> asked = new CopyOnWriteArrayList<>();
	private HttpServer server;
	private String base;
	private LyricsService service;

	@BeforeEach
	void start() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", this::answer);
		server.start();
		base = "http://127.0.0.1:" + server.getAddress().getPort();
	}

	@AfterEach
	void stop() throws InterruptedException {
		if (service != null) {
			service.shutdownAndWait(5, TimeUnit.SECONDS);
		}
		server.stop(0);
	}

	private void answer(HttpExchange ex) throws IOException {
		String path = ex.getRequestURI().getPath();
		String query = URLDecoder.decode(String.valueOf(ex.getRequestURI().getRawQuery()), StandardCharsets.UTF_8);
		asked.add(path);
		if (answersUntilOff.decrementAndGet() == 0) {
			on.set(false); // the player turns Lyrics off while this answer is on its way
		}
		int status = 200;
		String body = switch (path) {
			case "/lrclib/get" -> {
				status = 404;
				yield "{\"code\":404,\"name\":\"TrackNotFound\",\"message\":\"Failed to find specified track\"}";
			}
			// The title and artist search has nothing; the free-text one finds the song
			case "/lrclib/search" -> query.startsWith("q=") ? LRCLIB_HIT : "[]";
			case "/netease/search/get" -> NETEASE_SEARCH;
			case "/netease/song/lyric" -> NETEASE_LYRIC;
			default -> {
				status = 500;
				yield "{}";
			}
		};
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		ex.sendResponseHeaders(status, bytes.length);
		try (OutputStream out = ex.getResponseBody()) {
			out.write(bytes);
		}
	}

	private static void waitFor(java.util.function.BooleanSupplier done, String what) throws InterruptedException {
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
		while (!done.getAsBoolean()) {
			assertTrue(System.nanoTime() < until, "timed out waiting for " + what);
			Thread.sleep(5);
		}
	}

	/** The lookup has run out: whatever it was going to ask, it has asked. */
	private void settle() throws Exception {
		service.awaitIdle(10, TimeUnit.SECONDS);
	}

	/**
	 * LRCLIB asks up to three times here (the exact lookup, the title and artist search, the free-text search). Lyrics go
	 * off while answer {@code offAt} comes in; no game tick comes before the next request would go.
	 */
	private void lyricsOffWhileLrclibAnswers(int offAt) throws Exception {
		List<String> backupAsked = new CopyOnWriteArrayList<>();
		LyricsSource backup = track -> {
			backupAsked.add(track.key());
			return LrclibClient.Result.NOT_FOUND;
		};
		answersUntilOff.set(offAt);
		service = new LyricsService(new FallbackSource(new LrclibClient("test", base + "/lrclib"), backup), cache, attempt -> 30, on::get);
		service.load(SONG);
		settle();
		assertEquals(offAt, asked.size(), "nothing more went to LRCLIB once Lyrics were off: " + asked);
		assertEquals(List.of(), backupAsked, "nor to the backup site");
		assertEquals(LyricsService.State.IDLE, service.state(), "the song waits for Lyrics, as one that starts while they're off");
		on.set(true);
		service.wake();
		waitFor(() -> service.state() == LyricsService.State.READY, "the lyrics once Lyrics are on");
		assertEquals(offAt + 3, asked.size(), "looked up afresh: " + asked);
		assertFalse(service.lyrics().isEmpty());
	}

	@Test
	void lyricsTurnedOffWhileLrclibAnswersItsExactLookupSendNoSearch() throws Exception {
		lyricsOffWhileLrclibAnswers(1);
	}

	@Test
	void lyricsTurnedOffWhileLrclibAnswersItsFirstSearchSendNoOther() throws Exception {
		lyricsOffWhileLrclibAnswers(2);
	}

	@Test
	void lyricsTurnedOffWhileNeteaseAnswersItsSearchFetchNoLyricsFromIt() throws Exception {
		LyricsSource main = track -> LrclibClient.Result.NOT_FOUND; // LRCLIB has nothing, so the backup is asked
		answersUntilOff.set(1);
		service = new LyricsService(new FallbackSource(main, new NeteaseClient("test", base + "/netease")), cache, attempt -> 30, on::get);
		service.load(SONG);
		settle();
		assertEquals(List.of("/netease/search/get"), asked, "nothing more went to NetEase once Lyrics were off");
		assertEquals(LyricsService.State.IDLE, service.state(), "the song waits for Lyrics");
		on.set(true);
		service.wake();
		waitFor(() -> service.state() == LyricsService.State.READY, "the lyrics once Lyrics are on");
		assertEquals(List.of("/netease/search/get", "/netease/search/get", "/netease/song/lyric"), asked);
	}

	@Test
	void withLyricsOnEveryRequestStillGoes() throws Exception {
		LyricsSource backup = track -> LrclibClient.Result.NOT_FOUND;
		service = new LyricsService(new FallbackSource(new LrclibClient("test", base + "/lrclib"), backup), cache, attempt -> 30, on::get);
		service.load(SONG);
		waitFor(() -> service.state() == LyricsService.State.READY, "the lyrics");
		assertEquals(List.of("/lrclib/get", "/lrclib/search", "/lrclib/search"), asked);
	}
}
