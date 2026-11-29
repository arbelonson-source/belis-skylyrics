package dev.beli.skylyrics.update;

import static dev.beli.skylyrics.update.UpdaterSwapStepsTest.NAME;
import static dev.beli.skylyrics.update.UpdaterSwapStepsTest.OLD;
import static dev.beli.skylyrics.update.UpdaterSwapStepsTest.jarBytes;
import static dev.beli.skylyrics.update.UpdaterSwapStepsTest.jarOf;
import static dev.beli.skylyrics.update.UpdaterSwapStepsTest.jars;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.FileInputStream;
import java.lang.ref.Reference;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/** Runs the real swap with the real Windows PowerShell, in a folder named like a hard Windows user folder. */
@EnabledOnOs(OS.WINDOWS)
@Timeout(120)
class UpdaterSwapWindowsTest {
	@TempDir
	Path dir;

	/** Hebrew letters, spaces, a curly apostrophe, &, %, ^, ! and brackets. */
	private Path mods() throws Exception {
		return Files.createDirectories(dir.resolve("\u05de\u05d5\u05d3\u2019s test & (1) 100% ^! [x]"));
	}

	/**
	 * A process that has already exited, as the game has when the swap runs. Its id is the game's; while the process is
	 * held here Windows can't give that id to another program (it does once nothing holds an exited one), whose wait the
	 * swap would then sit out.
	 */
	private static Process finished() throws Exception {
		Process p = new ProcessBuilder("cmd", "/c", "exit", "0").start();
		p.waitFor();
		return p;
	}

	private static java.util.Set<String> names(Path folder) throws Exception {
		try (var files = Files.list(folder)) {
			return files.map(f -> f.getFileName().toString()).collect(java.util.stream.Collectors.toSet());
		}
	}

	/** Put before the swap, it runs the way a locked-down PC runs it (Constrained Language Mode: no .NET calls, no Add-Type). */
	private static final String CONSTRAINED = "$ExecutionContext.SessionState.LanguageMode='ConstrainedLanguage';";

	/** The swap as the game starts it when it has quit, on its way. */
	private static Process start(Path old, Path waiting, Path target, Process game, boolean constrained) throws Exception {
		ProcessBuilder builder = Updater.swapProcess(Updater.powershell(), old, waiting, target, game.pid());
		if (constrained) {
			List<String> command = new ArrayList<>(builder.command());
			command.set(command.size() - 1, CONSTRAINED + command.get(command.size() - 1));
			builder.command(command);
		}
		return builder.start();
	}

	private static int run(Path old, Path waiting, Path target) throws Exception {
		return run(old, waiting, target, false);
	}

	private static int run(Path old, Path waiting, Path target, boolean constrained) throws Exception {
		Process game = finished();
		try {
			Process p = start(old, waiting, target, game, constrained);
			if (!p.waitFor(90, TimeUnit.SECONDS)) {
				p.destroyForcibly();
				throw new AssertionError("the swap did not finish");
			}
			return p.exitValue();
		} finally {
			Reference.reachabilityFence(game);
		}
	}

	/** A jar of another mod: a zip with this fabric.mod.json. */
	private static byte[] modJar(String fabricModJson) throws Exception {
		java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
		try (ZipOutputStream out = new ZipOutputStream(bytes)) {
			out.putNextEntry(new ZipEntry("fabric.mod.json"));
			out.write(fabricModJson.getBytes(StandardCharsets.UTF_8));
			out.closeEntry();
		}
		return bytes.toByteArray();
	}

	@Test
	void theStagedJarReplacesTheOldOneInAHardFolderName() throws Exception {
		Path mods = mods();
		Path old = Files.writeString(mods.resolve("belis-skylyrics-0.1.0+1.21.11.jar"), "old", StandardCharsets.UTF_8);
		Path target = mods.resolve("belis-skylyrics-0.2.0+1.21.11.jar");
		Path waiting = Files.writeString(mods.resolve("belis-skylyrics-0.2.0+1.21.11.jar.1.new"), "new", StandardCharsets.UTF_8);
		assertEquals(0, run(old, waiting, target));
		assertFalse(Files.exists(old), "the old jar is gone");
		assertEquals("new", Files.readString(target));
		assertFalse(Files.exists(waiting));
		try (var left = Files.list(mods)) {
			assertEquals(1, left.count(), "only the new jar is left, no aside file");
		}
	}

	@Test
	void aMissingStagedJarLeavesTheOldOneAlone() throws Exception {
		Path mods = mods();
		Path old = Files.writeString(mods.resolve("belis-skylyrics-0.1.0+1.21.11.jar"), "old");
		Path target = mods.resolve("belis-skylyrics-0.2.0+1.21.11.jar");
		Path waiting = mods.resolve("belis-skylyrics-0.2.0+1.21.11.jar.1.new");
		assertEquals(0, run(old, waiting, target));
		assertEquals("old", Files.readString(old));
		assertFalse(Files.exists(target));
		assertEquals(java.util.Set.of(old.getFileName().toString()), names(mods), "the folder is exactly as it was");
	}

