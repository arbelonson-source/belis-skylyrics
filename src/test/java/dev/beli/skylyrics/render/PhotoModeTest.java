package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;

import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The photo key against the game's own F1 switch, menus and world, with a stand-in for the game that holds only those:
 * the HUD is hidden while a picture's frame is drawn, the lyrics are not, and afterwards F1 is as the player had it.
 */
class PhotoModeTest {
	private Minecraft before;
	private Minecraft mc;

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	private static <T> T bare(Class<T> type) throws Exception {
		Class<?> unsafe = Class.forName("sun.misc.Unsafe");
		Field f = unsafe.getDeclaredField("theUnsafe");
		f.setAccessible(true);
		return type.cast(unsafe.getMethod("allocateInstance", Class.class).invoke(f.get(null), type));
	}

	/** Sets the one field of {@code in} (an object, or a class for a static one) that is declared as {@code type}. */
	private static Object put(Object in, Class<?> type, Object value) throws Exception {
		boolean isStatic = in instanceof Class<?>;
		for (Class<?> c = isStatic ? (Class<?>) in : in.getClass(); c != null; c = c.getSuperclass()) {
			for (Field f : c.getDeclaredFields()) {
				if (f.getType() == type && Modifier.isStatic(f.getModifiers()) == isStatic) {
					f.setAccessible(true);
					Object old = f.get(isStatic ? null : in);
					f.set(isStatic ? null : in, value);
					return old;
				}
			}
		}
		throw new AssertionError("no " + type + " in " + in);
	}

	@BeforeEach
	void standIn() throws Exception {
		mc = bare(Minecraft.class);
		put(mc, Options.class, bare(Options.class));
		Gui gui = bare(Gui.class);
		put(mc, Gui.class, gui);
		//? if >=26.2 {
		/*put(gui, net.minecraft.client.gui.Hud.class, bare(net.minecraft.client.gui.Hud.class));
		*///?}
		put(mc, ClientLevel.class, bare(ClientLevel.class));
		put(mc, LocalPlayer.class, bare(LocalPlayer.class));
		before = (Minecraft) put(Minecraft.class, Minecraft.class, mc);
	}

	@AfterEach
	void giveBack() throws Exception {
		menu(false);
		while (PhotoMode.waiting()) {
			frame(false);
		}
		put(Minecraft.class, Minecraft.class, before);
	}

	private void menu(boolean open) throws Exception {
		//? if >=26.2 {
		/*put(mc.gui, net.minecraft.client.gui.screens.Screen.class, open ? bare(PauseScreen.class) : null);
		*///?} else {
		mc.screen = open ? bare(PauseScreen.class) : null;
		//?}
	}

	private void f1(boolean hidden) {
		//? if >=26.2 {
		/*if (mc.gui.hud.isHidden() != hidden) {
			mc.gui.hud.toggle();
		}
		*///?} else {
		mc.options.hideGui = hidden;
		//?}
	}

	private boolean frame(boolean world) {
		PhotoMode.before(mc, world);
		return PhotoMode.after(mc, true);
	}

	@Test
	void theFrameHasNoHudButKeepsTheLyricsAndF1IsAsItWas() {
		for (boolean f1 : new boolean[] {false, true}) {
			f1(f1);
			assertEquals(f1, ScreenLayer.hudHidden());
			PhotoMode.press(mc);
			assertTrue(PhotoMode.waiting());
			boolean picture = false;
			int frames = 0;
			while (PhotoMode.waiting()) {
				PhotoMode.before(mc, true);
				assertTrue(ScreenLayer.gameHudHidden(), "the HUD is hidden, F1 " + f1);
				assertFalse(ScreenLayer.hudHidden(), "the lyrics act as if it weren't, F1 " + f1);
				picture = PhotoMode.after(mc, true);
				assertEquals(f1, ScreenLayer.gameHudHidden(), "back as the player had it, F1 " + f1);
				assertEquals(f1, ScreenLayer.hudHidden());
				frames++;
			}
			assertTrue(picture, "the last frame is the picture");
			assertEquals(1 + PhotoPlan.SETTLE, frames);
		}
	}

