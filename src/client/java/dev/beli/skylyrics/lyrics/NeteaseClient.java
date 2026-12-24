package dev.beli.skylyrics.lyrics;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import dev.beli.skylyrics.media.TitleCleaner;
import dev.beli.skylyrics.media.Track;

/**
 * Backup lyrics from <a href="https://music.163.com">NetEase Cloud Music</a>, for when LRCLIB
 * is down or has nothing. No account or API key needed. Blocking; call from a background thread.
 * Its search always returns something, even for made-up names, so a song only counts when the
 * title matches exactly and the artist or the length matches too. A copy by the artist asked for always comes before
 * another's.
 */
public final class NeteaseClient implements LyricsSource {
	private static final String BASE = "https://music.163.com/api";
	/** Durations closer than this count as the same recording. */
	private static final double DURATION_SLACK_S = 4;
	/** With a different artist name (another alphabet, say), the length must be this close. */
	private static final double STRICT_SLACK_S = 1;
	/**
	 * What follows a line's time stamps in a line shaped like "[00:00.00] label : name" (see {@link #label}). Only counts as a
	 * credit when the label is a known one.
	 */
	private static final Pattern LABELLED = Pattern.compile("\\s*([^:：\\[\\]]{1,20}?)\\s*[:：].*");
	/** Credit labels seen in NetEase lyrics, lower case. One-letter duet tags like "男" are not here on purpose. */
	private static final Set<String> CREDIT_LABELS = Set.of(
			"作词", "作曲", "编曲", "词", "曲", "编", "制作", "制作人", "监制", "策划", "统筹", "出品", "发行",
			"演唱", "主唱", "主人声", "和声", "和音", "和声编写", "合声", "配唱", "配唱制作人", "人声编辑",
			"吉他", "贝斯", "鼓", "键盘", "弦乐", "钢琴", "打击乐", "录音", "录音师", "录音工程", "录音助理",
			"录音工程师", "混音", "混音师", "混音助理", "混音工程师", "母带", "母带处理", "母带工程师", "音频工程师",
			"歌词翻译", "翻译", "歌词", "文案", "封面", "企划", "制作公司", "录音室", "混音室", "母带室",
			"op", "sp", "lyrics", "lyricist", "music", "composer", "arranger", "arrangement", "producer", "producers",
			"vocals", "chorus", "backing vocals", "guitar", "guitars", "bass", "drums", "keyboards", "piano",
			"percussion", "strings", "mixing", "mastering", "recording", "engineering", "programming", "translation",
			"作詞", "作曲家", "編曲");
	/**
	 * Credit words inside labels that aren't in the list, like "人声录音" or "音乐总监". Only used in the blocks
	 * before the first lyric and after the last one; spoken lines like "他说" have none of them.
	 */
	private static final Pattern CREDIT_WORD = Pattern.compile("作|编|制|录|混|母带|监|策划|统筹|出品|发行|吉他|贝斯|鼓|键盘|弦|和声|和音|人声|版权|翻译|企划|总监|工程");
	/** Chinese characters only, of any number. */
	private static final Pattern HAN_ONLY = Pattern.compile("\\p{IsHan}+");
	/** A label of Chinese characters only, as NetEase credits are. */
	private static final Pattern HAN_LABEL = Pattern.compile("\\p{IsHan}{2,8}");
	/** Timed lyrics have at least one "[mm:ss" stamp. */
	private static final Pattern TIMED = Pattern.compile("(?m)^\\[\\d{1,3}:\\d{1,2}");
	/** NetEase's placeholder text for instrumentals: "pure music, please enjoy". */
	private static final Pattern PLACEHOLDER = Pattern.compile("纯音乐(?:\\s*[,，、:：-]?\\s*(?:请欣赏|请您欣赏))?[\\s。.!！]*"
			// The long form: "此歌曲为没有填词的纯音乐，请您欣赏"; short on both sides so a real lyric that mentions it stays
			+ "|.{0,15}纯音乐.{0,10}请[您你]?欣赏[\\s。.!！]*");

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

	public NeteaseClient(String modVersion) {
		this(modVersion, BASE);
	}

	NeteaseClient(String modVersion, String base) {
		this.userAgent = "BelisSkyLyrics/" + modVersion + " (https://github.com/arbelonson-source/belis-skylyrics)";
		this.base = base;
	}

