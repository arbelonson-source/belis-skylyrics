package dev.beli.skylyrics.render;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.config.SkyLyricsConfig.Animation;
import dev.beli.skylyrics.config.SkyLyricsConfig.WorldArrival;
import dev.beli.skylyrics.config.SkyLyricsConfig.WorldLeave;
import net.minecraft.client.Minecraft;

/**
 * How calm the lyrics' flashes and motion are. Minecraft's own accessibility options are followed: Hide Lightning Flashes
 * turns the line-start flashes off, Distortion Effects scales the motion. The mod's own Calm motion switch does both at
 * once, whatever those two say, and also stills the motion a player picked in the mod, which Minecraft's options leave
 * alone ({@link #drift}, {@link #animation}, {@link #arrival}, {@link #leave}). With it off nothing here differs from
 * before it existed. Everything here that takes the option as an argument is plain maths, so it can be tested without a game.
 */
final class Calm {
	/** Line-start flashes begin at most this often (WCAG: no more than three flashes in any one second). */
	static final long FLASH_GAP_NS = 333_333_333L;

	private Calm() {
	}

	/** Whether the mod's own Calm motion is on. */
	static boolean on() {
		return SkyLyricsConfig.get().calmMotion;
	}

	/** Whether nothing may flash: Hide Lightning Flashes, or Calm motion. */
	static boolean hideFlashes() {
		if (on()) {
			return true;
		}
		Minecraft mc = Minecraft.getInstance();
		return mc != null && mc.options != null && mc.options.hideLightningFlash().get();
	}

	/** Vanilla's Distortion Effects, 0 to 1 (1 when it can't be read); 0 with Calm motion. */
	static float motion() {
		if (on()) {
			return 0;
		}
		Minecraft mc = Minecraft.getInstance();
		return mc == null || mc.options == null ? 1 : motion(mc.options.screenEffectScale().get());
	}

	/** The option's value as a 0 to 1 scale; anything unreadable counts as full motion. */
	static float motion(double option) {
		return Double.isNaN(option) ? 1 : (float) Math.max(0, Math.min(1, option));
	}

	/**
	 * The scale of a motion Minecraft's options leave alone, because the player picked it in the mod or it is slow (the Float up
	 * setting, the night sky's drift, an Arc word coming up): 1, or 0 with Calm motion.
	 */
	static float drift() {
		return on() ? 0 : 1;
	}

	/** How lines come in: as picked, or with {@code calm} on one of the two that move nothing, Words and Fade. */
	static Animation animation(boolean calm, Animation picked) {
		return calm && picked != Animation.WORDS ? Animation.FADE : picked;
	}

	/** How World words come: as picked, or with {@code calm} on they fade in where they stand. */
	static WorldArrival arrival(boolean calm, WorldArrival picked) {
		return calm ? WorldArrival.FADE : picked;
	}

	/** How World words go: as picked, or with {@code calm} on Shrink, which at no motion is a plain fade. */
	static WorldLeave leave(boolean calm, WorldLeave picked) {
		return calm ? WorldLeave.SHRINK : picked;
	}

	/** Seconds since a line-start flash began, or NaN (the steady look every effect already has) when flashes are hidden. */
	static float flashSince(boolean hide, float since) {
		return hide ? Float.NaN : since;
	}

	/** A flash's strength, 0 when flashes are hidden. */
	static float flash(boolean hide, float strength) {
		return hide ? 0 : strength;
	}

	/** A motion's distance from where it rests, scaled: 0 leaves it still, 1 leaves it as it was. */
	static float around(float value, float rest, float scale) {
		return rest + (value - rest) * scale;
	}

	/** Whether a line starting at {@code now} may start a flash, given when the last one started. */
	static boolean flashDue(long lastStart, long now) {
		return now - lastStart >= FLASH_GAP_NS;
	}
}
