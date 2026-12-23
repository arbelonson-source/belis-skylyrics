package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;

import org.junit.jupiter.api.Test;

/**
 * Minimal and Retro go dark at noon only where what is behind the words is the bright open sky. The rooms here are built
 * as the test games build them (minimal-noon-roof.txt, minimal-hall.txt), with the player at 0 0 0 and the eye at 1.62.
 */
class BehindWordsTest {
	private static final double EYE_X = 0.5, EYE_Y = 1.62, EYE_Z = 0.5;
	/** The Lines' default Height: the words sit 22 degrees above the horizon. */
	private static final float UP = -22;

	/** A block world with a stone floor under y 0, its sky light worked out the game's way (open columns 15, -1 a step). */
	private static final class Grid implements BehindWords.Cells {
		static final int MIN = -48, SIZE = 97, LOW = -8, HIGH = 48;
		final boolean[][][] solid = new boolean[SIZE][HIGH - LOW][SIZE];
		int[][][] light;
		int reads;

		Grid() {
			fill(MIN, LOW, MIN, MIN + SIZE - 1, -1, MIN + SIZE - 1, true);
		}

		/** As /fill from x0 y0 z0 to x1 y1 z1: stone or air. */
		Grid fill(int x0, int y0, int z0, int x1, int y1, int z1, boolean stone) {
			for (int x = x0; x <= x1; x++) {
				for (int y = y0; y <= y1; y++) {
					for (int z = z0; z <= z1; z++) {
						solid[x - MIN][y - LOW][z - MIN] = stone;
					}
				}
			}
			light = null;
			return this;
		}

		private boolean inside(int x, int y, int z) {
			return x >= MIN && x < MIN + SIZE && y >= LOW && y < HIGH && z >= MIN && z < MIN + SIZE;
		}

		@Override
		public boolean solid(int x, int y, int z) {
			reads++;
			return inside(x, y, z) && solid[x - MIN][y - LOW][z - MIN];
		}

		@Override
		public int skyLight(int x, int y, int z) {
			if (!inside(x, y, z)) {
				return 15;
			}
			if (light == null) {
				light();
			}
			return light[x - MIN][y - LOW][z - MIN];
		}

		private void light() {
			light = new int[SIZE][HIGH - LOW][SIZE];
			ArrayDeque<int[]> todo = new ArrayDeque<>();
			for (int x = 0; x < SIZE; x++) {
				for (int z = 0; z < SIZE; z++) {
					for (int y = HIGH - LOW - 1; y >= 0 && !solid[x][y][z]; y--) {
						light[x][y][z] = 15;
						todo.add(new int[] {x, y, z});
					}
				}
			}
			int[][] steps = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
			while (!todo.isEmpty()) {
				int[] at = todo.poll();
				int next = light[at[0]][at[1]][at[2]] - 1;
				for (int[] s : steps) {
					int x = at[0] + s[0], y = at[1] + s[1], z = at[2] + s[2];
					if (x >= 0 && x < SIZE && y >= 0 && y < HIGH - LOW && z >= 0 && z < SIZE && !solid[x][y][z]
							&& light[x][y][z] < next) {
						light[x][y][z] = next;
						todo.add(new int[] {x, y, z});
					}
				}
			}
		}

		int atEye() {
			return skyLight(0, 1, 0);
		}
	}

	private static float view(Grid grid, float yaw, float pitch) {
		return LyricsRenderer.skyView(BehindWords.behind(grid, EYE_X, EYE_Y, EYE_Z, yaw, pitch));
	}

	/** minimal-noon-roof.txt: a closed 17 x 17 stone room with its roof 3 over the feet. */
	private static Grid roofedRoom() {
		return new Grid().fill(-8, 3, -8, 8, 3, 8, true)
				.fill(-8, 0, -8, 8, 2, -8, true).fill(-8, 0, 8, 8, 2, 8, true)
				.fill(-8, 0, -8, -8, 2, 8, true).fill(8, 0, -8, 8, 2, 8, true);
	}

	/** minimal-hall.txt: a hall 9 wide and 6 tall, open to the south, the player 6 blocks in from its open side. */
	private static Grid hall() {
		return new Grid().fill(-5, -1, -2, 5, 6, 6, true).fill(-4, 0, -1, 4, 5, 6, false);
	}

	/** A hill to the south with a 3 x 3 tunnel 16 blocks deep, the player just outside its mouth looking in. */
	private static Grid caveMouth() {
		return new Grid().fill(-10, 0, 3, 10, 14, 30, true).fill(-1, 0, 3, 1, 2, 18, false);
	}

	@Test
	void openSkyIsFullDaylight() {
		Grid grid = new Grid();
		assertEquals(15, BehindWords.behind(grid, EYE_X, EYE_Y, EYE_Z, 0, UP));
		assertEquals(1f, view(grid, 0, UP));
		assertEquals(1f, view(grid, 123, -80), "looking nearly straight up");
		assertEquals(1f, view(grid, 40, 30), "looking down at the sunlit ground");
	}

	@Test
	void underARoofLookingAtTheCeilingOrAWall() {
		Grid grid = roofedRoom();
		assertEquals(0f, view(grid, 0, -20), "the roof check's look: the ceiling");
		assertEquals(0f, view(grid, 90, 0), "a wall");
		assertEquals(0f, view(grid, 0, UP));
	}

	@Test
	void inTheShadeOfAHallLookingOutAtTheBrightView() {
		Grid grid = hall();
		assertTrue(grid.atEye() < LyricsRenderer.OPEN_SKY_FROM, "the camera itself is in the shade: " + grid.atEye());
		assertEquals(1f, view(grid, 0, UP), "the words sit over the sky outside");
		assertEquals(1f, view(grid, 0, 0), "and over the sand outside, looking level");
	}

	@Test
	void inTheHallLookingInAtTheBackWall() {
		assertEquals(0f, view(hall(), 180, UP));
		assertEquals(0f, view(hall(), 180, 0));
	}

	@Test
	void atACaveMouthLookingIn() {
		Grid grid = caveMouth();
		assertEquals(15, grid.atEye(), "the camera itself is under the open sky");
		assertEquals(0f, view(grid, 0, 0));
		assertEquals(1f, view(grid, 180, 0), "turned round, the words are over the open land");
	}

	@Test
	void aLookHasABoundedNumberOfBlockReads() {
		Grid grid = new Grid();
		for (float yaw = 0; yaw < 360; yaw += 17) {
			for (float pitch = -90; pitch <= 90; pitch += 7.5f) {
				grid.reads = 0;
				BehindWords.behind(grid, EYE_X, EYE_Y, EYE_Z, yaw, pitch);
				assertTrue(grid.reads <= 3 * BehindWords.REACH + 3, yaw + " " + pitch + ": " + grid.reads + " reads");
			}
		}
	}

	@Test
	void looksAgainAtMostFourTimesASecond() {
		BehindWords behind = new BehindWords();
		assertEquals(15, behind.light(), "the open sky before the first look");
		int looks = 0;
		long start = 1_000_000_000_000L;
		for (long t = 0; t < 1_000_000_000L; t += 16_666_667L) {
			if (behind.due(start + t)) {
				looks++;
				behind.light(looks);
			}
		}
		assertEquals(4, looks, "one look per quarter second over a second of 60 fps frames");
		assertEquals(4, behind.light());
		behind.forget();
		assertTrue(behind.due(start + 1_000_000_001L), "a new world looks at once");
	}
}
