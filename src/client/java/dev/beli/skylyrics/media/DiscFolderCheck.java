package dev.beli.skylyrics.media;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Whether an untagged song file whose name starts with three digits ("101 - Song.mp3") is on a multi-disc album numbered disc
 * first (see {@link MprisSource#discNumbered}). It may have to look through the file's folder, on the thread that reads the
 * Linux player: a folder on a network share that stopped answering would hang that player's reading for good. So the look
 * runs on a thread of its own and is given up after {@link #LOOK_TIMEOUT_MS}, with the file read as disc and track, as the
 * Windows reader (which has no folder) always reads it: a band "311"'s song read with no artist is still found by its title and
 * length, while a disc's song looked up by an artist "101" finds nothing on either lyrics site. The stuck thread is left behind (a daemon; it ends when the share answers) and until it does no other look
 * starts, so a hung share never piles up threads, however often the song changes.
 * <p>
 * Every Linux player is read at the same moment, so two readings may want a look at once. The later one waits for the
 * running look while it is younger than the limit (a local disk answers in ms), then makes its own: it never reads a
 * disc-numbered file as a band's only because another player's look was running. Only a look stuck past the limit makes it
 * answer at once without a look, and that answer is kept for the file, so the song's name doesn't change mid-song when the share
 * answers. A few answers are kept by path, so two players' songs don't push each other out.
 * <p>
 * An answer given only because a look was stuck or ran out of time is a guess: it is kept only while a player is still on
 * that file ({@link #on}). Once every player has gone on to another file (or stopped), it is dropped, so the song played again
 * later is looked at again and gets its real name, rather than the guess for the rest of the session.
 */
final class DiscFolderCheck {
	private static final Logger LOG = LoggerFactory.getLogger("SkyLyrics");
	/**
	 * How long a player's reading waits for the song's folder to be looked through: a local disk answers in a few ms. A reading
	 * may first wait as long for another player's look, and twice this is still within the time a poll waits for the whole
	 * reading ({@link MprisSource#ANSWER_WAIT_MS}).
	 */
	static final long LOOK_TIMEOUT_MS = 350;
	/** A disc's own folder and its number: "CD1", "CD 2", "Disc 1", "Disk 02", "cd1 (Bonus)". */
	private static final Pattern DISC_FOLDER = Pattern.compile("(?i)(?:cd|dis[ck])[\\s_-]*(\\d{1,2})(?:[\\s_(\\[-].*)?");

	/** Looks through a song's folder for another song file numbered for the same disc; a test may give one that hangs. */
	@FunctionalInterface
	interface Look {
		boolean sameDiscFile(Path folder, String number) throws IOException;
	}

	/** How many files' answers are kept: one or two per player that plays, read many times a second while a song plays. */
	static final int KEPT = 8;

	/** What a file gave: whether it is disc-numbered, and whether that was only a guess because a look hung. */
	private record Answer(boolean numbered, boolean guess) {
		static final Answer BAND = new Answer(false, false);
		/** No look could answer: disc and track, as on Windows (see the class's note). */
		static final Answer GUESS = new Answer(true, true);
	}

	/** How many players' files are remembered: far more players than anyone runs at once. */
	private static final int PLAYERS = 16;

	/** The look that holds the gate: when it started, and a latch let go when it ends. */
	private static final class Running {
		final long started = System.nanoTime();
		final CountDownLatch done = new CountDownLatch(1);
	}

	private final Look look;
	/** {@link #LOOK_TIMEOUT_MS}; a test gives a folder that does answer far longer, as a busy machine may not even start the look by then. */
	volatile long timeoutMs;
	/** The one look that may run at a time; null when none does. */
	private final AtomicReference<@Nullable Running> gate = new AtomicReference<>();
	private final AtomicBoolean told = new AtomicBoolean();
	/** The last few files checked, and what each gave; the oldest read goes first. Guarded by itself. */
	private final Map<String, Answer> kept = new LinkedHashMap<>(16, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, Answer> eldest) {
			return size() > KEPT;
		}
	};
	/** The file each player was last read on ("" for none), by its bus name. Guarded by {@link #kept}. */
	private final Map<String, String> playing = new LinkedHashMap<>(16, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
			return size() > PLAYERS;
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

	/**
	 * A player was read on the file at {@code path} ("" for none: no file, or stopped). When it was on another file before and
	 * no other player is on that one, that file's guess is dropped: the song isn't playing any more, so the next time it plays
	 * its folder is looked at again.
	 */
	void on(String player, String path) {
		synchronized (kept) {
			String was = playing.put(player, path);
			if (was == null || was.isEmpty() || was.equals(path) || playing.containsValue(was)) {
				return;
			}
			Answer a = kept.get(was);
			if (a != null && a.guess()) {
				kept.remove(was);
			}
		}
	}

	/**
	 * The players on the bus now: each other player this remembers went away (it quit, or came back under a new bus name)
	 * without a reading that said it stopped, so it is read as on no file ({@link #on}) and forgotten. A guess for the file it
	 * was on then ends with that play, as when it stops.
	 */
	void onlyThese(Collection<String> players) {
		synchronized (kept) {
			for (String gone : new ArrayList<>(playing.keySet())) {
				if (!players.contains(gone)) {
					on(gone, "");
					playing.remove(gone);
				}
			}
		}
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
			return keep(path, Answer.BAND); // a path the system can't take: a band's name, as with no folder known
		}
		Path dirName = dir.getFileName();
		Matcher disc = dirName == null ? null : DISC_FOLDER.matcher(dirName.toString());
		if (disc != null && disc.matches() && Integer.parseInt(disc.group(1)) == number.charAt(0) - '0') {
			// only the name: no need to ask the disk. Another number in a disc's folder ("311 - Song" in a band's deluxe "CD1",
			// or a rip numbering every disc "1xx") is looked at like in any folder
			return keep(path, new Answer(true, false));
		}
		long timeoutNanos = TimeUnit.MILLISECONDS.toNanos(timeoutMs);
		// Waiting for other readings' looks ends by then however many players there are: each one waited for is younger than
		// the limit, so this reading takes at most twice the limit (that wait, then its own look)
		long waitUntil = System.nanoTime() + timeoutNanos;
		while (true) {
			Running mine = new Running();
			if (gate.compareAndSet(null, mine)) {
				Answer found = timed(mine, dir, number);
				// Not kept when this read was called off: the file is read again next time. A look that ran out of time is
				// kept as a guess, so a song's name doesn't change while it plays and a dead share is asked once per play, not
				// on every reading
				return found == null ? false : keep(path, found);
			}
			Running held = gate.get();
			if (held == null) {
				continue; // it just ended
			}
			long now = System.nanoTime();
			long heldLeft = held.started + timeoutNanos - now;
			if (heldLeft <= 0) {
				// the share hasn't answered a look that ran out of time: disc and track, kept as a guess so it can't change
				// mid-song when the share answers
				return keep(path, Answer.GUESS);
			}
			long waitLeft = waitUntil - now;
			if (waitLeft <= 0) {
				// other players' looks kept taking the turn (many players at once): disc and track this once, not kept
				return Answer.GUESS.numbered();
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
			Answer a = kept.get(path);
			return a == null ? null : a.numbered();
		}
	}

	private boolean keep(String path, Answer answer) {
		synchronized (kept) {
			kept.put(path, answer);
		}
		return answer.numbered();
	}

	private void free(Running mine) {
		gate.compareAndSet(mine, null);
		mine.done.countDown();
	}

	/**
	 * What the look found; a band when the folder couldn't be read, a guess when it ran out of time or couldn't start; null when
	 * the read was called off.
	 */
	private @Nullable Answer timed(Running mine, Path dir, String number) {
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
			return Answer.GUESS; // no thread to look with: not the folder's answer
		}
		try {
			return new Answer(job.get(timeoutMs, TimeUnit.MILLISECONDS), false);
		} catch (TimeoutException e) {
			job.cancel(true); // frees it if it can be interrupted; if not it ends when the disk answers
			if (told.compareAndSet(false, true)) {
				LOG.warn("A song's folder took over {} ms to look through (a network drive that doesn't answer?). Its three-digit name is read as a disc and track", timeoutMs);
			}
			return Answer.GUESS;
		} catch (InterruptedException e) {
			job.cancel(true);
			Thread.currentThread().interrupt(); // the read was called off: its own cancel goes on
			return null;
		} catch (ExecutionException e) {
			// no folder to read (gone, not allowed): a band's name, as with no folder known
			return Answer.BAND;
		}
	}
}
