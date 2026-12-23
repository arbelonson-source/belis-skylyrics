package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import dev.beli.skylyrics.SameOnEveryVersion;

/**
 * The painted skies (Synthwave, Moonlight) are built in layers: a dome with the plain colours of the sky, and nearer
 * pieces over it where the sky has more to show (the Synthwave sun's glow and the dark swirl overhead, the moon's glow
 * and the band of clouds round the horizon), each painting the finished colours. At full strength the nearer piece
 * simply covers what is behind it. Below full strength (at dusk and dawn, while the sky fades in or out, in rain, at a
 * Strength under 70% or with the sky pulse) every layer is as see-through as the sky is faded, and where two lay on top
 * of each other they added up: at half strength the sky was half see-through in the open but only a quarter round the
 * sun, overhead and below 15 degrees, with a hard edge where each piece ended (a big circle round the sun and overhead
 * on Synthwave, a line all round the horizon and a circle round the moon on Moonlight). The sky must be equally
 * see-through everywhere: as see-through as it is faded.
 * <p>
 * Left out: the stars, the Synthwave sun's face and the moon itself, small shapes of their own drawn over the sky.
 */
@SameOnEveryVersion
class PaintedSkyEvenFadeTest {
	private static final float RADIUS = 100, PIXEL = 0.0012f;

	private interface Sky {
		void draw(SkyCanvas c, float level);
	}

	@Test
	void synthwaveIsEquallySeeThroughEverywhereAsItFades() {
		SynthwaveSky sky = new SynthwaveSky();
		SkyCanvas.SkyFrame sun = new SkyCanvas.SkyFrame().aim(SynthwaveSky.SUN_YAW, SynthwaveSky.SUN_ELEV);
		check("Synthwave", (c, level) -> sky.draw(c, RADIUS, 0, level, 0, PIXEL), SynthwaveSky.STAR_X, SynthwaveSky.STAR_Y,
				SynthwaveSky.STAR_Z, SynthwaveSky.STAR_ALPHA, sun, SynthwaveSky.SUN_RADIUS);
	}

	@Test
	void moonlightIsEquallySeeThroughEverywhereAsItFades() {
		MoonlitSky sky = new MoonlitSky();
		SkyCanvas.SkyFrame moon = new SkyCanvas.SkyFrame().aim(MoonlitSky.MOON_YAW, MoonlitSky.MOON_ELEV);
		check("Moonlight", (c, level) -> sky.draw(c, RADIUS, 0, level, 0, PIXEL), MoonlitSky.STAR_X, MoonlitSky.STAR_Y,
				MoonlitSky.STAR_Z, MoonlitSky.STAR_ALPHA, moon, MoonlitSky.MOON_RADIUS);
	}

	/**
	 * Below the horizon the sky fades out over three degrees, and that must look alike all round. Under the Synthwave sun it
	 * did not: there the sun's glow and halo reach below the horizon, and they were left over the dome, two layers adding up.
	 * So once the circle round the sun above the horizon was gone, a lighter strip was left under the sun (at a Strength of
	 * 0.35, at dusk, and fainter at full strength too). Its top was a straight line along the horizon and its ends stood
	 * upright where the circle had been. Each direction here, from just above the land to just above the horizon, must be
	 * as see-through as the one opposite at the same height.
	 */
	@Test
	void justBelowTheHorizonTheSkiesFadeOutAlikeAllRound() {
		SynthwaveSky synthwave = new SynthwaveSky();
		lowAllRound("Synthwave", (c, level) -> synthwave.draw(c, RADIUS, 0, level, 0, PIXEL), SynthwaveSky.STAR_X, SynthwaveSky.STAR_Y,
				SynthwaveSky.STAR_Z, SynthwaveSky.STAR_ALPHA, new SkyCanvas.SkyFrame().aim(SynthwaveSky.SUN_YAW, SynthwaveSky.SUN_ELEV),
				SynthwaveSky.SUN_RADIUS);
		MoonlitSky moonlight = new MoonlitSky();
		lowAllRound("Moonlight", (c, level) -> moonlight.draw(c, RADIUS, 0, level, 0, PIXEL), MoonlitSky.STAR_X, MoonlitSky.STAR_Y,
				MoonlitSky.STAR_Z, MoonlitSky.STAR_ALPHA, new SkyCanvas.SkyFrame().aim(MoonlitSky.MOON_YAW, MoonlitSky.MOON_ELEV),
				MoonlitSky.MOON_RADIUS);
	}

