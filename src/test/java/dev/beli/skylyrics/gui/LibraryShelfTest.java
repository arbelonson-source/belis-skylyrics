package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.media.DemoLibrary;
import dev.beli.skylyrics.media.HeardLibrary;
import dev.beli.skylyrics.media.LibraryItem;
import dev.beli.skylyrics.media.SpotifyLibrary;
import dev.beli.skylyrics.media.Track;

class LibraryShelfTest {
	@Test
	void aListThatIsAlreadyThereIsNotLoading() {
		// The made-up songs (and Recently heard) answer at once: the first page is in as soon as the list asks for it, so
		// the Narrator's first words when the library opens are how many songs there are, not "Loading"
		LibraryScreen.Shelf shelf = new LibraryScreen.Shelf(new DemoLibrary()::liked, true, () -> 0);
		shelf.more();
		assertNull(shelf.pending, "the page that came at once still counts as loading");
		assertTrue(shelf.loaded);
		assertEquals(12, shelf.items.size());
		assertEquals(28, shelf.size());
	}

	@Test
	void aPageThatFailsMidListKeepsTheSongsAndShowsTheFailureUntilItIsAskedAgain() {
		java.util.concurrent.atomic.AtomicBoolean down = new java.util.concurrent.atomic.AtomicBoolean(true);
		LibraryScreen.Shelf shelf = new LibraryScreen.Shelf(offset -> offset == 0
				? CompletableFuture.completedFuture(new SpotifyLibrary.Page<>(List.of(new LibraryItem("a", "x:a", "A", "B", "C", "", 1000, "")), 2, 0))
				: down.get() ? CompletableFuture.<SpotifyLibrary.Page<LibraryItem>>failedFuture(new java.io.IOException("503"))
				: CompletableFuture.completedFuture(new SpotifyLibrary.Page<>(List.of(new LibraryItem("b", "x:b", "B", "B", "C", "", 1000, "")), 2, 1)), () -> 0);
		shelf.more();
		shelf.more(); // the second page fails
		// Mutation: letting a failed page set next = -1 in Shelf.poll would end the list short with no error
		assertEquals(1, shelf.items.size());
		assertFalse(shelf.error.isEmpty(), "a failed page must say so, not look like the end");
		assertEquals(1, shelf.next, "asks for the same page again");
		assertEquals(2, shelf.size());
		down.set(false);
		shelf.more();
		assertEquals(2, shelf.items.size());
		assertTrue(shelf.error.isEmpty());
	}

	@Test
	void aListStillOnItsWayIsLoadingUntilItComes() {
		CompletableFuture<SpotifyLibrary.Page<LibraryItem>> later = new CompletableFuture<>();
		LibraryScreen.Shelf shelf = new LibraryScreen.Shelf(offset -> later, () -> 0);
		shelf.more();
		assertNotNull(shelf.pending);
		assertFalse(shelf.loaded);
		later.complete(new SpotifyLibrary.Page<>(List.of(new LibraryItem("a", "x:a", "A", "B", "C", "", 1000, "")), 40, 0));
		shelf.poll();
		assertNull(shelf.pending);
		assertEquals(1, shelf.items.size());
		assertEquals(40, shelf.size());
	}

	@Test
	void aPlaylistOfOnlyLocalFilesOrPodcastsDoesNotSayItIsEmpty() {
		// Spotify sent all three of the playlist's entries, but they are local files and podcast episodes: no card for any
		LibraryScreen.Shelf shelf = new LibraryScreen.Shelf(offset -> CompletableFuture.completedFuture(
				new SpotifyLibrary.Page<LibraryItem>(List.of(), 3, 0, 3)), () -> 0);
		shelf.more();
		assertTrue(shelf.items.isEmpty());
		assertEquals(dev.beli.skylyrics.Tr.t("Local files and podcasts don't show here"), LibraryScreen.playlistEmptyText(shelf));
		// A playlist with nothing in it is still empty
		LibraryScreen.Shelf empty = new LibraryScreen.Shelf(offset -> CompletableFuture.completedFuture(SpotifyLibrary.Page.<LibraryItem>empty()), () -> 0);
		empty.more();
		assertEquals(dev.beli.skylyrics.Tr.t("This playlist is empty"), LibraryScreen.playlistEmptyText(empty));
	}

