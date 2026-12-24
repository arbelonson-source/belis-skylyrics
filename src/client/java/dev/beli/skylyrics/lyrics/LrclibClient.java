package dev.beli.skylyrics.lyrics;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.StringJoiner;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import dev.beli.skylyrics.media.TitleCleaner;
import dev.beli.skylyrics.media.Track;

/**
 * Looks lyrics up on <a href="https://lrclib.net">LRCLIB</a>, a free, open lyrics database.
 * No account or API key needed. Blocking; call from a background thread.
 */
public final class LrclibClient implements LyricsSource {
	private static final String BASE = "https://lrclib.net/api";
	/** Durations closer than this count as the same recording. */
	private static final double DURATION_SLACK_S = 4;
	/** A record this much longer or shorter than the track is another recording; never used. */
	private static final double DURATION_MAX_S = 20;
	/** With no artist to check, only a hit this close in length counts as the same recording. */
	private static final double NO_ARTIST_SLACK_S = 3;

	/** What LRCLIB gave us, before parsing. */
	public record Result(@Nullable String synced, @Nullable String plain, boolean instrumental, boolean stopgap, boolean fromBackup,
			@Nullable String romaji) {
		public static final Result NOT_FOUND = new Result(null, null, false);

		public Result(@Nullable String synced, @Nullable String plain, boolean instrumental, boolean stopgap, boolean fromBackup) {
			this(synced, plain, instrumental, stopgap, fromBackup, null);
		}

		public Result(@Nullable String synced, @Nullable String plain, boolean instrumental) {
			this(synced, plain, instrumental, false, false);
		}

		public Result(@Nullable String synced, @Nullable String plain, boolean instrumental, boolean stopgap) {
			this(synced, plain, instrumental, stopgap, false);
		}

		/** Same lyrics, marked as the backup site's: asked about again later, in case the main site gains a better copy. */
		public Result asFromBackup() {
			return new Result(synced, plain, instrumental, stopgap, true, romaji);
		}

		/** Same lyrics, but only a stand-in used because the main source was down: don't keep it. */
		public Result asStopgap() {
			return new Result(synced, plain, instrumental, true, fromBackup, romaji);
		}

		/** Same lyrics with the site's timed romanisation (Latin letters, an LRC text) beside them, or none. */
		public Result withRomaji(@Nullable String romajiText) {
			return new Result(synced, plain, instrumental, stopgap, fromBackup, romajiText == null || romajiText.isBlank() ? null : romajiText);
		}

		/** Whether the synced text has any line (tags alone parse to nothing, and don't count). */
		public boolean hasSynced() {
			if (synced == null) {
				return false;
			}
			Lyrics parsed = LrcParser.parseSynced(synced);
			return !parsed.isEmpty() || parsed.instrumental();
		}

		/**
		 * Whether the synced text has timed words to show. Time stamps with no words ("[00:01.00]" lines only) are
		 * {@link #hasSynced} too, but show the plain words or "instrumental": a weak answer, like plain text.
		 */
		public boolean hasTimedLines() {
			return synced != null && !LrcParser.parseSynced(synced).isEmpty();
		}

		public boolean found() {
			return instrumental || hasSynced() || plain != null;
		}
	}

	/** LRCLIB answered with an HTTP error other than 404. */
	public static final class StatusException extends IOException {
		private final int status;
		private final long retryAfterMs;

		StatusException(int status) {
			this(status, -1);
		}

		/** @param retryAfterMs what the server's Retry-After header asked for, or -1 */
		StatusException(int status, long retryAfterMs) {
			super("LRCLIB answered " + status);
			this.status = status;
			this.retryAfterMs = retryAfterMs;
		}

		public int status() {
			return status;
		}

		/** How long the server asked us to wait, or -1 when it didn't say. */
		public long retryAfterMs() {
			return retryAfterMs;
		}
	}

	/** The most a reply may weigh, and take to arrive. */
	static final int MAX_REPLY = 2 * 1024 * 1024;
	private static final Duration BODY_TIMEOUT = Duration.ofSeconds(20);

