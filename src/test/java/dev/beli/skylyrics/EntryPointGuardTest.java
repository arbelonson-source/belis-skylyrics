package dev.beli.skylyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * Everything the game calls into: a mixin's handler, a Fabric event, the client tick. An error thrown out of one of them
 * ends the game with a crash report, so each runs under {@code Guard} (one log line, that feature off for a few seconds,
 * the game goes on), or says in a comment why it needs none. This reads the sources, so a new hook added without the
 * guard, or a guard taken off, fails here. (The sources hold every Minecraft version's branch, in comments the build
 * switches on, so all versions are read at once.)
 */
class EntryPointGuardTest {
	private static final Path SOURCES = Path.of("src/client/java/dev/beli/skylyrics");
	/** A mixin handler's method, which every handler of ours names with this prefix. */
	private static final Pattern HANDLER = Pattern.compile("(?m)^[ \\t]*(?:public |private |protected )?[\\w<>\\[\\].?, ]+\\s(skylyrics\\$\\w+)\\(");
	private static final Pattern MARKER = Pattern.compile("//\\s*(?:unguarded|guarded inside):\\s*\\S");
	private static final Set<String> NOT_HOOKS = Set.of("BossHealthOverlayAccessor", "ChatComponentAccessor", "GuiOverlayAccessor",
			"SubtitleOverlayAccessor", "SubtitleTextAccessor", "ToastsAccessor", "SkyLyricsMixinPlugin");

	private static String read(String relative) throws IOException {
		return Files.readString(SOURCES.resolve(relative), StandardCharsets.UTF_8);
	}

	/** The text from the open bracket at {@code open} to its match. */
	private static String bracketed(String text, int open) {
		int depth = 0;
		for (int i = open; i < text.length(); i++) {
			char ch = text.charAt(i);
			if (ch == '(' || ch == '{') {
				depth++;
			} else if (ch == ')' || ch == '}') {
				if (--depth == 0) {
					return text.substring(open, i + 1);
				}
			}
		}
		throw new AssertionError("no closing bracket at " + open);
	}

	/**
	 * The handlers of one mixin file, each with the text from its signature to the next handler: the several signatures one
	 * handler has for the different Minecraft versions in a row count as one.
	 */
	static List<String[]> handlers(String source) {
		List<String[]> out = new ArrayList<>();
		Matcher m = HANDLER.matcher(source);
		String name = null;
		int from = 0;
		while (m.find()) {
			if (!m.group(1).equals(name)) {
				if (name != null) {
					out.add(new String[] {name, source.substring(from, m.start())});
				}
				name = m.group(1);
				from = m.start();
			}
		}
		if (name != null) {
			out.add(new String[] {name, source.substring(from)});
		}
		return out;
	}

	private static boolean covered(String body) {
		return body.contains("Guard.run(") || body.contains("Guard.test(") || MARKER.matcher(body).find();
	}

	@Test
	void everyMixinHandlerIsGuardedOrSaysWhyItNeedsNoGuard() throws IOException {
		List<String> bare = new ArrayList<>();
		int seen = 0;
		try (Stream<Path> files = Files.list(SOURCES.resolve("mixin"))) {
			for (Path file : files.filter(f -> f.toString().endsWith(".java")).sorted().toList()) {
				String className = file.getFileName().toString().replace(".java", "");
				if (NOT_HOOKS.contains(className)) {
					continue;
				}
				List<String[]> handlers = handlers(Files.readString(file, StandardCharsets.UTF_8));
				assertTrue(!handlers.isEmpty(), className + " has no handler the scan recognises (is it named skylyrics$...?)");
				for (String[] handler : handlers) {
					seen++;
					if (!covered(handler[1])) {
						bare.add(className + "." + handler[0]);
					}
				}
			}
		}
		assertTrue(seen >= 15, "found only " + seen + " handlers; the scan is not reading the mixins");
		assertEquals(List.of(), bare, "mixin handlers the game calls with neither Guard nor an '// unguarded: <why>' note");
	}

