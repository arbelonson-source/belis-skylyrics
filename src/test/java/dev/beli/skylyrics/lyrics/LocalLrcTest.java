package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import dev.beli.skylyrics.media.Track;
import dev.beli.skylyrics.SameOnEveryVersion;

/**
 * A player with its own music library reports a local file (MPRIS xesam:url, "file:///.../Song.flac"). The "Song.lrc" beside
 * it (LRCGET and Picard's plugins write them) is read before any lyrics site is asked: it wins over the sites and over the
 * saved answer, is not copied into the lyrics folder, and is read again on a Retry. Only a plain file in the song's own folder
 * counts, up to 1 MB, and only when it has timed lines. Everything here is made up in a temp folder; no real music is read.
 */
@SameOnEveryVersion
class LocalLrcTest {
	private static final String FILE_LINES = "[00:01.00]A made-up line from the file\n[00:05.00]Another made-up line from the file";
	private static final String SITE_LINES = "[00:01.00]A made-up line from a site\n[00:05.00]Another made-up line from a site";
	private static final String NAME = "Nova Lane - Paper Moon";

	@TempDir
	Path music;
	@TempDir
	Path cache;

	private final AtomicBoolean on = new AtomicBoolean(true);
	private final List<String> asked = new CopyOnWriteArrayList<>();
	private LyricsService service;

	private final LyricsSource site = track -> {
		asked.add(track.key());
		return new LrclibClient.Result(SITE_LINES, null, false);
	};

	@AfterEach
	void stop() throws InterruptedException {
		if (service != null) {
			service.shutdownAndWait(5, TimeUnit.SECONDS);
		}
	}

	private LyricsService service() {
		service = new LyricsService(site, cache, attempt -> 30, on::get);
		return service;
	}

	private static void waitFor(java.util.function.BooleanSupplier done, String what) throws InterruptedException {
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
		while (!done.getAsBoolean()) {
			assertTrue(System.nanoTime() < until, "timed out waiting for " + what);
			Thread.sleep(5);
		}
	}

	/** Lets the worker run out of work, so "nothing was asked" needs no guess at how long a lookup takes. */
	private void settle() throws Exception {
		assertTrue(service.awaitIdle(10, TimeUnit.SECONDS), "the worker is still busy");
	}

	private static Track song(String uri) {
		return song("Paper Moon", uri);
	}

	/** A title of its own keeps one lookup's saved answer from standing in for the next one's. */
	private static Track song(String title, String uri) {
		return new Track(title, "Nova Lane", "", 180_000, "", "mpv", uri);
	}

	/** The address a player sends for a file: percent-escaped, UTF-8 for other alphabets. */
	private static String address(Path file) {
		return file.toUri().toASCIIString();
	}

	private Path write(String name, String text) throws IOException {
		Path file = music.resolve(name);
		Files.writeString(file, text, StandardCharsets.UTF_8);
		return file;
	}

	private static String firstLine(LyricsService s) {
		return s.lyrics().lines().get(0).text();
	}

	private void playAndWaitForLyrics(String uri) throws Exception {
		playAndWaitForLyrics(song(uri));
	}

	private void playAndWaitForLyrics(Track track) throws Exception {
		service().load(track);
		waitFor(() -> service.state() == LyricsService.State.READY || service.state() == LyricsService.State.NOT_FOUND, "the lyrics");
	}

	@Test
	void theLrcBesideTheSongIsUsedAndNoSiteIsAsked() throws Exception {
		Path audio = write(NAME + ".flac", "");
		write(NAME + ".lrc", FILE_LINES);
		playAndWaitForLyrics(address(audio));
		assertEquals(LyricsService.State.READY, service.state());
		assertEquals("A made-up line from the file", firstLine(service));
		assertTrue(service.lyrics().synced());
		settle();
		assertEquals(List.of(), asked, "the file answered, so nothing went to a lyrics site");
	}

	@Test
	void namesWithSpacesOtherAlphabetsAndSymbolsAreDecoded() throws Exception {
		for (String name : List.of("שיר ראשון - ירח נייר", "夜に駆ける - 紙の月", "Привет, мир - Луна", "100% Real #1 [Live] (a&b)", "Song.live")) {
			Path audio;
			try {
				audio = write(name + ".flac", "");
				write(name + ".lrc", FILE_LINES);
			} catch (java.nio.file.InvalidPathException e) {
				assumeTrue(false, "this system's file names can't hold " + name);
				return;
			}
			asked.clear();
			if (service != null) {
				service.shutdownAndWait(5, TimeUnit.SECONDS);
			}
			playAndWaitForLyrics(address(audio));
			assertEquals("A made-up line from the file", firstLine(service), name);
			settle();
			assertEquals(List.of(), asked, name);
		}
	}

	@Test
	void anAddressWrittenByHandWithPercentEscapesIsDecoded() throws Exception {
		write(NAME + ".flac", "");
		write(NAME + ".lrc", FILE_LINES);
		String base = music.toUri().toASCIIString(); // "file:///.../"
		playAndWaitForLyrics(base + "Nova%20Lane%20-%20Paper%20Moon.flac");
		assertEquals("A made-up line from the file", firstLine(service));
		assertEquals(List.of(), asked);
	}

