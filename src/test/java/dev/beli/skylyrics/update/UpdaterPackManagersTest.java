package dev.beli.skylyrics.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.config.SkyLyricsConfig.Updates;

/**
 * Modpacks run by the CurseForge app (its minecraftinstance.json in the instance folder, every installed file by name) and
 * by Prism or MultiMC (instance.cfg with ManagedPack=true next to the .minecraft folder, plus the pack's own file lists)
 * put their jars back or add the pack's version next to ours when the pack is repaired or updated. With such a manager
 * listing our jar, Install only tells the player. The same folder without the manager's files installs as before.
 */
class UpdaterPackManagersTest {
	private static final String OLD = "belis-skylyrics-0.1.0+1.21.11.jar";
	private static final String NAME = "belis-skylyrics-0.2.0+1.21.11.jar";
	private static final String URL = "https://github.com/arbelonson-source/belis-skylyrics/releases/download/v0.2.0/" + NAME;
	private static final String LATEST = "{\"tag_name\":\"v0.2.0\",\"assets\":[{\"name\":\"" + NAME + "\",\"browser_download_url\":\"" + URL + "\"}]}";

	@TempDir
	Path root;

	private static byte[] jarBytes() throws IOException {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (ZipOutputStream out = new ZipOutputStream(bytes)) {
			out.putNextEntry(new ZipEntry("fabric.mod.json"));
			out.write("{\"id\":\"skylyrics\",\"version\":\"0.2.0+1.21.11\"}".getBytes(StandardCharsets.UTF_8));
			out.closeEntry();
		}
		return bytes.toByteArray();
	}

	private static Path put(Path file, String text) throws IOException {
		Files.createDirectories(file.getParent());
		return Files.writeString(file, text);
	}

	/** A game folder with the old jar in its mods folder. */
	private Path gameWithJar(Path game) throws IOException {
		put(game.resolve("mods").resolve(OLD), "old");
		return game.resolve("mods").resolve(OLD);
	}

	private void assertKept(Path game, Path jar) throws Exception {
		UpdaterChecksTest.Net net = new UpdaterChecksTest.Net(jarBytes());
		Updater.Notice n = Updater.look(Updates.INSTALL, () -> LATEST, net, jar.toRealPath(), jar.toRealPath().getParent(), game, "0.1.0+1.21.11",
				"1.21.11", null, id -> null);
		assertFalse(n.downloaded(), "the manager would put the old jar back next to the new one");
		assertEquals("0.2.0", n.version());
		assertEquals(0, net.requests.size(), "nothing downloaded");
		assertTrue(Files.exists(jar));
		assertFalse(Files.exists(jar.resolveSibling(NAME)));
	}

	private void assertInstalled(Path game, Path jar) throws Exception {
		// Windows installs later (the new jar waits as .new for a script after the game quits), like UpdaterChecksTest's
		// install tests this checks the immediate swap only; the "kept" cases above run everywhere
		Assumptions.assumeFalse(System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win"),
				"Windows swaps after the game quits");
		UpdaterChecksTest.Net net = new UpdaterChecksTest.Net(jarBytes());
		Updater.Notice n = Updater.look(Updates.INSTALL, () -> LATEST, net, jar.toRealPath(), jar.toRealPath().getParent(), game, "0.1.0+1.21.11",
				"1.21.11", null, id -> null);
		assertTrue(n.downloaded());
		assertTrue(Files.exists(jar.resolveSibling(NAME)));
		assertFalse(Files.exists(jar));
	}

	private static String curseforge(String fileName) {
		return "{\"name\":\"Pack\",\"installedAddons\":[{\"addonID\":1,\"fileNameOnDisk\":\"sodium.jar\",\"installedFile\":{\"fileNameOnDisk\":\"sodium.jar\"}},"
				+ "{\"addonID\":2,\"fileNameOnDisk\":\"" + fileName + "\",\"installedFile\":{\"id\":9,\"fileNameOnDisk\":\"" + fileName + "\"}}]}";
	}

