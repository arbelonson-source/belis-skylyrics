package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

/** Which of two playing apps the Windows reader follows when one of them reports a state between songs (pure: nothing here needs Windows). */
class WindowsSessionSwitchTest {
	private static String item(int index, String id, String title, String status) {
		return """
				{"index":%d,"id":"%s","title":"%s","artist":"Made Up Band","album":"Made Up Album","status":"%s","positionMs":5000,"startMs":0,"endMs":200000,"updatedMs":0}"""
				.formatted(index, id, title, status);
	}

	private static JsonObject reply(String... items) {
		return JsonParser.parseString("{\"seq\":1,\"ok\":true,\"sessions\":[" + String.join(",", items) + "]}").getAsJsonObject();
	}

	private static WindowsMediaSource source(Deque<JsonObject> answers) {
		return new WindowsMediaSource(() -> "", Path.of("unused"), (script, covers) -> List.of("never-started"), 1000, 1000, () -> true,
				System::nanoTime, cmd -> answers.size() > 1 ? answers.poll() : answers.peek());
	}

	/** A followed app that says Changing or Opened between two songs is not a pause: the other playing app must not take over for good. */
	@Test
	void aFollowedAppBetweenSongsKeepsTheFollowWhileAnotherAppPlays() throws Exception {
		for (String between : List.of("Changing", "Opened")) {
			Deque<JsonObject> answers = new ArrayDeque<>();
			answers.add(reply(item(0, "Spotify.exe", "First Song", "Playing"), item(1, "Chrome", "Video", "Playing")));
			answers.add(reply(item(0, "Spotify.exe", "First Song", between), item(1, "Chrome", "Video", "Playing")));
			answers.add(reply(item(0, "Spotify.exe", "Second Song", "Playing"), item(1, "Chrome", "Video", "Playing")));
			WindowsMediaSource source = source(answers);
			assertEquals("First Song", source.poll().track().title());
			assertEquals("First Song", source.poll().track().title(), between + ": the followed app is still the one followed");
			assertEquals("Second Song", source.poll().track().title(), between + ": and it is followed again once it plays");
		}
	}

	/** An app that stays Opened (loaded, not playing) is idle, not between two songs: after a few seconds another app that plays is followed. */
	@Test
	void aFollowedAppThatStaysOpenedHandsOverAfterTheGrace() throws Exception {
		// Red if "between songs" holds the follow for as long as the app says Opened: the lyrics would stay on an idle app
		Deque<JsonObject> answers = new ArrayDeque<>();
		answers.add(reply(item(0, "Spotify.exe", "First Song", "Playing"), item(1, "Chrome", "Video", "Playing")));
		answers.add(reply(item(0, "Spotify.exe", "First Song", "Opened"), item(1, "Chrome", "Video", "Playing")));
		WindowsMediaSource source = source(answers);
		long[] now = {1_000_000_000L};
		source.monoNanos = () -> now[0];
		assertEquals("First Song", source.poll().track().title());
		assertEquals("First Song", source.poll().track().title(), "held while it may be between two songs");
		now[0] += (WindowsMediaSource.BETWEEN_GRACE_MS + 1_000) * 1_000_000L;
		assertEquals("Video", source.poll().track().title(), "the app that plays is followed once the grace is over");
	}
}
