package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.config.SkyLyricsConfig.CardCorner;
import dev.beli.skylyrics.config.SkyLyricsConfig.WorldLeave;

/**
 * The last gaps a mutation sweep found in the render maths: each exact number written out as a plain number, so a
 * changed edge is a failing test and not a quietly different game.
 *
 * <p>Two mutants of the sweep cannot be told apart from the real code, so nothing here tries: a held-item name lift
 * for a player who can't be hurt ({@code max(52, 46 + 2)} is 52 whatever the second number is) and a line exactly as wide
 * as its row ({@code <} for {@code <=} in the first check of {@code wrap}: the balanced cut then comes to the same one row).
 */
class RenderGapsTest {
	// ---- Record card

	@Test
	void theThreeLineStripIsThirtyOneTallAndTheOneLineStripThirteen() {
		assertEquals(31f, RecordCard.stripHeight(3));
		assertEquals(13f, RecordCard.stripHeight(2));
		assertEquals(13f, RecordCard.stripHeight(1));
		assertEquals(77f, RecordCard.height(true, 3));
	}

	@Test
	void threeLinesNeedTheCardsHeightPlusTwelveOfMarginAndNotOneLess() {
		assertEquals(3, RecordCard.lines(3, 89));
		assertEquals(1, RecordCard.lines(3, 88));
		assertEquals(1, RecordCard.lines(1, 1000));
	}

	@Test
	void aTopRightCardSitsSixFromTheRightEdgeAndUnderTheEffectIconsPlusTwo() {
		assertEquals(158f, RecordCard.corner(CardCorner.TOP_RIGHT, 320, 240)[0]);
		assertEquals(6f, RecordCard.corner(CardCorner.TOP_LEFT, 320, 240)[0]);
		assertEquals(27f, RecordCard.corner(CardCorner.TOP_RIGHT, 320, 240, 25)[1]);
		assertEquals(6f, RecordCard.corner(CardCorner.TOP_RIGHT, 320, 240, 0)[1]);
	}

	@Test
	void theMusicToastClearsOnlyTheTopLeftCardAndOnlyWhileItIsUp() {
		assertEquals(32f, RecordCard.musicClear(CardCorner.TOP_LEFT, 30));
		assertEquals(0f, RecordCard.musicClear(CardCorner.TOP_LEFT, 0));
		assertEquals(0f, RecordCard.musicClear(CardCorner.TOP_RIGHT, 30));
		assertEquals(0f, RecordCard.musicClear(CardCorner.BOTTOM_LEFT, 30));
	}

	@Test
	void theHotbarSideReachIsTheOffHandsOnItsSideAndTheIndicatorsOnTheOther() {
		assertEquals(120f, RecordCard.sideReach(true, true, false));
		assertEquals(120f, RecordCard.sideReach(false, false, true));
		assertEquals(115f, RecordCard.sideReach(false, true, true));
		assertEquals(91f, RecordCard.sideReach(false, true, false));
		assertEquals(115f, RecordCard.sideReach(true, false, true));
		assertEquals(91f, RecordCard.sideReach(true, false, false));
	}

	@Test
	void bossBarsPushATopCardDownOnlyWhereItsWidthReachesThem() {
		// 320 wide: the card (6 + 156 = 162) passes the bars' left end at 160 - 91 = 69, both top corners are reached
		assertTrue(RecordCard.bossClear(CardCorner.TOP_LEFT, 320, 240, 1) > 0);
		assertTrue(RecordCard.bossClear(CardCorner.TOP_RIGHT, 320, 240, 1) > 0);
		// 600 wide: they are far apart
		assertEquals(0f, RecordCard.bossClear(CardCorner.TOP_LEFT, 600, 240, 1));
		assertEquals(0f, RecordCard.bossClear(CardCorner.TOP_RIGHT, 600, 240, 1));
		assertEquals(0f, RecordCard.bossClear(CardCorner.BOTTOM_LEFT, 320, 240, 1));
	}

