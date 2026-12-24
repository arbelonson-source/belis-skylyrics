package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

class WindowsMediaSourceTest {
	private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
	/**
	 * Test machines can be slow to start PowerShell (antivirus scans, cold caches), and the build tests several
	 * Minecraft versions at once, so several start together; the game uses 20 s and 4 s. A cold PowerShell can be slow
	 * to answer its first question too (GitHub's Windows machine took over 15 s). A test that wants an answer waits for
	 * the answer itself, so both are only there to end a test whose helper hangs.
	 */
	private static final long START_MS = 150_000, REPLY_MS = 120_000;
	/**
	 * The wait for a question a stand-in helper never answers. However long it is, it ends the same way, without an
	 * answer, so the tests that count missed answers keep it short.
	 */
	private static final long UNANSWERED_MS = 50;

	@TempDir
	Path dir;

	/** The helper is rewritten through a temp file of its own, tried again while Windows holds the file, and no temp file stays. */
	@Test
	void helperScriptIsWrittenThroughAUniqueTempFileWithRetries() throws Exception {
		Path script = dir.resolve("windows-media.ps1");
		Files.writeString(script, "old");
		int[] calls = {0};
		java.util.List<Path> temps = new java.util.ArrayList<>();
		WindowsMediaSource.writeScript(script, "new".getBytes(java.nio.charset.StandardCharsets.UTF_8), (from, to, opts) -> {
			temps.add(from);
			if (++calls[0] <= 2) {
				throw new java.nio.file.AccessDeniedException(to.toString());
			}
			Files.move(from, to, opts);
		});
		assertEquals(3, calls[0]);
		assertEquals("new", Files.readString(script));
		assertFalse(temps.get(0).getFileName().toString().equals("windows-media.ps1.tmp"), "a unique name, not the fixed one");
		try (var left = Files.list(dir)) {
			assertEquals(List.of(script), left.toList(), "no temp file left behind");
		}
	}

	@Test
	void playerNamesFromWindowsAppIds() {
		assertEquals("spotify", WindowsMediaSource.playerKey("Spotify.exe"));
		assertEquals("spotify", WindowsMediaSource.playerKey("SpotifyAB.SpotifyMusic_zpdnekdrzrea0!Spotify"));
		assertEquals("edge", WindowsMediaSource.playerKey("MSEdge"));
		assertEquals("chrome", WindowsMediaSource.playerKey("Chrome"));
		assertEquals("firefox", WindowsMediaSource.playerKey("308046B0AF4A39CB"));
		assertEquals("media player", WindowsMediaSource.playerKey("Microsoft.ZuneMusic_8wekyb3d8bbwe!Microsoft.ZuneMusic"));
		assertEquals("apple music", WindowsMediaSource.playerKey("AppleInc.AppleMusicWin_nzyj5cx40ttqa!App"));
		assertEquals("vlc", WindowsMediaSource.playerKey("vlc.exe"));
		assertEquals("someplayer", WindowsMediaSource.playerKey("C:\\Program Files\\Some Player\\SomePlayer.exe"));
		assertEquals("Media Player", WindowsMediaSource.prettyName("media player"));
		assertEquals("Someplayer", WindowsMediaSource.prettyName("someplayer"));
	}

	@Test
	void playersWithTheirOwnSpellingKeepIt() {
		assertEquals("iTunes", WindowsMediaSource.prettyName(WindowsMediaSource.playerKey("iTunes.exe")));
		assertEquals("iTunes", WindowsMediaSource.prettyName(WindowsMediaSource.playerKey("C:\\Program Files\\iTunes\\iTunes.exe")));
		assertEquals("iTunes", WindowsMediaSource.prettyName(WindowsMediaSource.playerKey("AppleInc.iTunes_nzyj5cx40ttqa!iTunes")));
		assertEquals("foobar2000", WindowsMediaSource.prettyName(WindowsMediaSource.playerKey("foobar2000.exe")));
		assertEquals("foobar2000", WindowsMediaSource.prettyName(WindowsMediaSource.playerKey("C:\\Program Files\\foobar2000\\foobar2000.exe")));
	}

	private static String shownAs(String appId) {
		return WindowsMediaSource.prettyName(WindowsMediaSource.playerKey(appId));
	}

	/**
	 * Other common Windows players whose app id makes a wrong name ("Mpc-hc64", "Potplayermini64", "App" for Apple TV,
	 * "Amazonmobilellc.amazonmusic") are named their own way, and the ones that came out right stay so.
	 */
	@Test
	void moreCommonPlayersAreNamedTheirOwnWay() {
		assertEquals("MPC-HC", shownAs("mpc-hc64.exe"));
		assertEquals("MPC-HC", shownAs("C:\\Program Files\\MPC-HC\\mpc-hc64.exe"));
		assertEquals("MPC-HC", shownAs("mpc-hc.exe"));
		assertEquals("MPC-BE", shownAs("C:\\Program Files\\MPC-BE x64\\mpc-be64.exe"));
		assertEquals("PotPlayer", shownAs("C:\\Program Files\\DAUM\\PotPlayer\\PotPlayerMini64.exe"));
		assertEquals("PotPlayer", shownAs("PotPlayerMini.exe"));
		assertEquals("MediaMonkey", shownAs("C:\\Program Files\\MediaMonkey\\MediaMonkey.exe"));
		assertEquals("mpv", shownAs("mpv.exe"));
		assertEquals("Amazon Music", shownAs("C:\\Users\\Someone\\AppData\\Local\\Amazon Music\\Amazon Music.exe"));
		assertEquals("Amazon Music", shownAs("AmazonMobileLLC.AmazonMusic_kc6t79cpj4tp0!AmazonMobileLLC.AmazonMusic"));
		assertEquals("YouTube Music", shownAs("com.github.th-ch.youtube-music"));
		assertEquals("Movies & TV", shownAs("Microsoft.ZuneVideo_8wekyb3d8bbwe!Microsoft.ZuneVideo"));
		assertEquals("Apple TV", shownAs("AppleInc.AppleTVWin_nzyj5cx40ttqa!App"));
		assertEquals("Windows Media Player", shownAs("Microsoft.Windows.MediaPlayer32"));
		assertEquals("Apple Music", shownAs("AppleInc.AppleMusicWin_nzyj5cx40ttqa!App"));
		assertEquals("Media Player", shownAs("Microsoft.ZuneMusic_8wekyb3d8bbwe!Microsoft.ZuneMusic"));
		for (String right : List.of("Winamp", "Deezer", "Opera", "Brave", "Vivaldi", "Plexamp", "Qobuz", "Chromium")) {
			assertEquals(right, shownAs(right + ".exe"));
		}
		// The Player setting's choices still pick the same players
		assertFalse(WindowsMediaSource.playerKey("Microsoft.Windows.MediaPlayer32").contains("media player"),
				"the old Windows Media Player is not the Media Player choice (the Windows 11 app), as before");
		assertTrue(WindowsMediaSource.playerKey("Chromium.exe").contains("chrom"));
	}

	@Test
	void pathsAreQuotedForPowerShell() {
		assertEquals("'C:\\Users\\O''Brien\\[modpack] 1.21'", WindowsMediaSource.quote(Path.of("C:\\Users\\O'Brien\\[modpack] 1.21")));
		// PowerShell ends a single-quoted string at curly quotes too, so a folder like "Beli’s Pack" needs them doubled
		assertEquals("'D:\\Games\\Beli\u2019\u2019s Pack\\\u2018\u2018x\u2018\u2018\u201A\u201A\u201B\u201B'",
				WindowsMediaSource.quote(Path.of("D:\\Games\\Beli\u2019s Pack\\\u2018x\u2018\u201A\u201B")));
	}

	@Test
	void positionMovesOnWhilePlaying() {
		// Reported 61 s in, 2 s ago
		assertEquals(63_000, WindowsMediaSource.position(61_000, 1_000_000, true, 200_000, 1_002_000));
		// Paused: stays put
		assertEquals(61_000, WindowsMediaSource.position(61_000, 1_000_000, false, 200_000, 1_002_000));
		// Never past the end, never below zero, and no guessing without a timestamp
		assertEquals(200_000, WindowsMediaSource.position(199_000, 1_000_000, true, 200_000, 1_500_000));
		assertEquals(0, WindowsMediaSource.position(-50, WindowsMediaSource.NO_TIME, true, 0, 1_000));
		assertEquals(61_000, WindowsMediaSource.position(61_000, WindowsMediaSource.NO_TIME, true, 200_000, 1_002_000));
	}

	@Test
	void positionFollowsPlaybackSpeed() {
		// Reported 61 s in, 2 s ago, at 1.5x: 3 s of song have passed
		assertEquals(64_000, WindowsMediaSource.position(61_000, 1_000_000, true, 200_000, 1_002_000, 1.5));
		assertEquals(65_000, WindowsMediaSource.position(61_000, 1_000_000, true, 200_000, 1_002_000, 2.0));
		// Paused: speed doesn't matter
		assertEquals(61_000, WindowsMediaSource.position(61_000, 1_000_000, false, 200_000, 1_002_000, 2.0));
		// Silly speeds count as normal
		for (double silly : new double[] {0, -1, 4.5, 100, Double.NaN, Double.POSITIVE_INFINITY}) {
			assertEquals(63_000, WindowsMediaSource.position(61_000, 1_000_000, true, 200_000, 1_002_000, silly), "rate " + silly);
		}
		assertEquals(4.0, WindowsMediaSource.saneRate(4.0));
	}

