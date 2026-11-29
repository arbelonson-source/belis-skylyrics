package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * The painted skies (Synthwave, Moonlight, their constellations) and the eclipse's black disc are as see-through as they
 * are faded: at dusk, as the sky is switched on or the sky pulse dips, every corner goes out with the sky's level as its
 * alpha. Vanilla's text background shader, which their render type drew with up to 26.2, throws away every pixel fainter
 * than a tenth: nothing showed until the sky stood at a tenth, then it came in over the whole sky at once, and went out
 * the same way at dawn. The fragment shader the painted sky's type draws with ({@link PaintedSkyType#FRAGMENT}, read from
 * the game's resources the way Minecraft finds it) must keep every corner the fading skies hand on with anything left of
 * it.
 */
class PaintedSkyFadeTest {
	private static final float RADIUS = 500, BASE_YAW = 0, PIXEL = 0.0012f;

	@Test
	void theFadingPaintedSkiesKeepEveryCornerWithAnythingLeftOfIt() throws IOException {
		Discard rule = Discard.of(PaintedSkyType.FRAGMENT, shader(PaintedSkyType.FRAGMENT, ".fsh"));
		SynthwaveSky synthwave = new SynthwaveSky();
		MoonlitSky moonlit = new MoonlitSky();
		EclipseSky eclipse = new EclipseSky();
		Constellations patterns = new Constellations();
		List<Float> levels = new ArrayList<>();
		// Finely through the first fifth, where vanilla's shader lost the sky, then on to the full sky
		for (int k = 1; k <= 40; k++) {
			levels.add(k * 0.005f);
		}
		levels.add(0.3f);
		levels.add(0.5f);
		levels.add(0.75f);
		levels.add(1f);
		for (float level : levels) {
			check(rule, "Synthwave", level, c -> synthwave.draw(c, RADIUS, BASE_YAW, level, 0, PIXEL));
			check(rule, "Moonlight", level, c -> moonlit.draw(c, RADIUS, BASE_YAW, level, 0, PIXEL));
			check(rule, "the eclipse's black disc", level, c -> eclipse.drawDisc(c, RADIUS, BASE_YAW, level));
			check(rule, "the constellations over Synthwave", level, c -> patterns.drawOver(c, RADIUS * 0.9f, BASE_YAW, level, 1, 0,
					PIXEL, SkyView.ALL, SynthwaveSky.CONSTELLATIONS_BEHIND));
		}
	}

	/** On 1.21.4 and older a shader program file names the shaders: it must name {@link PaintedSkyType#FRAGMENT}. */
	@Test
	void theShaderProgramFileNamesThePaintedSkysFragmentShader() throws IOException {
		if (PaintedSkyType.PROGRAM.isEmpty()) {
			return;
		}
		String json = shader(PaintedSkyType.PROGRAM, ".json");
		Matcher m = Pattern.compile("\"fragment\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
		assertTrue(m.find(), PaintedSkyType.PROGRAM + " names no fragment shader");
		assertEquals(resource(PaintedSkyType.FRAGMENT, ".fsh"), resource(m.group(1), ".fsh"));
	}

	/** The shader rule itself, on lines like vanilla's. */
	@Test
	void theDiscardRuleIsReadAsTheShaderWritesIt() {
		Discard tenth = Discard.of("vanilla", "void main() {\n    vec4 color = vertexColor * ColorModulator;\n"
				+ "    if (color.a < 0.1) {\n        discard;\n    }\n    fragColor = color;\n}\n");
		assertTrue(tenth.drops(0.098f));
		assertFalse(tenth.drops(0.102f));
		Discard empty = Discard.of("ours", "void main() {\n    // anything fainter than a tenth: if (color.a < 0.1) discard;\n"
				+ "    vec4 color = vertexColor;\n    if (color.a == 0.0) {\n        discard;\n    }\n}\n");
		assertTrue(empty.drops(0));
		assertFalse(empty.drops(1 / 255f));
		assertFalse(Discard.of("none", "void main() { fragColor = vertexColor; }").drops(0.01f));
	}

	private static void check(Discard rule, String sky, float level, java.util.function.Consumer<SkyCanvas> draw) {
		int[] corners = new int[1];
		SkyCanvas c = new SkyCanvas() {
			@Override
			protected void put(float x, float y, float z, int argb) {
				corners[0]++;
				float alpha = (argb >>> 24) / 255f;
				if (alpha > 0 && rule.drops(alpha)) {
					fail(String.format("%s at %.3f of its strength hands on a corner %.3f opaque, which %s throws away (%s): "
							+ "the sky shows nothing until it stands at a tenth, then comes in at once", sky, level, alpha,
							rule.shader, rule.condition));
				}
			}
		};
		draw.accept(c);
		assertTrue(corners[0] > 0, sky + " drew nothing at " + level);
	}

	/** What a fragment shader's {@code if (<colour>.a <op> <value>) discard;} lines throw away. */
	private record Discard(String shader, String condition, List<Float> below, List<Float> at) {
		private static final Pattern IF_DISCARD = Pattern.compile("if\\s*\\(([^)]*)\\)\\s*\\{?\\s*discard\\s*;");
		private static final Pattern ALPHA = Pattern.compile("^\\s*\\w+\\.a\\s*(<=|<|==)\\s*([0-9]*\\.?[0-9]+)\\s*$");

		static Discard of(String shader, String source) {
			String code = source.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\\n]*", "");
			List<Float> below = new ArrayList<>(), at = new ArrayList<>();
			List<String> conditions = new ArrayList<>();
			Matcher m = IF_DISCARD.matcher(code);
			int found = 0;
			while (m.find()) {
				found++;
				Matcher a = ALPHA.matcher(m.group(1));
				if (!a.matches()) {
					fail(shader + " throws pixels away on a rule this test can't read: " + m.group(1));
				}
				float v = Float.parseFloat(a.group(2));
				switch (a.group(1)) {
					case "<" -> below.add(v);
					case "<=" -> below.add(Math.nextUp(v));
					default -> at.add(v);
				}
				conditions.add(m.group(1).trim());
			}
			int discards = code.split("\\bdiscard\\b", -1).length - 1;
			assertEquals(found, discards, shader + ": every discard must stand in an if this test reads");
			return new Discard(shader, conditions.isEmpty() ? "nothing" : String.join(", ", conditions), below, at);
		}

		boolean drops(float alpha) {
			for (float v : below) {
				if (alpha < v) {
					return true;
				}
			}
			for (float v : at) {
				if (alpha == v) {
					return true;
				}
			}
			return false;
		}
	}

	/** A shader file as Minecraft finds it from its id: vanilla's in the game's jar, ours in the mod's resources. */
	private static String shader(String id, String extension) throws IOException {
		String path = resource(id, extension);
		try (InputStream in = PaintedSkyFadeTest.class.getResourceAsStream(path)) {
			assertNotNull(in, "no " + path + " for " + id);
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	/**
	 * Where a shader id's file lies: {@code shaders/<path>} in its namespace. A bare name with no folder, as 1.21.1's
	 * shader program files give, is in {@code core/}.
	 */
	private static String resource(String id, String extension) {
		int colon = id.indexOf(':');
		String namespace = colon < 0 ? "minecraft" : id.substring(0, colon), path = id.substring(colon + 1);
		return "/assets/" + namespace + "/shaders/" + (path.contains("/") ? path : "core/" + path) + extension;
	}
}
