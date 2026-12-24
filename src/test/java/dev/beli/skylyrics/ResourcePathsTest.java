package dev.beli.skylyrics;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Minecraft 26.4 rejects resource paths that are not lowercase (namespace [a-z0-9_.-], path [a-z0-9/._-]). */
class ResourcePathsTest {

	private static final Path RESOURCES = Path.of("src", "main", "resources");

	@Test
	void everyAssetAndDataPathIsAValidIdentifier() throws IOException {
		List<String> offenders = new ArrayList<>();
		// The mod's own assets (lang, textures, sounds) must be found, or the check below reads nothing and passes
		assertTrue(Files.isDirectory(RESOURCES.resolve("assets")), "no assets folder at " + RESOURCES.toAbsolutePath());
		int read = 0;
		for (String kind : new String[] {"assets", "data"}) {
			Path root = RESOURCES.resolve(kind);
			if (!Files.isDirectory(root)) {
				continue; // the mod has no data folder today
			}
			try (Stream<Path> walk = Files.walk(root)) {
				for (Path p : (Iterable<Path>) walk.filter(Files::isRegularFile)::iterator) {
					read++;
					Path rel = root.relativize(p);
					String namespace = rel.getName(0).toString();
					if (!namespace.matches("[a-z0-9_.-]+")) {
						offenders.add(kind + ": bad namespace " + namespace);
					}
					for (int i = 1; i < rel.getNameCount(); i++) {
						String part = rel.getName(i).toString();
						if (!part.matches("[a-z0-9._-]+")) {
							offenders.add(kind + ": " + namespace + ":" + part + " (in " + rel.getFileName() + ")");
						}
					}
				}
			}
		}
		assertTrue(read >= 40, "read only " + read + " resource files under " + RESOURCES.toAbsolutePath());
		assertTrue(offenders.isEmpty(), "Resource paths must be lowercase: " + offenders);
	}
}