	@Test
	void aPlaylistThatStartsWithLocalFilesIsLoadingWhileItsSongsAreOnTheirWay() {
		// The first 50 entries are all local files; the songs come on the next page, which hasn't come yet
		CompletableFuture<SpotifyLibrary.Page<LibraryItem>> second = new CompletableFuture<>();
		LibraryScreen.Shelf shelf = new LibraryScreen.Shelf(offset -> offset == 0
				? CompletableFuture.completedFuture(new SpotifyLibrary.Page<LibraryItem>(List.of(), 60, 0, 50)) : second, () -> 0);
		shelf.more();
		assertEquals(50, shelf.next);
		shelf.more();
		assertTrue(shelf.items.isEmpty());
		assertTrue(shelf.waiting(), "said the playlist has nothing to show while its songs were still loading");
		second.complete(new SpotifyLibrary.Page<>(List.of(new LibraryItem("a", "spotify:track:a", "A", "B", "C", "", 1000, "")), 60, 50, 10));
		shelf.poll();
		assertFalse(shelf.waiting());
		assertEquals(1, shelf.items.size());
	}

	@Test
	void aPlaylistSpotifyRefusesToListIsToldApartSoItPlaysFromTheTop() {
		// Spotify answered 403 to the songs of a playlist you neither own nor collaborate on: the library goes back to the
		// playlists and plays it from the top, as for a playlist Spotify said that of in the list
		LibraryScreen.Shelf refused = new LibraryScreen.Shelf(offset -> CompletableFuture.failedFuture(new SpotifyLibrary.SongsHidden()), () -> 0);
		refused.more();
		assertTrue(refused.hidden);
		assertEquals(dev.beli.skylyrics.Tr.t("Spotify keeps this playlist's songs hidden, so it plays from the top"), refused.error);
		// Any other failure stays an error with Try again
		LibraryScreen.Shelf failed = new LibraryScreen.Shelf(offset -> CompletableFuture.failedFuture(new java.io.IOException("Spotify didn't answer, try again")), () -> 0);
		failed.more();
		assertFalse(failed.hidden);
	}

	@Test
	void tryAgainAfterAFailedFirstLoadIsLoadingNotAnEmptyList() {
		// Liked songs failed to load; Try again asks once more, and a busy Spotify can take up to 30 s to answer: meanwhile
		// the list must not say "No liked songs yet"
		CompletableFuture<SpotifyLibrary.Page<LibraryItem>> retry = new CompletableFuture<>();
		java.util.concurrent.atomic.AtomicInteger asked = new java.util.concurrent.atomic.AtomicInteger();
		LibraryScreen.Shelf shelf = new LibraryScreen.Shelf(offset -> asked.getAndIncrement() == 0
				? CompletableFuture.failedFuture(new java.io.IOException("Spotify didn't answer, try again")) : retry, true, () -> 0);
		shelf.more();
		assertFalse(shelf.error.isEmpty());
		assertFalse(shelf.waiting(), "the error shows, with its Try again button");
		shelf.more();
		assertTrue(shelf.waiting(), "said the list was empty while trying again");
		retry.complete(SpotifyLibrary.Page.empty());
		shelf.poll();
		assertFalse(shelf.waiting(), "a list that really is empty says so");
	}

	@Test
	void searchingRecentlyHeardNeverShowsASongTwiceWhenOneIsHeardBetweenPages(@TempDir Path dir) {
		// 60 heard songs match the search, 50 to a page. A song heard before the second page came pushed the others one
		// place on, so the second page started with the last song of the first one again
		HeardLibrary heard = new HeardLibrary(dir.resolve("heard.json"), () -> true, HeardLibrary.NO_OPENER);
		try {
			for (int i = 0; i < 60; i++) {
				heard.record(new Track("Night Walk " + i, "Moss & Copper", "Under the Oaks", 200_000, "", "mpv", "file:///music/walk" + i + ".mp3"));
			}
			LibraryScreen.Shelf results = LibraryScreen.sectionShelf(heard, LibraryScreen.Section.SEARCH, "night walk", () -> 0);
			assertEquals(50, results.items.size());
			heard.record(new Track("Night Walk Home", "Moss & Copper", "Under the Oaks", 200_000, "", "mpv", "file:///music/home.mp3"));
			results.more();
			List<String> titles = results.items.stream().map(o -> ((LibraryItem) o).title()).toList();
			assertEquals(titles.size(), new java.util.HashSet<>(titles).size(), "a song shown twice: " + titles.subList(45, titles.size()));
			assertEquals(60, titles.size(), "the 60 songs that matched when the search was made");
		} finally {
			heard.flush();
		}
	}

