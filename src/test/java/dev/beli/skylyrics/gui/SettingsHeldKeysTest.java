package dev.beli.skylyrics.gui;

import static dev.beli.skylyrics.gui.SettingsScreenHarness.CTRL;
import static dev.beli.skylyrics.gui.SettingsScreenHarness.ENTER;
import static dev.beli.skylyrics.gui.SettingsScreenHarness.ESC;
import static dev.beli.skylyrics.gui.SettingsScreenHarness.RIGHT;
import static dev.beli.skylyrics.gui.SettingsScreenHarness.SPACE;
import static dev.beli.skylyrics.gui.SettingsScreenHarness.TAB;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.mojang.blaze3d.platform.InputConstants;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.media.MediaSource;
import dev.beli.skylyrics.media.MediaTracker;
import dev.beli.skylyrics.media.Snapshot;
import dev.beli.skylyrics.media.Track;

/**
 * Keys held down on the settings. The game hands the screen a held key's repeats as more presses, from the computer's
 * repeat delay (0.25 to 0.66 s) on, some 30 a second: that is how a held arrow keeps sliding a slider. Enter and Space
 * press a switch, a button or Play once; their repeats flipped the switch on and off, or signed out of Spotify and then
 * started a new sign-in. 20 repeats here are under a second of holding.
 */
class SettingsHeldKeysTest {
	private static final class Switch {
		boolean on;
		int flips;
		final Controls.Toggle row;

		Switch(String name) {
			row = new Controls.Toggle(name, "What it does", () -> on, v -> {
				on = v;
				flips++;
			});
		}
	}

