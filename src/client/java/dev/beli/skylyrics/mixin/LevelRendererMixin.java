package dev.beli.skylyrics.mixin;

//? if >=1.21.6 {
import com.mojang.blaze3d.buffers.GpuBufferSlice;
//?}
//? if >=1.21.2 {
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
//?} else {
/*import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.LightTexture;
*///?}
import dev.beli.skylyrics.render.ScreenLayer;
import dev.beli.skylyrics.render.SkyTint;
import dev.beli.skylyrics.util.Guard;
//? if <26.1 {
import net.minecraft.client.Camera;
//?}
import net.minecraft.client.DeltaTracker;
//? if <1.21.6 {
/*import net.minecraft.client.renderer.GameRenderer;
*///?}
import net.minecraft.client.renderer.LevelRenderer;
//? if >=26.1 && <26.2 {
/*import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
*///?}
//? if >=26.1 {
/*import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4fc;
*///?} else {
import org.joml.Matrix4f;
//?}
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Notes the matrices and the fog colour the world is drawn with, for the sky lyrics on the HUD ({@link ScreenLayer},
 * {@link SkyTint}). Optional (require = 0): without them the lyrics keep working and only that placement falls back
 * (nothing captured means everything counts as visible, and the sky colour stays its default), so a mod that changes
 * these methods must not stop the game from starting. Sodium and Iris only add handlers at the same points; none cancels.
 */
@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {
	//? if >=26.2 {
	/*@Inject(method = "render", at = @At("HEAD"), require = 0)
	*///?} else {
	@Inject(method = "renderLevel", at = @At("HEAD"), require = 0)
	//?}
	private void skylyrics$captureMatrices(
			//? if >=1.21.2 {
			GraphicsResourceAllocator allocator,
			//?}
			//? if >=26.4 {
			/*boolean outline, CameraRenderState camera, GpuBufferSlice fog, boolean sectionOcclusion, CallbackInfo ci) {
		Guard.run("world view matrices", () -> ScreenLayer.capture(camera.viewRotationMatrix, camera.projectionMatrix));
			*///?} else if >=26.3 {
			/*boolean outline, CameraRenderState camera, GpuBufferSlice fog, Vector4f fogColor, boolean sky,
			boolean sectionOcclusion, CallbackInfo ci) {
		Guard.run("world view matrices", () -> ScreenLayer.capture(camera.viewRotationMatrix, camera.projectionMatrix));
			*///?} else if >=26.2 {
			/*DeltaTracker delta, boolean outline, CameraRenderState camera, Matrix4fc view, GpuBufferSlice fog,
			Vector4f fogColor, boolean sky, CallbackInfo ci) {
		Guard.run("world view matrices", () -> ScreenLayer.capture(view, camera.projectionMatrix));
			*///?} else if >=26.1 {
			/*DeltaTracker delta, boolean outline, CameraRenderState camera, Matrix4fc view, GpuBufferSlice fog,
			Vector4f fogColor, boolean sky, ChunkSectionsToRender sections, CallbackInfo ci) {
		Guard.run("world view matrices", () -> ScreenLayer.capture(view, camera.projectionMatrix));
			*///?} else if >=1.21.9 {
			DeltaTracker delta, boolean outline, Camera camera, Matrix4f view, Matrix4f projection, Matrix4f culling,
			GpuBufferSlice fog, Vector4f fogColor, boolean sky, CallbackInfo ci) {
		Guard.run("world view matrices", () -> ScreenLayer.capture(view, projection));
			//?} else if >=1.21.6 {
			/*DeltaTracker delta, boolean outline, Camera camera, Matrix4f view, Matrix4f projection,
			GpuBufferSlice fog, Vector4f fogColor, boolean sky, CallbackInfo ci) {
		Guard.run("world view matrices", () -> ScreenLayer.capture(view, projection));
			*///?} else if >=1.21.2 {
			/*DeltaTracker delta, boolean outline, Camera camera, GameRenderer renderer, Matrix4f view,
			Matrix4f projection, CallbackInfo ci) {
		Guard.run("world view matrices", () -> ScreenLayer.capture(view, projection));
			*///?} else {
			/*DeltaTracker delta, boolean outline, Camera camera, GameRenderer renderer, LightTexture light,
			Matrix4f view, Matrix4f projection, CallbackInfo ci) {
		Guard.run("world view matrices", () -> ScreenLayer.capture(view, projection));
			*///?}
		//? if >=26.4 {
		/*Guard.run("sky fog colour", () -> SkyTint.fog(camera.fogData.color)); // 26.4 keeps the fog colour with the camera's state, no longer passes it in
		*///?} else if >=1.21.6 {
		Guard.run("sky fog colour", () -> SkyTint.fog(fogColor));
		//?}
	}
	//? if <1.21.2 {
	/*
	// 1.21.1 sets the fog colour in a static helper just before the sky is drawn; read it back once it has been set
	@Inject(method = "renderLevel", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
			target = "Lnet/minecraft/client/renderer/FogRenderer;levelFogColor()V"), require = 0)
	private void skylyrics$fogColor(DeltaTracker delta, boolean outline, Camera camera, GameRenderer renderer,
			LightTexture light, Matrix4f view, Matrix4f projection, CallbackInfo ci) {
		Guard.run("sky fog colour", () -> {
			float[] fog = RenderSystem.getShaderFogColor();
			SkyTint.fog(new Vector4f(fog[0], fog[1], fog[2], 1));
		});
	}
	*///?} else if <1.21.6 {
	/*
	// 1.21.5 works the fog colour out inside renderLevel instead of passing it in
	@com.llamalad7.mixinextras.injector.ModifyExpressionValue(method = "renderLevel", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/FogRenderer;computeFogColor(Lnet/minecraft/client/Camera;FLnet/minecraft/client/multiplayer/ClientLevel;IF)Lorg/joml/Vector4f;"), require = 0)
	private Vector4f skylyrics$fogColorValue(Vector4f fogColor) {
		Guard.run("sky fog colour", () -> SkyTint.fog(fogColor));
		return fogColor;
	}
	*///?}
}
