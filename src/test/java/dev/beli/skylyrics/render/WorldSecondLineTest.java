package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Style;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The World layout's small second line (the Translation line setting): a line that comes as "original / translation" shows
 * the translation small and still while its own words fly, off the words, and it goes with its line. All words are made up.
 */
class WorldSecondLineTest {
	private static final long FRAME = 50_000_000L;
	private static final Camera CAMERA = new Camera();
	private static final String[] LINES = {"paper lanterns drift over quiet water", "seven small boats come home before the rain",
			"little copper bells ring softly while the morning fog rolls across green hills", "hold on"};
	private static final String[] SAID = {"Faroles de papel sobre el agua quieta", "Siete barcos vuelven a casa antes de la lluvia y del frío de la noche",
			"Campanas pequeñas de cobre suenan", "Espera"};

	@BeforeEach
	void screen() {
		WorldWords.measureHook = t -> t.length() * 5.0;
		// Looking the way the camera does (yaw 0 is south)
		ScreenLayer.capture(new Matrix4f().rotationY((float) Math.PI), new Matrix4f().perspective((float) Math.toRadians(70), 16 / 9f, 0.05f, 100f));
	}

	@AfterEach
	void reset() throws ReflectiveOperationException {
		WorldWords.measureHook = null;
		Field captured = ScreenLayer.class.getDeclaredField("captured");
		captured.setAccessible(true);
		captured.setBoolean(null, false);
	}

	private static WorldWords words(boolean flow, boolean middle, float size, long seed) {
		WorldWords words = new WorldWords();
		words.seed(seed);
		words.tune(7, 1.2f, 1, 1, 1, flow, true, false, size);
		words.clearMiddle(middle);
		words.players(false, false);
		return words;
	}

