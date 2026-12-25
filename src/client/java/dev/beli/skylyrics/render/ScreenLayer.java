package dev.beli.skylyrics.render;

import dev.beli.skylyrics.SkyLyricsClient;
import dev.beli.skylyrics.config.SkyLyricsConfig;
import java.lang.reflect.Method;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
//? if >=26.1 {
/*import org.joml.Matrix4fc;
*///?}
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Lets the sky lyrics be drawn on the HUD instead of in the world. Shader packs light and fog
 * everything drawn in the world and paint their own clouds over it; the HUD comes after all of
 * that, so text drawn there stays bright. The lyrics keep their spot in the sky because the
 * spot is projected with the exact matrices the world was drawn with this frame.
 */
public final class ScreenLayer {
	private static final Matrix4f viewProjection = new Matrix4f();
	private static final Vector4f clip = new Vector4f();
	private static final FrustumIntersection frustum = new FrustumIntersection();
	private static float pixelsPerUnit;
	private static float unitsAcross;
	private static float lookX, lookY, lookZ, tanHalfH, tanHalfV;
	private static boolean captured;
	private static Method irisInstance, irisShadersOn;
	private static boolean irisLookedUp;
	/** World frames captured so far; with {@link #shadersAskedAt} it says whether the shader answer is from this frame. */
	private static long frames;
	private static long shadersAskedFrame = -1, shadersAskedAt;
	private static boolean shadersAnswer;
	/** Set when the shader answer changed since {@link #takeShaderFlip} last asked. */
	private static boolean shaderFlipped;
	/** Longest a shader answer is kept even when no world frame comes (a menu): short enough that a toggle shows at once. */
	private static final long SHADERS_KEEP_NS = 50_000_000L;

	private ScreenLayer() {}

	/** Called at the start of every world frame (see LevelRendererMixin). */
	//? if >=26.1 {
	/*public static void capture(Matrix4fc view, Matrix4fc projection) {
	*///?} else {
	public static void capture(Matrix4f view, Matrix4f projection) {
	//?}
		viewProjection.set(projection).mul(view);
		frustum.set(viewProjection);
		pixelsPerUnit = projection.m11();
		unitsAcross = projection.m00();
		// The view turns the world into camera space, which looks down -z, so the look direction is minus its third row
		lookX = -view.m02();
		lookY = -view.m12();
		lookZ = -view.m22();
		tanHalfH = 1 / projection.m00();
		tanHalfV = 1 / projection.m11();
		captured = true;
		frames++;
	}

	/** Points {@code view} at where the camera looked this frame; with no frame captured yet it counts everything as visible. */
	static SkyView lookInto(SkyView view) {
		return captured ? view.set(lookX, lookY, lookZ, tanHalfH, tanHalfV) : view.clear();
	}

	/** World frames captured so far: what changes when {@link #lookInto} would give a different answer. */
	static long frames() {
		return frames;
	}

	/** Tangent of half the vertical field of view the world was drawn with this frame, or 0 before the first frame. */
	static float tanHalfV() {
		return captured ? tanHalfV : 0;
	}

	/** Tangent of half the horizontal field of view the world was drawn with this frame (it follows the window's shape), or 0 before the first frame. */
	static float tanHalfH() {
		return captured ? tanHalfH : 0;
	}

	public static boolean ready() {
		return captured;
	}

	/**
	 * F1: the HUD, and with it the screen layer, isn't drawn. Not so in a photo key's picture: it hides the HUD too, but
	 * draws the screen layer itself ({@link PhotoMode#lyrics}), so the lyrics are where they always are.
	 */
	static boolean hudHidden() {
		return !PhotoMode.framing() && gameHudHidden();
	}

	/** The game's own F1 switch, a photo key's picture or not. */
	static boolean gameHudHidden() {
		//? if >=26.2 {
		/*return Minecraft.getInstance().gui.hud.isHidden();
		*///?} else {
		return Minecraft.getInstance().options.hideGui;
		//?}
	}

	/** Whether the World layout's words go on the screen layer this frame ({@link #worldWordsOnScreen}). */
	static boolean worldWordsOnScreen(SkyLyricsConfig cfg) {
		return captured && cfg.layer == SkyLyricsConfig.Layer.AUTO && worldWordsOnScreen(cfg.layer, shadersOn(), hudHidden());
	}

