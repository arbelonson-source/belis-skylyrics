package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Minimal and Retro go dark at noon only where what is behind the words is the bright open sky. The rooms here are built
 * as the test games build them (minimal-noon-roof.txt, minimal-hall.txt), with the player at 0 0 0 and the eye at 1.62.
 */
class BehindWordsTest {
	/** The game's blocks, for which of them end a ray. */
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	static final double EYE_X = 0.5, EYE_Y = 1.62, EYE_Z = 0.5;
	/** The Lines' default Height: the words sit 22 degrees above the horizon. */
	static final float UP = -22;

	/** A block world with a stone floor under y 0, its sky light worked out the game's way (open columns 15, -1 a step). */
	static final class Grid implements BehindWords.Cells {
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

	/** How much of the open sky one ray to the words' middle finds behind them. */
	private static float view(BehindWords.Cells cells, float yaw, float pitch) {
		return LyricsRenderer.skyView(BehindWords.behind(cells, EYE_X, EYE_Y, EYE_Z, yaw, pitch));
	}

	/** minimal-noon-roof.txt: a closed 17 x 17 stone room with its roof 3 over the feet. */
	private static Grid roofedRoom() {
		return new Grid().fill(-8, 3, -8, 8, 3, 8, true)
				.fill(-8, 0, -8, 8, 2, -8, true).fill(-8, 0, 8, 8, 2, 8, true)
				.fill(-8, 0, -8, -8, 2, 8, true).fill(8, 0, -8, 8, 2, 8, true);
	}

	/** minimal-hall.txt: a hall 9 wide and 6 tall, open to the south, the player 6 blocks in from its open side. */
	static Grid hall() {
		return new Grid().fill(-5, -1, -2, 5, 6, 6, true).fill(-4, 0, -1, 4, 5, 6, false);
	}

	/** A hill to the south with a 3 x 3 tunnel 16 blocks deep, the player just outside its mouth looking in. */
	static Grid caveMouth() {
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
		assertEquals(1f, behind.view(), "the open sky before the first look");
		int looks = 0;
		long start = 1_000_000_000_000L;
		for (long t = 0; t < 1_000_000_000L; t += 16_666_667L) {
			if (behind.due(start + t)) {
				looks++;
				behind.view(looks / 10f);
			}
		}
		assertEquals(4, looks, "one look per quarter second over a second of 60 fps frames");
		assertEquals(0.4f, behind.view());
		behind.forget();
		assertTrue(behind.due(start + 1_000_000_001L), "a new world looks at once");
	}

	// A ray that meets nothing within its reach

	/**
	 * A world given by two rules: which blocks end a ray ({@link #stone}) and the sky light; a look that reads more than
	 * 10000 blocks is stopped, so nothing here can hang.
	 */
	private abstract static class World implements BehindWords.Cells {
		int reads;

		@Override
		public boolean solid(int x, int y, int z) {
			if (++reads > 10_000) {
				throw new IllegalStateException("more than 10000 block reads in one look");
			}
			return stone(x, y, z);
		}

		abstract boolean stone(int x, int y, int z);
	}

	/** A closed, dark room in solid rock: {@code length} blocks to the south of the player, 41 wide, its roof 25 up. */
	private static World darkRoom(int length) {
		return new World() {
			@Override
			boolean stone(int x, int y, int z) {
				return !(x >= -20 && x <= 20 && y >= 0 && y <= 24 && z >= -4 && z <= length);
			}

			@Override
			public int skyLight(int x, int y, int z) {
				return 0; // closed: no sky light anywhere
			}
		};
	}

	@Test
	void aBigDarkCaveIsNotTheOpenSky() {
		assertEquals(0f, view(darkRoom(20), 0, UP), "the far wall 20 blocks away: the ray meets it");
		// A big cave, an ancient city, a long storage hall: the ray meets nothing in its reach, but every block it passed is dark
		assertEquals(0f, view(darkRoom(64), 0, UP), "the far wall 64 blocks away");
		assertEquals(0f, view(darkRoom(64), 0, 0), "looking level along it");
	}

	@Test
	void aLongDarkTunnelIsNotTheOpenSky() {
		World tunnel = new World() {
			@Override
			boolean stone(int x, int y, int z) {
				return !(x >= -1 && x <= 1 && y >= 0 && y <= 2 && z >= -4 && z <= 80);
			}

			@Override
			public int skyLight(int x, int y, int z) {
				return 0;
			}
		};
		assertEquals(0f, view(tunnel, 0, 0), "Floating, or Height 0, looking along a 3 x 3 tunnel 80 long");
	}

	/** Flat open land, its blocks unlit (0) past {@code edge} to the south: land the game hasn't loaded or lit yet. */
	private static World unloadedPast(int edge, boolean known) {
		return new World() {
			@Override
			boolean stone(int x, int y, int z) {
				return y < 0; // unloaded land reads as air
			}

			@Override
			public int skyLight(int x, int y, int z) {
				return z > edge ? 0 : 15;
			}

			@Override
			public boolean known(int x, int y, int z) {
				return known || z <= edge;
			}
		};
	}

