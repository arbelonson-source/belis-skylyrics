package dev.beli.skylyrics.neoforge;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;

/** The two things the world drawing takes from Fabric's context of the same name. */
public record WorldRenderContext(PoseStack matrices, SubmitNodeCollector commandQueue) {
}
