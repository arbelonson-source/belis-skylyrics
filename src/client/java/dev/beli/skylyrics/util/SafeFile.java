package dev.beli.skylyrics.util;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.CopyOption;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Moves a finished temp file over its real file. On Windows, antivirus, the search indexer or
 * OneDrive often hold the target open for a moment (a scan can take half a second), which makes the move fail; trying
 * again a few times with growing pauses nearly always works. Some file systems (network drives,
 * FAT/exFAT sticks) can't do atomic moves at all, so those get a plain replace instead.
 */
public final class SafeFile {
	/** Total tries, including the first. */
	public static final int TRIES = 6;
	/** The first pause between tries; each later one is twice as long (25, 50, 100, 200, 400 ms), under a second in all. */
	public static final long PAUSE_MS = 25;

	/** The move itself, so tests can make it fail. */
	@FunctionalInterface
	public interface Mover {
		void move(Path from, Path to, CopyOption... options) throws IOException;
	}

	/** Removes a file (true if it was there); a seam so tests can make the removal fail. */
	@FunctionalInterface
	public interface Remover {
		boolean remove(Path file) throws IOException;
	}

	/** Reads a file's text; a seam so tests can make the read fail. */
	@FunctionalInterface
	public interface Reader {
		String read(Path file) throws IOException;
	}

	/** Tries when reading a file at start-up, and the pause between them (a lock often lets go within a moment). */
	public static final int READ_TRIES = 3;
	public static final long READ_PAUSE_MS = 150;

	private SafeFile() {
	}

	/** Reads a text file, trying again a few times when it can't be read (a lock on Windows). Throws the last error; a file that isn't valid UTF-8 or is missing throws at once. */
	public static String readText(Path file) throws IOException {
		return readText(file, f -> Files.readString(f, java.nio.charset.StandardCharsets.UTF_8), READ_TRIES, READ_PAUSE_MS);
	}

	public static String readText(Path file, Reader reader, int tries, long pauseMs) throws IOException {
		IOException last = null;
		for (int i = 0; i < tries; i++) {
			try {
				return reader.read(file);
			} catch (java.nio.charset.CharacterCodingException | java.nio.file.NoSuchFileException e) {
				throw e; // not a lock: the file is damaged (not UTF-8) or gone, trying again changes nothing
			} catch (IOException e) {
				last = e;
				if (i + 1 < tries && pauseMs > 0) {
					try {
						Thread.sleep(pauseMs);
					} catch (InterruptedException ie) {
						Thread.currentThread().interrupt();
						break;
					}
				}
			}
		}
		throw last != null ? last : new IOException("Couldn't read " + file);
	}

	/** The first free {@code <name>.bad}, {@code .bad.1} to {@code .bad.9}, or null when all ten are taken. */
	private static Path freeBadName(Path file) {
		Path target = file.resolveSibling(file.getFileName() + ".bad");
		for (int i = 1; Files.exists(target) && i <= 9; i++) {
			target = file.resolveSibling(file.getFileName() + ".bad." + i);
		}
		return Files.exists(target) ? null : target;
	}

	/**
	 * Moves a file nobody can read aside, to {@code <name>.bad} or, when that exists, the first free {@code <name>.bad.1} to
	 * {@code .bad.9}, so no earlier copy is destroyed. Returns where it went; throws when it can't be moved.
	 */
	public static Path moveAside(Path file) throws IOException {
		Path target = freeBadName(file);
		if (target == null) {
			throw new IOException("No free name to move " + file + " aside");
		}
		Files.move(file, target);
		return target;
	}

	/**
	 * Copies a damaged file to {@code <name>.bad} so a reset never costs the original. An earlier copy is never
	 * overwritten: the new one goes to the first free {@code .bad.1} to {@code .bad.9}, and when all ten are taken it
	 * replaces the oldest one (by modified time). Returns the copy that holds the file's bytes, new or made before.
	 */
	public static Path keepBad(Path file) throws IOException {
		Path earlier = copyOf(file);
		if (earlier != null) {
			return earlier;
		}
		Path target = freeBadName(file);
		if (target == null) {
			Path oldest = null;
			long oldestTime = Long.MAX_VALUE;
			for (int i = 0; i <= 9; i++) {
				Path p = file.resolveSibling(file.getFileName() + (i == 0 ? ".bad" : ".bad." + i));
				long time = Files.getLastModifiedTime(p).toMillis();
				if (time < oldestTime) {
					oldest = p;
					oldestTime = time;
				}
			}
			target = oldest;
		}
		Files.copy(file, target, StandardCopyOption.REPLACE_EXISTING);
		return target;
	}

