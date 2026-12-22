package dev.beli.skylyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.metadata.version.VersionPredicate;

/**
 * The Minecraft versions this version's jar tells Fabric it runs on, read from the fabric.mod.json its build made. Fabric
 * gives snapshots and pre-releases a version just below their release (25w31a is 1.21.9-alpha.25.31.a, 26.2-snapshot-1 is
 * 26.2-alpha.1), so a range that ends with "<1.21.9" also takes the 1.21.9 snapshots, where the jar can only crash.
 */
class ModManifestTest {
	/** The releases around every jar, each tried with the snapshot, pre-release and release candidate names Fabric gives them. */
	private static final String[] RELEASES = {"1.21", "1.21.1", "1.21.2", "1.21.3", "1.21.4", "1.21.5", "1.21.6", "1.21.7", "1.21.8",
			"1.21.9", "1.21.10", "1.21.11", "1.22", "26.1", "26.1.1", "26.1.2", "26.2", "26.2.1", "26.3", "26.3.1", "26.4", "26.4.1", "27.1"};
	/** Releases a jar could wrongly claim by an open or too wide range, besides RELEASES (older ones and the first patch releases). */
	private static final String[] ALSO_CHECKED = {"1.20.4", "1.20.6", "1.21.0", "26.1.0", "26.2.0", "26.3.0", "26.4.0"};

	/**
	 * The Minecraft releases each jar may claim, by the version in the jar's name (0.8.0+THIS). Each jar claims its own version;
	 * the others in a set are claims with no build of their own and a written reason. Nothing is checked by running the game
	 * on them: only 1.21.11 was ever played in game, and the extra claims below rest on the sources named in each comment.
	 * Widening a range (or adding a jar) fails this list on purpose: add a version here only with its reason and proof.
	 */
	private static final Map<String, Set<String>> ALLOWED = Map.of(
			"1.21.1", Set.of("1.21.1"),
			"1.21.4", Set.of("1.21.4"),
			"1.21.5", Set.of("1.21.5"),
			// 1.21.6 and 1.21.7: on purpose, one jar for 1.21.6 to 1.21.8. Commit c8c32011 "Add Minecraft 1.21.6 to 1.21.8" added the
			// range, commit 57331a0c pinned it to ">=1.21.6 <=1.21.8", the 0.7.0 release notes and README say "+1.21.8.jar (for
			// 1.21.6, 1.21.7 and 1.21.8)", and PLAN-log-archive.md (2026-11-22 22:22, batch 119) records the check that every game reference
			// and mixin point of the jar exists on 1.21.6, 1.21.7 and 1.21.8. A reading of the code only: no build, test or game
			// run on 1.21.6 or 1.21.7 themselves.
			"1.21.8", Set.of("1.21.6", "1.21.7", "1.21.8"),
			"1.21.10", Set.of("1.21.10"), // 1.21.9 is not claimed: its Fabric API lacks the world-drawing events (stonecutter.properties.toml)
			"1.21.11", Set.of("1.21.11"),
			// 26.1 and 26.1.1: on purpose, one jar for all of 26.1.x. Commit d4a33b3b "Add Minecraft 26.1" says "One jar, +26.1,
			// covers 26.1 to 26.1.2", the 0.7.0 release notes and README say the same, and PLAN-log-archive.md (batch 119) records the same
			// reference-by-reference check on 26.1, 26.1.1 and 26.1.2. Only 26.1.2 has a build; 26.1 and 26.1.1 are read, not run.
			// ("26.1.0" below is the same version as "26.1" to Fabric.)
			"26.1", Set.of("26.1", "26.1.0", "26.1.1", "26.1.2"),
			// 26.2 and 26.3 are written "~26.2" and "~26.3", which takes every later patch release of that version (26.2.1,
			// 26.3.1, ...) too. Those releases do not exist yet (checked 2026-12-02), so nothing was built or run on them:
			// unverified, see report. Held as it is today.
			"26.2", Set.of("26.2", "26.2.0", "26.2.1"),
			"26.3", Set.of("26.3", "26.3.0", "26.3.1"),
			// 26.4 and 26.4.1: on purpose, one jar ("~26.4"; 26.4.0 is 26.4 to Fabric). 26.4.1 (2026-12-17) changed 30 game classes,
			// none that the jar mixes into or calls, and the one it hooks (Minecraft.runTick) kept every member (javap of both
			// client jars, 2026-12-22); Fabric API's own 26.4 and 26.4.1 builds both say "~26.4-". The node builds and tests
			// against 26.4.1 (settings.gradle.kts); 26.4 itself is read, not run.
			"26.4", Set.of("26.4", "26.4.0", "26.4.1"));
	private static final String[] EARLY = {"-alpha.1", "-alpha.25.31.a", "-beta.1", "-pre.1", "-rc.1"};

	/** This mod's own fabric.mod.json on the test classpath (Fabric API's modules bring theirs too). */
	static JsonObject manifest() throws IOException {
		Enumeration<URL> all = ModManifestTest.class.getClassLoader().getResources("fabric.mod.json");
		while (all.hasMoreElements()) {
			try (InputStream in = all.nextElement().openStream()) {
				JsonObject json = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
				if (json.has("id") && SkyLyricsClient.MOD_ID.equals(json.get("id").getAsString())) {
					return json;
				}
			}
		}
		return null;
	}

	/** The jar's Minecraft requirement: one predicate, or a list of which any one is enough. */
	private static List<VersionPredicate> minecraft(JsonObject manifest) throws Exception {
		JsonElement value = manifest.getAsJsonObject("depends").get("minecraft");
		List<VersionPredicate> out = new ArrayList<>();
		if (value.isJsonArray()) {
			for (JsonElement e : value.getAsJsonArray()) {
				out.add(VersionPredicate.parse(e.getAsString()));
			}
		} else {
			out.add(VersionPredicate.parse(value.getAsString()));
		}
		return out;
	}