	@Test
	void aCardAboveTheBottomBarSitsThreeAboveItsTop() {
		float[] bar = {100, 200, 300, 230};
		// 46 tall at 190 reaches into the bar: its lower edge goes 3 above the bar's top
		assertEquals(151f, RecordCard.aboveBar(bar, 120, 190, 46));
		assertEquals(140f, RecordCard.aboveBar(bar, 120, 140, 46)); // ends well above the bar: clear
		assertEquals(151f, RecordCard.aboveBar(bar, 120, 151, 46)); // ends exactly 3 above it: stays
	}

	@Test
	void aCardBelowTheTopBarSitsThreeUnderItAndNeverAboveItsOwnPlace() {
		float[] bar = {0, 0, 400, 20};
		assertEquals(23f, RecordCard.belowTopBar(bar, 6, 6));
		assertEquals(40f, RecordCard.belowTopBar(bar, 6, 40));
		assertEquals(6f, RecordCard.belowTopBar(null, 6, 6));
		// A bar that ends exactly where the card begins, or begins exactly where it ends, is not in its way
		float[] beside = {162, 0, 400, 20};
		assertEquals(6f, RecordCard.belowTopBar(beside, 6, 6));
		float[] before = {0, 0, 6, 20};
		assertEquals(6f, RecordCard.belowTopBar(before, 6, 6));
	}

	@Test
	void aNarrowScreensBottomCardIsLiftedAboveTheHotbarAndAWideOnesIsNot() {
		// 320 wide: the left card reaches past the hotbar's left end, so it is lifted 52 up
		assertEquals(240 - 52 - 46f, RecordCard.corner(CardCorner.BOTTOM_LEFT, 320, 240)[1], 1e-4f);
		assertEquals(240 - 52 - 46f, RecordCard.corner(CardCorner.BOTTOM_RIGHT, 320, 240)[1], 1e-4f);
		// 600 wide: it sits 6 above the bottom edge
		assertEquals(240 - 6 - 46f, RecordCard.corner(CardCorner.BOTTOM_LEFT, 600, 240)[1], 1e-4f);
		assertEquals(240 - 6 - 46f, RecordCard.corner(CardCorner.BOTTOM_RIGHT, 600, 240)[1], 1e-4f);
	}

	@Test
	void aCardNeverLeavesTheTopOfTheScreenEvenOnAScreenShorterThanItself() {
		assertEquals(0f, RecordCard.corner(CardCorner.BOTTOM_LEFT, 600, 40)[1]);
		assertEquals(0f, RecordCard.corner(CardCorner.TOP_LEFT, 600, 40)[1]);
	}

	@Test
	void anActionBarMessageLiftsACardOnlyWhenItBothShowsAndIsOverTheText() {
		// 320 wide: the card is over the hotbar's side and over the message's 90 either side of the middle
		float plain = RecordCard.corner(CardCorner.BOTTOM_LEFT, 320, 240, 0, 46, true, false, 0, 52, null, false, null)[1];
		float message = RecordCard.corner(CardCorner.BOTTOM_LEFT, 320, 240, 0, 46, true, false, 0, 52, null, true, null)[1];
		assertEquals(240 - 52 - 46f, plain, 1e-4f);
		assertEquals(240 - 75 - 46f, message, 1e-4f);
		// A lift already higher than the message's is kept
		float high = RecordCard.corner(CardCorner.BOTTOM_LEFT, 320, 240, 0, 46, true, false, 0, 90, null, true, null)[1];
		assertEquals(240 - 90 - 46f, high, 1e-4f);
	}

	// ---- Now-playing bar

	@Test
	void aSongsSubTextJoinsWhatIsThereWithDotsAndLeavesOutWhatIsNot() {
		assertEquals("status", NowPlayingHud.subText("", "status", ""));
		assertEquals("Artist", NowPlayingHud.subText("Artist", "", ""));
		assertEquals("Artist  ·  status  ·  Demo", NowPlayingHud.subText("Artist", "status", "Demo"));
		assertEquals("status  ·  Demo", NowPlayingHud.subText("", "status", "Demo"));
		assertEquals("Demo", NowPlayingHud.subText("", "", "Demo"));
	}

	@Test
	void theArtistShowsWhenItFitsWholeOrWhenThirtyIsLeftToCutItIn() {
		assertTrue(NowPlayingHud.subFits(80, 100, 20)); // fits exactly, less than 30 left
		assertTrue(NowPlayingHud.subFits(50, 100, 80)); // does not fit, 50 is under 100 - 30
		assertFalse(NowPlayingHud.subFits(80, 100, 30));
		assertFalse(NowPlayingHud.subFits(70, 100, 40)); // 70 is not under 70
	}

