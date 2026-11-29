package dev.beli.skylyrics.update;

import static dev.beli.skylyrics.update.UpdaterSwapStepsTest.NAME;
import static dev.beli.skylyrics.update.UpdaterSwapStepsTest.OLD;
import static dev.beli.skylyrics.update.UpdaterSwapStepsTest.URL;
import static dev.beli.skylyrics.update.UpdaterSwapStepsTest.jarBytes;
import static dev.beli.skylyrics.update.UpdaterSwapStepsTest.jarOf;
import static dev.beli.skylyrics.update.UpdaterSwapStepsTest.jars;
import static dev.beli.skylyrics.update.UpdaterSwapStepsTest.latest;
import static dev.beli.skylyrics.update.UpdaterSwapStepsTest.sha;
import static dev.beli.skylyrics.update.UpdaterSwapStepsTest.windows;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.Authenticator;
import java.net.CookieHandler;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSession;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.config.SkyLyricsConfig.Updates;
import dev.beli.skylyrics.util.SafeFile;

/**
 * Two games started within seconds of each other from one game folder, both on the old version, both updating: each one is
 * told what really happened (the update is in, restart), and the folder never holds two SkyLyrics jars, or none.
 */
class UpdaterTwoGamesTest {
	@TempDir
	Path dir;

	private final ExecutorService games = Executors.newCachedThreadPool();

	@AfterEach
	void stop() {
		games.shutdownNow();
	}

	/** A network that answers every request with the same 200 body, but only once {@code before} has run. */
	static final class GateNet extends HttpClient {
		final byte[] body;
		final Runnable before;
		final List<String> requests = Collections.synchronizedList(new ArrayList<>());

		GateNet(byte[] body, Runnable before) {
			this.body = body;
			this.before = before;
		}

		@Override
		@SuppressWarnings("unchecked")
		public <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> handler) {
			requests.add(request.uri().toString());
			before.run();
			return (HttpResponse<T>) new HttpResponse<InputStream>() {
				public int statusCode() { return 200; }
				public HttpRequest request() { return request; }
				public Optional<HttpResponse<InputStream>> previousResponse() { return Optional.empty(); }
				public HttpHeaders headers() { return HttpHeaders.of(Map.of(), (a, b) -> true); }
				public InputStream body() { return new ByteArrayInputStream(body); }
				public Optional<SSLSession> sslSession() { return Optional.empty(); }
				public URI uri() { return request.uri(); }
				public Version version() { return Version.HTTP_1_1; }
			};
		}

		@Override public Optional<CookieHandler> cookieHandler() { return Optional.empty(); }
		@Override public Optional<Duration> connectTimeout() { return Optional.empty(); }
		@Override public Redirect followRedirects() { return Redirect.NEVER; }
		@Override public Optional<ProxySelector> proxy() { return Optional.empty(); }
		@Override public SSLContext sslContext() { throw new UnsupportedOperationException(); }
		@Override public SSLParameters sslParameters() { return new SSLParameters(); }
		@Override public Optional<Authenticator> authenticator() { return Optional.empty(); }
		@Override public Version version() { return Version.HTTP_1_1; }
		@Override public Optional<Executor> executor() { return Optional.empty(); }

		@Override
		public <T> CompletableFuture<HttpResponse<T>> sendAsync(HttpRequest request, HttpResponse.BodyHandler<T> handler) {
			throw new UnsupportedOperationException();
		}

