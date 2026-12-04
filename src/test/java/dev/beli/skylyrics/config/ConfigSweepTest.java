package dev.beli.skylyrics.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.beli.skylyrics.media.AsRead;
import dev.beli.skylyrics.media.Track;
import dev.beli.skylyrics.util.SafeFile;

/**
 * What a settings file from before this version keeps after the update: the settings that were added later follow the
 * ones they grew out of, a timing that can't be read costs only that song's timing (and the file is kept as .bad), and
 * the odd corners of reading a hand-edited file. Each assertion is a thing a player would see change.
 */
class ConfigSweepTest {
	@TempDir
	Path dir;

	private java.util.function.Consumer<Runnable> oldWriter;
	private java.util.function.Consumer<Runnable> oldMain;

	@BeforeEach
	void direct() {
		oldWriter = SkyLyricsConfig.writerExec;
		oldMain = SkyLyricsConfig.mainThread;
		SkyLyricsConfig.writerExec = Runnable::run;
		SkyLyricsConfig.mainThread = Runnable::run;
	}

	@AfterEach
	void restore() {
		SkyLyricsConfig.writerExec = oldWriter;
		SkyLyricsConfig.mainThread = oldMain;
	}

	private Path file() {
		return dir.resolve("skylyrics.json");
	}

	/** A config whose file was locked at start: it is there, unread, and saving waits. */
	private SkyLyricsConfig locked(String text) throws IOException {
		Files.writeString(file(), text);
		SkyLyricsConfig c = SkyLyricsConfig.load(file(), f -> {
			throw new IOException("locked");
		}, 1, 0);
		assertTrue(c.saveBlocked);
		return c;
	}

	private static Track song(String title, String artist) {
		return new Track(title, artist, "", 0, "", "spotify", "");
	}
	private static SkyLyricsConfig load(String json) {
		return SkyLyricsConfig.parse("{" + json + "}").config();
	}

	@Test
	void aFileWithoutTheSeparatePingSwitchFollowsTheFrameRateOne() {
		assertFalse(load("\"barStats\": false").barPing, "frame rate off, so signal bars off too");
		assertTrue(load("\"barStats\": true").barPing);
		assertFalse(load("\"barStats\": false, \"barClock\": true").barPing, "it follows the frame rate, not the clock");
		assertTrue(load("\"barStats\": false, \"barPing\": true").barPing, "its own switch, once there, wins");
		assertFalse(load("\"barStats\": true, \"barPing\": false").barPing);
	}

	@Test
	void aFileWithoutTheTourFlagCountsTheTourAsSeen() {
		assertTrue(load("\"glow\": 0.3").introSeen);
		assertFalse(load("\"introSeen\": false").introSeen, "a flag that is there is kept");
		assertTrue(load("\"introSeen\": true").introSeen);
	}

	@Test
	void theWorldFadeComesFromTheOldNameOnlyWhenTheFileHasNoNewOne() {
		assertEquals(4.5f, load("\"worldLinger\": 4.5").worldFade, 1e-6f, "picked by hand under the old name");
		assertEquals(new SkyLyricsConfig().worldFade, load("\"worldLinger\": 2.2").worldFade, 1e-6f, "the old default gives way");
		assertEquals(new SkyLyricsConfig().worldFade, load("\"glow\": 0.1").worldFade, 1e-6f);
		assertEquals(3f, load("\"worldFade\": 3, \"worldLinger\": 5").worldFade, 1e-6f, "the new name wins");
		assertEquals(1f, load("\"worldFade\": 1, \"worldLinger\": 2.2").worldFade, 1e-6f);
		assertEquals(5f, load("\"worldFade\": 5").worldFade, 1e-6f);
	}

	@Test
	void anOldFadeCloseToTheOldDefaultButNotItIsKept() {
		assertEquals(2.5f, load("\"worldLinger\": 2.5").worldFade, 1e-6f);
		assertEquals(2f, load("\"worldLinger\": 2.0").worldFade, 1e-6f);
		assertEquals(2.3f, load("\"worldLinger\": 2.3").worldFade, 1e-6f);
		assertEquals(3f, load("\"worldLinger\": 3").worldFade, 1e-6f);
	}