	@Test
	void enterOrSpaceHeldOnASwitchFlipsItOnce() throws Exception {
		Switch lazy = new Switch("Lazy follow");
		Switch lock = new Switch("View lock");
		try (SettingsScreenHarness s = new SettingsScreenHarness(new Controls.Card("Sky", lazy.row, lock.row))) {
			s.key(TAB);
			assertSame(lazy.row, s.focus());
			s.hold(ENTER, 20);
			assertEquals(1, lazy.flips, "Enter held flips the switch once, not on and off with every repeat");
			assertTrue(lazy.on);
			s.release(ENTER);
			s.key(ENTER);
			assertEquals(2, lazy.flips, "let go and pressed again, it flips again");
			s.release(ENTER);
			s.hold(SPACE, 20);
			assertEquals(3, lazy.flips, "Space held flips it once too");
			s.release(SPACE);
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void enterHeldOnAButtonPressesItOnce() throws Exception {
		// The Account row's Sign out: its next press is Sign in, which opens Spotify's page in the browser
		AtomicInteger presses = new AtomicInteger();
		Controls.Buttons account = new Controls.Buttons("Account", "Signed in", new Controls.Button("Sign out", presses::incrementAndGet));
		try (SettingsScreenHarness s = new SettingsScreenHarness(new Controls.Card("Spotify account", account))) {
			s.key(TAB);
			s.hold(ENTER, 20);
			assertEquals(1, presses.get(), "Enter held presses the button once");
			s.release(ENTER);
			s.key(ENTER);
			assertEquals(2, presses.get());
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void enterOnAButtonThatOpenedAnotherScreenPressesAgainBackOnTheSettings() throws Exception {
		// Open (the song library) or Controls put another screen in front, which gets Enter's release: back on the
		// settings, Enter must not count as still held, or the first press there would do nothing
		AtomicInteger opens = new AtomicInteger();
		Controls.Buttons library = new Controls.Buttons("Song library", "Pick a song to play", new Controls.Button("Open", opens::incrementAndGet));
		try (SettingsScreenHarness s = new SettingsScreenHarness(new Controls.Card("Now playing", library))) {
			s.key(TAB);
			s.key(ENTER);
			assertEquals(1, opens.get());
			s.screen.added(); // the library closed back to the settings
			s.key(ENTER);
			assertEquals(2, opens.get(), "the first Enter back presses Open again");
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void aHeldArrowStillSlidesASlider() throws Exception {
		double[] glow = {0.5};
		Controls.Slider row = new Controls.Slider("Glow", "Soft light around the letters", 0, 1, 0.05,
				() -> glow[0], v -> glow[0] = v, v -> Math.round(v * 100) + "%");
		try (SettingsScreenHarness s = new SettingsScreenHarness(new Controls.Card("Glow", row))) {
			s.key(TAB);
			s.hold(RIGHT, 5);
			assertEquals(0.8, glow[0], 1e-9, "each repeat moves it a step on, as before");
		}
	}

	@Test
	void theKeyThatPutsTheKeyboardOnTheFirstRowChangesNothingWhileHeld() throws Exception {
		// Just opened, nothing chosen and the mouse still: Enter or an arrow puts the keyboard on the first row and changes
		// nothing, so that nothing changes without being said. Held on, its repeats then flipped that row over and over
		Switch layout = new Switch("Layout");
		try (SettingsScreenHarness s = new SettingsScreenHarness(new Controls.Card("Lyrics", layout.row))) {
			s.hold(ENTER, 20);
			assertSame(layout.row, s.focus());
			assertEquals(0, layout.flips, "the press only chose the row");
			s.release(ENTER);
			s.key(ENTER);
			assertEquals(1, layout.flips);
		}
	}

	@Test
	void enterHeldInTheSearchBoxGoesToTheFirstResultAndPressesNothing() throws Exception {
		// Type "lazy" and press Enter, a little long: the keyboard went to Lazy follow, and the repeats flipped it
		Switch lazy = new Switch("Lazy follow");
		try (SettingsScreenHarness s = new SettingsScreenHarness(new Controls.Card("Sky", lazy.row))) {
			s.screen.search("lazy");
			s.hold(ENTER, 20);
			assertSame(lazy.row, s.focus(), "Enter goes to the first result");
			assertEquals(0, lazy.flips, "and its repeats don't press it");
			s.release(ENTER);
			s.key(ENTER);
			assertEquals(1, lazy.flips, "a new Enter presses it");
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void escHeldInTheSearchBoxClearsTheSearchAndLeavesTheSettingsOpen() throws Exception {
		Switch lazy = new Switch("Lazy follow");
		try (SettingsScreenHarness s = new SettingsScreenHarness(new Controls.Card("Sky", lazy.row))) {
			s.screen.search("lazy");
			s.hold(ESC, 20);
			assertEquals("", s.get("query"), "the first Esc clears the search");
			assertFalse(s.closed(), "its repeats closed the settings: " + s.errors());
			s.release(ESC);
			s.key(ESC);
			assertTrue(s.closed(), "let go and pressed again, Esc closes them");
		}
	}

	@Test
	void ctrlTabInTheSearchBoxGoesToTheNextTab() throws Exception {
		// The Narrator's key hint says Ctrl+Tab goes to the next tab; typing in the search box it went to the first result,
		// as a plain Tab does, and Ctrl+Page Down did nothing at all
		Switch lazy = new Switch("Lazy follow");
		try (SettingsScreenHarness s = new SettingsScreenHarness(new Controls.Card("Sky", lazy.row))) {
			s.screen.search("lazy");
			s.key(TAB, CTRL);
			assertEquals(1, (int) s.get("tab"), "from the Lyrics tab's search, Ctrl+Tab opens the Look tab");
			assertFalse((boolean) s.get("typing"));
			assertEquals("", s.get("query"), "as Ctrl+Tab from the results does, the search is left");

			s.screen.search("lazy");
			s.key(InputConstants.KEY_PAGEDOWN, CTRL);
			assertEquals(2, (int) s.get("tab"), "Ctrl+Page Down too (the search started on the Look tab)");
			s.screen.search("lazy");
			s.key(TAB, CTRL | SettingsScreenHarness.SHIFT);
			assertEquals(1, (int) s.get("tab"), "and Ctrl+Shift+Tab goes back");
			assertEquals(List.of(), s.errors());
		}
	}

	// ---- The Now playing row on the Music tab ----------------------------------------------------------------------

	/** A music player that is playing a made-up song and counts what it is asked to do. */
	private static final class Player implements MediaSource {
		final AtomicInteger polls = new AtomicInteger();
		final AtomicInteger playPauses = new AtomicInteger();
		final AtomicInteger nexts = new AtomicInteger();

		@Override
		public Snapshot poll() {
			polls.incrementAndGet();
			return new Snapshot(new Track("Made Up Song", "Made Up Band", "", 200_000, "", "firefox"), 10_000, true, System.nanoTime());
		}

		@Override
		public void playPause() {
			playPauses.incrementAndGet();
		}

		@Override
		public void next() {
			nexts.incrementAndGet();
		}

		@Override
		public void previous() {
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

	@Test
	void anArrowOrSpaceHeldOnNowPlayingSkipsOneSongOrPausesOnce() throws Exception {
		// Right on Now playing is Next: held, it skipped a song with every repeat, some 30 a second
		Player player = new Player();
		MediaTracker tracker = new MediaTracker(player, () -> false);
		try (SettingsScreenHarness s = new SettingsScreenHarness()) {
			settle(tracker, player);
			// settle() sees the player asked, which is before the tracker has taken in what it said: wait for the song itself
			long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
			while (tracker.track().isNone() && System.nanoTime() < until) {
				Thread.sleep(5);
			}
			assertFalse(tracker.track().isNone(), "the song is playing");
			s.tracker(tracker);
			Class<?> type = Class.forName(SkyLyricsScreen.class.getName() + "$NowPlayingRow");
			var make = type.getDeclaredConstructor(SkyLyricsScreen.class);
			make.setAccessible(true);
			Controls.Row nowPlaying = (Controls.Row) make.newInstance(s.screen);
			s.rows(new Controls.Card("Now playing", nowPlaying));
			s.key(TAB);
			assertSame(nowPlaying, s.focus());

			s.hold(RIGHT, 20);
			s.release(RIGHT);
			s.hold(SPACE, 20);
			s.release(SPACE);
			settle(tracker, player);
			assertEquals(1, player.nexts.get(), "Right held skips one song");
			assertEquals(1, player.playPauses.get(), "Space held pauses once");

			s.key(RIGHT);
			settle(tracker, player);
			assertEquals(2, player.nexts.get(), "pressed again, it skips another");
			assertEquals(List.of(), s.errors());
		} finally {
			tracker.shutdown();
		}
	}
}
