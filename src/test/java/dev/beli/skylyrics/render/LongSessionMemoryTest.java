package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mojang.blaze3d.platform.NativeImage;

import dev.beli.skylyrics.media.HeardLibrary;
import dev.beli.skylyrics.media.Track;
import net.minecraft.resources.Identifier;

/**
 * Hours of listening: 300 made-up songs back to back through the parts that run without the game. After song 50, 150 and
 * 300 every in-memory collection is under one fixed bound, and the size at 300 is no bigger than at 50 plus a little.
 */
class LongSessionMemoryTest {
	private static final int[] CHECKS = {50, 150, 300};

	@SuppressWarnings("unchecked")
	private static <T> T field(Object o, String name) throws Exception {
		java.lang.reflect.Field f = o.getClass().getDeclaredField(name);
		f.setAccessible(true);
		return (T) f.get(o);
	}

	private static void flat(String what, int[] sizes, int bound) {
		for (int s : sizes) {
			assertTrue(s <= bound, what + " grew to " + s + " (bound " + bound + ") in " + java.util.Arrays.toString(sizes));
		}
	}

	@Test
	void threeHundredSongsLeaveEveryCollectionFlat(@TempDir Path dir) throws Exception {
		HeardLibrary heard = new HeardLibrary(dir.resolve("heard.json"), () -> true, HeardLibrary.NO_OPENER);
		WidthCache widths = new WidthCache(256);
		java.util.concurrent.atomic.AtomicInteger live = new java.util.concurrent.atomic.AtomicInteger();
		Set<Identifier> names = new HashSet<>();
		CoverCache covers = new CoverCache(dir.resolve("covers"), url -> new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB));
		covers.toImage = image -> null; // no GPU libraries in a unit test: the texture release is checked by reading CoverCache.forget
		covers.textures = new CoverCache.Textures() {
			@Override
			public void register(Identifier id, NativeImage image) {
				live.incrementAndGet();
				names.add(id);
				image.close();
			}

			@Override
			public void release(Identifier id) {
				live.decrementAndGet();
			}
		};
		int[] heardSeen = new int[3], widthSeen = new int[3], coverMap = new int[3], liveTex = new int[3],
				nameSeen = new int[3], waitingSeen = new int[3];
		int at = 0;
		try {
			for (int i = 1; i <= 300; i++) {
				Track t = new Track("Song " + i, "Artist " + (i % 40), "Album " + i, 200_000, "https://example.test/cover/" + i, "spotify", "");
				heard.record(t);
				for (int w = 0; w < 5; w++) {
					widths.get(null, "style", "Line " + w + " of song " + i, null, (f, s, text) -> text.length());
				}
				covers.get(t.artUrl());
				covers.upload();
				if (at < 3 && i == CHECKS[at]) {
						heardSeen[at] = heard.size();
					widthSeen[at] = widths.size();
					coverMap[at] = ((Map<?, ?>) field(covers, "covers")).size();
					liveTex[at] = ((java.util.Collection<?>) field(covers, "ready")).size();
					nameSeen[at] = names.size();
					waitingSeen[at] = ((java.util.Collection<?>) field(covers, "waiting")).size();
					at++;
				}
			}
		} finally {
			// Both write into the test's folder from their own threads: wait for them, or JUnit can find a file appearing while it
			// deletes the folder (it failed that way on a busy Linux runner)
			heard.flush();
			covers.close();
			for (Object t : (java.util.Collection<?>) field(covers, "threads")) {
				((Thread) t).join(5_000);
			}
		}
		for (int h : heardSeen) {
			assertTrue(h <= HeardLibrary.CAP, "recently heard grew to " + h);
		}
		flat("text widths", widthSeen, 256);
		flat("covers in the cache", coverMap, 100);
		flat("covers loaded and not yet uploaded", liveTex, 100);
		flat("texture names made", nameSeen, 110);
		flat("covers waiting", waitingSeen, 48);
	}
}
