package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.media.Track;

class LrclibClientTest {
	private static final Track TRACK = new Track("A Made-Up Song", "Made Up Band", "Made Up Album", 200_000, "", "spotify");
	private static final String HIT = "[{\"trackName\":\"A Made-Up Song\",\"duration\":200,\"syncedLyrics\":\"[00:01.00]A made-up line\",\"instrumental\":false}]";

	private HttpServer server;
	private LrclibClient client;
	private final List<String> asked = new CopyOnWriteArrayList<>();
	/** Every request as path and decoded query, in order. */
	private final List<String> queries = new CopyOnWriteArrayList<>();
	private volatile int getCode = 404;
	private volatile int searchCode = 200;
	private volatile String searchBody = "[]";
	private volatile String getBody = "{}";
	/** When set, the searches that name an artist get this instead of {@link #searchBody} (the free-text one still gets that). */
	private volatile String artistSearchBody;
	private volatile String retryAfter;
	/** When set, answers every /search from its decoded query instead of {@link #searchBody}. */
	private volatile java.util.function.Function<String, String> searchByQuery;

	@BeforeEach
	void start() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/api", this::answer);
		server.start();
		client = new LrclibClient("test", "http://127.0.0.1:" + server.getAddress().getPort() + "/api");
	}

	@AfterEach
	void stop() {
		server.stop(0);
	}

	private void answer(HttpExchange ex) throws IOException {
		String path = ex.getRequestURI().getPath();
		asked.add(path);
		queries.add(path + "?" + (ex.getRequestURI().getRawQuery() == null ? "" : java.net.URLDecoder.decode(ex.getRequestURI().getRawQuery(), StandardCharsets.UTF_8)));
		int code = path.endsWith("/get") ? getCode : searchCode;
		String body = path.endsWith("/get") ? getBody : searchBody;
		String rawQuery = ex.getRequestURI().getRawQuery();
		if (artistSearchBody != null && path.endsWith("/search") && rawQuery != null && !rawQuery.startsWith("q=")) {
			body = artistSearchBody;
		}
		if (searchByQuery != null && path.endsWith("/search")) {
			body = searchByQuery.apply(java.net.URLDecoder.decode(rawQuery == null ? "" : rawQuery, StandardCharsets.UTF_8));
		}
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		if (retryAfter != null) {
			ex.getResponseHeaders().add("Retry-After", retryAfter);
		}
		// A fresh connection for every request, so the counts of what was asked stay exact (see NeteaseClientTest)
		ex.getResponseHeaders().set("Connection", "close");
		ex.sendResponseHeaders(code, bytes.length);
		try (OutputStream out = ex.getResponseBody()) {
			out.write(bytes);
		}
	}

	@Test
	void getNotFoundFallsThroughToSearch() throws Exception {
		getCode = 404;
		searchBody = HIT;
		assertTrue(client.find(TRACK).found());
		assertEquals("/api/get", asked.get(0));
		assertEquals("/api/search", asked.get(1));
	}

	@Test
	void getServerErrorStillTriesSearch() throws Exception {
		getCode = 500;
		searchBody = HIT;
		LrclibClient.Result r = client.find(TRACK);
		assertEquals("[00:01.00]A made-up line", r.synced());
	}

	@Test
	void getServerErrorWithSearchErrorIsAnError() {
		getCode = 500;
		searchCode = 503;
		LrclibClient.StatusException e = assertThrows(LrclibClient.StatusException.class, () -> client.find(TRACK));
		assertEquals(503, e.status());
	}

	@Test
	void issue1GetAnswers503ButSearchWorksFindsLyrics() throws Exception {
		getCode = 503;
		searchBody = HIT;
		LrclibClient.Result r = client.find(TRACK);
		assertEquals("[00:01.00]A made-up line", r.synced());
		assertEquals(List.of("/api/get", "/api/search"), asked);
	}

	@Test
	void getBusyThenSearchBusyReportsTheSearchAnswerWithoutABurst() {
		getCode = 503;
		searchCode = 503;
		retryAfter = "9";
		LrclibClient.StatusException e = assertThrows(LrclibClient.StatusException.class, () -> client.find(TRACK));
		assertEquals(503, e.status());
		assertEquals(9000, e.retryAfterMs());
		assertEquals(2, asked.size());
	}

	@Test
	void retryAfterAsADateBecomesADelay() {
		java.time.Instant now = java.time.Instant.parse("2026-10-21T07:27:00Z");
		assertEquals(60_000, LrclibClient.retryAfterMs("Wed, 21 Oct 2026 07:28:00 GMT", now));
		assertEquals(-1, LrclibClient.retryAfterMs("Wed, 21 Oct 2026 07:26:00 GMT", now)); // already past
		assertEquals(-1, LrclibClient.retryAfterMs("Wed, 21 Oct 2027 07:28:00 GMT", now)); // over a day away
		assertEquals(-1, LrclibClient.retryAfterMs("soon", now));
		assertEquals(7000, LrclibClient.retryAfterMs("7", now));
	}

	@Test
	void getServerErrorWithEmptySearchIsNoLyrics() throws Exception {
		getCode = 500;
		searchBody = "[]";
		assertFalse(client.find(TRACK).found());
	}

	@Test
	void getClientErrorIsStillAnError() {
		getCode = 429;
		searchBody = HIT;
		LrclibClient.StatusException e = assertThrows(LrclibClient.StatusException.class, () -> client.find(TRACK));
		assertEquals(429, e.status());
		assertEquals(1, asked.size());
	}

	@Test
	void emptyOkReplyIsATemporaryErrorNotNoLyrics() {
		// The client's own complaint, so a connection failure (also an IOException) can't pass for it
		for (String body : new String[] {"", "  \n"}) {
			getCode = 200;
			getBody = body;
			asked.clear();
			IOException e = assertThrows(IOException.class, () -> client.find(TRACK), "get body '" + body + "'");
			assertEquals("LRCLIB sent an empty reply", e.getMessage());
		}
		for (String body : new String[] {"nope", "null", "42"}) {
			getCode = 200;
			getBody = body;
			asked.clear();
			IOException e = assertThrows(IOException.class, () -> client.find(TRACK), "get body '" + body + "'");
			assertTrue(e.getMessage().startsWith("LRCLIB sent a reply that isn't"), e.getMessage());
		}
		getCode = 404;
		for (String body : new String[] {"", "<html>log in</html>", "true"}) {
			searchBody = body;
			IOException e = assertThrows(IOException.class, () -> client.find(TRACK), "search body '" + body + "'");
			assertTrue(e.getMessage().startsWith("LRCLIB sent a"), "search body '" + body + "': " + e.getMessage());
		}
	}

	@Test
	void forbiddenIsAStatusError() {
		getCode = 403;
		assertEquals(403, assertThrows(LrclibClient.StatusException.class, () -> client.find(TRACK)).status());
	}

	@Test
	void retryAfterIsKept() {
		getCode = 429;
		retryAfter = "7";
		assertEquals(7000, assertThrows(LrclibClient.StatusException.class, () -> client.find(TRACK)).retryAfterMs());
		assertEquals(-1, LrclibClient.retryAfterMs("Wed, 21 Oct 2026 07:28:00 GMT"));
		assertEquals(-1, LrclibClient.retryAfterMs(null));
	}

	private static final Track BARE = new Track("Made Up Song", "", "", 0, "", "browser");

	private static String hit(String name, String lyric) {
		return "{\"trackName\":\"" + name + "\",\"duration\":200,\"syncedLyrics\":\"" + lyric + "\",\"instrumental\":false}";
	}

	@Test
	void noArtistAndNoLengthNeedsTheSameTitle() throws Exception {
		searchBody = "[" + hit("Made Up Song (Remix Of Another Thing)", "[00:01.00]wrong") + "," + hit("MADE UP SONG", "[00:01.00]right") + "]";
		assertEquals("[00:01.00]right", client.find(BARE).synced());
	}

	@Test
	void noArtistAndNoLengthWithOnlyOtherTitlesFindsNothing() throws Exception {
		searchBody = "[" + hit("Something Else Entirely", "[00:01.00]wrong") + "]";
		assertFalse(client.find(BARE).found());
	}

	private static String hit(String name, String artist, String lyric) {
		return "{\"trackName\":\"" + name + "\",\"artistName\":\"" + artist + "\",\"duration\":200,\"syncedLyrics\":\"" + lyric
				+ "\",\"instrumental\":false}";
	}

	@Test
	void noArtistAndNoLengthWithSameTitlesByDifferentArtistsPicksNone() throws Exception {
		searchBody = "[" + hit("Made Up Song", "Some Band", "[00:01.00]one") + "," + hit("Made Up Song", "Other Singer", "[00:01.00]two") + "]";
		assertFalse(client.find(BARE).found());
	}

	@Test
	void noArtistAndNoLengthWithSeveralUploadsOfOneArtistsSongStillFinds() throws Exception {
		searchBody = "[" + hit("Made Up Song", "Some Band", "[00:01.00]one") + "," + hit("Made Up Song", "SOME BAND", "[00:01.00]two") + "]";
		assertTrue(client.find(BARE).found());
	}

	@Test
	void anArtistStillAllowsALooserTitleMatch() throws Exception {
		searchBody = "[" + hit("A Made-Up Song - Remastered", "[00:01.00]fine") + "]";
		assertTrue(client.find(TRACK).found());
	}

	private static String hit(String name, String artist, int seconds, String lyric) {
		return "{\"trackName\":\"" + name + "\",\"artistName\":\"" + artist + "\",\"duration\":" + seconds
				+ ",\"syncedLyrics\":\"" + lyric + "\",\"instrumental\":false}";
	}

	private LrclibClient.Result findWith(Track track, String... hits) throws Exception {
		searchBody = "[" + String.join(",", hits) + "]";
		return client.find(track);
	}

	private static Track song(String title, String artist, int seconds) {
		return new Track(title, artist, "", seconds * 1000L, "", "spotify");
	}

	private static final String BAND = "Made Up Band";

	private static final Track UNTAGGED = new Track("Intro", "", "", 200_000, "", "browser");

	@Test
	void noArtistWithALengthPicksNothingWhenDifferentArtistsShareTheTitle() throws Exception {
		assertFalse(findWith(UNTAGGED, hit("Intro", "Some Band", 200, "[00:01.00]one"), hit("Intro", "Other Singer", 201, "[00:01.00]two")).found());
	}

	@Test
	void noArtistWithALengthNeedsACloseLength() throws Exception {
		assertTrue(findWith(UNTAGGED, hit("Intro", "Some Band", 203, "[00:01.00]one")).found()); // NO_ARTIST_SLACK_S = 3
		assertTrue(findWith(UNTAGGED, hit("Intro", "Some Band", 197, "[00:01.00]one")).found());
		assertFalse(findWith(UNTAGGED, hit("Intro", "Some Band", 204, "[00:01.00]far")).found());
		assertFalse(findWith(UNTAGGED, hit("Intro", "Some Band", 196, "[00:01.00]far")).found());
	}

	@Test
	void aHitWithAnUnreadableLengthIsSkippedNotFatal() throws Exception {
		String bad = "{\"trackName\":\"A Made-Up Song\",\"artistName\":\"" + BAND + "\",\"duration\":\"abc\",\"syncedLyrics\":\"[00:01.00]bad\",\"instrumental\":false}";
		assertEquals("[00:01.00]good", findWith(TRACK, bad, hit("A Made-Up Song", BAND, 200, "[00:01.00]good")).synced());
		assertFalse(findWith(TRACK, bad).found());
	}

	@Test
	void aHitWhoseLengthIsNotANumberSlipsPastNoLengthCheck() throws Exception {
		// Only NaN discriminates: "Infinity" is skipped by the length limit anyway, but NaN fails every comparison.
		String bad = "{\"trackName\":\"A Made-Up Song\",\"artistName\":\"" + BAND + "\",\"duration\":\"NaN\",\"syncedLyrics\":\"[00:01.00]bad\",\"instrumental\":false}";
		assertFalse(findWith(TRACK, bad).found());
		String ok = "{\"trackName\":\"A Made-Up Song\",\"artistName\":\"" + BAND + "\",\"duration\":\"200.5\",\"syncedLyrics\":\"[00:01.00]ok\",\"instrumental\":false}";
		assertTrue(findWith(TRACK, ok).found());
	}

	@Test
	void anotherSongBySameArtistIsNotPicked() throws Exception {
		assertFalse(findWith(TRACK, hit("Another Song", BAND, 200, "[00:01.00]wrong")).found());
	}

	@Test
	void versionTagsAndCreditsStillMatch() throws Exception {
		assertEquals("[00:01.00]x", findWith(TRACK, hit("A Made-Up Song (feat. Guest)", BAND, 200, "[00:01.00]x")).synced());
		assertEquals("[00:01.00]x", findWith(TRACK, hit("A Made-Up Song (Radio Edit)", BAND, 200, "[00:01.00]x")).synced());
	}

	@Test
	void caseAccentsPunctuationAndAmpersandStillMatch() throws Exception {
		assertEquals("[00:01.00]x", findWith(song("Caf\u00e9 Don\u2019t Stop", BAND, 200), hit("CAFE DON'T STOP", BAND, 200, "[00:01.00]x")).synced());
		assertEquals("[00:01.00]x", findWith(song("Rock & Roll", BAND, 200), hit("Rock and Roll", BAND, 200, "[00:01.00]x")).synced());
	}

	@Test
	void nonLatinTitlesMatchOrNot() throws Exception {
		assertEquals("[00:01.00]x", findWith(song("\u05e9\u05dc\u05d5\u05dd", "\u05dc\u05d4\u05e7\u05d4", 200), hit("\u05e9\u05dc\u05d5\u05dd!", "\u05dc\u05d4\u05e7\u05d4", 200, "[00:01.00]x")).synced());
		Track yoasobi = song("\u591c\u306b\u99c6\u3051\u308b", "YOASOBI", 260);
		assertEquals("[00:01.00]x", findWith(yoasobi, hit("\u591c\u306b\u99c6\u3051\u308b", "YOASOBI", 260, "[00:01.00]x")).synced());
		assertFalse(findWith(yoasobi, hit("Yoru ni Kakeru", "YOASOBI", 260, "[00:01.00]x")).found());
	}

	@Test
	void similarTitlesAreNotTheSameSong() throws Exception {
		Track hello = song("Hello", BAND, 200);
		assertFalse(findWith(hello, hit("Hello Again", BAND, 200, "[00:01.00]x")).found());
		assertFalse(findWith(hello, hit("Hello (Remix)", BAND, 200, "[00:01.00]x")).found());
	}

	@Test
	void aRecordFarOffTheTrackLengthIsNotUsed() throws Exception {
		assertFalse(findWith(TRACK, hit("A Made-Up Song", BAND, 240, "[00:01.00]x")).found());
		assertEquals("[00:01.00]x", findWith(TRACK, hit("A Made-Up Song", BAND, 215, "[00:01.00]x")).synced());
		assertFalse(findWith(TRACK, hit("A Made-Up Song", BAND, 225, "[00:01.00]x")).found());
	}

	@Test
	void plainOnlyExactHitLosesToASyncedSearchResult() throws Exception {
		getCode = 200;
		getBody = "{\"trackName\":\"A Made-Up Song\",\"duration\":200,\"plainLyrics\":\"plain words\",\"instrumental\":false}";
		searchBody = HIT;
		LrclibClient.Result r = client.find(TRACK);
		assertEquals("[00:01.00]A made-up line", r.synced());
		assertEquals(2, asked.size());
	}

	@Test
	void plainOnlyExactHitStaysWhenSearchHasNothingSynced() throws Exception {
		getCode = 200;
		getBody = "{\"trackName\":\"A Made-Up Song\",\"duration\":200,\"plainLyrics\":\"plain words\",\"instrumental\":false}";
		searchBody = "[]";
		LrclibClient.Result r = client.find(TRACK);
		assertEquals("plain words", r.plain());
		assertEquals(null, r.synced());
	}

	@Test
	void syncedExactHitAddsNoSearch() throws Exception {
		getCode = 200;
		getBody = "{\"trackName\":\"A Made-Up Song\",\"duration\":200,\"syncedLyrics\":\"[00:01.00]hi\",\"instrumental\":false}";
		assertEquals("[00:01.00]hi", client.find(TRACK).synced());
		assertEquals(List.of("/api/get"), asked);
	}

	@Test
	void syncedTextOfOnlyTagsIsNotAnAnswer() throws Exception {
		getCode = 200;
		getBody = "{\"trackName\":\"A Made-Up Song\",\"duration\":200,\"syncedLyrics\":\"[ar:Someone]\\n[ti:Song]\",\"instrumental\":false}";
		searchBody = HIT;
		assertEquals("[00:01.00]A made-up line", client.find(TRACK).synced());
		assertFalse(new LrclibClient.Result("[ar:x]", null, false).found());
	}

	@Test
	void aSlightlyDifferentLengthStillMatches() throws Exception {
		assertEquals("[00:01.00]x", findWith(TRACK, hit("A Made-Up Song", BAND, 203, "[00:01.00]x")).synced());
	}

	@Test
	void unknownLengthWithAnArtistNeedsTheTitle() throws Exception {
		Track noLength = song("A Made-Up Song", BAND, 0);
		assertFalse(findWith(noLength, hit("Another Song", BAND, 200, "[00:01.00]wrong")).found());
		assertEquals("[00:01.00]x", findWith(noLength, hit("A Made-Up Song", BAND, 200, "[00:01.00]x")).synced());
	}

	@Test
	void freeTextResultsMustBeByTheArtist() throws Exception {
		artistSearchBody = "[]";
		Track noLength = song("A Made-Up Song", BAND, 0);
		assertFalse(findWith(noLength, hit("A Made-Up Song", "Other Singer", 200, "[00:01.00]wrong")).found());
		assertEquals("[00:01.00]x", findWith(noLength, hit("A Made-Up Song", "Made Up Band & Friends", 200, "[00:01.00]x")).synced());
	}

	@Test
	void freeTextResultsByANameHidingTheArtistsAreNotTheArtists() throws Exception {
		artistSearchBody = "[]";
		Track eve = song("A Made-Up Song", "Eve", 200);
		assertFalse(findWith(eve, hit("A Made-Up Song", "Steve Nova", 200, "[00:01.00]wrong")).found());
		assertFalse(findWith(song("A Made-Up Song", "王菲", 200), hit("A Made-Up Song", "王菲菲", 200, "[00:01.00]wrong")).found());
		assertEquals("[00:01.00]x", findWith(song("A Made-Up Song", BAND, 200),
				hit("A Made-Up Song", "Made Up Band feat. Guest Singer", 200, "[00:01.00]x")).synced());
	}

	/** Whether a search asks for this artist and nobody else (the query's order isn't fixed). */
	private static boolean asksFor(String artist, String q) {
		return q.contains("artist_name=" + artist + "&") || q.endsWith("artist_name=" + artist);
	}

	@Test
	void aBandWithACommaAndTheIsNeverAnotherSingerWithItsFirstWord() throws Exception {
		// "Rowan, The Maker" is one band: LRCLIB's answers for artist "Rowan" hold "Rowan Pike"'s song of the same name too
		searchByQuery = q -> asksFor("Rowan", q)
				? "[" + hit("A Made-Up Song", "Rowan Pike", 200, "[00:01.00]wrong") + "," + hit("A Made-Up Song", "Old Rowan", 200, "[00:01.00]wrong")
						+ "," + hit("A Made-Up Song", "Rowan Pike & Rowan", 200, "[00:01.00]wrong") + "]" : "[]";
		assertFalse(client.find(song("A Made-Up Song", "Rowan, The Maker", 200)).found());
		// The band's own name is asked for first, and when it is there nothing else is
		searchByQuery = q -> asksFor("Rowan, The Maker", q) ? "[" + hit("A Made-Up Song", "Rowan, The Maker", 200, "[00:01.00]right") + "]"
				: asksFor("Rowan", q) ? "[" + hit("A Made-Up Song", "Rowan", 200, "[00:01.00]wrong") + "]" : "[]";
		queries.clear();
		assertEquals("[00:01.00]right", client.find(song("A Made-Up Song", "Rowan, The Maker", 200)).synced());
		assertTrue(queries.stream().noneMatch(q -> asksFor("Rowan", q)), queries.toString());
	}

	@Test
	void aBandsOwnUntimedWordsAreNeverSwappedForItsFirstWordsSinger() throws Exception {
		// "Rowan, The Maker" is found, only without times; a "Rowan" has a timed song of that name. Asking for him could also fail
		// (a busy site) and lose the words already found, so he isn't asked for at all
		Track song = song("A Made-Up Song", "Rowan, The Maker", 200);
		String rowan = "[" + hit("A Made-Up Song", "Rowan", 200, "[00:01.00]wrong") + "]";
		searchByQuery = q -> asksFor("Rowan", q) ? rowan : "[]";
		getCode = 200;
		getBody = "{\"trackName\":\"A Made-Up Song\",\"artistName\":\"Rowan, The Maker\",\"duration\":200,\"plainLyrics\":\"the band's words\",\"instrumental\":false}";
		assertEquals("the band's words", client.find(song).plain());
		assertTrue(queries.stream().noneMatch(q -> asksFor("Rowan", q)), queries.toString());

		// the band's words from another edit, 15 s off
		getCode = 404;
		queries.clear();
		searchByQuery = q -> asksFor("Rowan", q) ? rowan : asksFor("Rowan, The Maker", q)
				? "[{\"trackName\":\"A Made-Up Song\",\"artistName\":\"Rowan, The Maker\",\"duration\":215,\"plainLyrics\":\"the band's words\",\"instrumental\":false}]" : "[]";
		assertEquals("the band's words", client.find(song).plain());
		assertTrue(queries.stream().noneMatch(q -> asksFor("Rowan", q)), queries.toString());
	}

	@Test
	void aSongListedUnderTheFirstOfTwoArtistsIsFoundWhenTheSecondStartsWithThe() throws Exception {
		// "Ada Fable, The Lanterns": two artists, but it reads like one band's name ("Rowan, The Maker"). LRCLIB's search wants every
		// word of the credit, so a copy listed under "Ada Fable" alone is found only by asking for her
		searchByQuery = q -> asksFor("Ada Fable", q) ? "[" + hit("A Made-Up Song", "Ada Fable", 200, "[00:01.00]x") + "]" : "[]";
		for (String credit : List.of("Ada Fable, The Lanterns", "Ada Fable, the Lanterns", "Ada Fable,The Lanterns",
				"Ada Fable, The Lanterns, Third Name", "Ada Fable, The Lanterns & Third Name", "Ada Fable, The Lanterns, The Third")) {
			assertEquals("[00:01.00]x", client.find(song("A Made-Up Song", credit, 200)).synced(), credit);
		}
		// A copy with a guest is still hers
		searchByQuery = q -> asksFor("Ada Fable", q) ? "[" + hit("A Made-Up Song", "Ada Fable feat. Somebody", 200, "[00:01.00]x") + "]" : "[]";
		assertEquals("[00:01.00]x", client.find(song("A Made-Up Song", "Ada Fable, The Lanterns", 200)).synced());
		// Another length is another recording, as in every search
		searchByQuery = q -> asksFor("Ada Fable", q) ? "[" + hit("A Made-Up Song", "Ada Fable", 260, "[00:01.00]wrong") + "]" : "[]";
		assertFalse(client.find(song("A Made-Up Song", "Ada Fable, The Lanterns", 200)).found());
	}

	@Test
	void aRemasterUnderTheFirstOfTwoArtistsIsFoundWithoutItsTag() throws Exception {
		searchByQuery = q -> asksFor("Ada Fable", q) && !q.contains("Remaster")
				? "[" + hit("A Made-Up Song", "Ada Fable", 200, "[00:01.00]x") + "]" : "[]";
		assertEquals("[00:01.00]x", client.find(song("A Made-Up Song (2011 Remaster)", "Ada Fable, The Lanterns", 200)).synced());
	}

	@Test
	void aCreditWithNoCommaBeforeTheAsksNothingMore() throws Exception {
		// The whole credit, its first artist, the free text: as before
		assertFalse(client.find(song("A Made-Up Song", "Ada Fable, Lanterns", 200)).found());
		assertEquals(3, asked.stream().filter(p -> p.endsWith("/search")).count(), queries.toString());
		for (String one : List.of("Ada and The Lanterns", "The Lanterns", "Ada + The Lanterns", ", The Lanterns")) {
			asked.clear();
			queries.clear();
			assertFalse(client.find(song("A Made-Up Song", one, 200)).found());
			assertEquals(2, asked.stream().filter(p -> p.endsWith("/search")).count(), queries.toString());
		}
	}

	@Test
	void aResultWithoutATitleIsRejected() throws Exception {
		assertFalse(findWith(TRACK, "{\"artistName\":\"Made Up Band\",\"duration\":200,\"syncedLyrics\":\"[00:01.00]x\",\"instrumental\":false}").found());
	}

	@Test
	void theSameTitleBeatsAnotherSongEvenWhenItComesLater() throws Exception {
		assertEquals("[00:01.00]right", findWith(TRACK, hit("Another Song", BAND, 200, "[00:01.00]wrong"),
				hit("A Made-Up Song", BAND, 203, "[00:01.00]right")).synced());
	}

	@Test
	void aReplyOverTheCapIsAFailedRequest() {
		searchBody = "[{\"trackName\":\"x\",\"pad\":\"" + "a".repeat(3 * 1024 * 1024) + "\"}]";
		getCode = 404;
		IOException e = assertThrows(IOException.class, () -> client.find(TRACK));
		assertFalse(e instanceof LrclibClient.StatusException);
	}


	@Test
	void withoutALengthTheExactTitleBeatsAVersionBracketedOne() throws Exception {
		Track noLength = song("Made Song", BAND, 0);
		assertEquals("[00:01.00]studio", findWith(noLength,
				hit("Made Song (Live)", BAND, 200, "[00:01.00]live"), hit("Made Song", BAND, 200, "[00:01.00]studio")).synced());
	}

	@Test
	void theTitleTieBreakNeverBeatsSyncedOverPlain() throws Exception {
		Track noLength = song("Made Song", BAND, 0);
		String plain = "{\"trackName\":\"Made Song\",\"artistName\":\"" + BAND + "\",\"duration\":200,\"plainLyrics\":\"plain words\",\"instrumental\":false}";
		assertEquals("[00:01.00]live", findWith(noLength, plain, hit("Made Song (Live)", BAND, 200, "[00:01.00]live")).synced());
	}

	/** A LRCLIB that only knows "Song" by "Artist" and finds nothing for a query with a version tag. */
	private int searchesOnlyKnowingSong() {
		searchByQuery = q -> q.contains("Remaster") ? "[]"
				: "[" + hit("Song", "Artist", 200, "[00:01.00]right") + "]";
		return 0;
	}

	@Test
	void aVersionTagInBracketsIsSearchedAgainWithoutIt() throws Exception {
		searchesOnlyKnowingSong();
		LrclibClient.Result r = client.find(song("Song (2011 Remaster)", "Artist", 200));
		assertEquals("[00:01.00]right", r.synced());
		assertEquals(List.of("/api/get", "/api/search", "/api/search", "/api/search"), asked);
	}

	@Test
	void aBracketFreeSearchStillRefusesAnotherLength() throws Exception {
		searchesOnlyKnowingSong();
		assertFalse(client.find(song("Song (Live)", "Artist", 260)).found());
	}

	@Test
	void aRemixBracketIsNotSearchedWithoutIt() throws Exception {
		searchByQuery = q -> q.contains("Remix") ? "[]" : "[" + hit("Song", "Artist", 200, "[00:01.00]right") + "]";
		assertFalse(client.find(song("Song (Remix)", "Artist", 200)).found());
		assertEquals(List.of("/api/get", "/api/search", "/api/search"), asked);
	}

	@Test
	void aTitleWithoutBracketsMakesTheSameRequestsAsBefore() throws Exception {
		searchByQuery = q -> "[]";
		assertFalse(client.find(song("Song", "Artist", 200)).found());
		assertEquals(List.of("/api/get", "/api/search", "/api/search"), asked);
	}

	@Test
	void aFirstHitMakesNoExtraRequest() throws Exception {
		searchByQuery = q -> "[" + hit("Song", "Artist", 200, "[00:01.00]right") + "]";
		assertTrue(client.find(song("Song (2011 Remaster)", "Artist", 200)).found());
		assertEquals(List.of("/api/get", "/api/search"), asked);
	}

	@Test
	void aSyncedCopyWithNoWordsNeverBeatsOneWithWords() throws Exception {
		String real = hit("A Made-Up Song", BAND, 202, "[00:01.00]A made-up line");
		// Only time stamps (shown as "instrumental"), only tags, or words without times: closer in length, nothing to sing along to
		for (String junk : new String[] {"[00:01.00]\\n[00:30.00]", "[ar:Someone]\\n[ti:Song]", "Made-up words without times"}) {
			assertEquals("[00:01.00]A made-up line", findWith(TRACK, hit("A Made-Up Song", BAND, 200, junk), real).synced(), junk);
		}
		// Alone, a copy of only time stamps still counts as instrumental, as before
		assertTrue(LyricsService.parse(findWith(TRACK, hit("A Made-Up Song", BAND, 200, "[00:01.00]\\n[00:30.00]")), 200_000).instrumental());
	}

	@Test
	void anInstUploadIsNotTheSungSong() throws Exception {
		// LRCLIB has only a single's "(Inst.)" track, saved without lyrics (so marked instrumental). The sung song showed as
		// instrumental, and was kept that way: the backup site, which has its lyrics, was never asked.
		String inst = "{\"trackName\":\"A Made-Up Song (Inst.)\",\"artistName\":\"" + BAND + "\",\"duration\":200,\"instrumental\":true}";
		assertFalse(findWith(TRACK, inst).found());
		LrclibClient.Result shown = new FallbackSource(client, t -> new LrclibClient.Result("[00:01.00]A made-up backup line", null, false)).find(TRACK);
		assertEquals("[00:01.00]A made-up backup line", shown.synced());
		// and the "(Inst.)" track no longer gets the sung song's lyrics
		LrclibClient.Result r = findWith(song("A Made-Up Song (Inst.)", BAND, 200), hit("A Made-Up Song", BAND, 200, "[00:01.00]sung"), inst);
		assertTrue(r.instrumental());
		assertEquals(null, r.synced());
	}

	@Test
	void anInstrumentalTagNextToANoiseWordStillMeansNoSinging() throws Exception {
		// A file saved from a video, "Song (Official Instrumental)", in a desktop player: the tag went as noise, and the sung
		// song's lyrics were shown over the instrumental
		Track file = new Track("A Made-Up Song (Official Instrumental)", BAND, "", 200_000, "", "mpv");
		assertFalse(findWith(file, hit("A Made-Up Song", BAND, 200, "[00:01.00]sung")).found());
		LrclibClient.Result own = findWith(file, hit("A Made-Up Song", BAND, 200, "[00:01.00]sung"),
				"{\"trackName\":\"A Made-Up Song (Instrumental)\",\"artistName\":\"" + BAND + "\",\"duration\":200,\"instrumental\":true}");
		assertTrue(own.instrumental());
		assertEquals(null, own.synced());
	}

	@Test
	void anArtistNameThatStartsWithAnAmpersandIsNeverLeftOutOfTheSearch() throws Exception {
		List<String> queries = new CopyOnWriteArrayList<>();
		// Like LRCLIB: a search naming the artist finds only that artist's songs, one without finds another band's song of that name
		searchByQuery = q -> {
			queries.add(q);
			return q.contains("&Nova") ? "[]" : "[" + hit("Paper Lantern", "Someone Else", 200, "[00:01.00]Another band's made-up line") + "]";
		};
		assertFalse(client.find(song("Paper Lantern", "&Nova", 200)).found());
		for (String q : queries) {
			assertTrue(q.contains("&Nova"), q);
		}
	}

	private static final String STAMPS_ONLY = "[00:01.00]\\n[00:30.00]";

	@Test
	void anExactCopyOfOnlyTimeStampsDoesNotStopTheSearchForTimedWords() throws Exception {
		// LRCLIB's exact match has time stamps with no words, and the words only as plain text: the song showed those
		// spread evenly over it (or "instrumental" without them), and the search, which has a copy with timed words, was never made
		getCode = 200;
		getBody = "{\"trackName\":\"A Made-Up Song\",\"duration\":200,\"syncedLyrics\":\"" + STAMPS_ONLY
				+ "\",\"plainLyrics\":\"Plain made-up words\",\"instrumental\":false}";
		searchBody = HIT;
		assertEquals("[00:01.00]A made-up line", client.find(TRACK).synced());
		// With nothing better found, that copy still stands: its plain words are shown
		searchBody = "[]";
		LrclibClient.Result alone = client.find(TRACK);
		assertEquals("Plain made-up words", LyricsService.parse(alone, 200_000).lines().get(0).text());
		// and a copy of only stamps, with no plain words either, is still "instrumental", as before
		getBody = "{\"trackName\":\"A Made-Up Song\",\"duration\":200,\"syncedLyrics\":\"" + STAMPS_ONLY + "\",\"instrumental\":false}";
		assertTrue(LyricsService.parse(client.find(TRACK), 200_000).instrumental());
	}

	@Test
	void aSearchCopyOfOnlyTimeStampsDoesNotBeatTheExactCopysPlainWords() throws Exception {
		// The exact match has the words as plain text; the search only an upload of stamps with no words. That upload won,
		// and the song showed as "instrumental" instead of its words
		getCode = 200;
		getBody = "{\"trackName\":\"A Made-Up Song\",\"duration\":200,\"plainLyrics\":\"Plain made-up words\",\"instrumental\":false}";
		LrclibClient.Result r = findWith(TRACK, hit("A Made-Up Song", BAND, 200, STAMPS_ONLY));
		assertEquals("Plain made-up words", r.plain());
		assertFalse(LyricsService.parse(r, 200_000).instrumental());
	}

	/** The start of an LRCLIB copy uploaded from a NetEase file, as LRCLIB has them (escaped for JSON). */
	private static final String NETEASE_CREDITS = "[00:00.00] 作词 : Somebody\\n[00:00.21] 作曲 : Somebody\\n[00:00.42] 编曲 : Somebody\\n"
			+ "[00:00.64] 制作人 : Somebody\\n";
	private static final String PLAIN_CREDITS = " 作词 : Somebody\\n 作曲 : Somebody\\n 编曲 : Somebody\\n";

	@Test
	void neteaseCreditLinesAtTheStartOfAnLrclibCopyAreNotSung() throws Exception {
		// Copies uploaded to LRCLIB from a NetEase file start with NetEase's credit lines: the sky showed "作词 : Somebody" and
		// the rest at the song's start as if they were sung. A line with a colon after the first lyric stays.
		getCode = 200;
		getBody = "{\"trackName\":\"A Made-Up Song\",\"duration\":200,\"syncedLyrics\":\"" + NETEASE_CREDITS
				+ "[00:12.00]A made-up first line\\n[00:16.00]作曲：a made-up sung line\",\"plainLyrics\":\"" + PLAIN_CREDITS
				+ "A made-up first line\\n作曲：a made-up sung line\",\"instrumental\":false}";
		LrclibClient.Result exact = client.find(TRACK);
		assertEquals("[00:12.00]A made-up first line\n[00:16.00]作曲：a made-up sung line", exact.synced());
		assertEquals("A made-up first line\n作曲：a made-up sung line", exact.plain());
		assertEquals("A made-up first line", LyricsService.parse(exact, 200_000).lines().get(0).text());
		// The same for a copy the search finds
		getCode = 404;
		LrclibClient.Result found = findWith(TRACK, hit("A Made-Up Song", BAND, 200, NETEASE_CREDITS + "[00:12.00]A made-up first line"));
		assertEquals("[00:12.00]A made-up first line", found.synced());
	}

	@Test
	void aFirstLyricLineWithAColonIsKept() throws Exception {
		// Only NetEase's own credit labels go, and only before the first lyric: sung lines with a colon stay, in any language
		for (String first : List.of("他说：我爱你", "男：A made-up duet line", "Music: a made-up line", "Lyrics: a made-up line",
				"Chorus: a made-up line", "作词的人：a made-up line")) {
			getCode = 200;
			getBody = "{\"trackName\":\"A Made-Up Song\",\"duration\":200,\"syncedLyrics\":\"[00:05.00]" + first
					+ "\\n[00:09.00]A made-up line\",\"instrumental\":false}";
			assertEquals("[00:05.00]" + first + "\n[00:09.00]A made-up line", client.find(TRACK).synced(), first);
		}
	}

	@Test
	void aCopyWithALineOfThousandsOfTimeStampsIsStillRead() throws Exception {
		// The credit check reads every copy's first lines: one of a few thousand "[…]" groups must not run it out of stack
		getCode = 200;
		getBody = "{\"trackName\":\"A Made-Up Song\",\"duration\":200,\"syncedLyrics\":\"" + "[00:00.00]".repeat(50_000)
				+ "\\n[00:01.00]A made-up line\",\"instrumental\":false}";
		assertTrue(client.find(TRACK).found());
	}

	@Test
	void aCopyOfOnlyCreditLinesIsNoLyrics() throws Exception {
		getCode = 200;
		getBody = "{\"trackName\":\"A Made-Up Song\",\"duration\":200,\"syncedLyrics\":\"" + NETEASE_CREDITS + "\",\"instrumental\":false}";
		assertFalse(client.find(TRACK).found());
	}

	@Test
	void creditLinesAfterAByteOrderMarkOrAnUnseenSpaceAreNotSungEither() throws Exception {
		// A copy saved with a byte order mark (Notepad's UTF-8), or with a no-break or zero-width space before a stamp, still
		// reads as timed lyrics (the parser looks past them), so its NetEase credits at the start showed as sung there
		for (String before : List.of("\\uFEFF", "\\u00A0", "\\u200B")) {
			getCode = 200;
			getBody = "{\"trackName\":\"A Made-Up Song\",\"duration\":200,\"syncedLyrics\":\"" + before + NETEASE_CREDITS.replace("\\n[", "\\n" + before + "[")
					+ "[00:12.00]A made-up first line\",\"plainLyrics\":\"" + before + "作词 : Somebody\\nA made-up first line\",\"instrumental\":false}";
			LrclibClient.Result r = client.find(TRACK);
			assertEquals("A made-up first line", LyricsService.parse(r, 200_000).lines().get(0).text(), before);
			assertEquals("A made-up first line", r.plain(), before);
		}
	}
	@Test
	void spotifysAlbumVersionOrAcousticTagStillFindsTheSong() throws Exception {
		// Spotify's "Song - Album Version" is "Song" on LRCLIB, its "Song - Acoustic" is "Song (Acoustic)": neither was taken
		assertEquals("[00:01.00]right", findWith(song("Paper Lanterns - Album Version", BAND, 200),
				hit("Paper Lanterns", BAND, 200, "[00:01.00]right")).synced());
		assertEquals("[00:01.00]right", findWith(song("Paper Lanterns - Acoustic", BAND, 200),
				hit("Paper Lanterns", BAND, 230, "[00:01.00]studio"), hit("Paper Lanterns (Acoustic)", BAND, 200, "[00:01.00]right")).synced());
	}

	@Test
	void aSpedUpVersionDoesNotGetTheSongsTimedLyrics() throws Exception {
		// A sped-up upload 16 s shorter than the song: within the 20 s a copy may be off, so the song's own timed lines were
		// shown over it, further behind the music with every line
		Track fast = song("Paper Lanterns (Sped Up)", BAND, 104);
		assertFalse(findWith(fast, hit("Paper Lanterns", BAND, 120, "[00:01.00]too slow")).found());
		assertEquals("[00:01.00]right", findWith(fast, hit("Paper Lanterns", BAND, 120, "[00:01.00]too slow"),
				hit("Paper Lanterns (Sped Up)", BAND, 104, "[00:01.00]right")).synced());
		// and the song itself never gets the sped-up copy
		assertFalse(findWith(song("Paper Lanterns", BAND, 120), hit("Paper Lanterns (Sped Up)", BAND, 104, "[00:01.00]too fast")).found());
	}

	@Test
	void anArtistListJoinedWithSemicolonsIsAlsoSearchedByItsFirstArtist() throws Exception {
		// A file tagged "Made Up Band; Guest Singer", as many taggers join several artists. Like LRCLIB, a search naming that whole
		// list finds nothing, and the list was never cut to its first artist, so the song had no lyrics
		searchByQuery = q -> q.contains("Guest") ? "[]" : "[" + hit("A Made-Up Song", BAND, 200, "[00:01.00]right") + "]";
		assertEquals("[00:01.00]right", client.find(song("A Made-Up Song", BAND + "; Guest Singer", 200)).synced());
	}

	@Test
	void aPlainCopyOfAnotherEditIsStillShown() throws Exception {
		// LRCLIB has only the words, untimed, of the album version, 15 s longer than the edit playing: a timed copy that far off
		// was taken, but the untimed words (which have no timing to be off) were refused, and the song had no lyrics
		String plain = "{\"trackName\":\"A Made-Up Song\",\"artistName\":\"" + BAND
				+ "\",\"duration\":215,\"plainLyrics\":\"Plain made-up words\",\"instrumental\":false}";
		assertEquals("Plain made-up words", findWith(TRACK, plain).plain());
		assertEquals("Plain made-up words", findWith(TRACK, plain.replace("215", "185")).plain());
		// a closer copy still wins, and past 20 s it is another recording, as for a timed copy
		String close = "{\"trackName\":\"A Made-Up Song\",\"artistName\":\"" + BAND
				+ "\",\"duration\":202,\"plainLyrics\":\"Closer made-up words\",\"instrumental\":false}";
		assertEquals("Closer made-up words", findWith(TRACK, plain, close).plain());
		assertFalse(findWith(TRACK, plain.replace("215", "221")).found());
		// an instrumental mark still has to be close: it would keep the backup site from being asked
		String inst = "{\"trackName\":\"A Made-Up Song\",\"artistName\":\"" + BAND + "\",\"duration\":210,\"instrumental\":true}";
		assertFalse(findWith(TRACK, inst).found());
	}

	@Test
	void aPlainCopyOfAnotherEditDoesNotStopTheNextSearches() throws Exception {
		// The search by the whole credit finds only the album version's untimed words, 15 s off; the search by the first artist
		// has this edit's timed words. The far untimed words ended the lookup, and the song showed with no timing
		Track duet = song("A Made-Up Song", BAND + ", Guest Singer", 200);
		String plain = "{\"trackName\":\"A Made-Up Song\",\"artistName\":\"" + BAND
				+ ", Guest Singer\",\"duration\":215,\"plainLyrics\":\"Plain made-up words\",\"instrumental\":false}";
		String timed = hit("A Made-Up Song", BAND, 200, "[00:01.00]timed");
		searchByQuery = q -> q.contains("Guest") ? "[" + plain + "]" : "[" + timed + "]";
		assertEquals("[00:01.00]timed", client.find(duet).synced());
		// nor the search without the version tag
		String remaster = plain.replace("A Made-Up Song", "A Made-Up Song (2011 Remaster)");
		searchByQuery = q -> q.contains("Remaster") ? "[" + remaster + "]" : "[" + timed + "]";
		assertEquals("[00:01.00]timed", client.find(song("A Made-Up Song (2011 Remaster)", BAND, 200)).synced());
		// with no closer copy anywhere, the far untimed words still show
		searchByQuery = q -> "[" + plain + "]";
		assertEquals("Plain made-up words", client.find(duet).plain());
	}

	@Test
	void anInstrumentalNamedAfterADashGetsItsInstrumentalCopyNotTheSungOne() throws Exception {
		// Spotify's "Song - Acoustic Instrumental": searched as "Song", it got the sung song's lyrics; "Song - Instrumental"
		// didn't take LRCLIB's "Song (Instrumental)"
		String inst = "{\"trackName\":\"Paper Lanterns (Instrumental)\",\"artistName\":\"" + BAND + "\",\"duration\":200,\"instrumental\":true}";
		assertFalse(findWith(song("Paper Lanterns - Acoustic Instrumental", BAND, 200), hit("Paper Lanterns", BAND, 200, "[00:01.00]sung")).found());
		LrclibClient.Result r = findWith(song("Paper Lanterns - Instrumental", BAND, 200), hit("Paper Lanterns", BAND, 200, "[00:01.00]sung"), inst);
		assertTrue(r.instrumental());
		assertEquals(null, r.synced());
	}


	/** One search hit or exact answer as the site writes it; a null part is left out. */
	private static String hit(String name, Object duration, String synced, String plain, boolean instrumental) {
		return "{\"trackName\":\"" + name + "\",\"artistName\":\"Made Up Band\""
				+ (duration == null ? "" : ",\"duration\":" + duration)
				+ (synced == null ? "" : ",\"syncedLyrics\":\"" + synced + "\"")
				+ (plain == null ? "" : ",\"plainLyrics\":\"" + plain + "\"")
				+ ",\"instrumental\":" + instrumental + "}";
	}

	private static Track song(long lengthMs) {
		return new Track("A Made-Up Song", "Made Up Band", "Made Up Album", lengthMs, "", "spotify");
	}

	@Test
	void theExactLookupRoundsTheLengthAndSendsTheAlbum() throws Exception {
		getCode = 200;
		getBody = hit("A Made-Up Song", 201, "[00:01.00]line", null, false);
		client.find(song(200_600));
		String q = queries.get(0);
		assertTrue(q.contains("duration=201"), q);
		assertTrue(q.contains("album_name=Made Up Album"), q);
	}

	@Test
	void aTitleInAnotherAlphabetReachesTheSiteIntact() throws Exception {
		getCode = 200;
		getBody = hit("夜に駆ける", 200, "[00:01.00]line", null, false);
		client.find(new Track("夜に駆ける", "Made Up Band", "", 200_000, "", "spotify"));
		assertTrue(queries.get(0).contains("track_name=夜に駆ける"), queries.get(0));
	}

	@Test
	void anInstrumentalExactHitEndsTheLookup() throws Exception {
		getCode = 200;
		getBody = hit("A Made-Up Song", 200, null, null, true);
		assertTrue(client.find(TRACK).instrumental());
		assertEquals(List.of("/api/get"), asked, "nothing is searched once the site says it is instrumental");
	}

	@Test
	void aWeakExactHitSavesTheSearchWithoutTheVersionTag() throws Exception {
		getCode = 200;
		getBody = hit("A Made-Up Song", 200, null, "just words", false);
		LrclibClient.Result r = client.find(new Track("A Made-Up Song (2011 Remaster)", "Made Up Band", "Made Up Album", 200_000, "", "spotify"));
		assertEquals("just words", r.plain());
		assertEquals(2, asked.stream().filter(a -> a.endsWith("/search")).count(), "the two usual searches, no third one without the tag");
	}

	@Test
	void aSearchHitWithTheSameAsAWeakExactHitDoesNotReplaceIt() throws Exception {
		getCode = 200;
		getBody = hit("A Made-Up Song", 200, null, "exact words", false);
		searchBody = "[" + hit("A Made-Up Song", 200, null, "searched words", false) + "]";
		assertEquals("exact words", client.find(TRACK).plain());
	}

	@Test
	void aCopyExactlyAtTheLengthLimitBeatsOneWithNoLength() throws Exception {
		searchBody = "[" + hit("A Made-Up Song", 204.0, "[00:01.00]at the limit", null, false) + ","
				+ hit("A Made-Up Song", null, "[00:01.00]no length", null, false) + "]";
		assertEquals("[00:01.00]at the limit", client.find(TRACK).synced());
	}

	@Test
	void theCloserLengthWinsWhateverTheOrder() throws Exception {
		searchBody = "[" + hit("A Made-Up Song", 203.0, "[00:01.00]three off", null, false) + ","
				+ hit("A Made-Up Song", 201.0, "[00:01.00]one off", null, false) + "]";
		assertEquals("[00:01.00]one off", client.find(TRACK).synced());
	}

	@Test
	void anExactTitleNeverOutweighsACloserLength() throws Exception {
		searchBody = "[" + hit("A Made-Up Song (2011 Remaster)", 200.0, "[00:01.00]closer", null, false) + ","
				+ hit("A Made-Up Song", 199.2, "[00:01.00]exact title", null, false) + "]";
		assertEquals("[00:01.00]closer", client.find(TRACK).synced());
	}

	@Test
	void twoCopiesThatScoreAlikeKeepTheFirstOne() throws Exception {
		searchBody = "[" + hit("A Made-Up Song", 200, "[00:01.00]first", null, false) + ","
				+ hit("A Made-Up Song", 200, "[00:01.00]second", null, false) + "]";
		assertEquals("[00:01.00]first", client.find(TRACK).synced());
	}

	@Test
	void untimedWordsTenSecondsOffAreTakenWithoutMoreSearches() throws Exception {
		searchBody = "[" + hit("A Made-Up Song", 210, null, "ten off", false) + "]";
		assertEquals("ten off", client.find(TRACK).plain());
		assertEquals(1, asked.stream().filter(a -> a.endsWith("/search")).count());
	}

	@Test
	void theFirstUntimedCopyOverTenSecondsOffIsTheOneKept() throws Exception {
		searchByQuery = q -> q.contains("feat.") ? "[" + hit("A Made-Up Song", 212, null, "first far copy", false) + "]"
				: q.contains("artist_name=") ? "[" + hit("A Made-Up Song", 214, null, "second far copy", false) + "]" : "[]";
		assertEquals("first far copy", client.find(new Track("A Made-Up Song", "Made Up Band feat. Someone", "", 200_000, "", "spotify")).plain());
	}

	@Test
	void aCopyExactlyTwentySecondsOffIsStillTheSongsWords() throws Exception {
		searchBody = "[" + hit("A Made-Up Song", 220, null, "twenty off", false) + "]";
		assertEquals("twenty off", client.find(TRACK).plain());
	}

	@Test
	void aCopyWithNoLengthAtAllIsStillUsed() throws Exception {
		searchBody = "[{\"trackName\":\"A Made-Up Song\",\"artistName\":\"Made Up Band\",\"duration\":null,\"syncedLyrics\":\"[00:01.00]line\"}]";
		assertTrue(client.find(TRACK).found());
	}

	@Test
	void aSongWithNoArtistAndNoLengthTakesACopyWithNoLength() throws Exception {
		searchBody = "[{\"trackName\":\"A Made-Up Song\",\"artistName\":\"Made Up Band\",\"syncedLyrics\":\"[00:01.00]line\"}]";
		assertTrue(client.find(new Track("A Made-Up Song", "", "", 0, "", "spotify")).found());
	}

	@Test
	void aSongWithNoArtistIsStillSearchedByTitle() throws Exception {
		searchBody = "[" + hit("A Made-Up Song", 200, "[00:01.00]line", null, false) + "]";
		assertTrue(client.find(new Track("A Made-Up Song", "", "", 200_000, "", "spotify")).found());
		assertEquals(List.of("/api/search"), asked);
	}

	@Test
	void anInstrumentalMarkFourAndAHalfSecondsOffIsAnotherRecording() throws Exception {
		searchBody = "[" + hit("A Made-Up Song", 204.5, null, null, true) + "]";
		assertFalse(client.find(TRACK).found());
	}

	@Test
	void theLengthIsNotCutToWholeSecondsBeforeItIsCompared() throws Exception {
		// 200.9 s against 204.5 s is 3.6 s apart; cut to 200 s it would look 4.5 s apart
		searchBody = "[" + hit("A Made-Up Song", 204.5, null, null, true) + "]";
		assertTrue(client.find(song(200_900)).instrumental());
	}

	@Test
	void aShorterArtistNameStillMatchesInTheFreeTextSearch() throws Exception {
		searchByQuery = q -> q.startsWith("q=") ? "[" + hit("A Made-Up Song", 200, "[00:01.00]line", null, false).replace("Made Up Band", "Made Up") + "]" : "[]";
		assertTrue(client.find(TRACK).found());
	}

	@Test
	void creditsAloneAreNotLyrics() throws Exception {
		getCode = 200;
		getBody = hit("A Made-Up Song", 200, null, "作词 : 某人\\n作曲 : 某人", false);
		assertFalse(client.find(TRACK).found());
	}

	@Test
	void blankRomajiIsNoRomaji() {
		assertNull(new LrclibClient.Result("[00:01.00]x", null, false).withRomaji("  \n").romaji());
		assertEquals("[00:01.00]y", new LrclibClient.Result("[00:01.00]x", null, false).withRomaji("[00:01.00]y").romaji());
	}

	@Test
	void retryAfterAtTheEdges() {
		java.time.Instant now = java.time.Instant.parse("2026-10-21T07:27:00Z");
		assertEquals(86_400_000, LrclibClient.retryAfterMs("86400", now));
		assertEquals(-1, LrclibClient.retryAfterMs("86401", now));
		assertEquals(-1, LrclibClient.retryAfterMs("Wed, 21 Oct 2026 07:27:00 GMT", now), "a date that is now has nothing left to wait");
		assertEquals(1000, LrclibClient.retryAfterMs("Wed, 21 Oct 2026 07:27:01 GMT", now));
	}


	@Test
	void aTitleThatIsOnlyAVersionTagIsNotSearchedWithoutIt() throws Exception {
		getCode = 404;
		searchBody = "[]";
		client.find(new Track("(2011 Remaster)", "Made Up Band", "Made Up Album", 200_000, "", "spotify"));
		assertEquals(2, asked.stream().filter(a -> a.endsWith("/search")).count(), "the two usual searches only");
	}

	// LRCLIB's word times ("hasWordSync" and "lyricsfile")

	/** A copy with word times: {@code file} is its lyricsfile, {@code synced} its synced lyrics as LRCLIB makes them from it. */
	private static String wordTimed(String synced, String file) {
		com.google.gson.JsonObject o = com.google.gson.JsonParser.parseString(hit("A Made-Up Song", 200, "x", "plain words", false)).getAsJsonObject();
		o.addProperty("syncedLyrics", synced);
		o.addProperty("hasWordSync", true);
		o.addProperty("lyricsfile", file);
		return o.toString();
	}

	private static final String LANTERN = "[00:08.00]Hold the lantern high\n[00:12.00]Over the quiet hill\n[00:16.00]";

	@Test
	void wordTimesComeWithTheExactHit() throws Exception {
		getCode = 200;
		getBody = wordTimed(LANTERN, LyricsfileTest.SERVER_STYLE);
		LrclibClient.Result r = client.find(TRACK);
		assertEquals("plain words", r.plain());
		Lyrics lyrics = LyricsService.parse(r, 200_000);
		assertEquals(List.of("Hold the lantern high", "Over the quiet hill", ""), lyrics.lines().stream().map(LyricLine::text).toList());
		assertEquals(List.of(8_000L, 12_000L, 16_000L), lyrics.lines().stream().map(LyricLine::timeMs).toList());
		assertTrue(lyrics.wordTimed(0) && lyrics.wordTimed(1), "timed by its words");
		// "the" is sung at 11 s: letter count would have been there after a second
		assertEquals(11_000, lyrics.sungAt(0, 5, 21));
		assertEquals(12_800, lyrics.sungAt(1, 15, 19));
	}

	@Test
	void wordTimesComeWithASearchHit() throws Exception {
		searchBody = "[" + wordTimed(LANTERN, LyricsfileTest.SERVER_STYLE) + "]";
		assertTrue(LyricsService.parse(client.find(TRACK), 200_000).wordTimed(0));
	}

	/** Whatever is odd about the word times, the synced lyrics are shown as they always were. */
	@Test
	void oddWordTimesLeaveTheSyncedLyricsAsTheyAre() throws Exception {
		getCode = 200;
		String good = LyricsfileTest.SERVER_STYLE;
		for (String odd : new String[] {good.replace("'1.0'", "'2.0'"), good.substring(0, 200), "not a file", "", good.replace("start_ms: ", "start_ms: 1")}) {
			getBody = wordTimed(LANTERN, odd);
			assertEquals(LANTERN, client.find(TRACK).synced(), odd);
		}
		// Not said to have word times, or something else than text
		getBody = wordTimed(LANTERN, good).replace("\"hasWordSync\":true", "\"hasWordSync\":false");
		assertEquals(LANTERN, client.find(TRACK).synced());
		getBody = wordTimed(LANTERN, "FILE").replace("\"FILE\"", "{\"lines\":[]}");
		assertEquals(LANTERN, client.find(TRACK).synced());
		getBody = wordTimed(LANTERN, "FILE").replace("\"FILE\"", "null");
		assertEquals(LANTERN, client.find(TRACK).synced());
	}

	/** An instrumental's file, or one of only word times: with no synced lyrics beside it there is nothing to check it against. */
	@Test
	void wordTimesWithoutSyncedLyricsAreNotUsed() throws Exception {
		getCode = 200;
		getBody = wordTimed("", LyricsfileTest.SERVER_STYLE);
		assertNull(client.find(TRACK).synced());
	}

	@Test
	void creditLinesTimedWordByWordAreNotSungEither() throws Exception {
		getCode = 200;
		String credits = "- start_ms: 0\n  words:\n  - text: '作词 '\n    start_ms: 0\n  - text: ': Somebody'\n    start_ms: 500\n";
		getBody = wordTimed("[00:00.00]作词 : Somebody\n" + LANTERN, LyricsfileTest.SERVER_STYLE.replace("lines:\n", "lines:\n" + credits));
		Lyrics lyrics = LyricsService.parse(client.find(TRACK), 200_000);
		assertEquals(List.of("Hold the lantern high", "Over the quiet hill", ""), lyrics.lines().stream().map(LyricLine::text).toList());
		assertTrue(lyrics.wordTimed(0));
	}

	/** The saved file is an ordinary one with word stamps in its LRC text: read back, the words keep their times. */
	@Test
	void wordTimesAreKeptInTheSavedFile(@org.junit.jupiter.api.io.TempDir java.nio.file.Path cache) throws Exception {
		getCode = 200;
		getBody = wordTimed(LANTERN, LyricsfileTest.SERVER_STYLE);
		LrclibClient.Result found = client.find(TRACK);
		java.nio.file.Path file = cache.resolve("song.json");
		LyricsService.writeCache(file, LyricsService.CacheEntry.of(found));
		LyricsService.CacheEntry saved = new com.google.gson.Gson().fromJson(java.nio.file.Files.readString(file), LyricsService.CacheEntry.class);
		Lyrics read = LyricsService.parse(saved.result(), 200_000);
		assertTrue(read.sameWords(LyricsService.parse(found, 200_000)));
		assertTrue(read.wordTimed(0));
	}

	@Test
	void romajiStillFindsItsLineByTime() throws Exception {
		getCode = 200;
		String lines = "- start_ms: 1007\n  words:\n  - text: 紙の\n    start_ms: 1007\n  - text: 舟\n    start_ms: 2000\n";
		getBody = wordTimed("[00:01.00]紙の舟", "version: '1.0'\nlines:\n" + lines);
		Lyrics lyrics = LyricsService.parse(client.find(TRACK).withRomaji("[00:01.00]kami no fune"), 200_000);
		assertEquals("kami no fune", lyrics.get(0).romaji());
		assertTrue(lyrics.wordTimed(0));
	}
}
