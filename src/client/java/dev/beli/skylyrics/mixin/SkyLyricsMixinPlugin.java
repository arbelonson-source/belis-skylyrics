package dev.beli.skylyrics.mixin;

import java.util.List;
import java.util.Set;
import dev.beli.skylyrics.dev.TestHookSwitch;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Leaves out mixins that another installed mod already does the job of, so the two don't fight over the same code. */
public final class SkyLyricsMixinPlugin implements IMixinConfigPlugin {
	/**
	 * False for a mixin whose target class this Minecraft version does not have (the "Now Playing" toast came in 1.21.8,
	 * the submit collection SubmitTextMixin goes into in 1.21.9, though that one only hooks anything on 26.4, and F3's
	 * groups in 26.4).
	 */
	public static boolean existsOnThisVersion(String mixinSimpleName) {
		//? if <1.21.8 {
		/*return !mixinSimpleName.equals("NowPlayingToastMixin") && !mixinSimpleName.equals("SubmitTextMixin")
				&& !mixinSimpleName.equals("DebugGroupContentsMixin");
		*///?} else if <1.21.9 {
		/*return !mixinSimpleName.equals("SubmitTextMixin") && !mixinSimpleName.equals("DebugGroupContentsMixin");
		*///?} else if <26.4 {
		return !mixinSimpleName.equals("DebugGroupContentsMixin");
		//?} else {
		/*return true;
		*///?}
	}

	@Override
	public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
		if (!existsOnThisVersion(mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1))) {
			return false;
		}
		// The per-frame hook for the dev test screen is only needed when the test hook is on
		if (mixinClassName.endsWith(".MinecraftFrameMixin")) {
			return TestHookSwitch.enabled();
		}
		// ImmediatelyFast changes the very same page-size numbers for every font
		return !mixinClassName.endsWith(".FontPageMixin") || !FabricLoader.getInstance().isModLoaded("immediatelyfast");
	}

	@Override
	public void onLoad(String mixinPackage) {
	}

	@Override
	public String getRefMapperConfig() {
		return null;
	}

	@Override
	public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
	}

	@Override
	public List<String> getMixins() {
		return null;
	}

	@Override
	public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
	}

	@Override
	public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
	}
}
