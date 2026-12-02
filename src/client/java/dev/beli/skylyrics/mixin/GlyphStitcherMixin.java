package dev.beli.skylyrics.mixin;

//? if >=1.21.9 {
import com.mojang.blaze3d.font.GlyphBitmap;
import com.mojang.blaze3d.font.GlyphInfo;
import net.minecraft.client.gui.font.GlyphStitcher;
import net.minecraft.client.gui.font.glyphs.BakedSheetGlyph;
//?} else {
/*import com.mojang.blaze3d.font.SheetGlyphInfo;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
*///?}
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.beli.skylyrics.render.SmoothPages;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Where a font's letters are put onto its pages. Letters of our own TrueType fonts are marked to be stored as full
 * pictures (see {@link dev.beli.skylyrics.render.RgbaGlyph}) before Minecraft picks a page for them, and only they go on
 * the smooth pages; a letter our fonts borrow from Minecraft's font goes on a sharp page of its own (see
 * {@link SmoothPages}). Every other font is left alone. The pages hear which kind of letter is coming only until the
 * stitch returns (or throws), so no other font's page is ever made while it is up.
 */
//? if >=1.21.9 {
@Mixin(GlyphStitcher.class)
//?} else {
/*@Mixin(FontSet.class)
*///?}
abstract class GlyphStitcherMixin {
	//? if >=1.21.9 {
	@Shadow
	@Final
	private Identifier texturePrefix;

	@WrapMethod(method = "stitch")
	private BakedSheetGlyph skylyrics$pagesByKind(GlyphInfo info, GlyphBitmap bitmap, Operation<BakedSheetGlyph> original) {
		// unguarded: only sets flags, and the finally puts them back even if the game's own stitching throws
		boolean before = SmoothPages.begin(texturePrefix.getNamespace(), bitmap);
		try {
			return original.call(info, bitmap);
		} finally {
			SmoothPages.end(before);
		}
	}
	//?} else {
	/*@Shadow
	@Final
	private Identifier name;

	@WrapMethod(method = "stitch")
	private BakedGlyph skylyrics$pagesByKind(SheetGlyphInfo bitmap, Operation<BakedGlyph> original) {
		// unguarded: only sets flags, and the finally puts them back even if the game's own stitching throws
		boolean before = SmoothPages.begin(name.getNamespace(), bitmap);
		try {
			return original.call(bitmap);
		} finally {
			SmoothPages.end(before);
		}
	}
	*///?}
}
