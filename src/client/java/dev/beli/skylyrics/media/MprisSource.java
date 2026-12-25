package dev.beli.skylyrics.media;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

import dev.beli.skylyrics.Tr;
import org.freedesktop.dbus.DBusPath;
import org.freedesktop.dbus.annotations.DBusInterfaceName;
import org.freedesktop.dbus.connections.impl.DBusConnection;
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder;
import org.freedesktop.dbus.interfaces.DBus;
import org.freedesktop.dbus.interfaces.DBusInterface;
import org.freedesktop.dbus.interfaces.Properties;
import org.freedesktop.dbus.types.Variant;
import org.jspecify.annotations.Nullable;

/**
 * Reads the playing song from any Linux music player over MPRIS (D-Bus).
 * Spotify, browsers (YouTube, SoundCloud…), mpv, VLC, Rhythmbox, Strawberry and most others support it.
 */
public final class MprisSource implements MediaSource {
	private static final String PREFIX = "org.mpris.MediaPlayer2.";
	private static final String PATH = "/org/mpris/MediaPlayer2";
	private static final String PLAYER_IFACE = "org.mpris.MediaPlayer2.Player";
	private static final String APP_IFACE = "org.mpris.MediaPlayer2";

	@DBusInterfaceName(PLAYER_IFACE)
	public interface Player extends DBusInterface {
		void PlayPause();

		void Next();

		void Previous();

		void SetPosition(DBusPath trackId, long positionUs);

		void Seek(long offsetUs);

		void OpenUri(String uri);
	}

	private final Supplier<String> preferredPlayer;
	private @Nullable DBusConnection connection;
	private @Nullable String current;
	private @Nullable String currentTrackId;
	/** Where the chosen player was at the last poll, for a player that can only seek relative to now. */
	private volatile long lastPositionMs;
	private volatile long lastPositionAtNs;
	private volatile boolean lastPlaying;
	private volatile double lastRate = 1.0;
	private String currentDisplayName = "";
	/** What the followed player said it can do at the last poll (CanSeek...), null when none is followed. Read by the card. */
	private volatile @Nullable Reading followed;

	/** Where the players' state comes from; replaced in tests. */
	interface Reader {
		/** The bus names currently on the bus. */
		List<String> names() throws Exception;

		/** One player's state, or null when it has nothing to show. Throws when it can't be read. */
		@Nullable Reading read(String busName) throws Exception;

		/** One player's org.mpris.MediaPlayer2 properties (Identity, DesktopEntry...): what app it is. */
		default Map<String, Variant<?>> appProperties(String busName) throws Exception {
			return Map.of();
		}
	}

	private final Reader reader;
	private final BooleanSupplier flatpak;
	/** How many polls in a row saw no MPRIS player at all. */
	private int noPlayerPolls;
	/** How many polls in a row with no player at all mean the Flatpak sandbox hides them. */
	static final int HIDDEN_POLLS = 3;

	public MprisSource(Supplier<String> preferredPlayer) {
		this.preferredPlayer = preferredPlayer;
		this.flatpak = () -> hidesPlayers(System.getenv(), flatpakInfo());
		this.reader = new Reader() {
			@Override
			public List<String> names() throws Exception {
				return List.of(connection().getRemoteObject("org.freedesktop.DBus", "/org/freedesktop/DBus", DBus.class).ListNames());
			}

			@Override
			public @Nullable Reading read(String busName) throws Exception {
				return MprisSource.read(connection(), busName);
			}

			@Override
			public Map<String, Variant<?>> appProperties(String busName) throws Exception {
				return connection().getRemoteObject(busName, PATH, Properties.class).GetAll(APP_IFACE);
			}
		};
	}

	//? if neoforge {
	/*// For the test hook's "dbus": loads the bundled library, opens the session bus as the music reader does and asks it once
	public static String selfCheck() throws Exception {
		MprisSource source = new MprisSource(() -> "");
		try {
			int names = source.reader.names().size();
			return names + " names on the session bus, library " + DBusConnection.class.getModule().getName();
		} finally {
			source.close();
		}
	}

	*///?}
	MprisSource(Supplier<String> preferredPlayer, Reader reader) {
		this(preferredPlayer, reader, () -> false);
	}

	MprisSource(Supplier<String> preferredPlayer, Reader reader, BooleanSupplier flatpak) {
		this.preferredPlayer = preferredPlayer;
		this.reader = reader;
		this.flatpak = flatpak;
	}

	/** For tests: the players' state and the clock their readings are timed by (the waits for an answer stay real). */
	MprisSource(Supplier<String> preferredPlayer, Reader reader, LongSupplier nanos) {
		this(preferredPlayer, reader, () -> false);
		this.nanos = nanos;
	}

	/** Opens the session bus connection; replaced in tests. */
	interface Connector {
		DBusConnection connect() throws Exception;
	}

	private static final long RETRY_FIRST_NS = 5_000_000_000L;
	private static final long RETRY_MAX_NS = 30_000_000_000L;

	private Connector connector = MprisSource::connectSession;
	private LongSupplier nanos = System::nanoTime;
	private Predicate<DBusConnection> connected = DBusConnection::isConnected;
	// volatile: close() resets these from the shutdown thread
	private volatile int connectFailures;
	private volatile long retryAt;
	private volatile @Nullable IOException lastConnectFailure;

	/** For tests: the way the bus is opened, whether a connection still lives, and the clock. */
	MprisSource(Supplier<String> preferredPlayer, Connector connector, Predicate<DBusConnection> connected, LongSupplier nanos) {
		this(preferredPlayer);
		this.connector = connector;
		this.connected = connected;
		this.nanos = nanos;
	}

	/** How long to wait before trying the bus again after this many failed tries in a row: 5 s, 10 s, 20 s, then 30 s. */
	static long retryDelayNs(int failuresInARow) {
		int doublings = Math.max(0, Math.min(failuresInARow, 31) - 1);
		return Math.min(RETRY_MAX_NS, RETRY_FIRST_NS << Math.min(doublings, 10));
	}

