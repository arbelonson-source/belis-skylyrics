package dev.beli.skylyrics.render;

import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/**
 * The render type the painted skies (Synthwave, Moonlight) and the eclipse's black disc go out through: vanilla's text
 * background type, with its blending and its fog, hidden behind nearer blocks like it, but leaving the depth as it was,
 * and keeping every pixel that is not fully transparent.
 * <p>
 * The text background type itself marks how near everything it draws is, and vanilla draws its clouds after the sky
 * (1.21.1 to 26.2), so every cloud farther away than the painted sky, which sits just short of the render-distance fog,
 * was hidden: at render distance 12 the clouds ended in a hard circle about 55 degrees up, and at 6 none showed at all.
 * Nothing needs the painted sky's depth: the blocks it stands behind are drawn before it, and the lyrics and the rest of
 * the sky effects after it (see {@link SkyEffects}). On 26.3, which has no text background type, the debug quads stand in
 * for it, and they already leave no depth.
 * <p>
 * The text background shader also throws away every pixel fainter than a tenth (1.21.1 to 26.2), and a painted sky is as
 * see-through as it is faded: at dusk, as the sky was switched on or off, or the sky pulse dipped, nothing showed until it
 * stood at a tenth, and then it came in over the whole sky at once (and went out the same way at dawn). So this type
 * draws with a copy of that shader ({@link #FRAGMENT}) that only throws away pixels with nothing left of them, as the
 * debug quads' shader does on 26.3. Should the copy not compile in some game, the sky goes out with vanilla's shader as
 * before rather than not at all.
 * <p>
 * With a shader pack on, the painted sky keeps the text background type: Iris draws that one with the pack's own
 * program, and has none for this one. (Iris throws away what is fainter than a tenth there too.)
 */
final class PaintedSkyType {
	private PaintedSkyType() {}

	/**
	 * The fragment shader the painted sky is drawn with when no shader pack is on, as a shader id: the file is
	 * {@code shaders/<path>.fsh} in its namespace. Each version's jar holds only its own version's painted sky shader
	 * files (paintedSkyShaders in build.gradle.kts): from 1.21.2 on Minecraft reads every shader file it finds as it loads
	 * its resources, and one importing a file that version doesn't have stops it loading any.
	 */
	//? if >=26.3 {
	/*static final String FRAGMENT = "minecraft:core/position_color";
	*///?} else if >=1.21.9 {
	static final String FRAGMENT = "skylyrics:core/painted_sky_1_21_9";
	//?} else if >=1.21.6 {
	/*static final String FRAGMENT = "skylyrics:core/painted_sky_1_21_6";
	*///?} else if >=1.21.2 {
	/*static final String FRAGMENT = "skylyrics:core/painted_sky_1_21_2";
	*///?} else {
	/*static final String FRAGMENT = "skylyrics:core/painted_sky_1_21_1";
	*///?}

	/**
	 * The shader program file that names {@link #FRAGMENT}, where Minecraft still has those (1.21.4 and older); empty where
	 * the render pipeline names its shaders itself.
	 */
	//? if >=1.21.5 {
	static final String PROGRAM = "";
	//?} else if >=1.21.2 {
	/*static final String PROGRAM = "skylyrics:core/painted_sky_1_21_2";
	*///?} else {
	/*static final String PROGRAM = "skylyrics:painted_sky_1_21_1";
	*///?}

	/** The type to draw the painted sky with; {@code shaders} when a shader pack is on. */
	static RenderType get(boolean shaders) {
		//? if >=26.3 {
		/*return RenderTypes.textBackground();
		*///?} else {
		return shaders ? RenderTypes.textBackground() : compiles() ? TYPE : VANILLA_FRAGMENT;
		//?}
	}