	@Test
	void readsPlaybackSpeedFromPollAnswers() {
		JsonObject reply = JsonParser.parseString("""
				{"seq":3,"ok":true,"sessions":[
				 {"id":"MSEdge","title":"Fast","status":"Playing","positionMs":10000,"startMs":0,"endMs":0,"updatedMs":1000,"rate":1.5},
				 {"id":"Spotify.exe","title":"Plain","status":"Playing","positionMs":10000,"startMs":0,"endMs":0,"updatedMs":1000},
				 {"id":"Chrome","title":"Odd","status":"Playing","positionMs":10000,"startMs":0,"endMs":0,"updatedMs":1000,"rate":"fast"}
				]}""").getAsJsonObject();
		List<WindowsMediaSource.Session> s = WindowsMediaSource.sessions(reply, 3000);
		assertEquals(1.5, s.get(0).rate());
		assertEquals(13_000, s.get(0).positionMs());
		assertEquals(1.0, s.get(1).rate());
		assertEquals(12_000, s.get(1).positionMs());
		assertEquals(1.0, s.get(2).rate());
	}

	@Test
	void helperErrorsComeFromCodes() {
		assertEquals("Windows' media controls aren't available (boom)", WindowsMediaSource.helperError(
				JsonParser.parseString("{\"ready\":false,\"code\":\"unavailable\",\"detail\":\"boom\",\"error\":\"unavailable: boom\"}").getAsJsonObject()));
		assertEquals("Windows' media controls stopped answering (late)", WindowsMediaSource.helperError(
				JsonParser.parseString("{\"ok\":false,\"code\":\"stopped\",\"detail\":\"late\"}").getAsJsonObject()));
		assertEquals("Nothing is playing", WindowsMediaSource.helperError(
				JsonParser.parseString("{\"ok\":false,\"error\":\"Nothing is playing\"}").getAsJsonObject()));
		assertEquals("", WindowsMediaSource.helperError(JsonParser.parseString("{\"ok\":false}").getAsJsonObject()));
	}

	@Test
	void keepsFollowingTheSameAppWhenAnEarlierPlayerCloses() {
		Track t = new Track("A", "", "", 0, "", "chrome");
		// Followed Spotify#2; the player before it closed, so Spotify is #1 now and Edge (playing) is #0
		List<WindowsMediaSource.Session> sessions = List.of(
				new WindowsMediaSource.Session(0, "MSEdge", t, 0, true, 1.0),
				new WindowsMediaSource.Session(1, "Spotify.exe", t, 0, true, 1.0));
		assertEquals("Spotify.exe#1", WindowsMediaSource.followKey(sessions, "Spotify.exe#2"));
		// The exact key is still there: unchanged
		assertEquals("MSEdge#0", WindowsMediaSource.followKey(sessions, "MSEdge#0"));
		// Two tabs of one app: prefer the one playing
		List<WindowsMediaSource.Session> tabs = List.of(
				new WindowsMediaSource.Session(0, "Chrome", t, 0, false, 1.0),
				new WindowsMediaSource.Session(1, "Chrome", t, 0, true, 1.0));
		assertEquals("Chrome#1", WindowsMediaSource.followKey(tabs, "Chrome#5"));
		// The app is gone, or nothing followed yet
		assertEquals("Gone.exe#0", WindowsMediaSource.followKey(sessions, "Gone.exe#0"));
		assertEquals(null, WindowsMediaSource.followKey(sessions, null));
		// And the picker then sticks with it, as it does for an exact key
		assertEquals("Spotify.exe#1", PlayerPicker.choose(sessions, WindowsMediaSource.Session::key, s -> "x",
				WindowsMediaSource.Session::playing, "", WindowsMediaSource.followKey(sessions, "Spotify.exe#2")).key());
	}

	@Test
	void theFirstStartMayTakeLonger() {
		assertEquals(45_000, WindowsMediaSource.startLimitMs(20_000, false));
		assertEquals(20_000, WindowsMediaSource.startLimitMs(20_000, true));
		assertEquals(150_000, WindowsMediaSource.startLimitMs(150_000, false), "never shortens a longer limit");
	}

	@Test
	void readsPollAnswers() {
		JsonObject reply = JsonParser.parseString("""
				{"seq":3,"ok":true,"sessions":[
				 {"id":"Spotify.exe","title":"Song One","artist":"Made Up Band","album":"Made Up Album","status":"Playing",
				  "positionMs":11000,"startMs":1000,"endMs":201000,"updatedMs":5000,"cover":""},
				 {"id":"MSEdge","title":"Made Up Band - Video Song (Official Video)","artist":"Made Up Band","status":"Paused",
				  "positionMs":5000,"startMs":0,"endMs":0,"updatedMs":0,"cover":"/covers/cover-1.img"},
				 {"id":"Silent.exe","title":"","status":"Playing"},
				 "junk"
				]}""").getAsJsonObject();
		List<WindowsMediaSource.Session> sessions = WindowsMediaSource.sessions(reply, 6000);
		assertEquals(2, sessions.size());

		WindowsMediaSource.Session spotify = sessions.get(0);
		assertTrue(spotify.playing());
		assertEquals(11_000, spotify.positionMs(), "counted from the start time, plus the second since the report");
		assertEquals(new Track("Song One", "Made Up Band", "Made Up Album", 200_000, "", "spotify"), spotify.track());

		WindowsMediaSource.Session edge = sessions.get(1);
		assertFalse(edge.playing());
		assertEquals("Video Song", edge.track().title(), "browser titles are cleaned like on Linux");
		assertEquals("edge", edge.track().player());
		assertTrue(edge.track().artUrl().startsWith("file:"), edge.track().artUrl());
		assertEquals(0, edge.track().lengthMs());
	}

	@Test
	void backsOffWhenTheHelperIsGoneSoonAfterStarting() {
		long s = 1_000_000_000L;
		assertTrue(WindowsMediaSource.shouldBackOff(false, s, s + 2_000_000_000L), "died after 2 s");
		assertFalse(WindowsMediaSource.shouldBackOff(false, s, s + 11_000_000_000L), "ran for a while first");
		assertFalse(WindowsMediaSource.shouldBackOff(true, s, s + 2_000_000_000L), "still running");
	}

	@Test
	void retryDelayGrowsAndIsCapped() {
		long s = 1_000_000_000L;
		assertEquals(15 * s, WindowsMediaSource.retryDelayNs(0));
		assertEquals(15 * s, WindowsMediaSource.retryDelayNs(1));
		assertEquals(30 * s, WindowsMediaSource.retryDelayNs(2));
		assertEquals(60 * s, WindowsMediaSource.retryDelayNs(3));
		assertEquals(120 * s, WindowsMediaSource.retryDelayNs(4));
		assertEquals(240 * s, WindowsMediaSource.retryDelayNs(5));
		assertEquals(300 * s, WindowsMediaSource.retryDelayNs(6));
		assertEquals(300 * s, WindowsMediaSource.retryDelayNs(7));
		assertEquals(300 * s, WindowsMediaSource.retryDelayNs(1000));
		assertEquals(300 * s, WindowsMediaSource.retryDelayNs(Integer.MAX_VALUE));
	}

	@Test
	void lastLogLineIsTheLastNonEmptyLine() throws Exception {
		Path log = dir.resolve("windows-media.log");
		assertEquals("", WindowsMediaSource.lastLogLine(log), "no file");
		Files.writeString(log, "");
		assertEquals("", WindowsMediaSource.lastLogLine(log), "empty file");
		Files.writeString(log, "first\r\nCannot run: blocked by policy  \r\n\r\n   \n");
		assertEquals(" (Cannot run: blocked by policy)", WindowsMediaSource.lastLogLine(log));
		Files.write(log, "\uFEFFh\0e\0y\0\n\0".getBytes(java.nio.charset.StandardCharsets.UTF_8));
		assertEquals(" (hey)", WindowsMediaSource.lastLogLine(log), "UTF-16 look-alike");
	}

	/** A new helper must not inherit the old one's unanswered questions, or it would be thrown away after one miss. */
	@Test
	@Timeout(60)
	void missedRepliesDoNotCarryOverToANewHelper() throws Exception {
		assumeTrue(!WINDOWS && Files.isExecutable(Path.of("/bin/sh")), "needs a POSIX shell for the stand-in helper");
		int[] starts = {0};
		String body = "printf '{\"ready\":true}\\n'; while read l; do :; done";
		WindowsMediaSource source = new WindowsMediaSource(() -> "", dir, (script, covers) -> {
			starts[0]++;
			return List.of("/bin/sh", "-c", body);
		}, START_MS, UNANSWERED_MS);
		try {
			assertThrows(IOException.class, source::poll);
			assertThrows(IOException.class, source::poll); // two misses on the first helper
			source.close();
			assertThrows(IOException.class, source::poll); // one miss on the second
			assertThrows(IOException.class, source::poll); // two: must still be the same helper
			assertEquals(2, starts[0]);
		} finally {
			source.close();
		}
	}