	synchronized DBusConnection connection() throws Exception {
		if (connection == null || !connected.test(connection)) {
			// No bus (a container, a launcher that strips the environment): don't build a connection every poll
			IOException wait = lastConnectFailure;
			if (wait != null && nanos.getAsLong() - retryAt < 0) {
				throw wait;
			}
			try {
				connection = connector.connect();
				connectFailures = 0;
				lastConnectFailure = null;
			} catch (Exception e) {
				connectFailures++;
				retryAt = nanos.getAsLong() + retryDelayNs(connectFailures);
				IOException failure = new BusFailure(busFailureMessage(System.getenv(), Files.exists(Path.of("/.flatpak-info"))), e);
				lastConnectFailure = failure;
				throw failure; // the local: close() may clear the field in between
			}
		}
		return connection;
	}

	/**
	 * The session bus couldn't be opened. Never the internet's fault, though the library's failure can hold a
	 * java.net.ConnectException ("Connection refused" from a bus socket nobody listens on any more).
	 */
	static final class BusFailure extends IOException {
		BusFailure(String message, Throwable cause) {
			super(message, cause);
		}
	}

	/**
	 * The session bus address to connect to, or null to leave it to the library (the environment's address as it is,
	 * or nothing usable). The transport only opens {@code unix:path=} addresses and doesn't split a ';' list, so the
	 * first such entry of the environment's list is used; when there is none (abstract, tmpdir, empty, unset) it is
	 * the user's runtime-dir socket, if it exists.
	 *
	 * @param uid the user id, "" when unknown
	 */
	static @Nullable String sessionBusAddress(Map<String, String> env, Predicate<String> exists, String uid) {
		String given = env.get("DBUS_SESSION_BUS_ADDRESS");
		if (given != null && !given.isBlank()) {
			for (String entry : given.split(";")) {
				String e = entry.strip();
				if (e.startsWith("unix:path=")) {
					return e.equals(given.strip()) ? null : e;
				}
			}
		}
		return runtimeBusAddress(env, exists, uid);
	}

	/** The user's runtime-dir session bus socket as an address, or null when there is none. */
	static @Nullable String runtimeBusAddress(Map<String, String> env, Predicate<String> exists, String uid) {
		String runtime = env.get("XDG_RUNTIME_DIR");
		if (runtime != null && !runtime.isBlank()) {
			String socket = runtime.strip().replaceAll("/+$", "") + "/bus";
			if (exists.test(socket)) {
				return "unix:path=" + socket;
			}
		}
		if (!uid.isBlank()) {
			String socket = "/run/user/" + uid + "/bus";
			if (exists.test(socket)) {
				return "unix:path=" + socket;
			}
		}
		return null;
	}

	private static String currentUid() {
		try {
			return String.valueOf(Files.getAttribute(Path.of("/proc/self"), "unix:uid"));
		} catch (Exception | LinkageError e) {
			return "";
		}
	}

	/**
	 * How long the D-Bus library may go on trying a bus that refuses the connection or whose socket is gone: under 1000 ms
	 * is one try. Its default, 10 s, tries again every 500 ms, so a dead bus kept the media thread (the song, the play
	 * buttons, a switch of player or to Spotify Web) waiting 9.5 s, 19 s with the runtime-dir try after it; the reader's
	 * own back-off tries again 5 to 30 s later anyway. A living bus doesn't refuse: a slow one that answers late still
	 * connects, however late.
	 */
	static final int CONNECT_TIMEOUT_MS = 500;

	private static DBusConnection build(DBusConnectionBuilder bus) throws Exception {
		return bus.withShared(false).transportConfig().withTimeout(CONNECT_TIMEOUT_MS).back().build();
	}

	/** The socket path of a {@code unix:path=} address (without {@code ,guid=} and the like), "" for anything else. */
	static String socketPath(@Nullable String address) {
		if (address == null || !address.strip().startsWith("unix:path=")) {
			return "";
		}
		String rest = address.strip().substring("unix:path=".length());
		int comma = rest.indexOf(',');
		return comma < 0 ? rest : rest.substring(0, comma);
	}

	private static DBusConnection connectSession() throws Exception {
		return connectSession(System.getenv(), p -> Files.exists(Path.of(p)), currentUid());
	}

	/**
	 * Connects to the session bus {@code env} gives; when that fails (a stale address after a re-login) the runtime-dir
	 * socket is tried once. When {@code env} gives no usable address the library looks it up in the real environment.
	 */
	static DBusConnection connectSession(Map<String, String> env, Predicate<String> exists, String uid) throws Exception {
		String tried = sessionBusAddress(env, exists, uid);
		try {
			return build(tried == null ? DBusConnectionBuilder.forSessionBus() : DBusConnectionBuilder.forAddress(tried));
		} catch (Exception first) {
			String effective = tried != null ? tried : env.get("DBUS_SESSION_BUS_ADDRESS");
			String runtime = runtimeBusAddress(env, exists, uid);
			if (runtime == null || socketPath(runtime).equals(socketPath(effective))) {
				throw first;
			}
			try {
				return build(DBusConnectionBuilder.forAddress(runtime));
			} catch (Exception second) {
				first.addSuppressed(second);
				throw first;
			}
		}
	}

	private static @Nullable String flatpakInfoText;
	private static boolean flatpakInfoRead;

	/** The text of /.flatpak-info (read once), or null outside a Flatpak or when it can't be read. */
	private static synchronized @Nullable String flatpakInfo() {
		if (!flatpakInfoRead) {
			flatpakInfoRead = true;
			try {
				flatpakInfoText = Files.readString(Path.of("/.flatpak-info"));
			} catch (Exception e) {
				flatpakInfoText = null;
			}
		}
		return flatpakInfoText;
	}

