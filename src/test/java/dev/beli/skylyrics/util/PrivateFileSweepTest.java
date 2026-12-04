package dev.beli.skylyrics.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.UserPrincipal;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.LogCapture;

/** The sign-in file must end up readable by its owner alone (Linux/macOS), and a lock-out must be said once, plainly. */
class PrivateFileSweepTest {
	@TempDir
	Path dir;

	private Path posixFile(String perms) throws IOException {
		Path f = Files.createFile(dir.resolve("login.json"));
		assumeTrue(Files.getFileAttributeView(f, java.nio.file.attribute.PosixFileAttributeView.class) != null, "POSIX permissions");
		Files.setPosixFilePermissions(f, PosixFilePermissions.fromString(perms));
		return f;
	}

	@Test
	void groupAndOthersAreClosedOut() throws IOException {
		for (String before : new String[] {"rw-r--r--", "rw-rw-rw-", "rwxr-xr-x", "rw-r-----", "rwxrwxrwx", "r--r--r--"}) {
			Path f = posixFile(before);
			assertTrue(PrivateFile.closeToOthers(f), before);
			Set<PosixFilePermission> now = Files.getPosixFilePermissions(f);
			for (PosixFilePermission p : now) {
				assertTrue(p == PosixFilePermission.OWNER_READ || p == PosixFilePermission.OWNER_WRITE, before + " left " + p);
			}
			assertTrue(now.contains(PosixFilePermission.OWNER_READ), before + " owner can still read");
			Files.delete(f);
		}
	}

	@Test
	void anOwnerOnlyFileKeepsOwnerReadAndWrite() throws IOException {
		Path f = posixFile("rw-------");
		assertTrue(PrivateFile.closeToOthers(f));
		assertEquals(PosixFilePermissions.fromString("rw-------"), Files.getPosixFilePermissions(f));
	}

	@Test
	void ownerWriteIsKeptSoTheModCanSaveAgain() throws IOException {
		Path f = posixFile("rw-r--r--");
		PrivateFile.closeToOthers(f);
		assertTrue(Files.getPosixFilePermissions(f).contains(PosixFilePermission.OWNER_WRITE));
		Files.writeString(f, "saved again");
	}

	@Test
	void aFileThatIsNotThereIsNotClaimedClosed() {
		assumeTrue(Files.getFileAttributeView(dir, java.nio.file.attribute.PosixFileAttributeView.class) != null, "POSIX permissions");
		assertFalse(PrivateFile.closeToOthers(dir.resolve("nothing.json")));
	}

	@Test
	void aFileNeedsToBeBothReadableAndWritableToBeUsable() throws IOException {
		Path f = posixFile("rw-------");
		assertTrue(PrivateFile.usable(f));
		assertFalse(PrivateFile.usable(dir.resolve("nothing")));
		Files.setPosixFilePermissions(f, PosixFilePermissions.fromString("r--------"));
		assumeTrue(!Files.isWritable(f), "running as root can write anything");
		assertFalse(PrivateFile.usable(f), "readable but not writable is a lock-out");
		Files.setPosixFilePermissions(f, PosixFilePermissions.fromString("-w-------"));
		assumeTrue(!Files.isReadable(f));
		assertFalse(PrivateFile.usable(f));
	}

	private static AclFileAttributeView view(List<List<AclEntry>> got) {
		return new AclFileAttributeView() {
			public String name() {
				return "acl";
			}

			public List<AclEntry> getAcl() {
				return List.of();
			}

			public void setAcl(List<AclEntry> acl) {
				got.add(acl);
			}

			public UserPrincipal getOwner() {
				return () -> "owner-x";
			}

			public void setOwner(UserPrincipal owner) {
			}
		};
	}

	@Test
	void aLockOutIsLoggedOnceWithTheReason() throws IOException {
		Path file = Files.createFile(dir.resolve("t.json"));
		PrivateFile.warnAgain();
		try (LogCapture log = new LogCapture("skylyrics")) {
			assertFalse(PrivateFile.restrict(file, view(new java.util.ArrayList<>()), f -> false));
			assertFalse(PrivateFile.restrict(file, view(new java.util.ArrayList<>()), f -> false));
			List<String> warnings = log.lines().stream().filter(l -> l.contains("Couldn't limit access to t.json")).toList();
			assertEquals(1, warnings.size(), "once a game: " + log.lines());
			assertTrue(warnings.get(0).contains("lock you out"), warnings.get(0));
			assertFalse(warnings.get(0).contains(dir.toString()), "the file's name, not its folder");
		}
	}

	@Test
	void aNextGameWarnsAgain() throws IOException {
		Path file = Files.createFile(dir.resolve("t.json"));
		AclFileAttributeView failing = new AclFileAttributeView() {
			public String name() {
				return "acl";
			}

			public List<AclEntry> getAcl() {
				return List.of();
			}

			public void setAcl(List<AclEntry> acl) throws IOException {
				throw new FileSystemException("x");
			}

			public UserPrincipal getOwner() {
				return null;
			}

			public void setOwner(UserPrincipal owner) {
			}
		};
		try (LogCapture log = new LogCapture("skylyrics")) {
			PrivateFile.warnAgain();
			PrivateFile.restrict(file, failing, f -> true);
			PrivateFile.warnAgain();
			PrivateFile.restrict(file, failing, f -> true);
			assertEquals(2, log.lines().stream().filter(l -> l.contains("Couldn't limit access")).count());
		}
	}

	@Test
	void theOwnerAndTheSignedInUserBothGetTheFullList() throws IOException {
		Path file = Files.createFile(dir.resolve("t.json"));
		String old = System.getProperty("user.name");
		List<List<AclEntry>> got = new java.util.ArrayList<>();
		try {
			// the file's real owner is whoever runs the test; ask for a different, existing account as "me"
			String other = System.getProperty("os.name").toLowerCase().contains("win") ? "SYSTEM" : "root";
			assumeTrue(!other.equals(old));
			try {
				file.getFileSystem().getUserPrincipalLookupService().lookupPrincipalByName(other);
			} catch (IOException | RuntimeException e) {
				assumeTrue(false, "no such account here");
			}
			System.setProperty("user.name", other);
			PrivateFile.restrict(file, view(got), f -> true);
		} finally {
			System.setProperty("user.name", old);
		}
		assertEquals(1, got.size());
		assertEquals(2, got.get(0).size(), "the file's owner and the signed-in user");
	}
}