	@Override
	public LrclibClient.Result find(Track track) throws IOException, InterruptedException {
		return find(track, () -> true);
	}

	/**
	 * @param wanted asked before each request (each search, then the lyrics): once Lyrics are off or the song changed,
	 *               nothing more goes out, also before the stop (an interrupt) reaches this thread
	 */
	@Override
	public LrclibClient.Result find(Track track, BooleanSupplier wanted) throws IOException, InterruptedException {
		return find(track, wanted, false);
	}

	/** With no artist tag there is nobody to hold a copy to, so it answers as {@link #find(Track, BooleanSupplier)} does. */
	@Override
	public LrclibClient.Result findByTheArtist(Track track, BooleanSupplier wanted) throws IOException, InterruptedException {
		return find(track, wanted, true);
	}

	private LrclibClient.Result find(Track track, BooleanSupplier wanted, boolean artistsOnly) throws IOException, InterruptedException {
		String title = TitleCleaner.forSearch(track.title());
		if (title.isBlank()) {
			return LrclibClient.Result.NOT_FOUND;
		}
		String artist = TitleCleaner.mainArtist(track.artist());
		java.util.List<Long> ids = bestMatches(title + " " + artist, track, wanted, artistsOnly);
		if (ids.isEmpty() && !artist.isBlank()) {
			ids = bestMatches(title, track, wanted, artistsOnly);
		}
		// NetEase lists a song several times (the single, the album, a compilation), and some copies have no lyrics: the next
		// one is asked then, up to MAX_COPIES
		for (long id : ids) {
			LrclibClient.Result r = lyrics(id, wanted);
			if (r.found()) {
				return r;
			}
		}
		return LrclibClient.Result.NOT_FOUND;
	}

	/** Added to the rank (seconds off) of a song whose title only matches through its version brackets. */
	private static final double EXACT_TITLE_RANK = 0.25;
	/** How many matching copies of a song are asked for their lyrics, the best first, before it counts as having none here. */
	static final int MAX_COPIES = 3;

	/** The ids of the copies that are the song, the best first (the same artist, the closest in length, the exact title). */
	private java.util.List<Long> bestMatches(String query, Track track, BooleanSupplier wanted, boolean artistsOnly) throws IOException, InterruptedException {
		JsonObject answer = get("/search/get?type=1&limit=20&s=" + URLEncoder.encode(query.strip(), StandardCharsets.UTF_8), wanted);
		JsonObject result = object(answer, "result");
		if (result == null || !(result.get("songs") instanceof JsonArray songs)) {
			return java.util.List.of();
		}
		String wantName = TitleCleaner.mainArtist(track.artist());
		String wantArtist = key(wantName);
		String wantTitle = key(TitleCleaner.forSearch(track.title()));
		double seconds = track.lengthMs() / 1000.0;
		// id -> rank; a stable sort keeps the reply's order between equal ranks, as the closest-first pick did
		java.util.Map<Long, Double> ranks = new java.util.LinkedHashMap<>();
		// With no artist tag only the length ties a song to the track: two artists that fit it means none, like on the main site
		java.util.Set<String> fittingArtists = new java.util.HashSet<>();
		for (JsonElement el : songs) {
			if (!(el instanceof JsonObject song) || !TitleCleaner.sameSong(track.title(), string(song, "name"))) {
				continue;
			}
			Long songId = number(song, "id");
			if (songId == null) {
				continue; // no usable id: nothing to fetch lyrics with
			}
			Long duration = number(song, "duration");
			double diff = seconds > 0 && duration != null ? Math.abs(duration / 1000.0 - seconds) : -1;
			boolean sameArtist = sameArtist(song, wantName);
			if (!sameArtist && (artistsOnly && !wantArtist.isEmpty() || otherLatinArtist(song, wantArtist))) {
				continue; // "Someone Else" is not "Made Up Band", however close the length (the main site wants the same artist)
			}
			boolean ok = diff < 0 ? sameArtist : sameArtist ? diff <= DURATION_SLACK_S : diff <= STRICT_SLACK_S;
			// another name may be the same singer in another alphabet, or a stranger's upload: any copy by the artist comes first
			double rank = Math.max(diff, 0) + (sameArtist || wantArtist.isEmpty() ? 0 : OTHER_ARTIST_RANK);
			if (cover(string(song, "name"))) {
				// someone else's singing is not the song asked for, however well the length fits; the named singer's own cover is
				if (!sameArtist && !cover(track.title())) {
					continue;
				}
				rank += COVER_RANK;
			}
			// equal otherwise, the exact title beats "Song (Live)"
			if (!key(TitleCleaner.forSearch(string(song, "name"))).equals(wantTitle)) {
				rank += EXACT_TITLE_RANK;
			}
			if (ok && wantArtist.isEmpty()) {
				fittingArtists.add(firstArtist(song));
			}
			if (ok && rank < ranks.getOrDefault(songId, Double.MAX_VALUE)) {
				ranks.put(songId, rank);
			}
		}
		if (fittingArtists.size() > 1) {
			return java.util.List.of();
		}
		return ranks.entrySet().stream().sorted(java.util.Map.Entry.comparingByValue()).limit(MAX_COPIES).map(java.util.Map.Entry::getKey).toList();
	}