	@Test
	void theRoomsAreWholeUnitsRoundedTheSafeWay() {
		assertEquals(10, NowPlayingHud.clipRoom(10.5f));
		assertEquals(11, NowPlayingHud.titleRoom(10.2f));
		assertEquals(10, NowPlayingHud.titleRoom(10f));
	}

	@Test
	void bossBarsPushTheTopBarDownByNineteenEachAndStopAtAThirdOfTheScreen() {
		assertEquals(5f, NowPlayingHud.topBelowBossBars(0, 240));
		assertEquals(21f, NowPlayingHud.topBelowBossBars(1, 240));
		assertEquals(40f, NowPlayingHud.topBelowBossBars(2, 240));
		// 240 / 3 = 80: bars at 12, 31, 50 and 69 are drawn, the fifth at 88 is not
		assertEquals(78f, NowPlayingHud.topBelowBossBars(10, 240));
	}

	@Test
	void pinnedDebugLinesHideABottomBarThatTheyReachAndATopBarOnlyWhenItWouldGoPastAThird() {
		float[][] lines = {{0, 0, 200, 97}};
		float[] bar = {10, 100, 150, 120};
		// At the bottom the bar is hidden when they reach it, at the top never for that
		assertFalse(NowPlayingHud.pinnedHides(true, bar, lines, 240));
		assertTrue(NowPlayingHud.pinnedHides(true, new float[] {10, 90, 150, 110}, lines, 240));
		assertFalse(NowPlayingHud.pinnedHides(false, new float[] {10, 100, 150, 120}, new float[][] {{0, 0, 200, 20}}, 240));
		// A bar whose top is exactly where the lines end plus the gap keeps its top, even far down the screen
		assertEquals(100f, NowPlayingHud.topBelowPinned(100, bar, lines, 240));
		assertFalse(NowPlayingHud.pinnedHides(false, bar, lines, 240));
		// One unit lower it would be pushed past a third of 240: gone
		assertTrue(Float.isNaN(NowPlayingHud.topBelowPinned(99, bar, lines, 240)));
	}

	// ---- Menu room

	@Test
	void theLowestMiddleButtonSetsTheTopWhateverOrderTheyComeIn() {
		int[][] lowFirst = {{113, 200, 150}, {113, 200, 100}};
		assertEquals(150, MenuRoom.of(427, 228, lowFirst).top());
		int[][] lowLast = {{113, 200, 100}, {113, 200, 150}};
		assertEquals(150, MenuRoom.of(427, 228, lowLast).top());
	}

	@Test
	void aButtonBesideTheColumnEndingExactlyAtTheTopIsNotLowerThanTheLyrics() {
		MenuRoom.Room same = MenuRoom.of(427, 228, new int[][] {{113, 200, 120}, {4, 20, 120}});
		assertEquals(427 - 16f, same.maxWidth());
		MenuRoom.Room lower = MenuRoom.of(427, 228, new int[][] {{113, 200, 120}, {4, 20, 121}});
		assertEquals(260f, lower.maxWidth());
	}

	@Test
	void aButtonJustTouchingTheColumnsEdgeIsNotInTheMiddle() {
		// centre 213, column 83..343: a button ending at 83 or starting at 343 is beside it
		MenuRoom.Room left = MenuRoom.of(427, 228, new int[][] {{13, 70, 200}});
		assertEquals(0, left.top());
		MenuRoom.Room right = MenuRoom.of(427, 228, new int[][] {{343, 50, 200}});
		assertEquals(0, right.top());
		assertEquals(200, MenuRoom.of(427, 228, new int[][] {{14, 70, 200}}).top());
		assertEquals(200, MenuRoom.of(427, 228, new int[][] {{342, 50, 200}}).top());
	}

	// ---- Top bar layout

