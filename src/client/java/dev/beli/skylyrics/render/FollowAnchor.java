package dev.beli.skylyrics.render;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

/**
 * The Follow rule shared by the lyrics and the sky effects that gather round them, so the two can't drift apart:
 * with Lazy follow off the anchor snaps to where you look; with it on, it stays put until you turn far away and then
 * catches up until you are nearly facing it again.
 */
final class FollowAnchor {
	static final float LAZY_START = 38f;
	static final float LAZY_STOP = 4f;
	static final float LAZY_SPEED = 2.2f;

	private FollowAnchor() {
	}

	/**
	 * Whether Lazy follow counts: World words ignore it (its setting is hidden there), so the sparkles must too; only the
	 * note line of an instrumental song, drawn like Lines even in World, still goes by it, like by Placement (see
	 * {@link #floating}).
	 */
	static boolean lazy(boolean lazyFollow, SkyLyricsConfig.Layout layout, boolean instrumental) {
		return lazyFollow && (layout != SkyLyricsConfig.Layout.WORLD || instrumental);
	}

	/**
	 * Whether the lyrics float close by and follow your view. World words ignore Placement (its setting is hidden there,
	 * and they gather by Direction), so one left on Floating must not pull the sparkles round with you; only the note
	 * line of an instrumental song, drawn like Lines even in World, still goes by it.
	 */
	static boolean floating(SkyLyricsConfig.Placement placement, SkyLyricsConfig.Layout layout, boolean instrumental) {
		return placement == SkyLyricsConfig.Placement.FLOATING && (layout != SkyLyricsConfig.Layout.WORLD || instrumental);
	}

	/**
	 * Whether the anchor is chasing the camera this frame, given whether it was and the yaw gap in degrees. Lazy follow
	 * starts at {@link #lazyStart} for the view the game has now (the FOV slider and the window).
	 */
	static boolean following(boolean was, boolean lazy, float yawGap) {
		return following(was, lazy, yawGap, lazy ? lazyStart(viewTanHalfWide()) : LAZY_START);
	}

	/** {@link #following(boolean, boolean, float)} with lazy follow starting once the gap is past {@code start} degrees. */
	static boolean following(boolean was, boolean lazy, float yawGap, float start) {
		if (!lazy) {
			return true;
		}
		float gap = Math.abs(Mth.wrapDegrees(yawGap));
		if (gap > start) {
			return true;
		}
		if (gap < LAZY_STOP) {
			return false;
		}
		return was;
	}

	/** How far inside the side of the view lazy follow starts, when {@link #LAZY_START} would be past it. */
	static final float EDGE = 4f;

	/**
	 * How far you turn before lazy follow catches up, for a view with {@code tanHalfWide} (see
	 * {@link LyricsRenderer#tanHalfWide}): {@link #LAZY_START}, or a little less than half the view's width when that is
	 * narrower (a low FOV, a tall window), so the lyrics don't sit off the side of the screen without following. The
	 * default 70 FOV in a wide window is unchanged.
	 */
	static float lazyStart(double tanHalfWide) {
		double half = Math.toDegrees(Math.atan(tanHalfWide));
		if (!(half > 0)) {
			return LAZY_START;
		}
		return (float) Math.max(LAZY_STOP + 2, Math.min(LAZY_START, half - EDGE));
	}

	/** {@link LyricsRenderer#tanHalfWide} for the game's FOV slider and window, or a 70 degree 16:9 view where there is no game (tests). */
	static double viewTanHalfWide() {
		Minecraft mc = Minecraft.getInstance();
		if (mc == null || mc.options == null || mc.getWindow() == null) {
			return LyricsRenderer.tanHalfWide(70, 16, 9);
		}
		return LyricsRenderer.tanHalfWide(mc.options.fov().get(), mc.getWindow().getWidth(), mc.getWindow().getHeight());
	}

	/**
	 * The pitch floating lyrics (Lines, and an instrumental's note line) and the sparkles round them aim at: half the
	 * Height above where you look ({@code camPitch}, negative looking up), at most 15 degrees. It isn't held within 90:
	 * looking nearly straight up it runs on over the top, past -90, and the lyrics' turn (yaw, then this pitch) and the
	 * sky effects' sphere carry on smoothly there, so the lyrics keep their place above the crosshair, upright, as at
	 * any other pitch; the same looking down with a negative Height. Held within 85, they came down onto the crosshair
	 * past 74 degrees up and sat 5 below it straight up.
	 */
	static float floatingPitch(float camPitch, float height) {
		return camPitch - Math.min(height, 30) * 0.5f;
	}

	/** How fast the anchor moves per second; infinite means snap. */
	static float speed(boolean lazy) {
		return lazy ? LAZY_SPEED : Float.POSITIVE_INFINITY;
	}

	/** True when the anchor has no usable value yet (never set, or a bad camera value got in) and must start over. */
	static boolean needsInit(float anchorYaw, float anchorPitch) {
		return !Float.isFinite(anchorYaw) || !Float.isFinite(anchorPitch);
	}
}
