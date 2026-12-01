package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.media.Snapshot;
import dev.beli.skylyrics.media.Track;

/**
 * The top bar fading out after the music stopped keeps the round cover and the cover's colour (the progress line, the
 * equaliser, the word highlight), as it keeps the song's name ({@link FadeOutSongTest}). The music stopping takes the cover
 * and its colour away at once (a song change to nothing), and the cover turned into the plain note and the colours changed
 * as the fade began. The Record card does the same ({@link CardFadeCoverTest}).
 */
class BarFadeCoverTest {
	/** A made-up song with a cover. */
	private static final Track SONG = new Track("Paper Lanterns", "The Made Up Band", "Night Album", 200_000,
			"https://covers.invalid/paper-lanterns.jpg", "demo");
	private static final Snapshot PLAYING = new Snapshot(SONG, 30_000, true, 0);
	/** The colour taken from the song's cover. */
	private static final int COVER_COLOUR = 0x3366FF;

	/** Takes tasks and never runs them: the cover's download stays under way, nothing goes to the network. */
	private static final class Never extends AbstractExecutorService {
		@Override
		public void execute(Runnable command) {
		}

		@Override
		public void shutdown() {
		}

		@Override
		public List<Runnable> shutdownNow() {
			return List.of();
		}

		@Override
		public boolean isShutdown() {
			return false;
		}

		@Override
		public boolean isTerminated() {
			return false;
		}

		@Override
		public boolean awaitTermination(long timeout, TimeUnit unit) {
			return true;
		}
	}

	/** The song's cover on the GPU, with its colour, as when it has been downloaded and uploaded. */
	private static AlbumArt coverUp() throws ReflectiveOperationException {
		AlbumArt art = new AlbumArt(new Never());
		art.load(SONG);
		Field start = AlbumArt.class.getDeclaredField("songStartGen");
		start.setAccessible(true);
		art.markUploaded(start.getLong(art));
		art.color = COVER_COLOUR;
		assertTrue(art.hasTexture(), "the cover is up");
		return art;
	}

	private static boolean coverShown(NowPlayingHud hud) throws ReflectiveOperationException {
		Field f = NowPlayingHud.class.getDeclaredField("coverShown");
		f.setAccessible(true);
		return (boolean) f.get(hud);
	}

	/** The colour the bar draws its progress line, equaliser and word highlight in, with the accent set to the album's. */
	private static int accent(NowPlayingHud hud) {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.barAccent = SkyLyricsConfig.BarAccent.ALBUM;
		return hud.accent(cfg);
	}

	@Test
	void aBarFadingOutAfterTheMusicStoppedKeepsItsCoverAndItsColour() throws Exception {
		AlbumArt art = coverUp();
		NowPlayingHud hud = new NowPlayingHud(null, null, art);
		hud.frameSong(true, PLAYING);
		assertTrue(coverShown(hud), "showing: the cover on the round art");
		assertEquals(COVER_COLOUR, accent(hud));

		// The music stops: the player says nothing, the cover goes with its colour, and the bar fades out over a few frames
		art.load(Track.NONE);
		assertFalse(art.hasTexture());
		assertTrue(art.color() != COVER_COLOUR, "the cover's colour is gone");
		for (int frame = 0; frame < 20; frame++) {
			hud.frameSong(false, Snapshot.NOTHING);
			assertTrue(coverShown(hud), "frame " + frame + " of the fade: the round cover turned into the plain note");
			assertEquals(COVER_COLOUR, accent(hud), "frame " + frame + " of the fade: the line and the equaliser changed colour");
		}
	}

	@Test
	void aShowingBarFollowsTheCover() throws Exception {
		AlbumArt art = coverUp();
		NowPlayingHud hud = new NowPlayingHud(null, null, art);
		hud.frameSong(true, PLAYING);
		// The next song, whose cover is still on its way: the plain note and the usual colour at once
		Track next = new Track("Glass River", "The Made Up Band", "", 180_000, "https://covers.invalid/glass-river.jpg", "demo");
		art.load(next);
		Snapshot playing = new Snapshot(next, 0, true, 0);
		hud.frameSong(true, playing);
		assertFalse(coverShown(hud), "the new song has no cover yet: the note");
		assertEquals(art.color(), accent(hud));
		assertTrue(art.color() != COVER_COLOUR, "the last song's colour is gone");
	}

	@Test
	void aSongChangeWhileTheBarFadesOutShowsTheNewSongWithoutTheOldCover() throws Exception {
		AlbumArt art = coverUp();
		NowPlayingHud hud = new NowPlayingHud(null, null, art);
		hud.frameSong(true, PLAYING);
		art.load(Track.NONE);
		hud.frameSong(false, Snapshot.NOTHING);
		assertTrue(coverShown(hud));
		// A new song starts before the fade ended: the bar shows again, now with the new song's (not yet loaded) cover
		Track next = new Track("Glass River", "The Made Up Band", "", 180_000, "https://covers.invalid/glass-river.jpg", "demo");
		art.load(next);
		hud.frameSong(true, new Snapshot(next, 0, true, 0));
		assertFalse(coverShown(hud), "the old cover is not shown for the new song");
		assertEquals(art.color(), accent(hud));
	}

	@Test
	void aBarFadedOutAndBackAfterTheMusicStoppedKeepsNothingFromBefore() throws Exception {
		AlbumArt art = coverUp();
		NowPlayingHud hud = new NowPlayingHud(null, null, art);
		hud.frameSong(true, PLAYING);
		art.load(Track.NONE);
		// Gone from the screen (the HUD forgets what it showed once fully faded) and back, with nothing playing yet
		NowPlayingHud fresh = new NowPlayingHud(null, null, art);
		assertSame(Snapshot.NOTHING, shown(fresh, Snapshot.NOTHING));
		assertFalse(coverShown(fresh));
	}

	private static Snapshot shown(NowPlayingHud hud, Snapshot reading) throws ReflectiveOperationException {
		hud.frameSong(false, reading);
		Field f = NowPlayingHud.class.getDeclaredField("shownReading");
		f.setAccessible(true);
		return (Snapshot) f.get(hud);
	}
}