	@Test
	void landNotLoadedYetIsTheOpenSky() {
		// Flying with Elytra or just teleported: the ray runs out in land the game has no light for yet
		assertEquals(1f, view(unloadedPast(10, false), 0, -5), "a ray that runs out in unloaded land");
		assertEquals(1f, view(unloadedPast(10, false), 0, 0), "looking level over it");
		// The same blocks, known to be unlit, are dark: it is the "not loaded" that makes the open sky, not the place
		assertEquals(0f, view(unloadedPast(10, true), 0, 0), "a loaded, unlit block where the ray ends");
	}

	@Test
	void aboveAndBelowTheWorldIsTheOpenSky() {
		// Over the build limit (or under the floor) the game has no blocks: say the open sky even if the light read 0 there
		World top = new World() {
			@Override
			boolean stone(int x, int y, int z) {
				return false;
			}

			@Override
			public int skyLight(int x, int y, int z) {
				return 0;
			}

			@Override
			public boolean known(int x, int y, int z) {
				return y < 20;
			}
		};
		assertEquals(1f, view(top, 0, -60), "the ray leaves the world through its top");
		assertEquals(0f, view(top, 0, 0), "looking level the ray stays inside the world, where it is dark");
	}

	// The ray's guard

	private static World openLand() {
		return new World() {
			@Override
			boolean stone(int x, int y, int z) {
				return y < 0;
			}

			@Override
			public int skyLight(int x, int y, int z) {
				return 15;
			}
		};
	}

	@Test
	void aLookEndsAtOnceWhenTheEyeIsNowhere() {
		// The camera rule's answer, without a step along the ray: never a frame that doesn't end
		double[] nowhere = {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY};
		for (double at : nowhere) {
			World open = openLand();
			assertEquals(15, BehindWords.behind(open, at, EYE_Y, EYE_Z, 0, UP), at + " x");
			assertEquals(15, BehindWords.behind(open, EYE_X, at, EYE_Z, 0, UP), at + " y");
			assertEquals(15, BehindWords.behind(open, EYE_X, EYE_Y, at, 0, UP), at + " z");
			assertEquals(0, open.reads, at + ": no block read along a ray");
		}
	}

	@Test
	void aLookEndsWhateverTheEyePositionIs() {
		// Too far out to step through block by block (the block number no longer changes, or runs over)
		for (double at : new double[] {1e300, -1e300, 3e9, 1e17}) {
			World open = openLand();
			BehindWords.behind(open, at, EYE_Y, at, 37, UP);
			assertTrue(open.reads <= 3 * BehindWords.REACH + 3, at + ": " + open.reads + " reads");
		}
	}

	// Which blocks end a ray

	@Test
	void leavesAndWaterEndARayButGlassDoesNot() {
		for (BlockState ends : new BlockState[] {Blocks.STONE.defaultBlockState(), Blocks.OAK_PLANKS.defaultBlockState(),
				Blocks.OAK_LEAVES.defaultBlockState(), Blocks.JUNGLE_LEAVES.defaultBlockState(),
				Blocks.DARK_OAK_LEAVES.defaultBlockState(), Blocks.AZALEA_LEAVES.defaultBlockState(), Blocks.WATER.defaultBlockState()}) {
			assertTrue(BehindWords.endsRay(ends), ends + " ends a ray");
		}
		for (BlockState through : new BlockState[] {Blocks.AIR.defaultBlockState(), Blocks.GLASS.defaultBlockState(),
				Blocks.WHITE_STAINED_GLASS.defaultBlockState(), Blocks.GLASS_PANE.defaultBlockState(),
				Blocks.SHORT_GRASS.defaultBlockState(), Blocks.IRON_BARS.defaultBlockState()}) {
			assertFalse(BehindWords.endsRay(through), through + " lets a ray through");
		}
	}

	/**
	 * Flat ground under a roof of {@code roof} from y 6 to {@code top} over everything, its sky light the game's way: 15
	 * above it, one less for each block of it the light comes down through (leaves, glass none), one less a block below.
	 */
	private static World under(BlockState roof, int top, int dim) {
		return new World() {
			@Override
			boolean stone(int x, int y, int z) {
				return BehindWords.endsRay(y < 0 ? Blocks.STONE.defaultBlockState() : y >= 6 && y <= top ? roof : Blocks.AIR.defaultBlockState());
			}

			@Override
			public int skyLight(int x, int y, int z) {
				return y > top ? 15 : Math.max(0, 15 - dim * (top + 1 - Math.max(y, 6)) - (y < 6 ? dim * (6 - y) : 0));
			}
		};
	}

