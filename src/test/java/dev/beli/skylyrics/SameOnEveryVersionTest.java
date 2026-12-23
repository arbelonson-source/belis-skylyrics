package dev.beli.skylyrics;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * Runs on every version and checks that each class marked {@link SameOnEveryVersion} really is the same here as in src/:
 * neither it nor any of the mod's classes it reaches (read from the compiled classes, so nothing is missed) names a
 * Minecraft, Mojang, Fabric, Mixin or LWJGL class, a library the game brings in a version of its own (ICU, Gson and the
 * others in PER_VERSION) or a file that differs per version, and Stonecutter left every one of
 * their source files exactly as written. Only then may the class skip this version. The one exception is Tr (the
 * translated texts), which the tests in CHECKED_ON_EVERY_VERSION check on every version instead.
 */
class SameOnEveryVersionTest {
	private static final String OWN = "dev/beli/skylyrics/";
	private static final Pattern OWN_CLASS = Pattern.compile("dev[/.]beli[/.]skylyrics[/.][A-Za-z0-9_$/.]*[A-Za-z0-9_$]");
	// Anything that is built per version: the game and its loader, the libraries the game brings in a version of its own
	// (ICU, Gson, Guava, fastutil, Apache Commons, JOML, JNA, Netty: ICU's Traditional-to-Simplified table or Gson's
	// reading of odd JSON can change with them), and the files processResources changes per version. The game's logging
	// (SLF4J, Log4j) changes too, but only writes the log, so reaching it is fine.
	private static final List<String> PER_VERSION = List.of("net/minecraft", "net.minecraft", "com/mojang", "com.mojang",
		"net/fabricmc", "net.fabricmc", "org/lwjgl", "org.lwjgl", "org/spongepowered", "org.spongepowered",
		"com/ibm/icu", "com.ibm.icu", "com/google/gson", "com.google.gson", "com/google/common", "com.google.common",
		"it/unimi/dsi/fastutil", "it.unimi.dsi.fastutil", "org/apache/commons", "org.apache.commons", "org/joml", "org.joml",
		"com/sun/jna", "com.sun.jna", "io/netty", "io.netty",
		"fabric.mod.json", "mixins.json", "shaders/", "versions/");
	private static final List<String> SOURCE_SETS = List.of("src/client/java", "src/main/java", "src/test/java");
	// The one way in to Minecraft a marked class may have, with the tests that check it on every version instead. Tr asks
	// Minecraft's language for a text; tests load no game language, so it hands back the English on every version.
	private static final Map<String, List<String>> CHECKED_ON_EVERY_VERSION = Map.of(
		OWN + "Tr", List.of(OWN + "TrTest", OWN + "gui/TrArgumentsTest", OWN + "gui/TranslationPlacesTest"));

	@Test
	void theBuildSaysWhetherThisVersionRunsTheMarkedClasses() {
		String run = System.getProperty("skylyrics.sameOnEveryVersion");
		assertTrue("run".equals(run) || "skip".equals(run), "skylyrics.sameOnEveryVersion is " + run);
	}

	@Test
	void everyMarkedClassIsTheSameOnThisVersion() throws IOException {
		List<String> marked = markedClasses();
		assertFalse(marked.isEmpty(), "found no class marked @SameOnEveryVersion: the search is broken");
		for (List<String> tests : CHECKED_ON_EVERY_VERSION.values()) {
			for (String test : tests) {
				assertTrue(SameOnEveryVersionTest.class.getClassLoader().getResource(test + ".class") != null, test + " is gone");
				assertFalse(marked.contains(test), test + " must run on every version: it checks what the marked classes share");
			}
		}
		Map<String, Path> generated = generatedSources();
		boolean active = Boolean.getBoolean("skylyrics.activeVersion");
		List<String> problems = new ArrayList<>();
		for (String test : marked) {
			for (String problem : differences(test, generated, active)) problems.add(test + ": " + problem);
		}
		if (!problems.isEmpty()) {
			fail("These classes are marked @SameOnEveryVersion but differ on this version, so remove the mark:\n"
				+ String.join("\n", problems));
		}
	}