	/** Built on first use: the SSL context and java.net.http classes cost tens of milliseconds at mod init. */
	private volatile @org.jspecify.annotations.Nullable HttpClient httpClient;

	private HttpClient http() {
		HttpClient c = httpClient;
		if (c == null) {
			synchronized (this) {
				c = httpClient;
				if (c == null) {
					httpClient = c = HttpClient.newBuilder()
						.connectTimeout(Duration.ofSeconds(6))
						.followRedirects(HttpClient.Redirect.NEVER) // followed by hand: see get()
						.build();
				}
			}
		}
		return c;
	}
	private final String userAgent;
	private final String base;

	public LrclibClient(String version) {
		this(version, BASE);
	}

	LrclibClient(String version, String base) {
		this.userAgent = "BelisSkyLyrics/" + version + " (https://github.com/arbelonson-source/belis-skylyrics)";
		this.base = base;
	}

	@Override
	public Result find(Track track) throws IOException, InterruptedException {
		return find(track, () -> true);
	}

	/**
	 * @param wanted asked before each request (the exact lookup, then each search): once Lyrics are off or the song changed,
	 *               no more searches go out, also before the stop (an interrupt) reaches this thread
	 */
	@Override
	public Result find(Track track, BooleanSupplier wanted) throws IOException, InterruptedException {
		String title = TitleCleaner.forSearch(track.title());
		String artist = track.artist();
		double seconds = track.lengthMs() / 1000.0;

		// An exact hit with no timed words (plain text only, or time stamps with no words): kept in case the search finds
		// a copy with timed words
		Result weakExact = null;
		// 1. Exact match (fast, uses LRCLIB's own matching)
		if (!artist.isEmpty() && seconds > 0) {
			Map<String, String> q = new LinkedHashMap<>();
			q.put("track_name", title);
			q.put("artist_name", artist);
			if (!track.album().isEmpty()) {
				q.put("album_name", track.album());
			}
			q.put("duration", Long.toString(Math.round(seconds)));
			JsonElement exact = null;
			try {
				exact = get("/get", q, wanted);
			} catch (StatusException busy) {
				// LRCLIB often answers 5xx on /get for songs it hasn't cached while /search works.
				// A quick 5xx reply (503 included: issue #1) means the site is reachable, so go on to search;
				// if the search is busy too, that answer is reported and the retry policy waits (the first
				// failing search ends the lookup). A 429 or other 4xx is reported without searching, as are
				// timeouts and no network.
				if (busy.status() < 500) {
					throw busy;
				}
			}
			if (exact != null && exact.isJsonObject()) {
				Result r = toResult(exact.getAsJsonObject());
				if (r.found()) {
					if (r.hasTimedLines() || r.instrumental()) {
						return r;
					}
					weakExact = r;
				}
			}
		}

		// With no artist, nothing but the title (and the length, when known) says which song this is (browser audio
		// is often like that), so then several artists sharing the title also count as no match
		boolean titleOnly = artist.isEmpty();
		String main = TitleCleaner.mainArtist(artist);
		// "Bob Dylan, The Band" may be two artists: a song listed under the first one alone is asked for last, and only as theirs.
		// Never when anything by the whole credit was found, even untimed: "Tyler, The Creator" is one, and another Tyler's timed
		// song must not replace his words, nor a busy site's answer to that last search lose them
		String first = TitleCleaner.beforeCommaThe(artist);
		Predicate<String> byMain = TitleCleaner.key(main).isEmpty() ? null : found -> TitleCleaner.artistMatches(main, found);
		Predicate<String> byFirst = found -> TitleCleaner.creditedFirst(first, found);

		// Untimed words of another edit, 10 to 20 s off: the first search that finds only those keeps them here, and the next
		// searches still run, as a later one can have this edit's own copy
		@Nullable Result[] far = {null};
		// 2. Search with title + artist, then title + main artist, then free text (which also checks the artist)
		Result best = searchBest(Map.of("track_name", title, "artist_name", artist), seconds, title, null, titleOnly, far, wanted);
		if (best == null && !artist.isEmpty() && !main.equals(artist)) {
			best = searchBest(Map.of("track_name", title, "artist_name", main), seconds, title, null, false, far, wanted);
		}
		if (best == null) {
			best = searchBest(Map.of("q", (title + " " + main).trim()), seconds, title, byMain, titleOnly, far, wanted);
		}
		if (best == null && weakExact == null && far[0] == null && !first.isEmpty()) {
			best = searchBest(Map.of("track_name", title, "artist_name", first), seconds, title, byFirst, false, far, wanted);
		}
		if (best == null && weakExact == null) {
			// "Song (2011 Remaster)" can find nothing although LRCLIB has "Song": ask once more without the version tag.
			// The result check still uses the full title, so the same length limit and version rules apply.
			String bare = TitleCleaner.withoutVersionBrackets(track.title());
			if (!bare.isBlank() && !bare.equals(title)) {
				best = searchBest(Map.of("track_name", bare, "artist_name", artist), seconds, title, null, titleOnly, far, wanted);
				if (best == null) {
					best = searchBest(Map.of("q", (bare + " " + main).trim()), seconds, title, byMain, titleOnly, far, wanted);
				}
				if (best == null && far[0] == null && !first.isEmpty()) {
					best = searchBest(Map.of("track_name", bare, "artist_name", first), seconds, title, byFirst, false, far, wanted);
				}
			}
		}
		if (best == null) {
			best = far[0];
		}
		// Against a weak exact hit, a search hit wins only when it shows more: timed words beat plain words, which beat
		// stamps with no words (shown as "instrumental"); the exact hit wins a tie
		if (best != null && (weakExact == null || shows(best, track.lengthMs()) > shows(weakExact, track.lengthMs()))) {
			return best;
		}
		return weakExact != null ? weakExact : Result.NOT_FOUND;
	}

