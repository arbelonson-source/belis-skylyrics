package dev.beli.skylyrics.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
//? if >=1.21.6 {
import com.mojang.blaze3d.pipeline.RenderPipeline;
//?} else {
/*import net.minecraft.client.renderer.RenderType;
import java.util.function.Function;
*///?}
//? if <1.21.2 {
/*import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
*///?}
import dev.beli.skylyrics.SkyLyricsClient;
import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.config.SkyLyricsConfig.Crosshair;
import dev.beli.skylyrics.render.CrosshairShape;
import dev.beli.skylyrics.render.PhotoMode;
import dev.beli.skylyrics.util.Guard;
//? if <26.2 {
import net.minecraft.client.gui.Gui;
//?}
import net.minecraft.client.gui.GuiGraphics;
//? if >=26.2 {
/*import net.minecraft.client.gui.Hud;
*///?}
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
//? if <26.4 {
import net.minecraft.client.DeltaTracker;
//?}
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Swaps the crosshair picture for one of our shapes. Minecraft still decides when it shows, and the attack meter stays. */
//? if >=26.2 {
/*@Mixin(Hud.class)
*///?} else {
@Mixin(Gui.class)
//?}
abstract class GuiMixin {
	//? if >=26.1 {
	/*@WrapOperation(method = "extractCrosshair", at = @At(value = "INVOKE", ordinal = 0,
	*///?} else {
	@WrapOperation(method = "renderCrosshair", at = @At(value = "INVOKE", ordinal = 0,
	//?}
			//? if >=1.21.6 {
			target = "Lnet/minecraft/client/gui/GuiGraphics;blitSprite(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V"), require = 0)
	private void skylyrics$crosshair(GuiGraphics g, RenderPipeline pipeline, Identifier sprite, int x, int y, int width,
			int height, Operation<Void> original) {
			//?} else if >=1.21.2 {
			/*target = "Lnet/minecraft/client/gui/GuiGraphics;blitSprite(Ljava/util/function/Function;Lnet/minecraft/resources/ResourceLocation;IIII)V"), require = 0)
	private void skylyrics$crosshair(GuiGraphics g, Function<ResourceLocation, RenderType> pipeline, ResourceLocation sprite,
			int x, int y, int width, int height, Operation<Void> original) {
			*///?} else {
			/*target = "Lnet/minecraft/client/gui/GuiGraphics;blitSprite(Lnet/minecraft/resources/ResourceLocation;IIII)V"), require = 0)
	private void skylyrics$crosshair(GuiGraphics g, ResourceLocation sprite, int x, int y, int width, int height,
			Operation<Void> original) {
			*///?}
		SkyLyricsConfig cfg = SkyLyricsConfig.get();
		Crosshair style = cfg.crosshair;
		SkyLyricsClient mod = SkyLyricsClient.get();
		if (style == Crosshair.NORMAL || mod == null || mod.renderer() == null) {
			//? if >=1.21.2 {
			original.call(g, pipeline, sprite, x, y, width, height);
			//?} else {
			/*original.call(g, sprite, x, y, width, height);
			*///?}
			return;
		}
		// A failure in our drawing falls back to the game's own crosshair (and pauses ours for a few seconds)
		boolean drawn = Guard.test("crosshair", () -> {
			int rgb = mod.renderer().color();
			if (cfg.crosshairPulse) {
				rgb = CrosshairShape.flash(rgb, mod.renderer().secondsSinceLineChange());
			}
			//? if <1.21.2 {
			/*// 1.21.1 draws the crosshair with inverted colours; ours are plain, so put the normal blending back for them
			// and the inverted blending back for whatever vanilla draws next (the attack meter). Each of our fills is drawn
			// at once and switches blending off when it's done, and the meter's sprites don't switch it on again: without
			// it they came out as a solid grey and white bar instead of the game's inverted one
			RenderSystem.defaultBlendFunc();
			try {
				CrosshairShape.draw(g, x + width / 2, y + height / 2, style, rgb);
			} finally {
				RenderSystem.enableBlend();
				RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE_MINUS_DST_COLOR,
						GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR, GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
			}
			*///?} else {
			CrosshairShape.draw(g, x + width / 2, y + height / 2, style, rgb);
			//?}
			return true;
		});
		if (!drawn) {
			//? if >=1.21.2 {
			original.call(g, pipeline, sprite, x, y, width, height);
			//?} else {
			/*original.call(g, sprite, x, y, width, height);
			*///?}
		}
	}

	//? if >=1.21.2 {
	// The lyrics' own place on the HUD is hidden along with it, so a frame for the photo key's picture draws them here.
	// (1.21.1 needs no help: there the callback in SkyLyricsClient draws them after a hidden HUD too.)
	//? if >=26.4 {
	/*@Inject(method = "extractRenderState", at = @At("HEAD"), require = 0)
	private void skylyrics$photoLyrics(GuiGraphics g, CallbackInfo ci) {
		if (PhotoMode.framing()) {
			Guard.run("photo key lyrics", () -> PhotoMode.lyrics(g, g.deltaTracker()));
		}
	}
	*///?} else if >=26.1 {
	/*@Inject(method = "extractRenderState", at = @At("HEAD"), require = 0)
	private void skylyrics$photoLyrics(GuiGraphics g, DeltaTracker delta, CallbackInfo ci) {
		if (PhotoMode.framing()) {
			Guard.run("photo key lyrics", () -> PhotoMode.lyrics(g, delta));
		}
	}
	*///?} else {
	@Inject(method = "render", at = @At("HEAD"), require = 0)
	private void skylyrics$photoLyrics(GuiGraphics g, DeltaTracker delta, CallbackInfo ci) {
		if (PhotoMode.framing()) {
			Guard.run("photo key lyrics", () -> PhotoMode.lyrics(g, delta));
		}
	}
	//?}
	//?}

	//? if <1.21.2 {
	/*// 1.21.1's HUD is a stack of private layers that Fabric doesn't hook, and HudRenderCallback fires after the chat. So draw
	// where later versions do: the lyrics before everything, the bar and the Record card just before the sleep fade
	// (so under the action bar text and the chat). If either point isn't found, the callback in SkyLyricsClient draws them as before.
	@Inject(method = "renderCameraOverlays", at = @At("HEAD"), require = 0)
	private void skylyrics$lyricsLayer(GuiGraphics g, DeltaTracker delta, CallbackInfo ci) {
		// guarded inside: LyricsRenderer.renderHud runs under its own Guard
		SkyLyricsClient mod = SkyLyricsClient.get();
		if (mod != null) {
			mod.drawLyricsLayer(g, delta);
		}
	}

	// The sleep fade is drawn between the boss bars and the action bar text, so draw just before it: under the fade
	// (the bar and the card shouldn't stay bright while the screen goes dark). It runs even with the GUI off (F1), but
	// the bar and the card check that themselves.
	@Inject(method = "renderSleepOverlay", at = @At("HEAD"), require = 0)
	private void skylyrics$barLayer(GuiGraphics g, DeltaTracker delta, CallbackInfo ci) {
		// guarded inside: NowPlayingHud.render and RecordCard.render each run under their own Guard
		SkyLyricsClient mod = SkyLyricsClient.get();
		if (mod != null) {
			mod.drawBarLayer(g, delta);
		}
	}
	*///?}
}