	private static boolean claims(List<VersionPredicate> predicates, String version) throws Exception {
		Version v = Version.parse(version);
		for (VersionPredicate p : predicates) {
			if (p.test(v)) {
				return true;
			}
		}
		return false;
	}

	@Test
	void theBuildFilledInTheMinecraftVersions() throws Exception {
		JsonObject manifest = manifest();
		assertNotNull(manifest, "no fabric.mod.json for " + SkyLyricsClient.MOD_ID + " on the test classpath");
		String mc = manifest.getAsJsonObject("depends").get("minecraft").toString();
		assertTrue(!mc.contains("${"), "the build did not fill in the Minecraft versions: " + mc);
	}

	@Test
	void theJarRunsOnTheVersionInItsName() throws Exception {
		JsonObject manifest = manifest();
		String version = manifest.get("version").getAsString(); // like 0.8.0+1.21.8 or 0.8.0+26.1
		String named = version.substring(version.indexOf('+') + 1);
		assertTrue(claims(minecraft(manifest), named), "the jar named +" + named + " does not claim Minecraft " + named);
	}

	@Test
	void noJarClaimsTheSnapshotsOfAVersionItDoesNotRunOn() throws Exception {
		JsonObject manifest = manifest();
		List<VersionPredicate> mc = minecraft(manifest);
		List<String> wrong = new ArrayList<>();
		for (String release : RELEASES) {
			if (claims(mc, release)) {
				continue;
			}
			for (String early : EARLY) {
				if (claims(mc, release + early)) {
					wrong.add(release + early);
				}
			}
		}
		assertTrue(wrong.isEmpty(), "Minecraft " + manifest.getAsJsonObject("depends").get("minecraft")
				+ " also takes snapshots of versions it doesn't run on: " + wrong);
	}

	@Test
	void eachJarClaimsOnlyTheVersionsItIsAllowedTo() throws Exception {
		JsonObject manifest = manifest();
		String version = manifest.get("version").getAsString(); // like 0.8.0+1.21.8 or 0.8.0+26.1
		String named = version.substring(version.indexOf('+') + 1);
		Set<String> allowed = ALLOWED.get(named);
		assertNotNull(allowed, "the jar named +" + named + " has no entry in ALLOWED: list the versions it may claim, each with its reason");
		List<VersionPredicate> mc = minecraft(manifest);
		Set<String> claimed = new LinkedHashSet<>();
		List<String> all = new ArrayList<>(List.of(RELEASES));
		all.addAll(List.of(ALSO_CHECKED));
		for (String release : all) {
			if (claims(mc, release)) {
				claimed.add(release);
			}
		}
		assertEquals(allowed, claimed, "the jar +" + named + " (" + manifest.getAsJsonObject("depends").get("minecraft")
				+ ") claims a different set of Minecraft versions than ALLOWED lists");
	}

	@Test
	void theLoaderIsToldToRefuseWithoutFabricApiAndEveryRequirementIsFilledIn() throws Exception {
		// Catches: a build that leaves "${fabric_api}" in (or drops "fabric-api"), so the game starts without Fabric API and crashes in a SkyLyrics class
		JsonObject depends = manifest().getAsJsonObject("depends");
		for (String id : new String[] {"fabricloader", "minecraft", "java", "fabric-api"}) {
			assertTrue(depends.has(id), "depends names no " + id + ": " + depends);
			String text = depends.get(id).toString();
			assertTrue(!text.contains("${"), "the build did not fill in " + id + ": " + text);
			assertTrue(!text.contains("*") && text.length() > 4, id + " is not limited to a version: " + text);
			VersionPredicate.parse(depends.get(id).isJsonArray() ? depends.get(id).getAsJsonArray().get(0).getAsString() : depends.get(id).getAsString());
		}
	}

	@Test
	void everyJarIsBuiltAgainstAFabricApiItsOwnMinimumAccepts() throws Exception {
		// Catches: deps.fabric_api lowered under mod.fabric_api_min (or the minimum raised past it), a jar that refuses the Fabric API it was tested with
		String toml = java.nio.file.Files.readString(java.nio.file.Path.of("stonecutter.properties.toml"), StandardCharsets.UTF_8);
		java.util.regex.Matcher m = java.util.regex.Pattern.compile(
				"\\[\"([0-9a-z.-]+)\"\\]((?:\\s*\\n[^\\[\\n][^\\n]*)*)").matcher(toml);
		int seen = 0;
		while (m.find()) {
			seen++;
			String min = value(m.group(2), "mod.fabric_api_min");
			String built = value(m.group(2), "deps.fabric_api");
			assertTrue(VersionPredicate.parse(min).test(Version.parse(built)),
					"the " + m.group(1) + " jar needs Fabric API " + min + " but is built and tested with " + built);
		}
		int headers = 0;
		for (java.util.regex.Matcher h = java.util.regex.Pattern.compile("(?m)^\\[\"").matcher(toml); h.find(); ) headers++;
		assertTrue(seen > 0, "no version section was read from stonecutter.properties.toml");
		assertEquals(headers, seen, "every version section in stonecutter.properties.toml was read");
	}

	private static String value(String section, String key) {
		java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?m)^" + java.util.regex.Pattern.quote(key) + " = \"([^\"]+)\"").matcher(section);
		assertTrue(m.find(), "no " + key + " in the section: " + section);
		return m.group(1);
	}
}
