package dev.beli.skylyrics.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Clean-up of killed-game temp files must never touch a fresh file, another game's save, a folder or another name. */
class LeftoversSweepTest {
	@TempDir
	Path dir;
	private static final long NOW = 10L * 24 * 60 * 60 * 1000;

	private Path aged(String name, long ageMs) throws IOException {
		Path f = Files.writeString(dir.resolve(name), "x");
		Files.setLastModifiedTime(f, FileTime.fromMillis(NOW - ageMs));
		return f;
	}

	@Test
	void aDayIsAFullDayAndTheEdgeStaysWhereItIs() throws IOException {
		assertEquals(24L * 60 * 60 * 1000, Leftovers.AGE_MS);
		Path hour = aged("cfg.json.1.tmp", 60L * 60 * 1000);
		Path justUnder = aged("cfg.json.2.tmp", Leftovers.AGE_MS - 1);
		Path exact = aged("cfg.json.3.tmp", Leftovers.AGE_MS);
		Path over = aged("cfg.json.4.tmp", Leftovers.AGE_MS + 1);
		Path old = aged("cfg.json.5.tmp", 30L * 24 * 60 * 60 * 1000);
		assertEquals(2, Leftovers.cleanTemps(dir, "cfg.json", NOW));
		assertTrue(Files.exists(hour) && Files.exists(justUnder) && Files.exists(exact), "fresh files may be another game's save in progress");
		assertFalse(Files.exists(over));
		assertFalse(Files.exists(old));
	}

	@Test
	void onlyTheExactTempNamesGo() throws IOException {
		long old = 3L * Leftovers.AGE_MS;
		Path plain = aged("cfg.json.tmp", old);
		Path numbered = aged("cfg.json.123.tmp", old);
		Path otherDot = aged("cfgXjson.7.tmp", old); // '.' in the name is not a wildcard
		Path noDigits = aged("cfg.json..tmp", old);
		Path letters = aged("cfg.json.ab.tmp", old);
		Path noDot = aged("cfg.jsonXtmp", old); // the dot before tmp is a dot
		Path other = aged("other.json.1.tmp", old);
		Path longer = aged("my-cfg.json.1.tmp", old);
		Path suffix = aged("cfg.json.1.tmp.bak", old);
		assertEquals(2, Leftovers.cleanTemps(dir, "cfg.json", NOW));
		assertFalse(Files.exists(plain));
		assertFalse(Files.exists(numbered));
		for (Path keep : new Path[] {otherDot, noDigits, letters, noDot, other, longer, suffix}) {
			assertTrue(Files.exists(keep), keep.toString());
		}
	}

	@Test
	void aFolderWithATempNameIsLeftAlone() throws IOException {
		Path folder = Files.createDirectory(dir.resolve("cfg.json.1.tmp"));
		Files.setLastModifiedTime(folder, FileTime.fromMillis(NOW - 5 * Leftovers.AGE_MS));
		assertEquals(0, Leftovers.cleanTemps(dir, "cfg.json", NOW));
		assertTrue(Files.isDirectory(folder));
	}

	@Test
	void aLinkWithATempNameIsNotFollowedOrRemoved() throws IOException {
		Path target = aged("real.dat", 5 * Leftovers.AGE_MS);
		Path link = dir.resolve("cfg.json.1.tmp");
		try {
			Files.createSymbolicLink(link, target);
		} catch (IOException | UnsupportedOperationException e) {
			Assumptions.abort("no symbolic links here: " + e);
		}
		assertEquals(0, Leftovers.cleanTemps(dir, "cfg.json", NOW));
		assertTrue(Files.isSymbolicLink(link));
		assertTrue(Files.exists(target));
	}

	@Test
	void aLinkedFileCleansBothItsOwnFolderAndTheSharedOneAndCountsBoth() throws IOException {
		Path shared = Files.createDirectory(dir.resolve("shared"));
		Path game = Files.createDirectory(dir.resolve("game"));
		Path real = Files.writeString(shared.resolve("cfg.json"), "{}");
		Path link = game.resolve("cfg.json");
		try {
			Files.createSymbolicLink(link, real);
		} catch (IOException | UnsupportedOperationException e) {
			Assumptions.abort("no symbolic links here: " + e);
		}
		for (Path folder : new Path[] {game, shared}) {
			Path t = Files.writeString(folder.resolve("cfg.json.9.tmp"), "x");
			Files.setLastModifiedTime(t, FileTime.fromMillis(NOW - 3 * Leftovers.AGE_MS));
		}
		assertEquals(2, Leftovers.cleanTempsOf(link, NOW));
		assertFalse(Files.exists(game.resolve("cfg.json.9.tmp")));
		assertFalse(Files.exists(shared.resolve("cfg.json.9.tmp")));
		assertTrue(Files.exists(real));
	}

	@Test
	void aPlainFileWithoutAFolderCleansNothingAndDoesNotThrow() {
		assertEquals(0, Leftovers.cleanTempsOf(Path.of("cfg.json"), NOW));
		assertEquals(0, Leftovers.cleanTemps(dir.resolve("not-there"), "cfg.json", NOW));
	}
}
