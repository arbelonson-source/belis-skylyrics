package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.freedesktop.dbus.types.UInt64;
import org.freedesktop.dbus.types.Variant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * The Linux reader looks through an untagged "101 - Song.mp3" file's folder to tell a multi-disc album from a band named "101".
 * On a network share that stopped answering that look hangs; it must not take the player's reading with it.
 */
class DiscFolderHangTest {
	/** Far more than the look's limit, so a slow test machine never fails a reading that did give up in time. */
	private static final Duration READ_WITHIN = Duration.ofSeconds(20);
	/** For a look that hangs: long enough that a busy machine has started its thread by then (0.2 s wasn't always, on Windows). */
	private static final long LIMIT_MS = 1500;
	/** For a look that answers, which must never run out of time however busy the machine is. */
	private static final long ANSWERS_MS = 15_000;

	private final DiscFolderCheck original = MprisSource.discCheck;
	private final CountDownLatch answer = new CountDownLatch(1);

	@AfterEach
	void restore() {
		answer.countDown(); // lets a hung look end
		MprisSource.discCheck = original;
	}

	/** "artist | title" the Linux reader gives an untagged file at this path. */
	private static String read(String path) {
		return read("org.mpris.MediaPlayer2.vlc", path);
	}

	/** "artist | title" this Linux player is read as playing an untagged file at this path. */
	private static String read(String player, String path) {
		Track t = AsRead.linux(player, "", "", "", "file://" + path.replace(" ", "%20"));
		return t.artist() + " | " + t.title();
	}

	/** A look that hangs, like a share that stopped answering, until the test lets it answer: being interrupted doesn't end it. */
	private boolean hang() {
		return hang(answer);
	}

	/** {@link #hang()} until this latch is let go. */
	private static boolean hang(CountDownLatch answer) {
		boolean interrupted = false;
		while (true) {
			try {
				answer.await();
				break;
			} catch (InterruptedException e) {
				interrupted = true;
			}
		}
		if (interrupted) {
			Thread.currentThread().interrupt();
		}
		return true;
	}

	private static void waitUntilFree(DiscFolderCheck check) throws InterruptedException {
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
		while (check.stuck() && System.nanoTime() < until) {
			Thread.sleep(5);
		}
		assertFalse(check.stuck(), "the look ended once the share answered");
	}

	@Test
	void aHungFolderLookGivesUpAndTheNextTrackIsRead() throws InterruptedException {
		AtomicInteger looks = new AtomicInteger();
		DiscFolderCheck check = new DiscFolderCheck((folder, number) -> {
			looks.incrementAndGet();
			return folder.endsWith("Band") ? false : hang(); // the band's folder answers at once, once the share does
		}, LIMIT_MS);
		MprisSource.discCheck = check;

		// the reading comes back, the file read as disc 1, track 01 (as on Windows, which never looks: a band "101"'s song is
		// still found by its title and length, while "Paper Moon" by "101" finds no disc's song)
		assertEquals(" | Paper Moon", assertTimeoutPreemptively(READ_WITHIN, () -> read("/share/Album/101 - Paper Moon.mp3")));
		assertEquals(1, looks.get());
		assertTrue(check.stuck(), "the look still hangs");

		// the same song read again: kept, no new look
		assertEquals(" | Paper Moon", assertTimeoutPreemptively(READ_WITHIN, () -> read("/share/Album/101 - Paper Moon.mp3")));
		// the next track while the share still hangs: read at once, and no second look piles up behind the first
		assertEquals(" | Other Song", assertTimeoutPreemptively(READ_WITHIN, () -> read("/share/Album/102 - Other Song.mp3")));
		assertEquals(1, looks.get());
		// a disc's own folder needs no look at all (another player's song, so the first player still plays track 102)
		assertEquals(" | Third Song", assertTimeoutPreemptively(READ_WITHIN, () -> read("org.mpris.MediaPlayer2.mpv", "/share/CD2/201 - Third Song.mp3")));

		// the share answers: the track read while it hung keeps its name (it may be playing), and the next track's folder
		// is looked at again, and what it finds counts
		answer.countDown();
		waitUntilFree(check);
		check.timeoutMs = ANSWERS_MS;
		assertEquals(" | Other Song", assertTimeoutPreemptively(READ_WITHIN, () -> read("/share/Album/102 - Other Song.mp3")));
		assertEquals(" | Fourth Song", assertTimeoutPreemptively(READ_WITHIN, () -> read("/share/Album/103 - Fourth Song.mp3")));
		assertEquals("311 | Amber", assertTimeoutPreemptively(READ_WITHIN, () -> read("/share/Band/311 - Amber.mp3")));
		assertEquals(3, looks.get());
	}