	/**
	 * Whether an empty player list should be blamed on the Flatpak sandbox: it is a Flatpak, and its permissions give
	 * neither the whole session bus nor talking to the MPRIS names. {@code info} is the text of /.flatpak-info, null
	 * when it is missing (then nothing is said).
	 */
	static boolean hidesPlayers(Map<String, String> env, @Nullable String info) {
		if (info == null) {
			return false;
		}
		String section = "";
		for (String raw : info.split("\\R")) {
			String line = raw.strip();
			if (line.startsWith("[") && line.endsWith("]")) {
				section = line.substring(1, line.length() - 1);
				continue;
			}
			int eq = line.indexOf('=');
			if (eq < 0) {
				continue;
			}
			String key = line.substring(0, eq).strip();
			String value = line.substring(eq + 1).strip();
			if (section.equals("Context") && key.equals("sockets")) {
				for (String socket : value.split(";")) {
					if (socket.strip().equals("session-bus")) {
						return false;
					}
				}
			} else if (section.equals("Session Bus Policy") && key.startsWith("org.mpris.MediaPlayer2")
					&& (value.equals("talk") || value.equals("own"))) {
				return false;
			}
		}
		return true;
	}

	/** Whether the game runs inside a Flatpak sandbox, which hides the music players from it. */
	static boolean inFlatpak(Map<String, String> env, boolean flatpakInfoExists) {
		String id = env.get("FLATPAK_ID");
		return (id != null && !id.isBlank()) || flatpakInfoExists;
	}

	/** The Flatpak app id, or a placeholder the player fills in when it isn't known. */
	static String flatpakAppId(Map<String, String> env) {
		String id = env.get("FLATPAK_ID");
		return id == null || id.isBlank() ? "<app id>" : id.strip();
	}

	static String busFailureMessage(Map<String, String> env, boolean flatpakInfoExists) {
		if (inFlatpak(env, flatpakInfoExists)) {
			return Tr.t("Minecraft runs as a Flatpak and can't see your music players. Allow it with: flatpak override --user --talk-name=org.mpris.MediaPlayer2.* %s", flatpakAppId(env));
		}
		return Tr.t("Can't reach your music players (no D-Bus session). Start the game from your desktop session.");
	}

	/** @param ad a Spotify ad: no song to show, but the player plays it (see {@link #spotifyAd}) */
	/**
	 * @param canSeek       the player's CanSeek: false for one that ignores a seek (a live stream, some web pages)
	 * @param canGoNext     its CanGoNext
	 * @param canGoPrevious its CanGoPrevious
	 */
	record Reading(String busName, Track track, long positionMs, boolean playing, String trackId, double rate, boolean ad,
			boolean canSeek, boolean canGoNext, boolean canGoPrevious) {
		/** The speed as the song clock takes it, so a reading moved on by hand and a relative seek agree with the lyrics. */
		Reading {
			rate = Snapshot.usableRate(rate);
		}

		/** A reading of a player that can do everything (one that doesn't say otherwise). */
		Reading(String busName, Track track, long positionMs, boolean playing, String trackId, double rate, boolean ad) {
			this(busName, track, positionMs, playing, trackId, rate, ad, true, true, true);
		}

		Reading(String busName, Track track, long positionMs, boolean playing, String trackId, double rate) {
			this(busName, track, positionMs, playing, trackId, rate, false);
		}

		Reading(String busName, Track track, long positionMs, boolean playing, String trackId) {
			this(busName, track, positionMs, playing, trackId, 1.0);
		}

		/** The same reading, not playing. */
		Reading halted() {
			return new Reading(busName, track, positionMs, false, trackId, rate, ad, canSeek, canGoNext, canGoPrevious);
		}

		/** The same reading {@code ms} later (a playing song has moved on). */
		Reading advancedBy(long ms) {
			long pos = playing ? positionMs + (long) (ms * rate) : positionMs;
			if (track.lengthMs() > 0) {
				pos = Math.min(pos, track.lengthMs());
			}
			return new Reading(busName, track, pos, playing, trackId, rate, ad, canSeek, canGoNext, canGoPrevious);
		}
	}

	/** How long poll() waits for the players to answer before going on with the ones that did. */
	static final long ANSWER_WAIT_MS = 750;
	/** The wait poll() uses: {@link #ANSWER_WAIT_MS}, shorter in tests. */
	long answerWaitMs = ANSWER_WAIT_MS;
	/** How long the last good reading of a player that doesn't answer is still believed. */
	static final long KEEP_READING_MS = 5000;

	private record Remembered(Reading reading, long atNanos) {
	}

	/**
	 * What a read answered and when the answer came in. A slow player (busy, a browser with a heavy page) tells where its
	 * song is when it gets to the question, at the end of the wait, so that is when the reading is true: timed from the
	 * ask, the lyrics ran ahead by however long it took. A quick player answers within a millisecond, so both agree. The
	 * time is taken by the read itself, so an answer picked up by a later poll is not mistaken for a fresh one either.
	 */
	private record Answered(@Nullable Reading reading, long atNanos) {
	}

	/** Where the reads run; replaced in tests (to hold a read back before it has begun). */
	ExecutorService readers = Executors.newCachedThreadPool(r -> {
		Thread t = new Thread(r, "SkyLyrics MPRIS read");
		t.setDaemon(true);
		return t;
	});
	/** Reads still running from an earlier poll (a stuck player); only touched on the media thread. */
	private final Map<String, Future<Answered>> asked = new HashMap<>();
	private final Map<String, Remembered> lastGood = new HashMap<>();
	/**
	 * The browser's own name for a bus name every browser of its kind shares (see {@link #browserName}), "" when it didn't
	 * say. Filled by the reads, once per bus name, so a stuck browser holds up no poll.
	 */
	private final Map<String, String> browserNames = new java.util.concurrent.ConcurrentHashMap<>();
	/** How many polls in a row the followed player has answered with nothing (a blip between songs). */
	private int emptyPolls;
	/** Polls (half a second apart, so about a second in all) the followed player may answer with nothing before another player takes over. */
	static final int EMPTY_GRACE_POLLS = 2;

