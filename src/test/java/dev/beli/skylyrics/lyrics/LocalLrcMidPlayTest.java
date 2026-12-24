package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import dev.beli.skylyrics.media.Track;
import dev.beli.skylyrics.render.LyricsRenderer;

/**
 * A player with its own music library (mpv, Strawberry) plays "Song.flac"; while it plays, LRCGET or Picard saves "Song.lrc"
 * beside it. The game's tick asks the service to look again now and then ({@link LyricsService#checkLocalFile}): within a few
 * seconds the file's lyrics replace the site's (or the "no lyrics"), with no Retry, and they stay. The look is one small
 * check of the song's folder every few seconds, not a read every frame. On a disk that tells upper and lower case apart
 * (Linux), "Song.Lrc" and "SONG.LRC" count too. All lyrics here are made up, in a temp folder.
 */
class LocalLrcMidPlayTest {
	private static final String FILE_LINES = "[00:01.00]A made-up line from the file\n[00:05.00]Another made-up line from the file";
	private static final String SITE_LINES = "[00:01.00]A made-up line from a site\n[00:05.00]Another made-up line from a site";
	private static final String NAME = "Nova Lane - Paper Moon";

	@TempDir
	Path music;
	@TempDir
	Path cache;

	private final List<String> asked = new CopyOnWriteArrayList<>();
	/** What the site answers: its lyrics, nothing, or that it can't be reached. */
	private final AtomicReference<String> siteSays = new AtomicReference<>("lyrics");
	private LyricsService service;

	private final LyricsSource site = track -> {
		asked.add(track.key());
		return switch (siteSays.get()) {
			case "nothing" -> LrclibClient.Result.NOT_FOUND;
			case "down" -> throw new IOException("the lyrics site is unavailable");
			default -> new LrclibClient.Result(SITE_LINES, null, false);
		};
	};

	@AfterEach
	void stop() throws InterruptedException {
		if (service != null) {
			service.shutdownAndWait(5, TimeUnit.SECONDS);
		}
	}

	private LyricsService service() {
		service = new LyricsService(site, cache, attempt -> 150, () -> true);
		return service;
	}

	private static void waitFor(java.util.function.BooleanSupplier done, String what) throws InterruptedException {
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
		while (!done.getAsBoolean()) {
			assertTrue(System.nanoTime() < until, "timed out waiting for " + what);
			Thread.sleep(5);
		}
	}

	/** Ticks the way the game does (about 20 a second) until {@code done}, for at most {@code ms}. @return whether it came */
	private boolean tickUntil(java.util.function.BooleanSupplier done, long ms) throws InterruptedException {
		long until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(ms);
		while (System.nanoTime() - until < 0) {
			service.checkLocalFile();
			if (done.getAsBoolean()) {
				return true;
			}
			Thread.sleep(50);
		}
		return done.getAsBoolean();
	}

	private Path write(String name, String text) throws IOException {
		Path file = music.resolve(name);
		Files.writeString(file, text, StandardCharsets.UTF_8);
		return file;
	}

	private static Track song(Path audio) {
		return new Track("Paper Moon", "Nova Lane", "", 180_000, "", "mpv", audio.toUri().toASCIIString());
	}

	private boolean fileShown() {
		LyricsService.Snapshot s = service.snapshot();
		return s.state() == LyricsService.State.READY && s.lyrics().fromFile() && !s.lyrics().isEmpty()
				&& s.lyrics().lines().get(0).text().contains("file");
	}

	private boolean settledOn(LyricsService.State state) {
		return service.state() == state;
	}

	@Test
	void aLrcSavedWhileTheSongPlaysReplacesTheSitesLyricsWithinAFewSeconds() throws Exception {
		Path audio = write(NAME + ".flac", "");
		service().load(song(audio));
		waitFor(() -> settledOn(LyricsService.State.READY), "the site's lyrics");
		assertFalse(service.lyrics().fromFile());

		write(NAME + ".lrc", FILE_LINES); // LRCGET saves it mid-song
		// The game's own interval (a few seconds), no Retry
		assertTrue(tickUntil(this::fileShown, 8_000), "the file saved mid-song was not picked up without a Retry");
		assertEquals(1, asked.size(), "nothing more went to a site");
	}

