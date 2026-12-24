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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * The Linux reader looks through an untagged "101 - Song.mp3" file's folder to tell a multi-disc album from a band named "101".
 * On a network share that stopped answering that look hangs; it must not take the player's reading with it.
 */
class DiscFolderHangTest {
	/** Far more than the look's limit, so a slow test machine never fails a reading that did give up in time. */
	private static final Duration READ_WITHIN = Duration.ofSeconds(5);
	private static final long LIMIT_MS = 200;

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
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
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
			return hang();
		}, LIMIT_MS);
		MprisSource.discCheck = check;

		// the reading comes back, the file read as by a band "101", as with no folder known
		assertEquals("101 | Paper Moon", assertTimeoutPreemptively(READ_WITHIN, () -> read("/share/Album/101 - Paper Moon.mp3")));
		assertEquals(1, looks.get());
		assertTrue(check.stuck(), "the look still hangs");

		// the same song read again: kept, no new look
		assertEquals("101 | Paper Moon", assertTimeoutPreemptively(READ_WITHIN, () -> read("/share/Album/101 - Paper Moon.mp3")));
		// the next track while the share still hangs: read at once, and no second look piles up behind the first
		assertEquals("102 | Other Song", assertTimeoutPreemptively(READ_WITHIN, () -> read("/share/Album/102 - Other Song.mp3")));
		assertEquals(1, looks.get());
		// a disc's own folder needs no look at all (another player's song, so the first player still plays track 102)
		assertEquals(" | Third Song", assertTimeoutPreemptively(READ_WITHIN, () -> read("org.mpris.MediaPlayer2.mpv", "/share/CD2/201 - Third Song.mp3")));

		// the share answers: the track read while it hung keeps its name (it may be playing), and the next track's folder
		// is looked at again, and what it finds counts
		answer.countDown();
		waitUntilFree(check);
		assertEquals("102 | Other Song", assertTimeoutPreemptively(READ_WITHIN, () -> read("/share/Album/102 - Other Song.mp3")));
		assertEquals(" | Fourth Song", assertTimeoutPreemptively(READ_WITHIN, () -> read("/share/Album/103 - Fourth Song.mp3")));
		assertEquals(2, looks.get());
	}

	/**
	 * Two Linux players are read at the same moment, each on an untagged disc-numbered file in its own folder: the second
	 * reading waits for the first one's look (a local disk answers in ms) rather than reading its file as a band's, so a song
	 * that didn't change never flickers to a band and back (each flip would be a new song: the lyrics would start over).
	 */
	@Test
	void twoPlayersReadAtOnceBothGetDiscAndTrack() throws Exception {
		AtomicInteger looks = new AtomicInteger();
		MprisSource.discCheck = new DiscFolderCheck((folder, number) -> {
			looks.incrementAndGet();
			try {
				Thread.sleep(20); // long enough that the other reading always comes while this look runs
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			return true;
		}, 2000); // a slow test machine never runs this look out of time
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
				assertEquals(" | Paper Moon", a.get(5, TimeUnit.SECONDS), "player A on poll " + poll);
				assertEquals(" | " + bSong, b.get(5, TimeUnit.SECONDS), "player B on poll " + poll);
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
			return folder.startsWith("/share") ? hang() : true;
		}, LIMIT_MS);
		MprisSource.discCheck = check;

		assertEquals("101 | Paper Moon", assertTimeoutPreemptively(READ_WITHIN, () -> read("/share/Album/101 - Paper Moon.mp3")));
		assertTrue(check.stuck(), "the look still hangs");

		String local = "/home/me/Music/Album/105 - Local Song.mp3";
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
	 * A local song read as a band's only because a look on a share hung: the name stays while the song plays, also after the
	 * share answers and while another player changes song, but once its player has gone on to another song, the local song
	 * played again later is looked at again and gets its real name (disc and track), not the guess for the rest of the session.
	 */
	@Test
	void aLocalSongReadAsABandWhileAShareHungGetsItsRealNameWhenPlayedAgain() throws InterruptedException {
		AtomicInteger looks = new AtomicInteger();
		DiscFolderCheck check = new DiscFolderCheck((folder, number) -> {
			looks.incrementAndGet();
			return folder.startsWith("/share") ? hang() : true; // the local album has other songs of disc 1
		}, LIMIT_MS);
		MprisSource.discCheck = check;
		String other = "org.mpris.MediaPlayer2.mpv";

		assertEquals("101 | Paper Moon", assertTimeoutPreemptively(READ_WITHIN, () -> read(other, "/share/Album/101 - Paper Moon.mp3")));
		assertTrue(check.stuck(), "the look still hangs");

		String local = "/home/me/Music/Album/105 - Local Song.mp3";
		// read while the share's look hangs: a band's name, and it stays while the song plays
		assertEquals("105 | Local Song", assertTimeoutPreemptively(READ_WITHIN, () -> read(local)));
		assertEquals("105 | Local Song", assertTimeoutPreemptively(READ_WITHIN, () -> read(local)));
		// the other player goes on to a tagged song meanwhile: the local song still plays, its name doesn't change
		assertEquals("Tagged", AsRead.linux(other, "Tagged", "Someone", "", "file:///share/Album/Tagged.mp3").title());
		assertEquals("105 | Local Song", assertTimeoutPreemptively(READ_WITHIN, () -> read(local)));
		// the share answers: still the same play of the local song, still the same name
		answer.countDown();
		waitUntilFree(check);
		assertEquals("105 | Local Song", assertTimeoutPreemptively(READ_WITHIN, () -> read(local)));
		assertEquals(1, looks.get(), "the local folder wasn't looked at while the song played");

		// another song (tagged, so no look), then the local song again: looked at now, read as disc 1 track 05
		Track next = AsRead.linux("org.mpris.MediaPlayer2.vlc", "Next Song", "Someone", "", "file:///home/me/Music/Other/Next.mp3");
		assertEquals("Next Song", next.title());
		assertEquals(" | Local Song", assertTimeoutPreemptively(READ_WITHIN, () -> read(local)));
		assertEquals(" | Local Song", assertTimeoutPreemptively(READ_WITHIN, () -> read(local)));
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
			long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
			while (!check.stuck() && System.nanoTime() < until) {
				Thread.sleep(1);
			}
			assertEquals("301 | Elsewhere", assertTimeoutPreemptively(READ_WITHIN, () -> read("/share/Other/301 - Elsewhere.mp3")));
			assertEquals("101 | Paper Moon", first.get(5, TimeUnit.SECONDS));
		} finally {
			other.shutdownNow();
		}
	}

	@Test
	void aFolderThatCantBeReadIsABand() {
		MprisSource.discCheck = new DiscFolderCheck((folder, number) -> {
			throw new UncheckedIOException(new java.io.IOException("gone"));
		}, LIMIT_MS);
		assertEquals("101 | Paper Moon", assertTimeoutPreemptively(READ_WITHIN, () -> read("/share/Album/101 - Paper Moon.mp3")));
		MprisSource.discCheck = new DiscFolderCheck((folder, number) -> {
			throw new java.nio.file.AccessDeniedException(folder.toString());
		}, LIMIT_MS);
		assertEquals("101 | Paper Moon", assertTimeoutPreemptively(READ_WITHIN, () -> read("/share/Album/101 - Paper Moon.mp3")));
	}
}
