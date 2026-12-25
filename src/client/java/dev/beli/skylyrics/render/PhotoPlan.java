package dev.beli.skylyrics.render;

/** When the photo key's picture is taken, frame by frame. Kept free of Minecraft so it can be tested. */
final class PhotoPlan {
	enum Step {
		NONE, SETTLE, SHOOT
	}

	static final int SETTLE = 1, SETTLE_SHADERS = 10;
	static final long SETTLE_NS = 500_000_000L, FORGET_NS = 2_000_000_000L;

	private boolean asked;

	void press(long now) {
		asked = true;
	}

	boolean waiting() {
		return asked;
	}

	Step next(boolean ready, boolean shaders, long now) {
		return asked ? Step.SHOOT : Step.NONE;
	}

	boolean hides(boolean hidden) {
		return true;
	}

	boolean shows(boolean hidden) {
		return true;
	}
}
