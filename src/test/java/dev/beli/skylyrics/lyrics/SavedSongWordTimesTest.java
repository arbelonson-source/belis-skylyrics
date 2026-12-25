package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.media.Track;

/**
 * A song whose lyrics 0.9.0 or 0.9.1 saved, before LRCLIB's word times were read: it shows from its file at once, and once
 * 10 seconds of it were played LRCLIB is asked, one time, whether it has word times now. The clock is made up, and so are all lyrics.
 */
class SavedSongWordTimesTest {
	/** Four lines of 4 s, from 1 s on. */
	private static final String SAVED = "[00:01.00]Paper boats go by\n[00:05.00]Down the silver bay\n[00:09.00]Lanterns on the pier\n[00:13.00]Humming all the way";
	private static final String TIMED = """
			[00:01.00]<00:01.00>Paper <00:02.00>boats <00:02.50>go <00:03.00>by<00:04.00>
			[00:05.00]<00:05.00>Down <00:06.00>the <00:06.50>silver <00:07.00>bay<00:08.00>
			[00:09.00]<00:09.00>Lanterns <00:10.00>on <00:10.50>the <00:11.00>pier<00:12.00>
			[00:13.00]<00:13.00>Humming <00:14.00>all <00:14.50>the <00:15.00>way<00:16.00>""";
	private static final LrclibClient.Result WORD_TIMES = new LrclibClient.Result(TIMED, null, false);
	private static final Track SONG = song("Made Up Bay", 200_000);
	private static final long WAIT_MS = LyricsService.RECHECK_AFTER_PLAY_MS;
	/** A time in the middle of the second line, where nothing may change. */
	private static final long MID_LINE = 6_200;

	@TempDir
	Path cache;

	private final AtomicLong clock = new AtomicLong(-5_000_000_000L); // the real one can be below zero too
	private final AtomicBoolean on = new AtomicBoolean(true);
	private final List<String> asked = new CopyOnWriteArrayList<>();
	/** The songs the player gave a timing of their own. */
	private final Set<String> ownTiming = new HashSet<>();
	private LyricsService service;

	@AfterEach
	void stop() throws InterruptedException {
		if (service != null) {
			service.shutdownAndWait(10, TimeUnit.SECONDS);
		}
	}

	private static Track song(String title, long lengthMs) {
		return new Track(title, "Made Up Band", "Made Up Album", lengthMs, "", "spotify");
	}

	/** The game's own service (its 10 s wait), on the made-up clock. Starting another one is a new game. */
	private void start(LyricsSource source) throws InterruptedException {
		stop();
		service = new LyricsService(new LyricsSource() {
			@Override
			public LrclibClient.Result find(Track t) throws IOException, InterruptedException {
				asked.add(t.title());
				return source.find(t);
			}
		}, cache, n -> 1, on::get, 0, () -> false, t -> ownTiming.contains(t.title()), WAIT_MS, clock::get);
	}

	private Path fileOf(Track t) throws Exception {
		String id = (t.artist() + "\n" + t.title() + "\n" + t.album() + "\n" + Math.round(t.lengthMs() / 2000.0)).toLowerCase(Locale.ROOT);
		byte[] hash = MessageDigest.getInstance("SHA-256").digest(id.getBytes(StandardCharsets.UTF_8));
		return cache.resolve(HexFormat.of().formatHex(hash, 0, 12) + ".json");
	}

	/** A file as 0.9.0 and 0.9.1 write it. */
	private void save(Track t, String fields) throws Exception {
		Files.writeString(fileOf(t), "{" + fields + ",\"savedAt\":1763000000000,\"v\":3}");
	}

	private void save(Track t) throws Exception {
		save(t, "\"synced\":\"" + SAVED.replace("\n", "\\n") + "\",\"instrumental\":false,\"backup\":false,\"romajiAsked\":true");
	}

	private String file(Track t) throws Exception {
		return Files.readString(fileOf(t));
	}

