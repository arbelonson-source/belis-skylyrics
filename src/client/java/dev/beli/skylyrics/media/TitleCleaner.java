package dev.beli.skylyrics.media;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

import com.ibm.icu.text.Transliterator;

/** Tidies up song info, mostly for browser players where the "title" is a YouTube video title. */
public final class TitleCleaner {
	/**
	 * Browsers known by a word of their player name: the Windows reader's key ("arc" from Arc's app id, "thorium.&lt;id&gt;",
	 * "opera" for Opera GX, "browser" from Yandex's browser.exe) or a Linux player's own MPRIS name ("google-chrome-beta",
	 * "microsoft-edge", "app.zen_browser.zen", "org.kde.falkon"). Only browsers: a music app's titles are the song's, so no
	 * word here may name one.
	 */
	private static final Set<String> BROWSER_WORDS = Set.of(
			"firefox", "chromium", "chrome", "brave", "vivaldi", "opera", "operagx", "edge", "msedge", "zen", "librewolf", "floorp",
			"waterfox", "arc", "dia", "comet", "yandex", "thorium", "cromite", "supermium", "whale", "coccoc", "maxthon", "slimjet",
			"iridium", "sidekick", "wavebox", "icecat", "seamonkey", "palemoon", "basilisk", "falkon", "konqueror",
			"qutebrowser", "midori", "epiphany", "ladybird", "duckduckgo", "ecosia");
	/**
	 * Browsers whose player name says more than their name: Firefox's other builds ("firefox-esr", "firefox-nightly"), and
	 * GNOME Web, named by its app id and window ("org.gnome.Epiphany.instance-3", "org.gnome.Epiphany.Devel.Sandboxed...").
	 */
	private static final Pattern BROWSER_NAMED = Pattern.compile("(?i)firefox|chromium|epiphany");
	private static final Pattern NAME_WORDS = Pattern.compile("[^\\p{L}\\p{N}]+");