	/** What an answer shows, as the search scores it: 2 timed words, 1 untimed words, 0 neither (instrumental). */
	private static int shows(Result r, long lengthMs) {
		Lyrics shown = LyricsService.parse(r, lengthMs);
		return shown.isEmpty() ? 0 : shown.synced() ? 2 : 1;
	}

	/** Added to a hit whose title matches exactly (version brackets aside) when the song's length is unknown. */
	private static final int EXACT_TITLE_BONUS = 5;

	/**
	 * @param title the wanted title: a result must be the same song
	 * @param byArtist when not null, the result's artist must pass it (the free-text tier, where nothing else ties the result
	 *                 to the artist, and the search for the name before a ", The")
	 * @param titleOnly no artist is known: several artists sharing the title means no match, and a known length
	 *                  must match closely
	 * @param far       where a best hit of untimed words 10 to 20 s off goes when it is empty, instead of being returned: it
	 *                  is shown only when no search finds a closer copy
	 */
	private @Nullable Result searchBest(Map<String, String> query, double seconds, String title, @Nullable Predicate<String> byArtist, boolean titleOnly,
			@Nullable Result[] far, BooleanSupplier wanted) throws IOException, InterruptedException {
		if (query.values().stream().allMatch(String::isBlank)) {
			return null;
		}
		JsonElement json = get("/search", query, wanted);
		if (json == null) {
			return null; // a 404: nothing found
		}
		if (!json.isJsonArray()) {
			// A list of hits is the only answer; an object (an error JSON, a proxy's page) is a failed try, not "no hits",
			// which would be saved as "No lyrics found" for days
			throw new IOException("LRCLIB sent a search reply that isn't a list");
		}
		JsonArray results = json.getAsJsonArray();
		JsonObject best = null;
		int bestScore = Integer.MIN_VALUE;
		java.util.Set<String> sameTitleArtists = new java.util.HashSet<>();
		for (JsonElement e : results) {
			if (!e.isJsonObject()) {
				continue;
			}
			JsonObject o = e.getAsJsonObject();
			if (!TitleCleaner.sameSong(title, string(o, "trackName"))) {
				continue;
			}
			if (byArtist != null && !byArtist.test(string(o, "artistName"))) {
				continue;
			}
			int score = 0;
			boolean lengthScored = false;
			// Scored by what would be shown: a synced copy of only time stamps, only tags or words without times is no
			// synced lyrics, and must not beat a copy that has them
			Lyrics shown = LyricsService.parse(toResult(o), Math.round(seconds * 1000));
			if (shown.synced() && !shown.isEmpty()) {
				score += 100;
			} else if (!shown.isEmpty()) {
				score += 20;
			} else if (!shown.instrumental()) {
				continue;
			}
			Double duration = duration(o);
			if (seconds > 0 && duration == null && o.has("duration") && !o.get("duration").isJsonNull()) {
				continue; // a length that isn't a number: skip this hit, the others still count
			}
			if (titleOnly && seconds > 0 && duration == null) {
				continue; // nothing to tell this hit from another artist's song of the same name
			}
			if (seconds > 0 && duration != null) {
				lengthScored = true;
				double diff = Math.abs(duration - seconds);
				if (diff > DURATION_MAX_S || titleOnly && diff > NO_ARTIST_SLACK_S) {
					continue; // showing another recording's timing is worse than none
				}
				if (shown.isEmpty() && diff > DURATION_SLACK_S) {
					continue; // an instrumental mark from another recording: it would keep the backup site from being asked
				}
				if (diff <= DURATION_SLACK_S) {
					score += 60 - (int) (diff * 5);
				} else {
					score -= (int) Math.min(200, diff * 2); // probably a different version (live, remix…)
				}
			}
			// With no length to compare, every synced hit scores the same: an exact title beats "Song (Live)". Small
			// enough to never outweigh synced over plain (100 vs 20); never added when the length scoring ran (its
			// steps are 5 per second off).
			if (!lengthScored && TitleCleaner.key(TitleCleaner.forSearch(string(o, "trackName"))).equals(TitleCleaner.key(TitleCleaner.forSearch(title)))) {
				score += EXACT_TITLE_BONUS;
			}
			if (titleOnly) {
				sameTitleArtists.add(TitleCleaner.key(string(o, "artistName")));
			}
			if (score > bestScore) {
				bestScore = score;
				best = o;
			}
		}
		// A copy more than DURATION_MAX_S off was skipped above
		if (best == null) {
			return null;
		}
		// Songs by different artists share this title and nothing tells them apart: better no lyrics than another
		// song's (several uploads of the same artist's song are fine)
		if (titleOnly && sameTitleArtists.size() > 1) {
			return null;
		}
		// Only another edit's untimed words, 10 to 20 s off (the one way to score below 0): still the song's words, but a later
		// search may find this edit's own copy, timed
		if (bestScore < 0) {
			if (far[0] == null) {
				far[0] = toResult(best);
			}
			return null;
		}
		return toResult(best);
	}