	@Test
	void theBottomBarSitsFiftyUpWithoutHealthRowsAndAboveAnActionBarMessageAtSeventyFive() {
		assertEquals(50f, TopBarLayout.bottomUp(false, 0, false));
		assertEquals(64f, TopBarLayout.bottomUp(true, 0, false));
		assertEquals(75f, TopBarLayout.bottomUp(true, 0, true));
		assertEquals(75f, TopBarLayout.bottomUp(false, 0, true));
		assertEquals(104f, TopBarLayout.bottomUp(true, 100, true));
	}

	@Test
	void theHeartsReachGrowsByTheRowSpacingForEachRowOfTen() {
		assertEquals(39f, TopBarLayout.healthTopUp(20, 0, 0));
		assertEquals(49f, TopBarLayout.healthTopUp(40, 0, 0));
		assertEquals(39f, TopBarLayout.healthTopUp(2, 0, 0));
		assertEquals(120f, TopBarLayout.healthTopUp(2000, 0, 0));
	}

	@Test
	void theHeartRowsCloseUpByOneFromTheThirdRowOnTillThree() {
		assertEquals(11, TopBarLayout.rowSpacing(1));
		assertEquals(10, TopBarLayout.rowSpacing(2));
		assertEquals(9, TopBarLayout.rowSpacing(3));
		assertEquals(3, TopBarLayout.rowSpacing(9));
		assertEquals(3, TopBarLayout.rowSpacing(20));
	}

	@Test
	void aBarScaledAboutItsTopHangsDownByItsScaledHeight() {
		float[] box = TopBarLayout.topBarBox(320, 2, 270, 0, false, 0, false, 10);
		assertEquals(10f, box[1], 1e-4f);
		assertEquals(10f + 2 * 58 / 3f, box[3], 1e-4f);
	}

	@Test
	void aClipForAScaledBarIsTheBoxScaledAboutThePivot() {
		assertArrayEquals(new int[] {40, 30, 280, 70}, TopBarLayout.scaledClip(100, 50, 220, 70, 2f, 320, 70));
	}

	@Test
	void theEffectRowsAreClearedTwoBelowTheirEnd() {
		// Two good effects take 50 + 4 from the right edge of 320: a bar ending at 267 reaches them
		assertEquals(27f, TopBarLayout.effectsClear(320, 267, 2, 0, 25, 51));
		assertEquals(0f, TopBarLayout.effectsClear(320, 266, 2, 0, 25, 51));
		assertEquals(53f, TopBarLayout.effectsClear(320, 300, 2, 2, 25, 51));
	}

	@Test
	void theDemoTimersTextIsClearedOnlyByABarReachingPastItsLeftEnd() {
		// 50 wide text, 10 from the right edge of 320: it starts at 260
		assertEquals(0f, TopBarLayout.demoClear(true, 320, 50, 260));
		assertEquals(16f, TopBarLayout.demoClear(true, 320, 50, 261));
		assertEquals(0f, TopBarLayout.demoClear(false, 320, 50, 300));
	}

	@Test
	void theSidebarEndsAThirdOfItsEntriesBelowTheMiddle() {
		float[] box = TopBarLayout.sidebarBox(320, 240, 15, 100);
		assertArrayEquals(new float[] {215, 20, 319, 165}, box);
	}

	@Test
	void anOpenChatLiftsABottomCardToTwoAboveItsInputOnlyWhenItIsLower() {
		assertEquals(204f, TopBarLayout.aboveChatInput(true, 300, 20, 240));
		assertEquals(100f, TopBarLayout.aboveChatInput(true, 100, 20, 240));
		assertEquals(300f, TopBarLayout.aboveChatInput(false, 300, 20, 240));
	}

	// ---- World words

	@Test
	void aLetGoCardShrinksByFifteenPercentOverItsFade() {
		assertEquals(1f, WorldWords.leaveSize(0, 2), 1e-6f);
		assertEquals(0.925f, WorldWords.leaveSize(1, 2), 1e-6f);
		assertEquals(0.85f, WorldWords.leaveSize(5, 2), 1e-6f);
	}