	/** The new jar can't be put in place (a folder sits on its name): the old jar stays, never an empty mods folder. */
	@Test
	void theOldJarStaysWhenTheNewOneCannotBePutInPlace() throws Exception {
		Path mods = mods();
		Path old = Files.writeString(mods.resolve("belis-skylyrics-0.1.0+1.21.11.jar"), "old");
		Path target = Files.createDirectory(mods.resolve("belis-skylyrics-0.2.0+1.21.11.jar"));
		Files.writeString(target.resolve("keep"), "x");
		Path waiting = Files.writeString(mods.resolve("belis-skylyrics-0.2.0+1.21.11.jar.1.new"), "new");
		assertEquals(0, run(old, waiting, target));
		assertTrue(Files.isRegularFile(old), "the old jar is there");
		assertEquals("old", Files.readString(old));
		assertTrue(Files.isDirectory(target), "the held target is untouched");
		assertEquals("x", Files.readString(target.resolve("keep")));
		assertEquals(java.util.Set.of(old.getFileName().toString(), target.getFileName().toString(), waiting.getFileName().toString()),
				names(mods), "no set-aside file is left");
	}

	/** Another game's swap already ran: the old jar is gone and the target is there. Only our own staged jar goes. */
	@Test
	void aFinishedSwapOfAnotherGameIsLeftAlone() throws Exception {
		Path mods = mods();
		Path old = mods.resolve("belis-skylyrics-0.1.0+1.21.11.jar");
		Path target = Files.writeString(mods.resolve("belis-skylyrics-0.2.0+1.21.11.jar"), "theirs");
		Path waiting = Files.writeString(mods.resolve("belis-skylyrics-0.2.0+1.21.11.jar.2.new"), "ours");
		assertEquals(0, run(old, waiting, target));
		assertEquals("theirs", Files.readString(target));
		assertFalse(Files.exists(waiting), "our staged jar is deleted");
		assertFalse(Files.exists(old));
		try (var left = Files.list(mods)) {
			assertEquals(1, left.count(), "nothing else changed");
		}
	}

	/** A player's own backup named like the old jar plus .old survives a normal swap. */
	@Test
	void aPlayersOwnOldBackupSurvivesTheSwap() throws Exception {
		Path mods = mods();
		Path old = Files.writeString(mods.resolve("belis-skylyrics-0.1.0+1.21.11.jar"), "old");
		Path backup = Files.writeString(mods.resolve("belis-skylyrics-0.1.0+1.21.11.jar.old"), "mine");
		Path target = mods.resolve("belis-skylyrics-0.2.0+1.21.11.jar");
		Path waiting = Files.writeString(mods.resolve("belis-skylyrics-0.2.0+1.21.11.jar.1.new"), "new");
		assertEquals(0, run(old, waiting, target));
		assertEquals("mine", Files.readString(backup));
		assertEquals("new", Files.readString(target));
		assertFalse(Files.exists(old));
		assertFalse(Files.exists(waiting));
		try (var left = Files.list(mods)) {
			assertEquals(2, left.count(), "the new jar and the backup only");
		}
	}

	/**
	 * Two games from one folder, a release out between their update checks: the first game's swap has put 0.1.5 in the old
	 * jar's place (under its release name, or under a name the player gave the old jar), so this game's 0.2.0 is not added next
	 * to it: Fabric refuses to start with two SkyLyrics jars. Its staged jar goes; the next start updates from 0.1.5. The same on
	 * a locked-down PC.
	 */
	@Test
	void noJarIsAddedNextToTheOneAnotherGamesSwapPutInTheOldOnesPlace() throws Exception {
		byte[] theirs = jarOf("0.1.5+1.21.11");
		int n = 0;
		for (boolean constrained : new boolean[] {false, true}) {
			for (String name : List.of("belis-skylyrics-0.1.5+1.21.11.jar", "SkyLyrics (mine).jar")) {
				Path mods = Files.createDirectories(mods().resolve("case " + n++));
				Path jar = Files.write(mods.resolve(name), theirs);
				Path waiting = Files.write(mods.resolve(NAME + ".1.new"), jarBytes());
				String what = name + (constrained ? ", constrained" : "");
				assertEquals(0, run(mods.resolve(OLD), waiting, mods.resolve(NAME), constrained), what);
				assertEquals(List.of(name), jars(mods), "one SkyLyrics jar: " + what);
				assertArrayEquals(theirs, Files.readAllBytes(jar), what);
				assertEquals(Set.of(name), names(mods), "the staged jar is gone: " + what);
			}
		}
	}

	/** The player removed the old jar and no other SkyLyrics jar is there: the new one is added. Other mods' jars don't count. */
	@Test
	void theNewJarIsAddedWhenThePlayerRemovedTheOldOne() throws Exception {
		Path mods = mods();
		Files.write(mods.resolve("fabric-api-0.141.0.jar"), modJar("{\"id\":\"fabric-api\",\"version\":\"0.141.0\"}"));
		Files.write(mods.resolve("addon.jar"), modJar("{\"id\":\"addon\",\"depends\":{\"skylyrics\":\"*\"}}"));
		Files.writeString(mods.resolve("not a zip.jar"), "x");
		Files.createDirectory(mods.resolve("folder.jar"));
		Path target = mods.resolve(NAME);
		Path waiting = Files.write(mods.resolve(NAME + ".1.new"), jarBytes());
		assertEquals(0, run(mods.resolve(OLD), waiting, target));
		assertArrayEquals(jarBytes(), Files.readAllBytes(target));
		assertFalse(Files.exists(waiting));
		assertEquals(List.of("addon.jar", NAME, "fabric-api-0.141.0.jar", "not a zip.jar"), jars(mods));
	}

