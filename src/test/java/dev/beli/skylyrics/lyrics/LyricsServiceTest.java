package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.media.Track;
import dev.beli.skylyrics.SameOnEveryVersion;

@SameOnEveryVersion
class LyricsServiceTest {
	private static final String SYNCED = "[00:01.00]A made-up line\\n[00:05.00]Another made-up line";

	@TempDir
	Path cache;

	private HttpServer server;
	private final List<String> asked = new CopyOnWriteArrayList<>();
	private final CountDownLatch firstSeen = new CountDownLatch(1);
	private final CountDownLatch release = new CountDownLatch(1);
	private volatile boolean holdFirst;
	private volatile boolean emptyOk;
	/** While set, the server hangs up on every request without answering, like a site that is down. */
	private volatile boolean down;
	private volatile String getAnswer = "";
	/** The next this many requests (about {@link #failOnly}, if set) get {@link #failCode}. */
	private final AtomicInteger failures = new AtomicInteger();
	private volatile int failCode = 503;
	private volatile String failOnly = "";
	private String base;
	private int port;
	private LyricsService service;

	@BeforeEach
	void start() throws IOException {
		server = serve(0);
		port = server.getAddress().getPort();
		base = "http://127.0.0.1:" + port + "/api";
		service = new LyricsService(new LrclibClient("test", base), cache);
	}

	private HttpServer serve(int port) throws IOException {
		HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
		s.setExecutor(Executors.newCachedThreadPool());
		s.createContext("/api", this::answer);
		s.start();
		return s;
	}

	/** Same service, but retries after 30 ms instead of seconds. */
	private void fastRetries() {
		service.shutdown();
		service = new LyricsService(new LrclibClient("test", base), cache, attempt -> 30);
	}

	@AfterEach
	void stop() throws InterruptedException {
		release.countDown();
		// Waits for the worker: a cache file it still had open would keep Windows from deleting the test's folder
		service.shutdownAndWait(10, TimeUnit.SECONDS);
		server.stop(0);
	}

