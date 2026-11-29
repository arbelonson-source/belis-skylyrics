package dev.beli.skylyrics.update;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.config.SkyLyricsConfig.Updates;
import dev.beli.skylyrics.util.SafeFile;

/**
 * The Linux and macOS swap of the jars: a game killed right after any step of it (the player closing it, a launcher's Kill
 * button) leaves exactly one SkyLyrics jar in the mods folder. None, and Minecraft starts without the mod; two, and Fabric
 * refuses to start at all.
 */
class UpdaterSwapStepsTest {
	static final String OLD = "belis-skylyrics-0.1.0+1.21.11.jar";
	static final String NAME = "belis-skylyrics-0.2.0+1.21.11.jar";
	static final String URL = "https://github.com/arbelonson-source/belis-skylyrics/releases/download/v0.2.0/" + NAME;

	@TempDir
	Path dir;

	static boolean windows() {
		return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
	}

	static byte[] jarBytes() throws IOException {
		return jarOf("0.2.0+1.21.11");
	}

	/** A SkyLyrics jar at that version, as Fabric would see it. */
	static byte[] jarOf(String version) throws IOException {
		return jarOf(version, null);
	}

	/** As above, with one more (empty) file in it when {@code extra} isn't null: the same version with other bytes. */
	static byte[] jarOf(String version, String extra) throws IOException {
		java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
		try (ZipOutputStream out = new ZipOutputStream(bytes)) {
			out.putNextEntry(fixedTime(new ZipEntry("fabric.mod.json")));
			out.write(("{\"id\":\"skylyrics\",\"version\":\"" + version + "\"}").getBytes(StandardCharsets.UTF_8));
			out.closeEntry();
			if (extra != null) {
				out.putNextEntry(fixedTime(new ZipEntry(extra)));
				out.closeEntry();
			}
		}
		return bytes.toByteArray();
	}

	/**
	 * A zip entry stamps the time it was written, so two jars of one version made a second apart would have other bytes: the
	 * same fixed time makes the same version the same bytes, however long a test takes.
	 */
	private static ZipEntry fixedTime(ZipEntry entry) {
		entry.setTime(946_684_800_000L);
		return entry;
	}

	/** The release API's answer for one release with one jar. */
	static String latest(String tag, String name, byte[] data) throws Exception {
		String url = "https://github.com/arbelonson-source/belis-skylyrics/releases/download/v" + tag + "/" + name;
		return "{\"tag_name\":\"v" + tag + "\",\"assets\":[{\"name\":\"" + name + "\",\"browser_download_url\":\"" + url
				+ "\",\"digest\":\"sha256:" + sha(data) + "\"}]}";
	}

	static String sha(byte[] data) throws Exception {
		return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
	}

	/** What Fabric would load from the folder: its .jar files. */
	static List<String> jars(Path dir) throws IOException {
		try (var files = Files.list(dir)) {
			return files.filter(Files::isRegularFile).map(f -> f.getFileName().toString()).filter(n -> n.endsWith(".jar")).sorted().toList();
		}
	}

	/** A kill: nothing after it runs, not even the updater's own clean-up. */
	static final class Killed extends Error {
		Killed() {
			super("the game was killed here");
		}
	}

	@Test
	void aGameKilledRightAfterAnyStepOfTheSwapLeavesExactlyOneJar() throws Exception {
		assumeFalse(windows(), "Windows swaps through a script after the game has quit");
		byte[] data = jarBytes();
		Path old = Files.writeString(dir.resolve(OLD), "old");
		List<String> steps = new ArrayList<>();
		List<String> bad = new ArrayList<>();
		SafeFile.Mover mover = (from, to, options) -> {
			Files.move(from, to, options);
			List<String> left = jars(dir);
			steps.add(from.getFileName() + " -> " + to.getFileName() + " leaves " + left);
			if (left.size() != 1) {
				bad.add(steps.get(steps.size() - 1));
			}
		};
		assertTrue(Updater.install(new UpdaterChecksTest.Net(data), old, new UpdateCheck.Asset(NAME, URL, sha(data)), id -> null, mover));
		assertTrue(!steps.isEmpty(), "the swap went through the mover");
		assertEquals(List.of(), bad, "a kill right after these steps leaves no jar or two (all steps: " + steps + ")");
		assertEquals(List.of(NAME), jars(dir));
		assertArrayEquals(data, Files.readAllBytes(dir.resolve(NAME)));
	}

