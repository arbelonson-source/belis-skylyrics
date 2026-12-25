package dev.beli.skylyrics.lyrics;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.IntToLongFunction;
import java.util.regex.Pattern;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.beli.skylyrics.media.DemoSource;
import dev.beli.skylyrics.media.Track;

/**
 * Keeps the lyrics for the current song. Fetches in the background and caches on disk,
 * so a song you've heard before shows lyrics instantly (and offline).
 */
public final class LyricsService {
	private static final Logger LOG = LoggerFactory.getLogger("SkyLyrics");
	private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
	/** Don't re-ask LRCLIB about a song it didn't have for this long. */
	private static final long NOT_FOUND_TTL_MS = 3L * 24 * 60 * 60 * 1000;
	/** A saved plain-only answer, or one from the backup site, is asked about again after this long. */
	static final long WEAK_TTL_MS = 7L * 24 * 60 * 60 * 1000;
	/** Waits between tries while LRCLIB is having trouble; the last one repeats. */
	private static final long[] RETRY_DELAYS_MS = {2_000, 5_000, 10_000, 20_000, 30_000, 45_000, 60_000};
	/** Songs kept on disk (a few KB each); past this the ones not played for longest go. */
	private static final int DISK_FILES = 3000;
	/**
	 * How long a new song waits before the lyrics site is first asked about it, so skipping quickly through songs doesn't
	 * ask about every one passed (each request is cut short by the next song, but it has still reached the server).
	 */
	static final long LOOKUP_WAIT_MS = 400;
	/** No wait: the lookup asks as soon as it runs. */
	private static final long NO_WAIT = Long.MIN_VALUE;
	/**
	 * How much of a song saved by an older version is really played before the lyrics site is asked about it again, so skipping
	 * through a playlist heard before still asks nothing.
	 */
	static final long RECHECK_AFTER_PLAY_MS = 10_000;
	/**
	 * Better lyrics for a song saved by an older version come in when neither text is in the middle of a line. Two texts whose
	 * lines start at other moments may never have one: after this much play, the lines on show are enough.
	 */
	static final long SWAP_PATIENCE_MS = 20_000;
	/** A tick that comes later than this after the last one (a world loading, the PC asleep) counts as this much play. */
	private static final long LONGEST_TICK_NANOS = 1_000_000_000L;
	/** The version written into new cache files: 4 since LRCLIB's word times are read. */
	private static final int CACHE_VERSION = 4;
	/** Files from before this version may hold the backup's stand-in or a loose match, so the whole answer is looked up again. */
	private static final int TRUSTED_VERSION = 3;
	/** Only our own lyrics files; the folder also holds the Spotify login. */
	private static final Pattern CACHE_NAME = Pattern.compile("[0-9a-f]{24}\\.json(\\.[0-9a-f]{8})?(\\.tmp)?");

	public enum State {
		IDLE, LOADING, READY, NOT_FOUND, ERROR
	}

	/** Why the lyrics on show stayed after a "Look again" that found nothing new. */
	public enum Note {
		NONE,
		/** The sites were asked and had nothing (or nothing usable): the saved lyrics stay. */
		NOTHING_NEWER,
		/** The sites couldn't be reached: the saved lyrics stay. */
		UNREACHABLE
	}

	/**
	 * @param v which version wrote the file; 0 (missing) for 0.7.8 and older, which also saved the backup site's
	 *          stand-ins, so those can't be told apart from a real answer
	 * @param backup the answer came from the backup site; missing in older files, which count as the main site's
	 * @param romaji NetEase's timed romanisation of the lyrics (an LRC text), when it had one; missing in older files and for
	 *               other sites' answers
	 * @param romajiAsked NetEase was asked with romaji in the answer, so a missing {@code romaji} means it has none for the
	 *                    song. Missing (false) in files saved before Romaji existed, whose answer from NetEase never
	 *                    looked for it: those are asked once more when Romaji is on (see {@link #romajiMissing}). The cache
	 *                    version stays as it was, so no other saved song is asked about again.
	 */
	record CacheEntry(String synced, String plain, boolean instrumental, long savedAt, int v, boolean backup, String romaji,
			boolean romajiAsked) {
		CacheEntry(String synced, String plain, boolean instrumental, long savedAt, int v, boolean backup, String romaji) {
			this(synced, plain, instrumental, savedAt, v, backup, romaji, false);
		}

		CacheEntry(String synced, String plain, boolean instrumental, long savedAt, int v, boolean backup) {
			this(synced, plain, instrumental, savedAt, v, backup, null);
		}

		CacheEntry(String synced, String plain, boolean instrumental, long savedAt, int v) {
			this(synced, plain, instrumental, savedAt, v, false);
		}

		static CacheEntry of(LrclibClient.Result r) {
			return new CacheEntry(r.synced(), r.plain(), r.instrumental(), System.currentTimeMillis(), CACHE_VERSION, r.fromBackup(), r.romaji(), true);
		}

		/** The same answer stamped as asked about at {@code savedAt} by this version. */
		CacheEntry stamped(long savedAt) {
			return new CacheEntry(synced, plain, instrumental, savedAt, CACHE_VERSION, backup, romaji, romajiAsked);
		}

		/**
		 * NetEase's own synced lyrics, saved without Romaji by a version before it: worth one more ask to NetEase when Romaji
		 * is on. Not LRCLIB's lyrics, and not an entry saved since (even one with no romaji: NetEase has none for that song).
		 */
		boolean romajiMissing() {
			return backup && !romajiAsked && romaji == null && result().hasTimedLines();
		}

		LrclibClient.Result result() {
			// Saved before LRCLIB's copies lost NetEase's credit lines: they go as the copy is read, as for a new one
			return new LrclibClient.Result(LrclibClient.withoutCredits(synced), LrclibClient.withoutCredits(plain), instrumental, false, backup, romaji);
		}

		/**
		 * Whether this answer is worth asking about again after {@link #WEAK_TTL_MS}: no timed words (plain text only, or time
		 * stamps with no words), or the backup's.
		 */
		boolean weak() {
			return backup || !result().hasTimedLines() && !instrumental;
		}
	}

