package dev.beli.skylyrics.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Jade, WTHIT and Mod Menu are only compiled against, never bundled: a class of ours that names one of their classes
 * throws NoClassDefFoundError the first time it is loaded without that mod. Fabric loads the three entry classes only when
 * the mod is there; every other source file must stay clear of their packages (Iris, which is asked by reflection, and
 * Sodium, which is not called at all, are held to the same rule).
 */
class OtherModClassesStayInTheirEntriesTest {
	private static final Path ROOT = Path.of("src/client/java");
	private static final Set<String> ENTRIES = Set.of("JadeCompat.java", "WthitCompat.java", "ModMenuIntegration.java");
	private static final List<String> PACKAGES = List.of("snownee.jade", "mcp.mobius.waila", "com.terraformersmc", "net.irisshaders",
			"net.caffeinemc", "me.jellysquid", "net.coderbot.iris", "com.moulberry");

	@Test
	void onlyTheEntryClassesNameAnotherModsClasses() throws IOException {
		List<String> offenders = new ArrayList<>();
		try (Stream<Path> files = Files.walk(ROOT)) {
			for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
				if (ENTRIES.contains(file.getFileName().toString())) {
					continue;
				}
				for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
					String code = line.strip();
					if (code.startsWith("*") || code.startsWith("//") || code.startsWith("/*")) {
						continue; // docs and the other Minecraft versions' branches, which hold their own code in comments
					}
					for (String pkg : PACKAGES) {
						// A string such as "net.irisshaders.iris.api.v0.IrisApi" for Class.forName is not a link; an import or a
						// qualified name in code is
						if (code.contains(pkg) && !code.contains("\"" + pkg)) {
							offenders.add(file + ": " + code);
						}
					}
				}
			}
		}
		assertEquals(List.of(), offenders);
	}
}
