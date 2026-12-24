package dev.beli.skylyrics.render;

/**
 * On 26.4 the words in the world go out at COLLECT_SUBMITS, as END_MAIN, where the other versions submit them after water,
 * ice and stained glass are drawn, hands over no way to submit there. Vanilla sorts each text it is handed into a phase:
 * see-through text into its own pass after the whole world (nothing to do there), fully opaque text into the solid phase
 * and faded text into the translucent features, both drawn before the translucent terrain. So without a shader pack and
 * with See through blocks off, water, ice and stained glass in front of the words painted over them (where the other
 * versions hide the words behind them like behind any block), and the faded letters of a line coming or going, nearer
 * than the water, cut holes in it, as they marked their depth before it was drawn.
 * <p>
 * While the lyrics submit their words ({@link #run}), a hook in 26.4's text submitting (SubmitTextMixin) hands their
 * text, see-through text aside, to {@link #route}, which puts it in vanilla's own phase for what goes after the translucent
 * terrain (where the rain-catching particles and the block outline go): the words are drawn after water, ice and stained
 * glass, as on the other versions. With Improved Transparency on, 26.4 draws every translucent phase as one, in no order,
 * and the text is left where vanilla puts it.
 */
public final class TextAfterWater {
	private TextAfterWater() {}

	/** True while the lyrics submit their words (on the render thread only). */
	private static boolean lyrics;

	/** Whether the lyrics are submitting their words right now (render thread). */
	public static boolean submitting() {
		return lyrics;
	}

	/** Runs {@code submit} with the text it submits going after the translucent terrain (on 26.4; elsewhere just runs it). */
	static void run(Runnable submit) {
		boolean was = lyrics;
		lyrics = true;
		try {
			submit.run();
		} finally {
			lyrics = was;
		}
	}

	//? if >=26.4 {
	/*// Puts a text vanilla is about to sort into its phase after the translucent terrain instead, when the lyrics are
	// submitting it, it isn't see-through and translucent things are drawn in order; true when it did (and vanilla must
	// not submit it again)
	public static boolean route(net.minecraft.client.renderer.SubmitNodeCollection to, com.mojang.blaze3d.vertex.PoseStack pose,
			net.minecraft.client.gui.Font.DisplayMode mode, int light, net.minecraft.client.renderer.feature.TextFeatureRenderer.Content content) {
		if (!lyrics || mode == net.minecraft.client.gui.Font.DisplayMode.SEE_THROUGH || to.afterTerrain == to.texts) {
			return false;
		}
		to.afterTerrain.submit(new net.minecraft.client.renderer.feature.TextFeatureRenderer.Submit(
				new org.joml.Matrix4f(pose.last().pose()), mode, light, content));
		return true;
	}
	*///?}
}
