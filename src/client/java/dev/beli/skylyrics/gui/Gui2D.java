package dev.beli.skylyrics.gui;

//? if <1.21.6 {
/*import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.gui.GuiGraphics;

// Minecraft 1.21.5 and older have a 3D pose stack in the GUI; these give it the 2D calls newer versions have.
public final class Gui2D {
	private Gui2D() {
	}

	public static void translate(GuiGraphics g, float x, float y) {
		PoseStack pose = g.pose();
		pose.translate(x, y, 0);
	}

	public static void scale(GuiGraphics g, float x, float y) {
		PoseStack pose = g.pose();
		pose.scale(x, y, 1);
	}

	public static void rotate(GuiGraphics g, float radians) {
		PoseStack pose = g.pose();
		pose.mulPose(Axis.ZP.rotation(radians));
	}

	/** Lays a 2D affine map (what the newer 2D pose multiplies by) onto the 3D stack. */
	public static void mul(GuiGraphics g, org.joml.Matrix3x2f m) {
		PoseStack pose = g.pose();
		pose.mulPose(new org.joml.Matrix4f(m.m00, m.m01, 0, 0, m.m10, m.m11, 0, 0, 0, 0, 1, 0, m.m20, m.m21, 0, 1));
	}

	// Older versions have no layers: whatever is drawn later is already on top.
	public static void nextLayer(GuiGraphics g) {
	}
}
*///?}
