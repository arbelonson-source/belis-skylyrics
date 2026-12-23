package dev.beli.skylyrics.render;

import java.lang.ref.WeakReference;
import java.util.function.IntSupplier;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.material.FogType;
import org.jspecify.annotations.Nullable;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.gui.SkyLyricsScreen;

public final class Visibility {
	static final int HIDE_AT = 6;
	static final int SHOW_AT = 9;
	private static final long CHECK_NS = 250_000_000L;
	private static final Cover COVER = new Cover();

	private Visibility() {
	}

	/** Forget the cached cave answer (joining or leaving a world), so the next frame asks the new world. */
	static void forget() {
		COVER.forget();
	}

	/** One step of the cave answer: the new answer, given the last one in the same level ({@code was}). */
	@FunctionalInterface
	interface Step {
		boolean next(boolean was);
	}

	/**
	 * The cave answer, worked out at most every {@link #CHECK_NS} and kept with the level it was worked out in. The
	 * hysteresis of {@link #underground(boolean, int)} is about walking out of a cave: it holds only in the same level. A
	 * dimension change brings a new level (the Nether, the End and back are each a new one), and a cave you left the
	 * Overworld from said nothing about where you came back: from a stronghold through the End to your bed under a tree,
	 * or out of another portal under a partial roof, Hide in caves kept the lyrics hidden at sky light 7 and 8 until 9.
	 * The level is held weakly, so one left behind can still be freed while the answer isn't asked there.
	 */
	static final class Cover {
		private WeakReference<Object> level = new WeakReference<>(null);
		private long checkedAt;
		private boolean underground;

		boolean underground(Object in, long now, Step step) {
			boolean sameLevel = level.get() == in;
			if (!sameLevel || now - checkedAt >= CHECK_NS) {
				if (!sameLevel) {
					level = new WeakReference<>(in);
				}
				checkedAt = now;
				underground = step.next(sameLevel && underground);
			}
			return underground;
		}

		/** Start over: the next answer is worked out fresh, without the last one. */
		void forget() {
			level = new WeakReference<>(null);
			underground = false;
		}
	}

	/**
	 * Whether the open screen counts as a menu for Hide in menus. The death screen doesn't: the world still shows through
	 * it, and the words drop away there. Nor do the mod's own settings, so changes can be seen on the real lyrics, nor
	 * the pause of F3 + Esc, which stops the game without drawing a menu.
	 */
	static boolean inMenu(@Nullable Screen screen) {
		return screen != null && !(screen instanceof SkyLyricsScreen) && !(screen instanceof DeathScreen)
				&& !(screen instanceof PauseScreen pause && !pause.showsPauseMenu());
	}

	/**
	 * Whether Hide in menus or Hide when paused hides what the mod draws now: the lyrics, the top bar and the Record card
	 * all follow these two by the same rule. Hide in menus counts what {@link #inMenu} does, so the mod's own screens
	 * (with their live preview), the death screen and F3 + Esc's pause leave them up; Hide when paused is about the music
	 * ({@code musicPlaying}), not the game's own pause.
	 */
	static boolean hiddenByChoice(SkyLyricsConfig cfg, @Nullable Screen screen, boolean musicPlaying) {
		return cfg.hideInMenus && inMenu(screen) || cfg.hideWhenPaused && !musicPlaying;
	}

	/** {@link #hiddenByChoice(SkyLyricsConfig, Screen, boolean)} for the screen that is open now. */
	static boolean hiddenByChoice(Minecraft mc, SkyLyricsConfig cfg, boolean musicPlaying) {
		//? if >=26.2 {
		/*return hiddenByChoice(cfg, mc.gui.screen(), musicPlaying);
		*///?} else {
		return hiddenByChoice(cfg, mc.screen, musicPlaying);
		//?}
	}

	public static boolean hidden(Minecraft mc, SkyLyricsConfig cfg) {
		ClientLevel level = mc.level;
		if (level == null) {
			return false;
		}
		if (cfg.hideInMultiplayer && !mc.hasSingleplayerServer()
				|| cfg.hideInNether && nether(level.dimension(), level.dimensionTypeRegistration())
				|| cfg.hideInEnd && end(level.dimension(), level.dimensionTypeRegistration())) {
			return true;
		}
		//? if >=26.2 {
		/*Camera camera = mc.gameRenderer.mainCamera();
		*///?} else {
		Camera camera = mc.gameRenderer.getMainCamera();
		//?}
		if (cfg.hideUnderwater && camera.getFluidInCamera() == FogType.WATER) {
			return true;
		}
		return cfg.hideInCaves && level.dimensionType().hasSkyLight() && underground(level, camera);
	}

