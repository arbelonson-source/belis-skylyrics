package dev.beli.skylyrics.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.beli.skylyrics.render.RgbaGlyph;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * A TrueType letter's image, as Minecraft uploads it onto a font page. Once marked (see {@link GlyphStitcherMixin}) it
 * says it has colour, so it lands on a full-colour page, and its grey mask is turned into a picture on the way there.
 * Every pixel gets the mask's value in all four channels, which with Minecraft's plain text shader looks exactly like
 * the mask did with its mask shader.
 */
@Mixin(targets = "com.mojang.blaze3d.font.TrueTypeGlyphProvider$Glyph$1")
abstract class TrueTypeGlyphMixin implements RgbaGlyph {
	//? if >=26.3 {
	/*@Unique
	private static final String WRITE = "Lcom/mojang/renderpearl/api/commands/CommandEncoder;writeToTexture(Lcom/mojang/renderpearl/api/textures/GpuTexture;Lcom/mojang/blaze3d/platform/NativeImage;IIII)V";
	*///?} else if >=26.2 {
	/*@Unique
	private static final String WRITE = "Lcom/mojang/blaze3d/systems/CommandEncoder;writeToTexture(Lcom/mojang/blaze3d/textures/GpuTexture;Lcom/mojang/blaze3d/platform/NativeImage;IIII)V";
	*///?} else if >=1.21.6 {
	@Unique
	private static final String WRITE = "Lcom/mojang/blaze3d/systems/CommandEncoder;writeToTexture(Lcom/mojang/blaze3d/textures/GpuTexture;Lcom/mojang/blaze3d/platform/NativeImage;IIIIIIII)V";
	//?} else {
	/*@Unique
	private static final String WRITE = "Lcom/mojang/blaze3d/systems/CommandEncoder;writeToTexture(Lcom/mojang/blaze3d/textures/GpuTexture;Lcom/mojang/blaze3d/platform/NativeImage;IIIIIII)V";
	*///?}

	@Unique
	private boolean skylyrics$picture;

	/** The picture made for the upload in progress, freed once it's on the page. */
	@Unique
	private NativeImage skylyrics$uploading;

	@Override
	public void skylyrics$asPicture() {
		// unguarded: sets a flag
		skylyrics$picture = true;
	}

	// A return-value change, not a cancel: the game's own answer (and any other mod's change to it) still runs
	@ModifyReturnValue(method = "isColored", at = @At("RETURN"))
	private boolean skylyrics$colored(boolean colored) {
		// unguarded: reads a flag
		return skylyrics$picture || colored;
	}