	/** The hit's length in seconds, or null when it has none or it isn't a number. */
	private static @Nullable Double duration(JsonObject o) {
		if (!hasText(o, "duration")) {
			return null;
		}
		try {
			double d = o.get("duration").getAsDouble();
			return Double.isFinite(d) ? d : null; // "NaN" or "Infinity" would slip past every length check
		} catch (NumberFormatException e) {
			return null;
		}
	}

	static Result toResult(JsonObject o) {
		return new Result(syncedText(o), lyricsText(o, "plainLyrics"), bool(o, "instrumental"));
	}

	/** A copy's synced text, with a time for each word put in when the copy has them ("hasWordSync", see {@link Lyricsfile}). */
	private static @Nullable String syncedText(JsonObject o) {
		String synced = lyricsText(o, "syncedLyrics");
		return synced != null && bool(o, "hasWordSync") && hasText(o, "lyricsfile") ? Lyricsfile.withWordTimes(synced, o.get("lyricsfile").getAsString()) : synced;
	}

	/** A copy's synced or plain text, as {@link #withoutCredits} leaves it. */
	private static @Nullable String lyricsText(JsonObject o, String key) {
		return hasText(o, key) ? withoutCredits(o.get(key).getAsString()) : null;
	}

	/**
	 * Lyrics text without the credit lines a copy uploaded from a NetEase file starts with ("[00:00.00] 作词 : …"), which
	 * would show as sung; null when it is null, blank, or nothing but such credits. Also for copies saved before.
	 */
	static @Nullable String withoutCredits(@Nullable String text) {
		if (text == null) {
			return null;
		}
		String rest = NeteaseClient.withoutLeadingCredits(text);
		return rest.isBlank() ? null : rest;
	}

