package dev.beli.skylyrics.media;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.beli.skylyrics.Tr;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reads the playing song on Windows from its media controls, the panel that pops up when you press a media or
 * volume key. Spotify, browsers (YouTube, SoundCloud…), Media Player, Apple Music and most other players
 * report to it.
 *
 * <p>Java can't reach that Windows API by itself, so a small bundled PowerShell script (windows-media.ps1) does
 * the talking. It runs hidden for as long as the game does: we write one numbered command per line and it
 * answers each with one line of JSON carrying the same number.
 */
public final class WindowsMediaSource implements MediaSource {
	private static final Logger LOG = LoggerFactory.getLogger("SkyLyrics");
	private static final String SCRIPT = "windows-media.ps1";
	/** PowerShell and the Windows media API can be slow to wake up the first time after boot. */
	private static final long START_TIMEOUT_MS = 20_000;
	/** The very first start of the session gets longer: antivirus often scans PowerShell the first time. */
	private static final long FIRST_START_TIMEOUT_MS = 45_000;
	private static final long REPLY_TIMEOUT_MS = 4_000;
	/**
	 * The longest a poll or a control waits for the helper to start before going on without it (the poll then says the
	 * reader is starting). Most starts are over by then; one an antivirus holds up can take most of a minute.
	 */
	private static final long START_WAIT_MS = 2_000;
	/** After the helper fails to start, wait before trying again instead of starting PowerShell on every poll: this long the first time. */
	private static final long RETRY_NS = 15_000_000_000L;
	/** The longest wait between tries. A PC that blocks PowerShell (AppLocker, Constrained Language Mode) logs an event per try. */
	private static final long MAX_RETRY_NS = 300_000_000_000L;
	/** A helper that stops this soon after starting counts as failing to start. */
	private static final long EARLY_EXIT_NS = 10_000_000_000L;
	/** Unanswered questions in a row before the helper counts as stuck and is restarted. */
	private static final int MAX_MISSED = 3;
	/**
	 * Failed polls in a row the tracker keeps a song through (MediaTracker's EMPTY_POLLS_HELD). A helper started again after
	 * no more than these keeps the song read last (see {@link #poll}); after more, the tracker has let it go.
	 */
	static final int SONG_HELD_POLLS = 3;
	/**
	 * A report the player wrote less than this before a poll first saw it, while it still said Playing, can be where it paused:
	 * some players write that a moment before they say Paused (about one poll while the song is shown).
	 */
	private static final long JUST_WRITTEN_MS = 1_000;
	/**
	 * A length other than the one the last title came with is the next song's for this long after a poll first saw it: its
	 * title comes a moment later (a poll or two, or the next ask while nobody looks). After that it is the last song's own,
	 * made better (an estimate, or an ad before a video in a browser).
	 */
	private static final long NEXT_TIMELINE_MS = 20_000;
	/**
	 * A new title on the last song's timeline starts from the top when the count on that timeline is further along than
	 * this (it counts the last song). Less may be the new song's own timeline, written a poll or two before its title.
	 */
	private static final long OWN_START_MS = 3_000;
	/** Firefox shows up under a hash of its install folder instead of a name. */
	private static final Pattern HASH_ID = Pattern.compile("[0-9A-Fa-f]{16}");
	/** Put in the queue when the helper's output ends. Compared by identity. */
	@SuppressWarnings("StringOperationCanBeSimplified")
	private static final String END = new String("end");

	/** While nothing on screen shows the song, an answer from the helper is reused this long (the Spotify Web poller's quiet pace). */
	static final long QUIET_POLL_NS = SpotifyPace.QUIET_NS;
	/**
	 * After an ask that saw a player still saying Playing on a report it wrote less than {@link #JUST_WRITTEN_MS} before, the
	 * next ask comes this soon also while nobody looks. Such a report is taken for where the song paused when the next ask
	 * finds it Paused (see sessions): asked 15 s later, that would be any pause in those 15 s, and a song start or a seek
	 * just seen would send the lyrics back there. A second later it is a pause the player wrote just before it said so.
	 */
	private static final long RECHECK_NS = JUST_WRITTEN_MS * 1_000_000;

	/** Asks the helper one question; tests swap in a stand-in. */
	interface Requester {
		JsonObject ask(String command) throws Exception;
	}

	/** How to start the helper; tests swap in a stand-in for Windows. */
	interface Launcher {
		List<String> command(Path script, Path coverDir);
	}

	private final Supplier<String> preferredPlayer;
	private final Path dir;
	private final Launcher launcher;
	private final long startTimeoutMs;
	/** How long a question waits for its answer; tests shorten it for questions a stand-in helper never answers. */
	volatile long replyTimeoutMs;
	/**
	 * How long a poll or a control waits for a helper that is starting. The start itself goes on in the background for as
	 * long as it may take, so a slow one holds up no control and no other poll (they all run on the tracker's one thread).
	 * The game waits {@link #START_WAIT_MS}; tests that check how a start ends wait for all of it.
	 */
	volatile long startWaitMs = Long.MAX_VALUE;
	private final BooleanSupplier looking;
	/** "No update time" for a count start: a steady-clock value can be zero or below, so 0 cannot mean none. */
	static final long NO_TIME = Long.MIN_VALUE;
	/** Pacing clock; tests swap it. */
	private final LongSupplier clock;
	/** The computer's wall clock in ms; tests swap it to move the clock. Only used to take a report's age. */
	LongSupplier wallMillis = System::currentTimeMillis;
	/** A clock that only runs forward, in ns; positions are counted on it, so a clock change cannot move them. */
	LongSupplier monoNanos = System::nanoTime;
	/** How long a followed player may say Changing or Opened and still count as the one playing: longer, it is idle, not between two songs. */
	static final long BETWEEN_GRACE_MS = 5_000;
	/** The followed player that is between two songs, and since when ({@link #monoNanos}); null when none is. */
	private @Nullable String betweenKey;
	private long betweenSinceNs;
	/** Opens the helper script inside the mod's jar (null when it isn't there); tests swap in a jar without it. */
	Supplier<@Nullable InputStream> bundledScript = () -> WindowsMediaSource.class.getResourceAsStream("/skylyrics/" + SCRIPT);
	private final Requester requester;
	private boolean wasLooking = true;
	/** Counts close() calls, so a poll in flight (which holds the lock close() must not wait for) can tell. */
	private volatile int closes;
	/** The last poll's answer, reused while nobody is looking; null when there is none worth reusing. */
	private volatile @Nullable Snapshot cached;
	private long cachedAt;
	/** How long {@link #cached} is reused while nobody looks: {@link #QUIET_POLL_NS}, or {@link #RECHECK_NS} (see there). */
	private long cachedFor = QUIET_POLL_NS;
	/** Whether the last ask saw a player still saying Playing on a report it had just written (see {@link #RECHECK_NS}). */
	private boolean sawJustWritten;
	/** What the helper last answered a poll with since the reader was last closed, and the polls that failed since. */
	private volatile @Nullable Snapshot lastRead;
	private int failedSinceRead;
	/** Set while polls answer with {@link #lastRead} because the helper is being started again: what the Status line says. */
	private volatile @Nullable Throwable restarting;

