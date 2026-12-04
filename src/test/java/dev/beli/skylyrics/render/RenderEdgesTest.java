package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The exact numbers the render maths turns on, written out as plain numbers (not through the constants they come from),
 * so a changed threshold is a failing test and not a quietly different game.
 */
class RenderEdgesTest {
	@Test
	void cavesHideTheLyricsAtSkyLightSixAndLessAndBringThemBackAtNine() {
		assertTrue(Visibility.underground(false, 6));
		assertFalse(Visibility.underground(false, 7));
		// Once hidden, light 8 is not yet enough, 9 is
		assertTrue(Visibility.underground(true, 8));
		assertFalse(Visibility.underground(true, 9));
	}

	@Test
	void aGlowRingKeepsItsFullCopiesFromStrengthPointFourAndItsOuterRingFromPointThree() {
		assertEquals(6, LyricsRenderer.glowCopies(1, 0.4f, false));
		assertEquals(4, LyricsRenderer.glowCopies(1, 0.39f, false));
		assertEquals(4, LyricsRenderer.glowCopies(2, 0.3f, false));
		assertEquals(0, LyricsRenderer.glowCopies(2, 0.29f, false));
	}

	@Test
	void aWindowWithNoSizeIsTakenForSixteenByNine() {
		double wide = LyricsRenderer.tanHalfWide(70, 1920, 1080);
		assertEquals(wide, LyricsRenderer.tanHalfWide(70, 0, 1080), 1e-9);
		assertEquals(wide, LyricsRenderer.tanHalfWide(70, 1920, 0), 1e-9);
		assertEquals(wide, LyricsRenderer.tanHalfWide(70, 0, 0), 1e-9);
	}

	@Test
	void aButtonWhoseBottomIsTheFooterLineIsLeftOut() {
		int[][] buttons = {{113, 200, 168}, {113, 200, 228}};
		assertEquals(168, MenuRoom.of(427, 228, buttons).top());
	}

	@Test
	void theCoverQueueKeepsTheNewestFortyEightWhileTheLoadersAreBusy(@TempDir java.nio.file.Path dir) throws Exception {
		CountDownLatch busy = new CountDownLatch(4), release = new CountDownLatch(1);
		AtomicInteger reads = new AtomicInteger();
		CoverCache cache = new CoverCache(dir, url -> {
			reads.incrementAndGet();
			busy.countDown();
			release.await(30, TimeUnit.SECONDS);
			return null;
		});
		try {
			for (int i = 0; i < 20; i++) {
				cache.get("https://example.invalid/" + i, 1L);
			}
			assertTrue(busy.await(30, TimeUnit.SECONDS), "all four loaders are busy");
			for (int i = 20; i < 200; i++) {
				cache.get("https://example.invalid/" + i, 1L);
			}
			Field f = CoverCache.class.getDeclaredField("waiting");
			f.setAccessible(true);
			assertEquals(48, ((LinkedBlockingDeque<?>) f.get(cache)).size());
		} finally {
			release.countDown();
			cache.close();
		}
	}

	@Test
	void theTitleScreenLyricsGrowWithSizeAndStartFromNothingWhenTheScreenComesBack() {
		float one = LyricsRenderer.menuScale(10000f, 100000f, 1f, 1f);
		assertEquals(2 * one, LyricsRenderer.menuScale(10000f, 100000f, 2f, 1f), 1e-4f);
		// A frame time that has gone backwards is a new visit too
		assertEquals(0f, LyricsRenderer.menuFade(0.5f, true, 0.1f, -1L));
		assertTrue(LyricsRenderer.menuFade(0.5f, true, 0.1f, 1_000_000L) > 0.5f);
	}

	@Test
	void aLineIsOverSixHundredMillisecondsAfterItsSlotEnds() {
		dev.beli.skylyrics.lyrics.Lyrics plain = dev.beli.skylyrics.lyrics.LrcParser.parsePlain("one two\nsix seven", 120_000);
		int last = plain.lines().size() - 1;
		long end = plain.lineEnd(last);
		assertFalse(LyricsRenderer.lineOver(plain, last, end + 200));
		assertFalse(LyricsRenderer.lineOver(plain, last, end + 600));
		assertTrue(LyricsRenderer.lineOver(plain, last, end + 601));
	}

	@Test
	void anArcLineAWholeTurnAroundIsNotLost() {
		double tan = LyricsRenderer.tanHalfWide(70, 1920, 1080);
		assertFalse(LyricsRenderer.arcLost(350f, 0f, tan, 70));
		assertFalse(LyricsRenderer.arcLost(-350f, 0f, tan, 70));
		assertTrue(LyricsRenderer.arcLost(180f, 0f, tan, 70));
	}

