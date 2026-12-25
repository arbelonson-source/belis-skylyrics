package dev.beli.skylyrics.render;

/**
 * When the photo key's picture is taken, frame by frame, and what happens to the HUD around it. Kept free of Minecraft so
 * it can be tested. A press hides the HUD for a frame or a few (the game's own F1, for those frames only), the last of
 * them is the picture, and each frame gives F1 back as the player had it before the game reads a key again.
 */
final class PhotoPlan {
	/** What a frame is for: nothing (an ordinary frame), drawn without the HUD but not kept, or the picture. */
	enum Step {
		NONE, SETTLE, SHOOT
	}

	/** Frames without the HUD before the picture. From 26.1 the game works the HUD out before the world, so one always is. */
	static final int SETTLE = 1;
	/** With a shader pack: packs blend each frame with the ones before it, and the hand would still show as a ghost. */
	static final int SETTLE_SHADERS = 10;
	/** While the lyrics fade in: their fade counts a slow frame as 0.1 s at most, so it takes this many frames in a slow game. */
	static final int SETTLE_FADE = 4;
	/** A slow game doesn't wait for all of those, nor long for lyrics still fading in: the first frame this long after the first one is the picture. */
	static final long SETTLE_NS = 500_000_000L;
	/** A press no frame could act on for this long is forgotten: a picture that late would only surprise. */
	static final long FORGET_NS = 2_000_000_000L;

	private boolean asked;
	/** When the key was pressed or, once under way, when the last frame for the picture began. */
	private long lastAt;
	private long settleStart;
	private int settled;
	/** Whether the HUD is hidden by us right now, not by the player. */
	private boolean holding;

	/** The key was pressed. A press while a picture is on its way changes nothing: one picture is taken. */
	void press(long now) {
		if (!asked) {
			asked = true;
			lastAt = now;
			settled = 0;
		}
	}

	/** Whether a picture is on its way; all an ordinary frame ever asks. */
	boolean waiting() {
		return asked;
	}

	/**
	 * What the frame about to be drawn is for. {@code ready}: a world is drawn and no menu is over it. When it isn't, the
	 * picture is dropped, not kept for later. {@code fadingIn}: the lyrics are on their way in (the player's F1 had hidden
	 * them until this picture), and a picture now would show them half there.
	 */
	Step next(boolean ready, boolean shaders, boolean fadingIn, long now) {
		if (!asked) {
			return Step.NONE;
		}
		if (!ready || now - lastAt > FORGET_NS) {
			asked = false;
			return Step.NONE;
		}
		lastAt = now;
		if (settled == 0) {
			settleStart = now;
		}
		if (settled >= (shaders ? SETTLE_SHADERS : SETTLE) && !fadingIn
				|| settled >= (fadingIn ? SETTLE_FADE : SETTLE) && now - settleStart > SETTLE_NS) {
			asked = false;
			return Step.SHOOT;
		}
		settled++;
		return Step.SETTLE;
	}

	/** Before a frame without the HUD: whether it has to be hidden now, or the player's own F1 already does. */
	boolean hides(boolean hidden) {
		holding = !hidden;
		return holding;
	}

	/** After it, drawn or failed: whether the HUD has to be shown again. Only once, and only if it was us who hid it. */
	boolean shows(boolean hidden) {
		boolean show = holding && hidden;
		holding = false;
		return show;
	}
}