	@Test
	void underAThickLeafCanopyTheWordsAreOverItsDarkUnderside() {
		// A jungle or a dark forest: four layers of leaves 5 blocks over the head
		World canopy = under(Blocks.OAK_LEAVES.defaultBlockState(), 9, 1);
		assertTrue(canopy.skyLight(0, 1, 0) < LyricsRenderer.OPEN_SKY_FROM, "the shade at the eye: " + canopy.skyLight(0, 1, 0));
		assertEquals(0f, view(canopy, 0, UP), "the words sit over the dark underside of the leaves");
		assertEquals(0f, view(canopy, 0, -80), "looking up into them");
	}

	@Test
	void underAGlassRoofTheWordsAreOverTheSky() {
		// A greenhouse: the light comes through glass whole, and so does the ray
		World greenhouse = under(Blocks.GLASS.defaultBlockState(), 6, 0);
		assertEquals(1f, view(greenhouse, 0, UP));
		assertEquals(1f, view(greenhouse, 0, -80));
	}

	/** The sea: water from y -1 down to a floor at {@code floor}, sky light one less per block of water. */
	private static World sea(int floor) {
		return new World() {
			@Override
			boolean stone(int x, int y, int z) {
				return BehindWords.endsRay(y < floor ? Blocks.STONE.defaultBlockState() : y < 0 ? Blocks.WATER.defaultBlockState()
						: Blocks.AIR.defaultBlockState());
			}

			@Override
			public int skyLight(int x, int y, int z) {
				return y >= 0 ? 15 : Math.max(0, 15 + y);
			}
		};
	}

	@Test
	void overTheSeaTheWordsAreOverTheSunlitWaterWhateverItsDepth() {
		// As the camera rule had it: under the open sky the sea is always bright, not lighter or darker as the floor sinks
		for (int floor : new int[] {-2, -10, -20, -60}) {
			assertEquals(1f, view(sea(floor), 0, 30), "looking down at water, its floor " + -floor + " down");
		}
	}

	// Words as wide as a row of windows

	/**
	 * A long house, its inside 7 wide (z -2 to 2, walls at z -3 and 3) and 4 tall, the south wall with an opening (1 wide,
	 * floor to roof) every {@code every} blocks: the review's wall walked along in half-block steps.
	 */
	private static Grid windows(int every) {
		Grid grid = new Grid().fill(-45, 4, -3, 45, 4, 3, true).fill(-45, 0, -3, 45, 3, -3, true)
				.fill(-45, 0, 3, 45, 3, 3, true).fill(-45, 0, -3, -45, 3, 3, true).fill(45, 0, -3, 45, 3, 3, true);
		for (int x = -44; x <= 44; x += every) {
			grid.fill(x, 0, 3, x, 3, 3, false);
		}
		return grid;
	}

	/** How far the words' sky view swings walking 16 blocks along the wall in half-block steps, facing it, at Height 22. */
	private static float swing(Grid grid, float side) {
		float low = 1, high = 0;
		for (double x = -8; x <= 8; x += 0.5) {
			float view = BehindWords.view(grid, x, EYE_Y, EYE_Z, 0, UP, side);
			low = Math.min(low, view);
			high = Math.max(high, view);
		}
		return high - low;
	}

	@Test
	void walkingPastWindowsTheWordsDoNotPulse() {
		// A whole row of words in the sky (230 units at Size 1), seen with one ray (as before) and with three
		float row = LyricsRenderer.sideReach(LyricsRenderer.SKY_WRAP, true, 1, false);
		for (int every : new int[] {4, 2}) {
			float one = swing(windows(every), 0), three = swing(windows(every), row);
			System.out.printf("Openings every %d blocks: the sky view swings %.2f with one ray, %.2f with three%n", every, one, three);
			assertTrue(one >= 0.75f, "one ray: from wall to window and back, " + one);
			assertTrue(three <= 0.34f, "every " + every + ": three rays swing " + three + " (one ray " + one + ")");
		}
	}

	@Test
	void sideRaysMatchTheWordsWidth() {
		assertEquals(0f, LyricsRenderer.sideReach(0, true, 1, false));
		// A row u units wide spans u * tan(row angle) / 10 of its distance; the side rays go out a third of that each way
		assertEquals(230 * Math.tan(Math.toRadians(3.4)) / 10 / 3, LyricsRenderer.sideReach(230, true, 1, false), 1e-5);
		assertTrue(LyricsRenderer.sideReach(230, true, 1, true) < LyricsRenderer.sideReach(230, true, 1, false), "Arc words are smaller");
		assertTrue(LyricsRenderer.sideReach(230, true, 2, false) > LyricsRenderer.sideReach(230, true, 1, false), "Size 2 is wider");
		// Under the open sky the side rays change nothing: three times the open sky
		assertEquals(1f, BehindWords.view(new Grid(), EYE_X, EYE_Y, EYE_Z, 0, UP, 0.45f));
		assertEquals(1f, BehindWords.view(new Grid(), EYE_X, EYE_Y, EYE_Z, 77, -89, 2f), "looking nearly straight up");
		assertEquals(0f, BehindWords.view(roofedRoom(), EYE_X, EYE_Y, EYE_Z, 0, UP, 0.45f), "under the roof, all three rays");
	}
}
