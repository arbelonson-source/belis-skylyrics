package dev.beli.skylyrics;

//? if neoforge {
/*import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import org.apache.maven.artifact.versioning.VersionRange;
import org.junit.jupiter.api.Test;

// Which NeoForge versions the jar says it runs on, read from the neoforge.mods.toml its build made, with the version rules
// NeoForge itself uses. A version left out can't start the game at all: NeoForge stops at its "needs a newer NeoForge" screen.
class NeoForgeManifestTest {
	@Test
	void everyStableNeoForgeOfThisMinecraftIsLetIn() throws Exception {
		VersionRange range = neoForge();
		for (String version : List.of("21.11.42", "21.11.44", "21.11.45", "21.11.48", "21.11.60")) {
			assertTrue(range.containsVersion(new DefaultArtifactVersion(version)), "NeoForge " + version + " is refused by " + range);
		}
	}

	@Test
	void theBetasBeforeThemAreNot() throws Exception {
		assertFalse(neoForge().containsVersion(new DefaultArtifactVersion("21.11.41-beta")));
	}

	private static VersionRange neoForge() throws Exception {
		String manifest = manifest();
		assertNotNull(manifest, "no neoforge.mods.toml of ours on the test classpath");
		Matcher m = Pattern.compile("modId = \"neoforge\"[^\\[]*versionRange = \"([^\"]+)\"").matcher(manifest);
		assertTrue(m.find(), "the manifest names no NeoForge version");
		return VersionRange.createFromVersionSpec(m.group(1));
	}

	// NeoForge's own jar brings a neoforge.mods.toml too
	private static String manifest() throws IOException {
		Enumeration<URL> all = NeoForgeManifestTest.class.getClassLoader().getResources("META-INF/neoforge.mods.toml");
		while (all.hasMoreElements()) {
			try (InputStream in = all.nextElement().openStream()) {
				String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
				if (text.contains("modId = \"" + SkyLyricsClient.MOD_ID + "\"")) {
					return text;
				}
			}
		}
		return null;
	}
}
*///?}
