package dev.beli.skylyrics.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Players paste latest.log in public: no token, sign-in code or other home folder may get through scrub. */
class LogTextSweepTest {
	@Test
	void everyKindOfSecretFieldIsHidden() {
		for (String name : new String[] {"access_token", "refresh_token", "id_token", "code_verifier", "client_secret", "code", "token"}) {
			String line = LogText.scrub("sent " + name + "=abcdefgh12345 done");
			assertEquals("sent " + name + "=<hidden> done", line, name);
			assertEquals("{\"" + name + "\":\"<hidden>\"}", LogText.scrub("{\"" + name + "\":\"abcdefgh12345\"}"), name);
		}
	}

	@Test
	void theFieldNameCanBeInAnyCase() {
		assertEquals("ACCESS_TOKEN=<hidden>", LogText.scrub("ACCESS_TOKEN=abcdefgh12345"));
		assertEquals("Code=<hidden>", LogText.scrub("Code=abcdefgh12345"));
	}

	@Test
	void escapedQuotesAndColonFormsAreHiddenToo() {
		String escaped = LogText.scrub("body {\\\"refresh_token\\\":\\\"abcdefgh12345\\\"}");
		assertTrue(escaped.startsWith("body {\\\"refresh_token\\\":\\\"<hidden>"), escaped);
		assertFalse(escaped.contains("abcdefgh"), escaped);
		assertEquals("token : <hidden>", LogText.scrub("token : abcdefgh12345"));
		assertEquals("\"token\"=<hidden>", LogText.scrub("\"token\"=abcdefgh12345"));
	}

	@Test
	void aValueOfExactlyEightCharactersIsHiddenAndSevenIsNot() {
		assertEquals("code=<hidden>", LogText.scrub("code=12345678"));
		assertEquals("code=1234567", LogText.scrub("code=1234567"));
	}

	@Test
	void theValueStopsAtTheNextFieldOrBracket() {
		assertEquals("code=<hidden>&state=xyz", LogText.scrub("code=abcdefgh12345&state=xyz"));
		assertEquals("token=<hidden>,next=1", LogText.scrub("token=abcdefgh12345,next=1"));
		assertEquals("token=<hidden>;next=1", LogText.scrub("token=abcdefgh12345;next=1"));
		assertEquals("{token=<hidden>}", LogText.scrub("{token=abcdefgh12345}"));
		assertEquals("token=<hidden> next", LogText.scrub("token=abcdefgh12345 next"));
	}

	@Test
	void aShortValueBeforeAnAmpersandIsNotRunTogetherWithTheNextField() {
		assertEquals("code=12&state=abcdefghij", LogText.scrub("code=12&state=abcdefghij"));
	}

	@Test
	void wordsThatOnlyEndInAFieldNameAreNotHidden() {
		assertEquals("barcode=12345678901", LogText.scrub("barcode=12345678901"));
		assertEquals("mytoken=abcdefgh12345", LogText.scrub("mytoken=abcdefgh12345"));
	}

	@Test
	void bearerAndBasicHeadersAreHiddenWhateverTheSpacing() {
		assertEquals("Authorization: Bearer <hidden>", LogText.scrub("Authorization: Bearer abc.def-ghi_jkl=="));
		assertEquals("Authorization: Basic <hidden>", LogText.scrub("Authorization: Basic dXNlcjpwYXNz"));
		assertEquals("Bearer <hidden>", LogText.scrub("Bearer    abc123xyz"));
		assertEquals("Bearer <hidden>", LogText.scrub("Bearer\tabc123xyz"));
		assertEquals("bearer <hidden> end", LogText.scrub("bearer a-b-c-d-e end"), "a dash inside a token does not end it");
	}