	/**
	 * A title that says it is a cover: 翻自 ("covered from") or 翻唱 ("sung again") anywhere, "cover by", or "cover" in brackets.
	 * A song's own "Cover Me" is neither.
	 */
	private static final Pattern COVER = Pattern.compile("(?i)翻自|翻唱|\\bcover(?:ed)?\\s+by\\b"
			+ "|[(\\[（［【〔][^)\\]）］】〕]*\\bcover(?:ed)?\\b[^)\\]）］】〕]*[)\\]）］】〕]");
	/** Added to the rank of a cover, so that any copy not marked as one comes first. */
	private static final double COVER_RANK = 100;
	/** Added to the rank of a copy that doesn't name the artist asked for: behind all that do, their own covers too. */
	private static final double OTHER_ARTIST_RANK = 1000;

	private static boolean cover(String title) {
		return COVER.matcher(TitleCleaner.capped(title)).find();
	}

	/** The song's first artist as a {@link #key}, or "" when it names none. */
	private static String firstArtist(JsonObject song) {
		if (song.get("artists") instanceof JsonArray artists && !artists.isEmpty() && artists.get(0) instanceof JsonObject o) {
			return key(string(o, "name"));
		}
		return "";
	}

	/**
	 * True when the song names artists, all of them in Latin letters, and so does the wanted artist, and none matches: a cover
	 * or an namesake song, not a translated name. Only another alphabet may differ and still go by the length.
	 */
	private static boolean otherLatinArtist(JsonObject song, String wantArtist) {
		if (wantArtist.isEmpty() || !latin(wantArtist) || !(song.get("artists") instanceof JsonArray artists)) {
			return false;
		}
		boolean any = false;
		for (JsonElement a : artists) {
			if (a instanceof JsonObject o) {
				String name = key(string(o, "name"));
				if (!name.isEmpty()) {
					if (!latin(name)) {
						return false;
					}
					any = true;
				}
			}
		}
		return any;
	}

	private static boolean latin(String key) {
		return key.codePoints().allMatch(c -> !Character.isLetter(c) || Character.UnicodeScript.of(c) == Character.UnicodeScript.LATIN);
	}

