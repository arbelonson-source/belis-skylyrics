package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.InLanguage;
import dev.beli.skylyrics.lyrics.LrcParser;
import dev.beli.skylyrics.lyrics.LrclibClient;
import dev.beli.skylyrics.lyrics.Lyrics;
import dev.beli.skylyrics.lyrics.LyricsService;
import dev.beli.skylyrics.lyrics.LyricsService.Note;
import dev.beli.skylyrics.lyrics.LyricsService.Snapshot;
import dev.beli.skylyrics.lyrics.LyricsService.State;
import dev.beli.skylyrics.media.DemoSource;
import dev.beli.skylyrics.media.Track;

/** The Music tab's Lyrics row offers "Look again" over lyrics that were found, and "Retry" as before when none were. */
class LookAgainButtonTest {
	private static final Track SONG = new Track("Paper Lanterns", "Nova Lane", "Night Roads", 180_000, "", "spotify");
	private static final Lyrics FOUND = LrcParser.parseSynced("[00:01.00]A made-up line\n[00:05.00]Another made-up line");

	private static Snapshot snap(Lyrics l, State s) {
		return new Snapshot(SONG, l, s);
	}

	@Test
	void theButtonIsOfferedWhenLyricsWereFound() {
		assertTrue(SkyLyricsScreen.retryOffered(snap(FOUND, State.READY)));
		assertTrue(SkyLyricsScreen.retryOffered(snap(Lyrics.INSTRUMENTAL, State.READY)));
	}

	@Test
	void theButtonIsStillOfferedWhenNothingWasFoundOrTheSitesWereDown() {
		assertTrue(SkyLyricsScreen.retryOffered(snap(Lyrics.NONE, State.NOT_FOUND)));
		assertTrue(SkyLyricsScreen.retryOffered(snap(Lyrics.NONE, State.ERROR)));
	}

	@Test
	void theButtonIsNotOfferedWhileLookingOrWithNothingToLookAt() {
		assertFalse(SkyLyricsScreen.retryOffered(snap(FOUND, State.LOADING)), "a second click mid-lookup is not offered");
		assertFalse(SkyLyricsScreen.retryOffered(snap(Lyrics.NONE, State.LOADING)));
		assertFalse(SkyLyricsScreen.retryOffered(snap(Lyrics.NONE, State.IDLE)));
		assertFalse(SkyLyricsScreen.retryOffered(snap(Lyrics.NONE, State.READY)));
		Track demo = new Track("Demo", "Demo", "", 100_000, "", DemoSource.PLAYER);
		assertFalse(SkyLyricsScreen.retryOffered(new Snapshot(demo, FOUND, State.READY)), "the demo song is never asked about");
	}

	@Test
	void theTestHooksSwitchOffersTheButtonOverAMadeUpSongAndStillAsksNothing(@TempDir Path cache) throws Exception {
		AtomicInteger asked = new AtomicInteger();
		LyricsService service = new LyricsService(t -> {
			asked.incrementAndGet();
			return LrclibClient.Result.NOT_FOUND;
		}, cache);
		try {
			DemoSource.songForTest("Made-up Song", "Made-up Singer", "", "[00:01.00]A made-up line\n[00:05.00]Another made-up line");
			Track song = new DemoSource().poll().track();
			service.load(song);
			assertEquals(State.READY, service.state());
			assertEquals(2, service.lyrics().lines().size());
			assertFalse(SkyLyricsScreen.retryOffered(service.snapshot()), "off: as before");

			DemoSource.lookAgainForTest(true);
			assertTrue(SkyLyricsScreen.retryOffered(service.snapshot()));
			service.retry(); // the button pressed
			assertEquals(State.READY, service.state(), "no lookup started");
			assertEquals(2, service.lyrics().lines().size());

			DemoSource.lookAgainForTest(false);
			assertFalse(SkyLyricsScreen.retryOffered(service.snapshot()));
		} finally {
			DemoSource.lookAgainForTest(false);
			DemoSource.songForTest("", "", "", null);
			service.shutdown();
		}
		assertEquals(0, asked.get(), "no lyrics site was asked");
	}

	@Test
	void foundLyricsSayLookAgainAndTheOthersStillSayRetry() throws Exception {
		try (InLanguage en = InLanguage.of("en_us")) {
			assertEquals("Look again", SkyLyricsScreen.retryLabel(snap(FOUND, State.READY)));
			assertEquals("Retry", SkyLyricsScreen.retryLabel(snap(Lyrics.NONE, State.NOT_FOUND)));
			assertEquals("Retry", SkyLyricsScreen.retryLabel(snap(Lyrics.NONE, State.ERROR)));
		}
		try (InLanguage de = InLanguage.of("de_de")) {
			assertNotEquals("Look again", SkyLyricsScreen.retryLabel(snap(FOUND, State.READY)), "translated");
			assertNotEquals(SkyLyricsScreen.retryLabel(snap(Lyrics.NONE, State.NOT_FOUND)), SkyLyricsScreen.retryLabel(snap(FOUND, State.READY)));
		}
	}

	@Test
	void aLookAgainThatFoundNothingSaysSoAndKeepsThePlainFoundText() throws Exception {
		try (InLanguage en = InLanguage.of("en_us")) {
			assertEquals("Found, with timing", SkyLyricsScreen.lyricsStatus(SONG, snap(FOUND, State.READY), true));
			assertEquals("Nothing newer found. Keeping these lyrics.",
					SkyLyricsScreen.lyricsStatus(SONG, new Snapshot(SONG, FOUND, State.READY, Note.NOTHING_NEWER), true));
			assertEquals("Couldn't reach the lyrics sites. Keeping these lyrics.",
					SkyLyricsScreen.lyricsStatus(SONG, new Snapshot(SONG, FOUND, State.READY, Note.UNREACHABLE), true));
		}
	}

	/** The Music tab's own button, not just the rule behind it. */
	@Test
	void theLyricsRowsButtonIsOffWithNothingToLookAt() throws Exception {
		try (SettingsScreenHarness s = new SettingsScreenHarness(); InLanguage en = InLanguage.of("en_us")) {
			s.withLyricsService();
			java.lang.reflect.Method tab = SkyLyricsScreen.class.getDeclaredMethod("musicTab");
			tab.setAccessible(true);
			java.lang.reflect.Field buttons = Controls.Buttons.class.getDeclaredField("buttons");
			buttons.setAccessible(true);
			int seen = 0;
			for (Object card : (java.util.List<?>) tab.invoke(s.screen)) {
				for (Controls.Row row : ((Controls.Card) card).rows()) {
					if (row instanceof Controls.Buttons && row.label.equals("Lyrics")) {
						for (Object o : (java.util.List<?>) buttons.get(row)) {
							Controls.Button button = (Controls.Button) o;
							if (button.text().get().equals("Retry")) {
								assertFalse(button.enabled().getAsBoolean(), "no song, nothing to retry");
								seen++;
							}
						}
					}
				}
			}
			assertEquals(1, seen);
		}
	}
}
