package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/** A song every reader names as v0.9.0 did is not noted with a v0.9.0 name (its timing is under today's name already). Made-up names. */
class SongNames090ReadersTest {
	@Test
	void aTaggedFileIsNotNoted() {
		Track now = AsRead.linux("org.mpris.MediaPlayer2.vlc", "Glass Harbour", "Nova Lane", "", "file:///music/Nova%20Lane%20%E2%80%90%20Glass%20Harbour.flac");
		assertNull(SongNames090.named090(now), now.toString());
	}

	@Test
	void aPlainHyphenFileIsNotNoted() {
		Track linux = AsRead.linux("org.mpris.MediaPlayer2.mpv", "", "", "", "file:///music/Nova%20Lane%20-%20Tin%20Lantern.mp3");
		assertNull(SongNames090.named090(linux), linux.toString());
		Track windows = AsRead.windows("vlc.exe", "Nova Lane - Copper Fields.flac", "", "");
		assertNull(SongNames090.named090(windows), windows.toString());
	}

	@Test
	void aMacRadioLineSplitAsInV090IsNotNoted() {
		Track now = AsRead.mac("North Wave FM", "Nova Lane - Silver Docks");
		assertNull(SongNames090.named090(now), now.toString());
	}
}