	@Test
	void aBlownCardLiftsAQuarterOfTheRiseAndBlowsAsideBySquares() {
		assertEquals(0.075f, WorldWords.leaveUp(WorldLeave.BLOW, 1, 2), 1e-6f);
		assertEquals(0.6f, WorldWords.leaveUp(WorldLeave.FLOAT, 1, 2), 1e-6f);
		assertEquals(-0.6f, WorldWords.leaveUp(WorldLeave.SINK, 1, 2), 1e-6f);
		assertEquals(12f, WorldWords.blowAside(WorldLeave.BLOW, 1, 2), 1e-4f);
		assertEquals(0f, WorldWords.blowAside(WorldLeave.FLOAT, 1, 2));
		assertEquals(0f, WorldWords.blowAside(WorldLeave.SHRINK, 1, 2));
	}

	@Test
	void aCutCardFadesLinearlyFromSeenToGone() {
		assertEquals(1f, WorldWords.cutAlpha(0, 2), 1e-6f);
		assertEquals(0.75f, WorldWords.cutAlpha(0.5f, 2), 1e-6f);
		assertEquals(0f, WorldWords.cutAlpha(2, 2), 1e-6f);
		assertEquals(0f, WorldWords.cutAlpha(5, 2), 1e-6f);
	}

	@Test
	void aCardExactlyAsWideAsTheViewAllowsKeepsItsSizeToTheLastBit() {
		// 90 degrees at 5 blocks: 10 blocks wide at most
		assertEquals(0.81f, WorldWords.fitSize(0.81f, 10f, 5f, 90f));
		assertEquals(0.5f, WorldWords.fitSize(1f, 20f, 5f, 90f), 1e-6f);
		assertEquals(1f, WorldWords.fitSize(1f, 0f, 5f, 90f));
	}

	@Test
	void theCardsTravelWithYouAfterThreeFastFramesOrAtOnceWhenGliding() {
		assertTrue(WorldWords.travelling(false, 3));
		assertFalse(WorldWords.travelling(false, 2));
		assertTrue(WorldWords.travelling(true, 0));
	}

	@Test
	void aFrameAtExactlyThirtyBlocksASecondIsNotAFastOne() {
		// 0.5 s: 15 blocks is exactly the speed, 16 is over it
		assertEquals(0, WorldWords.fastRun(2, Vec3.ZERO, new Vec3(15, 0, 0), 0.5f));
		assertEquals(3, WorldWords.fastRun(2, Vec3.ZERO, new Vec3(16, 0, 0), 0.5f));
		assertEquals(0, WorldWords.fastRun(2, null, new Vec3(16, 0, 0), 0.5f));
	}

	@Test
	void aLineFlowsAcrossAScreenLessTwoDegreesOfMarginEachSide() {
		assertEquals(43f, WorldWords.sideView(1f), 1e-4f);
		assertTrue(Float.isInfinite(WorldWords.sideView(0f)));
	}

	@Test
	void aWordPastTheSideIsBroughtInSoItsFarEndIsExactlyAtTheLimit() {
		assertEquals(35f, WorldWords.inSide(50, 0, 5, 40), 1e-4f);
		assertEquals(-35f, WorldWords.inSide(-50, 0, 5, 40), 1e-4f);
		assertEquals(20f, WorldWords.inSide(20, 0, 5, 40), 1e-4f);
		assertEquals(0f, WorldWords.inSide(50, 0, 45, 40), 1e-4f);
	}

	// ---- Lyrics renderer

	private static final double DEG = Math.PI / 180;

	private static void near(double want, double got) {
		assertEquals(want, got, Math.max(1e-4, Math.abs(want) * 1e-4));
	}

	@Test
	void aWindowsViewIsTanOfHalfTheFovTimesItsWidthOverHeight() {
		near(Math.tan(35 * DEG) * 16 / 9, LyricsRenderer.tanHalfWide(70, 1920, 1080));
		near(Math.tan(35 * DEG) * 9 / 16, LyricsRenderer.tanHalfWide(70, 1080, 1920));
	}

	@Test
	void aRowIsNarrowedToWhatFitsEightyFivePercentOfTheScreenAndNotBelowSixty() {
		double tan = LyricsRenderer.tanHalfWide(70, 1920, 1080);
		float angle = LyricsRenderer.rowAngle(true, 1f);
		near(0.85 * 2 * tan * 10 / Math.tan(angle * DEG), LyricsRenderer.rowWidth(1000f, angle, tan));
		assertEquals(1000f, LyricsRenderer.rowWidth(1000f, angle, Double.NaN));
		assertEquals(60f, LyricsRenderer.rowWidth(1000f, 3.4f * 20, tan));
		assertEquals(100f, LyricsRenderer.rowWidth(100f, angle, tan));
	}