	/** 1.21.1 runs the song bar's place with the HUD hidden too, and leaves it alone while a picture's frame is drawn. */
	@Test
	void everyFrameWithoutTheHudCountsAsOneThePictureItselfToo() throws IOException {
		PhotoMode.press(mc);
		for (int i = 0; i <= PhotoPlan.SETTLE; i++) {
			assertFalse(PhotoMode.framing());
			PhotoMode.before(mc, true);
			assertTrue(PhotoMode.framing(), "frame " + i);
			PhotoMode.after(mc, true);
		}
		assertFalse(PhotoMode.framing());
		String client = Files.readString(Path.of("src/client/java/dev/beli/skylyrics/SkyLyricsClient.java"));
		assertTrue(client.contains("if (!PhotoMode.framing()) {") && !client.contains("PhotoMode.waiting()"),
				"waiting() is over by the picture's own frame, and the bar and the card would start to fade out in it");
	}

	/**
	 * NeoForge draws a mod's own HUD layers with the HUD hidden too (only the game's layers ask F1 there). In a picture's
	 * frame the song bar and the record card would see the hidden HUD, start to fade out and be in the picture, and the
	 * lyrics, drawn for the picture already, would be drawn once more.
	 */
	@Test
	void neoForgesLayersKnowAPicturesFrame() throws IOException {
		String source = Files.readString(Path.of("src/neoforge/java/dev/beli/skylyrics/neoforge/SkyLyricsNeoForge.java"));
		int from = source.indexOf("RegisterGuiLayersEvent.class");
		String[] layers = source.substring(from, source.indexOf("EntityRenderersEvent.AddLayers.class", from)).split("event\\.register");
		assertEquals(4, layers.length, "the lyrics, the song bar and the record card");
		for (int i = 1; i < layers.length; i++) {
			assertTrue(layers[i].contains("PhotoMode.framing()"), "a layer drawn in a picture's frame as in any other:" + layers[i]);
		}
	}

	@Test
	void aFrameThatFailedIsNoPictureAndF1IsStillGivenBack() {
		PhotoMode.press(mc);
		frame(true);
		PhotoMode.before(mc, true);
		assertTrue(ScreenLayer.gameHudHidden());
		assertFalse(PhotoMode.after(mc, false));
		assertFalse(ScreenLayer.gameHudHidden());
		assertFalse(PhotoMode.waiting());
	}

	@Test
	void theFramesAMenuOpensInAreNoPicture() throws Exception {
		PhotoMode.press(mc);
		frame(true);
		PhotoMode.before(mc, true);
		menu(true); // the window lost focus: the game pauses while it draws the frame
		assertFalse(PhotoMode.after(mc, true));
		assertFalse(ScreenLayer.gameHudHidden());
		// Opened between two frames: the HUD isn't touched any more
		menu(false);
		PhotoMode.press(mc);
		frame(true);
		menu(true);
		PhotoMode.before(mc, true);
		assertFalse(ScreenLayer.gameHudHidden());
		assertFalse(PhotoMode.after(mc, true));
		assertFalse(PhotoMode.waiting());
	}

	@Test
	void aWorldLeftInBetweenOrAFrameWithoutItIsNoPicture() throws Exception {
		PhotoMode.press(mc);
		frame(true);
		assertFalse(frame(false), "the game draws no world");
		assertFalse(PhotoMode.waiting());
		PhotoMode.press(mc);
		frame(true);
		put(mc, ClientLevel.class, null);
		assertFalse(frame(true), "the world is gone");
		assertFalse(PhotoMode.waiting());
		PhotoMode.press(mc);
		assertFalse(PhotoMode.waiting(), "no world, nothing to take");
	}

	@Test
	void theKeyDoesNothingInAMenu() throws Exception {
		menu(true);
		PhotoMode.press(mc);
		assertFalse(PhotoMode.waiting());
	}

	@Test
	void theLyricsAskTheAnswerThatKnowsThePhotoKey() throws IOException {
		String source = Files.readString(Path.of("src/client/java/dev/beli/skylyrics/render/LyricsRenderer.java"));
		assertTrue(source.contains("cfg.hideWithF1 && ScreenLayer.hudHidden()"));
		assertFalse(source.contains("hideGui") || source.contains("hud.isHidden()"), "F1 asked past the photo key: the lyrics would miss the picture");
	}
}