	private static void lowAllRound(String name, Sky sky, float[] starX, float[] starY, float[] starZ, float[] starAlpha,
			SkyCanvas.SkyFrame disc, float discRadius) {
		double discCos = Math.cos(Math.toRadians(discRadius * 1.15));
		// At night at a Strength of 0.35, at dusk at the usual Strength, and at full strength
		for (float level : new float[] {0.5f, 0.2f, 1}) {
			SkyPicture picture = new SkyPicture();
			sky.draw(picture, level);
			List<String> wrong = new ArrayList<>();
			int looked = 0;
			for (double elev = -2.93; elev < 3; elev += 0.137) {
				for (double yaw = -179.3; yaw < 0; yaw += 0.913) {
					double[] d = SkyPicture.direction(yaw, elev), o = SkyPicture.direction(yaw + 180, elev);
					if (leftOut(d, starX, starY, starZ, starAlpha, disc, discCos) || leftOut(o, starX, starY, starZ, starAlpha, disc, discCos)) {
						continue;
					}
					looked++;
					double here = picture.look(d[0], d[1], d[2])[0], there = picture.look(o[0], o[1], o[2])[0];
					if (Math.abs(here - there) > 0.006) {
						wrong.add(String.format("yaw %.1f height %.2f: %.3f, opposite %.3f", yaw, elev, here, there));
					}
				}
			}
			assertTrue(wrong.isEmpty(), String.format("%s at %.2f of its strength must fade out below the horizon alike all round, but "
					+ "%d of %d directions are not as see-through as the one opposite, e.g. %s", name, level, wrong.size(), looked,
					wrong.subList(0, Math.min(8, wrong.size()))));
		}
	}

	/** Whether {@code d} is on the sun or the moon, or on a star: small shapes of their own drawn over the sky. */
	private static boolean leftOut(double[] d, float[] starX, float[] starY, float[] starZ, float[] starAlpha, SkyCanvas.SkyFrame disc,
			double discCos) {
		if (d[0] * disc.dx + d[1] * disc.dy + d[2] * disc.dz > discCos) {
			return true;
		}
		for (int i = 0; i < starX.length; i++) {
			if (starAlpha[i] > 0 && d[0] * starX[i] + d[1] * starY[i] + d[2] * starZ[i] > 0.9999) {
				return true;
			}
		}
		return false;
	}

	/**
	 * At full strength each nearer layer hid what it was drawn over, so leaving that out must not change the picture: every
	 * direction above the horizon looks as it did with the whole layers, to a level of each colour (the new corners' colours
	 * are rounded), and nothing behind shows through. Left out: the Synthwave sun's disc. Its glow, behind the striped face,
	 * reaches below the horizon, and its quads there faded a little above the horizon too; split at the horizon they no longer
	 * do, which shows only through the gaps between the stripes at the bottom of a sun touching the horizon (and by up to
	 * four levels of colour in the glow beside it, within a degree of the horizon). Below the horizon the Synthwave sky does
	 * not look as it did under the sun: the glow there no longer adds up with the dome behind it (see
	 * {@link #justBelowTheHorizonTheSkiesFadeOutAlikeAllRound}).
	 */
	@Test
	void atFullStrengthTheSkiesLookAsTheyDid() {
		float cos = 1, sin = 0;
		SkyPicture whole = new SkyPicture(), cut = new SkyPicture();
		// As the old code drew the whole layers, and as the sky draws them now
		whole.fadeBelowHorizon(SynthwaveSky.HORIZON_FADE);
		cut.fadeBelowHorizonEvenly(SynthwaveSky.HORIZON_FADE);
		SynthwaveSky.DOME_WHOLE.draw(whole, cos, sin, RADIUS * SynthwaveSky.DOME, 1);
		SynthwaveSky.SWIRL_WHOLE.draw(whole, cos, sin, RADIUS * SynthwaveSky.SWIRL, 1);
		SynthwaveSky.SUN_WHOLE.draw(whole, cos, sin, RADIUS * SynthwaveSky.SUN_SKY, 1);
		SynthwaveSky.DOME_MESH.draw(cut, cos, sin, RADIUS * SynthwaveSky.DOME, 1);
		SynthwaveSky.SWIRL_MESH.draw(cut, cos, sin, RADIUS * SynthwaveSky.SWIRL, 1);
		SynthwaveSky.SUN_MESH.draw(cut, cos, sin, RADIUS * SynthwaveSky.SUN_SKY, 1);
		same("Synthwave", whole, cut, new SkyCanvas.SkyFrame().aim(SynthwaveSky.SUN_YAW, SynthwaveSky.SUN_ELEV), SynthwaveSky.SUN_RADIUS);

		MoonlitSky sky = new MoonlitSky();
		whole = new SkyPicture();
		cut = new SkyPicture();
		for (SkyPicture p : new SkyPicture[] {whole, cut}) {
			p.fadeBelowHorizon(MoonlitSky.HORIZON_FADE);
		}
		MoonlitSky.DOME_WHOLE.draw(whole, cos, sin, RADIUS * MoonlitSky.DOME, 1);
		MoonlitSky.GLOW_WHOLE.draw(whole, cos, sin, RADIUS * MoonlitSky.GLOW_SKY, 1);
		MoonlitSky.DOME_MESH.draw(cut, cos, sin, RADIUS * MoonlitSky.DOME, 1);
		MoonlitSky.GLOW_MESH.draw(cut, cos, sin, RADIUS * MoonlitSky.GLOW_SKY, 1);
		for (SkyPicture p : new SkyPicture[] {whole, cut}) {
			sky.clouds.draw(p, cos, sin, RADIUS * MoonlitSky.CLOUDS, 1);
			MoonlitSky.DISC_MESH.draw(p, cos, sin, RADIUS * MoonlitSky.DISC, 1);
		}
		same("Moonlight", whole, cut, null, 0);
	}

