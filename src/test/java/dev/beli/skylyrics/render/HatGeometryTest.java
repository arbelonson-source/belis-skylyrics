package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The hats' vertices (position, colour, light, order) stay exactly as they were, and a quad costs no garbage. */
class HatGeometryTest {
	/** Folds every vertex it is given into a hash, allocating nothing itself. */
	private static final class Hasher implements VertexConsumer {
		long hash = 1125899906842597L;
		int vertices;

		private void mix(int v) {
			hash = 31 * hash + v;
		}

		@Override
		public VertexConsumer addVertex(com.mojang.blaze3d.vertex.PoseStack.Pose pose, float x, float y, float z) {
			return addVertex(x, y, z);
		}

		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			mix(Float.floatToIntBits(x));
			mix(Float.floatToIntBits(y));
			mix(Float.floatToIntBits(z));
			vertices++;
			return this;
		}

		@Override
		public VertexConsumer setColor(int r, int g, int b, int a) {
			mix(r << 24 | g << 16 | b << 8 | a);
			return this;
		}

		@Override
		public VertexConsumer setColor(int argb) {
			mix(argb);
			return this;
		}

		@Override
		public VertexConsumer setUv(float u, float v) {
			mix(Float.floatToIntBits(u));
			mix(Float.floatToIntBits(v));
			return this;
		}

		@Override
		public VertexConsumer setUv1(int u, int v) {
			return this;
		}

		@Override
		public VertexConsumer setUv2(int u, int v) {
			return this;
		}

		@Override
		public VertexConsumer setLight(int light) {
			mix(light);
			return this;
		}

		@Override
		public VertexConsumer setNormal(float x, float y, float z) {
			return this;
		}

		// No @Override on these two: only some versions' VertexConsumer has them (setUv3 is new in 26.3)
		public VertexConsumer setUv3(float u, float v) {
			return this;
		}

