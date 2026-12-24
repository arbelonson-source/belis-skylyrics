package dev.beli.skylyrics.dev;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The test hook must do nothing in a player's game: nothing started, nothing watched, nothing on the render path. */
class DevInertTest {
	private static Set<String> threadNames() {
		return Thread.getAllStackTraces().keySet().stream().map(Thread::getName).collect(Collectors.toSet());
	}

	@Test
	void theFrameCallWithNoRunningHookIsACheapNoOp() throws Exception {
		Field active = DevTestHook.class.getDeclaredField("active");
		active.setAccessible(true);
		assertNull(active.get(null), "no hook is running until the client builds one");
		Set<String> before = threadNames();
		// A null client would blow up if the call touched it at all
		for (int i = 0; i < 100_000; i++) {
			DevTestHook.frame(null);
		}
		assertEquals(before, threadNames(), "the per-frame call starts no thread");
		assertNull(active.get(null));
	}

	private static Path root() {
		Path p = Path.of("").toAbsolutePath();
		while (p != null && !Files.isDirectory(p.resolve("src/client/java/dev/beli/skylyrics"))) {
			p = p.getParent();
		}
		assertTrue(p != null, "project root not found");
		return p.resolve("src/client/java");
	}

	private static List<Path> javaOutsideDev() throws IOException {
		try (Stream<Path> s = Files.walk(root())) {
			// by path parts, not "/" in the text: Windows writes the folders with backslashes
			Path dev = root().resolve("dev/beli/skylyrics/dev");
			return s.filter(f -> f.toString().endsWith(".java") && !f.startsWith(dev)).toList();
		}
	}

	@Test
	void theHookIsOnlyBuiltAndTickedBehindTheSwitch() throws IOException {
		int builds = 0;
		for (Path f : javaOutsideDev()) {
			List<String> lines = Files.readAllLines(f);
			for (int i = 0; i < lines.size(); i++) {
				if (lines.get(i).contains("new DevTestHook(")) {
					builds++;
					assertTrue(i > 0 && lines.get(i - 1).contains("if (DevTestHook.enabled())"), f + ":" + (i + 1) + " builds the hook outside the switch");
					// the tick listener is registered in the same block, never outside it
					assertTrue(lines.get(i + 1).contains("END_CLIENT_TICK"), f + " registers its listener beside the build");
					assertTrue(lines.get(i + 2).trim().equals("}"), f + " the block holds only the build and the tick listener");
				}
			}
		}
		assertEquals(1, builds, "exactly one place builds the hook");
	}

	@Test
	void everyOtherUseOutsideDevIsGatedOrANoOp() throws IOException {
		for (Path f : javaOutsideDev()) {
			String text = Files.readString(f);
			String name = f.getFileName().toString();
			if (!text.contains("DevTestHook") && !text.contains("TestHookSwitch") && !text.contains("TimedLrc")) {
				continue;
			}
			switch (name) {
				case "SkyLyricsClient.java", "WorldWords.java", "MinecraftFrameMixin.java", "SkyLyricsMixinPlugin.java" -> {
				}
				default -> throw new AssertionError(name + " uses the test hook: add it to this list after checking it is inert");
			}
		}
		Path mixin = root().resolve("dev/beli/skylyrics/mixin/MinecraftFrameMixin.java");
		assertTrue(Files.readString(mixin).contains("DevTestHook.frame("), "the frame mixin only calls the no-op frame entry");
		// a Windows checkout may give the file \r\n line ends; the text below is written with \n
		assertTrue(Files.readString(root().resolve("dev/beli/skylyrics/mixin/SkyLyricsMixinPlugin.java")).replace("\r\n", "\n")
				.contains("MinecraftFrameMixin\")) {\n\t\t\treturn TestHookSwitch.enabled();"), "the frame mixin applies only when the switch is on");
		assertTrue(Files.readString(root().resolve("dev/beli/skylyrics/render/WorldWords.java")).contains("static final boolean HOOK = hookOn()"),
				"the render path reads the switch once, into a constant");
	}

	@Test
	void nothingIsSkippedForATestUnlessTheHookAsks() throws IOException {
		assertNull(dev.beli.skylyrics.util.Guard.skippedForTest(), "a player's game skips no drawing");
		// only the hook's skipdraw sets it: no file outside the hook's folder calls the setter
		for (Path f : javaOutsideDev()) {
			if (!f.getFileName().toString().equals("Guard.java")) {
				assertTrue(!Files.readString(f).contains("skipForTest("), f + " sets the test-only draw skip");
			}
		}
	}

	@Test
	void noLyricsSiteIsDownForATestUnlessTheHookAsks() throws IOException {
		assertTrue(!dev.beli.skylyrics.lyrics.SitesDown.forTest(), "in a player's game every lyrics site is reachable");
		// only the hook's sitesdown turns it on: no file outside the hook's folder calls the setter
		for (Path f : javaOutsideDev()) {
			if (!f.getFileName().toString().equals("SitesDown.java")) {
				assertTrue(!java.util.regex.Pattern.compile("SitesDown\\.forTest\\(\\s*[^)\\s]").matcher(Files.readString(f)).find(),
						f + " sets the test-only site outage");
			}
		}
		String hook = Files.readString(root().resolve("dev/beli/skylyrics/dev/DevTestHook.java"));
		assertTrue(hook.contains("SitesDown.forTest(on)"), "the hook's sitesdown command is what turns it on");
	}

	@Test
	void theSwitchReadsTheDocumentedPropertyAndNoOtherInput() throws IOException {
		String src = Files.readString(root().resolve("dev/beli/skylyrics/dev/TestHookSwitch.java"));
		assertTrue(src.contains("isDevelopmentEnvironment() || Boolean.getBoolean(\"skylyrics.testHook\")"));
	}
}