	/** A call a mixin makes under Guard: {@code Guard.run("name", () -> Owner.method(} or {@code Guard.run("name", Owner::method}. */
	private static final Pattern GUARDED_CALL = Pattern.compile("Guard\\.(?:run|test)\\(\"[^\"]*\",\\s*(?:\\(\\)\\s*->\\s*([A-Z]\\w*\\.\\w+)\\(|([A-Z]\\w*::\\w+))");

	/**
	 * The scan above takes a handler as covered when any of its version branches has a Guard, so one version's branch could
	 * drop it unseen (26.4's world-view hook captured the matrices bare while every other version guarded that call, and
	 * the guarded fog line in the same handler made it pass). A call a mixin guards in one branch is guarded in every other.
	 */
	@Test
	void aCallGuardedInOneVersionsBranchIsGuardedInEveryBranch() throws IOException {
		List<String> bare = new ArrayList<>();
		int guardedCalls = 0;
		try (Stream<Path> files = Files.list(SOURCES.resolve("mixin"))) {
			for (Path file : files.filter(f -> f.toString().endsWith(".java")).sorted().toList()) {
				String className = file.getFileName().toString().replace(".java", "");
				List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
				Set<String> calls = new java.util.TreeSet<>();
				for (String line : lines) {
					Matcher m = GUARDED_CALL.matcher(line);
					while (m.find()) {
						String call = m.group(1) != null ? m.group(1) + "(" : m.group(2);
						calls.add(call);
						// a method reference and a call of the same method are the same call
						calls.add(call.endsWith("(") ? call.substring(0, call.length() - 1).replace(".", "::") : call.replace("::", ".") + "(");
					}
				}
				guardedCalls += calls.size();
				// Inside a Guard lambda that runs over several lines: the brackets still open since its first line
				int guardOpen = 0;
				for (int i = 0; i < lines.size(); i++) {
					String line = lines.get(i).strip();
					if (guardOpen > 0) {
						guardOpen += depth(line);
						continue;
					}
					if (line.contains("Guard.")) {
						guardOpen = Math.max(0, depth(line)); // the call under its Guard, or a Guard lambda opening here
						continue;
					}
					if (line.startsWith("*") || line.startsWith("/**") || line.startsWith("//")) {
						continue; // a comment
					}
					for (String call : calls) {
						if (line.contains(call)) {
							bare.add(className + ":" + (i + 1) + " " + call + " without Guard");
						}
					}
				}
			}
		}
		assertTrue(guardedCalls >= 8, "found only " + guardedCalls / 2 + " guarded calls; the scan is not reading the mixins");
		assertEquals(List.of(), bare, "a call guarded in one version's branch of a mixin and bare in another");
	}

	/** How many more brackets a line opens than it closes. */
	private static int depth(String line) {
		int d = 0;
		for (char ch : line.toCharArray()) {
			if (ch == '(' || ch == '{') {
				d++;
			} else if (ch == ')' || ch == '}') {
				d--;
			}
		}
		return d;
	}

