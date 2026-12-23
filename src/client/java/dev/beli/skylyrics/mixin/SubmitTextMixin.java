package dev.beli.skylyrics.mixin;

import org.spongepowered.asm.mixin.Mixin;
//? if >=26.4 {
/*import dev.beli.skylyrics.render.TextAfterWater;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
*///?}

/**
 * On 26.4, hands the text the lyrics submit to {@link dev.beli.skylyrics.render.TextAfterWater} before vanilla sorts it
 * into a phase drawn before water, ice and stained glass (26.4 only: on 1.21.9 to 26.3 it is empty, and before 1.21.9,
 * which has no such class, the plugin leaves it out). Optional
 * (require = 0): a version or a mod that changes the method only brings back water painting over the words.
 */
@Mixin(targets = "net.minecraft.client.renderer.SubmitNodeCollection")
abstract class SubmitTextMixin {
	//? if >=26.4 {
	/*@Inject(method = "submitTextPart", at = @At("HEAD"), cancellable = true, require = 0)
	private void skylyrics$afterWater(com.mojang.blaze3d.vertex.PoseStack pose, net.minecraft.client.gui.Font.DisplayMode mode, int light,
			net.minecraft.client.renderer.feature.TextFeatureRenderer.Content content, CallbackInfo ci) {
		if (TextAfterWater.route((net.minecraft.client.renderer.SubmitNodeCollection) (Object) this, pose, mode, light, content)) {
			ci.cancel();
		}
	}
	*///?}
}
