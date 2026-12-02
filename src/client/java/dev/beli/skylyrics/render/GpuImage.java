package dev.beli.skylyrics.render;

//? if >=26.4-pre-3 {
/*import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

// A picture the game draws by name, smoothly scaled with its edges clamped. 26.4 has no dynamic texture class that takes
// new pixels: a picture is put on the GPU as a texture of its own and handed to the texture manager as an outside texture,
// and a new picture replaces it. Render thread only. The older versions' builds use their DynamicTexture directly.
final class GpuImage {
	private final Identifier id;
	private final String label;
	private @Nullable TextureResources current;

	GpuImage(Identifier id, String label) {
		this.id = id;
		this.label = label;
	}

	// Puts the picture on the GPU under the name, in place of the one before. The picture is closed here: it isn't needed after.
	void set(NativeImage image) {
		TextureResources next;
		try {
			next = TextureResources.from2dImage(() -> label, image, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
		} finally {
			image.close();
		}
		Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(next));
		TextureResources old = current;
		current = next;
		if (old != null) {
			old.close();
		}
	}

	// Takes the name and the picture off again.
	void release() {
		Minecraft.getInstance().getTextureManager().release(id);
		TextureResources old = current;
		current = null;
		if (old != null) {
			old.close();
		}
	}
}
*///?}