	@Test
	void aLrcSavedAfterNoLyricsWereFoundIsPickedUp() throws Exception {
		siteSays.set("nothing");
		Path audio = write(NAME + ".mp3", "");
		service().localCheckMs = 50;
		service.load(song(audio));
		waitFor(() -> settledOn(LyricsService.State.NOT_FOUND), "no lyrics");
		write(NAME + ".lrc", FILE_LINES);
		assertTrue(tickUntil(this::fileShown, 5_000), "the file saved after \"no lyrics\" was not picked up");
	}

	/** The site is down and a retry is waiting when the file comes: the file's lyrics stay, and the retries stop. */
	@Test
	void aLrcSavedWhileTheSiteIsDownStopsTheRetriesAndStays() throws Exception {
		siteSays.set("down");
		Path audio = write(NAME + ".flac", "");
		service().localCheckMs = 50;
		service.load(song(audio));
		waitFor(() -> settledOn(LyricsService.State.ERROR), "the site's failure");
		write(NAME + ".lrc", FILE_LINES);
		assertTrue(tickUntil(this::fileShown, 5_000), "the file was not picked up while the site was down");
		siteSays.set("lyrics"); // the site comes back: its copy must not take the file's place
		int askedThen = asked.size();
		assertFalse(tickUntil(() -> !fileShown(), 1_000), "the file's lyrics flickered back to the site's");
		assertTrue(service.awaitIdle(10, TimeUnit.SECONDS));
		assertTrue(fileShown());
		assertTrue(asked.size() <= askedThen + 1, "the retries went on behind the file's lyrics: " + asked.size() + " asks");
	}

	@Test
	void onceTheFileIsShownItStaysAndIsNotReadAgainAndAgain() throws Exception {
		Path audio = write(NAME + ".flac", "");
		AtomicInteger reads = new AtomicInteger();
		service().localLrc = new LocalLrc.Timed(uri -> {
			reads.incrementAndGet();
			return LocalLrc.read(uri);
		}, LocalLrc.READ_TIMEOUT_MS);
		service.localCheckMs = 50;
		service.load(song(audio));
		waitFor(() -> settledOn(LyricsService.State.READY), "the site's lyrics");
		write(NAME + ".lrc", FILE_LINES);
		assertTrue(tickUntil(this::fileShown, 5_000));
		assertTrue(service.awaitIdle(10, TimeUnit.SECONDS));
		int after = reads.get();
		assertFalse(tickUntil(() -> !fileShown(), 600), "the file's lyrics went away");
		assertTrue(service.awaitIdle(10, TimeUnit.SECONDS));
		assertEquals(after, reads.get(), "the file was read again while its lyrics were on show");
	}

	/** The look is cheap: ticked every frame, the folder is looked at once per interval, and read only when it changed. */
	@Test
	void aFolderThatDoesNotChangeIsNotReadEveryTick() throws Exception {
		Path audio = write(NAME + ".flac", "");
		AtomicInteger reads = new AtomicInteger();
		service().localLrc = new LocalLrc.Timed(uri -> {
			reads.incrementAndGet();
			return LocalLrc.read(uri);
		}, LocalLrc.READ_TIMEOUT_MS);
		service.load(song(audio));
		waitFor(() -> settledOn(LyricsService.State.READY), "the site's lyrics");
		assertTrue(service.awaitIdle(10, TimeUnit.SECONDS));
		int start = reads.get();
		// A thousand frames in a row, at the game's own interval: at most one look goes out
		for (int i = 0; i < 1000; i++) {
			service.checkLocalFile();
		}
		assertTrue(service.awaitIdle(10, TimeUnit.SECONDS));
		assertTrue(reads.get() - start <= 1, "a thousand ticks read the folder " + (reads.get() - start) + " times");

		// Ticked for a while at a short interval with nothing new in the folder: once it is known to be unchanged, no more reads
		service.localCheckMs = 30;
		tickUntil(() -> false, 400);
		assertTrue(service.awaitIdle(10, TimeUnit.SECONDS));
		int settled = reads.get();
		tickUntil(() -> false, 400);
		assertTrue(service.awaitIdle(10, TimeUnit.SECONDS));
		assertEquals(settled, reads.get(), "an unchanged folder was read again");
		assertFalse(service.lyrics().fromFile());
	}