	@Test
	void aJarTheCurseForgeAppListedIsNotSwapped() throws Exception {
		Path game = root.resolve("curseforge instance");
		Path jar = gameWithJar(game);
		put(game.resolve("minecraftinstance.json"), curseforge(OLD));
		assertKept(game, jar);
	}

	@Test
	void theSameFolderWithoutTheCurseForgeFileInstalls() throws Exception {
		Path game = root.resolve("plain");
		assertInstalled(game, gameWithJar(game));
	}

	@Test
	void aCurseForgeInstanceThatDoesNotListOurJarInstalls() throws Exception {
		Path game = root.resolve("curseforge instance");
		Path jar = gameWithJar(game);
		put(game.resolve("minecraftinstance.json"), curseforge("something-else.jar"));
		assertInstalled(game, jar);
	}

	@Test
	void aBrokenCurseForgeFileDoesNotStopTheUpdate() throws Exception {
		int i = 0;
		for (String text : new String[] {"", "not json", "[]", "{\"installedAddons\":{}}", "{\"installedAddons\":[5,{\"fileNameOnDisk\":7},{\"installedFile\":3}]}"}) {
			Path game = root.resolve("broken" + i++);
			Path jar = gameWithJar(game);
			put(game.resolve("minecraftinstance.json"), text);
			assertInstalled(game, jar);
		}
	}

	private static void prism(Path instance, boolean managed) throws IOException {
		put(instance.resolve("instance.cfg"), "[General]\nConfigVersion=1.2\nManagedPack=" + managed + "\nManagedPackType=modrinth\nManagedPackID=abc\nname=Pack\n");
	}

	@Test
	void aJarAPrismModrinthPackListsIsNotSwapped() throws Exception {
		Path instance = root.resolve("prism");
		Path game = instance.resolve(".minecraft");
		Path jar = gameWithJar(game);
		prism(instance, true);
		put(instance.resolve("mrpack/modrinth.index.json"), "{\"formatVersion\":1,\"game\":\"minecraft\",\"files\":[{\"path\":\"mods/sodium.jar\"},{\"path\":\"mods/" + OLD + "\"}]}");
		assertKept(game, jar);
	}

	@Test
	void aJarAPrismPackShippedAsAnOverrideIsNotSwapped() throws Exception {
		for (String list : new String[] {"mrpack/overrides.txt", "mrpack/client-overrides.txt", "flame/overrides.txt"}) {
			Path instance = root.resolve("prism-" + list.replace('/', '-'));
			Path game = instance.resolve("minecraft");
			Path jar = gameWithJar(game);
			prism(instance, true);
			put(instance.resolve(list), "config/a.json\nmods/" + OLD + "\n");
			assertKept(game, jar);
		}
	}

	@Test
	void aJarPrismIndexedForACurseForgePackIsNotSwapped() throws Exception {
		Path instance = root.resolve("prism-flame");
		Path game = instance.resolve(".minecraft");
		Path jar = gameWithJar(game);
		prism(instance, true);
		put(game.resolve("mods/.index/skylyrics.pw.toml"), "name = \"SkyLyrics\"\nfilename = \"" + OLD + "\"\nside = \"client\"\n");
		assertKept(game, jar);
	}

	@Test
	void aJarPrismIndexedWithItsOwnSingleQuotesIsNotSwapped() throws Exception {
		// Prism writes .pw.toml with toml++'s default formatter (launcher/modplatform/packwiz/Packwiz.cpp, `ss << tbl`), which
		// prints plain strings as TOML literal strings in single quotes; packwiz itself writes "basic" strings
		Path instance = root.resolve("prism-flame-literal");
		Path game = instance.resolve(".minecraft");
		Path jar = gameWithJar(game);
		prism(instance, true);
		put(game.resolve("mods/.index/belis-skylyrics.pw.toml"), "filename = '" + OLD + "'\nname = 'SkyLyrics'\nside = 'client'\n\n[download]\nhash = 'abc'\n");
		assertKept(game, jar);
	}