	private static void waitFor(BooleanSupplier done, String what) throws InterruptedException {
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
		while (!done.getAsBoolean()) {
			assertTrue(System.nanoTime() < until, "timed out waiting for " + what);
			Thread.sleep(5);
		}
	}

	/** Loads the song and waits for its saved lyrics. */
	private Lyrics load(Track t) throws Exception {
		service.load(t);
		waitFor(() -> service.track().title().equals(t.title()) && service.state() == LyricsService.State.READY, "the saved lyrics");
		settle();
		return service.lyrics();
	}

	private void settle() throws Exception {
		assertTrue(service.awaitIdle(10, TimeUnit.SECONDS));
	}

	/** The game's ticks (20 a second) for this long, the song standing at {@code at}; what they start is done afterwards. */
	private void ticks(Track t, long ms, boolean running, long at) throws Exception {
		service.played(t, running, at);
		for (long done = 0; done < ms; done += 50) {
			clock.addAndGet(50_000_000);
			service.played(t, running, at);
		}
		settle();
	}

	private void play(Track t, long ms) throws Exception {
		ticks(t, ms, true, MID_LINE);
	}

	private int timedLines() {
		Lyrics l = service.lyrics();
		int n = 0;
		for (int i = 0; i < l.lines().size(); i++) {
			n += l.wordTimed(i) ? 1 : 0;
		}
		return n;
	}

	@Test
	void aSavedSongIsAskedAboutOnceAfterTenSecondsOfPlay() throws Exception {
		save(SONG);
		start(t -> WORD_TIMES);
		load(SONG);
		assertEquals("Paper boats go by", service.lyrics().get(0).text());
		play(SONG, WAIT_MS - 100);
		assertEquals(List.of(), asked, "not before 10 s of it were played");
		play(SONG, 200);
		assertEquals(List.of(SONG.title()), asked);
		assertTrue(file(SONG).contains("<00:02.00>"), "the word times are saved: " + file(SONG));
		assertTrue(file(SONG).contains("\"v\":4"), file(SONG));
		ticks(SONG, 100, true, 9_050); // the next line comes up
		assertEquals(4, timedLines());
		play(SONG, 180_000);
		assertEquals(1, asked.size(), "once a play");

		start(t -> WORD_TIMES); // the next game
		load(SONG);
		assertEquals(4, timedLines(), "word times from the file at once");
		play(SONG, 60_000);
		assertEquals(1, asked.size(), "and never again");
	}

	@Test
	void pausedTimeDoesNotCount() throws Exception {
		save(SONG);
		start(t -> WORD_TIMES);
		load(SONG);
		play(SONG, 6_000);
		ticks(SONG, 60_000, false, MID_LINE);
		play(SONG, 3_900);
		assertEquals(List.of(), asked, "9.9 s played, a minute paused");
		play(SONG, 200);
		assertEquals(1, asked.size());
	}

	@Test
	void aLateTickCountsAsASecondAtMost() throws Exception {
		save(SONG);
		start(t -> WORD_TIMES);
		load(SONG);
		play(SONG, 1_000);
		clock.addAndGet(TimeUnit.HOURS.toNanos(8)); // the PC slept
		play(SONG, 1_000);
		assertEquals(List.of(), asked);
	}

	@Test
	void songsSkippedThroughAskNothing() throws Exception {
		start(t -> WORD_TIMES);
		for (int i = 0; i < 10; i++) {
			Track t = song("Skipped " + i, 200_000);
			save(t);
			load(t);
			play(t, 9_500);
		}
		assertEquals(List.of(), asked);
		// The tracker is on the next song a moment before its lyrics are asked for: that moment is not the last song's
		play(song("Next", 200_000), 5_000);
		assertEquals(List.of(), asked);
	}

