package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.Wcag;
import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.config.Themes;
import dev.beli.skylyrics.config.Themes.Theme;

/** What Minimal and Retro really draw by day: darker near noon so it reads on the bright sky, as before at any other time. */
class NoonInkTest {
	private static final int NOON_SKY = 0x78A7FF;
	private static final float SUNSET = LyricsRenderer.daylight(0f, 0f), NIGHT = LyricsRenderer.daylight(-1f, 0f);

	/** One letter as drawn: its colour, how opaque, and whether it got the drop shadow. */
	private record Letter(int rgb, int alpha, boolean shadow) {
		double onNoonSky() {
			float a = alpha / 255f;
			return Wcag.ratio(LyricsRenderer.mix(NOON_SKY, rgb, a), NOON_SKY);
		}
	}

	private static final class Looking implements LyricsRenderer.Canvas {
		final List<Letter> letters = new ArrayList<>();

		@Override
		public void push(float x, float y, float scale, float angle) {
		}

		@Override
		public void pop() {
		}

		@Override
		public void letters(float x, float y, FormattedCharSequence seq, boolean shadow, int argb, int behind) {
			seq.accept((i, style, cp) -> {
				if (cp != ' ') {
					letters.add(new Letter(style.getColor().getValue(), argb >>> 24, shadow));
				}
				return true;
			});
		}
	}

	@TempDir
	Path dir;

	@AfterEach
	void forget() throws Exception {
		RendererRig.forgetConfig();
	}

	private static Theme theme(String id) {
		return Themes.ALL.stream().filter(t -> t.id().equals(id)).findFirst().orElseThrow();
	}

	/** The letters of one frame halfway through a line, in the look's own colour. */
	private List<Letter> drawn(SkyLyricsConfig cfg, float day) throws Exception {
		return drawn(cfg, day, 1f);
	}

	/** As {@link #drawn(SkyLyricsConfig, float)}, with the camera seeing {@code view} of the open sky (0 under a roof). */
	private List<Letter> drawn(SkyLyricsConfig cfg, float day, float view) throws Exception {
		try (RendererRig rig = new RendererRig(cfg, dir)) {
			rig.rgb = cfg.color;
			rig.show(RendererRig.song(1, 3));
			rig.daylight(day);
			rig.skyView(view);
			rig.frame(5100);
			rig.now += 2_000_000_000L;
			Looking look = new Looking();
			rig.canvas = look;
			// The same moment of the singing as before Lines took off the lead (LEAD_MS), so the same letters are sung
			rig.frame(6900 + LyricsRenderer.LEAD_MS);
			assertFalse(look.letters.isEmpty(), "nothing drawn");
			return look.letters;
		}
	}

	@Test
	void minimalSungWordsReadAtNoon() throws Exception {
		List<Letter> noon = drawn(theme("minimal").preview(), 1f);
		List<Letter> sung = noon.stream().filter(l -> !l.shadow()).toList();
		assertFalse(sung.isEmpty(), "no darkened letters");
		for (Letter l : sung) {
			assertTrue(l.onNoonSky() >= Wcag.TEXT, l + " reads " + l.onNoonSky());
		}
		// The words still to come stay pale, with their shadow
		assertTrue(noon.stream().anyMatch(l -> l.shadow() && Wcag.ratio(l.rgb(), 0) > 10), noon.toString());
	}

	@Test
	void retroSungAndNextWordsReadAtNoon() throws Exception {
		List<Letter> noon = drawn(theme("retro").preview(), 1f);
		for (Letter l : noon) {
			// A word still fading in is on its way; the rest, the faint next word included, must read
			if (l.alpha() >= Math.round(LyricsRenderer.NEXT_ALPHA_NOON * 255)) {
				assertTrue(l.onNoonSky() >= Wcag.TEXT, l + " reads " + l.onNoonSky());
				assertTrue((l.rgb() >> 8 & 0xFF) > (l.rgb() >> 16 & 0xFF), "still green: " + l);
			}
			assertFalse(l.shadow(), l.toString());
		}
		int next = Math.round(LyricsRenderer.NEXT_ALPHA_NOON * 255);
		assertTrue(noon.stream().anyMatch(l -> l.alpha() == next), "the next word: " + noon);
	}

	@Test
	void sunsetAndNightAreDrawnAsInTheLooksThemselves() throws Exception {
		for (String id : new String[] {"minimal", "retro"}) {
			for (float day : new float[] {SUNSET, NIGHT, LyricsRenderer.BACKDROP, LyricsRenderer.daylight(1f, 1f)}) {
				SkyLyricsConfig look = theme(id).preview();
				// The same settings but not that look any more (a colour one step off), so no darkening can touch them
				SkyLyricsConfig custom = theme(id).preview();
				custom.color = look.color - 1;
				List<Letter> a = drawn(look, day), b = drawn(custom, day);
				assertEquals(b.size(), a.size(), id + " " + day);
				for (int i = 0; i < a.size(); i++) {
					Letter x = a.get(i), y = b.get(i);
					assertTrue(Wcag.ratio(x.rgb(), y.rgb()) < 1.05, id + " " + day + ": " + x + " was " + y);
					assertEquals(y.alpha(), x.alpha(), id + " " + day);
					assertTrue(x.shadow() && y.shadow(), id + " " + day);
				}
			}
		}
	}

