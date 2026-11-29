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

import dev.beli.skylyrics.media.Snapshot;
import dev.beli.skylyrics.media.Track;

/**
 * The Record card fading out after the music stopped keeps the cover on its record and the cover's colour on its progress
 * line, as it keeps the song's name ({@link FadeOutSongTest}). The music stopping takes the cover and its colour away at
 * once (a song change to nothing), and the label turned plain purple and the line another colour as the fade began.
 */
class CardFadeCoverTest {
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

	private static Object field(RecordCard card, String name) throws ReflectiveOperationException {
		Field f = RecordCard.class.getDeclaredField(name);
		f.setAccessible(true);
		return f.get(card);
	}

	@Test
	void aCardFadingOutAfterTheMusicStoppedKeepsItsCoverAndItsColour() throws Exception {
		AlbumArt art = coverUp();
		RecordCard card = new RecordCard(null, art, null);
		assertSame(PLAYING, card.frameSong(true, PLAYING));
		assertEquals(true, field(card, "coverShown"), "showing: the cover on the record");
		assertEquals(COVER_COLOUR, field(card, "accentShown"));

		// The music stops: the player says nothing, the cover goes with its colour, and the card fades out over a few frames
		art.load(Track.NONE);
		assertFalse(art.hasTexture());
		for (int frame = 0; frame < 20; frame++) {
			Snapshot drawn = card.frameSong(false, Snapshot.NOTHING);
			assertEquals("Paper Lanterns", drawn.track().title());
			assertEquals(true, field(card, "coverShown"), "frame " + frame + " of the fade: the record's label went plain");
			assertEquals(COVER_COLOUR, field(card, "accentShown"), "frame " + frame + " of the fade: the line changed colour");
		}
	}

	@Test
	void aShowingCardFollowsTheCover() throws Exception {
		AlbumArt art = coverUp();
		RecordCard card = new RecordCard(null, art, null);
		card.frameSong(true, PLAYING);
		// The next song, whose cover is still on its way: the plain label and the usual colour at once
		Track next = new Track("Glass River", "The Made Up Band", "", 180_000, "https://covers.invalid/glass-river.jpg", "demo");
		art.load(next);
		Snapshot playing = new Snapshot(next, 0, true, 0);
		assertSame(playing, card.frameSong(true, playing));
		assertEquals(false, field(card, "coverShown"));
		assertEquals(art.color(), field(card, "accentShown"));
		assertTrue(art.color() != COVER_COLOUR, "the last song's colour is gone");
		// Gone from the screen (fully faded) and back, after the music stopped meanwhile: nothing is kept from before
		RecordCard fresh = new RecordCard(null, art, null);
		art.load(Track.NONE);
		fresh.frameSong(false, Snapshot.NOTHING);
		assertEquals(false, field(fresh, "coverShown"));
	}
}
