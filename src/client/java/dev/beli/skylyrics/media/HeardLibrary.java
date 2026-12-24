package dev.beli.skylyrics.media;

import dev.beli.skylyrics.gui.SettingsSearch;
import dev.beli.skylyrics.util.LogText;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.beli.skylyrics.Tr;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import dev.beli.skylyrics.util.SafeFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A song library that needs no account: every different song the mod sees playing is remembered, newest first,
 * in a small file on this computer. Clicking one asks the player that played it to play it again, when that player
 * can (Linux, over MPRIS). Nothing leaves the computer.
 */
public final class HeardLibrary implements Library {
	/** The temp name 0.8.0 and earlier saved through ("heard" + a number + ".tmp"); a killed game's copy is cleaned up too. */
	static final java.util.regex.Pattern OLD_TEMP = java.util.regex.Pattern.compile("heard\\d+\\.tmp");

	private static final Logger LOG = LoggerFactory.getLogger("SkyLyrics");
	/** The oldest songs fall off the end after this many. */
	public static final int CAP = 200;
	/**
	 * The most bytes the file is written with. A game reads back no file over {@link SafeFile#MAX_SMALL_FILE} (it is not
	 * ours, and read whole it could fill the memory), so a list of {@link #CAP} songs with the longest names in a script of
	 * three-byte letters would have been thrown away at the next start. The oldest songs go first.
	 */
	static final int MAX_BYTES = (int) (SafeFile.MAX_SMALL_FILE * 9 / 10);
	static final int PAGE = 50;
	private static final int MAX_FIELD = 1000;

	/** How a heard song is started again. Only Linux can; elsewhere {@link #available()} is false. */
	public interface Opener {
		boolean available();

		/** What the running player says it can open ("file", "spotify"…), or null when that player isn't running. */
		@Nullable List<String> schemes(String player);

		boolean open(String player, String uri);
	}

	/** Opener for Windows and macOS, where there is nothing like MPRIS OpenUri. */
	public static final Opener NO_OPENER = new Opener() {
		@Override
		public boolean available() {
			return false;
		}

		@Override
		public @Nullable List<String> schemes(String player) {
			return null;
		}

		@Override
		public boolean open(String player, String uri) {
			return false;
		}
	};

	/** The Linux opener, over MPRIS. */
	public static final Opener MPRIS = new Opener() {
		@Override
		public boolean available() {
			return true;
		}

		@Override
		public @Nullable List<String> schemes(String player) {
			return MprisSource.supportedSchemes(player);
		}

		@Override
		public boolean open(String player, String uri) {
			return MprisSource.openUri(player, uri);
		}
	};

	/**
	 * One remembered song.
	 *
	 * @param player     the reader's id of the player it was heard in ("spotify", "chromium"), which opens it again
	 * @param playerName the name the Now playing line gave that player ("Brave": every Chromium-based browser is "chromium"
	 *                   to the Linux reader), "" when not known (a list written before it was kept)
	 */
	record Entry(String title, String artist, String album, long lengthMs, String coverUrl, String uri, String player, String playerName) {
		Entry(String title, String artist, String album, long lengthMs, String coverUrl, String uri, String player) {
			this(title, artist, album, lengthMs, coverUrl, uri, player, "");
		}

		/** The player as the Now playing line named it, else as its id names it. */
		String shownPlayer() {
			return playerName.isEmpty() ? MprisSource.prettyName(player) : playerName;
		}

		String key() {
			return (artist + " – " + title).toLowerCase(Locale.ROOT);
		}

		LibraryItem item() {
			return new LibraryItem(key(), uri, title, artist, album, coverUrl, lengthMs, "");
		}
	}

