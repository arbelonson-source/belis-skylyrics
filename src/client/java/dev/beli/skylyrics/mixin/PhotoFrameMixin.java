package dev.beli.skylyrics.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.beli.skylyrics.render.PhotoMode;
import dev.beli.skylyrics.util.Guard;
//? if <26.1 {
import net.minecraft.client.DeltaTracker;
//?}
import net.minecraft.client.Minecraft;
//? if <26.1 {
import net.minecraft.client.renderer.GameRenderer;
//?}
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Round the drawing of a frame, for the photo key: the HUD is hidden before it and back after it, and the picture is the
 * frame just drawn. No key is read in between, so a press of F1 is never lost. Optional: without it only the photo key does nothing.
 */
@Mixin(Minecraft.class)
abstract class PhotoFrameMixin {
	//? if >=26.1 {
	/*@WrapOperation(method = "runTick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/Minecraft;renderFrame(Z)V"), require = 0)
	private void skylyrics$photoFrame(Minecraft self, boolean world, Operation<Void> original) {
		if (!PhotoMode.waiting()) {
			original.call(self, world);
			return;
		}
	*///?} else {
	@WrapOperation(method = "runTick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/GameRenderer;render(Lnet/minecraft/client/DeltaTracker;Z)V"), require = 0)
	private void skylyrics$photoFrame(GameRenderer renderer, DeltaTracker delta, boolean world, Operation<Void> original) {
		if (!PhotoMode.waiting()) {
			original.call(renderer, delta, world);
			return;
		}
	//?}
		Minecraft mc = (Minecraft) (Object) this;
		Guard.run("photo key", () -> PhotoMode.before(mc, world));
		boolean drawn = false;
		boolean picture;
		try {
			//? if >=26.1 {
			/*original.call(self, world);
			*///?} else {
			original.call(renderer, delta, world);
			//?}
			drawn = true;
		} finally {
			picture = PhotoMode.after(mc, drawn);
		}
		if (picture) {
			Guard.run("photo key picture", () -> PhotoMode.save(mc));
		}
	}
}
