package dev.beli.skylyrics.neoforge;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.beli.skylyrics.SkyLyricsClient;
import dev.beli.skylyrics.dev.DevTestHook;
import dev.beli.skylyrics.gui.SkyLyricsScreen;
import dev.beli.skylyrics.render.HatLayer;
import dev.beli.skylyrics.render.PhotoMode;
import dev.beli.skylyrics.util.Guard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.GameShuttingDownEvent;

/** The NeoForge entry point: what SkyLyricsClient registers with Fabric API, hooked to NeoForge's events instead. */
@Mod(value = SkyLyricsClient.MOD_ID, dist = Dist.CLIENT)
public final class SkyLyricsNeoForge {
	private final SkyLyricsClient mod = new SkyLyricsClient();

	public SkyLyricsNeoForge(IEventBus modBus, ModContainer container) {
		// The Mods list's Config button (Mod Menu's job on Fabric)
		container.registerExtensionPoint(IConfigScreenFactory.class, (c, parent) -> new SkyLyricsScreen(parent));

		// Started here, on the game thread and after the options exist but before they are read, as the keys need
		modBus.addListener(RegisterKeyMappingsEvent.class, event -> {
			mod.onInitializeClient();
			mod.keyMappings().forEach(event::register);
			if (DevTestHook.enabled()) {
				DevTestHook hook = new DevTestHook();
				NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class,
						tick -> Guard.run("test hook tick", () -> hook.tick(Minecraft.getInstance())));
			}
		});
		// After Controlify has saved its list of the game's keys, before it makes its controller buttons
		modBus.addListener(FMLClientSetupEvent.class, event -> event.enqueueWork(() -> Guard.run("controller keys", () -> {
			try {
				if (ControlifyKeys.handOver(Minecraft.getInstance().options, mod.keyMappings())) {
					SkyLyricsClient.LOG.info("Gave Controlify SkyLyrics' keys");
				}
			} catch (ReflectiveOperationException e) {
				SkyLyricsClient.LOG.warn("Could not give Controlify SkyLyrics' keys", e);
			}
		})));
		// NeoForge draws a mod's layers with the HUD hidden too, and the photo key hides it for its picture's frames: the
		// lyrics are drawn once in those (here, or by GuiMixin before), and the bar and the card stay out and don't fade
		modBus.addListener(RegisterGuiLayersEvent.class, event -> {
			event.registerBelowAll(SkyLyricsClient.id("lyrics"), (g, delta) -> {
				if (PhotoMode.framing()) {
					PhotoMode.lyrics(g, delta);
				} else {
					mod.renderer().renderHud(g, delta);
				}
			});
			event.registerAbove(VanillaGuiLayers.BOSS_OVERLAY, SkyLyricsClient.id("now_playing"), (g, delta) -> {
				if (!PhotoMode.framing()) {
					mod.hud().render(g, delta);
				}
			});
			event.registerAbove(SkyLyricsClient.id("now_playing"), SkyLyricsClient.id("record_card"), (g, delta) -> {
				if (!PhotoMode.framing()) {
					mod.card().render(g, delta);
				}
			});
		});
		modBus.addListener(EntityRenderersEvent.AddLayers.class, event -> {
			for (var skin : event.getSkins()) {
				AvatarRenderer<AbstractClientPlayer> avatar = event.getPlayerRenderer(skin);
				if (avatar != null) {
					Guard.run("hat layer", () -> avatar.addLayer(new HatLayer(avatar, mod.renderer())));
				}
			}
		});

		// Where Fabric's BEFORE_ENTITIES is: what is submitted here is drawn with the entities
		NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.AfterOpaqueBlocks.class, event -> {
			WorldRenderContext context = worldContext();
			mod.sky().render(context);
			mod.renderer().renderEarly(context);
		});
		// Fabric's END_MAIN: after water and glass; the particle pass draws what is submitted here
		NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.AfterTripwireBlocks.class,
				event -> mod.renderer().renderLate(worldContext()));
		NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> mod.clientTick(Minecraft.getInstance()));
		NeoForge.EVENT_BUS.addListener(InputEvent.InteractionKeyMappingTriggered.class, event -> {
			if (event.isAttack()) {
				mod.attackClicked();
			}
		});
		NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingIn.class, event -> mod.joinedWorld());
		NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> mod.leftWorld());
		NeoForge.EVENT_BUS.addListener(ScreenEvent.Init.Post.class, event -> Guard.run("title screen hookup", () -> {
			if (event.getScreen() instanceof TitleScreen title) {
				mod.titleScreenOpened(Minecraft.getInstance(), title);
			}
		}));
		NeoForge.EVENT_BUS.addListener(ScreenEvent.Render.Post.class, event -> {
			if (event.getScreen() instanceof TitleScreen title) {
				mod.titleScreenDrawn(title, event.getGuiGraphics());
			}
		});
		NeoForge.EVENT_BUS.addListener(GameShuttingDownEvent.class, event -> mod.stopping());
	}

	/** The level is drawn with a fresh camera-relative pose stack and the game's own submit storage. */
	private static WorldRenderContext worldContext() {
		return new WorldRenderContext(new PoseStack(), Minecraft.getInstance().gameRenderer.getSubmitNodeStorage());
	}
}
