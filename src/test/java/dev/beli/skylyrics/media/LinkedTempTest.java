package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.beli.skylyrics.util.Leftovers;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A Recently heard list or a Spotify sign-in linked to a shared copy (Prism or MultiMC instances) is saved through a temp
 * file next to the shared copy, so a game killed mid-save leaves it there, not next to the link. It is cleaned up at the
 * next start like one next to the file itself: a day old, and only that exact name.
 */
class LinkedTempTest {
	@TempDir
	Path dir;

	private static void link(Path link, Path target) throws IOException {
		Files.createDirectories(link.getParent());
		try {
			Files.createSymbolicLink(link, target);
		} catch (IOException | UnsupportedOperationException e) {
			Assumptions.abort("no symbolic links here: " + e);
		}
	}

	private static Path aged(Path p) throws IOException {
		Files.writeString(p, "{");
		Files.setLastModifiedTime(p, FileTime.fromMillis(System.currentTimeMillis() - 2 * Leftovers.AGE_MS));
		return p;
	}

	@Test
	void aKilledHeardSavesTempNextToTheSharedListIsCleanedAtStart() throws IOException {
		Path shared = dir.resolve("shared").resolve("heard.json");
		Files.createDirectories(shared.getParent());
		Files.writeString(shared, "{\"songs\":[]}");
		Path mine = dir.resolve("instance").resolve("config").resolve("skylyrics").resolve("heard.json");
		link(mine, shared);
		Path old = aged(shared.resolveSibling("heard.json.123456789.tmp"));
		Path fresh = shared.resolveSibling("heard.json.987654321.tmp"); // maybe another game saving right now
		Files.writeString(fresh, "{");
		Path notOurs = aged(shared.resolveSibling("notes.json.123.tmp"));

		new HeardLibrary(mine, () -> true, HeardLibrary.NO_OPENER);

		assertTrue(Files.notExists(old), "the day-old temp file next to the shared list is gone");
		assertTrue(Files.exists(fresh), "a fresh one is left alone");
		assertTrue(Files.exists(notOurs), "another file's temp is left alone");
		assertTrue(Files.isSymbolicLink(mine) && Files.exists(shared));
	}

	@Test
	void aKilledSignInSavesTempNextToTheSharedSignInIsCleanedAtStart() throws IOException {
		Path shared = dir.resolve("shared").resolve("spotify-login.json");
		Files.createDirectories(shared.getParent());
		Files.writeString(shared, "{}");
		Path mine = dir.resolve("instance").resolve("config").resolve("skylyrics").resolve("spotify-login.json");
		link(mine, shared);
		Path old = aged(shared.resolveSibling("spotify-login.json.123456789.tmp"));
		Path fresh = shared.resolveSibling("spotify-login.json.987654321.tmp");
		Files.writeString(fresh, "{");

		new SpotifyWebSource(() -> "", mine);

		assertTrue(Files.notExists(old), "the day-old temp file next to the shared sign-in is gone");
		assertTrue(Files.exists(fresh), "a fresh one is left alone");
		assertTrue(Files.isSymbolicLink(mine) && Files.exists(shared));
	}
}
