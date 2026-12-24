package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.media.Track;

/**
 * The test hook's {@code sitesdown on|off} (Q-G383): while on, every lyrics site lookup fails as a dropped connection does,
 * so a test game can show the "can't reach the lyrics sites" row and its Retry the same way every time; once off, Retry
 * finds the lyrics and every call goes to the sites unchanged. The sites are wrapped as the game wraps them: each one on its
 * own, inside the {@link FallbackSource}. All made-up songs and lines; nothing here depends on the Minecraft version.
 */
class SitesDownTest {
	private static final String LINES = "[00:01.00]A made-up line from the site\n[00:04.00]Another made-up line";
	private static final String FILE_LINES = "[00:01.00]A made-up line from the file\n[00:04.00]Another made-up file line";
	private static final Track SONG = new Track("A Made-Up Song", "Made Up Band", "Made Up Album", 200_000, "", "vlc");

	@TempDir
	Path cache;
	@TempDir
	Path music;

	/** Lookups that reached a site (past the switch). */
	private final AtomicInteger reached = new AtomicInteger();
	/** Lookups the lyrics service started (before the switch). */
	private final AtomicInteger asked = new AtomicInteger();
	private LyricsService service;

	@AfterEach
	void stop() throws InterruptedException {
		SitesDown.forTest(false); // never left on for the next test
		if (service != null) {
			service.shutdownAndWait(10, TimeUnit.SECONDS);
		}
	}

	/** A site that has the made-up song (the main one) or nothing (the backup), counting what reaches it. */
	private LyricsSource site(boolean hasIt) {
		return track -> {
			reached.incrementAndGet();
			return hasIt ? new LrclibClient.Result(LINES, null, false) : LrclibClient.Result.NOT_FOUND;
		};
	}

	/** Counts every lookup the service starts, then passes it on as it is. */
	private LyricsSource counted(LyricsSource source) {
		return new LyricsSource() {
			@Override
			public LrclibClient.Result find(Track track) throws IOException, InterruptedException {
				asked.incrementAndGet();
				return source.find(track);
			}

			@Override
			public LrclibClient.Result find(Track track, BooleanSupplier wanted) throws IOException, InterruptedException {
				asked.incrementAndGet();
				return source.find(track, wanted);
			}
		};
	}

	/** The two sites as SkyLyricsClient builds them: each behind its own switch, inside the fallback. */
	private FallbackSource sites() {
		return new FallbackSource(counted(new SitesDown(site(true), "main")), counted(new SitesDown(site(false), "backup")));
	}

	/** A service as the game's, but asking at once, and with no retry of its own while a test watches. */
	private LyricsService start(BooleanSupplier lookUp) {
		return new LyricsService(sites(), cache, failures -> 600_000, lookUp);
	}

	private static void waitFor(String what, BooleanSupplier done) throws InterruptedException {
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
		while (!done.getAsBoolean()) {
			assertTrue(System.nanoTime() < until, "timed out waiting for " + what);
			Thread.sleep(5);
		}
	}

	private static String firstLine(LyricsService s) {
		List<LyricLine> lines = s.lyrics().lines();
		return lines.isEmpty() ? "" : lines.get(0).text();
	}

	private long savedFiles() throws IOException {
		try (Stream<Path> files = Files.walk(cache)) {
			return files.filter(Files::isRegularFile).count();
		}
	}

	@Test
	void anUncachedSongEndsInTheErrorWhileTheSitesAreDownAndNothingIsSaved() throws Exception {
		SitesDown.forTest(true);
		service = start(() -> true);
		service.load(SONG);
		waitFor("the can't-reach state", () -> service.state() == LyricsService.State.ERROR);
		assertTrue(service.lyrics().isEmpty());
		assertTrue(asked.get() >= 1, "the sites were asked");
		assertEquals(0, reached.get(), "no lookup reached a site");
		assertEquals(0, savedFiles(), "an outage is never saved as \"no lyrics\"");
	}

	@Test
	void retryAfterTheSitesComeBackFindsTheLyricsAndLeavesNoNotFoundBehind() throws Exception {
		SitesDown.forTest(true);
		service = start(() -> true);
		service.load(SONG);
		waitFor("the can't-reach state", () -> service.state() == LyricsService.State.ERROR);

		SitesDown.forTest(false);
		service.retry();
		waitFor("the lyrics after Retry", () -> service.state() == LyricsService.State.READY);
		assertTrue(firstLine(service).contains("from the site"), "the site's lyrics show: " + firstLine(service));
		// The main site failed as down a moment ago, so (as in a real outage) the backup is asked first, then the main one
		assertEquals(2, reached.get(), "both sites reached once the switch is off");
		service.shutdownAndWait(10, TimeUnit.SECONDS);

		// The next game (a fresh service on the same folder), sites down again: the saved answer still shows, no site asked
		SitesDown.forTest(true);
		reached.set(0);
		service = start(() -> true);
		service.load(SONG);
		waitFor("the saved lyrics", () -> service.state() == LyricsService.State.READY);
		assertTrue(firstLine(service).contains("from the site"));
		assertEquals(0, reached.get());
	}

