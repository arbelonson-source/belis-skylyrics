package dev.beli.skylyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.lyrics.LyricLine;
import dev.beli.skylyrics.lyrics.Lyrics;
import dev.beli.skylyrics.media.Track;
import dev.beli.skylyrics.render.LyricsRenderer;

/**
 * The key that has the Narrator say the line being sung, with the song's name and artist: what it says for a sung line, a
 * gap between lines, no song and Lyrics off, that it says it once per press (a held key repeats its click about thirty
 * times a second), and that the words go to the game's Narrator, which says nothing when the player has it off.
 */
class SayLineTest {
	private static final Track SONG = new Track("Paper Moon", "Nova Lane", "", 180_000, "", "spotify");
	private static final Track NO_ARTIST = new Track("Paper Moon", "", "", 180_000, "", "spotify");

	/** Sung at 0 s, 5 s and 20 s, with a break between the second and the third line, from 8 s. */
	private static final Lyrics LYRICS = new Lyrics(List.of(new LyricLine(0, "First light"), new LyricLine(5_000, "Second wind"),
			new LyricLine(8_000, ""), new LyricLine(20_000, "Third rain")), true, false);

	private static String said(boolean on, Track track, Lyrics lyrics, long timeMs) throws Exception {
		try (InLanguage in = InLanguage.of("en_us")) {
			return SayLine.phrase(on, track, lyrics, timeMs).getString();
		}
	}

	@Test
	void aSungLineIsSaidWithTheSongAndItsArtist() throws Exception {
		assertEquals("First light. Paper Moon by Nova Lane", said(true, SONG, LYRICS, 1_000));
		assertEquals("Second wind. Paper Moon by Nova Lane", said(true, SONG, LYRICS, 5_000));
	}

	@Test
	void aSongWithoutAnArtistIsSaidByItsNameAlone() throws Exception {
		assertEquals("First light. Paper Moon", said(true, NO_ARTIST, LYRICS, 1_000));
	}

	@Test
	void inAGapTheNextLineIsSaidAsComingUp() throws Exception {
		// The break line itself, and the time before the first line
		assertEquals("Next line: Third rain. Paper Moon by Nova Lane", said(true, SONG, LYRICS, 9_000));
		Lyrics late = new Lyrics(List.of(new LyricLine(30_000, "Late start")), true, false);
		assertEquals("Next line: Late start. Paper Moon by Nova Lane", said(true, SONG, late, 2_000));
	}

	@Test
	void whenNothingMoreWillBeSungItSaysThereAreNoWordsRightNow() throws Exception {
		// A long way past the last line (the bar and card stop showing it 1.5 s after the line ends), an instrumental song,
		// a song without lyrics
		assertEquals("No words right now. Paper Moon by Nova Lane", said(true, SONG, LYRICS, 60_000));
		assertEquals("No words right now. Paper Moon by Nova Lane", said(true, SONG, Lyrics.INSTRUMENTAL, 1_000));
		assertEquals("No words right now. Paper Moon by Nova Lane", said(true, SONG, Lyrics.NONE, 1_000));
	}

	@Test
	void noSongAndLyricsOffAreSaidInTheirOwnWords() throws Exception {
		assertEquals("No song playing", said(true, Track.NONE, Lyrics.NONE, 0));
		assertEquals("Lyrics off", said(false, SONG, LYRICS, 1_000));
		assertEquals("Lyrics off", said(false, Track.NONE, Lyrics.NONE, 0));
	}

	@Test
	void theLinesAreSaidInTheGameLanguage() throws Exception {
		try (InLanguage in = InLanguage.of("de_de")) {
			String german = SayLine.phrase(true, SONG, LYRICS, 1_000).getString();
			assertFalse(german.isBlank() || german.contains("skylyrics.") || german.contains(" by "), german);
		}
	}

	@Test
	void theLineIsReadAtTheTimeTheSkyShowsIt() {
		// The song's own timing and the general one, and the moment the next line takes over early
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.syncOffsetMs = 200;
		cfg.setSongOffset(SONG, 300);
		assertEquals(1_000 + 500 + LyricsRenderer.LEAD_MS, LyricsRenderer.songTime(1_000, cfg, SONG));
		assertEquals(1_000 + 200 + LyricsRenderer.LEAD_MS, LyricsRenderer.songTime(1_000, cfg, NO_ARTIST_OTHER));
	}

	private static final Track NO_ARTIST_OTHER = new Track("Glass River", "Nova Lane", "", 180_000, "", "spotify");

	/** A held key as the game clicks it: the press, then about one and a half clicks a tick; the phrases the Narrator got. */
	private static List<String> heard(SayLine key, int heldTicks) {
		List<String> heard = new ArrayList<>();
		Supplier<Component> phrase = () -> Component.literal("a line");
		key.tick(1, true, phrase, c -> heard.add(c.getString()));
		for (int t = 1; t < heldTicks; t++) {
			key.tick(t % 2 == 0 ? 2 : 1, true, phrase, c -> heard.add(c.getString()));
		}
		key.tick(0, false, phrase, c -> heard.add(c.getString()));
		return heard;
	}

	@Test
	void aHeldKeySaysItOnceNotOnEveryRepeat() {
		SayLine key = new SayLine(KeyPresses.of("say_line"));
		assertEquals(List.of("a line"), heard(key, 30));
		assertEquals(List.of("a line"), heard(key, 3), "pressed again");
	}

	@Test
	void aQuickTapThatEndsBeforeTheTickIsSaidToo() {
		SayLine key = new SayLine(KeyPresses.of("say_line"));
		List<String> heard = new ArrayList<>();
		key.tick(1, false, () -> Component.literal("tap"), c -> heard.add(c.getString()));
		key.tick(0, false, () -> Component.literal("none"), c -> heard.add(c.getString()));
		assertEquals(List.of("tap"), heard);
	}

	@Test
	void nothingIsWorkedOutUntilTheKeyIsPressed() {
		SayLine key = new SayLine(KeyPresses.of("say_line"));
		int[] asked = {0};
		for (int t = 0; t < 5; t++) {
			key.tick(0, false, () -> {
				asked[0]++;
				return Component.empty();
			}, c -> asked[0] += 100);
		}
		assertEquals(0, asked[0]);
	}
}