	@Test
	void lyricsTurnedOffLookAtNoFolder() throws Exception {
		Path audio = write(NAME + ".flac", "");
		java.util.concurrent.atomic.AtomicBoolean on = new java.util.concurrent.atomic.AtomicBoolean(true);
		service = new LyricsService(site, cache, attempt -> 150, on::get);
		service.localCheckMs = 30;
		service.load(song(audio));
		waitFor(() -> settledOn(LyricsService.State.READY), "the site's lyrics");
		on.set(false);
		write(NAME + ".lrc", FILE_LINES);
		assertFalse(tickUntil(this::fileShown, 400), "the folder was looked at with Lyrics off");
	}

	/** On Linux the names differ by case; on Windows and macOS they are the same file, and the test passes there as well. */
	@ParameterizedTest
	@ValueSource(strings = {".Lrc", "upper.LRC", ".lRc", "upper.lrc", ".Txt"})
	void aLrcNamedInOtherCaseIsFound(String ending) throws Exception {
		Path audio = write(NAME + ".flac", "");
		String name = ending.startsWith("upper") ? NAME.toUpperCase(Locale.ROOT) + ending.substring("upper".length()) : NAME + ending;
		write(name, FILE_LINES);
		assertEquals(FILE_LINES, LocalLrc.read(audio.toUri().toASCIIString()), name);
		service().load(song(audio));
		waitFor(() -> settledOn(LyricsService.State.READY), "the lyrics");
		assertTrue(fileShown(), name + " was not used");
		assertEquals(List.of(), asked);
	}

	/** Saved mid-song under another case ("Song.Lrc"): found by the look as well. */
	@Test
	void aLrcInOtherCaseSavedMidSongIsFound() throws Exception {
		Path audio = write(NAME + ".flac", "");
		service().localCheckMs = 50;
		service.load(song(audio));
		waitFor(() -> settledOn(LyricsService.State.READY), "the site's lyrics");
		write(NAME + ".Lrc", FILE_LINES);
		assertTrue(tickUntil(this::fileShown, 5_000), "Song.Lrc saved mid-song was not picked up");
	}

	/** An exactly named "Song.lrc" still wins over another case's, and a plain ".txt" in any case still doesn't count. */
	@Test
	void theExactNameWinsAndAPlainTxtInOtherCaseIsNotUsed() throws Exception {
		Path audio = write(NAME + ".flac", "");
		write(NAME + ".lrc", FILE_LINES);
		Path other = music.resolve(NAME + ".lRc");
		if (!Files.exists(other)) { // a case-sensitive disk: both files exist
			Files.writeString(other, SITE_LINES.replace("site", "wrong file"), StandardCharsets.UTF_8);
		}
		assertTrue(LocalLrc.read(audio.toUri().toASCIIString()).contains("from the file"));

		Path second = write("Other Song.mp3", "");
		write("Other Song.TXT", "Notes to myself\nbuy milk");
		assertEquals(null, LocalLrc.read(second.toUri().toASCIIString()));
	}