	/**
	 * A helper that says it is ready and then never answers is stopped and a fresh one started at once; when that one never
	 * answers either, the next waits out the back-off instead of a new PowerShell every third poll (about every 13 s in the
	 * game) for as long as the game runs.
	 */
	@Test
	@Timeout(60)
	void aHelperThatNeverAnswersIsNotStartedAgainAtOnce() throws Exception {
		assumeTrue(!WINDOWS && Files.isExecutable(Path.of("/bin/sh")), "needs a POSIX shell for the stand-in helper");
		int[] starts = {0};
		String body = "printf '{\"ready\":true}\\n'; while read l; do :; done";
		WindowsMediaSource source = new WindowsMediaSource(() -> "", dir, (script, covers) -> {
			starts[0]++;
			return List.of("/bin/sh", "-c", body);
		}, START_MS, UNANSWERED_MS);
		try {
			for (int i = 0; i < 3; i++) {
				assertThrows(IOException.class, source::poll); // three questions without an answer: stuck, stopped
			}
			assertEquals(1, starts[0]);
			for (int i = 0; i < 3; i++) {
				assertThrows(IOException.class, source::poll); // a fresh one at once, which hangs too
			}
			assertEquals(2, starts[0]);
			for (int i = 0; i < 6; i++) {
				IOException e = assertThrows(IOException.class, source::poll);
				assertEquals("Windows didn't say what's playing in time", e.getMessage());
			}
			assertEquals(2, starts[0], "waits before starting another");
			assertEquals(1, source.failuresInARow());
			source.retryNow();
			assertThrows(IOException.class, source::poll);
			assertEquals(3, starts[0], "after the wait it tries again");
		} finally {
			source.close();
		}
	}

	/** A helper that has answered and then gets stuck is started again at once: one hang is not a PC that can't run it. */
	@Test
	@Timeout(60)
	void aHelperThatAnsweredAndThenGetsStuckIsStartedAgainAtOnce() throws Exception {
		assumeTrue(!WINDOWS && Files.isExecutable(Path.of("/bin/sh")), "needs a POSIX shell for the stand-in helper");
		int[] starts = {0};
		String body = "printf '{\"ready\":true}\\n'; read n cmd rest; "
				+ "printf '{\"seq\":%s,\"ok\":true,\"sessions\":[{\"index\":0,\"id\":\"Spotify.exe\",\"title\":\"Song\",\"status\":\"Playing\",\"positionMs\":1000,\"startMs\":0,\"endMs\":0,\"updatedMs\":0}]}\\n' \"$n\"; "
				+ "while read l; do :; done";
		// The answers it gives must come within the wait, and on a busy test machine 300 ms was close for a shell to
		// answer; the questions it never answers end the same way after any wait, so only those get a short one
		WindowsMediaSource source = new WindowsMediaSource(() -> "", dir, (script, covers) -> {
			starts[0]++;
			return List.of("/bin/sh", "-c", body);
		}, START_MS, 3_000);
		try {
			assertEquals("Song", source.poll().track().title());
			source.replyTimeoutMs = UNANSWERED_MS;
			for (int i = 0; i < 3; i++) {
				assertThrows(IOException.class, source::poll);
			}
			source.replyTimeoutMs = 3_000;
			assertEquals("Song", source.poll().track().title(), "a fresh helper, started straight away");
			assertEquals(2, starts[0]);
			assertEquals(0, source.failuresInARow());
		} finally {
			source.close();
		}
	}

	/**
	 * A helper PowerShell stopped at once says why in windows-media.log, and the error carries that last line; failed
	 * starts are counted, and a helper that answers resets the count.
	 */
	@Test
	@Timeout(60)
	void aBlockedHelperIsNamedInTheErrorAndCountedUntilOneAnswers() throws Exception {
		assumeTrue(!WINDOWS && Files.isExecutable(Path.of("/bin/sh")), "needs a POSIX shell for the stand-in helper");
		int[] starts = {0};
		String blocked = "echo blocked >&2; exit 1";
		String good = "printf '{\"ready\":true}\\n'; while read n cmd rest; do "
				+ "printf '{\"seq\":%s,\"ok\":true,\"sessions\":[{\"index\":0,\"id\":\"Spotify.exe\",\"title\":\"Song\",\"status\":\"Playing\",\"positionMs\":1000,\"startMs\":0,\"endMs\":0,\"updatedMs\":0}]}\\n' \"$n\"; done";
		WindowsMediaSource source = new WindowsMediaSource(() -> "", dir, (script, covers) -> {
			return List.of("/bin/sh", "-c", ++starts[0] <= 2 ? blocked : good);
		}, START_MS, REPLY_MS);
		try {
			IOException first = assertThrows(IOException.class, source::poll);
			assertTrue(first.getMessage().contains("(blocked)"), first.getMessage());
			assertEquals(1, source.failuresInARow());
			source.retryNow();
			IOException second = assertThrows(IOException.class, source::poll);
			assertTrue(second.getMessage().contains("(blocked)"), second.getMessage());
			assertEquals(2, source.failuresInARow());
			source.retryNow();
			assertEquals("Song", source.poll().track().title());
			assertEquals(0, source.failuresInARow(), "a helper that answers starts the count over");
			assertEquals(3, starts[0]);
		} finally {
			source.close();
		}
	}

	/** A helper that answers "ok":false and exits at once must not be started again on every poll. */
	@Test
	@Timeout(60)
	void doesNotRestartAHelperThatKeepsExiting() throws Exception {
		assumeTrue(!WINDOWS && Files.isExecutable(Path.of("/bin/sh")), "needs a POSIX shell for the stand-in helper");
		int[] starts = {0};
		String body = "printf '{\"ready\":true}\\n'; read line; printf '{\"seq\":1,\"ok\":false,\"error\":\"gone\"}\\n'; exit 2";
		WindowsMediaSource source = new WindowsMediaSource(() -> "", dir, (script, covers) -> {
			starts[0]++;
			return List.of("/bin/sh", "-c", body);
		}, 20_000, 5_000);
		try {
			assertThrows(IOException.class, source::poll);
			for (int i = 0; i < 4; i++) {
				assertThrows(IOException.class, source::poll);
			}
			assertEquals(1, starts[0], "started once, then waited");
		} finally {
			source.close();
		}
	}

	/**
	 * A stand-in helper that says it is ready only once {@code go} exists (as a PowerShell held up by an antivirus scan
	 * would after a while), then answers every poll with one song and writes every other command to {@code commands}.
	 */
	private static String slowHelper(Path go, Path commands, Path pid) {
		return "echo $$ > '" + pid + "'; while [ ! -e '" + go + "' ]; do sleep 0.05; done; printf '{\"ready\":true}\\n'; "
				+ "while read n cmd rest; do case \"$cmd\" in "
				+ "poll) printf '{\"seq\":%s,\"ok\":true,\"sessions\":[{\"index\":0,\"id\":\"Spotify.exe\",\"title\":\"Song\",\"status\":\"Playing\",\"positionMs\":1000,\"startMs\":0,\"endMs\":0,\"updatedMs\":0}]}\\n' \"$n\";; "
				+ "*) echo \"$cmd $rest\" >> '" + commands + "'; printf '{\"seq\":%s,\"ok\":true}\\n' \"$n\";; esac; done";
	}

	/** Polls until the helper has started (bounded), and returns the first reading. */
	private static Snapshot pollUntilStarted(WindowsMediaSource source) throws Exception {
		long until = System.nanoTime() + 30_000_000_000L;
		while (true) {
			try {
				return source.poll();
			} catch (IOException e) {
				assertTrue(MediaTracker.setupPending(e) && System.nanoTime() < until, "only ever starting: " + e.getMessage());
				Thread.sleep(50);
			}
		}
	}

