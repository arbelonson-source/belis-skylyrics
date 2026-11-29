package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

/**
 * A song change on Windows, read through the tracker the way the game reads it (pure: a stand-in answers for the helper).
 * Windows can pass on the new title a moment before the player writes the new song's timeline, so for a poll the new song
 * comes with the last song's length; the lyrics must still be looked up with the new song's own length.
 */
class WindowsSongChangeTest {
	private static JsonObject reply(String title, long positionMs, long endMs, long updatedMs) {
		return JsonParser.parseString("""
				{"ok":true,"sessions":[{"index":0,"id":"Spotify.exe","title":"%s","artist":"Made Up Band","album":"Made Up Album",
				 "status":"Playing","positionMs":%d,"startMs":0,"endMs":%d,"updatedMs":%d}]}"""
				.formatted(title, positionMs, endMs, updatedMs)).getAsJsonObject();
	}

	/**
	 * Runs the replies through the tracker, one poll each (the last repeats for the rest of {@code polls}), and returns what
	 * the lyrics were looked up with: a new song, and the same song with a late length (SkyLyricsClient.listen).
	 */
	private static List<Track> lookedUp(List<JsonObject> answers, int polls) throws Exception {
		Deque<JsonObject> replies = new ConcurrentLinkedDeque<>(answers);
		AtomicInteger asks = new AtomicInteger();
		WindowsMediaSource windows = new WindowsMediaSource(() -> "", Path.of("unused"), (script, covers) -> List.of("never-started"),
				1000, 1000, () -> true, System::nanoTime, cmd -> {
					asks.incrementAndGet();
					return replies.size() > 1 ? replies.poll() : replies.peek();
				});
		MediaTracker tracker = new MediaTracker(windows, () -> false);
		List<Track> lookedUp = new CopyOnWriteArrayList<>();
		tracker.onTrackChange(lookedUp::add);
		tracker.onDetailsChange(lookedUp::add);
		try {
			for (int i = 0; i < polls; i++) {
				tracker.refresh();
			}
			// The polls run one after another: once the last has asked, all before it are over
			long until = System.nanoTime() + 30_000_000_000L;
			while (asks.get() < polls) {
				assertTrue(System.nanoTime() < until, "timed out");
				Thread.sleep(5);
			}
		} finally {
			tracker.shutdown();
		}
		return lookedUp;
	}

	private static List<Long> lengths(List<Track> lookedUp, String title) {
		return lookedUp.stream().filter(t -> t.title().equals(title)).map(Track::lengthMs).toList();
	}

	@Test
	void aNewSongIsLookedUpWithItsOwnLength() throws Exception {
		long wall = System.currentTimeMillis();
		List<Track> lookedUp = lookedUp(List.of(
				reply("First Made-Up Song", 60_000, 200_000, wall - 1_000),
				reply("Second Made-Up Song", 60_000, 200_000, wall - 1_000), // the new title on the last song's timeline
				reply("Second Made-Up Song", 200, 180_000, wall - 500)), 4); // and its own
		List<Long> second = lengths(lookedUp, "Second Made-Up Song");
		assertEquals(200_000L, lookedUp.getFirst().lengthMs(), "the first song with its length");
		assertFalse(second.isEmpty(), "the second song was looked up");
		assertFalse(second.contains(200_000L), "never with the last song's length: " + second);
		assertEquals(180_000L, second.getLast(), "last with its own: " + second);
	}

	/**
	 * The same when the last song's timeline was written again (a seek, say) just before the new title came on it: that
	 * timeline is still the last song's. Looked up with the last song's length, the new song would never be looked up again
	 * with its own (only a missing length filled in is).
	 */
	@Test
	void aNewSongIsNotLookedUpWithTheLastSongsLengthAfterTheLastSongsTimelineWasWrittenAgain() throws Exception {
		long wall = System.currentTimeMillis();
		List<Track> lookedUp = lookedUp(List.of(
				reply("First Made-Up Song", 60_000, 200_000, wall - 1_000),
				reply("First Made-Up Song", 61_000, 200_000, wall - 100), // written again (a seek, say)
				reply("Second Made-Up Song", 61_000, 200_000, wall - 100), // the new title on the last song's timeline
				reply("Second Made-Up Song", 200, 180_000, wall - 50)), 5); // and its own
		List<Long> second = lengths(lookedUp, "Second Made-Up Song");
		assertFalse(second.isEmpty(), "the second song was looked up");
		assertFalse(second.contains(200_000L), "never with the last song's length: " + second);
		assertEquals(180_000L, second.getLast(), "last with its own: " + second);
	}
}
