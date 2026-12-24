package dev.beli.skylyrics.gui;

import static dev.beli.skylyrics.gui.SettingsScreenHarness.LEFT;
import static dev.beli.skylyrics.gui.SettingsScreenHarness.RIGHT;
import static dev.beli.skylyrics.gui.SettingsScreenHarness.TAB;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.client.gui.narration.ScreenNarrationCollector;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.media.MediaSource;
import dev.beli.skylyrics.media.MediaTracker;
import dev.beli.skylyrics.media.Snapshot;
import dev.beli.skylyrics.media.Track;

/**
 * The Now playing card with a player that says it can't seek, or can't go to the next or the last song (a browser page,
 * a live stream). Its seek bar still grew on hover and took clicks, and its skip buttons lit up, and none of it did
 * anything: the player ignored the request. Now the bar stays thin and takes no click, and a skip button it can't do is
 * dim and does nothing, like the bar of a song with no length.
 */
class NowPlayingDeadControlsTest {
	/** A player playing a made-up song that can do only what it is told it can, and counts what it is asked. */
	private static final class Player implements MediaSource {
		final AtomicInteger polls = new AtomicInteger();
		final AtomicInteger seeks = new AtomicInteger();
		final AtomicInteger nexts = new AtomicInteger();
		final AtomicInteger previouses = new AtomicInteger();
		final boolean seek;
		final boolean next;
		final boolean previous;

		Player(boolean seek, boolean next, boolean previous) {
			this.seek = seek;
			this.next = next;
			this.previous = previous;
		}

		@Override
		public Snapshot poll() {
			polls.incrementAndGet();
			return new Snapshot(new Track("Made Up Song", "Made Up Band", "", 200_000, "", "firefox"), 10_000, true, System.nanoTime());
		}

		@Override
		public void playPause() {
		}

		@Override
		public void next() {
			nexts.incrementAndGet();
		}

		@Override
		public void previous() {
			previouses.incrementAndGet();
		}

		@Override
		public void seek(long positionMs) {
			seeks.incrementAndGet();
		}

		@Override
		public boolean canSeek() {
			return seek;
		}

		@Override
		public boolean canGoNext() {
			return next;
		}

		@Override
		public boolean canGoPrevious() {
			return previous;
		}

		@Override
		public String displayName() {
			return "Made-up player";
		}
	}

	/** Waits until the tracker has done all it was asked (its one thread does it in order, then reads the player once more). */
	private static void settle(MediaTracker tracker, Player player) throws InterruptedException {
		int before = player.polls.get();
		tracker.refresh();
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
		while (player.polls.get() == before && System.nanoTime() < until) {
			Thread.sleep(5);
		}
		assertTrue(player.polls.get() > before, "the tracker never read the player");
	}

	private static Controls.Row nowPlaying(SettingsScreenHarness s, MediaTracker tracker, Player player) throws Exception {
		settle(tracker, player);
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
		while (tracker.track().isNone() && System.nanoTime() < until) {
			Thread.sleep(5);
		}
		assertFalse(tracker.track().isNone(), "the song is playing");
		s.tracker(tracker);
		Class<?> type = Class.forName(SkyLyricsScreen.class.getName() + "$NowPlayingRow");
		var make = type.getDeclaredConstructor(SkyLyricsScreen.class);
		make.setAccessible(true);
		Controls.Row row = (Controls.Row) make.newInstance(s.screen);
		s.rows(new Controls.Card("Now playing", row));
		return row;
	}

	/** The card's three buttons: previous, play and next, 18 wide, 20 apart, at the right edge (see NowPlayingRow.buttonX). */
	private static double buttonMiddle(Controls.Row row, int i) {
		return row.x + row.w - 10 - (3 - i) * 20 + 2 + 9;
	}

	@Test
	void aPlayerThatCantSeekGetsNoSeekFromTheBar() throws Exception {
		Player player = new Player(false, true, true);
		MediaTracker tracker = new MediaTracker(player, () -> false);
		try (SettingsScreenHarness s = new SettingsScreenHarness()) {
			Controls.Row row = nowPlaying(s, tracker, player);
			// The middle of the bar under the title (y + 34, beside the cover)
			assertFalse(row.click(row.x + row.w / 2.0 + 20, row.y + 35), "a click on the bar did something");
			settle(tracker, player);
			assertEquals(0, player.seeks.get(), "the bar asked a player that can't seek to seek");
			assertEquals(List.of(), s.errors());
		} finally {
			tracker.shutdown();
		}
	}

	@Test
	void aPlayerThatCanSeekStillDoes() throws Exception {
		Player player = new Player(true, true, true);
		MediaTracker tracker = new MediaTracker(player, () -> false);
		try (SettingsScreenHarness s = new SettingsScreenHarness()) {
			Controls.Row row = nowPlaying(s, tracker, player);
			assertTrue(row.click(row.x + row.w / 2.0 + 20, row.y + 35));
			settle(tracker, player);
			assertEquals(1, player.seeks.get());
			assertTrue(row.click(buttonMiddle(row, 2), row.y + 16));
			assertTrue(row.click(buttonMiddle(row, 0), row.y + 16));
			settle(tracker, player);
			assertEquals(1, player.nexts.get());
			assertEquals(1, player.previouses.get());
		} finally {
			tracker.shutdown();
		}
	}

