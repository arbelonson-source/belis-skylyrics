package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

/**
 * The Player setting's choices on Windows look for part of the player's name ("spotify", "chrom", "edge", "firefox",
 * "media player"; the settings screen's PLAYER_KEYS). Players named their own way for the Status line (iTunes, MPC-HC,
 * Apple TV…) must not move in or out of a choice: each choice picks the same apps as before those names.
 */
class WindowsPlayerChoicesTest {
	/** The app ids each choice picks, as before players got names of their own. */
	private static final Map<String, List<String>> PICKED = new LinkedHashMap<>();

	static {
		PICKED.put("spotify", List.of("Spotify.exe", "SpotifyAB.SpotifyMusic_zpdnekdrzrea0!Spotify"));
		PICKED.put("chrom", List.of("Chrome", "Chrome._crx_cinhimbnkkaeohfgghhklpknlkffjgod", "Chromium.exe",
				"C:\\Program Files\\Chromium\\chromium.exe"));
		PICKED.put("edge", List.of("MSEdge", "MicrosoftEdge", "MSEdge._crx_abc"));
		PICKED.put("firefox", List.of("308046B0AF4A39CB", "Firefox", "firefox.exe"));
		PICKED.put("media player", List.of("Microsoft.ZuneMusic_8wekyb3d8bbwe!Microsoft.ZuneMusic"));
	}

	/** Apps none of the choices picks (they play under Auto). */
	private static final List<String> NONE = List.of("iTunes.exe", "AppleInc.iTunes_nzyj5cx40ttqa!iTunes", "foobar2000.exe", "AIMP.exe",
			"MusicBee.exe", "vlc.exe", "VideoLAN.VLC_paz6r1rewnh0a!App", "winamp.exe", "TIDAL.exe", "com.squirrel.TIDAL.TIDAL", "Deezer.exe",
			"Amazon Music.exe", "AmazonMobileLLC.AmazonMusic_kc6t79cpj4tp0!AmazonMobileLLC.AmazonMusic", "com.github.th-ch.youtube-music",
			"YouTube Music.exe", "AppleInc.AppleMusicWin_nzyj5cx40ttqa!App", "AppleInc.AppleTVWin_nzyj5cx40ttqa!App",
			"Microsoft.ZuneVideo_8wekyb3d8bbwe!Microsoft.ZuneVideo", "Microsoft.Windows.MediaPlayer32", "mpc-hc64.exe",
			"C:\\Program Files\\MPC-BE x64\\mpc-be64.exe", "PotPlayerMini64.exe", "MediaMonkey.exe", "mpv.exe", "Brave.exe", "Opera.exe",
			"Vivaldi.exe", "Plexamp.exe");

	/** A poll answer with the app {@code id} paused and another app playing, both read as the helper reports them. */
	private static List<WindowsMediaSource.Session> pausedNextToAPlayingOne(String id) {
		JsonArray list = new JsonArray();
		list.add(session(0, "Plexamp.exe", "Playing")); // picked by none of the choices
		list.add(session(1, id, "Paused"));
		JsonObject reply = new JsonObject();
		reply.add("sessions", list);
		return WindowsMediaSource.sessions(reply, 1_000_000);
	}

	private static JsonObject session(int index, String id, String status) {
		JsonObject o = new JsonObject();
		o.addProperty("index", index);
		o.addProperty("id", id);
		o.addProperty("title", "Song " + index);
		o.addProperty("status", status);
		return o;
	}

	/** The app ids the choice {@code preferred} picks among {@code ids}, through the same call the reader makes. */
	private static List<String> picked(String preferred, List<String> ids) {
		List<String> out = new ArrayList<>();
		for (String id : ids) {
			// A chosen player wins over one that plays; one the choice doesn't pick loses to it
			WindowsMediaSource.Session chosen = PlayerPicker.choose(pausedNextToAPlayingOne(id), WindowsMediaSource.Session::key,
					s -> s.track().player(), WindowsMediaSource.Session::playing, preferred, null);
			if (chosen != null && chosen.key().equals(id + "#1")) {
				out.add(id);
			}
		}
		return out;
	}