	private static String label(Path file) {
		String name = file.getFileName().toString();
		return name.endsWith(".part") ? "download" : name;
	}

	/**
	 * The download's bytes are forced onto the disk before it is moved (else a power cut within half a minute or so of an
	 * update could leave a zero-length jar in the old one's place), and the folder's names after the last move.
	 */
	@Test
	void theDownloadIsOnTheDiskBeforeAnythingMovesAndTheFolderAfterTheLastMove() throws Exception {
		assumeFalse(windows(), "Windows swaps through a script after the game has quit");
		byte[] data = jarBytes();
		Path old = Files.writeString(dir.resolve(OLD), "old");
		List<String> events = new ArrayList<>();
		SafeFile.Mover mover = (from, to, options) -> {
			events.add("move " + label(from) + " -> " + label(to));
			Files.move(from, to, options);
		};
		Updater.Disk disk = new Updater.Disk() {
			@Override
			public void force(Path file) throws IOException {
				events.add("force " + label(file) + " of " + Files.size(file) + " bytes");
			}

			@Override
			public void forceFolder(Path folder) {
				events.add("force folder " + (folder.equals(dir) ? "mods" : folder.toString()));
			}
		};
		assertTrue(Updater.install(new UpdaterChecksTest.Net(data), old, new UpdateCheck.Asset(NAME, URL, sha(data)), id -> null, mover, disk));
		assertEquals(List.of("force download of " + data.length + " bytes", "move " + OLD + " -> " + NAME, "move download -> " + NAME,
				"force folder mods"), events);
	}

	/** A download the system can't promise is on the disk never takes the old jar's place. */
	@Test
	void aDownloadThatCannotBeForcedOntoTheDiskLeavesTheOldJarAlone() throws Exception {
		byte[] data = jarBytes();
		Path old = Files.writeString(dir.resolve(OLD), "old");
		Updater.Disk broken = new Updater.Disk() {
			@Override
			public void force(Path file) throws IOException {
				throw new IOException("the disk can't do that");
			}

			@Override
			public void forceFolder(Path folder) {
			}
		};
		SafeFile.Mover mover = (from, to, options) -> {
			throw new AssertionError("nothing may move: " + from + " -> " + to);
		};
		assertThrows(IOException.class, () -> Updater.install(new UpdaterChecksTest.Net(data), old, new UpdateCheck.Asset(NAME, URL, sha(data)),
				id -> null, mover, broken));
		assertEquals("old", Files.readString(old));
		try (var files = Files.list(dir)) {
			assertEquals(List.of(OLD), files.map(f -> f.getFileName().toString()).toList(), "no download left");
		}
	}

	/**
	 * The new version's file dropped into the mods folder by hand next to the old one before the update check (two copies:
	 * the next start would refuse): the update goes in over it, and one jar is left.
	 */
	@Test
	void aCopyOfTheNewVersionNextToTheOldOneEndsAsOneJar() throws Exception {
		assumeFalse(windows(), "Windows swaps through a script after the game has quit");
		byte[] data = jarBytes();
		Path old = Files.writeString(dir.resolve(OLD), "old");
		Files.write(dir.resolve(NAME), data);
		assertTrue(Updater.install(new UpdaterChecksTest.Net(data), old, new UpdateCheck.Asset(NAME, URL, sha(data)), id -> null, Files::move));
		assertEquals(List.of(NAME), jars(dir));
		assertArrayEquals(data, Files.readAllBytes(dir.resolve(NAME)));
	}