	@Test
	void theSongsLengthComingInLateDoesNotStartTheCountOver() throws Exception {
		save(SONG);
		start(t -> WORD_TIMES);
		load(SONG);
		play(SONG, 9_000);
		Track longer = song(SONG.title(), SONG.lengthMs() + 200); // the same file still
		assertEquals(fileOf(SONG), fileOf(longer));
		load(longer);
		play(longer, 1_100);
		assertEquals(1, asked.size());
	}

	@Test
	void aFailedAnswerKeepsTheWordsAndIsTriedOnTheNextPlayOnly() throws Exception {
		save(SONG);
		String before = file(SONG);
		for (IOException failure : List.of(new IOException("offline"), new LrclibClient.StatusException(429), new LrclibClient.StatusException(503))) {
			asked.clear();
			start(t -> {
				throw failure;
			});
			Lyrics shown = load(SONG);
			play(SONG, 190_000);
			assertEquals(1, asked.size(), failure + ": one try, no loop");
			assertSame(shown, service.lyrics(), "the saved words stay on show");
			assertEquals(LyricsService.State.READY, service.state());
			assertEquals(before, file(SONG), "the file is as it was");
		}
		start(t -> WORD_TIMES);
		load(SONG);
		play(SONG, WAIT_MS);
		assertTrue(file(SONG).contains("<00:02.00>"), "a later play gets them");
	}

	@Test
	void anAnswerWithoutWordTimesKeepsTheSavedWordsAndIsNotAskedForAgain() throws Exception {
		LrclibClient.Result[] answers = {LrclibClient.Result.NOT_FOUND, new LrclibClient.Result(SAVED, null, false),
				new LrclibClient.Result("[00:02.00]Another made-up text", null, false), new LrclibClient.Result(null, "Only plain words", false),
				new LrclibClient.Result(null, null, true)};
		for (LrclibClient.Result answer : answers) {
			asked.clear();
			save(SONG);
			for (int play = 0; play < 2; play++) {
				start(t -> answer);
				Lyrics shown = load(SONG);
				play(SONG, 60_000);
				ticks(SONG, 100, true, 9_050);
				assertSame(shown, service.lyrics(), "the saved lyrics stay: " + answer);
				assertTrue(file(SONG).contains("Paper boats go by"), "and so does the file: " + file(SONG));
				assertEquals(1, asked.size(), "an answer is an answer: " + answer);
			}
			assertTrue(file(SONG).contains("\"savedAt\":1763000000000,\"v\":4"), file(SONG));
		}
	}

	@Test
	void theNewLyricsComeInBetweenTwoLines() throws Exception {
		save(SONG);
		start(t -> WORD_TIMES);
		Lyrics shown = load(SONG);
		play(SONG, 12_000);
		assertEquals(1, asked.size());
		assertSame(shown, service.lyrics(), "in the middle of a line: not yet");
		ticks(SONG, 100, true, 8_990);
		assertSame(shown, service.lyrics(), "its last moment: not yet");
		ticks(SONG, 100, true, 9_020);
		assertEquals(4, timedLines(), "the next line has come up");
		assertEquals(LyricsService.State.READY, service.state());
	}

	@Test
	void linesCutInOtherPlacesWaitForAPauseInBothButNotForEver() throws Exception {
		// The new text starts its lines 0.4 s later: at a line change of the old one it is still in the line before
		String later = TIMED.replaceAll("(\\d\\d:\\d\\d)\\.00", "$1.40").replaceAll("<\\d\\d:\\d\\d\\.\\d\\d>(?=\\n|$)", "");
		save(SONG);
		start(t -> new LrclibClient.Result(later, null, false));
		Lyrics shown = load(SONG);
		play(SONG, 10_100);
		assertEquals(1, asked.size());
		ticks(SONG, 100, true, 9_050);
		assertSame(shown, service.lyrics(), "the new text is still in its line before");
		play(SONG, LyricsService.SWAP_PATIENCE_MS);
		assertSame(shown, service.lyrics(), "still never in the middle of a line");
		ticks(SONG, 100, true, 9_050);
		assertEquals(4, timedLines(), "after a while the line change on show is enough");
	}