	@Test
	void anAddressThatDidNotEscapeItsSpacesStillFindsTheFile() throws Exception {
		write(NAME + ".flac", "");
		write(NAME + ".lrc", FILE_LINES);
		String base = music.toUri().toASCIIString();
		playAndWaitForLyrics(base + NAME + ".flac");
		assertEquals("A made-up line from the file", firstLine(service));
		assertEquals(List.of(), asked);
	}

	@Test
	void anAddressToLocalhostThatDidNotEscapeItsSpacesStillFindsTheFile() throws Exception {
		write(NAME + ".flac", "");
		write(NAME + ".lrc", FILE_LINES);
		String path = music.toUri().getPath(); // "/.../"
		playAndWaitForLyrics("file://localhost" + path + NAME + ".flac");
		assertEquals("A made-up line from the file", firstLine(service));
		assertEquals(List.of(), asked);
	}

	@Test
	void aSongNameWithoutAFileEndingHasNoLrcNameEvenWhenAWordBeforeADotHasOne() throws Exception {
		// "Vol. 2 - Song" would read as "Vol" + ".lrc" if " 2 - Song" counted as an ending
		write("Vol.lrc", FILE_LINES);
		write("Vol. 2 - Song", "");
		playAndWaitForLyrics(address(music.resolve("Vol. 2 - Song")));
		assertEquals(1, asked.size(), "another song's lrc is not used; the site is asked");
		assertEquals("A made-up line from a site", firstLine(service));
	}

	@Test
	void anUpperCaseExtensionAndATimedTxtCount() throws Exception {
		Path audio = write(NAME + ".flac", "");
		Path upper = music.resolve(NAME + ".LRC");
		Files.writeString(upper, FILE_LINES, StandardCharsets.UTF_8);
		String lrcName = upper.getFileName().toString();
		playAndWaitForLyrics(address(audio));
		// On a case-sensitive disk only ".LRC" exists; on a case-insensitive one it is the same file as ".lrc"
		assertEquals("A made-up line from the file", firstLine(service), lrcName);
		assertEquals(List.of(), asked);
	}

	@Test
	void aTxtWithTimeStampsIsUsedButAPlainTxtIsNot() throws Exception {
		Path audio = write(NAME + ".mp3", "");
		write(NAME + ".txt", FILE_LINES);
		playAndWaitForLyrics(address(audio));
		assertEquals("A made-up line from the file", firstLine(service));
		assertEquals(List.of(), asked);

		Path other = write("Other Song.mp3", "");
		write("Other Song.txt", "Notes to myself\nbuy milk\ncall the band");
		asked.clear();
		service.load(new Track("Other Song", "Nova Lane", "", 180_000, "", "mpv", address(other)));
		waitFor(() -> !asked.isEmpty(), "the site to be asked");
		waitFor(() -> service.state() == LyricsService.State.READY && firstLine(service).contains("site"), "the site's lyrics");
	}

	@Test
	void aLrcThatIsNotLrcIsIgnoredAndTheSiteIsAsked() throws Exception {
		Path audio = write(NAME + ".flac", "");
		write(NAME + ".lrc", "<html><body>404 not found</body></html>\nnothing with a time stamp in it");
		playAndWaitForLyrics(address(audio));
		assertEquals("A made-up line from a site", firstLine(service));
		assertEquals(1, asked.size());
	}

	@Test
	void aLrcWithOnlyTagsAndNoTimedLinesIsIgnored() throws Exception {
		Path audio = write(NAME + ".flac", "");
		write(NAME + ".lrc", "[ti:Paper Moon]\n[ar:Nova Lane]\n[al:Night Roads]\n");
		playAndWaitForLyrics(address(audio));
		assertEquals("A made-up line from a site", firstLine(service));
		assertEquals(1, asked.size());
	}

	@Test
	void aLrcOverOneMegabyteIsIgnoredAndOneJustUnderIsRead() throws Exception {
		Path audio = write(NAME + ".flac", "");
		String filler = "[ar:" + "x".repeat(100) + "]\n";
		StringBuilder big = new StringBuilder(FILE_LINES).append('\n');
		while (big.length() <= 1_048_576) {
			big.append(filler);
		}
		write(NAME + ".lrc", big.toString());
		assertTrue(Files.size(music.resolve(NAME + ".lrc")) > 1_048_576);
		playAndWaitForLyrics(address(audio));
		assertEquals("A made-up line from a site", firstLine(service), "the big file is not read");
		assertEquals(1, asked.size());

		StringBuilder under = new StringBuilder(FILE_LINES).append('\n');
		while (under.length() < 900_000) {
			under.append(filler);
		}
		write(NAME + ".lrc", under.toString());
		asked.clear();
		service.retry();
		waitFor(() -> service.state() == LyricsService.State.READY && firstLine(service).contains("file"), "the file's lyrics");
		assertEquals(List.of(), asked);
	}