	/**
	 * Fabric's registrations in the client initializer. Each one's text runs from its {@code .register(} to the next one (at
	 * most 700 characters; the sources hold every version's branch in comments, so brackets can't be matched).
	 */
	@Test
	void everyFabricCallbackIsGuardedOrHandsOverToAGuardedMethod() throws IOException {
		String source = read("SkyLyricsClient.java");
		// Method references to methods that run their whole body under Guard themselves (checked below)
		Set<String> guardedMethods = Set.of("(sky::render)", "(renderer::renderEarly)", "(renderer::renderLate)", "(renderer::renderHud)",
				"(hud::render)", "(card::render)", "(this::tick)");
		// Callbacks left without a Guard of their own, each for its reason
		List<String> allowedBare = List.of(
				"((handler, client) -> leaving.left())", // sets a flag, on Netty's thread
				"(client -> shutdown())", // every step of shutdown() is under its own Guard (checked below)
				"((g, delta) -> {", // 1.21.1's HUD callbacks only call the guarded renderers (checked below)
				"(layers -> {", // 1.21.2 to 1.21.5: attaches the guarded renderers as HUD layers
				"(new HatLayer(", // the call inside the hat layer's own Guard.run
				"((type, entityRenderer, layers, context) -> {", // its body is the hat layer's Guard.run (checked below)
				"((s, g, mouseX, mouseY, delta) -> renderTitle(s, g))", // renderTitle is one Guard.run (checked below)
				"((s, g) -> renderTitle(s, g))", // the same on 26.4, whose screen event hands over only the context
				"(id(\"main\"))" // the key category, at start-up
		);
		List<String> bare = new ArrayList<>();
		List<Integer> starts = new ArrayList<>();
		Matcher m = Pattern.compile("\\.register\\(").matcher(source);
		while (m.find()) {
			starts.add(m.end() - 1);
		}
		assertTrue(starts.size() >= 10, "found only " + starts.size() + " registrations");
		for (int i = 0; i < starts.size(); i++) {
			int from = starts.get(i);
			int to = Math.min(i + 1 < starts.size() ? starts.get(i + 1) : source.length(), from + 700);
			String flat = source.substring(from, to).replaceAll("\\s+", " ");
			boolean guarded = flat.contains("Guard.run(") || guardedMethods.stream().anyMatch(flat::startsWith)
					|| allowedBare.stream().anyMatch(flat::startsWith);
			if (!guarded) {
				bare.add(flat.length() > 100 ? flat.substring(0, 100) + "..." : flat);
			}
		}
		assertEquals(List.of(), bare, "callbacks registered with neither Guard nor a guarded method");
		// The ones that stay bare really do hand over to guarded code
		assertTrue(source.contains("Guard.run(\"hat layer\", () -> layers.register(new HatLayer("), "hat layer registration");
		assertTrue(source.contains("Guard.run(\"title screen lyrics\", () -> drawTitle(screen, g))"), "renderTitle");
		for (String name : List.of("renderer.renderHud(g, delta)", "hud.render(g, delta)", "card.render(g, delta)")) {
			assertTrue(source.contains(name), name);
		}
		assertTrue(read("render/SkyEffects.java").contains("Guard.run(GUARD, () -> {"), "SkyEffects.render");
		assertTrue(read("render/LyricsRenderer.java").contains("Guard.run(\"lyrics in the world\""), "LyricsRenderer.renderEarly/Late");
		assertTrue(read("render/LyricsRenderer.java").contains("Guard.run(\"lyrics on the HUD\""), "LyricsRenderer.renderHud");
		assertTrue(read("render/NowPlayingHud.java").contains("Guard.run(\"now-playing bar\""), "NowPlayingHud.render");
		assertTrue(read("render/RecordCard.java").contains("Guard.run(\"record card\""), "RecordCard.render");
	}

	@Test
	void theClientTickRunsOnlyGuardedParts() throws IOException {
		String source = read("SkyLyricsClient.java");
		int at = source.indexOf("private void tick(Minecraft client) {");
		assertTrue(at > 0, "tick method");
		String body = bracketed(source, source.indexOf('{', at));
		List<String> statements = body.lines().map(String::strip)
				.filter(l -> !l.isEmpty() && !l.startsWith("//") && !l.startsWith("{") && !l.equals("}")).toList();
		assertTrue(statements.size() >= 8, "the tick is split in parts: " + statements);
		for (String statement : statements) {
			assertTrue(statement.startsWith("Guard.run(\""), "a tick part outside Guard: " + statement);
		}
		// Each part its own feature name, so one failing leaves the rest running
		assertEquals(statements.size(), statements.stream().map(s -> s.substring(0, s.indexOf(',') + 1)).distinct().count());
	}

	@Test
	void theShutdownRunsEachStepUnderItsOwnGuard() throws IOException {
		String source = read("SkyLyricsClient.java");
		int at = source.indexOf("private void shutdown() {");
		String body = bracketed(source, source.indexOf('{', at));
		List<String> statements = body.lines().map(String::strip)
				.filter(l -> !l.isEmpty() && !l.startsWith("//") && !l.startsWith("{") && !l.equals("}")).toList();
		assertTrue(statements.size() >= 8, statements.toString());
		for (String statement : statements) {
			assertTrue(statement.startsWith("Guard.run(\"closing: "), "a step outside Guard: " + statement);
		}
	}
}