	/** {@link #TIMED} from an upload whose lines and words all come this much later. */
	private static LrclibClient.Result later(int ms) {
		return new LrclibClient.Result(Pattern.compile("(\\d\\d)\\.(\\d\\d)(?=[]>])").matcher(TIMED).replaceAll(m -> {
			int at = Integer.parseInt(m.group(1)) * 1000 + Integer.parseInt(m.group(2)) * 10 + ms;
			return String.format(Locale.ROOT, "%02d.%03d", at / 1000, at % 1000);
		}), null, false);
	}

	/** The player's own timing for a song corrects the saved lines: over lines that start elsewhere it would put the song off. */
	@Test
	void aSongWithItsOwnTimingKeepsTheLinesThatTimingFits() throws Exception {
		ownTiming.add(SONG.title());
		save(SONG);
		for (int play = 0; play < 2; play++) {
			start(t -> later(400));
			Lyrics shown = load(SONG);
			play(SONG, 60_000);
			ticks(SONG, 100, true, 9_050);
			assertSame(shown, service.lyrics(), "play " + play);
			assertEquals(1, asked.size(), "asked once, not on every play");
			assertTrue(file(SONG).contains("[00:01.00]Paper boats go by") && file(SONG).contains("\"v\":4"), file(SONG));
		}
		service.retry(); // Look again
		settle();
		assertEquals(4, timedLines(), "asked for by the player, the new ones come");
	}

	@Test
	void aSongWithItsOwnTimingGetsWordTimesForTheSameLines() throws Exception {
		ownTiming.add(SONG.title());
		for (LrclibClient.Result answer : List.of(WORD_TIMES, later(250))) {
			save(SONG);
			start(t -> answer);
			load(SONG);
			play(SONG, 60_000);
			ticks(SONG, 100, true, 9_050);
			assertEquals(4, timedLines());
		}
		// One line of four elsewhere is still the same timing; three of four are not
		for (int moved : new int[] {1, 3}) {
			String[] rows = TIMED.split("\n"), late = later(900).synced().split("\n");
			System.arraycopy(late, 0, rows, 0, moved);
			save(SONG);
			start(t -> new LrclibClient.Result(String.join("\n", rows), null, false));
			load(SONG);
			play(SONG, 60_000);
			assertEquals(moved == 1, file(SONG).contains("<00:14.00>"), moved + " lines moved");
		}
	}

	/**
	 * Tap to sync gives a song its timing in the middle of a play: after LRCLIB was asked, while its answer is on its way or
	 * waits for a gap between two lines. That timing was made on the lines on show.
	 */
	@Test
	void aTimingGivenWhileTheNewLinesWaitKeepsTheLinesItWasMadeOn() throws Exception {
		save(SONG);
		start(t -> later(400));
		Lyrics shown = load(SONG);
		play(SONG, WAIT_MS + 1_000); // asked and answered; in the middle of a line the new lines wait
		assertEquals(1, asked.size());
		assertSame(shown, service.lyrics());
		ownTiming.add(SONG.title()); // the taps agree
		ticks(SONG, 100, true, 9_050); // between two lines
		assertSame(shown, service.lyrics(), "the timing was made on these lines");
		assertTrue(file(SONG).contains("[00:01.00]Paper boats go by") && file(SONG).contains("\"v\":4"), file(SONG));
		// The next game shows the same lines and asks nothing
		start(t -> later(400));
		load(SONG);
		play(SONG, 60_000);
		ticks(SONG, 100, true, 9_050);
		assertEquals(1, asked.size());
		assertEquals(0, timedLines());

		// Word times for the very same lines still come in
		ownTiming.clear();
		save(SONG);
		start(t -> WORD_TIMES);
		load(SONG);
		play(SONG, WAIT_MS + 1_000);
		ownTiming.add(SONG.title());
		ticks(SONG, 100, true, 9_050);
		assertEquals(4, timedLines());
	}