	/** Held for the whole of a poll, which (with close() and standBy()) is the only code that touches {@link #asked} and {@link #lastGood}. */
	private final java.util.concurrent.locks.ReentrantLock pollLock = new java.util.concurrent.locks.ReentrantLock();
	/**
	 * Set by close() until the maps are cleared: by close() itself, or by the poll that was still running then, as it
	 * ends. Later polls keep their reads again (a slow player's answer is still picked up by the next poll).
	 */
	private volatile boolean closed;
	/** How long close() waits for a poll in progress before leaving the clearing to it. */
	static final long CLOSE_WAIT_MS = 250;

	@Override
	public Snapshot poll() throws Exception {
		pollLock.lock();
		try {
			return pollLocked();
		} finally {
			if (closed) {
				closed = false;
				clearReads();
			}
			pollLock.unlock();
		}
	}

	/**
	 * The demo song or Spotify Web is followed for now, so nothing here is asked until it ends: what the players said and
	 * the reads still out are dropped, as close() drops them. Kept, they were old by then: a player that had stopped in
	 * the meantime brought back the song from before, held as if it had only blinked between songs (announced again, its
	 * lyrics looked up), and a slow player's answer that came in meanwhile was taken for the song playing now.
	 */
	@Override
	public void standBy() {
		pollLock.lock();
		try {
			clearReads();
		} finally {
			pollLock.unlock();
		}
	}

	private void clearReads() {
		for (Future<Answered> f : asked.values()) {
			f.cancel(true);
		}
		asked.clear();
		lastGood.clear();
		browserNames.clear();
	}

	private Snapshot pollLocked() throws Exception {
		List<String> names = new ArrayList<>();
		for (String name : reader.names()) {
			if (name.startsWith(PREFIX) && !name.equals(PREFIX + "playerctld")) {
				names.add(name);
			}
		}
		// In a Flatpak the bus connects but the sandbox hides every player: say so instead of "nothing playing"
		if (names.isEmpty() && flatpak.getAsBoolean()) {
			if (++noPlayerPolls >= HIDDEN_POLLS) {
				throw new IOException(Tr.t("If music is playing and nothing shows: Minecraft runs as a Flatpak and may not see your music players. Allow it with: flatpak override --user --talk-name=org.mpris.MediaPlayer2.* %s", flatpakAppId(System.getenv())));
			}
		} else {
			noPlayerPolls = 0;
		}
		asked.keySet().removeIf(n -> {
			if (names.contains(n)) {
				return false;
			}
			asked.get(n).cancel(true);
			return true;
		});
		lastGood.keySet().retainAll(names);
		browserNames.keySet().retainAll(names);
		discCheck.onlyThese(names); // a player that went away mid-song: a disc guess for its file ends with that play

		// Ask every player at once; one that's stuck only costs ANSWER_WAIT_MS, and is not asked again until it answers
		Set<String> fresh = new HashSet<>();
		for (String name : names) {
			if (!asked.containsKey(name)) {
				asked.put(name, readers.submit(() -> {
					Reading answer = reader.read(name);
					long at = nanos.getAsLong();
					learnBrowserName(name, answer);
					return new Answered(answer, at);
				}));
				fresh.add(name);
			}
		}
		long deadline = System.nanoTime() + answerWaitMs * 1_000_000;

		List<Reading> readings = new ArrayList<>();
		// A Spotify ad comes after the songs: it keeps Spotify followed (or picked), it never beats a song that plays
		List<Reading> ads = new ArrayList<>();
		// When each reading's position was true: the moment its answer came in (a read that was pending from an
		// earlier poll may have answered a while ago; a reading kept from an earlier answer keeps that one's time)
		Map<Reading, Long> readAt = new IdentityHashMap<>();
		for (String name : names) {
			Future<Answered> future = asked.get(name);
			Reading reading = null;
			long answeredAt = 0;
			boolean answered = false;
			try {
				long wait = fresh.contains(name) ? Math.max(0, deadline - System.nanoTime()) : 0;
				Answered a = future.get(wait, TimeUnit.NANOSECONDS);
				reading = a.reading();
				answeredAt = a.atNanos();
				answered = true;
			} catch (TimeoutException e) {
				// Still thinking: keep waiting for it in the background
			} catch (ExecutionException e) {
				// The read failed (timed out on the bus, odd reply...)
			}
			if (answered || future.isDone()) {
				asked.remove(name);
			}
			if (answered) {
				if (reading == null || reading.track.isNone() && !reading.ad) {
					// The followed player, still on the bus, may blink between songs: for a couple of polls keep
					// what it said last, so a muted browser tab doesn't take over and then keep the lyrics
					if (!(name.equals(current) && lastGood.containsKey(name) && ++emptyPolls <= EMPTY_GRACE_POLLS)) {
						lastGood.remove(name);
						continue;
					}
					if (reading != null && !reading.playing) {
						// It said it stopped (or paused with no song): the song kept for the blink stands still where
						// it got to instead of running on. A 0 stays 0: that player never says where its song is, and
						// the song clock, which knows, stops it there (a count from 0 sent the lyrics to the top)
						Remembered kept = lastGood.get(name);
						long now = nanos.getAsLong();
						long ageMs = (now - kept.atNanos) / 1_000_000;
						Reading got = kept.reading.positionMs == 0 ? kept.reading : kept.reading.advancedBy(ageMs);
						lastGood.put(name, new Remembered(got.halted(), now));
					}
				} else {
					if (name.equals(current)) {
						emptyPolls = 0;
					}
					lastGood.put(name, new Remembered(reading, answeredAt));
					(reading.ad ? ads : readings).add(reading);
					readAt.put(reading, answeredAt);
					continue;
				}
			}
			// No answer this time: go on with what it said last, timed from when it said it, so the song clock moves it
			// on. (Moved on here by hand, the 0 of a player that never says where its song is looked like a moment into
			// the song, and the lyrics went back to the top.)
			Remembered kept = lastGood.get(name);
			if (kept != null) {
				long ageMs = (nanos.getAsLong() - kept.atNanos) / 1_000_000;
				if (ageMs <= KEEP_READING_MS) {
					(kept.reading.ad ? ads : readings).add(kept.reading);
					readAt.put(kept.reading, kept.atNanos);
				} else {
					lastGood.remove(name);
				}
			}
		}

		// The followed player's song kept through a blink still counts as playing here, also when the blink said Stopped or
		// Paused with no song (kept standing still): else a browser tab that plays too took over and kept the lyrics
		String held = emptyPolls > 0 ? current : null;
		readings.addAll(ads);
		Reading chosen = PlayerPicker.choose(readings, Reading::busName, r -> r.track.player(), r -> r.playing || r.busName.equals(held),
				playerName(preferredPlayer.get()), current);
		if (chosen == null) {
			current = null;
			emptyPolls = 0;
			currentTrackId = null;
			followed = null;
			return Snapshot.NOTHING;
		}
		if (!chosen.busName.equals(current)) {
			emptyPolls = 0;
		}
		current = chosen.busName;
		currentTrackId = chosen.trackId;
		followed = chosen;
		lastPositionMs = chosen.positionMs;
		Long at = readAt.get(chosen);
		lastPositionAtNs = at != null ? at : nanos.getAsLong();
		lastPlaying = chosen.playing;
		lastRate = chosen.rate;
		String browser = browserNames.get(chosen.busName);
		currentDisplayName = browser == null || browser.isEmpty() ? prettyName(chosen.track.player()) : browser;
		if (chosen.ad) {
			return Snapshot.NOTHING; // no song to show, but the buttons reach Spotify, which plays the ad
		}
		return new Snapshot(chosen.track, chosen.positionMs, chosen.playing, readAt.get(chosen), chosen.rate);
	}