	private volatile @Nullable Process process;
	/** Guards handing a started helper over against close(), which must not wait for a poll in flight. */
	private final Object startLock = new Object();
	/** The helper being started in the background (see {@link #ensureStarted}); null when none is. */
	private volatile @Nullable Start starting;
	private volatile @Nullable Writer input;
	private BlockingQueue<String> replies = new LinkedBlockingQueue<>();
	private long seq;
	private int missed;
	private long retryAt;
	/** Starts that failed since a helper last answered, and the message last logged for them (so a stuck PC logs once). */
	private int failuresInARow;
	private String loggedStartError = "";
	private long startedAt;
	/** Whether the running helper has answered any question yet. */
	private boolean answered;
	/** Helpers in a row that said they were ready and then never answered. */
	private int silentInARow;
	/** Whether a helper has been ready yet this session. */
	private boolean everReady;
	private String startError = "";
	/** The followed player: {@link Session#key()} for choosing, the rest for the controls. */
	private @Nullable String current;
	private @Nullable Session currentSession;
	/** What the last poll said about each player, to tell a player that just started playing from one that has been. */
	private Map<String, Seen> seen = new HashMap<>();
	private String currentDisplayName = "";

	/** @param dir where the helper script and the covers it saves go */
	public WindowsMediaSource(Supplier<String> preferredPlayer, Path dir) {
		this(preferredPlayer, dir, () -> true);
	}

	/** @param looking whether anything on screen shows the song; when not, the helper is asked far less often */
	public WindowsMediaSource(Supplier<String> preferredPlayer, Path dir, BooleanSupplier looking) {
		this(preferredPlayer, dir, WindowsMediaSource::powershell, START_TIMEOUT_MS, REPLY_TIMEOUT_MS, looking, System::nanoTime, null);
		startWaitMs = START_WAIT_MS;
	}

	/** Tests use a stand-in launcher, and longer timeouts for slow test machines. */
	WindowsMediaSource(Supplier<String> preferredPlayer, Path dir, Launcher launcher, long startTimeoutMs, long replyTimeoutMs) {
		this(preferredPlayer, dir, launcher, startTimeoutMs, replyTimeoutMs, () -> true, System::nanoTime, null);
	}

	/** @param requester how the helper is asked; null means the real helper */
	WindowsMediaSource(Supplier<String> preferredPlayer, Path dir, Launcher launcher, long startTimeoutMs, long replyTimeoutMs,
			BooleanSupplier looking, LongSupplier clock, @Nullable Requester requester) {
		this.looking = looking;
		this.clock = clock;
		this.requester = requester != null ? requester : this::request;
		this.preferredPlayer = preferredPlayer;
		this.dir = dir;
		this.launcher = launcher;
		this.startTimeoutMs = startTimeoutMs;
		this.replyTimeoutMs = replyTimeoutMs;
	}

	/**
	 * One player as the helper reports it.
	 *
	 * @param index its place in the helper's list; browsers give every tab the same {@code id}, so this tells them apart
	 * @param between the player says Changing or Opened: it is between two songs, not paused
	 */
	record Session(int index, String id, Track track, long positionMs, boolean playing, double rate, boolean between) {
		Session(int index, String id, Track track, long positionMs, boolean playing, double rate) {
			this(index, id, track, positionMs, playing, rate, false);
		}

		String key() {
			return id + "#" + index;
		}
	}

	@Override
	public synchronized Snapshot poll() throws Exception {
		boolean lookingNow = looking.getAsBoolean();
		boolean returned = lookingNow && !wasLooking; // the song may have changed while nobody looked: ask at once
		wasLooking = lookingNow;
		Snapshot reuse = cached;
		long since = clock.getAsLong() - cachedAt;
		// The snapshot carries the moment it was read, so the tracker's clock keeps counting from there
		if (reuse != null && !lookingNow && !returned && since < cachedFor) {
			return reuse;
		}
		boolean early = reuse != null && !lookingNow && !returned && since < QUIET_POLL_NS; // asked again soon (see cachedFor)
		cached = null; // a failed ask must not leave an old answer to reuse
		restarting = null;
		int generation = closes;
		Snapshot fresh;
		try {
			fresh = ask();
		} catch (SpotifyWebSource.NotSetUp starting) {
			// The helper is being started again after it stopped or got stuck. The tracker has kept the song through the polls
			// that failed until then; one more would make it let the song go, and announce it (and load its lyrics) again once
			// the new helper answers. So until then the last reading stands, and the Status line says the reader is starting.
			// Not after more failed polls than the tracker keeps a song through: a song it has let go of is not brought back.
			// A start that fails (its own time limit) is a failed poll like any other.
			Snapshot last = lastRead;
			if (last == null || generation != closes || failedSinceRead > SONG_HELD_POLLS) {
				failedSinceRead++;
				throw starting;
			}
			restarting = starting;
			return last;
		} catch (Exception | Error e) { // an Error too (no thread to start the helper on): the tracker counts every failed poll
			failedSinceRead++;
			throw e;
		}
		failedSinceRead = 0;
		if (generation == closes) { // a close() during the ask means this answer is from before it: use it once, don't keep it
			cached = fresh;
			cachedAt = clock.getAsLong();
			// Once in a row: a player that writes its timeline all the time is not asked every second while nobody looks
			cachedFor = sawJustWritten && !early ? RECHECK_NS : QUIET_POLL_NS;
			lastRead = fresh;
		}
		return fresh;
	}

	/** Whether the followed player {@code follow} is between two songs and still within {@link #BETWEEN_GRACE_MS} of saying so. */
	private boolean betweenSongs(List<Session> sessions, @Nullable String follow) {
		Session followed = follow == null ? null : sessions.stream().filter(s -> s.key().equals(follow)).findFirst().orElse(null);
		if (followed == null || !followed.between()) {
			betweenKey = null;
			return false;
		}
		long now = monoNanos.getAsLong();
		if (!follow.equals(betweenKey)) {
			betweenKey = follow;
			betweenSinceNs = now;
		}
		return now - betweenSinceNs < BETWEEN_GRACE_MS * 1_000_000L;
	}

	/** While the helper is being started again and polls answer with the last reading: that the reader is starting. */
	@Override
	public @Nullable Throwable failing() {
		return restarting;
	}

