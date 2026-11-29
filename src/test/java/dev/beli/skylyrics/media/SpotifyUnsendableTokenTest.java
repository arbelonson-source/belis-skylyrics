package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A sign-in answer whose access token holds letters a request header can't carry (lone surrogates, a line break, a
 * NUL; found by the fuzz test) is a failed read that backs off and asks for a new token, like any answer that can't be
 * read. It was kept for its hour, and every poll in that hour failed out of Java's request builder instead.
 */
class SpotifyUnsendableTokenTest {
	private static final String ID = "0123456789abcdef0123456789abcdef";

	@Test
	void aTokenNoHeaderCanCarryIsAFailedReadAndTheNextTokenIsAsked(@TempDir Path dir) throws Exception {
		for (String odd : List.of("\ud800\ud800j)♪ di", "line\nbreak", "nul\u0000", "é中")) {
			Path login = dir.resolve("login.json");
			Files.writeString(login, "{\"clientId\":\"" + ID + "\",\"refreshToken\":\"r\",\"scopes\":\"\"}");
			SpotifyWebSource source = new SpotifyWebSource(() -> ID, login);
			source.forceSaves = false;
			SpotifyFuzzTest.FakeSpotify net = new SpotifyFuzzTest.FakeSpotify();
			JsonObject bad = new JsonObject();
			bad.addProperty("access_token", odd);
			bad.addProperty("expires_in", 3600);
			net.answer = request -> request.uri().getHost().startsWith("accounts")
					? new Object[] {200, net.tokenCalls == 1 ? bad.toString() : SpotifyFuzzTest.TOKEN}
					: new Object[] {200, SpotifyFuzzTest.PLAYING};
			source.useHttp(net);

			source.settle(System.nanoTime() - 400_000_000_000L);
			IOException e = assertThrows(IOException.class, source::poll, "token " + odd);
			assertEquals("Couldn't read your music player", MediaTracker.failureText(e), "token " + odd);

			// Due again after the wait: the bad token wasn't kept, so a new one is asked for and the song is read
			source.settle(System.nanoTime() - 400_000_000_000L);
			assertEquals("A Made-Up Song", source.poll().track().title(), "token " + odd);
			assertEquals(2, net.tokenCalls, "token " + odd);
		}
	}
}