	/** Killed half way, the next start's update check finishes the job, with the jar it is running from under the new name. */
	@Test
	void aSwapKilledHalfWayIsFinishedAtTheNextStart() throws Exception {
		assumeFalse(windows(), "Windows swaps through a script after the game has quit");
		byte[] data = jarBytes();
		Path old = Files.writeString(dir.resolve(OLD), "old");
		var asset = new UpdateCheck.Asset(NAME, URL, sha(data));
		SafeFile.Mover killedAfterTheFirstStep = (from, to, options) -> {
			Files.move(from, to, options);
			throw new Killed();
		};
		assertThrows(Killed.class, () -> Updater.install(new UpdaterChecksTest.Net(data), old, asset, id -> null, killedAfterTheFirstStep));
		List<String> left = jars(dir);
		assertEquals(1, left.size(), "one jar after the kill: " + left);
		// The next start runs the jar that is there now (still the old version) and finds the same release
		Path running = dir.resolve(left.get(0));
		assertTrue(Updater.install(new UpdaterChecksTest.Net(data), running, asset, id -> null, Files::move), "the update goes in at the next start");
		assertEquals(List.of(NAME), jars(dir));
		assertArrayEquals(data, Files.readAllBytes(dir.resolve(NAME)));
	}

	/**
	 * The same through the next start's update check: Fabric says the old version is running (from the jar's own
	 * fabric.mod.json), though its file has the new name, so the check doesn't go by the name and finishes the swap.
	 */
	@Test
	void theNextStartsUpdateCheckFinishesAHalfSwap() throws Exception {
		assumeFalse(windows(), "Windows swaps through a script after the game has quit");
		Path halfSwapped = Files.write(dir.resolve(NAME), jarOf("0.1.0+1.21.11"));
		byte[] data = jarBytes();
		UpdaterChecksTest.Net net = new UpdaterChecksTest.Net(data);
		Updater.Notice n = Updater.look(Updates.INSTALL, () -> latest("0.2.0", NAME, data), net, halfSwapped, dir,
				"0.1.0+1.21.11", "1.21.11", null, id -> null);
		assertTrue(n != null && n.downloaded(), "the update is in: restart");
		assertEquals(List.of(NAME), jars(dir));
		assertArrayEquals(data, Files.readAllBytes(dir.resolve(NAME)));
		assertEquals(1, net.requests.size());
	}

	/** Half swapped to 0.2.0, and 0.3.0 is out by the next start: 0.3.0 goes in, and one jar is left. */
	@Test
	void aHalfSwapIsFinishedWithTheNewerReleaseWhenOneIsOutByTheNextStart() throws Exception {
		assumeFalse(windows(), "Windows swaps through a script after the game has quit");
		Path halfSwapped = Files.write(dir.resolve(NAME), jarOf("0.1.0+1.21.11"));
		String newer = "belis-skylyrics-0.3.0+1.21.11.jar";
		byte[] data = jarOf("0.3.0+1.21.11");
		Updater.Notice n = Updater.look(Updates.INSTALL, () -> latest("0.3.0", newer, data), new UpdaterChecksTest.Net(data),
				halfSwapped, dir, "0.1.0+1.21.11", "1.21.11", null, id -> null);
		assertTrue(n.downloaded());
		assertEquals(List.of(newer), jars(dir));
		assertArrayEquals(data, Files.readAllBytes(dir.resolve(newer)));
	}

	/**
	 * A read-only old jar (0444, as some launchers and modpack tools leave them): the download is forced onto the disk
	 * while it is still our own writable file, so the update still goes in, and the new jar is read-only like the old one.
	 */
	@Test
	void aReadOnlyOldJarIsStillReplacedAndTheNewOneIsReadOnlyToo() throws Exception {
		assumeFalse(windows(), "Windows swaps through a script after the game has quit");
		assumeTrue(dir.getFileSystem().supportedFileAttributeViews().contains("posix"));
		Path old = Files.writeString(dir.resolve(OLD), "old");
		Files.setPosixFilePermissions(old, PosixFilePermissions.fromString("r--r--r--"));
		byte[] data = jarBytes();
		assertTrue(Updater.install(new UpdaterChecksTest.Net(data), old, new UpdateCheck.Asset(NAME, URL, sha(data)), id -> null,
				Files::move));
		assertEquals(List.of(NAME), jars(dir));
		assertArrayEquals(data, Files.readAllBytes(dir.resolve(NAME)));
		assertEquals("r--r--r--", PosixFilePermissions.toString(Files.getPosixFilePermissions(dir.resolve(NAME))));
	}
}
