package dev.beli.skylyrics.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import dev.beli.skylyrics.render.SmoothPages;
import net.minecraft.client.gui.font.FontTexture;
//? if >=26.4-pre-3 {
/*import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
*///?} else {
import net.minecraft.client.renderer.texture.AbstractTexture;
//?}
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Minecraft samples glyph pages with nearest-pixel filtering, which suits its pixel font but makes our
 * TrueType letters jagged whenever they are drawn larger or smaller than the page. Only the pages made for our own
 * TrueType letters get smooth filtering, and they take no other letter; a pixel letter one of our fonts borrows from
 * Minecraft's font goes on a page that keeps the vanilla look, as every other font's pages do (see {@link SmoothPages}).
 */
@Mixin(FontTexture.class)
//? if >=26.4-pre-3 {
/*abstract class FontTextureMixin {
	@Shadow
	@Final
	@Mutable
	private TextureResources texture;
	@Shadow
	@Final
	private TextureManager textureManager;
	@Shadow
	@Final
	private Identifier textureId;
*///?} else {
abstract class FontTextureMixin extends AbstractTexture {
//?}
	/** Whether this page is one of the smooth ones, for our own TrueType letters only. */
	@Unique
	private boolean skylyrics$smooth;

	@Inject(method = "<init>", at = @At("TAIL"))
	private void skylyrics$smoothGlyphs(CallbackInfo ci) {
		// unguarded: sets a flag and takes a sampler the game keeps ready, inside the game's own page set-up
		if (SmoothPages.newPageSmooth()) {
			skylyrics$smooth = true;
			// Clamped so glyphs on the page border don't pick up the opposite edge
			//? if >=26.4-pre-3 {
			/*// 26.4 pages have their sampler in the texture's resources: the same picture on the GPU with the smooth one, put
			// in the texture manager in place of the page's own
			TextureResources smooth = new TextureResources(texture.texture(), texture.textureView(),
					RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR), texture.dumpModifier());
			texture = smooth;
			textureManager.registerProvider(textureId, new ExternalTextureProvider(smooth));
			*///?} else {
			sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
			//?}
		}
	}

	/** A page takes only its own kind of letter: a smooth page our smooth letters, any other page every other letter. */
	@Inject(method = "add", at = @At("HEAD"), cancellable = true)
	private void skylyrics$ownKindOnly(CallbackInfoReturnable<?> cir) {
		// unguarded: compares two flags
		if (!SmoothPages.takes(skylyrics$smooth)) {
			cir.setReturnValue(null);
		}
	}
}
