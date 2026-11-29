package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The Spotify sign-in across the update and back: a file exactly as 0.8.0 (and 0.7.8) saved it keeps you signed in with
 * the song library, and the file this version saves after Spotify renews the sign-in is one v0.8.0's reader (its load and
 * account check, copied below) takes as signed in with the new token.
 */
class SignIn080FileTest {
	private static final String ID = "0123456789abcdef0123456789abcdef";

	@TempDir
	Path dir;

	/** v0.8.0's load and account check, as released: the three strings, and signed in when the token's app is the one in the settings. */
	private static boolean signedInFor080(String text, String clientId) {
		JsonObject json = JsonParser.parseString(text).getAsJsonObject();
		String refresh = json.has("refreshToken") && json.get("refreshToken").isJsonPrimitive() ? json.get("refreshToken").getAsString() : null;
		String client = json.has("clientId") && json.get("clientId").isJsonPrimitive() ? json.get("clientId").getAsString() : "";
		return SpotifyWebSource.validClientId(clientId) && refresh != null && clientId.equals(client);
	}

	@Test
	void a080SignInStaysSignedInWithTheLibraryAndTheRenewedOneWorksIn080() throws Exception {
		Path login = dir.resolve("spotify-login.json");
		// 0.8.0 wrote JsonObject.toString(): one line, these three fields, the scopes as Spotify granted them
		Files.writeString(login, "{\"clientId\":\"" + ID + "\",\"refreshToken\":\"AQD-old-refresh\",\"scopes\":\"" + SpotifyWebSource.SCOPES + "\"}");
		SpotifyWebSource source = new SpotifyWebSource(() -> ID, login);
		assertEquals(SpotifyWebSource.Account.SIGNED_IN, source.account());
		assertTrue(source.canBrowse(), "the song library's playlists stay open");

		JsonObject renewed = new JsonObject();
		renewed.addProperty("access_token", "BQ-new-access");
		renewed.addProperty("refresh_token", "AQD-new-refresh");
		renewed.addProperty("expires_in", 3600);
		renewed.addProperty("scope", SpotifyWebSource.SCOPES);
		source.acceptAndSave(ID, renewed);

		String saved = Files.readString(login);
		JsonObject json = JsonParser.parseString(saved).getAsJsonObject();
		assertEquals(java.util.Set.of("clientId", "refreshToken", "scopes"), json.keySet(), saved);
		assertEquals("AQD-new-refresh", json.get("refreshToken").getAsString());
		assertEquals(SpotifyWebSource.SCOPES, json.get("scopes").getAsString());
		assertTrue(signedInFor080(saved, ID), "back in 0.8.0 you are still signed in, with the renewed token");
	}
}