	@Test
	void anArcLinesRoomIsWhatIsLeftBesideItAndNeverNegative() {
		double tan = LyricsRenderer.tanHalfWide(70, 1920, 1080);
		double unit = 0.7 * Math.tan(LyricsRenderer.rowAngle(true, 1f) * DEG) / 10;
		near(0.85 * Math.tan(Math.atan(tan) - 6 * DEG) / unit, LyricsRenderer.arcRoom(true, 1f, tan));
		assertEquals(0f, LyricsRenderer.arcRoom(false, 1f, 0.05));
	}

	@Test
	void theHalfWidthOfAnArcLineKeepsSixDegreesOffTheSideAndTheStackedOnesAreHalfTheWrap() {
		double tan = LyricsRenderer.tanHalfWide(70, 1920, 1080);
		near(0.85 * Math.tan(Math.atan(tan) - 6 * DEG), LyricsRenderer.halfWide(true, 230f, 3.4f, tan));
		near(230 / 2.0 * Math.tan(3.4 * DEG) / 10, LyricsRenderer.halfWide(false, 230f, 3.4f, tan));
	}

	@Test
	void theLinesViewIsTheFovsHalfLessTheHeightAboveOrBelowTheCrosshairAtEitherSign() {
		double unit = Math.tan(LyricsRenderer.rowAngle(false, 1f) * DEG) / 10;
		near(2 * 0.85 * Math.tan(25 * DEG) / unit, LyricsRenderer.linesView(false, 1f, 70, -10));
		near(2 * 0.85 * Math.tan(25 * DEG) / unit, LyricsRenderer.linesView(false, 1f, 70, 10));
	}

	@Test
	void theTitleScreensLyricsAreKeptToTheHeightTheTallestStackAndTheWidth() {
		// A stack of 72 units in 36 of height: half a unit each
		assertEquals(0.5f, LyricsRenderer.menuScale(36, 5000, 1f, 72), 1e-6f);
		// Narrow room: 130 / 260
		assertEquals(0.5f, LyricsRenderer.menuScale(1000, 130, 1f, 36), 1e-6f);
		// Roomy: one and a half times the Size
		assertEquals(1.5f, LyricsRenderer.menuScale(1000, 5000, 1f, 36), 1e-6f);
	}

	@Test
	void anArcLineIsLostPastThirtyFiveDegreesSideways_OrTwentyFiveUp_AndEitherAloneIsEnough() {
		double tan = LyricsRenderer.tanHalfWide(70, 1920, 1080);
		assertTrue(LyricsRenderer.arcLost(50, 0, tan, 70));
		assertTrue(LyricsRenderer.arcLost(0, 30, tan, 70));
		assertFalse(LyricsRenderer.arcLost(0, 0, tan, 70));
		assertFalse(LyricsRenderer.arcLost(30, 20, tan, 70));
	}

	@Test
	void aNarrowViewCountsALineLostFourDegreesInsideItsEdge() {
		assertEquals(16f, LyricsRenderer.arcLostYaw(Math.tan(20 * DEG)), 1e-3f);
		assertEquals(35f, LyricsRenderer.arcLostYaw(Double.NaN));
		assertEquals(35f, LyricsRenderer.arcLostYaw(Math.tan(80 * DEG)), 1e-3f);
	}

	@Test
	void theFarthestCornerIsOnePointTwoTimesTheHalfWidthAndFiveRowsAwayFromTheMiddle() {
		double w = 1.2 * 0.5, h = 5 * Math.tan(3.4 * DEG);
		near(Math.sqrt(1 + w * w + h * h), LyricsRenderer.reach(0.5f, 3.4f));
	}

	@Test
	void theSkyDistanceIsHeldBackBySkysNearestLayerOverTheReach() {
		float held = LyricsRenderer.skyDistance(64, 2, 100f);
		assertEquals(SkyEffects.paintedNearest(2) / 100f, held, 1e-4f);
		assertTrue(held < 25.6f);
	}

