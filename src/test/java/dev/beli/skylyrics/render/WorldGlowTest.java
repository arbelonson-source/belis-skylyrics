package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.beli.skylyrics.config.SkyLyricsConfig.WorldArrival;
import dev.beli.skylyrics.config.SkyLyricsConfig.WorldLeave;
import net.minecraft.client.Camera;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The World layout's glow by day follows what is behind the words, as the Lines' and the Arc's do (NoonGlowTest): under
 * a roof at noon it stays light on the dark ceiling, as at night, while the drop shadow and the dark edge still follow the
 * day. Under the open sky it is drawn as before.
 */
class WorldGlowTest {
	@BeforeEach
	void measureByLength() throws ReflectiveOperationException {
		WorldWords.measureHook = t -> t.length() * 4.0;
		var captured = ScreenLayer.class.getDeclaredField("captured");
		captured.setAccessible(true);
		captured.setBoolean(null, false);
	}

	@AfterEach
	void done() {
		WorldWords.measureHook = null;
	}

	private static final long NS = 1_000_000_000L;
	private static final Camera CAMERA = new Camera();

	/** One draw: where (the pose and x, y), how opaque and in which colour. */
	private record Drawn(String where, int alpha, int rgb) {
	}

	/**
	 * Every draw of one frame with the glow on, the first line sung (made up words) and its cards in, with {@code day} of
	 * daylight and {@code view} of the open sky behind the words, the two worked out as the renderer works them out.
	 */
	private static List<Drawn> frame(float day, float view) {
		WorldWords words = WorldDissolveDrawsTest.sung(WorldArrival.POP, WorldLeave.SHRINK, 3.5);
		List<Drawn> drawn = new ArrayList<>();
		WorldWords.Out out = (p, x, y, seq, argb, mode) -> {
			int[] rgb = {-1};
			seq.accept((i, style, cp) -> {
				TextColor colour = style.getColor();
				rgb[0] = colour == null ? -1 : colour.getValue();
				return false;
			});
			drawn.add(new Drawn(p.last().pose() + " " + x + " " + y, argb >>> 24, rgb[0]));
		};
		words.render(new PoseStack(), out, CAMERA, Font.DisplayMode.NORMAL, Style.EMPTY, 0xFF88CC, 1f, 1f, day,
				LyricsRenderer.glowDay(day, view), 1f, false, 3_500_000_000L);
		assertTrue(drawn.size() > 20, "the cards are in: " + drawn.size() + " draws");
		return drawn;
	}

	@Test
	void inAClosedRoomAtNoonTheGlowIsNotDark() {
		List<Drawn> room = frame(1f, 0f), open = frame(1f, 1f);
		assertEquals(open.size(), room.size(), "the same copies drawn: the shadow and the dark edge still by day");
		int halos = 0;
		for (int i = 0; i < room.size(); i++) {
			Drawn r = room.get(i), o = open.get(i);
			assertEquals(o.where(), r.where(), "draw " + i);
			assertEquals(o.alpha(), r.alpha(), "draw " + i);
			if (r.rgb() != o.rgb()) {
				// A glow copy: light in the room, three quarters toward black under the open sky
				halos++;
				assertTrue(brightest(r.rgb()) > 0x80, "draw " + i + ": a light glow in the room, " + Integer.toHexString(r.rgb()));
				assertEquals(o.rgb(), LyricsRenderer.mix(r.rgb(), 0x000000, 0.75f),
						"draw " + i + ": room " + Integer.toHexString(r.rgb()) + ", open sky " + Integer.toHexString(o.rgb()));
			}
		}
		// Before: the glow went three quarters to black by the daylight alone, the same in the room as under the open sky
		assertTrue(halos >= 3, "the glow under a roof is as dark as under the open sky (" + halos + " copies differ)");
	}

	@Test
	void underTheOpenSkyTheGlowIsAsBefore() {
		// The renderer used to hand the daylight itself to the glow: under the open sky the glow gets exactly that
		for (float day : new float[] {0f, 0.1f, 0.3f, 0.5f, 0.77f, 0.9f, 1f}) {
			assertEquals(Float.floatToIntBits(day), Float.floatToIntBits(LyricsRenderer.glowDay(day, 1f)), "day " + day);
			assertEquals(0f, LyricsRenderer.glowDay(day, 0f), "day " + day + " under a roof");
		}
		assertEquals(0.5f, LyricsRenderer.glowDay(1f, 0.5f));
		assertEquals(1f, LyricsRenderer.glowDay(1f, 1.2f), "more than the whole sky counts as the whole sky");
	}

	private static int brightest(int rgb) {
		return Math.max(rgb >> 16 & 0xFF, Math.max(rgb >> 8 & 0xFF, rgb & 0xFF));
	}
}
