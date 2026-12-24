package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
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
		Track t = AsRead.linux("org.mpris.MediaPlayer2.vlc", "", "", "", "file://" + path.replace(" ", "%20"));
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
		// a disc's own folder needs no look at all
		assertEquals(" | Third Song", assertTimeoutPreemptively(READ_WITHIN, () -> read("/share/CD2/201 - Third Song.mp3")));

		// the share answers: the next track's folder is looked at again, and what it finds counts
		answer.countDown();
		waitUntilFree(check);
		assertEquals(" | Other Song", assertTimeoutPreemptively(READ_WITHIN, () -> read("/share/Album/102 - Other Song.mp3")));
		assertEquals(2, looks.get());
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