	private void answer(HttpExchange ex) throws IOException {
		String query = URLDecoder.decode(ex.getRequestURI().getRawQuery(), StandardCharsets.UTF_8);
		String path = ex.getRequestURI().getPath();
		asked.add(path + "?" + query);
		if (down) {
			ex.close();
			return;
		}
		if (holdFirst && firstSeen.getCount() > 0) {
			firstSeen.countDown();
			try {
				release.await(60, TimeUnit.SECONDS);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}
		String body;
		int code;
		if (query.contains(failOnly) && failures.getAndUpdate(n -> Math.max(0, n - 1)) > 0) {
			code = failCode;
			body = "{}";
		} else if (emptyOk) {
			code = 200;
			body = "";
		} else if (path.endsWith("/get")) {
			code = getAnswer.isEmpty() ? 404 : 200;
			body = getAnswer.isEmpty() ? "{\"code\":404}" : getAnswer;
		} else {
			code = 200;
			body = "[]";
		}
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		ex.sendResponseHeaders(code, bytes.length);
		try (OutputStream out = ex.getResponseBody()) {
			out.write(bytes);
		}
	}

	private static Track track(String title, long lengthMs) {
		return new Track(title, "Made Up Band", "Made Up Album", lengthMs, "", "spotify");
	}

	private static void waitFor(BooleanSupplier done) throws InterruptedException {
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
		while (!done.getAsBoolean()) {
			assertTrue(System.nanoTime() < until, "timed out");
			Thread.sleep(10);
		}
	}

	/**
	 * Lets everything the worker has running, queued or scheduled run out, so a check that nothing more happens needs no
	 * guess at how long that would take. A worker that never goes idle (a retry loop) shows in the checks that follow.
	 */
	private void settle() throws Exception {
		service.awaitIdle(10, TimeUnit.SECONDS);
	}

	private long askedAbout(String title) {
		return asked.stream().filter(a -> a.contains("track_name=" + title + "&") || a.endsWith("track_name=" + title)
				|| a.contains("q=" + title)).count();
	}

	@Test
	void redirectsForbiddenAndBusyAreTemporary() {
		for (int status : new int[] {301, 302, 307, 403, 407, 408, 429, 500, 503, 511}) {
			assertTrue(LyricsService.temporary(new LrclibClient.StatusException(status)), "status " + status);
		}
		for (int status : new int[] {400, 401, 410}) {
			assertFalse(LyricsService.temporary(new LrclibClient.StatusException(status)), "status " + status);
		}
	}

	@Test
	void slowDownAnswersWaitLongerAndHonourRetryAfter() {
		assertEquals(2_000, LyricsService.delayFor(new LrclibClient.StatusException(503), 2_000));
		assertEquals(2_000, LyricsService.delayFor(new LrclibClient.StatusException(302), 2_000));
		assertEquals(6_000, LyricsService.delayFor(new LrclibClient.StatusException(429), 2_000));
		assertEquals(6_000, LyricsService.delayFor(new LrclibClient.StatusException(403), 2_000));
		assertEquals(25_000, LyricsService.delayFor(new LrclibClient.StatusException(429, 25_000), 2_000));
		assertEquals(60_000, LyricsService.delayFor(new LrclibClient.StatusException(429, 900_000), 2_000));
		assertEquals(60_000, LyricsService.delayFor(new LrclibClient.StatusException(403), 45_000));
		assertEquals(10_000, LyricsService.delayFor(new LrclibClient.StatusException(429, 1_000), 10_000));
	}

	@Test
	void savedTextThatParsesToNothingExpiresLikeNotFound() {
		long now = 10L * 24 * 60 * 60 * 1000;
		long old = now - 4L * 24 * 60 * 60 * 1000;
		long recent = now - 60_000;
		Lyrics junk = LyricsService.parse(new LrclibClient.Result("no stamps here", null, false), 200_000);
		assertTrue(junk.isEmpty() && !junk.instrumental());
		assertTrue(LyricsService.keepCached(junk, recent, now));
		assertFalse(LyricsService.keepCached(junk, old, now));
		assertFalse(LyricsService.keepCached(LyricsService.parse(LrclibClient.Result.NOT_FOUND, 0), old, now));

		Lyrics good = LyricsService.parse(new LrclibClient.Result("[00:01.00]words", null, false), 200_000);
		assertTrue(LyricsService.keepCached(good, old, now));
		assertTrue(LyricsService.keepCached(LyricsService.parse(new LrclibClient.Result(null, null, true), 0), old, now));
		// all-notes synced text is an instrumental, which is a real answer
		assertTrue(LyricsService.keepCached(LyricsService.parse(new LrclibClient.Result("[00:00.00] ♪", null, false), 0), old, now));
	}

	@Test
	void unparseableSyncedTextFallsBackToPlain() {
		Lyrics l = LyricsService.parse(new LrclibClient.Result("junk", "line one\nline two", false), 200_000);
		assertFalse(l.isEmpty());
	}

	@Test
	void emptyOkReplyIsRetriedAndNotSaved() throws InterruptedException, IOException {
		fastRetries();
		getAnswer = "";
		emptyOk = true;
		service.load(track("Song One", 200_000));
		waitFor(() -> service.state() == LyricsService.State.ERROR);
		try (var files = Files.list(cache)) {
			assertEquals(0, files.count());
		}
	}

	/**
	 * A work or school proxy that wants a password answers every request 407 (Java's HttpClient hands that answer back
	 * as it is when it has no login to give). That is the network in the way, not a song without lyrics: the Lyrics row
	 * must say the sites can't be reached and keep asking, so the lyrics come once the proxy lets the mod through.
	 */
	@Test
	void aProxyAskingForAPasswordIsRetriedNotNoLyrics() throws InterruptedException, IOException {
		fastRetries();
		getAnswer = "{\"syncedLyrics\":\"" + SYNCED + "\"}";
		failCode = 407;
		failures.set(Integer.MAX_VALUE);
		service.load(track("Song One", 200_000));
		waitFor(() -> service.state() != LyricsService.State.LOADING);
		assertEquals(LyricsService.State.ERROR, service.state(), "the proxy's answer is shown as no lyrics for the song");
		int first = asked.size();
		waitFor(() -> asked.size() > first);
		try (var files = Files.list(cache)) {
			assertEquals(0, files.count(), "nothing is saved for the song while the proxy is in the way");
		}

		failures.set(0); // the proxy lets the mod through now
		waitFor(() -> service.state() == LyricsService.State.READY);
		assertFalse(service.lyrics().isEmpty());
	}

	@Test
	void skippingASongDoesNotWaitForTheSlowRequestBeforeIt() throws Exception {
		getAnswer = "{\"syncedLyrics\":\"" + SYNCED + "\"}";
		holdFirst = true;
		service.load(track("Song One", 200_000));
		assertTrue(firstSeen.await(10, TimeUnit.SECONDS));

		service.load(track("Song Two", 200_000));
		// Song One is held for 10 s; Song Two must be READY long before that is over
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
		while (service.state() != LyricsService.State.READY && System.nanoTime() < until) {
			Thread.sleep(10);
		}
		assertEquals(LyricsService.State.READY, service.state(), "Song Two queued behind the slow Song One");
		assertEquals("Song Two", service.track().title());

		// the cancelled fetch finishing late must not show an error or replace the lyrics (nor a retry it left behind)
		release.countDown();
		settle();
		assertEquals(LyricsService.State.READY, service.state());
		assertEquals("Song Two", service.track().title());
	}

	@Test
	void retriesBackOff() {
		long[] expected = {2_000, 5_000, 10_000, 20_000, 30_000, 45_000, 60_000, 60_000, 60_000};
		for (int i = 0; i < expected.length; i++) {
			assertEquals(expected[i], LyricsService.retryDelayMs(i + 1), "attempt " + (i + 1));
		}
	}

	@Test
	void serverTroubleIsRetriedUntilTheLyricsCome() throws InterruptedException {
		fastRetries();
		getAnswer = "{\"syncedLyrics\":\"" + SYNCED + "\"}";
		failures.set(2); // /get and /search both fail on the first try
		service.load(track("Song One", 200_000));
		waitFor(() -> service.state() == LyricsService.State.READY);
		assertFalse(service.lyrics().isEmpty());
		// a 503 on /get now also tries /search, so one try can take two requests
		assertTrue(asked.size() >= 3, asked.toString());
	}

	@Test
	void tooManyRequestsAndTimeoutsAreRetriedToo() throws InterruptedException {
		fastRetries();
		getAnswer = "{\"syncedLyrics\":\"" + SYNCED + "\"}";
		failCode = 429;
		failures.set(2);
		service.load(track("Song One", 200_000));
		waitFor(() -> service.state() == LyricsService.State.READY);

		down = true; // nobody answering at all (the connection is dropped, no answer comes)
		service.load(track("Song Two", 200_000));
		waitFor(() -> service.state() == LyricsService.State.ERROR);
		down = false;
		waitFor(() -> service.state() == LyricsService.State.READY);
		assertEquals("Song Two", service.track().title());
	}

	@Test
	void serverTroubleIsNotSavedAsNoLyrics() throws InterruptedException, IOException {
		failures.set(1_000);
		service.load(track("Song One", 200_000));
		waitFor(() -> service.state() == LyricsService.State.ERROR);
		try (var files = Files.list(cache)) {
			assertEquals(0, files.count());
		}
	}

	@Test
	void backupLyricsFromAMainOutageAreNotKeptOnDisk() throws Exception {
		java.util.concurrent.atomic.AtomicBoolean mainUp = new java.util.concurrent.atomic.AtomicBoolean();
		AtomicInteger mainAsked = new AtomicInteger();
		java.util.concurrent.atomic.AtomicLong now = new java.util.concurrent.atomic.AtomicLong(1_000_000);
		LrclibClient.Result fromMain = new LrclibClient.Result("[00:01.00]Main version", null, false);
		LrclibClient.Result fromBackup = new LrclibClient.Result(null, "Backup version", false);
		FallbackSource source = new FallbackSource(t -> {
			mainAsked.incrementAndGet();
			if (!mainUp.get()) {
				throw new LrclibClient.StatusException(503);
			}
			return fromMain;
		}, t -> fromBackup, now::get);
		service.shutdown();
		service = new LyricsService(source, cache, attempt -> 30);

		service.load(track("Song One", 200_000));
		waitFor(() -> service.state() == LyricsService.State.READY);
		service.load(track("Song Two", 200_000));
		waitFor(() -> service.track().title().equals("Song Two") && service.state() == LyricsService.State.READY);

		mainUp.set(true);
		now.addAndGet(FallbackSource.SKIP_MAIN_MS + 1);
		int before = mainAsked.get();
		service.load(track("Song One", 200_000));
		waitFor(() -> mainAsked.get() > before);
		waitFor(() -> service.state() == LyricsService.State.READY);
		assertTrue(service.lyrics().lines().get(0).text().contains("Main version"), "still the backup's lyrics");
	}

	/** Saves a found answer for the song the way 0.7.8 did: the same file, but without a version. */
	private Path saveOldVersionFile(Track t, LrclibClient.Result saved) throws Exception {
		return saveOldVersionFile(t, saved, "");
	}

	/** Same, but stamped with the given version text instead of the current one (empty: no version at all). */
	private Path saveOldVersionFile(Track t, LrclibClient.Result saved, String versionText) throws Exception {
		service.shutdown();
		service = new LyricsService(x -> saved, cache);
		service.load(t);
		waitFor(() -> service.state() == LyricsService.State.READY);
		Path file;
		try (var files = Files.list(cache)) {
			file = files.filter(f -> f.toString().endsWith(".json")).findFirst().orElseThrow();
		}
		String json = Files.readString(file);
		assertTrue(json.contains(",\"v\":3"), json);
		Files.writeString(file, json.replace(",\"v\":3", versionText));
		service.shutdown();
		return file;
	}

	private static final Track OLD_SONG = track("Song One", 200_000);
	private static final LrclibClient.Result STANDIN = new LrclibClient.Result(null, "Backup version", false);
	private static final LrclibClient.Result BETTER = new LrclibClient.Result("[00:01.00]Main version", null, false);

	@Test
	void newFilesCarryTheVersion() throws Exception {
		service.shutdown();
		service = new LyricsService(x -> BETTER, cache);
		service.load(OLD_SONG);
		waitFor(() -> service.state() == LyricsService.State.READY);
		try (var files = Files.list(cache)) {
			assertTrue(Files.readString(files.filter(f -> f.toString().endsWith(".json")).findFirst().orElseThrow()).contains("\"v\":3"));
		}
	}

	@Test
	void versionlessLyricsAreShownThenReplacedWhenTheMainSiteHasBetter() throws Exception {
		Path file = saveOldVersionFile(OLD_SONG, STANDIN);
		AtomicInteger asks = new AtomicInteger();
		service = new LyricsService(x -> {
			asks.incrementAndGet();
			return BETTER;
		}, cache);
		service.load(OLD_SONG);
		waitFor(() -> service.state() == LyricsService.State.READY);
		waitFor(() -> service.lyrics().lines().get(0).text().contains("Main version"));
		assertEquals(1, asks.get());
		assertTrue(Files.readString(file).contains("Main version"));
		assertTrue(Files.readString(file).contains("\"v\":3"));
	}

	@Test
	void olderLyricsStayShownWhenTheMainSiteSaysThereAreNoneButTheFileGoes() throws Exception {
		Path file = saveOldVersionFile(OLD_SONG, STANDIN, ",\"v\":2");
		AtomicInteger asks = new AtomicInteger();
		service = new LyricsService(x -> {
			asks.incrementAndGet();
			return LrclibClient.Result.NOT_FOUND;
		}, cache);
		service.load(OLD_SONG);
		waitFor(() -> service.state() == LyricsService.State.READY);
		waitFor(() -> !Files.exists(file));
		settle();
		// this play keeps what it shows
		assertEquals(LyricsService.State.READY, service.state());
		assertFalse(service.lyrics().isEmpty());
		assertEquals(1, asks.get());
		// the next play looks the song up fresh
		service.load(track("Song Two", 200_000));
		waitFor(() -> service.track().title().equals("Song Two") && service.state() != LyricsService.State.LOADING);
		service.load(OLD_SONG);
		waitFor(() -> service.state() == LyricsService.State.NOT_FOUND);
		assertEquals(3, asks.get()); // Song One, Song Two, Song One again
	}

	@Test
	void olderInstrumentalIsReplacedByLyricsTheMainSiteHas() throws Exception {
		Path file = saveOldVersionFile(OLD_SONG, new LrclibClient.Result(null, null, true), ",\"v\":2");
		service = new LyricsService(x -> BETTER, cache);
		service.load(OLD_SONG);
		waitFor(() -> service.state() == LyricsService.State.READY && !service.lyrics().isEmpty());
		assertTrue(service.lyrics().lines().get(0).text().contains("Main version"));
		waitFor(() -> readFile(file).contains("Main version"));
		assertTrue(readFile(file).contains("\"v\":3"));
	}

	@Test
	void olderLyricsAreKeptWhenTheCheckFails() throws Exception {
		Path file = saveOldVersionFile(OLD_SONG, STANDIN, ",\"v\":2");
		String before = readFile(file);
		AtomicInteger asks = new AtomicInteger();
		service = new LyricsService(x -> {
			asks.incrementAndGet();
			throw new java.io.IOException("offline");
		}, cache, attempt -> 30);
		service.load(OLD_SONG);
		waitFor(() -> asks.get() == 1);
		settle();
		assertEquals(before, readFile(file));
		assertEquals(LyricsService.State.READY, service.state());
		assertTrue(service.lyrics().lines().get(0).text().contains("Backup version"));
	}

	private static final LrclibClient.Result PLAIN = new LrclibClient.Result(null, "Only plain words", false);

	/** Saves the answer the usual way, then makes the file look a month old. */
	private Path saveAged(Track t, LrclibClient.Result saved) throws Exception {
		service.shutdown();
		service = new LyricsService(x -> saved, cache);
		service.load(t);
		waitFor(() -> service.state() == LyricsService.State.READY);
		Path file;
		try (var files = Files.list(cache)) {
			file = files.filter(f -> f.toString().endsWith(".json")).findFirst().orElseThrow();
		}
		Files.writeString(file, Files.readString(file).replaceAll("\"savedAt\":\\d+", "\"savedAt\":1000"));
		service.shutdown();
		return file;
	}

	@Test
	void agedPlainLyricsAreShownThenReplacedWhenSyncedOnesAppear() throws Exception {
		Path file = saveAged(OLD_SONG, PLAIN);
		AtomicInteger asks = new AtomicInteger();
		service = new LyricsService(x -> {
			asks.incrementAndGet();
			return BETTER;
		}, cache);
		service.load(OLD_SONG);
		waitFor(() -> service.state() == LyricsService.State.READY);
		waitFor(() -> service.lyrics().lines().get(0).text().contains("Main version"));
		assertEquals(1, asks.get());
		assertTrue(readFile(file).contains("Main version"));
	}

	@Test
	void agedPlainLyricsStayWhenTheNewAskFindsNothingBetterOrFails() throws Exception {
		Path file = saveAged(OLD_SONG, PLAIN);
		// {answer, whether the file is stamped afterwards}: a failure leaves the old stamp, so the next play asks again
		Object[][] cases = {
			{(LyricsSource) x -> LrclibClient.Result.NOT_FOUND, true},
			{(LyricsSource) x -> new LrclibClient.Result(null, "Other plain words", false), true},
			{(LyricsSource) x -> {
				throw new LrclibClient.StatusException(503);
			}, false}};
		for (Object[] c : cases) {
			LyricsSource answer = (LyricsSource) c[0];
			Files.writeString(file, readFile(file).replaceAll("\"savedAt\":\\d+", "\"savedAt\":1000")); // old again
			AtomicInteger asks = new AtomicInteger();
			service = new LyricsService(x -> {
				asks.incrementAndGet();
				return answer.find(x);
			}, cache, attempt -> 30);
			service.load(OLD_SONG);
			waitFor(() -> asks.get() == 1);
			if ((boolean) c[1]) {
				waitFor(() -> savedAt(file) != 1000); // the stamp is written after the ask returns
			} else {
				settle(); // a failed ask writes nothing: a stray write would have happened by the time the worker is idle
			}
			service.shutdownAndWait(5, TimeUnit.SECONDS);
			assertTrue(readFile(file).contains("Only plain words"));
			if ((boolean) c[1]) {
				assertTrue(savedAt(file) > System.currentTimeMillis() - 60_000, "stamped so it isn't asked again for a week");
			} else {
				assertEquals(1000, savedAt(file), "a failed ask leaves the old stamp");
			}
			assertEquals(LyricsService.State.READY, service.state());
			assertTrue(service.lyrics().lines().get(0).text().contains("Only plain words"));
		}
	}

	private static long savedAt(Path file) {
		var m = java.util.regex.Pattern.compile("\"savedAt\":(\\d+)").matcher(readFile(file));
		return m.find() ? Long.parseLong(m.group(1)) : -1;
	}

	private static void stampFile(Path file, long savedAt) throws Exception {
		Files.writeString(file, Files.readString(file).replaceAll("\"savedAt\":\\d+", "\"savedAt\":" + savedAt));
	}

	private static final long DAY_MS = 24L * 60 * 60 * 1000;
	private static final LrclibClient.Result BACKUP_SYNCED = new LrclibClient.Result("[00:01.00]Backup synced", null, false).asFromBackup();

	@Test
	void aWeakAnswerIsAskedAgainOnlyAfterSevenDays() throws Exception {
		Path file = saveAged(OLD_SONG, PLAIN);
		for (int[] c : new int[][] {{6, 0}, {8, 1}}) {
			stampFile(file, System.currentTimeMillis() - c[0] * DAY_MS);
			AtomicInteger asks = new AtomicInteger();
			service = new LyricsService(x -> {
				asks.incrementAndGet();
				return PLAIN;
			}, cache);
			service.load(OLD_SONG);
			waitFor(() -> service.state() == LyricsService.State.READY);
			if (c[1] == 1) {
				waitFor(() -> asks.get() == 1);
				waitFor(() -> savedAt(file) > System.currentTimeMillis() - 60_000); // the ask finished and stamped the file
			} else {
				settle(); // a recheck, if one were going to run, has run by the time the worker is idle
			}
			service.shutdownAndWait(5, TimeUnit.SECONDS);
			assertEquals(c[1], asks.get(), c[0] + " days old");
		}
	}

	@Test
	void anAnswerSavedWhileTheClockWasAheadIsAskedAboutAgain() throws Exception {
		// Saved while the PC's clock was set a year ahead, then put right: "no lyrics" stood until that date came, and plain
		// words were never asked about again, as their age came out below zero
		long now = System.currentTimeMillis();
		Lyrics none = LyricsService.parse(LrclibClient.Result.NOT_FOUND, 0);
		assertFalse(LyricsService.keepCached(none, now + 365 * DAY_MS, now));
		assertFalse(LyricsService.keepCached(none, Long.MIN_VALUE, now), "a stamp so far back its age runs over");
		// A little ahead (another PC's clock on a shared folder, a start before the clock is set) is just recent
		assertTrue(LyricsService.keepCached(none, now + 3_600_000, now));
		for (LrclibClient.Result saved : new LrclibClient.Result[] {LrclibClient.Result.NOT_FOUND, PLAIN}) {
			Path dir = Files.createDirectories(cache.resolve(saved == PLAIN ? "plain" : "none"));
			service.shutdown();
			service = new LyricsService(x -> saved, dir);
			service.load(OLD_SONG);
			waitFor(() -> service.state() == LyricsService.State.READY || service.state() == LyricsService.State.NOT_FOUND);
			service.shutdownAndWait(5, TimeUnit.SECONDS);
			Path file;
			try (var files = Files.list(dir)) {
				file = files.filter(f -> f.toString().endsWith(".json")).findFirst().orElseThrow();
			}
			stampFile(file, System.currentTimeMillis() + 365 * DAY_MS);
			AtomicInteger asks = new AtomicInteger();
			service = new LyricsService(x -> {
				asks.incrementAndGet();
				return BETTER;
			}, dir);
			service.load(OLD_SONG);
			waitFor(() -> service.state() == LyricsService.State.READY || service.state() == LyricsService.State.NOT_FOUND);
			settle(); // the second look at the plain words, if one runs, has run by the time the worker is idle
			service.shutdownAndWait(5, TimeUnit.SECONDS);
			String what = saved == PLAIN ? "plain words" : "no lyrics";
			assertEquals(1, asks.get(), what);
			assertTrue(readFile(file).contains("Main version"), what);
			assertTrue(savedAt(file) <= System.currentTimeMillis(), what + ": saved again with the right date");
		}
	}

	@Test
	void aSavedCopyOfOnlyTimeStampsIsAskedAboutAgainLikePlainLyrics() throws Exception {
		// Time stamps with no words show the plain words (or "instrumental"): a weak answer, asked about again after a week
		// in case timed words have come in. It counted as synced lyrics and was kept as it was for ever.
		LrclibClient.Result stamps = new LrclibClient.Result("[00:01.00]\n[00:30.00]", "Plain made-up words", false);
		Path file = saveAged(OLD_SONG, stamps);
		stampFile(file, System.currentTimeMillis() - 8 * DAY_MS);
		AtomicInteger asks = new AtomicInteger();
		service = new LyricsService(x -> {
			asks.incrementAndGet();
			return BETTER;
		}, cache);
		service.load(OLD_SONG);
		waitFor(() -> service.state() == LyricsService.State.READY);
		waitFor(() -> asks.get() == 1);
		waitFor(() -> service.lyrics().lines().get(0).text().contains("Main version"));
		assertTrue(readFile(file).contains("Main version"));
	}

	@Test
	void anOlderWeakAnswerAskedAboutAgainIsStampedAndKeepsItsBackupMark() throws Exception {
		Path file = saveOldVersionFile(OLD_SONG, STANDIN.asFromBackup(), ",\"v\":2");
		stampFile(file, 1000);
		AtomicInteger asks = new AtomicInteger();
		service = new LyricsService(x -> {
			asks.incrementAndGet();
			return STANDIN; // the main site has the same words: nothing to replace
		}, cache);
		service.load(OLD_SONG);
		waitFor(() -> service.state() == LyricsService.State.READY);
		waitFor(() -> savedAt(file) != 1000);
		service.shutdownAndWait(5, TimeUnit.SECONDS);
		assertEquals(1, asks.get());
		assertTrue(savedAt(file) > System.currentTimeMillis() - 60_000, "its week starts now");
		assertTrue(readFile(file).contains("\"backup\":true"), "still the backup's lyrics");
		assertTrue(readFile(file).contains("\"v\":3"));
	}

	@Test
	void anOlderSyncedAnswerAskedAboutAgainKeepsItsOldStamp() throws Exception {
		Path file = saveOldVersionFile(OLD_SONG, BETTER, ",\"v\":2");
		stampFile(file, 1000);
		AtomicInteger asks = new AtomicInteger();
		service = new LyricsService(x -> {
			asks.incrementAndGet();
			return BETTER;
		}, cache);
		service.load(OLD_SONG);
		waitFor(() -> readFile(file).contains("\"v\":3"));
		service.shutdownAndWait(5, TimeUnit.SECONDS);
		assertEquals(1, asks.get());
		assertEquals(1000, savedAt(file), "not weak, so no new week");
	}

	@Test
	void agedSyncedBackupLyricsAreAskedAgainAndOnlyTheMainSitesReplaceThem() throws Exception {
		Path file = saveAged(OLD_SONG, BACKUP_SYNCED);
		// the backup again (even synced) is no better: kept, stamped
		AtomicInteger asks = new AtomicInteger();
		service = new LyricsService(x -> {
			asks.incrementAndGet();
			return new LrclibClient.Result("[00:01.00]Other backup", null, false).asFromBackup();
		}, cache);
		service.load(OLD_SONG);
		waitFor(() -> savedAt(file) != 1000);
		service.shutdownAndWait(5, TimeUnit.SECONDS);
		assertEquals(1, asks.get(), "a backup answer counts as weak even when synced");
		assertTrue(readFile(file).contains("Backup synced"));
		assertTrue(readFile(file).contains("\"backup\":true"));
		// plain words from the main site don't beat the backup's synced lyrics
		stampFile(file, 1000);
		service = new LyricsService(x -> PLAIN, cache);
		service.load(OLD_SONG);
		waitFor(() -> savedAt(file) != 1000);
		service.shutdownAndWait(5, TimeUnit.SECONDS);
		assertTrue(readFile(file).contains("Backup synced"));
		// synced lyrics from the main site do
		stampFile(file, 1000);
		service = new LyricsService(x -> BETTER, cache);
		service.load(OLD_SONG);
		waitFor(() -> readFile(file).contains("Main version"));
		assertFalse(readFile(file).contains("\"backup\":true"));
	}

	@Test
	void agedBackupLyricsAreReplacedByTheMainSitesWhenItHasThem() throws Exception {
		Path file = saveAged(OLD_SONG, BACKUP_SYNCED); // synced, so only the backup mark makes it weak
		assertTrue(readFile(file).contains("\"backup\":true"));
		service = new LyricsService(x -> BETTER, cache);
		service.load(OLD_SONG);
		waitFor(() -> service.lyrics().lines().size() > 0 && service.lyrics().lines().get(0).text().contains("Main version"));
		assertFalse(readFile(file).contains("\"backup\":true"));
	}

	@Test
	void agedSyncedMainLyricsAndFreshPlainLyricsAreNotAskedAgain() throws Exception {
		saveAged(OLD_SONG, BETTER);
		AtomicInteger asks = new AtomicInteger();
		service = new LyricsService(x -> {
			asks.incrementAndGet();
			return PLAIN;
		}, cache);
		service.load(OLD_SONG);
		waitFor(() -> service.state() == LyricsService.State.READY);
		service.shutdownAndWait(5, TimeUnit.SECONDS);
		assertEquals(0, asks.get());

		service = new LyricsService(x -> PLAIN, cache);
		service.load(track("Another Song", 200_000)); // saved just now, so not old
		waitFor(() -> service.state() == LyricsService.State.READY);
		AtomicInteger again = new AtomicInteger();
		service.shutdown();
		service = new LyricsService(x -> {
			again.incrementAndGet();
			return BETTER;
		}, cache);
		service.load(track("Another Song", 200_000));
		waitFor(() -> service.state() == LyricsService.State.READY);
		service.shutdownAndWait(5, TimeUnit.SECONDS);
		assertEquals(0, again.get());
	}

	@Test
	void currentVersionLyricsAreNotAskedAgain() throws Exception {
		saveOldVersionFile(OLD_SONG, STANDIN, ",\"v\":3");
		AtomicInteger asks = new AtomicInteger();
		service = new LyricsService(x -> {
			asks.incrementAndGet();
			return LrclibClient.Result.NOT_FOUND;
		}, cache);
		service.load(OLD_SONG);
		waitFor(() -> service.state() == LyricsService.State.READY);
		settle();
		assertEquals(0, asks.get());
	}

	@Test
	void versionlessLyricsStayAsTheyAreWhenTheMainSiteAnswersWithAnotherStandIn() throws Exception {
		Path file = saveOldVersionFile(OLD_SONG, STANDIN);
		String before = readFile(file);
		AtomicInteger asks = new AtomicInteger();
		service = new LyricsService(x -> {
			asks.incrementAndGet();
			return BETTER.asStopgap(); // the main site is down again
		}, cache);
		service.load(OLD_SONG);
		waitFor(() -> asks.get() == 1);
		settle();
		assertEquals(before, readFile(file), "not stamped, so a later play asks again");
		assertTrue(service.lyrics().lines().get(0).text().contains("Backup version"));
	}

	@Test
	void versionlessLyricsThatAreTheSameAreStampedButNotShownAgain() throws Exception {
		Path file = saveOldVersionFile(OLD_SONG, BETTER);
		service = new LyricsService(x -> BETTER, cache);
		service.load(OLD_SONG);
		waitFor(() -> service.state() == LyricsService.State.READY);
		Lyrics shown = service.lyrics();
		waitFor(() -> readFile(file).contains("\"v\":3"));
		settle();
		assertTrue(shown == service.lyrics(), "the same lyrics were applied again");
	}

	@Test
	void versionlessLyricsStayAsTheyAreWhenTheMainSiteFails() throws Exception {
		Path file = saveOldVersionFile(OLD_SONG, STANDIN);
		String before = readFile(file);
		AtomicInteger asks = new AtomicInteger();
		service = new LyricsService(x -> {
			asks.incrementAndGet();
			throw new LrclibClient.StatusException(503);
		}, cache, attempt -> 30);
		service.load(OLD_SONG);
		waitFor(() -> asks.get() == 1);
		settle();
		assertEquals(1, asks.get(), "no retry loop");
		assertEquals(before, readFile(file));
		assertEquals(LyricsService.State.READY, service.state());
		assertTrue(service.lyrics().lines().get(0).text().contains("Backup version"));
	}

	@Test
	void aSongSkippedBeforeTheCheckReturnsIsNotShown() throws Exception {
		Path file = saveOldVersionFile(OLD_SONG, STANDIN);
		CountDownLatch asked = new CountDownLatch(1);
		CountDownLatch go = new CountDownLatch(1);
		CountDownLatch songTwoAsked = new CountDownLatch(1);
		CountDownLatch songTwoGo = new CountDownLatch(1);
		CountDownLatch skipSeen = new CountDownLatch(1);
		service = new LyricsService(t -> {
			if (!t.title().equals("Song One")) {
				// Song Two's own lookup waits too, so nothing else can reset the lyrics while the stale check lands
				songTwoAsked.countDown();
				songTwoGo.await();
				return LrclibClient.Result.NOT_FOUND;
			}
			asked.countDown();
			while (true) { // ignores the skip's interrupt, as a request that was already answered would
				try {
					go.await();
					break;
				} catch (InterruptedException ignored) {
					skipSeen.countDown(); // the await threw, so the interrupt flag is cleared again
				}
			}
			return BETTER;
		}, cache);
		service.load(OLD_SONG);
		assertTrue(asked.await(10, TimeUnit.SECONDS));
		service.load(track("Song Two", 100_000));
		// Release only once the skip's interrupt has been taken: an answer that comes back in the same instant keeps the
		// flag set, and writeCache then (rightly) skips the write, so the check would never land and this wait would time out.
		assertTrue(skipSeen.await(10, TimeUnit.SECONDS));
		go.countDown();
		waitFor(() -> readFile(file).contains("Main version"));
		// the single worker is now stuck in Song Two's lookup, so only the stale check could have changed the lyrics, and it
		// has run to its end: Song Two's lookup was queued behind it
		assertTrue(songTwoAsked.await(10, TimeUnit.SECONDS));
		assertEquals("Song Two", service.track().title());
		assertTrue(service.lyrics().isEmpty(), "the skipped song's lyrics must not show while Song Two is still loading");
		assertFalse(service.state() == LyricsService.State.READY);
		songTwoGo.countDown();
		waitFor(() -> service.state() == LyricsService.State.NOT_FOUND);
		assertTrue(service.lyrics().isEmpty(), "the skipped song's lyrics must not show");
		assertEquals(LyricsService.State.NOT_FOUND, service.state());
	}

	private static String readFile(Path f) {
		try {
			return Files.readString(f);
		} catch (IOException e) {
			return "";
		}
	}

	@Test
	void realNotFoundIsSavedAndNotRetried() throws Exception {
		fastRetries();
		service.load(track("Song One", 200_000));
		waitFor(() -> service.state() == LyricsService.State.NOT_FOUND);
		int before = asked.size();
		settle(); // a retry would be scheduled 30 ms on, and the worker isn't idle while one waits
		assertEquals(before, asked.size(), asked.toString());
		try (var files = Files.list(cache)) {
			assertEquals(1, files.count());
		}
	}

	@Test
	void badRequestIsNotRetried() throws Exception {
		fastRetries();
		failCode = 400;
		failures.set(1_000);
		service.load(track("Song One", 200_000));
		// The site answered: that is "no lyrics", not "check your internet"
		waitFor(() -> service.state() == LyricsService.State.NOT_FOUND);
		settle();
		assertEquals(1, asked.size(), asked.toString());
	}

	@Test
	void songChangeStopsTheRetries() throws Exception {
		fastRetries();
		getAnswer = "{\"syncedLyrics\":\"" + SYNCED + "\"}";
		failOnly = "Song One";
		failures.set(1_000);
		service.load(track("Song One", 200_000));
		waitFor(() -> askedAbout("Song One") >= 3);

		service.load(track("Song Two", 200_000));
		waitFor(() -> service.state() == LyricsService.State.READY);
		// a request that was already in flight when the song changed may land; then nothing more may come, so the worker
		// has nothing running, queued or scheduled (Song One's tries come every 30 ms while they go on)
		assertTrue(service.awaitIdle(10, TimeUnit.SECONDS), "Song One is still being asked about: " + asked);
		assertEquals("Song Two", service.track().title());
	}

	@Test
	void lateCoverDoesNotBlankTheLyrics() throws Exception {
		getAnswer = "{\"syncedLyrics\":\"" + SYNCED + "\"}";
		service.load(track("Song One", 200_000));
		waitFor(() -> service.state() == LyricsService.State.READY);
		int before = asked.size();

		Track withCover = new Track("Song One", "Made Up Band", "Made Up Album", 200_000, "file:///tmp/cover.png", "spotify");
		service.load(withCover);
		assertEquals(LyricsService.State.READY, service.state());
		assertFalse(service.lyrics().isEmpty());
		assertEquals(withCover, service.track());
		settle(); // a lookup queued on the worker has asked by the time it is idle
		assertEquals(LyricsService.State.READY, service.state());
		assertEquals(before, asked.size(), asked.toString());
	}

	@Test
	void lateLengthLooksTheSongUpAgain() throws InterruptedException {
		service.load(track("Song One", 0));
		waitFor(() -> service.state() == LyricsService.State.NOT_FOUND);
		assertTrue(asked.stream().noneMatch(a -> a.startsWith("/api/get")), asked.toString());

		service.load(track("Song One", 200_000));
		waitFor(() -> asked.stream().anyMatch(a -> a.startsWith("/api/get")));
		waitFor(() -> service.state() == LyricsService.State.NOT_FOUND);
	}

	@Test
	void skippedSongsAreNotLookedUp() throws InterruptedException {
		// load() cancels the fetch in flight with an interrupt, which frees the single worker at once in real life (a
		// real request stops when interrupted). So this test's source ignores the interrupt for Song One: the worker is
		// provably busy while Two, Three and Four are loaded, and Two and Three can only be skipped by their stale check.
		service.shutdown();
		List<String> askedTitles = new CopyOnWriteArrayList<>();
		CountDownLatch oneAsked = new CountDownLatch(1);
		CountDownLatch letOneGo = new CountDownLatch(1);
		service = new LyricsService(t -> {
			askedTitles.add(t.title());
			if (t.title().equals("Song One")) {
				oneAsked.countDown();
				while (letOneGo.getCount() > 0) {
					try {
						letOneGo.await();
					} catch (InterruptedException e) {
						// keep waiting: the point is a worker that stays busy
					}
				}
			}
			return LrclibClient.Result.NOT_FOUND;
		}, cache);
		service.load(track("Song One", 200_000));
		assertTrue(oneAsked.await(60, TimeUnit.SECONDS), "Song One was never asked");

		service.load(track("Song Two", 200_000));
		service.load(track("Song Three", 200_000));
		Track last = track("Song Four", 200_000);
		service.load(last);
		letOneGo.countDown();

		waitFor(() -> askedTitles.contains("Song Four"));
		waitFor(() -> service.state() == LyricsService.State.NOT_FOUND);
		assertEquals(last, service.track());
		assertFalse(askedTitles.contains("Song Two"), askedTitles.toString());
		assertFalse(askedTitles.contains("Song Three"), askedTitles.toString());
		assertEquals(List.of("Song One", "Song Four"), askedTitles);
	}

	@Test
	void tidyingKeepsTheNewestSongsAndTheLogin() throws IOException {
		Path dir = Files.createDirectories(cache.resolve("tidy"));
		for (int i = 0; i < 5; i++) {
			Path song = Files.writeString(dir.resolve(String.format("%024x.json", i)), "{}");
			song.toFile().setLastModified(1_000_000L * (i + 1));
		}
		Path login = Files.writeString(dir.resolve("spotify-login.json"), "{}");
		login.toFile().setLastModified(1L);
		LyricsService.tidyDisk(dir, 3);
		for (int i = 0; i < 5; i++) {
			assertEquals(i >= 2, Files.exists(dir.resolve(String.format("%024x.json", i))), "song " + i);
		}
		assertTrue(Files.exists(login));
	}

	@Test
	void aDamagedSavedFileIsLookedUpAgainAndSavedOver() throws Exception {
		// The game killed or the disk full mid-save, or a power cut right after one (the save isn't forced to the disk): what
		// is left in the file is never shown as lyrics, breaks nothing, and the song is asked about and saved whole again
		Path file = saveAged(OLD_SONG, PLAIN);
		byte[][] damaged = {
			new byte[0],
			new byte[512], // all zeros
			"{\"synced\":\"[00:01.00]Half a sa".getBytes(StandardCharsets.UTF_8),
			"{\"synced\":\"[00:01.00]A line\",\"plain\":null,\"instrumental\":false,\"savedAt\":17".getBytes(StandardCharsets.UTF_8),
			{'{', '"', (byte) 0xC3, (byte) 0x28, '"', '}'}, // not UTF-8
			"null".getBytes(StandardCharsets.UTF_8),
			"[]".getBytes(StandardCharsets.UTF_8),
			"{}".getBytes(StandardCharsets.UTF_8),
			"{\"savedAt\":\"soon\"}".getBytes(StandardCharsets.UTF_8),
		};
		for (byte[] bytes : damaged) {
			Files.write(file, bytes);
			String what = new String(bytes, StandardCharsets.UTF_8);
			AtomicInteger asks = new AtomicInteger();
			service = new LyricsService(x -> {
				asks.incrementAndGet();
				return BETTER;
			}, cache);
			service.load(OLD_SONG);
			waitFor(() -> service.state() != LyricsService.State.LOADING);
			settle();
			service.shutdownAndWait(5, TimeUnit.SECONDS);
			assertEquals(LyricsService.State.READY, service.state(), what);
			assertTrue(service.lyrics().lines().get(0).text().contains("Main version"), what);
			assertEquals(1, asks.get(), what);
			assertTrue(readFile(file).contains("Main version"), what);
		}
	}

	@Test
	void tidyingTakesASongDatedFarAheadOfTheClockFirst() throws IOException {
		// Saved while the PC's clock was set a year ahead and not played since: it counted as the newest and stayed until that
		// date came, while songs played last week went
		Path dir = Files.createDirectories(cache.resolve("ahead"));
		long now = System.currentTimeMillis();
		long[] times = {now + 365 * DAY_MS, now - 7 * DAY_MS, now - DAY_MS, now + 60_000};
		for (int i = 0; i < times.length; i++) {
			Path song = Files.writeString(dir.resolve(String.format("%024x.json", i)), "{}");
			song.toFile().setLastModified(times[i]);
		}
		LyricsService.tidyDisk(dir, 3);
		assertFalse(Files.exists(dir.resolve(String.format("%024x.json", 0))), "the year-ahead song goes");
		// A minute ahead (a FAT stick rounds times up, a network drive's clock runs a little fast) is still just saved
		for (int i = 1; i < times.length; i++) {
			assertTrue(Files.exists(dir.resolve(String.format("%024x.json", i))), "song " + i);
		}
	}

	@Test
	void aSnapshotOfTheSongBeforeShowsNothingForTheNewOne() {
		Lyrics lines = new Lyrics(List.of(new LyricLine(1000, "old line")), true, false);
		LyricsService.Snapshot before = new LyricsService.Snapshot(
				new Track("A", "X", "", 0, "", ""), lines, LyricsService.State.LOADING);
		Track next = new Track("B", "X", "", 0, "", "");
		LyricsService.Snapshot shown = before.forSong(next);
		assertEquals(Lyrics.NONE, shown.lyrics(), "B must not get A's lines");
		assertEquals(LyricsService.State.IDLE, shown.state(), "nor A's state");
		// The same song, even with the album arriving late, keeps its lyrics
		assertSame(before, before.forSong(new Track("A", "X", "Late album", 0, "", "")));
	}

	@Test
	void failedCacheWriteLeavesNoTmpFile() throws Exception {
		java.nio.file.Path target = cache.resolve("abc.json");
		java.nio.file.Files.createDirectories(target); // a folder in the way makes the final replace fail
		java.nio.file.Files.writeString(target.resolve("x"), "x");
		LyricsService.writeCache(target, new LyricsService.CacheEntry("[00:01.00]a", null, false, 1L, 1));
		assertFalse(java.nio.file.Files.exists(cache.resolve("abc.json.tmp")));
	}

	@Test
	void cancelledLookupWritesNoCacheFile() throws Exception {
		java.nio.file.Path target = cache.resolve("def.json");
		Thread.currentThread().interrupt();
		try {
			LyricsService.writeCache(target, new LyricsService.CacheEntry("[00:01.00]a", null, false, 1L, 1));
		} finally {
			Thread.interrupted();
		}
		assertFalse(java.nio.file.Files.exists(target));
		assertFalse(java.nio.file.Files.exists(cache.resolve("def.json.tmp")));
	}

	@Test
	void loneSurrogateInLyricsStillWritesTheCache() throws Exception {
		java.nio.file.Path target = cache.resolve("sur.json");
		String emoji = "\uD83D\uDE00";
		LyricsService.writeCache(target, new LyricsService.CacheEntry("[00:01.00]a\uD83D b " + emoji + " c\uDE00", null, false, 1L, 1));
		assertTrue(java.nio.file.Files.exists(target));
		String text = java.nio.file.Files.readString(target);
		assertTrue(text.contains("a\uFFFD b " + emoji + " c\uFFFD"), text);
	}
}