	private Snapshot ask() throws Exception {
		Map<String, Seen> next = new HashMap<>();
		List<Session> sessions = sessions(requester.ask("poll"), wallMillis.getAsLong(), monoNanos.getAsLong() / 1_000_000, seen, next);
		seen = next;
		sawJustWritten = next.values().stream().anyMatch(s -> s.playing() && s.justWritten());
		// A Spotify ad (a player with no song, see sessions) comes after the songs: it keeps Spotify followed (or picked), it
		// never beats a song that plays
		List<Session> candidates = new ArrayList<>(sessions.size());
		sessions.stream().filter(s -> !s.track().isNone()).forEach(candidates::add);
		sessions.stream().filter(s -> s.track().isNone()).forEach(candidates::add);
		// A followed player between two songs (Changing, Opened) still counts as the one playing: taken for paused, another player
		// that plays would be followed instead, and kept after the song starts
		String follow = followKey(sessions, current);
		boolean holdFollow = betweenSongs(sessions, follow);
		Session chosen = PlayerPicker.choose(candidates, Session::key, s -> s.track().player(),
				s -> s.playing() || holdFollow && s.key().equals(follow), preferredPlayer.get(), follow);
		currentSession = chosen;
		if (chosen == null) {
			current = null;
			return Snapshot.NOTHING;
		}
		current = chosen.key();
		currentDisplayName = prettyName(chosen.track().player());
		if (chosen.track().isNone()) {
			return Snapshot.NOTHING; // an ad: no song to show, but the buttons reach Spotify, which plays it
		}
		return new Snapshot(chosen.track(), chosen.positionMs(), chosen.playing(), System.nanoTime(), chosen.rate());
	}

	/**
	 * The key to keep following. When another player closes, the numbers after it shift and the followed player's
	 * exact key is gone; then it is the same app (preferably the one playing) that we still mean.
	 */
	static @Nullable String followKey(List<Session> sessions, @Nullable String current) {
		if (current == null) {
			return null;
		}
		for (Session s : sessions) {
			if (s.key().equals(current)) {
				return current;
			}
		}
		int hash = current.lastIndexOf('#');
		String id = hash < 0 ? current : current.substring(0, hash);
		Session same = null;
		for (Session s : sessions) {
			if (s.id().equals(id) && (same == null || s.playing() && !same.playing())) {
				same = s;
			}
		}
		return same == null ? current : same.key();
	}

	/**
	 * What a poll said about one player: its state and reported position, when we asked, and the time its
	 * position counts from (see {@link #countFrom}).
	 *
	 * @param baseMs        the position that count starts from: the reported one, or for a player that wrote no new position
	 *                      when it paused, where the count had got to then
	 * @param oldTimeline   the timeline is still the last song's (a song change Windows passed on before the player wrote the
	 *                      new song's timeline), so this song was given no length
	 * @param justWritten   this poll first saw this report, less than {@link #JUST_WRITTEN_MS} after the player wrote it
	 * @param titleLengthMs the length this title came with (its first one that is not the last song's), 0 for none yet
	 * @param nextSinceMs   when a poll first saw this length, if it is not the one this title came with ({@link #NO_TIME}
	 *                      when it is): the player may have written the next song's timeline before Windows passed on its title
	 */
	record Seen(String title, long lengthMs, boolean playing, long reportedMs, long polledMs, long countFromMs, long updatedRawMs, long baseMs,
			boolean oldTimeline, boolean justWritten, long titleLengthMs, long nextSinceMs) {

		/** Whether a new title on this timeline at {@code nowMs} is the song it was written for (see {@link #NEXT_TIMELINE_MS}). */
		boolean nextTimeline(long nowMs) {
			return nextSinceMs != NO_TIME && nowMs - nextSinceMs < NEXT_TIMELINE_MS;
		}

		/** Whether this is still the same song, so its count can go on. */
		boolean sameSong(String title, long lengthMs) {
			return this.title.equals(title) && this.lengthMs == lengthMs;
		}

		/** Whether nothing in the timeline moved since this poll: the same length, position and update time. */
		boolean sameTimeline(long lengthMs, long reportedMs, long updatedRawMs) {
			return this.lengthMs == lengthMs && this.reportedMs == reportedMs && this.updatedRawMs == updatedRawMs;
		}
	}

	/**
	 * The time a player's reported position counts from, to move it on while playing. Normally that is
	 * {@code updatedMs}, when the player wrote it. But an app can flip to Playing before it rewrites its update
	 * time: then {@code updatedMs} is from before the pause, and counting from it adds the whole pause on top of
	 * the old position. A report no newer than the poll that still saw it paused counts from now instead. A
	 * player that never says when (NO_TIME) counts from when we first saw this position, rather than
	 * standing still. A report that changed, or an update time newer than the one we count from, starts over.
	 */
	static long countFrom(boolean playing, long reportedMs, long updatedMs, long nowMs, @Nullable Seen prev) {
		if (!playing) {
			return updatedMs;
		}
		if (prev == null) {
			return updatedMs != NO_TIME ? updatedMs : nowMs;
		}
		if (!prev.playing()) {
			return updatedMs > prev.polledMs() ? updatedMs : nowMs;
		}
		if (reportedMs != prev.reportedMs() || updatedMs > prev.countFromMs()) {
			return updatedMs != NO_TIME ? updatedMs : nowMs;
		}
		return prev.countFromMs();
	}

	static List<Session> sessions(JsonObject reply, long nowMs) {
		return sessions(reply, nowMs, Map.of(), new HashMap<>());
	}

	/**
	 * The players in a poll answer, with their positions moved on to {@code nowMs}.
	 *
	 * @param before what the last poll said, by {@link Session#key()}
	 * @param after  filled with what this poll says, for the next
	 */
	static List<Session> sessions(JsonObject reply, long nowMs, Map<String, Seen> before, Map<String, Seen> after) {
		return sessions(reply, nowMs, nowMs, before, after);
	}

