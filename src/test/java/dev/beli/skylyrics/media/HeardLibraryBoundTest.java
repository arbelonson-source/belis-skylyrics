package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.util.SafeFile;
import dev.beli.skylyrics.SameOnEveryVersion;

/** The "Recently heard" file stays small however long the game is played and however long the song names are. */
@SameOnEveryVersion
class HeardLibraryBoundTest {
	@TempDir
	Path dir;

	/** A song whose every field is as long as the mod lets it be, in a script that takes three bytes a letter. */
	private static Track hugeSong(int n) {
		String cjk = ("歌" + n).repeat(1).concat("曲".repeat(499 - String.valueOf(n).length()));
		String url = "https://example.test/" + "a".repeat(900) + n;
		return new Track(cjk, cjk, cjk, 200_000, url, "mpv", url);
	}

	@Test
	void aListOfTheLongestPossibleSongsIsStillReadBackAfterARestart() throws IOException {
		Path file = dir.resolve("heard.json");
		HeardLibrary lib = new HeardLibrary(file, () -> true, HeardLibrary.NO_OPENER);
		for (int i = 0; i < 260; i++) {
			lib.record(hugeSong(i));
		}
		lib.flush();
		long bytes = Files.size(file);
		assertTrue(bytes <= SafeFile.MAX_SMALL_FILE, "the file is " + bytes + " bytes, more than a game accepts back (" + SafeFile.MAX_SMALL_FILE + ")");
		var again = HeardLibrary.read(file);
		assertFalse(again.isEmpty(), "after a restart the whole list was thrown away as 'too big to be ours'");
		assertFalse(Files.exists(dir.resolve("heard.json.bad")), "a list we wrote ourselves is not damage");
		assertEquals(lib.size(), again.size(), "what the game shows and what the file holds agree");
		assertTrue(again.getFirst().title().startsWith("歌259"), "the newest songs are the ones kept");
	}

	/** Two games on one folder, each saving as songs come in: a reader never sees half a file, and the end result is a whole list. */
	@Test
	void twoGamesSavingAtOnceNeverLeaveAHalfFile() throws Exception {
		Path file = dir.resolve("heard.json");
		HeardLibrary a = new HeardLibrary(file, () -> true, HeardLibrary.NO_OPENER);
		HeardLibrary b = new HeardLibrary(file, () -> true, HeardLibrary.NO_OPENER);
		java.util.concurrent.atomic.AtomicBoolean done = new java.util.concurrent.atomic.AtomicBoolean();
		java.util.concurrent.atomic.AtomicInteger reads = new java.util.concurrent.atomic.AtomicInteger();
		java.util.List<String> broken = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
		Thread reader = new Thread(() -> {
			while (!done.get()) {
				try {
					String text = Files.readString(file);
					reads.incrementAndGet();
					var root = com.google.gson.JsonParser.parseString(text).getAsJsonObject();
					root.getAsJsonArray("songs");
				} catch (java.nio.file.NoSuchFileException e) {
					// not made yet
				} catch (java.nio.file.AccessDeniedException e) {
					// Windows holds the file for a moment while the other game replaces it; the game's own reader tries again
				} catch (Exception e) {
					broken.add(e.toString());
				}
			}
		});
		reader.start();
		for (int i = 0; i < 80; i++) {
			a.record(new Track("A song " + i, "Band A", "", 1, "", "mpv"));
			b.record(new Track("B song " + i, "Band B", "", 1, "", "mpv"));
		}
		a.flush();
		b.flush();
		done.set(true);
		reader.join();
		assertTrue(reads.get() > 0);
		assertTrue(broken.isEmpty(), "a reader saw a half-written file: " + broken);
		var saved = HeardLibrary.read(file);
		assertFalse(saved.isEmpty());
		assertTrue(saved.size() <= HeardLibrary.CAP);
		assertFalse(Files.exists(dir.resolve("heard.json.bad")), "no damage, so no copy");
		try (var left = Files.list(dir)) {
			assertEquals(java.util.List.of("heard.json"), left.map(p -> p.getFileName().toString()).toList(), "no temp files left behind");
		}
	}
}