	@Test
	void anOutageLeavesNoLastingNotFoundForTheNextGame() throws Exception {
		SitesDown.forTest(true);
		service = start(() -> true);
		service.load(SONG);
		waitFor("the can't-reach state", () -> service.state() == LyricsService.State.ERROR);
		service.shutdownAndWait(10, TimeUnit.SECONDS);

		SitesDown.forTest(false);
		service = start(() -> true);
		service.load(SONG);
		waitFor("the lyrics", () -> service.state() == LyricsService.State.READY);
		assertTrue(firstLine(service).contains("from the site"));
		assertEquals(1, reached.get(), "the song was asked about again, not read as \"no lyrics\"");
	}

	@Test
	void aLrcBesideTheSongStillShowsWhileTheSitesAreDown() throws Exception {
		Path audio = Files.writeString(music.resolve("Made Up Song.flac"), "");
		Files.writeString(music.resolve("Made Up Song.lrc"), FILE_LINES);
		Track fromFile = new Track("Made Up Song", "Made Up Band", "", 200_000, "", "vlc", audio.toUri().toString());
		SitesDown.forTest(true);
		service = start(() -> true);
		service.load(fromFile);
		waitFor("the file's lyrics", () -> service.state() == LyricsService.State.READY);
		assertTrue(firstLine(service).contains("from the file"));
		assertEquals(0, asked.get(), "the file wins: no site asked");
	}

	@Test
	void withLyricsOffNothingIsLookedUpWhileTheSitesAreDown() throws Exception {
		AtomicBoolean on = new AtomicBoolean(false);
		SitesDown.forTest(true);
		service = start(on::get);
		service.load(SONG);
		service.retry();
		for (int i = 0; i < 20; i++) {
			service.wake();
			Thread.sleep(5);
		}
		assertEquals(LyricsService.State.IDLE, service.state(), "Lyrics off say so, not the can't-reach row");
		assertEquals(0, asked.get(), "no lookup started");

		// Lyrics back on, sites still down: now the song is asked about, and fails as offline
		on.set(true);
		service.wake();
		waitFor("the can't-reach state", () -> service.state() == LyricsService.State.ERROR);
		assertEquals(0, reached.get());
	}

	/** A site that answers each kind of lookup with its own result, and says which it was asked and with what. */
	private static final class Recording implements LyricsSource {
		final LrclibClient.Result plain = new LrclibClient.Result("[00:01.00]plain", null, false);
		final LrclibClient.Result wantedOne = new LrclibClient.Result("[00:01.00]wanted", null, false);
		final LrclibClient.Result byArtist = new LrclibClient.Result("[00:01.00]artist", null, false);
		Track track;
		BooleanSupplier wanted;

		@Override
		public LrclibClient.Result find(Track t) {
			track = t;
			return plain;
		}

		@Override
		public LrclibClient.Result find(Track t, BooleanSupplier w) {
			track = t;
			wanted = w;
			return wantedOne;
		}

		@Override
		public LrclibClient.Result findByTheArtist(Track t, BooleanSupplier w) {
			track = t;
			wanted = w;
			return byArtist;
		}
	}

	@Test
	void offEveryCallGoesToTheSiteUnchanged() throws Exception {
		assertFalse(SitesDown.forTest(), "off unless a test check turns it on");
		Recording site = new Recording();
		SitesDown wrapped = new SitesDown(site, "made-up site");
		BooleanSupplier wanted = () -> true;

		assertSame(site.plain, wrapped.find(SONG));
		assertSame(SONG, site.track);
		assertSame(site.wantedOne, wrapped.find(SONG, wanted));
		assertSame(wanted, site.wanted, "the same stop check reaches the site");
		site.wanted = null;
		assertSame(site.byArtist, wrapped.findByTheArtist(SONG, wanted), "a copy by the artist only is still asked for as such");
		assertSame(wanted, site.wanted);

		// The site's own failure comes through as it is (a 429's wait still counts)
		LrclibClient.StatusException busy = new LrclibClient.StatusException(429, 5_000);
		SitesDown failing = new SitesDown(t -> {
			throw busy;
		}, "busy site");
		assertSame(busy, assertThrows(LrclibClient.StatusException.class, () -> failing.find(SONG, wanted)));
	}

	@Test
	void onEveryKindOfLookupFailsBeforeTheSite() {
		Recording site = new Recording();
		SitesDown wrapped = new SitesDown(site, "made-up site");
		SitesDown.forTest(true);
		IOException e = assertThrows(IOException.class, () -> wrapped.find(SONG));
		assertTrue(e.getMessage().contains("made-up site"), e.getMessage());
		assertThrows(IOException.class, () -> wrapped.find(SONG, () -> true));
		assertThrows(IOException.class, () -> wrapped.findByTheArtist(SONG, () -> true));
		assertEquals(null, site.track, "nothing reached the site");
		// counted as the site being down, so the fallback skips it for a while as in a real outage
		assertTrue(FallbackSource.saysSiteIsDown(e));
		assertTrue(LyricsService.temporary(e), "tried again while the song plays, never saved as \"no lyrics\"");
	}
}
