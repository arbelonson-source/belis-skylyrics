package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * A video title from a browser that isn't one of the few big ones is cleaned too: "Band - Song (Official Video)" in Arc,
 * Yandex, Thorium, Whale, Zen's Flatpak or a Chrome beta is the song "Song" by "Band", not a song of that whole name by the
 * channel. A music app's titles are left as they are.
 */
class BrowserPlayersTest {
	private static final String VIDEO = "Band - Song (Official Video)";

	private static Track cleaned(String player) {
		return TitleCleaner.clean(new Track(VIDEO, "Some Channel", "", 0, "", player));
	}

	private static void assertBrowser(String player, String from) {
		Track t = cleaned(player);
		assertEquals("Band", t.artist(), from + " (player \"" + player + "\") is a browser");
		assertEquals("Song", t.title(), from + " (player \"" + player + "\") is a browser");
	}

	@Test
	void windowsBrowsersNotNamedByThePlayerList() {
		for (String id : List.of(
				"TheBrowserCompany.Arc_ttt1ap7aakyb4!Arc",
				"C:\\Users\\Me\\AppData\\Local\\Yandex\\YandexBrowser\\Application\\browser.exe",
				"browser.exe",
				"Thorium.QWERTY1234567890ABCD",
				"C:\\Program Files\\Naver\\Naver Whale\\Application\\whale.exe",
				"Cromite",
				"Opera GX Stable",
				"Vivaldi.ABCDEFGHIJ",
				"Zen.exe",
				"floorp.exe",
				"C:\\Program Files\\Mullvad Browser\\Browser\\mullvadbrowser.exe",
				"Yandex.ABCDEFGHIJ",
				"QQBrowser.exe",
				"com.brave.Browser",
				"CocCoc.ABCDEF")) {
			assertBrowser(WindowsMediaSource.playerKey(id), "Windows app id " + id);
		}
	}

	@Test
	void linuxBrowsersByTheirOwnPlayerName() {
		for (String bus : List.of(
				"org.mpris.MediaPlayer2.chromium.instance1234",
				"org.mpris.MediaPlayer2.firefox.instance_1_42",
				"org.mpris.MediaPlayer2.zen.instance_1_7",
				"org.mpris.MediaPlayer2.app.zen_browser.zen",
				"org.mpris.MediaPlayer2.librewolf.instance_1_3",
				"org.mpris.MediaPlayer2.floorp.instance_1_5",
				"org.mpris.MediaPlayer2.google-chrome-beta.instance99",
				"org.mpris.MediaPlayer2.microsoft-edge.instance5",
				"org.mpris.MediaPlayer2.yandex_browser.instance12",
				"org.mpris.MediaPlayer2.yandex-browser-stable.instance7",
				"org.mpris.MediaPlayer2.qqbrowser",
				"org.mpris.MediaPlayer2.thorium-browser.instance8",
				"org.mpris.MediaPlayer2.net.mullvad.MullvadBrowser",
				"org.mpris.MediaPlayer2.org.kde.falkon",
				"org.mpris.MediaPlayer2.qutebrowser",
				"org.mpris.MediaPlayer2.konqueror",
				"org.mpris.MediaPlayer2.icecat.instance_1_2",
				"org.mpris.MediaPlayer2.seamonkey",
				"org.mpris.MediaPlayer2.plasma-browser-integration")) {
			assertBrowser(MprisSource.playerId(bus), "MPRIS bus " + bus);
		}
	}

	@Test
	void musicAppsAreNotBrowsers() {
		List<String> players = List.of(
				// Windows keys
				WindowsMediaSource.playerKey("Spotify.exe"),
				WindowsMediaSource.playerKey("Microsoft.ZuneMusic_8wekyb3d8bbwe!Microsoft.ZuneMusic"),
				WindowsMediaSource.playerKey("AppleInc.AppleMusicWin_nzyj5cx40ttqa!App"),
				WindowsMediaSource.playerKey("vlc.exe"),
				WindowsMediaSource.playerKey("foobar2000.exe"),
				WindowsMediaSource.playerKey("MusicBee.exe"),
				WindowsMediaSource.playerKey("AIMP.exe"),
				WindowsMediaSource.playerKey("TIDAL.exe"),
				WindowsMediaSource.playerKey("Deezer.exe"),
				WindowsMediaSource.playerKey("AmazonMobileLLC.AmazonMusic_kc6t79cpj4tp0!AmazonMusic"),
				WindowsMediaSource.playerKey("com.github.th-ch.youtube-music"),
				WindowsMediaSource.playerKey("C:\\Program Files\\Cider\\Cider.exe"),
				WindowsMediaSource.playerKey("C:\\Program Files\\Some Player\\SomePlayer.exe"),
				WindowsMediaSource.playerKey("iTunes.exe"),
				WindowsMediaSource.playerKey("PotPlayerMini64.exe"),
				WindowsMediaSource.playerKey("Plexamp.exe"),
				// Yandex's music app, not its browser
				WindowsMediaSource.playerKey("ru.yandex.desktop.music"),
				// Linux players
				MprisSource.playerId("org.mpris.MediaPlayer2.spotify"),
				MprisSource.playerId("org.mpris.MediaPlayer2.vlc"),
				MprisSource.playerId("org.mpris.MediaPlayer2.rhythmbox"),
				MprisSource.playerId("org.mpris.MediaPlayer2.io.bassi.Amberol"),
				MprisSource.playerId("org.mpris.MediaPlayer2.org.gnome.Music"),
				MprisSource.playerId("org.mpris.MediaPlayer2.elisa"),
				MprisSource.playerId("org.mpris.MediaPlayer2.strawberry"),
				MprisSource.playerId("org.mpris.MediaPlayer2.mpv"),
				MprisSource.playerId("org.mpris.MediaPlayer2.spotifyd.instance1234"),
				MprisSource.playerId("org.mpris.MediaPlayer2.ncspot"),
				MprisSource.playerId("org.mpris.MediaPlayer2.Lollypop"),
				MprisSource.playerId("org.mpris.MediaPlayer2.tauon"),
				MprisSource.playerId("org.mpris.MediaPlayer2.audacious"),
				MprisSource.playerId("org.mpris.MediaPlayer2.kdeconnect.mpris_000001"),
				MprisSource.playerId("org.mpris.MediaPlayer2.Feishin"),
				MprisSource.playerId("org.mpris.MediaPlayer2.yandex-music"),
				// a music player for all its name
				MprisSource.playerId("org.mpris.MediaPlayer2.gmusicbrowser"));
		for (String player : players) {
			Track t = cleaned(player);
			assertEquals(VIDEO, t.title(), "\"" + player + "\" is a music app: its title is the song's");
			assertEquals("Some Channel", t.artist(), "\"" + player + "\" is a music app: its artist is the song's");
		}
	}
}