	public static boolean active(SkyLyricsConfig cfg) {
		// The HUD isn't drawn while F1 hides it, so lyrics that should stay visible go back to the world.
		if (hudHidden()) {
			return false;
		}
		// Hide in caves wins over Show underground: they'd contradict, and hidden lyrics aren't drawn anyway.
		boolean showUnderground = cfg.showUnderground && !cfg.hideInCaves;
		boolean rain = raining();
		// Under cover matters to Show underground and to rain (whose fog doesn't reach you there); asked only then
		boolean underground = (showUnderground || rain) && Visibility.underground(Minecraft.getInstance());
		return wanted(cfg.layer, cfg.seeThroughBlocks, shadersOn(), rain, underground, showUnderground);
	}

	/**
	 * Whether the lyrics are drawn on the screen layer, from everything that bears on it. One answer per frame, so a
	 * frame draws the world copy or the screen copy, never both and never neither.
	 *
	 * @param rain            raining in this world, as {@link #raining(float, boolean, boolean)} says
	 * @param underground     under cover, as {@link Visibility#underground(Minecraft)} says (with its hysteresis)
	 * @param showUnderground the Show underground too setting, already off when Hide in caves is on
	 */
	static boolean wanted(SkyLyricsConfig.Layer layer, boolean seeThrough, boolean shaders, boolean rain,
			boolean underground, boolean showUnderground) {
		if (layer == SkyLyricsConfig.Layer.SCREEN) {
			return true;
		}
		return switch (layer) {
			case SCREEN -> true;
			// "Never draw on top" is the player's own choice: blocks are meant to hide the lyrics
			case WORLD -> false;
			// See-through text in the world gets painted over by clouds, so only keep it there
			// when blocks are meant to hide it and nothing would wash it out.
			// Rain's fog never reaches under a roof (the game thins it with the sky light where you are): there the blocks
			// hide the lyrics, unless Show underground too says otherwise.
			// Under rock the sky is behind it, so the screen is the only place to see it
			case AUTO -> seeThrough || shaders || rain && !underground || underground && showUnderground;
		};
	}

	/**
	 * Whether the World layout's words are drawn on the screen layer. Only "Draw on top: Auto" with a shader pack does it:
	 * the pack's fog, night tint and haze wash in-world text out. An explicit choice keeps the words in the world as
	 * before, and so do rain, see-through and caves (they only ever moved Arc and Lines). With the HUD hidden (F1)
	 * the screen layer isn't drawn, so the words stay in the world.
	 */
	static boolean worldWordsOnScreen(SkyLyricsConfig.Layer layer, boolean shaders, boolean hudHidden) {
		return layer == SkyLyricsConfig.Layer.AUTO && shaders && !hudHidden;
	}

	/** Rain pulls the fog in close enough to swallow the sky text, so it goes on screen too. */
	static boolean raining() {
		ClientLevel level = Minecraft.getInstance().level;
		return level != null && raining(level.getRainLevel(1f), level.dimensionType().hasSkyLight(), level.dimensionType().hasCeiling());
	}

	/**
	 * Whether rain at {@code rainLevel} counts in a world with or without sky light and a ceiling: only where weather can
	 * be at all, as the game has it. The server tells every player when the Overworld's rain starts or stops, in the Nether
	 * and the End too, and there the rain level it leaves stays put although no rain falls and no fog comes: in the End,
	 * with blocks meant to hide the lyrics, a shower in the Overworld put them on top of every block until you left.
	 */
	static boolean raining(float rainLevel, boolean hasSkyLight, boolean hasCeiling) {
		return rainLevel > 0f && hasSkyLight && !hasCeiling;
	}

	/**
	 * Screen position of a camera-relative point, with z holding how many GUI pixels one block
	 * spans at that distance. Null when the point is behind the camera.
	 */
	public static Vector3f project(Vector3f offset, int width, int height) {
		Vector3f out = new Vector3f();
		return project(offset, width, height, out) ? out : null;
	}