	/**
	 * Two Linux players are read at the same moment, each on an untagged disc-numbered file in its own folder: the second
	 * reading waits for the first one's look (a local disk answers in ms) rather than reading its file as a band's, so a song
	 * that didn't change never flickers to a band and back (each flip would be a new song: the lyrics would start over).
	 */
	@Test
	void twoPlayersReadAtOnceBothGetTheirFoldersAnswer() throws Exception {
		AtomicInteger looks = new AtomicInteger();
		MprisSource.discCheck = new DiscFolderCheck((folder, number) -> {
			looks.incrementAndGet();
			try {
				Thread.sleep(20); // long enough that the other reading always comes while this look runs
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			return false; // bands' own folders: a reading that didn't wait for the other's look would guess disc and track
		}, ANSWERS_MS);
		CyclicBarrier together = new CyclicBarrier(2);
		ExecutorService players = Executors.newFixedThreadPool(2);
		try {
			int polls = 12;
			for (int poll = 0; poll < polls; poll++) {
				// player A plays one song throughout; player B changes song every other poll, each in its own folder
				String bSong = "Song " + (char) ('A' + poll / 2);
				String bPath = "/music/B" + (poll / 2) + "/20" + (1 + poll / 2) + " - " + bSong + ".mp3";
				Future<String> a = players.submit(() -> {
					together.await();
					return read("/music/A/101 - Paper Moon.mp3");
				});
				Future<String> b = players.submit(() -> {
					together.await();
					return read(bPath);
				});
				assertEquals("101 | Paper Moon", a.get(20, TimeUnit.SECONDS), "player A on poll " + poll);
				assertEquals("20" + (1 + poll / 2) + " | " + bSong, b.get(20, TimeUnit.SECONDS), "player B on poll " + poll);
			}
			// each file is looked at once, not on every poll: A's one song and B's six
			assertEquals(1 + polls / 2, looks.get());
		} finally {
			players.shutdownNow();
		}
	}

	/**
	 * A song on a share that stopped answering, then a song on the local disk while that look still hangs: the local song is
	 * read at once, and its name stays the same on every reading, also after the share answers (it may be playing).
	 */
	@Test
	void aLocalSongReadWhileAShareHangsKeepsItsName() throws InterruptedException {
		AtomicInteger looks = new AtomicInteger();
		DiscFolderCheck check = new DiscFolderCheck((folder, number) -> {
			looks.incrementAndGet();
			return folder.startsWith("/share") ? hang() : false; // the local folder is a band's: its look would differ from the guess
		}, LIMIT_MS);
		MprisSource.discCheck = check;

		assertEquals(" | Paper Moon", assertTimeoutPreemptively(READ_WITHIN, () -> read("/share/Album/101 - Paper Moon.mp3")));
		assertTrue(check.stuck(), "the look still hangs");

		String local = "/home/me/Music/311/311 - Local Song.mp3";
		String first = assertTimeoutPreemptively(READ_WITHIN, () -> read(local));
		List<String> readings = new ArrayList<>();
		for (int i = 0; i < 5; i++) {
			readings.add(assertTimeoutPreemptively(READ_WITHIN, () -> read(local)));
		}
		answer.countDown();
		waitUntilFree(check);
		for (int i = 0; i < 5; i++) {
			readings.add(assertTimeoutPreemptively(READ_WITHIN, () -> read(local)));
		}
		for (String r : readings) {
			assertEquals(first, r, "the local song's name never changes while it plays: " + readings);
		}
		assertEquals(1, looks.get(), "no second look piled up behind the hung one");
	}

	/**
	 * A local song read as disc and track only because a look on a share hung: the name stays while the song plays, also after
	 * the share answers and while another player changes song, but once its player has gone on to another song, the local song
	 * played again later is looked at again and gets its real name (by the band "311"), not the guess for the rest of the session.
	 */
	@Test
	void aLocalSongGuessedWhileAShareHungGetsItsRealNameWhenPlayedAgain() throws InterruptedException {
		AtomicInteger looks = new AtomicInteger();
		DiscFolderCheck check = new DiscFolderCheck((folder, number) -> {
			looks.incrementAndGet();
			return folder.startsWith("/share") ? hang() : false; // the local folder is the band 311's own
		}, LIMIT_MS);
		MprisSource.discCheck = check;
		String other = "org.mpris.MediaPlayer2.mpv";

		assertEquals(" | Paper Moon", assertTimeoutPreemptively(READ_WITHIN, () -> read(other, "/share/Album/101 - Paper Moon.mp3")));
		assertTrue(check.stuck(), "the look still hangs");

		String local = "/home/me/Music/311/311 - Local Song.mp3";
		// read while the share's look hangs: disc and track, and it stays while the song plays
		assertEquals(" | Local Song", assertTimeoutPreemptively(READ_WITHIN, () -> read(local)));
		assertEquals(" | Local Song", assertTimeoutPreemptively(READ_WITHIN, () -> read(local)));
		// the other player goes on to a tagged song meanwhile: the local song still plays, its name doesn't change
		assertEquals("Tagged", AsRead.linux(other, "Tagged", "Someone", "", "file:///share/Album/Tagged.mp3").title());
		assertEquals(" | Local Song", assertTimeoutPreemptively(READ_WITHIN, () -> read(local)));
		// the share answers: still the same play of the local song, still the same name
		answer.countDown();
		waitUntilFree(check);
		check.timeoutMs = ANSWERS_MS;
		assertEquals(" | Local Song", assertTimeoutPreemptively(READ_WITHIN, () -> read(local)));
		assertEquals(1, looks.get(), "the local folder wasn't looked at while the song played");

		// another song (tagged, so no look), then the local song again: looked at now, read as by the band 311
		Track next = AsRead.linux("org.mpris.MediaPlayer2.vlc", "Next Song", "Someone", "", "file:///home/me/Music/Other/Next.mp3");
		assertEquals("Next Song", next.title());
		assertEquals("311 | Local Song", assertTimeoutPreemptively(READ_WITHIN, () -> read(local)));
		assertEquals("311 | Local Song", assertTimeoutPreemptively(READ_WITHIN, () -> read(local)));
		assertEquals(2, looks.get(), "looked at once more, then kept");
	}

	/** While one reading's look hangs, another player's reading still comes back within the limit. */
	@Test
	void aReadingThatComesWhileALookHangsStillComesBack() throws Exception {
		DiscFolderCheck check = new DiscFolderCheck((folder, number) -> hang(), LIMIT_MS);
		MprisSource.discCheck = check;
		ExecutorService other = Executors.newSingleThreadExecutor();
		try {
			Future<String> first = other.submit(() -> read("/share/Album/101 - Paper Moon.mp3"));
			long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
			while (!check.stuck() && System.nanoTime() < until) {
				Thread.sleep(1);
			}
			assertEquals(" | Elsewhere", assertTimeoutPreemptively(READ_WITHIN, () -> read("/share/Other/301 - Elsewhere.mp3")));
			assertEquals(" | Paper Moon", first.get(20, TimeUnit.SECONDS));
		} finally {
			other.shutdownNow();
		}
	}

	/**
	 * A disc's folder ("CD2") says a file is numbered disc first without a look only when the file's first digit is that disc's;
	 * any other three digits there ("311" in "CD1") are looked at like in any folder, so a band's deluxe edition keeps its name.
	 */
	@Test
	void aDiscFolderIsLookedThroughOnlyForAnotherDiscsNumber() {
		List<String> looked = java.util.Collections.synchronizedList(new ArrayList<>());
		MprisSource.discCheck = new DiscFolderCheck((folder, number) -> {
			looked.add(folder.getFileName() + " " + number);
			return false;
		}, ANSWERS_MS);
		assertEquals(" | Third Song", assertTimeoutPreemptively(READ_WITHIN, () -> read("/m/X/CD2/201 - Third Song.mp3")));
		assertEquals(" | Fourth Song", assertTimeoutPreemptively(READ_WITHIN, () -> read("/m/X/Disk 02/204 - Fourth Song.mp3")));
		assertEquals(List.of(), looked);
		assertEquals("311 | Amber", assertTimeoutPreemptively(READ_WITHIN, () -> read("/m/311/Deluxe/CD1/311 - Amber.mp3")));
		assertEquals("101 | Paper Moon", assertTimeoutPreemptively(READ_WITHIN, () -> read("/m/Y/CD2/101 - Paper Moon.mp3")));
		assertEquals(List.of("CD1 311", "CD2 101"), looked);
	}

	@Test
	void aFolderThatCantBeReadIsABand() {
		MprisSource.discCheck = new DiscFolderCheck((folder, number) -> {
			throw new UncheckedIOException(new java.io.IOException("gone"));
		}, ANSWERS_MS);
		assertEquals("101 | Paper Moon", assertTimeoutPreemptively(READ_WITHIN, () -> read("/share/Album/101 - Paper Moon.mp3")));
		MprisSource.discCheck = new DiscFolderCheck((folder, number) -> {
			throw new java.nio.file.AccessDeniedException(folder.toString());
		}, ANSWERS_MS);
		assertEquals("101 | Paper Moon", assertTimeoutPreemptively(READ_WITHIN, () -> read("/share/Album/101 - Paper Moon.mp3")));
	}

	/** What the Linux reader reads of a player on {@code busName} playing an untagged file at this path. */
	private static MprisSource.Reading reading(String busName, String path) {
		java.util.Map<String, Variant<?>> meta = java.util.Map.of(
				"xesam:title", new Variant<>(""),
				"xesam:artist", new Variant<>(new String[] {""}, "as"),
				"mpris:length", new Variant<>(new UInt64(200_000_000L)),
				"xesam:url", new Variant<>("file://" + path.replace(" ", "%20")));
		java.util.Map<String, Variant<?>> all = java.util.Map.of("PlaybackStatus", new Variant<>("Playing"),
				"Position", new Variant<>(10_000_000L), "Rate", new Variant<>(1.0), "Metadata", new Variant<>(meta, "a{sv}"));
		return MprisSource.reading(busName, all, () -> 0L);
	}

	/** "artist | title" of the song the source follows, once one answers. */
	private static String pollSong(MprisSource source) throws Exception {
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
		Snapshot s = source.poll();
		while (s.track().isNone() && System.nanoTime() < until) {
			Thread.sleep(10);
			s = source.poll();
		}
		return s.track().artist() + " | " + s.track().title();
	}

	/**
	 * A song read as disc and track because its share's look hung, then its player goes away mid-song (it quit, or came back
	 * under a new bus name, as a browser's instance does) with no "Stopped" reading in between: that play is over, so the
	 * song played again is looked at again and gets its real name (by the band "311"), not the guess for the rest of the session.
	 */
	@Test
	void aGuessEndsWhenItsPlayerGoesAway() throws Exception {
		String vlc = "org.mpris.MediaPlayer2.vlc";
		String firefoxOld = "org.mpris.MediaPlayer2.firefox.instance_1_10";
		String firefoxNew = "org.mpris.MediaPlayer2.firefox.instance_1_99";
		for (String[] players : new String[][] {{vlc, vlc}, {firefoxOld, firefoxNew}}) {
			CountDownLatch share = new CountDownLatch(1);
			AtomicInteger looks = new AtomicInteger();
			DiscFolderCheck check = new DiscFolderCheck((folder, number) -> {
				looks.incrementAndGet();
				hang(share); // the share doesn't answer until the test lets it
				return false; // the band 311's own folder
			}, LIMIT_MS);
			MprisSource.discCheck = check;
			String path = "/share/311/311 - Amber.flac";
			AtomicReference<List<String>> names = new AtomicReference<>(List.of(players[0]));
			MprisSource source = new MprisSource(() -> "", new MprisSource.Reader() {
				@Override
				public List<String> names() {
					return names.get();
				}

				@Override
				public MprisSource.Reading read(String busName) {
					return reading(busName, path);
				}
			});
			try {
				source.answerWaitMs = 2 * LIMIT_MS;
				String which = players[0] + " then " + players[1];
				assertEquals(" | Amber", pollSong(source), "the look hung: disc and track, " + which);
				assertEquals(" | Amber", pollSong(source), which);

				names.set(List.of()); // the player goes away mid-song
				assertTrue(source.poll().track().isNone(), which);
				share.countDown();
				waitUntilFree(check);
				check.timeoutMs = ANSWERS_MS;

				names.set(List.of(players[1])); // and plays the same song again
				assertEquals("311 | Amber", pollSong(source), "looked at again, now that the share answers: " + which);
				assertEquals(2, looks.get(), which);
			} finally {
				share.countDown();
				source.close();
			}
		}
	}
}
