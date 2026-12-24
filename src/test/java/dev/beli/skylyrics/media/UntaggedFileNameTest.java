package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * A song file with no title tag is named after its file, on Linux (mpv, VLC: the file's address) and on Windows (VLC: the file's
 * name as the title). A track number in front is no part of the song: "01 - Band - Song", "03. Song" and "03 Song" are the song
 * alone, by the band when one is named. Three digits are a band ("311 - Song"), as in the title cleaner's own rule, and a number
 * with no dot or leading 0 is part of the title ("99 Balloons"). Before, the first two kept the band or the number in the title,
 * and a three-digit band was taken for a track number, so none of them got lyrics.
 */
class UntaggedFileNameTest {
	/** {artist, title} the Linux reader gives an untagged file with this (escaped) file name. */
	private static String[] linux(String escapedName) {
		Track t = AsRead.linux("org.mpris.MediaPlayer2.vlc", "", "", "", "file:///m/" + escapedName);
		return new String[] {t.artist(), t.title()};
	}

	/** {artist, title} the Windows reader gives an untagged file VLC names this. */
	private static String[] windows(String name) {
		Track t = WindowsMediaSource.fromFileName(new Track(name, "", "", 0, "", "vlc"));
		return new String[] {t.artist(), t.title()};
	}

	private static void reads(String artist, String title, String name) {
		String escaped = name.replace(" ", "%20");
		assertEquals(artist + " | " + title, String.join(" | ", linux(escaped)), "Linux: " + name);
		assertEquals(artist + " | " + title, String.join(" | ", windows(name)), "Windows: " + name);
	}

	@Test
	void aTrackNumberThenBandThenSong() {
		reads("Queen", "Bohemian Rhapsody", "01 - Queen - Bohemian Rhapsody.mp3");
		reads("Nova Lane", "Paper Moon", "07 – Nova Lane – Paper Moon.flac");
	}

	@Test
	void aTrackNumberWithADotOrALeadingZero() {
		reads("", "Yesterday", "03. Yesterday.mp3");
		reads("", "Yesterday", "03 Yesterday.mp3");
		reads("", "Paper Moon", "3. Paper Moon.ogg");
		reads("Nova Lane", "Paper Moon", "12. Nova Lane - Paper Moon.mp3");
	}

	@Test
	void threeDigitsAreABand() {
		reads("311", "Amber", "311 - Amber.mp3");
		reads("112", "Paper Moon", "112 - Paper Moon.mp3");
	}

	@Test
	void aNumberThatIsPartOfTheTitleStays() {
		reads("", "99 Luftballons", "99 Luftballons.mp3");
		reads("", "0 to 100", "0 to 100.mp3");
		reads("", "2047", "2047.mp3");
		reads("Nova Lane", "7 Lanterns", "Nova Lane - 7 Lanterns.mp3");
	}

	@Test
	void whatWorkedBeforeStillDoes() {
		reads("", "Intro", "01 - Intro.mp3");
		reads("Nova Lane", "Paper Moon", "Nova Lane - Paper Moon.mp3");
		reads("", "Paper Moon", "Paper Moon.mp3");
	}

	@Test
	void anArtistTagKeepsTheRestOfTheNameAsTheTitle() {
		Track windows = WindowsMediaSource.fromFileName(new Track("03 Paper Moon.mp3", "Nova Lane", "", 0, "", "vlc"));
		assertEquals("Nova Lane", windows.artist());
		assertEquals("Paper Moon", windows.title());
		Track kept = WindowsMediaSource.fromFileName(new Track("Some Band - Some Song.mp3", "Tagged Artist", "", 0, "", "vlc"));
		assertEquals("Some Band - Some Song", kept.title());
	}
}
