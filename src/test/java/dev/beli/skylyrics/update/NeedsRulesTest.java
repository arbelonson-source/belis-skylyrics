package dev.beli.skylyrics.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Map;
import java.util.function.UnaryOperator;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/** The version rules Fabric Loader itself uses, as the update check applies them: never a "yes" where Fabric would refuse. */
class NeedsRulesTest {
	private static UnaryOperator<String> mc(String version) {
		return Map.of("minecraft", version, "java", "21")::get;
	}

	private static JsonObject d(String json) {
		return JsonParser.parseString(json).getAsJsonObject();
	}

	private static boolean ok(String minecraftRule, String running) {
		return Needs.unmet(d("{\"minecraft\":" + minecraftRule + "}"), mc(running)) == null;
	}

	@Test
	void rangesAndWildcardsFollowFabric() {
		assertEquals(true, ok("\">=1.21.5 <1.21.9\"", "1.21.8"));
		assertEquals(false, ok("\">=1.21.5 <1.21.9\"", "1.21.9"));
		assertEquals(true, ok("\"~26.2\"", "26.2.1"));
		assertEquals(false, ok("\"~26.2\"", "26.3"));
		assertEquals(true, ok("\"1.21.x\"", "1.21.11"));
		assertEquals(false, ok("\"1.21.x\"", "1.20.6"));
		assertEquals(true, ok("\"^1.21\"", "1.21.11"));
		assertEquals(true, ok("\"*\"", "1.21.11"));
		assertEquals(true, ok("[\"1.21.10\",\"1.21.11\"]", "1.21.11"));
		assertEquals(false, ok("[\"1.21.10\",\"1.21.11\"]", "1.21.9"));
		assertEquals(true, ok("\">1.21.4\"", "1.21.5"));
		assertEquals(false, ok("\">1.21.4\"", "1.21.4"));
		assertEquals(true, ok("\"=1.21.11\"", "1.21.11"));
		assertEquals(false, ok("\"=1.21.11\"", "1.21.10"));
	}

	@Test
	void aPreReleaseIsLowerThanItsRelease() {
		assertEquals(false, ok("\">=26.3\"", "26.4-pre.3".replace("26.4", "26.2")), "26.2 pre is below 26.3");
		assertEquals(false, ok("\">=26.3\"", "26.3-pre.3"), "a pre-release of 26.3 is lower than 26.3");
		assertEquals(false, ok("\">=1.21.11\"", "1.21.11-rc.1"));
		assertEquals(true, ok("\">=1.21.10\"", "1.21.11-rc.1"));
		assertEquals(true, ok("\">=26.3\"", "26.4-pre.3"));
		assertEquals(false, ok("\"~26.3\"", "26.4-pre.3"));
	}

	@Test
	void snapshotsNeverGetAYesFromARangeTheyAreNotIn() {
		assertEquals(false, ok("\">=1.21.5 <1.21.9\"", "25w46a"));
		assertEquals(false, ok("\">=1.21.11\"", "1.21.11-alpha.25.46.a".replace("1.21.11", "1.21.10")));
	}

	@Test
	void damagedDependsNeverThrowAndNeverSayYesToWhatItCannotRead() {
		assertNotNull(Needs.unmet(d("{\"minecraft\":5}"), mc("1.21.11")));
		assertNotNull(Needs.unmet(d("{\"minecraft\":true}"), mc("1.21.11")));
		assertNotNull(Needs.unmet(d("{\"minecraft\":null}"), mc("1.21.11")));
		assertNotNull(Needs.unmet(d("{\"minecraft\":{\"a\":1}}"), mc("1.21.11")));
		assertNotNull(Needs.unmet(d("{\"minecraft\":[1,2]}"), mc("1.21.11")));
		assertNotNull(Needs.unmet(d("{\"minecraft\":[[\"1.21.11\"]]}"), mc("1.21.11")));
		assertNull(Needs.unmet(d("{\"minecraft\":\"\"}"), mc("1.21.11")), "Fabric's own parser takes an empty rule as any version");
		assertNull(Needs.unmet(d("{\"some-other-mod\":\">=1\"}"), mc("1.21.11")));
	}

	@Test
	void javaIsNamedInTheSentence() {
		JsonObject need25 = d("{\"java\":\">=25\"}");
		assertNotNull(Needs.unmet(need25, Map.of("java", "21")::get));
		assertEquals("Java 25 or newer", Needs.unmet(need25, Map.of("java", "21")::get).text());
		assertNull(Needs.unmet(need25, Map.of("java", "25")::get));
		assertNull(Needs.unmet(d("{\"java\":\">=21\"}"), Map.of("java", "21")::get));
		assertNull(Needs.unmet(d("{\"java\":\">=21\"}"), Map.of("java", "25")::get));
	}

	@Test
	void theWordsAreNotRawJson() {
		String t = Needs.unmet(d("{\"minecraft\":[\">=1.21.5 <1.21.9\",\"~26.2\"]}"), mc("1.21.11")).text();
		assertEquals("Minecraft >=1.21.5 <1.21.9 or 26.2.x", t);
		assertEquals("Minecraft a version it can't tell", Needs.unmet(d("{\"minecraft\":null}"), mc("1.21.11")).text());
	}

	/** Mistake caught: "~1.21.11" (what the 1.21.11 jar declares) was shown as "1.21.11.x", a version that doesn't exist. */
	@Test
	void aTildeWithAPatchIsNotShownAsAFourPartVersion() {
		assertEquals("Minecraft >=1.21.11 <1.22.0", Needs.unmet(d("{\"minecraft\":\"~1.21.11\"}"), mc("1.21.10")).text());
		assertEquals("Minecraft 1.21.x", Needs.unmet(d("{\"minecraft\":\"~1.21\"}"), mc("1.20.6")).text());
		assertEquals("Minecraft 26.2.x", Needs.unmet(d("{\"minecraft\":\"~26.2\"}"), mc("26.3")).text());
	}

	@org.junit.jupiter.api.Test
	void aDependsThatIsNotAnObjectIsNotInstalled(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
		for (String depends : new String[] {"[\"minecraft\"]", "\">=1\"", "5"}) {
			java.nio.file.Path jar = dir.resolve("a" + Math.abs(depends.hashCode()) + ".jar");
			try (var out = new java.util.zip.ZipOutputStream(java.nio.file.Files.newOutputStream(jar))) {
				out.putNextEntry(new java.util.zip.ZipEntry("fabric.mod.json"));
				out.write(("{\"id\":\"skylyrics\",\"depends\":" + depends + "}").getBytes(java.nio.charset.StandardCharsets.UTF_8));
				out.closeEntry();
			}
			org.junit.jupiter.api.Assertions.assertThrows(java.io.IOException.class, () -> Updater.dependsOf(jar), depends);
		}
	}
}
