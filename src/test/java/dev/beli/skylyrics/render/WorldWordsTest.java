package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import dev.beli.skylyrics.config.SkyLyricsConfig.WorldLeave;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class WorldWordsTest {
	private static List<String> pieces(String line) {
		int[] cps = line.codePoints().toArray();
		List<String> out = new ArrayList<>();
		for (int[] c : WorldWords.chunks(line)) {
			out.add(new String(cps, c[0], c[1] - c[0]));
		}
		return out;
	}

	@Test
	void shortWordsLeanOnTheNextOne() {
		assertEquals(List.of("NEON", "SKYLINE,", "CAN YOU", "HEAR", "IT"), pieces("NEON SKYLINE, CAN YOU HEAR IT"));
		assertEquals(List.of("UP WHERE", "THE CLOUDS", "ARE SLOWLY", "DRIFTING"),
				pieces("UP WHERE THE CLOUDS ARE SLOWLY DRIFTING"));
		assertEquals(List.of("SING", "IT BACK", "TO ME", "FROM", "WHERE", "YOU ARE"),
				pieces("SING IT BACK TO ME FROM WHERE YOU ARE"));
	}

	@Test
	void neverMoreThanTwoWords() {
		assertEquals(List.of("HOLD", "THE BEAT", "AND FOLLOW", "ME"), pieces("Hold the beat and follow me").stream()
				.map(s -> s.toUpperCase(java.util.Locale.ROOT)).toList());
		assertEquals(List.of("STARS"), pieces("  stars ").stream().map(s -> s.toUpperCase(java.util.Locale.ROOT)).toList());
		assertTrue(WorldWords.chunks("   ").isEmpty());
	}

	@Test
	void chineseAndJapaneseComeInSmallPieces() {
		assertEquals(List.of("夜空", "に光る", "星たち"), pieces("夜空に光る星たち"));
		assertEquals(List.of("星が", "光る、", "夜の空"), pieces("星が光る、 夜の空"), "punctuation stays with its word");
		assertEquals(List.of("「夜空」"), pieces("「夜空」"));
		assertEquals(List.of("ラーメン"), pieces("ラーメン"), "a long-vowel mark isn't a character of its own");
		assertEquals(List.of("Tokyoの夜"), pieces("Tokyoの夜"), "a Latin word inside stays whole");
		assertEquals(List.of("I", "夜空"), pieces("I 夜空"), "a short word doesn't lean on a Japanese piece");
		assertEquals(List.of("CAN YOU", "HEAR"), pieces("CAN YOU HEAR"), "spaced words are unchanged");
	}

	@Test
	void chunksPointAtTheirLetters() {
		List<int[]> c = WorldWords.chunks("GO HOME NOW");
		assertEquals(0, c.get(0)[0], "starts with the first letter");
		assertEquals(7, c.get(0)[1]);
		assertEquals(8, c.get(1)[0]);
	}

	@Test
	void sungCardsEaseOut() {
		assertEquals(1, WorldWords.goneAlpha(0));
		assertTrue(WorldWords.goneAlpha(WorldWords.FADE / 8) > 0.9f, "barely dims at first");
		assertEquals(0.5f, WorldWords.goneAlpha(WorldWords.FADE / 2), 1e-6);
		assertTrue(WorldWords.goneAlpha(WorldWords.FADE * 0.95f) < 0.01f, "slips away softly, no blink at the end");
		assertEquals(0, WorldWords.goneAlpha(WorldWords.FADE), 1e-6);
		assertEquals(0, WorldWords.goneAlpha(10), 1e-6);
		float last = 2;
		for (float s = 0; s <= WorldWords.FADE; s += 0.05f) {
			float a = WorldWords.goneAlpha(s);
			assertTrue(a <= last, "fades steadily");
			last = a;
		}
	}

	@Test
	void theSungWordsGlowMostAndLetGoWordsStopGlowing() {
		assertTrue(WorldWords.glowFor(true, -1) > WorldWords.glowFor(false, -1), "the words being sung shine brightest");
		assertEquals(WorldWords.glowFor(false, -1), WorldWords.glowFor(false, 0), 1e-6, "no jump when a lit card is let go");
		float last = 2;
		for (float s = 0; s <= WorldWords.GLOW_OUT; s += 0.05f) {
			float g = WorldWords.glowFor(false, s);
			assertTrue(g <= last, "goes out steadily");
			last = g;
		}
		assertEquals(0, WorldWords.glowFor(false, WorldWords.GLOW_OUT), 1e-6);
		assertTrue(WorldWords.GLOW_OUT < WorldWords.FADE, "the glow is gone well before the words");
	}

	@Test
	void lightEffectsKeepTheGlowOnlyOnTheWordsBeingSung() {
		assertEquals(WorldWords.glowFor(true, -1), WorldWords.glowFor(true, -1, -1, true), 1e-6, "the sung word glows as before");
		assertEquals(WorldWords.glowFor(false, -1), WorldWords.glowFor(false, -1, 0, true), 1e-6, "no jump when the next word comes");
		assertEquals(0, WorldWords.glowFor(false, -1, WorldWords.GLOW_OUT, true), 1e-6, "then it goes out");
		assertEquals(WorldWords.glowFor(false, -1), WorldWords.glowFor(false, -1, 5, false), 1e-6, "full effects keep the line lit");
		assertEquals(0, WorldWords.glowFor(false, WorldWords.GLOW_OUT, 0, true), 1e-6, "a let-go word stays dark");
	}

	@Test
	void floatUpSettingScalesHowFarWordsDrift() {
		assertEquals(0, WorldWords.riseAfter(0, 1), 1e-6, "a new word starts where it was put");
		assertEquals(2 * WorldWords.riseAfter(1, 1), WorldWords.riseAfter(1, 2), 1e-6, "twice the setting, twice as far");
		assertEquals(0, WorldWords.riseAfter(30, 0), 1e-6, "at 0 words stay still");
		assertEquals(WorldWords.riseAfter(30, 1), WorldWords.riseAfter(60, 1), 1e-6, "they stop rising after a while");
	}

	@Test
	void cardsSwayOnTheirOwnTime() {
		long born = 123_456_789_000L;
		float start = WorldWords.swayAngle(0, born);
		assertEquals(Math.sin(start), Math.sin(WorldWords.swayAngle(5.5f, born)), 1e-4, "one sway takes 5.5 seconds");
		assertNotEquals(start, WorldWords.swayAngle(0, born + (300L << 16)), 1e-3, "cards that came at different times aren't in step");
	}

	@Test
	void letGoCardsShrinkALittleAsTheyFade() {
		assertEquals(1, WorldWords.leaveSize(0, 2.2f), 1e-6, "full size when let go");
		assertEquals(0.85f, WorldWords.leaveSize(2.2f, 2.2f), 1e-6, "a bit smaller once faded");
		assertEquals(0.85f, WorldWords.leaveSize(9f, 2.2f), 1e-6, "and no smaller after that");
	}

	@Test
	void leavingStyleSetsWhereAFadingWordGoes() {
		assertEquals(0, WorldWords.leaveUp(WorldLeave.SHRINK, 2.2f, 2.2f), 1e-6, "shrink stays put");
		assertEquals(0, WorldWords.blowAside(WorldLeave.SHRINK, 2.2f, 2.2f), 1e-6);
		assertEquals(0, WorldWords.leaveUp(WorldLeave.FLOAT, 0, 2.2f), 1e-6, "starts where it was sung");
		assertEquals(WorldWords.LEAVE_RISE, WorldWords.leaveUp(WorldLeave.FLOAT, 9f, 2.2f), 1e-6, "floats up, then stops");
		assertEquals(-WorldWords.LEAVE_RISE, WorldWords.leaveUp(WorldLeave.SINK, 2.2f, 2.2f), 1e-6, "sinks down");
		float early = WorldWords.blowAside(WorldLeave.BLOW, 0.55f, 2.2f);
		float late = WorldWords.blowAside(WorldLeave.BLOW, 2.2f, 2.2f);
		assertTrue(early < late / 4 + 1e-4f, "the wind picks up speed");
		assertEquals(WorldWords.BLOW, late, 1e-4);
	}

	@Test
	void blownWordsDriftBackAlongTheirLine() {
		assertTrue(WorldWords.blownBack(WorldLeave.BLOW, 1f, 2.2f, false) < 0, "English line grows rightwards, so blow left");
		assertTrue(WorldWords.blownBack(WorldLeave.BLOW, 1f, 2.2f, true) > 0, "Hebrew line grows leftwards, so blow right");
		assertEquals(0, WorldWords.blownBack(WorldLeave.FLOAT, 1f, 2.2f, false), 1e-6, "only Blow drifts sideways");
	}

	@Test
	void lingerSettingStretchesTheFade() {
		assertEquals(0.5f, WorldWords.goneAlpha(2.5f, 5f), 1e-6);
		assertEquals(0, WorldWords.goneAlpha(5f, 5f), 1e-6);
		assertTrue(WorldWords.goneAlpha(1f, 5f) > WorldWords.goneAlpha(1f, 1f), "a longer linger fades slower");
	}

	/**
	 * Puts {@link ScreenLayer} back to no world frame drawn yet. The view a test captures is kept in statics: left behind
	 * (the 110 degree one below, say) it laid out and culled the words of whichever test ran next in this JVM, so the line
	 * tests here failed or passed by the order the tests happened to run in. So a test that captures a view of its own
	 * clears it when it is done, as the other World tests do, and every test here starts with none.
	 */
	@BeforeEach
	void noFrameCaptured() throws ReflectiveOperationException {
		forgetTheView();
	}

	private static void forgetTheView() throws ReflectiveOperationException {
		var captured = ScreenLayer.class.getDeclaredField("captured");
		captured.setAccessible(true);
		captured.setBoolean(null, false);
	}

	@Test
	void aBlownCardKeepsShowingWhileItsShiftCarriesItIntoView() throws Exception {
		float base = WorldWords.cullRadius(1, 0.06f, 0);
		float shifted = WorldWords.cullRadius(1, 0.06f, WorldWords.BLOW);
		assertEquals(base + WorldWords.BLOW * 0.06f, shifted, 1e-5);
		assertEquals(shifted, WorldWords.cullRadius(1, 0.06f, -WorldWords.BLOW), 1e-5, "either direction");
		// A card whose centre is just off the edge but whose blown word reaches in still shows
		ScreenLayer.capture(new Matrix4f(), new Matrix4f().perspective((float) Math.toRadians(70), 16 / 9f, 0.05f, 1000));
		try {
			Vec3 ahead = new Vec3(0, 0, -1);
			Vector3f edge = new Vector3f((float) Math.sin(Math.toRadians(65)) * 10, 0, (float) -Math.cos(Math.toRadians(65)) * 10);
			assertFalse(WorldWords.showing(edge, 1, 0.06f, ahead, 0));
			assertTrue(WorldWords.showing(edge, 1, 0.06f, ahead, WorldWords.BLOW));
		} finally {
			forgetTheView();
		}
	}

	@Test
	void onlyCardsThatCouldBeOnScreenAreDrawn() throws Exception {
		Vec3 ahead = new Vec3(0, 0, -1);
		// Off to the side at 65°: past the edge of a normal view, so skipped
		ScreenLayer.capture(new Matrix4f(), new Matrix4f().perspective((float) Math.toRadians(70), 16 / 9f, 0.05f, 1000));
		try {
			Vector3f side = new Vector3f((float) Math.sin(Math.toRadians(65)) * 10, 0, (float) -Math.cos(Math.toRadians(65)) * 10);
			assertFalse(WorldWords.showing(side, 1, 0.06f, ahead));
			assertTrue(WorldWords.showing(new Vector3f(2, 1, -10), 1, 0.06f, ahead), "one in the middle shows");
			// At 78° a wide card still reaches into a very wide view, so it isn't cut off at the edge
			ScreenLayer.capture(new Matrix4f(), new Matrix4f().perspective((float) Math.toRadians(110), 16 / 9f, 0.05f, 1000));
			Vector3f wide = new Vector3f((float) Math.sin(Math.toRadians(78)) * 10, 0, (float) -Math.cos(Math.toRadians(78)) * 10);
			assertTrue(WorldWords.showing(wide, 3, 0.06f, ahead));
			assertFalse(WorldWords.showing(new Vector3f(0, 0, 10), 3, 0.06f, ahead), "one behind you never shows");
		} finally {
			forgetTheView();
		}
	}

	@Test
	void fartherWordsGrowSoTheyReadTheSameSize() {
		// The Distance setting pushes a card out and makes it as much bigger, so it takes up the same bit of the view
		for (float away : new float[] {0.5f, 1.5f, 2f}) {
			assertEquals(WorldWords.halfAngle(40 * 0.06f, 10), WorldWords.halfAngle(40 * 0.06f * away, 10 * away), 1e-4);
		}
	}

	@Test
	void longWordsAreBiggerThanLittleOnes() {
		assertTrue(WorldWords.sizeFor(9, 0) > WorldWords.sizeFor(2, 1), "a long word beats a little one even with bad luck");
		assertEquals(WorldWords.sizeFor(1, 0.5f), WorldWords.sizeFor(3, 0.5f), 1e-6);
		assertTrue(WorldWords.sizeFor(20, 1) / WorldWords.sizeFor(1, 0) < 1.75f, "sizes stay close, so little words still read");
		assertEquals(WorldWords.sizeFor(9, 0.5f), WorldWords.sizeFor(20, 0.5f), 1e-6);
		for (int n = 1; n < 12; n++) {
			assertTrue(WorldWords.sizeFor(n + 1, 0.5f) >= WorldWords.sizeFor(n, 0.5f), "grows with the letters");
		}
	}

	@Test
	void oneLongerWordPerLineIsPickedToBeBig() {
		String line = "Neon lights over the city";
		List<int[]> pieces = WorldWords.chunks(line);
		for (float roll : new float[] {0, 0.3f, 0.6f, 0.999f}) {
			int big = WorldWords.bigPiece(line, pieces, roll);
			assertTrue(big >= 1 && big < pieces.size(), "never the first piece");
		}
		assertNotEquals(WorldWords.bigPiece(line, pieces, 0), WorldWords.bigPiece(line, pieces, 0.999f), "the roll picks which");
		assertEquals(-1, WorldWords.bigPiece("Hold on", WorldWords.chunks("Hold on"), 0.5f), "short lines stay even");
		assertEquals(-1, WorldWords.bigPiece("a b c d e", WorldWords.chunks("a b c d e"), 0.5f), "only words with a few letters");
	}

	/**
	 * The big word is one longer word, as the setting promises, never two little words travelling together ("in the"):
	 * a test game (26.1.2) showed "in the" as the big word of "Every word is written in the stars".
	 */
	@Test
	void theBigWordIsALongerWordNotTwoLittleOnes() {
		String line = "Every word is written in the stars";
		List<int[]> pieces = WorldWords.chunks(line);
		int[] cps = line.codePoints().toArray();
		for (float roll = 0; roll < 1; roll += 0.05f) {
			int big = WorldWords.bigPiece(line, pieces, roll);
			assertTrue(big >= 1, "the line has longer words, so one of them is big");
			String piece = new String(cps, pieces.get(big)[0], pieces.get(big)[1] - pieces.get(big)[0]);
			int longest = 0;
			for (String word : piece.split(" ")) {
				longest = Math.max(longest, word.length());
			}
			assertTrue(longest > WorldWords.SHORT_WORD, "roll " + roll + " made \"" + piece + "\" the big word");
		}
		assertEquals(-1, WorldWords.bigPiece("in the sea of red", WorldWords.chunks("in the sea of red"), 0.5f),
				"only little words: none is big");
	}

	/**
	 * Korean and Hindi lines keep their big word too: a Hangul block is a whole syllable, so a 2 or 3 block word is no
	 * little word, and a Hindi word's vowel signs are part of how long it is ("छोटी" is long on screen though it has only
	 * two letters). Hindi's little words ("के", "है") still never get it, nor Hebrew ones written with vowel points
	 * ("שֶׁל"), whose points take no room. (Made-up lines.)
	 */
	@Test
	void koreanAndHindiLinesStillGetABigWord() {
		for (String line : new String[] {"바람 속에 작은 배를 띄워 보내", "नदी के किनारे छोटी नाव चली"}) {
			List<int[]> pieces = WorldWords.chunks(line);
			for (float roll = 0; roll < 1; roll += 0.1f) {
				assertTrue(WorldWords.bigPiece(line, pieces, roll) >= 1, "roll " + roll + ": no big word in " + line);
			}
		}
		String little = "तू है ना यह सब";
		assertEquals(-1, WorldWords.bigPiece(little, WorldWords.chunks(little), 0.5f), "only little Hindi words: none is big");
		// Hebrew vowel points sit above and below the letters and add no width: pointed little words stay little
		String plain = "של הים אל ההר עד כל";
		String pointed = "שֶׁל הַיָּם אֶל הָהָר עַד כָּל";
		assertEquals(3, WorldWords.chunks(pointed).size(), "three pieces, so a big word could be picked");
		assertEquals(-1, WorldWords.bigPiece(plain, WorldWords.chunks(plain), 0.5f), "only little Hebrew words: none is big");
		for (float roll = 0; roll < 1; roll += 0.1f) {
			assertEquals(-1, WorldWords.bigPiece(pointed, WorldWords.chunks(pointed), roll),
					"roll " + roll + ": pointed little Hebrew words count their points as letters");
		}
	}

	/**
	 * Hebrew and Arabic write no short vowels, so a word of three letters ("ירח", "قمر") is a whole word there, not a
	 * little one: standing alone it may be the big word, as in 0.9.0. Two words travelling together never are unless one
	 * has four letters or more (so "אל ההר" stays out, like "in the"), nor is a lone word of two letters, nor a lone
	 * three-letter Latin word ("red"). (Made-up lines.)
	 */
	@Test
	void aHebrewOrArabicWordOfThreeLettersCanBeTheBigWord() {
		for (String line : new String[] {"שיר של ירח על הים", "نور من قمر في ليل", "שִׁיר שֶׁל יָרֵחַ עַל הַיָּם"}) {
			List<int[]> pieces = WorldWords.chunks(line);
			assertEquals(3, pieces.size(), "two pairs and a lone last word: " + line);
			for (float roll = 0; roll < 1; roll += 0.1f) {
				assertEquals(2, WorldWords.bigPiece(line, pieces, roll), "roll " + roll + ": the lone word, never a pair, in " + line);
			}
		}
		for (String line : new String[] {"שיר של ירח הים על", "نور من قمر ليل في"}) {
			assertEquals(-1, WorldWords.bigPiece(line, WorldWords.chunks(line), 0.5f), "a lone two-letter word stays little: " + line);
		}
	}

	/**
	 * One big word off really is off: no piece of the line gets the boost, whichever piece was picked, so each card is
	 * the size its letters give it. On, only the picked piece is {@link WorldWords#BIG} times its size. (Off, words still
	 * differ: longer ones are bigger, and scattered cards land 6.5 to 15 blocks away, which alone makes the same card
	 * look up to 2.3 times bigger near than far, more than the boost itself.)
	 */
	@Test
	void oneBigWordOffMakesNoWordBigger() {
		String line = "Every word is written in the stars";
		List<int[]> pieces = WorldWords.chunks(line);
		for (float roll = 0; roll < 1; roll += 0.1f) {
			int big = WorldWords.bigPiece(line, pieces, roll);
			for (int k = 0; k < pieces.size(); k++) {
				assertEquals(1f, WorldWords.boost(false, big, k), "off: piece " + k);
				assertEquals(k == big ? WorldWords.BIG : 1f, WorldWords.boost(true, big, k), "on: piece " + k);
			}
		}
		for (int k = 0; k < pieces.size(); k++) {
			assertEquals(1f, WorldWords.boost(true, -1, k), "a line with no big word stays even");
		}
		assertTrue(WorldWords.BIG >= 1.3f, "on, the big word is clearly bigger than its letters make it");
	}

	@Test
	void cardsCutShortVanishQuickly() {
		assertEquals(1, WorldWords.cutAlpha(0));
		assertTrue(WorldWords.cutAlpha(0.1f) < 1);
		assertEquals(0, WorldWords.cutAlpha(1), 1e-6);
	}

	@Test
	void newCardsPopThenSettle() {
		assertEquals(1 + WorldWords.POP, WorldWords.pop(0), 1e-6);
		assertEquals(1, WorldWords.pop(WorldWords.POP_TIME), 1e-6);
		assertEquals(1, WorldWords.pop(5), 1e-6);
		assertTrue(WorldWords.pop(WorldWords.POP_TIME / 2) < 1 + WorldWords.POP / 2, "settles fast, then eases in");
	}

	@Test
	void scatterSpotsAreSpreadOut() {
		float[][] s = WorldWords.slots();
		assertEquals(WorldWords.SLOTS, s.length);
		for (int i = 0; i < s.length; i++) {
			assertTrue(Math.abs(s[i][0]) <= 19 && Math.abs(s[i][1]) <= 11, "inside the oval");
			for (int j = i + 1; j < s.length; j++) {
				float dx = s[i][0] - s[j][0], dy = s[i][1] - s[j][1];
				assertTrue(dx * dx + dy * dy > 4 * 4, "spots " + i + " and " + j + " are apart");
			}
			if (i > 0) {
				float dx = s[i][0] - s[i - 1][0], dy = s[i][1] - s[i - 1][1];
				assertTrue(dx * dx + dy * dy > 8 * 8, "one spot to the next jumps across");
			}
		}
	}

	@Test
	void cardsReadTheRightWayRound() {
		for (float yaw = -180; yaw < 180; yaw += 15) {
			float rad = yaw * (float) Math.PI / 180;
			// Straight ahead of a camera looking along yaw, turned as spawned (towards that yaw, give or take 30 degrees)
			float x = -(float) Math.sin(rad) * 10, z = (float) Math.cos(rad) * 10;
			assertFalse(WorldWords.seenFromBehind(x, z, yaw), "card ahead at yaw " + yaw);
			assertFalse(WorldWords.seenFromBehind(x, z, yaw + 30), "turned card ahead at yaw " + yaw);
			// Walk past it and look back: now its back faces you
			assertTrue(WorldWords.seenFromBehind(-x, -z, yaw), "card behind at yaw " + yaw);
		}
	}

	@Test
	void shadowIsDarkerByDay() {
		assertTrue(WorldWords.shadowOpacity(1) > WorldWords.shadowOpacity(0));
		assertEquals(WorldWords.shadowOpacity(1), WorldWords.shadowOpacity(3), 1e-6f);
		assertTrue(WorldWords.shadowOpacity(1) <= 1);
	}

	@Test
	void wordsGatherWhereYouLookOrAtTheChosenDirection() {
		float[] follow = WorldWords.centre(Float.NaN, 37, -20, false);
		assertEquals(37, follow[0], 1e-6f);
		assertEquals(-20, follow[1], 1e-6f);
		// A fixed direction ignores where you look: same spot whichever way you turn
		float[] east = WorldWords.centre(-90, 37, -20, false);
		assertEquals(-90, east[0], 1e-6f);
		assertEquals(0, east[1], 1e-6f);
		assertEquals(east[0], WorldWords.centre(-90, 150, 60, false)[0], 1e-6f);
		// Flying with Elytra mode, new words come where you look even with a fixed direction, not off to the side
		float[] flying = WorldWords.centre(-90, 150, 30, true);
		assertEquals(150, flying[0], 1e-6f);
		assertEquals(30, flying[1], 1e-6f);
	}

	@Test
	void aLockedViewGathersWordsAtItsYawAndPitch() {
		float[] locked = WorldWords.centre(37, -25, 150, 60, false);
		assertEquals(37, locked[0], 1e-6f);
		assertEquals(-25, locked[1], 1e-6f);
		// Elytra mode still goes where you look
		assertEquals(150, WorldWords.centre(37, -25, 150, 60, true)[0], 1e-6f);
	}

	@Test
	void aNonFinitePositionCarriesNothing() {
		Vec3 last = new Vec3(10, 80, 10);
		assertEquals(Vec3.ZERO, WorldWords.carry(last, new Vec3(Double.NaN, 80, 10), true, 0.016f));
		assertEquals(Vec3.ZERO, WorldWords.carry(new Vec3(10, Double.NaN, 10), new Vec3(11, 80, 10), true, 0.016f));
	}

	@Test
	void aNonFinitePositionResetsTheFastRun() {
		Vec3 last = new Vec3(10, 80, 10);
		assertEquals(0, WorldWords.fastRun(2, last, new Vec3(Double.NaN, 80, 10), 0.016f));
		assertEquals(0, WorldWords.fastRun(2, new Vec3(10, Double.NaN, 10), new Vec3(11, 80, 10), 0.016f));
	}

	@Test
	void aFastRunOfFramesCountsAsFlyingButATeleportDoesNot() {
		Vec3 last = new Vec3(10, 80, 10);
		// 1 block in 16 ms is 62 blocks a second: counts; walking pace (0.1 block) resets
		assertEquals(1, WorldWords.fastRun(0, last, new Vec3(11, 80, 10), 0.016f));
		assertEquals(3, WorldWords.fastRun(2, last, new Vec3(11, 80, 10), 0.016f));
		assertEquals(0, WorldWords.fastRun(2, last, new Vec3(10.1, 80, 10), 0.016f));
		// A /tp (past 16 blocks), the first frame and a stalled clock never start or keep a run
		assertEquals(0, WorldWords.fastRun(2, last, new Vec3(500, 80, 10), 0.016f));
		assertEquals(0, WorldWords.fastRun(2, null, new Vec3(11, 80, 10), 0.016f));
		assertEquals(0, WorldWords.fastRun(2, last, new Vec3(11, 80, 10), 0f));
		// ...and carry still drops the cards on that teleport even if the run was long
		assertEquals(Vec3.ZERO, WorldWords.carry(last, new Vec3(500, 80, 10), true, 0.016f));
	}

	@Test
	void threeFastFramesMakeTheCardsTravelLikeGliding() {
		Vec3 last = new Vec3(10, 80, 10), step = new Vec3(11, 80, 10);
		int run = 0;
		for (int frame = 1; frame <= 4; frame++) {
			run = WorldWords.fastRun(run, last, step, 0.016f);
			assertEquals(frame >= 3, WorldWords.travelling(false, run), "frame " + frame);
		}
		assertEquals(true, WorldWords.travelling(true, 0));
		assertEquals(false, WorldWords.travelling(false, 2));
		// travelling carries the cards the whole step
		assertEquals(step.subtract(last), WorldWords.carry(last, step, WorldWords.travelling(false, run), 0.016f));
	}

	@Test
	void wordsFlyAlongOnlyWhileYouGlide() {
		Vec3 last = new Vec3(10, 80, 10), eye = new Vec3(12, 79, 10.5);
		Vec3 moved = WorldWords.carry(last, eye, true, 0.016f);
		assertEquals(2, moved.x, 1e-9);
		assertEquals(-1, moved.y, 1e-9);
		assertEquals(0.5, moved.z, 1e-9);
		// Walking, the first frame, and a teleport leave the words where they are
		assertEquals(Vec3.ZERO, WorldWords.carry(last, eye, false, 0.016f));
		assertEquals(Vec3.ZERO, WorldWords.carry(null, eye, true, 0.016f));
		assertEquals(Vec3.ZERO, WorldWords.carry(last, new Vec3(500, 80, 10), true, 0.016f));
		// A lag spike mid-flight still carries them, however far a boosted flight went meanwhile
		Vec3 boosted = new Vec3(10 + 30, 80, 10);
		assertEquals(30, WorldWords.carry(last, boosted, true, 0.5f).x, 1e-9);
		assertEquals(Vec3.ZERO, WorldWords.carry(last, boosted, true, 0.05f));
		assertEquals(Vec3.ZERO, WorldWords.carry(last, new Vec3(500, 80, 10), true, 5f));
	}

	@Test
	void steeringTurnsTheWordsWithYou() {
		// A word 10 blocks ahead stays 10 blocks ahead of a quarter turn
		Vec3 turned = WorldWords.swing(new Vec3(0, 0, 10), 90, 0);
		assertEquals(-10, turned.x, 1e-3);
		assertEquals(0, turned.y, 1e-3);
		assertEquals(0, turned.z, 1e-3);
		// Looking down brings it down with you, but never over the top
		Vec3 lower = WorldWords.swing(new Vec3(0, 0, 10), 0, 30);
		assertEquals(-5, lower.y, 1e-3);
		assertEquals(10, lower.length(), 1e-3);
		assertTrue(WorldWords.swing(new Vec3(0, 0, 10), 0, -200).y < 10);
		// The rest of a flowing line turns too
		WorldWords.Sentence line = new WorldWords.Sentence(-10, 5, 10, 0);
		line.swing(20, 3);
		assertEquals(10, line.left, 1e-6f);
		assertEquals(8, line.top, 1e-6f);
	}

	@Test
	void heldBackTiltIsDroppedWhenTheCardsAreNotCarried() {
		Vec3 start = WorldWords.direction(0, 75).scale(10);
		float clip = WorldWords.clipAfter(start, 0, 20);
		assertEquals(15, clip, 0.05);
		// Carried frames keep it; a frame that doesn't carry them (not gliding, or a teleport) drops it
		assertEquals(clip, WorldWords.clipKept(clip, new Vec3(0, 1, 0)), 0f);
		float kept = WorldWords.clipKept(clip, Vec3.ZERO);
		assertEquals(0f, kept, 0f);
		// You moved down meanwhile, so the card sits at 40 degrees; a turn-only frame must not lift it
		Vec3 lower = WorldWords.direction(0, 40).scale(10);
		Vec3 turned = WorldWords.swing(lower, 5, 0, kept);
		assertEquals(lower.y, turned.y, 0.01);
		assertEquals(0, WorldWords.clipAfter(lower, kept, 0), 0.01);
	}

	@Test
	void tiltClippedAtTheLimitIsGivenBack() {
		// A steep dive and back up: the line ends where it began, not higher
		WorldWords.Sentence line = new WorldWords.Sentence(-10, 75, 10, 0);
		line.swing(0, 20);
		assertEquals(80, line.top, 1e-6f);
		line.swing(0, -20);
		assertEquals(75, line.top, 1e-4f);
		// The same for a word
		Vec3 start = WorldWords.direction(0, 75).scale(10);
		Vec3 down = WorldWords.swing(start, 0, 20, 0);
		float clip = WorldWords.clipAfter(start, 0, 20);
		assertEquals(15, clip, 0.05);
		Vec3 back = WorldWords.swing(down, 0, -20, clip);
		assertEquals(start.y, back.y, 0.05);
		assertEquals(0, WorldWords.clipAfter(down, clip, -20), 0.05);
		// However far the view went, nothing is drawn past 85 degrees
		assertEquals(80, WorldWords.shownPitch(75, 0, 170), 1e-6f);
		assertEquals(-80, WorldWords.shownPitch(-75, 0, -170), 1e-6f);
	}

	@Test
	void aFlowingLineReadsLeftToRight() {
		WorldWords.Sentence line = new WorldWords.Sentence(-10, 5, 10, 0);
		float[] first = line.place(3, 1, 0, 0), second = line.place(2, 0.5f, 0, 0);
		// A few degrees down the sky a piece spans a hair more yaw (1 / cos pitch), hence the 0.05
		assertEquals(-10 + WorldWords.Sentence.GAP + 3, first[0], 0.05);
		assertEquals(first[0] + 3 + WorldWords.Sentence.GAP * 0.5f + 2, second[0], 0.05);
		// A big word and a small one sit on the same line
		assertEquals(5, first[1] + 1, 1e-4);
		assertEquals(5, second[1] + 0.5f, 1e-4);
	}

	@Test
	void aNewWordLandsBrightThenSettlesIntoItsColour() {
		assertEquals(WorldWords.FLASH, WorldWords.flash(0), 1e-6);
		assertTrue(WorldWords.flash(WorldWords.FLASH_TIME / 2) < WorldWords.FLASH / 2);
		assertEquals(0, WorldWords.flash(WorldWords.FLASH_TIME), 1e-6);
		assertEquals(0, WorldWords.flash(10), 1e-6);
	}

	@Test
	void aFlowingWordGlidesIntoItsPlaceAndStops() {
		assertEquals(WorldWords.SLIDE, WorldWords.slideIn(0), 1e-5);
		assertTrue(WorldWords.slideIn(WorldWords.SLIDE_TIME / 2) < WorldWords.SLIDE / 2, "most of the way there by half time");
		assertTrue(WorldWords.slideIn(WorldWords.SLIDE_TIME / 2) > 0);
		assertEquals(0, WorldWords.slideIn(WorldWords.SLIDE_TIME), 1e-6);
		assertEquals(0, WorldWords.slideIn(5), 1e-6);
	}

	@Test
	void aSlopedLineRisesToTheRightRowAfterRow() {
		WorldWords.Sentence line = new WorldWords.Sentence(0, 0, 10, 0, 5);
		float[] first = line.place(2, 1, 0, 0), second = line.place(2, 1, 0, 0);
		assertTrue(second[1] < first[1]);
		assertEquals((second[0] - first[0]) * Math.tan(Math.toRadians(5)), first[1] - second[1], 1e-4);
		float[] last = second;
		while (last[0] > first[0]) {
			last = line.place(2, 1, 0, 0);
		}
		// The next row starts from the left again, at least a row lower (mostly upright words on a slope need a
		// little more room than the row's height), on a line just as steep as the first
		assertTrue(last[1] >= 2 + WorldWords.Sentence.ROW_GAP - 1 - last[0] * Math.tan(Math.toRadians(5)) - 1e-4);
		float[] next = line.place(2, 1, 0, 0);
		assertEquals((next[0] - last[0]) * Math.tan(Math.toRadians(5)), last[1] - next[1], 1e-4);
	}

	@Test
	void aRightToLeftLineIsWrittenFromTheRight() {
		assertTrue(WorldWords.rightToLeft("\u05e9\u05dc\u05d5\u05dd \u05e2\u05d5\u05dc\u05dd"));
		assertTrue(WorldWords.rightToLeft("\u05e9\u05dc\u05d5\u05dd OK"));
		assertFalse(WorldWords.rightToLeft("Neon skyline"));
		assertFalse(WorldWords.rightToLeft("OK \u05e9\u05dc\u05d5\u05dd"));
		WorldWords.Sentence ltr = new WorldWords.Sentence(-10, 5, 10, 0, 0, false), rtl = new WorldWords.Sentence(-10, 5, 10, 0, 0, true);
		float[] a = ltr.place(3, 1, 0, 0), b = rtl.place(3, 1, 0, 0);
		// Mirrored across the row: the first word at its right end, the next one left of it
		assertEquals(-10 + WorldWords.Sentence.WIDTH / 2 - a[0], b[0] - (-10 + WorldWords.Sentence.WIDTH / 2), 1e-4);
		assertEquals(a[1], b[1], 1e-4);
		assertTrue(rtl.place(2, 1, 0, 0)[0] < b[0]);
		// A full row carries on below, again from the right
		float[] last = b;
		while (last[1] == b[1]) {
			last = rtl.place(5, 1, 0, 0);
		}
		assertEquals(-10 + WorldWords.Sentence.WIDTH - 5, last[0], 0.1);
	}

	@Test
	void overlappingWordsArePushedTheShortWay() {
		float[] a = {0, 0, 4, 1};
		assertArrayEquals(new float[] {0, 0}, WorldWords.push(a, new float[] {10, 0, 4, 1}));
		// Apart again later still reads zero, however the earlier answer was used, and a push that moves is its own array
		float[] apart = WorldWords.push(a, new float[] {10, 0, 4, 1});
		assertEquals(0f, apart[0]);
		assertEquals(0f, apart[1]);
		float[] moved = WorldWords.push(a, new float[] {1, -0.5f, 4, 1});
		assertNotSame(apart, moved);
		// A push that moves is the caller's to change (separate does): writing to it must not leak into later answers,
		// neither the next moving push nor the zero for words that are apart
		float[] expected = moved.clone();
		moved[0] = 99;
		moved[1] = 99;
		float[] again = WorldWords.push(a, new float[] {1, -0.5f, 4, 1});
		assertNotSame(moved, again);
		assertArrayEquals(expected, again);
		assertArrayEquals(new float[] {0, 0}, WorldWords.push(a, new float[] {10, 0, 4, 1}));
		// Wide words side by side on one row: stepping down a row is shorter than going round
		float[] down = WorldWords.push(a, new float[] {1, -0.5f, 4, 1});
		assertEquals(0, down[0]);
		assertEquals(-(1.5f + WorldWords.SLIDE_ROOM), down[1], 1e-4f);
		// Tall thin words: sideways is shorter
		float[] side = WorldWords.push(new float[] {0, 0, 1, 4}, new float[] {-1.5f, 0, 1, 4});
		assertEquals(-(0.5f + WorldWords.SLIDE_ROOM), side[0], 1e-4f);
		assertEquals(0, side[1]);
		// Across the 180 degree seam
		float[] seam = WorldWords.push(new float[] {179, 0, 1, 4}, new float[] {-179.5f, 0, 1, 4});
		assertTrue(seam[0] > 0);
	}

	@Test
	void aLineStartsOverOnlyWhenYouTurnAway() {
		WorldWords.Sentence line = new WorldWords.Sentence(-13, 0, 10, 0);
		assertFalse(line.lost(0, 0));
		assertFalse(line.lost(25, 5));
		assertFalse(line.lost(-30, -10));
		assertTrue(line.lost(180, 0));
		assertTrue(line.lost(90, 0));
		assertTrue(line.lost(0, 60));
		// Wraps around: a line behind the seam is still in front of you
		WorldWords.Sentence seam = new WorldWords.Sentence(170, 0, 10, 0);
		assertFalse(seam.lost(-175, 0));
	}

	@Test
	void wordsOverTheMiddleOfTheViewGoSeeThrough() {
		Vector3f ahead = WorldWords.direction(20, 0).scale(10).toVector3f();
		Vector3f aside = WorldWords.direction(70, 0).scale(10).toVector3f();
		assertTrue(WorldWords.middleFade(ahead, 1, 0.5f, 20, 0) < 0.2f);
		assertEquals(1, WorldWords.middleFade(aside, 1, 0.5f, 20, 0), 1e-4f);
		// A long word reaching over the crosshair counts, even with its middle off to one side
		Vector3f longer = WorldWords.direction(32, 0).scale(10).toVector3f();
		assertTrue(WorldWords.middleFade(longer, 3, 0.5f, 20, 0) < 0.2f);
		assertTrue(WorldWords.middleFade(longer, 0.2f, 0.5f, 20, 0) > 0.5f);
	}

	@Test
	void aBentRowArchesAndItsWordsLeanAlongIt() {
		WorldWords.Sentence line = new WorldWords.Sentence(0, 0, 10, 0, 0, false, 2);
		// One full row: words go right until the next one starts a new row
		List<float[]> row = new ArrayList<>();
		for (float[] at = line.place(2, 1, 0, 0); row.isEmpty() || at[0] > row.get(row.size() - 1)[0]; at = line.place(2, 1, 0, 0)) {
			row.add(at);
		}
		assertTrue(row.size() >= 3);
		float[] first = row.get(0), middle = row.get(row.size() / 2), last = row.get(row.size() - 1);
		// Bigger pitch is lower: the middle sits above both ends, the start leans up, the end leans down
		assertTrue(middle[1] < first[1] && middle[1] < last[1]);
		assertTrue(first[2] > 0 && last[2] < 0);
		assertTrue(Math.abs(middle[2]) < first[2]);
		// A straight line leans by just a share of its slope, so its words stay mostly upright
		assertEquals(3 * WorldWords.Sentence.LINE_LEAN, new WorldWords.Sentence(0, 0, 10, 0, 3).place(2, 1, 0, 0)[2], 1e-3f);
	}

	@Test
	void aWordInACrowdedSkyStaysNearItsLine() {
		WorldWords.Sentence line = new WorldWords.Sentence(0, 0, 10, 0);
		float[] first = WorldWords.placeClear(line, 5, 1, 0, 0, List.of());
		// Everything round the line is taken: the next word keeps the spot it would have had, not rows further down
		WorldWords.Sentence copy = new WorldWords.Sentence(0, 0, 10, 0);
		copy.place(5, 1, 0, 0);
		float[] natural = copy.place(5, 1, 0, 0);
		float[] crowded = WorldWords.placeClear(line, 5, 1, 0, 0, List.<float[]>of(new float[] {0, 0, 90, 60}));
		assertEquals(natural[0], crowded[0], 1e-4f);
		assertEquals(natural[1], crowded[1], 1e-4f);
		assertEquals(copy.rows, line.rows);
		// With an old word on its spot, it carries on along the row past it
		float[] blocked = copy.place(5, 1, 0, 0), past = copy.place(5, 1, 0, 0);
		float[] moved = WorldWords.placeClear(line, 5, 1, 0, 0, List.<float[]>of(new float[] {blocked[0], blocked[1], 5, 1}));
		assertEquals(past[0], moved[0], 1e-4f);
		assertEquals(past[1], moved[1], 1e-4f);
		assertTrue(moved[1] > first[1]);
		// With no clear spot anywhere it could go, it takes the one least in the way, not the first it tried
		WorldWords.Sentence a = new WorldWords.Sentence(0, 0, 10, 0), b = new WorldWords.Sentence(0, 0, 10, 0);
		float[] mine = b.place(5, 1, 0, 0), next = b.place(5, 1, 0, 0);
		List<float[]> busy = List.of(new float[] {mine[0], mine[1], 5, 1}, new float[] {next[0], next[1] + 1.5f, 5, 1});
		for (int t = 0; t < 4; t++) {
			float[] more = b.place(5, 1, 0, 0);
			busy = new ArrayList<>(busy);
			busy.add(new float[] {more[0], more[1], 5, 1});
		}
		float[] least = WorldWords.placeClear(a, 5, 1, 0, 0, busy);
		assertEquals(next[0], least[0], 1e-4f);
		assertEquals(next[1], least[1], 1e-4f);
	}

	@Test
	void aWordComesInFrontOfWhateverIsInTheWay() {
		// Open sky: it stays where it was meant to be
		assertEquals(20, WorldWords.clearReach(3, 20, 0.5f, d -> false), 1e-4f);
		// A tree 10 blocks out, with clear sky behind it: the word comes in front of the tree, not behind it
		assertEquals(9.5f, WorldWords.clearReach(3, 20, 0.5f, d -> d >= 10 && d <= 12), 1e-4f);
		// Blocked straight away: it stays at the closest spot and is lifted out from there
		assertEquals(3, WorldWords.clearReach(3, 20, 0.5f, d -> true), 1e-4f);
		// Meant to be closer than the closest spot
		assertEquals(3, WorldWords.clearReach(3, 2, 0.5f, d -> false), 1e-4f);
	}

	@Test
	void droppingAndZoomingWordsOvershootThenSettle() {
		assertEquals(WorldWords.DROP, WorldWords.dropIn(0), 1e-4f);
		assertEquals(0, WorldWords.dropIn(WorldWords.DROP_TIME), 1e-4f);
		assertEquals(0, WorldWords.dropIn(5), 1e-4f);
		assertEquals(WorldWords.ZOOM_FROM, WorldWords.zoomIn(0), 1e-4f);
		assertEquals(1, WorldWords.zoomIn(WorldWords.ZOOM_TIME), 1e-4f);
		float lowest = 1, biggest = 0;
		for (float t = 0; t < 1; t += 0.01f) {
			lowest = Math.min(lowest, WorldWords.dropIn(t));
			biggest = Math.max(biggest, WorldWords.zoomIn(t));
		}
		// A dropped word dips just below its place and a zooming one grows just past its size, a little, not a lot
		assertTrue(lowest < 0 && lowest > -WorldWords.DROP / 4);
		assertTrue(biggest > 1 && biggest < 1.15f);
	}

	@Test
	void aClimbingLineStartsLowEnoughToStayOnScreen() {
		float row = 4;
		for (float slope : new float[] {-10, 0, 10}) {
			for (float bend : new float[] {-4, 0, 4}) {
				float top = WorldWords.belowTop(-15, 34, slope, bend, row, 0);
				WorldWords.Sentence line = new WorldWords.Sentence(0, top, 10, 0, slope, false, bend);
				for (int i = 0; i < 4; i++) {
					float[] at = line.place(2, row / 2 - 0.5f, 0, 0);
					// Every word on the first row stays below the line VIEW_UP over where you look (smaller pitch is higher)
					assertTrue(at[1] - (row / 2 - 0.5f) >= -15 - WorldWords.VIEW_UP - 1e-3f, "slope " + slope + " bend " + bend);
				}
			}
		}
		// Words that float up as they fade start that much lower
		assertEquals(WorldWords.belowTop(-15, 34, 5, 2, row, 0) + 6, WorldWords.belowTop(-15, 34, 5, 2, row, 6), 1e-4f);
	}

	@Test
	void aWideRowOffToTheSideStillEndsOnScreen() {
		// A row that would run past the right edge comes back in
		float left = WorldWords.onScreen(20, 60, 0);
		assertEquals(WorldWords.VIEW_HALF - 60, left, 1e-4f);
		// ... and one past the left edge too, wherever you look
		assertEquals(170 - WorldWords.VIEW_HALF, WorldWords.onScreen(100, 30, 170), 1e-4f);
		// A row that already fits stays where it was
		assertEquals(-10, WorldWords.onScreen(-10, 30, 0), 1e-4f);
	}

	@Test
	void aWiderLineFitsMoreWordsOnARow() {
		WorldWords.Sentence normal = new WorldWords.Sentence(0, 0, 10, 0), wide = new WorldWords.Sentence(0, 0, 10, 0);
		wide.width = 2 * WorldWords.Sentence.WIDTH;
		float half = WorldWords.Sentence.WIDTH / 4;
		float[] a = normal.place(half, 1, 0, 0), b = normal.place(half, 1, 0, 0);
		float[] c = wide.place(half, 1, 0, 0), d = wide.place(half, 1, 0, 0);
		// Two half-row words don't fit on a normal row with the space between them, but sit side by side on a wide one
		assertTrue(b[1] > a[1] + 1);
		assertEquals(c[1], d[1], 1e-4);
		assertTrue(d[0] > c[0] + 2 * half);
		// The next line of a verse keeps the width
		assertEquals(wide.width, wide.under().width, 1e-6);
	}

	@Test
	void capitalsKeepEveryLetterInPlace() {
		String line = "die straße weiß es";
		String big = WorldWords.capitals(line);
		assertEquals("DIE STRAßE WEIß ES", big);
		assertEquals(line.codePointCount(0, line.length()), big.codePointCount(0, big.length()));
		List<int[]> small = WorldWords.chunks(line);
		List<int[]> caps = WorldWords.chunks(big);
		assertEquals(small.size(), caps.size());
		for (int i = 0; i < small.size(); i++) {
			assertEquals(small.get(i)[0], caps.get(i)[0]);
		}
	}

	@Test
	void typedWordsShowTheirLettersInReadingOrder() {
		assertEquals(0, WorldWords.typedIn(0, 0), 1e-6f);
		assertEquals(0, WorldWords.typedIn(3, 0.1f), 1e-6f);
		assertTrue(WorldWords.typedIn(0, 0.06f) > WorldWords.typedIn(1, 0.06f));
		assertTrue(WorldWords.typedIn(1, 0.06f) >= WorldWords.typedIn(2, 0.06f));
		for (int letter = 0; letter < 12; letter++) {
			assertEquals(1, WorldWords.typedIn(letter, 2), 1e-6f);
		}
	}

	@Test
	void dissolvingWordsLoseTheirLettersOneByOne() {
		long seed = 123456789L;
		int left = 0, going = 0;
		for (int letter = 0; letter < 12; letter++) {
			assertEquals(1, WorldWords.letterLeft(seed, letter, 0), 1e-6, "whole at first");
			assertEquals(0, WorldWords.letterLeft(seed, letter, 0.8f), 1e-6, "gone before the card is dropped");
			assertEquals(WorldWords.letterLeft(seed, letter, 0.4f), WorldWords.letterLeft(seed, letter, 0.4f), "same every frame");
			float mid = WorldWords.letterLeft(seed, letter, 0.4f);
			left += mid > 0.99f ? 1 : 0;
			going += mid < 0.99f ? 1 : 0;
		}
		assertTrue(left > 0 && going > 0, "half way, some letters are still whole and some are going");
		assertEquals(0, WorldWords.leaveUp(WorldLeave.DISSOLVE, 2.2f, 2.2f), 1e-6, "it stays where it is");
	}

	@Test
	void sungWordsSettleSmallerOnceTheNextOneLands() {
		assertEquals(1, WorldWords.settled(-1), 1e-6, "the word being sung keeps its size");
		assertEquals(1, WorldWords.settled(0), 1e-6);
		float half = WorldWords.settled(0.15f), done = WorldWords.settled(5);
		assertTrue(half < 1 && half > done, "it eases down");
		assertTrue(done > 0.75f && done < 0.9f, "a little smaller, still easy to read");
		assertEquals(done, WorldWords.settled(9), 1e-6);
		assertEquals(1, WorldWords.settledAlpha(-1), 1e-6, "the word being sung stays solid");
		float faded = WorldWords.settledAlpha(5);
		assertTrue(faded > 0.5f && faded < 0.85f, "sung words go a little see-through");
		assertTrue(WorldWords.settledAlpha(0.15f) > faded);
	}

	@Test
	void sungWordsPaleInsteadOfGreying() {
		int pink = 0xFF4FB8;
		assertEquals(pink, WorldWords.paled(pink, 0));
		int pale = WorldWords.paled(pink, 5);
		int r = pale >> 16 & 0xFF, g = pale >> 8 & 0xFF, b = pale & 0xFF;
		// Lighter than the word was, never darker, and still pink
		assertTrue(r + g + b > 0xFF + 0x4F + 0xB8);
		assertTrue(r > b && b > g);
		assertEquals(pale, WorldWords.paled(pink, 9));
	}

	@Test
	void aFlowingLineStepsUpAndDownInTurn() {
		for (float roll : new float[] {0, 0.3f, 1}) {
			assertTrue(WorldWords.step(0, roll) < 0);
			assertTrue(WorldWords.step(1, roll) > 0);
			assertTrue(WorldWords.step(2, roll) < 0);
		}
		assertTrue(Math.abs(WorldWords.step(3, 0)) > 0.2f);
		// Trying a spot and going back does not count as a piece
		WorldWords.Sentence line = new WorldWords.Sentence(0, 0, 10, 0);
		line.place(2, 1, 0, 0);
		float[] mark = line.mark();
		line.place(2, 1, 0, 0);
		line.back(mark);
		assertEquals(1, line.pieces);
	}

	@Test
	void shortWordsTipMoreThanLongOnes() {
		float most = WorldWords.tipFor(0);
		assertTrue(most >= 4 && most <= 6, "a short word tips a few degrees, like the reference");
		assertEquals(most, WorldWords.tipFor(8), 1e-4f);
		float longWord = WorldWords.tipFor(30);
		assertTrue(longWord < most / 2, "a long word stays nearly level");
		// However long the word, its end never rises or drops more than TIP_DROP
		for (float half : new float[] {10, 30, 80}) {
			assertTrue(half * Math.sin(Math.toRadians(WorldWords.tipFor(half))) <= WorldWords.TIP_DROP + 1e-4f);
		}
	}

	@Test
	void aWordOnlyGoesWhereNothingElseIs() {
		List<float[]> taken = List.of(new float[] {0, 0, 2, 1});
		assertFalse(WorldWords.clear(1, 0.5f, 1, 1, taken));
		assertFalse(WorldWords.clear(358, 0, 1, 1, taken));
		assertTrue(WorldWords.clear(4, 0, 1, 1, taken));
		assertTrue(WorldWords.clear(0, 3, 1, 1, taken));
		// A bouncy word on the row below still clears the row above
		WorldWords.Sentence line = new WorldWords.Sentence(0, 0, 10, 0);
		float[] up = line.place(5, 1, 0, 1.2f);
		while (line.place(5, 1, 0, 1.2f)[1] <= up[1] + 0.01f) {
		}
		float[] down = line.place(1, 1, 0, -1.2f);
		assertTrue(down[1] - up[1] >= 2 + WorldWords.Sentence.ROW_GAP - 1e-4f);
	}

	@Test
	void theGlowIsARicherShadeOfTheLetters() {
		assertEquals(0xFFFFFF, WorldWords.neon(0xFFFFFF), "white stays white");
		assertEquals(0x808080, WorldWords.neon(0x808080), "greys stay grey");
		int pale = 0xDCE6FF, deep = WorldWords.neon(pale);
		assertEquals(0xFF, deep & 0xFF, "as bright as the letters");
		assertTrue((deep >> 16 & 0xFF) < 0xDC && (deep >> 8 & 0xFF) < 0xE6, "but richer in colour");
		assertTrue((deep >> 16 & 0xFF) < (deep >> 8 & 0xFF), "and the same hue");
		assertEquals(0xFF0000, WorldWords.neon(0xFF2020), "a strong colour goes fully its colour");
		assertEquals(0, WorldWords.neon(0x00FF10) >> 16, "never below black");
	}

	@Test
	void aFullRowCarriesOnBelowFromTheLeft() {
		WorldWords.Sentence line = new WorldWords.Sentence(0, 0, 10, 0);
		float[] last = line.place(5, 1, 0, 0);
		float row = last[1];
		while (last[1] == row) {
			last = line.place(5, 1, 1, 0);
		}
		assertEquals(row + 2 + WorldWords.Sentence.ROW_GAP, last[1], 1e-4);
		assertEquals(1 + 5, last[0], 0.05);
		assertTrue(line.place(5, 1, 0, 0)[0] > last[0]);
	}

	@Test
	void theNextLineOfAVerseStartsUnderTheLastOne() {
		WorldWords.Sentence line = new WorldWords.Sentence(0, 0, 10, 0);
		line.rest = 200;
		// Two pieces fill the first row, two more start the second
		float lowest = 0, end = 0;
		for (int i = 0; i < 4; i++) {
			float[] at = line.place(5, 1, 0, i == 1 ? 1.2f : 0);
			lowest = Math.max(lowest, at[1] + 1);
			end = at[0] + 5;
		}
		WorldWords.Sentence next = line.under();
		next.rest = 10;
		float[] first = next.place(5, 1, 0, -1.2f);
		// A clear gap under the last line, even when the new word bobs up
		assertTrue(first[1] - 1 - lowest >= WorldWords.Sentence.ROW_GAP + WorldWords.Sentence.VERSE_GAP - 1e-4f);
		// A short next line sits in the middle under the last row
		assertEquals(end / 2, first[0], 0.05);
	}

	@Test
	void aShortLastRowSitsCentredUnderTheRowAbove() {
		WorldWords.Sentence line = new WorldWords.Sentence(0, 0, 10, 0);
		// Two pieces fill the first row, then about one more piece is left
		line.rest = 2 * (10 + WorldWords.Sentence.GAP) + 10;
		float[] last = line.place(5, 1, 0, 0);
		float row = last[1], edge = 0;
		while (last[1] == row) {
			edge = last[0] + 5;
			last = line.place(5, 1, 0, 0);
		}
		// What's left is about one piece wide, so it goes under the middle of the full row
		assertEquals(edge / 2, last[0], 0.05);
		// A line with plenty still to come starts its next row at the left as usual
		WorldWords.Sentence longer = new WorldWords.Sentence(0, 0, 10, 0);
		longer.rest = 200;
		float[] l = longer.place(5, 1, 0, 0);
		while (l[1] == row) {
			l = longer.place(5, 1, 0, 0);
		}
		assertEquals(5, l[0], 0.05);
	}

	@Test
	void aPieceWiderThanARowStillGetsOneToItself() {
		WorldWords.Sentence line = new WorldWords.Sentence(0, 0, 10, 0);
		float[] wide = line.place(WorldWords.Sentence.WIDTH, 1, 0, 0);
		assertEquals(-1, wide[1], 1e-4);
		assertTrue(line.place(1, 1, 0, 0)[1] > wide[1]);
	}

	@Test
	void aRisenCardTakesUpTheSkyFromWhereItStartedToWhereItIsNow() {
		Vec3 to = new Vec3(0, 0, 10);
		float[] still = WorldWords.footprint(to, 0, 1, 0.3f);
		float[] risen = WorldWords.footprint(to, 1, 1, 0.3f);
		assertEquals(still[0], risen[0], 1e-4);
		assertEquals(still[2], risen[2], 1e-4);
		// The patch reaches from the start (pitch 0) up to where it is now (about 5.7 degrees up)
		float up = (float) Math.toDegrees(Math.atan2(1, 10));
		assertEquals(still[1] + still[3], risen[1] + risen[3], 1e-3);
		assertEquals(-up - still[3], risen[1] - risen[3], 1e-2);
	}

	@Test
	void aCardHighUpTakesUpMoreYawThanOneOnTheHorizon() {
		float level = WorldWords.footprint(new Vec3(0, 0, 10), 0, 1, 0.3f)[2];
		float high = WorldWords.footprint(new Vec3(0, Math.sqrt(50), Math.sqrt(50)), 0, 1, 0.3f)[2];
		// 45 degrees up and just as far away, the card is only about 7 blocks from the axis it turns around, not 10
		assertEquals(Math.toDegrees(Math.atan2(1, Math.sqrt(50))), high, 1e-3);
		assertTrue(high > level * 1.3f);
	}

	@Test
	void aSongTitleIsTidiedAndCutShortWhenLong() {
		assertEquals("Neon Skyline", WorldWords.titleText("  Neon   Skyline ", false));
		assertEquals("NEON SKYLINE", WorldWords.titleText("Neon Skyline", true));
		String cut = WorldWords.titleText("A very long song title that goes on and on and on", false);
		assertEquals(WorldWords.TITLE_MAX, cut.codePointCount(0, cut.length()));
		assertTrue(cut.endsWith("\u2026"));
		assertEquals("", WorldWords.titleText("   ", false));
	}

	@Test
	void lettersGetADarkEdgeOnlyByDay() {
		assertEquals(0, WorldWords.edgeOpacity(0), 1e-6);
		assertEquals(0, WorldWords.edgeOpacity(0.2f), 1e-6);
		assertTrue(WorldWords.edgeOpacity(0.6f) > 0);
		assertTrue(WorldWords.edgeOpacity(1) > WorldWords.edgeOpacity(0.6f));
		assertTrue(WorldWords.edgeOpacity(1) <= 1);
	}

	@Test
	void wordsDropFasterAndFasterWhenYouDie() {
		assertEquals(0, WorldWords.fallDrop(0), 1e-6);
		float first = WorldWords.fallDrop(0.5f), second = WorldWords.fallDrop(1f) - first;
		assertTrue(first > 0 && second > first, "falling speeds up");
		assertTrue(WorldWords.fallDrop(1.6f) > 3, "gone well below where it was by the time it fades");
	}

	@Test
	void aStraightLineKeepsEveryWordLevelAndUpright() {
		WorldWords.Sentence line = new WorldWords.Sentence(0, 0, 10, 0, 0, false, 0);
		float[] first = line.place(1.5f, 1, 0, 0);
		for (int i = 0; i < 4; i++) {
			float[] word = line.place(1.5f, 1, 0, 0);
			assertEquals(first[1], word[1], 1e-4f);
			assertEquals(0, word[2], 1e-4f);
		}
	}

	@Test
	void wordsAtTheEndsOfADeepBowStillStandMostlyUpright() {
		WorldWords.Sentence line = new WorldWords.Sentence(0, 0, 10, 0, 5, false, 2.2f);
		float[] first = line.place(1, 1, 0, 0);
		assertTrue(first[2] > 0 && first[2] <= WorldWords.Sentence.CURVE_LEAN);
		float lowest = first[2];
		for (int i = 0; i < 12; i++) {
			lowest = Math.min(lowest, line.place(1, 1, 0, 0)[2]);
		}
		assertTrue(lowest >= -WorldWords.Sentence.CURVE_LEAN && lowest < first[2]);
	}

	@Test
	void twoToneRunsFromTheMainColourToTheSecond() {
		assertEquals(0xFF0000, WorldWords.toned(0xFF0000, -1, 0.7f));
		assertEquals(0xFF0000, WorldWords.toned(0xFF0000, 0x0000FF, 0));
		assertEquals(0x0000FF, WorldWords.toned(0xFF0000, 0x0000FF, 1));
		assertEquals(0x0000FF, WorldWords.toned(0xFF0000, 0x0000FF, 3));
		int middle = WorldWords.toned(0xFF0000, 0x0000FF, 0.5f);
		assertTrue((middle >> 16 & 0xFF) > 0x60 && (middle & 0xFF) > 0x60);
	}

	@Test
	void lightModeDropsTheFourOutlineCopies() {
		assertEquals(4, WorldWords.outlineCopies(false, 0.5f));
		assertEquals(0, WorldWords.outlineCopies(true, 0.5f));
		assertEquals(0, WorldWords.outlineCopies(false, 0.005f), "no outline at night either way");
	}

	@Test
	void aBoxedInWordStaysBlockedUntilSomethingMovesOrHalfASecondPasses() {
		Vec3 pos = new Vec3(10, 70, 10), eye = new Vec3(0, 70, 0);
		long t = 1_000_000_000L;
		assertTrue(WorldWords.stillBlocked(t, pos, eye, t + 100_000_000L, pos, eye));
		assertTrue(WorldWords.stillBlocked(t, pos, eye, t + 100_000_000L, pos.add(0.5, 0, 0), eye.add(0, 0.5, 0)));
		assertFalse(WorldWords.stillBlocked(t, pos, eye, t + 600_000_000L, pos, eye), "too old");
		assertFalse(WorldWords.stillBlocked(t, pos, eye, t + 100_000_000L, pos.add(2, 0, 0), eye), "the word moved");
		assertFalse(WorldWords.stillBlocked(t, pos, eye, t + 100_000_000L, pos, eye.add(0, 0, 2)), "you moved");
		assertFalse(WorldWords.stillBlocked(-1, pos, eye, t, pos, eye), "never blocked");
	}

	@Test
	void everyArabicLetterIsEventuallyShown() {
		for (String word : new String[] {"سلام", "لاعب", "مَرحبا"}) {
			int[] logical = LyricsRenderer.Display.of(word).logical();
			int most = 0;
			for (int l : logical) {
				most = Math.max(most, l);
			}
			assertTrue(WorldWords.shownLetters(logical, true, 0) > most, word);
			assertTrue(WorldWords.shownLetters(logical, false, 10) > most, word + " typed");
			assertEquals(0, WorldWords.shownLetters(logical, false, 0), word + " start");
		}
	}

	@Test
	void plainLyricsWordsComeOutOverTheLineSlot() {
		dev.beli.skylyrics.lyrics.Lyrics plain = dev.beli.skylyrics.lyrics.LrcParser.parsePlain("one two three four five\nsix seven", 120_000);
		long start = plain.get(0).timeMs();
		int total = plain.get(0).text().length();
		long end = plain.sungEnd(0);
		assertEquals(0f, LyricsRenderer.sungChars(plain, 0, start, total), 0.5f);
		float mid = LyricsRenderer.sungChars(plain, 0, (start + end) / 2 + LyricsRenderer.LEAD_MS, total);
		assertTrue(mid > 1 && mid < total - 1, "halfway through the slot only part is sung: " + mid);
		// Few enough words are due at once for none to be skipped
		int due = 0;
		for (int[] c : WorldWords.chunks(plain.get(0).text())) {
			if (c[0] <= mid) {
				due++;
			}
		}
		assertTrue(due > 0 && due < WorldWords.chunks(plain.get(0).text()).size());
	}

	@Test
	void theLastPlainLineLeavesAfterItsSlot() {
		dev.beli.skylyrics.lyrics.Lyrics plain = dev.beli.skylyrics.lyrics.LrcParser.parsePlain("one two\nsix seven", 120_000);
		int last = plain.lines().size() - 1;
		assertFalse(LyricsRenderer.lineOver(plain, last, plain.get(last).timeMs() + 1000));
		assertTrue(LyricsRenderer.lineOver(plain, last, plain.lineEnd(last) + 5000));
	}

	@Test
	void aVeryWideCardIsScaledToFitItsShareOfTheView() {
		// 80 letters about 0.4 blocks each at distance 10 is far more than 30 degrees wide
		float fitted = WorldWords.fitSize(1f, 32f, 10f, 30f);
		assertTrue(fitted < 0.2f);
		float width = 32f * fitted;
		assertEquals(30f, 2 * (float) Math.toDegrees(Math.atan(width / 2 / 10f)), 0.2f);
		// A normal word keeps its size
		assertEquals(1f, WorldWords.fitSize(1f, 3f, 10f, 30f));
	}

	@Test
	void aVeryLongPieceIsNeverTheBigWord() {
		String line = "sing along with " + "a".repeat(80) + " and dance tonight";
		List<int[]> chunks = WorldWords.chunks(line);
		int big = WorldWords.bigPiece(line, chunks, 0f);
		assertTrue(big >= 0, "another piece can still be the big one");
		assertTrue(chunks.get(big)[1] - chunks.get(big)[0] <= 14);
		for (float roll = 0; roll < 1; roll += 0.1f) {
			int pick = WorldWords.bigPiece(line, chunks, roll);
			assertTrue(chunks.get(pick)[1] - chunks.get(pick)[0] <= 14);
		}
	}

	/**
	 * A rewind lets every word go but keeps the song title up. The cards are put in by reflection: placing one for real
	 * needs a camera and a font, which only exist in the running game.
	 */
	@Test
	void rewindLetsWordsGoButKeepsTheTitle() throws Exception {
		WorldWords words = new WorldWords();
		Class<?> cardClass = Class.forName("dev.beli.skylyrics.render.WorldWords$Card");
		var make = cardClass.getDeclaredConstructors()[0];
		make.setAccessible(true);
		var cardsField = WorldWords.class.getDeclaredField("cards");
		cardsField.setAccessible(true);
		var titleField = cardClass.getDeclaredField("title");
		titleField.setAccessible(true);
		var goneAt = cardClass.getDeclaredField("goneAt");
		goneAt.setAccessible(true);
		List<Object> cards = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			Object card = make.newInstance(LyricsRenderer.Display.of("WORD" + i), new float[] {1}, Vec3.ZERO, 0f, 0f, 0f, 1f, 0L);
			titleField.setBoolean(card, i == 3);
			cards.add(card);
		}
		@SuppressWarnings("unchecked")
		List<Object> inside = (List<Object>) cardsField.get(words);
		inside.addAll(cards);
		words.rewind(5_000L);
		for (Object card : cards) {
			if (titleField.getBoolean(card)) {
				assertEquals(-1L, goneAt.getLong(card), "the title stays up");
			} else {
				assertEquals(5_000L, goneAt.getLong(card), "a word starts leaving");
			}
		}
	}

	/** The words of the line up (not the title) that are not leaving, by reflection like the other card tests. */
	private static int standingWords(WorldWords words) throws Exception {
		Class<?> cardClass = Class.forName("dev.beli.skylyrics.render.WorldWords$Card");
		var cardsField = WorldWords.class.getDeclaredField("cards");
		cardsField.setAccessible(true);
		var titleField = cardClass.getDeclaredField("title");
		titleField.setAccessible(true);
		var goneAt = cardClass.getDeclaredField("goneAt");
		goneAt.setAccessible(true);
		int standing = 0;
		for (Object card : (List<?>) cardsField.get(words)) {
			if (!titleField.getBoolean(card) && goneAt.getLong(card) < 0) {
				standing++;
			}
		}
		return standing;
	}

	/**
	 * A seek back of a second inside the line being sung: the renderer's check calls for a rewind, and then none of the
	 * words placed stays and only the words sung up to the new spot come back, one by one, never an unsung one.
	 */
	@Test
	void aSeekBackInsideTheLineTakesItsWordsBackAndPlacesThemAgainFromTheNewSpot() throws Exception {
		WorldWords.measureHook = t -> t.length() * 4.0;
		try {
			WorldWords words = new WorldWords();
			words.seed(12345);
			words.tune(30, 6, 1, 1, 1, false, true, false, 1);
			words.players(false, false);
			net.minecraft.client.Camera camera = new net.minecraft.client.Camera();
			net.minecraft.network.chat.Style style = net.minecraft.network.chat.Style.EMPTY;
			String line = "Neon skyline, keep it spinning";
			long ns = 1_000_000_000L;
			for (int step = 0; step <= 4; step++) {
				words.update(0, line, step * 4, false, Float.NaN, Float.NaN, camera, null, null, style, ns + step * 1000L);
			}
			int before = standingWords(words);
			assertTrue(before >= 3, "the words sung so far are up: " + before);
			// the song is at 60.0 s, then 59.0 s: a seek back
			assertTrue(LyricsRenderer.jumpedBack(60_000, 59_000, true));
			words.rewind(2 * ns);
			words.update(0, line, 1, false, Float.NaN, Float.NaN, camera, null, null, style, 2 * ns);
			assertEquals(1, standingWords(words), "only the first word is up again, nothing already sung after the new spot");
			words.update(0, line, 8, false, Float.NaN, Float.NaN, camera, null, null, style, 3 * ns);
			assertEquals(2, standingWords(words), "the next word comes as it is sung again");
		} finally {
			WorldWords.measureHook = null;
		}
	}

	/**
	 * A flowing line that starts over (it filled the sky, or you turned away) clears its own earlier words that any
	 * later piece lands on, on any touch and quickly, while the line still being written and other lines' words are
	 * treated as before. Cards are put in by reflection (placing one for real needs a camera and a font).
	 */
	@Test
	void aLineStartingOverClearsItsOwnEarlierWordsUnderEveryLaterPiece() throws Exception {
		Class<?> cardClass = Class.forName("dev.beli.skylyrics.render.WorldWords$Card");
		var make = cardClass.getDeclaredConstructors()[0];
		make.setAccessible(true);
		var of = cardClass.getDeclaredField("of");
		of.setAccessible(true);
		var cutAt = cardClass.getDeclaredField("cutAt");
		cutAt.setAccessible(true);
		var cutFor = cardClass.getDeclaredField("cutFor");
		cutFor.setAccessible(true);
		var cut = WorldWords.class.getDeclaredMethod("cutUnder", List.class, List.class, float[].class,
				WorldWords.Sentence.class, List.class, long.class);
		cut.setAccessible(true);
		WorldWords.Sentence old = new WorldWords.Sentence(0, 0, 10, 0), fresh = new WorldWords.Sentence(0, 0, 10, 0),
				other = new WorldWords.Sentence(0, 0, 10, 0);
		List<Object> under = new ArrayList<>();
		WorldWords.Sentence[] owners = {old, old, fresh, other};
		for (WorldWords.Sentence owner : owners) {
			Object card = make.newInstance(LyricsRenderer.Display.of("WORD"), new float[] {1}, Vec3.ZERO, 0f, 0f, 0f, 1f, 0L);
			of.set(card, owner);
			under.add(card);
		}
		// Each word is 4 degrees wide and 2 high; a new piece sits across the edge of a word: a touch, not mostly covered
		List<float[]> shown = List.of(new float[] {0, 0, 2, 1}, new float[] {0, 20, 2, 1}, new float[] {0, 0, 2, 1}, new float[] {0, 0, 2, 1});
		// Still the first sentence of the line: nothing is cut
		cut.invoke(null, under, shown, new float[] {3.5f, 0, 2, 1}, old, List.of(), 7L);
		assertEquals(-1L, cutAt.getLong(under.get(0)), "the line being written keeps its words");
		// The line has started over, and this is a LATER piece of it (the earlier-sentences list, not just the last one)
		cut.invoke(null, under, shown, new float[] {3.5f, 0, 2, 1}, fresh, List.of(old), 7L);
		assertEquals(7L, cutAt.getLong(under.get(0)), "an earlier word under a later piece goes on a touch");
		assertEquals(0.1f, cutFor.getFloat(under.get(0)), 1e-6, "and quickly, since it is written over");
		assertEquals(-1L, cutAt.getLong(under.get(1)), "a word the piece does not touch stays");
		assertEquals(-1L, cutAt.getLong(under.get(2)), "the line being written keeps its words");
		assertEquals(-1L, cutAt.getLong(under.get(3)), "another line's lit word is cut only when mostly covered");
	}

	private static Object newCard(WorldWords.Sentence of, boolean title, long goneAt, Vec3 pos) throws Exception {
		Class<?> cardClass = Class.forName("dev.beli.skylyrics.render.WorldWords$Card");
		var make = cardClass.getDeclaredConstructor(LyricsRenderer.Display.class, float[].class, Vec3.class, float.class,
				float.class, float.class, float.class, long.class);
		make.setAccessible(true);
		Object card = make.newInstance(LyricsRenderer.Display.of("WORD"), new float[] {1}, pos, 0f, 0f, 0f, 1f, 0L);
		set(card, "of", of);
		set(card, "title", title);
		set(card, "goneAt", goneAt);
		return card;
	}

	private static void set(Object card, String name, Object value) throws Exception {
		var f = card.getClass().getDeclaredField(name);
		f.setAccessible(true);
		f.set(card, value);
	}

	private static Object get(Object target, String name) throws Exception {
		var f = target.getClass().getDeclaredField(name);
		f.setAccessible(true);
		return f.get(target);
	}

	private static void cutUnder(List<Object> under, WorldWords.Sentence current, List<WorldWords.Sentence> earlier, long now) throws Exception {
		var cut = WorldWords.class.getDeclaredMethod("cutUnder", List.class, List.class, float[].class,
				WorldWords.Sentence.class, List.class, long.class);
		cut.setAccessible(true);
		// Every card is 4 degrees wide at 0 and the new piece at 3.5 only touches its edge: not mostly covered
		List<float[]> shown = new ArrayList<>();
		for (int k = 0; k < under.size(); k++) {
			shown.add(new float[] {0, 0, 2, 1});
		}
		cut.invoke(null, under, shown, new float[] {3.5f, 0, 2, 1}, current, earlier, now);
	}

	@Test
	void anOwnWordUnderAnewWordGoesInAboutCutOwnWhileAnotherLinesKeepsTheNormalFade() throws Exception {
		WorldWords words = new WorldWords();
		words.tune(30, 6, 1, 1, 1, true, true, false, 1);
		WorldWords.Sentence old = new WorldWords.Sentence(0, 0, 10, 0), fresh = new WorldWords.Sentence(0, 0, 10, 0),
				other = new WorldWords.Sentence(0, 0, 10, 0);
		long t0 = 1_000_000_000L;
		Vec3 where = new Vec3(0, 0, 5);
		Object own = newCard(old, false, -1L, where), foreign = newCard(other, false, t0, where);
		@SuppressWarnings("unchecked")
		List<Object> cards = (List<Object>) get(words, "cards");
		cards.add(own);
		cards.add(foreign);
		cutUnder(new ArrayList<>(cards), fresh, List.of(old), t0);
		assertEquals(t0, (long) get(own, "cutAt"));
		assertEquals(t0, (long) get(foreign, "cutAt"), "a fading word of another line goes on any touch");
		words.expire(Vec3.ZERO, t0 + 50_000_000L);
		assertEquals(2, cards.size(), "50 ms in: both still there");
		words.expire(Vec3.ZERO, t0 + 150_000_000L);
		assertEquals(List.of(foreign), cards, "150 ms in: the own word is gone, the other line's word is still fading");
		words.expire(Vec3.ZERO, t0 + 250_000_000L);
		assertEquals(1, cards.size(), "250 ms in: still on its normal 0.3 s fade");
		words.expire(Vec3.ZERO, t0 + 350_000_000L);
		assertTrue(cards.isEmpty(), "350 ms in: gone");
	}

	@Test
	void anOwnWordThatIsAlreadyFadingIsAlsoCutQuicklyButNotATitleCard() throws Exception {
		WorldWords.Sentence old = new WorldWords.Sentence(0, 0, 10, 0), fresh = new WorldWords.Sentence(0, 0, 10, 0),
				other = new WorldWords.Sentence(0, 0, 10, 0);
		Vec3 where = new Vec3(0, 0, 5);
		Object fadingOwn = newCard(old, false, 5L, where), fadingOther = newCard(other, false, 5L, where),
				litOther = newCard(other, false, -1L, where), title = newCard(old, true, -1L, where),
				plainTitle = newCard(null, true, 5L, where);
		cutUnder(new ArrayList<>(List.of(fadingOwn, fadingOther, litOther, title, plainTitle)), fresh, List.of(old), 9L);
		assertEquals(9L, (long) get(fadingOwn, "cutAt"));
		assertEquals(0.1f, (float) get(fadingOwn, "cutFor"), 1e-6);
		assertEquals(9L, (long) get(fadingOther, "cutAt"), "a fading word of another line: cut on a touch");
		assertEquals(0.3f, (float) get(fadingOther, "cutFor"), 1e-6, "at the normal speed");
		assertEquals(-1L, (long) get(litOther, "cutAt"), "a lit word of another line: only when mostly covered");
		assertEquals(-1L, (long) get(title, "cutAt"), "a title card is never cut, even of an earlier sentence");
		assertEquals(-1L, (long) get(plainTitle, "cutAt"), "nor a fading title card");
	}

	@Test
	void aLineStartingOverFadesAllItsOwnWordsAtOnceButNotOtherLinesOrTitles() throws Exception {
		WorldWords words = new WorldWords();
		words.tune(30, 6, 1, 1, 1, true, true, false, 1);
		WorldWords.Sentence older = new WorldWords.Sentence(0, 0, 10, 0), leaving = new WorldWords.Sentence(0, 0, 10, 0),
				other = new WorldWords.Sentence(0, 0, 10, 0);
		long t0 = 1_000_000_000L;
		// Far apart: no overlap at all, the restart alone must clear them
		Object a = newCard(older, false, -1L, new Vec3(0, 0, 5)), b = newCard(leaving, false, -1L, new Vec3(0, 20, 5)),
				c = newCard(leaving, false, t0 - 1L, new Vec3(0, 40, 5)), foreign = newCard(other, false, -1L, new Vec3(0, 60, 5)),
				title = newCard(leaving, true, -1L, new Vec3(0, 80, 5));
		@SuppressWarnings("unchecked")
		List<Object> cards = (List<Object>) get(words, "cards");
		cards.addAll(List.of(a, b, c, foreign, title));
		var clear = WorldWords.class.getDeclaredMethod("clearLine", List.class, WorldWords.Sentence.class, List.class, long.class);
		clear.setAccessible(true);
		clear.invoke(null, cards, leaving, List.of(older), t0);
		for (Object own : List.of(a, b, c)) {
			assertEquals(t0, (long) get(own, "cutAt"));
			assertEquals(0.1f, (float) get(own, "cutFor"), 1e-6);
		}
		assertEquals(-1L, (long) get(foreign, "cutAt"), "another line's word is untouched");
		assertEquals(-1L, (long) get(title, "cutAt"), "a title card is untouched");
		words.expire(Vec3.ZERO, t0 + 150_000_000L);
		assertEquals(List.of(foreign, title), cards, "150 ms later every word of the line is gone");
	}

	@SuppressWarnings("unchecked")
	private static List<WorldWords.Sentence> earlierOf(WorldWords words) throws Exception {
		return (List<WorldWords.Sentence>) get(words, "earlier");
	}

	private static WorldWords withEarlier() throws Exception {
		WorldWords words = new WorldWords();
		words.tune(30, 6, 1, 1, 1, true, true, false, 1);
		earlierOf(words).add(new WorldWords.Sentence(0, 0, 10, 0));
		return words;
	}

	/** The sentences a line has started over from are forgotten with the line, or the next line's own words would be cut at once too. */
	@Test
	void theEarlierSentencesAreForgottenOnRewindNewLyricsAndAFlowToggle() throws Exception {
		WorldWords words = withEarlier();
		words.tune(30, 6, 1, 1, 1, true, true, false, 1);
		assertEquals(1, earlierOf(words).size(), "tuning with the same flow keeps them");
		words.rewind(1L);
		assertTrue(earlierOf(words).isEmpty(), "rewind");
		words = withEarlier();
		words.newLyrics();
		assertTrue(earlierOf(words).isEmpty(), "new lyrics");
		words = withEarlier();
		words.tune(30, 6, 1, 1, 1, false, true, false, 1);
		assertTrue(earlierOf(words).isEmpty(), "a Flow toggle");
	}

	@Test
	void theEarlierSentencesAreForgottenWhenANewLineStarts() throws Exception {
		WorldWords.measureHook = t -> t.length() * 4.0;
		try {
			WorldWords words = withEarlier();
			words.players(false, false);
			net.minecraft.client.Camera camera = new net.minecraft.client.Camera();
			net.minecraft.network.chat.Style style = net.minecraft.network.chat.Style.EMPTY;
			words.update(0, "hello world", 0, false, Float.NaN, Float.NaN, camera, null, null, style, 1_000_000_000L);
			assertTrue(earlierOf(words).isEmpty(), "line 0 is new to a fresh WorldWords: cleared");
			earlierOf(words).add(new WorldWords.Sentence(0, 0, 10, 0));
			words.update(0, "hello world", 0, false, Float.NaN, Float.NaN, camera, null, null, style, 2_000_000_000L);
			assertEquals(1, earlierOf(words).size(), "the same line going on keeps them");
			words.update(1, "second line", 0, false, Float.NaN, Float.NaN, camera, null, null, style, 3_000_000_000L);
			assertTrue(earlierOf(words).isEmpty(), "the next line starts clean");
		} finally {
			WorldWords.measureHook = null;
		}
	}

	@Test
	void aTitleIsNotAnnouncedWhileTheLyricsLoad() {
		assertFalse(LyricsRenderer.titleCanShow(false, 0.9f), "the old song's words still fading out, new lyrics not in");
		assertFalse(LyricsRenderer.titleCanShow(true, 0f), "lyrics in but nothing visible yet");
		assertTrue(LyricsRenderer.titleCanShow(true, 0.5f));
	}

	@Test
	void aLongTitleIsShrunkToFitTheView() {
		float card = 0.06f * 1.7f, distance = WorldWords.TITLE_DISTANCE;
		// 32 letters of about 5.5 text units each, at a big Size setting
		float fitted = WorldWords.fitTitle(card, 176f, 2f, distance);
		assertTrue(fitted < card);
		float width = 176f * fitted * 2f;
		assertEquals(WorldWords.TITLE_MAX_DEGREES, 2 * (float) Math.toDegrees(Math.atan(width / 2 / distance)), 0.5f);
		assertEquals(card, WorldWords.fitTitle(card, 40f, 1f, distance), "a short title keeps its size");
	}

	@Test
	void aLineAlreadyOverWhenItStartsSpawnsNothing() {
		assertEquals(3, WorldWords.skipTo(0, 3, true, true), "no ghost words after a respawn in a line's tail");
		assertEquals(0, WorldWords.skipTo(0, 0, true, false), "a line just starting spawns from the first piece");
		int far = WorldWords.CATCH_UP + 5;
		assertEquals(far - WorldWords.CATCH_UP, WorldWords.skipTo(0, far, true, false), "catch-up stays capped");
		assertEquals(2, WorldWords.skipTo(2, 3, false, true), "a line already going on spawns its last piece");
	}

	/** A card out of reach (such as after a teleport) fades like any let-go card instead of blinking out. */
	@Test
	void aCardOutOfReachFadesInsteadOfVanishing() throws Exception {
		WorldWords words = new WorldWords();
		Class<?> cardClass = Class.forName("dev.beli.skylyrics.render.WorldWords$Card");
		var make = cardClass.getDeclaredConstructors()[0];
		make.setAccessible(true);
		var cardsField = WorldWords.class.getDeclaredField("cards");
		cardsField.setAccessible(true);
		var goneAt = cardClass.getDeclaredField("goneAt");
		goneAt.setAccessible(true);
		Object far = make.newInstance(LyricsRenderer.Display.of("FAR"), new float[] {1}, new Vec3(100, 0, 0), 0f, 0f, 0f, 1f, 0L);
		Object near = make.newInstance(LyricsRenderer.Display.of("NEAR"), new float[] {1}, new Vec3(5, 0, 0), 0f, 0f, 0f, 1f, 0L);
		@SuppressWarnings("unchecked")
		List<Object> inside = (List<Object>) cardsField.get(words);
		inside.add(far);
		inside.add(near);
		words.expire(Vec3.ZERO, 1_000L);
		assertEquals(2, inside.size(), "still there, fading");
		assertEquals(1_000L, goneAt.getLong(far));
		assertEquals(-1L, goneAt.getLong(near));
		words.expire(Vec3.ZERO, 1_000L + 100_000_000_000L);
		assertEquals(List.of(near), inside, "gone once the fade is over");
	}

	@Test
	void aQueuedSwingIsForgottenWhenTheWordsAreClearedOrHidden() throws Exception {
		WorldWords words = new WorldWords();
		var swung = WorldWords.class.getDeclaredField("swung");
		swung.setAccessible(true);
		words.swing();
		assertTrue(swung.getBoolean(words), "a swing is queued");
		words.clear();
		assertFalse(swung.getBoolean(words), "clearing forgets it");
		words.swing();
		words.dropSwing();
		assertFalse(swung.getBoolean(words), "so does a frame that draws nothing");
	}

	@Test
	void prefixWidthsAreLinearOnLongLinesAndSameOnNormalOnes() {
		java.util.function.ToDoubleFunction<String> advance = t -> t.codePoints().mapToDouble(c -> 3 + c % 5).sum();
		int[] normal = "Hello, wide world of words".codePoints().toArray();
		float[] at = WorldWords.prefixWidths(normal, advance);
		for (int v = 0; v <= normal.length; v++) {
			assertEquals(advance.applyAsDouble(new String(normal, 0, v)), at[v], 1e-3);
		}
		int[] huge = new int[10_000];
		java.util.Arrays.fill(huge, 'a');
		long[] measured = {0};
		float[] wide = WorldWords.prefixWidths(huge, t -> {
			measured[0] += t.length();
			return advance.applyAsDouble(t);
		});
		assertEquals(advance.applyAsDouble(new String(huge, 0, huge.length)), wide[huge.length], 1e-1);
		assertTrue(measured[0] <= 2L * huge.length, "measured " + measured[0] + " letters");
		// A formatting code doesn't bring the quadratic way back on a long line
		int[] hostile = huge.clone();
		hostile[5_000] = '\u00a7';
		long[] spent = {0};
		WorldWords.prefixWidths(hostile, t -> {
			spent[0] += t.length();
			return advance.applyAsDouble(t);
		});
		assertTrue(spent[0] <= 2L * hostile.length, "measured " + spent[0] + " letters");
		// Short lines with a code stay exact
		int[] coded = "\u00a7cred".codePoints().toArray();
		long[] calls = {0};
		WorldWords.prefixWidths(coded, t -> {
			calls[0] += t.length();
			return 1;
		});
		assertEquals(1 + 2 + 3 + 4 + 5, calls[0]);
	}

	/**
	 * Lyrics are untrusted text: a 300-letter word with no spaces (a link, "aaaa...") used to have every one of its
	 * prefixes measured whole, about 45,000 letters in one frame. Placing it in the world now measures a few hundred.
	 */
	@Test
	void aLongWordWithNoSpacesIsMeasuredInLinearTime() throws Exception {
		long[] measured = {0};
		WorldWords.measureHook = t -> {
			measured[0] += t.length();
			return t.length() * 4.0;
		};
		try {
			for (boolean flow : new boolean[] {false, true}) {
				measured[0] = 0;
				WorldWords words = new WorldWords();
				words.seed(12345);
				words.tune(30, 6, 1, 1, 1, flow, true, false, 1);
				words.players(false, false);
				net.minecraft.client.Camera camera = new net.minecraft.client.Camera();
				String line = "go " + "wxyz".repeat(75) + " now";
				long ns = 1_000_000_000L;
				for (int step = 0; step <= 4; step++) {
					words.update(0, line, step * 100, false, Float.NaN, Float.NaN, camera, null, null,
							net.minecraft.network.chat.Style.EMPTY, ns + step * 1000L);
				}
				assertTrue(standingWords(words) >= 2, "the long word is up (flow " + flow + ")");
				assertTrue(measured[0] < 10_000, "measured " + measured[0] + " letters (flow " + flow + ")");
			}
		} finally {
			WorldWords.measureHook = null;
		}
	}

	@Test
	void wholeWidthIsTheLastPrefixWidthFromOneMeasure() {
		java.util.function.ToDoubleFunction<String> advance = t -> t.codePoints().mapToDouble(c -> 3.1 + c % 7 * 0.37).sum();
		String rap = "yo ".repeat(120).trim();
		for (String line : new String[] {"Hello, wide world", "\u05e9\u05dc\u05d5\u05dd \u05e2\u05d5\u05dc\u05dd", "\u00a7cred and \u00a7rplain", rap, "", "x".repeat(900)}) {
			int[] cps = line.codePoints().toArray();
			float[] at = WorldWords.prefixWidths(cps, advance);
			assertEquals(at[at.length - 1], WorldWords.wholeWidth(cps, advance), 0f, line.length() + " letters");
		}
		int[] cps = "Hello, wide world of words".codePoints().toArray();
		int[] calls = {0};
		WorldWords.wholeWidth(cps, t -> {
			calls[0]++;
			return 1;
		});
		assertEquals(1, calls[0], "one measure for a whole short line, not one per prefix");
		calls[0] = 0;
		WorldWords.wholeWidth(rap.codePoints().toArray(), t -> {
			calls[0]++;
			return 1;
		});
		assertEquals(rap.length(), calls[0], "a long line adds up its letters, one measure each");
	}

	@Test
	void sideStepTurnsTheWordTheWayYawCounts() {
		Vec3[] tos = {new Vec3(0, 0, 10), new Vec3(-5, 0, 8.66), new Vec3(8.66, 2, -5), new Vec3(-4, -3, -7), new Vec3(3, 6, 12)};
		for (Vec3 to : tos) {
			double yaw = Math.toDegrees(Math.atan2(-to.x, to.z));
			for (float d : new float[] {5, -5}) {
				Vec3 moved = to.add(WorldWords.sideStep(to, d));
				double got = Math.toDegrees(Math.atan2(-moved.x, moved.z));
				assertEquals(d, Mth.wrapDegrees((float) (got - yaw)), 0.2f, "to=" + to + " d=" + d);
			}
		}
	}

	@Test
	void sideStepStraightUpHasNoSideToStepTo() {
		assertEquals(Vec3.ZERO, WorldWords.sideStep(new Vec3(0, 5, 0), 5));
	}

	/** Two Hebrew words in an English line read against it, so measureLine measures them (other words are measured as they spawn). */
	private static final String SUNG_LINE = "hello \u05e9\u05dc\u05d5\u05dd \u05e2\u05d5\u05dc\u05dd bye";

	/** Runs updates of one line through measureLine and spawn with a counting measure in place of the font. */
	private static int[] measuredLine(boolean flow, boolean reloadBetween) {
		java.util.concurrent.atomic.AtomicInteger whole = new java.util.concurrent.atomic.AtomicInteger();
		java.util.concurrent.atomic.AtomicInteger all = new java.util.concurrent.atomic.AtomicInteger();
		WorldWords.measureHook = t -> {
			if (t.length() == SUNG_LINE.length()) {
				whole.incrementAndGet(); // only the whole line is this long
			} else if (t.codePoints().anyMatch(c -> c >= 0x05d0 && c <= 0x05ea)) {
				all.incrementAndGet(); // a piece of the reversed stretch
			}
			return t.length() * 4.0;
		};
		try {
			WorldWords words = new WorldWords();
			words.seed(12345);
			words.tune(30, 6, 1, 1, 1, flow, true, false, 1);
			words.players(false, false); // no Minecraft instance to look for other players in
			net.minecraft.client.Camera camera = new net.minecraft.client.Camera();
			words.update(0, SUNG_LINE, 0, false, Float.NaN, Float.NaN, camera, null, null, net.minecraft.network.chat.Style.EMPTY, 1_000_000_000L);
			int afterFirst = all.get();
			if (reloadBetween) {
				LyricsFont.fontsReloaded();
			}
			words.update(0, SUNG_LINE, 1000, false, Float.NaN, Float.NaN, camera, null, null, net.minecraft.network.chat.Style.EMPTY, 2_000_000_000L);
			return new int[] {whole.get(), afterFirst, all.get()};
		} finally {
			WorldWords.measureHook = null;
		}
	}

	@Test
	void theDecisionToStartOverInsteadOfLiftNeedsAFlowingLineUnderWayAndNoClearPlace() {
		WorldWords.Sentence none = null, fresh = new WorldWords.Sentence(0, 0, 10, 0), firstRow = new WorldWords.Sentence(0, 0, 10, 0),
				under = new WorldWords.Sentence(0, 0, 10, 0), tunnel = new WorldWords.Sentence(0, 0, 10, 0);
		under.pieces = 9;
		under.rows = 2;
		firstRow.pieces = 5; // still on its first row
		fresh.pieces = 1; // only the piece being placed
		fresh.rows = 2;
		tunnel.pieces = 9;
		tunnel.rows = 3;
		tunnel.startedBuried = true;
		assertTrue(WorldWords.startsOverInsteadOfLift(true, under, true));
		assertFalse(WorldWords.startsOverInsteadOfLift(false, under, true), "scatter keeps the lift");
		assertFalse(WorldWords.startsOverInsteadOfLift(true, fresh, true), "a line's first piece keeps the lift");
		assertFalse(WorldWords.startsOverInsteadOfLift(true, firstRow, true), "a line still on its first row keeps the lift");
		assertFalse(WorldWords.startsOverInsteadOfLift(true, tunnel, true), "a line that began buried keeps the lift");
		assertFalse(WorldWords.startsOverInsteadOfLift(true, none, true));
		assertFalse(WorldWords.startsOverInsteadOfLift(true, under, false), "a clear place needs no start over");
	}

	/** In a tunnel (everything buried) the line is only ever lifted: no restart, no blinking single word. */
	@Test
	void aLineThatBeganBuriedNeverStartsOver() {
		WorldWords words = longLine(pos -> true, false);
		// Looking at the horizon with the default FOV: a line starts over when its next row would go below the screen,
		// so each old one stops above the bottom of what is shown and never in the first row
		float low = WorldWords.lowestSeen(0, WorldWords.halfView(0, 70));
		assertFalse(words.earlierSentences().isEmpty(), "a line fills the screen and starts over");
		assertFalse(words.earlierSentences().stream().anyMatch(e -> e.top > low || e.rows < 1), "only a line with its rows down the screen may have started over");
	}

	/** One 34 word flowing line written a piece at a time, up to the moment it first starts over (or the end of it). */
	private static WorldWords longLine(java.util.function.Predicate<Vec3> buried, boolean stopAtRestart) {
		return longLine(buried, stopAtRestart, Float.NaN, 0, 12345);
	}

	private static WorldWords longLine(java.util.function.Predicate<Vec3> buried, boolean stopAtRestart, float fixedYaw, float fixedPitch, long seed) {
		WorldWords.measureHook = t -> t.length() * 4.0;
		WorldWords.buriedHook = buried;
		try {
			WorldWords words = new WorldWords();
			words.seed(seed);
			words.tune(30, 6, 1, 1, 1, true, true, false, 1);
			words.players(false, false);
			net.minecraft.client.Camera camera = new net.minecraft.client.Camera();
			StringBuilder text = new StringBuilder();
			for (int w = 0; w < 34; w++) {
				text.append(w == 0 ? "" : " ").append("word").append(w);
			}
			for (int k = 1; k <= 400; k++) {
				words.update(0, text.toString(), (k - 1) * 3f, false, fixedYaw, fixedPitch, camera, null, null, net.minecraft.network.chat.Style.EMPTY, k * 100_000_000L);
				if (stopAtRestart && !words.earlierSentences().isEmpty()) {
					break;
				}
			}
			return words;
		} finally {
			WorldWords.measureHook = null;
			WorldWords.buriedHook = null;
		}
	}

	/**
	 * Looking at the horizon, the piece that would start a row below the screen begins the line over instead of sitting
	 * under it: every word the old line shows is on the screen, whatever way its words bobbed and the line rose (tried
	 * with many random layouts).
	 */
	@Test
	void aPieceThatWouldWrapBelowTheScreenStartsTheLineOverInsteadOfSittingThere() throws Exception {
		float half = WorldWords.halfView(0, 70);
		List<String> bad = new ArrayList<>();
		for (long seed = 1; seed <= 200; seed++) {
			WorldWords words = longLine(pos -> false, true, Float.NaN, 0, seed);
			assertFalse(words.earlierSentences().isEmpty(), "the line started over, seed " + seed);
			WorldWords.Sentence old = words.earlierSentences().get(0);
			@SuppressWarnings("unchecked")
			List<Object> cards = (List<Object>) get(words, "cards");
			int own = 0;
			for (Object card : cards) {
				if (get(card, "of") != old) {
					continue;
				}
				own++;
				Vec3 pos = (Vec3) get(card, "pos");
				float yaw = (float) Math.toDegrees(Math.atan2(-pos.x, pos.z)), pitch = (float) Math.toDegrees(-Math.asin(pos.y / pos.length()));
				// Every word of the old line, at its own yaw, stays above the hotbar limit, not only the one that starts a row
				boolean shown = WorldWords.rowFits(pitch, yaw, 0, half);
				if (!shown) {
					bad.add("seed " + seed + " at " + yaw + "/" + pitch + " y " + Math.tan(Math.toRadians(pitch)) / Math.cos(Math.toRadians(yaw)) / Math.tan(Math.toRadians(half)));
				}
			}
			assertTrue(own > 0, "the old line has words, seed " + seed);
			assertTrue(((WorldWords.Sentence) get(words, "sentence")).top < old.top, "the new line is back up at the top, seed " + seed);
		}
		assertTrue(bad.isEmpty(), "words of an old line sit below the limit: " + bad);
	}

	/** Words fixed at a pitch the camera is not looking at: the line is judged from where it is laid out, not from the camera. */
	@Test
	void aLineFixedAwayFromTheCameraFillsUpByItsOwnPitch() {
		// Camera at the horizon (pitch 0), words fixed 40 degrees down: the line may go down to about 50 there, not stop at the camera's 33
		WorldWords words = longLine(pos -> false, true, 0f, 40f, 12345);
		assertFalse(words.earlierSentences().isEmpty(), "the line started over");
		float old = words.earlierSentences().get(0).top;
		assertTrue(old > 45, "the old line went on down to " + old);
	}

	/** A hillside below: a flowing line that reaches it starts over at the top, and every word of the old one is cut. */
	@Test
	void aBuriedPieceOfALineUnderWayStartsTheLineOverAndCutsItsOldWords() throws Exception {
		WorldWords words = longLine(pos -> pos.y < -0.5, true);
		assertFalse(words.earlierSentences().isEmpty(), "the line started over at the hill");
		assertFalse(words.earlierSentences().get(0).full(), "the sentence was not full: it was the hill that cut it");
		Object now = get(words, "sentence");
		assertNotNull(now);
		@SuppressWarnings("unchecked")
		List<Object> cards = (List<Object>) get(words, "cards");
		int own = 0, cut = 0;
		double lowestOld = Double.POSITIVE_INFINITY, highestNew = Double.NEGATIVE_INFINITY;
		for (Object c : cards) {
			double y = ((Vec3) get(c, "pos")).y;
			if (get(c, "of") != now) {
				assertTrue((long) get(c, "cutAt") >= 0, "an old word of the line is cut");
				assertEquals(0.1f, (float) get(c, "cutFor"), 1e-6);
				cut++;
				lowestOld = Math.min(lowestOld, y);
			} else {
				own++;
				highestNew = Math.max(highestNew, y);
			}
		}
		assertTrue(cut > 0, "old words were there");
		assertEquals(1, own, "the buried piece is the first of the new sentence");
		assertTrue(highestNew > lowestOld, "the new sentence starts above where the old rows ended");
	}

	@Test
	void theWholeLineIsMeasuredOnlyWhenTheLineFlows() {
		assertEquals(0, measuredLine(false, false)[0], "a line that doesn't flow never needs its whole width");
		assertEquals(1, measuredLine(true, false)[0], "a flowing line measures its whole width once, not per word");
	}

	@Test
	void afterAFontReloadTheWordsStillToComeAreMeasuredAgain() {
		int[] steady = measuredLine(false, false);
		assertTrue(steady[1] > 0, "the reversed stretch is measured with the line");
		assertEquals(steady[1], steady[2], "no reload: the second update measures nothing again");
		int[] reloaded = measuredLine(false, true);
		assertTrue(reloaded[2] > reloaded[1], "a reload during the line measures the words again");
	}
}
