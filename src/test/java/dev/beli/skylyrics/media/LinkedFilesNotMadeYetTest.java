package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The usual way to start sharing the Recently heard list or the Spotify sign-in: link each game folder's file to the shared
 * place first, then start a game. The first save makes the shared file and the link stays a link; it used to put a file
 * of its own in the link's place, so the game folders never shared it.
 */
class LinkedFilesNotMadeYetTest {
	private static final String ID = "0123456789abcdef0123456789abcdef";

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

	@Test
	void theHeardListMakesTheSharedFile() throws Exception {
		Path shared = dir.resolve("shared").resolve("heard.json");
		Files.createDirectories(shared.getParent());
		Path mine = dir.resolve("instance").resolve(".cache").resolve("skylyrics").resolve("heard.json");
		link(mine, shared);

		assertTrue(HeardLibrary.write(mine, List.of(new HeardLibrary.Entry("Song", "Artist", "", 1000, "", "uri:song", "mpv"))));

		assertTrue(Files.isSymbolicLink(mine), "the link is still a link");
		assertEquals(List.of("Song"), HeardLibrary.read(shared).stream().map(HeardLibrary.Entry::title).toList());
	}

	@Test
	void theSpotifySignInMakesTheSharedFile() throws Exception {
		Path shared = dir.resolve("shared").resolve("spotify-login.json");
		Files.createDirectories(shared.getParent());
		Path mine = dir.resolve("instance").resolve(".cache").resolve("skylyrics").resolve("spotify-login.json");
		link(mine, shared);

		SpotifyWebSource source = new SpotifyWebSource(() -> ID, mine);
		com.google.gson.JsonObject next = new com.google.gson.JsonObject();
		next.addProperty("access_token", "a");
		next.addProperty("refresh_token", "r2");
		source.acceptAndSave(ID, next);

		assertTrue(Files.isSymbolicLink(mine), "the link is still a link");
		assertTrue(Files.isRegularFile(shared) && Files.readString(shared).contains("\"r2\""), "the shared sign-in was made with the token");
	}

	/**
	 * A game killed while it saves leaves its temp file where the save makes it: next to the shared copy, not next to the
	 * link. That folder's day-old ones go as the next game starts, as the settings' do; the sign-in's holds the token.
	 */
	@Test
	void aKilledSavesTempFileNextToTheSharedHeardListIsCleanedUp() throws Exception {
		Path shared = dir.resolve("shared").resolve("heard.json");
		Files.createDirectories(shared.getParent());
		Path mine = dir.resolve("instance").resolve(".cache").resolve("skylyrics").resolve("heard.json");
		link(mine, shared);
		assertTrue(HeardLibrary.write(mine, List.of(new HeardLibrary.Entry("Song", "Artist", "", 1000, "", "uri:song", "mpv"))));
		Path old = shared.resolveSibling("heard.json.123456789.tmp");
		Path fresh = shared.resolveSibling("heard.json.987654321.tmp"); // maybe another game saving right now
		dayOld(old, fresh);

		HeardLibrary.load(mine, dev.beli.skylyrics.util.SafeFile::readText, 1, 0);

		assertTrue(Files.notExists(old), "the day-old temp file next to the shared list is gone");
		assertTrue(Files.exists(fresh), "a fresh one is left alone");
		assertTrue(Files.isSymbolicLink(mine) && Files.exists(shared));
	}

	@Test
	void aKilledSavesTempFileNextToTheSharedSpotifySignInIsCleanedUp() throws Exception {
		Path shared = dir.resolve("shared").resolve("spotify-login.json");
		Files.createDirectories(shared.getParent());
		Path mine = dir.resolve("instance").resolve(".cache").resolve("skylyrics").resolve("spotify-login.json");
		link(mine, shared);
		com.google.gson.JsonObject next = new com.google.gson.JsonObject();
		next.addProperty("access_token", "a");
		next.addProperty("refresh_token", "r2");
		new SpotifyWebSource(() -> ID, mine).acceptAndSave(ID, next);
		Path old = shared.resolveSibling("spotify-login.json.123456789.tmp");
		Path fresh = shared.resolveSibling("spotify-login.json.987654321.tmp");
		dayOld(old, fresh);

		new SpotifyWebSource(() -> ID, mine);

		assertTrue(Files.notExists(old), "the day-old temp file next to the shared sign-in is gone");
		assertTrue(Files.exists(fresh), "a fresh one is left alone");
		assertTrue(Files.isSymbolicLink(mine) && Files.exists(shared));
	}

	/** Writes both temp files, {@code old} as left a couple of days ago. */
	private static void dayOld(Path old, Path fresh) throws IOException {
		Files.writeString(old, "{");
		Files.writeString(fresh, "{");
		Files.setLastModifiedTime(old, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() - 2 * dev.beli.skylyrics.util.Leftovers.AGE_MS));
	}
}
