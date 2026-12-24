package dev.beli.skylyrics.gui;

import static dev.beli.skylyrics.gui.SettingsScreenHarness.CTRL;
import static dev.beli.skylyrics.gui.SettingsScreenHarness.ENTER;
import static dev.beli.skylyrics.gui.SettingsScreenHarness.SHIFT;
import static dev.beli.skylyrics.gui.SettingsScreenHarness.TAB;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.TimeUnit;

import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.navigation.ScreenDirection;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.media.MediaSource;
import dev.beli.skylyrics.media.MediaTracker;
import dev.beli.skylyrics.media.Snapshot;
import dev.beli.skylyrics.media.Track;

/**
 * The settings header's song pill (the song's name beside Preview, which opens the Music tab when clicked) could only be
 * clicked: Tab and a controller's D-pad went from the Lyrics switch straight to Preview, and the Narrator never said what
 * was playing or that it was paused. It is a stop of the keyboard's ring now, left of Preview as it is drawn, skipped
 * while the header has no room to show it.
 *
 * <p>The harness's window is 427 wide with a 6 px font: the Lyrics tab's long subtitle leaves the header no room for the
 * pill, and so does the Music tab's, but the Display tab's short one does.
 */
class HeaderPillKeysTest {
	private static final int LYRICS_TAB = 0;
	private static final int MUSIC_TAB = 2;
	private static final int DISPLAY_TAB = 3;

	/** The settings on the Display tab, with one switch on it, where the header shows the pill. */
	private static SettingsScreenHarness onDisplay(Controls.Row... rows) throws Exception {
		SettingsScreenHarness s = new SettingsScreenHarness();
		List<List<Controls.Card>> tabs = s.get("tabs");
		tabs.set(DISPLAY_TAB, List.of(new Controls.Card("When", rows)));
		s.screen.selectTab(DISPLAY_TAB);
		return s;
	}

	private static Controls.Toggle toggle(String name) {
		boolean[] on = {false};
		return new Controls.Toggle(name, "What it does", () -> on[0], v -> on[0] = v);
	}