	/** Fails unless {@code whole} and {@code cut} look the same everywhere above the horizon, but within {@code discRadius} degrees of {@code disc}. */
	private static void same(String name, SkyPicture whole, SkyPicture cut, SkyCanvas.SkyFrame disc, float discRadius) {
		List<String> wrong = new ArrayList<>();
		int looked = 0;
		double discCos = Math.cos(Math.toRadians(discRadius * 1.05));
		for (double elev = 0.237; elev < 89; elev += 0.913) {
			for (double yaw = -179.77; yaw < 180; yaw += 2.371) {
				double[] d = SkyPicture.direction(yaw, elev);
				if (disc != null && d[0] * disc.dx + d[1] * disc.dy + d[2] * disc.dz > discCos) {
					continue;
				}
				double[] was = whole.look(d[0], d[1], d[2]), now = cut.look(d[0], d[1], d[2]);
				looked++;
				double off = Math.max(Math.abs(was[1] - now[1]), Math.max(Math.abs(was[2] - now[2]), Math.abs(was[3] - now[3])));
				// In the lowest degree the glow's quads that reach below the horizon faded a little above it too: a few levels there
				if (off > (elev < 1 ? 4.01 : 1.01) || Math.abs(was[0] - now[0]) > 0.002) {
					wrong.add(String.format("yaw %.1f height %.1f: was %.3f opaque %.0f %.0f %.0f, now %.3f %.0f %.0f %.0f", yaw, elev,
							was[0], was[1], was[2], was[3], now[0], now[1], now[2], now[3]));
				}
			}
		}
		assertTrue(wrong.isEmpty(), String.format("%s at full strength must look as it did, but %d of %d directions do not, e.g. %s",
				name, wrong.size(), looked, wrong.subList(0, Math.min(8, wrong.size()))));
	}

	private static void check(String name, Sky sky, float[] starX, float[] starY, float[] starZ, float[] starAlpha,
			SkyCanvas.SkyFrame disc, float discRadius) {
		double discCos = Math.cos(Math.toRadians(discRadius * 1.15));
		for (float level : new float[] {0.25f, 0.5f, 0.8f}) {
			SkyPicture picture = new SkyPicture();
			sky.draw(picture, level);
			double want = Math.round(level * 255) / 255.0;
			List<String> wrong = new ArrayList<>();
			int looked = 0;
			// Steps that never land on a shape's edge: the skies' corners sit on whole and half degrees
			for (double elev = 0.437; elev < 88; elev += 2.131) {
				for (double yaw = -179.61; yaw < 180; yaw += 3.713) {
					double[] d = SkyPicture.direction(yaw, elev);
					if (leftOut(d, starX, starY, starZ, starAlpha, disc, discCos)) {
						continue;
					}
					looked++;
					double cover = picture.look(d[0], d[1], d[2])[0];
					if (Math.abs(cover - want) > 0.002) {
						wrong.add(String.format("yaw %.1f height %.1f: %.3f", yaw, elev, cover));
					}
				}
			}
			assertTrue(wrong.isEmpty(), String.format("%s at %.2f of its strength must be %.3f opaque everywhere, but %d of %d "
					+ "directions are not, e.g. %s", name, level, want, wrong.size(), looked, wrong.subList(0, Math.min(8, wrong.size()))));
		}
	}
}
