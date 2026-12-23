package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

import org.junit.jupiter.api.Test;

/**
 * With F3 open and the bar (or the Record card) at the bottom, F3's lines are measured to see where its text is. The game
 * has just measured them itself, so every frame measuring all of them again cost 30 to 80 font measures. Now only the
 * lines whose text changed are measured, with all of them again at least every 100 ms, and the boxes are the same as
 * measuring everything.
 */
class DebugTextMeasureTest {
	private static final DebugText.Frame FRAME = new DebugText.Frame(640, 360, 1);
	private static final long MS = 1_000_000L;

	/** A made-up F3 column: a few lines, one empty, with the coordinates line moving. */
	private static List<String> column(int x) {
		List<String> lines = new ArrayList<>();
		lines.add(new String("Minecraft 1.21.11 (vanilla)"));
		lines.add(new String("120 fps T: 120 vsync"));
		lines.add("");
		lines.add(new String("XYZ: " + x + ".500 / 64.000 / -12.500"));
		lines.add(new String("Facing: north (Towards negative Z)"));
		lines.add(null);
		lines.add(new String("Biome: minecraft:plains"));
		return lines;
	}

	/** The boxes the old way gave: every line measured. */
	private static float[][] measuredAll(List<String> lines, boolean left, ToIntFunction<String> width) {
		int[] widths = new int[lines.size()];
		for (int i = 0; i < widths.length; i++) {
			String line = lines.get(i);
			widths[i] = line == null || line.isEmpty() ? -1 : width.applyAsInt(line);
		}
		return DebugText.boxes(widths, left, FRAME);
	}

	private static void assertSameBoxes(float[][] want, float[][] got) {
		assertEquals(want.length, got.length);
		for (int i = 0; i < want.length; i++) {
			assertArrayEquals(want[i], got[i], "box " + i);
		}
	}

	@Test
	void onlyChangedLinesAreMeasuredAgainAndTheBoxesStayTheSame() {
		int[] calls = {0};
		ToIntFunction<String> width = s -> {
			calls[0]++;
			return s.length() * 6;
		};
		for (boolean left : new boolean[] {true, false}) {
			DebugText.Column column = new DebugText.Column();
			long t = 5_000 * MS;
			calls[0] = 0;
			assertSameBoxes(measuredAll(column(10), left, s -> s.length() * 6), column.boxes(column(10), left, FRAME, width, t));
			assertEquals(5, calls[0], "the first frame measures every line that has text");
			// 60 frames at 144 fps standing still: nothing changed, nothing measured
			calls[0] = 0;
			for (int f = 1; f <= 10; f++) {
				assertSameBoxes(measuredAll(column(10), left, s -> s.length() * 6),
						column.boxes(column(10), left, FRAME, width, t + f * 7 * MS));
			}
			assertEquals(0, calls[0], "unchanged lines are not measured again");
			// Walking: one line changes each frame, and only it is measured
			calls[0] = 0;
			for (int f = 11; f <= 14; f++) {
				int x = f * 1000;
				assertSameBoxes(measuredAll(column(x), left, s -> s.length() * 6),
						column.boxes(column(x), left, FRAME, width, t + f * 7 * MS));
			}
			assertEquals(4, calls[0], "one changed line per frame");
			// After 100 ms every line is measured again (a font may have changed)
			calls[0] = 0;
			column.boxes(column(14_000), left, FRAME, width, t + 200 * MS);
			assertEquals(5, calls[0]);
			// A new frame (another GUI size) gives boxes for it at once
			DebugText.Frame wide = new DebugText.Frame(800, 450, 1);
			float[][] got = column.boxes(column(14_000), left, wide, width, t + 201 * MS);
			int[] widths = column(14_000).stream().mapToInt(s -> s == null || s.isEmpty() ? -1 : s.length() * 6).toArray();
			assertSameBoxes(DebugText.boxes(widths, left, wide), got);
			// More or fewer lines: measured whole again
			calls[0] = 0;
			List<String> more = column(14_000);
			more.add(new String("Light: 15"));
			assertSameBoxes(measuredAll(more, left, s -> s.length() * 6), column.boxes(more, left, FRAME, width, t + 202 * MS));
			assertEquals(6, calls[0]);
		}
	}
}
