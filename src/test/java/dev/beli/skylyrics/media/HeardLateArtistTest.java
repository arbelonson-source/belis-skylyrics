package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A browser can send a video's artist a moment after its title; the tracker waits one poll for it and then tells of the
 * song without one, and once more when the artist comes (its lyrics are looked up again). Recently heard then kept the song
 * twice: once with no artist, once with it.
 */
class HeardLateArtistTest {
	@TempDir
	Path dir;

	private static final String PAGE = "https://www.youtube.com/watch?v=0lantern";
	private static final String OTHER_PAGE = "https://www.youtube.com/watch?v=0another";

	private HeardLibrary library() {
		return new HeardLibrary(dir.resolve("heard.json"), () -> true, HeardLibrary.NO_OPENER);
	}

	private static List<String> shown(HeardLibrary heard) {
		return heard.liked(0).join().items().stream().map(i -> i.artists() + " / " + i.title()).toList();
	}

	@Test
	void theArtistComingLateReplacesTheSongHeardWithoutOne() {
		HeardLibrary heard = library();
		try {
			heard.record(new Track("Older Song", "Lumen Drift", "", 180_000, "", "spotify"));
			heard.record(new Track("Paper Lantern", "", "", 0, "", "firefox", PAGE), "Firefox");
			heard.record(new Track("Paper Lantern", "Moss & Copper", "", 200_000, "https://example.test/cover.jpg", "firefox", PAGE), "Firefox");
			assertEquals(List.of("Moss & Copper / Paper Lantern", "Lumen Drift / Older Song"), shown(heard));
		} finally {
			heard.flush();
		}
	}

	/** Only the song just heard, on the same player: the same title heard earlier, or elsewhere, may be another song. */
	@Test
	void anOlderOrOtherPlayersSongWithoutAnArtistStays() {
		HeardLibrary heard = library();
		try {
			heard.record(new Track("Intro", "", "", 0, "", "firefox", PAGE));
			heard.record(new Track("Something Else", "Lumen Drift", "", 0, "", "spotify"));
			heard.record(new Track("Intro", "Moss & Copper", "", 0, "", "firefox", PAGE));
			assertEquals(List.of("Moss & Copper / Intro", "Lumen Drift / Something Else", " / Intro"), shown(heard));

			heard.clear();
			heard.record(new Track("Intro", "", "", 0, "", "vlc", "file:///music/intro.mp3"));
			heard.record(new Track("Intro", "Moss & Copper", "", 0, "", "firefox", PAGE));
			assertEquals(List.of("Moss & Copper / Intro", " / Intro"), shown(heard));
		} finally {
			heard.flush();
		}
	}

	/** Heard on another day too: that older copy (with its artist) further down must not leave today's copy without one. */
	@Test
	void aLateArtistOnASongAlreadyInTheListLeavesNoCopyWithoutOne() {
		HeardLibrary heard = library();
		try {
			heard.record(new Track("Paper Lantern", "Moss & Copper", "", 200_000, "", "firefox", PAGE), "Firefox");
			heard.record(new Track("Older Song", "Lumen Drift", "", 180_000, "", "spotify"));
			// today: the title first, the artist a moment later
			heard.record(new Track("Paper Lantern", "", "", 0, "", "firefox", PAGE), "Firefox");
			heard.record(new Track("Paper Lantern", "Moss & Copper", "", 200_000, "", "firefox", PAGE), "Firefox");
			assertEquals(List.of("Moss & Copper / Paper Lantern", "Lumen Drift / Older Song"), shown(heard));
		} finally {
			heard.flush();
		}
	}

	/** Two different videos of the same name one after the other (their pages differ): both were heard, both stay. */
	@Test
	void anotherVideoOfTheSameNameDoesNotSwallowTheOneBeforeIt() {
		HeardLibrary heard = library();
		try {
			heard.record(new Track("Intro", "", "", 0, "", "firefox", PAGE), "Firefox");
			heard.record(new Track("Intro", "Moss & Copper", "", 0, "", "firefox", OTHER_PAGE), "Firefox");
			assertEquals(List.of("Moss & Copper / Intro", " / Intro"), shown(heard));
		} finally {
			heard.flush();
		}
	}
}
