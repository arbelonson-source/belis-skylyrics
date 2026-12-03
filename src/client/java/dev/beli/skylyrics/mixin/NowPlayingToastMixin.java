package dev.beli.skylyrics.mixin;

import dev.beli.skylyrics.render.MusicToastState;
import dev.beli.skylyrics.util.Guard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tells the Record card that vanilla's "Now Playing" music toast exists (1.21.8 and later; the plugin leaves this mixin out
 * before). The toast is only updated while it is up, so the card steps below it while those updates keep coming. The
 * toast manager's field holding it has a package-private type, so it cannot be read through an accessor; this class is public.
 * Optional (require = 0): a version that renames the method loses only the card's step.
 */
@Mixin(targets = "net.minecraft.client.gui.components.toasts.NowPlayingToast")
abstract class NowPlayingToastMixin {
	@Inject(method = "update", at = @At("HEAD"), require = 0)
	private void skylyrics$updated(CallbackInfo ci) {
		Guard.run("music toast update", MusicToastState::updated);
	}
}
