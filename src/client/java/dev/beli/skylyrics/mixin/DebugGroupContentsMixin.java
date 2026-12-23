package dev.beli.skylyrics.mixin;

import org.spongepowered.asm.mixin.Mixin;
//? if >=26.4 {
/*import dev.beli.skylyrics.render.DebugText;
import dev.beli.skylyrics.util.Guard;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.debug.DebugColumn;
import net.minecraft.client.gui.components.debug.DebugGroupContents;
import net.minecraft.client.renderer.Rect2i;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
*///?}

/**
 * Notes where the debug screen (F3) draws each of its groups (26.4 and later, where F3 is drawn in titled groups of facts
 * and lines instead of plain lines; the plugin leaves this mixin out before), so a bar or a Record card can keep clear of
 * F3's text ({@link dev.beli.skylyrics.render.DebugText}). The game hands back each group's box as it draws it. Optional
 * (require = 0): a mod that draws F3 its own way only leaves the bar to its estimate.
 */
@Mixin(targets = "net.minecraft.client.gui.components.debug.DebugGroupContents")
abstract class DebugGroupContentsMixin {
	//? if >=26.4 {
	/*@Inject(method = "extract", at = @At("RETURN"), require = 0)
	private void skylyrics$group(GuiGraphics g, int top, Font font, DebugColumn.Side side, int f3Width, CallbackInfoReturnable<Rect2i> cir) {
		Rect2i box = cir.getReturnValue();
		boolean accent = ((DebugGroupContents) (Object) this).group().accentColor().isPresent();
		Guard.run("debug screen text",
				() -> DebugText.groupDrawn(side == DebugColumn.Side.LEFT, box.getX(), box.getY(), box.getWidth(), box.getHeight(), accent));
	}
	*///?}
}