	private static SpotifyLibrary.Page<LibraryItem> page(String id, int offset, int total) {
		return new SpotifyLibrary.Page<>(List.of(new LibraryItem(id, "x:" + id, id, "B", "C", "", 1000, "")), total, offset);
	}

	@Test
	void fastScrollingAsksForOnePageAtATimeAndInOrder() {
		List<Integer> asked = new java.util.ArrayList<>();
		List<CompletableFuture<SpotifyLibrary.Page<LibraryItem>>> futures = new java.util.ArrayList<>();
		LibraryScreen.Shelf shelf = new LibraryScreen.Shelf(offset -> {
			asked.add(offset);
			CompletableFuture<SpotifyLibrary.Page<LibraryItem>> f = new CompletableFuture<>();
			futures.add(f);
			return f;
		}, true, () -> 0);
		for (int i = 0; i < 100; i++) {
			shelf.more();
		}
		assertEquals(List.of(0), asked);
		futures.get(0).complete(page("a", 0, 3));
		shelf.poll();
		shelf.more();
		shelf.more();
		assertEquals(List.of(0, 1), asked);
		futures.get(1).complete(page("b", 1, 3));
		shelf.poll();
		shelf.more();
		futures.get(2).complete(page("c", 2, 3));
		shelf.poll();
		shelf.more();
		assertEquals(List.of(0, 1, 2), asked);
		assertEquals(List.of("a", "b", "c"), shelf.items.stream().map(o -> ((LibraryItem) o).title()).toList());
	}

	@Test
	void aPageThatArrivesAfterTheListWasThrownAwayIsDropped() {
		CompletableFuture<SpotifyLibrary.Page<LibraryItem>> later = new CompletableFuture<>();
		LibraryScreen.Shelf shelf = new LibraryScreen.Shelf(offset -> later, () -> 0);
		shelf.more();
		shelf.cancel();
		assertTrue(later.isCancelled());
		later.complete(page("a", 0, 1));
		shelf.poll();
		assertEquals(0, shelf.items.size());
		assertNull(shelf.pending);
	}

	@Test
	void anOlderSearchesPageNeverLandsInANewerSearchesShelf() {
		java.util.Map<String, CompletableFuture<SpotifyLibrary.Page<LibraryItem>>> byQuery = new java.util.HashMap<>();
		DemoLibrary demo = new DemoLibrary();
		dev.beli.skylyrics.media.Library lib = new dev.beli.skylyrics.media.Library() {
			public CompletableFuture<SpotifyLibrary.Page<LibraryItem>> search(String q, int offset) {
				return byQuery.computeIfAbsent(q, k -> new CompletableFuture<>());
			}

			public CompletableFuture<SpotifyLibrary.Page<LibraryItem>> liked(int offset) {
				return demo.liked(offset);
			}

			public CompletableFuture<SpotifyLibrary.Page<dev.beli.skylyrics.media.LibraryPlaylist>> playlists(int offset) {
				return demo.playlists(offset);
			}

			public CompletableFuture<SpotifyLibrary.Page<LibraryItem>> playlist(dev.beli.skylyrics.media.LibraryPlaylist p, int offset) {
				return demo.playlist(p, offset);
			}

			public CompletableFuture<String> play(LibraryItem item, List<LibraryItem> after) {
				return demo.play(item, after);
			}

			public CompletableFuture<String> playPlaylist(dev.beli.skylyrics.media.LibraryPlaylist p) {
				return demo.playPlaylist(p);
			}
		};
		LibraryScreen.Shelf old = LibraryScreen.sectionShelf(lib, LibraryScreen.Section.SEARCH, "ab", () -> 0);
		LibraryScreen.Shelf fresh = LibraryScreen.sectionShelf(lib, LibraryScreen.Section.SEARCH, "abc", () -> 0);
		old.cancel();
		byQuery.get("abc").complete(page("new", 0, 1));
		byQuery.get("ab").complete(page("old", 0, 1));
		old.poll();
		fresh.poll();
		assertEquals(List.of("new"), fresh.items.stream().map(o -> ((LibraryItem) o).title()).toList());
		assertEquals(0, old.items.size());
	}
}
