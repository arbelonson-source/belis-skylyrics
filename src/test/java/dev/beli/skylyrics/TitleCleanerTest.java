package dev.beli.skylyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.media.TitleCleaner;
import dev.beli.skylyrics.media.Track;

class TitleCleanerTest {
	private static Track track(String title, String artist, String player) {
		return new Track(title, artist, "", 200_000, "", player);
	}

	@Test
	void spotifyTracksAreLeftAlone() {
		Track t = track("Song - Live", "Band", "spotify");
		assertSame(t, TitleCleaner.clean(t));
	}

	@Test
	void browserVideoTitlesAreSplit() {
		Track t = TitleCleaner.clean(track("Some Band - Cool Song (Official Video)", "SomeBandVEVO", "firefox"));
		assertEquals("Some Band", t.artist());
		assertEquals("Cool Song", t.title());
	}

	@Test
	void topicChannelSuffixIsDropped() {
		Track t = TitleCleaner.clean(track("Cool Song", "Some Band - Topic", "chromium"));
		assertEquals("Some Band", t.artist());
	}

	@Test
	void versionTagIsNotTakenForTheSongName() {
		Track t = TitleCleaner.clean(track("Made Up Song - Remastered 2011", "Made Up Band", "firefox"));
		assertEquals("Made Up Band", t.artist());
		assertEquals("Made Up Song - Remastered 2011", t.title());
		assertEquals("Made Up Band", TitleCleaner.clean(track("Made Up Song - Live at Some Hall", "Made Up Band", "chromium")).artist());
		assertEquals("Made Up Band", TitleCleaner.clean(track("Made Up Song - 2009 Remaster", "Made Up Band", "firefox")).artist());
	}

	@Test
	void songsThatStartLikeATagAreStillSplit() {
		Track t = TitleCleaner.clean(track("Made Up Band - Live Forever And Ever", "SomeChannel", "firefox"));
		assertEquals("Made Up Band", t.artist());
		assertEquals("Live Forever And Ever", t.title());
	}

	@Test
	void topicChannelTitlesAreNeverSplit() {
		Track t = TitleCleaner.clean(track("Made Up Song - From the Made Up Movie", "Made Up Band - Topic", "firefox"));
		assertEquals("Made Up Band", t.artist());
		assertEquals("Made Up Song - From the Made Up Movie", t.title());
	}

	@Test
	void searchTitleDropsVersionNoise() {
		assertEquals("Song", TitleCleaner.forSearch("Song - Remastered 2011"));
		assertEquals("Song", TitleCleaner.forSearch("Song - 2011 Remaster"));
		assertEquals("Song", TitleCleaner.forSearch("Song (feat. Someone)"));
	}

	@Test
	void searchTitleOnlyCutsAtASpacedDash() {
		assertEquals("Re-Live", TitleCleaner.forSearch("Re-Live"));
		assertEquals("Made Up Re-Edit", TitleCleaner.forSearch("Made Up Re-Edit"));
		assertEquals("Made Up Song", TitleCleaner.forSearch("Made Up Song \u2014 Remastered 2011"));
		assertEquals("Made Up Song", TitleCleaner.forSearch("Made Up Song \u2013 Live"));
	}

	@Test
	void searchTitleDropsGuestArtists() {
		assertEquals("Made Up Song", TitleCleaner.forSearch("Made Up Song (with SOMEONE)"));
		assertEquals("Made Up Song", TitleCleaner.forSearch("Made Up Song [with Someone & Another]"));
		assertEquals("Made Up Song", TitleCleaner.forSearch("Made Up Song (feat. Someone)"));
		assertEquals("Made Up Song", TitleCleaner.forSearch("Made Up Song [Ft. Someone]"));
		assertEquals("Made Up Song", TitleCleaner.forSearch("Made Up Song (prod. Someone)"));
		assertEquals("Without You", TitleCleaner.forSearch("Without You"));
	}

	@Test
	void searchTitleDropsGuestArtistsInOtherSpellings() {
		assertEquals("Made Up Song", TitleCleaner.forSearch("Made Up Song\uFF08feat. Someone\uFF09"));
		assertEquals("Made Up Song", TitleCleaner.forSearch("Made Up Song \uFF08with Someone\uFF09"));
		assertEquals("Made Up Song", TitleCleaner.forSearch("Made Up Song \u3010feat. Someone\u3011"));
		assertEquals("Made Up Song", TitleCleaner.forSearch("Made Up Song feat. Someone"));
		assertEquals("Made Up Song", TitleCleaner.forSearch("Made Up Song FT. Someone Else"));
		assertEquals("Made Up Song", TitleCleaner.forSearch("Made Up Song ft Someone"));
		assertEquals("Made Up Song", TitleCleaner.forSearch("Made Up Song featuring Someone & Another"));
		assertEquals("Made Up Song", TitleCleaner.forSearch("Made Up Song (feat. Someone)"));
	}

	@Test
	void searchTitleKeepsRealTitlesThatLookLikeCredits() {
		assertEquals("Feel It", TitleCleaner.forSearch("Feel It"));
		assertEquals("Lift Me Up", TitleCleaner.forSearch("Lift Me Up"));
		assertEquals("Feathers", TitleCleaner.forSearch("Feathers"));
		assertEquals("Defeat Of Me", TitleCleaner.forSearch("Defeat Of Me"));
		assertEquals("Soft Light", TitleCleaner.forSearch("Soft Light"));
		assertEquals("feat. Someone", TitleCleaner.forSearch("feat. Someone"));
		assertEquals("Ft. Someone", TitleCleaner.forSearch("Ft. Someone"));
		assertEquals("Featuring You", TitleCleaner.forSearch("Featuring You"));
		assertEquals("Song Ft", TitleCleaner.forSearch("Song Ft"));
		assertEquals("A Feat Of Strength", TitleCleaner.forSearch("A Feat Of Strength"));
	}

	@Test
	void aTitleCardKeepsBandNamesWhole() {
		assertEquals("Simon & Garfunkel", TitleCleaner.shownArtist("Simon & Garfunkel"));
		assertEquals("Tyler, The Creator", TitleCleaner.shownArtist("Tyler, The Creator"));
		assertEquals("Made Up, Band", TitleCleaner.shownArtist(" Made Up, Band "));
		assertEquals("Someone Long Named",
				TitleCleaner.shownArtist("Someone Long Named, Another Long Name, A Third One"));
		assertEquals("Tyler, The Creator",
				TitleCleaner.shownArtist("Tyler, The Creator, Someone Else, And Another Name"));
		assertEquals("Someone With A Long Name",
				TitleCleaner.shownArtist("Someone With A Long Name feat. Another"));
	}

	@Test
	void mainArtistIsTheFirstOne() {
		assertEquals("A", TitleCleaner.mainArtist("A, B & C"));
		assertEquals("A", TitleCleaner.mainArtist("A feat. B"));
	}

	@Test
	void mainArtistSplitsCjkAndArabicJoins() {
		assertEquals("米津玄師", TitleCleaner.mainArtist("米津玄師、菅田将暉"));
		assertEquals("周杰伦", TitleCleaner.mainArtist("周杰伦，蔡依林"));
		assertEquals("عمرو دياب", TitleCleaner.mainArtist("عمرو دياب، تامر حسني"));
		assertEquals("Ado", TitleCleaner.mainArtist("Ado × YOASOBI"));
		assertEquals("Ado", TitleCleaner.mainArtist("Ado ×YOASOBI"));
		assertEquals("Ado", TitleCleaner.mainArtist("Ado× YOASOBI"));
		// with no space on either side × may be part of one name, as a stylised band name writes it: not cut
		assertEquals("Ado×YOASOBI", TitleCleaner.mainArtist("Ado×YOASOBI"));
		assertEquals("Nova×Lane", TitleCleaner.mainArtist("Nova×Lane"));
		// between Chinese, Japanese or Korean names × splits with no space too: those names never hold one
		assertEquals("周杰伦", TitleCleaner.mainArtist("周杰伦×方文山"));
		assertEquals("米津玄師", TitleCleaner.mainArtist("米津玄師×菅田将暉"));
		assertEquals("ヨルシカ", TitleCleaner.mainArtist("ヨルシカ×米津玄師"));
		assertEquals("ハチー", TitleCleaner.mainArtist("ハチー×りぶ"));
		assertEquals("아이유", TitleCleaner.mainArtist("아이유×태연"));
		// a Latin name on one side may still be a stylised name: not cut
		assertEquals("DAOKO×米津玄師", TitleCleaner.mainArtist("DAOKO×米津玄師"));
		assertEquals("米津玄師×DAOKO", TitleCleaner.mainArtist("米津玄師×DAOKO"));
		assertEquals("AC/DC", TitleCleaner.mainArtist("AC/DC"));
		assertEquals("Tyler, The Creator", TitleCleaner.mainArtist("Tyler, The Creator"));
	}

	@Test
	void aBandNamedWithACommaAndTheStaysWhole() {
		assertEquals("Tyler, The Creator", TitleCleaner.mainArtist("Tyler, The Creator"));
		assertEquals("Tyler, the Creator", TitleCleaner.mainArtist("Tyler, the Creator"));
		assertEquals("Tyler, The Creator", TitleCleaner.mainArtist("Tyler, The Creator & Someone Else"));
		assertEquals("Tyler, The Creator", TitleCleaner.mainArtist("Tyler, The Creator, Someone Else"));
		assertEquals("A", TitleCleaner.mainArtist("A, Theodora"));
		assertEquals("A", TitleCleaner.mainArtist("A, B & C"));
	}

