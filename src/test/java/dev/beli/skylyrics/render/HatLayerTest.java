package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class HatLayerTest {
	@Test
	void theHatFlaresWhenALineStartsAndSettlesAfter() {
		float rest = HatLayer.brightness(10f);
		assertEquals(HatLayer.REST, rest, 1e-4);
		assertTrue(HatLayer.brightness(0.1f) > rest, "a new line brightens the hat");
		assertTrue(HatLayer.brightness(0.1f) <= HatLayer.REST + HatLayer.FLARE + 1e-4f, "never brighter than a full flare");
	}

	@Test
	void withoutPulsingTheHatStaysSteady() {
		assertTrue(HatLayer.brightness(Float.NaN) > HatLayer.REST);
	}

	@Test
	void theTopHatSitsOnTheHeadAndItsBrimClearsTheCorners() {
		assertTrue(HatLayer.TOP_HAT_BRIM_Y < -0.53f, "above the head's outer layer");
		assertTrue(HatLayer.TOP_HAT_BRIM > 0.375f, "wider than the corners of the head's outer layer");
		assertTrue(HatLayer.TOP_HAT_RADIUS < HatLayer.TOP_HAT_BRIM);
	}

	@Test
	void theConicalHatIsWidestAtItsBrimAndComesToAPoint() {
		assertEquals(HatLayer.CONE_BRIM, HatLayer.coneRadius(HatLayer.CONE_BASE), 1e-5);
		assertEquals(0, HatLayer.coneRadius(HatLayer.CONE_APEX), 1e-5);
		float mid = HatLayer.coneRadius((HatLayer.CONE_BASE + HatLayer.CONE_APEX) / 2);
		assertTrue(mid > 0 && mid < HatLayer.CONE_BRIM);
		assertTrue(HatLayer.coneRadius(-0.53f) > 0.375f, "the brim clears the corners of the head's outer layer");
	}

	@Test
	void theHeadbandRunsFromEarToEarOverTheTop() {
		float[] left = HatLayer.bandPoint(0, 0.3f, 0.35f), top = HatLayer.bandPoint((float) Math.PI / 2, 0.3f, 0.35f);
		float[] right = HatLayer.bandPoint((float) Math.PI, 0.3f, 0.35f);
		assertEquals(0.3f, left[0], 1e-3);
		assertEquals(-0.3f, right[0], 1e-3);
		assertEquals(left[1], right[1], 1e-3);
		assertTrue(top[1] < -0.53f, "over the head's outer layer");
		assertEquals(-1, top[3], 1e-3, "the band faces up at the top");
		assertEquals(1, left[2], 1e-3, "and outwards at the ears");
	}

	@Test
	void catEarsAreMirroredAndPointUpAndOut() {
		float[] left = HatLayer.ear(-1), right = HatLayer.ear(1);
		assertEquals(-left[2], right[2], 1e-6);
		assertTrue(right[2] > (right[0] + right[1]) / 2);
		assertTrue(right[3] < -0.5f);
		assertTrue(left[1] < right[0]);
	}

	@Test
	void thePumpkinGrinIsMirroredCurvesUpAndHasTeeth() {
		float[] left = HatLayer.grinColumn(0), middle = HatLayer.grinColumn(2), right = HatLayer.grinColumn(4);
		assertEquals(-left[0], right[1], 1e-5f);
		assertEquals(left[2], right[3], 1e-5f);
		assertTrue(left[2] < middle[2], "the corners sit higher than the middle");
		for (int k = 0; k < 5; k++) {
			float[] g = HatLayer.grinColumn(k);
			assertTrue(g[4] - g[2] > 0.02f && g[5] - g[3] > 0.02f, "every slice stays open, teeth and all");
			if (k > 0) {
				assertEquals(HatLayer.grinColumn(k - 1)[1], g[0], 1e-5f);
			}
		}
		assertTrue(HatLayer.grinColumn(1)[2] > HatLayer.grinColumn(0)[3], "a tooth hangs down from the top");
		assertTrue(middle[4] < HatLayer.grinColumn(1)[5], "a tooth stands up in the middle");
	}

	@Test
	void hornsGrowOutOfTheHeadAndCurlUpAndOut() {
		for (float side : new float[] {-1, 1}) {
			float[][] h = HatLayer.horn(side);
			float[] base = h[0], tip = h[HatLayer.HORN_STEPS];
			assertTrue(base[1] > -0.53f, "the base hides inside the head's outer layer");
			assertTrue(tip[1] < base[1] - 0.2f, "the tip stands well above the head");
			assertTrue(tip[0] * side > base[0] * side, "each horn leans out to its own side");
			assertTrue(tip[3] < base[3], "the horn narrows to its tip");
			assertTrue(tip[4] * side < 0, "the tip curls back in");
		}
	}

	@Test
	void theMusicNotesClockStartsOverWithoutAJump() {
		for (float speed : new float[] {HatLayer.NOTE_ORBIT, HatLayer.NOTE_BOB_SPEED, HatLayer.NOTE_SWAY_SPEED}) {
			assertEquals(0, Math.IEEEremainder(HatLayer.NOTE_LOOP * speed, 2 * Math.PI), 1e-5, "full turns at speed " + speed);
		}
	}

	@Test
	void theFlowerCrownSitsOnTopOfTheHead() {
		// A skin's hat layer reaches half a pixel past the head; the vine has to sit clear of it
		assertTrue(HatLayer.FLOWER_Y < -0.5f - 0.5f / 16, "the vine sits above the hat layer");
		assertTrue(HatLayer.FLOWER_VINE > 0.25f && HatLayer.FLOWER_RADIUS > HatLayer.FLOWER_VINE, "the flowers ring the head");
		assertTrue(HatLayer.PETAL_OUT > HatLayer.PETAL_IN && HatLayer.PETAL_WIDE > HatLayer.PETAL_NARROW, "petals widen outwards");
		assertTrue(HatLayer.FLOWER_HEART > HatLayer.PETAL_IN, "the heart covers where the petals meet");
	}

	@Test
	void thePropellerTurnsSteadilyAndWhirlsWhenALineStarts() {
		float calm = HatLayer.propellerTurn(0, 0.05f, 10f);
		float whirl = HatLayer.propellerTurn(0, 0.05f, LyricsRenderer.PULSE_RISE);
		assertTrue(calm > 0, "it always turns a little");
		assertEquals(calm * (1 + HatLayer.PROP_BOOST), whirl, 1e-4, "a new line spins it up");
		assertEquals(HatLayer.propellerTurn(0, 0.1f, 10f), HatLayer.propellerTurn(0, 30, 10f), 1e-6,
				"a long pause never makes it jump");
		float a = 0;
		for (int i = 0; i < 10_000; i++) {
			a = HatLayer.propellerTurn(a, 0.05f, LyricsRenderer.PULSE_RISE);
		}
		assertTrue(a >= 0 && a < 2 * Math.PI, "the angle stays within one turn");
	}

	@Test
	void changingTheMotionSettingNeverMakesASpinJump() {
		float a = 0;
		for (int i = 0; i < 200; i++) {
			a = HatLayer.spinTurn(a, 0.016f, HatLayer.FLOWER_SPIN, 1);
		}
		float before = a;
		float after = HatLayer.spinTurn(a, 0.016f, HatLayer.FLOWER_SPIN, 0);
		assertEquals(before, after, 1e-6, "with motion off it simply stops where it is");
		float again = HatLayer.spinTurn(after, 0.016f, HatLayer.FLOWER_SPIN, 0.5f);
		assertEquals(HatLayer.FLOWER_SPIN * 0.5f * 0.016f, again - after, 1e-6, "and resumes from there at the new speed");
		assertEquals(0.0f, HatLayer.spinTurn(0, 0, HatLayer.NOTE_ORBIT, 1), 0);
		assertEquals(HatLayer.spinTurn(0, 0.1f, HatLayer.NOTE_ORBIT, 1), HatLayer.spinTurn(0, 30, HatLayer.NOTE_ORBIT, 1), 1e-6,
				"a long pause never makes it jump");
	}

	@Test
	void withoutPulsingThePropellerTurnsAtItsRestingSpeed() {
		assertEquals(HatLayer.PROP_SPIN * 0.05f, HatLayer.propellerTurn(0, 0.05f, Float.NaN), 1e-6);
		assertEquals(HatLayer.propellerTurn(0, 0.05f, 10f), HatLayer.propellerTurn(0, 0.05f, Float.NaN), 1e-6,
				"no faster than the pulsing hat between lines");
	}

	@Test
	void withoutFlaresTheAntennaeFlowersAndNotesStayAtTheirRestingSize() {
		for (float amount : new float[] {HatLayer.ANTENNA_POP, HatLayer.FLOWER_POP, HatLayer.NOTE_POP}) {
			assertEquals(1, HatLayer.swell(10f, amount), 1e-6, "between lines");
			assertEquals(1 + amount, HatLayer.swell(LyricsRenderer.PULSE_RISE, amount), 1e-4, "a new line swells it fully");
			// Glow with the lyrics off, or Hide Lightning Flashes on, hands over NaN: no swell at all, not half of one
			assertEquals(1, HatLayer.swell(Float.NaN, amount), 1e-6, "no flares, swell " + amount);
		}
	}

	@Test
	void thePropellerCapSitsOnTheHeadWithItsPeakOverTheFace() {
		assertTrue(HatLayer.CAP_Y < -0.5f - 0.5f / 16, "the cap sits above a skin's hat layer");
		assertTrue(HatLayer.CAP_RADIUS > 0.25f * Math.sqrt(2) * 0.85f, "the cap covers the top of the head");
		assertTrue(Math.sin(HatLayer.PEAK_ANGLE) < -0.99, "the peak points the way the face does (-z)");
		assertTrue(HatLayer.BLADE > HatLayer.HUB && HatLayer.BLADE_TIP > HatLayer.BLADE_ROOT, "blades reach out and widen");
	}

	@Test
	void antennaeStandOnTopOfTheHead() {
		assertTrue(HatLayer.ANTENNA_X + HatLayer.ANTENNA_STALK < 0.25f, "the stalks start on the head, not beside it");
		assertTrue(HatLayer.ANTENNA_LENGTH > 2 * HatLayer.ANTENNA_BALL, "the balls sit well above the head");
	}

	@Test
	void everyHatMotionFitsTheClockLoopSoNothingJumpsWhenItWraps() {
		float[] speeds = {HatLayer.NOTE_ORBIT, HatLayer.NOTE_BOB_SPEED, HatLayer.NOTE_SWAY_SPEED, HatLayer.ANTENNA_WOBBLE_SPEED,
				HatLayer.FLOWER_SPIN};
		for (float speed : speeds) {
			double turns = speed * HatLayer.NOTE_LOOP / (2 * Math.PI);
			org.junit.jupiter.api.Assertions.assertEquals(Math.rint(turns), turns, 1e-3, "speed " + speed);
		}
	}

	@Test
	void anEmptyHeadLeavesTheHatAtNormalSize() {
		assertFalse(HatLayer.headCovered(true, true, false));
		assertEquals(1f, HatLayer.hatScale(false), 0f);
	}

	@Test
	void armorAPumpkinOrASkullOnTheHeadCountsAsWorn() {
		assertTrue(HatLayer.headCovered(false, true, false), "a helmet");
		assertTrue(HatLayer.headCovered(true, false, false), "a carved pumpkin or other block on the head");
		assertTrue(HatLayer.headCovered(true, true, true), "a player head or mob skull");
		assertEquals(HatLayer.WORN_HEAD_SCALE, HatLayer.hatScale(true), 0f);
	}

	@Test
	void theWornHeadScaleLiftsEveryHatClearOfAHelmet() {
		float helmetTop = -0.5625f, helmetHalf = 0.3125f, c = HatLayer.HEAD_CENTER, s = HatLayer.hatScale(true);
		for (float y : new float[] {HatLayer.TOP_HAT_BRIM_Y, HatLayer.CAP_Y, HatLayer.FLOWER_Y}) {
			assertTrue(c + (y - c) * s < helmetTop - 0.005f, "a hat at y=" + y + " sits above the helmet");
		}
		assertTrue(HatLayer.PUMPKIN_HALF * s > helmetHalf + 0.03f, "the pumpkin hat is clear of a helmet's sides");
		assertTrue(HatLayer.LENS_Z * s < -helmetHalf - 0.01f, "the shades are in front of the helmet's face");
		assertTrue(s < 1.3f, "not so big it looks wrong");
	}

	@Test
	void everyHatSitsOutsideAWornMobHeadOrPlayerHead() {
		// Minecraft draws a worn mob head or player head as the head made 1.1875 times as big from the neck: its top is 8
		// pixels up, and a player head's outer layer reaches a quarter pixel further up and out. That is higher than a helmet.
		float px = 1.1875f / 16, top = -8.25f * px, half = 4.25f * px;
		float c = HatLayer.hatPivot(true), s = HatLayer.hatScale(true, true);
		for (float y : new float[] {HatLayer.TOP_HAT_BRIM_Y, HatLayer.CAP_Y, HatLayer.FLOWER_Y}) {
			assertTrue(c + (y - c) * s < top - 0.005f, "a hat at y=" + y + " sits above a worn player head, at " + (c + (y - c) * s));
		}
		assertTrue(HatLayer.PUMPKIN_HALF * s > half + 0.03f, "the pumpkin hat is clear of its sides");
		assertTrue(HatLayer.LENS_Z * s < -half - 0.01f, "the shades are in front of its face");
		assertTrue(HatLayer.CUP_IN * s > half, "the headphones' ear cups are outside its sides");
		assertTrue(s < 1.3f, "not so big it looks wrong");
	}
}
