package dev.beli.skylyrics.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import dev.beli.skylyrics.render.SmoothPages;
import net.minecraft.client.gui.font.FontTexture;
import net.minecraft.client.renderer.texture.AbstractTexture;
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
abstract class FontTextureMixin extends AbstractTexture {
	/** Whether this page is one of the smooth ones, for our own TrueType letters only. */
	@Unique
	private boolean skylyrics$smooth;

	@Inject(method = "<init>", at = @At("TAIL"))
	private void skylyrics$smoothGlyphs(CallbackInfo ci) {
		// unguarded: sets a flag and takes a sampler the game keeps ready, inside the game's own page set-up
		if (SmoothPages.newPageSmooth()) {
			skylyrics$smooth = true;
			// Clamped so glyphs on the page border don't pick up the opposite edge
			sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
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
