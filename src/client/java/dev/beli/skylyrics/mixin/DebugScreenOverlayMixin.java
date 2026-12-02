package dev.beli.skylyrics.mixin;

import java.util.List;

import dev.beli.skylyrics.render.DebugText;
import dev.beli.skylyrics.util.Guard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Notes where the debug screen (F3) draws its text, column by column, so a bar at the bottom can step aside when it would
 * sit on it ({@link DebugText}). Optional (require = 0): a mod that draws F3 its own way only leaves the bar to its
 * estimate.
 */
//? if >=26.4-pre-3 {
/*@Mixin(net.minecraft.client.gui.components.debug.DebugColumn.class)
*///?} else {
@Mixin(DebugScreenOverlay.class)
//?}
abstract class DebugScreenOverlayMixin {
	//? if >=26.4-pre-3 {
	/*// 26.4 draws F3 in groups (each with a title and facts on one background) through its two columns: each column says when
	// its frame starts and what box every group it draws gets
	@org.spongepowered.asm.mixin.Shadow
	@org.spongepowered.asm.mixin.Final
	private net.minecraft.client.gui.components.debug.DebugColumn.Side side;

	@Inject(method = "newFrame", at = @At("HEAD"), require = 0)
	private void skylyrics$frame(CallbackInfo ci) {
		boolean left = side == net.minecraft.client.gui.components.debug.DebugColumn.Side.LEFT;
		Guard.run("debug screen text", () -> DebugText.groupsStarted(left));
	}

	@com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method = "add", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/components/debug/DebugGroupContents;extract(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/client/gui/Font;Lnet/minecraft/client/gui/components/debug/DebugColumn$Side;I)Lnet/minecraft/client/renderer/Rect2i;"),
			require = 0)
	private net.minecraft.client.renderer.Rect2i skylyrics$group(net.minecraft.client.gui.components.debug.DebugGroupContents contents,
			net.minecraft.client.gui.GuiGraphicsExtractor g, int y, net.minecraft.client.gui.Font font,
			net.minecraft.client.gui.components.debug.DebugColumn.Side at, int width,
			com.llamalad7.mixinextras.injector.wrapoperation.Operation<net.minecraft.client.renderer.Rect2i> original) {
		net.minecraft.client.renderer.Rect2i box = original.call(contents, g, y, font, at, width);
		boolean left = at == net.minecraft.client.gui.components.debug.DebugColumn.Side.LEFT;
		Guard.run("debug screen text", () -> DebugText.group(left, box.getX(), box.getY(), box.getWidth(), box.getHeight()));
		return box;
	}
	*///?} else if >=26.3 {
	/*@Inject(method = "extractLines", at = @At("HEAD"), require = 0)
	private void skylyrics$lines(GuiGraphics g, List<String> lines, boolean left, int guiWidth, CallbackInfo ci) {
	*///?} else if >=26.1 {
	/*@Inject(method = "extractLines", at = @At("HEAD"), require = 0)
	private void skylyrics$lines(GuiGraphics g, List<String> lines, boolean left, CallbackInfo ci) {
	*///?} else {
	@Inject(method = "renderLines", at = @At("HEAD"), require = 0)
	private void skylyrics$lines(GuiGraphics g, List<String> lines, boolean left, CallbackInfo ci) {
	//?}
	//? if <26.4-pre-3 {
		int width = g.guiWidth();
		Guard.run("debug screen text", () -> DebugText.drawn(lines, left, width, Minecraft.getInstance().font::width));
	}
	//?}
}
