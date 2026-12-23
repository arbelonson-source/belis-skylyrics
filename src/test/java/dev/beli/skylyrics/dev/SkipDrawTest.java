package dev.beli.skylyrics.dev;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.beli.skylyrics.util.Guard;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class SkipDrawTest {
	@Test
	void parsesOnAndOff() {
		assertTrue(SkipDraw.parse("on"));
		assertTrue(SkipDraw.parse(" ON "));
		assertFalse(SkipDraw.parse("off"));
		assertFalse(SkipDraw.parse("Off"));
		assertThrows(IllegalArgumentException.class, () -> SkipDraw.parse(""));
		assertThrows(IllegalArgumentException.class, () -> SkipDraw.parse("yes"));
		assertThrows(IllegalArgumentException.class, () -> SkipDraw.parse("on off"));
	}

	@Test
	void onGivesTheNamesAndOffGivesNone() {
		assertEquals(SkipDraw.NAMES, SkipDraw.names(true));
		assertNull(SkipDraw.names(false));
	}

	@Test
	void aSkippedEntryPointDoesNotRunAndTheOthersStillDo() {
		int[] ran = new int[4];
		try {
			Guard.skipForTest(Set.of("drawn for a test"));
			Guard.run("drawn for a test", () -> ran[0]++);
			Guard.run("drawn for a test", (Integer a, Integer b) -> ran[1] += a + b, 1, 2);
			assertFalse(Guard.test("drawn for a test", () -> {
				ran[2]++;
				return true;
			}), "a skipped answer is false, so the caller falls back as when it failed");
			Guard.run("not skipped", () -> ran[3]++);
			assertEquals(List.of(0, 0, 0, 1), List.of(ran[0], ran[1], ran[2], ran[3]));
		} finally {
			Guard.skipForTest(null);
		}
		assertNull(Guard.skippedForTest());
		Guard.run("drawn for a test", () -> ran[0]++);
		assertTrue(Guard.test("drawn for a test", () -> true));
		assertEquals(1, ran[0], "off again: it runs as before");
	}

	@Test
	void theSkipCopiesTheNamesItIsGiven() {
		java.util.HashSet<String> names = new java.util.HashSet<>(Set.of("a"));
		try {
			Guard.skipForTest(names);
			names.add("b");
			assertEquals(Set.of("a"), Guard.skippedForTest());
		} finally {
			Guard.skipForTest(null);
		}
	}

	/** Each name must still be a Guard name in the code, or a rename would quietly leave that drawing on. */
	@Test
	void everyNameIsAGuardNameInTheCode() throws IOException {
		Path p = Path.of("").toAbsolutePath();
		while (p != null && !Files.isDirectory(p.resolve("src/client/java/dev/beli/skylyrics"))) {
			p = p.getParent();
		}
		assertTrue(p != null, "project root not found");
		Path root = p.resolve("src/client/java");
		Path dev = root.resolve("dev/beli/skylyrics/dev");
		StringBuilder guarded = new StringBuilder();
		try (Stream<Path> s = Files.walk(root)) {
			for (Path f : s.filter(f -> f.toString().endsWith(".java") && !f.startsWith(dev)).toList()) {
				String text = Files.readString(f);
				if (text.contains("Guard.run(") || text.contains("Guard.test(")) {
					guarded.append(text).append('\n');
				}
			}
		}
		for (String name : SkipDraw.NAMES) {
			assertTrue(guarded.indexOf('"' + name + '"') >= 0, "no Guard in the code is called \"" + name + "\"");
		}
	}
}
