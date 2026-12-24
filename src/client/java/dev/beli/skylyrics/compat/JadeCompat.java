package dev.beli.skylyrics.compat;

import dev.beli.skylyrics.render.TopPanel;
import dev.beli.skylyrics.util.Guard;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;

/**
 * Jade's plugin entry ("jade" in fabric.mod.json, which Fabric only loads when Jade is installed): after Jade draws its
 * block-info panel it hands over the panel's box, so the top bar can sit below it ({@link TopPanel}). Compiled against
 * Jade's API only, never bundled. The box is a TooltipRect (Rect2i) before Jade 19 and a TooltipAnimation (Rect2f) from it;
 * both have {@code rect} and {@code scale} and the same getters, so one lambda serves every version. NeoForge's Jade finds
 * the class by its {@code @WailaPlugin} annotation instead of an entry point.
 */
//? if neoforge {
/*@snownee.jade.api.WailaPlugin
*///?}
public final class JadeCompat implements IWailaPlugin {
	@Override
	public void registerClient(IWailaClientRegistration registration) {
		registration.addAfterRenderCallback((box, rect, graphics, accessor) -> Guard.run("jade panel",
				() -> TopPanel.drawn(TopPanel.Source.JADE, rect.rect.getX(), rect.rect.getY(), rect.rect.getWidth() * Math.max(1f, rect.scale),
						rect.rect.getHeight() * Math.max(1f, rect.scale))));
	}
}