		@Override
		public <T> CompletableFuture<HttpResponse<T>> sendAsync(HttpRequest request, HttpResponse.BodyHandler<T> handler,
				HttpResponse.PushPromiseHandler<T> push) {
			throw new UnsupportedOperationException();
		}
	}

	private static void await(CountDownLatch latch) {
		try {
			latch.await(20, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private <T> Future<T> game(Callable<T> work) {
		return games.submit(work);
	}

	private static Updater.Notice update(HttpClient net, Path old, UpdateCheck.Asset asset) {
		return Updater.update(Updates.INSTALL, net, old, new UpdateCheck.Release("0.2.0", List.of(asset)), asset, null, id -> null);
	}

	/**
	 * Both download at once; the second's download ends after the first game has put the new jar in place. Both games are
	 * running the old version and get the new one at their next start, so both are told to restart, not to fetch it from
	 * GitHub.
	 */
	@Test
	void theGameWhoseDownloadEndsLastIsToldTheUpdateIsInToo() throws Exception {
		assumeFalse(windows(), "Windows swaps through a script after the game has quit");
		byte[] data = jarBytes();
		Path old = Files.writeString(dir.resolve(OLD), "old");
		boolean posix = dir.getFileSystem().supportedFileAttributeViews().contains("posix");
		if (posix) {
			Files.setPosixFilePermissions(old, java.nio.file.attribute.PosixFilePermissions.fromString("rw-r--r--"));
		}
		var asset = new UpdateCheck.Asset(NAME, URL, sha(data));
		CountDownLatch secondDownloading = new CountDownLatch(1);
		CountDownLatch firstDone = new CountDownLatch(1);
		GateNet slow = new GateNet(data, () -> {
			secondDownloading.countDown();
			await(firstDone);
		});
		Future<Updater.Notice> second = game(() -> update(slow, old, asset));
		assertTrue(secondDownloading.await(20, TimeUnit.SECONDS));
		Updater.Notice first;
		try {
			first = update(new GateNet(data, () -> { }), old, asset);
		} finally {
			firstDone.countDown();
		}
		Updater.Notice late = second.get(30, TimeUnit.SECONDS);
		assertTrue(first.downloaded(), "the first game installed it");
		assertTrue(late.downloaded(), "the update is in for the second game too: it should say restart, not GitHub");
		assertEquals(List.of(NAME), jars(dir));
		assertArrayEquals(data, Files.readAllBytes(dir.resolve(NAME)));
		if (posix) {
			// The second game's old jar was gone when it swapped: its jar keeps the permissions of the one it replaced, not 0600
			assertEquals("rw-r--r--", java.nio.file.attribute.PosixFilePermissions.toString(Files.getPosixFilePermissions(dir.resolve(NAME))));
		}
	}

	/** The second game's check comes after the first game's swap: the update is already in, nothing is downloaded again. */
	@Test
	void theGameThatLooksAfterTheOtherInstalledIsToldTheUpdateIsInWithoutDownloadingIt() throws Exception {
		assumeFalse(windows(), "Windows swaps through a script after the game has quit");
		byte[] data = jarBytes();
		Path old = Files.writeString(dir.resolve(OLD), "old");
		var asset = new UpdateCheck.Asset(NAME, URL, sha(data));
		assertTrue(update(new GateNet(data, () -> { }), old, asset).downloaded());
		GateNet net = new GateNet(data, () -> { });
		Updater.Notice second = update(net, old, asset); // it was started from the old jar, which is gone now
		assertTrue(second.downloaded(), "the update is in: it should say restart, not GitHub");
		assertEquals(List.of(), net.requests, "nothing downloaded again");
		assertEquals(List.of(NAME), jars(dir));
	}

	/**
	 * The second game was started from the old jar, which the first game's update has replaced by the time the second game
	 * looks for it: it has no jar of its own in the mods folder any more, but the release's jar is there, so Install says
	 * the update is in, and downloads nothing.
	 */
	@Test
	void theGameThatNoLongerFindsItsOwnJarIsToldTheUpdateIsIn() throws Exception {
		byte[] data = jarBytes();
		String latest = "{\"tag_name\":\"v0.2.0\",\"assets\":[{\"name\":\"" + NAME + "\",\"browser_download_url\":\"" + URL
				+ "\",\"digest\":\"sha256:" + sha(data) + "\"}]}";
		Files.write(dir.resolve(NAME), data); // the first game's update
		GateNet net = new GateNet(data, () -> { });
		Updater.Notice n = Updater.look(Updates.INSTALL, () -> latest, net, null, dir, "0.1.0+1.21.11", "1.21.11", null, id -> null);
		assertEquals("0.2.0", n.version());
		assertTrue(n.downloaded(), "the update is in: it should say restart, not GitHub");
		assertEquals(List.of(), net.requests, "nothing downloaded");
		// Only the release's own jar counts: a file of that name with other bytes is not the update
		Files.writeString(dir.resolve(NAME), "half a jar");
		assertFalse(Updater.look(Updates.INSTALL, () -> latest, net, null, dir, "0.1.0+1.21.11", "1.21.11", null, id -> null).downloaded());
		assertEquals(List.of(), net.requests, "without its own jar Install still downloads nothing");
	}

	/**
	 * Both swap at the same moment, one game held up just before each step of its swap until the other has finished its
	 * whole install: at no moment does the folder hold two jars or none, and both games are told the update is in.
	 */
	@Test
	void twoGamesSwappingAtTheSameMomentNeverLeaveTwoJarsOrNone() throws Exception {
		assumeFalse(windows(), "Windows swaps through a script after the game has quit");
		byte[] data = jarBytes();
		var asset = new UpdateCheck.Asset(NAME, URL, sha(data));
		for (int heldAt = 1; heldAt <= 2; heldAt++) {
			Path mods = Files.createDirectory(dir.resolve("mods" + heldAt));
			Path old = Files.writeString(mods.resolve(OLD), "old");
			List<String> bad = Collections.synchronizedList(new ArrayList<>());
			CountDownLatch held = new CountDownLatch(1);
			CountDownLatch otherDone = new CountDownLatch(1);
			int[] moves = {0};
			int at = heldAt;
			SafeFile.Mover heldMover = (from, to, options) -> {
				if (++moves[0] == at) {
					held.countDown();
					await(otherDone);
				}
				Files.move(from, to, options);
				if (jars(mods).size() != 1) {
					bad.add("held game " + from.getFileName() + " -> " + to.getFileName() + " leaves " + jars(mods));
				}
			};
			SafeFile.Mover otherMover = (from, to, options) -> {
				Files.move(from, to, options);
				if (jars(mods).size() != 1) {
					bad.add("other game " + from.getFileName() + " -> " + to.getFileName() + " leaves " + jars(mods));
				}
			};
			Future<Boolean> heldGame = game(() -> Updater.install(new GateNet(data, () -> { }), old, asset, id -> null, heldMover));
			if (!held.await(20, TimeUnit.SECONDS)) {
				heldGame.get(1, TimeUnit.SECONDS); // its error, if it failed before the swap
			}
			boolean other;
			try {
				other = Updater.install(new GateNet(data, () -> { }), old, asset, id -> null, otherMover);
			} finally {
				otherDone.countDown();
			}
			boolean heldResult = heldGame.get(30, TimeUnit.SECONDS);
			assertEquals(List.of(), bad, "held before its move " + heldAt);
			assertTrue(other, "held before its move " + heldAt + ": the other game installed it");
			assertTrue(heldResult, "held before its move " + heldAt + ": the update is in for the held game too");
			assertEquals(List.of(NAME), jars(mods), "held before its move " + heldAt);
			assertArrayEquals(data, Files.readAllBytes(mods.resolve(NAME)));
		}
	}

	private static final String OTHER = "belis-skylyrics-0.1.5+1.21.11.jar";

	/** The files left in the folder that aren't jars (a download left behind). */
	private static List<String> others(Path mods) throws java.io.IOException {
		try (var files = Files.list(mods)) {
			return files.map(f -> f.getFileName().toString()).filter(n -> !n.endsWith(".jar")).sorted().toList();
		}
	}

	/**
	 * A release came out between the two games' update checks: the first game installs 0.1.5, the second 0.2.0. The first
	 * one's swap takes the old jar to the 0.1.5 name while the second one is downloading (half way, the old version under the
	 * 0.1.5 name, or done). The second one must not then make the 0.2.0 name from nothing: with 0.1.5 next to it Fabric
	 * refuses to start. It leaves the first game's jar alone.
	 */
	@Test
	void twoGamesInstallingTwoDifferentReleasesNeverLeaveTwoJars() throws Exception {
		assumeFalse(windows(), "Windows swaps through a script after the game has quit");
		byte[] data = jarBytes();
		byte[] oldBytes = jarOf("0.1.0+1.21.11");
		byte[] otherBytes = jarOf("0.1.5+1.21.11");
		for (boolean otherDone : new boolean[] {false, true}) {
			Path mods = Files.createDirectory(dir.resolve("mods-" + otherDone));
			Path old = Files.write(mods.resolve(OLD), oldBytes);
			int[] moves = {0};
			SafeFile.Mover mover = (from, to, options) -> {
				if (++moves[0] == 1) {
					// The first game's swap to 0.1.5 lands just before ours starts
					Files.move(old, mods.resolve(OTHER), StandardCopyOption.ATOMIC_MOVE);
					if (otherDone) {
						Path theirs = Files.write(mods.resolve(OTHER + ".theirs.part"), otherBytes);
						Files.move(theirs, mods.resolve(OTHER), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
					}
				}
				Files.move(from, to, options);
			};
			boolean installed;
			try {
				installed = Updater.install(new GateNet(data, () -> { }), old, new UpdateCheck.Asset(NAME, URL, sha(data)), id -> null, mover);
			} catch (java.io.IOException e) {
				installed = false;
			}
			assertEquals(List.of(OTHER), jars(mods), "Fabric refuses two SkyLyrics jars (the other game finished: " + otherDone + ")");
			assertFalse(installed, "not said to be in");
			assertArrayEquals(otherDone ? otherBytes : oldBytes, Files.readAllBytes(mods.resolve(OTHER)), "the first game's jar is left as it was");
			assertEquals(List.of(), others(mods), "no download left behind");
		}
	}

	/**
	 * The same, the first game's whole swap landing while the second one downloads: the second game is told 0.2.0 is out (get
	 * it from GitHub), nothing is remembered as refused, and the next start, running 0.1.5, installs 0.2.0 as usual.
	 */
	@Test
	void theGameWhoseOldJarAnotherReleaseTookIsToldTheNewOneIsOutAndGetsItAtTheNextStart() throws Exception {
		assumeFalse(windows(), "Windows swaps through a script after the game has quit");
		Path mods = Files.createDirectory(dir.resolve("mods"));
		Path old = Files.write(mods.resolve(OLD), jarOf("0.1.0+1.21.11"));
		Path memory = dir.resolve(".cache").resolve("update-refused.json");
		byte[] data = jarBytes();
		byte[] otherBytes = jarOf("0.1.5+1.21.11");
		GateNet otherGameSwapsMeanwhile = new GateNet(data, () -> {
			try {
				Files.move(old, mods.resolve(OTHER), StandardCopyOption.ATOMIC_MOVE);
				Files.move(Files.write(mods.resolve(OTHER + ".theirs.part"), otherBytes), mods.resolve(OTHER),
						StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (java.io.IOException e) {
				throw new java.io.UncheckedIOException(e);
			}
		});
		Updater.Notice n = Updater.look(Updates.INSTALL, () -> latest("0.2.0", NAME, data), otherGameSwapsMeanwhile, old, mods,
				"0.1.0+1.21.11", "1.21.11", memory, id -> null);
		assertEquals("0.2.0", n.version());
		assertFalse(n.downloaded(), "0.2.0 isn't in: get it from GitHub");
		assertNull(n.unmet(), "it needs nothing");
		assertFalse(Files.exists(memory), "not remembered as refused");
		assertEquals(List.of(OTHER), jars(mods));
		assertEquals(List.of(), others(mods), "no download left behind");
		// The next start runs the jar that is there: 0.1.5
		GateNet net = new GateNet(data, () -> { });
		Updater.Notice next = Updater.look(Updates.INSTALL, () -> latest("0.2.0", NAME, data), net, mods.resolve(OTHER), mods,
				"0.1.5+1.21.11", "1.21.11", memory, id -> null);
		assertTrue(next.downloaded(), "0.2.0 goes in at the next start");
		assertEquals(1, net.requests.size());
		assertEquals(List.of(NAME), jars(mods));
		assertArrayEquals(data, Files.readAllBytes(mods.resolve(NAME)));
	}

	/**
	 * The old jar is gone at the swap, and the mods folder can't be read to see whether another SkyLyrics jar took its place:
	 * no jar is added (it could be the second one).
	 */
	@Test
	void aSwapThatCanNotSeeWhatTookTheOldJarsPlaceAddsNoJar() throws Exception {
		assumeFalse(windows(), "Windows swaps through a script after the game has quit");
		assumeTrue(dir.getFileSystem().supportedFileAttributeViews().contains("posix"));
		Path mods = Files.createDirectory(dir.resolve("mods"));
		Path old = Files.write(mods.resolve(OLD), jarOf("0.1.0+1.21.11"));
		byte[] data = jarBytes();
		var unreadable = java.nio.file.attribute.PosixFilePermissions.fromString("-wx------");
		Files.setPosixFilePermissions(mods, unreadable);
		boolean listable;
		try (var files = Files.newDirectoryStream(mods)) {
			listable = true; // run as root: every folder can be read
		} catch (java.nio.file.AccessDeniedException e) {
			listable = false;
		} finally {
			Files.setPosixFilePermissions(mods, java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
		}
		assumeFalse(listable, "a folder that can't be read");
		SafeFile.Mover mover = (from, to, options) -> {
			if (from.equals(old)) {
				Files.delete(old);
				Files.setPosixFilePermissions(mods, unreadable);
			}
			Files.move(from, to, options);
		};
		boolean installed;
		try {
			installed = Updater.install(new GateNet(data, () -> { }), old, new UpdateCheck.Asset(NAME, URL, sha(data)), id -> null, mover);
		} catch (java.io.IOException e) {
			installed = false;
		} finally {
			Files.setPosixFilePermissions(mods, java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
		}
		assertEquals(List.of(), jars(mods), "no jar added");
		assertFalse(installed);
		assertEquals(List.of(), others(mods), "no download left behind");
	}
}