		public VertexConsumer setLineWidth(float w) {
			return this;
		}
	}

	private static final String[] HATS = {"headphones", "conical", "crown", "catEars", "pumpkin", "topHat", "horns", "shades",
			"propellerCap"};

	private static Method find(String name) {
		for (Method m : HatLayer.class.getDeclaredMethods()) {
			if (m.getName().equals(name)) {
				m.setAccessible(true);
				return m;
			}
		}
		throw new AssertionError(name);
	}

	private static String fingerprint() throws Exception {
		List<String> out = new ArrayList<>();
		for (String hat : HATS) {
			Hasher h = new Hasher();
			find(hat).invoke(null, new PoseStack().last(), h, 0x7000A0, 0xFF80C0FF);
			out.add(hat + ":" + h.vertices + ":" + h.hash);
		}
		Hasher h = new Hasher();
		find("tube").invoke(null, new PoseStack().last(), h, 0.27f, 0.02f, 0f, 0xFF80C0FF, 0xF000F0);
		out.add("tube:" + h.vertices + ":" + h.hash);
		h = new Hasher();
		find("shine").invoke(null, new PoseStack().last(), h, 0.27f, 0.1f, 0x9680C0FF);
		out.add("shine:" + h.vertices + ":" + h.hash);
		h = new Hasher();
		find("flowerCrown").invoke(null, new PoseStack().last(), h, 0x7000A0, 0xFF80C0FF, 0xFFC0E0FF, 0.7f, 1.1f);
		out.add("flower:" + h.vertices + ":" + h.hash);
		return String.join("\n", out);
	}

	/*
	 * The fingerprint was captured on 1.21.11 from the old varargs code. Older versions' Mth (lerp, constants) round a few
	 * floats differently, so horns and the flower crown hash differently there: compare only where it was captured. 26.4's
	 * Mth.sin and Mth.cos take a double (the same table, another rounding), which moves most hats' vertices by a hair.
	 */
	//? if >=1.21.11 && <26.4 {
	private static final boolean CAPTURED_HERE = true;
	//?} else {
	/*private static final boolean CAPTURED_HERE = false;
	*///?}

	@Test
	void everyHatEmitsTheSameVertices() throws Exception {
		assumeTrue(CAPTURED_HERE, "fingerprint captured on 1.21.11");
		assertEquals(EXPECTED, fingerprint());
	}

	/** On every version: a quad is its four corners forwards then backwards, the first two in from, the last two in to. */
	@Test
	void aQuadIsDrawnBothWaysRound() {
		PoseStack.Pose pose = new PoseStack().last();
		Hasher got = new Hasher();
		HatLayer.face(pose, got, 7, 0xFF112233, 0xFF445566, 0f, 1f, 2f, 3f, 4f, 5f, 6f, 7f, 8f, 9f, 10f, 11f);
		Hasher want = new Hasher();
		int[] order = {0, 1, 2, 3, 3, 2, 1, 0};
		for (int k : order) {
			want.addVertex(k * 3f, k * 3f + 1, k * 3f + 2).setColor(k < 2 ? 0xFF112233 : 0xFF445566).setUv(0.5f, 0.5f).setLight(7);
		}
		assertEquals(8, got.vertices);
		assertEquals(want.hash, got.hash);
	}

	@Test
	void aQuadAllocatesNothing() {
		Hasher h = new Hasher();
		PoseStack.Pose pose = new PoseStack().last();
		ThreadMXBean mx = (ThreadMXBean) ManagementFactory.getThreadMXBean();
		long id = Thread.currentThread().getId();
		for (int i = 0; i < 200_000; i++) { // warm up so the JIT has removed boxing
			HatLayer.face(pose, h, 1, 2, 3, 0f, 1f, 2f, 3f, 4f, 5f, 6f, 7f, 8f, 9f, 10f, 11f);
		}
		long before = mx.getThreadAllocatedBytes(id);
		for (int i = 0; i < 10_000; i++) {
			HatLayer.face(pose, h, 1, 2, 3, 0f, 1f, 2f, 3f, 4f, 5f, 6f, 7f, 8f, 9f, 10f, 11f);
		}
		long used = mx.getThreadAllocatedBytes(id) - before;
		assertTrue(used < 100_000, "allocated " + used + " bytes for 10000 quads");
	}

	/** Draws one hat {@code times} times; a method handle, so the call itself boxes nothing. */
	private static void drawMany(java.lang.invoke.MethodHandle hat, PoseStack.Pose pose, Hasher h, int times) throws Throwable {
		for (int i = 0; i < times; i++) {
			hat.invokeExact(pose, (VertexConsumer) h, 0x7000A0, 0xFF80C0FF);
		}
	}

	// red while the headphones, cat ears, pumpkin and horns worked out their fixed points into new arrays on every frame
	@Test
	void drawingAHatMakesNoObjectPerFrame() throws Throwable {
		java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.privateLookupIn(HatLayer.class,
				java.lang.invoke.MethodHandles.lookup());
		java.lang.invoke.MethodType type = java.lang.invoke.MethodType.methodType(void.class, PoseStack.Pose.class,
				VertexConsumer.class, int.class, int.class);
		ThreadMXBean mx = (ThreadMXBean) ManagementFactory.getThreadMXBean();
		long id = Thread.currentThread().getId();
		PoseStack.Pose pose = new PoseStack().last();
		List<String> heavy = new ArrayList<>();
		for (String name : new String[] {"headphones", "catEars", "pumpkin", "horns"}) {
			java.lang.invoke.MethodHandle hat = lookup.findStatic(HatLayer.class, name, type);
			Hasher h = new Hasher();
			drawMany(hat, pose, h, 20_000); // warm up so the JIT has done what it can
			long before = mx.getThreadAllocatedBytes(id);
			drawMany(hat, pose, h, 1_000);
			long used = mx.getThreadAllocatedBytes(id) - before;
			if (used >= 50_000) {
				heavy.add(name + " " + used + " bytes");
			}
		}
		assertTrue(heavy.isEmpty(), "allocated for 1000 frames: " + heavy);
	}

	private static final String EXPECTED = "headphones:896:-4383612270723956635\n" + "conical:1920:1906977578429016421\n" + "crown:448:949804495659095717\n"
			+ "catEars:32:9111017345221581989\n" + "pumpkin:280:-4035086064048593211\n" + "topHat:2560:8522529602080991589\n"
			+ "horns:1280:1552910835880054501\n" + "shades:288:4775260355629271493\n" + "propellerCap:3328:3269606867118089829\n"
			+ "tube:1280:5525312193883335653\n" + "shine:1280:-6004133728785465627\n" + "flower:2048:7630636214195288197";
}