	private static boolean hasText(JsonObject o, String key) {
		return o.has(key) && o.get(key).isJsonPrimitive() && !o.get(key).getAsString().isBlank();
	}

	private static String string(JsonObject o, String key) {
		return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
	}

	private static boolean bool(JsonObject o, String key) {
		return o.has(key) && o.get(key).isJsonPrimitive() && o.get(key).getAsBoolean();
	}

	private @Nullable JsonElement get(String path, Map<String, String> query, BooleanSupplier wanted) throws IOException, InterruptedException {
		LyricsSource.stopUnlessWanted(wanted);
		StringJoiner qs = new StringJoiner("&");
		query.forEach((k, v) -> {
			if (!v.isBlank()) {
				qs.add(k + "=" + URLEncoder.encode(v, StandardCharsets.UTF_8));
			}
		});
		HttpRequest request = HttpRequest.newBuilder(URI.create(base + path + "?" + qs))
				.timeout(Duration.ofSeconds(10))
				.header("User-Agent", userAgent)
				.header("Accept", "application/json")
				.GET()
				.build();
		// Redirects are followed by hand, like the covers': LRCLIB is on the internet, so one must not lead into the player's own
		// network (a router's or a printer's page)
		HttpResponse<java.io.InputStream> response = dev.beli.skylyrics.util.Net.getFromSite(http(), request);
		String body;
		try (java.io.InputStream in = response.body()) {
			if (response.statusCode() == 404) {
				return null;
			}
			if (response.statusCode() / 100 != 2) {
				throw new StatusException(response.statusCode(), retryAfterMs(response.headers().firstValue("Retry-After").orElse(null)));
			}
			// Too big or too slow counts as a failed try, like a dropped connection
			dev.beli.skylyrics.util.Net.closeAfter(in, BODY_TIMEOUT);
			body = dev.beli.skylyrics.util.Net.readText(in, MAX_REPLY);
		}
		// A proxy or login page can answer 200 with nothing, or a bare word: that is a failed try, not "no lyrics"
		if (body.isBlank()) {
			throw new IOException("LRCLIB sent an empty reply");
		}
		JsonElement json;
		try {
			json = JsonParser.parseString(body);
		} catch (com.google.gson.JsonParseException e) {
			throw new IOException("LRCLIB sent a reply that isn't JSON", e);
		}
		if (!json.isJsonObject() && !json.isJsonArray()) {
			throw new IOException("LRCLIB sent a reply that isn't lyrics data");
		}
		return json;
	}

	/** A Retry-After header (seconds, or an HTTP date) as milliseconds from now, or -1 when missing, past or odd. */
	public static long retryAfterMs(@Nullable String header) {
		return retryAfterMs(header, java.time.Instant.now());
	}

	static long retryAfterMs(@Nullable String header, java.time.Instant now) {
		if (header == null) {
			return -1;
		}
		String text = header.strip();
		try {
			long seconds = Long.parseLong(text);
			return seconds < 0 || seconds > 86_400 ? -1 : seconds * 1000;
		} catch (NumberFormatException e) {
			// maybe a date: "Wed, 21 Oct 2026 07:28:00 GMT"
		}
		try {
			long ms = java.time.Duration.between(now,
					java.time.ZonedDateTime.parse(text, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant()).toMillis();
			return ms <= 0 || ms > 86_400_000L ? -1 : ms;
		} catch (java.time.format.DateTimeParseException | ArithmeticException e) {
			return -1;
		}
	}
}