	/**
	 * As above, with the wall clock and a forward-only clock (both ms) told apart. Windows stamps a report in wall
	 * time, so its age is taken once, when it is first seen; from then on the position runs on {@code monoMs}, which
	 * a changed computer clock or a wake from sleep cannot move.
	 */
	static List<Session> sessions(JsonObject reply, long wallMs, long monoMs, Map<String, Seen> before, Map<String, Seen> after) {
		long nowMs = monoMs;
		List<Session> out = new ArrayList<>();
		JsonElement list = reply.get("sessions");
		if (list == null || !list.isJsonArray()) {
			return out;
		}
		for (JsonElement e : list.getAsJsonArray()) {
			if (!e.isJsonObject()) {
				continue;
			}
			JsonObject o = e.getAsJsonObject();
			String title = string(o, "title");
			if (title.isEmpty()) {
				continue;
			}
			String id = string(o, "id");
			boolean playing = "Playing".equalsIgnoreCase(string(o, "status"));
			boolean between = "Changing".equalsIgnoreCase(string(o, "status")) || "Opened".equalsIgnoreCase(string(o, "status"));
			long start = number(o, "startMs");
			long length = Math.max(0, number(o, "endMs") - start);
			double rate = rate(o);
			long reported = number(o, "positionMs") - start;
			long updated = number(o, "updatedMs");
			String key = id + "#" + (int) number(o, "index");
			Seen prev = before.get(key);
			// At a song change Windows can pass on the new title a moment before the player writes the new song's timeline.
			// A timeline nothing in which moved since the last song's is still that song's: its length is not this one's (the
			// lyrics would be looked up with it), so the song goes without one until the player writes its own. The other way
			// round, the player can write the next song's timeline before Windows passes on its title: a length other than the
			// one the last title came with, seen a moment before the new title, is that song's. A timeline merely written again
			// (a seek, a pause, a player that writes while playing) is still the last song's, and so is one just as long as it,
			// or one whose length changed long before: when unsure, the song goes without a length rather than with a wrong
			// one, which would never be looked up again
			boolean sameTitle = prev != null && prev.title().equals(title);
			boolean otherLength = sameTitle && length > 0 && prev.titleLengthMs() > 0 && length != prev.titleLengthMs();
			long nextSince = !otherLength ? NO_TIME : prev.nextSinceMs() != NO_TIME && prev.lengthMs() == length ? prev.nextSinceMs() : nowMs;
			boolean oldTimeline = prev != null && length > 0 && prev.sameTimeline(length, reported, updated)
					&& (prev.oldTimeline() || !sameTitle && !prev.nextTimeline(nowMs));
			long titleLength = oldTimeline ? 0 : sameTitle && prev.titleLengthMs() > 0 ? prev.titleLengthMs() : length;
			long shownLength = oldTimeline ? 0 : length;
			// Another song on the same player starts its own count
			Seen same = prev != null && prev.sameSong(title, length) ? prev : null;
			boolean sameReport = same != null && same.reportedMs() == reported && same.updatedRawMs() == updated;
			long from;
			long base = reported;
			boolean justWritten = false;
			if (sameReport && playing && same.playing()) {
				from = same.countFromMs(); // the same report as last time: keep counting, whatever the wall clock did
				base = same.baseMs();
			} else if (sameReport) {
				// A player that writes no new position on a pause or a resume (one that never says when, or one that keeps the
				// timeline it wrote when the song began) still says what it wrote last: the song stopped, and goes on, where
				// our count got to. But a report the player wrote just before the poll before this one, still saying Playing,
				// is where it paused: some players write that a moment before they say Paused (poll() asks again a second after
				// such a report also while nobody looks, so a song start or a seek just seen is not taken for a pause later)
				boolean pausedThere = !playing && same.playing() && same.justWritten();
				base = playing || !same.playing() || pausedThere ? same.baseMs()
						: position(same.baseMs(), same.countFromMs(), true, shownLength, nowMs, rate);
				from = playing ? nowMs : NO_TIME;
			} else {
				// A first sight of this report: its age on the wall clock, once, then on the steady clock
				long age = updated > 0 ? Math.max(0, wallMs - updated) : 0;
				justWritten = updated > 0 && age < JUST_WRITTEN_MS;
				if (length > 0) {
					age = Math.min(age, length);
				}
				from = countFrom(playing, reported, updated > 0 ? monoMs - age : NO_TIME, nowMs, same);
			}
			if (oldTimeline && !sameTitle && position(base, from, playing, 0, nowMs, rate) > OWN_START_MS) {
				// The new title came on the last song's timeline, whose position is the last song's too: this song starts from
				// the top now and counts on from there until the player writes its own. A count only a moment along may be this
				// song's own timeline, written a poll before its title and as long as the last song: that one stays. Nor is the
				// report where this song pauses, however fresh
				base = 0;
				from = playing ? nowMs : NO_TIME;
				justWritten = false;
			}
			after.put(key, new Seen(title, length, playing, reported, nowMs, from, updated, base, oldTimeline, justWritten, titleLength,
					nextSince));
			long position = position(base, from, playing, shownLength, nowMs, rate);
			String artist = string(o, "artist");
			String album = string(o, "album");
			String player = playerKey(id);
			Track sent = new Track(title, artist, album, shownLength, coverUrl(string(o, "cover")), player);
			Track read = fromFileName(sent);
			Track track = spotifyAd(player, title, artist, album) ? new Track("", "", "", 0, "", player)
					: SongNames080.note(sent, SongNames090.note(Readers090.windowsFile(sent), TitleCleaner.clean(read)));
			out.add(new Session((int) number(o, "index"), id, track, position, playing, rate, between));
		}
		return out;
	}

	/** The titles of Spotify's ads in Windows' media controls: "Advertisement", or the app's own name for its own ads. */
	private static final Pattern SPOTIFY_AD_TITLE = Pattern.compile("(?i)advertisement|spotify|spotify\\s*[-\u2013\u2014]\\s*advertisement");
	/** "Advertisement" where the artist goes ("Advertisement • 2 of 3"), with the advertiser's name as the title. */
	private static final Pattern SPOTIFY_AD_ARTIST = Pattern.compile("(?i)advertisement\\b.*");

	/**
	 * Whether the Spotify app plays an ad. Windows' media controls carry no song address (the Linux reader goes by Spotify's
	 * "/com/spotify/ad/" track id, the Mac one by its "spotify:ad:" address), so it goes by what an ad says: no album, which
	 * every Spotify song has, and "Advertisement" or "Spotify" as the title, or "Advertisement" where the artist goes. Shown as
	 * a song, an ad got a lyrics lookup and a place in Recently heard.
	 */
	static boolean spotifyAd(String player, String title, String artist, String album) {
		return player.equals("spotify") && album.isEmpty()
				&& (SPOTIFY_AD_TITLE.matcher(title).matches() || SPOTIFY_AD_ARTIST.matcher(artist).matches());
	}

	/** The ending of a sound or video file's name ("Song.flac"). */
	private static final Pattern MEDIA_ENDING = Pattern.compile("(?i)\\.(mp3|flac|ogg|oga|opus|m4a|m4b|aac|alac|wav|wave|wma|ape|wv|mpc|spx|tta"
			+ "|aif|aiff|aifc|dsf|dff|ac3|dts|mka|mkv|mp4|m4v|webm|mov|avi|wmv|flv|mpg|mpeg|ts|3gp)$");
	/** "Band - Song" in a file name: every dash the title cleaner splits a title at (hyphen U+2010, minus sign…). */
	private static final Pattern FILE_DASH = TitleCleaner.SPACED_DASH;
	/** "07" in "07 - Song.mp3": a track number, not a band. */
	private static final Pattern TRACK_NUMBER = Pattern.compile("\\d{1,3}");