	/** The Position from GetAll, or, when the player left it out of that, asked for once on its own (0 if it doesn't say). */
	static long positionMicros(Map<String, Variant<?>> all, Callable<Object> getPosition) {
		if (all.containsKey("Position")) {
			return number(value(all.get("Position")));
		}
		try {
			return number(value(getPosition.call()));
		} catch (Exception e) {
			return 0;
		}
	}

	/** Whether the player says it is Stopped (not just Paused). */
	static boolean stopped(Map<String, Variant<?>> all) {
		return "Stopped".equals(value(all.get("PlaybackStatus")));
	}

	private static @Nullable Reading read(DBusConnection conn, String busName) throws Exception {
		Properties props = conn.getRemoteObject(busName, PATH, Properties.class);
		return reading(busName, props.GetAll(PLAYER_IFACE), () -> props.Get(PLAYER_IFACE, "Position"));
	}

	/**
	 * What a player's properties say it plays, or null when it names no song (apart from D-Bus for tests). A stopped player
	 * gives a reading with no song that doesn't play: it may keep its old song's data, but that isn't playing anything.
	 */
	static @Nullable Reading reading(String busName, Map<String, Variant<?>> all, Callable<Object> getPosition) {
		if (stopped(all)) {
			discCheck.on(busName, "");
			return new Reading(busName, Track.NONE, 0, false, "");
		}
		boolean playing = "Playing".equals(value(all.get("PlaybackStatus")));
		long positionUs = positionMicros(all, getPosition);
		Object metaObj = value(all.get("Metadata"));
		if (!(metaObj instanceof Map<?, ?> meta)) {
			return null;
		}

		String title = string(meta.get("xesam:title"));
		String artist = joined(meta.get("xesam:artist"));
		String album = string(meta.get("xesam:album"));
		long lengthUs = number(value(meta.get("mpris:length")));
		String art = string(meta.get("mpris:artUrl"));
		String trackId = string(meta.get("mpris:trackid"));
		String url = string(meta.get("xesam:url"));
		discCheck.on(busName, filePath(url)); // before the file is checked: a song played again is a new play
		String sentTitle = title, sentArtist = artist; // what 0.8.0 named the song by (SongNames080)
		String file = fileName(url);
		boolean fromFile = !file.isEmpty() && (title.isEmpty() || title.equals(file));
		if (fromFile) {
			// No title tag: mpv and VLC name the song after its file ("Band - Song.mp3"), and some players send only the
			// address. Shown so it had ".mp3" in it, and looked up so it never got lyrics; with no title it showed nothing
			String[] song = TitleCleaner.fileSong(MEDIA_ENDING.matcher(file).replaceFirst(""), artist, discNumbered(filePath(url)));
			artist = song[0];
			title = song[1];
		}

		String player = playerId(busName);
		double rate = value(all.get("Rate")) instanceof Number n ? n.doubleValue() : 1.0;
		boolean canSeek = can(all, "CanSeek"), canGoNext = can(all, "CanGoNext"), canGoPrevious = can(all, "CanGoPrevious");
		if (spotifyAd(trackId, url)) {
			return new Reading(busName, new Track("", "", "", 0, "", player), Math.max(0, positionUs / 1000), playing, trackId, rate, true,
					canSeek, canGoNext, canGoPrevious);
		}

		Track read = new Track(title, artist, album, lengthUs / 1000, art, player, url.length() > 1000 ? "" : songUri(player, url));
		// 0.9.0 split a file's name at fewer dashes: its timing is under that name
		Track track = SongNames090.note(fromFile ? Readers090.linuxFile(read, file, sentArtist) : read, TitleCleaner.clean(read));
		track = SongNames080.note(new Track(sentTitle, sentArtist, album, 0, "", player), track);
		return new Reading(busName, track, Math.max(0, positionUs / 1000), playing, trackId, rate, false, canSeek, canGoNext, canGoPrevious);
	}

	/**
	 * Whether the player says it can do this (CanSeek, CanGoNext, CanGoPrevious). A player that ignores a control says so
	 * here, and its Seek or Next then does nothing; one that doesn't say (not every player sends them) is taken at its word
	 * that it can, as before.
	 */
	static boolean can(Map<String, Variant<?>> all, String property) {
		return !(value(all.get(property)) instanceof Boolean b) || b;
	}

