package dev.beli.skylyrics.media;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Whether an untagged song file whose name starts with three digits ("101 - Song.mp3") is on a multi-disc album numbered disc
 * first (see {@link MprisSource#discNumbered}). It may have to look through the file's folder, on the thread that reads the
 * Linux player: a folder on a network share that stopped answering would hang that player's reading for good. So the look
 * runs on a thread of its own and is given up after {@link #LOOK_TIMEOUT_MS}, with the file read as by a band "101" (as with no
 * folder known). The stuck thread is left behind (a daemon; it ends when the share answers) and until it does no other look
 * starts, so a hung share never piles up threads, however often the song changes.
 */
final class DiscFolderCheck {
	private static final Logger LOG = LoggerFactory.getLogger("SkyLyrics");
	/**
	 * How long a player's reading waits for the song's folder to be looked through: a local disk answers in a few ms, and it is
	 * well within the time a poll waits for the whole reading ({@link MprisSource#ANSWER_WAIT_MS}).
	 */
	static final long LOOK_TIMEOUT_MS = 400;
	/** A disc's own folder: "CD1", "CD 2", "Disc 1", "Disk 02", "cd1 (Bonus)". */
	private static final Pattern DISC_FOLDER = Pattern.compile("(?i)(?:cd|dis[ck])[\\s_-]*\\d{1,2}(?:[\\s_(\\[-].*)?");

	/** Looks through a song's folder for another song file numbered for the same disc; a test may give one that hangs. */
	@FunctionalInterface
	interface Look {
		boolean sameDiscFile(Path folder, String number) throws IOException;
	}

	/** The file last checked, and what it gave: a player is read many times a second while one song plays. */
	private record Checked(String path, boolean numbered) { }

	private final Look look;
	private final long timeoutMs;
	private final AtomicBoolean running = new AtomicBoolean();
	private final AtomicBoolean told = new AtomicBoolean();
	private volatile Checked last = new Checked("", false);

	DiscFolderCheck(Look look, long timeoutMs) {
		this.look = look;
		this.timeoutMs = timeoutMs;
	}

	/** Whether an earlier look is still waiting on the disk. */
	boolean stuck() {
		return running.get();
	}

	/** See {@link MprisSource#discNumbered}. */
	boolean numbered(String path) {
		int slash = path.lastIndexOf('/');
		String number = TitleCleaner.discTrack(path.substring(slash + 1));
		if (number == null || slash < 0) {
			return false;
		}
		Checked checked = last;
		if (checked.path().equals(path)) {
			return checked.numbered();
		}
		String folder = path.substring(0, slash);
		Path dir;
		try {
			dir = Path.of(folder.isEmpty() ? "/" : folder);
		} catch (RuntimeException e) {
			return keep(path, false); // a path the system can't take: a band's name, as with no folder known
		}
		Path dirName = dir.getFileName();
		if (dirName != null && DISC_FOLDER.matcher(dirName.toString()).matches()) {
			return keep(path, true); // only the name: no need to ask the disk
		}
		Boolean found = timed(dir, number);
		// Not kept when no look could be made (an earlier one still hangs, or this read was called off): the file is read
		// again as soon as the disk can be asked. A look that ran out of time is kept, so a song's name doesn't change while
		// it plays and a dead share is asked once per song, not on every reading
		return found == null ? false : keep(path, found);
	}

	private boolean keep(String path, boolean numbered) {
		last = new Checked(path, numbered);
		return numbered;
	}

	/** What the look found; false when it failed or ran out of time; null when none could be made. */
	private @Nullable Boolean timed(Path dir, String number) {
		if (!running.compareAndSet(false, true)) {
			return null; // the share hasn't answered the last look yet
		}
		AtomicBoolean ran = new AtomicBoolean();
		FutureTask<Boolean> job = new FutureTask<>(() -> {
			ran.set(true);
			try {
				return look.sameDiscFile(dir, number);
			} finally {
				running.set(false); // before the answer is handed over, so the next song's look right after gets its turn
			}
		});
		try {
			// A look called off before its thread got going never runs at all: it is freed here, or it would count as hanging
			// for the rest of the session and no folder would be looked at again
			Thread t = new Thread(() -> {
				try {
					job.run();
				} finally {
					if (!ran.get()) {
						running.set(false);
					}
				}
			}, "SkyLyrics disc folder look");
			t.setDaemon(true);
			t.start();
		} catch (RuntimeException | OutOfMemoryError e) {
			running.set(false);
			return false;
		}
		try {
			return job.get(timeoutMs, TimeUnit.MILLISECONDS);
		} catch (TimeoutException e) {
			job.cancel(true); // frees it if it can be interrupted; if not it ends when the disk answers
			if (told.compareAndSet(false, true)) {
				LOG.warn("A song's folder took over {} ms to look through (a network drive that doesn't answer?). Its three-digit name is read as a band's", timeoutMs);
			}
			return false;
		} catch (InterruptedException e) {
			job.cancel(true);
			Thread.currentThread().interrupt(); // the read was called off: its own cancel goes on
			return null;
		} catch (ExecutionException e) {
			// no folder to read (gone, not allowed): a band's name, as with no folder known
			return false;
		}
	}
}