	private final LyricsSource client;
	private final Path cacheDir;
	private final IntToLongFunction retryDelayMs;
	private final long lookupWaitMs;
	/** Whether lyrics may be looked up now: false while the player has Lyrics turned off. */
	private final java.util.function.BooleanSupplier lookUp;
	/** Whether the player has Romaji on: then a song saved before Romaji existed is asked about once more (see {@link CacheEntry#romajiMissing}). */
	private final java.util.function.BooleanSupplier romajiWanted;
	private final ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1, r -> {
		Thread t = new Thread(r, "SkyLyrics lyrics");
		t.setDaemon(true);
		return t;
	});
	/** Bumped on every song change so a slow answer for the previous song is dropped. */
	private final AtomicLong generation = new AtomicLong();

	/** What the song, its lyrics and the state are right now. One object, so a reader never sees the new song with the old lyrics. */
	public record Snapshot(Track track, Lyrics lyrics, State state, Note note) {
		public Snapshot(Track track, Lyrics lyrics, State state) {
			this(track, lyrics, state, Note.NONE);
		}

		/**
		 * What to show while {@code playing} is the song the player hears. The tracker moves to a new song a moment before
		 * the lyrics are asked for: until then the old song's lyrics and state must not be drawn with the new title. The
		 * same song means the same title and artist (a late album alone doesn't reload the lyrics).
		 */
		public Snapshot forSong(Track playing) {
			if (track.title().equals(playing.title()) && track.artist().equals(playing.artist())) {
				return this;
			}
			return new Snapshot(playing, Lyrics.NONE, State.IDLE);
		}
	}

	private volatile Snapshot current = new Snapshot(Track.NONE, Lyrics.NONE, State.IDLE);
	/** Reads a song's own .lrc, giving up after a couple of seconds so a hung network drive can't hold up every later song. */
	volatile LocalLrc.Timed localLrc = new LocalLrc.Timed();
	/**
	 * How often (ms) the song's folder is looked at for a .lrc saved while it plays (LRCGET, Picard): often enough that the
	 * file shows within a few seconds, rarely enough to cost nothing. A test may shorten it.
	 */
	volatile long localCheckMs = LOCAL_CHECK_MS;
	static final long LOCAL_CHECK_MS = 3000;
	/** When ({@link System#nanoTime}) the tick last sent a look at the song's folder. */
	private volatile long localCheckedNanos = System.nanoTime();
	/**
	 * What the last look found, for the lookup of generation {@link #folderGen}: the folder's change time, and whether it was the
	 * same on two looks in a row (then the folder was read after it last changed, and is only read again once it changes).
	 * Used only on the lyrics worker.
	 */
	private long folderGen = -1;
	private long folderSeen;
	private boolean folderSettled;

	/** Test seam: runs just before a worker publishes its answer, after the work that takes time. */
	volatile Runnable beforePublish = () -> { };
	/** The fetch running or waiting (or the retry scheduled) for the current song. */
	private volatile Future<?> pendingFetch;
	/**
	 * Held while the generation changes together with {@link #pendingFetch}, and while a fetch that checked its
	 * generation sets {@link #pendingFetch}: a late retry or re-check can't take it over from the next song's fetch.
	 */
	private final Object fetchLock = new Object();
	/**
	 * Whether the song waiting for {@link #wake} had a Retry pressed or under way, so it is asked about past its saved
	 * answer, as that Retry would. Guarded by {@link #fetchLock}.
	 */
	private boolean parkedRetry;
	/** Whether {@link #pendingFetch} asks past the saved answer, as a Retry does. Guarded by {@link #fetchLock}. */
	private boolean pendingSkipCache;
	/**
	 * When ({@link System#nanoTime}) the song now playing may first be asked about, or {@link #NO_WAIT}: the wait a new song
	 * starts with. Kept when the same song's length or album comes in late, so that doesn't start another wait. Guarded by
	 * {@link #fetchLock}.
	 */
	private long askAfterNanos = NO_WAIT;

	/** A song saved by an older version, to be asked about again ({@code start}) once enough of it was played. */
	private record Waiting(long gen, Runnable start) {
	}

	/**
	 * Better lyrics to show instead of {@code shown} as soon as no line is cut short by it. {@code fitsOwnTiming}: whether a
	 * timing the player gives the song meanwhile (tap to sync, made on the lines on show) fits the better ones too; when not,
	 * {@code keep} puts the saved lyrics back into the song's file.
	 */
	private record Swap(long gen, Lyrics shown, Lyrics better, long sincePlayedNanos, boolean fitsOwnTiming, Runnable keep) {
	}

	/** Whether the player gave this song a timing of its own (asked on the game's thread, where it changes). */
	private final java.util.function.Predicate<Track> ownTiming;
	private final long recheckAfterPlayMs;
	private final java.util.function.LongSupplier nanos;
	// Guarded by fetchLock:
	/** How much of the current song was played while the game ran. */
	private long playedNanos;
	/** Whether the song was playing at the last tick, and when that was ({@link #nanos}). */
	private boolean wasPlaying;
	private long lastTickNanos;
	private Waiting waiting;
	private Swap swap;

	/** For tests: looks up as the game does, but a song saved by an older version is asked about again at once. */
	public LyricsService(LyricsSource client, Path cacheDir) {
		this(client, cacheDir, LyricsService::retryDelayMs, () -> true, LOOKUP_WAIT_MS);
	}

	/**
	 * The game's own, which calls {@link #played} every tick.
	 *
	 * @param lookUp false while the player has Lyrics turned off: then no song is looked up (see {@link #wake})
	 * @param romajiWanted true while the player has Romaji on: songs saved without it by an older version get NetEase's romaji
	 * @param ownTiming whether the player gave this song a timing of its own, which fits the saved lines; asked on the game's thread
	 */
	public LyricsService(LyricsSource client, Path cacheDir, java.util.function.BooleanSupplier lookUp,
			java.util.function.BooleanSupplier romajiWanted, java.util.function.Predicate<Track> ownTiming) {
		this(client, cacheDir, LyricsService::retryDelayMs, lookUp, LOOKUP_WAIT_MS, romajiWanted, ownTiming, RECHECK_AFTER_PLAY_MS, System::nanoTime);
	}

	LyricsService(LyricsSource client, Path cacheDir, IntToLongFunction retryDelayMs) {
		this(client, cacheDir, retryDelayMs, () -> true);
	}

	/** The tests' constructors ask at once; only the one the game uses (above) waits, and a test that wants the wait names it. */
	LyricsService(LyricsSource client, Path cacheDir, IntToLongFunction retryDelayMs, java.util.function.BooleanSupplier lookUp) {
		this(client, cacheDir, retryDelayMs, lookUp, 0);
	}

	/** @param lookupWaitMs how long a new song waits before it is first asked about (see {@link #LOOKUP_WAIT_MS}) */
	LyricsService(LyricsSource client, Path cacheDir, IntToLongFunction retryDelayMs, java.util.function.BooleanSupplier lookUp, long lookupWaitMs) {
		this(client, cacheDir, retryDelayMs, lookUp, lookupWaitMs, () -> false);
	}

	LyricsService(LyricsSource client, Path cacheDir, IntToLongFunction retryDelayMs, java.util.function.BooleanSupplier lookUp, long lookupWaitMs,
			java.util.function.BooleanSupplier romajiWanted) {
		this(client, cacheDir, retryDelayMs, lookUp, lookupWaitMs, romajiWanted, t -> false, 0, System::nanoTime);
	}

	/**
	 * @param recheckAfterPlayMs how much of a song saved by an older version is played before it is asked about again (see
	 *                           {@link #RECHECK_AFTER_PLAY_MS}), its better lyrics then shown between two lines; 0 (most
	 *                           tests, where no tick calls {@link #played}): asked and shown at once
	 * @param nanos the clock the play is counted by
	 */
	LyricsService(LyricsSource client, Path cacheDir, IntToLongFunction retryDelayMs, java.util.function.BooleanSupplier lookUp, long lookupWaitMs,
			java.util.function.BooleanSupplier romajiWanted, java.util.function.Predicate<Track> ownTiming, long recheckAfterPlayMs,
			java.util.function.LongSupplier nanos) {
		this.client = client;
		this.romajiWanted = romajiWanted;
		this.ownTiming = ownTiming;
		this.recheckAfterPlayMs = recheckAfterPlayMs;
		this.nanos = nanos;
		this.lookupWaitMs = lookupWaitMs;
		this.cacheDir = cacheDir;
		this.retryDelayMs = retryDelayMs;
		this.lookUp = lookUp;
		executor.execute(() -> tidyDisk(cacheDir, DISK_FILES));
	}

	/** How long to wait before trying again after {@code failures} failed tries in a row. */
	static long retryDelayMs(int failures) {
		return RETRY_DELAYS_MS[Math.min(Math.max(failures, 1), RETRY_DELAYS_MS.length) - 1];
	}

	/** The song, its lyrics and the state as they are right now, read once so they belong together. */
	public Snapshot snapshot() {
		return current;
	}

	/** Dev test hook only: swaps the shown lyrics for the current song, keeping track and state. */
	public void swapLyricsForTest(Lyrics l) {
		synchronized (fetchLock) {
			current = new Snapshot(current.track, l, current.state, current.note);
		}
	}

	/** Dev test hook only: swaps the shown lyrics for what this LRCLIB answer (one song's JSON) gives. */
	public void swapAnswerForTest(String json) {
		LrclibClient.Result answer = LrclibClient.toResult(com.google.gson.JsonParser.parseString(json).getAsJsonObject());
		swapLyricsForTest(parse(answer, current.track.lengthMs()));
	}

	public Track track() {
		return current.track;
	}

	public Lyrics lyrics() {
		return current.lyrics;
	}

	public State state() {
		return current.state;
	}

	/** Called when the song changes. */
	public void load(Track newTrack) {
		synchronized (fetchLock) {
			Snapshot now = current;
			Track old = now.track;
			if (!newTrack.isNone() && newTrack.sameSong(old) && newTrack.lengthMs() == old.lengthMs() && !otherFile(old, newTrack)) {
				current = new Snapshot(newTrack, now.lyrics, now.state, now.note); // only the cover changed; keep the lyrics (or the lookup) going
				return;
			}
			long gen = generation.incrementAndGet();
			cancelRetry();
			parkedRetry = false; // another song: a Retry pressed for the last one isn't this one's
			if (newTrack.isNone()) {
				current = new Snapshot(newTrack, Lyrics.NONE, State.IDLE);
				askAfterNanos = NO_WAIT;
				return;
			}
			// The same song with its length or album come in late (browsers, some Linux players): it is asked about again
			// with them, and what is on show stays meanwhile instead of fading out and back in
			boolean filledIn = moreDetails(old, newTrack);
			if (!filledIn) {
				// A new song waits a moment before it is first asked about; one that only got its length or album keeps the
				// wait it had (over already, if its lookup has gone out)
				askAfterNanos = lookupWaitMs > 0 ? System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(lookupWaitMs) : NO_WAIT;
				playedNanos = 0;
				wasPlaying = false;
			}
			if (DemoSource.PLAYER.equals(newTrack.player())) {
				Lyrics demo = LrcParser.parseSynced(DemoSource.lyrics());
				current = new Snapshot(newTrack, filledIn && demo.sameAs(now.lyrics) ? now.lyrics : demo, State.READY);
				return;
			}
			if (!lookUp.getAsBoolean()) {
				// Lyrics are off, so nothing shows them: the song goes to no lyrics site until wake() finds them on again
				current = new Snapshot(newTrack, Lyrics.NONE, State.IDLE);
				askAfterNanos = NO_WAIT; // when they come back on, the song is asked about at once
				return;
			}
			current = filledIn && found(now.lyrics) ? new Snapshot(newTrack, now.lyrics, now.state)
					: new Snapshot(newTrack, Lyrics.NONE, State.LOADING);
			long askAfter = askAfterNanos;
			pendingFetch = executor.submit(() -> fetch(newTrack, gen, false, 0, askAfter));
			pendingSkipCache = false;
		}
	}

	/**
	 * Whether the player now names another file for the song (the same title and artist, but a different local file, which may
	 * have a .lrc of its own beside it). A page address that changes mid-song, or a late one, is not another file.
	 */
	private static boolean otherFile(Track old, Track fresh) {
		return LocalLrc.isFileAddress(fresh.uri()) && !fresh.uri().equals(old.uri());
	}

	/**
	 * The same song read again with other details: the same title and artist (and no other Spotify id), with the album
	 * the same or one side's missing, so only its length or album changed. Not a late artist: lyrics found by the title
	 * alone may be another artist's song of that name. Not another album: that is another recording (a live one).
	 */
	static boolean moreDetails(Track old, Track fresh) {
		return !old.isNone() && old.title().equals(fresh.title()) && old.artist().equals(fresh.artist()) && !old.otherUri(fresh)
				&& (old.album().equals(fresh.album()) || old.album().isEmpty() || fresh.album().isEmpty());
	}

	/**
	 * Lyrics were turned back on: looks up the song that started while they were off, or whose retry they stopped. Cheap
	 * enough for every tick: only a known song waiting with nothing asked yet ({@link State#IDLE}) is looked up. While they
	 * are off, a lookup still running is stopped (see {@link #stopForLyricsOff}).
	 */
	public void wake() {
		Snapshot now = current;
		if (!lookUp.getAsBoolean()) {
			Future<?> pending = pendingFetch;
			if (pending != null && !pending.isDone()) {
				stopForLyricsOff();
			}
			return;
		}
		if (now.state != State.IDLE || now.track.isNone()) {
			return;
		}
		synchronized (fetchLock) {
			now = current;
			Track t = now.track;
			if (now.state != State.IDLE || t.isNone()) {
				return;
			}
			long gen = generation.incrementAndGet();
			cancelRetry();
			boolean skipCache = parkedRetry;
			parkedRetry = false;
			askAfterNanos = NO_WAIT; // Lyrics came back on: the song has waited long enough
			current = new Snapshot(t, now.lyrics, State.LOADING);
			try {
				pendingFetch = executor.submit(() -> fetch(t, gen, skipCache, 0, NO_WAIT));
				pendingSkipCache = skipCache;
			} catch (RejectedExecutionException ignored) {
				// shutting down
			}
		}
	}

	/**
	 * Lyrics went off while this song was looked up, or while a retry or a second look waited: the lookup is stopped, as
	 * its next request (the next search, or the backup site) would still send the song out, and the song waits for
	 * {@link #wake} like one that started while they were off. What the stopped lookup would still show is dropped.
	 */
	private void stopForLyricsOff() {
		synchronized (fetchLock) {
			Future<?> pending = pendingFetch;
			if (pending == null || pending.isDone() || lookUp.getAsBoolean()) {
				return;
			}
			generation.incrementAndGet();
			pending.cancel(true);
			Snapshot now = current;
			current = new Snapshot(now.track, now.lyrics, State.IDLE);
			parkedRetry = pendingSkipCache;
		}
	}

	/**
	 * Lyrics went off before this song's lookup or retry ran: it waits, asking nothing, for {@link #wake}, which then asks
	 * past the saved answer when this was a Retry's ({@code skipCache}).
	 */
	private void park(long gen, boolean skipCache) {
		synchronized (fetchLock) {
			if (generation.get() == gen) {
				current = new Snapshot(current.track, current.lyrics, State.IDLE);
				parkedRetry = skipCache;
			}
		}
	}

	/**
	 * Called every tick with what the player hears: counts how much of the song was played, and asks about one saved by an
	 * older version once that is enough ({@link #RECHECK_AFTER_PLAY_MS}). Lyrics that brought come in here too, between two
	 * lines, so no word on show is cut short.
	 *
	 * @param songTimeMs the time the lyrics are shown at now (the player's timing and the lead added)
	 */
	public void played(Track playing, boolean running, long songTimeMs) {
		long now = nanos.getAsLong();
		synchronized (fetchLock) {
			Snapshot s = current;
			// The tracker moves to a new song a moment before load(): that moment isn't the last song's
			boolean thisSong = !s.track.isNone() && s.forSong(playing) == s;
			if (running && thisSong && wasPlaying) {
				playedNanos += Math.clamp(now - lastTickNanos, 0, LONGEST_TICK_NANOS);
			}
			wasPlaying = running && thisSong;
			lastTickNanos = now;
			// Dropped for a song or a lookup that is over, and for the song's own .lrc
			if (waiting != null && (waiting.gen != generation.get() || s.lyrics.fromFile())) {
				waiting = null;
			}
			if (swap != null && (swap.gen != generation.get() || s.lyrics != swap.shown)) {
				swap = null;
			}
			if (!thisSong) {
				return;
			}
			if (waiting != null && playedNanos >= TimeUnit.MILLISECONDS.toNanos(recheckAfterPlayMs) && lookUp.getAsBoolean()) {
				Runnable start = waiting.start;
				waiting = null;
				start.run();
			}
			// The song got its own timing after it was asked about: that was made on the lines on show, so they stay
			if (swap != null && !swap.fitsOwnTiming && ownTiming.test(s.track)) {
				try {
					executor.execute(swap.keep);
				} catch (RejectedExecutionException ignored) {
					// shutting down
				}
				swap = null;
			}
			if (swap != null && s.lyrics.betweenLinesAt(songTimeMs) && (swap.better.betweenLinesAt(songTimeMs)
					|| playedNanos - swap.sincePlayedNanos >= TimeUnit.MILLISECONDS.toNanos(SWAP_PATIENCE_MS))) {
				current = new Snapshot(s.track, swap.better, State.READY);
				swap = null;
			}
		}
	}

	/**
	 * Called every tick: now and then (every {@link #localCheckMs}) looks whether a .lrc was saved beside the song since its
	 * lookup (LRCGET or Picard fetching lyrics while it plays), and shows it instead of the site's lyrics or the "no lyrics",
	 * with no Retry. Costs the game thread nothing: the look is one check of the folder's change time on the lyrics worker,
	 * and the folder is read only when that changed. Once the file's lyrics are on show, nothing more is looked at.
	 */
	public void checkLocalFile() {
		if (!lookForFile(current)) {
			return;
		}
		long now = System.nanoTime();
		if (now - localCheckedNanos < TimeUnit.MILLISECONDS.toNanos(localCheckMs)) {
			return;
		}
		localCheckedNanos = now;
		if (!lookUp.getAsBoolean() || localLrc.stuck()) {
			return; // Lyrics off, or the share hasn't answered the last read: the next look tries again
		}
		long gen = generation.get();
		try {
			executor.execute(() -> findFileMidSong(gen));
		} catch (RejectedExecutionException ignored) {
			// shutting down
		}
	}

	/**
	 * Whether a .lrc saved since the lookup would change what is on show: a local file's song whose lookup is over (found,
	 * not found, or failed and waiting to retry), with no lyrics from its file on show yet.
	 */
	private static boolean lookForFile(Snapshot s) {
		return (s.state == State.READY || s.state == State.NOT_FOUND || s.state == State.ERROR) && !s.track.isNone()
				&& !s.lyrics.fromFile() && LocalLrc.isFileAddress(s.track.uri()) && !DemoSource.PLAYER.equals(s.track.player());
	}

	/** On the lyrics worker: reads the song's folder again if it changed, and shows its .lrc if one is there now. */
	private void findFileMidSong(long gen) {
		Snapshot now = current;
		if (generation.get() != gen || !lookUp.getAsBoolean() || !lookForFile(now)) {
			return; // another song, a Retry or Lyrics off since the tick, or the file is on show already
		}
		Track t = now.track;
		Long stamp = localLrc.folderStamp(t.uri());
		if (stamp == null) {
			return; // no folder, or the share is slow: the next look tries again
		}
		boolean same = folderGen == gen && folderSeen == stamp;
		if (same && folderSettled) {
			return; // nothing saved, renamed or removed in the folder since it was last read
		}
		// Read once when it changes and once more when it stays the same: a file saved just after a read, within the disk's time
		// step (2 s on a USB stick), or caught half written, is still read in full
		folderSettled = same;
		folderGen = gen;
		folderSeen = stamp;
		String local = localLrc.read(t.uri());
		if (local == null || !apply(t, gen, new LrclibClient.Result(local, null, false), true)) {
			return;
		}
		synchronized (fetchLock) {
			Future<?> pending = pendingFetch;
			if (generation.get() == gen && pending != null) {
				// A retry while the site was down, or a second look at a saved answer: the file's lyrics stay instead
				pending.cancel(false);
			}
		}
	}

	/** Forget the cached answer for this song and ask again. */
	public void retry() {
		synchronized (fetchLock) {
			Snapshot now = current;
			Track t = now.track; // read under the lock: a load() in between can't leave us asking about the old song
			if (t.isNone() || DemoSource.PLAYER.equals(t.player())) {
				return;
			}
			long gen = generation.incrementAndGet();
			cancelRetry();
			if (!lookUp.getAsBoolean()) {
				// Lyrics are off, so nothing is asked now: the song waits for wake(), which then asks as this Retry would, and
				// the Lyrics row says "Lyrics off" meanwhile instead of offering a Retry that does nothing
				current = new Snapshot(t, now.lyrics, State.IDLE);
				parkedRetry = true;
				return;
			}
			askAfterNanos = NO_WAIT; // a Retry is asked for: no wait
			current = new Snapshot(t, now.lyrics, State.LOADING);
			pendingFetch = executor.submit(() -> fetch(t, gen, true, 0, NO_WAIT));
			pendingSkipCache = true;
		}
	}

	/**
	 * Stops the previous song's fetch or retry. One still waiting on the network is interrupted, so the new
	 * song isn't queued behind up to four slow requests; its answer would be dropped anyway.
	 */
	private void cancelRetry() {
		Future<?> previous = pendingFetch;
		if (previous != null) {
			previous.cancel(true);
		}
	}

	/** A lyrics site busy or down, too many requests, a timeout or no network: worth asking again soon. */
	static boolean temporary(Exception e) {
		if (e instanceof LrclibClient.StatusException s) {
			// 3xx: a hotspot login page redirecting an https call; 403: a proxy or the site pushing back; 407: a work or
			// school proxy that wants a password (Java hands its answer back as it is), which says nothing about the song
			int status = s.status();
			return status / 100 == 3 || status == 403 || status == 407 || status == 408 || status == 429 || status >= 500;
		}
		return e instanceof IOException || e instanceof JsonParseException;
	}

	/** The longest wait between tries. */
	private static final long MAX_DELAY_MS = RETRY_DELAYS_MS[RETRY_DELAYS_MS.length - 1];

	/**
	 * How long to wait before the next try after {@code e}, given the usual wait: longer when the site said to
	 * slow down (429) or turned us away (403), and as long as its Retry-After asked, but never over the usual maximum.
	 */
	static long delayFor(Exception e, long usualMs) {
		if (e instanceof LrclibClient.StatusException s && (s.status() == 429 || s.status() == 403)) {
			long wait = s.retryAfterMs() >= 0 ? Math.max(usualMs, s.retryAfterMs()) : usualMs * 3;
			return Math.min(wait, MAX_DELAY_MS);
		}
		return usualMs;
	}

	/**
	 * @param failures tries for this song that already failed with a temporary problem
	 * @param askAfterNanos not before this ({@link System#nanoTime}) is the lyrics site asked: a new song's wait, which a saved
	 *                      answer doesn't have to wait for (it is read from disk at once); {@link #NO_WAIT} for anything else
	 */
	private void fetch(Track t, long gen, boolean skipCache, int failures, long askAfterNanos) {
		if (generation.get() != gen) {
			return; // skipped past this song while it waited in the queue
		}
		if (!lookUp.getAsBoolean()) {
			park(gen, skipCache); // Lyrics were turned off while this waited (a retry, say)
			return;
		}
		Path file = cacheFile(t);
		// A Retry over lyrics that were found ("Look again"): a miss or a failure keeps those lyrics and the saved copy
		boolean lookAgain = skipCache && shownLyricsFound(gen);
		try {
			// The song's own .lrc beside its file wins over the saved answer and the sites (the player chose it), and is
			// not saved: it is on disk already. Read again on every Retry
			String local = localLrc.read(t.uri());
			if (local != null) {
				apply(t, gen, new LrclibClient.Result(local, null, false), true);
				return;
			}
			CacheEntry cached = skipCache ? null : readCache(file);
			LrclibClient.Result result;
			CacheEntry unchecked = null; // a found answer saved by an older version, to ask the main site about once more
			CacheEntry noWordTimes = null; // LRCLIB's synced lyrics saved before its word times were read, to ask it for them
			CacheEntry stale = null; // a plain-only or backup answer that has aged, to ask about once more
			CacheEntry noRomaji = null; // NetEase's synced answer saved before Romaji existed, to ask NetEase for it (Romaji on)
			if (cached != null && keepCached(parse(cached.result(), t.lengthMs()), cached.savedAt, System.currentTimeMillis())) {
				result = cached.result();
				file.toFile().setLastModified(System.currentTimeMillis()); // played again, so kept longer
				if (cached.v < TRUSTED_VERSION && found(parse(result, t.lengthMs()))) {
					unchecked = cached;
				} else if (cached.romajiMissing() && romajiWanted.getAsBoolean() && found(parse(result, t.lengthMs()))) {
					noRomaji = cached;
				} else if (cached.weak() && found(parse(result, t.lengthMs())) && aged(cached.savedAt, System.currentTimeMillis(), WEAK_TTL_MS)) {
					stale = cached;
				} else if (cached.v < CACHE_VERSION && !cached.weak() && !cached.instrumental) {
					noWordTimes = cached; // plain words and the backup's answer are asked about every week anyway
				}
			} else {
				long remaining = askAfterNanos == NO_WAIT ? 0 : askAfterNanos - System.nanoTime();
				if (remaining > 0) {
					// Not asked yet: another song may come in a moment. Left to the executor, which isn't held meanwhile
					// (a saved song's lookup after this one runs at once)
					waitBeforeAsking(t, gen, skipCache, askAfterNanos, remaining);
					return;
				}
				result = ask(t, gen);
				if (lookAgain && (result.stopgap() || !found(parse(result, t.lengthMs())))) {
					// Nothing newer (or only the backup's stand-in, the main site being down): the saved copy and the shown
					// lyrics are better than that
					keepShownLyrics(gen, result.stopgap() ? Note.UNREACHABLE : Note.NOTHING_NEWER);
					return;
				}
				// A stand-in from the backup (main site was down) isn't saved, so the next play asks the main site again
				if (!result.stopgap()) {
					writeCache(file, CacheEntry.of(result));
				}
			}
			if (generation.get() != gen) {
				return;
			}
			if (failures > 0) {
				LOG.info("Got lyrics after {} failed tries", failures);
				LOG.debug("Those lyrics were for {}", t.key());
			}
			if (!apply(t, gen, result)) {
				return;
			}
			if (unchecked != null) {
				recheckLater(t, gen, file, unchecked, Recheck.OLDER_VERSION);
			} else if (noRomaji != null) {
				recheckLater(t, gen, file, noRomaji, Recheck.ROMAJI);
			} else if (stale != null) {
				recheckLater(t, gen, file, stale, Recheck.AGED);
			} else if (noWordTimes != null) {
				recheckLater(t, gen, file, noWordTimes, Recheck.WORD_TIMES);
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			// Stopped by a new song or by wake(), which moved the generation on (so this does nothing), or by Lyrics going off
			// before the next tick's wake() saw it: then the song waits for them, as one that started while they were off.
			// Not when the game is closing (shutdown interrupts every lookup): the song stays as it was
			if (!executor.isShutdown()) {
				park(gen, skipCache);
			}
		} catch (Exception e) {
			if (generation.get() != gen) {
				return;
			}
			if (lookAgain) {
				LOG.info("Couldn't look again for lyrics: {}", dev.beli.skylyrics.util.LogText.of(e));
				LOG.debug("That was for {}", t.key());
				keepShownLyrics(gen, temporary(e) ? Note.UNREACHABLE : Note.NOTHING_NEWER); // no retry loop behind lyrics that are fine
				return;
			}
			if (!temporary(e)) {
				// The site answered (an odd status) or something broke here: not the internet's fault, so it isn't blamed
				LOG.warn("Couldn't get lyrics: {}", dev.beli.skylyrics.util.LogText.of(e));
				LOG.debug("That was for {}", t.key());
				setNotFound(gen);
				return;
			}
			// Keep trying while the song plays; never saved to the cache, so it isn't "no lyrics"
			long delay = delayFor(e, retryDelayMs.applyAsLong(failures + 1));
			if (failures == 0) {
				LOG.info("Couldn't get lyrics yet: {}. Trying again while it plays.", dev.beli.skylyrics.util.LogText.of(e));
				LOG.debug("That was for {}", t.key());
			} else {
				LOG.debug("Still no lyrics for {} ({}), try {} in {} ms", t.key(), e.toString(), failures + 2, delay);
			}
			beforePublish.run();
			synchronized (fetchLock) {
				if (generation.get() != gen) {
					return; // a new song's load() came in meanwhile and owns pendingFetch now
				}
				current = new Snapshot(current.track, current.lyrics, State.ERROR);
				try {
					pendingFetch = executor.schedule(() -> fetch(t, gen, skipCache, failures + 1, NO_WAIT), delay, TimeUnit.MILLISECONDS);
					pendingSkipCache = skipCache;
				} catch (RejectedExecutionException ignored) {
					// shutting down
				}
			}
		}
	}

	/** Whether the lyrics on show for generation {@code gen}'s song were found (a Retry over them is a "Look again"). */
	private boolean shownLyricsFound(long gen) {
		synchronized (fetchLock) {
			return generation.get() == gen && found(current.lyrics);
		}
	}

	/** A look again that found nothing new: the lyrics on show stay, with the reason, unless the song changed meanwhile. */
	private void keepShownLyrics(long gen, Note note) {
		beforePublish.run();
		synchronized (fetchLock) {
			if (generation.get() == gen) {
				current = new Snapshot(current.track, current.lyrics, State.READY, note);
			}
		}
	}

	/** Runs this song's lookup again once its wait is over, if it is still the song playing. */
	private void waitBeforeAsking(Track t, long gen, boolean skipCache, long askAfterNanos, long remainingNanos) {
		synchronized (fetchLock) {
			if (generation.get() != gen) {
				return; // a new song's load() came in meanwhile and owns pendingFetch now
			}
			try {
				pendingFetch = executor.schedule(() -> fetch(t, gen, skipCache, 0, askAfterNanos), remainingNanos, TimeUnit.NANOSECONDS);
				pendingSkipCache = skipCache;
			} catch (RejectedExecutionException ignored) {
				// shutting down
			}
		}
	}

	/**
	 * Asks the lyrics sites about {@code t} for the lookup of generation {@code gen}. After the first site, the next is asked
	 * only while this is still the song's lookup and Lyrics are on: Lyrics turned off in the tick before {@link #wake} stops
	 * the lookup, or a stop that a site lost, still send the song to no other site.
	 */
	private LrclibClient.Result ask(Track t, long gen) throws IOException, InterruptedException {
		if (client instanceof FallbackSource sites) {
			return sites.find(t, () -> generation.get() == gen && lookUp.getAsBoolean());
		}
		return client.find(t);
	}

	/** Why a saved answer is asked about once more after it was shown. */
	private enum Recheck {
		/** Saved by an older version: it may have been the backup's stand-in. Waits until some of the song was played. */
		OLDER_VERSION,
		/** LRCLIB's lyrics saved before its word times were read. Waits until some of the song was played. */
		WORD_TIMES,
		/** A plain-only or backup answer that has aged. */
		AGED,
		/** NetEase's lyrics saved before Romaji existed, with Romaji now on. */
		ROMAJI
	}

	private void recheckLater(Track t, long gen, Path file, CacheEntry old, Recheck why) {
		synchronized (fetchLock) {
			if (generation.get() != gen) {
				return; // a new song's load() came in meanwhile and owns pendingFetch now
			}
			switch (why) {
				case AGED -> lookNow(() -> recheckAged(t, gen, file, old));
				case ROMAJI -> lookNow(() -> recheckRomaji(t, gen, file, old));
				case OLDER_VERSION, WORD_TIMES -> {
					Runnable start = () -> {
						boolean own = ownTiming.test(t);
						lookNow(() -> {
							if (why == Recheck.WORD_TIMES) {
								recheckWordTimes(t, gen, file, old, own);
							} else {
								recheck(t, gen, file, old, own);
							}
						});
					};
					if (recheckAfterPlayMs > 0) {
						waiting = new Waiting(gen, start); // played() starts it, on the game's thread
					} else {
						start.run();
					}
				}
			}
		}
	}

	/** How far from the saved line the same line may start for the player's own timing of the song to still fit it. */
	private static final long SAME_TIMING_MS = 300;

	/**
	 * Whether {@code fresh} may take the place of the saved lyrics as far as the player's {@code own} timing for the song goes:
	 * that corrects the saved lines, so over lines that start at other times it would put the song off. Plain words have no
	 * times it could fit.
	 */
	private static boolean fitsTiming(boolean own, CacheEntry old, LrclibClient.Result fresh, Track t) {
		return !own || !old.result().hasTimedLines()
				|| Lyricsfile.startTogether(parse(old.result(), t.lengthMs()), parse(fresh, t.lengthMs()), SAME_TIMING_MS);
	}

	/** Sends a second look at a saved answer to the lyrics worker. Called with {@link #fetchLock} held. */
	private void lookNow(Runnable look) {
		try {
			pendingFetch = executor.submit(look);
			pendingSkipCache = false;
		} catch (RejectedExecutionException ignored) {
			// shutting down
		}
	}

	/**
	 * Shows what a second look at a song saved by an older version brought: between two lines ({@link #played}), since the
	 * song has been playing for a while; at once where no play is counted. {@code kept} is the saved answer as the file
	 * would hold it had nothing better come: it goes back there when the player gives the song a timing of its own before
	 * the better lyrics are on show and they don't fit it ({@link #fitsTiming}).
	 */
	private void applyBetweenLines(Track t, long gen, LrclibClient.Result result, Path file, CacheEntry kept) {
		if (recheckAfterPlayMs <= 0) {
			apply(t, gen, result);
			return;
		}
		Lyrics better = parse(result, t.lengthMs());
		boolean fitsOwnTiming = fitsTiming(true, kept, result, t);
		beforePublish.run();
		synchronized (fetchLock) {
			if (generation.get() == gen && !better.sameAs(current.lyrics)) {
				swap = new Swap(gen, current.lyrics, better, playedNanos, fitsOwnTiming, () -> writeCache(file, kept));
			}
		}
	}

	/**
	 * Asks LRCLIB (only: the backup site has no word times) once more about a song whose synced lyrics were saved before its
	 * word times were read. Lyrics with more lines timed by word replace the file and the shown lyrics; any other answer, "no
	 * lyrics" too, keeps the saved ones and stamps the file, so the song isn't asked about again, and so do lines that don't
	 * fit the player's {@code own} timing for the song ({@link #fitsTiming}). A failure leaves the file as it is, so a later
	 * play tries once more.
	 */
	private void recheckWordTimes(Track t, long gen, Path file, CacheEntry old, boolean own) {
		if (generation.get() != gen || !lookUp.getAsBoolean()) {
			return; // the file stays as it is, so a later play asks
		}
		try {
			LrclibClient.Result result = askMain(t, gen);
			if (result.stopgap()) {
				return;
			}
			if (wordTimedLines(result, t) > wordTimedLines(old.result(), t) && fitsTiming(own, old, result, t)) {
				writeCache(file, CacheEntry.of(result));
				applyBetweenLines(t, gen, result, file, old.stamped(old.savedAt));
			} else {
				writeCache(file, old.stamped(old.savedAt));
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} catch (Exception e) {
			LOG.debug("Couldn't ask for the word times of {}: {}", t.key(), e.toString());
		}
	}

	private static int wordTimedLines(LrclibClient.Result result, Track t) {
		Lyrics lyrics = parse(result, t.lengthMs());
		int timed = 0;
		for (int i = 0; i < lyrics.lines().size(); i++) {
			timed += lyrics.wordTimed(i) ? 1 : 0;
		}
		return timed;
	}

	/** Asks only the main site (LRCLIB); a lone source (a test's) is asked as it is. */
	private LrclibClient.Result askMain(Track t, long gen) throws IOException, InterruptedException {
		if (client instanceof FallbackSource sites) {
			return sites.findMain(t, () -> generation.get() == gen && lookUp.getAsBoolean());
		}
		return client.find(t);
	}

	/**
	 * Asks the main site once more about a song saved by an older version, whose lyrics may have been the backup's
	 * stand-in. Other lyrics replace the file (and the shown lyrics, if the song is still playing); the same lyrics keep the
	 * old ones and stamp the file so it isn't asked again. Nothing found keeps the shown lyrics for this play and deletes
	 * the file, so the next play looks the song up fresh. Another stand-in means the main site is down
	 * again, so that, like a failure, leaves the file as it is and the next play tries again. Lyrics that don't fit the
	 * player's {@code own} timing for the song ({@link #fitsTiming}) count as the same.
	 */
	private void recheck(Track t, long gen, Path file, CacheEntry old, boolean own) {
		if (generation.get() != gen || !lookUp.getAsBoolean()) {
			return; // the file stays as it is, so the next play asks
		}
		try {
			LrclibClient.Result result = ask(t, gen);
			if (result.stopgap()) {
				return;
			}
			if (!found(parse(result, t.lengthMs()))) {
				// A real "no lyrics" from the main site: what v0.8.0 and older saved came from looser matching.
				// The lyrics shown now stay for this play (they may well be fine); the file goes, so the next play asks fresh.
				try {
					Files.deleteIfExists(file);
				} catch (IOException e) {
					LOG.debug("Couldn't delete the old lyrics file {}: {}", file, e.toString());
				}
				return;
			}
			boolean same = java.util.Objects.equals(result.synced(), old.synced) && java.util.Objects.equals(result.plain(), old.plain)
					&& result.instrumental() == old.instrumental;
			// The same lyrics again (most songs) aren't applied again, which would start the shown line over
			if (!same && found(parse(result, t.lengthMs())) && fitsTiming(own, old, result, t)) {
				writeCache(file, CacheEntry.of(result));
				applyBetweenLines(t, gen, result, file, old.stamped(old.weak() ? System.currentTimeMillis() : old.savedAt));
			} else {
				// A weak answer was just asked about, so its week starts now (no second ask on the next play)
				writeCache(file, old.stamped(old.weak() ? System.currentTimeMillis() : old.savedAt));
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} catch (Exception e) {
			LOG.debug("Couldn't check the saved lyrics for {} again: {}", t.key(), e.toString());
		}
	}

	/**
	 * Asks NetEase (only: LRCLIB's lyrics never carry romaji) for a song whose saved lyrics are NetEase's, from before Romaji
	 * existed. Its answer is saved either way, with or without romaji, marked as asked, so the song isn't asked again. NetEase's
	 * lyrics with their romaji replace the file and the shown lyrics; nothing usable keeps the saved lyrics and only marks the
	 * file. NetEase being down (or another failure) leaves the file as it is: the shown lyrics stay, with no retry now, and the
	 * next play tries once more. The saved time isn't touched, so an aged backup answer is still asked about as before.
	 */
	private void recheckRomaji(Track t, long gen, Path file, CacheEntry old) {
		if (generation.get() != gen || !lookUp.getAsBoolean() || !romajiWanted.getAsBoolean()) {
			return; // the file stays as it is, so a later play asks
		}
		try {
			LrclibClient.Result result = askBackup(t, gen);
			if (result.stopgap()) {
				return;
			}
			if (result.found() && result.hasTimedLines() && found(parse(result, t.lengthMs()))) {
				writeCache(file, new CacheEntry(result.synced(), result.plain(), result.instrumental(), old.savedAt, CACHE_VERSION, true, result.romaji(), true));
				apply(t, gen, result.asFromBackup());
			} else {
				writeCache(file, new CacheEntry(old.synced, old.plain, old.instrumental, old.savedAt, old.v, old.backup, old.romaji, true));
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} catch (Exception e) {
			LOG.debug("Couldn't ask for the romaji of {}: {}", t.key(), e.toString());
		}
	}

	/** Asks only the backup site (NetEase); a lone source (a test's) is asked as it is. */
	private LrclibClient.Result askBackup(Track t, long gen) throws IOException, InterruptedException {
		if (client instanceof FallbackSource sites) {
			return sites.findBackup(t, () -> generation.get() == gen && lookUp.getAsBoolean());
		}
		return client.find(t);
	}

	/**
	 * Asks again about a saved plain-only or backup answer that has aged. Better lyrics (synced ones for plain text,
	 * the main site's for the backup's) replace the file and the shown lyrics; otherwise the old answer stays and
	 * is stamped so it isn't asked again for another {@link #WEAK_TTL_MS}. A failure or a stand-in leaves the file
	 * as it is, so the next play tries again.
	 */
	private void recheckAged(Track t, long gen, Path file, CacheEntry old) {
		if (generation.get() != gen || !lookUp.getAsBoolean()) {
			return; // the file stays as it is, so the next play asks
		}
		try {
			LrclibClient.Result result = ask(t, gen);
			if (result.stopgap()) {
				return;
			}
			boolean oldSynced = old.result().hasTimedLines();
			boolean better = found(parse(result, t.lengthMs()))
					&& (result.hasTimedLines() ? !oldSynced || !result.fromBackup() : !oldSynced && old.backup && !result.fromBackup());
			if (better) {
				writeCache(file, CacheEntry.of(result));
				apply(t, gen, result);
			} else {
				writeCache(file, old.stamped(System.currentTimeMillis()));
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} catch (Exception e) {
			LOG.debug("Couldn't check the saved lyrics for {} again: {}", t.key(), e.toString());
		}
	}

	/** Parses first (that takes time), then publishes only if this song is still the current one. @return false if it was dropped */
	private boolean apply(Track t, long gen, LrclibClient.Result result) {
		return apply(t, gen, result, false);
	}

	/** @param fromFile the lyrics are the song's own .lrc file, which the Music tab then says */
	private boolean apply(Track t, long gen, LrclibClient.Result result, boolean fromFile) {
		Lyrics parsed = parse(result, t.lengthMs());
		if (fromFile) {
			parsed = parsed.asFromFile();
		}
		beforePublish.run();
		synchronized (fetchLock) {
			if (generation.get() != gen) {
				return false;
			}
			// The same lyrics again (the song asked about again with its late length, a Retry) keep the ones on show: new
			// ones would start the line on show over and drop the World words
			Lyrics shown = current.lyrics;
			current = new Snapshot(current.track, parsed.sameAs(shown) ? shown : parsed, found(parsed) ? State.READY : State.NOT_FOUND);
			return true;
		}
	}

	/**
	 * An answer that isn't lyrics and isn't a network problem: shown as "no lyrics", not saved, unless the song has
	 * changed meanwhile. Lyrics already on show (a Retry) stay, as they did when this showed an error.
	 */
	private void setNotFound(long gen) {
		beforePublish.run();
		synchronized (fetchLock) {
			if (generation.get() == gen) {
				current = new Snapshot(current.track, current.lyrics, State.NOT_FOUND);
			}
		}
	}

	/** What the shown lyrics will be for a result: synced first, then plain, then the instrumental flag. */
	static Lyrics parse(LrclibClient.Result result, long lengthMs) {
		if (result.synced() != null) {
			Lyrics parsed = LrcParser.parseSynced(result.synced());
			if (!parsed.isEmpty()) {
				return LrcParser.withRomaji(parsed, result.romaji());
			}
			// Only stamps, no words: plain lyrics with words are better than "instrumental", unless the site says so itself
			if (parsed.instrumental() && (result.instrumental() || !hasPlainWords(result, lengthMs))) {
				return Lyrics.INSTRUMENTAL;
			}
		}
		if (result.plain() != null) {
			Lyrics parsed = LrcParser.parsePlain(result.plain(), lengthMs);
			// Words, or only markers like "(Instrumental)": an instrumental, as the same text timed is
			if (!parsed.isEmpty() || parsed.instrumental()) {
				return parsed;
			}
		}
		return result.instrumental() ? Lyrics.INSTRUMENTAL : Lyrics.NONE;
	}

	private static boolean hasPlainWords(LrclibClient.Result result, long lengthMs) {
		if (result.plain() == null) {
			return false;
		}
		// A plain text that is only "Instrumental", "(music)" or notes has no words, like the same line in synced text
		return LrcParser.parsePlain(result.plain(), lengthMs).lines().stream().anyMatch(l -> !l.isBreak() && !LrcParser.isMarkerOnly(l.text()));
	}

	private static boolean found(Lyrics l) {
		return !l.isEmpty() || l.instrumental();
	}

	/**
	 * Whether a saved answer still stands: one that gives lyrics always does; one that gives nothing (including
	 * text that parses to nothing) only until the not-found time is up.
	 */
	static boolean keepCached(Lyrics parsed, long savedAtMs, long nowMs) {
		return found(parsed) || !aged(savedAtMs, nowMs, NOT_FOUND_TTL_MS);
	}

	/**
	 * How far ahead of the clock a saved date or a file's time may be and still count as just saved (another PC's clock on a
	 * shared folder, a FAT stick rounding file times up).
	 */
	static final long AHEAD_SLACK_MS = 24L * 60 * 60 * 1000;

	/**
	 * Whether an answer saved at {@code savedAtMs} is at least {@code ttlMs} old. One dated more than {@link #AHEAD_SLACK_MS}
	 * ahead of the clock was saved while the PC's clock was set ahead: it counts as old, instead of standing until that date.
	 */
	static boolean aged(long savedAtMs, long nowMs, long ttlMs) {
		long age = nowMs - savedAtMs;
		return age >= ttlMs || age < -AHEAD_SLACK_MS;
	}

	private Path cacheFile(Track t) {
		String id = (t.artist() + "\n" + t.title() + "\n" + t.album() + "\n" + Math.round(t.lengthMs() / 2000.0)).toLowerCase(Locale.ROOT);
		try {
			byte[] hash = MessageDigest.getInstance("SHA-256").digest(id.getBytes(StandardCharsets.UTF_8));
			return cacheDir.resolve(HexFormat.of().formatHex(hash, 0, 12) + ".json");
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private static CacheEntry readCache(Path file) {
		try {
			if (Files.isRegularFile(file)) {
				return GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), CacheEntry.class);
			}
		} catch (Exception e) {
			LOG.debug("Ignoring broken lyrics cache file {}", file);
		}
		return null;
	}

	static void writeCache(Path file, CacheEntry entry) {
		writeCache(file, entry, DISK_FILES);
	}

	private static final java.util.concurrent.atomic.AtomicInteger SAVES = new java.util.concurrent.atomic.AtomicInteger();

	/** A lone surrogate (a bad "\ud83d" in a site's JSON) can't be written as UTF-8 and would fail the whole cache write; it becomes U+FFFD, pairs stay. */
	static String withoutLoneSurrogates(String s) {
		StringBuilder b = null;
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			boolean lone = Character.isHighSurrogate(c) ? i + 1 >= s.length() || !Character.isLowSurrogate(s.charAt(i + 1)) : Character.isLowSurrogate(c) && (i == 0 || !Character.isHighSurrogate(s.charAt(i - 1)));
			if (lone && b == null) {
				b = new StringBuilder(s);
			}
			if (lone) {
				b.setCharAt(i, '\uFFFD');
			}
		}
		return b == null ? s : b.toString();
	}

	/** Saves, and every tenth of {@code keep} saves trims the folder, so a long session can't run far past the cap. */
	static void writeCache(Path file, CacheEntry entry, int keep) {
		if (Thread.currentThread().isInterrupted()) {
			return; // this lookup was cancelled by a skip: the write would only fail halfway
		}
		// A name of its own: another game saving the same song at once must not cut this half-written file or move it into place
		Path tmp = file.resolveSibling(file.getFileName() + "." + Integer.toHexString(java.util.concurrent.ThreadLocalRandom.current().nextInt() | 0x10000000) + ".tmp");
		try {
			Files.createDirectories(file.getParent());
			Files.writeString(tmp, withoutLoneSurrogates(GSON.toJson(entry)), StandardCharsets.UTF_8);
			dev.beli.skylyrics.util.SafeFile.replace(tmp, file);
		} catch (IOException e) {
			LOG.debug("Couldn't write lyrics cache: {}", e.toString());
		} finally {
			try {
				Files.deleteIfExists(tmp); // gone after a good write; a failed or interrupted one must not leave a half file
			} catch (IOException ignored) {
				// tidyDisk or the next write of this song cleans it
			}
		}
		if (SAVES.incrementAndGet() % Math.max(1, keep / 10) == 0 && file.getParent() != null) {
			try {
				tidyDisk(file.getParent(), keep);
			} catch (RuntimeException e) {
				LOG.debug("Could not trim the lyrics folder", e); // the save itself worked; the next trim tries again
			}
		}
	}

	/** Keeps the folder from growing forever: removes the songs not played for longest. */
	static void tidyDisk(Path dir, int keep) {
		File[] files = dir.toFile().listFiles((d, name) -> CACHE_NAME.matcher(name).matches());
		if (files == null || files.length <= keep) {
			return;
		}
		// Read each time once: another game touching a file mid-sort would otherwise break the sort's contract and throw
		java.util.Map<File, Long> times = new java.util.HashMap<>();
		long now = System.currentTimeMillis();
		for (File f : files) {
			long time = f.lastModified();
			// Dated far ahead of the clock (saved while it was set ahead): it would count as the newest until that date, so it goes first
			times.put(f, time - now > AHEAD_SLACK_MS ? 0 : time);
		}
		Arrays.sort(files, Comparator.comparingLong(times::get));
		for (int i = 0; i < files.length - keep; i++) {
			files[i].delete();
		}
	}

	public void shutdown() {
		executor.shutdownNow();
	}

	/** For tests: shuts down and waits for the running task to finish. */
	boolean shutdownAndWait(long timeout, TimeUnit unit) throws InterruptedException {
		executor.shutdownNow();
		return executor.awaitTermination(timeout, unit);
	}

	/**
	 * For tests: waits until the worker has nothing running, queued or scheduled (a retry waiting counts), so a test can
	 * see that nothing more happens without guessing how long that would take. False if it is still busy at the limit.
	 */
	boolean awaitIdle(long timeout, TimeUnit unit) throws InterruptedException, ExecutionException {
		long until = System.nanoTime() + unit.toNanos(timeout);
		while (true) {
			try {
				// Looked at on the worker itself, so nothing else runs meanwhile; a cancelled retry is no work
				if (executor.submit(() -> {
					executor.purge();
					return executor.getQueue().isEmpty();
				}).get(Math.max(0, until - System.nanoTime()), TimeUnit.NANOSECONDS)) {
					return true;
				}
			} catch (TimeoutException e) {
				return false;
			}
			if (System.nanoTime() - until > 0) {
				return false;
			}
			Thread.sleep(1);
		}
	}
}