	/**
	 * A song named after its file. A file with no title tag gets its file name as the title ("Band - Song.mp3": VLC's media
	 * controls plugin sends VLC's title, which is then the file name), and with no artist tag no artist. Shown so it had
	 * ".mp3" in it, and looked up so it never got lyrics; now the ending goes, and with no artist "Band - Song" is "Song" by
	 * "Band", as the Linux reader does for mpv and VLC. Only a title that ends like a file is taken for one.
	 */
	static Track fromFileName(Track track) {
		var ending = MEDIA_ENDING.matcher(track.title());
		if (!ending.find()) {
			return track;
		}
		String title = track.title().substring(0, ending.start()).strip();
		if (title.isEmpty()) {
			return track;
		}
		String artist = track.artist();
		String[] parts = FILE_DASH.split(title, 2);
		if (artist.isEmpty() && parts.length == 2 && !parts[0].isBlank() && !parts[1].isBlank()) {
			title = parts[1].strip();
			if (!TRACK_NUMBER.matcher(parts[0].strip()).matches()) {
				artist = parts[0].strip();
			}
		}
		return new Track(title, artist, track.album(), track.lengthMs(), track.artUrl(), track.player(), track.uri());
	}

	/**
	 * Players only report their position now and then (on play, pause, seek), together with when they did.
	 * While playing, the song has moved on since.
	 */
	static long position(long positionMs, long updatedMs, boolean playing, long lengthMs, long nowMs) {
		return position(positionMs, updatedMs, playing, lengthMs, nowMs, 1.0);
	}

	/** As above, for a player running at {@code rate} (1.5 = song time passes 1.5 times faster than the clock). */
	static long position(long positionMs, long updatedMs, boolean playing, long lengthMs, long nowMs, double rate) {
		long pos = positionMs;
		if (playing && updatedMs != NO_TIME && nowMs > updatedMs) {
			pos += (long) ((nowMs - updatedMs) * saneRate(rate));
		}
		if (lengthMs > 0) {
			pos = Math.min(pos, lengthMs);
		}
		return Math.max(0, pos);
	}

	/** Speeds that make no sense (zero, negative, over 4x, not a number) count as normal speed. */
	static double saneRate(double rate) {
		return rate > 0 && rate <= 4 ? rate : 1.0;
	}

	private static double rate(JsonObject o) {
		JsonElement e = o.get("rate");
		try {
			return e == null || !e.isJsonPrimitive() ? 1.0 : saneRate(e.getAsDouble());
		} catch (NumberFormatException ex) {
			return 1.0;
		}
	}

	private static String coverUrl(String file) {
		if (file.isEmpty()) {
			return "";
		}
		try {
			return Path.of(file).toUri().toString();
		} catch (RuntimeException e) {
			return "";
		}
	}

	/** A short player name from a Windows app id like "Spotify.exe", "MSEdge" or "Microsoft.ZuneMusic_8wekyb3d8bbwe!Microsoft.ZuneMusic". */
	static String playerKey(String id) {
		String a = id.toLowerCase(Locale.ROOT);
		if (a.contains("spotify")) return "spotify";
		if (a.contains("msedge") || a.contains("microsoftedge")) return "edge";
		if (a.contains("chrome")) return "chrome";
		if (a.contains("firefox") || HASH_ID.matcher(id).matches()) return "firefox";
		if (a.contains("zunemusic")) return "media player";
		if (a.contains("applemusic")) return "apple music";
		// Ids that make no name of their own: a packaged app's "…!App", a store id, an exe name with its build in it
		if (a.contains("appletv")) return "apple tv";
		if (a.contains("zunevideo")) return "movies & tv";
		if (a.contains("windows.mediaplayer")) return "wmp"; // the old Windows Media Player, not the Media Player choice (the new app)
		if (a.contains("amazonmusic") || a.contains("amazon music")) return "amazon music";
		if (a.contains("youtube-music") || a.contains("youtube music") || a.contains("youtubemusic")) return "youtube music";
		for (String name : List.of("brave", "opera", "vivaldi", "vlc", "tidal", "deezer", "foobar2000", "musicbee", "aimp",
				"mpc-hc", "mpc-be", "potplayer", "mediamonkey")) {
			if (a.contains(name)) {
				return name;
			}
		}
		String name = a.substring(a.indexOf('!') + 1); // packaged apps: "Publisher.App_hash!App"
		name = name.substring(name.lastIndexOf('\\') + 1);
		return name.endsWith(".exe") ? name.substring(0, name.length() - 4) : name;
	}

	/**
	 * The player's name as the Music tab shows it. The key is in small letters, so a player not named here shows with only
	 * its first letter raised ("Someplayer"): fine for most, wrong for a name with its own capitals, so those are listed.
	 */
	static String prettyName(String player) {
		return switch (player) {
			case "spotify" -> "Spotify";
			case "edge" -> "Edge";
			case "chrome" -> "Chrome";
			case "firefox" -> "Firefox";
			case "media player" -> "Media Player";
			case "apple music" -> "Apple Music";
			case "vlc" -> "VLC";
			case "tidal" -> "TIDAL";
			case "musicbee" -> "MusicBee";
			case "aimp" -> "AIMP";
			case "itunes" -> "iTunes";
			case "foobar2000" -> "foobar2000";
			case "apple tv" -> "Apple TV";
			case "movies & tv" -> "Movies & TV";
			case "wmp" -> "Windows Media Player";
			case "amazon music" -> "Amazon Music";
			case "youtube music" -> "YouTube Music";
			case "mpc-hc" -> "MPC-HC";
			case "mpc-be" -> "MPC-BE";
			case "potplayer" -> "PotPlayer";
			case "mediamonkey" -> "MediaMonkey";
			case "mpv" -> "mpv";
			case "" -> "";
			default -> Character.toUpperCase(player.charAt(0)) + player.substring(1);
		};
	}

	private JsonObject request(String command) throws IOException, InterruptedException {
		ensureStarted();
		long id = ++seq;
		BlockingQueue<String> queue = replies;
		Writer w = input;
		try {
			if (w == null) {
				throw new IOException("closed");
			}
			w.write(id + " " + command + "\n");
			w.flush();
		} catch (IOException e) {
			stop();
			backOffIfEarly();
			throw new IOException(Tr.t("The Windows music reader stopped"));
		}
		long deadline = System.nanoTime() + replyTimeoutMs * 1_000_000;
		while (true) {
			long left = deadline - System.nanoTime();
			String line = left > 0 ? queue.poll(left, TimeUnit.NANOSECONDS) : null;
			if (line == END) {
				stop();
				backOffIfEarly();
				throw new IOException(Tr.t("The Windows music reader stopped"));
			}
			if (line == null) {
				String late = Tr.t("Windows didn't say what's playing in time");
				if (++missed >= MAX_MISSED) {
					silentInARow = answered ? 0 : silentInARow + 1;
					stop(); // also clears missed
					if (silentInARow >= 2) {
						// A fresh one hung the same way: starting yet another at once would too, every 13 s for as long as the game runs
						startError = late;
						failuresInARow++;
						retryAt = System.nanoTime() + retryDelayNs(failuresInARow);
					}
				}
				throw new IOException(late);
			}
			JsonObject reply = parse(line);
			if (reply == null || number(reply, "seq") != id) {
				continue; // a late answer to an earlier question
			}
			missed = 0;
			answered = true;
			silentInARow = 0;
			JsonElement ok = reply.get("ok");
			if (ok != null && ok.isJsonPrimitive() && ok.getAsBoolean()) {
				failuresInARow = 0; // a helper that answers works: the next failure starts the waits over
				loggedStartError = "";
			}
			if (ok == null || !ok.isJsonPrimitive() || !ok.getAsBoolean()) {
				String error = helperError(reply);
				throw new IOException(error.isEmpty() ? Tr.t("The Windows music reader sent something unexpected") : error);
			}
			return reply;
		}
	}