	@Test
	void anotherPlayersHomeInAnyStyleBecomesTilde() {
		assertEquals("at ~/x", LogText.scrub("at /HOME/Bob/x"));
		assertEquals("at ~/Library", LogText.scrub("at /users/bob/Library"));
		assertEquals("at ~\\AppData", LogText.scrub("at c:\\users\\Bob\\AppData"));
		assertEquals("at ~\\AppData", LogText.scrub("at C:\\\\Users\\\\Bob\\AppData"), "doubled backslashes as in an escaped message");
		assertEquals("at ~/AppData", LogText.scrub("at C:/Users/Bob/AppData"));
		assertEquals("at ~\\x", LogText.scrub("at C:\\\\Users\\Bob\\x"));
	}

	@Test
	void theNameEndsAtAQuoteOrColonSoTheRestOfTheLineSurvives() {
		assertEquals("path \"~\" next", LogText.scrub("path \"/home/bob\" next"));
		assertEquals("~:/usr/lib", LogText.scrub("/home/bob:/usr/lib"));
		assertEquals("'~' and <~>", LogText.scrub("'/home/bob' and </home/bob>"));
		assertEquals("~ rest", LogText.scrub("/home/bob rest"));
	}

	@Test
	void theRealHomeIsHiddenEvenWhereItIsNotUnderHomeOrUsers() {
		String old = System.getProperty("user.home");
		try {
			System.setProperty("user.home", "/srv/odd/alice");
			assertEquals("open ~/skylyrics.json", LogText.scrub("open /srv/odd/alice/skylyrics.json"));
		} finally {
			System.setProperty("user.home", old);
		}
	}

	@Test
	void aPathAndAnExceptionAreScrubbed() {
		String home = "/home/zed";
		String old = System.getProperty("user.home");
		try {
			// Built as a Path, so on Windows it has the same backslashes as the path below, like a real Windows home.
			System.setProperty("user.home", java.nio.file.Path.of("/srv/odd/zed").toString());
			assertFalse(LogText.of(java.nio.file.Path.of("/srv/odd/zed/a.json")).contains("zed"));
			assertFalse(LogText.of(new java.io.IOException(home + "/a token=abcdefgh12345")).contains("abcdefgh12345"));
			assertEquals("null", LogText.of((java.nio.file.Path) null));
		} finally {
			System.setProperty("user.home", old);
		}
	}

	@Test
	void aCauseChainIsScrubbedAndStopsAfterSixLinks() {
		Throwable t = new RuntimeException("level7 code=abcdefgh12345");
		for (int i = 6; i >= 1; i--) {
			t = new RuntimeException("level" + i, t);
		}
		String text = LogText.chain(t);
		assertEquals(5, text.split(", caused by ", -1).length - 1, text);
		assertTrue(text.contains("level6"));
		assertFalse(text.contains("level7"));
		assertEquals(1, LogText.chain(new RuntimeException("code=abcdefgh12345")).split("<hidden>", -1).length - 1);
		assertEquals("java.lang.RuntimeException: x", LogText.chain(new RuntimeException("x")));
	}

	@Test
	void aSelfCausedErrorEndsTheChain() {
		RuntimeException e = new RuntimeException("loop");
		assertEquals("java.lang.RuntimeException: loop", LogText.chain(e));
		assertTrue(LogText.chain(null).isEmpty());
	}

	@Test
	void framesNameWhereAndNothingElse() {
		Throwable e = new RuntimeException("secret code=abcdefgh12345 /home/bob");
		String f = LogText.frames(e, 2);
		assertTrue(f.startsWith(" at LogTextSweepTest.framesNameWhereAndNothingElse:"), f);
		assertTrue(f.contains(" < "), f);
		assertEquals(1, f.split(" at ", -1).length - 1);
		assertFalse(f.contains("secret"));
		assertEquals("", LogText.frames(e, 0));
		assertTrue(LogText.frames(e, 100).split(" < ", -1).length - 1 <= e.getStackTrace().length - 1, "never more frames than the trace has");
	}

	@Test
	void nullTextStaysNull() {
		assertEquals(null, LogText.scrub(null));
	}
}