	@Test
	void anArtistMatchesByWholeNamesNotByLettersInsideAnotherName() {
		assertTrue(TitleCleaner.artistMatches("Made Up Band", "made up band"));
		assertTrue(TitleCleaner.artistMatches("Made Up Band", "Made Up Band & Friends"));
		assertTrue(TitleCleaner.artistMatches("Made Up Band", "Made Up Band feat. Guest Singer"));
		assertTrue(TitleCleaner.artistMatches("Made Up Band", "Made Up"), "a shorter credit of the same name");
		assertTrue(TitleCleaner.artistMatches("AC/DC", "ACDC"));
		assertTrue(TitleCleaner.artistMatches("Beyonc\u00e9", "Beyonce"));
		assertTrue(TitleCleaner.artistMatches("Guns N' Roses", "Guns N Roses"));
		assertTrue(TitleCleaner.artistMatches("王菲", "王菲 & 那英"));
		assertTrue(TitleCleaner.artistMatches("王菲", "王菲/那英"));
		assertTrue(TitleCleaner.artistMatches("陳奕迅", "陈奕迅"));
		assertFalse(TitleCleaner.artistMatches("Eve", "Steve Nova"));
		assertFalse(TitleCleaner.artistMatches("Eve", "Evermore"));
		assertFalse(TitleCleaner.artistMatches("王菲", "王菲菲"));
		assertFalse(TitleCleaner.artistMatches("Made Up Band", "Other Singer"));
		assertFalse(TitleCleaner.artistMatches("Made Up Band", "!!!"));
		assertFalse(TitleCleaner.artistMatches("", "Made Up Band"));
	}

	@Test
	void aNameThatChangesScriptWithNoGapIsTwoWords() {
		// NetEase and the lyrics sites write a singer's Latin and Chinese, Japanese or Korean names together, often with no gap
		assertTrue(TitleCleaner.artistMatches("G.E.M.", "G.E.M.邓紫棋"));
		assertTrue(TitleCleaner.artistMatches("邓紫棋", "G.E.M.邓紫棋"));
		assertTrue(TitleCleaner.artistMatches("G.E.M.", "G.E.M邓紫棋"));
		assertTrue(TitleCleaner.artistMatches("鄧紫棋", "GEM邓紫棋"), "Traditional to Simplified too");
		assertTrue(TitleCleaner.artistMatches("張天賦", "MC张天赋"));
		assertTrue(TitleCleaner.artistMatches("MC张天赋", "张天赋"));
		assertTrue(TitleCleaner.artistMatches("아이유", "IU아이유"), "Hangul");
		assertTrue(TitleCleaner.artistMatches("Made Up Band", "Made Up Bandさくら"), "Kana");
		// the whole-name guards stay
		assertFalse(TitleCleaner.artistMatches("王菲", "王菲菲"));
		assertFalse(TitleCleaner.artistMatches("Eve", "Steve Nova"));
		assertFalse(TitleCleaner.artistMatches("Eve", "Steve王"));
		// Chinese characters next to Kana are one Japanese name, and Kana's long mark "ー" is no gap
		assertFalse(TitleCleaner.artistMatches("山田", "山田ハナ"));
		assertFalse(TitleCleaner.artistMatches("パー", "スーパー"));
	}

	@Test
	void anArtistWhoseNameStartsWithASeparatorKeepsIt() {
		assertEquals("&Nova", TitleCleaner.mainArtist("&Nova"));
		assertEquals("&Nova", TitleCleaner.mainArtist("&Nova, Someone Else"));
		assertEquals("&Nova", TitleCleaner.mainArtist(" &Nova feat. Someone Else"));
	}

	@Test
	void instrumentalAndKaraokeAreNotTheSungSong() {
		different("Song (Instrumental)", "Song");
		different("Song [Karaoke Version]", "Song");
		different("Song (Backing Track)", "Song");
		different("Song (A Cappella)", "Song");
		different("Song (Acapella)", "Song");
		different("Song (Off Vocal)", "Song");
		same("Song (Instrumental)", "Song (Instrumental)");
		same("Song (Remastered)", "Song");
	}

	@Test
	void shortAndNonEnglishInstrumentalTagsAreNotTheSungSong() {
		// K-pop and J-pop releases call the instrumental "(Inst.)"; NetEase uploads say "(伴奏)" (backing track) or
		// "(纯音乐)", Japanese ones "(カラオケ)", "(オフボーカル)" or "(インスト)"
		different("Song (Inst.)", "Song");
		different("Song (Inst)", "Song");
		different("Song (Inst. Ver.)", "Song");
		different("歌 (伴奏)", "歌");
		different("歌 (伴奏版)", "歌");
		different("歌 (纯音乐)", "歌");
		different("歌 (オリジナル・カラオケ)", "歌");
		different("歌 (オフボーカル)", "歌");
		different("歌 (インスト)", "歌");
		same("Song (Inst.)", "Song (Instrumental)");
		same("Song (Inst.)", "Song (Inst.)");
		// a word that only starts like it is no tag
		same("Song (Instinct Edit)", "Song");
	}

	@Test
	void anInstrumentalOrKaraokeTagKeepsItsWordWhenItsNoiseGoes() {
		// "Artist - Song (Official Instrumental)" on YouTube: the whole bracket went as noise, and the sung song's lyrics
		// were shown over the instrumental
		Track t = TitleCleaner.clean(track("Some Band - Cool Song (Official Instrumental)", "SomeBandVEVO", "firefox"));
		assertEquals("Some Band", t.artist());
		assertEquals("Cool Song (Instrumental)", t.title());
		assertFalse(TitleCleaner.sameSong(t.title(), "Cool Song"));
		assertTrue(TitleCleaner.sameSong(t.title(), "Cool Song (Instrumental)"));
		assertEquals("Cool Song (Karaoke)", TitleCleaner.clean(track("Some Band - Cool Song [Karaoke Video]", "x", "chromium")).title());
		assertEquals("Song (Instrumental)", TitleCleaner.forSearch("Song (Instrumental Audio)"));
		assertEquals("Song (Inst)", TitleCleaner.forSearch("Song (Inst. HD)"));
		// the other noise still goes
		assertEquals("Song", TitleCleaner.forSearch("Song (Official Audio)"));
		assertEquals("Cool Song", TitleCleaner.clean(track("Some Band - Cool Song (Official Video)", "x", "firefox")).title());
	}

	private static void same(String a, String b) {
		assertTrue(TitleCleaner.sameSong(a, b), a + " / " + b);
		assertTrue(TitleCleaner.sameSong(b, a), b + " / " + a);
	}

	private static void different(String a, String b) {
		assertFalse(TitleCleaner.sameSong(a, b), a + " / " + b);
		assertFalse(TitleCleaner.sameSong(b, a), b + " / " + a);
	}

	@Test
	void sameSongIgnoresVersionTagsCreditsCaseAccentsAndPunctuation() {
		same("Song", "Song");
		same("Song", "Song (feat. X)");
		same("Song", "Song - Remastered 2011");
		same("Song", "Song (Radio Edit)");
		same("Song", "Song [Live]");
		same("Song", "Song (Live at Wembley)");
		same("Song (2011 Remaster)", "Song");
		same("Beyonc\u00e9", "Beyonce");
		same("Don\u2019t", "Don't");
		same("Rock & Roll", "Rock and Roll");
		same("\u05e9\u05dc\u05d5\u05dd", "\u05e9\u05dc\u05d5\u05dd!");
		same("\u591c\u306b\u99c6\u3051\u308b", "\u591c\u306b\u99c6\u3051\u308b");
		same("\u4f60\u597d", "\u4f60\u597d (Live)");
		same("\uc548\ub155", "\uc548\ub155");
		same("\u0645\u0631\u062d\u0628\u0627", "\u0645\u0631\u062d\u0628\u0627\u064b");
		// Uploads that add the title's romanisation or translation in brackets
		same("\u591c\u306b\u99c6\u3051\u308b", "\u591c\u306b\u99c6\u3051\u308b (Yoru ni Kakeru)");
		same("\u7a3b\u9999", "\u7a3b\u9999 [Dao Xiang]");
	}

	@Test
	void sameSongTellsDifferentSongsApart() {
		different("Yellow", "Fix You");
		different("Hello", "Hello Again");
		different("Hello", "Hello (Remix)");
		different("Song (Part 1)", "Song (Part 2)");
		different("Song", "Song (Part 2)");
		different("Song", "Song (Interlude)");
		different("Song", "Song [Reprise]");
		different("\u591c\u306b\u99c6\u3051\u308b", "Yoru ni Kakeru");
		different("!!!", "???");
		assertFalse(TitleCleaner.sameSong("Song", ""));
		assertFalse(TitleCleaner.sameSong("Song", "  "));
	}

