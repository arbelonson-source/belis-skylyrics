package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;

/**
 * The name v0.9.0 gave a song, remembered for the song today's reading made of it: what {@link SongNames090} notes. (How a
 * timing v0.9.0 saved is found with it is in OldSongName090TimingTest.) Songs are made up.
 */
class SongNames090Test {
	private static Track read(String title, String artist, String player) {
		return new Track(title, artist, "", 183_000, "", player, "");
	}

	/** What v0.9.0 named it, as "title / artist". */
	private static String then(Track read) {
		Track then = TitleCleaner090.clean(read);
		return then.title() + " / " + then.artist();
	}

	@Test
	void v090sOwnReadingsStillWork() {
		// what v0.9.0 read already, unlike v0.8.0: its frozen rules keep doing it
		assertEquals("Paper Moon / Nova Lane", then(read("【MV】Nova Lane - Paper Moon", "Label Channel", "firefox")));
		assertEquals("Paper Moon / Nova Lane", then(read("Paper Moon | Nova Lane", "Nova Lane", "firefox")));
		assertEquals("Paper Moon / Nova Lane", then(read("Nova Lane - Paper Moon | Official Video", "Some Uploads", "chrome")));
		assertEquals("Paper Moon / Nova Lane", then(new Track("Nova Lane - Paper Moon", "", "", 0, "", "vlc", "http://radio.example.net/live")));
		assertEquals("Paper Moon / Nova Lane", then(read("Paper Moon", "Nova Lane - Topic", "firefox")));
		// and what changed since: v0.9.0 left these as they were
		assertEquals("Paper Moon (Clipe Oficial) / Nova Lane", then(read("Nova Lane - Paper Moon (Clipe Oficial)", "Some Uploads", "firefox")));
		assertEquals("Nova Lane ‐ Paper Moon / Some Uploads", then(read("Nova Lane ‐ Paper Moon", "Some Uploads", "firefox")));
		assertEquals("Paper Moon / Nova Lane", then(read("Nova Lane - Paper Moon (Official Remix)", "Some Uploads", "firefox")));
	}

	@Test
	void aSongNamedOtherwiseIsNoted() {
		Track read = read("Nova Lane ‐ Paper Moon", "Some Uploads", "firefox");
		Track today = TitleCleaner.clean(read);
		assertSame(today, SongNames090.note(read, today));
		Track then = SongNames090.named090(today);
		assertNotNull(then);
		assertEquals("Nova Lane ‐ Paper Moon / Some Uploads", then.title() + " / " + then.artist());
	}

	@Test
	void aTitleMarkedVideoKeepsItsOldName() {
		// v0.9.0 read "Artist《Song》MV" as a song of that whole name by the channel
		Track read = read("Nova Lane《Paper Moon》MV", "Some Uploads", "firefox");
		Track today = TitleCleaner.clean(read);
		assertEquals("Paper Moon / Nova Lane", today.title() + " / " + today.artist());
		SongNames090.note(read, today);
		Track then = SongNames090.named090(today);
		assertNotNull(then);
		assertEquals("Nova Lane《Paper Moon》MV / Some Uploads", then.title() + " / " + then.artist());
	}

	@Test
	void aTitleMarkedSongAfterADashKeepsItsOldName() {
		// v0.9.0 split "Artist - 《Song》 MV" at the dash and kept the marks and the video word in the song's name
		for (String title : new String[] {"Nova Lane - 《Paper Moon》 MV", "Nova Lane - 《Paper Moon》"}) {
			Track read = read(title, "Some Uploads", "firefox");
			Track today = TitleCleaner.clean(read);
			assertEquals("Paper Moon / Nova Lane", today.title() + " / " + today.artist(), title);
			SongNames090.note(read, today);
			Track then = SongNames090.named090(today);
			assertNotNull(then, title);
			assertEquals(title.substring("Nova Lane - ".length()) + " / Nova Lane", then.title() + " / " + then.artist());
		}
	}

	@Test
	void aLyricVideoInTitleMarksAndASingerInABracketKeepTheirOldNames() {
		// v0.9.0 kept "Lyrics" and the marks in the song's name, and read "【Artist】《Song》MV" on the artist's own channel as a
		// song of that whole name
		Track lyrics = read("Nova Lane - 《Paper Moon》 Lyrics", "Some Uploads", "firefox");
		Track bracket = read("【Nova Lane】《Paper Moon》MV", "Nova Lane", "firefox");
		for (Track read : new Track[] {lyrics, bracket}) {
			Track today = TitleCleaner.clean(read);
			assertEquals("Paper Moon / Nova Lane", today.title() + " / " + today.artist(), read.title());
			SongNames090.note(read, today);
			assertNotNull(SongNames090.named090(today), read.title());
		}
		assertEquals("《Paper Moon》 Lyrics / Nova Lane", then(lyrics));
		assertEquals("【Nova Lane】《Paper Moon》MV / Nova Lane", then(bracket));
		// on another channel the bracket is read as v0.9.0 read it, so there is no old name to keep
		Track elsewhere = read("【Nova Lane】《Paper Moon》MV", "Some Uploads", "firefox");
		Track today = TitleCleaner.clean(elsewhere);
		assertEquals(then(elsewhere), today.title() + " / " + today.artist());
	}

	@Test
	void aSongNamedAlikeIsNotNoted() {
		Track read = read("Quiet Harbour", "Nova Lane", "spotify");
		Track today = TitleCleaner.clean(read);
		assertSame(today, SongNames090.note(read, today));
		assertNull(SongNames090.named090(today));
		assertSame(Track.NONE, SongNames090.note(read, Track.NONE));
		assertNull(SongNames090.named090(Track.NONE));
	}

	@Test
	void aRemixIsNotNotedUnderTheSongsName() {
		// v0.9.0 named "(Official Remix)" like the song, so the timing it saved under that name may be the song's
		Track read = read("Nova Lane - Paper Moon (Official Remix)", "Some Uploads", "firefox");
		Track today = TitleCleaner.clean(read);
		assertEquals("Paper Moon (Remix)", today.title());
		SongNames090.note(read, today);
		assertNull(SongNames090.named090(today));
	}
}