	/**
	 * LRCGET fetches from LRCLIB, so the .lrc it saves mid-song mostly has the very lines the site gave. Swapping in the file's
	 * copy must not start the line on show over (or drop the World words): only the Music tab's "from the file" changes.
	 */
	@Test
	void theSameLinesFromTheFileDoNotStartTheLineOver() throws Exception {
		Path audio = write(NAME + ".flac", "");
		service().localCheckMs = 50;
		service.load(song(audio));
		waitFor(() -> settledOn(LyricsService.State.READY), "the site's lyrics");
		Lyrics before = service.lyrics();
		assertFalse(before.fromFile());
		write(NAME + ".lrc", SITE_LINES);
		assertTrue(tickUntil(() -> service.lyrics().fromFile(), 5_000), "the file's copy was not picked up");
		Lyrics after = service.lyrics();
		assertEquals(before.lines(), after.lines());
		assertEquals(LyricsService.State.READY, service.state());
		assertFalse(LyricsRenderer.startsOver(before, after), "the same lines from the file started the line on show over");

		Lyrics other = LrcParser.parseSynced(FILE_LINES).asFromFile();
		assertTrue(LyricsRenderer.startsOver(after, other), "other lines must still start over");
		assertTrue(LyricsRenderer.startsOver(Lyrics.NONE, after));
	}

	/** The song's own name with every letter's case turned round: "Song.flac" -> "sONG.FLAC". */
	private static String flipped(String name) {
		StringBuilder out = new StringBuilder();
		name.codePoints().forEach(c -> out.appendCodePoint(Character.isUpperCase(c) ? Character.toLowerCase(c)
				: Character.isLowerCase(c) ? Character.toUpperCase(c) : c));
		return out.toString();
	}

	/**
	 * A folder that finds the song's file under its name in another case (Windows, macOS, a case-insensitive share) can't
	 * hold a "Song.Lrc" the exact name missed: it is never listed. On a case-sensitive disk the song's file in the other
	 * case stands in for that answer.
	 */
	@Test
	void aCaseInsensitiveFolderIsNeverListed() throws Exception {
		Path audio = write(NAME + ".flac", "");
		Path other = music.resolve(flipped(NAME + ".flac"));
		if (!Files.exists(other)) {
			Files.writeString(other, "");
		}
		AtomicInteger lists = new AtomicInteger();
		LocalLrc.Timed timed = new LocalLrc.Timed((folder, stem) -> {
			lists.incrementAndGet();
			return List.of();
		}, LocalLrc.READ_TIMEOUT_MS, LocalLrc.READ_TIMEOUT_MS);
		assertNull(timed.read(audio.toUri().toASCIIString()));
		assertNull(timed.read(audio.toUri().toASCIIString()));
		assertEquals(0, lists.get(), "a folder that answers in any case was listed");
	}

	/**
	 * On a slow share one big flat folder can take longer to list than a read may take. A listing that hangs (as a share that
	 * stopped answering does, deaf to interrupts) must not keep the next song's own .lrc from being read.
	 */
	@Test
	void aListingThatHangsDoesNotTurnAwayTheNextSongsRead() throws Exception {
		Path audio = write(NAME + ".flac", "");
		Path second = write("Other Band - Other Song.flac", "");
		write("Other Band - Other Song.lrc", FILE_LINES);
		CountDownLatch release = new CountDownLatch(1);
		AtomicInteger lists = new AtomicInteger();
		LocalLrc.Timed timed = new LocalLrc.Timed((folder, stem) -> {
			lists.incrementAndGet();
			long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
			while (System.nanoTime() - until < 0) {
				try {
					if (release.await(50, TimeUnit.MILLISECONDS)) {
						break;
					}
				} catch (InterruptedException ignored) {
					// a share that hangs doesn't hear it
				}
			}
			return List.of();
		}, 1500, 300);
		try {
			assertNull(timed.read(audio.toUri().toASCIIString()));
			assertEquals(FILE_LINES, timed.read(second.toUri().toASCIIString()), "the next song's .lrc was turned away");
		} finally {
			release.countDown();
		}
	}
}