	@Test
	void underARoofAtNoonTheWordsAreDrawnAsInTheLookItself() throws Exception {
		// Under a stone roof or in a cave at noon the screen is dark: near-black words without their shadow vanished there
		for (String id : new String[] {"minimal", "retro"}) {
			SkyLyricsConfig look = theme(id).preview();
			SkyLyricsConfig custom = theme(id).preview();
			custom.color = look.color - 1;
			List<Letter> a = drawn(look, 1f, 0f), b = drawn(custom, 1f, 0f);
			assertEquals(b.size(), a.size(), id);
			for (int i = 0; i < a.size(); i++) {
				Letter x = a.get(i), y = b.get(i);
				assertTrue(Wcag.ratio(x.rgb(), y.rgb()) < 1.05, id + ": " + x + " was " + y);
				assertTrue(x.shadow(), id + ": " + x);
			}
		}
	}

	@Test
	void halfTheSkyInViewDarkensLessAndKeepsTheShadow() throws Exception {
		// A doorway or the edge of a roof: lighter than under the open sky, and the letters keep their shadow
		List<Letter> open = drawn(theme("minimal").preview(), 1f, 1f), half = drawn(theme("minimal").preview(), 1f, 0.5f);
		assertEquals(open.size(), half.size());
		for (int i = 0; i < open.size(); i++) {
			assertTrue(Wcag.ratio(half.get(i).rgb(), 0) >= Wcag.ratio(open.get(i).rgb(), 0), half.get(i) + " vs " + open.get(i));
			assertTrue(half.get(i).shadow(), half.get(i).toString());
		}
		assertTrue(open.stream().anyMatch(l -> !l.shadow()), "the open sky still darkens: " + open);
	}

	@Test
	void theSkyInViewFollowsTheSkyLightAtTheCamera() {
		assertEquals(1f, LyricsRenderer.skyView(15), "open sky overhead");
		assertEquals(0f, LyricsRenderer.skyView(0), "a closed room or a cave");
		assertEquals(0f, LyricsRenderer.skyView(LyricsRenderer.OPEN_SKY_FROM));
		float last = 0;
		for (int light = 0; light <= 15; light++) {
			float now = LyricsRenderer.skyView(light);
			assertTrue(now >= last && now <= 1, "at sky light " + light);
			last = now;
		}
		assertEquals(LyricsRenderer.noonBlend(1f), LyricsRenderer.noonBlend(1f, 1f));
		assertEquals(0f, LyricsRenderer.noonBlend(1f, 0f));
		assertEquals(0f, LyricsRenderer.noonBlend(LyricsRenderer.daylight(0f, 0f), 1f), "sunset");
	}

	@Test
	void aCustomLookIsNotDarkened() throws Exception {
		SkyLyricsConfig cfg = theme("minimal").preview();
		cfg.color = 0xFFFFFE;
		for (Letter l : drawn(cfg, 1f)) {
			assertTrue(l.shadow() && Wcag.ratio(l.rgb(), 0) > 10, l.toString());
		}
	}

	@Test
	void theDarkeningComesInGraduallyNearNoonOnly() {
		assertEquals(0f, LyricsRenderer.noonBlend(NIGHT));
		assertEquals(0f, LyricsRenderer.noonBlend(SUNSET));
		assertEquals(0f, LyricsRenderer.noonBlend(LyricsRenderer.BACKDROP), "a painted sky");
		assertEquals(0f, LyricsRenderer.noonBlend(LyricsRenderer.daylight(1f, 1f)), "rain");
		assertEquals(0f, LyricsRenderer.noonBlend(LyricsRenderer.NOON_FROM));
		assertEquals(1f, LyricsRenderer.noonBlend(LyricsRenderer.NOON_FULL), 1e-6f);
		assertEquals(1f, LyricsRenderer.noonBlend(1f));
		float last = 0;
		for (int i = 0; i <= 1000; i++) {
			float now = LyricsRenderer.noonBlend(i / 1000f);
			assertTrue(now >= last && now - last <= 0.011f, "a jump at " + i / 1000f);
			last = now;
		}
	}

	@Test
	void savedMinimalAndRetroStillShowAsThemselves() {
		// 0.9.0 wrote these settings for them; the noon darkening changes none, so nobody's choice shows as Custom
		for (String id : new String[] {"minimal", "retro"}) {
			SkyLyricsConfig cfg = new SkyLyricsConfig();
			Themes.apply(theme(id), cfg);
			assertEquals(id.equals("minimal") ? 0xFFFFFF : 0x6BFF8E, cfg.color);
			assertEquals(0f, cfg.glow);
			assertSame(theme(id), Themes.active(cfg));
		}
	}
}
