package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.Wcag;
import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.config.SkyLyricsConfig.ColorMode;
import dev.beli.skylyrics.config.Themes;
import dev.beli.skylyrics.config.Themes.Theme;

/**
 * Every built-in look with a fixed word colour, read against the sky at noon, sunset and night: the words the way the
 * renderer colours them (the sung word is its "bright" shade by that time of day's daylight) and the edge it draws round them (the glow's halo, else the dark depth copy).
 * <p>
 * Rule: the words read when they beat the sky by 4.5 on their own, or when the edge does the work: words against edge
 * at least 4.5, and the edge or the words against the sky at least 3. Rainbow and album-colour looks have no fixed
 * colour and are left out. Painted night skies (synthwave, moonlight) are judged on the plain night sky too, as the
 * renderer gives them the dark halo of day.
 */
class ThemeSkyContrastTest {
	/** The sky the lyrics sit against: the sunset sky above the glow band (the orange strip at the horizon is below the lyrics). */
	private static final int NOON = 0x78A7FF, SUNSET = 0x4060A0, NIGHT = 0x000814;
	private static final String[] TIMES = {"noon", "sunset", "night"};
	private static final int[] SKIES = {NOON, SUNSET, NIGHT};
	private static final float[] DAYLIGHT = {LyricsRenderer.daylight(1f, 0f), LyricsRenderer.daylight(0f, 0f),
			LyricsRenderer.daylight(-1f, 0f)};

	/**
	 * Looks known to fall below the rule at noon: their built-in values are frozen by the v0.8.0 look test (a player who
	 * picked them then must still see them as that look), so they wait for a migration. A new look must not join them,
	 * and a fixed one must leave.
	 */
	private static final java.util.Set<String> KNOWN_BELOW = java.util.Set.of("minimal noon", "retro noon");

	record Row(String look, String time, String part, double plain, double edgeRatio, double edgeToSky, boolean ok) {
	}

	private static boolean reads(double plain, boolean edged, double toEdge, double edgeToSky) {
		return plain >= Wcag.TEXT || edged && toEdge >= Wcag.TEXT && (edgeToSky >= Wcag.LARGE || plain >= Wcag.LARGE);
	}

	static List<Row> rows() {
		List<Row> rows = new ArrayList<>();
		List<Theme> looks = new ArrayList<>(Themes.ALL);
		for (Theme t : looks) {
			SkyLyricsConfig cfg = t.preview();
			if (cfg.colorMode != ColorMode.FIXED) {
				continue;
			}
			for (int i = 0; i < SKIES.length; i++) {
				float day = DAYLIGHT[i];
				int sung = LyricsRenderer.mix(cfg.color, 0xFFFFFF, 0.55f - 0.08f * day);
				int edge = -1;
				if (cfg.glow > 0.01f) {
					int glow = cfg.glowPick ? cfg.glowColor : WorldWords.neon(cfg.color);
					edge = LyricsRenderer.mix(glow, 0x000000, 0.75f * day);
				} else if (cfg.depth) {
					edge = LyricsRenderer.depthDark(cfg.color, day);
				}
				// The word still to come is meant to be the dim one, so only the sung word (the look's colour at full strength) is held to the rule
				for (int part = 0; part < 1; part++) {
					int c = sung;
					double plain = Wcag.ratio(c, SKIES[i]);
					double toEdge = edge < 0 ? 0 : Wcag.ratio(c, edge);
					double edgeToSky = edge < 0 ? 0 : Wcag.ratio(edge, SKIES[i]);
					rows.add(new Row(t.id(), TIMES[i], part == 0 ? "sung" : "colour", plain, toEdge, edgeToSky,
							reads(plain, edge >= 0, toEdge, edgeToSky)));
				}
			}
		}
		return rows;
	}

	@Test
	void everyLookReadsAtNoonSunsetAndNight() {
		List<String> bad = new ArrayList<>();
		for (Row r : rows()) {
			String line = String.format("%-8s %-11s %-6s text/sky %.2f  text/edge %.2f  edge/sky %.2f %s", r.look, r.time, r.part,
					r.plain, r.edgeRatio, r.edgeToSky, r.ok ? "ok" : "BELOW");
			System.out.println(line);
			if (!r.ok) {
				bad.add(r.look + " " + r.time);
			}
		}
		assertEquals(KNOWN_BELOW, new java.util.TreeSet<>(bad), "looks below the rule differ from the known ones");
	}
}
