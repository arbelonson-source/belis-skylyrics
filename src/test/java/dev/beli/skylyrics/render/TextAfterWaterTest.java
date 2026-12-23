package dev.beli.skylyrics.render;

//? if >=26.4 {
/*import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.vertex.PoseStack;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.feature.TextFeatureRenderer;
import net.minecraft.client.renderer.feature.phase.TranslucentFeatureRenderPhase;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
*///?}

/**
 * On 26.4 the lyrics submit their words before water, ice and stained glass are drawn, and vanilla sorts the text into
 * phases drawn before them too (see {@link TextAfterWater}): water in front of the words painted over them, and the faded
 * letters of a line coming or going cut holes in water behind them. Their text must go to the phase drawn after the
 * translucent terrain, as on the other versions; nobody else's text, and not see-through text (drawn after the whole
 * world anyway). Nothing to check on the other versions, which submit the words where they are drawn after them.
 */
class TextAfterWaterTest {
	//? if >=26.4 {
	/*@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@Test
	void theLyricsTextGoesAfterTheWater() {
		for (int alpha : new int[] {255, 128}) { // a sung line (the solid phase) and a fading one (the translucent text)
			SubmitNodeCollection to = new SubmitNodeCollection(false, new TranslucentFeatureRenderPhase());
			boolean[] taken = new boolean[1];
			TextAfterWater.run(() -> taken[0] = TextAfterWater.route(to, new PoseStack(), Font.DisplayMode.NORMAL, 0xF000F0, text(alpha)));
			assertTrue(taken[0], "the lyrics' text at alpha " + alpha + " is left to vanilla, which draws it before the water");
			assertFalse(to.afterTerrain.isEmpty(), "the lyrics' text isn't in the phase after the translucent terrain");
			assertTrue(to.texts.isEmpty() && to.solid.isEmpty());
		}
	}

	@Test
	void otherTextIsLeftWhereVanillaPutsIt() {
		SubmitNodeCollection to = new SubmitNodeCollection(false, new TranslucentFeatureRenderPhase());
		// Text from anyone else (a sign, a name tag), outside the lyrics' submitting
		assertFalse(TextAfterWater.route(to, new PoseStack(), Font.DisplayMode.NORMAL, 0xF000F0, text(255)));
		// See-through text has a pass of its own after the whole world
		TextAfterWater.run(() -> assertFalse(TextAfterWater.route(to, new PoseStack(), Font.DisplayMode.SEE_THROUGH, 0xF000F0, text(255))));
		// Improved Transparency draws every translucent phase as one
		SubmitNodeCollection oit = new SubmitNodeCollection(true, new TranslucentFeatureRenderPhase());
		TextAfterWater.run(() -> assertFalse(TextAfterWater.route(oit, new PoseStack(), Font.DisplayMode.NORMAL, 0xF000F0, text(255))));
		assertTrue(to.afterTerrain.isEmpty() && oit.oitTranslucent.isEmpty());
	}

	@Test
	void thePhaseAfterTheTerrainIsDrawnAfterWaterIceAndGlass() throws Exception {
		// Without Improved Transparency: the translucent features, the translucent terrain (water, ice, stained glass),
		// then what goes after it
		ClassNode node = new ClassNode();
		try (InputStream in = getClass().getClassLoader().getResourceAsStream("net/minecraft/client/renderer/LevelRenderer.class")) {
			new ClassReader(in.readAllBytes()).accept(node, 0);
		}
		MethodNode m = node.methods.stream().filter(x -> x.name.equals("executeClassicTransparency")).findFirst().orElseThrow();
		List<String> calls = new ArrayList<>();
		for (AbstractInsnNode insn : m.instructions.toArray()) {
			if (insn instanceof MethodInsnNode call && List.of("executeTranslucent", "renderGroup", "executeTranslucentAfterTerrain").contains(call.name)) {
				calls.add(call.name);
			}
		}
		assertTrue(calls.equals(List.of("executeTranslucent", "renderGroup", "executeTranslucentAfterTerrain")), calls.toString());
	}

	private static TextFeatureRenderer.Content text(int alpha) {
		return new TextFeatureRenderer.Content.Text(0, 0, FormattedCharSequence.EMPTY, false, alpha << 24 | 0xFFFFFF, 0, 0);
	}
	*///?}
}