	private final Path file;
	private final BooleanSupplier enabled;
	private final Opener opener;
	private final Object lock = new Object();
	private final List<Entry> songs = new ArrayList<>();
	private final ExecutorService writer = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "SkyLyrics heard");
		t.setDaemon(true);
		return t;
	});

	/**
	 * The keys of the list as last read from or written to the file. A song in the file that is in neither this nor our
	 * list is new from another game on the same folder; one that is in this but no longer in our list we removed. Only the
	 * writer thread touches it after the constructor.
	 */
	private final java.util.Set<String> baseline = new java.util.HashSet<>();
	private final SafeFile.Reader reader;
	private final SafeFile.Mover mover;
	private volatile boolean blockedLogged;
	/** A save that fails is logged once (a read-only game folder fails on every song), again only after one works. */
	private final dev.beli.skylyrics.util.OnceGate saveLog = new dev.beli.skylyrics.util.OnceGate();
	/** The first pause between a save's tries: {@link SafeFile#PAUSE_MS}, none in tests whose every try is refused. */
	volatile long savePauseMs = SafeFile.PAUSE_MS;

	public HeardLibrary(Path file, BooleanSupplier enabled, Opener opener) {
		this(file, enabled, opener, SafeFile::readText);
	}

	HeardLibrary(Path file, BooleanSupplier enabled, Opener opener, SafeFile.Reader reader) {
		this(file, enabled, opener, reader, Files::move);
	}

	HeardLibrary(Path file, BooleanSupplier enabled, Opener opener, SafeFile.Reader reader, SafeFile.Mover mover) {
		this.mover = mover;
		this.file = file;
		this.enabled = enabled;
		this.opener = opener;
		this.reader = reader;
		Loaded loaded = load(file, reader, SafeFile.READ_TRIES, SafeFile.READ_PAUSE_MS);
		songs.addAll(loaded.songs());
		for (Entry e : loaded.songs()) {
			baseline.add(e.key());
		}
	}

	public boolean enabled() {
		return enabled.getAsBoolean();
	}

	public int size() {
		synchronized (lock) {
			return songs.size();
		}
	}

	/**
	 * Remembers a song the mod just saw playing: it goes to the top, replacing an earlier copy of the same song.
	 * Does nothing when the feature is off, for nothing playing, or for the built-in demo song. Safe from any thread.
	 */
	public void record(Track track) {
		record(track, "");
	}

	/**
	 * {@link #record(Track)}, with the name the Now playing line gives its player ({@code ""} when not known), for the
	 * song library to name it by: "Brave isn't open", not "Chrome isn't open".
	 */
	public void record(Track track, String playerName) {
		if (!enabled.getAsBoolean() || track.isNone() || track.sameSong(DemoSource.TRACK)) {
			return;
		}
		Entry fresh = new Entry(clip(track.title()), clip(track.artist()), clip(track.album()), Math.max(0, track.lengthMs()),
				remoteCover(clip(track.artUrl())), clip(track.uri()), clip(track.player()), clip(Track.clean(playerName)));
		synchronized (lock) {
			// The song just heard without an artist, now with it: a browser sent the artist a moment after the title, and the
			// tracker told of the song again. Kept, the list showed it twice. Taken off first: a copy with the artist from
			// another day, further down, is found below as well, and this one was then left
			Entry late = !fresh.artist.isEmpty() && !songs.isEmpty() && lateArtist(songs.getFirst(), fresh) ? songs.removeFirst() : null;
			Entry old = null;
			for (int i = 0; i < songs.size(); i++) {
				if (songs.get(i).key().equals(fresh.key())) {
					old = songs.remove(i);
					break;
				}
			}
			if (late != null) {
				old = late; // this very time: what it knew is the newest
			}
			if (old != null) {
				// The same song heard again: keep what the earlier time knew if this time doesn't say. An address kept from
				// then stays with the player that gave it: another player (KDE Connect showing the phone) may not open it
				boolean oldAddress = fresh.uri.isEmpty() && !old.uri.isEmpty() && !fresh.player.isEmpty() && !fresh.player.equals(old.player);
				String player = fresh.player.isEmpty() || oldAddress ? old.player : fresh.player;
				fresh = new Entry(fresh.title, fresh.artist, fresh.album.isEmpty() ? old.album : fresh.album,
						fresh.lengthMs > 0 ? fresh.lengthMs : old.lengthMs, fresh.coverUrl.isEmpty() ? remoteCover(old.coverUrl) : fresh.coverUrl,
						fresh.uri.isEmpty() ? old.uri : fresh.uri, player,
						fresh.player.isEmpty() || oldAddress || fresh.playerName.isEmpty() && fresh.player.equals(old.player) ? old.playerName
								: fresh.playerName);
			}
			songs.addFirst(fresh);
			while (songs.size() > CAP) {
				songs.removeLast();
			}
		}
		save();
	}

	/**
	 * Whether {@code fresh} is {@code top}, the song heard last, with the artist that was missing then: same title, same
	 * player, and the same address when both have one (two videos of the same name are two songs).
	 */
	private static boolean lateArtist(Entry top, Entry fresh) {
		return top.artist.isEmpty() && top.title.equals(fresh.title) && top.player.equals(fresh.player)
				&& (top.uri.isEmpty() || fresh.uri.isEmpty() || top.uri.equals(fresh.uri));
	}

	/**
	 * Only an http(s) cover is worth remembering: the list's cover cache loads nothing else, and a {@code file:} one is the
	 * Windows helper's temporary copy that is deleted within a few songs, so it would only be a dead path.
	 */
	static String remoteCover(String url) {
		return url.regionMatches(true, 0, "file:", 0, 5) ? "" : url;
	}

	/** Forgets every remembered song. */
	public void clear() {
		synchronized (lock) {
			songs.clear();
			clears++;
		}
		save();
	}

	/** How many times the list was emptied ({@link #clear}); lists read from it before then show songs that are gone. */
	public int clears() {
		return clears;
	}

	private volatile int clears;

	/** Waits until everything asked to be written has been written. For tests. */
	public void flush() {
		try {
			writer.submit(() -> {
			}).get();
		} catch (Exception e) {
			Thread.currentThread().interrupt();
		}
	}

	/**
	 * For shutting down: waits like {@link #flush()}, but at most {@code timeoutMs}; true when everything was written. A
	 * write that never ends (a network drive that stopped answering) must not keep the game from closing: the writer is a
	 * daemon thread, and a write cut short leaves the old file whole (it goes through a temporary file).
	 */
	public boolean flush(long timeoutMs) {
		java.util.concurrent.Future<?> done;
		try {
			done = writer.submit(() -> {
			});
		} catch (java.util.concurrent.RejectedExecutionException e) {
			return true; // the writer is gone: nothing more will be written
		}
		try {
			done.get(Math.max(0, timeoutMs), java.util.concurrent.TimeUnit.MILLISECONDS);
			return true;
		} catch (java.util.concurrent.TimeoutException e) {
			LOG.warn("The recently heard songs were still being saved after {} ms; closing without waiting longer", timeoutMs);
			return false;
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return false;
		} catch (java.util.concurrent.ExecutionException e) {
			return true; // an empty task doesn't fail
		}
	}

	private static String clip(String s) {
		return dev.beli.skylyrics.util.TextCut.limit(s, MAX_FIELD);
	}

	private List<Entry> snapshot() {
		synchronized (lock) {
			return List.copyOf(songs);
		}
	}

	// ---- file ----

	/**
	 * Reads the file again and adds the songs another game (or a file that couldn't be read at start) put there since we
	 * last read or wrote it: those whose key is neither in our list nor in the baseline. They go after ours (the file holds
	 * no heard times), in the file's order, up to the cap. Songs we removed are in the baseline, so they stay gone.
	 * False when the file can't be read right now: writing then would replace what we couldn't see. Writer thread only.
	 */
	private boolean mergeFile() {
		List<Entry> old = new ArrayList<>();
		try {
			String text = SafeFile.readText(file, reader, SafeFile.READ_TRIES, SafeFile.READ_PAUSE_MS); // a lock may let go in a moment; this is the writer thread
			if (!text.isBlank()) {
				readSongs(text, old);
			}
		} catch (java.nio.file.NoSuchFileException | java.nio.charset.CharacterCodingException e) {
			old.clear(); // gone or damaged: nothing worth protecting
		} catch (IOException e) {
			if (!blockedLogged) {
				blockedLogged = true;
				LOG.warn("Recently heard songs not saved: {} can't be read right now ({})", LogText.of(file), LogText.of(e));
			}
			return false;
		} catch (RuntimeException e) {
			old.clear();
			keepCopy(file);
		}
		synchronized (lock) {
			java.util.Set<String> seen = new java.util.HashSet<>();
			for (Entry e : songs) {
				seen.add(e.key());
			}
			for (Entry e : old) {
				if (!baseline.contains(e.key()) && seen.add(e.key())) {
					songs.add(e);
				}
			}
			while (songs.size() > CAP) {
				songs.removeLast();
			}
		}
		return true;
	}

	/** Asks for the list to be written. The re-read and merge happen on the writer thread, never on the caller's. */
	private void save() {
		try {
			writer.execute(this::merged);
		} catch (RuntimeException e) {
			// Shutting down
		}
	}

	private void merged() {
		if (!mergeFile()) {
			return;
		}
		List<Entry> all = snapshot();
		List<Entry> copy = fitting(all);
		if (copy.size() < all.size()) {
			synchronized (lock) {
				for (int drop = all.size() - copy.size(); drop > 0 && !songs.isEmpty(); drop--) {
					songs.removeLast(); // what the file can't hold isn't kept in the list either (a song heard meanwhile is at the front)
				}
			}
		}
		if (!write(file, copy, mover, saveLog, savePauseMs)) {
			return; // the file kept its old songs, so the baseline must too: what we removed stays removed on the next save
		}
		saveLog.reset();
		baseline.clear();
		for (Entry e : copy) {
			baseline.add(e.key());
		}
	}

	/** Writes a temporary file and moves it over the real one, so a crash never leaves half a file. */
	static boolean write(Path file, List<Entry> entries) {
		return write(file, entries, Files::move);
	}

	/** False when it couldn't be written (after SafeFile's retries); the file is then as it was. */
	static boolean write(Path file, List<Entry> entries, SafeFile.Mover mover) {
		return write(file, entries, mover, new dev.beli.skylyrics.util.OnceGate(), SafeFile.PAUSE_MS);
	}

	/** Like {@link #write(Path, List, SafeFile.Mover)}; a failure is logged only when {@code log} lets it. */
	private static boolean write(Path file, List<Entry> entries, SafeFile.Mover mover, dev.beli.skylyrics.util.OnceGate log, long pauseMs) {
		try {
			Files.createDirectories(file.toAbsolutePath().getParent());
			Path target = SafeFile.writeTarget(file.toAbsolutePath()); // a list shared through a link stays linked
			Path tmp = Files.createTempFile(target.getParent(), file.getFileName() + ".", ".tmp");
			try {
				SafeFile.writeDurably(tmp, toJson(entries));
				SafeFile.replace(tmp, target, mover, SafeFile.TRIES, pauseMs);
			} finally {
				Files.deleteIfExists(tmp);
			}
			return true;
		} catch (IOException e) {
			if (log.shouldLog()) {
				LOG.warn("Couldn't save the recently heard songs (not logged again until a save works): {}", LogText.of(e));
			}
			return false;
		}
	}

	/** The newest songs of {@code entries} (newest first) whose file stays within {@link #MAX_BYTES}. */
	static List<Entry> fitting(List<Entry> entries) {
		long bytes = 32; // {"songs":[]} and a little room
		for (int i = 0; i < entries.size(); i++) {
			bytes += toJson(List.of(entries.get(i))).getBytes(StandardCharsets.UTF_8).length; // the wrapper stands for the separating comma
			if (bytes > MAX_BYTES) {
				return List.copyOf(entries.subList(0, i));
			}
		}
		return entries;
	}

	static String toJson(List<Entry> entries) {
		JsonArray array = new JsonArray();
		for (Entry e : entries) {
			JsonObject o = new JsonObject();
			o.addProperty("title", e.title);
			o.addProperty("artist", e.artist);
			o.addProperty("album", e.album);
			o.addProperty("lengthMs", e.lengthMs);
			o.addProperty("cover", e.coverUrl);
			o.addProperty("uri", e.uri);
			o.addProperty("player", e.player);
			if (!e.playerName.isEmpty()) {
				o.addProperty("playerName", e.playerName); // older versions read only the fields they know, so they skip it
			}
			array.add(o);
		}
		JsonObject root = new JsonObject();
		root.add("songs", array);
		return new Gson().toJson(root);
	}

	/**
	 * The songs in {@code file}, or none when it is missing, empty or damaged. A damaged file is first copied to
	 * {@code heard.json.bad}, so the next saved song doesn't wipe the history it still holds.
	 */
	static List<Entry> read(Path file) {
		return load(file, SafeFile::readText, SafeFile.READ_TRIES, SafeFile.READ_PAUSE_MS).songs();
	}

	/** What reading the file gave, and whether it couldn't be read at all (as opposed to missing, empty or damaged). */
	record Loaded(List<Entry> songs, boolean failed) {
	}

	static Loaded load(Path file, SafeFile.Reader reader, int tries, long pauseMs) {
		return load(file, reader, tries, pauseMs, Files::isReadable);
	}

	static Loaded load(Path file, SafeFile.Reader reader, int tries, long pauseMs, java.util.function.Predicate<Path> readable) {
		List<Entry> out = new ArrayList<>();
		if (file.toAbsolutePath().getParent() != null) {
			dev.beli.skylyrics.util.Leftovers.cleanTempsOf(file.toAbsolutePath(), System.currentTimeMillis()); // a linked list's are next to the shared copy
			dev.beli.skylyrics.util.Leftovers.cleanTemps(file.toAbsolutePath().getParent(), OLD_TEMP, System.currentTimeMillis());
		}
		if (!Files.isRegularFile(file)) {
			return new Loaded(out, false);
		}
		if (SafeFile.tooBig(file)) {
			LOG.warn("The recently heard file is far too big to be ours, starting empty (kept a copy as heard.json.bad)");
			keepCopy(file);
			return new Loaded(out, false);
		}
		String text;
		try {
			text = SafeFile.readText(file, reader, tries, pauseMs);
		} catch (java.nio.file.NoSuchFileException e) {
			return new Loaded(out, false);
		} catch (java.nio.charset.CharacterCodingException e) {
			LOG.warn("The recently heard file isn't valid text, starting empty (kept a copy as heard.json.bad): {}", LogText.of(e));
			keepCopy(file);
			return new Loaded(out, false);
		} catch (IOException e) {
			if (!readable.test(file)) {
				// Not readable by permissions (a sharing lock leaves it readable): it will never read, so move it aside and start a new one.
				try {
					Path moved = SafeFile.moveAside(file);
					LOG.warn("The recently heard file {} can't be read (permissions), so it was moved to {} and a new one will be started.", LogText.of(file), LogText.of(moved));
					return new Loaded(out, false);
				} catch (IOException | RuntimeException moveError) {
					LOG.warn("The recently heard file {} can't be read and couldn't be moved aside: {}", LogText.of(file), LogText.of(moveError));
				}
			}
			LOG.warn("Couldn't read {}; recently heard songs won't be saved this session. Check the file's permissions or whether another program has it open: {}", LogText.of(file), LogText.of(e));
			return new Loaded(out, true);
		}
		if (text.isBlank()) {
			return new Loaded(out, false);
		}
		try {
			readSongs(text, out);
		} catch (RuntimeException e) {
			out.clear();
			LOG.warn("The recently heard file is damaged, starting empty (kept a copy as heard.json.bad): {}", LogText.of(e));
			keepCopy(file);
		}
		return new Loaded(out, false);
	}

	private static void keepCopy(Path file) {
		try {
			SafeFile.keepBad(file);
		} catch (IOException | RuntimeException e) {
			LOG.warn("Couldn't keep a copy of the damaged recently heard file: {}", LogText.of(e));
		}
	}

	/** Adds the songs in {@code text} to {@code out}; throws when it isn't a JSON object. A missing list is just no songs. */
	private static void readSongs(String text, List<Entry> out) {
		JsonElement root = new Gson().fromJson(text, JsonElement.class);
		if (root == null || !root.isJsonObject()) {
			throw new IllegalStateException("not a JSON object");
		}
		JsonElement songs = root.getAsJsonObject().get("songs");
		if (songs == null || songs.isJsonNull()) {
			return;
		}
		if (!songs.isJsonArray()) {
			throw new IllegalStateException("\"songs\" is not a list");
		}
		// The songs taken so far: every save reads the file, and comparing each song with all the ones before it was most of a save's work
		java.util.Set<String> keys = new java.util.HashSet<>();
		for (Entry x : out) {
			keys.add(x.key());
		}
		for (JsonElement e : songs.getAsJsonArray()) {
			try {
				if (!e.isJsonObject()) {
					continue;
				}
				JsonObject o = e.getAsJsonObject();
				String title = text(o, "title");
				if (title.isEmpty()) {
					continue;
				}
				Entry entry = new Entry(title, text(o, "artist"), text(o, "album"), Math.max(0, number(o, "lengthMs")),
						text(o, "cover"), text(o, "uri"), text(o, "player"), text(o, "playerName"));
				if (out.size() < CAP && keys.add(entry.key())) {
					out.add(entry);
				}
			} catch (RuntimeException bad) {
				// One bad song doesn't cost the rest
			}
		}
	}

	private static String text(JsonObject o, String name) {
		JsonElement e = o.get(name);
		return e != null && e.isJsonPrimitive() ? clip(Track.clean(e.getAsString())) : "";
	}

	private static long number(JsonObject o, String name) {
		JsonElement e = o.get(name);
		try {
			return e != null && e.isJsonPrimitive() ? e.getAsLong() : 0;
		} catch (NumberFormatException ex) {
			return 0;
		}
	}

	// ---- Library ----

	/** The songs whose title, artist or album contain every word of {@code query}, ignoring case, accents and niqqud. Empty query = all. */
	static List<LibraryItem> filter(List<Entry> all, String query) {
		String[] words = SettingsSearch.fold(query).strip().split("\\s+");
		List<LibraryItem> found = new ArrayList<>();
		for (Entry e : all) {
			String hay = SettingsSearch.fold(e.title + " " + e.artist + " " + e.album);
			boolean matches = true;
			for (String w : words) {
				if (!hay.contains(w)) {
					matches = false;
					break;
				}
			}
			if (matches) {
				found.add(e.item());
			}
		}
		return found;
	}

	@Override
	public CompletableFuture<SpotifyLibrary.Page<LibraryItem>> search(String query, int offset) {
		if (query.isBlank()) {
			return done(SpotifyLibrary.Page.empty());
		}
		return done(page(filter(snapshot(), query), offset));
	}

	/** The remembered songs, newest first. (Spotify's "liked songs" slot is where this list shows.) */
	@Override
	public CompletableFuture<SpotifyLibrary.Page<LibraryItem>> liked(int offset) {
		return done(page(filter(snapshot(), ""), offset));
	}

	@Override
	public CompletableFuture<SpotifyLibrary.Page<LibraryPlaylist>> playlists(int offset) {
		return done(SpotifyLibrary.Page.empty());
	}

	@Override
	public CompletableFuture<SpotifyLibrary.Page<LibraryItem>> playlist(LibraryPlaylist playlist, int offset) {
		return done(SpotifyLibrary.Page.empty());
	}

	/** What happened when a heard song was asked to play again. */
	enum Start {
		STARTED, CANT, NOT_RUNNING
	}

	@Override
	public CompletableFuture<String> play(LibraryItem item, List<LibraryItem> after) {
		Entry entry = null;
		for (Entry e : snapshot()) {
			if (e.key().equals(item.id())) {
				entry = e;
				break;
			}
		}
		if (entry == null) {
			return done(Tr.t("This player can't start songs from here"));
		}
		Entry chosen = entry;
		return CompletableFuture.supplyAsync(() -> switch (start(chosen)) {
			case STARTED -> "";
			// By the name the Now playing line gives it ("Spotify", "Amberol"), not its inside one ("spotify", "io.bassi.Amberol")
			case NOT_RUNNING -> Tr.t("%s isn't open, so it can't play this", chosen.shownPlayer());
			case CANT -> Tr.t("This player can't start songs from here");
		});
	}

	@Override
	public CompletableFuture<String> playPlaylist(LibraryPlaylist playlist) {
		return done(Tr.t("This player can't start songs from here"));
	}

	/** Asks the player that played {@code entry} to play it again. */
	Start start(Entry entry) {
		if (entry.uri.isEmpty() || entry.player.isEmpty() || !opener.available()) {
			return Start.CANT;
		}
		List<String> schemes = opener.schemes(entry.player);
		if (schemes == null) {
			return Start.NOT_RUNNING;
		}
		String uri = openableUri(entry.uri, schemes);
		return uri != null && opener.open(entry.player, uri) ? Start.STARTED : Start.CANT;
	}

	/**
	 * The address to hand to a player that accepts {@code schemes}, or null when it can't take it. Spotify's web
	 * address for a song becomes its own spotify:track: form, which is the one the Spotify app accepts.
	 */
	public static @Nullable String openableUri(String uri, List<String> schemes) {
		String scheme = schemeOf(uri);
		if (scheme.equals("https") || scheme.equals("http")) {
			try {
				URI u = URI.create(uri);
				String[] parts = u.getPath() == null ? new String[0] : u.getPath().split("/");
				// a share link may name the country's language first: "/intl-de/track/ID"
				int at = parts.length > 1 && parts[1].matches(MprisSource.SPOTIFY_LANGUAGE) ? 2 : 1;
				if ("open.spotify.com".equals(u.getHost()) && parts.length >= at + 2 && parts[at].equals("track") && !parts[at + 1].isEmpty()
						&& schemes.contains("spotify")) {
					return "spotify:track:" + parts[at + 1];
				}
			} catch (IllegalArgumentException e) {
				return null;
			}
		}
		if (scheme.isEmpty()) {
			return null;
		}
		// mpv leaves "file" out of its list (it lists http, https, smb…) yet plays a file address fine, so a player
		// that lists web addresses counts as able to play files too. Browsers list nothing and Spotify only spotify.
		boolean fileToo = scheme.equals("file") && (schemes.contains("http") || schemes.contains("https"));
		return schemes.contains(scheme) || fileToo ? uri : null;
	}

	/** The lower-case part before the first colon ("file" for file:///a.mp3), or empty. */
	static String schemeOf(String uri) {
		int colon = uri.indexOf(':');
		if (colon <= 0) {
			return "";
		}
		String scheme = uri.substring(0, colon).toLowerCase(Locale.ROOT);
		return scheme.matches("[a-z][a-z0-9+.-]*") ? scheme : "";
	}

	static <T> SpotifyLibrary.Page<T> page(List<T> all, int offset) {
		int from = Math.max(0, Math.min(offset, all.size()));
		return new SpotifyLibrary.Page<>(List.copyOf(all.subList(from, Math.min(all.size(), from + PAGE))), all.size(), from);
	}

	private static <T> CompletableFuture<T> done(T value) {
		return CompletableFuture.completedFuture(value);
	}
}