	/**
	 * Whether the Spotify app plays an ad: its track id is "/com/spotify/ad/..." (once "spotify:ad:..."), its address
	 * "https://open.spotify.com/ad/...". The title is the advertiser's: shown as a song, it got a lyrics lookup and a place
	 * in Recently heard. The Mac and Spotify Web readers already take an ad for no song.
	 */
	static boolean spotifyAd(String trackId, String url) {
		return trackId.startsWith("/com/spotify/ad/") || trackId.startsWith("spotify:ad:")
				|| url.startsWith("https://open.spotify.com/ad/") || url.startsWith("spotify:ad:");
	}

	/** The ending of a sound or video file's name ("Song.flac"). */
	private static final Pattern MEDIA_ENDING = Pattern.compile("(?i)\\.(mp3|flac|ogg|oga|opus|m4a|m4b|aac|alac|wav|wave|wma|ape|wv|mpc|spx|tta"
			+ "|aif|aiff|aifc|dsf|dff|ac3|dts|mka|mkv|mp4|m4v|webm|mov|avi|wmv|flv|mpg|mpeg|ts|3gp)$");

	/**
	 * The file name in a local file's address ("file:///a/Band%20-%20Song.mp3", or a bare path "/a/Band - Song.mp3" as some
	 * mpv scripts send it), "" for anything else (a web stream's title is its own).
	 */
	static String fileName(String url) {
		String path = filePath(url);
		return path.substring(path.lastIndexOf('/') + 1).strip();
	}

	/** The path of the file at a "file://" or plain "/" address, or "" for none. */
	private static String filePath(String url) {
		String path;
		if (url.startsWith("file://")) {
			try {
				path = new java.net.URI(url).getPath();
			} catch (java.net.URISyntaxException e) {
				path = url.substring("file://".length()); // a player that didn't escape the spaces
			}
		} else if (url.startsWith("/")) {
			path = url;
		} else {
			return "";
		}
		return path == null ? "" : path;
	}

	/** The most of a folder's other files looked at for one numbered for the same disc: a folder may hold a whole library. */
	private static final int SIBLINGS_LOOKED_AT = 2000;

	/** Checks {@link #discNumbered}; replaced in tests (with a folder look that hangs). */
	static volatile DiscFolderCheck discCheck = new DiscFolderCheck(MprisSource::sameDiscFile, DiscFolderCheck.LOOK_TIMEOUT_MS);

	/**
	 * Whether the song file at {@code path}, whose name starts with three digits ("101 - Song.mp3"), is on a multi-disc album
	 * numbered disc first (disc 1, track 01) rather than by a band named "101" ("311 - Amber.mp3"): it is in that disc's own
	 * folder ("CD1" for "1xx"), or its folder holds another song file numbered for the same disc with another track ("102 - ...").
	 * So is the 100th file of a long folder numbered with three digits: "001 - ..." and "002 - ..." beside it say so.
	 * A band's own folder has its name in front of every file ("311 - Down.mp3"), also on its deluxe edition's "CD1", and two
	 * bands' songs ("311", "112") are on no one disc. A folder that takes too long to look through (a network share that stopped
	 * answering) counts as a disc's, as on Windows (see {@link DiscFolderCheck}).
	 */
	static boolean discNumbered(String path) {
		return discCheck.numbered(path);
	}

	/**
	 * Whether {@code dir} holds another song file numbered for the disc of {@code number} ("102" for "101"), or two that are
	 * numbered differently with three digits from 001 on (one number alone, "007 - Theme.mp3", may be a name).
	 */
	private static boolean sameDiscFile(java.nio.file.Path dir, String number) throws java.io.IOException {
		try (java.nio.file.DirectoryStream<java.nio.file.Path> files = java.nio.file.Files.newDirectoryStream(dir)) {
			int seen = 0;
			Set<String> padded = new HashSet<>();
			for (java.nio.file.Path file : files) {
				if (++seen > SIBLINGS_LOOKED_AT) {
					break;
				}
				String name = file.getFileName().toString();
				String other = TitleCleaner.discTrack(name);
				if (other != null && other.charAt(0) == number.charAt(0) && !other.equals(number) && MEDIA_ENDING.matcher(name).find()) {
					return true;
				}
				if (TitleCleaner.paddedTrack(name) && MEDIA_ENDING.matcher(name).find() && padded.add(name.strip().substring(0, 3)) && padded.size() == 2) {
					return true;
				}
			}
		}
		return false;
	}

	/** The language part of a Spotify share link ("intl-de" in "https://open.spotify.com/intl-de/track/ID", or "intl-pt-BR"). */
	static final String SPOTIFY_LANGUAGE = "intl-[a-z]{2}(?:-[A-Za-z]{2})?";
	private static final Pattern SPOTIFY_SONG_URL = Pattern.compile("https://open\\.spotify\\.com/(?:" + SPOTIFY_LANGUAGE
			+ "/)?(track|episode)/([A-Za-z0-9]+)(?:[?#].*)?");

	/**
	 * The song address to keep. Spotify's desktop app sends "https://open.spotify.com/track/ID" as xesam:url; it
	 * becomes "spotify:track:ID", the form the other readers use, so two songs with the same title, artist and album
	 * are told apart. Only for the Spotify app itself: a browser's page address changes when you click around.
	 */
	static String songUri(String player, String url) {
		if ("spotify".equals(player)) {
			Matcher m = SPOTIFY_SONG_URL.matcher(url);
			if (m.matches()) {
				return "spotify:" + m.group(1) + ":" + m.group(2);
			}
		}
		return url;
	}

	/**
	 * The player's id from its bus name: a trailing ".instance..." goes ("firefox.instance_1_42" -> "firefox"), WebKit's
	 * per-session ".instance-3" and the ".Sandboxed" before it too ("org.gnome.Epiphany.Sandboxed.instance-3" ->
	 * "org.gnome.Epiphany", GNOME Web); then a name with one dot after the prefix is cut there as always
	 * ("kdeconnect.mpris_000001" -> "kdeconnect"), and a real reverse-DNS name with two or more dots stays whole
	 * ("io.bassi.Amberol").
	 */
	static String playerId(String busName) {
		String id = busName.startsWith(PREFIX) ? busName.substring(PREFIX.length()) : busName;
		id = id.replaceFirst("(\\.Sandboxed)?\\.instance[-_0-9]*$", "");
		long dots = id.chars().filter(c -> c == '.').count();
		int first = id.indexOf('.');
		return dots == 1 && first > 0 ? id.substring(0, first) : id;
	}