	/**
	 * Whether the player is a web browser, whose "title" is the page's: a video title like "Artist - Song (Official Video)".
	 * Any word of its name may say so, and a word ending in "browser" ("browser", "yandex_browser", "MullvadBrowser",
	 * "plasma-browser-integration"). Not gmusicbrowser, a music player, nor Yandex's music app ("ru.yandex.desktop.music").
	 */
	private static boolean browser(String player) {
		if (BROWSER_NAMED.matcher(player).find()) {
			return true;
		}
		List<String> words = List.of(NAME_WORDS.split(player.toLowerCase(Locale.ROOT)));
		for (String word : words) {
			if (BROWSER_WORDS.contains(word) && !(word.equals("yandex") && words.contains("music"))
					|| word.endsWith("browser") && !word.equals("gmusicbrowser")) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Hebrew, Russian and Arabic words for a video, as their channels tag one: "קליפ רשמי", "הקליפ הרשמי", "עם מילים"; "официальный
	 * клип", "премьера клипа", "текст песни"; "فيديو كليب", "الفيديو الرسمي", "حصرياً", "مع الكلمات" (official clip, premiere, exclusive, with
	 * lyrics). Whole words only: {@code \\b} knows just Latin letters.
	 */
	private static final String CLIP_WORDS = "(?<![\\p{L}\\p{M}\\p{N}])(?:"
			+ "ה?(?:קליפ|ווידאו|וידאו|וידיאו|אודיו|רשמי|רשמית|מילים)"
			+ "|клип[аы]?|видео|видеоклип[аы]?|аудио|официальн(?:ый|ое|ая)|премьера|текст"
			+ "|(?:ال)?(?:[فڤ]يديو|كليب|رسم[يى]|كلمات)|حصر[يى](?:ا|\u064B\u0627|\u0627\u064B)?)(?![\\p{L}\\p{M}\\p{N}])";
	/**
	 * What says a video in those languages is another recording (karaoke, backing track, "without words", remix, cover): its
	 * bracket stays whole.
	 */
	private static final String OTHER_RECORDING = "(?:קריוקי|פלייבק|רמיקס|קאבר|אינסטרומנטל|(?:בלי|ללא)\\s+מילים|караоке|минус|ремикс|кавер"
			+ "|инструментал|без\\s+слов|كاريوكي|كاروكي|كايروكي|ريمكس|ريميكس|كوفر|(?:بدون|بلا)\\s+كلمات)";
	/** A bracket with such a word for a video in it, and none for another recording; no other bracket inside, as an open one in front is the song's. */
	private static final String CLIP_BRACKET = "\\s*[(\\[](?![^()\\[\\]]*" + OTHER_RECORDING + ")[^()\\[\\]]*?" + CLIP_WORDS + "[^()\\[\\]]*[)\\]]";
	/**
	 * "Artist - Song (קליפ רשמי) Artist Song": Latin letters after the bracket are the artist or the song once more, as after a
	 * "|"; so is a year ("(текст) 2024", "(Официальный клип) Премьера 2024"). Not a guest: "(клип) feat. X".
	 */
	private static final Pattern NAME_AFTER_CLIP = Pattern.compile("(?iu)" + CLIP_BRACKET
			+ "\\s+(?!(?:feat|ft)\\b)(?=[\\p{L}\\p{N}])([^\\p{IsHebrew}\\p{IsArabic}\\p{IsCyrillic}|\uFF5C]+|" + CLIP_WORDS + "\\s+\\d{4})$");

	/**
	 * "(Official Video)", "[Lyrics]", "(4K Remaster)", "(PV)" …, also in the full-width brackets and 【】 of Japanese, Chinese and
	 * Korean uploads, with their own words: 公式 and 官方 (official), 歌詞 and 歌词 (lyrics), 字幕 and 中字 (subtitles), 高音質 and
	 * 高音质 (high quality), 뮤직비디오 (music video), 가사 (lyrics). Those have no word edges to look for, so they count anywhere in a bracket;
	 * 가사 only where no Korean syllable comes before it, as it also ends 불가사의 (a wonder) and the name 아가사.
	 */
	private static final Pattern NOISE = Pattern.compile(
			"\\s*[(\\[（［【〔][^)\\]）］】〕]*"
					+ "(?:\\b(official|oficial|video|v[iíÍ]deo|videoclipe?|clipe|lyrics?|audio|visuali[sz]er|hd|hq|4k|mv|m/v|pv|clip|explicit|dance\\s+practice|relay\\s+dance|choreography)\\b|公式|官方|歌詞|歌词|字幕|中字|高音質|高音质|뮤직비디오|(?<![가-힣])가사)"
					+ "[^)\\]）］】〕]*[)\\]）］】〕]"
					+ "|" + CLIP_BRACKET,
			Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
	private static final Pattern ARTIST_NOISE = Pattern.compile("(?i)(\\s*-\\s*topic|vevo|\\s+official)$");
	/**
	 * "The official channel" or "official page" after a singer's name in Hebrew, Arabic and Russian, as {@link #ARTIST_NOISE}'s "Official": "שם -
	 * הערוץ הרשמי", "اسم | القناة الرسمية", "Имя (официальный канал)". Also before the name's Latin spelling. In front of a name it stays: "Официальный канал
	 * группы ..." goes on in another case.
	 */
	private static final Pattern CHANNEL_NOISE = Pattern.compile("(?iu)(?<=[\\p{L}\\p{M}\\p{N}\\p{Po})\\]])\\s*(?:[(\\[|\uFF5C:\u00B7\u2022\\-\u2010\u2012\u2013\u2014]\\s*){0,3}"
			+ "(?<![\\p{L}\\p{M}\\p{N}])(?:ה?(?:ערוץ|עמוד)\\s+ה?רשמי|(?:ال)?(?:قنا|صفح)[ةه]\\s+(?:ال)?رسمي[ةه]|официальн(?:ый\\s+канал|ая\\s+страница))"
			+ "(?![\\p{L}\\p{M}\\p{N}])\\s*[)\\]]?\\s*");
	/**
	 * What a title may use for a spaced dash: a hyphen, the en and em dashes, and the look-alikes other scripts' keyboards and
	 * uploads use (hyphen U+2010, figure dash, horizontal bar, minus sign, full-width hyphen).
	 */
	private static final String DASHES = "\\-\u2010\u2012\u2013\u2014\u2015\u2212\uFF0D";
	/** Between artist and song in a video title: a dash, "|", or "_" as 1theK (원더케이) writes "[MV] Artist _ Song". */
	private static final Pattern DASH = Pattern.compile("\\s+[" + DASHES + "|\uFF5C_]\\s+");

	private static final Pattern TOPIC = Pattern.compile("(?i).*\\s-\\s*topic$");
	/**
	 * "Remastered 2011", "Live at …", "Mono", 'From "Film"', "Recorded at …", "Bonus Track", "Stripped", "Unplugged": the part after the dash is not a
	 * song name. "From" counts only with a quote or a film or show word after it, so a song named "From The Start" is still one.
	 * The film word has to come before any bracket: in "From Here On (from Film Soundtrack)" it names the song's film, and
	 * "From Here On" is the song.
	 */
	private static final Pattern VERSION_TAG = Pattern.compile(
			"(?i)(\\d{4}\\s+)?(digital\\s+)?remaster(ed)?(\\s+(\\d{4}|version))?|(\\d{4}\\s+)?(mono|stereo)(\\s+(version|mix))?"
					+ "|live|live (at|from|in) .+|radio edit|(single|album|live|acoustic|demo) version|demo|acoustic|instrumental|stripped|(mtv\\s+)?unplugged"
					+ "|from\\s*[\"\u201C\u201D'\u2018\u2019\u00AB(\\[].+|from\\s[^()\\[\\]]*?\\b(soundtrack|motion picture|film|movie|series|musical|ost)\\b.*"
					+ "|recorded\\s+(live\\s+)?(at|in|from|for|on)\\s.+|bonus track");

	/** A version word ending the part after the dash ("Levels - Skrillex Remix"): that part is not a song name, so the dash is not "Artist - Song". */
	private static final Pattern VERSION_END = Pattern.compile(
			"(?i).*\\b(remix|mix|edit|version|reverb|sped up|slowed(\\s+down)?|remaster(ed)?(\\s+\\d{4})?)$");

	private static final String NOISE_WORD = "(?:official|oficial|music|video|v[iíÍ]deo|videoclipe?|clipe|audio|lyrics?|visuali[sz]er|hd|4k|mv|clip)";
	/** Noise words that are never a song name on their own ("Madonna - Music", "India.Arie - Video" are songs). */
	private static final String NOISE_ALONE = "(?:official|lyrics?|visuali[sz]er|hd|4k|mv)";
	/**
	 * " | Official Music Video" or " - Lyrics" at the end: only when every word of it is a noise word, and a single
	 * word only when it can't be a song name.
	 */
	private static final Pattern NOISE_TAIL = Pattern.compile(
			"(?i)\\s+[|\uFF5C" + DASHES + "]\\s+(?:" + NOISE_WORD + "(?:\\s+" + NOISE_WORD + ")+|" + NOISE_ALONE + ")$"
					// "| Премьера клипа 2021", "- הקליפ הרשמי!", "| فيديو كليب": two such words or more, as one alone may be the song, also
					// with a year ("ماجدة الرومي - كلمات 1991"); after a "|" the song has mostly been named ("- Song | Клип 2026")
					+ "|(?iu)\\s+[|\uFF5C" + DASHES + "]\\s+" + CLIP_WORDS + "(?:\\s+(?:" + CLIP_WORDS + "|песни|трека))+(?:\\s+\\d{4})?[!.]*$"
					+ "|(?iu)\\s+[|\uFF5C]\\s+" + CLIP_WORDS + "\\s+\\d{4}[!.]*$"
					// "Song / Artist\uFF1AMUSIC VIDEO", "Artist\u300ESong\u300F -MUSiC CLiP-"
					+ "|(?i)(?<=\\S)\\s*[:\uFF1A]\\s*(?:" + NOISE_WORD + "(?:\\s+" + NOISE_WORD + ")+|" + NOISE_ALONE + ")$"
					+ "|(?i)\\s+-" + NOISE_WORD + "(?:\\s+" + NOISE_WORD + ")+-$"
					// "official clip" with no spaced dash or bar in front of it: no song's name ends so. A sign before it goes too ("Song / קליפ
					// רשמי", "Song. Премьера клипа")
					+ "|(?iu)(?<=\\S)\\s*[/\\\\:.\u00B7\u2022" + DASHES + "]?\\s+(?:(?:ה?(?:ווידאו|וידאו|וידיאו)\\s+)?ה?קליפ\\s+ה?רשמי"
					+ "|официальн(?:ый\\s+(?:видео)?клип|ое\\s+видео)|премьера\\s+(?:видео)?клипа"
					+ "|(?:ال)?[فڤ]يديو\\s+(?:ال)?كليب(?:\\s+(?:(?:ال)?رسم[يى]|حصر[يى]))?|(?:ال)?كليب\\s+(?:ال)?رسم[يى])(?:\\s+\\d{4})?[!.]*$");
	/** "Song | Name" with a song in Hebrew, Arabic or Cyrillic letters: Latin letters after the bar ("| 2020 | Name" too) are the artist or the song once more. */
	private static final Pattern LATIN_AFTER_BAR = Pattern.compile(
			"(?<=[\\p{IsHebrew}\\p{IsArabic}\\p{IsCyrillic}][)\\]!?.\"'\u201D]{0,3})\\s+[|\uFF5C]\\s+[^\\p{IsHebrew}\\p{IsArabic}\\p{IsCyrillic}]*$");
	/** Another recording or another singer, named after the bar. */
	private static final Pattern OTHER_AFTER_BAR = Pattern.compile("(?i)\\b(?:remix|mix|cover|karaoke|instrumental|mashup|acapella|part|pt|vol)\\b");

	/** Words after the song in those languages for another recording: {@link #OTHER_RECORDING}'s, "without a voice", "only music", a mix, played faster or slower. */
	private static final Pattern OTHER_AFTER_SONG = Pattern.compile("(?iu)" + OTHER_RECORDING
			+ "|(?<![\\p{L}\\p{M}])(?:микс|ميكس|מיקס|عزف)(?![\\p{L}\\p{M}])|ускорен|замедлен|بدون\\s+صوت|موسيقى\\s+فقط");
	/** What a title that names its song twice has between its two sides: a bar (also typed as "\u2502" or "I"), a slash or a dash. */
	private static final Pattern SIDE_GAP = Pattern.compile("\\s*([|\uFF5C\u2502])\\s*|\\s+(I)\\s+|\\s*/\\s*|\\s+[" + DASHES + "]\\s+");
	/** A year in brackets ending a title's first side: "Song (2024) / ...", "Song [2020] | ...". */
	private static final Pattern YEAR_END = Pattern.compile("\\s*[(\\[]\\s*\\d{4}\\s*[)\\]]$");

	/**
	 * " / THE FIRST TAKE" after the song in "Artist - Song / THE FIRST TAKE", the show's name, as are " / THE FIRST TAKE FES" and
	 * " / THE HOME TAKE": not part of the song's name. Only after a slash: "Band - The First Take" is a song.
	 */
	private static final Pattern TAKE_SHOW = Pattern.compile("(?i)(?:\\s+/|\\s*\uFF0F)\\s*the\\s+(?:first|home)\\s+take\\b.*$");

	/**
	 * "(feat. X)", "[ft. X]", "(with X)", "(prod. X)", also in fullwidth brackets and 【】, and with no space after the dot, as
	 * Vocaloid songs credit their voice: "(feat.初音ミク)".
	 */
	private static final Pattern GUEST_BRACKETS = Pattern.compile(
			"\\s*[(\\[\uFF08\uFF3B\u3010\u3014]\\s*(?:(?:feat|ft|prod)\\.\\s*(?=[^\\s)\\]\uFF09\uFF3D\u3011\u3015])|(?:feat|ft|featuring|with|prod)[\\s\uFF1A:]|при\\s+уч(?:\\.|астии\\s)|בהשתתפות\\s|بمشاركة\\s)"
					+ "[^)\\]\uFF09\uFF3D\u3011\u3015]*[)\\]\uFF09\uFF3D\u3011\u3015]",
			Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
	/** "Song feat. X" at the end, up to a bracket or a spaced dash after it ("Song feat. X (Remix)" is the remix), also "Song feat.初音ミク" (no space after the dot) and "Song ft X". */
	private static final Pattern GUEST_TAIL = Pattern.compile(
			"(?<=\\S)\\s+(?:(?:feat|ft)\\.\\s*|(?:ft|featuring)\\s+)\\S.*?(?=\\s+[(\\[\uFF08\uFF3B\u3010\u3014]|\\s+[" + DASHES + "]\\s|$)",
			Pattern.CASE_INSENSITIVE);

	/** A record label's channel by its name: it is never the singer. */
	private static final Pattern LABEL_CHANNEL = Pattern.compile("(?i)\\b(?:records|recordings|entertainment|fueled by ramen)\\b");
	/** "Band: Song", with no bracket in front of the colon. */
	private static final Pattern BAND_COLON = Pattern.compile("([^:\uFF1A()\\[\\]\u3010\u3011]*[^\\s:\uFF1A()\\[\\]\u3010\u3011])\\s*(?::\\s|\uFF1A)\\s*(\\S.*)");

	/** A quote mark that opens a quote, in front of a word: what follows it is the song's name, a colon in it too. */
	private static final Pattern OPENED_QUOTE = Pattern.compile("[\u300C\u300E\u2018\u201C]|(?:^|\\s)['\"]");

	private TitleCleaner() {
	}

	/**
	 * The longest title or artist the patterns look at. Titles come from music players and lyrics sites, and some
	 * patterns here backtrack a lot on a long text with an unclosed bracket; real titles are far shorter.
	 */
	public static final int MAX_TEXT = 200;

	/** {@code s} cut to {@link #MAX_TEXT}, never in the middle of a surrogate pair. */
	public static String capped(String s) {
		if (s.length() <= MAX_TEXT) {
			return s;
		}
		int end = Character.isHighSurrogate(s.charAt(MAX_TEXT - 1)) ? MAX_TEXT - 1 : MAX_TEXT;
		return s.substring(0, end);
	}

	/**
	 * The artist without a channel's "- Topic", "VEVO" or " Official" at its end, nor "the official channel" in {@link #CHANNEL_NOISE}'s languages. The pattern reads only the last
	 * {@link #MAX_TEXT} chars, but a longer credit (a charity single's dozen names) is kept whole: it is what the player
	 * says, and a song's saved timing is keyed by it.
	 */
	private static String withoutArtistNoise(String artist) {
		int head = Math.max(0, artist.length() - MAX_TEXT);
		String end = ARTIST_NOISE.matcher(artist.substring(head)).replaceAll("");
		return (artist.substring(0, head) + CHANNEL_NOISE.matcher(end).replaceAll(" ")).trim();
	}

	/** A web stream's address (a radio station's), not a file's ("file://"), a music app's ("spotify:") or none. */
	private static final Pattern STREAM = Pattern.compile("(?i)(https?|mms[htu]?|rtsp|rtmp|icyx?)://");
	/** A spaced dash: "Artist - Song" in a stream's title, "Song - Instrumental" in Spotify's. */
	static final Pattern SPACED_DASH = Pattern.compile("\\s+[" + DASHES + "]\\s+");
	/**
	 * "01" in "01 - Intro.mp3", a file a web server sends under its own name: a track number, not an artist. Up to two digits
	 * or a leading 0; a station plays bands called "311" or "112", so three digits are a name.
	 */
	private static final Pattern TRACK_NUMBER = Pattern.compile("0\\d{0,2}|\\d{1,2}");
	/** A dash or an underscore that touches a file's number or its name: "001-Song", "01_Song", "01- Song". A digit after it makes one number: "01-02". */
	private static final String TOUCHING = "\\s*[_" + DASHES + "]\\s*(?=[^\\s\\d_" + DASHES + "])";
	/**
	 * A track number in front of a song file's name: "01 - ", "3. ", or "03 " or "03-" with a leading 0. Up to two digits or a leading 0,
	 * as {@link #TRACK_NUMBER}: "311 - Amber" is by the band 311. A number followed by a space alone, with no leading 0, is the
	 * title's own ("99 Balloons"), and so is a lone "0" ("0 to 100"), and one a dash joins to the name ("99-Problems", "50-50").
	 */
	private static final Pattern FILE_TRACK_NUMBER = Pattern.compile("(?:0\\d{0,2}|\\d{1,2})(?:\\.\\s+|\\s+[" + DASHES + "]\\s+)"
			+ "|0\\d{1,2}" + TOUCHING + "|0\\d{1,2}\\s+");
	/**
	 * A multi-disc album's disc and track number in front of a song file's name: "101 - " is disc 1, track 01, and "311. " disc 3,
	 * track 11. Only where a reader can tell the file is on such an album ({@link #fileSong(String, String, boolean)}): alone,
	 * "311 - Amber" is by the band 311, and "100-Year Winter" is a song.
	 */
	private static final Pattern FILE_DISC_TRACK = Pattern.compile("[1-9]\\d{2}(?:\\.\\s+|\\s+[" + DASHES + "]\\s+|" + TOUCHING + ")");
	/** {@link #FILE_DISC_TRACK} with its dash touching the number or the name. */
	private static final Pattern FILE_DISC_TRACK_TOUCHING = Pattern.compile("[1-9]\\d{2}(?!\\s+[" + DASHES + "]\\s)" + TOUCHING);

	/**
	 * The {artist, title} of a song named after its file, {@code name} being the file's name without its ending and
	 * {@code artist} the artist the player sent ("" for none). A track number in front goes ("01 - Band - Song", "03. Song",
	 * "03 Song"); with no artist sent, "Band - Song" is "Song" by "Band". The Linux and Windows readers both read a file this way.
	 * Three digits in front are a band's name ("311 - Amber"); see the next method for a multi-disc album's "101 - Song".
	 */
	static String[] fileSong(String name, String artist) {
		return fileSong(name, artist, false);
	}

	/**
	 * As above, {@code discTracks} saying the file is on a multi-disc album whose files are numbered disc first, so that three
	 * digits in front are its disc and track ("101 - Song") and go too.
	 */
	static String[] fileSong(String name, String artist, boolean discTracks) {
		String title = name.strip();
		Matcher number = FILE_TRACK_NUMBER.matcher(title);
		if (!number.lookingAt() && discTracks) {
			number = FILE_DISC_TRACK.matcher(title);
		}
		if (number.lookingAt() && !title.substring(number.end()).isBlank()) {
			title = title.substring(number.end()).strip();
		}
		if (artist.isEmpty()) {
			String[] parts = SPACED_DASH.split(title, 2);
			if (parts.length == 2 && !parts[0].isBlank() && !parts[1].isBlank()) {
				return new String[] {parts[0].strip(), parts[1].strip()};
			}
		}
		return new String[] {artist, title};
	}

	/**
	 * Whether three digits in front of a song file's name touch it ("100-Year Winter", "100-Last Song"). Only the file's folder
	 * tells a track from a song's own name then, so a reader that doesn't know the folder leaves the name whole.
	 */
	static boolean touchingDiscTrack(String name) {
		return FILE_DISC_TRACK_TOUCHING.matcher(name.strip()).lookingAt();
	}

	/**
	 * The three digits a song file's name starts with as a disc and track number would ("101" in "101 - Song.mp3" or "101-Song.mp3"), or null.
	 * A reader that knows the file's folder compares them with its other files' to tell a disc's numbering from a band's name.
	 */
	static @Nullable String discTrack(String fileName) {
		String name = fileName.strip();
		Matcher number = FILE_DISC_TRACK.matcher(name);
		return number.lookingAt() && !name.substring(number.end()).isBlank() ? name.substring(0, 3) : null;
	}

	/** A song file's track number written with three digits and a 0 in front: "001 - Song.mp3", "012. Song.mp3", "099 Song.mp3", "001-Song.mp3". */
	private static final Pattern FILE_PADDED_TRACK = Pattern.compile("0\\d{2}(?:\\.\\s|[\\s_" + DASHES + "])\\s*\\S");

	/** Whether a file is numbered with three digits and a 0 in front, so that "100 - Song.mp3" beside it is track 100. */
	static boolean paddedTrack(String fileName) {
		return FILE_PADDED_TRACK.matcher(fileName.strip()).lookingAt();
	}

	/** The fewest letters and digits of a station's name looked for in its server's: "Live" is in many a "live.example.com". */
	private static final int STATION_NAME_MIN = 5;

	/**
	 * A stream's server ("stream.radioparadise.com"), which {@link #stationNamed} checks. Only the server's name counts: a file's
	 * path names its artist ("/music/Daft Punk/...", Spotify's own "/local/Daft Punk/...").
	 */
	private static String server(String uri) {
		return capped(uri.substring(uri.indexOf("://") + 3)).split("[/?#]", 2)[0];
	}

	/**
	 * Whether {@code station}, a stream's server, is named for {@code name}, as
	 * "stream.radioparadise.com" is for "Radio Paradise": a title "Radio Paradise - Commercial-free" is then the station's, not a
	 * song by an artist of that name.
	 */
	private static boolean stationNamed(String name, String station) {
		String k = key(name);
		return k.length() >= STATION_NAME_MIN && key(station).contains(k);
	}

	/**
	 * A radio word or a frequency in a station's name: "FM", "Radio", "Stream", "98.7", "101.5 MHz". Taken out of the name, what
	 * is left is what the station calls itself ("North Wave" for "North Wave FM 101.5").
	 */
	private static final Pattern RADIO_WORD = Pattern.compile("(?iu)(?<![\\p{L}\\p{N}])(?:r[a\u00E1]dio|fm|am|dab\\+?|hd|stream"
			+ "|online|web|internet|\\d+(?:[.,]\\d+)?\\s*(?:fm|am|mhz|khz)?)(?![\\p{L}\\p{N}])");

	/** A {@link #RADIO_WORD} no band's name ends in: a bare number may be its own ("Sum 41"), a frequency ("98.7", "101 FM") isn't. */
	private static final Pattern SURE_RADIO_WORD = Pattern.compile("(?iu)(?<![\\p{L}\\p{N}])(?:r[a\u00E1]dio|fm|am|dab\\+?|hd|stream"
			+ "|online|web|internet|\\d+[.,]\\d+|\\d+(?:[.,]\\d+)?\\s*(?:fm|am|mhz|khz))(?![\\p{L}\\p{N}])");

	/** {@code name}'s key without its radio words and frequencies. */
	private static String bareStationKey(String name) {
		return key(RADIO_WORD.matcher(capped(name)).replaceAll(" "));
	}

	/**
	 * Whether {@code name}, a stream line's first part, is the station {@code station}'s own name (on the Mac, where Music names
	 * the station): the same name, or one that says itself it is a station's and differs only in the radio words or the
	 * frequency ("North Wave FM" on "North Wave FM 101.5"). A bare "Queen" on "Queen Radio" or "Exclusively Queen" is the band it
	 * plays: a slogan read as a song costs nothing, but a song read as a slogan finds no lyrics.
	 */
	private static boolean isStation(String name, String station) {
		String k = key(name);
		if (!k.isEmpty() && k.equals(key(station))) {
			return true;
		}
		String bare = SURE_RADIO_WORD.matcher(capped(name)).find() ? bareStationKey(name) : "";
		return !bare.isEmpty() && bare.equals(bareStationKey(station));
	}

	/**
	 * A web radio station's "Artist - Song" line as {artist, song}, or null when it is no such line: no spaced dash, a version
	 * after it ("Lantern Weather - Live"), or the station's own line ("Radio Paradise - Main Mix", when the stream's server
	 * {@code server} is named for its first part). A track number in front ("01 - Intro") names no artist: {"", "Intro"}. For
	 * Linux and Windows, which know the stream's address.
	 */
	static String @Nullable [] streamSplit(String line, String server) {
		return streamSplit(line, part -> stationNamed(part, server));
	}

	/**
	 * {@link #streamSplit(String, String)} on the Mac, where Music gives the station's own name {@code station} and no address:
	 * the line is the station's own ("North Wave FM - Only Good Songs") only when its first part is that name (see
	 * {@link #isStation}), so a station named after the band it plays ("Exclusively Queen") still splits its songs.
	 */
	static String @Nullable [] stationStreamSplit(String line, String station) {
		return streamSplit(line, part -> isStation(part, station));
	}

	private static String @Nullable [] streamSplit(String line, Predicate<String> stationsOwn) {
		// Looked for in the first MAX_TEXT letters only, as every pattern here: over a long run of spaces it takes time in the square
		Matcher dash = SPACED_DASH.matcher(line).region(0, capped(line).length());
		String[] parts = dash.find() ? new String[] {line.substring(0, dash.start()), line.substring(dash.end())} : new String[0];
		if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank()) {
			return null;
		}
		String tag = capped(parts[1].strip()); // the same for the song's part, which is still all of the line
		if (VERSION_TAG.matcher(tag).matches() || versionEnd(tag)) {
			return null;
		}
		// a track number goes, as from the Linux reader's file names, and names no artist
		if (TRACK_NUMBER.matcher(parts[0].strip()).matches()) {
			return new String[] {"", parts[1].strip()};
		}
		return stationsOwn.test(parts[0]) ? null : new String[] {parts[0].strip(), parts[1].strip()};
	}

	public static Track clean(Track track) {
		String title = track.title();
		String artist = withoutArtistNoise(track.artist());

		if (browser(track.player())) {
			String raw = capped(title).trim();
			Matcher again = NAME_AFTER_CLIP.matcher(raw);
			title = again.find() && DASH.matcher(raw.substring(0, again.start())).find()
					? raw.substring(0, again.start()) + " | " + again.group(1) : withBarAfterTag(raw);
			title = withoutNoise(title).trim();
			title = NOISE_TAIL.matcher(title).replaceFirst("").trim();
			// video words in brackets or after a "|" ("Artist 'Song' (Official Video)") say a quoted song is the video's
			boolean videoTag = !title.equals(raw);
			title = TAKE_SHOW.matcher(title).replaceFirst("").trim();
			// "Topic" channels already give the real artist and song.
			boolean topic = TOPIC.matcher(track.artist()).matches();
			// A video names no album; a music site does, and its titles are releases, with no series or singer tag in front
			String producer = null;
			if (!topic && track.album().isBlank()) {
				String[] tagged = withoutFrontTag(title);
				title = tagged[0];
				producer = tagged[1];
			}
			String[] parts = DASH.split(title, 2);
			// "Artist - Song" video titles; the channel name is usually not the real artist.
			String channel = key(artist);
			// On the artist's own channel "Artist - Live" is a song called "Live", not Spotify's "Song - Live" in a browser. A video
			// names no album; a music site does, and there "Band - 2015 Remaster" by that band is the band's song called "Band"
			boolean channelFirst = parts.length == 2 && track.album().isBlank() && isChannel(parts[0], channel, artist);
			// A cover's singer is not the song's artist: a video only, as a music site's or a Topic channel's cover is a release
			String[] cover = topic || !track.album().isBlank() ? null : coverSong(title, channel);
			if (cover != null) {
				artist = cover[0];
				title = cover[1];
			} else if (producer != null) {
				artist = producer;
			} else if (!topic && track.album().isBlank() && bracketedSong(title, channel, artist, videoTag) instanceof String[] named) {
				artist = named[0];
				title = named[1];
			} else if (parts.length == 2 && !parts[0].isBlank() && !parts[1].isBlank() && !topic
					&& (channelFirst || !VERSION_TAG.matcher(parts[1].trim()).matches() && !versionEnd(parts[1].trim()))) {
				// "Song | Artist" on the artist's own channel: the channel names the second part, so that is the artist. A video's
				// "《Song》 - Artist" on any channel: the marks say the first part is the song (when the second has none)
				boolean markedFirst = track.album().isBlank() && !channelFirst && marksSong(parts[0].trim(), channel)
						&& !marksSong(parts[1].trim(), channel);
				// "Song - Artist | Artist's Latin name": the side in front is the one the song is in too
				String second = firstSide(parts[1].trim());
				boolean songFirst = markedFirst || isChannel(second, channel, artist) && !isChannel(parts[0], channel, artist);
				artist = markedFirst ? parts[1].trim() : songFirst ? second : parts[0].trim();
				String song = unquoted(parts[songFirst ? 0 : 1].trim());
				// a video's "Artist - 《Song》": the marks go as quotes do; a music site's release keeps the name it gives
				title = track.album().isBlank() ? unmarked(song, channel) : song;
			} else if (!topic) {
				String[] quoted = quotedSong(title, videoTag);
				// "Song / Artist" from a video only: a music site names an album, and its "Love / Hate" is a song's own name
				if (quoted == null && track.album().isBlank()) {
					quoted = slashSong(title, channel);
				}
				if (quoted == null && track.album().isBlank()) {
					quoted = colonSong(title, channel, artist, videoTag);
				}
				if (quoted != null) {
					artist = quoted[0];
					title = quoted[1];
				}
			}
		} else if (artist.isEmpty() && STREAM.matcher(track.uri()).lookingAt()) {
			// A web radio stream in VLC or mpv: the title is what the station plays, "Artist - Song", and there is no artist. A
			// station its server is named for ("Radio Paradise - Commercial-free") is no artist
			if (streamSplit(title, server(track.uri())) instanceof String[] split) {
				artist = split[0];
				title = split[1];
			}
		}
		if (title.equals(track.title()) && artist.equals(track.artist())) {
			return track;
		}
		return new Track(title, artist, track.album(), track.lengthMs(), track.artUrl(), track.player(), track.uri());
	}

	/** A bracket in front of the rest of the title: its words in group 1, the rest in group 2. */
	private static final Pattern FRONT_BRACKET = Pattern.compile(
			"[(\\[\uFF08\uFF3B\u3010\u3014]([^)\\]\uFF09\uFF3D\u3011\u3015]*)[)\\]\uFF09\uFF3D\u3011\u3015]\\s*(\\S.*)");
	/**
	 * {@link #FRONT_BRACKET} for a singer's name in front of a cover: a full-width bracket may touch the song ("\u3010Name\u3011Song"), but a
	 * plain "(" or "[" must be followed by a space or another bracket: "(G)I-DLE - TOMBOY" starts with a group's own name, whose
	 * bracket is part of it.
	 */
	private static final Pattern FRONT_SINGER = Pattern.compile(
			"[(\\[\uFF08\uFF3B\u3010\u3014]([^)\\]\uFF09\uFF3D\u3011\u3015]*)[)\\]\uFF09\uFF3D\u3011\u3015]"
					+ "(?:(?<=[\uFF09\uFF3D\u3011\u3015])|(?=[\\s(\\[\uFF08\uFF3B\u3010\u3014]))\\s*(\\S.*)");
	/**
	 * A series tag in front of the artist: "[STATION]", "[SM STATION]", "[STATION X 0]" (SM Entertainment's SM STATION). Only a
	 * bracket that starts with it: "[Gas Station]" or "[Space Station Live]" may be part of the song's own name.
	 */
	private static final Pattern SERIES_TAG = Pattern.compile("(?i)\\s*(sm\\s+)?station\\b.*");
	/**
	 * What a Vocaloid song's bracket names: its singing voice. Each name alone, several joined with "\u30FB", "&", "\u00D7", "/", a comma or
	 * "+"; compared with {@link #key}, so case and spaces do not matter.
	 */
	private static final Pattern VOICE_SPLIT = Pattern.compile("\\s*[\u30FB&\uFF06\u00D7/\uFF0F,\u3001+]\\s*");
	private static final Set<String> VOICES = Set.of("\u521D\u97F3\u30DF\u30AF", "\u30DF\u30AF", "hatsunemiku", "miku", "\u93E1\u97F3\u30EA\u30F3", "\u93E1\u97F3\u30EC\u30F3",
			"\u93E1\u97F3\u30EA\u30F3\u30EC\u30F3", "\u93E1\u97F3\u30EA\u30F3\u30FB\u30EC\u30F3", "kagaminerin", "kagaminelen", "\u5DE1\u97F3\u30EB\u30AB", "megurineluka", "gumi", "megpoid",
			"\u30B0\u30DF", "meiko", "kaito", "\u91CD\u97F3\u30C6\u30C8", "kasaneteto", "\u53EF\u4E0D", "kafu", "\u7D50\u6708\u3086\u304B\u308A", "yuzukiyukari", "\u30EC\u30F3", "\u30EA\u30F3", "\u30EB\u30AB", "luka");
	/** A bracket after a Vocaloid song that is no producer's name: a tag for the song, its kind or its video. */
	private static final Pattern NOT_PRODUCER = Pattern.compile(
			"(?i).*(\u30AA\u30EA\u30B8\u30CA\u30EB|original|\u30DC\u30AB\u30ED|\u30DC\u30FC\u30AB\u30ED|vocaloid|\u65B0\u66F2|\u66F2|\u7248|\\bver\\b|\\bmv\\b|\\bpv\\b|3d|\u6B4C|cover|\u30AB\u30D0\u30FC|feat|\u30D5\u30A3\u30FC\u30C1\u30E3\u30EA\u30F3\u30B0|\u5B57\u5E55|\u8abf\u6559"
					+ "|\\b(?:remix|mix|edit|version|acoustic|english|piano|short|full|live|arrange|instrumental|inst|karaoke|off[ -]?vocal)\\b|\u30A2\u30EC\u30F3\u30B8|\u30D4\u30A2\u30CE|\u82F1\u8A9E|\u30E9\u30A4\u30D6|\u30EA\u30DF\u30C3\u30AF\u30B9|\u30A4\u30F3\u30B9\u30C8|\u30AB\u30E9\u30AA\u30B1).*");

	/**
	 * Whether the bracket after a Vocaloid song names no producer: a tag word of {@link #NOT_PRODUCER}, or a version the title
	 * patterns already know ("Remix", "Live", "Instrumental", "Karaoke", "Skrillex Remix").
	 */
	private static boolean notProducer(String who) {
		return NOT_PRODUCER.matcher(who).matches() || VERSION_TAG.matcher(who).matches() || VERSION_END.matcher(who).matches()
				|| NO_VOCALS.matcher(who).find();
	}

	/** Whether the bracket's words only name Vocaloid singing voices. */
	private static boolean voices(String words) {
		boolean any = false;
		for (String name : VOICE_SPLIT.split(words.strip())) {
			// the names are written here in their own characters, which key() folds ("鏡" to "镜"), so both sides go through it
			String named = key(name);
			if (VOICES.stream().noneMatch(voice -> key(voice).equals(named))) {
				return false;
			}
			any = true;
		}
		return any;
	}

	/**
	 * A video title without its tag in front: a series tag ("[STATION] Artist - Song"), or the Vocaloid voice a Nico-style title
	 * names first ("\u3010\u521D\u97F3\u30DF\u30AF\u3011Song\u3010Producer\u3011": the voice sings, the bracket after the song names the producer, the song's
	 * artist). {title, producer}: the producer only when such a bracket was there and was cut off too, else null (a tag bracket there, like \u3010\u30AA\u30EA\u30B8\u30CA\u30EB\u66F2\u3011, goes without one). Another front
	 * bracket stays: it may be the song's own name.
	 */
	private static String[] withoutFrontTag(String title) {
		Matcher front = FRONT_BRACKET.matcher(title);
		if (!front.matches()) {
			return new String[] {title, null};
		}
		String rest = front.group(2).strip();
		if (SERIES_TAG.matcher(front.group(1)).matches()) {
			return new String[] {rest, null};
		}
		if (!voices(front.group(1))) {
			return new String[] {title, null};
		}
		Matcher last = LAST_BRACKET.matcher(rest);
		if (last.find() && last.start() > 0) {
			String who = last.group(1).strip();
			if (notProducer(who)) {
				return new String[] {rest.substring(0, last.start()).strip(), null}; // a tag ("\u3010\u30AA\u30EA\u30B8\u30CA\u30EB\u66F2\u3011"): goes, names no producer
			}
			if (!who.isEmpty() && !voices(who)) {
				return new String[] {rest.substring(0, last.start()).strip(), who};
			}
		}
		return new String[] {rest, null};
	}

	/** Quote marks a video title may put around its song's name: each opening one, and at the same place its closing one. */
	private static final String OPEN_QUOTES = "\u300C\u300E'\u2018\"\u201C";
	private static final String CLOSE_QUOTES = "\u300D\u300F'\u2019\"\u201D";
	/** What follows a video's quoted song name: "Official MV", "Music Video", "M/V", "公式MV" (official MV). */
	private static final Pattern VIDEO_WORDS = Pattern.compile(
			"(?i)(?:(?:official|music|video|audio|lyrics?|mv|m/v|pv|clip|hd|4k|visuali[sz]er|performance|公式|官方)\\s*)+");
	/** "MV" between the artist and the quoted song ("Artist MV\u300CSong\u300D"). */
	private static final Pattern MV_BEFORE = Pattern.compile("(?i)\\s+(?:mv|m/v|pv)$");

	/**
	 * Where the quote opened at {@code open} closes, or -1. Corner brackets close at their own mark; a quote mark closes only
	 * where a space, a bracket or the end follows, as an apostrophe inside a word ("Don't") is no closing quote.
	 */
	private static int closingQuote(String title, int open) {
		int kind = OPEN_QUOTES.indexOf(title.charAt(open));
		char close = CLOSE_QUOTES.charAt(kind);
		for (int at = title.indexOf(close, open + 1); at >= 0; at = title.indexOf(close, at + 1)) {
			if (kind < 2 || at + 1 == title.length() || Character.isWhitespace(title.charAt(at + 1))
					|| "([\uFF08\uFF3B\u3010\u3014".indexOf(title.charAt(at + 1)) >= 0) {
				return at;
			}
		}
		return -1;
	}

	/** Whether what follows a quoted song name is only video words and brackets ("Official MV", "MV (TV Anime ...)"). */
	private static boolean onlyVideoWords(String rest) {
		String words = ANY_BRACKET.matcher(rest).replaceAll(" ").strip();
		return words.isEmpty() || VIDEO_WORDS.matcher(words).matches();
	}

	/**
	 * A video title that quotes its song, as K-pop and J-pop videos do: "Artist 'Song' Official MV", "Artist\u300CSong\u300D Music
	 * Video", "Artist MV\u300CSong\u300D". The artist comes before the quotes, and only video words and brackets after them; a
	 * video word must be there (or "MV" before the quotes, or {@code videoTag}: video words in brackets the title had, as in
	 * "Artist 'Song' (Official MV)"), so "Song 'Subtitle'" stays a song's name. {artist, song}, or null.
	 */
	private static String @Nullable [] quotedSong(String title, boolean videoTag) {
		for (int open = 1; open < title.length(); open++) {
			int kind = OPEN_QUOTES.indexOf(title.charAt(open));
			// a quote mark opens only after a space: in "N'" or "Don't" it is an apostrophe
			if (kind < 0 || kind >= 2 && !Character.isWhitespace(title.charAt(open - 1))) {
				continue;
			}
			int close = closingQuote(title, open);
			if (close < 0) {
				continue;
			}
			String artist = title.substring(0, open).strip();
			String song = title.substring(open + 1, close).strip();
			String rest = title.substring(close + 1);
			Matcher mv = MV_BEFORE.matcher(artist);
			boolean mvBefore = mv.find();
			if (mvBefore) {
				artist = artist.substring(0, mv.start()).strip();
			}
			boolean videoWord = !ANY_BRACKET.matcher(rest).replaceAll(" ").isBlank();
			if (!artist.isEmpty() && !song.isEmpty() && onlyVideoWords(rest) && (videoWord || mvBefore || videoTag)) {
				// "Artist: 'Song'"
				return new String[] {artist.endsWith(":") || artist.endsWith("\uFF1A") ? artist.substring(0, artist.length() - 1).strip() : artist, song};
			}
		}
		return null;
	}

	/** "Artist【Song】rest", as Chinese uploads name their videos. */
	private static final Pattern BRACKETED_SONG = Pattern.compile("([^【】]+)【([^【】]+)】([^【】]*)");
	/**
	 * "Artist《Song》rest" and "Artist〈Song〉rest": 《》 are the Chinese marks round a work's name, and 〈〉 are used the same way in
	 * some Chinese and Korean titles. Unlike 【】 they are never a tag's or a singer's brackets.
	 */
	private static final List<Pattern> TITLE_MARKED_SONG = List.of(
			Pattern.compile("([^《》【】]+)《([^《》]+)》([^《》【】]*)"),
			Pattern.compile("([^〈〉【】]+)〈([^〈〉]+)〉([^〈〉【】]*)"));
	/**
	 * "【Artist】《Song》rest" and "【Artist】〈Song〉rest": the singer in 【】 right before the song in its marks. The bracket may be a
	 * tag instead ("【首播】《Song》MV"), which {@link #namesArtist} tells.
	 */
	private static final List<Pattern> FRONT_ARTIST_MARKED = List.of(
			Pattern.compile("【([^【】]+)】\\s*《([^《》]+)》([^《》【】]*)"),
			Pattern.compile("【([^【】]+)】\\s*〈([^〈〉]+)〉([^〈〉【】]*)"));
	/** A year in a bracket ("【2024】", "【2024年】"): a tag, no singer. */
	private static final Pattern YEAR_TAG = Pattern.compile("\\d{4}\\s*年?");
	/**
	 * The site, chart or playlist a Chinese upload names in 【】 before the song, in Simplified and Traditional: 抖音 (Douyin), TikTok,
	 * 快手, the music apps 网易云(音乐), QQ音乐, 酷狗 and 酷我, B站 and bilibili, 热门 (trending), 热歌 (hit songs), 新歌 (new songs), 推荐
	 * (picks), 华语 (Chinese-language), 经典 (classics), 怀旧 (oldies), 无损 (lossless), 高音质 and Hi-Res, 中文歌曲 (Chinese songs), 车载
	 * (for the car), DJ, 伤感 (sad), 治愈 (soothing). Add a new tag word here.
	 */
	private static final String PLATFORM_WORDS = "抖音|tiktok|快手|网易云(?:音乐)?|網易雲(?:音樂)?|qq音[乐樂]|酷狗(?:音[乐樂])?|酷我(?:音[乐樂])?"
			+ "|b站|bilibili|[热熱][门門]|[热熱]歌|新歌|推[荐薦]|[华華][语語]|[经經]典|[怀懷][旧舊]|[无無][损損]|高音[质質]|hi-?res|中文歌曲"
			+ "|[车車][载載]|dj|[伤傷]感|治[愈癒]";
	/**
	 * The language or the version a Chinese upload names in 【】 before the song, in Simplified and Traditional: 粤语 (Cantonese),
	 * 国语 (Mandarin), 闽南语 and 台语 (Hokkien), 英文 and 英语 (English), 日语, 韩语, 现场 (live), 纯享 (the singing alone), 独家
	 * (exclusive), 首发 (first release), 原唱 (the original singer), 男声 and 女声 (a man's or a woman's voice), 伴唱 (backing vocals),
	 * 钢琴 (piano), 吉他 (guitar), KTV and 卡拉OK (karaoke). Add a new tag word here.
	 */
	private static final String LANGUAGE_VERSION_WORDS = "[粤粵][语語]|[国國][语語]|[闽閩]南[语語]|台[语語]|英文|英[语語]|日[语語]|[韩韓][语語]"
			+ "|[现現][场場]|[纯純]享|[独獨]家|首[发發]|原唱|[男女][声聲]|伴唱|[钢鋼]琴|吉他|ktv|卡拉ok";
	/** A place in a chart or a list: "1", "No.1", "TOP10", "#1", "第1名". */
	private static final String RANK = "\\d+|no\\.?\\s*\\d+|top\\s*\\d+|#\\s*\\d+|第\\s*\\d+\\s*名";
	/**
	 * A bracket of nothing but {@link #PLATFORM_WORDS}, {@link #LANGUAGE_VERSION_WORDS} and ranks ("抖音", "抖音热歌", "TikTok热门",
	 * "2024新歌", "TOP10", "粤语", "粤语 现场", "粤语×现场", "抖音 x 热歌"): never a singer, not even on a channel that holds its name.
	 * An "x" joins two tags only as a word of its own, so "X1" stays a name.
	 */
	private static final Pattern PLATFORM_TAG = Pattern.compile("(?i)(?>\\s*(?:[·•|/+&、,，\u00D7]|\\bx\\b)?\\s*(?:" + PLATFORM_WORDS + "|" + LANGUAGE_VERSION_WORDS
			+ "|" + RANK + "))+\\s*"); // atomic: a long run of digits is one rank, not split ways
	/** The rest after 】 when it is only about the video: "Official MV", "官方完整版", "動態歌詞", "Lyrics", "Lyric Video", "歌词 Lyrics". */
	private static final Pattern VIDEO_REST = Pattern.compile(
			"(?i)(?:\\s*(?:official|music|video|lyrics?|mv|m/v|hd|4k|官方版?|正式版?|首播|完整版|高清版?|超清版?|[動动][態态]歌[詞词]版?|歌[詞词]版?))+");
	/** A bracket that names what the song is from, a version or a cover, not the song itself. */
	private static final Pattern NOT_SONG = Pattern.compile("(?i)主[題题]曲|片[尾頭头]曲|插曲|主題歌|\\bost\\b|版$|翻唱|翻自|\\bcover\\b");
	/**
	 * A song's Chinese name with its English one behind it ("唯一 The One"): group 1 is the Chinese name. One English word
	 * may be part of the name ("我的 Baby"), so it takes two or more.
	 */
	private static final Pattern WITH_ENGLISH = Pattern.compile(
			"(\\p{IsHan}{2,})\\s+[\\p{IsLatin}\\p{Nd}'’,.!?&-]+(?:\\s+[\\p{IsLatin}\\p{Nd}'’,.!?&-]+)+");
	/** 《Song》 or 〈Song〉 starting a title or the part after its dash: the song in group 1, what follows the marks in group 2. */
	private static final List<Pattern> MARKED_FIRST = List.of(
			Pattern.compile("《([^《》]+)》([^《》【】]*)"),
			Pattern.compile("〈([^〈〉]+)〉([^〈〉【】]*)"));
	/** A dash or bar ending the artist before a bracketed song ("Artist - 《Song》 MV"): it only says the song comes next. */
	private static final Pattern DASH_BEFORE = Pattern.compile("\\s+[" + DASHES + "|\uFF5C_]$");
	/** A dash or bar between a song in marks and its artist ("《Song》 - Artist"). */
	private static final Pattern DASH_AFTER = Pattern.compile("^[" + DASHES + "|\uFF5C_]\\s*");
	/** {@link #VIDEO_REST}'s video words ending a title ("《Song》Artist 官方MV"). */
	private static final Pattern VIDEO_REST_END = Pattern.compile("(?:" + VIDEO_REST.pattern() + ")$");

	/**
	 * A video title "Artist【Song】Official MV" or "Artist《Song》MV": {artist, song}, or null. Only when nothing but video words
	 * follows the bracket (or they were in brackets already cut, {@code videoTag}). Japanese and Korean titles use 【】 for tags and
	 * singers, so a 【】 title with kana or Hangul is left alone, as is one where the channel names the bracket.
	 */
	private static String @Nullable [] bracketedSong(String title, String channel, String channelName, boolean videoTag) {
		Matcher m = BRACKETED_SONG.matcher(title);
		if (m.matches()) {
			if (title.codePoints().anyMatch(TitleCleaner::kanaOrHangul)) {
				return null;
			}
		} else {
			m = null;
			for (Pattern marks : TITLE_MARKED_SONG) {
				Matcher marked = marks.matcher(title);
				if (marked.matches()) {
					m = marked;
					break;
				}
			}
			if (m == null) {
				m = frontArtistMarked(title, channel, channelName);
			}
			if (m == null) {
				return markedSongFirst(title, channel, channelName);
			}
		}
		String artist = m.group(1).strip();
		Matcher dash = DASH_BEFORE.matcher(artist);
		if (dash.find()) {
			artist = artist.substring(0, dash.start()).strip(); // "Artist - 《Song》 MV"
		}
		String song = m.group(2).strip();
		String rest = m.group(3).strip();
		if (artist.isEmpty() || DASH.matcher(artist).find() || !(rest.isEmpty() ? videoTag : VIDEO_REST.matcher(rest).matches())
				|| !namesSong(song, channel)) {
			return null;
		}
		return new String[] {artist, withoutEnglishName(song)};
	}

	/**
	 * "【Artist】《Song》rest" ({@link #FRONT_ARTIST_MARKED}) when the bracket names a singer, not a tag, and the title has no kana or
	 * Hangul (Japanese and Korean titles use 【】 for tags and series); else null.
	 */
	private static @Nullable Matcher frontArtistMarked(String title, String channel, String channelName) {
		for (Pattern marks : FRONT_ARTIST_MARKED) {
			Matcher m = marks.matcher(title);
			if (m.matches()) {
				return namesArtist(m.group(1).strip(), channel, channelName) && title.codePoints().noneMatch(TitleCleaner::kanaOrHangul) ? m : null;
			}
		}
		return null;
	}

	/**
	 * Whether a bracket in front of the song names its singer: only when the channel names it or one of the singers it credits
	 * ({@link #channelNamesCredit}: "【A & B】" on A's own channel), as for the song-first readings, and it is not a tag the title patterns know: a video word ({@link #NOISE}, {@link #VIDEO_REST}:
	 * "官方", "MV", "4K", "首播"), a year, a series, a cover, what {@link #namesSong} turns down for a song (a version, a theme, a
	 * backing track, a Vocaloid voice), or a site's, chart's, playlist's, language's or version's tag ({@link #PLATFORM_TAG}).
	 * Many tags are in no list (a show, a drama's name, "粤语金曲"), so on any other channel the title is left unread: a title left
	 * unread finds no lyrics, but a wrong artist finds the wrong ones. A credit with a tag among its names ("现场 & 李明", "新歌×张三",
	 * "2024 & 张三") is a tag bracket too: the channel may name its singer, but read, the tag would be the artist searched.
	 */
	private static boolean namesArtist(String words, String channel, String channelName) {
		if (tag(words)) {
			return false;
		}
		for (String name : CREDIT_JOIN.split(capped(words))) {
			if (!name.isBlank() && tag(name.strip())) {
				return false;
			}
		}
		return channelNamesCredit(channel, channelName, words);
	}

	/** Whether words in a bracket in front of the song are one of the tags {@link #namesArtist} knows, not a singer. */
	private static boolean tag(String words) {
		String bracket = "【" + words + "】";
		return !namesSong(words, "") || VIDEO_REST.matcher(words).matches() || YEAR_TAG.matcher(words).matches()
				|| NOISE.matcher(bracket).matches() || COVER_BRACKET.matcher(bracket).matches() || SERIES_TAG.matcher(words).matches()
				|| PLATFORM_TAG.matcher(words).matches();
	}

	/**
	 * Whether the channel names the credit or one of the singers in it ({@link #channelNamesArtist}), split where
	 * {@link #mainArtist} splits a credit ("张三 & 李四", "张三、李四", "张三 feat. 李四"): a duet on one singer's own channel. A
	 * two-character name is too short for the whole credit to hold the channel's name.
	 */
	private static boolean channelNamesCredit(String channel, String channelName, String credit) {
		if (channelNamesArtist(channel, channelName, credit)) {
			return true;
		}
		for (String name : CREDIT_JOIN.split(capped(credit))) {
			if (!name.isBlank() && channelNamesArtist(channel, channelName, name.strip())) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether a song's name found in brackets or marks names the song: not what it is from (a theme), a version, a cover, a
	 * track with no singing or played faster, a Vocaloid voice, or the channel.
	 */
	private static boolean namesSong(String song, String channel) {
		return !song.isEmpty() && !NOT_SONG.matcher(song).find() && !VERSION_TAG.matcher(song).matches() && !VERSION_END.matcher(song).matches()
				&& !NO_VOCALS.matcher(song).find() && !retimed(song) && !voices(song) && !channelNames(channel, song);
	}

	/** The song's Chinese name without its English one behind it ("唯一 The One" -> "唯一", see {@link #WITH_ENGLISH}). */
	private static String withoutEnglishName(String song) {
		Matcher english = WITH_ENGLISH.matcher(song);
		return english.matches() ? english.group(1) : song;
	}

	/**
	 * A video title with the song first in its marks, "《Song》Artist MV" or "《Song》 - Artist": {artist, song}, or null. Only when
	 * the channel names that artist: on another channel the words after the marks may be more of the song's name.
	 */
	private static String @Nullable [] markedSongFirst(String title, String channel, String channelName) {
		for (Pattern marks : MARKED_FIRST) {
			Matcher m = marks.matcher(title);
			if (m.matches()) {
				String song = m.group(1).strip();
				String artist = DASH_AFTER.matcher(m.group(2).strip()).replaceFirst("");
				Matcher video = VIDEO_REST_END.matcher(artist);
				if (video.find()) {
					artist = artist.substring(0, video.start()).strip();
				}
				// "《Song》 MV - Artist" is for the dash reading
				return !artist.isEmpty() && !DASH.matcher(artist).find() && channelNamesArtist(channel, channelName, artist) && namesSong(song, channel)
						? new String[] {artist, withoutEnglishName(song)} : null;
			}
		}
		return null;
	}

	/** A run of Chinese characters in a channel's name: a word, as spaces and Latin letters end it. */
	private static final Pattern HAN_WORD = Pattern.compile("\\p{IsHan}+");
	/**
	 * What a channel adds after its singer's Chinese name, as {@link #key} gives it (Simplified): 官方 and 官网 (official), 工作室
	 * (studio), 的 (my, the singer's), 音乐 (music), 频道 (channel), 台 (station), 唱片 (records), 账号 (account), 粉丝 (fans), 世界
	 * (world: "的音乐世界"), 精选 (picks), 歌曲 (songs), 合集 (collection), 专辑 (albums), 经典 (classics). Only words, never one
	 * character a longer name may end with ("李明月" stays another singer than 李明).
	 */
	private static final Pattern CHANNEL_WORDS = Pattern.compile("(?:官方|官网|工作室|的|音乐|频道|台|唱片|[账帐]号|粉丝|世界|精选|歌曲|合集|专辑|经典)+");

	/**
	 * {@link #channelNames}, and a Chinese name of two characters or more that is a whole word of the channel's name: a run of
	 * Chinese characters on its own ("王菲 Faye Wong", "Faye Wong 王菲", "音乐人 王菲") or followed only by {@link #CHANNEL_WORDS}
	 * ("王菲官方", "王菲工作室"). Too short for {@link #channelNames} to find inside a longer name, but Chinese names are often two
	 * characters; and inside a longer run it is part of another name ("李明" in "李明月").
	 */
	private static boolean channelNamesArtist(String channel, String channelName, String artist) {
		if (channelNames(channel, artist)) {
			return true;
		}
		String k = key(artist);
		if (k.length() < 2 || !k.codePoints().allMatch(c -> Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN)) {
			return false;
		}
		Matcher word = HAN_WORD.matcher(capped(channelName));
		while (word.find()) {
			String w = key(word.group());
			if (w.startsWith(k) && (w.length() == k.length() || CHANNEL_WORDS.matcher(w.substring(k.length())).matches())) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The part after "Artist - " without the 《》 or 〈〉 round its song, as {@link #unquoted} does with quotes: when nothing but
	 * video words ({@link #VIDEO_REST}) follows the marks and they name a song; else as it was ("《Song》 Live" names that version).
	 */
	private static String unmarked(String part, String channel) {
		for (Pattern marks : MARKED_FIRST) {
			Matcher m = marks.matcher(part);
			if (m.matches()) {
				String rest = m.group(2).strip();
				String song = m.group(1).strip();
				return (rest.isEmpty() || VIDEO_REST.matcher(rest).matches()) && namesSong(song, channel) ? withoutEnglishName(song) : part;
			}
		}
		return part;
	}

	/** Whether a part of a title is wholly a song in 《》 or 〈〉, with at most video words after the marks ({@link #unmarked}). */
	private static boolean marksSong(String part, String channel) {
		return !unmarked(part, channel).equals(part);
	}

	private static boolean kanaOrHangul(int c) {
		Character.UnicodeScript script = Character.UnicodeScript.of(c);
		return script == Character.UnicodeScript.HIRAGANA || script == Character.UnicodeScript.KATAKANA || script == Character.UnicodeScript.HANGUL;
	}

	/**
	 * The slash of "Song / Artist" or "Song\uFF0FArtist". A half-width one only with spaces round it, as in "AC/DC" or "1/3" it is
	 * a name's; a full-width one also without, but not between two Latin letters or digits: "1\uFF0F3" and "Fate\uFF0Fstay night"
	 * are names too, as Japanese uploads write them.
	 */
	private static final Pattern SLASH = Pattern.compile(
			"\\s+/\\s+|\\s+\uFF0F\\s*|\uFF0F\\s+|(?<![\\p{IsLatin}\\p{Nd}])\uFF0F|\uFF0F(?![\\p{IsLatin}\\p{Nd}])");
	/** Any full-width slash: between Latin letters too ("Bling-Bang-Bang-Born\uFF0FCreepy Nuts"), where only the channel tells. */
	private static final Pattern WIDE_SLASH = Pattern.compile("\\s*\uFF0F\\s*");

	/**
	 * A video title "Song / Artist", as Japanese uploads write it: {artist, song}, or null. The channel tells which part is the
	 * artist, also "Artist / Song" on that artist's own channel; on another channel only a title in Chinese characters or
	 * Japanese kana is read so, as an English "Love / Hate" is a song's own name. A version after the slash ("Song / Live") is
	 * the song's.
	 */
	private static String @Nullable [] slashSong(String title, String channel) {
		String[] parts = SLASH.split(title, 2);
		boolean wide = parts.length != 2;
		if (wide) {
			parts = WIDE_SLASH.split(title, 2);
		}
		if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank()) {
			return null;
		}
		String first = parts[0].strip();
		String second = parts[1].strip();
		if (VERSION_TAG.matcher(second).matches() || versionEnd(second)) {
			return null;
		}
		boolean secondIsChannel = channelNames(channel, second);
		// the song's own brackets may name the channel's owner ("Song (Some DJ Remix) / Artist" on Some DJ's channel): not the artist
		String firstOutside = ANY_BRACKET.matcher(first).replaceAll(" ").strip();
		if (channelNames(channel, firstOutside.isEmpty() ? first : firstOutside) && !secondIsChannel) {
			return new String[] {first, unquoted(second)};
		}
		return secondIsChannel || !wide && hanOrKana(title) ? new String[] {second, unquoted(first)} : null;
	}

	/**
	 * A video title "Band: Song" as {artist, song}, or null. Many a song has a colon in its own name ("Act II: Date"), so only on the
	 * band's own channel, or for a video ({@code videoTag}) on a record label's, which can't be the singer.
	 */
	private static String @Nullable [] colonSong(String title, String channel, String channelName, boolean videoTag) {
		Matcher m = BAND_COLON.matcher(title);
		if (!m.matches() || OPENED_QUOTE.matcher(m.group(1)).find()
				|| !isChannel(m.group(1), channel, channelName) && !(videoTag && LABEL_CHANNEL.matcher(capped(channelName)).find())) {
			return null;
		}
		String song = m.group(2).strip();
		return VERSION_TAG.matcher(song).matches() || versionEnd(song) ? null : new String[] {m.group(1).strip(), unquoted(song)};
	}

	/**
	 * A cover's tag in brackets: 【歌ってみた】 ("I tried singing it", as Japanese singers name their covers), (Cover), [cover],
	 * 【カバー】, "(Covered by X)", "【歌ってみた/X】"; group 1 is the singer X, when it names one. Only those words: "(Piano Cover)"
	 * has no singing, and "(Cover Me Remix)" names a song.
	 */
	private static final Pattern COVER_BRACKET = Pattern.compile(
			"\\s*[(\\[\uFF08\uFF3B\u3010\u3014]\\s*(?:歌ってみた|カバー|cover(?:ed)?(?:\\s+ver(?:sion|\\.)?)?)"
					+ "(?:\\s*(?:\\bby\\s+|[/\uFF0F:\uFF1A]\\s*)([^)\\]\uFF09\uFF3D\u3011\u3015]*[^\\s)\\]\uFF09\uFF3D\u3011\u3015]))?\\s*[)\\]\uFF09\uFF3D\u3011\u3015]",
			Pattern.CASE_INSENSITIVE);
	/** 歌ってみた outside brackets: "Song 歌ってみた【Singer】", "「Song」を歌ってみた"; a bracket right after it names the singer (group 1). */
	private static final Pattern COVER_WORD = Pattern.compile(
			"(?<=\\S)\\s*を?歌ってみた\\s*(?:[(\\[\uFF08\uFF3B\u3010\u3014]([^)\\]\uFF09\uFF3D\u3011\u3015]+)[)\\]\uFF09\uFF3D\u3011\u3015])?");
	/**
	 * "covered by X" or "cover by X" ending the title: X (group 1) is the singer. Not after a dash: "Band - Covered by Roses" is a
	 * song's name.
	 */
	private static final Pattern COVER_TAIL = Pattern.compile("(?i)(?<=[^\\s\\-\u2013\u2014|])\\s+cover(?:ed)?\\s+by\\s+(\\S.*)$");
	/** A bracket ending the title, its words in group 1. */
	private static final Pattern LAST_BRACKET = Pattern.compile(
			"\\s*[(\\[\uFF08\uFF3B\u3010\u3014]([^)\\]\uFF09\uFF3D\u3011\u3015]*)[)\\]\uFF09\uFF3D\u3011\u3015]$");

	/**
	 * A cover video, "【歌ってみた】Song / Singer", "Song 歌ってみた【Singer】", "【cover】Song - Singer", "Song (Cover) / Singer": {artist,
	 * song}, or null when the title has no cover tag. The singer is not the song's artist, so the artist is "" (the song is looked
	 * up by its name and length: a cover is mostly sung over the song's own backing track) unless the title also names the song's
	 * artist, as "【歌ってみた】KING / Kanaria【Singer】" does. The channel, or the title's "covered by", tells which name is the
	 * singer's; the other is the artist's, after the slash in "Song / Artist" and before the dash in "Artist - Song (Cover)".
	 */
	private static String @Nullable [] coverSong(String title, String channel) {
		List<String> singers = new ArrayList<>();
		String t = title;
		boolean cover = false;
		for (Pattern tag : new Pattern[] {COVER_BRACKET, COVER_WORD, COVER_TAIL}) {
			Matcher m = tag.matcher(t);
			if (m.find()) {
				cover = true;
				if (m.group(1) != null) {
					singers.add(m.group(1));
				}
				t = (t.substring(0, m.start()) + " " + t.substring(m.end())).strip();
			}
		}
		if (!cover || t.isEmpty()) {
			return null;
		}
		// "\u3010Hololive/Name\u3011Song\u3010\u6B4C\u3063\u3066\u307F\u305F\u3011": a bracket in front names the singer (and the group): it goes too
		Matcher front = FRONT_SINGER.matcher(t);
		if (front.matches() && !front.group(1).isBlank()) {
			singers.add(front.group(1).strip());
			t = front.group(2).strip();
		}
		// "KING / Kanaria【Singer】": the singer's name in a bracket at the end goes too
		Matcher last = LAST_BRACKET.matcher(t);
		if (last.find() && last.start() > 0 && singer(last.group(1), channel, singers)) {
			t = t.substring(0, last.start()).strip();
		}
		String[] parts = SLASH.split(t, 2);
		boolean slash = parts.length == 2;
		if (!slash) {
			String[] wide = WIDE_SLASH.split(t, 2);
			slash = wide.length == 2 && (singer(wide[0], channel, singers) || singer(wide[1], channel, singers));
			parts = slash ? wide : DASH.split(t, 2);
		}
		if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank()) {
			return new String[] {"", unquoted(t)};
		}
		String first = parts[0].strip();
		String second = parts[1].strip();
		if (VERSION_TAG.matcher(second).matches() || versionEnd(second)) {
			return new String[] {"", t};
		}
		if (singer(second, channel, singers)) {
			return new String[] {"", unquoted(first)};
		}
		if (singer(first, channel, singers)) {
			return new String[] {"", unquoted(second)};
		}
		return slash ? new String[] {second, unquoted(first)} : new String[] {first, unquoted(second)};
	}

	/** Whether the part names the cover's singer: the channel, or a name the title gives the singer. */
	private static boolean singer(String part, String channel, List<String> singers) {
		if (channelNames(channel, part)) {
			return true;
		}
		for (String s : singers) {
			if (channelNames(key(s), part)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether a title's part is the channel's name: the same {@link #key}, or on a channel named in Latin letters and in Hebrew, Arabic or
	 * Cyrillic ones ("بلقيس | Balqees") the name in either.
	 */
	private static boolean isChannel(String part, String channel, String channelName) {
		String k = key(part);
		if (channel.isEmpty() || k.equals(channel)) {
			return !channel.isEmpty();
		}
		return !k.isEmpty() && has(channelName, 1) && has(channelName, 2) && (k.equals(sideKey(channelName, 1)) || k.equals(sideKey(channelName, 2)));
	}

	/** The {@link #key} of a name without its letters of the other side. */
	private static String sideKey(String name, int side) {
		StringBuilder own = new StringBuilder();
		capped(name).codePoints().filter(c -> side(c) == 0 || side(c) == side).forEach(own::appendCodePoint);
		return key(own.toString());
	}

	/** Whether the channel's {@link #key} is the part's, or one holds the other ("Ayase / YOASOBI" holds "YOASOBI"). */
	private static boolean channelNames(String channel, String part) {
		String k = key(part);
		if (channel.isEmpty() || k.isEmpty()) {
			return false;
		}
		return k.equals(channel) || k.length() >= 3 && channel.contains(k) || channel.length() >= 3 && k.contains(channel);
	}

	/** Whether the text has Chinese characters or Japanese kana. */
	private static boolean hanOrKana(String s) {
		return s.codePoints().anyMatch(c -> {
			Character.UnicodeScript script = Character.UnicodeScript.of(c);
			return script == Character.UnicodeScript.HAN || script == Character.UnicodeScript.HIRAGANA
					|| script == Character.UnicodeScript.KATAKANA;
		});
	}

	/** The song's name out of its quotes, when the quotes hold all of it ("'Song' M/V" after "Artist - "); else as it was. */
	private static String unquoted(String title) {
		if (title.isEmpty() || OPEN_QUOTES.indexOf(title.charAt(0)) < 0) {
			return title;
		}
		int close = closingQuote(title, 0);
		if (close < 0 || !onlyVideoWords(title.substring(close + 1))) {
			return title;
		}
		String song = title.substring(1, close).strip();
		return song.isEmpty() ? title : song;
	}

	/**
	 * "Skrillex Remix" after the dash names a version, not a song; "Smells Like Teen Spirit - Remastered 2011" (a second dash)
	 * is still "Song - version", so the first dash is "Artist - Song" as usual.
	 */
	private static boolean versionEnd(String afterDash) {
		return !DASH.matcher(afterDash).find() && VERSION_END.matcher(afterDash).matches();
	}

	/**
	 * The title without its noise brackets ("(Official Video)"). One that also says the track has no singing
	 * ("(Official Instrumental)", "[Karaoke Video]") keeps that word, as "(Instrumental)": it is another recording, and
	 * dropped whole the track would get the sung song's lyrics. The same for a speed word ("(Official Sped Up Audio)" is
	 * "(Sped Up)"): the copy is played faster or slower, and the song's own timed lyrics would run away from it.
	 */
	private static String withoutNoise(String title) {
		return NOISE.matcher(title).replaceAll(m -> {
			StringBuilder kept = new StringBuilder();
			Matcher vocals = NO_VOCALS.matcher(m.group());
			if (vocals.find()) {
				kept.append(" (").append(vocals.group()).append(')');
			}
			if (REMIX.matcher(m.group()).find()) {
				kept.append(" (Remix)");
			}
			Matcher speed = RETIMED_KEPT.matcher(m.group());
			if (speed.find()) {
				kept.append(" (").append(speed.group()).append(')');
			}
			return Matcher.quoteReplacement(kept.toString());
		});
	}

	/**
	 * A version tag after a dash, as Spotify names its versions ("Song - Remastered 2011", "Song - Album Version", "Song -
	 * Acoustic", "Song - Recorded at ..."): a version of the same song, like those in brackets. Not "Instrumental", nor
	 * "Acoustic Instrumental" or "Live Instrumental": that recording has no words, and the tag says so.
	 */
	private static final Pattern DASH_VERSION = Pattern.compile("(?i)\\s+[" + DASHES + "]\\s+(\\d{4}\\s*)?(remaster(ed)?|mono|stereo|single|radio edit"
			+ "|live|version|edit|from .*|album version|acoustic|stripped|(mtv\\s+)?unplugged|demo|bonus track|recorded\\s+(live\\s+)?(at|in|from|for|on))\\b.*$");

	/** A stricter version used only for looking lyrics up: "Song - Remastered 2011" -> "Song". */
	public static String forSearch(String title) {
		String t = withoutNoise(capped(title));
		t = NOISE_TAIL.matcher(t.trim()).replaceFirst("");
		Matcher bar = LATIN_AFTER_BAR.matcher(t);
		if (bar.find() && !otherRecording(bar.group())) {
			// "Song - הקליפ הרשמי | Name": the tag in front of the bar is at the end now
			t = NOISE_TAIL.matcher(t.substring(0, bar.start())).replaceFirst("");
		}
		t = firstSide(t);
		Matcher version = DASH_VERSION.matcher(t);
		if (version.find() && !noVocals(version.group())) {
			t = t.substring(0, version.start());
		}
		String bracketed = GUEST_BRACKETS.matcher(t).replaceAll("");
		// A title that is only a credit ("(feat. X)") is all there is to search for.
		t = bracketed.isBlank() ? t : bracketed;
		// "Song feat. X" at the end; needs a song name before it, so "Feel It" and "Lift Me Up" stay whole, and the dot
		// after "feat", so a title like "A Feat Of Strength" does too.
		t = GUEST_TAIL.matcher(t.trim()).replaceFirst("");
		return t.trim();
	}

	/** Whether what a title has after its song says it is another recording, whose words or times are not the song's. */
	private static boolean otherRecording(String after) {
		return NO_VOCALS.matcher(after).find() || retimed(after) || OTHER_AFTER_BAR.matcher(after).find() || OTHER_AFTER_SONG.matcher(after).find();
	}

	/** A letter's side in a title that names its song twice: 1 for Latin, 2 for Hebrew, Arabic and Cyrillic, 0 for anything else. */
	private static int side(int c) {
		if (!Character.isLetter(c)) {
			return 0;
		}
		return switch (Character.UnicodeScript.of(c)) {
			case LATIN -> 1;
			case HEBREW, ARABIC, CYRILLIC -> 2;
			default -> 0;
		};
	}

	private static boolean has(String s, int side) {
		return s.codePoints().anyMatch(c -> side(c) == side);
	}

	/** Whether the text is "Name - Name" with letters of that side in both. */
	private static boolean twoNames(String s, int side) {
		Matcher dash = SPACED_DASH.matcher(s);
		return dash.find() && has(s.substring(0, dash.start()), side) && has(s.substring(dash.end()), side);
	}

	/**
	 * A title that names its song twice, in Latin letters and in Hebrew, Arabic or Cyrillic ones, cut to the side it starts with:
	 * "Drama | بلقيس - دراما" is "Drama". The artist was read from that side too, and it is the one the song is released under. After a
	 * bar the other letters are enough; after a slash or a dash it must be "Artist - Song" once more, as "Love / Любовь" may be one
	 * name. What stands between the two after a bar ("| Official Music Video 2024 |") goes too, but nothing does when any of it
	 * names another recording.
	 */
	private static String firstSide(String t) {
		if (!has(t, 1) || !has(t, 2)) {
			return t;
		}
		int firstBar = -1;
		Matcher gap = SIDE_GAP.matcher(t);
		while (gap.find()) {
			String first = t.substring(0, gap.start());
			boolean bar = gap.group(1) != null;
			if (bar && firstBar < 0 && !first.isBlank()) {
				firstBar = gap.start();
			}
			int own = has(first, 1) ? 1 : 2;
			int other = 3 - own;
			if (has(first, other) || !has(first, own)) {
				continue;
			}
			String second = t.substring(gap.end());
			if (second.codePoints().map(TitleCleaner::side).filter(side -> side != 0).findFirst().orElse(0) != other
					|| other == 1 && has(second, own) || !(bar || gap.group(2) != null) && !twoNames(second, other)) {
				continue;
			}
			int end = firstBar >= 0 ? firstBar : gap.start();
			return otherRecording(t.substring(end)) ? t : NOISE_TAIL.matcher(YEAR_END.matcher(t.substring(0, end)).replaceFirst("")).replaceFirst("");
		}
		return t;
	}

	/**
	 * "Artist - Song (Official Music Video) الفنان - الأغنية" with a bar after the tag, as other channels write it: without the tag nothing would
	 * part the song's name from the second side ({@link #firstSide}).
	 */
	private static String withBarAfterTag(String title) {
		Matcher tag = NOISE.matcher(title);
		while (tag.find()) {
			String first = title.substring(0, tag.start());
			String second = title.substring(tag.end()).strip();
			if (has(first, 2)) {
				return title;
			}
			if (!second.isEmpty() && side(second.codePointAt(0)) == 2 && twoNames(second, 2) && DASH.matcher(first).find()) {
				return title.substring(0, tag.end()) + " | " + second;
			}
		}
		return title;
	}

	/** "(Remastered)", "[Live]", "(Radio Edit)", "(from X)" …: a version of the same song. "remix" and "part N" are not. */
	private static final Pattern VERSION_BRACKET = Pattern.compile(
			"\\s*[(\\[\uFF08\uFF3B\u3010\u3014][^)\\]\uFF09\uFF3D\u3011\u3015]*\\b(remaster(ed)?|live|radio edit|edit|version|mix|mono|stereo|acoustic|demo|from [^)\\]\uFF09\uFF3D\u3011\u3015]+|feat\\.?|ft\\.?|featuring|with|prod\\.?)\\b[^)\\]\uFF09\uFF3D\u3011\u3015]*[)\\]\uFF09\uFF3D\u3011\u3015]",
			Pattern.CASE_INSENSITIVE);

	/**
	 * The search title without version tags in brackets: "Song (2011 Remaster)" -> "Song". A title with a bracket that
	 * names another work, a track without vocals or one played faster or slower ("(Remix)", "(Part 2)", "(Instrumental
	 * Version)", "(Sped Up Version)") is returned as {@link #forSearch} gives it.
	 */
	public static String withoutVersionBrackets(String title) {
		String t = forSearch(title);
		if (noVocals(title) || retimed(title) || withoutBrackets(title) == null) {
			return t;
		}
		return VERSION_BRACKET.matcher(t).replaceAll("").trim();
	}

	/**
	 * Lowercase letters and digits only, so "Don't Stop" matches "Dont stop". Accents on Latin, Greek and
	 * Cyrillic letters fold away ("Beyonc\u00e9" = "Beyonce"); Arabic and Hebrew vowel marks fold too; marks in other scripts change the word
	 * (Hindi "\u0915\u093e" and "\u0915\u0940", Japanese "\u30d0" and "\u30cf") and stay. Variation selectors (an emoji's
	 * colour style, a Han variant) never change the word, and {@link Track} drops them from a player's title. Chinese
	 * characters compare in their Simplified form, so "\u5F8C\u4F86" = "\u540E\u6765": Taiwanese and Hong Kong releases are named in
	 * Traditional characters and NetEase names the same songs and artists in Simplified.
	 */
	public static String key(String s) {
		String t = Normalizer.normalize(simplified(s).toLowerCase(Locale.ROOT), Normalizer.Form.NFKD);
		StringBuilder out = new StringBuilder(t.length());
		boolean foldable = false; // the last letter was Latin, Greek or Cyrillic
		for (int i = 0; i < t.length(); ) {
			int c = t.codePointAt(i);
			i += Character.charCount(c);
			if (c >= 0xFE00 && c <= 0xFE0F || c >= 0xE0100 && c <= 0xE01EF) {
				continue;
			}
			if (Character.getType(c) == Character.NON_SPACING_MARK || Character.getType(c) == Character.COMBINING_SPACING_MARK
					|| Character.getType(c) == Character.ENCLOSING_MARK) {
				if (!foldable) {
					out.appendCodePoint(c);
				}
			} else if (Character.isLetterOrDigit(c)) {
				Character.UnicodeScript script = Character.UnicodeScript.of(c);
				// Arabic and Hebrew vowel marks are optional in writing, so they fold away like accents
				foldable = script == Character.UnicodeScript.LATIN || script == Character.UnicodeScript.GREEK
						|| script == Character.UnicodeScript.CYRILLIC || script == Character.UnicodeScript.ARABIC
						|| script == Character.UnicodeScript.HEBREW;
				out.appendCodePoint(c);
			} else {
				foldable = false;
			}
		}
		return out.toString();
	}

	/** ICU's Traditional to Simplified table (it comes with the game), loaded on the first title that has Chinese characters. */
	private static final class Han {
		static final Transliterator TO_SIMPLIFIED = Transliterator.getInstance("Traditional-Simplified");
	}

	private static String simplified(String s) {
		return s.codePoints().anyMatch(c -> Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN)
				? Han.TO_SIMPLIFIED.transliterate(s) : s;
	}

	/** What identifies the song: no version tags or credits, no case, accents or punctuation; "&" means "and". */
	static String songKey(String title) {
		String t = VERSION_BRACKET.matcher(forSearch(title)).replaceAll("").replace("&", " and ");
		String k = key(t);
		return k.isEmpty() ? title.strip().toLowerCase(Locale.ROOT) : k; // "!!!" must not equal "???"
	}

	/** Any bracketed part of a title. */
	private static final Pattern ANY_BRACKET = Pattern.compile(
			"\\s*[(\\[\uFF08\uFF3B\u3010\u3014]([^)\\]\uFF09\uFF3D\u3011\u3015]*)[)\\]\uFF09\uFF3D\u3011\u3015]");
	/** Brackets that make it another work, so they are never ignored. */
	private static final Pattern OTHER_WORK = Pattern.compile("(?i)\\b(remix|part|pt|reprise|interlude|intro|outro|skit|cover)\\b");

	/**
	 * Brackets naming a track without the singing (or only the singing): another recording, with other lyrics or none. "Inst."
	 * is how K-pop and J-pop releases name the instrumental; NetEase uploads say 伴奏 (backing track) or 纯音乐 (pure music),
	 * Japanese ones カラオケ, オフボーカル or インスト. Those words have no word edges to look for, so they count anywhere in a bracket.
	 */
	private static final String NO_VOCALS_CJK_WORDS = "伴奏|纯音乐|カラオケ|オフボーカル|インスト";
	private static final Pattern NO_VOCALS = Pattern.compile("(?i)\\b(instrumental|inst|karaoke|backing track|a ?cap+ella|off[ -]vocal)\\b"
			+ "|" + NO_VOCALS_CJK_WORDS);
	/**
	 * A dash part that is itself such a tag, as Spotify names one: "Instrumental", "Acoustic Instrumental", "Remastered 2011
	 * Instrumental", "Karaoke Version", "Inst.". Not "Live at the Karaoke Club" or 'From "Karaoke Nights"': those are sung.
	 * The Japanese and Chinese words have no word edges, so they count anywhere in the part, as in a bracket.
	 */
	private static final Pattern NO_VOCALS_TAG = Pattern.compile("(?i)(?:(?:\\d{4}|digital|remaster(?:ed)?|live|acoustic|studio|album|single"
			+ "|radio|demo|stripped|unplugged|mono|stereo|original|edit|version|piano|guitar|orchestral|extended|short|tv|size|sped|up"
			+ "|slowed|reverb|karaoke)\\s+)*(?:instrumental|inst\\.?|karaoke|backing track|a ?cap+ella|off[ -]vocal)"
			+ "(?:\\s+(?:version|ver\\.?|track|mix|edit))?");
	private static final Pattern NO_VOCALS_CJK = Pattern.compile(NO_VOCALS_CJK_WORDS);

	/** Whether a part of {@code title} after one of its spaced dashes (not the first part) is a {@link #NO_VOCALS_TAG}. */
	private static boolean noVocalsTag(String title) {
		String[] parts = SPACED_DASH.split(title);
		for (int i = 1; i < parts.length; i++) {
			String part = ANY_BRACKET.matcher(parts[i]).replaceAll(" ").strip();
			if (NO_VOCALS_TAG.matcher(part).matches() || NO_VOCALS_CJK.matcher(part).find()) {
				return true;
			}
		}
		return false;
	}

	private static boolean noVocals(String title) {
		String t = capped(title);
		Matcher m = ANY_BRACKET.matcher(t);
		while (m.find()) {
			if (NO_VOCALS.matcher(m.group(1)).find()) {
				return true;
			}
		}
		// Or after the dash, as Spotify names it: "Song - Instrumental", "Song - Acoustic Instrumental", "Song - Karaoke Version"
		return noVocalsTag(t);
	}

	/**
	 * A version played faster or slower than the song ("Sped Up", "Slowed + Reverb", "Nightcore"), also as NetEase names it:
	 * 加速版 (sped-up version), 降速版, 减速版 or 慢速版 (slowed), 变速版 (speed changed), 倍速 ("1.25倍速", times the speed). The
	 * speed words need 版 after them: 加速 (faster) alone is a word songs are named with ("心跳加速").
	 */
	private static final Pattern RETIMED = Pattern.compile("(?i)\\b(sped[ -]?up|speed[ -]?up|slowed|nightcore|daycore)\\b"
			+ "|(?:加速|降速|减速|減速|慢速|变速|變速)版|倍速");

	/** The speed words of {@link #RETIMED} as a noise bracket keeps them: "Sped Up", "Slowed + Reverb", "加速版". */
	/** A remix word in a noise bracket ("(Official Remix)"): another recording, so it is kept as "(Remix)". */
	private static final Pattern REMIX = Pattern.compile("(?i)\\bremix\\b");
	private static final Pattern RETIMED_KEPT = Pattern.compile("(?i)\\b(?:sped[ -]?up|speed[ -]?up|slowed(?:\\s+down)?|nightcore|daycore)\\b"
			+ "(?:\\s*(?:[+&]|and)\\s*reverb\\b)?|(?:加速|降速|减速|減速|慢速|变速|變速)版|倍速");

	/**
	 * Whether the title names a sped-up or slowed version: the same words, but the song's timed lyrics run behind or ahead of
	 * it more with every line. Looked for anywhere in the title: a song whose own name has the word has it on both sides.
	 */
	private static boolean retimed(String title) {
		return RETIMED.matcher(capped(title)).find();
	}

	/** Whether a lyrics result titled {@code found} is the song {@code wanted}. A blank title is never a match. */
	public static boolean sameSong(String wanted, String found) {
		if (found.isBlank()) {
			return false;
		}
		if (noVocals(wanted) != noVocals(found)) {
			return false; // "Song (Instrumental)" is not "Song", whatever else matches
		}
		if (retimed(wanted) != retimed(found)) {
			return false; // nor is "Song (Sped Up)"
		}
		if (songKey(wanted).equals(songKey(found))) {
			return true;
		}
		// A bracket only one side has, often the title's translation or romanisation ("夜に駆ける (Yoru ni Kakeru)"),
		// doesn't make it another song; one that names another work ("(Remix)", "(Part 2)") does
		String w = withoutBrackets(wanted);
		String f = withoutBrackets(found);
		return w != null && f != null && !w.isBlank() && !f.isBlank() && songKey(w).equals(songKey(f));
	}

	/** The title without its bracketed parts, or null when one of them names another work. */
	static @Nullable String withoutBrackets(String title) {
		Matcher m = ANY_BRACKET.matcher(capped(title));
		StringBuilder out = new StringBuilder();
		while (m.find()) {
			if (OTHER_WORK.matcher(m.group(1)).find()) {
				return null;
			}
			m.appendReplacement(out, "");
		}
		m.appendTail(out);
		return out.toString();
	}

	/** Longest artist credit a title card shows whole. */
	static final int SHOWN_ARTIST_MAX = 32;
	private static final Pattern CREDIT_SPLIT = Pattern.compile("(?i)\\s*,(?!\\s*the\\s)\\s*|\\s+(feat\\.?|ft\\.?)\\s+");

	/**
	 * The artist as a title card shows it. Players list several artists as "A, B, C", but band names
	 * hold commas and "&" too ("Simon & Garfunkel", "Tyler, The Creator"), so a short credit is shown
	 * whole and only a long list is cut to its first name.
	 */
	public static String shownArtist(String artist) {
		String a = artist.trim();
		return a.length() <= SHOWN_ARTIST_MAX ? a : CREDIT_SPLIT.split(a, 2)[0].trim();
	}

	/**
	 * Whether a lyrics site's artist credit names the wanted artist: the same name as a {@link #key}, or one of them is a run of
	 * whole words of the other ("Made Up Band" in "Made Up Band feat. Guest", "\u738B\u83F2" in "\u738B\u83F2/\u90A3\u82F1"). Letters
	 * inside a longer word don't count: "Eve" is not "Steve Nova", and "\u738B\u83F2" is not "\u738B\u83F2\u83F2" (Chinese names have
	 * no spaces, so only a separator, a change of script ("G.E.M\u9093\u7D2B\u68CB") or the end tells a name from a longer one).
	 */
	public static boolean artistMatches(String wanted, String found) {
		String w = key(wanted);
		String f = key(found);
		if (w.isEmpty() || f.isEmpty()) {
			return false;
		}
		return w.equals(f) || wordRun(nameWords(found), w) || wordRun(nameWords(wanted), f);
	}

	/** Anything but a letter, digit or mark: what parts the words of a name. */
	private static final Pattern NAME_GAP = Pattern.compile("[^\\p{L}\\p{N}\\p{M}]+");

	/**
	 * The words of a name, each as a {@link #key}. A change between Chinese, Japanese or Korean letters and another script's is a
	 * gap too: "G.E.M邓紫棋" and "MC张天赋" are two names written together, as NetEase and the lyrics sites often credit a singer.
	 */
	private static List<String> nameWords(String name) {
		List<String> words = new ArrayList<>();
		for (String part : NAME_GAP.split(capped(name))) {
			int start = 0;
			int last = 0; // the last letter's kind, as eastAsian gives it
			for (int i = 0; i < part.length(); ) {
				int c = part.codePointAt(i);
				int kind = eastAsian(c);
				if (kind != 0 && last != 0 && kind != last) {
					addWord(words, part.substring(start, i));
					start = i;
				}
				last = kind != 0 ? kind : last;
				i += Character.charCount(c);
			}
			addWord(words, part.substring(start));
		}
		return words;
	}

	private static void addWord(List<String> words, String part) {
		String k = key(part);
		if (!k.isEmpty()) {
			words.add(k);
		}
	}

	/**
	 * 1 for a Chinese, Japanese or Korean letter (Han, Kana, Hangul: one Japanese name mixes Han and Kana), 2 for another script's
	 * letter, 0 for a digit, a mark or a letter of no one script (Kana's long mark "ー"), which stays in the word it is in.
	 */
	private static int eastAsian(int c) {
		if (!Character.isLetter(c)) {
			return 0;
		}
		return switch (Character.UnicodeScript.of(c)) {
			case HAN, HIRAGANA, KATAKANA, HANGUL, BOPOMOFO -> 1;
			case COMMON, INHERITED, UNKNOWN -> 0;
			default -> 2;
		};
	}

	/** Whether some run of whole words, joined, spells {@code name} ("ac", "dc" spells "acdc", as AC/DC is ACDC). */
	private static boolean wordRun(List<String> words, String name) {
		for (int i = 0; i < words.size(); i++) {
			StringBuilder run = new StringBuilder();
			for (int j = i; j < words.size(); j++) {
				run.append(words.get(j));
				if (!name.startsWith(run.toString())) {
					break;
				}
				if (run.length() == name.length()) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * What joins two artists in a credit; a file's tags often join them with "; " or " / " too ("AB/CD" is one name). A comma
	 * before "The" is part of a band's name ("Tyler, The Creator"), as in {@link #CREDIT_SPLIT}. Japanese and Chinese credits join
	 * names with "、" or a full-width comma "，", Arabic ones with "،", and Japanese collaborations with "×" ("Ado × YOASOBI"). The "×"
	 * only with a space on at least one side: with none ("Nova×Lane") it may be one stylised name's own letter. Between Chinese,
	 * Japanese or Korean letters it splits with no space too ("周杰伦×方文山"): those names never hold a "×".
	 */
	private static final String CJK_LETTER = "[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\\p{IsHangul}\u30FC]";
	private static final Pattern CREDIT_JOIN = Pattern.compile(
			"\\s*(,(?!(?i:\\s*the\\s))|&|;|\u3001|\uFF0C|\u060C|(?<=\\s)\u00D7|\u00D7(?=\\s)|(?<=" + CJK_LETTER + ")\u00D7(?="
					+ CJK_LETTER + ")|\\bfeat\\.?|\\bft\\.?|\\bx\\b)\\s*|\\s+/\\s+");

	/**
	 * First artist only: "A, B & C" -> "A", "A; B" -> "A". A name that starts with one of the joining signs ("&Nova") keeps it: cut there
	 * it would be empty, and a lookup by an empty artist takes any band's song of that title.
	 */
	public static String mainArtist(String artist) {
		String a = artist.trim();
		// Only the first MAX_TEXT chars are searched, as by the other patterns: each word edge (\b) tried looks back over every
		// mark before it for the mark's letter, so over a long run of marks the search took time in the square of its length
		Matcher m = CREDIT_JOIN.matcher(a).region(0, capped(a).length());
		while (m.find()) {
			if (m.start() > 0) {
				return a.substring(0, m.start()).trim();
			}
		}
		return a;
	}

	/** The comma before "The" that {@link #CREDIT_JOIN} leaves alone. */
	private static final Pattern COMMA_THE = Pattern.compile("\\s*,(?i:\\s*the\\s)");

	/**
	 * The name before a ", The" in a credit's first artist, or "" when it has none: "Tyler" in "Tyler, The Creator", which is one
	 * name, but also "Bob Dylan" in "Bob Dylan, The Band", which is two. Nothing in the text tells them apart, so {@link #mainArtist}
	 * keeps both whole, and a lookup by this name must accept only that very artist (see {@link #creditedFirst}).
	 */
	public static String beforeCommaThe(String artist) {
		String a = mainArtist(artist);
		Matcher m = COMMA_THE.matcher(a).region(0, capped(a).length());
		return m.find() ? a.substring(0, m.start()).trim() : "";
	}

	/** Whether a found credit's first artist is exactly this one: "Bob Dylan feat. Guest" is by "Bob Dylan", "Bob Dylan Jr." isn't. */
	public static boolean creditedFirst(String artist, String found) {
		String k = key(artist);
		return !k.isEmpty() && k.equals(key(mainArtist(found)));
	}
}
