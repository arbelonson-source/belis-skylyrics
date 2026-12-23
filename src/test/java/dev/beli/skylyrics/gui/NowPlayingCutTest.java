package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.media.MediaSource;
import dev.beli.skylyrics.media.MediaTracker;
import dev.beli.skylyrics.media.Snapshot;
import dev.beli.skylyrics.media.Track;

/**
 * The Music tab's Now playing card cuts a long song title or artist short with "…" beside its cover; like every other
 * row that cuts a text, it shows the whole of it in a tooltip while the mouse is on the card. In the smallest window
 * the title had 56 px, some ten letters, and the rest of the name could not be read anywhere.
 */
class NowPlayingCutTest {
	private static final String TITLE = "A Very Long Made Up Song Title";
	private static final String ARTIST = "Made Up Band";

	/** A player playing a made-up song with a long name. */
	private static final class Player implements MediaSource {
		@Override
		public Snapshot poll() {
			return new Snapshot(new Track(TITLE, ARTIST, "", 200_000, "", "firefox"), 10_000, true, System.nanoTime());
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
			return "Made-up player";
		}
	}

	private static Controls.Row nowPlaying(SettingsScreenHarness s, int rowW) throws Exception {
		Class<?> type = Class.forName(SkyLyricsScreen.class.getName() + "$NowPlayingRow");
		var make = type.getDeclaredConstructor(SkyLyricsScreen.class);
		make.setAccessible(true);
		Controls.Row row = (Controls.Row) make.newInstance(s.screen);
		row.x = 0;
		row.y = 0;
		row.w = rowW;
		row.prepare(new ControlsTest.SixPixelFont());
		return row;
	}

	@Test
	void aLongTitleOrArtistCutShortShowsInFull() throws Exception {
		MediaTracker tracker = new MediaTracker(new Player(), () -> false);
		try (SettingsScreenHarness s = new SettingsScreenHarness()) {
			tracker.refresh();
			long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
			while (tracker.snapshot().track().isNone() && System.nanoTime() < until) {
				Thread.sleep(5);
			}
			assertFalse(tracker.snapshot().track().isNone(), "the song is playing");
			s.tracker(tracker);
			ControlsTest.SixPixelFont font = new ControlsTest.SixPixelFont();

			// the smallest window (rows 184 wide): 56 px beside the cover and the three buttons, for 180 and 72 px of text
			int smallest = SkyLyricsScreen.rowWidth(320);
			assertEquals(56, SkyLyricsScreen.nowPlayingTextRoom(smallest));
			assertEquals(List.of(TITLE + " · " + ARTIST), nowPlaying(s, smallest).cutTexts(font));
			// 100 px: only the title is cut
			assertEquals(List.of(TITLE), nowPlaying(s, 228).cutTexts(font));
			// a full-size window: both fit, no tooltip
			assertEquals(List.of(), nowPlaying(s, SkyLyricsScreen.rowWidth(456)).cutTexts(font));
			assertEquals(List.of(), s.errors());
		} finally {
			tracker.shutdown();
		}
	}
}
