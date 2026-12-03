package dev.beli.skylyrics.mixin;

import dev.beli.skylyrics.render.MusicToastState;
import dev.beli.skylyrics.util.Guard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tells the Record card when vanilla's "Now Playing" music toast is drawn (1.21.8 and later; the plugin leaves this mixin
 * out before). The game draws it only while it is on screen: not once it has slid away, not on the pause menu (which shows
 * its own copy) and not when the music toast option is off. Its update, by contrast, runs every frame even while it is
 * hidden. The toast manager's field holding it has a package-private type, so it cannot be read through an accessor.
 * Optional (require = 0): a version that renames the method loses only the card's step.
 */
@Mixin(targets = "net.minecraft.client.gui.components.toasts.NowPlayingToast")
abstract class NowPlayingToastMixin {
	//? if >=26.1 {
	/*@Inject(method = "extractRenderState", at = @At("HEAD"), require = 0)
	*///?} else {
	@Inject(method = "render", at = @At("HEAD"), require = 0)
	//?}
	private void skylyrics$drawn(CallbackInfo ci) {
		Guard.run("music toast drawn", MusicToastState::drawn);
	}
}
