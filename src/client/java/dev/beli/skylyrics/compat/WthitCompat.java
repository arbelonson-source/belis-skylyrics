package dev.beli.skylyrics.compat;

import dev.beli.skylyrics.render.TopPanel;
import dev.beli.skylyrics.util.Guard;
import java.awt.Rectangle;
import mcp.mobius.waila.api.IClientRegistrar;
import mcp.mobius.waila.api.ICommonAccessor;
import mcp.mobius.waila.api.IEventListener;
import mcp.mobius.waila.api.IPluginConfig;
import mcp.mobius.waila.api.IWailaClientPlugin;
import mcp.mobius.waila.api.IWailaConfig;
import net.minecraft.client.gui.GuiGraphics;

/**
 * WTHIT's plugin entry (listed in waila_plugins.json, which WTHIT reads only when it is installed): after WTHIT draws its
 * block-info panel it hands over the panel's box, so the top bar can sit below it ({@link TopPanel}). Compiled against
 * WTHIT's API only, never bundled. The box is in WTHIT's scaled space, so the overlay scale is applied to get GUI units.
 */
public final class WthitCompat implements IWailaClientPlugin {
	@Override
	public void register(IClientRegistrar registrar) {
		registrar.eventListener(new IEventListener() {
			@Override
			public void onAfterTooltipRender(GuiGraphics graphics, Rectangle rect, ICommonAccessor accessor, IPluginConfig config) {
				Guard.run("wthit panel", () -> TopPanel.drawnScaled(TopPanel.Source.WTHIT, rect.x, rect.y, rect.width, rect.height,
						IWailaConfig.get().getOverlay().getScale()));
			}
		});
	}
}