	/** Each way of writing ".." must fail on its own: the .lrc one folder up is never taken, so the site is asked, once. */
	@Test
	void anAddressGoingUpWithDotDotIsNotFollowed() throws Exception {
		Files.createDirectory(music.resolve("sub"));
		write(NAME + ".flac", "");
		write(NAME + ".lrc", FILE_LINES);
		String base = music.toUri().toASCIIString();
		int n = 0;
		List<String> wrong = new java.util.ArrayList<>();
		for (String going : List.of("sub/../", "sub/%2e%2e/", "sub/%2E%2E/", "sub%2F..%2F")) {
			asked.clear();
			if (service != null) {
				service.shutdownAndWait(5, TimeUnit.SECONDS);
			}
			playAndWaitForLyrics(song("Paper Moon " + ++n, base + going + "Nova%20Lane%20-%20Paper%20Moon.flac"));
			settle();
			if (!"A made-up line from a site".equals(firstLine(service)) || asked.size() != 1) {
				wrong.add(going + " (shown \"" + firstLine(service) + "\", site asked " + asked.size() + " times)");
			}
		}
		assertEquals(List.of(), wrong, "each of these must leave the .lrc one folder up alone and ask the site once");
	}

	@Test
	void aLrcThatIsALinkToAnotherPlaceIsNotFollowed() throws Exception {
		Path outside = Files.createDirectory(music.resolve("elsewhere"));
		Path target = outside.resolve("secret.lrc");
		Files.writeString(target, FILE_LINES, StandardCharsets.UTF_8);
		Path folder = Files.createDirectory(music.resolve("library"));
		Path audio = Files.writeString(folder.resolve(NAME + ".flac"), "");
		try {
			Files.createSymbolicLink(folder.resolve(NAME + ".lrc"), target);
		} catch (UnsupportedOperationException | IOException | SecurityException e) {
			assumeTrue(false, "this system can't make a link: " + e);
		}
		playAndWaitForLyrics(address(audio));
		assertEquals("A made-up line from a site", firstLine(service));
		assertEquals(1, asked.size());
	}

	@Test
	void aFolderCalledLikeTheLrcIsNotAFile() throws Exception {
		Path audio = write(NAME + ".flac", "");
		Files.createDirectory(music.resolve(NAME + ".lrc"));
		playAndWaitForLyrics(address(audio));
		assertEquals("A made-up line from a site", firstLine(service));
		assertEquals(1, asked.size());
	}

	@Test
	void onlyLocalFileAddressesAreLookedAt() throws Exception {
		write(NAME + ".lrc", FILE_LINES);
		String base = music.toUri().toASCIIString();
		// A page address, a Spotify one, a bare path and a file on another machine's share are not "this file's" lrc
		int n = 0;
		for (String uri : List.of("", "https://example.test/Nova%20Lane%20-%20Paper%20Moon.flac", "spotify:track:abc123",
				music + "/" + NAME + ".flac", base.replace("file:///", "file://otherpc/") + "Nova%20Lane%20-%20Paper%20Moon.flac")) {
			asked.clear();
			if (service != null) {
				service.shutdownAndWait(5, TimeUnit.SECONDS);
			}
			playAndWaitForLyrics(song("Paper Moon " + ++n, uri));
			assertEquals("A made-up line from a site", firstLine(service), uri);
			assertEquals(1, asked.size(), uri);
		}
	}

	private Path writeBytes(String name, byte[] bytes) throws IOException {
		Path file = music.resolve(name);
		Files.write(file, bytes);
		return file;
	}

	private static byte[] withMark(byte[] mark, String text, java.nio.charset.Charset charset) {
		byte[] body = text.getBytes(charset);
		byte[] all = new byte[mark.length + body.length];
		System.arraycopy(mark, 0, all, 0, mark.length);
		System.arraycopy(body, 0, all, mark.length, body.length);
		return all;
	}

	private static final String ACCENTED_LINES = "[00:01.00]Café ñandú – שלום\n[00:05.00]Another made-up line from the file";

	@Test
	void utf16WithItsByteOrderMarkIsRead() throws Exception {
		Path audio = write(NAME + ".flac", "");
		writeBytes(NAME + ".lrc", withMark(new byte[] {(byte) 0xFF, (byte) 0xFE}, ACCENTED_LINES, StandardCharsets.UTF_16LE));
		playAndWaitForLyrics(address(audio));
		assertEquals("Café ñandú – שלום", firstLine(service), "UTF-16 little endian");
		settle();
		assertEquals(List.of(), asked);

		Path other = write("Big Endian.flac", "");
		writeBytes("Big Endian.lrc", withMark(new byte[] {(byte) 0xFE, (byte) 0xFF}, ACCENTED_LINES, StandardCharsets.UTF_16BE));
		service.shutdownAndWait(5, TimeUnit.SECONDS);
		playAndWaitForLyrics(song("Big Endian", address(other)));
		assertEquals("Café ñandú – שלום", firstLine(service), "UTF-16 big endian");
		settle();
		assertEquals(List.of(), asked);
	}