	/**
	 * {@link #project(Vector3f, int, int)} written into {@code out}, for a caller that projects many points a frame: false
	 * (and {@code out} left as it was) when the point is behind the camera. {@code out} may be {@code offset}.
	 */
	public static boolean project(Vector3f offset, int width, int height, Vector3f out) {
		clip.set(offset.x, offset.y, offset.z, 1f).mul(viewProjection);
		if (clip.w < 0.05f) {
			return false;
		}
		float x = (clip.x / clip.w * 0.5f + 0.5f) * width;
		float y = (0.5f - clip.y / clip.w * 0.5f) * height;
		out.set(x, y, height * 0.5f * pixelsPerUnit / clip.w);
		return true;
	}

	/**
	 * Whether a camera-relative box (half size in blocks, facing the camera) reaches into the view,
	 * with an extra margin as a fraction of the screen. Allocates nothing.
	 */
	static boolean inView(Vector3f centre, float halfW, float halfH, float margin) {
		if (!captured) {
			return false;
		}
		clip.set(centre.x, centre.y, centre.z, 1f).mul(viewProjection);
		if (clip.w < 0.05f) {
			return false;
		}
		float x = Math.abs(clip.x / clip.w) - halfW * unitsAcross / clip.w;
		float y = Math.abs(clip.y / clip.w) - halfH * pixelsPerUnit / clip.w;
		return x < 1 + 2 * margin && y < 1 + 2 * margin;
	}

	/** Whether a ball round a camera-relative point, radius in blocks, reaches into the view. Allocates nothing. */
	static boolean ballInView(Vector3f centre, float radius) {
		return captured && frustum.testSphere(centre.x, centre.y, centre.z, radius);
	}

	/** Whether shaders were switched on or off since the last call; the switch stalls the game for a moment. */
	static boolean takeShaderFlip() {
		boolean flipped = shaderFlipped;
		shaderFlipped = false;
		return flipped;
	}

	/** Asks Iris through its public API, without needing Iris to build or run. */
	public static boolean shadersOn() {
		// Asked up to three times a frame, and each ask is a reflective call: answer once per world frame
		long now = System.nanoTime();
		if (answerKept(shadersAskedFrame, frames, shadersAskedAt, now)) {
			return shadersAnswer;
		}
		boolean answer = askIris();
		if (shadersAskedFrame != -1 && answer != shadersAnswer) {
			shaderFlipped = true;
		}
		shadersAnswer = answer;
		shadersAskedFrame = frames;
		shadersAskedAt = now;
		return shadersAnswer;
	}

	/** Whether an answer given at {@code askedAt} in frame {@code askedFrame} still stands in frame {@code frame} at {@code now}. */
	static boolean answerKept(long askedFrame, long frame, long askedAt, long now) {
		return askedFrame == frame && now - askedAt < SHADERS_KEEP_NS;
	}

	private static boolean askIris() {
		if (!irisLookedUp) {
			irisLookedUp = true;
			if (FabricLoader.getInstance().isModLoaded("iris")) {
				try {
					Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
					irisInstance = api.getMethod("getInstance");
					irisShadersOn = api.getMethod("isShaderPackInUse");
				} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
					SkyLyricsClient.LOG.warn("Couldn't reach the Iris API, assuming no shaders: {}", e.toString());
					SkyLyricsClient.LOG.debug("Iris API lookup failed", e);
				}
			}
		}
		if (irisShadersOn == null) {
			return false;
		}
		return askShaders(irisInstance, irisShadersOn, e -> {
			irisShadersOn = null; // switched off for the rest of the session, like a failed lookup
			SkyLyricsClient.LOG.warn("Iris's shader question failed, assuming no shaders from now on: {}", e.toString());
			SkyLyricsClient.LOG.debug("Iris shader question failed", e);
		});
	}

	/**
	 * Asks Iris whether a shader pack is in use. This runs in the world-render events with nothing around it, so whatever
	 * Iris's API does (throws, or answers with a type this build does not expect after a rename) is handed to
	 * {@code failed} (once, the caller switches the question off) and answered as "no shaders", never thrown.
	 */
	static boolean askShaders(Method instance, Method inUse, java.util.function.Consumer<Throwable> failed) {
		try {
			return (boolean) inUse.invoke(instance.invoke(null));
		} catch (Exception | LinkageError e) { // not the JVM's own fatal errors
			failed.accept(e instanceof java.lang.reflect.InvocationTargetException && e.getCause() != null ? e.getCause() : e);
			return false;
		}
	}
}