	/**
	 * Makes sure a helper runs, starting one if needed. The start goes on on a thread of its own: this waits for it only
	 * {@link #startWaitMs}, then says the reader is starting. Everything here runs on the tracker's one thread, so a start
	 * waited out here (antivirus can hold the first PowerShell after boot for most of a minute) would hold up every poll and
	 * every play/pause, next and seek pressed meanwhile, and send those late.
	 */
	private void ensureStarted() throws IOException, InterruptedException {
		Process p = process;
		if (p != null && p.isAlive()) {
			return;
		}
		int generation = closes;
		Start s = starting; // only this thread (polls and controls hold the lock on this) begins one
		if (s == null) {
			boolean died = p != null;
			stop();
			if (died) {
				// It said what was wrong and exited (the script does that when Windows' media controls fail for good)
				backOffIfEarly();
			}
			if (System.nanoTime() < retryAt) {
				throw new IOException(startError);
			}
			s = new Start(startLimitMs(startTimeoutMs, everReady));
			synchronized (startLock) {
				if (closes != generation) {
					throw new IOException(Tr.t("The Windows music reader stopped")); // closed during this poll (the game is closing)
				}
				starting = s;
			}
			try {
				Thread t = new Thread(s, "SkyLyrics Windows media start");
				t.setDaemon(true);
				t.start();
			} catch (RuntimeException | Error e) {
				synchronized (startLock) { // no thread to run it (out of memory): the next poll tries a start of its own
					if (starting == s) {
						starting = null;
					}
				}
				throw e;
			}
		}
		Started ready;
		try {
			long waitMs = startWaitMs;
			ready = waitMs == Long.MAX_VALUE ? s.done.get() : s.done.get(waitMs, TimeUnit.MILLISECONDS);
		} catch (java.util.concurrent.TimeoutException e) {
			// Not a failing reader (no error toast): the tracker treats it like a source still being set up
			throw new SpotifyWebSource.NotSetUp(Tr.t("Starting %s…", "Windows PowerShell"));
		} catch (java.util.concurrent.ExecutionException e) {
			synchronized (startLock) {
				if (starting != s) {
					throw new IOException(Tr.t("The Windows music reader stopped")); // closed while it started: not a failed start
				}
				starting = null;
			}
			Throwable cause = e.getCause();
			if (cause instanceof Error error) {
				throw error;
			}
			startError = detail(cause);
			failuresInARow++;
			retryAt = System.nanoTime() + retryDelayNs(failuresInARow);
			// A PC that can never run PowerShell fails the same way every time: say it once (and again only when it changes)
			if (!startError.equals(loggedStartError)) {
				loggedStartError = startError;
				LOG.warn("Couldn't read Windows' media controls: {}", dev.beli.skylyrics.util.LogText.redact(startError, System.getProperty("user.home")));
			}
			throw new IOException(startError, cause);
		}
		synchronized (startLock) {
			if (starting != s) {
				throw new IOException(Tr.t("The Windows music reader stopped")); // close() took it and stopped it
			}
			starting = null;
			// Handed over under the lock, so a close() now either finds the start or the running helper, never neither
			replies = ready.replies();
			input = ready.input();
			process = ready.process();
			startedAt = ready.startedAt();
		}
		answered = false;
		everReady = true;
		LOG.info("Reading music from Windows' media controls");
	}

	/** A helper that has said it is ready, as its start hands it over. */
	private record Started(Process process, Writer input, BlockingQueue<String> replies, long startedAt) {
	}

	/** One helper start, on a thread of its own; close() can stop it before it is handed over. */
	private final class Start implements Runnable {
		final java.util.concurrent.CompletableFuture<Started> done = new java.util.concurrent.CompletableFuture<>();
		private final long limitMs;
		private volatile @Nullable Process process;
		private volatile @Nullable Writer input;
		private volatile boolean cancelled;

		Start(long limitMs) {
			this.limitMs = limitMs;
		}

		@Override
		public void run() {
			try {
				done.complete(launch(this, limitMs));
			} catch (Throwable e) {
				done.completeExceptionally(e);
			}
		}

		/** Records the helper as soon as it runs, so a cancel can stop it; says whether it is still wanted. */
		boolean began(Process p, Writer w) {
			process = p;
			input = w;
			return !cancelled;
		}

		/** Stops the helper this start launched, now or (in {@link #began}) as soon as it has one. Waits for it to end. */
		void cancel() {
			cancelled = true;
			Process p = process;
			if (p != null) {
				end(p, input);
			}
		}
	}

	/** How many helper starts failed since one last answered (for tests). */
	synchronized int failuresInARow() {
		return failuresInARow;
	}

	/** Lets the next poll start the helper without waiting out the back-off (for tests). */
	synchronized void retryNow() {
		retryAt = 0;
	}

	/** How long to wait for a helper to say it is ready: longer until one has managed it once. */
	static long startLimitMs(long normalMs, boolean everReady) {
		return everReady ? normalMs : Math.max(normalMs, FIRST_START_TIMEOUT_MS);
	}

	private static String detail(Throwable e) {
		return e.getMessage() == null || e.getMessage().isEmpty() ? e.toString() : e.getMessage();
	}

	/**
	 * What the helper's error says, in the player's language. The script sends a stable {@code code} (and the
	 * technical part as {@code detail}); anything else it says is shown as it is.
	 */
	static String helperError(JsonObject reply) {
		String detail = string(reply, "detail");
		return switch (string(reply, "code")) {
			case "unavailable" -> Tr.t("Windows' media controls aren't available (%s)", detail);
			case "stopped" -> Tr.t("Windows' media controls stopped answering (%s)", detail);
			case "no_web" -> Tr.t("Windows is missing a part the music reader needs (System.Web)");
			default -> string(reply, "error");
		};
	}