	@Test
	void aPwTomlFilenameReadsBothTomlStringForms() {
		// packwiz's basic string, Prism's literal string, any spaces or tabs around '=' and a trailing comment
		assertEquals(OLD, Updater.pwTomlFilename("filename = \"" + OLD + "\""));
		assertEquals(OLD, Updater.pwTomlFilename("filename = '" + OLD + "'"));
		assertEquals(OLD, Updater.pwTomlFilename("filename='" + OLD + "'"));
		assertEquals(OLD, Updater.pwTomlFilename("  filename\t=\t\"" + OLD + "\"  "));
		assertEquals(OLD, Updater.pwTomlFilename("filename   =   '" + OLD + "'   # from the pack"));
		// basic strings escape; literal strings keep backslashes as they are
		assertEquals("it's \"x\" \\ A.jar", Updater.pwTomlFilename("filename = \"it's \\\"x\\\" \\\\ \\u0041.jar\""));
		assertEquals("caf\u00e9-\uD83C\uDFB5.jar", Updater.pwTomlFilename("filename = \"caf\\u00E9-\\U0001F3B5.jar\""));
		assertEquals("a\\b.jar", Updater.pwTomlFilename("filename = 'a\\b.jar'"));
		assertEquals("caf\u00e9.jar", Updater.pwTomlFilename("filename = 'caf\u00e9.jar'"));
	}

	@Test
	void aPwTomlFilenameIgnoresOtherAndBrokenLines() {
		for (String line : new String[] {"name = '" + OLD + "'", "filenames = '" + OLD + "'", "# filename = '" + OLD + "'",
				"filename = " + OLD, "filename = '" + OLD, "filename = \"" + OLD, "filename = '" + OLD + "\"", "filename = \"" + OLD + "'",
				"filename = 'a.jar' b", "filename 'a.jar'", "filename =", "filename = \"a\\q.jar\"", "filename = \"a\\u00G1.jar\"",
				"filename = \"a\\u00e\"", "filename = \"a\\UFFFFFFFF.jar\"", "filename = \"a.jar\\\"", ""}) {
			assertEquals(null, Updater.pwTomlFilename(line), line);
		}
	}

	@Test
	void anEscapedNameInAPrismIndexStillMatches() throws Exception {
		// toml++ falls back to a basic string when the name holds a single quote
		String odd = "belis-skylyrics-0.1.0+1.21.11 (Bob's copy).jar";
		Path instance = root.resolve("prism-flame-odd");
		Path game = instance.resolve(".minecraft");
		put(game.resolve("mods").resolve(odd), "old");
		Path jar = game.resolve("mods").resolve(odd);
		prism(instance, true);
		put(game.resolve("mods/.index/belis-skylyrics.pw.toml"), "filename = \"belis-skylyrics-0.1.0+1.21.11 (Bob\\u0027s copy).jar\"\n");
		assertKept(game, jar);
	}

	@Test
	void thePrismFilesWithoutManagedPackTrueInstallAsBefore() throws Exception {
		Path instance = root.resolve("prism-own");
		Path game = instance.resolve(".minecraft");
		Path jar = gameWithJar(game);
		prism(instance, false);
		put(instance.resolve("mrpack/modrinth.index.json"), "{\"files\":[{\"path\":\"mods/" + OLD + "\"}]}");
		put(game.resolve("mods/.index/skylyrics.pw.toml"), "filename = \"" + OLD + "\"\n");
		assertInstalled(game, jar);
	}

	@Test
	void aManagedPrismInstanceThatDoesNotListOurJarInstalls() throws Exception {
		Path instance = root.resolve("prism-other");
		Path game = instance.resolve(".minecraft");
		Path jar = gameWithJar(game);
		prism(instance, true);
		put(instance.resolve("mrpack/modrinth.index.json"), "{\"files\":[{\"path\":\"mods/sodium.jar\"}]}");
		put(instance.resolve("flame/overrides.txt"), "mods/other.jar\n");
		put(game.resolve("mods/.index/sodium.pw.toml"), "filename = \"sodium.jar\"\n");
		assertInstalled(game, jar);
	}

	@Test
	void anInstanceFolderWithoutAnyManagerFileInstalls() throws Exception {
		Path instance = root.resolve("prism-none");
		Path game = instance.resolve(".minecraft");
		assertInstalled(game, gameWithJar(game));
	}
}