	@Test
	void theSkyDistanceStopsAtEightyPercentOfTheRenderDistanceAndTheFloatingOneAtSixteenBlocks() {
		assertEquals(64f, LyricsRenderer.skyDistance(1000f, 5, 0.001f), 1e-3f);
		assertEquals(16f, LyricsRenderer.floatingDistance(160f), 1e-4f);
		assertEquals(16f, LyricsRenderer.floatingDistance(1000f), 1e-4f);
		assertEquals(4f, LyricsRenderer.floatingDistance(0f), 1e-4f);
	}

	@Test
	void theStaleFadeLeavesAnIndexPastTheLastLineAlone() {
		dev.beli.skylyrics.lyrics.Lyrics song = new dev.beli.skylyrics.lyrics.Lyrics(List.of(
				new dev.beli.skylyrics.lyrics.LyricLine(1000, "one", ""), new dev.beli.skylyrics.lyrics.LyricLine(5000, "two", "")), true, false);
		assertEquals(1f, LyricsRenderer.staleFade(song, 2, 900_000));
		assertEquals(1f, LyricsRenderer.staleFade(song, -1, 900_000));
	}

	@Test
	void anEffectIconRowIsClearedOnlyWhenTheBarReachesPastItsEdge() {
		// Good effects x1 take 25 + 4 from the right edge of a 1000 wide screen
		assertEquals(0f, TopBarLayout.effectsClear(1000, 971, 1, 0, 30, 0));
		assertEquals(32f, TopBarLayout.effectsClear(1000, 972, 1, 0, 30, 0));
		assertEquals(0f, TopBarLayout.effectsClear(1000, 971, 0, 1, 0, 60));
		assertEquals(62f, TopBarLayout.effectsClear(1000, 972, 0, 1, 0, 60));
	}

	@Test
	void aCardThatOnlyTouchesABoxDoesNotOverlapIt() {
		float[] box = {0, 0, 10, 10};
		assertFalse(TopBarLayout.overlaps(box, 10, 0, 5, 5));
		assertFalse(TopBarLayout.overlaps(box, -5, 0, 5, 5));
		assertFalse(TopBarLayout.overlaps(box, 0, 10, 5, 5));
		assertFalse(TopBarLayout.overlaps(box, 0, -5, 5, 5));
		assertTrue(TopBarLayout.overlaps(box, 9, 9, 5, 5));
	}

	@Test
	void aCardMovesToTheEdgeOfTheRoomWhenItJustFits() {
		float[] box = {0, 20, 100, 40};
		// Above: the card's top lands exactly on minTop (20 - 3 gap - 10 high)
		assertEquals(7f, TopBarLayout.dodgeY(0, 15, 10, 10, 7, 500, box));
		// Below: the card's bottom lands exactly on maxBottom (40 + 3 gap + 10 high)
		assertEquals(43f, TopBarLayout.dodgeY(0, 15, 10, 10, 100, 53, box));
		assertTrue(Float.isNaN(TopBarLayout.dodgeY(0, 15, 10, 10, 100, 52.5f, box)));
	}

	@Test
	void aTallBlockThatIsExactlyTallDoesNotScroll() {
		List<ArcLayout.Group> two = List.of(new ArcLayout.Group(0, 1, 0, 0, 0, 1, new float[0]),
				new ArcLayout.Group(1, 2, 0, ArcLayout.TALL, 0, 1, new float[0]));
		assertEquals(0f, ArcLayout.focus(two, 0.5f));
		List<ArcLayout.Group> taller = List.of(two.get(0), new ArcLayout.Group(1, 2, 0, ArcLayout.TALL + 1, 0, 1, new float[0]));
		assertNotEquals(0f, ArcLayout.focus(taller, 0.5f));
	}

	@Test
	void aLineOfTwoWordsHasNoBigWord() {
		String text = "alpha bravo";
		assertEquals(2, WorldWords.chunks(text).size());
		assertEquals(-1, WorldWords.bigPiece(text, WorldWords.chunks(text), 0.5f));
	}

	@Test
	void theCardStripHasThreeLinesOnlyWhenTheScreenHoldsItWithItsMargins() {
		int fits = (int) Math.ceil(RecordCard.height(true, 3) + 2 * RecordCard.MARGIN);
		assertEquals(3, RecordCard.lines(3, fits));
		assertEquals(1, RecordCard.lines(3, fits - 1));
		assertEquals(1, RecordCard.lines(1, 100000));
	}

	@Test
	void aTopLeftCardClearsTheMusicToastByTwoMoreUnits() {
		assertEquals(32f, RecordCard.musicClear(dev.beli.skylyrics.config.SkyLyricsConfig.CardCorner.TOP_LEFT, 30));
		assertEquals(0f, RecordCard.musicClear(dev.beli.skylyrics.config.SkyLyricsConfig.CardCorner.TOP_LEFT, 0));
		assertEquals(0f, RecordCard.musicClear(dev.beli.skylyrics.config.SkyLyricsConfig.CardCorner.TOP_RIGHT, 30));
	}