	private void backOffIfEarly() {
		if (shouldBackOff(false, startedAt, System.nanoTime())) {
			// Starting it again straight away would most likely end the same way
			startError = Tr.t("The Windows music reader keeps stopping (see windows-media.log)");
			failuresInARow++;
			retryAt = System.nanoTime() + retryDelayNs(failuresInARow);
		}
	}

	/** How long to wait before starting the helper again after this many failed starts in a row: 15 s, 30 s, 60 s, ... up to 5 minutes. */
	static long retryDelayNs(int failuresInARow) {
		int doublings = Math.max(0, Math.min(failuresInARow, 31) - 1);
		return Math.min(MAX_RETRY_NS, RETRY_NS << Math.min(doublings, 10));
	}

	/** A helper that is gone soon after it started would most likely stop again, so wait before starting another. */
	static boolean shouldBackOff(boolean alive, long startedAtNanos, long nowNanos) {
		return !alive && nowNanos - startedAtNanos < EARLY_EXIT_NS;
	}

	/** Writes the helper through a temp file of its own (two games may start at once) and moves it in, trying again when Windows briefly holds the file. */
	static void writeScript(Path script, byte[] bytes, dev.beli.skylyrics.util.SafeFile.Mover mover) throws IOException {
		Path tmp = Files.createTempFile(script.getParent(), script.getFileName() + ".", ".tmp");
		try {
			Files.write(tmp, bytes);
		} catch (IOException | RuntimeException e) {
			Files.deleteIfExists(tmp);
			throw e;
		}
		dev.beli.skylyrics.util.SafeFile.replace(tmp, script, mover, dev.beli.skylyrics.util.SafeFile.TRIES,
				dev.beli.skylyrics.util.SafeFile.PAUSE_MS);
	}

	/**
	 * The helper script as the mod's jar has it. A jar without it, or with it damaged, can only be mended by getting the
	 * mod again, so that is what the player is told; what Java said stays the cause, for the log.
	 */
	static byte[] scriptBytes(Supplier<@Nullable InputStream> jar) throws IOException {
		String again = Tr.t("The Windows music reader is missing from the mod. Download SkyLyrics again");
		InputStream in = jar.get();
		if (in == null) {
			throw new IOException(again, new java.io.FileNotFoundException(SCRIPT + " is not in the mod's jar"));
		}
		try (in) {
			return in.readAllBytes();
		} catch (IOException e) {
			throw new IOException(again, e);
		}
	}

	/**
	 * Prepares the script, starts the helper and waits up to {@code limitMs} for it to say it is ready. Runs on the start's
	 * own thread; a helper that doesn't get that far is stopped again.
	 */
	private Started launch(Start s, long limitMs) throws IOException, InterruptedException {
		Path covers = dir.resolve("covers");
		Path script = dir.resolve(SCRIPT);
		byte[] bytes = scriptBytes(bundledScript);
		try {
			Files.createDirectories(covers);
			deleteStaleCovers(covers); // left over from a game that has closed
			dev.beli.skylyrics.util.Leftovers.cleanTemps(dir, SCRIPT, System.currentTimeMillis()); // a killed game's script temp
			// Rewriting an unchanged file can collide with an antivirus scanning it
			if (!Files.isRegularFile(script) || !Arrays.equals(Files.readAllBytes(script), bytes)) {
				writeScript(script, bytes, Files::move);
			}
		} catch (IOException e) {
			throw new IOException(Tr.t("Couldn't prepare the Windows music reader (%s)", detail(e)), e);
		}

		ProcessBuilder builder = new ProcessBuilder(launcher.command(script, covers));
		builder.redirectError(dir.resolve("windows-media.log").toFile());
		// A game started from PowerShell 7 hands down its module path, which confuses Windows PowerShell 5.1
		builder.environment().remove("PSModulePath");
		Process p;
		try {
			p = builder.start();
		} catch (IOException e) {
			throw new IOException(Tr.t("Couldn't start the Windows music reader. Check that Windows PowerShell is installed, then reopen the game. (%s)", e.getMessage()), e);
		}
		Writer w = new BufferedWriter(new OutputStreamWriter(p.getOutputStream(), StandardCharsets.UTF_8));
		try {
			if (!s.began(p, w)) {
				throw new IOException(Tr.t("The Windows music reader stopped")); // closed while it was being started
			}
			BlockingQueue<String> queue = new LinkedBlockingQueue<>();
			Thread reader = new Thread(() -> read(p, queue), "SkyLyrics Windows media");
			reader.setDaemon(true);
			reader.start();
			long startedAt = System.nanoTime();

			String first = queue.poll(limitMs, TimeUnit.MILLISECONDS);
			JsonObject hello = first == null || first == END ? null : parse(first);
			if (hello == null || !hello.has("ready") || !hello.get("ready").getAsBoolean()) {
				String error = hello == null ? "" : helperError(hello);
				throw new IOException(!error.isEmpty() ? error
						: first == null ? Tr.t("The Windows music reader took too long to start. Reopen the game and give it a moment.")
						: Tr.t("The Windows music reader stopped right away. Check that Windows PowerShell is installed, then reopen the game.")
								+ lastLogLine(dir.resolve("windows-media.log")));
			}
			return new Started(p, w, queue, startedAt);
		} catch (IOException | RuntimeException | InterruptedException e) {
			end(p, w);
			throw e;
		}
	}

	/**
	 * What the helper's own log says last, as " (that line)", or "" when there is none. The helper's error output goes to
	 * windows-media.log, which is started empty for every helper run, so this is what this run said (PowerShell's own message
	 * when, say, Constrained Language Mode or AppLocker stops the script).
	 */
	static String lastLogLine(Path log) {
		try {
			if (!Files.isRegularFile(log) || Files.size(log) > 1_000_000) {
				return "";
			}
			// Some Windows setups write it as UTF-16: dropping the zero bytes leaves the ASCII text readable
			String text = new String(Files.readAllBytes(log), StandardCharsets.UTF_8).replace("\0", "").replace("\uFEFF", "");
			String last = "";
			for (String line : text.split("\\R")) {
				if (!line.isBlank()) {
					last = line.strip();
				}
			}
			return last.isEmpty() ? "" : " (" + (last.length() > 200 ? last.substring(0, 200) + "…" : last) + ")";
		} catch (IOException | RuntimeException e) {
			return "";
		}
	}

