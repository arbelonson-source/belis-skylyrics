package dev.beli.skylyrics.media;

import static java.nio.file.attribute.PosixFilePermission.OWNER_READ;
import static java.nio.file.attribute.PosixFilePermission.OWNER_WRITE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The sign-in file (and every copy or temp of it) holds a token: owner-only on Linux and Mac, and gone when signed out. */
class SpotifyLoginPrivateTest {
	private static final String ID = "0123456789abcdef0123456789abcdef";
	private static final Set<PosixFilePermission> OWNER_ONLY = EnumSet.of(OWNER_READ, OWNER_WRITE);

	@TempDir
	Path dir;

	private static void assumePosix(Path file) {
		Assumptions.assumeTrue(Files.getFileAttributeView(file, PosixFileAttributeView.class) != null, "POSIX permissions only");
	}

	private Path signInText(String name, String refresh, String perms) throws IOException {
		Path login = dir.resolve(name);
		Files.writeString(login, "{\"clientId\":\"" + ID + "\",\"refreshToken\":\"" + refresh + "\",\"scopes\":\"\"}");
		assumePosix(login);
		Files.setPosixFilePermissions(login, PosixFilePermissions.fromString(perms));
		return login;
	}

	private static JsonObject tokens(String refresh) {
		JsonObject tokens = new JsonObject();
		tokens.addProperty("access_token", "a");
		tokens.addProperty("refresh_token", refresh);
		tokens.addProperty("expires_in", 3600);
		return tokens;
	}

	@Test
	void aSignInOthersCouldReadIsClosedAtStart() throws IOException {
		// Restored from a backup or an archive, or copied by hand: nothing rewrites it until Spotify hands out a new token
		Path login = signInText("spotify-login.json", "r1", "rw-r--r--");
		SpotifyWebSource source = new SpotifyWebSource(() -> ID, login);
		assertEquals(SpotifyWebSource.Account.SIGNED_IN, source.account(), "still signed in");
		assertEquals(OWNER_ONLY, Files.getPosixFilePermissions(login));
	}

	@Test
	void theCopyOfADamagedSignInOthersCouldReadIsClosedToo() throws IOException {
		Path login = dir.resolve("spotify-login.json");
		Files.writeString(login, "{\"clientId\":\"" + ID + "\",\"refreshToken\":\"AQD-not-a-real-token");
		assumePosix(login);
		Files.setPosixFilePermissions(login, PosixFilePermissions.fromString("rw-rw-rw-"));
		new SpotifyWebSource(() -> ID, login);
		Path bad = dir.resolve("spotify-login.json.bad");
		assertTrue(Files.exists(bad), "the damaged file is kept");
		assertEquals(OWNER_ONLY, Files.getPosixFilePermissions(bad));
	}

	@Test
	void aSaveOverALooseOldFileIsOwnerOnlyAndLeavesNoTemp() throws IOException {
		Path login = signInText("spotify-login.json", "r1", "rw-rw-rw-");
		SpotifyWebSource source = new SpotifyWebSource(() -> ID, login);
		source.acceptAndSave(ID, tokens("r2"));
		assertEquals(OWNER_ONLY, Files.getPosixFilePermissions(login));
		try (Stream<Path> files = Files.list(dir)) {
			assertEquals(1, files.count(), "only the sign-in is left in the folder");
		}
		assertTrue(Files.readString(login).contains("r2"));
	}

	@Test
	void signingOutTriesAgainWhenTheFileIsHeldForAMoment() throws IOException {
		// Windows: antivirus, the indexer or OneDrive hold the file for a moment. A removal that gave up at the first
		// refusal left the token on the disk, and the next game started signed in again
		Path login = signInText("spotify-login.json", "r1", "rw-------");
		SpotifyWebSource source = new SpotifyWebSource(() -> ID, login);
		int[] calls = {0};
		source.remover = file -> {
			if (++calls[0] <= 2) {
				throw new AccessDeniedException(file.toString());
			}
			return Files.deleteIfExists(file);
		};
		source.signOut();
		assertTrue(source.awaitSaved(30_000));
		assertEquals(3, calls[0], "two refusals and the third try");
		assertFalse(Files.exists(login), "the sign-in file is gone");
	}
}
