package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderOwner;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.DimensionType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The top bar and the Record card ({@link TopBarLayout#fade}, which both step once per frame they are drawn in) when the
 * game drew frames without the HUD in between. From 1.21.6 on the game skips the whole HUD while the world-loading screen
 * is up (a dimension change, a respawn, joining a world or another server), and from 1.21.2 on while F1 hides it; the bar
 * and the card aren't asked in those frames, so they kept their last fade. Arriving in the Nether with Hide in the Nether
 * on, they came back at 70% (the first frame's step is cut to 0.1 s) and faded out over the next quarter of a second.
 */
class TopBarArrivalTest {
	/** Level's own names load the game's registries. */
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	private static final HolderOwner<DimensionType> OWNER = new HolderOwner<>() {
	};
	private static final long MS = 1_000_000L;
	/** The game's frames at 60 fps. */
	private static final long FRAME_NS = 16_667_000L;

	/**
	 * The game's frames as the bar sees them. Every frame the game draws moves its clock on by its frame time, but only
	 * those the HUD is drawn in reach the bar, which then steps its fade with the time since its own last frame and the
	 * game's last frame time, as NowPlayingHud and RecordCard do.
	 */
	private static final class Game {
		final boolean hideInNether;
		long now = 5_000 * MS;
		long frameNs = FRAME_NS;
		long lastBarFrame;
		float alpha;

		Game(boolean hideInNether) {
			this.hideInNether = hideInNether;
		}

		/** The bar's want in a world, by Hide in the Nether as {@link Visibility#hidden} asks it. */
		boolean want(ResourceKey<Level> world, ResourceKey<DimensionType> type) {
			return !(hideInNether && Visibility.nether(world, Holder.Reference.createStandAlone(OWNER, type)));
		}

		/** A frame the HUD is drawn in. */
		float hudFrame(boolean want) {
			now += frameNs;
			long gap = lastBarFrame == 0 ? 0 : now - lastBarFrame;
			lastBarFrame = now;
			alpha = TopBarLayout.fade(alpha, want, gap, frameNs);
			return alpha;
		}

		void hudFrames(boolean want, long forNs) {
			for (long t = 0; t < forNs; t += frameNs) {
				hudFrame(want);
			}
		}

		/** Frames the game draws without the HUD for {@code forNs}: the world-loading screen, F1. */
		void noHud(long forNs) {
			for (long t = 0; t < forNs; t += frameNs) {
				now += frameNs;
			}
		}

		boolean overworld() {
			return want(Level.OVERWORLD, BuiltinDimensionTypes.OVERWORLD);
		}

		boolean nether() {
			return want(Level.NETHER, BuiltinDimensionTypes.NETHER);
		}
	}

	/** Through a Nether portal with Hide in the Nether on: a short or a long world-loading screen. */
	@ParameterizedTest
	@ValueSource(longs = {80, 150, 400, 2500})
	void hiddenInTheNetherIsNeverSeenThere(long loadingMs) {
		Game game = new Game(true);
		game.hudFrames(game.overworld(), 2_000 * MS);
		assertEquals(1, game.alpha, "shown in the Overworld");
		game.noHud(loadingMs * MS);
		boolean want = game.nether();
		assertEquals(0, game.hudFrame(want), "the Nether's first frame");
		for (int i = 0; i < 30; i++) {
			assertEquals(0, game.hudFrame(want), "the Nether's frame " + (i + 2));
		}
	}

	/** The same at 10 frames a second (the game's own limit for a window in the background). */
	@Test
	void hiddenInTheNetherIsNeverSeenThereAtTenFramesASecond() {
		Game game = new Game(true);
		game.frameNs = 100 * MS;
		game.hudFrames(game.overworld(), 2_000 * MS);
		game.noHud(300 * MS);
		assertEquals(0, game.hudFrame(game.nether()));
	}

	/** Shown in the Nether too: it comes back as it was, as after F1, instead of blinking out. */
	@Test
	void shownInTheNetherStaysAsItWas() {
		Game game = new Game(false);
		game.hudFrames(game.overworld(), 2_000 * MS);
		game.noHud(1_200 * MS);
		assertEquals(1, game.hudFrame(game.nether()));
	}

	/** Back from a Nether it was hidden in: it fades in, as it does after any gap. */
	@Test
	void backFromAHiddenNetherItFadesIn() {
		Game game = new Game(true);
		game.hudFrames(game.nether(), 2_000 * MS);
		assertEquals(0, game.alpha);
		game.noHud(1_200 * MS);
		boolean want = game.overworld();
		float first = game.hudFrame(want);
		assertTrue(first > 0 && first < 1, "fading in on the first frame: " + first);
		game.hudFrames(want, 250 * MS);
		assertEquals(1, game.alpha);
	}

	/**
	 * F1 held over a song change with Song name only on change: the bar showed a song's name when F1 went down, the next
	 * song's name was due for a few seconds and its time ran out under F1. Letting go of F1, the bar (which keeps what it
	 * showed while it fades out) came back with the old song's name at 70%.
	 */
	@Test
	void anOldSongNameIsNotSeenAfterF1() {
		Game game = new Game(false);
		long shownAt = game.now;
		game.hudFrames(NowPlayingHud.songNameUp(game.now - shownAt, 1), 1_000 * MS);
		assertEquals(1, game.alpha);
		game.noHud(500 * MS);
		long changedAt = game.now;
		game.noHud(8_000 * MS);
		assertEquals(0, game.hudFrame(NowPlayingHud.songNameUp(game.now - changedAt, 1)));
	}

	/** A slow game still fades out: 8 frames a second take four frames to it, not one. */
	@Test
	void aSlowGameStillFadesOut() {
		Game game = new Game(true);
		game.frameNs = 125 * MS;
		game.hudFrames(true, 2_000 * MS);
		assertEquals(0.7f, game.hudFrame(false), 1e-4);
		assertEquals(0.4f, game.hudFrame(false), 1e-4);
	}

	/** A frame of the game's that came late by a few tens of milliseconds (a chunk built in it) doesn't end the fade either. */
	@Test
	void aLateFrameIsNotAGap() {
		Game game = new Game(true);
		game.hudFrames(true, 2_000 * MS);
		game.hudFrame(false);
		float before = game.alpha;
		game.now += 30 * MS;
		float after = game.hudFrame(false);
		assertTrue(after > 0 && after < before, "still fading: " + after);
	}
}