	/**
	 * Whether a world counts as the Nether for Hide in the Nether: the game's own, or any other world of the Nether's
	 * dimension type. Paper and Spigot servers (and Multiverse on them) name each world they make beyond the first three
	 * after itself, so a resource Nether reaches the game as "minecraft:resource_nether", and by its name alone the lyrics
	 * stayed up there.
	 */
	static boolean nether(ResourceKey<Level> dimension, Holder<DimensionType> type) {
		return Level.NETHER.equals(dimension) || type.is(BuiltinDimensionTypes.NETHER);
	}

	/** The same for the End and Hide in the End (a server's "minecraft:resource_the_end"). */
	static boolean end(ResourceKey<Level> dimension, Holder<DimensionType> type) {
		return Level.END.equals(dimension) || type.is(BuiltinDimensionTypes.END);
	}

	/**
	 * Whether the player is under cover right now (no open sky above), with the cave-mouth hysteresis. The one answer
	 * for Show underground too. Where the dimension has no sky light it still counts when there is a ceiling (the
	 * Nether, under its bedrock roof), but not in the End, which has neither. Hide in caves keeps its own rule in
	 * {@link #hidden}: no sky light, no hiding.
	 */
	public static boolean underground(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null || !canBeUnderground(level.dimensionType().hasSkyLight(), level.dimensionType().hasCeiling())) {
			return false;
		}
		//? if >=26.2 {
		/*Camera camera = mc.gameRenderer.mainCamera();
		*///?} else {
		Camera camera = mc.gameRenderer.getMainCamera();
		//?}
		return underground(level, camera);
	}

	private static boolean underground(ClientLevel level, Camera camera) {
		return COVER.underground(level, System.nanoTime(), was -> {
			BlockPos at = camera.blockPosition();
			boolean inWater = camera.getFluidInCamera() == FogType.WATER;
			return underground(was, skyLight(level, at), inWater, inWater ? surfaceSkyLight(level, at) : 0);
		});
	}

	private static final int SURFACE_SEARCH = 64;

	/** The sky light just over the water the camera is in: at the first block up that holds no water (64 up at most). */
	private static int surfaceSkyLight(ClientLevel level, BlockPos camera) {
		BlockPos.MutableBlockPos pos = camera.mutable();
		for (int i = 0; i < SURFACE_SEARCH && level.getFluidState(pos).is(FluidTags.WATER); i++) {
			pos.move(Direction.UP);
		}
		return skyLight(level, pos);
	}

	/** The sky light at {@code at}, at any height the camera can reach (see {@link #skyLight(int, int, IntSupplier)}). */
	static int skyLight(ClientLevel level, BlockPos at) {
		//? if >=1.21.2 {
		int top = level.getMaxY();
		//?} else {
		/*int top = level.getMaxBuildHeight() - 1;
		*///?}
		return skyLight(at.getY(), top, () -> level.getBrightness(LightLayer.SKY, at));
	}

	/**
	 * The sky light at height {@code y} in a world whose highest block can be at {@code top}, where {@code read} is the
	 * game's own lookup. Above the top nothing can be built over you, so the sky is open. The lookup keeps only 12 bits of
	 * the height: from y 2048 up it read the light 4096 blocks lower, under the bedrock floor, so with Hide in caves on,
	 * flying or teleporting that high hid the lyrics as if underground.
	 */
	static int skyLight(int y, int top, IntSupplier read) {
		return y > top ? 15 : read.getAsInt();
	}

	/** Whether "under cover" means anything in a dimension: it has sky light to lose, or a ceiling over you. */
	static boolean canBeUnderground(boolean hasSkyLight, boolean hasCeiling) {
		return hasSkyLight || hasCeiling;
	}

	/**
	 * As {@link #underground(boolean, int, boolean)}, but in water it also ends where the water's surface has the sky over
	 * it ({@code surfaceSkyLight}, the sky light at the first block up from the head that holds no water): water dims
	 * sky light by 1 a block, so 7 blocks under open water the head alone looked like a cave, and swimming out of one into
	 * the sea kept the lyrics hidden until the head rose to 6 blocks under. A pool in a cave has dark air or rock over its
	 * water.
	 */
	static boolean underground(boolean was, int skyLight, boolean inWater, int surfaceSkyLight) {
		return !(inWater && surfaceSkyLight >= SHOW_AT) && underground(was, skyLight, inWater);
	}

	/**
	 * Diving deep in open water dims the sky light too, so going under never starts counting as under cover. But it
	 * doesn't end it either: a pool in a dark cave stays a cave, until the sky light says open sky ({@link #SHOW_AT}).
	 */
	static boolean underground(boolean was, int skyLight, boolean inWater) {
		return inWater ? was && skyLight < SHOW_AT : underground(was, skyLight);
	}

	static boolean underground(boolean was, int skyLight) {
		return skyLight <= HIDE_AT || was && skyLight < SHOW_AT;
	}
}
