package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.freedesktop.dbus.types.Variant;
import org.junit.jupiter.api.Test;

/**
 * Every Chromium-based browser (Chrome, Chromium, Brave, Edge, Vivaldi, Opera) takes the bus name
 * "org.mpris.MediaPlayer2.chromium.instance&lt;pid&gt;", and Firefox's forks keep Firefox's
 * "org.mpris.MediaPlayer2.firefox.instance_…": shown by that name, a Brave user was told SkyLyrics follows "Chrome". The
 * browser's own name is in its org.mpris.MediaPlayer2 properties (DesktopEntry, Identity). Which player is followed, and
 * the Player choice saved in the settings ("chrom", "firefox"), go by the bus name as before.
 */
class MprisBrowserNameTest {
	private static final String CHROMIUM_BUS = "org.mpris.MediaPlayer2.chromium.instance4242";
	private static final String FIREFOX_BUS = "org.mpris.MediaPlayer2.firefox.instance_1_77";
	private static final String SPOTIFY_BUS = "org.mpris.MediaPlayer2.spotify";

	/** Players on the bus; each plays a song named after its bus name and answers its org.mpris.MediaPlayer2 properties. */
	private static class Players implements MprisSource.Reader {
		final List<String> names;
		final Map<String, Map<String, Variant<?>>> app;
		final Map<String, AtomicInteger> asked = new ConcurrentHashMap<>();

		Players(List<String> names, Map<String, Map<String, Variant<?>>> app) {
			this.names = names;
			this.app = app;
		}

		@Override
		public List<String> names() {
			return names;
		}

		@Override
		public MprisSource.Reading read(String busName) {
			return new MprisSource.Reading(busName, new Track("Song of " + busName, "Made Up Band", "", 200_000, "",
					MprisSource.playerId(busName)), 5000, true, "/id");
		}

		@Override
		public Map<String, Variant<?>> appProperties(String busName) {
			asked.computeIfAbsent(busName, b -> new AtomicInteger()).incrementAndGet();
			return app.getOrDefault(busName, Map.of());
		}
	}

	private static Map<String, Variant<?>> app(String identity, String desktopEntry) {
		return Map.of("Identity", new Variant<>(identity), "DesktopEntry", new Variant<>(desktopEntry));
	}

	/** Polls until a song shows; the name the reader then gives the player. */
	private static String shownName(MprisSource source) throws Exception {
		long giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
		while (source.poll().track().isNone()) {
			if (System.nanoTime() - giveUp > 0) {
				fail("no song showed");
			}
			Thread.sleep(20);
		}
		return source.displayName();
	}

	private static String shownName(String bus, Map<String, Variant<?>> app) throws Exception {
		MprisSource source = new MprisSource(() -> "", new Players(List.of(bus), Map.of(bus, app)));
		source.answerWaitMs = 200;
		try {
			return shownName(source);
		} finally {
			source.close();
		}
	}

	@Test
	void aChromiumBasedBrowserIsShownByItsOwnName() throws Exception {
		assertEquals("Chrome", shownName(CHROMIUM_BUS, app("Google Chrome", "google-chrome")));
		assertEquals("Chrome", shownName(CHROMIUM_BUS, app("Google Chrome", "com.google.Chrome")), "the Flatpak");
		assertEquals("Chromium", shownName(CHROMIUM_BUS, app("Chromium", "chromium-browser")));
		assertEquals("Brave", shownName(CHROMIUM_BUS, app("Brave", "brave-browser")));
		assertEquals("Brave", shownName(CHROMIUM_BUS, app("Brave", "com.brave.Browser")), "the Flatpak");
		assertEquals("Edge", shownName(CHROMIUM_BUS, app("Microsoft Edge", "microsoft-edge")));
		assertEquals("Vivaldi", shownName(CHROMIUM_BUS, app("Vivaldi", "vivaldi-stable")));
		assertEquals("Opera", shownName(CHROMIUM_BUS, app("Opera", "opera")));
		// One this list doesn't know says its product name
		assertEquals("Thorium", shownName(CHROMIUM_BUS, app("Thorium", "thorium-browser")));
		// One that says nothing keeps the old name
		assertEquals("Chrome", shownName(CHROMIUM_BUS, Map.of()));
	}

	@Test
	void aFirefoxForkIsShownByItsOwnName() throws Exception {
		// Firefox's Identity is its vendor and its app name ("Mozilla firefox"), its DesktopEntry the app name
		assertEquals("Firefox", shownName(FIREFOX_BUS, app("Mozilla firefox", "firefox")));
		assertEquals("Firefox", shownName(FIREFOX_BUS, app("Mozilla firefox", "org.mozilla.firefox")), "the Flatpak");
		assertEquals("LibreWolf", shownName(FIREFOX_BUS, app("LibreWolf librewolf", "librewolf")));
		assertEquals("Floorp", shownName(FIREFOX_BUS, app("Ablaze floorp", "floorp")));
		assertEquals("Waterfox", shownName(FIREFOX_BUS, app("Waterfox waterfox", "waterfox")));
		assertEquals("Zen", shownName(FIREFOX_BUS, app("Zen zen", "app.zen_browser.zen")));
		// One this list doesn't know: its app name, not "vendor name"
		assertEquals("Mercury", shownName(FIREFOX_BUS, app("Someone mercury", "mercury")));
		assertEquals("Firefox", shownName(FIREFOX_BUS, Map.of()));
	}