	@Test
	void aLinesLayoutFollowingYourViewSitsHeightDegreesBelowTheHorizonInTheSky() {
		assertEquals(-20f, LyricsRenderer.followPitch(false, 10f, 20f));
	}

	@Test
	void aRomajiCentresAtTheFootOfItsBox() {
		assertEquals(115f, LyricsRenderer.romajiCentre(100, 40, 10), 1e-4f);
	}

	@Test
	void anArcLinesRomajiSitsBelowTheLowestGroupByHalfItsRows() {
		java.util.List<ArcLayout.Group> groups = java.util.List.of(
				new ArcLayout.Group(0, 1, 0, 0, 0, 1, new float[1]), new ArcLayout.Group(1, 2, 0, 30, 0, 1, new float[1]));
		// The lowest group's foot is 5 below its middle, then 2 of air, then half of two rows 10 x 0.55 tall
		assertEquals(35f + 2 + 5.5f, LyricsRenderer.arcRomajiCentre(groups, new float[] {20, 20}, 3f, 2), 1e-4f);
	}

	@Test
	void aTallStackScrollsFromARowsMiddleAndStopsAtHalfTheOverflow() {
		int[] starts = {0, 5, 10};
		// 30 tall in a view of exactly one row (10): half way through the middle row is the middle of the stack
		assertEquals(5f, LyricsRenderer.linesLean(starts, 15, 0.5f, 10, 10), 1e-4f);
		// At the end it goes no further than 10 (half of 30 - 10)
		assertEquals(10f, LyricsRenderer.linesLean(starts, 15, 1f, 10, 10), 1e-4f);
		assertEquals(-10f, LyricsRenderer.linesLean(starts, 15, 0f, 10, 10), 1e-4f);
		// Less than a row of room: no scroll
		assertEquals(0f, LyricsRenderer.linesLean(starts, 15, 0.5f, 10, 9.9f));
		// A view as tall as the stack: none either
		assertEquals(0f, LyricsRenderer.linesLean(starts, 15, 0.5f, 10, 30));
	}

	@Test
	void aLongLineIsCutInTheRowsItNeedsRoundedUpAndEachRowTakesWordsUpToTheAimNotPastIt() {
		// 320 wide in rows of 100: four rows, so an aim of 92 and no pair of words (100) fits it
		assertEquals(java.util.List.of("aaaa", "aaaaa", "aaaa", "aaaaa", "aaaa", "aaaaa"),
				LyricsRenderer.wrap(t -> 10.0 * t.length(), "aaaa aaaaa aaaa aaaaa aaaa aaaaa", 100f));
	}

	@Test
	void theAimIsTheEvenShareOfTheLineAndTwelveMoreSoARowIsNotTooTight() {
		// 290 wide in rows of 100: three rows, an aim of 108 held to 100: two words (90) to a row
		assertEquals(java.util.List.of("aaaa aaaa", "aaaa aaaa", "aaaa aaaa"),
				LyricsRenderer.wrap(t -> 10.0 * t.length(), "aaaa aaaa aaaa aaaa aaaa aaaa", 100f));
	}

	@Test
	void aRowExactlyAsWideAsTheAimIsKept() {
		assertEquals(java.util.List.of("aaaa aaaaa", "aa"), LyricsRenderer.wrap(String::length, "aaaa aaaaa aa", 10f));
	}

	@Test
	void aTwoLetterWordTooWideForARowIsCutBetweenItsLetters() {
		assertEquals(java.util.List.of("a", "b", "c", "d"), LyricsRenderer.wrap(t -> 10.0 * t.length(), "ab cd", 5f));
	}

	@Test
	void aPinnedDebugLineOverTheTopRightCardsColumnPushesItDownAndOneOverTheLeftOnesDoesNot() {
		float[][] lines = {{200, 0, 310, 50}};
		assertEquals(53f, RecordCard.pinnedClear(CardCorner.TOP_RIGHT, 320, lines));
		assertEquals(0f, RecordCard.pinnedClear(CardCorner.TOP_LEFT, 320, lines));
		assertEquals(0f, RecordCard.pinnedClear(CardCorner.BOTTOM_RIGHT, 320, lines));
	}
}