	private static boolean gone(Path pidFile) throws IOException, InterruptedException {
		long pid = Long.parseLong(Files.readString(pidFile).strip());
		long until = System.nanoTime() + 10_000_000_000L;
		while (ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false)) {
			if (System.nanoTime() > until) {
				return false;
			}
			Thread.sleep(20);
		}
		return true;
	}

	private static void waitFor(Path file) throws InterruptedException {
		long until = System.nanoTime() + 20_000_000_000L;
		while (!Files.exists(file)) {
			assertTrue(System.nanoTime() < until, "no " + file.getFileName());
			Thread.sleep(20);
		}
	}

	/**
	 * The first start after boot can take most of a minute (antivirus scans PowerShell). It goes on in the background: a
	 * poll waits only a moment for it and says the reader is starting (no failing reader, so no "can't read" toast), and
	 * play/pause or next pressed meanwhile is not held up behind it. Once it is ready the controls reach the player.
	 */
	@Test
	@Timeout(60)
	void aSlowStartHoldsUpNoPollAndNoControl() throws Exception {
		assumeTrue(!WINDOWS && Files.isExecutable(Path.of("/bin/sh")), "needs a POSIX shell for the stand-in helper");
		Path go = dir.resolve("go"), commands = dir.resolve("commands"), pid = dir.resolve("helper.pid");
		int[] starts = {0};
		WindowsMediaSource source = new WindowsMediaSource(() -> "", dir, (script, covers) -> {
			starts[0]++;
			return List.of("/bin/sh", "-c", slowHelper(go, commands, pid));
		}, 20_000, REPLY_MS);
		source.startWaitMs = 200;
		try {
			long began = System.nanoTime();
			for (int i = 0; i < 3; i++) {
				IOException starting = assertThrows(IOException.class, source::poll);
				assertEquals("Starting Windows PowerShell…", starting.getMessage());
				assertTrue(MediaTracker.setupPending(starting), "nothing failed yet: the tracker shows no error toast for it");
				source.playPause();
				source.next();
			}
			assertTrue(System.nanoTime() - began < 10_000_000_000L, "no poll or control waited for the start");
			assertEquals(1, starts[0], "one start going on, not one per poll");
			Files.createFile(go);
			assertEquals("Song", pollUntilStarted(source).track().title());
			assertEquals(1, starts[0]);
			source.playPause();
			assertEquals(List.of("toggle 0 Spotify.exe"), Files.readAllLines(commands),
					"only the control pressed once the player was known; none pressed during the start is sent late");
		} finally {
			source.close();
		}
	}

	/**
	 * Turning on the demo song (or picking Spotify Web) while the helper is still starting stops that start: no PowerShell
	 * is left to idle while the demo plays. The next poll starts a fresh one.
	 */
	@Test
	@Timeout(60)
	void standByWhileTheHelperIsStartingLeavesNoHelperRunning() throws Exception {
		assumeTrue(!WINDOWS && Files.isExecutable(Path.of("/bin/sh")), "needs a POSIX shell for the stand-in helper");
		Path go = dir.resolve("go"), commands = dir.resolve("commands"), pid = dir.resolve("helper.pid");
		int[] starts = {0};
		WindowsMediaSource source = new WindowsMediaSource(() -> "", dir, (script, covers) -> {
			starts[0]++;
			return List.of("/bin/sh", "-c", slowHelper(go, commands, pid));
		}, 20_000, REPLY_MS);
		source.startWaitMs = 200;
		try {
			long began = System.nanoTime();
			assertThrows(IOException.class, source::poll);
			assertTrue(System.nanoTime() - began < 10_000_000_000L, "the poll did not wait for the start");
			waitFor(pid);
			source.standBy();
			assertTrue(gone(pid), "the helper that was starting is stopped");
			Files.delete(pid);
			Files.createFile(go);
			assertEquals("Song", pollUntilStarted(source).track().title(), "the demo is off again: a fresh helper");
			assertEquals(2, starts[0]);
		} finally {
			source.close();
		}
	}

	/** Runs the real helper script against a made-up media manager (windows-media-fake.ps1). */
	@Test
	@Timeout(300)
	void talksToTheHelper() throws Exception {
		String shell = powershell();
		assumeTrue(shell != null, "PowerShell isn't installed");
		Path fake = Path.of("src/test/resources/windows-media-fake.ps1").toAbsolutePath();
		String[] preferred = {""};
		WindowsMediaSource source = new WindowsMediaSource(() -> preferred[0], dir, (script, covers) -> List.of(
				shell, "-NoLogo", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass",
				"-File", fake.toString(), "-Script", script.toString(), "-CoverDir", covers.toString(),
				"-StartLog", startLog().toString()), START_MS, REPLY_MS);
		try {
			long before = System.currentTimeMillis();
			Snapshot s = startingPoll(source);
			long took = System.currentTimeMillis() - before;
			assertEquals("Song One", s.track().title(), "follows the player that is playing");
			assertTrue(s.playing());
			// The fake's song was at 61 s when PowerShell started it, and has kept playing since
			assertTrue(s.positionMs() >= 61_000 && s.positionMs() <= 61_000 + took + 5_000, "position " + s.positionMs() + " after " + took + " ms");
			assertEquals("Spotify", source.displayName());
			assertTrue(Files.isRegularFile(dir.resolve("windows-media.ps1")));

			source.playPause();
			s = source.poll();
			assertEquals("Song One", s.track().title(), "keeps following it once paused");
			assertFalse(s.playing());

			source.seek(5_000);
			assertEquals(5_000, source.poll().positionMs());

			preferred[0] = "edge";
			s = source.poll();
			assertEquals("Video Song", s.track().title());
			assertEquals("Edge", source.displayName());
			// Both Edge tabs are called "MSEdge"; this must skip the song in the tab being followed, not the other one
			source.next();
			assertEquals("Song Two", source.poll().track().title());

			// The helper went away (say, killed by hand): the next poll starts a fresh one
			source.close();
			assertEquals("Video Song", startingPoll(source).track().title());
		} finally {
			source.close();
		}
	}

	/** A source running the real script against the made-up manager in one of its scenarios. */
	private WindowsMediaSource fakeSource(String shell, String scenario, Path flag, long replyMs) {
		return fakeSource(shell, scenario, flag, replyMs, dir);
	}

	/** As above, with the reader's folder somewhere else. */
	private WindowsMediaSource fakeSource(String shell, String scenario, Path flag, long replyMs, Path readerDir) {
		Path fake = Path.of("src/test/resources/windows-media-fake.ps1").toAbsolutePath();
		Path startLog = startLog();
		return new WindowsMediaSource(() -> "", readerDir, (script, covers) -> List.of(
				shell, "-NoLogo", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass",
				"-File", fake.toString(), "-Script", script.toString(), "-CoverDir", covers.toString(),
				"-Scenario", scenario, "-Flag", flag.toString(), "-StartLog", startLog.toString()), START_MS, replyMs);
	}

	/** Where the made-up manager writes a line as the first thing it does (short, so even the deep-folder tests can). */
	private Path startLog() {
		return dir.toAbsolutePath().resolve("fake-starts.log");
	}

	/** How many times PowerShell got as far as the made-up manager's first line. */
	private long fakeStarts() throws IOException {
		Path log = startLog();
		return Files.exists(log) ? Files.readAllLines(log).size() : 0;
	}

	/**
	 * A poll that starts the helper. PowerShell on a busy test machine has crashed before it ran a line of the script
	 * (GitHub's Linux machine, 2026-11-22): a start that never reached the made-up manager's first line is tried again,
	 * up to three starts, then the test is skipped, as it is about what the helper does once it runs. A start that got
	 * that far fails as before, whatever went wrong after it (in the real helper script too).
	 */
	private Snapshot startingPoll(WindowsMediaSource source) throws Exception {
		for (int start = 1; ; start++) {
			long before = fakeStarts();
			try {
				return source.poll();
			} catch (IOException e) {
				if (fakeStarts() > before) {
					throw e;
				}
				assumeTrue(start < 3, "PowerShell stopped " + start + " times before it ran a line of the script: " + e.getMessage());
				source.retryNow();
			}
		}
	}

	/**
	 * Covers that never open or never finish copying must not make a poll late: the game gives up on a helper after
	 * three polls that take over 4 s, so the helper gives cover work a small budget per poll, timed by its own clock,
	 * and gives up on a song's cover after three tries. Without those limits a hung cover holds the poll for ever, and
	 * the poll never answers (the reply limit here only ends that). Every poll must answer with the song while all
	 * three covers are tried three times each, and given up on, and none is opened again after that.
	 *
	 * <p>Counted in polls and tries, not seconds: GitHub's Windows machine runs this for three versions at once, and a
	 * poll there has taken 3.8 s and over 10 s with the limits in place (batch 19, batch 276).
	 */
	@Test
	@Timeout(600)
	void coversThatHangNeverMakeAPollLate() throws Exception {
		String shell = powershell();
		assumeTrue(shell != null, "PowerShell isn't installed");
		WindowsMediaSource source = fakeSource(shell, "slowcovers", dir.resolve("none"), REPLY_MS);
		Map<String, Long> givenUp = Map.of("A", 3L, "B", 3L, "C", 3L);
		try {
			assertEquals("Slow Song A", startingPoll(source).track().title()); // the helper starts here
			// The helper reads a cover once the song has been there 1.5 s, and only as many as fit in one poll's budget
			int polls = 0;
			while (!coverOpens().equals(givenUp)) {
				assertTrue(polls < 200, "covers opened after " + polls + " polls: " + coverOpens());
				Thread.sleep(300);
				assertEquals("Slow Song A", source.poll().track().title());
				polls++;
			}
			for (int i = 0; i < 3; i++) {
				Snapshot s = source.poll();
				assertEquals("Slow Song A", s.track().title());
				assertEquals("", s.track().artUrl(), "no cover arrived");
			}
			assertEquals(givenUp, coverOpens(), "a cover given up on is not opened again");
		} finally {
			source.close();
		}
	}

	/** How many times the made-up manager's slow covers were opened, by player ("A", "B", "C"). */
	private Map<String, Long> coverOpens() throws IOException {
		Path log = dir.toAbsolutePath().resolve("cover-opens.log");
		if (!Files.exists(log)) {
			return Map.of();
		}
		return Files.readAllLines(log).stream().filter(line -> !line.isBlank())
				.collect(java.util.stream.Collectors.groupingBy(String::trim, java.util.stream.Collectors.counting()));
	}

	/** A player that is slow to answer once keeps showing its last reading for that one poll, and no longer. */
	@Test
	@Timeout(300)
	void aSlowPlayerIsShownOnceMoreThenDropped() throws Exception {
		String shell = powershell();
		assumeTrue(shell != null, "PowerShell isn't installed");
		WindowsMediaSource source = fakeSource(shell, "slowprops", dir.resolve("none"), REPLY_MS);
		try {
			assertEquals("Slow Props Song", startingPoll(source).track().title());
			assertEquals("Slow Props Song", source.poll().track().title(), "late once: the last reading is kept");
			assertSame(Snapshot.NOTHING, source.poll(), "late twice in a row: gone");
		} finally {
			source.close();
		}
	}

	/** A cover read right after the song changed can be the old song's; it is read again a few seconds later. */
	@Test
	@Timeout(300)
	void aCoverIsReadAgainAfterAFewSeconds() throws Exception {
		String shell = powershell();
		assumeTrue(shell != null, "PowerShell isn't installed");
		WindowsMediaSource source = fakeSource(shell, "newcover", dir.resolve("none"), REPLY_MS);
		try {
			String first = null, latest = null;
			long end = System.currentTimeMillis() + 90_000;
			Snapshot s = startingPoll(source);
			while (true) {
				String art = s.track().artUrl();
				if (!art.isEmpty()) {
					latest = Files.readString(Path.of(java.net.URI.create(art)));
					if (first == null) {
						first = latest;
					}
				}
				if (System.currentTimeMillis() >= end || "new cover".equals(latest)) {
					break;
				}
				Thread.sleep(400);
				s = source.poll();
			}
			assertEquals("old cover", first, "the first read");
			assertEquals("new cover", latest, "the second read replaces it");
		} finally {
			source.close();
		}
	}

	/** When the followed app is gone, a pause must not land on another app. */
	@Test
	@Timeout(300)
	void controlsNeverReachAnotherApp() throws Exception {
		String shell = powershell();
		assumeTrue(shell != null, "PowerShell isn't installed");
		Path flag = dir.resolve("followed-is-gone");
		WindowsMediaSource source = fakeSource(shell, "vanish", flag, REPLY_MS);
		try {
			assertEquals("Followed Song", startingPoll(source).track().title());
			Files.writeString(flag, "gone");
			source.playPause(); // would have toggled Windows' pick, the other app
			source.next();
			Snapshot s = source.poll();
			assertEquals("Other Song", s.track().title());
			assertFalse(s.playing(), "the other app was left alone");
			assertEquals(2_000, s.positionMs());
		} finally {
			source.close();
		}
	}

	/**
	 * The helper answering "ok":false to a button press (the followed app is gone) is not an error worth showing,
	 * and doesn't count as the helper being stuck or make it restart.
	 */
	@Test
	@Timeout(60)
	void aRefusedControlIsQuietAndKeepsTheHelper() throws Exception {
		assumeTrue(!WINDOWS && Files.isExecutable(Path.of("/bin/sh")), "needs a POSIX shell for the stand-in helper");
		int[] starts = {0};
		String body = "printf '{\"ready\":true}\\n'; while read n cmd rest; do "
				+ "case \"$cmd\" in poll) printf '{\"seq\":%s,\"ok\":true,\"sessions\":[{\"index\":0,\"id\":\"Spotify.exe\",\"title\":\"Song\",\"status\":\"Playing\",\"positionMs\":1000,\"startMs\":0,\"endMs\":0,\"updatedMs\":0}]}\\n' \"$n\";; "
				+ "*) printf '{\"seq\":%s,\"ok\":false,\"error\":\"That player is not there any more\"}\\n' \"$n\";; esac; done";
		WindowsMediaSource source = new WindowsMediaSource(() -> "", dir, (script, covers) -> {
			starts[0]++;
			return List.of("/bin/sh", "-c", body);
		}, 20_000, 5_000);
		try {
			assertEquals("Song", source.poll().track().title());
			for (int i = 0; i < 5; i++) {
				source.playPause();
				source.next();
				source.previous();
				source.seek(1000);
			}
			assertEquals("Song", source.poll().track().title(), "still the same helper, still answering");
			assertEquals(1, starts[0]);
		} finally {
			source.close();
		}
	}

	/** Away from Windows the helper can't load the Windows media API; the error says so, and we don't retry at once. */
	@Test
	@Timeout(300)
	void explainsWhenWindowsMediaIsMissing() {
		String shell = powershell();
		assumeTrue(shell != null && !WINDOWS, "needs PowerShell on a system without the Windows media API");
		AtomicInteger starts = new AtomicInteger();
		WindowsMediaSource source;
		IOException first;
		for (int start = 1; ; start++) {
			starts.set(0);
			// Started the way the game starts it on Windows
			source = new WindowsMediaSource(() -> "", dir,
					(script, covers) -> {
						starts.incrementAndGet();
						return WindowsMediaSource.command(shell, script, covers);
					}, START_MS, REPLY_MS);
			first = assertThrows(IOException.class, source::poll);
			// Gone without a word, not even the script's own "not available": PowerShell crashed before it ran the script,
			// as it has on a busy test machine; a broken script fails the made-up player's tests, which see it run
			if (!first.getMessage().contains("stopped right away")) {
				break;
			}
			source.close();
			assumeTrue(start < 3, "PowerShell stopped " + start + " times before it ran the script: " + first.getMessage());
		}
		assertTrue(first.getMessage().contains("media controls aren't available"), first.getMessage());
		IOException again = assertThrows(IOException.class, source::poll);
		assertEquals(first.getMessage(), again.getMessage());
		assertEquals(1, starts.get(), "started once, then waited instead of starting PowerShell again");
		source.close();
	}

	/** On Windows itself (CI), the real thing: starts the helper and asks what's playing. */
	@Test
	@Timeout(300)
	void readsTheRealWindowsMediaControls() throws Exception {
		assumeTrue(WINDOWS, "Windows only");
		WindowsMediaSource source = new WindowsMediaSource(() -> "", dir, WindowsMediaSource::powershell, START_MS, REPLY_MS);
		try {
			source.poll(); // nothing may be playing; it just must not fail
		} finally {
			source.close();
		}
	}

	/**
	 * The reader's folder is inside the game folder (.cache\skylyrics\windows), and a launcher instance (Prism, CurseForge)
	 * inside a OneDrive Documents folder can be deep. Windows PowerShell 5.1 can't open some paths of 260 characters or more,
	 * so the real helper is started here exactly as the game starts it, from a game folder that makes its path 270+ long.
	 */
	@Test
	@Timeout(300)
	void startsInAGameFolderWithALongPath() throws Exception {
		assumeTrue(WINDOWS, "Windows only");
		Path readerDir = deepReaderDir(dir, LONG_SCRIPT_PATH);
		WindowsMediaSource source = new WindowsMediaSource(() -> "", readerDir, WindowsMediaSource::powershell, START_MS, REPLY_MS);
		try {
			source.poll(); // fails unless the helper said it was ready and then answered; nothing may be playing
			assertEquals(0, source.failuresInARow());
		} finally {
			source.close();
		}
	}

	/** In that same deep game folder, the helper still saves a player's cover where the game can open it (made-up player). */
	@Test
	@Timeout(300)
	void savesCoversInAGameFolderWithALongPath() throws Exception {
		assumeTrue(WINDOWS, "Windows only");
		String shell = powershell();
		assumeTrue(shell != null, "PowerShell isn't installed");
		WindowsMediaSource source = fakeSource(shell, "newcover", dir.resolve("none"), REPLY_MS, deepReaderDir(dir, LONG_SCRIPT_PATH));
		try {
			String art = savedCover(source);
			String cover = Files.readString(Path.of(java.net.URI.create(art)));
			assertTrue(cover.equals("old cover") || cover.equals("new cover"), cover);
		} finally {
			source.close();
		}
	}

	/**
	 * The default game folder (%APPDATA%\.minecraft) is under the Windows user name, which can be in any language; with an
	 * instance name like a modpack's (an emoji, a curly apostrophe, brackets, &amp; and %). The helper is started from it exactly
	 * as the game starts it.
	 */
	@Test
	@Timeout(300)
	void startsInAGameFolderWithANonEnglishName() throws Exception {
		assumeTrue(WINDOWS, "Windows only");
		WindowsMediaSource source = new WindowsMediaSource(() -> "", nonEnglishReaderDir(dir), WindowsMediaSource::powershell, START_MS, REPLY_MS);
		try {
			source.poll(); // fails unless the helper said it was ready and then answered; nothing may be playing
			assertEquals(0, source.failuresInARow());
		} finally {
			source.close();
		}
	}

	/** In that same folder, the cover the helper saves comes back as an address the game can open (made-up player). */
	@Test
	@Timeout(300)
	void savesCoversInAGameFolderWithANonEnglishName() throws Exception {
		String shell = powershell();
		assumeTrue(shell != null, "PowerShell isn't installed");
		WindowsMediaSource source = fakeSource(shell, "newcover", dir.resolve("none"), REPLY_MS, nonEnglishReaderDir(dir));
		try {
			String art = savedCover(source);
			// A name mangled on its way through PowerShell's output would point at a file that isn't there
			String text = Files.readString(Path.of(java.net.URI.create(art)));
			assertTrue(text.equals("old cover") || text.equals("new cover"), text);
		} finally {
			source.close();
		}
	}

	/**
	 * Starts the helper and polls until it gives the song's cover, which it reads once the song has played 1.5 s. A
	 * number of polls and not a time limit, so that a slow machine, whose polls take longer, still gets as many.
	 */
	private String savedCover(WindowsMediaSource source) throws Exception {
		String art = startingPoll(source).track().artUrl();
		for (int polls = 0; polls < 150 && art.isEmpty(); polls++) {
			Thread.sleep(400);
			art = source.poll().track().artUrl();
		}
		assertFalse(art.isEmpty(), "no cover was saved");
		return art;
	}

	/** The reader's folder in a game folder under a Russian and Hebrew user name, in an instance with an emoji in its name. */
	private static Path nonEnglishReaderDir(Path base) {
		return base.toAbsolutePath().resolve("Пользователь ישראל").resolve("AppData").resolve("Roaming")
				.resolve("Élodie’s Pack 😀 [1.21] & 100%").resolve(".minecraft").resolve(".cache").resolve("skylyrics").resolve("windows");
	}

	/** How long the helper's path is in the deep game folder: past Windows' old 260-character limit. */
	private static final int LONG_SCRIPT_PATH = 272;

	/**
	 * The music reader's folder (game folder\.cache\skylyrics\windows, see SkyLyricsClient) for a made-up launcher instance
	 * in a OneDrive folder, its name as long as it takes for the helper's path to be {@code scriptLength} characters.
	 */
	private static Path deepReaderDir(Path base, int scriptLength) {
		Path instances = base.toAbsolutePath().resolve("OneDrive - Made Up School").resolve("Documents").resolve("PrismLauncher")
				.resolve("instances");
		String below = File.separator + String.join(File.separator, "minecraft", ".cache", "skylyrics", "windows", "windows-media.ps1");
		int nameLength = Math.max(1, scriptLength - instances.toString().length() - File.separator.length() - below.length());
		String name = "Made Up Modpack with Shaders and Extras ".repeat(10).substring(0, nameLength).strip();
		Path readerDir = instances.resolve(name).resolve("minecraft").resolve(".cache").resolve("skylyrics").resolve("windows");
		int length = readerDir.resolve("windows-media.ps1").toString().length();
		assertTrue(length >= 270, "the helper's path is only " + length + " characters: " + readerDir);
		return readerDir;
	}

	private static @Nullable String powershell() {
		String fromEnv = System.getenv("SKYLYRICS_PWSH");
		if (fromEnv != null && !fromEnv.isBlank()) {
			return fromEnv;
		}
		List<String> names = WINDOWS ? List.of("powershell.exe", "pwsh.exe") : List.of("pwsh");
		for (String name : names) {
			for (String entry : System.getenv().getOrDefault("PATH", "").split(File.pathSeparator)) {
				Path exe = Path.of(entry).resolve(name);
				if (!entry.isEmpty() && Files.isExecutable(exe)) {
					return exe.toString();
				}
			}
		}
		return null;
	}

	/** One poll answer with one player. */
	private static JsonObject poll(String status, long positionMs, long updatedMs) {
		return JsonParser.parseString("""
				{"seq":1,"ok":true,"sessions":[{"id":"Spotify.exe","title":"Song","status":"%s","positionMs":%d,"startMs":0,"endMs":200000,"updatedMs":%d}]}"""
				.formatted(status, positionMs, updatedMs)).getAsJsonObject();
	}

	/** One poll answer with one player that never says when it updated, playing the given song. */
	private static JsonObject pollSong(String title, long positionMs) {
		return JsonParser.parseString("""
				{"seq":1,"ok":true,"sessions":[{"id":"Browser","title":"%s","status":"Playing","positionMs":%d,"startMs":0,"endMs":200000,"updatedMs":0}]}"""
				.formatted(title, positionMs)).getAsJsonObject();
	}

	/** Runs polls through sessions() the way poll() does, and returns the position each one gives. */
	private static long[] positions(Object... pollsAndTimes) {
		Map<String, WindowsMediaSource.Seen> seen = new HashMap<>();
		long[] out = new long[pollsAndTimes.length / 2];
		for (int i = 0; i < out.length; i++) {
			Map<String, WindowsMediaSource.Seen> next = new HashMap<>();
			out[i] = WindowsMediaSource.sessions((JsonObject) pollsAndTimes[2 * i], (Long) pollsAndTimes[2 * i + 1], seen, next).getFirst().positionMs();
			seen = next;
		}
		return out;
	}

	@Test
	void aReportOlderThanTheSteadyClockStillMovesTheSong() {
		// Just after boot the steady clock is small: a 60 s old report puts the count start below zero
		Map<String, WindowsMediaSource.Seen> next = new HashMap<>();
		long wall = 1_700_000_000_000L;
		long pos = WindowsMediaSource.sessions(poll("Playing", 60_000, wall - 60_000), wall, 10_000L, Map.of(), next).getFirst().positionMs();
		assertEquals(120_000, pos, "60 s reported, 60 s old");
		Map<String, WindowsMediaSource.Seen> after = new HashMap<>();
		long later = WindowsMediaSource.sessions(poll("Playing", 60_000, wall - 60_000), wall + 2_000, 12_000L, next, after).getFirst().positionMs();
		assertEquals(122_000, later, "keeps moving on the next poll");
	}

	@Test
	void resumingBeforeTheUpdateTimeIsRewrittenDoesNotAddThePause() {
		// Paused at 60 s since t=1000 (updatedMs); polls at 40 s and 41 s; resumes with updatedMs still 1000
		long[] p = positions(
				poll("Paused", 60_000, 1_000), 40_000L,
				poll("Paused", 60_000, 1_000), 41_000L,
				poll("Playing", 60_000, 1_000), 42_000L, // flipped, update time still old: must not jump to 101 s
				poll("Playing", 60_000, 1_000), 43_000L); // keeps counting from the flip
		assertEquals(60_000, p[1]);
		assertEquals(60_000, p[2], "the pause is not added");
		assertEquals(61_000, p[3]);
	}

	@Test
	void aResumeThatRewritesTheUpdateTimeCountsFromIt() {
		long[] p = positions(
				poll("Paused", 60_000, 1_000), 40_000L,
				poll("Playing", 60_000, 41_500), 42_000L, // written 500 ms before this poll, after the one that saw it paused
				poll("Playing", 60_000, 41_500), 43_000L);
		assertEquals(60_500, p[1]);
		assertEquals(61_500, p[2]);
	}

	@Test
	void aPlayerWithNoUpdateTimeIsCountedFromWhenWeSawThePosition() {
		long[] p = positions(
				poll("Playing", 60_000, 0), 10_000L,
				poll("Playing", 60_000, 0), 12_000L,
				poll("Playing", 60_000, 0), 13_500L,
				poll("Playing", 90_000, 0), 14_000L); // the player moved it (seek): start over
		assertEquals(60_000, p[0]);
		assertEquals(62_000, p[1], "was frozen at 60 s");
		assertEquals(63_500, p[2]);
		assertEquals(90_000, p[3]);
	}

	/** A player that never says when keeps saying where it last wrote the position (here the start) through a pause. */
	@Test
	void aPlayerWithNoUpdateTimePausesWhereItsCountGotToAndGoesOnFromThere() {
		long[] p = positions(
				poll("Playing", 0, 0), 10_000L,
				poll("Playing", 0, 0), 40_000L,
				poll("Paused", 0, 0), 41_000L, // paused, and the player still says 0
				poll("Paused", 0, 0), 50_000L,
				poll("Playing", 0, 0), 60_000L, // played again
				poll("Playing", 0, 0), 62_000L);
		assertEquals(30_000, p[1]);
		assertEquals(31_000, p[2], "paused where the count got to, not back at the start");
		assertEquals(31_000, p[3], "and stays there");
		assertEquals(31_000, p[4], "played again from the pause");
		assertEquals(33_000, p[5]);
	}

	@Test
	void aPlayerWithNoUpdateTimeThatWritesThePausedPositionIsBelieved() {
		long[] p = positions(
				poll("Playing", 0, 0), 10_000L,
				poll("Paused", 29_500, 0), 40_000L,
				poll("Playing", 29_500, 0), 50_000L,
				poll("Playing", 29_500, 0), 51_000L);
		assertEquals(29_500, p[1]);
		assertEquals(29_500, p[2]);
		assertEquals(30_500, p[3]);
	}

	@Test
	void aNewSongOnAPlayerWithNoUpdateTimeStartsItsOwnCount() {
		long[] p = positions(
				pollSong("First", 0), 10_000L,
				pollSong("First", 0), 70_000L,
				pollSong("Second", 0), 71_000L, // the next song, and the player still says 0
				pollSong("Second", 0), 72_000L);
		assertEquals(60_000, p[1]);
		assertEquals(0, p[2], "the new song starts at its beginning");
		assertEquals(1_000, p[3]);
	}

	/**
	 * A player that writes its timeline once, when the song starts, and keeps it through a pause (its update time stays the
	 * song's start): it pauses where the count got to, not back at 0, and plays on from there. One that writes its pause is
	 * believed.
	 */
	@Test
	void aPlayerThatKeepsTheStartOfSongTimelinePausesWhereItsCountGotTo() {
		long[] p = positions(
				poll("Playing", 0, 10_000), 10_000L, // the song started at 10 s
				poll("Playing", 0, 10_000), 40_000L,
				poll("Paused", 0, 10_000), 41_000L, // paused, and the player still says 0 since 10 s
				poll("Paused", 0, 10_000), 50_000L,
				poll("Playing", 0, 10_000), 60_000L, // played again, the timeline still the song's start
				poll("Playing", 0, 10_000), 62_000L,
				poll("Paused", 33_500, 62_500), 63_000L); // this pause it does write
		assertEquals(30_000, p[1]);
		assertEquals(31_000, p[2], "paused where the count got to, not back at the start");
		assertEquals(31_000, p[3], "and stays there");
		assertEquals(31_000, p[4], "played again from the pause");
		assertEquals(33_000, p[5]);
		assertEquals(33_500, p[6], "a pause the player writes is believed");
	}

	/** One poll answer with one player that says when it updated, playing the given song on the given timeline. */
	private static JsonObject pollTimeline(String title, long positionMs, long endMs, long updatedMs) {
		return JsonParser.parseString("""
				{"seq":1,"ok":true,"sessions":[{"id":"Spotify.exe","title":"%s","artist":"Made Up Band","status":"Playing","positionMs":%d,"startMs":0,"endMs":%d,"updatedMs":%d}]}"""
				.formatted(title, positionMs, endMs, updatedMs)).getAsJsonObject();
	}

	/** Runs polls through sessions() the way poll() does, and returns the song length each one gives. */
	private static List<Long> lengths(Object... pollsAndTimes) {
		Map<String, WindowsMediaSource.Seen> seen = new HashMap<>();
		List<Long> out = new java.util.ArrayList<>();
		for (int i = 0; i < pollsAndTimes.length / 2; i++) {
			Map<String, WindowsMediaSource.Seen> next = new HashMap<>();
			out.add(WindowsMediaSource.sessions((JsonObject) pollsAndTimes[2 * i], (Long) pollsAndTimes[2 * i + 1], seen, next)
					.getFirst().track().lengthMs());
			seen = next;
		}
		return out;
	}

	/**
	 * At a song change Windows can pass on the new title a moment before the player writes the new song's timeline. That
	 * timeline, nothing in which moved, is still the last song's: the new song gets no length from it (it would be looked up
	 * with the last song's) until the player writes one of its own.
	 */
	@Test
	void aNewTitleOnTheLastSongsTimelineHasNoLengthUntilItsOwnComes() {
		assertEquals(List.of(200_000L, 0L, 0L, 180_000L, 180_000L), lengths(
				pollTimeline("First", 60_000, 200_000, 5_000), 10_000L,
				pollTimeline("Second", 60_000, 200_000, 5_000), 10_500L, // the new title, the last song's timeline
				pollTimeline("Second", 60_000, 200_000, 5_000), 11_000L, // still
				pollTimeline("Second", 300, 180_000, 11_200), 11_500L, // its own
				pollTimeline("Second", 300, 180_000, 11_200), 12_000L));
	}

	/** A song change whose timeline comes with it keeps its length, also when it is as long as the last song. */
	@Test
	void aNewTitleWithItsOwnTimelineKeepsItsLength() {
		assertEquals(List.of(200_000L, 180_000L), lengths(
				pollTimeline("First", 60_000, 200_000, 5_000), 10_000L,
				pollTimeline("Second", 0, 180_000, 10_400), 10_500L));
		assertEquals(List.of(200_000L, 200_000L), lengths(
				pollTimeline("First", 60_000, 200_000, 5_000), 10_000L,
				pollTimeline("Second", 0, 200_000, 10_400), 10_500L));
		assertEquals(List.of(200_000L, 200_000L, 200_000L), lengths(
				pollTimeline("First", 60_000, 200_000, 5_000), 10_000L,
				pollTimeline("First", 60_000, 200_000, 5_000), 10_500L,
				pollTimeline("First", 60_000, 200_000, 5_000), 11_000L));
	}

	@Test
	void normalPlayingStillCountsFromTheUpdateTime() {
		long[] p = positions(
				poll("Playing", 60_000, 5_000), 6_000L,
				poll("Playing", 60_000, 5_000), 8_000L);
		assertEquals(61_000, p[0]);
		assertEquals(63_000, p[1]);
	}

	@Test
	void onlyACoverWhoseHelperIsGoneIsStale() {
		java.util.function.LongFunction<String> runs = pid -> pid == 4242 ? "C:\\Windows\\System32\\WindowsPowerShell\\v1.0\\PowerShell.EXE" : null;
		assertFalse(WindowsMediaSource.staleCover("cover-4242-3.img", runs, 0), "another game's helper still runs");
		assertTrue(WindowsMediaSource.staleCover("cover-777-1.img", runs, 0), "its helper is gone");
		assertFalse(WindowsMediaSource.staleCover("other.img", runs, 60_000), "not ours and not old: left alone");
		assertTrue(WindowsMediaSource.staleCover("other.img", runs, 25L * 3600 * 1000), "a day old");
		assertFalse(WindowsMediaSource.staleCover("cover-99999999999999999999-1.img", runs, 1000));
	}

	/** The helper puts a random part per start in the name, so a helper that gets a reused process id never repeats a name. */
	@Test
	void coversNamedWithAStartTokenAreTidiedByTheirProcessId() {
		java.util.function.LongFunction<String> runs = pid -> pid == 4242 ? "C:\\Windows\\System32\\WindowsPowerShell\\v1.0\\powershell.exe" : null;
		assertFalse(WindowsMediaSource.staleCover("cover-4242-9f3a1c7e-3.img", runs, 0), "another game's helper still runs");
		assertTrue(WindowsMediaSource.staleCover("cover-777-9f3a1c7e-1.img", runs, 0), "its helper is gone");
		assertFalse(WindowsMediaSource.staleCover("cover-777-9f3a1c7e-1.img", pid -> "", 60_000), "program unknown: kept while fresh");
		assertTrue(WindowsMediaSource.staleCover("cover-777-9f3a1c7e-1.img", pid -> "", 25L * 3600 * 1000), "program unknown: gone after a day");
		assertTrue(WindowsMediaSource.staleCover("cover-777-1.img", runs, 0), "a name from before the token is still tidied");
	}

	/** The bundled helper names its covers with a part that is new for every start, not only its process id and a count. */
	@Test
	void theHelperNamesCoversWithAPartThatIsNewForEveryStart() throws Exception {
		String script;
		try (var in = WindowsMediaSource.class.getResourceAsStream("/skylyrics/windows-media.ps1")) {
			// a Windows checkout may give the script Windows line ends; the mutations below are written with \n
			script = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).replace("\r\n", "\n");
		}
		assertEquals("", whyCoverNameRepeats(script), "the bundled helper");
		// the check itself can fail: each of these breaks the promise in a different way
		String guid = "[Guid]::NewGuid().ToString('N').Substring(0, 8)";
		assertTrue(script.contains("$coverRun = " + guid + "\n"), "the mutations below start from this line");
		assertNotEquals("", whyCoverNameRepeats(script.replace("$coverRun = " + guid, "$coverRun = 'abcd1234'")), "a constant");
		assertNotEquals("", whyCoverNameRepeats(script.replace("$coverRun = " + guid + "\n", "\n")), "never set");
		assertNotEquals("", whyCoverNameRepeats(script.replace("$coverRun = " + guid, "# $coverRun = " + guid)), "only in a comment");
		assertNotEquals("", whyCoverNameRepeats(script.replace("$coverRun = " + guid, "$coverRun = " + guid + "\n$coverRun = '1'")), "set again to a constant");
		assertNotEquals("", whyCoverNameRepeats(script.replace("$coverRun = " + guid, "$other = " + guid)), "a different variable is the random one");
		assertNotEquals("", whyCoverNameRepeats(script.replace("$coverRun = " + guid, "function Reroll {\n\t$coverRun = " + guid + "\n}")), "set inside a function: not once per start");
		assertNotEquals("", whyCoverNameRepeats(script.replace("'-' + $coverRun + '-'", "'-' + 'x' + '-'")), "not in the cover name");
	}

	/**
	 * Why the helper's cover names could repeat across starts, or "" when they can't: the file name the script builds must hold a
	 * variable, and that variable must be assigned a random Guid exactly once, at the top level of the script (not inside a
	 * function or block, and not in a comment), and never assigned again.
	 */
	private static String whyCoverNameRepeats(String script) {
		var name = java.util.regex.Pattern.compile("(?m)^[^#\\r\\n]*'cover-' \\+ \\$PID \\+ '-' \\+ (\\$\\w+) \\+ '-' \\+ \\$script:coverCount").matcher(script);
		if (!name.find()) {
			return "the cover name is not the process id, a per-start variable and the count";
		}
		String variable = name.group(1);
		String quoted = java.util.regex.Pattern.quote(variable);
		var assignments = java.util.regex.Pattern.compile("(?m)^[^#\\r\\n]*?(?<![\\w:])" + quoted + "\\s*=(?!=)[^\\r\\n]*$").matcher(script);
		int count = 0;
		String line = "";
		while (assignments.find()) {
			count++;
			line = assignments.group();
		}
		if (count != 1) {
			return variable + " is assigned " + count + " times, not once";
		}
		if (!java.util.regex.Pattern.compile("^" + quoted + "\\s*=\\s*\\[Guid\\]::NewGuid\\(\\)").matcher(line).find()) {
			return variable + " is not set from [Guid]::NewGuid() at the top level of the script: " + line.strip();
		}
		return "";
	}

	@Test
	void aReusedProcessIdThatIsNotPowerShellDoesNotKeepACover() {
		assertTrue(WindowsMediaSource.staleCover("cover-4242-3.img", pid -> "C:\\Program Files\\Chrome\\chrome.exe", 0));
		assertFalse(WindowsMediaSource.staleCover("cover-4242-3.img", pid -> "C:\\x\\pwsh.exe", 0));
		assertFalse(WindowsMediaSource.staleCover("cover-4242-3.img", pid -> "", 60_000), "program unknown: kept while fresh");
		assertTrue(WindowsMediaSource.staleCover("cover-4242-3.img", pid -> "", 25L * 3600 * 1000), "program unknown: gone after a day");
	}

	private static JsonObject playingReply() {
		return JsonParser.parseString("{\"ok\":true,\"sessions\":[{\"index\":0,\"id\":\"Spotify.exe\",\"title\":\"Song\",\"status\":\"Playing\","
				+ "\"positionMs\":1000,\"startMs\":0,\"endMs\":0,\"updatedMs\":0}]}").getAsJsonObject();
	}

	/** Polls every 500 ms for the given seconds on a fake clock; returns how many questions the helper was asked. */
	private int asksOver(boolean[] looking, long seconds) throws Exception {
		int[] asks = {0};
		long[] now = {1_000_000_000L};
		WindowsMediaSource source = new WindowsMediaSource(() -> "", dir, WindowsMediaSource::powershell, START_MS, REPLY_MS,
				() -> looking[0], () -> now[0], cmd -> {
					asks[0]++;
					return playingReply();
				});
		for (long t = 0; t < seconds * 2; t++) {
			assertEquals("Song", source.poll().track().title());
			now[0] += 500_000_000L;
		}
		return asks[0];
	}

	@Test
	void aReadThatFinishesAfterCloseIsNotKeptForTheNextPolls() throws Exception {
		int[] asks = {0};
		long[] now = {1_000_000_000L};
		WindowsMediaSource[] box = new WindowsMediaSource[1];
		WindowsMediaSource source = new WindowsMediaSource(() -> "", dir, WindowsMediaSource::powershell, START_MS, REPLY_MS,
				() -> false, () -> now[0], cmd -> {
					if (asks[0]++ == 0) {
						box[0].close(); // the game closes the source while the first question is still being answered
					}
					return playingReply();
				});
		box[0] = source;
		source.poll();
		now[0] += 500_000_000L;
		source.poll(); // not looking, 0.5 s on: would reuse the 15 s reading, but that one began before the close
		assertEquals(2, asks[0]);
	}

	@Test
	void notLookingAsksTheHelperOncePer15Seconds() throws Exception {
		assertEquals(4, asksOver(new boolean[] {false}, 60));
	}

	@Test
	void lookingAsksOnEveryPoll() throws Exception {
		assertEquals(60, asksOver(new boolean[] {true}, 30));
	}

	@Test
	void notLookingReturnsTheSameReading() throws Exception {
		long[] now = {1_000_000_000L};
		WindowsMediaSource source = new WindowsMediaSource(() -> "", dir, WindowsMediaSource::powershell, START_MS, REPLY_MS,
				() -> false, () -> now[0], cmd -> playingReply());
		Snapshot first = source.poll();
		now[0] += 500_000_000L;
		assertSame(first, source.poll(), "the reading keeps its own time stamp, so the position is not counted twice");
	}

	@Test
	void lookingAgainAsksAtOnce() throws Exception {
		int[] asks = {0};
		long[] now = {1_000_000_000L};
		boolean[] looking = {false};
		WindowsMediaSource source = new WindowsMediaSource(() -> "", dir, WindowsMediaSource::powershell, START_MS, REPLY_MS,
				() -> looking[0], () -> now[0], cmd -> {
					asks[0]++;
					return playingReply();
				});
		source.poll();
		now[0] += 500_000_000L;
		source.poll();
		assertEquals(1, asks[0]);
		looking[0] = true;
		now[0] += 500_000_000L;
		source.poll();
		assertEquals(2, asks[0], "the first poll after looking turns on asks again");
	}

	@Test
	void aFailedAskIsTriedAgainOnTheNextPollEvenWhileNotLooking() throws Exception {
		int[] asks = {0};
		long[] now = {1_000_000_000L};
		WindowsMediaSource source = new WindowsMediaSource(() -> "", dir, WindowsMediaSource::powershell, START_MS, REPLY_MS,
				() -> false, () -> now[0], cmd -> {
					if (++asks[0] <= 2) {
						throw new IOException("no helper");
					}
					return playingReply();
				});
		assertThrows(IOException.class, source::poll);
		now[0] += 500_000_000L;
		assertThrows(IOException.class, source::poll);
		now[0] += 500_000_000L;
		assertEquals("Song", source.poll().track().title());
		assertEquals(3, asks[0], "a failure is not reused: the helper's own back-off decides how often it really starts");
	}

	/** A jar without the helper script (cut down, or damaged) can only be mended by getting the mod again: the Status line says so. */
	@Test
	void aModWithoutItsWindowsReaderSaysToDownloadItAgain() throws Exception {
		String again = "The Windows music reader is missing from the mod. Download SkyLyrics again";
		java.util.function.Supplier<java.io.InputStream> damaged = () -> new java.io.InputStream() {
			@Override
			public int read() throws IOException {
				throw new java.util.zip.ZipException("invalid stored block lengths");
			}
		};
		for (java.util.function.Supplier<java.io.InputStream> jar : List.<java.util.function.Supplier<java.io.InputStream>>of(() -> null, damaged)) {
			WindowsMediaSource source = new WindowsMediaSource(() -> "", dir, (script, covers) -> List.of("never-started"), START_MS, REPLY_MS);
			source.bundledScript = jar;
			try {
				IOException e = assertThrows(IOException.class, source::poll);
				assertEquals(again, MediaTracker.failureText(e));
				assertFalse(Files.exists(dir.resolve("windows-media.ps1")), "no empty helper written");
			} finally {
				source.close();
			}
		}
	}

	// Plain quotes: inside the stand-in's single-quoted printf they need no backslash, and dash (Ubuntu's /bin/sh) would print one
	private static final String ONE_SONG = "{\"seq\":%s,\"ok\":true,\"sessions\":[{\"index\":0,\"id\":\"Spotify.exe\",\"title\":\"Song\",\"status\":\"Playing\",\"positionMs\":1000,\"startMs\":0,\"endMs\":0,\"updatedMs\":0}]}";

	/** Whether a process with this id still runs (the stand-in helpers are plain shells). */
	private static boolean running(long pid) {
		return ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false);
	}

	/**
	 * Closing the source ends the helper process: no PowerShell is left behind when the game closes.
	 * When the game is killed hard (a crash, the task manager) close() never runs; then what ends the helper is its input:
	 * Windows closes the game's end of the pipe with the process, the script's ReadLine gets null and the script leaves its loop
	 * (the next test pins that line). So a shutdown hook is not needed and would not run in that case either.
	 */
	@Test
	@Timeout(60)
	void closingTheSourceEndsTheHelperProcess() throws Exception {
		assumeTrue(!WINDOWS && Files.isExecutable(Path.of("/bin/sh")), "needs a POSIX shell for the stand-in helper");
		Path pid = dir.resolve("helper.pid");
		String body = "echo $$ > '" + pid + "'; printf '{\"ready\":true}\\n'; while read n cmd rest; do printf '" + ONE_SONG + "\\n' \"$n\"; done";
		WindowsMediaSource source = new WindowsMediaSource(() -> "", dir, (script, covers) -> List.of("/bin/sh", "-c", body), START_MS, REPLY_MS);
		try {
			assertEquals("Song", source.poll().track().title());
			long id = Long.parseLong(Files.readString(pid).strip());
			assertTrue(running(id));
			source.close();
			assertFalse(running(id), "the helper is gone after close()");
		} finally {
			source.close();
		}
	}

	/** The script leaves its loop when its input ends: that is what stops it when the game dies without closing it. */
	@Test
	void theScriptEndsWhenItsInputCloses() throws Exception {
		String script;
		try (var in = WindowsMediaSource.class.getResourceAsStream("/skylyrics/windows-media.ps1")) {
			script = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).replace("\r\n", "\n");
		}
		int read = script.indexOf("$line = $stdin.ReadLine()");
		assertTrue(read > 0);
		assertTrue(script.substring(read, read + 120).replaceAll("\\s+", " ").contains("if ($null -eq $line) { break"), "ends on end of input");
	}

	/** A helper that dies after it answered is started again once the wait for early exits is over, and a helper that keeps dying is not started in a loop. */
	@Test
	@Timeout(60)
	void aHelperThatDiesIsStartedAgainButNotInALoop() throws Exception {
		assumeTrue(!WINDOWS && Files.isExecutable(Path.of("/bin/sh")), "needs a POSIX shell for the stand-in helper");
		int[] starts = {0};
		String body = "printf '{\"ready\":true}\\n'; read n cmd rest; printf '" + ONE_SONG + "\\n' \"$n\"; exit 3";
		WindowsMediaSource source = new WindowsMediaSource(() -> "", dir, (script, covers) -> {
			starts[0]++;
			return List.of("/bin/sh", "-c", body);
		}, START_MS, REPLY_MS);
		try {
			assertEquals("Song", source.poll().track().title());
			assertThrows(IOException.class, source::poll); // it died
			for (int i = 0; i < 5; i++) {
				assertThrows(IOException.class, source::poll);
			}
			assertEquals(1, starts[0], "an early death is waited out, not restarted on every poll");
			source.retryNow();
			assertEquals("Song", source.poll().track().title(), "started again once the wait is over");
			assertEquals(2, starts[0]);
			for (int i = 0; i < 5; i++) {
				assertThrows(IOException.class, source::poll);
			}
			assertEquals(2, starts[0], "dying again waits again");
		} finally {
			source.close();
		}
	}

	/** A helper that floods its output without answering, or says nothing at all, never holds a poll longer than the reply wait. */
	@Test
	@Timeout(60)
	void aFloodingOrSilentHelperNeverStallsAPoll() throws Exception {
		assumeTrue(!WINDOWS && Files.isExecutable(Path.of("/bin/sh")), "needs a POSIX shell for the stand-in helper");
		String flood = "printf '{\"ready\":true}\\n'; while :; do printf '{\"seq\":0,\"ok\":true}\\n'; done";
		String silent = "printf '{\"ready\":true}\\n'; while read l; do :; done";
		for (String body : List.of(flood, silent)) {
			WindowsMediaSource source = new WindowsMediaSource(() -> "", dir, (script, covers) -> List.of("/bin/sh", "-c", body), START_MS, 400);
			try {
				long t0 = System.nanoTime();
				assertThrows(IOException.class, source::poll);
				assertTrue((System.nanoTime() - t0) / 1_000_000 < 5_000, "the poll gave up after the reply wait");
			} finally {
				source.close();
			}
		}
	}
}
