package dev.beli.skylyrics.util;

import java.nio.file.Path;
import java.util.List;

//? if fabric {
import net.fabricmc.loader.api.FabricLoader;
//?} else {
/*import net.neoforged.fml.loading.FMLLoader;
*///?}

/** What the mod asks the mod loader for, in one place: folders, installed mods and its own jar. */
public final class Platform {
	private Platform() {
	}

	/**
	 * Whether the in-game updater may run: it only knows the Fabric jars, so never on NeoForge, where the settings show
	 * one line instead of the update choices.
	 */
	//? if fabric {
	public static final boolean UPDATES = true;
	//?} else {
	/*public static final boolean UPDATES = false;
	*///?}

	public static Path gameDir() {
		//? if fabric {
		return FabricLoader.getInstance().getGameDir();
		//?} else {
		/*return FMLLoader.getCurrent().getGameDir();
		*///?}
	}

	public static Path configDir() {
		//? if fabric {
		return FabricLoader.getInstance().getConfigDir();
		//?} else {
		/*return net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get();
		*///?}
	}

	public static boolean isModLoaded(String id) {
		//? if fabric {
		return FabricLoader.getInstance().isModLoaded(id);
		//?} else {
		/*// The loading list, not ModList: the mixin plugin asks before mods are built
		return FMLLoader.getCurrent().getLoadingModList().getModFileById(id) != null;
		*///?}
	}

	public static boolean isDevelopmentEnvironment() {
		//? if fabric {
		return FabricLoader.getInstance().isDevelopmentEnvironment();
		//?} else {
		/*return !FMLLoader.getCurrent().isProduction();
		*///?}
	}

	/** The installed version of a mod, or null when it isn't there. */
	public static String modVersion(String id) {
		//? if fabric {
		return FabricLoader.getInstance().getModContainer(id).map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse(null);
		//?} else {
		/*// No loader running (the plain tests): no mod is there, as Fabric answers then
		var loader = FMLLoader.getCurrentOrNull();
		var file = loader == null ? null : loader.getLoadingModList().getModFileById(id);
		return file == null ? null : file.versionString();
		*///?}
	}

	/** The paths a mod was loaded from, or null when it isn't there. May throw for a jar nested inside another. */
	public static List<Path> modPaths(String id) {
		//? if fabric {
		return FabricLoader.getInstance().getModContainer(id).map(c -> c.getOrigin().getPaths()).orElse(null);
		//?} else {
		/*var file = FMLLoader.getCurrent().getLoadingModList().getModFileById(id);
		return file == null ? null : List.of(file.getFile().getFilePath());
		*///?}
	}
}