	private static void awaitGone(Path file, Process swap) throws InterruptedException {
		long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
		while (Files.exists(file) && swap.isAlive() && System.nanoTime() < end) {
			Thread.sleep(20);
		}
	}

	/**
	 * The swap killed between its two steps (the PC shut down, a power cut): the old version is left working under the new
	 * name, never no jar at all (then the mod isn't loaded to repair it). The next start's swap, run from that name, finishes.
	 * The staged jar is held open, as an antivirus would, so the swap waits between its steps.
	 */
	@Test
	void aSwapKilledBetweenItsStepsLeavesTheOldVersionUnderTheNewName() throws Exception {
		Path mods = mods();
		byte[] oldBytes = jarOf("0.1.0+1.21.11");
		byte[] data = jarBytes();
		Path old = Files.write(mods.resolve(OLD), oldBytes);
		Path target = mods.resolve(NAME);
		Path waiting = Files.write(mods.resolve(NAME + ".1.new"), data);
		Process game = finished();
		try (FileInputStream held = new FileInputStream(waiting.toFile())) {
			Process swap = start(old, waiting, target, game, false);
			try {
				awaitGone(old, swap);
				assertFalse(Files.exists(old), "the swap took the old jar away");
				assertEquals(List.of(NAME), jars(mods), "between the steps the folder has a jar");
				assertArrayEquals(oldBytes, Files.readAllBytes(target), "the old version, under the new name");
			} finally {
				swap.destroyForcibly().waitFor(30, TimeUnit.SECONDS);
			}
			assertEquals(List.of(NAME), jars(mods), "killed there, the old version is left working");
			assertArrayEquals(oldBytes, Files.readAllBytes(target));
		} finally {
			Reference.reachabilityFence(game);
		}
		assertEquals(0, run(target, waiting, target));
		assertArrayEquals(data, Files.readAllBytes(target));
		assertEquals(Set.of(NAME), names(mods), "nothing else is left");
	}

	/**
	 * The old version already has the new name (a swap cut off between its steps): the staged jar is put over it in one step.
	 * While that waits (the staged jar held open, as an antivirus would) the folder has exactly one jar at every moment.
	 */
	@Test
	void aJarAlreadyUnderTheNewNameIsReplacedWithNoMomentWithoutAJar() throws Exception {
		Path mods = mods();
		byte[] data = jarBytes();
		Path target = Files.write(mods.resolve(NAME), jarOf("0.1.0+1.21.11"));
		Path waiting = Files.write(mods.resolve(NAME + ".1.new"), data);
		List<List<String>> bad = new ArrayList<>();
		Process game = finished();
		Process swap;
		try {
			try (FileInputStream held = new FileInputStream(waiting.toFile())) {
				swap = start(target, waiting, target, game, false);
				long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
				while (bad.isEmpty() && System.nanoTime() < end) {
					List<String> now = jars(mods);
					if (now.size() != 1) {
						bad.add(now);
					}
					Thread.sleep(2);
				}
			}
			if (!swap.waitFor(90, TimeUnit.SECONDS)) {
				swap.destroyForcibly();
				throw new AssertionError("the swap did not finish");
			}
		} finally {
			Reference.reachabilityFence(game);
		}
		assertEquals(List.of(), bad, "the folder never has no jar, or two");
		assertArrayEquals(data, Files.readAllBytes(target));
		assertEquals(Set.of(NAME), names(mods), "nothing else is left");
	}

	/** These tests' way of making a locked-down PC: a .NET call is refused, as it is there. */
	@Test
	void constrainedLanguageModeIsReallyForced() throws Exception {
		Process p = new ProcessBuilder(Updater.powershell(), "-NoLogo", "-NoProfile", "-NonInteractive", "-Command",
				CONSTRAINED + "try{[void][IO.File]::Exists('x');exit 3}catch{exit 4}").start();
		assertTrue(p.waitFor(60, TimeUnit.SECONDS));
		assertEquals(4, p.exitValue());
	}

	/** On a locked-down PC (Constrained Language Mode: no .NET calls) the swap still puts the new jar in place. */
	@Test
	void theSwapWorksInConstrainedLanguageMode() throws Exception {
		Path mods = mods();
		Path old = Files.writeString(mods.resolve(OLD), "old");
		Path target = mods.resolve(NAME);
		Path waiting = Files.writeString(mods.resolve(NAME + ".1.new"), "new");
		assertEquals(0, run(old, waiting, target, true));
		assertEquals("new", Files.readString(target));
		assertEquals(Set.of(NAME), names(mods), "only the new jar is left");
	}
}