	/**
	 * A player named in the settings as a bus name ("firefox.instance_1_42", as {@code playerctl -l} prints it, or with the
	 * "org.mpris.MediaPlayer2." in front): the player's name alone, so the same player under a new instance name after it
	 * was restarted is still found. Any other text is left as it is (it is matched by its own letters).
	 */
	static String playerName(String preferred) {
		String name = preferred.strip();
		if (name.regionMatches(true, 0, PREFIX, 0, PREFIX.length())) {
			name = name.substring(PREFIX.length());
		}
		return name.replaceFirst("(?i)(\\.Sandboxed)?\\.instance[-_0-9]*$", "");
	}

	/** The bus names every browser built on Chromium, or on Firefox, takes: they don't say which browser it is. */
	private static final Set<String> SHARED_BROWSER_IDS = Set.of("chromium", "firefox");

	/** Asks a browser under a shared bus name for its own name, once per bus name; another player's bus name says who it is. */
	private void learnBrowserName(String busName, @Nullable Reading answer) {
		if (answer == null || browserNames.containsKey(busName) || !SHARED_BROWSER_IDS.contains(answer.track.player())) {
			return;
		}
		String shown = "";
		try {
			shown = browserName(answer.track.player(), reader.appProperties(busName));
		} catch (Exception e) {
			if (Thread.currentThread().isInterrupted()) {
				return; // a poll that no longer waits for it: asked again next time
			}
			// It doesn't say: the name its bus name gives
		}
		browserNames.put(busName, shown);
	}

	/** Browsers known by a word of their DesktopEntry or Identity ("brave-browser", "com.brave.Browser", "Microsoft Edge"). */
	private static final String[][] BROWSER_WORDS = {
			{"brave", "Brave"}, {"edge", "Edge"}, {"vivaldi", "Vivaldi"}, {"opera", "Opera"},
			{"librewolf", "LibreWolf"}, {"floorp", "Floorp"}, {"waterfox", "Waterfox"}, {"zen", "Zen"},
			{"chromium", "Chromium"}, {"chrome", "Chrome"}, {"firefox", "Firefox"}};
	/** Longest browser name shown: one this reader doesn't know may call itself anything. */
	static final int BROWSER_NAME_MAX = 24;

	/**
	 * The name of the browser behind a shared bus name ({@code player} "chromium" or "firefox"), from its
	 * org.mpris.MediaPlayer2 properties, or "" when they don't say. Chromium takes "chromium.instance&lt;pid&gt;" for Chrome,
	 * Brave, Edge, Vivaldi and Opera alike, its Identity the product name and its DesktopEntry the .desktop file's
	 * ("brave-browser"); Firefox's forks keep "firefox.instance_...", their Identity the vendor and app name ("Mozilla
	 * firefox") and their DesktopEntry the app name.
	 */
	static String browserName(String player, Map<String, Variant<?>> app) {
		String entry = Track.clean(string(app.get("DesktopEntry")));
		String identity = Track.clean(string(app.get("Identity")));
		for (String text : List.of(entry, identity)) {
			List<String> words = List.of(text.toLowerCase(Locale.ROOT).split("[^\\p{L}]+"));
			for (String[] known : BROWSER_WORDS) {
				if (words.contains(known[0])) {
					return known[1];
				}
			}
		}
		// One not listed: Chromium's Identity is the product's own name; a Firefox build's starts with the vendor, so its
		// DesktopEntry's last part says more ("mercury", "io.example.Mercury")
		String other = player.equals("chromium") ? identity
				: entry.substring(entry.lastIndexOf('.') + 1).split("[^\\p{L}\\p{N}]+", 2)[0];
		if (other.isEmpty()) {
			return "";
		}
		return Track.cap(Character.toUpperCase(other.charAt(0)) + other.substring(1), BROWSER_NAME_MAX);
	}

	static String prettyName(String player) {
		int dot = player.lastIndexOf('.');
		if (dot > 0 && dot < player.length() - 1) {
			player = player.substring(dot + 1); // "io.bassi.Amberol" -> "Amberol"
		}
		return switch (player.toLowerCase(Locale.ROOT)) {
			case "spotify" -> "Spotify";
			case "firefox" -> "Firefox";
			case "chromium", "chrome", "google-chrome" -> "Chrome";
			case "brave" -> "Brave";
			case "epiphany" -> "GNOME Web";
			case "vlc" -> "VLC";
			case "mpv" -> "mpv";
			case "" -> "";
			default -> Character.toUpperCase(player.charAt(0)) + player.substring(1);
		};
	}

	private @Nullable Player player() {
		try {
			return current == null ? null : connection().getRemoteObject(current, PATH, Player.class);
		} catch (Exception e) {
			return null;
		}
	}

	/** The bus names of the running players called {@code player} ("firefox" also finds "firefox.instance_1_42"). */
	private static List<String> busNames(DBus bus, String player) {
		List<String> found = new ArrayList<>();
		for (String name : bus.ListNames()) {
			if (name.equals(PREFIX + player) || name.startsWith(PREFIX + player + ".")) {
				found.add(name);
			}
		}
		return found;
	}

