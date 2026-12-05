package dev.beli.skylyrics.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.config.SkyLyricsConfig;

class ErrorContextTest {
	@AfterEach
	void reset() {
		Guard.setContext(null);
	}

	@Test
	void theTagSaysVersionLayoutLyricsAndPlayer() {
		assertEquals("[SkyLyrics 0.9.0+1.21.11, layout ARC, lyrics LRCLIB, player MprisSource]",
				ErrorContext.tag("0.9.0+1.21.11", SkyLyricsConfig.Layout.ARC, "LRCLIB", "MprisSource"));
	}

	@Test
	void theFirstLoggedErrorCarriesTheTag() {
		Guard.setContext(() -> ErrorContext.tag("0.9.0+1.21.11", SkyLyricsConfig.Layout.WORLD, "LRCLIB", "MprisSource"));
		String line = Guard.firstMessage("hud", new IllegalStateException("boom"));
		assertTrue(line.startsWith("[SkyLyrics 0.9.0+1.21.11, layout WORLD, lyrics LRCLIB, player MprisSource] Error in hud"), line);
		assertTrue(line.contains("IllegalStateException: boom"), line);
	}

	@Test
	void withoutAContextTheLineIsAsBefore() {
		assertTrue(Guard.firstMessage("hud", new IllegalStateException("boom")).startsWith("Error in hud; its drawing pauses"));
	}

	@Test
	void nothingPrivateCanGetIntoTheTag() {
		String home = System.getProperty("user.home");
		String tag = ErrorContext.tag(home + "/mods/skylyrics.jar", SkyLyricsConfig.Layout.LINES,
				"https://x/?access_token=abcdefgh12345", "C:\\Users\\Alice\\Song Title - Some Artist");
		for (String secret : new String[] {home, "Alice", "abcdefgh12345", "Song Title", "Some Artist", "access_token", "/", "\\"}) {
			assertFalse(tag.contains(secret), secret + " in " + tag);
		}
		assertEquals("[SkyLyrics ?, layout LINES, lyrics ?, player ?]", tag);
	}

	@Test
	void theCountLinesStayAsTheyWere() {
		AtomicLong now = new AtomicLong(1_000_000_000L);
		List<String> log = new ArrayList<>();
		Guard guard = new Guard(now::get, new Guard.Sink() {
			@Override
			public void first(String what, Throwable error) {
				log.add("first " + what);
			}

			@Override
			public void count(String what, int errors) {
				log.add("count " + what + " " + errors);
			}
		});
		Guard.setContext(() -> "[tag]");
		guard.attempt("hud", () -> { throw new IllegalStateException(); });
		for (int i = 0; i < 12; i++) {
			now.addAndGet(Guard.MUTE_NANOS);
			guard.attempt("hud", () -> { throw new IllegalStateException(); });
		}
		assertEquals(List.of("first hud", "count hud 12"), log);
	}
}