	@Test
	void bothBottomCornersIgnoreTheBossBars() {
		assertEquals(0f, RecordCard.bossClear(dev.beli.skylyrics.config.SkyLyricsConfig.CardCorner.BOTTOM_LEFT, 200, 300, 2));
		assertEquals(0f, RecordCard.bossClear(dev.beli.skylyrics.config.SkyLyricsConfig.CardCorner.BOTTOM_RIGHT, 200, 300, 2));
		assertTrue(RecordCard.bossClear(dev.beli.skylyrics.config.SkyLyricsConfig.CardCorner.TOP_RIGHT, 200, 300, 2) > 0);
	}

	@Test
	void theBossBarsPushTheTopDownOnePitchOfNineteenEach() {
		// 150 high: bars may start above y 50 only (12, 31), so 5 bars show two
		assertEquals(12 + 19 + 5 + 4, NowPlayingHud.topBelowBossBars(5, 150));
		assertEquals(5f, NowPlayingHud.topBelowBossBars(0, 150));
	}

	@Test
	void aLineClockThatHasShownNothingStaysThatWayWhileHidden() {
		LineClock clock = new LineClock();
		clock.follow(3, 1_000_000_000L, 500_000_000L);
		assertEquals(LineClock.NONE, clock.last());
	}

	@Test
	void theCoverCornersAreCutOnBothSides() {
		assertEquals(0f, AlbumArt.cornerAlpha(0, 0, 32, 8f));
		assertEquals(0f, AlbumArt.cornerAlpha(31, 0, 32, 8f));
		assertEquals(0f, AlbumArt.cornerAlpha(0, 31, 32, 8f));
		assertEquals(0f, AlbumArt.cornerAlpha(31, 31, 32, 8f));
		assertEquals(1f, AlbumArt.cornerAlpha(16, 0, 32, 8f));
	}

	@Test
	void aHundredAndFiftyBlocksInASecondIsATeleport() {
		net.minecraft.world.phys.Vec3 from = new net.minecraft.world.phys.Vec3(0, 64, 0);
		assertTrue(WorldWords.teleported(from, new net.minecraft.world.phys.Vec3(150, 64, 0), 1f));
		assertFalse(WorldWords.teleported(from, new net.minecraft.world.phys.Vec3(90, 64, 0), 1f));
	}

	@Test
	void aFlowingLinesLiftLimitIsTheLowerOfTheScreenTopAndItsRowReach() {
		// Screen top 2 below the view (halfView 0: top = 0 - 0 + 2) vs 24 above the view: the lower one (larger pitch) wins
		assertEquals(2f, WorldWords.liftLimit(true, 0f, 0f));
		assertEquals(-24f, WorldWords.liftLimit(true, 0f, 90f));
		assertEquals(-88f, WorldWords.liftLimit(false, 0f, 90f));
	}

	@Test
	void aPingOfZeroIsFullBarsAndNoPingIsNone() {
		assertEquals(4, TopBarLayout.signalBars(0));
		assertEquals(0, TopBarLayout.signalBars(-1));
	}

	@Test
	void aClockThatIsOffTakesNoRoomInTheTopBar() {
		assertFalse(TopBarLayout.fit(1000f, 0f, 0f).clock());
		assertFalse(TopBarLayout.fit(1000f, 0f, 50f).clock());
		assertTrue(TopBarLayout.fit(1000f, 40f, 0f).clock());
	}

	@Test
	void theTitleScreenLyricsFadeInFromNothingOnlyAfterHalfASecondAway() {
		assertEquals(0f, LyricsRenderer.menuFade(1f, true, 0.1f, 600_000_000L));
		assertEquals(0f, LyricsRenderer.menuFade(1f, true, 0.1f, -1L));
		assertEquals(1f, LyricsRenderer.menuFade(1f, true, 0.1f, 500_000_000L));
	}

	@Test
	void theWordsAnimationStaggersWordsSeventyMillisecondsAndPacksLongLinesIntoAThirdOfASecond() {
		assertEquals(0.07f, LyricsRenderer.wordStagger(5), 1e-6f);
		assertEquals(0.035f, LyricsRenderer.wordStagger(20), 1e-6f);
		// 0.06 beat + two gaps of 0.07 + 0.25 fade
		assertEquals(0.45f, LyricsRenderer.wordsReveal(3), 1e-6f);
		assertEquals(0.06f + 0.035f * 19 + 0.25f, LyricsRenderer.wordsReveal(20), 1e-5f);
	}