	/** The {@code .bad} copy that already holds exactly these bytes, or null (a copy that vanishes or can't be read doesn't count). */
	private static Path copyOf(Path file) throws IOException {
		long size = Files.size(file);
		for (int i = 0; i <= 9; i++) {
			Path p = file.resolveSibling(file.getFileName() + (i == 0 ? ".bad" : ".bad." + i));
			try {
				if (Files.size(p) == size && Files.mismatch(file, p) == -1) {
					return p;
				}
			} catch (IOException e) {
				// no such copy, gone since, or one that can't be read (locked, a folder): it isn't this one, look on
			}
		}
		return null;
	}

	/** A settings-sized file (heard list, sign-in) bigger than this is not ours: reading it whole could run the game out of memory. */
	public static final long MAX_SMALL_FILE = 1_000_000;

	/**
	 * The settings file's limit. A real one is about 30 KB with 500 song timings; the worst the game can write (500 timings
	 * with the longest keys, in 3-byte characters) is about 1.5 MB, over {@link #MAX_SMALL_FILE}, so it has its own.
	 */
	public static final long MAX_SETTINGS_FILE = 10_000_000;

	/** True when the file is bigger than {@link #MAX_SMALL_FILE}; false when it can't be sized (the read will say why). */
	public static boolean tooBig(Path file) {
		return tooBig(file, MAX_SMALL_FILE);
	}

	/** True when the file is bigger than {@code limit} bytes; false when it can't be sized (the read will say why). */
	public static boolean tooBig(Path file, long limit) {
		try {
			return Files.size(file) > limit;
		} catch (IOException e) {
			return false;
		}
	}

	/**
	 * Writes text into the (existing) temp file and forces it to the disk before returning, so a rename that follows can't
	 * survive a crash or power cut as a zero-length file. For files whose loss would hurt (settings, sign-in); not for caches.
	 */
	public static void writeDurably(Path tmp, String text) throws IOException {
		writeDurably(tmp, text, true);
	}

	/**
	 * As {@link #writeDurably(Path, String)}, forced to the disk only when {@code force} is true. Always true in the game;
	 * false is for tests that save hundreds of times to check something else, where a slow or busy disk (a shared Windows
	 * build machine) made each forced write take long enough to run the test out of time.
	 */
	public static void writeDurably(Path tmp, String text, boolean force) throws IOException {
		byte[] bytes = text.getBytes(java.nio.charset.StandardCharsets.UTF_8);
		try (java.nio.channels.FileChannel channel = java.nio.channels.FileChannel.open(tmp,
				java.nio.file.StandardOpenOption.WRITE, java.nio.file.StandardOpenOption.TRUNCATE_EXISTING)) {
			java.nio.ByteBuffer buffer = java.nio.ByteBuffer.wrap(bytes);
			while (buffer.hasRemaining()) {
				channel.write(buffer);
			}
			if (force) {
				channel.force(true);
			}
		}
	}

	/**
	 * Forces a finished file's bytes onto the disk, however they were written (streamed, through a handle that is closed
	 * now), so a rename that follows can't survive a crash or power cut as a zero-length or half-written file. Nothing is
	 * read: the bytes are already in the file. Throws when the system can't (then the file must not take another's place).
	 */
	public static void force(Path file) throws IOException {
		try (java.nio.channels.FileChannel channel = java.nio.channels.FileChannel.open(file, java.nio.file.StandardOpenOption.WRITE)) {
			channel.force(true);
		}
	}

