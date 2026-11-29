package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.media.DemoLibrary;
import dev.beli.skylyrics.media.HeardLibrary;
import dev.beli.skylyrics.media.Track;

/** What the song library keeps when it opens again: after a resize, or back from the settings it opened. */
class LibraryComeBackTest {
	@TempDir
	Path dir;

	@Test
	void forgettingRecentlyHeardOnTheMusicTabEmptiesTheListOnTheWayBack() {
		// The library shows Recently heard; its strip's "Open Music tab" opens the settings over it, where "Forget recently
		// heard" has a Clear button. Esc comes back to the library, which opens again with the same library.
		HeardLibrary heard = new HeardLibrary(dir.resolve("heard.json"), () -> true, HeardLibrary.NO_OPENER);
		try {
			heard.record(new Track("Lantern Hours", "Moss & Copper", "Under the Oaks", 200_000, "", "mpv", "file:///music/lantern.mp3"));
			LibraryScreen.Shelf shown = new LibraryScreen.Shelf(heard::liked, true, () -> 0);
			shown.more();
			assertEquals(1, shown.items.size());
			int seen = heard.clears();
			assertTrue(LibraryScreen.keepsLists(heard, heard, seen), "a resize or a look at the settings lost the list and its place");

			heard.clear();
			// The list on show still had the forgotten song, and a click on it said the player can't start songs from here
			assertFalse(LibraryScreen.keepsLists(heard, heard, seen), "the forgotten songs stayed in the library");
			LibraryScreen.Shelf again = new LibraryScreen.Shelf(heard::liked, true, () -> 0);
			again.more();
			assertTrue(again.items.isEmpty());
			assertTrue(LibraryScreen.keepsLists(heard, heard, heard.clears()), "read again after the Clear, the list stays");
		} finally {
			heard.flush();
		}
	}

	@Test
	void anyMadeUpLibraryIsTheSameButASwitchToAnotherIsNot() {
		HeardLibrary heard = new HeardLibrary(dir.resolve("heard.json"), () -> true, HeardLibrary.NO_OPENER);
		try {
			assertTrue(LibraryScreen.keepsLists(new DemoLibrary(), new DemoLibrary(), 0));
			assertFalse(LibraryScreen.keepsLists(heard, new DemoLibrary(), heard.clears()), "Try made-up songs");
			assertFalse(LibraryScreen.keepsLists(new DemoLibrary(), heard, 0), "the Demo song switched off");
			assertFalse(LibraryScreen.keepsLists(heard, null, heard.clears()), "Recently heard switched off");
			assertTrue(LibraryScreen.keepsLists(null, null, 0));
		} finally {
			heard.flush();
		}
	}
}