	@Test
	void aSongWithoutItsOwnTimingTakesTheNewLines() throws Exception {
		ownTiming.add("Another song");
		save(SONG);
		start(t -> later(400));
		load(SONG);
		play(SONG, 60_000);
		assertTrue(file(SONG).contains("<00:02.400>"), file(SONG));
	}

	/** The same for a file from before version 3, whose whole answer is looked up again. */
	@Test
	void anEvenOlderFileKeepsTheLinesItsOwnTimingFitsToo() throws Exception {
		String synced = "\"synced\":\"" + SAVED.replace("\n", "\\n") + "\",\"instrumental\":false", plain = "\"plain\":\"Paper boats go by\",\"instrumental\":false";
		for (boolean own : new boolean[] {true, false}) {
			ownTiming.clear();
			if (own) {
				ownTiming.add(SONG.title());
			}
			for (String saved : List.of(synced, plain)) {
				Files.writeString(fileOf(SONG), "{" + saved + ",\"savedAt\":1731650000000,\"v\":2}");
				start(t -> later(400));
				load(SONG);
				asked.clear();
				play(SONG, 60_000);
				assertEquals(1, asked.size());
				boolean kept = own && saved.equals(synced); // plain words have no times a correction could fit
				assertEquals(kept, !file(SONG).contains("<00:02.400>"), own + " " + file(SONG));
				assertTrue(file(SONG).contains("\"v\":4"), "and isn't asked about again");
			}
		}
	}

	@Test
	void anotherSongOrALookAgainDropsTheWaitingOnes() throws Exception {
		Track other = song("Other", 200_000);
		save(SONG);
		save(other);
		start(t -> WORD_TIMES);
		load(SONG);
		play(SONG, 10_100); // answered, waiting for a line change
		Lyrics shown = load(other);
		ticks(other, 100, true, 9_050);
		assertSame(shown, service.lyrics(), "the last song's words must not show on this one");

		play(other, 5_000);
		asked.clear();
		service.retry();
		settle();
		assertEquals(List.of("Other"), asked, "Look again asks at once");
		assertEquals(4, timedLines(), "and shows what it got at once");
		play(other, 60_000);
		assertEquals(1, asked.size(), "nothing left to ask");
	}

	@Test
	void whileLyricsAreOffNothingIsAsked() throws Exception {
		save(SONG);
		start(t -> WORD_TIMES);
		load(SONG);
		on.set(false);
		service.wake();
		play(SONG, 60_000);
		assertEquals(List.of(), asked);
		on.set(true);
		service.wake();
		play(SONG, 100);
		assertEquals(1, asked.size());
	}

	@Test
	void theSongsOwnFileIsNeverReplaced(@TempDir Path music) throws Exception {
		Path audio = Files.writeString(music.resolve("bay.flac"), "");
		Track local = new Track("Made Up Bay", "Made Up Band", "Made Up Album", 200_000, "", "vlc", audio.toUri().toString());
		save(local);
		start(t -> WORD_TIMES);
		service.localCheckMs = 0;
		load(local);
		play(local, 10_100); // answered, waiting for a line change
		assertEquals(1, asked.size());
		Files.writeString(music.resolve("bay.lrc"), "[00:01.00]From my own file\n[00:09.00]And its second line");
		waitFor(() -> {
			service.checkLocalFile();
			return service.lyrics().fromFile();
		}, "the song's own .lrc");
		ticks(local, 100, true, 9_050);
		assertTrue(service.lyrics().fromFile());
		// Saved before the 10 s are over, nothing is asked at all
		asked.clear();
		save(local);
		start(t -> WORD_TIMES);
		load(local);
		assertTrue(service.lyrics().fromFile());
		play(local, 60_000);
		assertEquals(List.of(), asked);
	}

