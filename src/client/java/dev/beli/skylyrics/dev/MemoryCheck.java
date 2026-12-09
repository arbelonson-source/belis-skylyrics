package dev.beli.skylyrics.dev;

import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.lang.management.BufferPoolMXBean;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import javax.imageio.ImageIO;

import dev.beli.skylyrics.SkyLyricsClient;
import dev.beli.skylyrics.media.DemoSource;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/**
 * Dev only (the test hook's {@code heap} and {@code cycle} commands, for .github/checks/memory.txt): made-up songs, each with
 * its own timed lyrics and its own generated cover picture, and a reading of what the game keeps after a garbage collection.
 */
final class MemoryCheck {
	private MemoryCheck() {
	}

	private static final String[] SYLLABLES = {"lu", "mi", "na", "ro", "ve", "ka", "so", "li", "tar", "belo", "quin", "dra",
			"fen", "mor", "zel", "pia", "oru", "sen", "tal", "wyn"};
	/** A few non-Latin lines now and then, so the game's glyph pages grow as they do for real songs. */
	private static final String[] EXTRA = {"星の光が降る夜に", "밤하늘 아래 노래해", "Звёзды над городом", "نجوم فوق المدينة", "ดาวเต็มท้องฟ้า"};

	/** The made-up song number {@code i}: title, artist and timed lyrics all follow from the number alone. */
	static String title(int i) {
		return word(i * 7 + 1) + " " + word(i * 3 + 2) + " " + (i + 1);
	}

	static String artist(int i) {
		return "Made-up Band " + word(i * 5 + 3);
	}

	/** Twelve lines, one a second from 0:01 on, every word made up from syllables and every song's own. */
	static String lyrics(int i) {
		StringBuilder sb = new StringBuilder();
		for (int line = 0; line < 12; line++) {
			sb.append(String.format(Locale.ROOT, "[00:%02d.00]", line + 1));
			if (line == 5) {
				sb.append(EXTRA[i % EXTRA.length]).append(' ').append(i).append('\n');
				continue;
			}
			int words = 3 + (i + line) % 4;
			for (int w = 0; w < words; w++) {
				sb.append(w == 0 ? "" : " ").append(word(i * 131 + line * 17 + w * 5));
			}
			sb.append('\n');
		}
		return sb.toString();
	}

	private static String word(int seed) {
		int a = Math.floorMod(seed * 31 + 7, SYLLABLES.length);
		int b = Math.floorMod(seed * 17 + 3, SYLLABLES.length);
		int c = Math.floorMod(seed * 13 + 11, SYLLABLES.length);
		return SYLLABLES[a] + SYLLABLES[b] + (seed % 3 == 0 ? SYLLABLES[c] : "");
	}

	/** Writes the cover picture of song {@code i} (a gradient of colours that follow from the number) and returns its address. */
	static String cover(Path gameDir, int i) throws java.io.IOException {
		Path dir = gameDir.resolve("memcycle");
		Files.createDirectories(dir);
		Path file = dir.resolve("cover-" + i + ".png");
		if (!Files.exists(file)) {
			BufferedImage img = new BufferedImage(300, 300, BufferedImage.TYPE_INT_RGB);
			Graphics2D g = img.createGraphics();
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			Color a = Color.getHSBColor((i * 0.137f) % 1f, 0.75f, 0.95f);
			Color b = Color.getHSBColor((i * 0.137f + 0.4f) % 1f, 0.85f, 0.45f);
			g.setPaint(new GradientPaint(0, 0, a, 300, 300, b));
			g.fillRect(0, 0, 300, 300);
			g.setColor(Color.getHSBColor((i * 0.137f + 0.7f) % 1f, 0.5f, 1f));
			g.fillOval(40 + (i * 23) % 120, 40 + (i * 41) % 120, 120, 120);
			g.dispose();
			ImageIO.write(img, "png", file.toFile());
		}
		return file.toUri().toString();
	}

