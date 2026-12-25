package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Everything here runs without a Mac: osascript's answers are made up. */
class MacMediaSourceTest {
	/**
	 * On a Mac (CI), the real thing: the AppleScript must compile and run. Spotify and Music aren't open on a
	 * test machine, so nothing is playing and nothing gets launched.
	 */
	@Test
	void notRunningAppsAreNeverAsked() throws Exception {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0, app -> false);
		assertSame(Snapshot.NOTHING, source.poll());
		assertTrue(runner.commands.isEmpty(), "no osascript when neither app is open");
	}

	@Test
	void runsTheRealAppleScript() throws Exception {
		assumeTrue(System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("mac"), "macOS only");
		MacMediaSource source = new MacMediaSource(() -> "", () -> true);
		try {
			Snapshot s = null;
			// A cold start can take longer than one poll waits; the poll says so and the next one picks it up
			for (int i = 0; s == null; i++) {
				try {
					s = source.poll();
				} catch (IOException e) {
					if (i >= 10 || !e.getMessage().startsWith("Waiting")) {
						throw e;
					}
				}
			}
			assertSame(Snapshot.NOTHING, s);
			// And the AppleScript itself compiles and runs here
			assertEquals("", source.checkScript().strip());
		} finally {
			source.close();
		}
	}

	private static final String SPOTIFY_STILL_OPEN = "if not (running of application \"Spotify\") then return {\"quit\"}\n";
	private static final String SPOTIFY_PLAYING = "Spotify\tplaying\t215000\t61.25\tSong One\tMade Up Band\tMade Up Album\thttps://i.scdn.co/image/abc\n";
	private static final String MUSIC_PAUSED = "Music\tpaused\t245.5\t12.5\tSong Two\tOther Band\tOther Album\t\n";

	@Test
	void readsBothApps() {
		MacMediaSource.Answer a = MacMediaSource.parse(SPOTIFY_PLAYING + MUSIC_PAUSED);
		assertEquals(2, a.players().size());
		assertTrue(a.failures().isEmpty());

		MacMediaSource.Reading spotify = a.players().get(0);
		assertSame(MacMediaSource.SPOTIFY, spotify.app());
		assertTrue(spotify.playing());
		assertEquals(new Track("Song One", "Made Up Band", "Made Up Album", 215_000, "https://i.scdn.co/image/abc", "spotify"), spotify.track());
		assertEquals(61_250, spotify.positionMs(), "Spotify's position is in seconds");

		MacMediaSource.Reading music = a.players().get(1);
		assertSame(MacMediaSource.MUSIC, music.app());
		assertFalse(music.playing(), "paused");
		assertEquals(245_500, music.track().lengthMs(), "Music's duration is in seconds, Spotify's in milliseconds");
		assertEquals(12_500, music.positionMs());
		assertEquals("apple music", music.track().player());
		assertEquals("", music.track().artUrl());
	}

	@Test
	void onlyOneAppRunning() {
		MacMediaSource.Answer a = MacMediaSource.parse(MUSIC_PAUSED);
		assertEquals(1, a.players().size());
		assertEquals("Song Two", a.players().getFirst().track().title());
	}

	@Test
	void nothingRunningOrStopped() {
		assertTrue(MacMediaSource.parse("").players().isEmpty());
		assertTrue(MacMediaSource.parse("\n").players().isEmpty());
		MacMediaSource.Answer a = MacMediaSource.parse("Spotify\tstopped\nMusic\tstopped\n");
		assertTrue(a.players().isEmpty());
		assertTrue(a.failures().isEmpty());
		// No title (between songs, say), an app we didn't ask about, a button press's answer and junk are skipped
		assertTrue(MacMediaSource.parse("Spotify\tplaying\t1000\t0\t\tA\tB\t\nVLC\tplaying\t1\t1\tX\tY\tZ\t\nSpotify\tdone\njunk\n")
				.players().isEmpty());
	}

	@Test
	void oddCharactersInTitles() {
		// The script turns tabs and line breaks inside titles into spaces before they get here
		String out = "Music\tplaying\t200\t1\tשיר  \"Quoted\" \\ back/slash 🎵 & <b>\tBjörk, Sigur Rós\tÀlbum: Part 2\t\r\n";
		MacMediaSource.Reading r = MacMediaSource.parse(out).players().getFirst();
		// The double space after the Hebrew word is now one space: a Track collapses runs of space
		assertEquals("שיר \"Quoted\" \\ back/slash 🎵 & <b>", r.track().title());
		assertEquals("Björk, Sigur Rós", r.track().artist());
		assertEquals("Àlbum: Part 2", r.track().album());
		assertEquals("", r.track().artUrl(), "the carriage return at the end is dropped");

		// Windows-style line ends and a stray control character
		r = MacMediaSource.parse("Spotify\tpaused\t1000\t0\tSo\u0007ng\tA\tB\tC\r\n").players().getFirst();
		assertEquals("Song", r.track().title());
		assertEquals("C", r.track().artUrl());
	}

	@Test
	void aMissingFieldStillLeavesTheRestOfTheReading() {
		// A local file or podcast has no cover link; the script now sends it empty instead of failing the whole reading
		MacMediaSource.Reading r = MacMediaSource.parse("Spotify\tplaying\t215000\t61.25\tSong One\tMade Up Band\t\t\n").players().getFirst();
		assertEquals("Song One", r.track().title());
		assertEquals("Made Up Band", r.track().artist());
		assertEquals("", r.track().artUrl());
		assertEquals(215_000, r.track().lengthMs());
		// No duration or position either: still a song, with unknown length
		r = MacMediaSource.parse("Music\tplaying\t\t\tSong Two\t\t\t\n").players().getFirst();
		assertEquals("Song Two", r.track().title());
		assertEquals(0, r.track().lengthMs());
	}

	@Test
	void spotifyAddressIsReadWhenThere() {
		MacMediaSource.Reading r = MacMediaSource.parse(
				"Spotify\tplaying\t215000\t61.25\tSong One\tMade Up Band\tMade Up Album\thttps://x/a\tspotify:track:abc\n").players().getFirst();
		assertEquals("spotify:track:abc", r.track().uri());
		assertEquals("Song One", r.track().title());
		// An old reply without the field is read as before
		r = MacMediaSource.parse(SPOTIFY_PLAYING).players().getFirst();
		assertEquals("", r.track().uri());
		assertEquals("Song One", r.track().title());
		// Two songs with the same text are told apart by their address
		Track a = MacMediaSource.parse("Spotify\tplaying\t1000\t0\tInterlude\tBand\tAlbum\t\tspotify:track:1\n").players().getFirst().track();
		Track b = MacMediaSource.parse("Spotify\tplaying\t1000\t0\tInterlude\tBand\tAlbum\t\tspotify:track:2\n").players().getFirst().track();
		assertTrue(a.otherUri(b));
	}

	@Test
	void anAdIsNoSong() {
		assertTrue(MacMediaSource.parse("Spotify\tplaying\t30000\t1\tAdvertisement\tSpotify\t\t\tspotify:ad:0000\n").players().isEmpty());
		// the other app is still read
		assertEquals(1, MacMediaSource.parse("Spotify\tplaying\t30000\t1\tAdvertisement\tSpotify\t\t\tspotify:ad:0000\n" + MUSIC_PAUSED).players().size());
		// a local file's address is not an ad
		assertEquals(1, MacMediaSource.parse("Spotify\tplaying\t30000\t1\tSong\tA\t\t\tspotify:local:a:b:c:1\n").players().size());
	}

	private static final String SPOTIFY_AD = "Spotify\tplaying\t30000\t1\tAdvertisement\tSpotify\t\t\tspotify:ad:0000\n";

	/** While Spotify plays an ad, Spotify is still the app that plays: Music's paused song doesn't take over for it. */
	@Test
	void anAdKeepsSpotifyFollowed() throws Exception {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
		runner.answer(SPOTIFY_PLAYING + MUSIC_PAUSED);
		assertEquals("Song One", source.poll().track().title());

		runner.answer(SPOTIFY_AD + MUSIC_PAUSED);
		assertSame(Snapshot.NOTHING, source.poll(), "no song during the ad, and not Music's paused one");
		assertEquals("Spotify", source.displayName());
		runner.answer("Spotify\tdone\n");
		source.playPause();
		assertEquals("Spotify", args(runner.commands.getLast()).getFirst(), "pausing during the ad pauses Spotify, not Music");

		runner.answer(SPOTIFY_PLAYING.replace("Song One", "Song Three") + MUSIC_PAUSED);
		assertEquals("Song Three", source.poll().track().title(), "the next song after the ad");
	}

	/** With only Spotify open, the buttons still reach it during an ad (ads can be paused). */
	@Test
	void theButtonsReachSpotifyDuringAnAd() throws Exception {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
		runner.answer(SPOTIFY_AD);
		assertSame(Snapshot.NOTHING, source.poll());
		runner.answer("Spotify\tdone\n");
		source.playPause();
		assertEquals(2, runner.commands.size(), "the button press ran");
		assertEquals(List.of("Spotify", SPOTIFY_STILL_OPEN + "tell application \"Spotify\" to playpause\nreturn {\"done\"}"), args(runner.commands.getLast()));
	}

	/** Spotify picked in the settings: during its ad, Music's paused song isn't shown instead. */
	@Test
	void thePickedSpotifyKeepsItsAd() throws Exception {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "spotify", runner, 0);
		runner.answer(SPOTIFY_AD + MUSIC_PAUSED);
		assertSame(Snapshot.NOTHING, source.poll());
		assertEquals("Spotify", source.displayName());
	}

	/** An ad only keeps Spotify followed: a song playing in Music still wins when nothing was followed yet, or Music is picked. */
	@Test
	void aPlayingSongBeatsAnAd() throws Exception {
		String musicPlaying = MUSIC_PAUSED.replace("paused", "playing");
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
		runner.answer(SPOTIFY_AD + musicPlaying);
		assertEquals("Song Two", source.poll().track().title());
		runner.answer(SPOTIFY_AD + musicPlaying);
		assertEquals("Song Two", source.poll().track().title(), "and stays with it");

		runner = new FakeRunner();
		source = new MacMediaSource(() -> "music", runner, 0);
		runner.answer(SPOTIFY_AD + MUSIC_PAUSED);
		assertEquals("Song Two", source.poll().track().title());
	}

	@Test
	void radioStreamTitleBecomesTheSong() {
		MacMediaSource.Reading r = MacMediaSource.parse("Music\tplaying\t\t\tKEXP 90.3\t\tKEXP\t\t\tBjork - Hyperballad - Live\n").players().getFirst();
		assertEquals("Bjork", r.track().artist());
		assertEquals("Hyperballad - Live", r.track().title());
		assertEquals("", r.track().album(), "the station stays out of the lookup");
		// no " - ": the whole line is the title
		r = MacMediaSource.parse("Music\tplaying\t\t\tStation\t\t\t\t\tJust A Title\n").players().getFirst();
		assertEquals("Just A Title", r.track().title());
		assertEquals("", r.track().artist());
		// "-" without spaces is not a separator
		assertEquals("Jay-Z", MacMediaSource.parse("Music\tplaying\t\t\tStation\t\t\t\t\tJay-Z\n").players().getFirst().track().title());
		// without a stream title, and with an artist, nothing changes
		r = MacMediaSource.parse("Music\tplaying\t\t\tStation\t\t\t\t\t\n").players().getFirst();
		assertEquals("Station", r.track().title());
		r = MacMediaSource.parse("Music\tpaused\t245.5\t12.5\tSong Two\tOther Band\tOther Album\t\t\tX - Y\n").players().getFirst();
		assertEquals("Song Two", r.track().title());
		assertEquals("Other Band", r.track().artist());
		assertEquals("Other Album", r.track().album());
	}

	@Test
	void radioStreamTitleSplitsAtEveryDashTheCleanerKnows() {
		// a station may write "Artist – Song" with an en dash, em dash or another look-alike, as the Linux and Windows readers split
		for (String dash : List.of("‐", "‒", "–", "—", "―", "−", "－")) {
			MacMediaSource.Reading r = MacMediaSource.parse("Music\tplaying\t\t\tNorth Wave FM\t\tNorth Wave FM\t\t\tThe Paper Gulls " + dash
					+ " Lantern Weather\n").players().getFirst();
			assertEquals("The Paper Gulls", r.track().artist(), "dash U+" + Integer.toHexString(dash.charAt(0)));
			assertEquals("Lantern Weather", r.track().title(), "dash U+" + Integer.toHexString(dash.charAt(0)));
			assertEquals("", r.track().album());
		}
		// only the first spaced dash splits; a dash inside a word does not
		MacMediaSource.Reading r = MacMediaSource.parse("Music\tplaying\t\t\tStation\t\t\t\t\tMoss–Kite — Slow Tide – Live\n")
				.players().getFirst();
		assertEquals("Moss–Kite", r.track().artist());
		assertEquals("Slow Tide – Live", r.track().title());
		// a dash at an end is no split
		r = MacMediaSource.parse("Music\tplaying\t\t\tStation\t\t\t\t\tLantern Weather —\n").players().getFirst();
		assertEquals("", r.track().artist());
		assertEquals("Lantern Weather —", r.track().title());
	}

	/** The one reading a Music radio station gives for the stream title {@code stream}, the station named {@code station}. */
	private static Track radio(String station, String stream) {
		return MacMediaSource.parse("Music\tplaying\t\t\t" + station + "\t\t" + station + "\t\t\t" + stream + "\n").players().getFirst()
				.track();
	}

	@Test
	void radioStreamTitleKeepsTheGuardsOfTheLinuxAndWindowsSplit() {
		// a version after the dash is no song: the line stays whole, as on Linux and Windows
		for (String line : List.of("Lantern Weather \u2013 Live", "Lantern Weather - Live", "Lantern Weather \u2014 Remastered 2011",
				"Lantern Weather - Skrillex Remix")) {
			Track t = radio("North Wave FM", line);
			assertEquals("", t.artist(), line);
			assertEquals(line, t.title(), line);
		}
		// a track number names no band and goes
		Track t = radio("North Wave FM", "01 \u2013 Intro");
		assertEquals("", t.artist());
		assertEquals("Intro", t.title());
		t = radio("North Wave FM", "7 - Intro");
		assertEquals("", t.artist());
		assertEquals("Intro", t.title());
		// three digits are a band's name
		t = radio("North Wave FM", "311 - Paper Kite");
		assertEquals("311", t.artist());
		assertEquals("Paper Kite", t.title());
		// the station's own line between songs is no band's song: on the Mac the station's name stands in for the server's
		for (String line : List.of("North Wave FM \u2013 The Best Mix", "North Wave FM \u2013 Only Good Songs", "NORTH WAVE fm - Only Good Songs")) {
			t = radio("North Wave FM", line);
			assertEquals("", t.artist(), line);
			assertEquals(line, t.title(), line);
		}
		t = radio("North Wave FM 101.5", "North Wave FM - Only Good Songs");
		assertEquals("", t.artist());
		// a band whose name is not the station's still splits, and a short name in the station's is still a band ("Wave")
		t = radio("North Wave FM", "Wave \u2013 Only Good Songs");
		assertEquals("Wave", t.artist());
		assertEquals("Only Good Songs", t.title());
		// a band written with a spaced en dash splits at its first dash, as on Linux and Windows
		t = radio("North Wave FM", "Moss \u2013 Kite - Slow Tide");
		assertEquals("Moss", t.artist());
		assertEquals("Kite - Slow Tide", t.title());
	}

	@Test
	void radioStationNamedAfterItsBandStillSplitsTheBandsSongs() {
		// on the Mac the station argument is the station's own name, not a server: a station that plays one band and is named
		// after it ("Exclusively Queen") is no station's own line when the band's name is only part of the station's
		Track t = radio("Exclusively Queen", "Queen - Bohemian Rhapsody");
		assertEquals("Queen", t.artist());
		assertEquals("Bohemian Rhapsody", t.title());
		t = radio("All The Paper Gulls", "The Paper Gulls – Lantern Weather");
		assertEquals("The Paper Gulls", t.artist());
		assertEquals("Lantern Weather", t.title());
		t = radio("Nova Lane Forever FM", "Nova Lane - Silver Docks");
		assertEquals("Nova Lane", t.artist());
		assertEquals("Silver Docks", t.title());
		// the station's own name, or it with a radio word or a frequency, is still the station's own line
		for (String[] own : List.of(new String[] {"North Wave FM", "North Wave FM – Only Good Songs"},
				new String[] {"North Wave", "North Wave Radio - Only Good Songs"},
				new String[] {"Radio North Wave", "North Wave FM - Only Good Songs"},
				new String[] {"North Wave 98.7FM", "North Wave 98.7 - Only Good Songs"},
				new String[] {"North Wave FM 101.5", "North Wave FM - Only Good Songs"},
				new String[] {"Nova Lane Radio", "Nova Lane Radio - Non-stop Nova Lane"},
				new String[] {"Wave FM", "Wave FM - The Beat"},
				new String[] {"Radio 7", "Radio 7 - Only Good Songs"})) {
			t = radio(own[0], own[1]);
			assertEquals("", t.artist(), own[0] + " / " + own[1]);
			assertEquals(own[1], t.title(), own[0] + " / " + own[1]);
		}
	}

	@Test
	void aRadioLineOfThousandsOfSpacesIsReadAtOnce() {
		// a station can send anything: the time went up with the square of a long run of spaces
		String line = "Nova Lane" + " ".repeat(60_000) + "x";
		org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofSeconds(2),
				() -> TitleCleaner.stationStreamSplit(line, "North Wave FM"));
		// nor when the run of spaces comes after the dash, in the song's name
		String late = "Nova Lane - Paper" + " ".repeat(60_000) + "Moon";
		assertEquals("Nova Lane", org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofSeconds(2),
				() -> TitleCleaner.stationStreamSplit(late, "North Wave FM"))[0]);
		// a long song name after the dash is still whole
		String song = "Silver Docks " + "la ".repeat(100) + "end";
		assertEquals(song, TitleCleaner.stationStreamSplit("Nova Lane - " + song, "North Wave FM")[1]);
	}

	@Test
	void aStationNamedAfterABandWithARadioWordStillSplitsTheBandsSongs() {
		// "Nova Lane Radio" plays Nova Lane: only a first part with a radio word of its own is the station's name. A number may be
		// the band's ("Sum 41"), so it is no radio word there, a frequency is
		for (String[] song : List.of(new String[] {"Nova Lane Radio", "Nova Lane"}, new String[] {"NOVA LANE FM", "Nova Lane"},
				new String[] {"Radio Nova Lane 88.8", "Nova Lane"}, new String[] {"Nova Lane 101.9 FM", "Nova Lane"},
				new String[] {"Nova Lane 2", "Nova Lane"}, new String[] {"Nova 41 Radio", "Nova 41"},
				new String[] {"Nova-182 FM", "Nova-182"}, new String[] {"Nova Lane Stream", "Nova Lane"})) {
			Track t = radio(song[0], song[1] + " - Silver Docks");
			assertEquals(song[1], t.artist(), song[0]);
			assertEquals("Silver Docks", t.title(), song[0]);
		}
		// a station with the band's very name can't be told from it, and keeps its line whole
		assertEquals("", radio("Nova Lane", "Nova Lane - Silver Docks").artist());
	}

	@Test
	void scriptsReadTheNewFieldsOnTheirOwn() {
		String sp = MacMediaSource.SPOTIFY.readScript();
		assertTrue(sp.contains("set u to spotify url of t"));
		assertTrue(sp.contains("return {s, d, pos, n, ar, al, art, u}"));
		String mu = MacMediaSource.MUSIC.readScript();
		assertTrue(mu.contains("set streamLine to current stream title"));
		assertTrue(mu.contains("return {s, d, pos, n, ar, al, \"\", \"\", streamLine}"));
		// each read sits inside its own try
		assertTrue(sp.replace("\t", "").contains("try\nset u to spotify url of t\non error"));
		assertTrue(mu.replace("\t", "").contains("try\nset streamLine to current stream title\non error"));
	}

	/**
	 * The main script checks that the app runs, then compiles its part; an app that quits during that compile would be
	 * opened again by the first question ({@code tell application} launches an app that isn't running). So each part
	 * checks again itself, right before it asks anything.
	 */
	@Test
	void eachAppPartChecksTheAppStillRunsRightBeforeAsking() {
		for (MacMediaSource.App app : List.of(MacMediaSource.SPOTIFY, MacMediaSource.MUSIC)) {
			List<String> lines = app.readScript().lines().map(String::strip).filter(l -> !l.isEmpty()).toList();
			assertEquals("if not (running of application \"" + app.name() + "\") then return {\"quit\"}", lines.getFirst());
			assertEquals("tell application \"" + app.name() + "\"", lines.get(1));
		}
		// what it prints then is no song and no error
		MacMediaSource.Answer a = MacMediaSource.parse("Spotify\tquit\n" + MUSIC_PAUSED);
		assertEquals(1, a.players().size());
		assertTrue(a.failures().isEmpty());
	}

	/** On a Mac (CI): Music's part, run while Music is closed, answers "quit" and leaves Music closed. */
	@Test
	void musicPartLeavesAClosedMusicClosed() throws Exception {
		assumeTrue(System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("mac"), "macOS only");
		assumeTrue(!MacMediaSource.runningApps().contains("Music"), "Music is open on this Mac");
		assertEquals("quit", runPart(MacMediaSource.MUSIC.readScript()));
		assertFalse(MacMediaSource.runningApps().contains("Music"), "Music was opened");
	}

	/** The part the main script runs for this app, from one osascript command. */
	private static String part(List<String> command, String app) {
		List<String> args = args(command);
		return args.get(args.indexOf(app) + 1);
	}

	/**
	 * One osascript run reads Spotify, then Music. A frozen Spotify used to hold Music up until the poll gave up on the
	 * whole run (a minute), again and again: Music's song never showed. Now an app that has answered before gets a
	 * short time limit while the other app is asked too, and one that runs out of time is left out for a moment.
	 */
	@Test
	void aFrozenAppDoesNotHoldUpTheOtherOne() throws Exception {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
		runner.answer(SPOTIFY_PAUSED + MUSIC_PLAYING);
		assertEquals("Song Two", source.poll().track().title());

		runner.answer(SPOTIFY_TIMED_OUT + MUSIC_PLAYING);
		Snapshot s = source.poll();
		String spotify = part(runner.commands.getLast(), "Spotify");
		assertTrue(spotify.startsWith("with timeout of " + MacMediaSource.ANSWER_LIMIT_S + " seconds\n") && spotify.endsWith("\nend timeout"), spotify);
		assertTrue(spotify.contains(MacMediaSource.SPOTIFY.readScript()));
		assertTrue(part(runner.commands.getLast(), "Music").startsWith("with timeout"));
		// Music's answer waited behind Spotify's, so when it was read is unknown: the last reading stays for now
		assertEquals("Song Two", s.track().title());

		for (int i = 0; i < 3; i++) {
			runner.answer(MUSIC_PLAYING);
			assertEquals("Song Two", source.poll().track().title(), "Music, read on its own");
			assertFalse(args(runner.commands.getLast()).contains("Spotify"), "the frozen app is left out for a moment");
		}
		source.close(); // like Reconnect: everything is asked again at once
		runner.answer(SPOTIFY_PLAYING + MUSIC_PAUSED);
		assertEquals("Song One", source.poll().track().title());
	}

	private static final String SPOTIFY_PAUSED = SPOTIFY_PLAYING.replace("playing", "paused");
	private static final String MUSIC_PLAYING = MUSIC_PAUSED.replace("paused", "playing");
	private static final String SPOTIFY_TIMED_OUT = "Spotify\terror\t-1712\tSpotify got an error: AppleEvent timed out.\n";

	/** A source on a made-up clock (in ms from 0, as nanoseconds), with Spotify and Music both open. */
	private static MacMediaSource onClock(FakeRunner runner, long[] nowMs) {
		return new MacMediaSource(() -> "", runner, 0, app -> true, () -> true, () -> nowMs[0] * 1_000_000L);
	}

	/**
	 * The followed app answering slowly once (a busy Mac, or one just woken up) is left out for a moment so it can't
	 * hold the other app up. Meanwhile its last reading stands in for it: the lyrics used to switch to the song paused
	 * in the other app for those seconds, and back again.
	 */
	@Test
	void aSlowFollowedAppKeepsItsSongWhileLeftOut() throws Exception {
		FakeRunner runner = new FakeRunner();
		long[] now = {0};
		MacMediaSource source = onClock(runner, now);
		runner.answer(SPOTIFY_PLAYING + MUSIC_PAUSED);
		Snapshot before = source.poll();
		assertEquals("Song One", before.track().title());

		now[0] = 1_000;
		runner.answer(SPOTIFY_TIMED_OUT + MUSIC_PAUSED);
		assertEquals(before, source.poll());
		for (int i = 0; i < 3; i++) {
			now[0] += 1_000;
			runner.answer(MUSIC_PAUSED);
			Snapshot s = source.poll();
			assertFalse(args(runner.commands.getLast()).contains("Spotify"), "Spotify is still left out");
			assertEquals(before, s, "Spotify's song as it was read (its clock runs on from there), not Music's paused one");
		}
		assertEquals("Spotify", source.displayName());

		// Its time out is over: it is asked again, and read as usual
		now[0] = 1_000 + 5_000;
		runner.answer(SPOTIFY_PLAYING.replace("61.25", "66.5") + MUSIC_PAUSED);
		Snapshot back = source.poll();
		assertTrue(args(runner.commands.getLast()).contains("Spotify"));
		assertEquals("Song One", back.track().title());
		assertEquals(66_500, back.positionMs(), "a fresh reading");
	}

	/** An app that stays frozen gives its place up: its song isn't held on forever. */
	@Test
	void anAppThatStaysFrozenGivesItsPlaceUp() throws Exception {
		FakeRunner runner = new FakeRunner();
		long[] now = {0};
		MacMediaSource source = onClock(runner, now);
		runner.answer(SPOTIFY_PLAYING + MUSIC_PAUSED);
		assertEquals("Song One", source.poll().track().title());
		now[0] = 1_000;
		runner.answer(SPOTIFY_TIMED_OUT + MUSIC_PAUSED);
		source.poll();
		now[0] = 2_000;
		runner.answer(MUSIC_PAUSED);
		assertEquals("Song One", source.poll().track().title(), "held while left out");

		now[0] = 6_500; // asked again, still frozen
		runner.answer(SPOTIFY_TIMED_OUT + MUSIC_PAUSED);
		assertEquals("Song One", source.poll().track().title());
		now[0] = 9_000;
		runner.answer(MUSIC_PAUSED);
		assertEquals("Song One", source.poll().track().title(), "still within the hold");
		now[0] = 10_500; // more than the 10 s hold after Spotify last answered
		runner.answer(MUSIC_PAUSED);
		assertEquals("Song Two", source.poll().track().title(), "Spotify last answered too long ago");
	}

	/** Only the app that is left out stands in with its last reading: one that quit, or said it stopped, doesn't. */
	@Test
	void onlyAnAppLeftOutStandsIn() throws Exception {
		FakeRunner runner = new FakeRunner();
		long[] now = {0};
		MacMediaSource source = onClock(runner, now);
		runner.answer(SPOTIFY_PLAYING + MUSIC_PAUSED);
		assertEquals("Song One", source.poll().track().title());
		now[0] = 1_000;
		runner.answer(MUSIC_PAUSED); // Spotify quit
		assertEquals("Song Two", source.poll().track().title());

		runner = new FakeRunner();
		source = onClock(runner, now);
		runner.answer(SPOTIFY_PLAYING + MUSIC_PAUSED);
		source.poll();
		now[0] = 2_000;
		runner.answer("Spotify\tstopped\n" + MUSIC_PAUSED);
		assertEquals("Song Two", source.poll().track().title());
		now[0] = 3_000;
		runner.answer(SPOTIFY_TIMED_OUT + MUSIC_PAUSED);
		source.poll();
		now[0] = 4_000;
		runner.answer(MUSIC_PAUSED);
		assertEquals("Song Two", source.poll().track().title(), "Spotify said it stopped before it froze");
	}

	/** Both apps slow at once (just woken up): the followed one's song stays while nothing is asked. */
	@Test
	void bothAppsSlowKeepTheFollowedSong() throws Exception {
		FakeRunner runner = new FakeRunner();
		long[] now = {0};
		MacMediaSource source = onClock(runner, now);
		runner.answer(SPOTIFY_PLAYING + MUSIC_PAUSED);
		Snapshot before = source.poll();
		now[0] = 1_000;
		runner.answer(SPOTIFY_TIMED_OUT + "Music\terror\t-1712\tMusic got an error: AppleEvent timed out.\n");
		assertEquals(before, source.poll());
		now[0] = 2_000;
		int runs = runner.starts;
		assertEquals(before, source.poll(), "nothing playing, used to be: the lyrics went away and came back");
		assertEquals(runs, runner.starts, "neither app is asked meanwhile");
		source.close(); // like Reconnect: nothing is held on, everything is asked again
		runner.answer(MUSIC_PAUSED);
		assertEquals("Song Two", source.poll().track().title());
	}

	/**
	 * Every field is read inside its own try, so one the app can't give stays empty; but a question that runs out of
	 * the time limit ends the app's whole part as error -1712, the frozen app's answer. Taken like any other failure,
	 * each field still to come cost the whole limit again: an app freezing halfway through a read held the other app
	 * up for about 14 seconds instead of 2, and then came back as a song without a title.
	 */
	@Test
	void aQuestionThatRunsOutOfTimeEndsTheWholePart() {
		for (MacMediaSource.App app : List.of(MacMediaSource.SPOTIFY, MacMediaSource.MUSIC)) {
			List<String> lines = app.readScript().lines().map(String::strip).toList();
			int tries = 0;
			for (int i = 0; i < lines.size(); i++) {
				if (lines.get(i).equals("try")) {
					tries++;
					assertTrue(lines.get(i + 1).startsWith("set "), app.name() + ": one question per try: " + lines.get(i + 1));
					assertEquals(List.of("on error errMsg number errNum", "if errNum is -1712 then error errMsg number errNum", "end try"),
							lines.subList(i + 2, i + 5), app.name() + ", after " + lines.get(i + 1));
				}
			}
			assertEquals(app == MacMediaSource.SPOTIFY ? 7 : 6, tries, app.name());
		}
	}

	/**
	 * No limit for an app that hasn't answered yet (macOS may be asking whether it may be controlled, and that waits
	 * for the player), nor for an app asked on its own (it holds nothing else up).
	 */
	@Test
	void noTimeLimitWhileMacOSMayAskOrForOneApp() throws Exception {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
		runner.answer(SPOTIFY_PLAYING);
		source.poll();
		assertEquals(MacMediaSource.SPOTIFY.readScript(), part(runner.commands.getLast(), "Spotify"), "nothing answered yet");
		assertEquals(MacMediaSource.MUSIC.readScript(), part(runner.commands.getLast(), "Music"));
		runner.answer(SPOTIFY_PLAYING);
		source.poll();
		assertTrue(part(runner.commands.getLast(), "Spotify").startsWith("with timeout"), "Spotify answered, Music is asked too");
		assertEquals(MacMediaSource.MUSIC.readScript(), part(runner.commands.getLast(), "Music"), "Music still hasn't answered");

		runner = new FakeRunner();
		source = new MacMediaSource(() -> "", runner, 0, app -> app == MacMediaSource.SPOTIFY);
		runner.answer(SPOTIFY_PLAYING);
		source.poll();
		runner.answer(SPOTIFY_PLAYING);
		source.poll();
		assertEquals(MacMediaSource.SPOTIFY.readScript(), part(runner.commands.getLast(), "Spotify"), "alone, it holds nothing up");
	}

	/** On a Mac (CI): the time limit around an app part compiles and runs as the main script runs it. */
	@Test
	void limitedPartRunsOnAMac() throws Exception {
		assumeTrue(System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("mac"), "macOS only");
		assumeTrue(!MacMediaSource.runningApps().contains("Music"), "Music is open on this Mac");
		assertEquals("quit", runPart(MacMediaSource.limited(MacMediaSource.MUSIC.readScript())));
		assertFalse(MacMediaSource.runningApps().contains("Music"), "Music was opened");
	}

	/** Runs an app part the way the main script does, with {@code run script}; returns what osascript printed. */
	private static String runPart(String part) throws Exception {
		Process p = new ProcessBuilder("/usr/bin/osascript", "-e", "on run argv", "-e", "return run script (item 1 of argv)",
				"-e", "end run", part).redirectErrorStream(true).start();
		p.getOutputStream().close();
		if (!p.waitFor(60, java.util.concurrent.TimeUnit.SECONDS)) {
			p.destroyForcibly();
			throw new AssertionError("osascript didn't finish");
		}
		return new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).strip();
	}

	/** Every field the read scripts return is fetched inside its own try, so one missing field can't lose the reading. */
	@Test
	void everyFieldIsReadOnItsOwn() {
		for (String script : new String[] {MacMediaSource.SPOTIFY.readScript(), MacMediaSource.MUSIC.readScript()}) {
			String returned = script.lines().filter(l -> l.strip().startsWith("return {s,")).findFirst().orElseThrow();
			assertFalse(returned.contains(" of t"), "a field is read straight in the return list: " + returned);
		}
	}

	@Test
	void numbersTheMacWay() {
		assertEquals(12.5, MacMediaSource.number("12.5"));
		assertEquals(12.5, MacMediaSource.number("12,5"), "many languages write a decimal comma");
		assertEquals(1.0e9, MacMediaSource.number("1.0E+9"));
		assertEquals(0, MacMediaSource.number(""));
		assertEquals(0, MacMediaSource.number("missing value"));
		assertEquals(-1743, MacMediaSource.number("-1743"));

		MacMediaSource.Reading r = MacMediaSource.parse("Music\tplaying\t180,25\t61,5\tSong\tA\tB\t\n").players().getFirst();
		assertEquals(180_250, r.track().lengthMs());
		assertEquals(61_500, r.positionMs());
		// A stream without a length: position is kept as it is; past the end of a song it stops at the end
		r = MacMediaSource.parse("Music\tplaying\t\t95.0\tRadio\t\t\t\n").players().getFirst();
		assertEquals(0, r.track().lengthMs());
		assertEquals(95_000, r.positionMs());
		r = MacMediaSource.parse("Spotify\tplaying\t1000\t5\tShort\tA\tB\t\n").players().getFirst();
		assertEquals(1_000, r.positionMs());
	}

	@Test
	void readsErrors() {
		MacMediaSource.Answer a = MacMediaSource.parse(
				"Spotify\terror\t-1743\tNot authorized to send Apple events to Spotify.\n" + MUSIC_PAUSED);
		assertEquals(1, a.players().size());
		assertEquals(List.of(new MacMediaSource.Failure(MacMediaSource.SPOTIFY, -1743, "Not authorized to send Apple events to Spotify.")),
				a.failures());
	}

	@ParameterizedTest
	@CsvSource({
		"'', false, Song One, Spotify, New Spotify track, Spotify",
		"music, false, Song Two, Apple Music, New Music track, Apple Music",
		"music, true, Song Two, Apple Music, New Spotify track, Spotify"
	})
	void leavingTheDemoRestoresMacPlayerSelection(String preference, boolean musicClosed, String before,
			String beforeApp, String after, String afterApp)
			throws Exception {
		FakeRunner runner = new FakeRunner();
		runner.answer(SPOTIFY_PLAYING + MUSIC_PAUSED);
		String musicAfter = musicClosed ? "Music\tquit\n" : MUSIC_PAUSED.replace("Song Two", "New Music track");
		runner.answer(SPOTIFY_PLAYING.replace("Song One", "New Spotify track") + musicAfter);
		AtomicBoolean demo = new AtomicBoolean();
		MediaTracker tracker = new MediaTracker(new MacMediaSource(() -> preference, runner, 0), demo::get);
		LinkedBlockingQueue<Track> changes = new LinkedBlockingQueue<>();
		tracker.onTrackChange(changes::add);
		try {
			tracker.refresh();
			assertEquals(before, changes.poll(20, TimeUnit.SECONDS).title());
			assertEquals(beforeApp, tracker.sourceName());

			demo.set(true);
			tracker.refresh();
			assertEquals(DemoSource.PLAYER, changes.poll(20, TimeUnit.SECONDS).player());

			demo.set(false);
			tracker.refresh();
			assertEquals(after, changes.poll(20, TimeUnit.SECONDS).title());
			assertEquals(afterApp, tracker.sourceName());
		} finally {
			tracker.shutdown();
		}
	}

	@Test
	void followsThePlayingAppWhenThePreferredOneCloses() throws Exception {
		FakeRunner runner = new FakeRunner();
		String[] preferred = {""};
		MacMediaSource source = new MacMediaSource(() -> preferred[0], runner, 0);

		runner.answer(SPOTIFY_PLAYING + MUSIC_PAUSED);
		assertEquals("Song One", source.poll().track().title());
		assertEquals("Spotify", source.displayName());

		preferred[0] = "music";
		runner.answer(SPOTIFY_PLAYING + MUSIC_PAUSED);
		assertEquals("Song Two", source.poll().track().title());
		assertEquals("Apple Music", source.displayName());

		runner.answer(SPOTIFY_PLAYING + "Music\tquit\n");
		assertEquals("Song One", source.poll().track().title());
		assertEquals("Spotify", source.displayName());
	}

	@Test
	void followsAppsAndSendsControls() throws Exception {
		FakeRunner runner = new FakeRunner();
		String[] preferred = {""};
		MacMediaSource source = new MacMediaSource(() -> preferred[0], runner, 0);

		runner.answer(SPOTIFY_PLAYING + MUSIC_PAUSED);
		Snapshot s = source.poll();
		assertEquals("Song One", s.track().title(), "follows the app that is playing");
		assertTrue(s.playing());
		assertEquals(61_250, s.positionMs());
		assertEquals("Spotify", source.displayName());

		List<String> command = runner.commands.getLast();
		assertEquals("/usr/bin/osascript", command.getFirst());
		assertEquals("-e", command.get(1));
		assertEquals("Spotify", command.get(command.size() - 4), "app name, then its part of the script");
		assertTrue(command.get(command.size() - 3).contains("tell application \"Spotify\""));
		assertTrue(command.get(command.size() - 3).contains("artwork url"));
		assertEquals("Music", command.get(command.size() - 2));

		runner.answer("Spotify\tdone\n");
		source.playPause();
		assertEquals(List.of("Spotify", SPOTIFY_STILL_OPEN + "tell application \"Spotify\" to playpause\nreturn {\"done\"}"), args(runner.commands.getLast()));
		runner.answer("Spotify\tdone\n");
		source.seek(65_432);
		assertTrue(args(runner.commands.getLast()).get(1).startsWith(SPOTIFY_STILL_OPEN + "tell application \"Spotify\" to set player position to (65432 / 1000)\n"));

		preferred[0] = "music";
		runner.answer(SPOTIFY_PLAYING + MUSIC_PAUSED);
		s = source.poll();
		assertEquals("Song Two", s.track().title(), "the chosen player wins even when paused");
		assertFalse(s.playing());
		assertEquals("Apple Music", source.displayName());
		runner.answer("Music\tdone\n");
		source.next();
		assertEquals("if not (running of application \"Music\") then return {\"quit\"}\ntell application \"Music\" to next track\nreturn {\"done\"}", args(runner.commands.getLast()).get(1));
		runner.answer("Music\tdone\n");
		source.previous();
		assertTrue(args(runner.commands.getLast()).get(1).contains("previous track"));

		runner.answer("");
		assertSame(Snapshot.NOTHING, source.poll());
		int before = runner.commands.size();
		source.playPause();
		assertEquals(before, runner.commands.size(), "nothing to control once both apps have quit");
	}

	@Test
	void reusesAReadingForAMoment() throws Exception {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 60_000_000_000L);
		runner.answer(SPOTIFY_PLAYING);
		Snapshot first = source.poll();
		Snapshot again = source.poll();
		assertEquals(1, runner.commands.size());
		assertEquals(first, again);
		runner.answer("Spotify\tdone\n");
		source.playPause();
		runner.answer(SPOTIFY_PLAYING.replace("playing", "paused"));
		assertFalse(source.poll().playing(), "a button press reads again at once");
	}

	@Test
	void explainsMissingPermission() {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
		runner.answer("Spotify\terror\t-1743\tNot authorized to send Apple events to Spotify.\n");
		IOException e = assertThrows(IOException.class, source::poll);
		assertTrue(e.getMessage().contains("Spotify") && e.getMessage().contains("Automation"), e.getMessage());

		// Another app still playing is followed regardless
		runner.answer("Spotify\terror\t-1743\tNot authorized to send Apple events to Spotify.\n" + MUSIC_PAUSED);
		assertDoesNotThrow(source);

		// An app that quit as we asked is just nothing playing; other errors are shown
		source.close(); // forgets the refusal, as Reconnect does
		runner.answer("Music\terror\t-600\tApplication isn't running.\n");
		assertDoesNotThrow(source);
		runner.answer("Music\terror\t-10000\tSomething odd.\n");
		e = assertThrows(IOException.class, source::poll);
		assertTrue(e.getMessage().contains("Something odd"), e.getMessage());
	}

	/** macOS's refusal comes back as normal output (exit 0), so without a wait osascript would start every poll. */
	@Test
	void refusedAutomationIsNotAskedAgainForAWhile() {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0, app -> app == MacMediaSource.SPOTIFY);
		runner.answer("Spotify\terror\t-1744\tNot authorized to send Apple events to Spotify.\n");
		for (int i = 0; i < 5; i++) {
			IOException e = assertThrows(IOException.class, source::poll);
			assertTrue(e.getMessage().contains("Allow") && e.getMessage().contains("Spotify"), e.getMessage());
		}
		assertEquals(1, runner.starts, "waits before asking again");

		source.close(); // like Reconnect: try again at once
		runner.answer(SPOTIFY_PLAYING);
		assertDoesNotThrow(source);
		assertEquals(2, runner.starts);
	}

	@Test
	void refusedAppDoesNotHideTheOtherOne() throws Exception {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
		runner.answer("Spotify\terror\t-1743\tNot authorized\n" + MUSIC_PAUSED);
		assertEquals("Song Two", source.poll().track().title());
		runner.answer(MUSIC_PAUSED);
		assertEquals("Song Two", source.poll().track().title());
		assertEquals(List.of("Music"), args(runner.commands.get(1)).stream().filter(a -> a.equals("Spotify") || a.equals("Music")).toList(),
				"only the app that agreed is asked");
	}

	@Test
	void decomposedAccentsAreComposed() {
		MacMediaSource.Answer a = MacMediaSource.parse("Music\tpaused\t245.5\t12.5\tCafe\u0301\tBe\u0301yonce\u0301\tAlbum\t\n");
		Track t = a.players().get(0).track();
		assertEquals("Caf\u00e9", t.title());
		assertEquals("B\u00e9yonc\u00e9", t.artist());
	}

	@Test
	void runningAnswerIsRememberedForAMoment() {
		long[] now = {0};
		int[] asked = {0};
		java.util.function.Predicate<MacMediaSource.App> p = MacMediaSource.cached(app -> {
			asked[0]++;
			return true;
		}, () -> now[0], 3_000);
		assertTrue(p.test(MacMediaSource.SPOTIFY));
		assertTrue(p.test(MacMediaSource.SPOTIFY));
		assertEquals(1, asked[0], "one process walk per app per moment");
		assertTrue(p.test(MacMediaSource.MUSIC));
		assertEquals(2, asked[0], "each app has its own answer");
		now[0] = 3_000;
		assertTrue(p.test(MacMediaSource.SPOTIFY));
		assertEquals(3, asked[0], "asked again once it is old");
	}

	/** Polls every 500 ms for the given seconds on a fake clock; returns how many osascript runs started. */
	private static int runsOver(boolean[] looking, long seconds) throws Exception {
		FakeRunner runner = new FakeRunner();
		long[] now = {1_000_000_000L};
		MacMediaSource source = new MacMediaSource(() -> "", runner, 900_000_000L, app -> true, () -> looking[0], () -> now[0]);
		for (long t = 0; t < seconds * 2; t++) {
			runner.answer(SPOTIFY_PLAYING);
			source.poll();
			now[0] += 500_000_000L;
		}
		return runner.starts;
	}

	@Test
	void notLookingRunsOsascriptRarely() throws Exception {
		assertTrue(runsOver(new boolean[] {false}, 60) <= 6, "at most one run per 10 s while nobody looks");
	}

	@Test
	void lookingKeepsTheOldPace() throws Exception {
		// 500 ms polls, 0.9 s reuse: every second poll starts a run
		assertEquals(30, runsOver(new boolean[] {true}, 30));
	}

	@Test
	void lookingAgainReadsAtOnce() throws Exception {
		FakeRunner runner = new FakeRunner();
		long[] now = {1_000_000_000L};
		boolean[] looking = {false};
		MacMediaSource source = new MacMediaSource(() -> "", runner, 900_000_000L, app -> true, () -> looking[0], () -> now[0]);
		runner.answer(SPOTIFY_PLAYING);
		source.poll();
		now[0] += 300_000_000L;
		source.poll();
		assertEquals(1, runner.starts, "reused while not looking");
		now[0] += 300_000_000L; // still inside even the looking pace, so only the switch can cause a read
		looking[0] = true;
		runner.answer(SPOTIFY_PLAYING);
		source.poll();
		assertEquals(2, runner.starts, "the poll right after looking turns on reads again");
	}

	@Test
	void runningAnswerLivesLongerWhileNobodyLooks() {
		long[] now = {0};
		int[] scans = {0};
		boolean[] looking = {true};
		java.util.function.Predicate<MacMediaSource.App> p = MacMediaSource.scanned(() -> {
			scans[0]++;
			return java.util.Set.of("Spotify");
		}, () -> now[0], () -> MacMediaSource.ttlNs(looking[0]));
		assertTrue(p.test(MacMediaSource.SPOTIFY));
		assertFalse(p.test(MacMediaSource.MUSIC));
		assertEquals(1, scans[0], "one walk answers both apps");
		now[0] = 3_000_000_000L;
		p.test(MacMediaSource.SPOTIFY);
		assertEquals(2, scans[0], "looking: asked again after 3 s");
		looking[0] = false;
		now[0] = 3_000_000_000L + 14_000_000_000L;
		p.test(MacMediaSource.SPOTIFY);
		assertEquals(2, scans[0], "not looking: still remembered after 14 s");
		now[0] += 1_000_000_000L;
		p.test(MacMediaSource.SPOTIFY);
		assertEquals(3, scans[0], "not looking: asked again after 15 s");
	}

	@Test
	void backsOffWhenOsascriptIsMissing() {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
		runner.plans.add(new IOException("No such file"));
		IOException first = assertThrows(IOException.class, source::poll);
		assertTrue(first.getMessage().contains("osascript"), first.getMessage());
		IOException again = assertThrows(IOException.class, source::poll);
		assertEquals(first.getMessage(), again.getMessage());
		assertEquals(1, runner.starts, "waits before trying again");

		source.close(); // like Reconnect: try again at once
		runner.answer(SPOTIFY_PLAYING);
		assertDoesNotThrow(source);
		assertEquals(2, runner.starts);
	}

	@Test
	void backsOffWhenOsascriptKeepsFailing() {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
		for (int i = 0; i < 3; i++) {
			runner.plans.add(new FakeRun(new MacMediaSource.Result(1, "", "syntax error: Expected end of line (-2741)\nmore"), 0));
			IOException e = assertThrows(IOException.class, source::poll);
			assertTrue(e.getMessage().contains("-2741") && !e.getMessage().contains("more"), e.getMessage());
		}
		assertThrows(IOException.class, source::poll);
		assertEquals(3, runner.starts, "stops trying for a while after three failures in a row");
	}

	/** The permission question keeps osascript waiting; it is left alone rather than killed and asked again. */
	@Test
	void waitsForThePermissionQuestion() throws Exception {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
		runner.answer(MUSIC_PAUSED);
		source.poll();
		FakeRun slow = new FakeRun(new MacMediaSource.Result(0, MUSIC_PAUSED, ""), 2);
		runner.plans.add(slow);
		IOException e = assertThrows(IOException.class, source::poll);
		assertTrue(e.getMessage().contains("click OK"), e.getMessage());
		source.playPause(); // no second osascript while one waits: the press waits for it
		assertThrows(IOException.class, source::poll);
		assertEquals(2, runner.starts);
		runner.answer("Music\tdone\n");
		assertEquals("Song Two", source.poll().track().title(), "the answer, once it comes");
		assertEquals(3, runner.starts, "then the press");
		assertFalse(slow.killed);
	}

	/**
	 * First use: macOS asks whether the launcher may control Spotify, and osascript waits for the answer. Play pressed
	 * meanwhile was dropped with only a debug log line, so it seemed broken. The last press now waits and goes to the app
	 * once the question is answered.
	 */
	@Test
	void aPressWhileMacOSAsksGoesOnceItIsAnswered() throws Exception {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
		FakeRun asking = new FakeRun(new MacMediaSource.Result(0, SPOTIFY_PLAYING, ""), 2);
		runner.plans.add(asking);
		assertThrows(IOException.class, source::poll, "waiting for the question");
		source.next();
		source.playPause(); // the last press is the one that counts
		assertEquals(1, runner.starts, "no second osascript while one waits");
		assertThrows(IOException.class, source::poll);
		runner.answer("Spotify\tdone\n");
		assertEquals("Song One", source.poll().track().title());
		assertEquals(2, runner.starts, "the press was dropped");
		assertEquals(List.of("Spotify", SPOTIFY_STILL_OPEN + "tell application \"Spotify\" to playpause\nreturn {\"done\"}"), args(runner.commands.getLast()));
		runner.answer(SPOTIFY_PAUSED);
		source.poll();
		assertEquals(3, runner.starts, "sent once, not again with every poll");
	}

	/** A press while the reader waits before trying osascript again (it kept failing) goes once a read works again. */
	@Test
	void aPressDuringTheBackOffGoesWhenTheReaderIsBack() throws Exception {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
		runner.answer(SPOTIFY_PLAYING);
		source.poll();
		runner.plans.add(new IOException("No such file"));
		assertThrows(IOException.class, source::poll);
		source.next();
		source.seek(65_000); // a seek is never kept, and it leaves the kept Next alone
		assertEquals(2, runner.starts, "nothing is started during the back-off");
		java.lang.reflect.Field retry = MacMediaSource.class.getDeclaredField("retryAt");
		retry.setAccessible(true);
		retry.setLong(source, 0); // the pause is over
		runner.answer(SPOTIFY_PLAYING);
		runner.answer("Spotify\tdone\n");
		assertEquals("Song One", source.poll().track().title());
		assertEquals(4, runner.starts, "the Next was dropped");
		assertTrue(args(runner.commands.getLast()).get(1).contains("to next track"), "the same app and song: the Next goes");
	}

	/** A press that waited over a minute (a question nobody answered) is too old to act on: no song starts out of nowhere. */
	@Test
	void aPressThatWaitedOverAMinuteIsDropped() throws Exception {
		FakeRunner runner = new FakeRunner();
		long[] now = {0};
		MacMediaSource source = onClock(runner, now);
		runner.plans.add(new FakeRun(new MacMediaSource.Result(0, SPOTIFY_PLAYING, ""), 1));
		assertThrows(IOException.class, source::poll);
		source.playPause();
		now[0] += 61_000;
		assertEquals("Song One", source.poll().track().title());
		assertEquals(1, runner.starts, "a press from over a minute ago was sent");
	}

	/**
	 * Q-G379: a click on the bar while osascript waits is about a moment in the song being played then. Sent once the
	 * reader is back, it jumped whatever was playing by then (another song) to that time, so a seek is never kept.
	 */
	@Test
	void aSeekIsNeverKeptForLater() throws Exception {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
		runner.answer(SPOTIFY_PLAYING);
		source.poll();
		String otherSong = SPOTIFY_PLAYING.replace("Song One", "Song Three");
		runner.plans.add(new FakeRun(new MacMediaSource.Result(0, otherSong, ""), 1));
		assertThrows(IOException.class, source::poll, "waiting");
		source.seek(95_000);
		assertEquals("Song Three", source.poll().track().title());
		assertEquals(2, runner.starts, "a seek kept while osascript waited was sent to another song");
		for (List<String> command : runner.commands) {
			assertFalse(command.getLast().contains("set player position"), command.getLast());
		}
	}

	/**
	 * Q-G379: Next pressed for Spotify while osascript waits (macOS asking about Music, just opened) went to Music when
	 * Music was the one followed once the answer came.
	 */
	@Test
	void aPressKeptForSpotifyIsNotSentToMusic() throws Exception {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
		runner.answer(SPOTIFY_PLAYING);
		source.poll();
		runner.plans.add(new FakeRun(new MacMediaSource.Result(0, MUSIC_PLAYING, ""), 1));
		assertThrows(IOException.class, source::poll, "waiting");
		source.next();
		assertEquals("Song Two", source.poll().track().title());
		assertEquals("Apple Music", source.displayName());
		assertEquals(2, runner.starts, "a Next meant for Spotify was sent to Music");
	}

	/** Q-G379: Next kept for one song isn't sent once another song plays: it would skip a song nobody skipped. */
	@Test
	void aPressKeptForOneSongIsNotSentToTheNext() throws Exception {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
		runner.answer(SPOTIFY_PLAYING);
		source.poll();
		runner.plans.add(new FakeRun(new MacMediaSource.Result(0, SPOTIFY_PLAYING.replace("Song One", "Song Three"), ""), 1));
		assertThrows(IOException.class, source::poll, "waiting");
		source.next();
		assertEquals("Song Three", source.poll().track().title());
		assertEquals(2, runner.starts, "a Next meant for another song was sent");
	}

	/**
	 * Q-G387: Play/Pause is about the app, not the song. Pause pressed while macOS asked was dropped when the song had
	 * moved on by the time the answer came (the next song began, or a radio stream's song line changed), so the music
	 * kept playing after the player pressed Pause. A Next kept the same way is still dropped.
	 */
	@Test
	void aPlayPauseKeptForOneSongStillGoesWhenTheSongMovedOn() throws Exception {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
		runner.answer(SPOTIFY_PLAYING);
		source.poll();
		String otherSong = SPOTIFY_PLAYING.replace("Song One", "Song Three");
		runner.plans.add(new FakeRun(new MacMediaSource.Result(0, otherSong, ""), 1));
		assertThrows(IOException.class, source::poll, "waiting");
		source.playPause();
		runner.answer("Spotify\tdone\n");
		assertEquals("Song Three", source.poll().track().title());
		assertEquals(3, runner.starts, "a Pause kept while the song moved on in the same app was dropped");
		assertEquals(List.of("Spotify", SPOTIFY_STILL_OPEN + "tell application \"Spotify\" to playpause\nreturn {\"done\"}"), args(runner.commands.getLast()));
		// the same with Next: it would skip a song nobody skipped
		runner.plans.add(new FakeRun(new MacMediaSource.Result(0, SPOTIFY_PLAYING, ""), 1));
		assertThrows(IOException.class, source::poll, "waiting");
		source.next();
		assertEquals("Song One", source.poll().track().title());
		assertEquals(4, runner.starts, "a Next meant for another song was sent");
	}

	/** Q-G387: a Pause kept through a song turning into an ad, or an ad into a song, still reaches the same app. */
	@Test
	void aPlayPauseKeptThroughAnAdStillGoes() throws Exception {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
		runner.answer(SPOTIFY_PLAYING);
		source.poll();
		runner.plans.add(new FakeRun(new MacMediaSource.Result(0, SPOTIFY_AD, ""), 1));
		assertThrows(IOException.class, source::poll, "waiting");
		source.playPause();
		runner.answer("Spotify\tdone\n");
		assertSame(Snapshot.NOTHING, source.poll(), "the ad");
		assertEquals(3, runner.starts, "a Pause kept from the song into the ad was dropped");
		assertTrue(args(runner.commands.getLast()).get(1).contains("to playpause"));
		// and from the ad into the next song
		runner.plans.add(new FakeRun(new MacMediaSource.Result(0, SPOTIFY_PLAYING, ""), 1));
		assertThrows(IOException.class, source::poll, "waiting");
		source.playPause();
		runner.answer("Spotify\tdone\n");
		assertEquals("Song One", source.poll().track().title());
		assertEquals(5, runner.starts, "a Pause kept from the ad into the song was dropped");
		assertTrue(args(runner.commands.getLast()).get(1).contains("to playpause"));
	}

	/** Q-G387: Play/Pause still isn't sent to another app than the one it was pressed for. */
	@Test
	void aPlayPauseKeptForSpotifyIsNotSentToMusic() throws Exception {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
		runner.answer(SPOTIFY_PLAYING);
		source.poll();
		runner.plans.add(new FakeRun(new MacMediaSource.Result(0, MUSIC_PLAYING, ""), 1));
		assertThrows(IOException.class, source::poll, "waiting");
		source.playPause();
		assertEquals("Song Two", source.poll().track().title());
		assertEquals("Apple Music", source.displayName());
		assertEquals(2, runner.starts, "a Pause meant for Spotify was sent to Music");
	}

	/** Q-G379: Play/Pause pressed twice while osascript waits cancel out; only the second one was sent. */
	@Test
	void playPauseTwiceWhileWaitingSendsNothing() throws Exception {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
		runner.answer(SPOTIFY_PLAYING);
		source.poll();
		runner.plans.add(new FakeRun(new MacMediaSource.Result(0, SPOTIFY_PLAYING, ""), 1));
		assertThrows(IOException.class, source::poll, "waiting");
		source.playPause();
		source.playPause();
		assertEquals("Song One", source.poll().track().title());
		assertEquals(2, runner.starts, "two Play/Pause presses that cancel out still sent one");
		// three of them still toggle once
		runner.plans.add(new FakeRun(new MacMediaSource.Result(0, SPOTIFY_PLAYING, ""), 1));
		assertThrows(IOException.class, source::poll, "waiting");
		source.playPause();
		source.playPause();
		source.playPause();
		runner.answer("Spotify\tdone\n");
		assertEquals("Song One", source.poll().track().title());
		assertEquals(4, runner.starts, "an odd number of presses is one Play/Pause");
		assertTrue(args(runner.commands.getLast()).get(1).contains("to playpause"));
	}

	/** The demo song or Spotify Web taken over, or Reconnect: a press still waiting is forgotten with the osascript. */
	@Test
	void standByForgetsAWaitingPress() throws Exception {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
		runner.plans.add(new FakeRun(new MacMediaSource.Result(0, "", ""), Integer.MAX_VALUE));
		assertThrows(IOException.class, source::poll);
		source.playPause();
		source.standBy();
		runner.answer(SPOTIFY_PLAYING);
		assertEquals("Song One", source.poll().track().title());
		assertEquals(2, runner.starts, "the press from before was sent");
	}

	@Test
	void stuckButtonPressIsKilled() throws Exception {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
		runner.answer(SPOTIFY_PLAYING);
		source.poll();
		FakeRun stuck = new FakeRun(new MacMediaSource.Result(0, "", ""), Integer.MAX_VALUE);
		runner.plans.add(stuck);
		source.next();
		assertTrue(stuck.killed);
		runner.answer(SPOTIFY_PLAYING);
		assertEquals("Song One", source.poll().track().title(), "the next poll starts a fresh osascript");
	}

	@Test
	void closeKillsAWaitingOsascript() {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
		FakeRun slow = new FakeRun(new MacMediaSource.Result(0, "", ""), Integer.MAX_VALUE);
		runner.plans.add(slow);
		assertThrows(IOException.class, source::poll);
		source.close();
		assertTrue(slow.killed);
	}

	/**
	 * Spotify Web or the demo song is followed instead: an osascript still waiting (on macOS's permission question, or on
	 * a frozen app) is stopped instead of being left running for nobody, and the next poll asks again at once.
	 */
	@Test
	void standByStopsAWaitingOsascript() throws Exception {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
		FakeRun slow = new FakeRun(new MacMediaSource.Result(0, "", ""), Integer.MAX_VALUE);
		runner.plans.add(slow);
		assertThrows(IOException.class, source::poll, "waiting");
		source.standBy();
		assertTrue(slow.killed, "the waiting osascript was left running");
		runner.answer(SPOTIFY_PLAYING);
		assertEquals("Song One", source.poll().track().title());
		assertEquals(2, runner.starts, "a fresh osascript");
	}

	/**
	 * Area review (a): a Music that hangs (a modal dialog) keeps one osascript waiting; polls reuse it, after a minute it is
	 * killed once, and only then is a fresh one started: never two at a time.
	 */
	@Test
	void aHungOsascriptIsKilledAfterAMinuteAndNeverPilesUp() throws Exception {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
		FakeRun hung = new FakeRun(new MacMediaSource.Result(0, "", ""), Integer.MAX_VALUE);
		runner.plans.add(hung);
		for (int i = 0; i < 5; i++) {
			assertThrows(IOException.class, source::poll, "waiting");
		}
		assertEquals(1, runner.starts, "the waiting osascript is reused, not joined by another one");
		assertFalse(hung.killed);

		java.lang.reflect.Field since = MacMediaSource.class.getDeclaredField("pendingSince");
		since.setAccessible(true);
		since.setLong(source, System.nanoTime() - 61_000_000_000L); // it has now waited over a minute
		IOException e = assertThrows(IOException.class, source::poll);
		assertTrue(e.getMessage().contains("didn't answer"), e.getMessage());
		assertTrue(hung.killed, "given up on: ended");
		assertEquals(1, runner.starts);

		// Mistake caught: an ignored permission dialog was killed and asked again at once, so it popped up again every minute
		for (int i = 0; i < 5; i++) {
			assertThrows(IOException.class, source::poll);
		}
		assertEquals(1, runner.starts, "after giving up, the player is left alone for a while, not asked again at once");
		java.lang.reflect.Field retry = MacMediaSource.class.getDeclaredField("retryAt");
		retry.setAccessible(true);
		retry.setLong(source, 0); // the pause is over

		FakeRun hungAgain = new FakeRun(new MacMediaSource.Result(0, "", ""), Integer.MAX_VALUE);
		runner.plans.add(hungAgain);
		assertThrows(IOException.class, source::poll);
		assertEquals(2, runner.starts, "one fresh osascript after the old one was ended and the pause is over");
		assertFalse(hungAgain.killed);
		source.close();
		assertTrue(hungAgain.killed, "closing ends the one that waits");
	}

	/** Area review (a), the real thing: the process Mac polls start is ended by kill(), and a finished one is reaped. */
	@Test
	void aKilledProcessIsReallyEnded(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
		assumeTrue(!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows"), "needs sh");
		java.nio.file.Path pidFile = dir.resolve("pid");
		MacMediaSource.Run run = MacMediaSource.startProcess(List.of("sh", "-c", "echo $$ > '" + pidFile + "'; exec sleep 300"));
		long pid = -1;
		for (int i = 0; i < 200 && pid < 0; i++) {
			String text = java.nio.file.Files.exists(pidFile) ? java.nio.file.Files.readString(pidFile).strip() : "";
			if (!text.isEmpty()) {
				pid = Long.parseLong(text);
			} else {
				Thread.sleep(25);
			}
		}
		assertTrue(pid > 0, "the process started");
		assertEquals(null, run.await(150), "still running: no answer yet");
		run.kill();
		MacMediaSource.Result r = run.await(10_000);
		assertTrue(r != null && r.exitCode() != 0, "killed: it answers, with a failure");
		boolean gone = false;
		for (int i = 0; i < 200 && !gone; i++) {
			gone = java.lang.ProcessHandle.of(pid).map(h -> !h.isAlive()).orElse(true);
			if (!gone) {
				Thread.sleep(25);
			}
		}
		assertTrue(gone, "the killed process is gone");
		for (int i = 0; i < 200 && reader() > 0; i++) {
			Thread.sleep(25);
		}
		assertEquals(0, reader(), "no reader thread is left waiting");

		// And one that finishes by itself says what it printed, on both streams
		MacMediaSource.Result done = MacMediaSource.startProcess(List.of("sh", "-c", "echo out; echo err >&2; exit 3")).await(10_000);
		assertEquals(new MacMediaSource.Result(3, "out\n", "err\n"), done);
	}

	private static long reader() {
		return Thread.getAllStackTraces().keySet().stream().filter(t -> t.getName().startsWith("SkyLyrics osascript") && t.isAlive()).count();
	}

	/**
	 * Area review (d): osascript failing or printing nonsense never throws anything but the IOException the tracker shows,
	 * and the next poll with a good answer reads on.
	 */
	@Test
	void garbageAndFailedRunsDoNotStopTheReading() throws Exception {
		String[] junk = {
				"", "\n\n", "\u0000\u0000\ufffd\ufffd", "no tabs at all", "\t\t\t", "Spotify", "Spotify\t", "Spotify\tplaying",
				"Spotify\tplaying\tabc\tdef\tSong\tA\tB\tC\tspotify:track:x\textra\textra",
				"Spotify\tplaying\tNaN\tInfinity\tSong\tA", "Music\tplaying\t1e999\t-1e999\tSong\tA\tB",
				"Music\tplaying\t12.5.7\t1,2,3\tSong\tA", "Spotify\terror", "Spotify\terror\tnotanumber\t", "Spotify\terror\t99999999999999\tx",
				"Spotify\tplaying\t215000\t61.", "Music\tpaused\t\ud800\t\udfff\t\ud800\ud800\t", "Spotify\tplaying\t1\t1\t" + "x".repeat(200_000),
		};
		for (String text : junk) {
			FakeRunner runner = new FakeRunner();
			MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
			runner.answer(text);
			try {
				source.poll();
			} catch (IOException expected) {
				// shown in the Status line; fine
			}
			runner.answer(SPOTIFY_PLAYING);
			assertEquals("Song One", source.poll().track().title(), "after: " + text.substring(0, Math.min(40, text.length())));
		}
		// Non-zero exits: only IOException, and the next good run is read (two failures in a row don't back off yet)
		for (MacMediaSource.Result bad : List.of(new MacMediaSource.Result(1, "", ""), new MacMediaSource.Result(137, "Spotify\tplaying\t1\t1\tX\tY\n", "\n\n"),
				new MacMediaSource.Result(-1, "", "java.io.IOException: Stream closed"), new MacMediaSource.Result(1, "", "x\n".repeat(100_000)))) {
			FakeRunner runner = new FakeRunner();
			MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
			runner.plans.add(new FakeRun(bad, 0));
			assertThrows(IOException.class, source::poll);
			runner.answer(SPOTIFY_PLAYING);
			assertEquals("Song One", source.poll().track().title());
		}
		// Empty output with a clean exit is "nothing playing", not an error
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
		runner.answer("");
		assertSame(Snapshot.NOTHING, source.poll());
	}

	/** Area review (b): a Mac set to a comma-decimal language, read through a whole poll. */
	@Test
	void aCommaDecimalMacIsReadThroughAWholePoll() throws Exception {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
		runner.answer("Music\tplaying\t245,5\t12,25\tLied\tKünstler\tAlbum\t\t\t\n");
		Snapshot s = source.poll();
		assertEquals(245_500, s.track().lengthMs());
		assertEquals(12_250, s.positionMs());
		runner.answer("Music\tplaying\t2,455E+2\t1,225E+1\tLied\tKünstler\tAlbum\t\t\t\n");
		s = source.poll();
		assertEquals(245_500, s.track().lengthMs());
		assertEquals(12_250, s.positionMs());
		// The state words come from the script's own strings, not from a localized state name
		for (MacMediaSource.App app : List.of(MacMediaSource.SPOTIFY, MacMediaSource.MUSIC)) {
			assertFalse(app.readScript().contains("as text"), "the player state is never turned into (localized) text");
		}
	}

	/**
	 * Area review (c): with both apps open the one that plays is followed, and it stays followed while the other one
	 * starts and stops, so the lyrics don't flip back and forth.
	 */
	@Test
	void bothAppsOpenFollowThePlayingOneWithoutFlicker() throws Exception {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
		String sp = "Spotify\tplaying\t215000\t61.25\tSong One\tMade Up Band\tMade Up Album\t\t\n";
		String spPaused = sp.replace("playing", "paused");
		String mu = MUSIC_PLAYING;
		String[][] steps = {
				{spPaused + mu, "Song Two"}, // only Music plays
				{sp + mu, "Song Two"}, // Spotify starts too: Music stays
				{spPaused + mu, "Song Two"},
				{sp + MUSIC_PAUSED, "Song One"}, // Music paused: Spotify
				{sp + mu, "Song One"}, // Music resumes: Spotify stays
				{sp + mu, "Song One"},
				{spPaused + MUSIC_PAUSED, "Song One"}, // both paused: the one followed stays
		};
		for (String[] step : steps) {
			runner.answer(step[0]);
			assertEquals(step[1], source.poll().track().title(), step[0]);
		}
		// An app that isn't open is never part of the command, and the script never launches it either
		FakeRunner closed = new FakeRunner();
		MacMediaSource only = new MacMediaSource(() -> "", closed, 0, app -> app == MacMediaSource.MUSIC);
		closed.answer(MUSIC_PLAYING);
		only.poll();
		assertEquals(List.of("Music"), args(closed.commands.getLast()).stream().filter(a -> a.equals("Music") || a.equals("Spotify")).toList());
		List<String> main = MacMediaSource.command(List.of()).stream().filter(a -> !a.equals("-e")).toList();
		assertTrue(main.indexOf("		if isOpen then") >= 0 && main.indexOf("		if isOpen then") < main.indexOf("				set fields to run script (item (i + 1) of argv)"),
				"the part runs only inside the running check");
	}

	/**
	 * Area review (c): a button press is a {@code tell application}, which opens an app that isn't running. The main script
	 * checks first, but the app can quit in between (the read parts check again right before asking, and so must these).
	 */
	@Test
	void buttonPressesCheckTheAppStillRunsRightBeforeAsking() throws Exception {
		FakeRunner runner = new FakeRunner();
		MacMediaSource source = new MacMediaSource(() -> "", runner, 0);
		runner.answer(SPOTIFY_PLAYING);
		source.poll();
		for (Runnable press : List.<Runnable>of(source::playPause, source::next, source::previous, () -> source.seek(5_000))) {
			runner.answer("Spotify\tdone\n");
			press.run();
			List<String> lines = args(runner.commands.getLast()).get(1).lines().toList();
			assertEquals("if not (running of application \"Spotify\") then return {\"quit\"}", lines.getFirst());
			assertTrue(lines.get(1).startsWith("tell application \"Spotify\" to "), lines.get(1));
		}
	}

	/** Area review (a)/(d): osascript writing a lot on stderr must not stop its answer from arriving (a full pipe blocks it). */
	@Test
	void aProcessWritingALotOnStderrStillAnswers() throws Exception {
		assumeTrue(!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows"), "needs sh");
		MacMediaSource.Run run = MacMediaSource.startProcess(List.of("sh", "-c", "head -c 300000 /dev/zero | tr '\\0' x >&2; echo out"));
		try {
			MacMediaSource.Result r = run.await(5_000);
			assertTrue(r != null, "no answer: the process is stuck writing stderr");
			assertEquals(0, r.exitCode());
			assertEquals("out\n", r.out());
			assertEquals(300_000, r.err().length());
		} finally {
			run.kill();
		}
	}

	private static void assertDoesNotThrow(MacMediaSource source) {
		org.junit.jupiter.api.Assertions.assertDoesNotThrow(source::poll);
	}

	@Test
	void readIsStampedWhenTheScriptRanNotWhenItReturned() {
		long ms = 1_000_000L;
		assertEquals(150 * ms, MacMediaSource.readStamp(100 * ms, 200 * ms), "a quick run: the middle");
		assertEquals(10_000 * ms - MacMediaSource.MAX_LAG_NS, MacMediaSource.readStamp(0, 10_000 * ms),
				"a run that waited on a permission question read near its end");
		assertEquals(5 * ms, MacMediaSource.readStamp(5 * ms, 5 * ms));
	}

	@Test
	void snapshotCarriesTheTimeTheScriptStarted() throws Exception {
		long ms = 1_000_000L;
		long[] inRun = new long[2]; // when the fake run was entered and left
		MacMediaSource.Run slowRun = new MacMediaSource.Run() {
			@Override
			public MacMediaSource.Result await(long waitMs) throws InterruptedException {
				inRun[0] = System.nanoTime();
				Thread.sleep(400); // osascript took 400 ms to start up, read and answer
				inRun[1] = System.nanoTime();
				return new MacMediaSource.Result(0, SPOTIFY_PLAYING, "");
			}

			@Override
			public void kill() {
			}
		};
		MacMediaSource source = new MacMediaSource(() -> "", command -> slowRun, 0);
		long before = System.nanoTime();
		Snapshot s = source.poll();
		long after = System.nanoTime();
		// The stamp is the midpoint of when the source saw the run start (in [before, inRun[0]]) and finish
		// (in [inRun[1], after]); these bounds need no guess about how slow the machine is.
		long lowest = (before + inRun[1]) / 2;
		// the source never stamps more than MAX_LAG_NS before the finish, so a slow run is clamped
		long highest = Math.max((inRun[0] + after) / 2, after - MacMediaSource.MAX_LAG_NS);
		assertTrue(s.readAtNanos() >= lowest, "not before the middle: " + (s.readAtNanos() - lowest) / ms + " ms");
		assertTrue(s.readAtNanos() <= highest, "not after the middle, e.g. at the end: " + (s.readAtNanos() - highest) / ms + " ms");
	}

	/** The arguments after the main script. */
	private static List<String> args(List<String> command) {
		int i = command.lastIndexOf("-e");
		return command.subList(i + 2, command.size());
	}

	private static final class FakeRun implements MacMediaSource.Run {
		private final MacMediaSource.Result result;
		private int hangs;
		boolean killed;

		/** @param hangs how many waits it takes to finish */
		FakeRun(MacMediaSource.Result result, int hangs) {
			this.result = result;
			this.hangs = hangs;
		}

		@Override
		public MacMediaSource.@Nullable Result await(long ms) {
			if (killed) {
				return new MacMediaSource.Result(137, "", "");
			}
			if (hangs > 0) {
				hangs--;
				return null;
			}
			return result;
		}

		@Override
		public void kill() {
			killed = true;
		}
	}

	private static final class FakeRunner implements MacMediaSource.Runner {
		/** Each start takes the next: a FakeRun, or an IOException to throw. */
		final Deque<Object> plans = new ArrayDeque<>();
		final List<List<String>> commands = new ArrayList<>();
		int starts;

		void answer(String out) {
			plans.add(new FakeRun(new MacMediaSource.Result(0, out, ""), 0));
		}

		@Override
		public MacMediaSource.Run start(List<String> command) throws IOException {
			starts++;
			commands.add(command);
			Object plan = plans.poll();
			if (plan instanceof IOException e) {
				throw e;
			}
			if (plan == null) {
				throw new AssertionError("osascript started unexpectedly: " + command.getLast());
			}
			return (MacMediaSource.Run) plan;
		}
	}
}
