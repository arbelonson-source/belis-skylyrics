package dev.beli.skylyrics.util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.regex.Pattern;

/** Cleans up the unique temp files a killed game left behind (Files.createTempFile names: base, a number, suffix). */
public final class Leftovers {
	public static final long AGE_MS = 24L * 60 * 60 * 1000;

	private Leftovers() {
	}

	/**
	 * Deletes files in the folder named exactly {@code <base>.<digits>.tmp} that are over a day old, and {@code <base>.tmp}:
	 * the one name 0.8.0 and older saved the settings, the Spotify sign-in and the Windows helper through, which nothing
	 * replaces any more (the sign-in's holds a token). A fresh one may be another game's save in progress, and nothing else
	 * is touched. Returns how many were deleted; never throws.
	 */
	public static int cleanTemps(Path dir, String base, long nowMs) {
		return cleanTemps(dir, Pattern.compile(Pattern.quote(base) + "(\\.\\d+)?\\.tmp"), nowMs);
	}

	/**
	 * {@link #cleanTemps(Path, String, long)} for the temp files of saving {@code file}: next to it, and, for a file linked
	 * to a shared copy, next to that copy, where its saves make them ({@link SafeFile#writeTarget}). Never throws.
	 */
	public static int cleanTempsOf(Path file, long nowMs) {
		Path dir = file.getParent();
		if (dir == null || file.getFileName() == null) {
			return 0;
		}
		String base = file.getFileName().toString();
		int deleted = cleanTemps(dir, base, nowMs);
		Path shared = SafeFile.writeTarget(file).getParent();
		if (shared != null && !shared.equals(dir)) {
			deleted += cleanTemps(shared, base, nowMs);
		}
		return deleted;
	}

	/** {@link #cleanTemps(Path, String, long)} for files whose whole name matches {@code name}, for temp names used before. */
	public static int cleanTemps(Path dir, Pattern name, long nowMs) {
		int deleted = 0;
		try (var files = Files.newDirectoryStream(dir)) {
			for (Path f : files) {
				if (!name.matcher(f.getFileName().toString()).matches()) {
					continue;
				}
				try {
					if (Files.isRegularFile(f, LinkOption.NOFOLLOW_LINKS) && nowMs - Files.getLastModifiedTime(f).toMillis() > AGE_MS
							&& Files.deleteIfExists(f)) {
						deleted++;
					}
				} catch (IOException | RuntimeException e) {
					// in use or not ours to remove: next start
				}
			}
		} catch (IOException | RuntimeException e) {
			// no folder yet
		}
		return deleted;
	}
}