	@Test
	void utf8WithAByteOrderMarkIsReadAndTheMarkIsNotInTheText() throws Exception {
		Path audio = write(NAME + ".flac", "");
		writeBytes(NAME + ".lrc", withMark(new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF}, ACCENTED_LINES, StandardCharsets.UTF_8));
		String text = LocalLrc.read(address(audio));
		assertEquals(ACCENTED_LINES, text, "no \\uFEFF in front: the timed-lines check doesn't lean on the parser dropping it");
		playAndWaitForLyrics(address(audio));
		assertEquals("Café ñandú – שלום", firstLine(service));
		assertEquals(List.of(), asked);
	}

	@Test
	void aLatin1FileThatIsNotUtf8IsLeftAloneAndTheSiteIsAsked() throws Exception {
		Path audio = write(NAME + ".flac", "");
		writeBytes(NAME + ".lrc", "[00:01.00]Café au lait\n[00:05.00]Another made-up line".getBytes(StandardCharsets.ISO_8859_1));
		assertEquals(null, LocalLrc.read(address(audio)), "not UTF-8: not read, and no exception");
		playAndWaitForLyrics(address(audio));
		assertEquals("A made-up line from a site", firstLine(service));
		assertEquals(1, asked.size());
	}

	@Test
	void utf16WithoutAByteOrderMarkIsReadToo() throws Exception {
		// Catches: UTF-16 text with no mark decoded as UTF-8 (every other byte a NUL), so no line was timed and the file was ignored
		Path audio = write(NAME + ".flac", "");
		writeBytes(NAME + ".lrc", ACCENTED_LINES.getBytes(StandardCharsets.UTF_16LE));
		assertEquals(ACCENTED_LINES, LocalLrc.read(address(audio)), "UTF-16 little endian, no mark");
		Path other = write("Big Endian.flac", "");
		writeBytes("Big Endian.lrc", ACCENTED_LINES.getBytes(StandardCharsets.UTF_16BE));
		assertEquals(ACCENTED_LINES, LocalLrc.read(address(other)), "UTF-16 big endian, no mark");
	}

	@Test
	void anAddressWithFourSlashesIsNotAnotherMachinesShare() {
		// Catches: "file:////server/share/x.flac" kept as a path starting "//", which Windows opens as the network share \\server\share
		for (String uri : List.of("file:////server/share/Song.flac", "file://///server/share/Song.flac", "file://localhost//server/share/Song.flac")) {
			assertEquals(null, LocalLrc.songFile(uri), uri);
			assertEquals(null, LocalLrc.read(uri), uri);
		}
	}

	/** Blocks for good, even when interrupted: a read stuck in the kernel on a network drive that has stopped answering. */
	private static void hangForever(java.util.concurrent.CountDownLatch release) {
		while (true) {
			try {
				release.await();
				return;
			} catch (InterruptedException ignored) {
				// a hung disk read can't be interrupted either
			}
		}
	}

	/** A read stuck for a long while (the test ends it): a thread that ignores its interrupt, as a hung drive does. */
	private static void hangFor(java.util.concurrent.CountDownLatch release, long ms) {
		long until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(ms);
		long left;
		while ((left = until - System.nanoTime()) > 0) {
			try {
				if (release.await(left, TimeUnit.NANOSECONDS)) {
					return;
				}
			} catch (InterruptedException ignored) {
				// a hung disk read can't be interrupted either
			}
		}
	}

	@Test
	void aReadRightAfterAnotherIsNeverTurnedAway() {
		// The first read has finished, its thread is only just going back to wait: the next read must still get its turn
		LocalLrc.Timed timed = new LocalLrc.Timed(uri -> "lines", LocalLrc.READ_TIMEOUT_MS);
		for (int i = 0; i < 20_000; i++) {
			assertEquals("lines", timed.read("file:///music/Song.flac"), "read number " + i);
		}
	}

	@Test
	void aFileReadThatNeverReturnsIsGivenUpOnAndTheSitesAreAsked() throws Exception {
		java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
		java.util.concurrent.atomic.AtomicInteger reads = new java.util.concurrent.atomic.AtomicInteger();
		try {
			service().localLrc = new LocalLrc.Timed(uri -> {
				reads.incrementAndGet();
				hangForever(release);
				return null;
			}, LocalLrc.READ_TIMEOUT_MS);
			long start = System.nanoTime();
			service.load(song("Paper Moon", "file:///mnt/nas/Nova%20Lane%20-%20Paper%20Moon.flac"));
			waitFor(() -> service.state() == LyricsService.State.READY, "the lyrics from the site");
			long tookMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
			assertEquals("A made-up line from a site", firstLine(service));
			assertEquals(1, asked.size());
			assertTrue(tookMs < 8_000, "the hung read held the lookup for " + tookMs + " ms");
			assertTrue(service.localLrc.stuck());

			// The song changes again while the drive is still hung: no second read is started, the site answers at once
			service.load(song("Paper Moon two", "file:///mnt/nas/Nova%20Lane%20-%20Paper%20Moon%20two.flac"));
			waitFor(() -> asked.size() == 2, "the site for the second song");
			assertEquals(1, reads.get(), "no new read piles up behind the hung one");
		} finally {
			release.countDown();
		}
		// The drive answers again: the next song is read once more
		waitFor(() -> !service.localLrc.stuck(), "the hung read to end");
		service.load(song("Paper Moon three", "file:///mnt/nas/Nova%20Lane%20-%20Paper%20Moon%20three.flac"));
		waitFor(() -> reads.get() == 2, "the next song's file to be read");
	}

	/**
	 * What the game's own thread calls on the service: load (the tracker's song-change notice), wake (every client tick), retry
	 * (the Retry button) and snapshot/state/lyrics/track (every frame: the lyrics line, the Now playing card, the sky). None of them
	 * may wait on the disk: the read of the song's .lrc happens on its own thread, and a drive that never answers costs the game
	 * thread nothing.
	 */
	@Test
	void theGameThreadNeverWaitsOnTheLocalFileRead() throws Exception {
		java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
		java.util.concurrent.CountDownLatch started = new java.util.concurrent.CountDownLatch(1);
		List<Thread> readers = new CopyOnWriteArrayList<>();
		Thread caller = Thread.currentThread();
		try {
			// A timeout far past the test: the worker really is held by the read for the whole loop
			service().localLrc = new LocalLrc.Timed(uri -> {
				readers.add(Thread.currentThread());
				started.countDown();
				hangFor(release, 20_000);
				return null;
			}, 60_000);
			// Warm-up: the first call creates the worker and loads the classes, which is not what is measured
			service.load(song("Warm up", "file:///mnt/nas/Warm%20up.flac"));
			assertTrue(started.await(10, TimeUnit.SECONDS), "the read of the first song never started");
			service.snapshot();
			service.wake();

			long slowest = 0;
			long start = System.nanoTime();
			for (int i = 0; i < 100; i++) {
				Track next = song("Paper Moon " + i, "file:///mnt/nas/Nova%20Lane%20-%20Paper%20Moon%20" + i + ".flac");
				long t0 = System.nanoTime();
				service.load(next); // the song-change notice
				long t1 = System.nanoTime();
				service.wake(); // the client tick
				long t2 = System.nanoTime();
				for (int frame = 0; frame < 20; frame++) { // the frames drawn before the next notice
					LyricsService.Snapshot snap = service.snapshot().forSong(next);
					snap.lyrics().lines();
					service.state();
					service.lyrics();
					service.track();
				}
				long t3 = System.nanoTime();
				if (i % 10 == 9) {
					service.retry(); // the Retry button, now and then
				}
				long t4 = System.nanoTime();
				long worst = Math.max(Math.max(t1 - t0, t2 - t1), Math.max(t3 - t2, t4 - t3));
				// The read hangs for 20 s: a call that waited on it would take that long. The limits leave room for a busy shared
				// runner (a GitHub Mac runner once took 78 ms over one call), not for the read.
				assertTrue(TimeUnit.NANOSECONDS.toMillis(worst) < 500, "round " + i + " had a call that took " + TimeUnit.NANOSECONDS.toMillis(worst) + " ms with the read blocked");
				slowest = Math.max(slowest, worst);
			}
			// Lyrics turned off for a song and back on: wake() submits the lookup from the tick
			on.set(false);
			service.load(song("Paper Moon off", "file:///mnt/nas/Nova%20Lane%20-%20Paper%20Moon%20off.flac"));
			on.set(true);
			long w0 = System.nanoTime();
			service.wake();
			slowest = Math.max(slowest, System.nanoTime() - w0);
			long totalMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);

			assertTrue(started.getCount() == 0 && !readers.isEmpty(), "the read never ran");
			assertTrue(service.localLrc.stuck(), "the read should still be blocked while the calls were timed");
			assertTrue(totalMs < 3_000, "100 song changes with their ticks, frames and Retries took " + totalMs + " ms with the read blocked");
			assertTrue(TimeUnit.NANOSECONDS.toMillis(slowest) < 500, "one call took " + TimeUnit.NANOSECONDS.toMillis(slowest) + " ms with the read blocked");
			for (Thread reader : readers) {
				assertTrue(reader != caller, "the file was read on the calling thread");
				assertTrue(reader.isDaemon(), "the reading thread must not hold the game open");
			}
			assertEquals(1, readers.size(), "no second read piles up behind the blocked one");
		} finally {
			release.countDown();
		}
	}

	@Test
	void aSongWithNoLrcBesideItIsAskedAboutAsToday() throws Exception {
		Path audio = write(NAME + ".flac", "");
		playAndWaitForLyrics(address(audio));
		assertEquals("A made-up line from a site", firstLine(service));
		assertEquals(1, asked.size());
	}

	@Test
	void theFileWinsOverASavedAnswerAndIsNotSaved() throws Exception {
		// The song was heard before with no file: the site's lyrics are saved
		service().load(song(""));
		waitFor(() -> service.state() == LyricsService.State.READY, "the site's lyrics");
		assertEquals("A made-up line from a site", firstLine(service));
		assertEquals(1, savedFiles());

		Path audio = write(NAME + ".flac", "");
		write(NAME + ".lrc", FILE_LINES);
		// The same song again, now from a local file: the player chose its own lrc
		service.load(song(address(audio)));
		waitFor(() -> firstLine(service).contains("file"), "the file's lyrics over the saved ones");
		assertEquals(1, asked.size(), "no second ask");
		assertEquals(1, savedFiles(), "the lrc is not copied into the lyrics folder, and the saved answer is kept");
	}

	@Test
	void aSongOnlyHeardFromAFileLeavesNothingInTheLyricsFolder() throws Exception {
		Path audio = write(NAME + ".flac", "");
		write(NAME + ".lrc", FILE_LINES);
		playAndWaitForLyrics(address(audio));
		settle();
		assertEquals(0, savedFiles());
	}

	@Test
	void sameTitleWithADifferentAudioFileUsesItsOwnLyrics() throws Exception {
		Track first = song(address(write("First Recording.flac", "")));
		Track second = song(address(write("Second Recording.flac", "")));
		write("First Recording.lrc", "[00:01.00]Words from the first recording");
		write("Second Recording.lrc", "[00:01.00]Words from the second recording");

		playAndWaitForLyrics(first);
		assertEquals("Words from the first recording", firstLine(service));
		service.load(second);
		settle();

		assertEquals(second, service.track());
		assertEquals(LyricsService.State.READY, service.state());
		assertEquals(LyricsService.Note.NONE, service.snapshot().note());
		assertTrue(service.lyrics().fromFile());
		assertEquals("Words from the second recording", firstLine(service));

		service.load(first);
		settle();
		assertEquals(first, service.track());
		assertEquals("Words from the first recording", firstLine(service));
		assertTrue(asked.isEmpty());
	}

	@Test
	void movedAudioUsesItsNewSidecarWithoutChangingTheSavedSiteResult() throws Exception {
		Path original = write("Original.flac", "");
		Track first = song(address(original));
		playAndWaitForLyrics(first);
		settle();
		assertEquals("A made-up line from a site", firstLine(service));
		assertEquals(1, savedFiles());

		Path saved;
		try (Stream<Path> files = Files.list(cache)) {
			saved = files.filter(file -> file.toString().endsWith(".json")).findFirst().orElseThrow();
		}
		String before = Files.readString(saved);
		Path renamed = Files.move(original, music.resolve("Café Recording.flac"));
		write("Café Recording.lrc", FILE_LINES);
		Track moved = song(address(renamed));
		assertEquals(first.key(), moved.key());
		service.load(moved);
		settle();

		assertEquals(moved, service.track());
		assertEquals(LyricsService.State.READY, service.state());
		assertTrue(service.lyrics().fromFile());
		assertEquals("A made-up line from the file", firstLine(service));
		assertEquals(List.of(first.key()), asked);
		assertEquals(1, savedFiles());
		assertEquals(before, Files.readString(saved));
	}

	@Test
	void timedTxtIsUsedWhenLrcHasNoTimedLines() throws Exception {
		Path audio = write(NAME + ".flac", "");
		write(NAME + ".lrc", "An untimed lyric line");
		write(NAME + ".txt", FILE_LINES);
		playAndWaitForLyrics(address(audio));
		assertEquals("A made-up line from the file", firstLine(service));
		assertEquals(List.of(), asked);
	}

	@Test
	void timedLrcTakesPriorityOverTimedTxt() throws Exception {
		Path audio = write(NAME + ".flac", "");
		write(NAME + ".lrc", FILE_LINES);
		write(NAME + ".txt", "[00:02.00]A different line from the text file");
		playAndWaitForLyrics(address(audio));
		assertEquals("A made-up line from the file", firstLine(service));
	}

	@Test
	void retryReadsTheFileAgain() throws Exception {
		Path audio = write(NAME + ".flac", "");
		write(NAME + ".lrc", FILE_LINES);
		playAndWaitForLyrics(address(audio));
		assertEquals("A made-up line from the file", firstLine(service));
		Path replacement = write(NAME + ".lrc.tmp", "[00:02.00]An edited made-up line\n[00:06.00]One more edited line");
		Files.move(replacement, music.resolve(NAME + ".lrc"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		service.retry();
		waitFor(() -> "An edited made-up line".equals(firstLine(service)), "the replacement file");
		assertEquals(LyricsService.State.READY, service.state());
		assertEquals(LyricsService.Note.NONE, service.snapshot().note());
		assertTrue(service.lyrics().fromFile());
		assertEquals(List.of(), asked);
		// Look again falls back to the sites when the local file goes away.
		Files.delete(music.resolve(NAME + ".lrc"));
		service.retry();
		waitFor(() -> "A made-up line from a site".equals(firstLine(service)), "the site's lyrics");
		LyricsService.Snapshot fallback = service.snapshot();
		assertEquals(LyricsService.State.READY, fallback.state());
		assertFalse(fallback.lyrics().fromFile(), "the Music tab must no longer credit the local file");
		assertEquals(1, asked.size());
		settle();
		assertEquals(LyricsService.State.READY, service.state());
		assertEquals(LyricsService.Note.NONE, service.snapshot().note());
		assertFalse(service.lyrics().fromFile(), "the result should be shown as a site match");
		assertTrue(service.lyrics().synced(), "the replacement is still timed");
		assertEquals(1, savedFiles());
	}

	@Test
	void noRemoteMatchAfterFileRemovalKeepsTheShownLyrics() throws Exception {
		Path audio = write(NAME + ".flac", "");
		Path sidecar = write(NAME + ".lrc", FILE_LINES);
		Track track = song(address(audio));
		service = new LyricsService(request -> {
			asked.add(request.key());
			return LrclibClient.Result.NOT_FOUND;
		}, cache, attempt -> 30, on::get);

		service.load(track);
		settle();
		assertEquals("A made-up line from the file", firstLine(service));
		assertEquals(List.of(), asked);

		Files.delete(sidecar);
		service.retry();
		settle();

		assertEquals(List.of(track.key()), asked);
		assertEquals(LyricsService.State.READY, service.state());
		assertEquals(LyricsService.Note.NOTHING_NEWER, service.snapshot().note());
		assertEquals("A made-up line from the file", firstLine(service));
		assertEquals(0, savedFiles());

		write(NAME + ".lrc", "[00:01.00]A restored line from the file\n[00:05.00]Another restored line");
		service.retry();
		settle();

		assertEquals(track, service.track());
		assertEquals(LyricsService.State.READY, service.state());
		assertEquals(LyricsService.Note.NONE, service.snapshot().note());
		assertTrue(service.lyrics().fromFile());
		assertEquals("A restored line from the file", firstLine(service));
		assertEquals(List.of(track.key()), asked);
		assertEquals(0, savedFiles());
	}

	@Test
	void unavailableRefreshKeepsShownLocalLyricsAndLeavesTheSiteCacheIntact() throws Exception {
		Track track = song(address(write(NAME + ".flac", "")));
		AtomicBoolean unavailable = new AtomicBoolean();
		service = new LyricsService(request -> {
			if (unavailable.get()) {
				asked.add(request.key());
				throw new IOException("the lyrics site is unavailable");
			}
			return site.find(request);
		}, cache, attempt -> 30, on::get);
		service.load(track);
		settle();
		assertEquals("A made-up line from a site", firstLine(service));

		Path saved;
		try (Stream<Path> files = Files.list(cache)) {
			saved = files.filter(file -> file.toString().endsWith(".json")).findFirst().orElseThrow();
		}
		String before = Files.readString(saved);

		Path sidecar = write(NAME + ".lrc", FILE_LINES);
		service.retry();
		settle();
		assertEquals("A made-up line from the file", firstLine(service));

		Files.delete(sidecar);
		unavailable.set(true);
		service.retry();
		settle();

		assertEquals(track, service.track());
		assertEquals(LyricsService.State.READY, service.state());
		assertEquals(LyricsService.Note.UNREACHABLE, service.snapshot().note());
		assertTrue(service.lyrics().fromFile());
		assertEquals("A made-up line from the file", firstLine(service));
		assertEquals(List.of(track.key(), track.key()), asked);
		assertEquals(1, savedFiles());
		assertEquals(before, Files.readString(saved));
	}

	@Test
	void localLyricsRecoverFromAFailedFirstLookup() throws Exception {
		Track track = song(address(write(NAME + ".flac", "")));
		service = new LyricsService(request -> {
			asked.add(request.key());
			throw new IOException("the lyrics site is unavailable");
		}, cache, attempt -> 60_000, on::get);
		service.load(track);
		waitFor(() -> service.state() == LyricsService.State.ERROR, "the first lookup error");
		assertTrue(service.lyrics().isEmpty());
		assertEquals(List.of(track.key()), asked);

		write(NAME + ".lrc", FILE_LINES);
		service.retry();
		settle();

		assertEquals(track, service.track());
		assertEquals(LyricsService.State.READY, service.state());
		assertEquals(LyricsService.Note.NONE, service.snapshot().note());
		assertTrue(service.lyrics().fromFile());
		assertEquals("A made-up line from the file", firstLine(service));
		assertEquals(List.of(track.key()), asked, "the local file answers without another site request");
	}

	@Test
	void emptyIntermediateSaveKeepsLyricsUntilTheEditorFinishes() throws Exception {
		Track track = song(address(write(NAME + ".flac", "")));
		write(NAME + ".lrc", FILE_LINES);
		service = new LyricsService(request -> {
			asked.add(request.key());
			return LrclibClient.Result.NOT_FOUND;
		}, cache, attempt -> 30, on::get);
		service.load(track);
		settle();

		write(NAME + ".lrc", "");
		service.retry();
		settle();

		assertEquals(LyricsService.State.READY, service.state());
		assertEquals(LyricsService.Note.NOTHING_NEWER, service.snapshot().note());
		assertEquals("A made-up line from the file", firstLine(service));
		assertEquals(List.of(track.key()), asked);

		write(NAME + ".lrc", "[00:01.00]Words from the completed save");
		service.retry();
		settle();

		assertEquals(track, service.track());
		assertEquals(LyricsService.State.READY, service.state());
		assertEquals(LyricsService.Note.NONE, service.snapshot().note());
		assertTrue(service.lyrics().fromFile());
		assertEquals("Words from the completed save", firstLine(service));
		assertEquals(List.of(track.key()), asked);
	}

	private enum LateAnswer { NO_MATCH, UNAVAILABLE, MATCH }

	@ParameterizedTest
	@EnumSource(LateAnswer.class)
	void lateLookupDoesNotReplaceLyricsFromANewLocalFile(LateAnswer answer) throws Exception {
		Path audio = write(NAME + ".flac", "");
		Track track = song(address(audio));
		CompletableFuture<Void> lookupStarted = new CompletableFuture<>();
		CompletableFuture<Void> remoteAnswer = new CompletableFuture<>();
		service = new LyricsService(request -> {
			asked.add(request.key());
			lookupStarted.complete(null);
			remoteAnswer.join();
			return switch (answer) {
				case NO_MATCH -> LrclibClient.Result.NOT_FOUND;
				case UNAVAILABLE -> throw new IOException("the lyrics site is unavailable");
				case MATCH -> new LrclibClient.Result(SITE_LINES, null, false);
			};
		}, cache, attempt -> 30, on::get);

		try {
			service.load(track);
			lookupStarted.get(10, TimeUnit.SECONDS);
			write(NAME + ".lrc", FILE_LINES);
			service.retry();
			assertEquals(LyricsService.State.LOADING, service.state());
		} finally {
			// The worker handles one request at a time. Release the canceled lookup before the retry can read the file.
			remoteAnswer.complete(null);
		}
		settle();

		assertEquals(List.of(track.key()), asked);
		assertEquals(LyricsService.State.READY, service.state());
		assertEquals(LyricsService.Note.NONE, service.snapshot().note());
		assertTrue(service.lyrics().fromFile());
		assertEquals("A made-up line from the file", firstLine(service));
	}

	@Test
	void lateRemoteLyricsDoNotReplaceTheNextTracksLocalFile() throws Exception {
		Track first = song("First Song", address(write("First Song.flac", "")));
		Track next = song("Next Song", address(write("Next Song.flac", "")));
		write("Next Song.lrc", FILE_LINES);
		CompletableFuture<Void> lookupStarted = new CompletableFuture<>();
		CompletableFuture<LrclibClient.Result> remoteAnswer = new CompletableFuture<>();
		service = new LyricsService(request -> {
			asked.add(request.key());
			lookupStarted.complete(null);
			return remoteAnswer.join();
		}, cache, attempt -> 30, on::get);

		try {
			service.load(first);
			lookupStarted.get(10, TimeUnit.SECONDS);
			service.load(next);
			assertEquals(next, service.track());
			assertTrue(service.lyrics().isEmpty());
		} finally {
			remoteAnswer.complete(new LrclibClient.Result(SITE_LINES, null, false));
		}
		settle();

		assertEquals(List.of(first.key()), asked);
		assertEquals(next, service.track());
		assertEquals(LyricsService.State.READY, service.state());
		assertEquals(LyricsService.Note.NONE, service.snapshot().note());
		assertTrue(service.lyrics().fromFile());
		assertEquals("A made-up line from the file", firstLine(service));
	}

	@Test
	void withLyricsOffNothingIsReadAndTurningThemOnReadsTheFile() throws Exception {
		on.set(false);
		Path audio = write(NAME + ".flac", "");
		write(NAME + ".lrc", FILE_LINES);
		service().load(song(address(audio)));
		service.wake();
		settle();
		assertEquals(LyricsService.State.IDLE, service.state(), "waiting for Lyrics to be turned on");
		assertTrue(service.lyrics().isEmpty(), "the file was not read");
		assertEquals(List.of(), asked);

		on.set(true);
		service.wake();
		waitFor(() -> service.state() == LyricsService.State.READY, "the lyrics");
		assertEquals("A made-up line from the file", firstLine(service));
		assertEquals(List.of(), asked);
	}

	@Test
	void aRemovedFileIsNotRevivedWhenTheSongStartsAgainWithLyricsOff() throws Exception {
		Path audio = write(NAME + ".flac", "");
		Path sidecar = write(NAME + ".lrc", FILE_LINES);
		Track track = song(address(audio));
		service = new LyricsService(request -> {
			asked.add(request.key());
			return LrclibClient.Result.NOT_FOUND;
		}, cache, attempt -> 30, on::get);
		service.load(track);
		settle();
		assertTrue(service.lyrics().fromFile());

		on.set(false);
		Files.delete(sidecar);
		service.wake();
		assertEquals(LyricsService.State.READY, service.state(), "the current track keeps its loaded lyrics");
		service.load(Track.NONE);
		service.load(track);
		assertEquals(LyricsService.State.IDLE, service.state());
		assertTrue(service.lyrics().isEmpty());
		assertTrue(asked.isEmpty());

		on.set(true);
		service.wake();
		settle();

		assertEquals(List.of(track.key()), asked);
		assertEquals(LyricsService.State.NOT_FOUND, service.state());
		assertEquals(LyricsService.Note.NONE, service.snapshot().note());
		assertTrue(service.lyrics().isEmpty());
	}

	private long savedFiles() throws IOException {
		try (Stream<Path> files = Files.list(cache)) {
			return files.filter(f -> f.getFileName().toString().endsWith(".json")).count();
		}
	}

	@Test
	void theTestsOwnAddressesAreFileAddresses() {
		// Guards the helper: "file:///" and a path, so a wrong address can't make the tests above pass for the wrong reason
		URI u = URI.create(address(music.resolve("x.flac")));
		assertEquals("file", u.getScheme());
		assertFalse(u.getPath().isEmpty());
	}
}