	@Test
	void aHugeTitleWithAnUnclosedBracketIsStillQuick() {
		// Titles come from players and lyrics sites; these shapes made the bracket patterns backtrack for minutes
		String[] hostile = {
				"(" + "from x ".repeat(2000),
				"(" + "official live ".repeat(2000),
				"[" + "a".repeat(10000),
				"Song" + " - live".repeat(2000),
				"\uFF08" + "with ".repeat(3000)};
		org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofSeconds(15), () -> {
			for (String h : hostile) {
				TitleCleaner.sameSong(h, h + "x");
				TitleCleaner.forSearch(h);
				TitleCleaner.clean(new Track(h, h + " - Topic", "", 200_000, "", "firefox", ""));
			}
		});
	}

	@Test
	void cappingNeverSplitsAnEmoji() {
		String s = "a".repeat(TitleCleaner.MAX_TEXT - 1) + "\uD83C\uDFB5" + "b";
		String c = TitleCleaner.capped(s);
		assertFalse(Character.isHighSurrogate(c.charAt(c.length() - 1)));
		assertTrue(c.length() <= TitleCleaner.MAX_TEXT, "never longer than the cap: " + c.length());
		// the emoji straddles the cut: it is dropped whole, not halved
		assertEquals("a".repeat(TitleCleaner.MAX_TEXT - 1), c);
		// one that fits before the cut stays whole
		String fits = "a".repeat(TitleCleaner.MAX_TEXT - 2) + "\uD83C\uDFB5" + "b";
		assertEquals("a".repeat(TitleCleaner.MAX_TEXT - 2) + "\uD83C\uDFB5", TitleCleaner.capped(fits));
		assertEquals("short", TitleCleaner.capped("short"));
	}


	@Test
	void versionWordAfterTheDashIsNotTheSongName() {
		// Spotify's Web Player in a browser: the title is "Song - Version", the artist is the real one
		Track remix = TitleCleaner.clean(track("Levels - Skrillex Remix", "Avicii", "firefox"));
		assertEquals("Avicii", remix.artist());
		assertEquals("Levels - Skrillex Remix", remix.title());
		Track taylor = TitleCleaner.clean(track("Bad Blood - Taylor's Version", "Taylor Swift", "firefox"));
		assertEquals("Taylor Swift", taylor.artist());
		assertEquals("Bad Blood - Taylor's Version", taylor.title());
		for (String tail : new String[] {"Slowed + Reverb", "Sped Up", "slowed down", "Remastered 2011", "Remaster", "Radio Edit", "Extended Mix", "Acoustic Version"}) {
			Track t = TitleCleaner.clean(track("Song - " + tail, "Real Artist", "firefox"));
			assertEquals("Real Artist", t.artist(), tail);
		}
	}

	@Test
	void aFilmOrStudioTagAfterTheDashIsNotTheSongName() {
		// Spotify's Web Player in a browser names a song from a film "Song - From \"Film\"", and a session "Song - Recorded at
		// ...": the artist it gives is the real one, and the bar showed 'From "Film"' by "Song" instead
		Track film = TitleCleaner.clean(track("Paper Lanterns - From \"The Quiet Harbor\"", "Mira Vale", "firefox"));
		assertEquals("Mira Vale", film.artist());
		assertEquals("Paper Lanterns - From \"The Quiet Harbor\"", film.title());
		for (String tail : new String[] {"From \u201CThe Quiet Harbor\u201D", "From 'Glass Tide'", "From The Quiet Harbor Soundtrack",
				"From the Motion Picture Glass Tide", "From the Netflix Series \"Glass Tide\"", "Recorded at Harbor Studios",
				"Recorded Live at the Glass Hall", "Bonus Track"}) {
			Track t = TitleCleaner.clean(track("Paper Lanterns - " + tail, "Mira Vale", "chromium"));
			assertEquals("Mira Vale", t.artist(), tail);
			assertEquals("Paper Lanterns - " + tail, t.title(), tail);
		}
		// The lyrics search already took it for a version of the song
		assertEquals("Paper Lanterns", TitleCleaner.forSearch(film.title()));
		// A video's song that only starts with "From" is still "Artist - Song"
		Track start = TitleCleaner.clean(track("Mira Vale - From The Start Again", "MiraValeVEVO", "firefox"));
		assertEquals("Mira Vale", start.artist());
		assertEquals("From The Start Again", start.title());
		Track rec = TitleCleaner.clean(track("Mira Vale - Recorded Memories", "MiraValeVEVO", "firefox"));
		assertEquals("Mira Vale", rec.artist());
		assertEquals("Recorded Memories", rec.title());
	}

	@Test
	void aSongThatStartsWithFromKeepsItsArtistWhenItsFilmIsInBrackets() {
		// A soundtrack song's video: "Artist - From Here On (from Film Soundtrack)". The film is named in the brackets after
		// the song's own name, so the part after the dash is still the song; taken for a 'From "Film"' tag, the bar showed
		// the whole video title by the channel, and the lyrics were looked up as a song called "Mira Vale"
		for (String tail : new String[] {"(from The Quiet Harbor Soundtrack)", "(Movie Version)", "[From the Netflix Series Glass Tide]",
				"(From \"The Quiet Harbor\" Soundtrack)"}) {
			Track t = TitleCleaner.clean(track("Mira Vale - From Here On " + tail, "MiraValeVEVO", "firefox"));
			assertEquals("Mira Vale", t.artist(), tail);
			assertEquals("From Here On " + tail, t.title(), tail);
		}
		// A tag whose film comes before any bracket is still a tag
		Track tag = TitleCleaner.clean(track("Paper Lanterns - From The Quiet Harbor Soundtrack (Deluxe)", "Mira Vale", "firefox"));
		assertEquals("Mira Vale", tag.artist());
	}

	@Test
	void artistDashSongStillSplitsWhenNoVersionWordEndsIt() {
		Track a = TitleCleaner.clean(track("Avicii - Levels", "AviciiVEVO", "firefox"));
		assertEquals("Avicii", a.artist());
		assertEquals("Levels", a.title());
		Track mix = TitleCleaner.clean(track("Little Mix - Shout Out to My Ex", "LittleMixVEVO", "firefox"));
		assertEquals("Little Mix", mix.artist());
		assertEquals("Shout Out to My Ex", mix.title());
	}

	@Test
	void noiseTailAfterABarOrDashIsDropped() {
		Track t = TitleCleaner.clean(track("Some Band - Cool Song | Official Music Video", "SomeBandVEVO", "firefox"));
		assertEquals("Some Band", t.artist());
		assertEquals("Cool Song", t.title());
		assertEquals("Cool Song", TitleCleaner.clean(track("Some Band - Cool Song - Official Audio", "x", "firefox")).title());
		assertEquals("Cool Song", TitleCleaner.clean(track("Some Band - Cool Song | Lyrics", "x", "firefox")).title());
		assertEquals("Cool Song | Part 2", TitleCleaner.clean(track("Some Band - Cool Song | Part 2", "x", "firefox")).title());
		// "Official Remix" is not all noise, so it stays; the first dash is still "Artist - Song"
		Track remix = TitleCleaner.clean(track("Some Band - Cool Song | Official Remix", "x", "firefox"));
		assertEquals("Some Band", remix.artist());
		assertEquals("Cool Song | Official Remix", remix.title());
		assertEquals("Song", TitleCleaner.forSearch("Song | Official Music Video"));
		assertEquals("Song", TitleCleaner.forSearch("Song - 4K Visualizer"));
		assertEquals("Song | Part 2", TitleCleaner.forSearch("Song | Part 2"));
		assertTrue(TitleCleaner.sameSong("Song", "Song | Official Video"));
	}

	@Test
	void aSecondDashKeepsTheArtistSongSplit() {
		Track t = TitleCleaner.clean(track("Nirvana - Smells Like Teen Spirit - Remastered 2011", "NirvanaVEVO", "firefox"));
		assertEquals("Nirvana", t.artist());
		assertEquals("Smells Like Teen Spirit - Remastered 2011", t.title());
		Track r = TitleCleaner.clean(track("Avicii - Levels - Skrillex Remix", "AviciiVEVO", "firefox"));
		assertEquals("Avicii", r.artist());
		assertEquals("Levels - Skrillex Remix", r.title());
		Track web = TitleCleaner.clean(track("Levels - Skrillex Remix", "Avicii", "firefox"));
		assertEquals("Avicii", web.artist());
		assertEquals("Levels - Skrillex Remix", web.title());
	}

	@Test
	void aOneWordSongNamedLikeANoiseWordKeepsItsName() {
		Track t = TitleCleaner.clean(track("Madonna - Music", "MadonnaVEVO", "firefox"));
		assertEquals("Madonna", t.artist());
		assertEquals("Music", t.title());
		assertEquals("Video", TitleCleaner.clean(track("India.Arie - Video", "IndiaArieVEVO", "firefox")).title());
		assertEquals("Audio", TitleCleaner.clean(track("Some Band - Audio", "x", "firefox")).title());
		assertEquals("Song - Music", TitleCleaner.forSearch("Song - Music"));
		assertEquals("Cool Song", TitleCleaner.clean(track("Some Band - Cool Song | Lyrics", "x", "firefox")).title());
		assertEquals("Cool Song", TitleCleaner.clean(track("Some Band - Cool Song - Music Video", "x", "firefox")).title());
	}

	@Test
	void fullwidthLettersMatchPlainOnes() {
		assertTrue(TitleCleaner.sameSong("\uFF22\uFF4C\uFF55\uFF45", "Blue"));
	}

	@Test
	void withoutVersionBracketsDropsOnlyVersionTags() {
		assertEquals("Song", TitleCleaner.withoutVersionBrackets("Song (2011 Remaster)"));
		assertEquals("Song", TitleCleaner.withoutVersionBrackets("Song [Live]"));
		assertEquals("Song", TitleCleaner.withoutVersionBrackets("Song (From \"Film\")"));
		assertEquals("Song (Remix)", TitleCleaner.withoutVersionBrackets("Song (Remix)"));
		assertEquals("Song (Part 2)", TitleCleaner.withoutVersionBrackets("Song (Part 2)"));
		assertEquals("Song (Instrumental)", TitleCleaner.withoutVersionBrackets("Song (Instrumental)"));
		assertEquals("Song (Karaoke)", TitleCleaner.withoutVersionBrackets("Song (Karaoke)"));
		assertEquals("Song (Instrumental Version)", TitleCleaner.withoutVersionBrackets("Song (Instrumental Version)"));
	}

	@Test
	void marksOnOtherScriptsStillTellWordsApart() {
		assertFalse(TitleCleaner.sameSong("\u0915\u093e", "\u0915\u0940"));
		assertFalse(TitleCleaner.sameSong("\u30d0", "\u30cf"));
		assertTrue(TitleCleaner.sameSong("Beyonc\u00e9", "Beyonce"));
		assertTrue(TitleCleaner.sameSong("Cafe\u0301", "Cafe"));
		assertTrue(TitleCleaner.sameSong("\u0439", "\u0438\u0306"));
		// Hebrew points and Arabic harakat are optional in writing, so they fold away
		assertTrue(TitleCleaner.sameSong("\u05e9\u05dc\u05d5\u05dd", "\u05e9\u05c1\u05b8\u05dc\u05d5\u05b9\u05dd"));
		assertTrue(TitleCleaner.sameSong("\u0645\u062d\u0645\u062f", "\u0645\u064f\u062d\u064e\u0645\u0651\u064e\u062f"));
		assertEquals(TitleCleaner.key("\u0645\u062d\u0645\u062f"), TitleCleaner.key("\u0645\u064f\u062d\u064e\u0645\u0651\u064e\u062f"));
		assertNotEquals(TitleCleaner.key("\u0915\u093e"), TitleCleaner.key("\u0915\u0940"));
		assertEquals(TitleCleaner.key("Beyonc\u00e9"), TitleCleaner.key("beyonce"));
	}

	@Test
	void spotifysOtherVersionTagsAfterTheDashAreLeftOutOfTheSearch() {
		// Spotify names versions "Song - Album Version", "Song - Acoustic", "Song - Demo", "Song - Bonus Track" and "Song - Recorded
		// at ...": those were searched for whole, and neither the site's "Song" nor its "Song (Acoustic)" counted as the song
		for (String tail : new String[] {"Album Version", "Acoustic", "Acoustic Version", "Demo", "Demo Version", "Bonus Track",
				"Recorded at Harbor Studios", "Recorded Live at the Glass Hall"}) {
			assertEquals("Paper Lanterns", TitleCleaner.forSearch("Paper Lanterns - " + tail), tail);
			same("Paper Lanterns - " + tail, "Paper Lanterns");
		}
		same("Paper Lanterns - Acoustic", "Paper Lanterns (Acoustic)");
		same("Paper Lanterns - Demo", "Paper Lanterns [Demo]");
		// A word that only starts like one, and an instrumental (another recording), stay
		assertEquals("Paper Lanterns - Demolition", TitleCleaner.forSearch("Paper Lanterns - Demolition"));
		assertEquals("Paper Lanterns - Recorded Memories", TitleCleaner.forSearch("Paper Lanterns - Recorded Memories"));
		assertEquals("Paper Lanterns - Instrumental", TitleCleaner.forSearch("Paper Lanterns - Instrumental"));
		different("Paper Lanterns - Instrumental", "Paper Lanterns");
	}

	@Test
	void noiseInFullWidthOrLenticularBracketsIsDropped() {
		// Japanese, Chinese and Korean uploads put the noise in ［］, （） or 【】: "Artist - Song［Official Video］",
		// "【MV】Artist - Song". It stayed in the song's name (no lyrics found), or in the artist's
		Track wide = TitleCleaner.clean(track("Some Band - Cool Song［Official Video］", "SomeBandChannel", "firefox"));
		assertEquals("Some Band", wide.artist());
		assertEquals("Cool Song", wide.title());
		Track mv = TitleCleaner.clean(track("【MV】Some Band - Cool Song", "SomeBandChannel", "firefox"));
		assertEquals("Some Band", mv.artist());
		assertEquals("Cool Song", mv.title());
		assertEquals("Cool Song", TitleCleaner.clean(track("Some Band - Cool Song（Official Audio）", "x", "chromium")).title());
		assertEquals("Cool Song", TitleCleaner.clean(track("Some Band - Cool Song 【Official Music Video】", "x", "firefox")).title());
		assertEquals("Cool Song", TitleCleaner.forSearch("Cool Song〔Lyric Video〕"));
		// An instrumental keeps its word, as in plain brackets; a bracket with no noise word stays
		assertEquals("Cool Song (Instrumental)", TitleCleaner.forSearch("Cool Song【Official Instrumental】"));
		assertEquals("Cool Song（Part 2）", TitleCleaner.forSearch("Cool Song（Part 2）"));
	}

	@Test
	void aSpedUpOrSlowedVersionIsNotTheSong() {
		// "Song (Sped Up)" sings the same words faster: matched as "Song", its timed lines ran later and later behind the music
		different("Song (Sped Up)", "Song");
		different("Song [sped up]", "Song");
		different("Song (Slowed + Reverb)", "Song");
		different("Song (Slowed)", "Song");
		different("Song (Nightcore)", "Song");
		different("Song (Sped Up Version)", "Song");
		different("Song - Sped Up", "Song");
		same("Song (Sped Up)", "Song (Sped Up)");
		same("Song (Sped Up)", "Song - Sped Up");
		same("Song (Slowed + Reverb)", "Song (Slowed & Reverb)");
		// and it is never searched for as the song
		assertEquals("Song (Sped Up Version)", TitleCleaner.withoutVersionBrackets("Song (Sped Up Version)"));
	}

	@Test
	void netEasesSpedUpAndSlowedCopiesAreNotTheSong() {
		// NetEase names them "Song (加速版)" (sped up), "(降速版)", "(减速版)" or "(慢速版)" (slowed), "(倍速版)", "(1.25倍速)" (times the speed)
		for (String version : new String[] {"(加速版)", "(降速版)", "(减速版)", "(減速版)", "(慢速版)", "(倍速版)", "(1.25倍速)"}) {
			different("Paper Lanterns", "Paper Lanterns " + version);
			different("紙の灯籠", "紙の灯籠" + version);
		}
		same("Paper Lanterns (Sped Up)", "Paper Lanterns (加速版)");
		same("Paper Lanterns (Slowed)", "Paper Lanterns (慢速版)");
		// "加速" (faster) on its own is a word songs are named with, as in 心跳加速 (heartbeat racing)
		same("心跳加速 (Heartbeat)", "心跳加速");
		same("Heartbeat (心跳加速)", "Heartbeat");
	}

	@Test
	void aVideoTitledSongThenArtistOnTheArtistsChannelIsNotSwapped() {
		// "Cool Song | Some Band" or "Cool Song - Some Band" on the band's own channel: the song was taken for the artist and the
		// band for the song, so the bar showed them the wrong way round and nothing was found
		Track bar = TitleCleaner.clean(track("Cool Song | Some Band", "Some Band", "firefox"));
		assertEquals("Some Band", bar.artist());
		assertEquals("Cool Song", bar.title());
		Track dash = TitleCleaner.clean(track("Cool Song - Some Band (Official Video)", "SomeBandVEVO", "firefox"));
		assertEquals("Some Band", dash.artist());
		assertEquals("Cool Song", dash.title());
		// "Artist - Song" on the artist's channel, and a song named like its band, stay as they were
		Track usual = TitleCleaner.clean(track("Some Band - Cool Song", "Some Band", "firefox"));
		assertEquals("Some Band", usual.artist());
		assertEquals("Cool Song", usual.title());
		Track named = TitleCleaner.clean(track("Some Band - Some Band", "Some Band", "firefox"));
		assertEquals("Some Band", named.artist());
		assertEquals("Some Band", named.title());
		// On another channel nothing tells, so the first part is the artist as before
		Track other = TitleCleaner.clean(track("Cool Song - Some Band", "Music Uploads", "firefox"));
		assertEquals("Cool Song", other.artist());
		assertEquals("Some Band", other.title());
	}

	@Test
	void aJapaneseVideoTitledSongSlashArtistIsSplit() {
		// Japanese uploads put the song first and the artist after a slash, "Song / Artist" or "Song／Artist": the whole title was
		// taken for the song's name, by the channel, and no lyrics were found
		Track own = TitleCleaner.clean(track("紙の灯籠 / Mira Vale", "Glass Tide / Mira Vale", "firefox"));
		assertEquals("Mira Vale", own.artist());
		assertEquals("紙の灯籠", own.title());
		Track wide = TitleCleaner.clean(track("【MV】紙の灯籠／Mira Vale【Official Music Video】", "Label Channel", "firefox"));
		assertEquals("Mira Vale", wide.artist());
		assertEquals("紙の灯籠", wide.title());
		Track feat = TitleCleaner.clean(track("紙の灯籠 / Mira Vale feat. Guest Singer", "Label Channel", "firefox"));
		assertEquals("Mira Vale feat. Guest Singer", feat.artist());
		assertEquals("紙の灯籠", feat.title());
		// a Latin title on the artist's own channel, either way round
		Track latin = TitleCleaner.clean(track("Paper Lanterns / Mira Vale", "Mira Vale", "firefox"));
		assertEquals("Mira Vale", latin.artist());
		assertEquals("Paper Lanterns", latin.title());
		Track first = TitleCleaner.clean(track("Mira Vale / Paper Lanterns", "Mira Vale Official", "firefox"));
		assertEquals("Mira Vale", first.artist());
		assertEquals("Paper Lanterns", first.title());
		// A song whose own name has the slash stays whole: from a music site (it names an album), on another channel, on a topic
		// channel, with no spaces round the slash, or with a version after it
		for (Track t : new Track[] {new Track("Love / Hate", "Some Band", "Some Album", 200_000, "", "firefox"),
				new Track("紙の灯籠 / 夜の歌", "Mira Vale", "Glass Tide", 200_000, "", "firefox"), track("Love / Hate", "Some Band", "firefox"),
				track("1/3の灯籠", "Label Channel", "firefox"),
				track("紙の灯籠 / Live", "Label Channel", "firefox"), track("Love / Hate", "Some Band", "spotify")}) {
			assertSame(t, TitleCleaner.clean(t), t.toString());
		}
		assertEquals("紙の灯籠 / Mira Vale", TitleCleaner.clean(track("紙の灯籠 / Mira Vale", "Mira Vale - Topic", "firefox")).title());
	}

	private static void split(String video, String artist, String title) {
		Track t = TitleCleaner.clean(track(video, "Label Channel", "firefox"));
		assertEquals(artist, t.artist(), video);
		assertEquals(title, t.title(), video);
	}

	@Test
	void aVideoTitleThatQuotesItsSongIsSplit() {
		// K-pop and J-pop videos name the song in quotes or corner brackets, often with no dash: "Artist 'Song' Official MV",
		// "Artist「Song」 Music Video". The whole title was looked up as the song, by the label's channel, and nothing was found
		split("Mira Vale 'Paper Lanterns' Official MV", "Mira Vale", "Paper Lanterns");
		split("Mira Vale ‘Paper Lanterns’ M/V", "Mira Vale", "Paper Lanterns");
		split("Mira Vale \"Paper Lanterns\" Music Video", "Mira Vale", "Paper Lanterns");
		split("Mira Vale “Paper Lanterns” MV", "Mira Vale", "Paper Lanterns");
		split("Rock N' Rollers 'Paper Lanterns' Official Video", "Rock N' Rollers", "Paper Lanterns");
		split("Mira Vale「Paper Lanterns」 Official Music Video", "Mira Vale", "Paper Lanterns");
		split("Mira Vale『Paper Lanterns』MV", "Mira Vale", "Paper Lanterns");
		split("Mira Vale MV「Paper Lanterns」", "Mira Vale", "Paper Lanterns");
		split("Mira Vale「Paper Lanterns」MUSIC VIDEO（TV Anime「Glass Tide」 Opening）", "Mira Vale", "Paper Lanterns");
		// The same quotes after a dash
		split("Mira Vale - ‘Paper Lanterns’ M/V", "Mira Vale", "Paper Lanterns");
		split("Mira Vale - 'Paper Lanterns'", "Mira Vale", "Paper Lanterns");
		split("Mira Vale - 「Paper Lanterns」", "Mira Vale", "Paper Lanterns");
		// Not when the quotes are part of the song's name, or nothing after them says it is a video
		split("Paper Lanterns 'Glass Tide' Theme", "Label Channel", "Paper Lanterns 'Glass Tide' Theme");
		split("Paper Lanterns 'Glass Tide'", "Label Channel", "Paper Lanterns 'Glass Tide'");
		split("Rock 'n' Roll Dreams", "Label Channel", "Rock 'n' Roll Dreams");
		split("Paper Lanterns「Glass Tide」 Theme", "Label Channel", "Paper Lanterns「Glass Tide」 Theme");
		split("「Paper Lanterns」", "Label Channel", "「Paper Lanterns」");
		split("Paper Lanterns「Glass Tide」", "Label Channel", "Paper Lanterns「Glass Tide」");
		split("Mira Vale - It's 'Paper Lanterns' Again", "Mira Vale", "It's 'Paper Lanterns' Again");
		// A topic channel and a music app say what the song is already
		Track topic = TitleCleaner.clean(track("Mira Vale 'Paper Lanterns' MV", "Mira Vale - Topic", "firefox"));
		assertEquals("Mira Vale 'Paper Lanterns' MV", topic.title());
		Track app = track("Mira Vale 'Paper Lanterns' MV", "Mira Vale", "spotify");
		assertSame(app, TitleCleaner.clean(app));
	}

	@Test
	void anArtistListJoinedWithSemicolonsOrSlashesIsCutToTheFirstArtist() {
		// Many taggers join a file's artists with "; " or " / "
		assertEquals("Made Up Band", TitleCleaner.mainArtist("Made Up Band; Guest Singer"));
		assertEquals("Made Up Band", TitleCleaner.mainArtist("Made Up Band;Guest Singer"));
		assertEquals("Made Up Band", TitleCleaner.mainArtist("Made Up Band / Guest Singer"));
		// a name with a slash in it stays whole
		assertEquals("AB/CD", TitleCleaner.mainArtist("AB/CD"));
	}

	@Test
	void otherBrowsersVideoTitlesAreSplitToo() {
		// Firefox's relatives name their player after themselves (Floorp, Waterfox, a distribution's "firefox-esr"), and GNOME Web
		// by its app id and window ("org.gnome.Epiphany.instance-3"): their video titles were taken for the song's name whole
		for (String player : new String[] {"floorp", "waterfox", "firefox-esr", "firefox-nightly", "org.gnome.Epiphany.instance-3",
				"org.gnome.Epiphany.Devel.Sandboxed.instance-1", "chromium.XYZ"}) {
			Track t = TitleCleaner.clean(track("Some Band - Cool Song (Official Video)", "SomeBandVEVO", player));
			assertEquals("Some Band", t.artist(), player);
			assertEquals("Cool Song", t.title(), player);
		}
		// a music player is still left alone
		Track mpv = track("Some Band - Cool Song", "", "mpv");
		assertSame(mpv, TitleCleaner.clean(mpv));
	}

	@Test
	void aRadioStreamsArtistDashSongTitleIsSplit() {
		// VLC and mpv playing a web radio stream send what the station is playing as the title, "Artist - Song", with no artist:
		// it was looked up as a song of that whole name and never got lyrics
		Track vlc = TitleCleaner.clean(new Track("Mira Vale - Paper Lanterns", "", "", 0, "", "vlc", "http://radio.example/stream"));
		assertEquals("Mira Vale", vlc.artist());
		assertEquals("Paper Lanterns", vlc.title());
		Track mpv = TitleCleaner.clean(new Track("Mira Vale - Paper Lanterns - Radio Edit", "", "", 0, "", "mpv", "https://radio.example/live.mp3"));
		assertEquals("Mira Vale", mpv.artist());
		assertEquals("Paper Lanterns - Radio Edit", mpv.title());
		// A version tag after the dash is the song's, not an artist's
		Track live = new Track("Paper Lanterns - Live", "", "", 0, "", "vlc", "http://radio.example/stream");
		assertSame(live, TitleCleaner.clean(live));
		// A stream that names its artist, a local file (the Linux reader names it from its file), a song with no address and a
		// Spotify song stay as they are
		for (Track t : new Track[] {new Track("Mira Vale - Paper Lanterns", "Station FM", "", 0, "", "vlc", "http://radio.example/stream"),
				new Track("Mira Vale - Paper Lanterns", "", "", 200_000, "", "vlc", "file:///music/Paper%20Lanterns.flac"),
				new Track("Mira Vale - Paper Lanterns", "", "", 200_000, "", "vlc"),
				new Track("Mira Vale - Paper Lanterns", "", "", 200_000, "", "spotify", "spotify:track:abc")}) {
			assertSame(t, TitleCleaner.clean(t), t.toString());
		}
	}

	@Test
	void aWebFilesTrackNumberIsNoArtist() {
		// mpv playing a file from a web server names it after the file, "01 - Intro.mp3": the track number was taken for the
		// artist, as the Linux reader's own file names never take it
		Track file = TitleCleaner.clean(new Track("01 - Paper Lanterns.mp3", "", "", 0, "", "mpv", "http://192.168.1.10:8200/MediaItems/22.mp3"));
		assertEquals("", file.artist());
		assertEquals("Paper Lanterns.mp3", file.title());
		assertEquals("", TitleCleaner.clean(new Track("7 - Paper Lanterns", "", "", 0, "", "vlc", "http://radio.example/stream")).artist());
		assertEquals("", TitleCleaner.clean(new Track("007 - Paper Lanterns", "", "", 0, "", "vlc", "http://radio.example/stream")).artist());
		// a band named with a number, as stations play them ("311", "112"), is still the artist
		Track band = TitleCleaner.clean(new Track("311 - Paper Lanterns", "", "", 0, "", "vlc", "http://radio.example/stream"));
		assertEquals("311", band.artist());
		assertEquals("Paper Lanterns", band.title());
	}

	@Test
	void aStationWhoseServerHasItsNameIsNoArtist() {
		// Stations that name themselves before the show ("Glass Tide Radio - Morning Show") were shown as the show by the station.
		// Where the stream's server has the station's name, that first part is the station's, and the title stays whole
		Track station = new Track("Glass Tide Radio - Morning Show", "", "", 0, "", "vlc", "http://stream.glasstideradio.example:8000/live.mp3");
		assertSame(station, TitleCleaner.clean(station));
		// What the station plays is still split, and so is a short name found there by chance ("Live" in "live.example")
		Track song = TitleCleaner.clean(new Track("Mira Vale - Paper Lanterns", "", "", 0, "", "vlc", "http://stream.glasstideradio.example/live.mp3"));
		assertEquals("Mira Vale", song.artist());
		assertEquals("Paper Lanterns", song.title());
		Track live = TitleCleaner.clean(new Track("Live - Paper Lanterns", "", "", 0, "", "vlc", "http://live.glasstideradio.example/live.mp3"));
		assertEquals("Live", live.artist());
		// and a file whose path names its artist (a music server's folders, Spotify's own files)
		Track file = TitleCleaner.clean(new Track("Mira Vale - Paper Lanterns", "", "", 0, "", "mpv", "http://nas.example/music/Mira%20Vale/Paper%20Lanterns.mp3"));
		assertEquals("Mira Vale", file.artist());
		Track local = TitleCleaner.clean(new Track("Mira Vale - Paper Lanterns", "", "", 0, "", "spotify", "https://open.spotify.com/local/Mira%20Vale/x/Paper%20Lanterns/200"));
		assertEquals("Mira Vale", local.artist());
	}

	@Test
	void japaneseChineseAndKoreanNoiseWordsAreDroppedToo() {
		// "【公式】" (official), "【歌詞付き】" (with lyrics), "(PV)", "【中文字幕】" (Chinese subtitles), "(가사)" (lyrics): they stayed in
		// the song's name, and the song had no lyrics
		Track official = TitleCleaner.clean(track("Some Band - Cool Song【公式】", "SomeBandChannel", "firefox"));
		assertEquals("Some Band", official.artist());
		assertEquals("Cool Song", official.title());
		Track lyrics = TitleCleaner.clean(track("【歌詞付き】Some Band - Cool Song", "SomeBandChannel", "firefox"));
		assertEquals("Some Band", lyrics.artist());
		assertEquals("Cool Song", lyrics.title());
		for (String noise : new String[] {"(PV)", "【PV】", "【中文字幕】", "（官方版）", "【動態歌詞】", "[高音質]", "(가사)", "[뮤직비디오]", "【公式MV】"}) {
			assertEquals("Cool Song", TitleCleaner.forSearch("Cool Song " + noise), noise);
		}
		// "Artist「Song」公式MV" is a video title like "Artist「Song」Official MV"
		Track quoted = TitleCleaner.clean(track("Some Band「Cool Song」公式MV", "Label Channel", "firefox"));
		assertEquals("Some Band", quoted.artist());
		assertEquals("Cool Song", quoted.title());
		// a bracket of other words stays
		assertEquals("Cool Song (歌)", TitleCleaner.forSearch("Cool Song (歌)"));
	}

	@Test
	void anInstrumentalAfterTheDashIsNotTheSungSong() {
		// Spotify names an instrumental "Song - Instrumental", "Song - Acoustic Instrumental" or "Song - Live Instrumental": the
		// version word went for the search and the sung song's lyrics were shown over it, and its own instrumental copy
		// "Song (Instrumental)" didn't count
		different("Song - Acoustic Instrumental", "Song");
		different("Song - Live Instrumental", "Song");
		different("Song - Remastered 2011 Instrumental", "Song");
		different("Song - Instrumental", "Song");
		different("Song - Karaoke Version", "Song");
		same("Song - Instrumental", "Song (Instrumental)");
		same("Song - Inst.", "Song (Inst.)");
		// it is searched for (and shown) with its instrumental tag, as "Song (Instrumental)" is
		assertEquals("Song - Acoustic Instrumental", TitleCleaner.forSearch("Song - Acoustic Instrumental"));
		assertEquals("Song - Live Instrumental", TitleCleaner.forSearch("Song - Live Instrumental"));
		// the sung song's versions still match
		same("Song - Acoustic", "Song");
		assertEquals("Song", TitleCleaner.forSearch("Song - Live at the Glass Hall"));
	}

	@Test
	void onlyADashPartThatIsItselfTheTagMakesAnInstrumental() {
		// "Song - Live at the Karaoke Club" is sung live, "Song - From \"Karaoke Nights\"" is a film's song: the word anywhere after
		// the dash made them instrumentals, so the sung song's lyrics were refused, and they were searched with the tag
		same("Paper Lanterns - Live at the Karaoke Club", "Paper Lanterns");
		same("Paper Lanterns - From \"Karaoke Nights\"", "Paper Lanterns");
		same("Paper Lanterns - Recorded Live at the Karaoke Club", "Paper Lanterns");
		assertEquals("Paper Lanterns", TitleCleaner.forSearch("Paper Lanterns - Live at the Karaoke Club"));
		// a tag in brackets after the version still keeps it, as it did
		assertEquals("Paper Lanterns - Album Version (Instrumental)", TitleCleaner.forSearch("Paper Lanterns - Album Version (Instrumental)"));
		// the tags themselves, also after a second dash, are still instrumentals
		for (String tag : new String[] {"Karaoke", "Karaoke Version", "Instrumental", "Instrumental Version", "Acoustic Instrumental",
				"Live Instrumental", "Piano Instrumental", "Remastered 2011 Instrumental", "Inst.", "Off Vocal", "Backing Track",
				"Album Version - Instrumental", "Radio Edit - Karaoke", "Instrumental (Remastered)"}) {
			different("Paper Lanterns - " + tag, "Paper Lanterns");
			assertEquals("Paper Lanterns - " + tag, TitleCleaner.forSearch("Paper Lanterns - " + tag), tag);
		}
	}

	@Test
	void spotifysStrippedAndUnpluggedVersionsAreTheSong() {
		// Spotify's Web Player in a browser: "Song - Stripped" was split as if "Song" were the artist and "Stripped" the song
		for (String tail : new String[] {"Stripped", "Unplugged", "MTV Unplugged", "Stripped Version"}) {
			Track t = TitleCleaner.clean(track("Paper Lanterns - " + tail, "Mira Vale", "firefox"));
			assertEquals("Mira Vale", t.artist(), tail);
			assertEquals("Paper Lanterns - " + tail, t.title(), tail);
			// and it is searched as the song, like "- Acoustic"
			assertEquals("Paper Lanterns", TitleCleaner.forSearch("Paper Lanterns - " + tail), tail);
			same("Paper Lanterns - " + tail, "Paper Lanterns");
		}
		same("Paper Lanterns - Stripped", "Paper Lanterns (Stripped)");
		// A band's own video of a song called "Stripped" is still that song by that band
		Track own = TitleCleaner.clean(track("Some Band - Stripped (Official Video)", "SomeBandVEVO", "firefox"));
		assertEquals("Some Band", own.artist());
		assertEquals("Stripped", own.title());
		Track live = TitleCleaner.clean(track("Some Band - Live", "Some Band", "firefox"));
		assertEquals("Some Band", live.artist());
		assertEquals("Live", live.title());
	}

	@Test
	void aBandsSelfTitledSongInAWebPlayerKeepsItsVersionTag() {
		// Spotify's Web Player names a band's song called like the band "Mira Vale - 2015 Remaster", by "Mira Vale", from an
		// album: taken for the band's own video of a song called "2015 Remaster", the bar showed that and no lyrics were found
		for (String tail : new String[] {"2015 Remaster", "2009 Remastered Version", "Live", "Live at the Glass Hall", "Demo", "Mono"}) {
			Track t = TitleCleaner.clean(new Track("Mira Vale - " + tail, "Mira Vale", "Mira Vale", 200_000, "", "firefox"));
			assertEquals("Mira Vale", t.artist(), tail);
			assertEquals("Mira Vale - " + tail, t.title(), tail);
			assertEquals("Mira Vale", TitleCleaner.forSearch(t.title()), tail);
		}
	}

	@Test
	void aKoreanWordThatEndsInTheWordForLyricsStays() {
		// 가사 (lyrics) also ends 불가사의 (a wonder) and the name 아가사 (Agatha): a song's Korean name in brackets was dropped as noise
		assertEquals("Paper Lanterns (불가사의)", TitleCleaner.forSearch("Paper Lanterns (불가사의)"));
		assertEquals("Paper Lanterns (아가사)", TitleCleaner.forSearch("Paper Lanterns (아가사)"));
		Track t = TitleCleaner.clean(track("Mira Vale - Paper Lanterns (불가사의)", "Label Channel", "firefox"));
		assertEquals("Paper Lanterns (불가사의)", t.title());
		// the word itself, alone or after a space, is still noise
		assertEquals("Paper Lanterns", TitleCleaner.forSearch("Paper Lanterns [한글 가사]"));
		assertEquals("Paper Lanterns", TitleCleaner.forSearch("Paper Lanterns (가사포함)"));
	}

	@Test
	void anEmojiStyleSelectorNeverMakesItAnotherSong() {
		// The player's title loses its selector (Track drops it, it draws as a box); a lyrics site's may still have it
		same("Paper Hearts \u2764", "Paper Hearts \u2764\uFE0F");
		same("Paper Hearts \u2764\uFE0E", "Paper Hearts \u2764");
		assertEquals(TitleCleaner.key("\u6F22\u5B57"), TitleCleaner.key("\u6F22\uDB40\uDD00\u5B57"));
		different("Paper Hearts \u2764", "Paper Hearts \u2764 Part 2");
	}

	@Test
	void anOfficialRemixIsNotTheOriginal() {
		// "(Official Remix)" is a noise bracket by its first word, but it names another recording: its lyrics are timed differently
		assertEquals("Summer (Remix)", TitleCleaner.clean(track("Mira Vale - Summer (Official Remix)", "Mira Vale", "firefox")).title());
		assertEquals("Summer (Remix)", TitleCleaner.clean(track("Mira Vale - Summer (Official Remix Video)", "Mira Vale", "firefox")).title());
		assertEquals("Summer", TitleCleaner.clean(track("Mira Vale - Summer (Official Video)", "Mira Vale", "firefox")).title());
	}

	@Test
	void otherDashesAndBarsSplitArtistFromSong() {
		// Japanese uploads write a full-width bar or hyphen; others a horizontal bar or a minus sign
		for (String sep : new String[] {"\uFF5C", "\uFF0D", "\u2015", "\u2212", "\u2010"}) {
			Track t = TitleCleaner.clean(track("Mira Vale " + sep + " Paper Lanterns", "Label Channel", "firefox"));
			assertEquals("Mira Vale", t.artist(), sep);
			assertEquals("Paper Lanterns", t.title(), sep);
		}
		assertEquals("Paper Lanterns", TitleCleaner.clean(track("Mira Vale - Paper Lanterns \uFF5C Official Video", "Mira Vale", "firefox")).title());
	}

	@Test
	void aGuestCreditDoesNotSwallowTheRemixAfterIt() {
		assertEquals("Summer (Remix)", TitleCleaner.forSearch("Summer feat. Guest (Remix)"));
		assertEquals("Summer [Live]", TitleCleaner.forSearch("Summer ft. Guest [Live]"));
		assertEquals("Summer", TitleCleaner.forSearch("Summer feat. Jay-Z"));
		assertEquals("Summer", TitleCleaner.forSearch("Summer feat. Guest"));
		assertFalse(TitleCleaner.sameSong("Summer", "Summer feat. Guest (Remix)"));
	}

	@Test
	void chineseTitlesNameTheSongInFullWidthBrackets() {
		Track jay = TitleCleaner.clean(track("周杰倫 Jay Chou【最偉大的作品 Greatest Works of Art】Official MV", "周杰倫 Jay Chou", "firefox"));
		assertEquals("周杰倫 Jay Chou", jay.artist());
		assertEquals("最偉大的作品", jay.title());
		Track gem = TitleCleaner.clean(track("G.E.M.鄧紫棋【唯一 The One】Official Music Video", "GEM鄧紫棋", "firefox"));
		assertEquals("G.E.M.鄧紫棋", gem.artist());
		assertEquals("唯一", gem.title());
		// one Latin word after the song may be part of its name; Latin song names stay whole
		assertEquals("我的 Baby", TitleCleaner.clean(track("Some Singer【我的 Baby】官方完整版MV", "x", "firefox")).title());
		assertEquals("Paper Lanterns", TitleCleaner.clean(track("Mira Vale【Paper Lanterns】官方版", "x", "firefox")).title());
		assertEquals("晴天", TitleCleaner.clean(track("周杰倫【晴天】(Official MV)", "x", "firefox")).title());
		assertEquals("晴天", TitleCleaner.clean(track("周杰倫【晴天】動態歌詞", "x", "firefox")).title());
	}

	@Test
	void otherFullWidthBracketTitlesStayAsTheyAre() {
		// what follows is not video words, the bracket names a theme or a version, Japanese titles
		for (String title : new String[] {"某某【電影主題曲】Official MV", "某某【Live版】Official MV", "ある曲【ある人】MV",
				"晴天【翻唱】Official MV", "Mira Vale【Paper Lanterns】Part 2"}) {
			Track t = TitleCleaner.clean(track(title, "x", "firefox"));
			assertEquals(title, t.title());
			assertEquals("x", t.artist(), title);
		}
		// a music site's release names an album: left alone
		Track release = new Track("周杰倫【晴天】MV", "x", "An Album", 200_000, "", "firefox");
		assertEquals("x", TitleCleaner.clean(release).artist());
	}

	@Test
	void chineseTitlesNameTheSongInTitleMarks() {
		// 《》 are the standard Chinese marks round a work's name; 〈〉 are used the same way in some Chinese and Korean titles
		Track jj = TitleCleaner.clean(new Track("林俊杰《江南》MV", "林俊杰 JJ Lin", "", 200_000, "", "chromium"));
		assertEquals("林俊杰", jj.artist());
		assertEquals("江南", jj.title());
		Track jay = TitleCleaner.clean(track("【官方MV】周杰倫《晴天》", "x", "firefox"));
		assertEquals("周杰倫", jay.artist());
		assertEquals("晴天", jay.title());
		Track angle = TitleCleaner.clean(track("Mira Vale〈Paper Lanterns〉Official MV", "x", "firefox"));
		assertEquals("Mira Vale", angle.artist());
		assertEquals("Paper Lanterns", angle.title());
		Track korean = TitleCleaner.clean(track("미라 〈종이 등불〉 MV", "x", "firefox"));
		assertEquals("미라", korean.artist());
		assertEquals("종이 등불", korean.title());
	}

	@Test
	void titleMarksThatNameNoSongStayAsTheyAre() {
		// nothing after the marks, a version or a theme inside them, words after them that are not about the video
		for (String title : new String[] {"Song《Remix》", "Song《Remix》MV", "Mira Vale《Paper Lanterns》", "某某《電影主題曲》Official MV",
				"Mira Vale《Paper Lanterns》Part 2", "Mira Vale〈Paper Lanterns〉"}) {
			Track t = TitleCleaner.clean(track(title, "x", "firefox"));
			assertEquals(title, t.title());
			assertEquals("x", t.artist(), title);
		}
		// a music site's release names an album: left alone
		assertEquals("x", TitleCleaner.clean(new Track("周杰倫《晴天》MV", "x", "An Album", 200_000, "", "firefox")).artist());
	}

	@Test
	void aDashBeforeTitleMarksIsNoPartOfTheArtist() {
		// "Artist - 《Song》 MV": the dash and the marks both say the song comes next
		for (String title : new String[] {"李明 - 《夜灯》 MV", "李明 - 《夜灯》MV", "李明 - 〈夜灯〉 MV", "李明 - 《夜灯》 官方完整版", "李明 - 《夜灯》",
				"【MV】李明 - 《夜灯》", "李明 - 【夜灯】 MV", "李明 | 《夜灯》 MV"}) {
			Track t = TitleCleaner.clean(track(title, "x", "firefox"));
			assertEquals("李明", t.artist(), title);
			assertEquals("夜灯", t.title(), title);
		}
		// the dash touching the marks, as some uploads write it, and an artist with an English name too
		Track touching = TitleCleaner.clean(track("李明 Li Ming -《夜灯》官方MV", "x", "chromium"));
		assertEquals("李明 Li Ming", touching.artist());
		assertEquals("夜灯", touching.title());
	}

	@Test
	void aSongFirstInTitleMarksIsReadWhenTheChannelNamesTheArtist() {
		for (String title : new String[] {"《夜灯》李明 MV", "《夜灯》 李明 官方MV", "《夜灯》 - 李明", "〈夜灯〉李明"}) {
			for (String channel : new String[] {"李明", "李明 Li Ming"}) {
				Track t = TitleCleaner.clean(track(title, channel, "firefox"));
				assertEquals("李明", t.artist(), title + " on " + channel);
				assertEquals("夜灯", t.title(), title + " on " + channel);
			}
		}
		// on another channel nothing says the words after the marks are the artist
		Track other = TitleCleaner.clean(track("《夜灯》李明 MV", "x", "firefox"));
		assertEquals("x", other.artist());
		assertEquals("《夜灯》李明 MV", other.title());
	}

	@Test
	void aSongInTitleMarksBeforeTheDashIsTheSongOnAnyChannel() {
		// A re-upload channel's "《Song》 - Artist": the marks say which part is the song, so it isn't read backwards
		for (String title : new String[] {"《夜灯》 - 李明", "《夜灯》 MV - 李明", "〈夜灯〉 - 李明", "《夜灯》官方MV - 李明"}) {
			Track t = TitleCleaner.clean(track(title, "华语金曲台", "firefox"));
			assertEquals("李明", t.artist(), title);
			assertEquals("夜灯", t.title(), title);
		}
		// the song after the dash, or marks on both sides, stay as before
		Track after = TitleCleaner.clean(track("李明 - 《夜灯》 MV", "华语金曲台", "firefox"));
		assertEquals("李明", after.artist());
		assertEquals("夜灯", after.title());
		Track both = TitleCleaner.clean(track("《夜灯》 - 《晚风》", "华语金曲台", "firefox"));
		assertEquals("《夜灯》", both.artist());
		// a version in the marks names no song: as before
		Track live = TitleCleaner.clean(track("《夜灯》 Live - 李明", "华语金曲台", "firefox"));
		assertEquals("《夜灯》 Live", live.artist());
	}

	@Test
	void titleMarksAfterADashThatNameNoSongStayAsTheyAre() {
		// a version, a theme or a backing track after the marks or in them: the part after the dash stays as it was
		for (String part : new String[] {"《夜灯》 Live", "《電影主題曲》 MV", "《夜灯》 (伴奏)", "《夜灯》 Part 2"}) {
			Track t = TitleCleaner.clean(track("李明 - " + part, "x", "firefox"));
			assertEquals("李明", t.artist(), part);
			assertEquals(part, t.title());
		}
		// a music site's release names an album: its song keeps its marks
		Track release = TitleCleaner.clean(new Track("李明 - 《夜灯》 MV", "x", "An Album", 200_000, "", "firefox"));
		assertEquals("李明", release.artist());
		assertEquals("《夜灯》 MV", release.title());
		assertEquals("《夜灯》", TitleCleaner.clean(new Track("李明 - 《夜灯》", "x", "An Album", 200_000, "", "firefox")).title());
		// the song's own name in marks, with no dash and no channel naming the rest
		assertEquals("《夜灯》 李明", TitleCleaner.clean(track("《夜灯》 李明", "x", "firefox")).title());
	}

	@Test
	void lyricWordsAfterTitleMarksAreAboutTheVideo() {
		// "Lyrics", "Lyric Video" and 歌词/歌詞 after the marks or the bracket say it is a lyric video, as "MV" says a music video
		for (String title : new String[] {"李明 - 《夜灯》 Lyrics", "李明 - 《夜灯》 Lyric Video", "李明 - 《夜灯》 歌词 Lyrics", "李明 - 〈夜灯〉 lyric",
				"李明《夜灯》歌词 Lyrics", "李明《夜灯》Lyrics", "李明《夜灯》 歌詞", "李明【夜灯】Lyrics", "李明 - 《夜灯》 動態歌詞 Lyrics"}) {
			Track t = TitleCleaner.clean(track(title, "x", "firefox"));
			assertEquals("李明", t.artist(), title);
			assertEquals("夜灯", t.title(), title);
		}
		// on the artist's own channel with the song first
		Track first = TitleCleaner.clean(track("《夜灯》李明 Lyrics", "李明", "firefox"));
		assertEquals("李明", first.artist());
		assertEquals("夜灯", first.title());
		// a music site's release names an album: its song keeps its marks
		Track release = TitleCleaner.clean(new Track("李明 - 《夜灯》 Lyrics", "x", "An Album", 200_000, "", "firefox"));
		assertEquals("《夜灯》 Lyrics", release.title());
		assertEquals("x", TitleCleaner.clean(new Track("李明《夜灯》Lyrics", "x", "An Album", 200_000, "", "firefox")).artist());
		// a plain Western lyric video reads as before: "(Lyrics)" goes, a bare "Lyrics" with no dash or bracket stays the song's
		Track western = TitleCleaner.clean(track("Some Band - Cool Song (Lyrics)", "x", "firefox"));
		assertEquals("Some Band", western.artist());
		assertEquals("Cool Song", western.title());
		assertEquals("Cool Song Lyrics", TitleCleaner.clean(track("Some Band - Cool Song Lyrics", "x", "firefox")).title());
	}

	@Test
	void anArtistInABracketBeforeTitleMarksIsRead() {
		// "【Artist】《Song》MV" on the artist's own channel: the bracket names the singer, the marks the song
		for (String channel : new String[] {"李明", "李明官方频道", "李明 Li Ming"}) {
			for (String title : new String[] {"【李明】《夜灯》MV", "【李明】 《夜灯》 官方MV", "【李明】《夜灯》Lyrics", "【李明】〈夜灯〉MV", "【李明】《夜灯》(Official Video)"}) {
				Track t = TitleCleaner.clean(track(title, channel, "firefox"));
				assertEquals("李明", t.artist(), title + " on " + channel);
				assertEquals("夜灯", t.title(), title + " on " + channel);
			}
		}
	}

	@Test
	void aDuetInABracketBeforeTitleMarksIsReadOnEitherSingersChannel() {
		// "【A & B】《Song》MV" on A's or B's own channel: the channel names one of the bracket's singers, so the bracket is the
		// credit, two-character Chinese names too
		for (String bracket : new String[] {"张三 & 李四", "张三、李四", "张三，李四", "张三 × 李四", "张三×李四", "张三 feat. 李四"}) {
			for (String channel : new String[] {"张三", "李四", "张三 Zhang San", "Li Si 李四", "张三官方频道"}) {
				String title = "【" + bracket + "】《夜灯》MV";
				Track t = TitleCleaner.clean(track(title, channel, "firefox"));
				assertEquals(bracket, t.artist(), title + " on " + channel);
				assertEquals("夜灯", t.title(), title + " on " + channel);
			}
			// on any other channel it stays unread, as a single name's bracket does
			String title = "【" + bracket + "】《夜灯》MV";
			Track other = TitleCleaner.clean(track(title, "Some Uploads", "firefox"));
			assertEquals("Some Uploads", other.artist(), title);
			assertEquals(title, other.title());
		}
		// a three-character name, as before
		Track three = TitleCleaner.clean(track("【周杰伦 & 方文山】《夜灯》MV", "周杰伦", "firefox"));
		assertEquals("周杰伦 & 方文山", three.artist());
		assertEquals("夜灯", three.title());
		// a bracket of only tags is never the artist, joined or not
		for (String tags : new String[] {"粤语 & 现场", "粤语、现场"}) {
			String title = "【" + tags + "】《夜灯》MV";
			assertEquals("李明", TitleCleaner.clean(track(title, "李明", "firefox")).artist(), title);
		}
	}

	@Test
	void aBracketThatJoinsATagToASingerIsLeftUnread() {
		// "【现场 & 李明】": one part is a tag (live, Cantonese, new song, a year), so the bracket isn't a credit, even on the
		// singer's own channel; read, the tag would be the artist searched
		String[][] cases = {
				{"【现场 & 李明】《夜灯》MV", "李明"},
				{"【李明 & 现场】《夜灯》MV", "李明"},
				{"【粤语 × 李明】《夜灯》MV", "李明"},
				{"【新歌×张三】《夜灯》MV", "张三"},
				{"【2024 & 张三】《夜灯》MV", "张三"},
				// a genre or site channel holds the tag's word
				{"【粤语 & 张三】《夜灯》MV", "粤语音乐台"},
				{"【粤语×现场】《夜灯》MV", "粤语音乐台"},
				{"【抖音×热歌】《夜灯》MV", "抖音音乐"},
				{"【抖音 x 热歌】《夜灯》MV", "抖音音乐"},
				{"【经典 & 老歌】《夜灯》MV", "经典音乐台"},
		};
		for (String[] c : cases) {
			Track t = TitleCleaner.clean(track(c[0], c[1], "firefox"));
			assertEquals(c[1], t.artist(), c[0] + " on " + c[1]);
			assertEquals(c[0], t.title(), c[0] + " on " + c[1]);
		}
	}

	@Test
	void aTwoCharacterSingerIsReadOnAChannelNamedForTheirCollection() {
		// "<singer>的音乐世界" (music world), "<singer>精选" (picks), 歌曲 (songs), 合集 (collection), 专辑 (albums), 经典 (classics):
		// what a channel adds after the name, in Simplified or Traditional
		for (String channel : new String[] {"王菲的音乐世界", "王菲精选", "王菲歌曲", "王菲合集", "王菲专辑", "王菲经典", "王菲世界", "王菲精選",
				"王菲專輯", "王菲經典歌曲合集"}) {
			Track t = TitleCleaner.clean(track("【王菲】《红豆》MV", channel, "firefox"));
			assertEquals("王菲", t.artist(), channel);
			assertEquals("红豆", t.title(), channel);
		}
		// a longer name still isn't the singer's
		for (String channel : new String[] {"李明月", "李明月精选", "李明月的音乐世界"}) {
			String title = "【李明】《夜灯》MV";
			Track t = TitleCleaner.clean(track(title, channel, "firefox"));
			assertEquals(channel, t.artist(), channel);
			assertEquals(title, t.title(), channel);
		}
	}

	@Test
	void aTwoCharacterSingerIsReadOnAChannelThatGivesTheNameAsAWholeWord() {
		// the singer's Chinese name as its own word anywhere in the channel's name: after the English name, between spaces,
		// or right next to Latin letters; or before the channel's own words (官方, 工作室, 的音乐, 频道)
		for (String channel : new String[] {"Li Ming 李明", "Li Ming - 李明", "LiMing李明", "李明LiMing", "音乐人 李明", "李明 官方",
				"李明工作室", "李明的音乐", "李明官方", "李明官方频道", "李明 Li Ming", "李明"}) {
			Track t = TitleCleaner.clean(track("【李明】《夜灯》MV", channel, "firefox"));
			assertEquals("李明", t.artist(), channel);
			assertEquals("夜灯", t.title(), channel);
		}
	}

	@Test
	void aTwoCharacterNameInsideALongerChineseNameIsAnotherSinger() {
		// 李明月 is not 李明: the bracket names someone else, so the title stays as it was
		for (String channel : new String[] {"李明月", "李明月 Music", "Li Mingyue 李明月", "张李明", "李明月工作室"}) {
			String title = "【李明】《夜灯》MV";
			Track t = TitleCleaner.clean(track(title, channel, "firefox"));
			assertEquals(channel, t.artist(), channel);
			assertEquals(title, t.title(), channel);
		}
	}

	@Test
	void aBracketBeforeTitleMarksOnAnotherChannelIsLeftUnread() {
		// on any other channel the bracket may be one of the many tags no list has (a language, a version, a show, a drama's
		// name): the title stays as it was, as it did before such brackets were read at all
		for (String tag : new String[] {"李明", "粤语", "现场", "纯享", "独家", "首发", "原唱", "男声", "钢琴", "KTV", "中国好声音", "甄嬛传"}) {
			String title = "【" + tag + "】《夜灯》MV";
			Track t = TitleCleaner.clean(track(title, "Some Uploads", "firefox"));
			assertEquals("Some Uploads", t.artist(), title);
			assertEquals(title, t.title());
		}
	}

	@Test
	void aLanguageOrVersionTagBeforeTitleMarksNamesNoArtistEvenOnASingersChannel() {
		// a singer's channel posting "【粤语】《Song》" names the language, not another singer; and a channel named after the tag
		// ("粤语金曲台") doesn't make it a singer either
		for (String tag : new String[] {"粤语", "粵語", "国语", "國語", "闽南语", "閩南語", "台语", "台語", "英文", "英语", "日语", "韩语", "现场", "現場",
				"纯享", "純享", "独家", "獨家", "首发", "首發", "原唱", "男声", "女声", "男聲", "女聲", "伴唱", "钢琴", "鋼琴", "吉他", "KTV", "ktv", "卡拉OK",
				"粤语 现场", "抖音 粤语"}) {
			for (String channel : new String[] {"李明", tag + "金曲台"}) {
				String title = "【" + tag + "】《夜灯》MV";
				Track t = TitleCleaner.clean(track(title, channel, "firefox"));
				assertEquals(channel, t.artist(), title + " on " + channel);
				assertEquals(title, t.title(), channel);
			}
		}
	}

	@Test
	void aTagBracketBeforeTitleMarksNamesNoArtist() {
		// a tag (a premiere, a year, a version, a cover) or marks that name no song: left as it was
		for (String title : new String[] {"【首播】《夜灯》MV", "【2024】《夜灯》MV", "【Live】《夜灯》MV", "【完整版】《夜灯》MV", "【翻唱】《夜灯》MV",
				"【李明】《電影主題曲》MV", "【李明】《夜灯》Part 2", "【李明】《夜灯》"}) {
			Track t = TitleCleaner.clean(track(title, "x", "firefox"));
			assertEquals("x", t.artist(), title);
			assertEquals(title, t.title());
		}
		// a music site's release names an album: left alone
		assertEquals("x", TitleCleaner.clean(new Track("【李明】《夜灯》MV", "x", "An Album", 200_000, "", "firefox")).artist());
	}

	@Test
	void aPlatformOrChartTagBeforeTitleMarksNamesNoArtist() {
		// Chinese uploads put the site, the chart or the playlist it came from in 【】 before the song: not a singer
		for (String tag : new String[] {"抖音", "TikTok", "快手", "网易云", "網易雲", "网易云音乐", "網易雲音樂", "QQ音乐", "QQ音樂", "酷狗", "酷狗音乐", "酷我",
				"B站", "bilibili", "热门", "熱門", "热歌", "熱歌", "新歌", "推荐", "推薦", "华语", "華語", "经典", "經典", "怀旧", "懷舊", "无损", "無損",
				"Hi-Res", "抖音热歌", "抖音熱歌", "中文歌曲", "车载", "車載", "DJ", "伤感", "傷感", "治愈", "治癒", "1", "No.1", "NO.1", "TOP10", "Top 10",
				"第1名", "抖音 热歌", "2024新歌", "TikTok热门"}) {
			String title = "【" + tag + "】《夜灯》MV";
			Track t = TitleCleaner.clean(track(title, "x", "firefox"));
			assertEquals("x", t.artist(), title);
			assertEquals(title, t.title());
		}
		// a bracket that looks like a tag though no list has it (a site's or chart's word in it, a number, or a playlist's ending
		// like 金曲, 情歌, 排行榜): unread too unless the channel names it
		for (String tag : new String[] {"抖音神曲", "华语流行", "粤语金曲", "夏日情歌", "经典老歌", "热歌排行榜", "DJ Nova", "Nova 2"}) {
			String title = "【" + tag + "】《夜灯》MV";
			Track t = TitleCleaner.clean(track(title, "x", "firefox"));
			assertEquals("x", t.artist(), title);
			assertEquals(title, t.title());
		}
		// on the channel of that name it is the singer's
		Track dj = TitleCleaner.clean(track("【DJ Nova】《夜灯》MV", "DJ Nova", "firefox"));
		assertEquals("DJ Nova", dj.artist());
		assertEquals("夜灯", dj.title());
		Track numbered = TitleCleaner.clean(track("【Nova 2】《夜灯》MV", "Nova 2 Official", "firefox"));
		assertEquals("Nova 2", numbered.artist());
		assertEquals("夜灯", numbered.title());
		// a listed tag stays a tag even on a channel that holds its name
		Track site = TitleCleaner.clean(track("【抖音】《夜灯》MV", "抖音热歌榜", "firefox"));
		assertEquals("【抖音】《夜灯》MV", site.title());
		// a singer whose name only shares a character with a tag word is still read on their channel
		for (String name : new String[] {"热狗", "新裤子", "曲婉婷", "李明", "Nova Lane"}) {
			String title = "【" + name + "】《夜灯》MV";
			Track t = TitleCleaner.clean(track(title, name, "firefox"));
			assertEquals(name, t.artist(), title);
			assertEquals("夜灯", t.title(), title);
		}
	}

	@Test
	void portugueseAndSpanishVideoWordsAreDropped() {
		for (String tag : new String[] {"(Clipe Oficial)", "(Videoclipe Oficial)", "(Clipe)", "(Videoclip Oficial)", "(Video Oficial)",
				"(Vídeo Oficial)", "[CLIPE OFICIAL]", "(Áudio Oficial)", "| Clipe Oficial", "- Videoclip Oficial", "(Videoclip)"}) {
			Track t = TitleCleaner.clean(track("Melim - Meu Abrigo " + tag, "Melim", "firefox"));
			assertEquals("Melim", t.artist(), tag);
			assertEquals("Meu Abrigo", t.title(), tag);
		}
		// the words alone, outside brackets, may be a song's
		assertEquals("O Clipe", TitleCleaner.forSearch("O Clipe"));
		assertEquals("Meu Abrigo - Clipe", TitleCleaner.forSearch("Meu Abrigo - Clipe"));
	}
}