	@Test
	void eachChoicePicksTheSameAppsAsBefore() {
		List<String> all = new ArrayList<>(NONE);
		PICKED.values().forEach(all::addAll);
		for (Map.Entry<String, List<String>> choice : PICKED.entrySet()) {
			assertEquals(choice.getValue(), picked(choice.getKey(), all), "the " + choice.getKey() + " choice");
		}
	}

	@Test
	void anotherPlayingAppTakesOverWhenThePreferredAppCloses() {
		List<WindowsMediaSource.Session> both = pausedNextToAPlayingOne("Spotify.exe");
		WindowsMediaSource.Session preferred = PlayerPicker.choose(both, WindowsMediaSource.Session::key,
				s -> s.track().player(), WindowsMediaSource.Session::playing, "spotify", null);
		assertEquals("Spotify.exe#1", preferred.key());

		List<WindowsMediaSource.Session> remaining = List.of(both.getFirst());
		WindowsMediaSource.Session fallback = PlayerPicker.choose(remaining, WindowsMediaSource.Session::key,
				s -> s.track().player(), WindowsMediaSource.Session::playing, "spotify", preferred.key());
		assertEquals("Plexamp.exe#0", fallback.key());
	}

	@Test
	void autoSwitchesOnPauseAndStaysWhenThePreferredAppResumes() {
		List<WindowsMediaSource.Session> paused = pausedNextToAPlayingOne("Spotify.exe");
		String spotifyKey = "Spotify.exe#1";
		WindowsMediaSource.Session auto = choose(paused, "", spotifyKey);
		assertEquals("Plexamp.exe#0", auto.key());
		assertEquals(spotifyKey, choose(paused, "spotify", spotifyKey).key());

		JsonArray list = new JsonArray();
		list.add(session(0, "Plexamp.exe", "Playing"));
		list.add(session(1, "Spotify.exe", "Playing"));
		JsonObject reply = new JsonObject();
		reply.add("sessions", list);
		List<WindowsMediaSource.Session> resumed = WindowsMediaSource.sessions(reply, 1_000_000);
		assertEquals(auto.key(), choose(resumed, "", auto.key()).key());
		assertEquals(spotifyKey, choose(resumed, "spotify", spotifyKey).key());
	}

	private static WindowsMediaSource.Session choose(List<WindowsMediaSource.Session> sessions, String preference, String current) {
		return PlayerPicker.choose(sessions, WindowsMediaSource.Session::key, s -> s.track().player(),
				WindowsMediaSource.Session::playing, preference, current);
	}

	/** The players the 10:55 hunt named, as the Status line ("Following …") and the bar show them. */
	@Test
	void wellKnownPlayersAreShownTheirOwnWay() {
		Map<String, String> shown = new LinkedHashMap<>();
		shown.put("iTunes.exe", "iTunes");
		shown.put("AppleInc.iTunes_nzyj5cx40ttqa!iTunes", "iTunes");
		shown.put("foobar2000.exe", "foobar2000");
		shown.put("AIMP.exe", "AIMP");
		shown.put("C:\\Program Files\\AIMP\\AIMP.exe", "AIMP");
		shown.put("MusicBee.exe", "MusicBee");
		shown.put("vlc.exe", "VLC");
		shown.put("VideoLAN.VLC_paz6r1rewnh0a!App", "VLC");
		shown.put("winamp.exe", "Winamp");
		shown.put("TIDAL.exe", "TIDAL");
		shown.put("com.squirrel.TIDAL.TIDAL", "TIDAL");
		shown.put("Deezer.exe", "Deezer");
		shown.put("Deezer.62021768415AF_q7m17pa7q8kj0!Deezer.Music", "Deezer");
		shown.put("Amazon Music.exe", "Amazon Music");
		shown.put("com.github.th-ch.youtube-music", "YouTube Music");
		shown.put("AppleInc.AppleMusicWin_nzyj5cx40ttqa!App", "Apple Music");
		shown.put("Microsoft.ZuneMusic_8wekyb3d8bbwe!Microsoft.ZuneMusic", "Media Player");
		for (Map.Entry<String, String> e : shown.entrySet()) {
			assertEquals(e.getValue(), WindowsMediaSource.prettyName(WindowsMediaSource.playerKey(e.getKey())), e.getKey());
		}
	}
}
