package dev.beli.skylyrics.lyrics;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import dev.beli.skylyrics.media.TitleCleaner;
import dev.beli.skylyrics.media.Track;

/**
 * A dev-only measurement, skipped by the normal build: sends the songs of {@code found-rate/songs.csv} through the real
 * lyrics clients (asking the real sites) and writes what was found to {@code build/found-rate/}. Run it with
 * {@code SKYLYRICS_FOUND_RATE=1 ./gradlew :1.21.11:test --tests '*FoundRateRunner' --rerun}.
 *
 * <p>The clients talk to a small proxy in this JVM, which asks each site at most once a second, stops a site for good on a
 * 429, keeps every answer on disk (so a second run asks only what changed) and shows which record each answer came from.
 */
@EnabledIfEnvironmentVariable(named = "SKYLYRICS_FOUND_RATE", matches = "1")
class FoundRateRunner {
	private static final Path OUT = Path.of("build/found-rate");
	private static final Path CACHE = OUT.resolve("cache");
	/** The most requests one run sends to the two sites together. */
	private static final int BUDGET = 900;

	private record Reply(int status, String body) { }

	private record Seen(String path, String query, Reply reply) { }

	private final HttpClient upstream = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
	private final Map<String, Long> lastAsked = new HashMap<>();
	private final Map<String, Integer> sent = new HashMap<>();
	private final Set<String> stopped = new LinkedHashSet<>();
	private final List<String> troubles = new ArrayList<>();
	/** The replies given to the clients for the song being looked up. */
	private final List<Seen> seen = new ArrayList<>();

