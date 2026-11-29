package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import org.junit.jupiter.api.Test;

/**
 * Turning Shooting stars off at night (the mod's own settings leave the sky in view) lets a streak already crossing the
 * sky finish its flight and fade as it always does, like the other sky settings fade instead of cutting. On main it
 * vanished in the very next frame. No new one starts once the setting is off.
 */
class ShootingStarsOffTest {
	private static final float FRAME = 1 / 60f;

	@Test
	void aShootingStarInFlightFinishesAfterTheSettingGoesOff() throws Exception {
		SkyEffects sky = new SkyEffects(null, null, null, null);
		float[] age = (float[]) field(sky, "meteorAge"), life = (float[]) field(sky, "meteorLife");
		for (int i = 0; i < age.length; i++) {
			age[i] = life[i] = 1; // finished
		}
		// One streak a third of the way through its flight
		life[0] = 0.9f;
		age[0] = 0.3f;
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.shootingStars = false;
		step(sky, cfg);
		assertEquals(1, (int) field(sky, "meteorsAlive"), "a frame after turning them off the streak is still there");
		assertEquals(0.3f + FRAME, age[0], 1e-6f, "and it flies on");
		int frames = 1;
		while ((int) field(sky, "meteorsAlive") > 0 && frames < 600) {
			step(sky, cfg);
			frames++;
		}
		// What is left of its flight: 0.6 s, the last 0.35 of it fading out as always
		assertEquals(36, frames, 2, "then it is gone, at the end of its own flight");
		assertTrue(SkyEffects.meteorEnvelope(life[0] - FRAME, life[0]) < 0.01f, "having faded out by then");
		for (int i = 0; i < 600; i++) {
			step(sky, cfg);
			assertEquals(0, (int) field(sky, "meteorsAlive"), "no new one starts while the setting is off");
		}
	}

	@Test
	void aHiddenSkyStillDropsItsShootingStars() throws Exception {
		SkyEffects sky = new SkyEffects(null, null, null, null);
		float[] age = (float[]) field(sky, "meteorAge"), life = (float[]) field(sky, "meteorLife");
		life[0] = 0.9f;
		age[0] = 0.3f;
		sky.hideSky();
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		cfg.shootingStars = false;
		step(sky, cfg);
		assertEquals(0, (int) field(sky, "meteorsAlive"), "after the sky was hidden none resumes mid-flight");
	}

	private static void step(SkyEffects sky, SkyLyricsConfig cfg) throws Exception {
		Method update = SkyEffects.class.getDeclaredMethod("updateMeteors", SkyLyricsConfig.class, float.class);
		update.setAccessible(true);
		update.invoke(sky, cfg, FRAME);
	}

	private static Object field(Object o, String name) throws Exception {
		Field f = o.getClass().getDeclaredField(name);
		f.setAccessible(true);
		return f.get(o);
	}
}
