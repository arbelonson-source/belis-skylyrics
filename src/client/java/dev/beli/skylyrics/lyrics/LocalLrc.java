package dev.beli.skylyrics.lyrics;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The lyrics file a music player's own library keeps beside a song: "Song.lrc" next to "Song.flac" (LRCGET and the
 * MusicBrainz Picard plugins write them). Looked up from the address the player reports for the song (MPRIS xesam:url,
 * "file:///music/Song.flac"), and only for a local file address.
 *
 * <p>Only a plain file in the song's own folder counts: an address going up with "..", a link, a folder, a file over
 * {@link #MAX_BYTES} and one that has no timed lines are all left alone (the lyrics sites are asked, as for any song).
 * Nothing about the song leaves the computer; the file is only read.
 */
final class LocalLrc {
	private static final Logger LOG = LoggerFactory.getLogger("SkyLyrics");
	/** About 1 MB: real lyrics files are a few KB, so a bigger one is not lyrics (or is somebody's trap). */
	static final int MAX_BYTES = 1024 * 1024;
	/**
	 * What may follow the song's name, in this order. ".txt" counts only when it has timed lines like the others. On a disk
	 * that tells upper and lower case apart (Linux), the same name in another case ("Song.Lrc", "SONG.LRC") counts after
	 * the exact one.
	 */
	private static final String[] ENDINGS = {".lrc", ".txt"};
	/** How many names of the song's folder are looked through for one in another case: a folder bigger than this is no album. */
	private static final int MAX_LISTED = 20_000;

	/** How long the lyrics worker waits for the disk before it asks the sites as if there were no file. */
	static final long READ_TIMEOUT_MS = 2000;
	/**
	 * How long a read waits for the song's folder to be listed (for "Song.Lrc"): well within {@link #READ_TIMEOUT_MS}, so a big
	 * flat folder on a slow share costs only the names in another case, never the read itself.
	 */
	static final long LIST_TIMEOUT_MS = 1000;
	/** How many folders' answer to "does it tell cases apart?" are kept: more than any library plays from in a session. */
	private static final int MAX_FOLDERS_KEPT = 256;
	/** Per folder, whether it tells upper and lower case apart; see {@link #caseSensitive}. */
	private static final java.util.Map<Path, Boolean> CASE_SENSITIVE = new java.util.HashMap<>();

	private LocalLrc() {
	}

	/** Gives the names in a song's folder that are the song's in another case (see {@link #otherCase}); a test may give a slow one. */
	@FunctionalInterface
	interface Lister {
		List<String> list(Path folder, String stem);
	}

	/**
	 * Reads {@link LocalLrc#read} on a thread of its own and gives up after a time: a song on a network share that has
	 * stopped answering (or a pipe put where the file was) blocks the read for good, and the worker that asked must go on to
	 * the sites and to the next song. The stuck thread is left behind (it is a daemon, and ends when the disk answers); until
	 * it does, no second read is started, so a hung share never piles up threads, however often the song changes.
	 */
	static final class Timed {
		private final Function<@Nullable String, @Nullable String> reader;
		private final Function<@Nullable String, @Nullable Long> stamper;
		private final long timeoutMs;
		private final AtomicBoolean running = new AtomicBoolean();
		private final AtomicBoolean told = new AtomicBoolean();
		/** Whether a listing of a song's folder is still waiting on the disk: its own flag, so it never turns a read away. */
		private final AtomicBoolean listing = new AtomicBoolean();

		Timed() {
			this(LocalLrc::otherCase, READ_TIMEOUT_MS, LIST_TIMEOUT_MS);
		}

		Timed(Function<@Nullable String, @Nullable String> reader, long timeoutMs) {
			this.reader = reader;
			this.stamper = LocalLrc::folderStamp;
			this.timeoutMs = timeoutMs;
		}

		/**
		 * Reads the real files, with {@code lister} looking through the song's folder for its name in another case. The listing
		 * runs on a thread of its own and a read waits for it at most {@code listTimeoutMs}: one that takes longer (a big flat
		 * folder on a slow share) is left to end by itself, the read goes on with the exact names alone and frees its turn in
		 * time, and until that listing ends later reads don't list at all (as with a hung read, no threads pile up).
		 */
		Timed(Lister lister, long timeoutMs, long listTimeoutMs) {
			this.stamper = LocalLrc::folderStamp;
			this.timeoutMs = timeoutMs;
			Lister guarded = (folder, stem) -> {
				List<String> names = run(listing, listTimeoutMs, () -> lister.list(folder, stem), null);
				return names == null ? List.of() : names;
			};
			this.reader = uri -> LocalLrc.read(uri, guarded);
		}

		/** Whether an earlier read is still waiting on the disk. */
		boolean stuck() {
			return running.get();
		}

		/** Same as {@link LocalLrc#read}, and null as well when the disk takes too long or an earlier read still hangs. */
		@Nullable String read(@Nullable String uri) {
			return guarded(uri, reader);
		}

		/**
		 * Same as {@link LocalLrc#folderStamp}, and null as well when the disk takes too long or an earlier read still hangs: a
		 * look at a folder on a share that stopped answering hangs just like a read.
		 */
		@Nullable Long folderStamp(@Nullable String uri) {
			return guarded(uri, stamper);
		}

		private <T> @Nullable T guarded(@Nullable String uri, Function<@Nullable String, @Nullable T> work) {
			if (!isFileAddress(uri)) {
				return null; // nothing to read: no thread needed
			}
			return run(running, timeoutMs, () -> work.apply(uri), () -> {
				if (told.compareAndSet(false, true)) {
					LOG.warn("The lyrics file beside a song took over {} ms to read (a network drive that doesn't answer?). Lyrics sites are asked instead", timeoutMs);
				}
			});
		}

		/**
		 * Runs {@code work} on a thread of its own and waits for it at most {@code ms}; null when it took longer, failed, or the
		 * last one under {@code busy} hasn't ended yet. {@code busy} is set from the start until the work really ends.
		 */
		private static <T> @Nullable T run(AtomicBoolean busy, long ms, java.util.function.Supplier<@Nullable T> work, @Nullable Runnable late) {
			if (!busy.compareAndSet(false, true)) {
				return null; // the share hasn't answered the last one yet
			}
			// A thread per read, not a pool: a pool's worker is still busy for a moment after its job ends, and a read started
			// right then (Retry after editing the file) was turned away
			AtomicBoolean ran = new AtomicBoolean();
			FutureTask<@Nullable T> job = new FutureTask<>(() -> {
				ran.set(true);
				try {
					return work.get();
				} finally {
					busy.set(false); // before the answer is handed over, so the next read right after it gets its turn
				}
			});
			try {
				// A read called off before its thread got going (the song skipped right then) never runs at all: it is freed
				// here instead, or it would count as hanging for the rest of the session and no song's file would be read again
				Thread t = new Thread(() -> {
					try {
						job.run();
					} finally {
						if (!ran.get()) {
							busy.set(false);
						}
					}
				}, "SkyLyrics local lyrics file");
				t.setDaemon(true);
				t.start();
			} catch (RuntimeException | OutOfMemoryError e) {
				busy.set(false);
				return null;
			}
			try {
				return job.get(ms, TimeUnit.MILLISECONDS);
			} catch (TimeoutException e) {
				job.cancel(true); // frees it if it can be interrupted; if not it ends when the disk answers
				if (late != null) {
					late.run();
				}
				return null;
			} catch (InterruptedException e) {
				job.cancel(true);
				Thread.currentThread().interrupt(); // the song changed: the worker's own cancel goes on
				return null;
			} catch (ExecutionException e) {
				LOG.debug("Couldn't read the lyrics file beside a song: {}", e.toString());
				return null;
			}
		}
	}

	/** Whether the player reported a file on this computer ("file:///..." or "file://localhost/..."). */
	static boolean isFileAddress(@Nullable String uri) {
		return uri != null && uri.regionMatches(true, 0, "file://", 0, 7);
	}

	/**
	 * The text of the song's lrc, or null when there is none to use. The text has at least one timed line.
	 *
	 * @param uri the address the player reported for the song
	 */
	static @Nullable String read(@Nullable String uri) {
		return read(uri, LocalLrc::otherCase);
	}

	static @Nullable String read(@Nullable String uri, Lister lister) {
		Path song = songFile(uri);
		if (song == null) {
			return null;
		}
		String name = song.getFileName().toString();
		int dot = name.lastIndexOf('.');
		// "Song.flac" -> "Song"; a name with no ending ("Song") or a dot in the middle of words ("Vol. 2 - Song") has no lrc name
		if (dot <= 0 || !ending(name.substring(dot + 1))) {
			return null;
		}
		String stem = name.substring(0, dot);
		Path folder = song.getParent();
		if (folder == null) {
			return null;
		}
		List<String> listed = null; // the folder's names that are the song's in another case, looked up once if needed
		for (String ending : ENDINGS) {
			String exact = stem + ending;
			// ".LRC" as well, by name, so a disk that tells cases apart needn't be listed for the common upper-case ending
			List<String> names = new ArrayList<>(List.of(exact, stem + ending.toUpperCase(Locale.ROOT)));
			String text = firstTimed(folder, names);
			if (text != null) {
				return text;
			}
			if (listed == null) {
				// Only a disk that tells cases apart can hold a "Song.Lrc" the exact name missed: Windows, macOS and a share that
				// doesn't tell them apart are never listed
				listed = caseSensitive(folder, name) ? lister.list(folder, stem) : List.of();
			}
			List<String> others = new ArrayList<>();
			for (String other : listed) {
				if (other.equalsIgnoreCase(exact) && !names.contains(other)) {
					others.add(other);
				}
			}
			others.sort(null); // the same one each time when there are several
			text = firstTimed(folder, others);
			if (text != null) {
				return text;
			}
		}
		return null;
	}

	/**
	 * Whether {@code folder} tells upper and lower case apart (most Linux disks), asked of the song's own file {@code name}: a
	 * folder that finds it under its name with every letter's case turned round too ("sONG.FLAC") doesn't. Asked once per
	 * folder (two small looks at the disk) and kept. No when it can't be told: a name with no letter that has a case, or the
	 * song's file gone (that answer isn't kept).
	 */
	static boolean caseSensitive(Path folder, String name) {
		synchronized (CASE_SENSITIVE) {
			Boolean known = CASE_SENSITIVE.get(folder);
			if (known != null) {
				return known;
			}
		}
		StringBuilder turned = new StringBuilder(name.length());
		name.codePoints().forEach(c -> turned.appendCodePoint(Character.isUpperCase(c) ? Character.toLowerCase(c)
				: Character.isLowerCase(c) ? Character.toUpperCase(c) : c));
		String flipped = turned.toString();
		if (flipped.equals(name)) {
			return false;
		}
		boolean sensitive;
		try {
			if (!Files.exists(folder.resolve(name), LinkOption.NOFOLLOW_LINKS)) {
				return false;
			}
			sensitive = !Files.exists(folder.resolve(flipped), LinkOption.NOFOLLOW_LINKS);
		} catch (InvalidPathException | SecurityException e) {
			return false;
		}
		synchronized (CASE_SENSITIVE) {
			if (CASE_SENSITIVE.size() >= MAX_FOLDERS_KEPT) {
				CASE_SENSITIVE.clear();
			}
			CASE_SENSITIVE.put(folder, sensitive);
		}
		return sensitive;
	}

	/** The text of the first of these files in {@code folder} that has timed lines, or null. */
	private static @Nullable String firstTimed(Path folder, List<String> names) {
		for (String name : names) {
			try {
				String text = readFile(folder.resolve(name));
				if (text != null && timed(text)) {
					return text;
				}
			} catch (IOException | InvalidPathException | SecurityException e) {
				LOG.debug("Couldn't read the lyrics file beside a song: {}", e.toString()); // the next name, then the sites
			}
		}
		return null;
	}

	/**
	 * The names in {@code folder} that are the song's name in any case followed by four more letters (an ending): on a
	 * disk that tells cases apart, "Song.Lrc" and "SONG.LRC" for "Song.flac". Empty when the folder can't be listed.
	 */
	private static List<String> otherCase(Path folder, String stem) {
		List<String> found = new ArrayList<>();
		int longest = stem.length() + 4; // ".lrc", ".txt"
		try (DirectoryStream<Path> entries = Files.newDirectoryStream(folder)) {
			int seen = 0;
			for (Path entry : entries) {
				if (++seen > MAX_LISTED) {
					break;
				}
				Path fileName = entry.getFileName();
				String name = fileName == null ? "" : fileName.toString();
				if (name.length() == longest && name.regionMatches(true, 0, stem, 0, stem.length())) {
					found.add(name);
				}
			}
		} catch (IOException | java.nio.file.DirectoryIteratorException | SecurityException e) {
			LOG.debug("Couldn't look through the folder of a song: {}", e.toString());
		}
		return found;
	}

	/**
	 * When the song's folder last changed (a file saved in it, renamed or removed), as a number to compare, or null when there
	 * is no folder to look at. One small look at the disk: what tells that a .lrc may have been saved while the song plays.
	 */
	static @Nullable Long folderStamp(@Nullable String uri) {
		Path song = songFile(uri);
		Path folder = song == null ? null : song.getParent();
		if (folder == null) {
			return null;
		}
		try {
			return Files.readAttributes(folder, BasicFileAttributes.class).lastModifiedTime().to(TimeUnit.NANOSECONDS);
		} catch (IOException | SecurityException e) {
			return null;
		}
	}

	/** A file ending ("flac", "mp3"): a few letters or digits, so "2 - Song" in "Vol. 2 - Song" isn't one. */
	private static boolean ending(String s) {
		if (s.isEmpty() || s.length() > 5) {
			return false;
		}
		for (int i = 0; i < s.length(); i++) {
			if (!Character.isLetterOrDigit(s.charAt(i))) {
				return false;
			}
		}
		return true;
	}

	/**
	 * The song's file as this computer names it, or null for anything but a file address of this computer that goes straight
	 * to a file: no other machine's share, no ".." (also written "%2e%2e" or with an escaped slash).
	 */
	static @Nullable Path songFile(@Nullable String uri) {
		if (!isFileAddress(uri)) {
			return null;
		}
		String path;
		try {
			URI u = new URI(uri);
			String authority = u.getAuthority();
			if (authority != null && !authority.isEmpty() && !authority.equalsIgnoreCase("localhost")) {
				return null; // a file on another machine
			}
			path = u.getPath(); // %-escapes decoded as UTF-8: spaces, Hebrew, Japanese
		} catch (URISyntaxException e) {
			// A player that didn't escape its spaces ("file:///music/Band - Song.mp3"): the rest is the path as it is
			String rest = uri.substring("file://".length());
			if (rest.regionMatches(true, 0, "localhost/", 0, 10)) {
				rest = rest.substring("localhost".length());
			}
			path = rest;
		}
		if (path == null || !path.startsWith("/") || path.indexOf('\0') >= 0) {
			return null;
		}
		// "file:////server/share/x" is a path starting "//": Windows opens it as the network share \\server\share (another machine, and a
		// sign-in sent to it), so it is as foreign as "file://server/..." above
		if (path.startsWith("//") || path.indexOf('\\') >= 0 && java.io.File.separatorChar == '\\') {
			return null;
		}
		try {
			// Through a file URI so a Windows "/C:/music/x" becomes its drive path too (the tests run there)
			Path file = Path.of(new URI("file", null, path, null));
			if (!file.isAbsolute() || file.getFileName() == null) {
				return null;
			}
			for (Path part : file) {
				if (part.toString().equals("..")) {
					return null;
				}
			}
			return file;
		} catch (URISyntaxException | IllegalArgumentException | java.nio.file.FileSystemNotFoundException e) {
			return null;
		}
	}

	/** The file's text, or null when it isn't a plain file (a link, a folder, a pipe), is over the limit, or isn't text. */
	private static @Nullable String readFile(Path file) throws IOException {
		BasicFileAttributes attributes;
		try {
			attributes = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
		} catch (java.nio.file.NoSuchFileException e) {
			return null;
		}
		if (!attributes.isRegularFile() || attributes.size() > MAX_BYTES) {
			return null;
		}
		byte[] bytes;
		// Opened without following a link too: one swapped in since the check above fails here instead of being read
		try (InputStream in = Files.newInputStream(file, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
			bytes = in.readNBytes(MAX_BYTES + 1); // the file may have grown, or lie about its size
		}
		return bytes.length > MAX_BYTES ? null : decode(bytes);
	}

	/** UTF-8 (the usual, with or without its byte order mark), or UTF-16 (Notepad's "Unicode", with its mark or, spotted by its NULs, without); anything else isn't text we can read. */
	private static @Nullable String decode(byte[] bytes) {
		java.nio.charset.Charset charset = StandardCharsets.UTF_8;
		int skip = 0;
		if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFE && (bytes[1] & 0xFF) == 0xFF) {
			charset = StandardCharsets.UTF_16BE;
			skip = 2;
		} else if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xFE) {
			charset = StandardCharsets.UTF_16LE;
			skip = 2;
		} else if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xEF && (bytes[1] & 0xFF) == 0xBB && (bytes[2] & 0xFF) == 0xBF) {
			skip = 3; // Notepad's "UTF-8 with BOM": not part of the text, and the timed-lines check shouldn't rely on the parser dropping it
		} else if (bytes.length >= 4 && bytes[0] != 0 && bytes[1] == 0 && bytes[2] != 0 && bytes[3] == 0) {
			charset = StandardCharsets.UTF_16LE; // no mark, but "[\0" "0\0": a file's first line is "[" and digits (UTF-8 never has a NUL there)
		} else if (bytes.length >= 4 && bytes[0] == 0 && bytes[1] != 0 && bytes[2] == 0 && bytes[3] != 0) {
			charset = StandardCharsets.UTF_16BE;
		}
		try {
			return charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
					.decode(ByteBuffer.wrap(bytes, skip, bytes.length - skip)).toString();
		} catch (CharacterCodingException e) {
			return null;
		}
	}

	/** Whether the text has at least one timed lyric line (a file of only tags, or plain words, has none). */
	private static boolean timed(String text) {
		Lyrics lyrics = LrcParser.parseSynced(text);
		return lyrics.synced() && !lyrics.isEmpty();
	}
}