	/** Whether one of the song's artists, under any of its spellings, is the wanted one (see {@link TitleCleaner#artistMatches}). */
	private static boolean sameArtist(JsonObject song, String wantName) {
		if (!(song.get("artists") instanceof JsonArray artists)) {
			return false;
		}
		for (JsonElement a : artists) {
			if (a instanceof JsonObject o) {
				for (String other : names(o)) {
					if (TitleCleaner.artistMatches(wantName, other)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/** An artist's name and the other spellings NetEase sends with it ("alias", "trans", "tns"), when it sends any. */
	private static java.util.List<String> names(JsonObject artist) {
		java.util.List<String> names = new java.util.ArrayList<>();
		names.add(string(artist, "name"));
		names.add(string(artist, "trans"));
		for (String field : new String[] {"alias", "tns"}) {
			if (artist.get(field) instanceof JsonArray others) {
				for (JsonElement e : others) {
					if (e.isJsonPrimitive()) {
						names.add(e.getAsString());
					}
				}
			}
		}
		return names;
	}

	/** True when the lyric is only NetEase's placeholder ("纯音乐，请欣赏"), not a real line that happens to mention it. */
	static boolean isPlaceholder(String text) {
		boolean any = false;
		for (String row : text.split("\\R")) {
			String line = row.replaceAll("\\[[^\\[\\]]*]", "").strip();
			if (line.isEmpty()) {
				continue;
			}
			if (!PLACEHOLDER.matcher(line).matches()) {
				return false;
			}
			any = true;
		}
		return any;
	}

	private LrclibClient.Result lyrics(long id, BooleanSupplier wanted) throws IOException, InterruptedException {
		JsonObject answer = get("/song/lyric?lv=1&tv=-1&rv=-1&id=" + id, wanted);
		JsonObject lrc = object(answer, "lrc");
		String text = lrc == null ? "" : clean(string(lrc, "lyric"));
		if (bool(answer, "pureMusic") || isPlaceholder(text)) {
			return new LrclibClient.Result(null, null, true);
		}
		if (text.isBlank()) {
			return LrclibClient.Result.NOT_FOUND;
		}
		return TIMED.matcher(text).find()
				? new LrclibClient.Result(text, null, false).withRomaji(romanised(answer))
				: new LrclibClient.Result(null, text, false);
	}

	/**
	 * The answer's "romalrc" (the lyrics in Latin letters, timed like the main ones: NetEase has it for many Japanese songs),
	 * cleaned of credit lines, or null when the song has none or it holds no timed line.
	 */
	private static @Nullable String romanised(JsonObject answer) {
		JsonObject roman = object(answer, "romalrc");
		String text = roman == null ? "" : clean(string(roman, "lyric"));
		return TIMED.matcher(text).find() ? text : null;
	}

	/**
	 * Drops the credit lines and NetEase's JSON metadata lines, keeping the lyrics. Credits only
	 * sit in the block before the first lyric and the block after the last one, so a sung
	 * line like "他说：我爱你" in the middle of a song is never touched.
	 */
	static String clean(String lyric) {
		String[] lines = lyric.split("\\R");
		boolean[] drop = new boolean[lines.length];
		for (int i = 0; i < lines.length; i++) {
			drop[i] = lines[i].strip().startsWith("{");
		}
		for (int i = 0; i < lines.length && neutralOrCredit(lines[i]); i++) {
			drop[i] |= isCredit(lines[i]);
		}
		for (int i = lines.length - 1; i >= 0 && neutralOrCredit(lines[i]); i--) {
			drop[i] |= isCredit(lines[i]);
		}
		StringBuilder out = new StringBuilder();
		for (int i = 0; i < lines.length; i++) {
			if (!drop[i]) {
				out.append(lines[i]).append('\n');
			}
		}
		return out.toString().strip();
	}

	/**
	 * Drops the credit lines a copy made from a NetEase file starts with ("[00:00.00] 作词 : …"), for copies on the main
	 * site: stricter than {@link #clean}, as most of its songs aren't Chinese. Only the lines before the first lyric whose
	 * label is one of the Chinese (or Japanese) credit labels listed above go, so a first sung line with a colon ("他说：…",
	 * "Music: …", "男：…") stays, and so does everything from the first lyric on. Text with no such line comes back as it was.
	 */
	static String withoutLeadingCredits(String lyric) {
		String[] lines = lyric.split("\\R");
		boolean[] drop = new boolean[lines.length];
		boolean any = false;
		for (int i = 0; i < lines.length; i++) {
			// Past a byte order mark or an unseen space in front, and past word stamps, as the parser reads the line: else the
			// credits there showed
			String t = LrcParser.withoutWordStamps(LrcParser.withoutLeadingUnseen(lines[i])).strip();
			if (listedHanCredit(t)) {
				drop[i] = any = true;
			} else if (!t.isEmpty() && !onlyBrackets(t)) {
				break; // the first lyric (a tag like "[ar:…]" or a bare time stamp doesn't count)
			}
		}
		if (!any) {
			return lyric;
		}
		StringBuilder out = new StringBuilder();
		for (int i = 0; i < lines.length; i++) {
			if (!drop[i]) {
				out.append(lines[i]).append('\n');
			}
		}
		return out.toString().strip();
	}

	/** A credit line whose label is one of the listed ones in Chinese characters ("作词", "编曲", "作詞"…). */
	private static boolean listedHanCredit(String line) {
		String label = label(line);
		return label != null && HAN_ONLY.matcher(label).matches() && CREDIT_LABELS.contains(label);
	}

	/**
	 * Where a line's own text starts, after its leading "[…]" groups (time stamps, tags). Counted by hand: a pattern that
	 * repeats a group runs out of stack on a line of a couple of thousand groups, and a reply can hold far more.
	 */
	private static int afterBrackets(String line) {
		int i = 0;
		while (i < line.length() && line.charAt(i) == '[') {
			int close = line.indexOf(']', i + 1);
			if (close < 0) {
				break; // a "[" never closed is text
			}
			i = close + 1;
		}
		return i;
	}

	/** A line with nothing but time stamps (or tags). */
	private static boolean onlyBrackets(String line) {
		return afterBrackets(line) == line.length();
	}

	/** The label of a line shaped like "[00:00.00] label : name", or null when it isn't one. */
	private static @Nullable String label(String line) {
		Matcher m = LABELLED.matcher(line).region(afterBrackets(line), line.length());
		return m.matches() ? m.group(1).strip() : null;
	}

	/** Lines that do not end the credit block: blank, time stamps only, metadata, credits. */
	private static boolean neutralOrCredit(String line) {
		String t = line.strip();
		return t.isEmpty() || t.startsWith("{") || onlyBrackets(t) || isCredit(t);
	}

	private static boolean isCredit(String line) {
		String label = label(line.strip());
		if (label == null) {
			return false;
		}
		return CREDIT_LABELS.contains(label.toLowerCase(Locale.ROOT))
				|| HAN_LABEL.matcher(label).matches() && CREDIT_WORD.matcher(label).find();
	}

	/** Lowercase letters and digits only, so "Don't Stop" matches "Dont stop". */
	static String key(String s) {
		return TitleCleaner.key(s);
	}

	private static String string(JsonObject o, String key) {
		return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
	}

	private static boolean bool(JsonObject o, String key) {
		return o.has(key) && o.get(key).isJsonPrimitive() && o.get(key).getAsBoolean();
	}

	private static @Nullable JsonObject object(JsonObject o, String key) {
		return o.get(key) instanceof JsonObject child ? child : null;
	}

	private JsonObject get(String pathAndQuery, BooleanSupplier wanted) throws IOException, InterruptedException {
		LyricsSource.stopUnlessWanted(wanted);
		HttpRequest request = HttpRequest.newBuilder(URI.create(base + pathAndQuery))
				.timeout(Duration.ofSeconds(10))
				.header("User-Agent", userAgent)
				.header("Accept", "application/json")
				.GET()
				.build();
		// Redirects are followed by hand, like the covers': NetEase is on the internet, so one must not lead into the player's own
		// network (a router's or a printer's page)
		HttpResponse<java.io.InputStream> response = dev.beli.skylyrics.util.Net.getFromSite(http(), request);
		String body;
		try (java.io.InputStream in = response.body()) {
			if (response.statusCode() / 100 != 2) {
				// Like LRCLIB: the status goes up with its Retry-After, so a 429 waits longer and a 404 or 400 isn't "site down"
				throw new LrclibClient.StatusException(response.statusCode(),
						LrclibClient.retryAfterMs(response.headers().firstValue("Retry-After").orElse(null)));
			}
			// Too big or too slow counts as a failed try, like a dropped connection
			dev.beli.skylyrics.util.Net.closeAfter(in, BODY_TIMEOUT);
			body = dev.beli.skylyrics.util.Net.readText(in, MAX_REPLY);
		}
		JsonElement json = JsonParser.parseString(body);
		if (!(json instanceof JsonObject o) || !codeOk(o)) {
			throw new IOException("NetEase refused the request: " + body.substring(0, Math.min(120, body.length())));
		}
		return o;
	}

	/** True when the reply has no code or says 200; a code that isn't a plain number is a failed request. */
	static boolean codeOk(JsonObject o) {
		if (!o.has("code")) {
			return true;
		}
		JsonElement code = o.get("code");
		if (!code.isJsonPrimitive()) {
			return false;
		}
		try {
			return code.getAsInt() == 200;
		} catch (NumberFormatException e) {
			return false;
		}
	}

	/** A JSON number as a long, or null when it's missing, null, a list, an object or not a number. */
	private static @Nullable Long number(JsonObject o, String key) {
		JsonElement e = o.get(key);
		if (e == null || !e.isJsonPrimitive()) {
			return null;
		}
		try {
			return e.getAsLong();
		} catch (NumberFormatException ex) {
			return null;
		}
	}
}