	@Test
	void otherPlayersAreNotAskedAndKeepTheirNames() throws Exception {
		Players players = new Players(List.of(SPOTIFY_BUS), Map.of(SPOTIFY_BUS, app("Something Else", "something-else")));
		MprisSource source = new MprisSource(() -> "", players);
		source.answerWaitMs = 200;
		try {
			assertEquals("Spotify", shownName(source));
			assertEquals(null, players.asked.get(SPOTIFY_BUS), "Spotify's own bus name says who it is");
		} finally {
			source.close();
		}
	}

	@Test
	void aBrowserIsAskedItsNameOnce() throws Exception {
		Players players = new Players(List.of(CHROMIUM_BUS), Map.of(CHROMIUM_BUS, app("Brave", "brave-browser")));
		MprisSource source = new MprisSource(() -> "", players);
		source.answerWaitMs = 200;
		try {
			assertEquals("Brave", shownName(source));
			for (int i = 0; i < 4; i++) {
				source.poll();
			}
			assertEquals("Brave", source.displayName());
			assertEquals(1, players.asked.get(CHROMIUM_BUS).get(), "asked again on every poll");
		} finally {
			source.close();
		}
	}

	/** The Player choice saved in the settings is part of the bus name ("chrom", "firefox"): it still picks these browsers. */
	@Test
	void theSavedPlayerChoiceStillPicksTheseBrowsers() throws Exception {
		for (String[] choice : new String[][] {{"chrom", CHROMIUM_BUS, "Brave"}, {"firefox", FIREFOX_BUS, "LibreWolf"}}) {
			Players players = new Players(List.of(SPOTIFY_BUS, choice[1]), Map.of(
					CHROMIUM_BUS, app("Brave", "brave-browser"), FIREFOX_BUS, app("LibreWolf librewolf", "librewolf")));
			MprisSource source = new MprisSource(() -> choice[0], players);
			source.answerWaitMs = 200;
			try {
				long giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
				Snapshot s;
				// Both play: the saved choice wins once its answer is in (Spotify's may come in first on a busy machine)
				while (!(s = source.poll()).track().title().equals("Song of " + choice[1])) {
					if (System.nanoTime() - giveUp > 0) {
						fail("\"" + choice[0] + "\" never picked " + choice[2] + "; the last poll: " + s.track());
					}
					Thread.sleep(20);
				}
				assertEquals(choice[2], source.displayName(), "\"" + choice[0] + "\"");
			} finally {
				source.close();
			}
		}
	}

	/**
	 * GNOME Web (WebKit) takes a bus name per media session: "org.gnome.Epiphany.Sandboxed.instance-3" in WebKit's source
	 * today, "org.gnome.Epiphany.instance-3" in an older report. Its window number stayed in the player's id, so it was
	 * shown as "Instance-3" and was another player for every tab; a plain WebKit app's "webkit.instance4242-7" was
	 * already "webkit".
	 */
	@Test
	void gnomeWebIsOnePlayerWhateverItsSessionNumber() throws Exception {
		String sandboxed = "org.mpris.MediaPlayer2.org.gnome.Epiphany.Sandboxed.instance-3";
		assertEquals("org.gnome.Epiphany", MprisSource.playerId(sandboxed));
		assertEquals("org.gnome.Epiphany", MprisSource.playerId("org.mpris.MediaPlayer2.org.gnome.Epiphany.Sandboxed.instance-12"));
		assertEquals("org.gnome.Epiphany", MprisSource.playerId("org.mpris.MediaPlayer2.org.gnome.Epiphany.instance-3"));
		assertEquals("webkit", MprisSource.playerId("org.mpris.MediaPlayer2.webkit.instance4242-7"));
		assertEquals("GNOME Web", MprisSource.prettyName(MprisSource.playerId(sandboxed)));

		// A Player choice typed into the settings ("epiphany") picks it, under its next session's name too
		String next = "org.mpris.MediaPlayer2.org.gnome.Epiphany.Sandboxed.instance-4";
		java.util.concurrent.atomic.AtomicReference<List<String>> onBus = new java.util.concurrent.atomic.AtomicReference<>(List.of(SPOTIFY_BUS, sandboxed));
		Players players = new Players(List.of(), Map.of()) {
			@Override
			public List<String> names() {
				return onBus.get();
			}
		};
		MprisSource source = new MprisSource(() -> "epiphany", players);
		source.answerWaitMs = 200;
		try {
			for (String bus : List.of(sandboxed, next)) {
				onBus.set(List.of(SPOTIFY_BUS, bus));
				long giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
				Snapshot s;
				while (!(s = source.poll()).track().title().equals("Song of " + bus)) {
					if (System.nanoTime() - giveUp > 0) {
						fail("\"epiphany\" never picked " + bus + "; the last poll: " + s.track());
					}
					Thread.sleep(20);
				}
				assertEquals("GNOME Web", source.displayName(), bus);
			}
		} finally {
			source.close();
		}
	}
}
