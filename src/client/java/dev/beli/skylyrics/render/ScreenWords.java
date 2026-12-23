package dev.beli.skylyrics.render;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix3x2f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The World layout's letters, kept from the world pass and drawn on the HUD instead (with a shader pack, whose fog, night
 * tint and haze wash out text drawn in the world). Each run of letters keeps the model matrix it would have been drawn
 * with; on the HUD that matrix is projected with the world's own view, so a card sits where it floats, as big as it
 * floats, and keeps the way it faces and leans (as a flat, perspective-free copy of its plane: three points of it are
 * projected and the HUD text is laid on them). Draw order is the world pass's: shadow, edge and glow, then the face.
 */
final class ScreenWords implements WorldWords.Out {
	/** How far along each text axis the plane is sampled; a line of text is 9 units tall, so this is about one line. */
	private static final float SPAN = 8f;
	private static final class Run {
		final Matrix4f model = new Matrix4f();
		float x, y;
		FormattedCharSequence seq;
		int argb;
	}

	private final List<Run> runs = new ArrayList<>();
	private int count;
	private final Vector3f at = new Vector3f();
	/** A run's corner and the two points along its text axes, on screen; kept so a frame projects them into nothing new. */
	private final Vector3f o = new Vector3f(), ex = new Vector3f(), ey = new Vector3f();
	private final Matrix3x2f plane = new Matrix3x2f();

	/** Forgets last frame's runs; the world pass calls this before it records. */
	void clear() {
		count = 0;
	}

	boolean isEmpty() {
		return count == 0;
	}

	@Override
	public void text(PoseStack pose, float x, float y, FormattedCharSequence seq, int argb, Font.DisplayMode mode) {
		if (count == runs.size()) {
			runs.add(new Run());
		}
		Run r = runs.get(count++);
		r.model.set(pose.last().pose());
		r.x = x;
		r.y = y;
		r.seq = seq;
		r.argb = argb;
	}

	/** Draws what the world pass recorded, then forgets it. */
	void draw(GuiGraphics g, Font font) {
		int w = g.guiWidth(), h = g.guiHeight();
		try {
			for (int i = 0; i < count; i++) {
				Run r = runs.get(i);
				if (!ScreenLayer.project(r.model.transformPosition(r.x, r.y, 0, at), w, h, o)) {
					continue; // behind you
				}
				if (!ScreenLayer.project(r.model.transformPosition(r.x + SPAN, r.y, 0, at), w, h, ex)
						|| !ScreenLayer.project(r.model.transformPosition(r.x, r.y + SPAN, 0, at), w, h, ey)) {
					continue;
				}
				plane.set((ex.x - o.x) / SPAN, (ex.y - o.y) / SPAN, (ey.x - o.x) / SPAN, (ey.y - o.y) / SPAN, o.x, o.y);
				g.pose().pushMatrix();
				try {
					g.pose().mul(plane);
					g.drawString(font, r.seq, 0, 0, r.argb, false);
				} finally {
					g.pose().popMatrix();
				}
			}
		} finally {
			for (int i = 0; i < count; i++) {
				runs.get(i).seq = null; // not holding last frame's text
			}
			count = 0;
		}
	}
}
