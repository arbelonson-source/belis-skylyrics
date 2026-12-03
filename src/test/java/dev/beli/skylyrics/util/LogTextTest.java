package dev.beli.skylyrics.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.AccessDeniedException;
import org.junit.jupiter.api.Test;

class LogTextTest {
	@Test
	void linuxHomeBecomesTilde() {
		assertEquals("~/.config/skylyrics.json", LogText.redact("/home/alice/.config/skylyrics.json", "/home/alice"));
	}

	@Test
	void windowsHomeBecomesTilde() {
		assertEquals("~\\AppData\\skylyrics.json", LogText.redact("C:\\Users\\Alice\\AppData\\skylyrics.json", "C:\\Users\\Alice"));
	}

	@Test
	void windowsHomeWithForwardSlashesInTheText() {
		assertEquals("~/AppData/x.json", LogText.redact("C:/Users/Alice/AppData/x.json", "C:\\Users\\Alice"));
	}

	@Test
	void macHomeBecomesTilde() {
		assertEquals("~/Library/skylyrics.json", LogText.redact("/Users/alice/Library/skylyrics.json", "/Users/alice"));
	}

	@Test
	void pathOutsideHomeStaysAsIs() {
		assertEquals("/opt/game/skylyrics.json", LogText.redact("/opt/game/skylyrics.json", "/home/alice"));
	}

	@Test
	void anotherNameStartingTheSameIsNotCut() {
		assertEquals("/home/alicia/x", LogText.redact("/home/alicia/x", "/home/alice"));
		assertEquals("/home/bobby/x", LogText.redact("/home/bobby/x", "/home/bob"));
		assertEquals("~/x", LogText.redact("/home/bob/x", "/home/bob"));
	}

	@Test
	void homeAloneAndInTheMiddleOfText() {
		assertEquals("~", LogText.redact("/home/alice", "/home/alice"));
		assertEquals("Couldn't read ~/a.json: denied", LogText.redact("Couldn't read /home/alice/a.json: denied", "/home/alice"));
	}

	@Test
	void homeWithTrailingSeparatorAndEveryOccurrence() {
		assertEquals("a ~/x and ~/y", LogText.redact("a /home/alice/x and /home/alice/y", "/home/alice/"));
	}

	@Test
	void missingOrRootHomeChangesNothing() {
		assertEquals("/x/y", LogText.redact("/x/y", null));
		assertEquals("/x/y", LogText.redact("/x/y", ""));
		assertEquals("/x/y", LogText.redact("/x/y", "/"));
	}

	@Test
	void exceptionKeepsTypeAndFileNameButNotTheHome() {
		String home = System.getProperty("user.home");
		String text = LogText.of(new AccessDeniedException(home + "/.config/skylyrics.json"));
		assertTrue(text.startsWith("java.nio.file.AccessDeniedException: ~"), text);
		assertTrue(text.endsWith("skylyrics.json"), text);
		assertFalse(text.contains(home), text);
	}

	@Test
	void gateLogsOnceUntilReset() {
		OnceGate gate = new OnceGate();
		assertTrue(gate.shouldLog());
		assertFalse(gate.shouldLog());
		assertFalse(gate.shouldLog());
		gate.reset();
		assertTrue(gate.shouldLog());
		assertFalse(gate.shouldLog());
	}

	@Test
	void theLogKeepsTheTechnicalWordsBehindAPlainSentence() {
		String home = System.getProperty("user.home");
		Exception e = new java.io.IOException("Can't reach the internet or Spotify",
				new java.net.SocketException("Connection reset", new java.io.IOException(home + "/x")));
		assertEquals("java.io.IOException: Can't reach the internet or Spotify, caused by java.net.SocketException: Connection reset,"
				+ " caused by java.io.IOException: ~/x", LogText.chain(e));
		assertEquals("java.io.IOException", LogText.chain(new java.io.IOException()));
	}

	@Test
	void anotherPlayersHomeFolderIsCutToo() {
		assertEquals("~/.minecraft/config/x.json", LogText.scrub("/home/alice/.minecraft/config/x.json"));
		assertEquals("~\\AppData\\Roaming\\.minecraft\\x.json", LogText.scrub("C:\\Users\\Alice\\AppData\\Roaming\\.minecraft\\x.json"));
		assertEquals("~/Library/x", LogText.scrub("/Users/alice/Library/x"));
		assertEquals("Can't open ~/x.json (denied)", LogText.scrub("Can't open C:/Users/Alice Smith/x.json (denied)".replace("Alice Smith", "Alice")));
	}

	@Test
	void theRealHomeIsCutInEveryHelper() {
		String home = System.getProperty("user.home");
		java.io.IOException e = new java.io.IOException(home + "/.minecraft/x.json");
		assertFalse(LogText.scrub(home + "/a").contains(home));
		assertFalse(LogText.of(e).contains(home));
		assertFalse(LogText.chain(e).contains(home));
		assertFalse(LogText.of(java.nio.file.Path.of(home, "a", "b.json")).contains(home));
	}

	@Test
	void tokensAndCodesNeverReachTheLog() {
		String[] texts = {
			"HTTP 401: Bearer BQD_made_up_token_123 expired",
			"{\"access_token\":\"BQD_made_up_token_123\",\"refresh_token\":\"AQ_made_up_code\"}",
			"http://127.0.0.1:4381/callback?code=AQ_made_up_code&state=abc",
			"access_token=BQD_made_up_token_123&code_verifier=AQ_made_up_code",
			"Authorization: Bearer BQD_made_up_token_123",
		};
		for (String text : texts) {
			String out = LogText.scrub(text);
			assertFalse(out.contains("BQD_made_up_token_123"), out);
			assertFalse(out.contains("AQ_made_up_code"), out);
			assertFalse(LogText.of(new java.io.IOException(text)).contains("made_up"), out);
			assertFalse(LogText.chain(new java.io.IOException("x", new java.io.IOException(text))).contains("made_up"), out);
		}
		assertTrue(LogText.scrub("callback?code=AQ_made_up_code&state=abc").contains("state=abc"));
	}

	@Test
	void framesSayWhereWithoutAnythingPrivate() {
		Exception e = new IllegalStateException("/home/alice/secret");
		String where = LogText.frames(e, 3);
		org.junit.jupiter.api.Assertions.assertTrue(where.startsWith(" at LogTextTest.framesSayWhereWithoutAnythingPrivate:"), where);
		org.junit.jupiter.api.Assertions.assertFalse(where.contains("alice"), where);
		org.junit.jupiter.api.Assertions.assertEquals(2, where.split(" < ").length - 1, where);
	}

	// red if a refresh token inside JSON that is itself escaped in a log line (\"refresh_token\":\"...\") reaches the log
	@Test
	void tokensInEscapedJsonNeverReachTheLog() {
		String out = LogText.scrub("body=\"{\\\"refresh_token\\\":\\\"AQ_made_up_code\\\",\\\"access_token\\\":\\\"BQD_made_up_token_123\\\"}\"");
		assertFalse(out.contains("made_up"), out);
	}
}