	@Test
	void aSongTimingThatIsNotAWholeNumberIsLostAloneAndTheFileIsKept() {
		for (String bad : new String[] {"1.5", "null", "\"slow\"", "1e10"}) {
			SkyLyricsConfig.Parsed p = SkyLyricsConfig.parse("{\"songOffsets\": {\"a - bad\": " + bad + ", \"a - fine\": 250}}");
			assertEquals(java.util.Map.of("a - fine", 250), p.config().songOffsets, bad);
			assertEquals(List.of("songOffsets"), p.badFields(), bad + ": kept as .bad");
			assertTrue(p.damaged(), bad);
		}
		assertTrue(SkyLyricsConfig.parse("{\"songOffsets\": {\"a - fine\": 250}}").badFields().isEmpty());
	}

	@Test
	void aSearchIsCutAtOneHundredLettersAndTheCutIsTrimmed() {
		String hundred = "a".repeat(100);
		assertEquals(List.of(hundred), SkyLyricsConfig.cleanSearches(List.of(hundred + "b")));
		assertEquals(List.of(hundred), SkyLyricsConfig.cleanSearches(List.of(hundred)));
		String spaced = "a".repeat(99) + " " + "b".repeat(10);
		assertEquals(List.of("a".repeat(99)), SkyLyricsConfig.cleanSearches(List.of(spaced)), "no space left at the cut");
	}

	@Test
	void theReasonTheFileWasResetNamesWhatWasLost() {
		assertTrue(SkyLyricsConfig.parse("{\"glow\": \"x\"}").describe().contains("glow"));
		assertTrue(SkyLyricsConfig.parse("[1]").describe().contains("isn't valid settings JSON"));
		assertFalse(SkyLyricsConfig.parse("{\"glow\": \"x\"}").describe().contains("valid settings JSON"));
	}

	@Test
	void aBlockCommentOpeningWithASlashStaysOneCommentBeforeATrailingComma() {
		SkyLyricsConfig.Parsed p = SkyLyricsConfig.parse("{\"glow\": 0.5, /*/ */ }");
		assertFalse(p.unreadable());
		assertEquals(0.5f, p.config().glow, 1e-6f);
	}

	@Test
	void aSettingsFileGoneBetweenTheCheckAndTheReadIsNoFirstRunDamage() throws Exception {
		Path file = dir.resolve("skylyrics.json");
		Files.writeString(file, "{}");
		SkyLyricsConfig c = SkyLyricsConfig.load(file, f -> {
			throw new NoSuchFileException(f.toString());
		}, 1, 0);
		assertEquals(SkyLyricsConfig.Updates.INSTALL, c.updates, "not a damaged start: nothing to protect");
		assertFalse(Files.exists(dir.resolve("skylyrics.json.bad")));
	}

	@Test
	void aSettingNestedExactlyAsDeepAsAllowedIsKeptAndOneDeeperIsLeftOut() throws Exception {
		for (int depth : new int[] {200, 201}) {
			Files.writeString(file(), "{\"fromLater\": " + "[".repeat(depth) + "]".repeat(depth) + "}");
			SkyLyricsConfig c = SkyLyricsConfig.load(file(), SafeFile::readText, 1, 0);
			c.syncOffsetMs = 300;
			c.save(file());
			JsonObject saved = JsonParser.parseString(Files.readString(file())).getAsJsonObject();
			assertEquals(depth == 200, saved.has("fromLater"), "nested " + depth + " deep");
			assertEquals(300, saved.get("syncOffsetMs").getAsInt());
		}
	}

	@Test
	void aLongSongKeyIsLeftAloneWhereTodaysNamesCouldHaveMadeIt() {
		int max = Track.MAX_TEXT;
		String third = "a - b - " + "c".repeat(max); // split at the second dash: both sides fit
		assertEquals(third, SkyLyricsConfig.cutLikeToday(third));
		String noDash = "x".repeat(max + 5);
		assertEquals(noDash, SkyLyricsConfig.cutLikeToday(noDash), "nothing to cut by");
		String over = "a - b - " + "c".repeat(max + 1);
		assertTrue(SkyLyricsConfig.cutLikeToday(over).length() < over.length(), "no split fits: cut");
	}