	private static void read(Process p, BlockingQueue<String> queue) {
		try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
			for (String line; (line = r.readLine()) != null; ) {
				line = line.strip();
				if (line.startsWith("﻿")) {
					line = line.substring(1);
				}
				if (line.startsWith("{")) {
					queue.offer(line); // anything else is PowerShell talking to itself
				}
			}
		} catch (IOException e) {
			// Closed because the helper stopped
		}
		queue.offer(END);
	}

	/** Ends the helper and waits for it, so its log file is let go of (Windows can't delete open files). */
	private void stop() {
		Process p = process;
		Writer w = input;
		process = null;
		input = null;
		missed = 0; // a new helper must not inherit the old one's unanswered questions
		if (p != null) {
			end(p, w);
		}
	}

	/** Ends a helper and waits for it to be gone. */
	private static void end(Process p, @Nullable Writer w) {
		try {
			if (w != null) {
				w.close(); // the script ends by itself when its input closes
			}
		} catch (IOException e) {
			// Already gone
		}
		try {
			if (!p.waitFor(500, TimeUnit.MILLISECONDS)) {
				p.destroyForcibly();
				p.waitFor(2, TimeUnit.SECONDS);
			}
		} catch (InterruptedException e) {
			p.destroyForcibly();
			Thread.currentThread().interrupt();
		}
	}

	private static final java.util.regex.Pattern COVER_NAME = java.util.regex.Pattern.compile("cover-(\\d+)-(?:[0-9a-f]{8}-)?\\d+\\.img");
	private static final long STRANGE_FILE_AGE_MS = 24L * 60 * 60 * 1000;

	/**
	 * Whether a file in the covers folder is left over and can go. The helper names its covers {@code cover-<its process id>-<random part of its start>-n.img},
	 * so one whose helper still runs belongs to another game sharing this folder. Windows reuses process ids fast, so a process
	 * with that id only counts when it is a PowerShell: {@code commandOf} gives the process's program path, null when no such
	 * process runs, and "" when it runs but its program is unknown (then the cover stays until it is a day old). Any other file goes
	 * once it is a day old.
	 */
	static boolean staleCover(String name, java.util.function.LongFunction<String> commandOf, long ageMs) {
		var m = COVER_NAME.matcher(name);
		if (m.matches()) {
			try {
				String command = commandOf.apply(Long.parseLong(m.group(1)));
				if (command == null) {
					return true;
				}
				if (command.isEmpty()) {
					return ageMs > STRANGE_FILE_AGE_MS;
				}
				String lower = command.toLowerCase(Locale.ROOT);
				return !(lower.endsWith("powershell.exe") || lower.endsWith("pwsh.exe"));
			} catch (NumberFormatException e) {
				return ageMs > STRANGE_FILE_AGE_MS;
			}
		}
		return ageMs > STRANGE_FILE_AGE_MS;
	}

	private static String commandOf(long pid) {
		return ProcessHandle.of(pid).map(h -> h.info().command().orElse("")).orElse(null);
	}

	/** Removes the covers a helper that is gone left behind; never another running game's. */
	private static void deleteStaleCovers(Path dir) {
		try (Stream<Path> files = Files.list(dir)) {
			long now = System.currentTimeMillis();
			files.forEach(f -> {
				try {
					long age = now - Files.getLastModifiedTime(f).toMillis();
					if (staleCover(f.getFileName().toString(), WindowsMediaSource::commandOf, age)) {
						Files.deleteIfExists(f);
					}
				} catch (IOException e) {
					// Still open somewhere; it'll go next time
				}
			});
		} catch (IOException e) {
			LOG.debug("Couldn't tidy up old covers: {}", dev.beli.skylyrics.util.LogText.of(e));
		}
	}

	/**
	 * Windows PowerShell 5.1 comes with every Windows 10 and 11. The script is read in and run as a command
	 * rather than with -File: school and work PCs often only allow signed script files, and -File also trips
	 * over folder names with [brackets], which modpacks like.
	 */
	static List<String> powershell(Path script, Path coverDir) {
		String exe = "powershell.exe";
		String root = System.getenv("SystemRoot");
		if (root != null) {
			Path full = Path.of(root, "System32", "WindowsPowerShell", "v1.0", "powershell.exe");
			if (Files.isRegularFile(full)) {
				exe = full.toString();
			}
		}
		return command(exe, script, coverDir);
	}

	static List<String> command(String exe, Path script, Path coverDir) {
		// Dot-sourced: with "&" the script's own variables and $script: would be two different scopes
		String run = ". ([scriptblock]::Create([IO.File]::ReadAllText(" + quote(script) + "))) -CoverDir " + quote(coverDir);
		return List.of(exe, "-NoLogo", "-NoProfile", "-NonInteractive", "-Command", run);
	}

	/**
	 * A PowerShell string literal: single quotes, with any quote inside doubled. PowerShell also ends a single-quoted
	 * string at the curly quotes ‘ ’ ‚ ‛, so a folder like "Beli’s Pack" would stop the helper from starting.
	 */
	static String quote(Path path) {
		StringBuilder out = new StringBuilder("'");
		for (char c : path.toString().toCharArray()) {
			out.append(c);
			if (c == '\'' || c == '‘' || c == '’' || c == '‚' || c == '‛') {
				out.append(c);
			}
		}
		return out.append('\'').toString();
	}

	private synchronized void control(String command) {
		Session s = currentSession;
		if (s == null) {
			return;
		}
		cached = null; // the player is about to change: the next poll must ask
		try {
			request(command + " " + s.index() + " " + s.id());
		} catch (Exception e) {
			LOG.debug("Player control failed: {}", dev.beli.skylyrics.util.LogText.of(e));
		}
	}

	@Override
	public void playPause() {
		control("toggle");
	}

	@Override
	public void next() {
		control("next");
	}

	@Override
	public void previous() {
		control("prev");
	}

	@Override
	public void seek(long positionMs) {
		control("seek " + Math.max(0, positionMs));
	}

	@Override
	public String displayName() {
		return currentDisplayName;
	}

	/** Spotify Web is followed for now: the helper stops instead of running idle for the rest of the game. */
	@Override
	public void standBy() {
		close();
	}

	/** Stops the helper; the next poll starts it again straight away. Safe from any thread. */
	@Override
	public void close() {
		closes++;
		cached = null;
		lastRead = null; // a song from before the demo or Spotify Web is not brought back while the helper starts again
		Start s;
		synchronized (startLock) {
			s = starting;
			starting = null;
		}
		if (s != null) {
			s.cancel(); // a helper still starting would otherwise run on, unused, until the game closes
		}
		stop();
		retryAt = 0;
	}

	private static @Nullable JsonObject parse(String line) {
		try {
			JsonElement e = JsonParser.parseString(line);
			return e.isJsonObject() ? e.getAsJsonObject() : null;
		} catch (RuntimeException e) {
			return null;
		}
	}

	private static String string(JsonObject o, String key) {
		JsonElement e = o.get(key);
		return e == null || !e.isJsonPrimitive() ? "" : e.getAsString().strip();
	}

	private static long number(JsonObject o, String key) {
		JsonElement e = o.get(key);
		try {
			return e == null || !e.isJsonPrimitive() ? 0 : e.getAsLong();
		} catch (NumberFormatException ex) {
			return 0;
		}
	}
}