	@Test
	void theBarGrowsOnHoverOnlyWhenItCanSeek() {
		assertTrue(SkyLyricsScreen.seekBarLive(200_000, true));
		assertFalse(SkyLyricsScreen.seekBarLive(200_000, false), "the bar grew on hover for a player that can't seek");
		assertFalse(SkyLyricsScreen.seekBarLive(0, true), "no length, no seek (as before)");
	}

	@Test
	void skipButtonsThePlayerCantDoAreDeadToClicksAndArrows() throws Exception {
		Player player = new Player(true, false, false);
		MediaTracker tracker = new MediaTracker(player, () -> false);
		try (SettingsScreenHarness s = new SettingsScreenHarness()) {
			Controls.Row row = nowPlaying(s, tracker, player);
			row.click(buttonMiddle(row, 2), row.y + 16);
			row.click(buttonMiddle(row, 0), row.y + 16);
			s.key(TAB);
			assertSame(row, s.focus());
			s.key(RIGHT);
			s.release(RIGHT);
			s.key(LEFT);
			s.release(LEFT);
			settle(tracker, player);
			assertEquals(0, player.nexts.get(), "Next went to a player that says it can't go to the next song");
			assertEquals(0, player.previouses.get(), "Previous went to a player that says it can't go back");
			assertEquals(List.of(), s.errors());
		} finally {
			tracker.shutdown();
		}
	}

	/** One narration of the settings screen through the game's own collector, which says only the lines that changed. */
	private static String narrate(ScreenNarrationCollector narration, SettingsScreenHarness s) {
		//? if >=26.3 {
		/*narration.update(s.screen::updateNarrationState, net.minecraft.client.gui.narration.NarrationTrigger.KEYBOARD);
		*///?} else {
		narration.update(s.screen::updateNarrationState);
		//?}
		return narration.collectNarrationText(false);
	}

	@Test
	void theCardSaysWhichWayThePlayerCantSkip() throws Exception {
		boolean[][] cases = {{false, false}, {true, false}, {false, true}, {true, true}};
		String[] said = {", This player can't skip songs", ", This player can't go to the next song",
				", This player can't go to the previous song", ""};
		for (int i = 0; i < cases.length; i++) {
			Player player = new Player(true, cases[i][1], cases[i][0]);
			MediaTracker tracker = new MediaTracker(player, () -> false);
			try (SettingsScreenHarness s = new SettingsScreenHarness()) {
				Controls.Row row = nowPlaying(s, tracker, player);
				// The skip buttons it can't do are only dimmer: a Narrator user heard nothing of it
				assertEquals("Now playing, Made Up Song, Made Up Band, Playing, button" + said[i], row.narration(),
						"previous " + cases[i][0] + ", next " + cases[i][1]);
			} finally {
				tracker.shutdown();
			}
		}
	}

	@Test
	void anArrowThePlayerCantDoIsSaidInsteadOfNothing() throws Exception {
		Player player = new Player(true, false, true);
		MediaTracker tracker = new MediaTracker(player, () -> false);
		try (SettingsScreenHarness s = new SettingsScreenHarness()) {
			Controls.Row row = nowPlaying(s, tracker, player);
			s.key(TAB);
			assertSame(row, s.focus());
			ScreenNarrationCollector narration = new ScreenNarrationCollector();
			String first = narrate(narration, s);
			assertEquals(List.of(), s.errors(), "the narration failed");
			assertTrue(first.contains("Now playing, Made Up Song"), first);
			s.key(RIGHT);
			s.release(RIGHT);
			assertEquals("This player can't go to the next song", narrate(narration, s), "Right on a player that can't skip said nothing");
			s.key(RIGHT);
			s.release(RIGHT);
			assertEquals("This player can't go to the next song", narrate(narration, s), "the same words again are said again");
			// Left still works: it goes back and says nothing of skipping
			s.key(LEFT);
			s.release(LEFT);
			assertEquals("", narrate(narration, s));
			settle(tracker, player);
			assertEquals(1, player.previouses.get());
			assertEquals(0, player.nexts.get());
			assertEquals(List.of(), s.errors());
		} finally {
			tracker.shutdown();
		}
	}

	@Test
	void aSkipThePlayerCantDoIsHollowNotOnlyDimmer() {
		assertEquals(List.of("◀◀", "❚❚", "▶▶"), List.of(SkyLyricsScreen.nowPlayingGlyphs(true, true, true)));
		assertEquals(List.of("◁◁", "▶", "▷▷"), List.of(SkyLyricsScreen.nowPlayingGlyphs(false, false, false)));
		assertEquals(List.of("◀◀", "▶", "▷▷"), List.of(SkyLyricsScreen.nowPlayingGlyphs(false, true, false)));
	}
}