	/**
	 * Which kinds of address (file, https, spotify…) the running player {@code player} says it can open, or null
	 * when no such player is running. Browsers usually list none.
	 */
	public static @Nullable List<String> supportedSchemes(String player) {
		try (DBusConnection conn = connectSession()) {
			DBus bus = conn.getRemoteObject("org.freedesktop.DBus", "/org/freedesktop/DBus", DBus.class);
			List<String> names = busNames(bus, player);
			if (names.isEmpty()) {
				return null;
			}
			List<String> schemes = new ArrayList<>();
			try {
				Object list = value(conn.getRemoteObject(names.getFirst(), PATH, Properties.class)
						.Get("org.mpris.MediaPlayer2", "SupportedUriSchemes"));
				if (list instanceof Object[] array) {
					list = List.of(array);
				}
				if (list instanceof Collection<?> items) {
					for (Object item : items) {
						schemes.add(string(item).toLowerCase(Locale.ROOT));
					}
				}
			} catch (Exception e) {
				// The player doesn't say: it can't open anything we know of
			}
			return schemes;
		} catch (Exception e) {
			return null;
		}
	}

	/** Asks the running player {@code player} to play {@code uri}. False if it isn't running or refuses. */
	public static boolean openUri(String player, String uri) {
		try (DBusConnection conn = connectSession()) {
			DBus bus = conn.getRemoteObject("org.freedesktop.DBus", "/org/freedesktop/DBus", DBus.class);
			for (String name : busNames(bus, player)) {
				conn.getRemoteObject(name, PATH, Player.class).OpenUri(uri);
				return true;
			}
		} catch (Exception e) {
			// No session bus, or the player went away
		}
		return false;
	}

	/**
	 * Asks the Spotify app on this computer to play {@code uri}. Unlike starting a song through Spotify's servers this
	 * works without Premium, but it plays just that one song. False if the Spotify app isn't running.
	 */
	public static boolean openInSpotify(String uri) {
		return openUri("spotify", uri);
	}

	@Override
	public void playPause() {
		Player p = player();
		if (p != null) {
			p.PlayPause();
		}
	}

	@Override
	public void next() {
		Player p = player();
		if (p != null) {
			p.Next();
		}
	}

	@Override
	public void previous() {
		Player p = player();
		if (p != null) {
			p.Previous();
		}
	}

	@Override
	public void seek(long positionMs) {
		Player p = player();
		if (p != null) {
			seekPlayer(p, positionMs);
		}
	}

	/** Seeks {@code p} to {@code positionMs}, from where the last poll saw the song (split from {@link #seek} so a test can pass a stand-in player). */
	void seekPlayer(Player p, long positionMs) {
		long known = lastPositionMs;
		if (lastPlaying) {
			known += (long) ((nanos.getAsLong() - lastPositionAtNs) / 1_000_000 * lastRate);
		}
		seekIfTrack(p, currentTrackId, positionMs, known);
	}

	/** A player that sends no track id at all (null or empty) gets the relative Seek too. */
	static void seekIfTrack(Player p, @Nullable String trackId, long targetMs, long knownMs) {
		seek(p, trackId == null ? "" : trackId, targetMs, knownMs);
	}

	/** SetPosition when the track id is an object path, otherwise the relative Seek from the position we know. */
	static void seek(Player p, String trackId, long targetMs, long knownMs) {
		if (usableTrackId(trackId)) {
			p.SetPosition(new DBusPath(trackId), targetMs * 1000);
		} else {
			p.Seek((targetMs - knownMs) * 1000);
		}
	}

	/** True for a track id SetPosition can carry: a D-Bus object path, and not the spec's "no track" id (which players ignore). */
	static boolean usableTrackId(String id) {
		return validObjectPath(id) && !id.equals("/org/mpris/MediaPlayer2/TrackList/NoTrack");
	}

	/** The D-Bus object path rules: "/" alone, or "/" and segments of A-Z a-z 0-9 _ split by single "/", no trailing "/". */
	static boolean validObjectPath(String path) {
		if (path.equals("/")) {
			return true;
		}
		if (path.length() < 2 || path.charAt(0) != '/' || path.charAt(path.length() - 1) == '/') {
			return false;
		}
		boolean segmentStart = true;
		for (int i = 1; i < path.length(); i++) {
			char c = path.charAt(i);
			if (c == '/') {
				if (segmentStart) {
					return false;
				}
				segmentStart = true;
			} else if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_') {
				segmentStart = false;
			} else {
				return false;
			}
		}
		return true;
	}

	@Override
	public String displayName() {
		return currentDisplayName;
	}

	@Override
	public boolean canSeek() {
		Reading r = followed;
		return r == null || r.canSeek;
	}

	@Override
	public boolean canGoNext() {
		Reading r = followed;
		return r == null || r.canGoNext;
	}

	@Override
	public boolean canGoPrevious() {
		Reading r = followed;
		return r == null || r.canGoPrevious;
	}

	@Override
	public void close() {
		closed = true;
		// A deliberate reconnect must not wait out the back-off of an earlier failure
		connectFailures = 0;
		retryAt = 0;
		lastConnectFailure = null;
		// The maps belong to the poll: clear them here only if no poll is running (or it ends within a moment),
		// otherwise the poll clears them itself as it finishes
		boolean got = false;
		try {
			got = pollLock.tryLock(CLOSE_WAIT_MS, TimeUnit.MILLISECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		if (got) {
			try {
				closed = false;
				clearReads();
			} finally {
				pollLock.unlock();
			}
		}
		if (connection != null) {
			connection.disconnect();
			connection = null;
		}
	}

	private static @Nullable Object value(@Nullable Object o) {
		while (o instanceof Variant<?> v) {
			o = v.getValue();
		}
		return o;
	}

	private static String string(@Nullable Object o) {
		o = value(o);
		if (o instanceof DBusPath path) {
			return path.getPath();
		}
		return o == null ? "" : o.toString().trim();
	}

	private static String joined(@Nullable Object o) {
		o = value(o);
		if (o instanceof Object[] array) {
			o = List.of(array);
		}
		if (o instanceof Collection<?> list) {
			List<String> parts = new ArrayList<>();
			for (Object part : list) {
				String s = string(part);
				if (!s.isEmpty()) {
					parts.add(s);
				}
			}
			return String.join(", ", parts);
		}
		return string(o);
	}

	private static long number(@Nullable Object o) {
		o = value(o);
		return o instanceof Number n ? n.longValue() : 0;
	}
}
