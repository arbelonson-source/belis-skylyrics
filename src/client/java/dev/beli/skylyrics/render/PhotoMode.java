package dev.beli.skylyrics.render;

import dev.beli.skylyrics.SkyLyricsClient;
import dev.beli.skylyrics.util.Guard;
import java.util.function.Consumer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * The photo key: one press saves one picture without the hand, the HUD, the chat and the crosshair but with the lyrics, as
 * Minecraft's own screenshot (its folder, its message, its log). The game's own F1 hides what it hides, for just the frames
 * {@link PhotoPlan} asks for, and only while such a frame is drawn: keys are read between frames, so the player's F1 is
 * never lost. An ordinary frame asks {@link #waiting} and nothing else.
 */
public final class PhotoMode {
	private static final PhotoPlan plan = new PhotoPlan();
	private static PhotoPlan.Step step = PhotoPlan.Step.NONE;
	/** Whether the frame being drawn has its lyrics already: NeoForge's own layer asks for them too. */
	private static boolean lyricsDrawn;

	private PhotoMode() {}

	/** The key was pressed. In a menu, or with no world, there is nothing to take. */
	public static void press(Minecraft mc) {
		if (ready(mc)) {
			plan.press(System.nanoTime());
		}
	}

	/** Whether a picture is on its way. */
	public static boolean waiting() {
		return plan.waiting();
	}

	/** Whether the frame being drawn is one without the HUD for the photo key's picture. */
	public static boolean framing() {
		return step != PhotoPlan.Step.NONE;
	}

	/** Before a frame, while {@link #waiting}: hides the HUD if the frame is for a picture. {@code world}: it draws the world. */
	public static void before(Minecraft mc, boolean world) {
		LyricsRenderer lyrics = lyricsRenderer();
		step = plan.next(world && ready(mc), ScreenLayer.shadersOn(), lyrics != null && lyrics.fadingIn(), System.nanoTime());
		lyricsDrawn = false;
		if (framing() && plan.hides(ScreenLayer.gameHudHidden())) {
			hideHud(mc, true);
		}
	}

	/**
	 * After it, also when drawing it failed: F1 is again as the player had it. Says whether the frame is the picture. It
	 * calls nothing that can fail, so the caller doesn't guard it: a pause after an error elsewhere must not keep the HUD hidden.
	 */
	public static boolean after(Minecraft mc, boolean drawn) {
		// A window that lost focus opens the pause menu as the frame is drawn: that is no clean picture
		boolean picture = step == PhotoPlan.Step.SHOOT && drawn && ready(mc);
		step = PhotoPlan.Step.NONE;
		if (plan.shows(ScreenLayer.gameHudHidden())) {
			hideHud(mc, false);
		}
		return picture;
	}

	/** Saves the frame just drawn the way the game's F2 does, and says so as F2 does (in chat, and to the Narrator). */
	public static void save(Minecraft mc) {
		//? if >=26.2 {
		/*Screenshot.grab(mc, false);
		*///?} else {
		Consumer<Component> say = message -> mc.execute(() -> Guard.run("photo key message", () -> SkyLyricsClient.sayInChat(mc, message)));
		Screenshot.grab(mc.gameDirectory, mc.getMainRenderTarget(), say);
		//?}
	}

	/**
	 * Called as the game starts its HUD: with the HUD hidden the lyrics' own place on it isn't drawn (they go there with a
	 * shader pack, in rain, or when they show through blocks), so a picture's frame draws them here. Once a frame: on
	 * NeoForge the lyrics' own place is drawn with the HUD hidden too, and asks here as well.
	 */
	public static void lyrics(GuiGraphics g, DeltaTracker delta) {
		LyricsRenderer lyrics = framing() && !lyricsDrawn ? lyricsRenderer() : null;
		if (lyrics != null) {
			lyricsDrawn = true;
			lyrics.renderHud(g, delta);
		}
	}

	private static LyricsRenderer lyricsRenderer() {
		SkyLyricsClient mod = SkyLyricsClient.get();
		return mod == null ? null : mod.renderer();
	}

	private static boolean ready(Minecraft mc) {
		//? if >=26.2 {
		/*return mc.level != null && mc.player != null && mc.gui.screen() == null && mc.gui.overlay() == null;
		*///?} else {
		return mc.level != null && mc.player != null && mc.screen == null && mc.getOverlay() == null;
		//?}
	}

	private static void hideHud(Minecraft mc, boolean hide) {
		//? if >=26.2 {
		/*if (mc.gui.hud.isHidden() != hide) {
			mc.gui.hud.toggle();
		}
		*///?} else {
		mc.options.hideGui = hide;
		//?}
	}
}
