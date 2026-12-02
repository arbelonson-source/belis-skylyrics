package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The sky's brightness frame by frame through a /time jump, rain and a change of dimension, without Minecraft. */
class SkyJumpTest {
	private static final float DT = 1 / 60f;

	/** The render loop's brightness chain, built from the same pieces SkyEffects.draw uses. */
	private static final class Sim {
		float presence = 1, stars = Float.NaN, stored = SkyEffects.NIGHT_STARS;
		float target = SkyEffects.NIGHT_STARS, rain = 0, last = Float.NaN;
		boolean open = true;
		float maxStep;

		float frame(float dt) {
			boolean on = SkyEffects.presenceTarget(true, false, open);
			presence = SkyEffects.presenceStep(presence, on, open, dt);
			float fade;
			if (SkyEffects.skyGone(presence, true, open)) {
				stars = Float.NaN;
				fade = 0;
			} else {
				// from 1.21.11 the game's own star value already dims with rain
				stars = SkyEffects.easeStars(stars, SkyEffects.STARS_DIM_WITH_RAIN ? target * (1 - rain) : target, dt);
				fade = SkyEffects.starVisibility(stars, rain, 1) * SkyEffects.smooth(presence);
			}
			if (!Float.isNaN(last)) {
				maxStep = Math.max(maxStep, Math.abs(fade - last));
			}
			last = fade;
			return fade;
		}

		float run(float seconds) {
			float f = 0;
			for (int i = 0; i < Math.round(seconds / DT); i++) {
				f = frame(DT);
			}
			return f;
		}
	}

	@Test
	void aTimeJumpFromNightToNoonAndBackFadesInSmallSteps() {
		Sim sim = new Sim();
		sim.run(2);
		assertEquals(1f, sim.last, 1e-4);
		sim.maxStep = 0;
		sim.target = 0;
		assertEquals(0f, sim.run(0.6f), 1e-4, "gone within the half second the ease takes");
		sim.target = SkyEffects.NIGHT_STARS;
		assertEquals(1f, sim.run(0.6f), 1e-4, "and back in the same time");
		assertTrue(sim.maxStep <= 2.1f * DT, "no frame jumps more than the ease allows: " + sim.maxStep);
	}

	@Test
	void aJumpInOneTickNightToNoonToMidnightNeverFlashes() {
		Sim sim = new Sim();
		sim.run(2);
		sim.maxStep = 0;
		sim.target = 0;
		sim.frame(DT);
		sim.target = SkyEffects.NIGHT_STARS;
		sim.run(0.7f);
		assertEquals(1f, sim.last, 1e-4);
		assertTrue(sim.maxStep <= 2.1f * DT, "" + sim.maxStep);
	}

	@Test
	void rainFadesTheSkyAndTheClearingBringsItBack() {
		Sim sim = new Sim();
		sim.run(2);
		sim.maxStep = 0;
		for (int tick = 0; tick < 100; tick++) {
			sim.rain = Math.min(1, sim.rain + 0.01f);
			sim.run(0.05f);
		}
		assertEquals(0f, sim.last, 1e-4);
		for (int tick = 0; tick < 100; tick++) {
			sim.rain = Math.max(0, sim.rain - 0.01f);
			sim.run(0.05f);
		}
		assertEquals(1f, sim.last, 1e-4);
		assertTrue(sim.maxStep < 0.05f, "" + sim.maxStep);
	}

	@Test
	void leavingAndReEnteringTheOverworldEndsAtTheOverworldValue() {
		Sim sim = new Sim();
		sim.run(2);
		sim.open = false;
		assertEquals(0f, sim.run(3), 0f);
		assertTrue(Float.isNaN(sim.stars), "the nether's star value is not kept");
		sim.open = true;
		sim.maxStep = 0;
		sim.run(0.05f);
		assertTrue(sim.last < 0.1f, "starts from nothing, not a pop");
		assertEquals(1f, sim.run(2), 1e-4);
		assertTrue(sim.maxStep < 0.1f, "" + sim.maxStep);
	}

	@Test
	void aQuickDipOutOfTheOverworldComesBackFadingInFromNothing() {
		Sim sim = new Sim();
		sim.run(2);
		sim.open = false;
		sim.run(0.3f);
		sim.open = true;
		sim.maxStep = 0;
		sim.frame(DT);
		assertTrue(sim.last < 0.05f, "no pop to " + sim.last + " after a short dive");
		sim.run(2);
		assertEquals(1f, sim.last, 1e-4);
	}
}