	@Test
	void aQuickLineIsPacedToHaveItsWordsInFiftyMillisecondsBeforeTheNextLine() {
		// One second long, words need two: room is 0.95 s, so the clock runs 2 / 0.95 times as fast
		assertEquals(2f / 0.95f, LyricsRenderer.paced(1f, 2f, 1f), 1e-4f);
		// A line with room to spare runs at the normal speed
		assertEquals(1f, LyricsRenderer.paced(1f, 0.1f, 1f), 1e-6f);
		assertEquals(3f, LyricsRenderer.paced(3f, 5f, Float.POSITIVE_INFINITY), 1e-6f);
	}

	@Test
	void arcWordsWithoutTimingTakeSeventyMillisecondsEachAndThreeHundredToFade() {
		assertEquals(0.07f * 2 + 0.3f, LyricsRenderer.arcReveal(3), 1e-6f);
		assertEquals(0.1f, LyricsRenderer.arcUntimedShown(0.1f, 1), 1e-4f);
		assertEquals(0f, LyricsRenderer.arcUntimedShown(0.05f, 1), 1e-6f);
		assertEquals(1f, LyricsRenderer.arcUntimedShown(0.5f, 1), 1e-6f);
	}

	@Test
	void aLinesRomajiTakesRowsOfSixTenthsPlusAirAndNeverMoreThanItsFullRoom() {
		assertEquals(7.5f, LyricsRenderer.romajiExtra(1, 1f, 1f), 1e-5f);
		assertEquals(7.5f, LyricsRenderer.romajiExtra(1, 1f, 2f), 1e-5f);
		assertEquals(3.75f, LyricsRenderer.romajiExtra(1, 1f, 0.5f), 1e-5f);
		assertEquals(0f, LyricsRenderer.romajiExtra(1, 1f, 0f));
		assertEquals(0f, LyricsRenderer.romajiExtra(0, 1f, 1f));
	}

	@Test
	void theBarKeepsSingingEightSecondsPastTheLastLineAndNotForUnsyncedLyrics() {
		dev.beli.skylyrics.lyrics.Lyrics synced = new dev.beli.skylyrics.lyrics.Lyrics(
				List.of(new dev.beli.skylyrics.lyrics.LyricLine(1_000, "a"), new dev.beli.skylyrics.lyrics.LyricLine(5_000, "b")), true, false);
		assertTrue(NowPlayingHud.singing(synced, 13_000));
		assertFalse(NowPlayingHud.singing(synced, 13_001));
		assertFalse(NowPlayingHud.singing(synced, 999));
		dev.beli.skylyrics.lyrics.Lyrics plain = new dev.beli.skylyrics.lyrics.Lyrics(
				List.of(new dev.beli.skylyrics.lyrics.LyricLine(0, "a")), false, false);
		assertFalse(NowPlayingHud.singing(plain, 0));
		assertFalse(NowPlayingHud.singing(plain, 1_000));
	}

	@Test
	void hidingLyricsWhileTheSongMovesOnBacksTheLineClockUpSoTheyDoNotFlashOnReturn() {
		LineClock clock = new LineClock();
		long ms = 1_000_000L, settle = 450_000_000L;
		clock.frame(true, false, 0, 1_000 * ms, settle);
		clock.follow(1, 5_000 * ms, settle);
		assertEquals(5_000 * ms - settle, clock.changedAt());
		assertEquals(1, clock.last());
		assertEquals(0, clock.previous());
	}

	@Test
	void theCardGlidesTowardsItsPlaceAndOnlySnapsWhenWithinTwentiethOfAPoint() {
		assertEquals(5f, RecordCard.ease(Float.NaN, 5f, 0.016f));
		// 0.2 s of the spring leaves about 9% of the way to go: still gliding, not snapped
		float gliding = RecordCard.ease(0f, 1f, 0.2f);
		assertEquals(1f - (float) Math.exp(-2.4), gliding, 1e-4f);
		assertTrue(gliding < 1f);
		// 0.3 s leaves under 3%: the last bit is taken at once
		assertEquals(1f, RecordCard.ease(0f, 1f, 0.3f));
	}

	@Test
	void aCoverFadesInOverAQuarterSecondAndThenStaysAtFull() throws Exception {
		Class<?> type = Class.forName("dev.beli.skylyrics.render.CoverCache$Cover");
		java.lang.reflect.Constructor<?> make = type.getDeclaredConstructor(String.class);
		make.setAccessible(true);
		Object cover = make.newInstance("https://example.invalid/a");
		java.lang.reflect.Method shown = type.getDeclaredMethod("shown", long.class);
		shown.setAccessible(true);
		assertEquals(0.5f, (float) shown.invoke(cover, 125_000_000L), 1e-6f);
		assertEquals(1f, (float) shown.invoke(cover, 250_000_000L), 1e-6f);
		assertEquals(1f, (float) shown.invoke(cover, 10_000_000_000L), 1e-6f);
	}
}
