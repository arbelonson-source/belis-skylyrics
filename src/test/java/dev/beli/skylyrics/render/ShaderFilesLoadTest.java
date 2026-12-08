package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.JarURLConnection;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.ResourceManager;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The resources are the same for every Minecraft version, but each jar holds only its own version's shader files, and the
 * version reads them all. From 1.21.2 on Minecraft's shader loader reads every shader file of every mod as it loads its
 * resources, not just the ones something draws with, and an import it can't find stops it loading any resources at all:
 * the 1.21.4 test game never opened its world (2026-11-29), because the painted sky's shaders for 1.21.6 and newer, then
 * shipped to every version, import dynamictransforms.glsl, which 1.21.4 and 1.21.5 don't have. 1.21.1 reads a shader
 * program only when it is first drawn with.
 * <p>
 * Checked against the jar's resources as this version's build makes them (the test classpath's), and the game's own.
 */
class ShaderFilesLoadTest {
	private static final String MOD = "skylyrics";
	private static final String SHADERS = "assets/" + MOD + "/shaders/";
	private static final Pattern IMPORT = Pattern.compile("#\\s*moj_import\\s*(?:\"([^\"]*)\"|<([^>]*)>)");
	private static final List<FileSystem> OPENED = new ArrayList<>();
	private static Path game;

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@AfterAll
	static void close() throws IOException {
		for (FileSystem fs : OPENED) {
			fs.close();
		}
		game = null;
	}

	/**
	 * The jar holds the painted sky's shader files for its own version, the ones {@link PaintedSkyType} draws with, and no
	 * other version's (the build picks them: paintedSkyShaders in build.gradle.kts).
	 */
	@Test
	void theJarShipsOnlyTheShaderFilesThisVersionDrawsWith() throws IOException, URISyntaxException {
		Set<String> drawnWith = new TreeSet<>();
		if (PaintedSkyType.FRAGMENT.startsWith(MOD + ":")) {
			drawnWith.add(idFile(PaintedSkyType.FRAGMENT, ".fsh"));
		}
		if (!PaintedSkyType.PROGRAM.isEmpty()) {
			drawnWith.add(stageFile(PaintedSkyType.PROGRAM, ".json"));
		}
		assertEquals(drawnWith, shippedShaderFiles(), "the jar's shader files are not the ones this version draws the painted"
				+ " sky with: every version from 1.21.2 on reads all of them, and stops loading resources at one it can't read");
	}

	/**
	 * This version's own shader loader, given the game's resources and the jar's, reads them all without stopping, and
	 * finds the painted sky's fragment shader among them (and on 1.21.4 and older its shader program file). It is the step
	 * a resource reload runs before anything is drawn, and needs no graphics device. 1.21.2 to 26.2: these are the ones
	 * that follow every import as they load the resources, and stop at one they can't find.
	 */
	@Test
	void minecraftsShaderLoaderReadsEveryShaderFileTheJarShips() throws Exception {
		//? if <1.21.2 {
		/*org.junit.jupiter.api.Assumptions.abort("1.21.1 has no such loader: it reads a shader program when it is first drawn with");
		*///?} else if >=26.3 {
		/*org.junit.jupiter.api.Assumptions.abort("26.3 reads shader files as plain text as it loads the resources, and looks for "
				+ "their imports only when it builds a shader (it also reads its include files with a native library, which no "
				+ "test may load)");
		*///?} else {
		try (PackResources vanilla = pack("vanilla", vanillaRoot()); PackResources mod = pack(MOD, modRoot())) {
			ResourceManager resources = new MultiPackResourceManager(PackType.CLIENT_RESOURCES, List.of(vanilla, mod));
			net.minecraft.client.renderer.ShaderManager.Configs configs;
			try {
				configs = load(resources);
			} catch (RuntimeException e) {
				throw new AssertionError("Minecraft's shader loader stops at the jar's shader files (" + e + "): the game loads "
						+ "no resources and never opens a world. Shader files: " + shippedShaderFiles(), e);
			}
			Map<?, String> sources = configs.shaderSources();
			boolean read = false;
			for (Object key : sources.keySet()) {
				read |= String.valueOf(call(key.getClass().getDeclaredMethod("id"), key)).equals(PaintedSkyType.FRAGMENT);
			}
			assertTrue(read, "the shader loader didn't read the painted sky's fragment shader " + PaintedSkyType.FRAGMENT);
			//? if <1.21.5 {
			/*assertTrue(configs.programs().containsKey(net.minecraft.resources.Identifier.parse(PaintedSkyType.PROGRAM)),
					"the shader loader didn't take in the painted sky's shader program " + PaintedSkyType.PROGRAM);
			*///?}
		}
		//?}
	}

	/**
	 * Every shader file this version's loader reads finds every file it names: the shaders a shader program file names, the
	 * files their imports name (and theirs), and every sampler the program names is declared in one of its shaders.
	 */
	@Test
	void everyShaderFileThisVersionReadsFindsWhatItNames() throws IOException, URISyntaxException {
		List<String> problems = new ArrayList<>();
		Set<String> checked = new HashSet<>();
		for (String file : filesTheLoaderReads()) {
			if (file.endsWith(".json")) {
				checkProgram(file, checked, problems);
			} else {
				checkImports(file, checked, problems);
			}
		}
		if (!problems.isEmpty()) {
			fail("shader files this version reads name what it doesn't have:\n  " + String.join("\n  ", problems));
		}
	}

	/** The jar's shader files this version's loader reads. */
	private static List<String> filesTheLoaderReads() throws IOException, URISyntaxException {
		//? if <1.21.2 {
		/*// 1.21.1 reads a shader program, and the shaders it names, only when it is first drawn with: the painted sky's
		return List.of(stageFile(PaintedSkyType.PROGRAM, ".json"));
		*///?} else {
		List<String> read = new ArrayList<>();
		for (String file : shippedShaderFiles()) {
			if (readByTheLoader(file)) {
				read.add(file);
			}
		}
		return read;
		//?}
	}

	/** Whether the shader loader of 1.21.2 and later reads this file of the shaders folder as it loads the resources. */
	private static boolean readByTheLoader(String file) {
		//? if <1.21.5 {
		/*// Up to 1.21.4 it takes in every shader program file there too
		if (file.endsWith(".json")) {
			return true;
		}
		*///?}
		return file.endsWith(".fsh") || file.endsWith(".vsh") || file.endsWith(".glsl");
	}

	private static void checkProgram(String file, Set<String> checked, List<String> problems) throws IOException {
		JsonObject program = JsonParser.parseString(read(file)).getAsJsonObject();
		StringBuilder stages = new StringBuilder();
		for (String stage : List.of("vertex", "fragment")) {
			if (!program.has(stage)) {
				problems.add(file + " names no " + stage + " shader");
				continue;
			}
			String name = program.get(stage).getAsString(), shader = stageFile(name, stage.equals("vertex") ? ".vsh" : ".fsh");
			if (!exists(shader)) {
				problems.add(file + "'s " + stage + " shader " + name + ": no " + shader);
				continue;
			}
			stages.append(read(shader)).append('\n');
			checkImports(shader, checked, problems);
		}
		if (program.has("samplers")) {
			for (JsonElement sampler : program.getAsJsonArray("samplers")) {
				String name = sampler.getAsJsonObject().get("name").getAsString();
				if (!Pattern.compile("uniform\\s+sampler2D\\s+" + Pattern.quote(name) + "\\s*;").matcher(stages).find()) {
					problems.add(file + "'s sampler " + name + " is in neither of its shaders");
				}
			}
		}
	}

	/** Whether every file the shader file's imports name, and theirs, are there. */
	private static void checkImports(String file, Set<String> checked, List<String> problems) throws IOException {
		Deque<String> todo = new ArrayDeque<>(List.of(file));
		while (!todo.isEmpty()) {
			String shader = todo.pop();
			if (!checked.add(shader)) {
				continue;
			}
			String code = read(shader).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\\n]*", "");
			Matcher m = IMPORT.matcher(code);
			while (m.find()) {
				String imported = m.group(1) != null ? relative(shader, m.group(1)) : include(m.group(2));
				if (exists(imported)) {
					todo.push(imported);
				} else {
					problems.add(shader + " imports " + m.group() + ", and this version has no " + imported);
				}
			}
		}
	}

	/** {@code #moj_import <name>}: {@code shaders/include/} in the name's namespace (minecraft's if it has none). */
	private static String include(String name) {
		int colon = name.indexOf(':');
		String namespace = colon < 0 ? "minecraft" : name.substring(0, colon);
		return "assets/" + namespace + "/shaders/include/" + name.substring(colon + 1);
	}

	/** {@code #moj_import "name"}: next to the file that imports it. */
	private static String relative(String importer, String name) {
		Deque<String> parts = new ArrayDeque<>();
		for (String part : (importer.substring(0, importer.lastIndexOf('/') + 1) + name).split("/")) {
			if (part.equals("..")) {
				parts.pollLast();
			} else if (!part.isEmpty() && !part.equals(".")) {
				parts.addLast(part);
			}
		}
		return String.join("/", parts);
	}

	/** Where a shader id's file lies: {@code shaders/<path>} in its namespace. */
	private static String idFile(String id, String extension) {
		int colon = id.indexOf(':');
		String namespace = colon < 0 ? "minecraft" : id.substring(0, colon);
		return "assets/" + namespace + "/shaders/" + id.substring(colon + 1) + extension;
	}

	/** Where this version looks for a shader program file, or a shader a program file names, by its name. */
	private static String stageFile(String name, String extension) {
		//? if <1.21.2 {
		/*// In shaders/core/, and in the name's namespace if it has one (Fabric's shader program class and shader loading)
		int colon = name.indexOf(':');
		String namespace = colon < 0 ? "minecraft" : name.substring(0, colon);
		return "assets/" + namespace + "/shaders/core/" + name.substring(colon + 1) + extension;
		*///?} else {
		return idFile(name, extension);
		//?}
	}

	/** Every file in the jar's shaders folder. */
	private static Set<String> shippedShaderFiles() throws IOException, URISyntaxException {
		Path root = modRoot(), shaders = root.resolve(SHADERS);
		Set<String> files = new TreeSet<>();
		if (Files.isDirectory(shaders)) {
			try (Stream<Path> walk = Files.walk(shaders)) {
				for (Path file : (Iterable<Path>) walk.filter(Files::isRegularFile)::iterator) {
					List<String> parts = new ArrayList<>();
					root.relativize(file).forEach(part -> parts.add(part.toString()));
					files.add(String.join("/", parts));
				}
			}
		}
		return files;
	}

	private static boolean exists(String file) throws IOException {
		return ShaderFilesLoadTest.class.getResource("/" + file) != null || Files.isRegularFile(gameFile(file));
	}

	private static String read(String file) throws IOException {
		try (InputStream in = ShaderFilesLoadTest.class.getResourceAsStream("/" + file)) {
			if (in != null) {
				return new String(in.readAllBytes(), StandardCharsets.UTF_8);
			}
		}
		assertTrue(Files.isRegularFile(gameFile(file)), "no " + file);
		return Files.readString(gameFile(file));
	}

	/**
	 * A file where the game's own resources lie. Only asked for what the test classpath doesn't show: inside NeoForge's
	 * loader this test's class cannot see the game's files.
	 */
	private static Path gameFile(String file) throws IOException {
		try {
			if (game == null) {
				game = vanillaRoot();
			}
		} catch (URISyntaxException e) {
			throw new IOException(e);
		}
		return game.resolve(file);
	}

	/** The jar's resources, as this version's build made them. */
	private static Path modRoot() throws IOException, URISyntaxException {
		return rootOf("assets/" + MOD + "/icon.png");
	}

	/** The game's own resources: in the jar (or folder) Minecraft's client classes come from. */
	private static Path vanillaRoot() throws IOException, URISyntaxException {
		Path game = Path.of(net.minecraft.client.Minecraft.class.getProtectionDomain().getCodeSource().getLocation().toURI());
		Path root = game;
		if (Files.isRegularFile(game)) {
			FileSystem fs = FileSystems.newFileSystem(game);
			OPENED.add(fs);
			root = fs.getPath("/");
		}
		assertTrue(Files.isDirectory(root.resolve("assets/minecraft/shaders/core")), "no shaders in " + game);
		return root;
	}

	/** The top of the folder or jar on the test classpath that holds {@code resource}. */
	private static Path rootOf(String resource) throws IOException, URISyntaxException {
		URL url = ShaderFilesLoadTest.class.getResource("/" + resource);
		assertNotNull(url, "no " + resource + " on the test classpath");
		if (url.openConnection() instanceof JarURLConnection jar) {
			FileSystem fs = FileSystems.newFileSystem(Path.of(jar.getJarFileURL().toURI()));
			OPENED.add(fs);
			return fs.getPath("/");
		}
		Path path = Path.of(url.toURI());
		for (int i = resource.split("/").length; i > 0; i--) {
			path = path.getParent();
		}
		return path;
	}

	/** Calls a method this test may not reach, throwing what it throws. */
	private static Object call(Method method, Object on, Object... args) throws Exception {
		method.setAccessible(true);
		try {
			return method.invoke(on, args);
		} catch (InvocationTargetException e) {
			throw e.getCause() instanceof RuntimeException cause ? cause : e;
		}
	}

	private static PackResources pack(String id, Path root) {
		return new PathPackResources(new PackLocationInfo(id, Component.literal(id), PackSource.BUILT_IN, Optional.empty()), root);
	}

	//? if >=26.3 {
	/*// (No load: see minecraftsShaderLoaderReadsEveryShaderFileTheJarShips)
	*///?} else if >=1.21.2 {
	private static net.minecraft.client.renderer.ShaderManager.Configs load(ResourceManager resources) throws Exception {
		// The shader loader's first step, the one that reads the files. It uses nothing the shader manager holds, but from
		// 1.21.6 on making a shader manager needs a graphics device: this one is made without running its constructor
		Class<?> unsafe = Class.forName("sun.misc.Unsafe");
		var theUnsafe = unsafe.getDeclaredField("theUnsafe");
		theUnsafe.setAccessible(true);
		Object manager = call(unsafe.getMethod("allocateInstance", Class.class), theUnsafe.get(null),
				net.minecraft.client.renderer.ShaderManager.class);
		return (net.minecraft.client.renderer.ShaderManager.Configs) call(net.minecraft.client.renderer.ShaderManager.class.getDeclaredMethod(
				"prepare", ResourceManager.class, net.minecraft.util.profiling.ProfilerFiller.class), manager, resources,
				net.minecraft.util.profiling.InactiveProfiler.INSTANCE);
	}
	//?}
}
