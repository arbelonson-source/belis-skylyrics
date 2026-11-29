package dev.beli.skylyrics.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Where a save of a linked file goes when the shared file isn't there yet. The settings, the Recently heard list and the
 * Spotify sign-in all save through {@link SafeFile#writeTarget}, so a link made before its shared file stays a link.
 */
class WriteTargetTest {
	@TempDir
	Path dir;

	private static void link(Path link, Path target) throws IOException {
		Files.createDirectories(link.getParent());
		try {
			Files.createSymbolicLink(link, target);
		} catch (IOException | UnsupportedOperationException e) {
			Assumptions.abort("no symbolic links here: " + e);
		}
	}

	@Test
	void aLinkToAFileNotMadeYetGivesWhereItWillBe() throws Exception {
		Files.createDirectories(dir.resolve("shared"));
		Path link = dir.resolve("game").resolve("heard.json");
		link(link, dir.resolve("shared").resolve("heard.json"));
		assertEquals(dir.resolve("shared").toRealPath().resolve("heard.json"), SafeFile.writeTarget(link));
	}

	@Test
	void aLinkIntoAFolderThatIsntThereIsItself() throws Exception {
		Path link = dir.resolve("game").resolve("heard.json");
		link(link, dir.resolve("unplugged").resolve("heard.json"));
		assertEquals(link, SafeFile.writeTarget(link));
	}

	@Test
	void aLoopOfLinksIsItself() throws Exception {
		Path a = dir.resolve("a.json");
		Path b = dir.resolve("b.json");
		link(a, b);
		link(b, a);
		assertEquals(a, SafeFile.writeTarget(a));
	}

	@Test
	void aPlainFileAndAMissingOneAreThemselves() throws Exception {
		Path plain = dir.resolve("plain.json");
		Files.writeString(plain, "{}");
		assertEquals(plain, SafeFile.writeTarget(plain));
		assertEquals(dir.resolve("none.json"), SafeFile.writeTarget(dir.resolve("none.json")));
	}
}