	private synchronized Reply fetch(String site, String pathAndQuery, String userAgent) throws Exception {
		String url = (site.equals("lrclib") ? "https://lrclib.net" : "https://music.163.com") + pathAndQuery;
		// the clients' search parameters come from Map.of, in another order on every run: sorted, so the answer is found again
		Path file = CACHE.resolve(HexFormatHolder.sha(String.join("&", java.util.Arrays.stream(url.split("[?&]")).sorted().toList())));
		if (Files.exists(file)) {
			String[] saved = Files.readString(file).split("\n", 2);
			return new Reply(Integer.parseInt(saved[0]), saved.length > 1 ? saved[1] : "");
		}
		if (stopped.contains(site)) {
			return new Reply(429, "");
		}
		if (sent.values().stream().mapToInt(Integer::intValue).sum() >= BUDGET) {
			troubles.add("budget of " + BUDGET + " requests used up");
			stopped.add("lrclib");
			stopped.add("netease");
			return new Reply(429, "");
		}
		long wait = lastAsked.getOrDefault(site, 0L) + 1_050 - System.currentTimeMillis();
		if (wait > 0) {
			Thread.sleep(wait);
		}
		sent.merge(site, 1, Integer::sum);
		Reply reply;
		long start = System.currentTimeMillis();
		try {
			HttpResponse<String> r = upstream.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15))
					.header("User-Agent", userAgent).header("Accept", "application/json").GET().build(), HttpResponse.BodyHandlers.ofString());
			reply = new Reply(r.statusCode(), r.body());
		} catch (IOException e) {
			troubles.add(site + " " + e.getClass().getSimpleName() + " after " + (System.currentTimeMillis() - start) + " ms: " + pathAndQuery);
			reply = new Reply(599, "");
		} finally {
			lastAsked.put(site, System.currentTimeMillis());
		}
		long took = System.currentTimeMillis() - start;
		if (took > 9_000) {
			troubles.add(site + " slow, " + took + " ms: " + pathAndQuery);
		}
		boolean refused = site.equals("netease") && reply.status == 200 && !reply.body.startsWith("{\"result\"")
				&& (reply.body.contains("\"code\":405") || reply.body.contains("\"code\":-460") || reply.body.contains("\"code\":-462"));
		if (reply.status == 429 || refused) {
			stopped.add(site);
			troubles.add(site + " pushed back (" + reply.status + "), stopped: " + reply.body.substring(0, Math.min(120, reply.body.length())));
		} else if (reply.status == 200 || reply.status == 404) {
			Files.writeString(file, reply.status + "\n" + reply.body);
		} else if (reply.status != 599) {
			troubles.add(site + " answered " + reply.status + ": " + pathAndQuery);
		}
		return reply;
	}

	private static final class HexFormatHolder {
		static String sha(String s) throws Exception {
			return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(s.getBytes(StandardCharsets.UTF_8)));
		}
	}

	private void handle(HttpExchange exchange) throws IOException {
		try (exchange) {
			String raw = exchange.getRequestURI().getRawPath();
			int cut = raw.indexOf('/', 1);
			String site = raw.substring(1, cut);
			String path = raw.substring(cut);
			String query = exchange.getRequestURI().getRawQuery();
			Reply reply = fetch(site, path + (query == null ? "" : "?" + query), exchange.getRequestHeaders().getFirst("User-Agent"));
			synchronized (seen) {
				seen.add(new Seen(path, query == null ? "" : URLDecoder.decode(query, StandardCharsets.UTF_8), reply));
			}
			byte[] body = reply.body.getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(reply.status, body.length == 0 ? -1 : body.length);
			exchange.getResponseBody().write(body);
		} catch (Exception e) {
			throw new IOException(e);
		}
	}

	private record Song(int line, String lang, String player, String title, String artist, int seconds) { }

	private static List<Song> songs() throws IOException {
		List<Song> songs = new ArrayList<>();
		List<String> lines = Files.readAllLines(Path.of("src/test/resources/found-rate/songs.csv"));
		for (int i = 1; i < lines.size(); i++) {
			List<String> f = new ArrayList<>();
			StringBuilder field = new StringBuilder();
			boolean quoted = false;
			for (char c : lines.get(i).toCharArray()) {
				if (c == '"') {
					quoted = !quoted;
				} else if (c == ',' && !quoted) {
					f.add(field.toString());
					field.setLength(0);
				} else {
					field.append(c);
				}
			}
			f.add(field.toString());
			songs.add(new Song(i + 1, f.get(0), f.get(1), f.get(2), f.get(3), Integer.parseInt(f.get(4))));
		}
		return songs;
	}

	/** One record a site sent: what it calls the song, and its lyrics as the client would return them. */
	private record Rec(String name, String artist, double seconds, String synced, String plain, boolean instrumental) {
		String label() {
			return name + " / " + artist + " / " + (seconds < 0 ? "?" : Long.toString(Math.round(seconds)));
		}
	}

	private static String text(JsonObject o, String key) {
		return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
	}

	private static List<Rec> lrclibRecords(List<Seen> replies) {
		List<Rec> records = new ArrayList<>();
		for (Seen s : replies) {
			if (s.reply.status != 200) {
				continue;
			}
			JsonElement json = JsonParser.parseString(s.reply.body);
			JsonArray list = new JsonArray();
			if (json.isJsonArray()) {
				list = json.getAsJsonArray();
			} else {
				list.add(json);
			}
			for (JsonElement e : list) {
				JsonObject o = e.getAsJsonObject();
				String synced = text(o, "syncedLyrics");
				String plain = text(o, "plainLyrics");
				records.add(new Rec(text(o, "trackName"), text(o, "artistName"), o.has("duration") && !o.get("duration").isJsonNull() ? o.get("duration").getAsDouble() : -1,
						synced.isBlank() ? null : LrclibClient.withoutCredits(synced), plain.isBlank() ? null : LrclibClient.withoutCredits(plain),
						o.has("instrumental") && !o.get("instrumental").isJsonNull() && o.get("instrumental").getAsBoolean()));
			}
		}
		return records;
	}

	/** NetEase's songs from the search replies, each with the lyrics of its lyric reply when one was asked for. */
	private static List<Rec> neteaseRecords(List<Seen> replies) {
		Map<String, JsonObject> lyrics = new HashMap<>();
		for (Seen s : replies) {
			if (s.path.endsWith("/song/lyric") && s.reply.status == 200) {
				lyrics.put(s.query.substring(s.query.indexOf("&id=") + 4), JsonParser.parseString(s.reply.body).getAsJsonObject());
			}
		}
		List<Rec> records = new ArrayList<>();
		for (Seen s : replies) {
			if (!s.path.endsWith("/search/get") || s.reply.status != 200) {
				continue;
			}
			JsonObject answer = JsonParser.parseString(s.reply.body).getAsJsonObject();
			if (!(answer.get("result") instanceof JsonObject result) || !(result.get("songs") instanceof JsonArray list)) {
				continue;
			}
			for (JsonElement e : list) {
				JsonObject o = e.getAsJsonObject();
				List<String> artists = new ArrayList<>();
				if (o.get("artists") instanceof JsonArray a) {
					a.forEach(x -> artists.add(text(x.getAsJsonObject(), "name")));
				}
				JsonObject l = lyrics.get(text(o, "id"));
				String lrc = l != null && l.get("lrc") instanceof JsonObject got ? NeteaseClient.clean(text(got, "lyric")) : "";
				records.add(new Rec(text(o, "name"), String.join(", ", artists), o.has("duration") ? o.get("duration").getAsDouble() / 1000 : -1,
						lrc, lrc, l != null && (l.has("pureMusic") && l.get("pureMusic").getAsBoolean() || NeteaseClient.isPlaceholder(lrc))));
			}
		}
		return records;
	}

	private static Rec chosen(LrclibClient.Result r, List<Rec> records) {
		for (Rec rec : records) {
			if (r.synced() != null && r.synced().equals(rec.synced) || r.synced() == null && r.plain() != null && r.plain().equals(rec.plain)
					|| r.synced() == null && r.plain() == null && r.instrumental() && rec.instrumental) {
				return rec;
			}
		}
		return null;
	}

	/** "synced", "plain", "instrumental", "missing", "wrong" (found, but the record doesn't look like the song) or "error". */
	private static String category(Track t, LrclibClient.Result r, Rec rec) {
		Lyrics shown = LyricsService.parse(r, t.lengthMs());
		if (shown.isEmpty() && !shown.instrumental()) {
			return "missing";
		}
		if (rec != null) {
			String want = TitleCleaner.key(TitleCleaner.mainArtist(t.artist()));
			String got = TitleCleaner.key(rec.artist);
			boolean otherArtist = !want.isEmpty() && !got.contains(want) && !want.contains(got);
			boolean otherLength = rec.seconds > 0 && Math.abs(rec.seconds - t.lengthMs() / 1000.0) > 10;
			if (!TitleCleaner.sameSong(t.title(), rec.name) || otherArtist || otherLength) {
				return "wrong";
			}
		}
		return shown.isEmpty() ? "instrumental" : shown.synced() ? "synced" : "plain";
	}

	private record Answer(LrclibClient.Result result, Exception failure, String category, Rec record, List<Rec> records) { }

	private Answer ask(LyricsSource site, Track t, boolean netease) throws InterruptedException {
		synchronized (seen) {
			seen.clear();
		}
		LrclibClient.Result result = null;
		Exception failure = null;
		try {
			result = site.find(t);
		} catch (IOException | RuntimeException e) {
			failure = e;
		}
		List<Seen> replies;
		synchronized (seen) {
			replies = List.copyOf(seen);
		}
		List<Rec> records = netease ? neteaseRecords(replies) : lrclibRecords(replies);
		if (result == null) {
			return new Answer(null, failure, "error", null, records);
		}
		Rec rec = chosen(result, records);
		return new Answer(result, null, category(t, result, rec), rec, records);
	}

	private static LyricsSource replay(Answer a) {
		return track -> {
			if (a.failure instanceof IOException io) {
				throw io;
			}
			if (a.failure != null) {
				throw (RuntimeException) a.failure;
			}
			return a.result;
		};
	}

	/** Titles of the site's own records that look like the song, for reading why it was missed. */
	private static String candidates(Track t, List<Rec> records) {
		Set<String> labels = new LinkedHashSet<>();
		records.stream().filter(r -> TitleCleaner.sameSong(t.title(), r.name)).forEach(r -> labels.add(r.label()));
		int same = labels.size();
		records.forEach(r -> labels.add(r.label()));
		return "[" + same + " same title] " + String.join(" ; ", labels.stream().limit(6).toList());
	}

	@Test
	void measure() throws Exception {
		Files.createDirectories(CACHE);
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.setExecutor(Executors.newCachedThreadPool());
		server.createContext("/", this::handle);
		server.start();
		String base = "http://127.0.0.1:" + server.getAddress().getPort();
		LrclibClient lrclib = new LrclibClient("dev", base + "/lrclib/api");
		NeteaseClient netease = new NeteaseClient("dev", base + "/netease/api");

		StringBuilder rows = new StringBuilder("line\tlang\tplayer\ttitle\tartist\tseconds\tsource\tcategory\trecord\tcandidates\n");
		Map<String, Integer> counts = new LinkedHashMap<>();
		for (Song song : songs()) {
			Track t = TitleCleaner.clean(new Track(song.title, song.artist, "", song.seconds * 1000L, "", song.player));
			Answer a = ask(lrclib, t, false);
			Answer b = ask(netease, t, true);
			LrclibClient.Result both = null;
			try {
				both = new FallbackSource(replay(a), replay(b)).find(t);
			} catch (IOException e) {
				// the main site failed and the backup had nothing
			}
			Rec bothRec = null;
			String bothCategory = "error";
			if (both != null) {
				bothRec = both.fromBackup() || a.result == null ? b.record : a.record;
				bothCategory = category(t, both, bothRec);
			}
			for (Object[] row : new Object[][] {{"lrclib", a.category, a.record, a.records}, {"netease", b.category, b.record, b.records},
					{"both", bothCategory, bothRec, null}}) {
				Rec rec = (Rec) row[2];
				@SuppressWarnings("unchecked")
				List<Rec> records = (List<Rec>) row[3];
				counts.merge(row[0] + "\t" + song.lang + "\t" + row[1], 1, Integer::sum);
				rows.append(String.join("\t", Integer.toString(song.line), song.lang, song.player, t.title(), t.artist(), Integer.toString(song.seconds),
						(String) row[0], (String) row[1], rec == null ? "" : rec.label(),
						records == null || !(row[1].equals("missing") || row[1].equals("error")) ? "" : candidates(t, records)).replace('\n', ' ')).append('\n');
			}
			Files.writeString(OUT.resolve("rows.tsv"), rows);
		}
		server.stop(0);

		StringBuilder md = new StringBuilder("| source | language | synced | plain only | instrumental | missing | wrong | error | songs |\n|---|---|---|---|---|---|---|---|---|\n");
		for (String source : List.of("lrclib", "netease", "both")) {
			Map<String, Integer> total = new HashMap<>();
			for (String lang : List.of("en", "es", "pt", "ja", "ko", "zh", "all")) {
				md.append("| ").append(source).append(" | ").append(lang);
				int sum = 0;
				for (String c : List.of("synced", "plain", "instrumental", "missing", "wrong", "error")) {
					int n = lang.equals("all") ? total.getOrDefault(c, 0) : counts.getOrDefault(source + "\t" + lang + "\t" + c, 0);
					total.merge(c, lang.equals("all") ? 0 : n, Integer::sum);
					sum += n;
					md.append(" | ").append(n);
				}
				md.append(" | ").append(sum).append(" |\n");
			}
		}
		md.append("\nRequests sent this run: ").append(sent).append('\n');
		troubles.forEach(x -> md.append("- ").append(x).append('\n'));
		Files.writeString(OUT.resolve("summary.md"), md);
		System.out.println(md);
	}
}