	/** Puts made-up song {@code i} on in the demo. */
	static void play(Minecraft client, int i) {
		try {
			DemoSource.songForTest(title(i), artist(i), cover(client.gameDirectory.toPath(), i), lyrics(i));
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}

	/** Collects garbage, then returns one HEAP line (heap used/committed/max, native pools) and one COUNTS line. */
	static List<String> readings(Minecraft client, String label) {
		System.gc();
		System.gc();
		Runtime rt = Runtime.getRuntime();
		long direct = 0;
		for (BufferPoolMXBean pool : ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class)) {
			if (pool.getName().equals("direct")) {
				direct = pool.getMemoryUsed();
			}
		}
		long nonHeap = ManagementFactory.getMemoryMXBean().getNonHeapMemoryUsage().getUsed();
		List<String> out = new ArrayList<>();
		out.add(String.format(Locale.ROOT, "HEAP label=%s used_mb=%d committed_mb=%d max_mb=%d nonheap_mb=%d direct_mb=%d",
				label, (rt.totalMemory() - rt.freeMemory()) >> 20, rt.totalMemory() >> 20, rt.maxMemory() >> 20, nonHeap >> 20, direct >> 20));
		SkyLyricsClient mod = SkyLyricsClient.get();
		StringBuilder counts = new StringBuilder("COUNTS label=").append(label);
		counts.append(" skylyrics_textures=").append(skylyricsTextures(client));
		counts.append(" lyrics_cache_files=").append(cacheFiles(mod.lyrics()));
		Map<String, Integer> sizes = new TreeMap<>();
		collect(sizes, "LyricsService", mod.lyrics());
		collect(sizes, "LyricsRenderer", mod.renderer());
		collect(sizes, "CoverCache", mod.covers());
		collect(sizes, "MediaTracker", mod.tracker());
		collect(sizes, "AlbumArt", mod.art());
		collectStatics(sizes, mod.renderer().getClass());
		collectStatics(sizes, mod.covers().getClass());
		for (Map.Entry<String, Integer> e : sizes.entrySet()) {
			counts.append(' ').append(e.getKey()).append('=').append(e.getValue());
		}
		out.add(counts.toString());
		return out;
	}

	/** The textures under our namespace the game's texture manager holds now (library covers, the current album cover). */
	private static int skylyricsTextures(Minecraft client) {
		Object manager = client.getTextureManager();
		int n = 0;
		for (Class<?> c = manager.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
			for (Field f : c.getDeclaredFields()) {
				if (Modifier.isStatic(f.getModifiers()) || !Map.class.isAssignableFrom(f.getType())) {
					continue;
				}
				try {
					f.setAccessible(true);
					for (Object key : ((Map<?, ?>) f.get(manager)).keySet()) {
						if (key instanceof Identifier id && id.getNamespace().equals("skylyrics")) {
							n++;
						}
					}
				} catch (ReflectiveOperationException | RuntimeException e) {
					// not readable here: the map stays uncounted
				}
			}
		}
		return n;
	}

	private static long cacheFiles(Object lyricsService) {
		try {
			Field f = lyricsService.getClass().getDeclaredField("cacheDir");
			f.setAccessible(true);
			Path dir = (Path) f.get(lyricsService);
			try (var files = Files.list(dir)) {
				return files.count();
			}
		} catch (ReflectiveOperationException | java.io.IOException | RuntimeException e) {
			return -1;
		}
	}

	/** Adds the size of every map, collection and array field of {@code o} that is not empty. */
	private static void collect(Map<String, Integer> into, String name, Object o) {
		for (Class<?> c = o.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
			for (Field f : c.getDeclaredFields()) {
				if (!Modifier.isStatic(f.getModifiers())) {
					add(into, name + "." + f.getName(), f, o);
				}
			}
		}
	}

	private static void collectStatics(Map<String, Integer> into, Class<?> owner) {
		add(into, owner, "");
		for (Class<?> inner : owner.getDeclaredClasses()) {
			add(into, inner, owner.getSimpleName() + ".");
		}
	}

	private static void add(Map<String, Integer> into, Class<?> c, String prefix) {
		for (Field f : c.getDeclaredFields()) {
			if (Modifier.isStatic(f.getModifiers())) {
				add(into, prefix + c.getSimpleName() + "." + f.getName(), f, null);
			}
		}
	}

	private static void add(Map<String, Integer> into, String key, Field f, Object o) {
		Class<?> t = f.getType();
		if (!Map.class.isAssignableFrom(t) && !Collection.class.isAssignableFrom(t)) {
			return;
		}
		try {
			f.setAccessible(true);
			Object v = f.get(o);
			int size = v instanceof Map<?, ?> m ? m.size() : v instanceof Collection<?> col ? col.size() : 0;
			if (size > 0) {
				into.put(key, size);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			// not readable here: left out
		}
	}
}