	//? if >=26.3 {
	/*// Nothing of its own: the debug quads that stand in for the text background type already leave no depth, and their
	// shader (position_color) only throws away fully transparent pixels
	*///?} else if >=26.2 {
	/*static final com.mojang.blaze3d.pipeline.RenderPipeline PIPELINE = pipeline("pipeline/painted_sky",
			net.minecraft.resources.Identifier.parse(FRAGMENT));
	// The same with vanilla's own fragment shader, for a game where PIPELINE's doesn't compile
	static final com.mojang.blaze3d.pipeline.RenderPipeline VANILLA_PIPELINE = pipeline("pipeline/painted_sky_vanilla",
			net.minecraft.resources.Identifier.withDefaultNamespace("core/text_background"));
	private static final RenderType TYPE = type("skylyrics_painted_sky", PIPELINE);
	private static final RenderType VANILLA_FRAGMENT = type("skylyrics_painted_sky_vanilla", VANILLA_PIPELINE);

	private static com.mojang.blaze3d.pipeline.RenderPipeline pipeline(String location, net.minecraft.resources.Identifier fragment) {
		return com.mojang.blaze3d.pipeline.RenderPipeline.builder(net.minecraft.client.renderer.RenderPipelines.GLOBALS_SNIPPET)
				.withBindGroupLayout(net.minecraft.client.renderer.BindGroupLayouts.MATRICES_PROJECTION)
				.withBindGroupLayout(net.minecraft.client.renderer.BindGroupLayouts.FOG)
				.withLocation(dev.beli.skylyrics.SkyLyricsClient.id(location))
				.withVertexShader("core/text_background")
				.withFragmentShader(fragment)
				.withColorTargetState(new com.mojang.blaze3d.pipeline.ColorTargetState(com.mojang.blaze3d.pipeline.BlendFunction.TRANSLUCENT))
				.withDepthStencilState(new com.mojang.blaze3d.pipeline.DepthStencilState(
						com.mojang.blaze3d.pipeline.DepthStencilState.DEFAULT.depthTest(), false))
				.withBindGroupLayout(net.minecraft.client.renderer.BindGroupLayouts.SAMPLER2)
				.withVertexBinding(0, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR_LIGHTMAP)
				.withPrimitiveTopology(com.mojang.blaze3d.PrimitiveTopology.QUADS)
				.build();
	}

	private static RenderType type(String name, com.mojang.blaze3d.pipeline.RenderPipeline pipeline) {
		return RenderType.create(name,
				net.minecraft.client.renderer.rendertype.RenderSetup.builder(pipeline).useLightmap().sortOnUpload().createRenderSetup());
	}
	*///?} else if >=26.1 {
	/*static final com.mojang.blaze3d.pipeline.RenderPipeline PIPELINE = pipeline("pipeline/painted_sky",
			net.minecraft.resources.Identifier.parse(FRAGMENT));
	// The same with vanilla's own fragment shader, for a game where PIPELINE's doesn't compile
	static final com.mojang.blaze3d.pipeline.RenderPipeline VANILLA_PIPELINE = pipeline("pipeline/painted_sky_vanilla",
			net.minecraft.resources.Identifier.withDefaultNamespace("core/rendertype_text_background"));
	private static final RenderType TYPE = type("skylyrics_painted_sky", PIPELINE);
	private static final RenderType VANILLA_FRAGMENT = type("skylyrics_painted_sky_vanilla", VANILLA_PIPELINE);

	private static com.mojang.blaze3d.pipeline.RenderPipeline pipeline(String location, net.minecraft.resources.Identifier fragment) {
		return com.mojang.blaze3d.pipeline.RenderPipeline.builder(
						net.minecraft.client.renderer.RenderPipelines.TEXT_SNIPPET, net.minecraft.client.renderer.RenderPipelines.FOG_SNIPPET)
				.withLocation(dev.beli.skylyrics.SkyLyricsClient.id(location))
				.withVertexShader("core/rendertype_text_background")
				.withFragmentShader(fragment)
				.withSampler("Sampler2")
				.withVertexFormat(com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR_LIGHTMAP, com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS)
				.withDepthStencilState(new com.mojang.blaze3d.pipeline.DepthStencilState(
						com.mojang.blaze3d.pipeline.DepthStencilState.DEFAULT.depthTest(), false))
				.build();
	}

	private static RenderType type(String name, com.mojang.blaze3d.pipeline.RenderPipeline pipeline) {
		return RenderType.create(name,
				net.minecraft.client.renderer.rendertype.RenderSetup.builder(pipeline).useLightmap().sortOnUpload().createRenderSetup());
	}
	*///?} else if >=1.21.5 {
	static final com.mojang.blaze3d.pipeline.RenderPipeline PIPELINE = pipeline("pipeline/painted_sky",
			net.minecraft.resources.Identifier.parse(FRAGMENT));
	// The same with vanilla's own fragment shader, for a game where PIPELINE's doesn't compile
	static final com.mojang.blaze3d.pipeline.RenderPipeline VANILLA_PIPELINE = pipeline("pipeline/painted_sky_vanilla",
			net.minecraft.resources.Identifier.withDefaultNamespace("core/rendertype_text_background"));
	private static final RenderType TYPE = type("skylyrics_painted_sky", PIPELINE);
	private static final RenderType VANILLA_FRAGMENT = type("skylyrics_painted_sky_vanilla", VANILLA_PIPELINE);

	private static com.mojang.blaze3d.pipeline.RenderPipeline pipeline(String location, net.minecraft.resources.Identifier fragment) {
		return com.mojang.blaze3d.pipeline.RenderPipeline.builder(
						net.minecraft.client.renderer.RenderPipelines.TEXT_SNIPPET, net.minecraft.client.renderer.RenderPipelines.FOG_SNIPPET)
				.withLocation(dev.beli.skylyrics.SkyLyricsClient.id(location))
				.withVertexShader("core/rendertype_text_background")
				.withFragmentShader(fragment)
				.withSampler("Sampler2")
				.withVertexFormat(com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR_LIGHTMAP, com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS)
				.withDepthWrite(false)
				.build();
	}