	//? if >=26.4-pre-3 {
	/*// 26.4's image writes itself to the page (the encoder is only handed to it), so the call is swapped, with the mask
	// replaced by the picture; the game closes the mask, this closes the picture
	@WrapOperation(method = "upload", at = @At(value = "INVOKE",
			target = "Lcom/mojang/blaze3d/platform/NativeImage;writeToGpuTexture(Lcom/mojang/renderpearl/api/commands/CommandEncoder;Lcom/mojang/renderpearl/api/textures/GpuTexture;IIII)V"))
	private void skylyrics$toPicture(NativeImage mask, com.mojang.renderpearl.api.commands.CommandEncoder encoder,
			com.mojang.renderpearl.api.textures.GpuTexture texture, int a, int b, int c, int d, Operation<Void> original) {
		if (!skylyrics$picture) {
			original.call(mask, encoder, texture, a, b, c, d);
			return;
		}
		int width = mask.getWidth();
		int height = mask.getHeight();
		try (NativeImage picture = new NativeImage(NativeImage.Format.RGBA, width, height, false)) {
			for (int y = 0; y < height; y++) {
				for (int x = 0; x < width; x++) {
					picture.setPixel(x, y, (mask.getLuminanceOrAlpha(x, y) & 0xFF) * 0x01010101);
				}
			}
			original.call(picture, encoder, texture, a, b, c, d);
		}
	}
	*///?} else if >=1.21.5 {
	@ModifyArg(method = "upload", at = @At(value = "INVOKE", target = WRITE), index = 1)
	private NativeImage skylyrics$toPicture(NativeImage mask) {
		// unguarded: has no fallback (the page is made for full-colour pictures, so the unconverted mask would be uploaded
		// wrongly); the picture it makes is freed on every way out, and it only copies pixels
		if (!skylyrics$picture) {
			return mask;
		}
		int width = mask.getWidth();
		int height = mask.getHeight();
		NativeImage picture = new NativeImage(NativeImage.Format.RGBA, width, height, false);
		skylyrics$uploading = picture; // from here on the wrapper below frees it, even if the loop throws
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				picture.setPixel(x, y, (mask.getLuminanceOrAlpha(x, y) & 0xFF) * 0x01010101);
			}
		}
		return picture;
	}

	// Wraps the whole upload so the picture is freed even when the upload throws
	//? if >=26.3 {
	/*@WrapMethod(method = "upload")
	private void skylyrics$freePicture(int x, int y, com.mojang.renderpearl.api.textures.GpuTexture texture, Operation<Void> original) {
		// unguarded: only frees the picture, in a finally
	*///?} else {
	@WrapMethod(method = "upload")
	private void skylyrics$freePicture(int x, int y, com.mojang.blaze3d.textures.GpuTexture texture, Operation<Void> original) {
		// unguarded: only frees the picture, in a finally
	//?}
		try {
			original.call(x, y, texture);
		} finally {
			if (skylyrics$uploading != null) {
				skylyrics$uploading.close();
				skylyrics$uploading = null;
			}
		}
	}
	//?} else if >=1.21.2 {
	/*// 1.21.4 uploads the mask by calling upload on the image itself, so the call is swapped instead of its argument
	@WrapOperation(method = "upload", at = @At(value = "INVOKE",
			target = "Lcom/mojang/blaze3d/platform/NativeImage;upload(IIIIIIIZ)V"))
	private void skylyrics$toPicture(NativeImage mask, int level, int x, int y, int skipX, int skipY, int width,
			int height, boolean autoClose, Operation<Void> original) {
		// unguarded: has no fallback (the page is made for full-colour pictures, so the unconverted mask would be uploaded
		// wrongly); the picture it makes is freed on every way out, and it only copies pixels
		if (!skylyrics$picture) {
			original.call(mask, level, x, y, skipX, skipY, width, height, autoClose);
			return;
		}
		NativeImage picture = new NativeImage(NativeImage.Format.RGBA, mask.getWidth(), mask.getHeight(), false);
		try {
			for (int py = 0; py < mask.getHeight(); py++) {
				for (int px = 0; px < mask.getWidth(); px++) {
					picture.setPixel(px, py, (mask.getLuminanceOrAlpha(px, py) & 0xFF) * 0x01010101);
				}
			}
			picture.upload(level, x, y, skipX, skipY, width, height, true);
		} catch (RuntimeException | Error e) {
			picture.close(); // closing twice is harmless, so this is safe even if upload already closed it
			throw e;
		}
		if (autoClose) {
			mask.close();
		}
	}
	*///?} else {
	/*// 1.21.1 uploads the mask the same way, with blur and close flags instead of the 1.21.4 close flag; our pictures also
	// ask for smooth scaling and clamped edges here, since each upload sets them
	@WrapOperation(method = "upload", at = @At(value = "INVOKE",
			target = "Lcom/mojang/blaze3d/platform/NativeImage;upload(IIIIIIIZZ)V"))
	private void skylyrics$toPicture(NativeImage mask, int level, int x, int y, int skipX, int skipY, int width,
			int height, boolean blur, boolean autoClose, Operation<Void> original) {
		// unguarded: has no fallback (the page is made for full-colour pictures, so the unconverted mask would be uploaded
		// wrongly); the picture it makes is freed on every way out, and it only copies pixels
		if (!skylyrics$picture) {
			original.call(mask, level, x, y, skipX, skipY, width, height, blur, autoClose);
			return;
		}
		NativeImage picture = new NativeImage(NativeImage.Format.RGBA, mask.getWidth(), mask.getHeight(), false);
		try {
			for (int py = 0; py < mask.getHeight(); py++) {
				for (int px = 0; px < mask.getWidth(); px++) {
					picture.setPixelRGBA(px, py, (mask.getLuminanceOrAlpha(px, py) & 0xFF) * 0x01010101);
				}
			}
			picture.upload(level, x, y, skipX, skipY, width, height, true, true, false, true);
		} catch (RuntimeException | Error e) {
			picture.close(); // closing twice is harmless, so this is safe even if upload already closed it
			throw e;
		}
		if (autoClose) {
			mask.close();
		}
	}
	*///?}
}