	@Test
	void tabReachesThePillWhenItShows() throws Exception {
		Controls.Toggle hud = toggle("Show in HUD");
		try (SettingsScreenHarness s = onDisplay(hud)) {
			s.key(TAB);
			assertSame(hud, s.focus(), "from nothing, Tab still starts at the first row, not on the pill or Preview");
			s.key(TAB, SHIFT);
			assertEquals("PREVIEW", s.focus());
			s.key(TAB, SHIFT);
			assertEquals("PILL", s.focus(), "the pill, left of Preview, is the next stop back");
			s.key(TAB, SHIFT);
			assertSame(s.get("masterToggle"), s.focus());
			s.key(TAB);
			assertEquals("PILL", s.focus());
			s.key(TAB);
			assertEquals("PREVIEW", s.focus());
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void theRingIsDrawnRoundThePillWhereItIs() throws Exception {
		try (SettingsScreenHarness s = onDisplay(toggle("Show in HUD"))) {
			int[] pill = s.button("PILL");
			int[] preview = s.button("PREVIEW");
			assertTrue(pill[2] >= 22, "it has its width before it is drawn: " + pill[2]);
			assertEquals(preview[0] - 6, pill[0] + pill[2], "it ends 6 before Preview, as it is drawn");
			assertEquals(preview[1], pill[1]);
			assertEquals(16, pill[3]);
		}
	}

	@Test
	void tabSkipsThePillWhenTheHeaderHasNoRoomForIt() throws Exception {
		Controls.Toggle lazy = toggle("Lazy follow");
		try (SettingsScreenHarness s = new SettingsScreenHarness(new Controls.Card("Sky", lazy))) {
			assertEquals(LYRICS_TAB, (int) s.get("tab"));
			s.key(TAB);
			assertSame(lazy, s.focus());
			s.key(TAB, SHIFT);
			assertEquals("PREVIEW", s.focus());
			s.key(TAB, SHIFT);
			assertSame(s.get("masterToggle"), s.focus(), "the hidden pill is no stop");
			s.key(TAB);
			assertEquals("PREVIEW", s.focus());
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void enterOnThePillOpensTheMusicTabAsAClickDoes() throws Exception {
		try (SettingsScreenHarness s = onDisplay(toggle("Show in HUD"))) {
			s.size(480, 240); // wide enough that the Music tab leaves the pill room too
			s.key(TAB);
			s.key(TAB, SHIFT);
			s.key(TAB, SHIFT);
			assertEquals("PILL", s.focus());
			s.key(ENTER);
			assertEquals(MUSIC_TAB, (int) s.get("tab"));
			assertEquals("PILL", s.focus(), "the keyboard stays on the pill, which still shows");
			assertEquals("Music, tab, 3 of 5", s.narration());
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void enterOnThePillHandsTheKeyboardToPreviewWhenTheMusicTabHidesIt() throws Exception {
		try (SettingsScreenHarness s = onDisplay(toggle("Show in HUD"))) {
			s.key(TAB);
			s.key(TAB, SHIFT);
			s.key(TAB, SHIFT);
			assertEquals("PILL", s.focus());
			s.key(ENTER);
			assertEquals(MUSIC_TAB, (int) s.get("tab"));
			assertEquals("PREVIEW", s.focus(), "the Music tab's long subtitle hides the pill: Preview beside it has the keyboard");
			assertEquals("Music, tab, 3 of 5, Preview, button", s.narration());
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void aTabThatHidesThePillUnderTheKeyboardHandsItToPreview() throws Exception {
		try (SettingsScreenHarness s = onDisplay(toggle("Show in HUD"))) {
			s.key(TAB);
			s.key(TAB, SHIFT);
			s.key(TAB, SHIFT);
			assertEquals("PILL", s.focus());
			s.key(TAB, CTRL | SHIFT); // back to the Music tab
			assertEquals(MUSIC_TAB, (int) s.get("tab"));
			assertEquals("PREVIEW", s.focus());
			assertTrue(s.narration().endsWith("Preview, button"), s.narration());
		}
	}

	@Test
	void theControllersDpadGoesFromPreviewToThePillAndBack() throws Exception {
		try (SettingsScreenHarness s = onDisplay(toggle("Show in HUD"))) {
			s.screen.nextFocusPath(new FocusNavigationEvent.TabNavigation(true));
			s.screen.nextFocusPath(new FocusNavigationEvent.ArrowNavigation(ScreenDirection.UP));
			assertEquals("PREVIEW", s.focus());
			s.screen.nextFocusPath(new FocusNavigationEvent.ArrowNavigation(ScreenDirection.LEFT));
			assertEquals("PILL", s.focus(), "the pill stands left of Preview");
			s.screen.nextFocusPath(new FocusNavigationEvent.ArrowNavigation(ScreenDirection.RIGHT));
			assertEquals("PREVIEW", s.focus());
			assertEquals(List.of(), s.errors());
		}
	}

	@Test
	void theNarratorSaysNothingIsPlayingOnThePill() throws Exception {
		try (SettingsScreenHarness s = onDisplay(toggle("Show in HUD"))) {
			s.key(TAB);
			s.key(TAB, SHIFT);
			s.key(TAB, SHIFT);
			assertEquals("PILL", s.focus());
			assertEquals("Now playing, Nothing playing, button", s.narration());
		}
	}

	@Test
	void theNarratorSaysTheSongAndThatItIsPaused() throws Exception {
		assertSaysOnThePill(false, "Paused");
	}

	@Test
	void theNarratorSaysTheSongAndThatItIsPlaying() throws Exception {
		assertSaysOnThePill(true, "Playing");
	}

	private static void assertSaysOnThePill(boolean playing, String state) throws Exception {
		Track song = new Track("Paper Lanterns", "Mira Sol", "", 200_000, "", "test");
		MediaTracker tracker = new MediaTracker(new OneSong(song, playing), () -> false);
		try (SettingsScreenHarness s = onDisplay(toggle("Show in HUD"))) {
			tracker.refresh();
			long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
			while (tracker.snapshot().track().isNone() && System.nanoTime() < until) {
				Thread.sleep(5);
			}
			assertFalse(tracker.snapshot().track().isNone(), "the song is read");
			s.tracker(tracker);
			s.key(TAB);
			s.key(TAB, SHIFT);
			s.key(TAB, SHIFT);
			assertEquals("PILL", s.focus());
			assertEquals("Now playing, Paper Lanterns, Mira Sol, " + state + ", button", s.narration());
		} finally {
			tracker.shutdown();
		}
	}

	/** A player with one made-up song, playing or paused. */
	private record OneSong(Track song, boolean playing) implements MediaSource {
		@Override
		public Snapshot poll() {
			return new Snapshot(song, 1_000, playing, System.nanoTime());
		}

		@Override
		public void playPause() {
		}

		@Override
		public void next() {
		}

		@Override
		public void previous() {
		}

		@Override
		public String displayName() {
			return "Test";
		}
	}
}