	/**
	 * Forces a folder's names (a file just renamed into it) onto the disk, where the system lets a folder be opened for that:
	 * Linux and macOS. Windows can't open a folder so (NTFS keeps its own log of names). True when it was done; never throws.
	 */
	public static boolean forceFolder(Path folder) {
		try (java.nio.channels.FileChannel channel = java.nio.channels.FileChannel.open(folder, java.nio.file.StandardOpenOption.READ)) {
			channel.force(true);
			return true;
		} catch (IOException | RuntimeException e) {
			return false;
		}
	}

	/**
	 * Where a save of {@code file} has to go. A file that is a link (players share one settings file or sign-in between
	 * game folders that way) is saved where the link points, so it stays a link: moving a temp file over the link itself
	 * would put a plain file in its place, and the other game folders would stop seeing changes. The temp file belongs next
	 * to what this returns, so the move stays on one drive. A link to a file not made yet gives where it will be made; a
	 * link that leads nowhere, and any other file, is itself.
	 */
	public static Path writeTarget(Path file) {
		if (!Files.isSymbolicLink(file)) {
			return file;
		}
		try {
			return file.toRealPath();
		} catch (IOException | RuntimeException e) {
			return notYetMade(file);
		}
	}

	/**
	 * Where a link to a file that isn't there yet points (the links were made first and the game started after, or the
	 * shared file was deleted to start over): the save makes the file there, in the folder the link names. A link into a
	 * folder that isn't there (a drive not plugged in), or a loop of links, is itself: the save makes a plain file, as before.
	 */
	private static Path notYetMade(Path link) {
		try {
			Path at = link;
			for (int hops = 0; hops < 40 && Files.isSymbolicLink(at); hops++) {
				at = at.resolveSibling(Files.readSymbolicLink(at)); // a relative link is read from its own folder
			}
			Path folder = at.getParent();
			if (folder != null && at.getFileName() != null && !Files.isSymbolicLink(at) && Files.isDirectory(folder)
					&& Files.notExists(at, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
				return folder.toRealPath().resolve(at.getFileName());
			}
		} catch (IOException | RuntimeException e) {
			// can't be followed: as before
		}
		return link;
	}

	/** Removes a file, trying again a few times with growing pauses when it is held for a moment (see {@link #TRIES}). Throws the last error. */
	public static void remove(Path file) throws IOException {
		remove(file, Files::deleteIfExists, TRIES, PAUSE_MS);
	}

	public static void remove(Path file, Remover remover, int tries, long pauseMs) throws IOException {
		IOException last = null;
		for (int failures = 0; failures < tries; ) {
			try {
				remover.remove(file);
				return;
			} catch (java.nio.file.DirectoryNotEmptyException e) {
				throw e; // not a lock: a folder with things in it, waiting changes nothing
			} catch (IOException e) {
				last = e;
				failures++;
				if (failures < tries && pauseMs > 0) {
					try {
						Thread.sleep(pauseMs << Math.min(failures - 1, 10));
					} catch (InterruptedException ie) {
						Thread.currentThread().interrupt();
						break;
					}
				}
			}
		}
		throw last != null ? last : new IOException("Couldn't remove " + file);
	}

	/** Replaces target with tmp. If it can't be done, tmp is deleted and the last error is thrown. */
	public static void replace(Path tmp, Path target) throws IOException {
		replace(tmp, target, Files::move, TRIES, PAUSE_MS);
	}

	public static void replace(Path tmp, Path target, Mover mover, int tries, long pauseMs) throws IOException {
		boolean atomic = true;
		IOException last = null;
		int failures = 0;
		while (failures < tries) {
			try {
				if (atomic) {
					mover.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
				} else {
					mover.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
				}
				return;
			} catch (AtomicMoveNotSupportedException e) {
				last = e;
				if (!atomic) {
					failures++;
				}
				atomic = false; // this file system can't; don't spend a try on finding that out
			} catch (IOException e) {
				last = e;
				failures++;
				if (failures < tries && pauseMs > 0) {
					try {
						Thread.sleep(pauseMs << Math.min(failures - 1, 10));
					} catch (InterruptedException ie) {
						Thread.currentThread().interrupt();
						break;
					}
				}
			}
		}
		try {
			Files.deleteIfExists(tmp);
		} catch (IOException ignored) {
			// nothing more to do; the original error is the one worth reporting
		}
		throw last != null ? last : new IOException("Couldn't replace " + target);
	}
}