	@Test
	void onlyLrclibIsAskedAndNotWhileItIsDown() throws Exception {
		AtomicBoolean down = new AtomicBoolean();
		List<String> backup = new CopyOnWriteArrayList<>();
		AtomicLong now = new AtomicLong();
		FallbackSource sites = new FallbackSource(t -> {
			asked.add(t.title());
			if (down.get()) {
				throw new LrclibClient.StatusException(429);
			}
			return LrclibClient.Result.NOT_FOUND;
		}, t -> {
			backup.add(t.title());
			return new LrclibClient.Result("[00:01.00]Another site's words", null, false);
		}, now::get);
		stop();
		service = new LyricsService(sites, cache, n -> 1, on::get, 0, () -> false, t -> false, WAIT_MS, clock::get);
		Track second = song("Second", 200_000), third = song("Third", 200_000);
		save(SONG);
		save(second);
		save(third);
		load(SONG);
		play(SONG, 60_000);
		assertEquals(List.of(SONG.title()), asked);
		down.set(true);
		load(second);
		play(second, 60_000);
		assertEquals(List.of(SONG.title(), "Second"), asked);
		load(third);
		play(third, 60_000);
		assertEquals(List.of(SONG.title(), "Second"), asked, "it said it has too much to do: left alone for a while");
		assertEquals(List.of(), backup, "the other site has no word times to give");
		assertTrue(file(second).contains("\"v\":3") && file(third).contains("\"v\":3"), "both are asked about on a later play");
		down.set(false);
		now.addAndGet(FallbackSource.SKIP_MAIN_MS + 1);
		load(second);
		play(second, 60_000);
		assertEquals(List.of(SONG.title(), "Second", "Second"), asked);
		assertTrue(file(second).contains("\"v\":4"));
		assertTrue(file(second).contains("Paper boats go by"));
	}

	@Test
	void savedLyricsThatHaveNoLinesToTimeKeepTheirOwnRules() throws Exception {
		long fresh = System.currentTimeMillis();
		String[] others = {"\"plain\":\"Only plain words\",\"instrumental\":false", "\"instrumental\":true",
				"\"synced\":\"[00:01.00]The other site's line\",\"instrumental\":false,\"backup\":true,\"romajiAsked\":true"};
		for (String fields : others) {
			Files.writeString(fileOf(SONG), "{" + fields + ",\"savedAt\":" + fresh + ",\"v\":3}");
			start(t -> WORD_TIMES);
			service.load(SONG);
			waitFor(() -> service.state() == LyricsService.State.READY, "the saved lyrics");
			play(SONG, 60_000);
			assertEquals(List.of(), asked, "asked about after a week, as before: " + fields);
		}
	}

	/** Without the tick's call nothing above ever happens in the game. */
	@Test
	void theGamesTickCallsIt() throws Exception {
		String client = Files.readString(Path.of("src/client/java/dev/beli/skylyrics/SkyLyricsClient.java"));
		int upkeep = client.indexOf("private void upkeep() {");
		String body = client.substring(upkeep, client.indexOf("\n\t}", upkeep));
		assertTrue(body.contains("lyrics.played(now.track(), now.playing(), LyricsRenderer.songTime("), body);
	}

	@Test
	void betweenLines() {
		Lyrics l = LrcParser.parseSynced("[00:02.00]<00:02.00>One <00:03.00>two<00:04.00>\n[00:06.00]Three\n[00:07.00]\n[00:09.00]Four");
		assertTrue(l.betweenLinesAt(0), "before the first line");
		assertTrue(l.betweenLinesAt(2_000), "just come up");
		assertTrue(l.betweenLinesAt(2_150));
		assertFalse(l.betweenLinesAt(2_200));
		assertFalse(l.betweenLinesAt(4_100), "lines show 0.15 s early, so its last word is still sung");
		assertTrue(l.betweenLinesAt(4_200), "sung to its end");
		assertTrue(l.betweenLinesAt(6_050));
		assertFalse(l.betweenLinesAt(6_500));
		assertTrue(l.betweenLinesAt(7_500), "a break");
		assertTrue(Lyrics.INSTRUMENTAL.betweenLinesAt(5_000));
	}
}
