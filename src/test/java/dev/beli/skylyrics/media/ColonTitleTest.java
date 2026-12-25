package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;

import org.junit.jupiter.api.Test;

/** Video titles with a colon where others have a dash or a bracket: "Song / Artist：MUSIC VIDEO" and "Band: Song [OFFICIAL VIDEO]". */
class ColonTitleTest {
	private static void reads(String title, String channel, String artist, String song) {
		Track t = TitleCleaner.clean(new Track(title, channel, "", 0, "", "firefox"));
		assertEquals(artist + " | " + song, t.artist() + " | " + t.title(), title + " @ " + channel);
	}

	@Test
	void aVideoTagAfterAColonOrBetweenDashesGoes() {
		reads("怪獣の花唄 / Vaundy：MUSIC VIDEO", "Vaundy", "Vaundy", "怪獣の花唄");
		reads("架空の歌 / 架空の歌手：Official Video", "Some Uploads", "架空の歌手", "架空の歌");
		reads("Nova Lane - Paper Moon: Official Video", "Some Uploads", "Nova Lane", "Paper Moon");
		reads("Nova Lane - Paper Moon：MV", "Some Uploads", "Nova Lane", "Paper Moon");
		reads("LiSA『紅蓮華』 -MUSiC CLiP-", "LiSA Official YouTube", "LiSA", "紅蓮華");
		// words that may be the song's stay
		reads("Nova Lane - Radio: Video", "Some Uploads", "Nova Lane", "Radio: Video");
		reads("Nova Lane - Side A: Music", "Some Uploads", "Nova Lane", "Side A: Music");
	}

	@Test
	void aBandBeforeAColonOnItsOwnOrItsLabelsChannel() {
		reads("twenty one pilots: Stressed Out [OFFICIAL VIDEO]", "twenty one pilots", "twenty one pilots", "Stressed Out");
		reads("twenty one pilots: Stressed Out [OFFICIAL VIDEO]", "Fueled By Ramen", "twenty one pilots", "Stressed Out");
		reads("Nova Lane: Paper Moon (from Made Up Film: The Album) [OFFICIAL VIDEO]", "Made Up Records", "Nova Lane", "Paper Moon (from Made Up Film: The Album)");
		reads("Nova Lane: \"Paper Moon\" (Official Video)", "NovaLaneVEVO", "Nova Lane", "Paper Moon");
	}

	/** A colon is part of many a song's name, and on any other channel nothing says which it is. */
	@Test
	void aSongWithAColonStays() {
		reads("Act II: Paper Moon (Official Video)", "Nova Lane", "Nova Lane", "Act II: Paper Moon");
		reads("Interlude: Dawn (Official MV)", "Nova Lane", "Nova Lane", "Interlude: Dawn");
		reads("Nova Lane - Act II: Paper Moon (Official Video)", "Made Up Records", "Nova Lane", "Act II: Paper Moon");
		reads("Nova Lane: Live at Made Up Hall", "Nova Lane", "Nova Lane", "Nova Lane: Live at Made Up Hall");
		reads("Paper Moon 3:16 (Official Video)", "Made Up Records", "Made Up Records", "Paper Moon 3:16");
		reads("Paper Moon (Act II: Dawn)", "Made Up Records", "Made Up Records", "Paper Moon (Act II: Dawn)");
		reads("Making of Paper Moon: Part 2", "Made Up Records", "Made Up Records", "Making of Paper Moon: Part 2"); // no video's tag: any video of the label's
		// the colon is inside the quoted song
		reads("Nova Lane 'Act II: Dawn' Special Clip Teaser (Official Video)", "Made Up Entertainment", "Made Up Entertainment", "Nova Lane 'Act II: Dawn' Special Clip Teaser");
		reads("Don't Stop Band: Paper Moon (Official Video)", "Made Up Records", "Don't Stop Band", "Paper Moon"); // an apostrophe opens no quote
		// a music site names an album, and its titles are releases
		assertEquals("Nova Lane: Paper Moon", TitleCleaner.clean(new Track("Nova Lane: Paper Moon", "Nova Lane", "Some Album", 0, "", "firefox")).title());
		assertEquals("Nova Lane: Paper Moon", TitleCleaner.clean(new Track("Nova Lane: Paper Moon", "Nova Lane", "", 0, "", "spotify")).title());
	}

	@Test
	void aLongTitleOfColonsIsReadAtOnce() {
		for (String part : new String[] {": ", ":", "：", " : ", ": music ", " -video "}) {
			String title = "Nova" + part.repeat(3000);
			assertTimeoutPreemptively(Duration.ofSeconds(2), () -> TitleCleaner.clean(new Track(title, "Nova", "", 0, "", "firefox")));
		}
	}
}