	@Test
	void savedTimingKeysAreCleanedAndAKeyThatCleansToNothingIsDropped() {
		SkyLyricsConfig c = load("\"songOffsets\": {\"\\u200e\": 100, \"Artist - Title\": 250}");
		assertEquals(List.of("artist - title"), List.copyOf(c.songOffsets.keySet()));
		assertEquals(250, c.songOffsets.get("artist - title"));
	}

	@Test
	void aSongsTimingIsHeldAtFiveSecondsEitherWayWhenSet() {
		SkyLyricsConfig c = new SkyLyricsConfig();
		Track t = song("Title", "Artist");
		c.setSongOffset(t, -5000);
		assertEquals(-5000, c.songOffset(t));
		c.setSongOffset(t, -9999);
		assertEquals(-5000, c.songOffset(t));
		c.setSongOffset(t, 5000);
		assertEquals(5000, c.songOffset(t));
		c.setSongOffset(t, 9999);
		assertEquals(5000, c.songOffset(t));
	}

	@Test
	void theFiveHundredAndFirstSongTimingPushesOutTheOldest() {
		SkyLyricsConfig c = new SkyLyricsConfig();
		for (int i = 0; i <= 500; i++) {
			c.setSongOffset(song("t" + i, "a"), 100);
		}
		assertEquals(500, c.songOffsets.size());
		assertEquals(0, c.songOffset(song("t0", "a")));
		assertEquals(100, c.songOffset(song("t1", "a")));
		assertEquals(100, c.songOffset(song("t500", "a")));
	}

	@Test
	void noSongHasATimingEvenIfItsKeyIsInTheFile() {
		SkyLyricsConfig c = new SkyLyricsConfig();
		c.songOffsets.put(SkyLyricsConfig.makeKey(Track.NONE), 7);
		assertEquals(0, c.songOffset(Track.NONE));
		assertEquals(0, c.offsetFor(Track.NONE));
	}

	@Test
	void whenAFileHoldsATimingUnderTodaysNameAndV080sNameTodaysWins() {
		String[] named = TitleCleaner080.clean("【MV】Nova Lane - Paper Moon", "Label Channel", "chrome");
		Track now = AsRead.windows("chrome.exe", "【MV】Nova Lane - Paper Moon", "Label Channel", "");
		String key080 = Config080.makeKey(named[0], named[1]);
		String today = SkyLyricsConfig.songKey(now);
		assertTrue(!key080.equals(today));
		JsonObject offsets = new JsonObject();
		offsets.addProperty(key080, 222);
		offsets.addProperty(today, 111);
		JsonObject json = new JsonObject();
		json.add("songOffsets", offsets);
		assertEquals(111, SkyLyricsConfig.parse(json.toString()).config().songOffset(now));
	}

	@Test
	void aNewTimingForASongV080NamedOtherwiseIsSavedUnderTodaysName() {
		Track now = AsRead.windows("chrome.exe", "【MV】Nova Lane - Paper Moon", "Label Channel", "");
		SkyLyricsConfig c = new SkyLyricsConfig();
		c.setSongOffset(now, 300);
		assertEquals(List.of(SkyLyricsConfig.songKey(now)), List.copyOf(c.songOffsets.keySet()));
		assertEquals(300, c.songOffset(now));
	}

	@Test
	void aSavedChangeReachesEverySpellingOfASongsTimingInTheFile() throws Exception {
		Files.writeString(file(), "{\"songOffsets\": {\"x - y\": 100, \"x - y\\u200f\": 100}}");
		SkyLyricsConfig c = SkyLyricsConfig.load(file(), SafeFile::readText, 1, 0);
		c.songOffsets.put("x - y", 300);
		c.save(file());
		JsonObject saved = JsonParser.parseString(Files.readString(file())).getAsJsonObject().getAsJsonObject("songOffsets");
		assertEquals(2, saved.size(), "v0.8.0 finds the timing only under the spelling it made");
		assertEquals(300, saved.get("x - y").getAsInt());
		assertEquals(300, saved.get("x - y\u200f").getAsInt());
	}

