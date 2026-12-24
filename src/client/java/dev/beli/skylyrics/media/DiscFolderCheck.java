package dev.beli.skylyrics.media;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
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
 * <p>
 * Every Linux player is read at the same moment, so two readings may want a look at once. The later one waits for the
 * running look while it is younger than the limit (a local disk answers in ms), then makes its own: it never reads a
 * disc-numbered file as a band's only because another player's look was running. Only a look stuck past the limit makes it
 * answer "band" at once, and that answer is kept for the file like any other, so the song's name doesn't change mid-song
 * when the share answers. A few answers are kept by path, so two players' songs don't push each other out.
 */
final class DiscFolderCheck {
	private static final Logger LOG = LoggerFactory.getLogger("SkyLyrics");
	/**
	 * How long a player's reading waits for the song's folder to be looked through: a local disk answers in a few ms. A reading
	 * may first wait as long for another player's look, and twice this is still within the time a poll waits for the whole
	 * reading ({@link MprisSource#ANSWER_WAIT_MS}).
	 */
	static final long LOOK_TIMEOUT_MS = 350;
	/** A disc's own folder: "CD1", "CD 2", "Disc 1", "Disk 02", "cd1 (Bonus)". */
	private static final Pattern DISC_FOLDER = Pattern.compile("(?i)(?:cd|dis[ck])[\\s_-]*\\d{1,2}(?:[\\s_(\\[-].*)?");

	/** Looks through a song's folder for another song file numbered for the same disc; a test may give one that hangs. */
	@FunctionalInterface
	interface Look {
		boolean sameDiscFile(Path folder, String number) throws IOException;
	}

	/** How many files' answers are kept: one or two per player that plays, read many times a second while a song plays. */
	static final int KEPT = 8;

	/** The look that holds the gate: when it started, and a latch let go when it ends. */
	private static final class Running {
		final long started = System.nanoTime();
		final CountDownLatch done = new CountDownLatch(1);
	}

	private final Look look;
	private final long timeoutMs;
	/** The one look that may run at a time; null when none does. */
	private final AtomicReference<@Nullable Running> gate = new AtomicReference<>();
	private final AtomicBoolean told = new AtomicBoolean();
	/** The last few files checked, and what each gave; the oldest read goes first. Guarded by itself. */
	private final Map<String, Boolean> kept = new LinkedHashMap<>(16, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
			return size() > KEPT;
		}
	};

	DiscFolderCheck(Look look, long timeoutMs) {
		this.look = look;
		this.timeoutMs = timeoutMs;
	}

	/** Whether an earlier look is still waiting on the disk. */
	boolean stuck() {
		return gate.get() != null;
	}

	/** See {@link MprisSource#discNumbered}. */
	boolean numbered(String path) {
		int slash = path.lastIndexOf('/');
		String number = TitleCleaner.discTrack(path.substring(slash + 1));
		if (number == null || slash < 0) {
			return false;
		}
		Boolean known = known(path);
		if (known != null) {
			return known;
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
		long timeoutNanos = TimeUnit.MILLISECONDS.toNanos(timeoutMs);
		// Waiting for other readings' looks ends by then however many players there are: each one waited for is younger than
		// the limit, so this reading takes at most twice the limit (that wait, then its own look)
		long waitUntil = System.nanoTime() + timeoutNanos;
		while (true) {
			Running mine = new Running();
			if (gate.compareAndSet(null, mine)) {
				Boolean found = timed(mine, dir, number);
				// Not kept when this read was called off: the file is read again next time. A look that ran out of time is
				// kept, so a song's name doesn't change while it plays and a dead share is asked once per song, not on every
				// reading
				return found == null ? false : keep(path, found);
			}
			Running held = gate.get();
			if (held == null) {
				continue; // it just ended
			}
			long now = System.nanoTime();
			long heldLeft = held.started + timeoutNanos - now;
			if (heldLeft <= 0) {
				// the share hasn't answered a look that ran out of time: a band's name, kept so it can't change mid-song
				// when the share answers
				return keep(path, false);
			}
			long waitLeft = waitUntil - now;
			if (waitLeft <= 0) {
				// other players' looks kept taking the turn (many players at once): a band's name this once, not kept
				return false;
			}
			try {
				held.done.await(Math.min(heldLeft, waitLeft), TimeUnit.NANOSECONDS);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt(); // the read was called off: its own cancel goes on
				return false;
			}
			known = known(path); // another player on the same file may have just looked
			if (known != null) {
				return known;
			}
		}
	}

	private @Nullable Boolean known(String path) {
		synchronized (kept) {
			return kept.get(path);
		}
	}

	private boolean keep(String path, boolean numbered) {
		synchronized (kept) {
			kept.put(path, numbered);
		}
		return numbered;
	}

	private void free(Running mine) {
		gate.compareAndSet(mine, null);
		mine.done.countDown();
	}

	/** What the look found; false when it failed or ran out of time; null when the read was called off. */
	private @Nullable Boolean timed(Running mine, Path dir, String number) {
		AtomicBoolean ran = new AtomicBoolean();
		FutureTask<Boolean> job = new FutureTask<>(() -> {
			ran.set(true);
			try {
				return look.sameDiscFile(dir, number);
			} finally {
				free(mine); // before the answer is handed over, so the next song's look right after gets its turn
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
						free(mine);
					}
				}
			}, "SkyLyrics disc folder look");
			t.setDaemon(true);
			t.start();
		} catch (RuntimeException | OutOfMemoryError e) {
			free(mine);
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
