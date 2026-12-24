package dev.beli.skylyrics.mixin;

import org.spongepowered.asm.mixin.Mixin;
//? if >=26.4 {
/*import dev.beli.skylyrics.render.TextAfterWater;
import dev.beli.skylyrics.util.Guard;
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
		// Only while the lyrics submit their words and not see-through text (checked first, so other text makes no guarded
		// call, nor the lyrics' see-through text, which stays where vanilla puts it); a failure
		// leaves the text to vanilla, where water may paint over it, as before
		net.minecraft.client.renderer.SubmitNodeCollection to = (net.minecraft.client.renderer.SubmitNodeCollection) (Object) this;
		if (TextAfterWater.submitting() && mode != net.minecraft.client.gui.Font.DisplayMode.SEE_THROUGH
				&& Guard.test("lyrics text after water", () -> TextAfterWater.route(to, pose, mode, light, content))) {
			ci.cancel();
		}
	}
	*///?}
}
