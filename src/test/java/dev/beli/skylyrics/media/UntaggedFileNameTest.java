package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A song file with no title tag is named after its file, on Linux (mpv, VLC: the file's address) and on Windows (VLC: the file's
 * name as the title). A track number in front is no part of the song: "01 - Band - Song", "03. Song" and "03 Song" are the song
 * alone, by the band when one is named. Three digits are a band ("311 - Song"), as in the title cleaner's own rule, and a number
 * with no dot or leading 0 is part of the title ("99 Balloons"). Before, the first two kept the band or the number in the title,
 * and a three-digit band was taken for a track number, so none of them got lyrics. But a multi-disc album's files are numbered
 * disc first ("101 - Song" is disc 1, track 01): on Linux, where the file's folder is known, a disc's folder ("CD1") or another
 * file numbered for the same disc ("102 - ...") says so; on Windows, which has only the name, three digits are a disc and track.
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

	/** "artist | title" the Linux reader gives an untagged file at {@code file}. */
	private static String linuxAt(Path file) {
		Track t = AsRead.linux("org.mpris.MediaPlayer2.vlc", "", "", "", file.toUri().toString());
		return t.artist() + " | " + t.title();
	}

	private static Path file(Path folder, String name) throws IOException {
		Files.createDirectories(folder);
		return Files.createFile(folder.resolve(name));
	}

	@Test
	void threeDigitsAreABandOnLinux(@TempDir Path dir) throws IOException {
		assertEquals("311 | Amber", String.join(" | ", linux("311%20-%20Amber.mp3")));
		assertEquals("112 | Paper Moon", String.join(" | ", linux("112%20-%20Paper%20Moon.mp3")));
		assertEquals("311 | Amber", linuxAt(file(dir.resolve("alone"), "311 - Amber.mp3")));
		// the band's own folder: its files all start with its name
		Path band = dir.resolve("band");
		file(band, "311 - Down.mp3");
		assertEquals("311 | Amber", linuxAt(file(band, "311 - Amber.mp3")));
		// two bands' songs side by side are not one disc
		Path mixed = dir.resolve("mixed");
		file(mixed, "112 - Paper Moon.mp3");
		assertEquals("311 | Amber", linuxAt(file(mixed, "311 - Amber.mp3")));
	}

	@Test
	// The Linux reader only runs on Linux; on Windows the test's folder is a "C:\\" path it never sees from a player
	@org.junit.jupiter.api.condition.DisabledOnOs(org.junit.jupiter.api.condition.OS.WINDOWS)
	void aDiscAndTrackNumberIsNoBandOnLinux(@TempDir Path dir) throws IOException {
		// another file numbered for the same disc
		Path album = dir.resolve("Made Up Album");
		file(album, "102 - Other Song.mp3");
		file(album, "201 - Third Song.flac");
		assertEquals(" | Paper Moon", linuxAt(file(album, "101 - Paper Moon.mp3")));
		assertEquals("Nova Lane | Paper Moon", linuxAt(file(album, "103 - Nova Lane - Paper Moon.mp3")));
		// a disc's own folder, even with only one file in it
		assertEquals(" | Paper Moon", linuxAt(file(dir.resolve("CD2"), "201 - Paper Moon.mp3")));
		assertEquals(" | Paper Moon", linuxAt(file(dir.resolve("Disc 3"), "311. Paper Moon.mp3")));
	}

	/**
	 * A long playlist numbered 001, 002, ... 100: its files with a 0 in front say "100 - Song" is track 100, not a song by a band
	 * "100" (which found no lyrics). One lone "007 - Theme" among other files says nothing about a band's song beside it.
	 */
	@Test
	@org.junit.jupiter.api.condition.DisabledOnOs(org.junit.jupiter.api.condition.OS.WINDOWS)
	void theHundredthFileOfANumberedFolderIsNoBandOnLinux(@TempDir Path dir) throws IOException {
		Path top = dir.resolve("Top 100");
		file(top, "001 - First Song.mp3");
		file(top, "002. Second Song.mp3");
		file(top, "003 Third Song.ogg");
		assertEquals(" | Last Song", linuxAt(file(top, "100 - Last Song.mp3")));
		assertEquals("Nova Lane | Last Song", linuxAt(file(top, "200 - Nova Lane - Last Song.mp3")));
		// numbered with no spaces round the dash
		Path tight = dir.resolve("Tight");
		file(tight, "001-First Song.mp3");
		file(tight, "002_Second Song.mp3");
		assertEquals(" | Last Song", linuxAt(file(tight, "100 - Last Song.mp3")));
		// one number twice (the same song in two formats, two versions of a theme) is no numbered folder
		Path twice = dir.resolve("Twice");
		file(twice, "007 - Theme.mp3");
		file(twice, "007 - Theme.flac");
		file(twice, "007 - Finale.mp3");
		assertEquals("311 | Amber", linuxAt(file(twice, "311 - Amber.mp3")));
		Path mixed = dir.resolve("Downloads");
		file(mixed, "007 - Theme.mp3");
		file(mixed, "001 - cover.jpg");
		file(mixed, "01 - Two Digits.mp3");
		file(mixed, "02 - Two Digits More.mp3");
		file(mixed, "0123 Four Digits.mp3");
		file(mixed, "0815 Four Digits More.mp3");
		assertEquals("311 | Amber", linuxAt(file(mixed, "311 - Amber.mp3")));
	}

	/**
	 * A disc's folder says the file is numbered disc first only when the file's first digit is that disc's: a band named with
	 * three digits keeps its name on its deluxe edition's "CD1" (before, any disc folder made "311 - Song" disc 3, track 11, and
	 * the song was looked up with no artist).
	 */
	@Test
	@org.junit.jupiter.api.condition.DisabledOnOs(org.junit.jupiter.api.condition.OS.WINDOWS)
	void aBandsSongInADiscFolderKeepsTheBand(@TempDir Path dir) throws IOException {
		Path deluxe = dir.resolve("311").resolve("Made Up Album (Deluxe)");
		assertEquals("311 | Paper Moon", linuxAt(file(deluxe.resolve("CD1"), "311 - Paper Moon.mp3")));
		Path cd2 = deluxe.resolve("CD2");
		file(cd2, "311 - Down Low.mp3");
		assertEquals("311 | Other Song", linuxAt(file(cd2, "311 - Other Song.mp3")));
		assertEquals("808 | Paper Moon", linuxAt(file(dir.resolve("808").resolve("cd1 (Bonus)"), "808 - Paper Moon.mp3")));
		assertEquals("999 | Paper Moon", linuxAt(file(dir.resolve("Disk 02"), "999 - Paper Moon.mp3")));
		// the disc's own numbers still go, with or without other files
		assertEquals(" | Paper Moon", linuxAt(file(dir.resolve("Disk 02"), "203 - Paper Moon.mp3")));
		assertEquals(" | Paper Moon", linuxAt(file(dir.resolve("cd1 (Bonus)"), "105 - Paper Moon.mp3")));
		assertEquals(" | Third Song", linuxAt(file(dir.resolve("X").resolve("CD2"), "201 - Third Song.mp3")));
	}

	/**
	 * A rip whose every disc is numbered "1xx" in a "CD2" folder: its other files ("102 - ...") say it is disc-numbered, as in any
	 * folder; a lone "101 - Song" there could be either, and reads as by a band "101", as anywhere with nothing else to go by.
	 */
	@Test
	@org.junit.jupiter.api.condition.DisabledOnOs(org.junit.jupiter.api.condition.OS.WINDOWS)
	void aMislabelledDiscFolderGoesByItsFiles(@TempDir Path dir) throws IOException {
		Path cd2 = dir.resolve("Made Up Album").resolve("CD2");
		file(cd2, "102 - Other Song.mp3");
		assertEquals(" | Paper Moon", linuxAt(file(cd2, "101 - Paper Moon.mp3")));
		assertEquals("101 | Paper Moon", linuxAt(file(dir.resolve("Lone").resolve("CD2"), "101 - Paper Moon.mp3")));
	}

	@Test
	void aDiscAndTrackNumberIsNoBandOnWindows() {
		// Windows has only the name: three digits are a disc and track there (a three-digit band's song is then looked up
		// by its title and length alone, which can still find it; read as by a band "101", a disc's song finds nothing)
		assertEquals(" | Paper Moon", String.join(" | ", windows("101 - Paper Moon.mp3")));
		assertEquals(" | Amber", String.join(" | ", windows("311 - Amber.mp3")));
		assertEquals("Nova Lane | Paper Moon", String.join(" | ", windows("103 - Nova Lane - Paper Moon.mp3")));
	}

	/** "001-First Song", "01_Intro": a number with a 0 in front touching the name with a dash or an underscore is the track's. */
	@Test
	void aTrackNumberTouchingTheName() {
		reads("", "First Song", "001-First Song.mp3");
		reads("", "Second Song", "002_Second Song.mp3");
		reads("", "Intro", "01-Intro.flac");
		reads("", "Intro", "01- Intro.flac");
		reads("", "Intro", "01 -Intro.flac");
		reads("Nova Lane", "Paper Moon", "07-Nova Lane - Paper Moon.mp3");
		reads("", "(Intro)", "01-(Intro).mp3");
	}

	/** The 100th file of such a folder has no 0 in front: the files beside it tell, as for "100 - Last Song". */
	@Test
	@org.junit.jupiter.api.condition.DisabledOnOs(org.junit.jupiter.api.condition.OS.WINDOWS)
	void theHundredthFileTouchingItsNumberOnLinux(@TempDir Path dir) throws IOException {
		Path top = dir.resolve("Top 100");
		file(top, "001-First Song.mp3");
		file(top, "002_Second Song.mp3");
		assertEquals(" | First Song", linuxAt(top.resolve("001-First Song.mp3")));
		assertEquals(" | Last Song", linuxAt(file(top, "100-Last Song.mp3")));
		assertEquals("Nova Lane | Last Song", linuxAt(file(top, "101_Nova Lane - Last Song.mp3")));
		// a multi-disc album
		Path album = dir.resolve("Made Up Album");
		file(album, "102-Other Song.mp3");
		assertEquals(" | Paper Moon", linuxAt(file(album, "101-Paper Moon.mp3")));
		assertEquals(" | Paper Moon", linuxAt(file(dir.resolve("CD2"), "201-Paper Moon.mp3")));
		// nothing beside it says so: the number is the name's own
		assertEquals(" | 100-Year Winter", linuxAt(file(dir.resolve("alone"), "100-Year Winter.mp3")));
		Path mixed = dir.resolve("Downloads");
		file(mixed, "01-Intro.mp3");
		file(mixed, "02-Paper Moon.mp3");
		file(mixed, "500-Mile Road.mp3");
		assertEquals(" | 100-Year Winter", linuxAt(file(mixed, "100-Year Winter.mp3")));
	}

	/** Windows has only the name, and there a number touching it is as often its own. */
	@Test
	void threeDigitsTouchingTheNameStayOnWindows() {
		assertEquals(" | 100-Year Winter", String.join(" | ", windows("100-Year Winter.mp3")));
		assertEquals(" | Last Song", String.join(" | ", windows("100 - Last Song.mp3")));
	}

	/** Numbers joined by a dash, or with no 0 in front, are the name's. */
	@Test
	void namesWithANumberAndADashStay() {
		for (String name : new String[] {"50-50", "1-800-273-8255", "99-Problems", "24-7", "0-60", "00-7", "01-02-2024", "7-Eleven", "4-Ever", "808-State", "1979-Forever", "0815-Song", "007",
				"01-", "100-", "001-002"}) {
			reads("", name, name + ".mp3");
		}
		reads("Nova Lane", "50-50", "Nova Lane - 50-50.mp3");
		reads("", "50-50", "01-50-50.mp3".replace("01-", "01 - "));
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
