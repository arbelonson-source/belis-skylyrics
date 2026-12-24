package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.media.Track;

class NeteaseClientTest {
	private static final String LYRIC = "[00:00.000] 作词 : Somebody\\n[00:01.000] 作曲 : Somebody\\n"
			+ "[00:12.50]A made-up first line\\n[00:16.00]男：A made-up duet line";

	private HttpServer server;
	private NeteaseClient client;
	private final List<String> asked = new CopyOnWriteArrayList<>();
	private volatile String searchAnswer = "{\"result\":{\"songs\":[]},\"code\":200}";
	private final Map<String, String> lyricAnswers = new HashMap<>();
	private volatile int status = 200;

	@BeforeEach
	void start() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/api", this::answer);
		server.start();
		client = new NeteaseClient("test", "http://127.0.0.1:" + server.getAddress().getPort() + "/api");
	}

	@AfterEach
	void stop() {
		server.stop(0);
	}

	private void answer(HttpExchange ex) throws IOException {
		String query = URLDecoder.decode(ex.getRequestURI().getRawQuery(), StandardCharsets.UTF_8);
		String path = ex.getRequestURI().getPath();
		asked.add(path + "?" + query);
		String body;
		if (path.endsWith("/search/get")) {
			body = searchAnswer;
		} else {
			String id = query.replaceAll(".*id=(\\d+).*", "$1");
			body = lyricAnswers.getOrDefault(id, "{\"uncollected\":true,\"lrc\":{\"lyric\":\"\"},\"code\":200}");
		}
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		// A fresh connection for every request: Java's HTTP client sends a GET again by itself when a kept connection to this
		// server drops, and the counts of what was asked would then be off by one (seen on a busy CI runner)
		ex.getResponseHeaders().set("Connection", "close");
		ex.sendResponseHeaders(status, bytes.length);
		try (OutputStream out = ex.getResponseBody()) {
			out.write(bytes);
		}
	}

	private static String song(long id, String name, String artist, long durationMs) {
		return "{\"id\":" + id + ",\"name\":\"" + name + "\",\"duration\":" + durationMs
				+ ",\"artists\":[{\"name\":\"" + artist + "\"}],\"album\":{\"name\":\"Some Album\"}}";
	}

	private void songs(String... songs) {
		searchAnswer = "{\"result\":{\"songs\":[" + String.join(",", songs) + "]},\"code\":200}";
	}

	private void lyric(long id, String lyric) {
		lyricAnswers.put(Long.toString(id), "{\"lrc\":{\"version\":1,\"lyric\":\"" + lyric + "\"},\"code\":200}");
	}

	private void lyricWithRomaji(long id, String lyric, String romalrc) {
		lyricAnswers.put(Long.toString(id), "{\"lrc\":{\"version\":1,\"lyric\":\"" + lyric + "\"},\"romalrc\":" + romalrc + ",\"code\":200}");
	}

	private static Track track(String title, String artist, long lengthMs) {
		return new Track(title, artist, "Made Up Album", lengthMs, "", "spotify");
	}

	@Test
	void aTraditionalTitleAndArtistFindTheSimplifiedCopy() throws Exception {
		songs(song(7, "浮夸", "陈奕迅", 284_000));
		lyric(7, "[00:12.50]A made-up first line");

		assertTrue(client.find(track("浮誇", "陳奕迅", 286_000)).hasTimedLines());
	}

	@Test
	void aSingerNamedInTwoScriptsWithNoGapIsTheArtistAskedFor() throws Exception {
		// a stranger's upload fits the length better: the singer's own copy still comes first
		lyric(1, "[00:12.50]A stranger's line");
		lyric(2, "[00:12.50]The singer's line");
		// the found-rate list's 泡沫 by "G.E.M." (songs.csv): NetEase names her "G.E.M.邓紫棋"
		songs(song(1, "泡沫", "某人", 258_000), song(2, "泡沫", "G.E.M.邓紫棋", 260_000));
		assertEquals("[00:12.50]The singer's line", client.find(track("泡沫", "G.E.M.", 258_000)).synced());
		assertEquals("[00:12.50]The singer's line", client.find(track("泡沫", "鄧紫棋", 258_000)).synced());
		songs(song(1, "A Made-Up Song", "某人", 200_000), song(2, "A Made-Up Song", "MC张天赋", 202_000));
		assertEquals("[00:12.50]The singer's line", client.find(track("A Made-Up Song", "張天賦", 200_000)).synced());
		songs(song(1, "A Made-Up Song", "某人", 200_000), song(2, "A Made-Up Song", "G.E.M邓紫棋", 202_000));
		assertEquals("[00:12.50]The singer's line", client.find(track("A Made-Up Song", "G.E.M.", 200_000)).synced());
	}

	@Test
	void aCoverIsNotTakenForTheSongAskedFor() throws Exception {
		lyric(1, "[00:12.50]A cover's line");
		for (String name : new String[] {"A Made-Up Song (翻自 Someone)", "A Made-Up Song（翻唱版）", "A Made-Up Song (Covered by Someone)",
				"A Made-Up Song【翻自：某人】"}) {
			songs(song(1, name, "翻唱的人", 200_000));
			assertFalse(client.find(track("A Made-Up Song", "Made Up Band", 200_000)).found(), name);
			assertFalse(client.find(track("A Made-Up Song", "", 200_000)).found(), name);
		}
	}

	@Test
	void aCoverAskedForIsTakenButTheSongItselfComesFirst() throws Exception {
		songs(song(1, "A Made-Up Song (翻自 Someone)", "某人", 200_000));
		lyric(1, "[00:12.50]A cover's line");
		assertEquals("[00:12.50]A cover's line", client.find(track("A Made-Up Song (翻唱)", "", 200_000)).synced());

		songs(song(1, "A Made-Up Song (翻唱)", "某人", 200_000), song(2, "A Made-Up Song", "某人", 201_000));
		lyric(2, "[00:12.50]The song's line");
		assertEquals("[00:12.50]The song's line", client.find(track("A Made-Up Song (翻唱)", "", 200_000)).synced());
	}

	@Test
	void theNamedSingersOwnCoverIsStillTheirs() throws Exception {
		songs(song(1, "A Made-Up Song (翻自 Someone)", "Made Up Band", 200_000));
		lyric(1, "[00:12.50]A cover's line");
		assertTrue(client.find(track("A Made-Up Song", "Made Up Band", 200_000)).found());
	}

	@Test
	void anotherSingersUploadComesAfterTheArtistsOwnCopy() throws Exception {
		// the stranger's upload fits the length exactly, the artist's own live copy only roughly
		songs(song(1, "A Made-Up Song", "某人", 200_000), song(2, "A Made-Up Song (Live)", "Made Up Band", 203_900));
		lyric(1, "[00:12.50]A stranger's line");
		lyric(2, "[00:12.50]The artist's line");
		assertEquals("[00:12.50]The artist's line", client.find(track("A Made-Up Song", "Made Up Band", 200_000)).synced());

		songs(song(1, "A Made-Up Song", "某人", 200_000), song(2, "A Made-Up Song (翻自 Someone)", "Made Up Band", 200_000));
		assertEquals("[00:12.50]The artist's line", client.find(track("A Made-Up Song", "Made Up Band", 200_000)).synced());
	}

	@Test
	void anotherSingersUploadDoesNotReplaceTheMainSitesWords() throws Exception {
		LrclibClient.Result words = new LrclibClient.Result(null, "A made-up line", false);
		FallbackSource sites = new FallbackSource(t -> words, client);
		songs(song(1, "A Made-Up Song", "某人", 200_000));
		lyric(1, "[00:12.50]A stranger's line");
		assertEquals(words, sites.find(track("A Made-Up Song", "Made Up Band", 200_000)));

		songs(song(1, "A Made-Up Song", "某人", 200_000), song(2, "A Made-Up Song", "Made Up Band", 200_500));
		lyric(2, "[00:12.50]The artist's line");
		assertEquals("[00:12.50]The artist's line", sites.find(track("A Made-Up Song", "Made Up Band", 200_000)).synced());

		// with no artist tag there is nobody to hold a copy to
		songs(song(1, "A Made-Up Song", "某人", 200_000));
		assertEquals("[00:12.50]A stranger's line", sites.find(track("A Made-Up Song", "", 200_000)).synced());
	}

	@Test
	void anArtistSpelledAnotherWayIsStillFound() throws Exception {
		// NetEase calls 아이유 "IU": with no other spelling sent, the length has to carry it
		songs(song(1, "A Made-Up Song", "IU", 200_400));
		lyric(1, "[00:12.50]The artist's line");
		assertTrue(client.find(track("A Made-Up Song", "아이유", 200_000)).found());

		// with one, it is the artist's own copy: the usual slack, and good enough to replace the main site's plain words
		for (String spelling : new String[] {"\"alias\":[\"아이유\"]", "\"tns\":[\"아이유\"]", "\"trans\":\"아이유\""}) {
			songs("{\"id\":1,\"name\":\"A Made-Up Song\",\"duration\":203000,\"artists\":[{\"name\":\"IU\"," + spelling + "}]}");
			assertTrue(client.find(track("A Made-Up Song", "아이유", 200_000)).found(), spelling);
			LrclibClient.Result words = new LrclibClient.Result(null, "A made-up line", false);
			assertTrue(new FallbackSource(t -> words, client).find(track("A Made-Up Song", "아이유", 200_000)).hasTimedLines(), spelling);
		}
	}

	@Test
	void findsTheMatchingSongAndDropsTheCredits() throws Exception {
		songs(song(1, "A Made-Up Song (Live)", "Made Up Band", 200_000), song(2, "A Made-Up Song", "Made Up Band", 201_000));
		lyric(2, LYRIC);
		LrclibClient.Result r = client.find(track("A Made-Up Song", "Made Up Band", 200_500));
		assertTrue(r.found());
		assertEquals("[00:12.50]A made-up first line\n[00:16.00]男：A made-up duet line", r.synced());
		assertNull(r.plain());
		assertEquals(2, LrcParser.parseSynced(r.synced()).lines().size());
	}

	@Test
	void ignoresSongsWithAnotherTitle() throws Exception {
		songs(song(3, "A Different Song", "Made Up Band", 200_000));
		lyric(3, LYRIC);
		assertFalse(client.find(track("A Made-Up Song", "Made Up Band", 200_000)).found());
	}

	@Test
	void sameTitleByAnotherArtistNeedsTheSameLength() throws Exception {
		songs(song(4, "A Made-Up Song", "Someone Else", 230_000));
		lyric(4, LYRIC);
		assertFalse(client.find(track("A Made-Up Song", "Made Up Band", 200_000)).found());

		songs(song(5, "A Made-Up Song", "別のバンド", 200_400));
		lyric(5, LYRIC);
		assertTrue(client.find(track("A Made-Up Song", "Made Up Band", 200_000)).found());
	}

	@Test
	void unknownLengthNeedsTheSameArtist() throws Exception {
		songs(song(6, "A Made-Up Song", "Someone Else", 200_000));
		lyric(6, LYRIC);
		assertFalse(client.find(track("A Made-Up Song", "Made Up Band", 0)).found());

		songs(song(7, "A Made-Up Song", "made up band", 200_000));
		lyric(7, LYRIC);
		assertTrue(client.find(track("A Made-Up Song", "Made Up Band", 0)).found());
	}

	@Test
	void titleNoiseAndFeaturedArtistsAreIgnored() throws Exception {
		songs(song(8, "A Made-Up Song", "Made Up Band", 200_000));
		lyric(8, LYRIC);
		assertTrue(client.find(track("A Made-Up Song - Remastered 2011", "Made Up Band, Guest Singer", 200_000)).found());
	}

	@Test
	void instrumentalIsReported() throws Exception {
		songs(song(9, "A Made-Up Tune", "Made Up Band", 200_000));
		lyricAnswers.put("9", "{\"pureMusic\":true,\"lrc\":{\"version\":1,\"lyric\":\"\"},\"code\":200}");
		LrclibClient.Result r = client.find(track("A Made-Up Tune", "Made Up Band", 200_000));
		assertTrue(r.instrumental());
	}

	@Test
	void placeholderTextIsInstrumentalButARealLineIsNot() throws Exception {
		songs(song(12, "A Made-Up Tune", "Made Up Band", 200_000));
		lyric(12, "[00:00.00]纯音乐，请欣赏");
		assertTrue(client.find(track("A Made-Up Tune", "Made Up Band", 200_000)).instrumental());
		songs(song(13, "A Made-Up Song", "Made Up Band", 200_000));
		lyric(13, "[00:01.00]他说纯音乐很好听\\n[00:05.00]another line");
		LrclibClient.Result r = client.find(track("A Made-Up Song", "Made Up Band", 200_000));
		assertFalse(r.instrumental());
		assertTrue(r.found());
	}

	@Test
	void songWithoutLyricsIsNotFound() throws Exception {
		songs(song(10, "A Made-Up Song", "Made Up Band", 200_000));
		assertFalse(client.find(track("A Made-Up Song", "Made Up Band", 200_000)).found());
	}

	@Test
	void untimedLyricsArePlain() throws Exception {
		songs(song(11, "A Made-Up Song", "Made Up Band", 200_000));
		lyric(11, "A made-up line\\nAnother made-up line");
		LrclibClient.Result r = client.find(track("A Made-Up Song", "Made Up Band", 200_000));
		assertNull(r.synced());
		assertEquals("A made-up line\nAnother made-up line", r.plain());
	}

	@Test
	void serverErrorThrows() {
		status = 503;
		assertThrows(IOException.class, () -> client.find(track("A Made-Up Song", "Made Up Band", 200_000)));
	}

	@Test
	void refusedRequestThrows() {
		searchAnswer = "{\"code\":-460,\"message\":\"Cheating\"}";
		assertThrows(IOException.class, () -> client.find(track("A Made-Up Song", "Made Up Band", 200_000)));
	}

	@Test
	void searchesWithTitleAndMainArtistFirst() throws Exception {
		client.find(track("A Made-Up Song (feat. Guest)", "Made Up Band & Friend", 200_000));
		assertTrue(asked.get(0).contains("s=A Made-Up Song Made Up Band"), asked.get(0));
	}

	@Test
	void dialogueLinesWithAColonAreKept() {
		String lyric = "[00:00.00] 作词 : X\n[00:30.00]他说：我爱你\n[00:31.00]我说:不要走";
		assertEquals("[00:30.00]他说：我爱你\n[00:31.00]我说:不要走", NeteaseClient.clean(lyric));
		assertEquals("[00:30.00]他说：我爱你", NeteaseClient.clean("[00:30.00]他说：我爱你"));
	}

	@Test
	void creditsAtTheStartAndEndGoButNotInTheMiddle() {
		String lyric = "[00:00.000] 作词 : A\n[00:01.000] 作曲 : B\n[00:02.000] 制作人 : C\n[00:03.000] 歌词翻译：D\n"
				+ "[00:10.00]First line\n[01:00.00]作曲：a sung line\n[02:00.00]Last line\n"
				+ "[03:00.00] 混音 : E\n[03:01.00] 母带 : F\n{\"t\":1,\"c\":[]}";
		assertEquals("[00:10.00]First line\n[01:00.00]作曲：a sung line\n[02:00.00]Last line", NeteaseClient.clean(lyric));
	}

	@Test
	void unlistedChineseCreditLabelsAtTheStartStillGo() {
		String lyric = "[00:00.00] 人声录音 : X\n[00:01.00] 音乐总监：Y\n[00:02.00] 联合出品 : Z\n[00:10.00]他说：我爱你\n[00:20.00]Last line";
		assertEquals("[00:10.00]他说：我爱你\n[00:20.00]Last line", NeteaseClient.clean(lyric));
	}

	@Test
	void creditCleanerKeepsLyrics() {
		assertEquals("[00:05.00]Hello there", NeteaseClient.clean("[00:00.00] 作词 : X\n[00:01.00] 制作人 : Y\n[00:05.00]Hello there"));
		assertEquals("[00:05.00]男：a line", NeteaseClient.clean("[00:05.00]男：a line"));
		assertEquals("Ab12שלום", NeteaseClient.key("A b-1'2 שלום").replace("ab12", "Ab12"));
	}

	@Test
	void aHostileLineOfBracketsIsCheckedQuickly() {
		String hostile = "[".repeat(100_000);
		org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofSeconds(15), () -> NeteaseClient.isPlaceholder(hostile));
	}

	@Test
	void aLineOfThousandsOfTimeStampsIsReadWithoutRunningOutOfStack() throws Exception {
		// The credit check's pattern repeated a group per "[…]": a reply line of a couple of thousand of them ran it out of
		// stack, an error that got past every catch, so the song stayed on "loading" for as long as it played
		songs(song(2, "A Made-Up Song", "Made Up Band", 200_000));
		lyric(2, "[00:00.00]".repeat(50_000) + "\\n[00:01.00]A made-up line");
		LrclibClient.Result r = client.find(track("A Made-Up Song", "Made Up Band", 200_000));
		assertTrue(r.found());
		for (String hostile : List.of("[a]".repeat(50_000), "[00:00.00] 作词 : X\n" + "[x]".repeat(50_000) + " 作曲 : Y\n[00:05.00]A made-up line")) {
			org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> NeteaseClient.clean(hostile));
		}
		assertEquals("[00:05.00]A made-up line", NeteaseClient.clean("[00:00.00] 作词 : X\n" + "[x]".repeat(50_000) + " 作曲 : Y\n[00:05.00]A made-up line"));
	}

	@Test
	void theMainSitesCreditTrimChecksAHostileCopyQuickly() {
		// It runs on every LRCLIB copy, up to the 2 MB a reply may weigh
		for (String hostile : List.of("[".repeat(1_000_000), "[a]".repeat(600_000), "[00:00.00] 作词 ".repeat(100_000), "\n".repeat(1_000_000) + "x")) {
			org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofSeconds(15), () -> NeteaseClient.withoutLeadingCredits(hostile));
		}
	}

	@Test
	void theMainSitesCreditTrimLeavesTagsAndStampsAndNeedsAListedLabel() {
		assertEquals("[ar:Somebody]\n[00:00.50]\n[00:05.00]A made-up line",
				NeteaseClient.withoutLeadingCredits("[ar:Somebody]\n[00:00.00] 作词 : X\n[00:00.50]\n[00:00.60]作曲：Y\n[00:05.00]A made-up line"));
		// NetEase's own clean-up also drops unlisted labels with a credit word and English labels; the main site's doesn't
		String unlisted = "[00:00.00] 人声录音 : X\n[00:00.10] Producer : Y\n[00:05.00]A made-up line";
		assertEquals(unlisted, NeteaseClient.withoutLeadingCredits(unlisted));
		assertEquals("[00:05.00]A made-up line", NeteaseClient.clean(unlisted));
	}

	@Test
	void aBadDurationMeansNoLengthMatch() throws Exception {
		lyric(21, LYRIC);
		String other = "{\"id\":21,\"name\":\"A Made-Up Song\",\"duration\":[1],\"artists\":[{\"name\":\"Someone Else\"}]}";
		songs(other);
		assertFalse(client.find(track("A Made-Up Song", "Made Up Band", 200_000)).found());
		String same = "{\"id\":21,\"name\":\"A Made-Up Song\",\"duration\":null,\"artists\":[{\"name\":\"Made Up Band\"}]}";
		songs(same);
		assertTrue(client.find(track("A Made-Up Song", "Made Up Band", 200_000)).found());
	}

	@Test
	void aBadIdSkipsThatSong() throws Exception {
		lyric(22, LYRIC);
		String bad = "{\"id\":{\"x\":1},\"name\":\"A Made-Up Song\",\"duration\":200000,\"artists\":[{\"name\":\"Made Up Band\"}]}";
		String nul = "{\"id\":null,\"name\":\"A Made-Up Song\",\"duration\":200000,\"artists\":[{\"name\":\"Made Up Band\"}]}";
		songs(bad, nul, song(22, "A Made-Up Song", "Made Up Band", 200_500));
		assertTrue(client.find(track("A Made-Up Song", "Made Up Band", 200_000)).found());
	}

	@Test
	void aBadCodeIsAFailedRequest() {
		for (String code : new String[] {"[200]", "{\"a\":1}", "null", "\"x\""}) {
			searchAnswer = "{\"result\":{\"songs\":[]},\"code\":" + code + "}";
			assertThrows(IOException.class, () -> client.find(track("A Made-Up Song", "Made Up Band", 200_000)), code);
		}
	}

	@Test
	void aReplyOverTheCapIsAFailedRequest() {
		searchAnswer = "{\"result\":{\"songs\":[]},\"code\":200,\"pad\":\"" + "a".repeat(3 * 1024 * 1024) + "\"}";
		assertThrows(IOException.class, () -> client.find(track("A Made-Up Song", "Made Up Band", 200_000)));
	}


	@Test
	void aVersionTaggedTitleStillMatchesNeteasePlainOne() throws Exception {
		songs(song(21, "A Made-Up Song", "Made Up Band", 200_000));
		lyric(21, LYRIC);
		assertTrue(client.find(track("A Made-Up Song (Remastered 2011)", "Made Up Band", 200_000)).found());
		// an instrumental is still another recording
		songs(song(22, "A Made-Up Song", "Made Up Band", 200_000));
		lyric(22, LYRIC);
		assertFalse(client.find(track("A Made-Up Song (Instrumental)", "Made Up Band", 200_000)).found());
	}

	@Test
	void anInstUploadIsNotTheSungSong() throws Exception {
		// NetEase lists a single's "(Inst.)" track next to the sung one, about as long. The closer one won, so the sung song
		// showed as instrumental, and the "(Inst.)" track got the sung song's lyrics.
		songs(song(41, "A Made-Up Song (Inst.)", "Made Up Band", 200_000), song(42, "A Made-Up Song", "Made Up Band", 200_900));
		lyricAnswers.put("41", "{\"pureMusic\":true,\"lrc\":{\"version\":1,\"lyric\":\"[00:00.00]纯音乐，请欣赏\"},\"code\":200}");
		lyric(42, LYRIC);
		LrclibClient.Result sung = client.find(track("A Made-Up Song", "Made Up Band", 200_000));
		assertFalse(sung.instrumental());
		assertEquals("[00:12.50]A made-up first line\n[00:16.00]男：A made-up duet line", sung.synced());
		assertTrue(client.find(track("A Made-Up Song (Inst.)", "Made Up Band", 200_900)).instrumental());
	}

	@Test
	void withNoArtistTwoArtistsThatFitTheLengthMeanNone() throws Exception {
		// Like the main site: with no artist tag nothing tells two artists' songs of one name apart
		songs(song(31, "Intro", "Some Band", 200_300), song(32, "Intro", "Other Singer", 200_600));
		lyric(31, LYRIC);
		lyric(32, LYRIC);
		assertFalse(client.find(track("Intro", "", 200_000)).found());
		// several uploads of one artist's song are fine, and so is another artist whose length is far off
		songs(song(33, "Intro", "Some Band", 200_300), song(34, "Intro", "SOME BAND", 200_600), song(35, "Intro", "Other Singer", 240_000));
		lyric(33, LYRIC);
		assertTrue(client.find(track("Intro", "", 200_000)).found());
	}

	@Test
	void theLongInstrumentalWordingIsAPlaceholderButARealLyricIsNot() {
		org.junit.jupiter.api.Assertions.assertTrue(NeteaseClient.isPlaceholder("[00:00.00] 此歌曲为没有填词的纯音乐，请您欣赏"));
		org.junit.jupiter.api.Assertions.assertFalse(NeteaseClient.isPlaceholder("[00:00.00]他说纯音乐很好听\n[00:05.00]请欣赏"));
		org.junit.jupiter.api.Assertions.assertFalse(NeteaseClient.isPlaceholder("[00:00.00]" + "我喜欢".repeat(20) + "纯音乐，请欣赏"));
	}
	@Test
	void theNextMatchingCopyIsAskedWhenTheClosestHasNoLyrics() throws Exception {
		// NetEase lists a song several times (the single, the album, a compilation), and some copies have no lyrics: the one
		// closest in length was asked alone, and the song got no lyrics although the next copy had them
		songs(song(21, "A Made-Up Song", "Made Up Band", 200_000), song(22, "A Made-Up Song", "Made Up Band", 201_000),
				song(23, "A Different Song", "Made Up Band", 200_000));
		lyric(22, LYRIC);
		lyric(23, "[00:01.00]another song's made-up line");
		LrclibClient.Result r = client.find(track("A Made-Up Song", "Made Up Band", 200_000));
		assertEquals("[00:12.50]A made-up first line\n[00:16.00]男：A made-up duet line", r.synced());
		// a copy that doesn't match is never asked, and with none that has lyrics it is still no lyrics after a few
		songs(song(31, "A Made-Up Song", "Made Up Band", 200_000), song(32, "A Made-Up Song", "Made Up Band", 200_500),
				song(33, "A Made-Up Song", "Made Up Band", 201_000), song(34, "A Made-Up Song", "Made Up Band", 201_500),
				song(35, "A Different Song", "Made Up Band", 200_000));
		lyric(34, LYRIC);
		lyric(35, LYRIC);
		asked.clear();
		assertFalse(client.find(track("A Made-Up Song", "Made Up Band", 200_000)).found());
		assertEquals(4, asked.size(), asked.toString()); // one search, then three copies
		assertTrue(asked.stream().noneMatch(a -> a.contains("id=34") || a.contains("id=35")), asked.toString());
	}

	@Test
	void aSpedUpOrSlowedCopyIsNotTheSong() throws Exception {
		// NetEase names a sped-up or slowed upload "Song (加速版)", "(降速版)", "(倍速版)" or "(慢速版)": with the song's length unknown
		// (a browser video) it counted as the song, and its lyrics ran ahead of (or behind) the music more with every line
		for (String version : new String[] {"(加速版)", "(降速版)", "(倍速版)", "(慢速版)", "(减速版)", "(1.25倍速)", "(Sped Up)"}) {
			songs(song(41, "A Made-Up Song " + version, "Made Up Band", 160_000), song(42, "A Made-Up Song", "Made Up Band", 200_000));
			lyric(41, "[00:01.00]a retimed made-up line");
			assertFalse(client.find(track("A Made-Up Song", "Made Up Band", 0)).found(), version);
		}
		// a sped-up track still takes the sped-up copy
		songs(song(43, "A Made-Up Song (加速版)", "Made Up Band", 160_000));
		lyric(43, "[00:01.00]a sped-up made-up line");
		assertEquals("[00:01.00]a sped-up made-up line", client.find(track("A Made-Up Song (Sped Up)", "Made Up Band", 160_000)).synced());
	}

	@Test
	void readsTheRomanisedLyricsOfASavedAnswer() throws Exception {
		songs(song(30, "A Made-Up Song", "Made Up Band", 200_000));
		lyricWithRomaji(30, "[00:00.000] 作词 : Somebody\\n[00:12.50]あおいそら\\n[00:16.00]ひかり",
				"{\"version\":3,\"lyric\":\"[00:00.000] 作词 : Somebody\\n[00:12.50]aoi sora\\n[00:16.00]hikari\"}");
		LrclibClient.Result r = client.find(track("A Made-Up Song", "Made Up Band", 200_000));
		assertEquals("[00:12.50]あおいそら\n[00:16.00]ひかり", r.synced());
		assertEquals("[00:12.50]aoi sora\n[00:16.00]hikari", r.romaji());
		assertTrue(asked.stream().anyMatch(q -> q.contains("/song/lyric") && q.contains("rv=-1")), "the romanisation is asked for: " + asked);
		Lyrics shown = LyricsService.parse(r, 200_000);
		assertEquals("aoi sora", shown.get(0).romaji());
	}

	@Test
	void anAnswerWithNoOrEmptyRomalrcHasNoRomaji() throws Exception {
		songs(song(31, "A Made-Up Song", "Made Up Band", 200_000));
		lyric(31, LYRIC);
		assertNull(client.find(track("A Made-Up Song", "Made Up Band", 200_500)).romaji());
		lyricWithRomaji(31, LYRIC, "{\"version\":1,\"lyric\":\"\"}");
		assertNull(client.find(track("A Made-Up Song", "Made Up Band", 200_500)).romaji());
		lyricWithRomaji(31, LYRIC, "null");
		assertNull(client.find(track("A Made-Up Song", "Made Up Band", 200_500)).romaji());
		lyricWithRomaji(31, LYRIC, "[1,2]");
		assertNull(client.find(track("A Made-Up Song", "Made Up Band", 200_500)).romaji());
	}
	// Q50 review: area checks against the main site's picking rules

	@Test
	void sameTitleByAnotherLatinArtistIsNotTakenEvenWhenTheLengthFits() throws Exception {
		songs(song(61, "A Made-Up Song", "Someone Else", 200_400));
		lyric(61, LYRIC);
		assertFalse(client.find(track("A Made-Up Song", "Made Up Band", 200_000)).found());
	}

	@Test
	void anotherVersionIsNotTheStudioSongAndTheOtherWayRound() throws Exception {
		for (String version : new String[] {"(Remix)", "(Instrumental)", "- Instrumental", "(Sped Up)", "(Part 2)"}) {
			songs(song(62, "A Made-Up Song " + version, "Made Up Band", 200_000));
			lyric(62, LYRIC);
			assertFalse(client.find(track("A Made-Up Song", "Made Up Band", 200_000)).found(), "studio wants " + version);
			songs(song(63, "A Made-Up Song", "Made Up Band", 200_000));
			lyric(63, LYRIC);
			assertFalse(client.find(track("A Made-Up Song " + version, "Made Up Band", 200_000)).found(), version + " wants studio");
		}
	}

	@Test
	void repliesWithMissingOrNullFieldsAreNoLyrics() throws Exception {
		String[] searches = {
				"{\"code\":200}", "{\"result\":null,\"code\":200}", "{\"result\":{\"songs\":null},\"code\":200}",
				"{\"result\":{\"songs\":[null,1,\"x\",{}]},\"code\":200}",
				"{\"result\":{\"songs\":[{\"id\":70,\"name\":\"A Made-Up Song\"}]},\"code\":200}",
				"{\"result\":{\"songs\":[{\"id\":70,\"name\":null,\"artists\":null,\"duration\":null}]},\"code\":200}",
				"{\"result\":{\"songs\":[{\"id\":70,\"name\":\"A Made-Up Song\",\"artists\":[null,{\"name\":null},7],\"duration\":200000}]},\"code\":200}"};
		for (String search : searches) {
			searchAnswer = search;
			assertFalse(client.find(track("A Made-Up Song", "Made Up Band", 200_000)).found(), search);
		}
		songs(song(71, "A Made-Up Song", "Made Up Band", 200_000));
		for (String lyricReply : new String[] {"{\"code\":200}", "{\"lrc\":null,\"code\":200}", "{\"lrc\":{\"lyric\":null},\"code\":200}",
				"{\"lrc\":[],\"pureMusic\":\"x\",\"code\":200}", "{\"lrc\":{\"lyric\":\"\"},\"romalrc\":3,\"code\":200}"}) {
			lyricAnswers.put("71", lyricReply);
			assertFalse(client.find(track("A Made-Up Song", "Made Up Band", 200_000)).found(), lyricReply);
		}
	}

	@Test
	void aLiveCopyOfAnotherLengthIsNotTheStudioSong() throws Exception {
		// "Live" counts as a version of the same song everywhere (TitleCleaner.sameSong), so only the length tells it apart, as on
		// the main site
		songs(song(64, "A Made-Up Song (Live)", "Made Up Band", 290_000));
		lyric(64, LYRIC);
		assertFalse(client.find(track("A Made-Up Song", "Made Up Band", 200_000)).found());
	}

	@Test
	void anEmptyResultListIsNotFoundNotAFailure() throws Exception {
		songs();
		assertFalse(client.find(track("A Made-Up Song", "Made Up Band", 200_000)).found());
	}

	@Test
	void aBusyOrBlockedReplyIsReportedLikeTheMainSite() {
		for (int code : new int[] {429, 403, 503}) {
			status = code;
			LrclibClient.StatusException e = assertThrows(LrclibClient.StatusException.class,
					() -> client.find(track("A Made-Up Song", "Made Up Band", 200_000)), "status " + code);
			assertEquals(code, e.status());
			assertTrue(LyricsService.temporary(e));
		}
		// a 404 or 400 says nothing about the site being down, as on the main site
		for (int code : new int[] {404, 400}) {
			status = code;
			LrclibClient.StatusException e = assertThrows(LrclibClient.StatusException.class,
					() -> client.find(track("A Made-Up Song", "Made Up Band", 200_000)), "status " + code);
			assertFalse(LyricsService.temporary(e));
		}
	}

	@Test
	void theLengthIsReadInMilliseconds() throws Exception {
		lyric(80, LYRIC);
		// same artist: within 4 s; an answer in seconds (200) would be 200 ms and far off
		songs(song(80, "A Made-Up Song", "Made Up Band", 203_900));
		assertTrue(client.find(track("A Made-Up Song", "Made Up Band", 200_000)).found());
		songs(song(80, "A Made-Up Song", "Made Up Band", 204_500));
		assertFalse(client.find(track("A Made-Up Song", "Made Up Band", 200_000)).found());
		songs(song(80, "A Made-Up Song", "Made Up Band", 200));
		assertFalse(client.find(track("A Made-Up Song", "Made Up Band", 200_000)).found());
		// other alphabet: within 1 s
		songs(song(80, "A Made-Up Song", "名前", 200_900));
		assertTrue(client.find(track("A Made-Up Song", "Made Up Band", 200_000)).found());
		songs(song(80, "A Made-Up Song", "名前", 201_200));
		assertFalse(client.find(track("A Made-Up Song", "Made Up Band", 200_000)).found());
	}


	private long firstLyricIdAsked() {
		return asked.stream().filter(a -> a.contains("/song/lyric")).map(a -> Long.parseLong(a.replaceAll(".*id=(\\d+).*", "$1"))).findFirst().orElse(-1L);
	}

	@Test
	void theCopyWithTheExactTitleIsAskedBeforeAnEditOfIt() throws Exception {
		songs(song(1, "A Made-Up Song (2011 Remaster)", "Made Up Band", 200_000), song(2, "A Made-Up Song", "Made Up Band", 200_000));
		lyric(1, LYRIC);
		lyric(2, LYRIC);
		assertTrue(client.find(track("A Made-Up Song", "Made Up Band", 200_000)).found());
		assertEquals(2, firstLyricIdAsked());
	}

	@Test
	void aSameArtistCopyExactlyFourSecondsOffIsTheSong() throws Exception {
		songs(song(1, "A Made-Up Song", "Made Up Band", 204_000));
		lyric(1, LYRIC);
		assertTrue(client.find(track("A Made-Up Song", "Made Up Band", 200_000)).found());
	}

	@Test
	void aCopyUnderAnotherAlphabetsArtistNameExactlyOneSecondOffIsTheSong() throws Exception {
		songs(song(1, "A Made-Up Song", "某人", 201_000));
		lyric(1, LYRIC);
		assertTrue(client.find(track("A Made-Up Song", "Made Up Band", 200_000)).found());
	}

	@Test
	void theSameArtistsCopyIsAskedBeforeAnotherAlphabetsCloserOne() throws Exception {
		songs(song(1, "A Made-Up Song", "某人", 200_000), song(2, "A Made-Up Song", "Made Up Band", 203_000));
		lyric(1, LYRIC);
		lyric(2, LYRIC);
		assertTrue(client.find(track("A Made-Up Song", "Made Up Band", 200_000)).found());
		assertEquals(2, firstLyricIdAsked());
	}

	@Test
	void aSecondCopyByTheBandWithGuestsIsNotTwoDifferentArtists() throws Exception {
		songs(song(1, "A Made-Up Song", "Made Up Band", 200_000), song(2, "A Made-Up Song", "Made Up Band & Friends", 200_000));
		lyric(1, LYRIC);
		assertTrue(client.find(track("A Made-Up Song", "Made Up Band", 200_000)).found());
	}

	@Test
	void aBlankTitleAsksNothing() throws Exception {
		assertFalse(client.find(track("", "Made Up Band", 200_000)).found());
		assertTrue(asked.isEmpty());
	}

	@Test
	void aSongWithNoArtistIsSearchedOnce() throws Exception {
		songs();
		assertFalse(client.find(track("A Made-Up Song", "", 200_000)).found());
		assertEquals(1, asked.size());
	}

	@Test
	void romajiWithNoTimedLineIsNotKept() throws Exception {
		songs(song(1, "A Made-Up Song", "Made Up Band", 200_000));
		lyricWithRomaji(1, LYRIC, "{\"version\":1,\"lyric\":\"just some words\"}");
		LrclibClient.Result r = client.find(track("A Made-Up Song", "Made Up Band", 200_000));
		assertTrue(r.found());
		assertNull(r.romaji());
	}

	@Test
	void onlyACodeOf200IsAnAnswer() {
		assertTrue(NeteaseClient.codeOk(com.google.gson.JsonParser.parseString("{\"code\":200}").getAsJsonObject()));
		assertTrue(NeteaseClient.codeOk(new com.google.gson.JsonObject()), "no code at all is no refusal");
		assertFalse(NeteaseClient.codeOk(com.google.gson.JsonParser.parseString("{\"code\":404}").getAsJsonObject()));
		assertFalse(NeteaseClient.codeOk(com.google.gson.JsonParser.parseString("{\"code\":201}").getAsJsonObject()));
	}

	@Test
	void aFirstSungLineWithAnEnglishLabelIsNotACredit() {
		String lyric = "[00:00.00]lyrics: la la la\n[00:05.00]second line";
		assertEquals(lyric, NeteaseClient.withoutLeadingCredits(lyric));
		assertEquals("[00:05.00]second line", NeteaseClient.withoutLeadingCredits("[00:00.00] 作词 : 某人\n[00:05.00]second line"));
	}

	/** Which copy's lyrics were asked for first. */
	private String firstAsked() {
		return asked.stream().filter(a -> a.contains("/song/lyric")).findFirst().orElse("").replaceAll(".*[?&]id=(\\d+).*", "$1");
	}

	@Test
	void ofTheArtistsOwnCopiesTheClosestInLengthIsAskedFirst() throws Exception {
		songs(song(1, "Paper Moon", "Nova Lane", 183_000), song(2, "Paper Moon", "Nova Lane", 180_500));
		lyric(1, "[00:01.00]A made-up farther line");
		lyric(2, "[00:01.00]A made-up closer line");
		client.find(track("Paper Moon", "Nova Lane", 180_000));
		assertEquals("2", firstAsked());
	}

	@Test
	void aCopyWithNoLengthDoesNotComeBeforeOneOfExactlyTheRightLength() throws Exception {
		songs(song(1, "Paper Moon", "Nova Lane", 180_000), "{\"id\":2,\"name\":\"Paper Moon\",\"artists\":[{\"name\":\"Nova Lane\"}]}");
		lyric(1, "[00:01.00]A made-up line");
		lyric(2, "[00:01.00]Another made-up line");
		client.find(track("Paper Moon", "Nova Lane", 180_000));
		assertEquals("1", firstAsked());
	}

	@Test
	void anyCopyNotMarkedAsACoverComesBeforeTheArtistsOwnCover() throws Exception {
		songs(song(1, "Paper Moon (翻唱版)", "Nova Lane", 180_000), song(2, "Paper Moon", "Nova Lane", 183_500));
		lyric(1, "[00:01.00]A made-up cover line");
		lyric(2, "[00:01.00]A made-up line");
		client.find(track("Paper Moon", "Nova Lane", 180_000));
		assertEquals("2", firstAsked());
	}

	@Test
	void aStrangersCoverNamedInAnyWayIsNotTheSong() throws Exception {
		for (String name : new String[] {"Paper Moon (Covered)", "Paper Moon 【翻自：某人】", "Paper Moon ft. Sam, cover by Ann"}) {
			songs(song(1, name, "ノヴァ", 180_000));
			lyric(1, "[00:01.00]A made-up cover line");
			assertFalse(client.find(track("Paper Moon", "Nova Lane", 180_000)).found(), name);
		}
	}

	@Test
	void aGuestWhoseNameHasCoverInItDoesNotMakeACover() throws Exception {
		songs(song(1, "Paper Moon ft. The Cover Girls", "ノヴァ", 180_000));
		lyric(1, "[00:01.00]A made-up line");
		assertTrue(client.find(track("Paper Moon", "Nova Lane", 180_000)).found());
	}

	@Test
	void anAliasThatIsNoTextIsPassedOver() throws Exception {
		songs("{\"id\":1,\"name\":\"Paper Moon\",\"duration\":180000,\"artists\":[{\"name\":\"ノヴァ\",\"alias\":[{\"x\":1},null,\"Nova Lane\"]}]}");
		lyric(1, "[00:01.00]A made-up line");
		assertTrue(client.find(track("Paper Moon", "Nova Lane", 178_000)).found(), "the artist's other name still counts");
	}

	@Test
	void aSingerWhoseNameOnlyStartsWithTheArtistsIsNotTheArtist() throws Exception {
		// 王菲菲 is someone else: the real 王菲 copy, a little farther off in length, is asked first
		songs(song(1, "A Made-Up Song", "王菲菲", 200_500), song(2, "A Made-Up Song", "王菲", 201_000));
		lyric(1, "[00:01.00]A made-up cover line");
		lyric(2, "[00:01.00]A made-up line");
		client.find(track("A Made-Up Song", "王菲", 200_000));
		assertEquals("2", firstAsked());
	}

	@Test
	void aLatinNameHiddenInsideAnotherNameIsNotTheArtist() throws Exception {
		songs(song(1, "A Made-Up Song", "Steve Nova", 200_000));
		lyric(1, "[00:01.00]A made-up line");
		assertFalse(client.find(track("A Made-Up Song", "Eve", 200_000)).found());
		assertFalse(client.find(track("A Made-Up Song", "Eve", 0)).found());
	}

	@Test
	void aBandWithACommaAndTheIsNotCutToItsFirstWord() throws Exception {
		// "Rowan, The Maker" is one band; "Rowan Pike" is another, whose name only starts the same
		songs(song(1, "A Made-Up Song", "Rowan Pike", 200_000));
		lyric(1, "[00:01.00]A made-up line");
		assertFalse(client.find(track("A Made-Up Song", "Rowan, The Maker", 200_000)).found());
		songs(song(2, "A Made-Up Song", "Rowan, The Maker", 203_000));
		lyric(2, "[00:01.00]A made-up line");
		assertTrue(client.find(track("A Made-Up Song", "Rowan, The Maker", 200_000)).found());
	}

	@Test
	void theArtistWithAGuestIsStillTheArtist() throws Exception {
		songs(song(1, "A Made-Up Song", "Made Up Band feat. Guest Singer", 200_000));
		lyric(1, "[00:01.00]A made-up line");
		assertTrue(client.find(track("A Made-Up Song", "Made Up Band", 0)).found(), "no length: only the artist ties it");
	}
}