	/** The test classes carrying the mark, found by reading every compiled test class. */
	private static List<String> markedClasses() throws IOException {
		Path root;
		try {
			root = Paths.get(SameOnEveryVersionTest.class.getProtectionDomain().getCodeSource().getLocation().toURI());
		} catch (java.net.URISyntaxException e) {
			throw new IOException(e);
		}
		String descriptor = "L" + SameOnEveryVersion.class.getName().replace('.', '/') + ";";
		List<String> found = new ArrayList<>();
		try (Stream<Path> files = Files.walk(root)) {
			for (Path file : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".class"))::iterator) {
				if (!strings(Files.readAllBytes(file)).contains(descriptor)) continue;
				String name = root.relativize(file).toString().replace('\\', '/').replaceAll("\\.class$", "").replace('/', '.');
				try {
					if (Class.forName(name, false, SameOnEveryVersionTest.class.getClassLoader())
						.isAnnotationPresent(SameOnEveryVersion.class)) found.add(name.replace('.', '/'));
				} catch (ClassNotFoundException e) {
					throw new IOException(e);
				}
			}
		}
		return found;
	}

	/** What makes the class differ on this version, or nothing. */
	private static List<String> differences(String start, Map<String, Path> generated, boolean active) throws IOException {
		List<String> problems = new ArrayList<>();
		Set<String> seen = new LinkedHashSet<>();
		Deque<String> todo = new ArrayDeque<>(List.of(start));
		Set<String> sources = new TreeSet<>();
		while (!todo.isEmpty()) {
			String name = todo.pop();
			if (!seen.add(name) || CHECKED_ON_EVERY_VERSION.containsKey(name)) continue;
			byte[] bytes;
			try (InputStream in = SameOnEveryVersionTest.class.getClassLoader().getResourceAsStream(name + ".class")) {
				if (in == null) continue; // a package or file name, not a class
				bytes = in.readAllBytes();
			}
			for (String s : strings(bytes)) {
				for (String bad : PER_VERSION) {
					if (s.contains(bad)) problems.add(name + " names " + s);
				}
				Matcher m = OWN_CLASS.matcher(s);
				while (m.find()) todo.push(m.group().replace('.', '/'));
			}
			int dollar = name.indexOf('$');
			sources.add(dollar < 0 ? name : name.substring(0, dollar));
		}
		for (String outer : sources) {
			String relative = outer + ".java";
			Path raw = null;
			for (String set : SOURCE_SETS) {
				Path p = Paths.get(set, relative);
				if (Files.isRegularFile(p)) raw = p;
			}
			if (raw == null) {
				problems.add("no source in src/ for " + outer);
				continue;
			}
			Path made = generated.get(relative);
			if (made == null) {
				if (!active) problems.add("no Stonecutter output for " + raw);
			} else if (!text(made).equals(text(raw))) {
				problems.add("Stonecutter changes " + raw + " on this version");
			}
		}
		return problems;
	}

	/** This version's Stonecutter output, by path below its java folder (dev/beli/...). */
	private static Map<String, Path> generatedSources() throws IOException {
		Map<String, Path> found = new HashMap<>();
		String dir = System.getProperty("skylyrics.generatedSources");
		if (dir == null || !Files.isDirectory(Paths.get(dir))) return found;
		try (Stream<Path> files = Files.walk(Paths.get(dir))) {
			for (Path file : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".java"))::iterator) {
				String path = file.toString().replace('\\', '/');
				int at = path.indexOf("/" + OWN);
				if (at >= 0 && found.put(path.substring(at + 1), file) != null) {
					throw new IOException("two Stonecutter outputs for " + path.substring(at + 1));
				}
			}
		}
		return found;
	}

	private static String text(Path file) throws IOException {
		return new String(Files.readAllBytes(file), StandardCharsets.UTF_8).replace("\r\n", "\n");
	}

	/** Every text in a class file's constant pool: class names, member types, string constants. */
	static Set<String> strings(byte[] bytes) throws IOException {
		Set<String> out = new LinkedHashSet<>();
		DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes));
		if (in.readInt() != 0xCAFEBABE) throw new IOException("not a class file");
		in.skipBytes(4);
		int count = in.readUnsignedShort();
		for (int i = 1; i < count; i++) {
			int tag = in.readUnsignedByte();
			switch (tag) {
				case 1 -> out.add(in.readUTF());
				case 7, 8, 16, 19, 20 -> in.skipBytes(2);
				case 15 -> in.skipBytes(3);
				case 3, 4, 9, 10, 11, 12, 17, 18 -> in.skipBytes(4);
				case 5, 6 -> {
					in.skipBytes(8);
					i++;
				}
				default -> throw new IOException("unknown constant " + tag);
			}
		}
		return out;
	}
}