	private static Object get(Object o, String name) {
		try {
			Field f = o.getClass().getDeclaredField(name);
			f.setAccessible(true);
			return f.get(o);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static List<?> cards(WorldWords words) {
		return List.copyOf((List<?>) get(words, "cards"));
	}

	/** The translation's rows that are up, or the words that are. */
	private static List<Object> up(WorldWords words, boolean second) {
		List<Object> out = new ArrayList<>();
		for (Object c : cards(words)) {
			if ((boolean) get(c, "second") == second && !(boolean) get(c, "title") && (long) get(c, "goneAt") < 0 && (long) get(c, "cutAt") < 0) {
				out.add(c);
			}
		}
		return out;
	}

	private static String text(Object card) {
		int[] cps = ((LyricsRenderer.Display) get(card, "display")).cps();
		return new String(cps, 0, cps.length);
	}

	/** One frame: line {@code index} sung {@code letters} far, with this translation. */
	private static void frame(WorldWords words, int index, String line, String translation, float letters, boolean over, long now) {
		words.second(translation, now);
		words.update(index, line, letters, over, 0f, 0f, CAMERA, null, null, Style.EMPTY, now);
	}

	/** Everything drawn in one frame: where, how opaque and which letters. */
	private static List<String> drawn(WorldWords words, float size, long now) {
		List<String> out = new ArrayList<>();
		words.render(new PoseStack(), (p, x, y, seq, argb, mode) -> {
			StringBuilder s = new StringBuilder();
			seq.accept((i, style, cp) -> {
				s.appendCodePoint(cp);
				return true;
			});
			out.add(s + " " + p.last().pose() + " " + x + " " + y + " " + Integer.toHexString(argb));
		}, CAMERA, Font.DisplayMode.NORMAL, Style.EMPTY, 0xFF88CC, 1f, 1f, 1f, 1f, size, false, now);
		return out;
	}

	/** Draws a frame into nothing, for the words to move apart as they do each frame. */
	private static void move(WorldWords words, float size, long now) {
		words.render(new PoseStack(), (p, x, y, seq, argb, mode) -> { }, CAMERA, Font.DisplayMode.NORMAL, Style.EMPTY, 0xFF88CC, 1f, 0f, 0f, 0f, size, true, now);
	}

	/** A card's patch of sky as drawn now: yaw, pitch and half its width and height, in degrees. */
	private static float[] patch(Object c, float size, long now) {
		float[] at = (float[]) get(c, "at");
		float cardSize = (float) get(c, "size");
		float risen = WorldWords.riseAfter((now - (long) get(c, "born")) / 1e9f, 1) * (float) get(c, "lift");
		Vec3 to = ((Vec3) get(c, "pos")).add((Vec3) get(c, "slid")).add(0, risen, 0);
		return WorldWords.footprint(to, 0, at[at.length - 1] * cardSize * size / 2, 4 * cardSize * size);
	}

	@Test
	void theTranslationShowsWithItsLineAndGoesWithIt() {
		for (boolean flow : new boolean[] {false, true}) {
			WorldWords words = words(flow, true, 1, 7);
			long now = 0;
			frame(words, 0, LINES[0], SAID[0], 0, false, now += FRAME);
			assertEquals(SAID[0], String.join(" ", up(words, true).reversed().stream().map(WorldSecondLineTest::text).toList()), "flow " + flow);
			for (int k = 1; k < 60; k++) {
				frame(words, 0, LINES[0], SAID[0], k * 0.6f, false, now += FRAME);
			}
			frame(words, 1, LINES[1], "", 0, false, now += FRAME);
			assertEquals(List.of(), up(words, true), "the next line has none, flow " + flow);
			frame(words, 2, LINES[0], SAID[0], 0, false, now += FRAME);
			assertFalse(up(words, true).isEmpty(), "the same line again, flow " + flow);
			frame(words, 2, LINES[0], SAID[0], 99, true, now += FRAME);
			assertEquals(List.of(), up(words, true), "its line is over, flow " + flow);
			for (int k = 0; k < 30; k++) {
				frame(words, 2, LINES[0], SAID[0], 99, true, now += FRAME);
			}
			assertEquals(List.of(), cards(words), "all faded, flow " + flow);
		}
	}

	@Test
	void itStandsStillWhileTheWordsFly() {
		for (boolean flow : new boolean[] {false, true}) {
			WorldWords words = words(flow, true, 1, 11);
			long now = 0;
			for (int k = 0; k < 15; k++) {
				frame(words, 0, LINES[2], SAID[0], k * 0.5f, false, now += FRAME);
				drawn(words, 1, now);
			}
			List<String> first = second(drawn(words, 1, now)), all = drawn(words, 1, now);
			assertFalse(first.isEmpty(), "it is drawn, flow " + flow);
			for (int k = 15; k < 80; k++) {
				frame(words, 0, LINES[2], SAID[0], k * 0.5f, false, now += FRAME);
				assertEquals(first, second(drawn(words, 1, now)), "frame " + k + ", flow " + flow);
			}
			assertNotEquals(all, drawn(words, 1, now), "the words moved meanwhile");
		}
	}

	/** The draws of {@link #SAID}'s first line (its letters are in no word of the lines sung). */
	private static List<String> second(List<String> drawn) {
		return drawn.stream().filter(d -> d.startsWith("Faroles") || d.startsWith("sobre") || d.startsWith("agua")).toList();
	}

	@Test
	void noWordCoversItWhileItsLineIsSung() {
		int frames = 0, covered = 0, shown = 0;
		StringBuilder where = new StringBuilder();
		for (boolean flow : new boolean[] {false, true}) {
			for (boolean middle : new boolean[] {true, false}) {
				for (float size : new float[] {1, 1.6f}) {
					int here = 0;
					for (long seed = 1; seed <= 15; seed++) {
						WorldWords words = words(flow, middle, size, seed * 7919);
						long now = 0;
						for (int line = 0; line < LINES.length; line++) {
							for (int k = 0; k <= LINES[line].length() + 8; k++) {
								frame(words, line, LINES[line], SAID[line], k, false, now += FRAME);
								move(words, size, now);
								List<Object> rows = up(words, true);
								assertTrue(rows.size() <= WorldWords.SECOND_ROWS, "rows " + rows.size());
								shown += rows.isEmpty() ? 0 : 1;
								boolean hit = false;
								for (Object row : rows) {
									float[] r = patch(row, size, now);
									for (Object word : up(words, false)) {
										float[] w = patch(word, size, now);
										hit |= Math.abs(r[0] - w[0]) < r[2] + w[2] && Math.abs(r[1] - w[1]) < r[3] + w[3];
									}
								}
								frames++;
								if (hit) {
									covered++;
									here++;
								}
							}
						}
					}
					where.append(flow ? " flow" : " scatter").append(middle ? "/middle" : "/all").append("/").append(size).append(": ").append(here);
				}
			}
		}
		assertTrue(frames > 10_000, "frames " + frames);
		assertEquals(frames, shown, "frames with the translation up");
		// No word is ever put on it or stays on it; in the fullest sky one gliding out of another's way may brush past
		assertTrue(covered <= frames / 2000, covered + " frames with a word on the translation, of " + frames + ":" + where);
	}

	@Test
	void itSitsUnderTheLineItBelongsTo() {
		for (long seed = 1; seed <= 40; seed++) {
			for (boolean flow : new boolean[] {false, true}) {
				WorldWords words = words(flow, true, 1, seed * 104729);
				long now = 0;
				for (int k = 0; k <= LINES[0].length(); k++) {
					frame(words, 0, LINES[0], SAID[0], k, false, now += FRAME);
				}
				List<Object> sung = up(words, false), rows = up(words, true);
				assertFalse(rows.isEmpty(), "seed " + seed + ", flow " + flow + ": the translation is up");
				float left = 999, right = -999, foot = -999;
				for (Object w : sung) {
					float[] p = patch(w, 1, now);
					left = Math.min(left, p[0] - p[2]);
					right = Math.max(right, p[0] + p[2]);
					foot = Math.max(foot, p[1]);
				}
				for (Object row : rows) {
					float[] r = patch(row, 1, now);
					assertTrue(r[0] > left && r[0] < right, "seed " + seed + ", flow " + flow + ": its middle " + r[0] + " in " + left + ".." + right);
					assertTrue(!flow || r[1] > foot, "seed " + seed + ": at " + r[1] + ", under the line's " + foot);
				}
			}
		}
	}

	@Test
	void aLineWithoutATranslationIsDrawnExactlyAsWithTheSettingOff() {
		for (boolean flow : new boolean[] {false, true}) {
			WorldWords off = words(flow, true, 1, 99), on = words(flow, true, 1, 99);
			long now = 0;
			for (int line = 0; line < LINES.length; line++) {
				for (int k = 0; k <= LINES[line].length() + 8; k++) {
					now += FRAME;
					off.update(line, LINES[line], k, false, 0f, 0f, CAMERA, null, null, Style.EMPTY, now);
					frame(on, line, LINES[line], "", k, false, now);
					assertEquals(drawn(off, 1, now), drawn(on, 1, now), "line " + line + " letter " + k + " flow " + flow);
				}
			}
		}
	}

	@Test
	void hiddenItComesUpWithTheWordsAndAJumpBackBringsItAgain() {
		WorldWords words = words(false, true, 1, 5);
		long now = 0;
		words.visible(false);
		frame(words, 0, LINES[0], SAID[0], 10, false, now += FRAME);
		assertEquals(List.of(), up(words, true), "nothing is placed while hidden");
		words.visible(true);
		frame(words, 0, LINES[0], SAID[0], 12, false, now += FRAME);
		assertFalse(up(words, true).isEmpty(), "shown again");
		words.rewind(now += FRAME);
		assertEquals(List.of(), up(words, true), "the song jumped back");
		frame(words, 0, LINES[0], SAID[0], 1, false, now += FRAME);
		assertFalse(up(words, true).isEmpty(), "the line is sung again");
	}

	@Test
	void aLongTranslationTakesTwoEvenRowsSplitBetweenWords() {
		assertArrayEquals(new String[] {"one row"}, WorldWords.secondRows("one row", 40, t -> t.length() * 5.0));
		assertArrayEquals(new String[] {"Siete barcos vuelven", "a casa con la lluvia"},
				WorldWords.secondRows("Siete barcos vuelven a casa con la lluvia", 60, t -> t.length() * 5.0));
		String[] japanese = WorldWords.secondRows("静かな水の上を紙の灯りが流れていく", 60, t -> t.length() * 9.0);
		assertEquals(2, japanese.length);
		assertEquals("静かな水の上を紙の灯りが流れていく", String.join("", japanese));
		assertArrayEquals(new String[] {"oneverylongword"}, WorldWords.secondRows("oneverylongword", 10, t -> t.length() * 5.0), "nowhere to split");
	}

	@Test
	void aHebrewTranslationIsWrittenRightToLeft() {
		WorldWords words = words(false, true, 1, 3);
		String hebrew = "שלוש סירות, 5 אורות!";
		frame(words, 0, LINES[0], hebrew, 0, false, FRAME);
		int[] cps = LyricsRenderer.Display.of(hebrew, true).cps();
		assertEquals(new String(cps, 0, cps.length), text(up(words, true).getFirst()));
		assertTrue(text(up(words, true).getFirst()).startsWith("!"), "its end is on the left");
	}
}