	@Test
	void aConfigThatNeverLoadedLeavesTheFilesOtherSettingsAlone() throws Exception {
		Files.writeString(file(), "{\"glow\": 0.8}");
		SkyLyricsConfig c = new SkyLyricsConfig();
		c.syncOffsetMs = 100;
		c.save(file());
		JsonObject saved = JsonParser.parseString(Files.readString(file())).getAsJsonObject();
		assertEquals(0.8f, saved.get("glow").getAsFloat(), 1e-6f);
		assertEquals(100, saved.get("syncOffsetMs").getAsInt());
	}

	@Test
	void aFileThatWasLockedAtStartAndIsGoneNowIsWrittenAndSavingIsOpen() throws Exception {
		SkyLyricsConfig c = locked("{\"glow\": 0.3}");
		Files.delete(file());
		c.reader = SafeFile::readText;
		c.glow = 0.4f;
		c.save(file());
		assertFalse(c.saveBlocked);
		assertEquals(0.4f, SkyLyricsConfig.parse(Files.readString(file())).config().glow, 1e-6f);
	}

	@Test
	void aFileThatWasLockedAndIsNotTextIsKeptAsBadAndSavingIsOpen() throws Exception {
		SkyLyricsConfig c = locked("{\"glow\": 0.3}");
		c.reader = f -> {
			throw new java.nio.charset.CharacterCodingException();
		};
		c.save(file());
		assertTrue(Files.exists(dir.resolve("skylyrics.json.bad")));
		assertFalse(c.saveBlocked);
	}

	@Test
	void aFileThatWasLockedAndReadsDamagedNowIsKeptAsBadAndNotWrittenOver() throws Exception {
		SkyLyricsConfig c = locked("{\"glow\": \"x\"}");
		c.reader = SafeFile::readText;
		c.save(file());
		assertTrue(Files.exists(dir.resolve("skylyrics.json.bad")));
		assertFalse(c.saveBlocked);
		assertEquals("{\"glow\": \"x\"}", Files.readString(file()), "the read-again save only loads the file");
	}

	@Test
	void aSaveHeldBackByALockedFileIsNotRetriedAtShutdownAsIfItFailed() throws Exception {
		SkyLyricsConfig c = locked("{\"glow\": 0.3}");
		c.saveLater(file());
		assertTrue(c.flush(1000));
	}

	@Test
	void aSaveThatWentThroughIsNotWrittenAgainAtShutdown() throws Exception {
		SkyLyricsConfig c = SkyLyricsConfig.load(file(), SafeFile::readText, 1, 0);
		c.glow = 0.5f;
		c.saveLater(file());
		assertTrue(Files.exists(file()));
		Files.delete(file());
		assertTrue(c.flush(1000));
		assertFalse(Files.exists(file()), "nothing to retry");
	}

	@Test
	void theRereadOnlyLoadsWhileTheConfigIsStillBlocked() throws Exception {
		Files.writeString(file(), "{\"glow\": 0.1}");
		SkyLyricsConfig open = new SkyLyricsConfig();
		open.reader = SafeFile::readText;
		open.glow = 0.9f;
		SkyLyricsConfig.rereadSoon(open, file(), new long[] {0}).join();
		assertEquals(0.9f, open.glow, 1e-6f, "settings the player changed since are not replaced");
		SkyLyricsConfig blocked = new SkyLyricsConfig();
		blocked.reader = SafeFile::readText;
		blocked.saveBlocked = true;
		SkyLyricsConfig.rereadSoon(blocked, file(), new long[] {0}).join();
		assertEquals(0.1f, blocked.glow, 1e-6f);
		assertFalse(blocked.saveBlocked);
	}

	@Test
	void aLockedFileIsReadAgainAfterTwoTenAndSixtySeconds() {
		assertEquals(List.of(2_000L, 10_000L, 60_000L), java.util.Arrays.stream(SkyLyricsConfig.REREAD_DELAYS_MS).boxed().toList());
	}
}