	private static RenderType type(String name, com.mojang.blaze3d.pipeline.RenderPipeline pipeline) {
		//? if >=1.21.11 {
		return RenderType.create(name,
				net.minecraft.client.renderer.rendertype.RenderSetup.builder(pipeline).useLightmap().sortOnUpload().createRenderSetup());
		//?} else {
		/*return RenderType.create(name, 1536, false, true, pipeline,
				RenderType.CompositeState.builder().setTextureState(RenderType.NO_TEXTURE).setLightmapState(RenderType.LIGHTMAP)
						.createCompositeState(false));
		*///?}
	}
	//?} else if >=1.21.2 {
	/*static final net.minecraft.client.renderer.ShaderProgram SHADER = new net.minecraft.client.renderer.ShaderProgram(
			net.minecraft.resources.Identifier.parse(PROGRAM), com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR_LIGHTMAP,
			net.minecraft.client.renderer.ShaderDefines.EMPTY);
	private static final RenderType TYPE = legacy("skylyrics_painted_sky", new RenderType.ShaderStateShard(SHADER));
	// The same with vanilla's own shader, for a game where SHADER doesn't compile
	private static final RenderType VANILLA_FRAGMENT = legacy("skylyrics_painted_sky_vanilla", RenderType.RENDERTYPE_TEXT_BACKGROUND_SHADER);

	private static RenderType legacy(String name, RenderType.ShaderStateShard shader) {
		return RenderType.create(name, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR_LIGHTMAP,
				com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, 1536, false, true,
				RenderType.CompositeState.builder()
						.setShaderState(shader)
						.setTextureState(RenderType.NO_TEXTURE)
						.setTransparencyState(RenderType.TRANSLUCENT_TRANSPARENCY)
						.setLightmapState(RenderType.LIGHTMAP)
						.setWriteMaskState(RenderType.COLOR_WRITE)
						.createCompositeState(false));
	}
	*///?} else {
	/*// Ours, made the first time the sky is drawn (see shader())
	private static net.minecraft.client.renderer.ShaderInstance shader;
	private static boolean shaderFailed;
	private static final RenderType TYPE = legacy("skylyrics_painted_sky", new RenderType.ShaderStateShard(PaintedSkyType::shader));
	// Not needed here: shader() falls back to vanilla's shader itself
	private static final RenderType VANILLA_FRAGMENT = TYPE;

	// The painted sky's shader, or vanilla's text background one if ours can't be made. Fabric's own shader class finds a
	// shader program file in the mod's namespace.
	private static net.minecraft.client.renderer.ShaderInstance shader() {
		if (shader == null && !shaderFailed) {
			try {
				shader = new net.fabricmc.fabric.impl.client.rendering.FabricShaderProgram(
						net.minecraft.client.Minecraft.getInstance().getResourceManager(), net.minecraft.resources.Identifier.parse(PROGRAM),
						com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR_LIGHTMAP);
			} catch (java.io.IOException | RuntimeException e) {
				shaderFailed = true;
				dev.beli.skylyrics.SkyLyricsClient.LOG.warn("Couldn't load the painted sky's shader, using vanilla's: {}", e.toString());
			}
		}
		return shader != null ? shader : net.minecraft.client.renderer.GameRenderer.getRendertypeTextBackgroundShader();
	}

	private static RenderType legacy(String name, RenderType.ShaderStateShard shader) {
		return RenderType.create(name, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR_LIGHTMAP,
				com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, 1536, false, true,
				RenderType.CompositeState.builder()
						.setShaderState(shader)
						.setTextureState(RenderType.NO_TEXTURE)
						.setTransparencyState(RenderType.TRANSLUCENT_TRANSPARENCY)
						.setLightmapState(RenderType.LIGHTMAP)
						.setWriteMaskState(RenderType.COLOR_WRITE)
						.createCompositeState(false));
	}
	*///?}

	/**
	 * Whether this game compiled the painted sky's own shader. Asked each time the sky is drawn: Minecraft keeps what it
	 * compiled (or failed to) until the resources reload, and compiles again after. Before Minecraft has a graphics device
	 * (in tests) there is nothing to ask, and the painted sky's own type is the answer.
	 */
	private static boolean compiles() {
		//? if >=26.3 {
		/*return true;
		*///?} else if >=1.21.5 {
		var device = com.mojang.blaze3d.systems.RenderSystem.tryGetDevice();
		return device == null || device.precompilePipeline(PIPELINE).isValid();
		//?} else if >=1.21.2 {
		/*var mc = net.minecraft.client.Minecraft.getInstance();
		return mc == null || mc.getShaderManager().getProgram(SHADER) != null;
		*///?} else {
		/*// shader() picks vanilla's itself when ours can't be made
		return true;
		*///?}
	}
}
