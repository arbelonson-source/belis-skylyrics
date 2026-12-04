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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.Authenticator;
import java.net.CookieHandler;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSession;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.beli.skylyrics.config.SkyLyricsConfig.Updates;

/**
 * Pins found by mutating the updater by hand (Q-G30): each test fails when one real mistake is made in the download, check,
 * swap or clean-up of an in-game update, which would leave a player with no SkyLyrics jar, two, or the wrong one.
 */
class UpdaterSweepTest {
	@TempDir
	Path dir;

	/** One answer of {@link Scripted}. */
	record Reply(int status, Map<String, List<String>> headers, byte[] body) {
		static Reply ok(byte[] body) {
			return new Reply(200, Map.of(), body);
		}

		static Reply to(int status, String location) {
			return new Reply(status, Map.of("Location", List.of(location)), new byte[0]);
		}
	}

	interface Answer {
		Reply get(URI uri) throws InterruptedException;
	}

	/** A client whose answers come from a function; every request is kept (a list safe for the threads that may send). */
	static final class Scripted extends HttpClient {
		final List<String> requests = new CopyOnWriteArrayList<>();
		private final Answer answer;

		Scripted(Answer answer) {
			this.answer = answer;
		}

		@Override
		@SuppressWarnings("unchecked")
		public <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> handler) throws InterruptedException {
			requests.add(request.uri().toString());
			Reply r = answer.get(request.uri());
			return (HttpResponse<T>) new HttpResponse<InputStream>() {
				public int statusCode() { return r.status(); }
				public HttpRequest request() { return request; }
				public Optional<HttpResponse<InputStream>> previousResponse() { return Optional.empty(); }
				public HttpHeaders headers() { return HttpHeaders.of(r.headers(), (a, b) -> true); }
				public InputStream body() { return new ByteArrayInputStream(r.body()); }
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

	private static byte[] zipWith(String entry, String text) throws IOException {
		java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
		try (ZipOutputStream out = new ZipOutputStream(bytes)) {
			out.putNextEntry(new ZipEntry(entry));
			out.write(text.getBytes(StandardCharsets.UTF_8));
			out.closeEntry();
		}
		return bytes.toByteArray();
	}

	private static UpdateCheck.Asset asset(byte[] data) throws Exception {
		return new UpdateCheck.Asset(NAME, URL, sha(data));
	}

	// ---- is this newer / is this the jar for my game

	/** The release that is already running is no update: the player is not told a "new" version is out on every start. */
	@Test
	void theReleaseThatIsRunningIsNotAnUpdateButTheNextOneIs() throws Exception {
		byte[] data = jarBytes();
		String body = latest("0.2.0", NAME, data);
		Path old = Files.writeString(dir.resolve(OLD), "old");
		assertNull(Updater.look(Updates.NOTIFY, () -> body, new Scripted(u -> Reply.ok(data)), old, "0.2.0+1.21.11", "1.21.11", null, id -> null));
		Updater.Notice n = Updater.look(Updates.NOTIFY, () -> body, new Scripted(u -> Reply.ok(data)), old, "0.1.0+1.21.11", "1.21.11", null, id -> null);
		assertNotNull(n);
		assertEquals("0.2.0", n.version());
	}

	/** 0.9 is older than 0.9.1, whatever side has more parts. */
	@Test
	void aVersionWithMoreDotPartsIsComparedOnAllOfThem() {
		assertTrue(UpdateCheck.compare("0.9", "0.9.1") < 0);
		assertTrue(UpdateCheck.compare("0.9.1", "0.9") > 0);
		assertTrue(UpdateCheck.compare("1.2.3.4", "1.2.3") > 0);
		assertEquals(0, UpdateCheck.compare("1.0", "1.0.0"));
	}

	/** A player on 1.21.1 never gets the 1.21.11 jar, and a release never hands out another release's jar. */
	@Test
	void theJarIsPickedByTheExactNameForThisVersionAndThisMinecraft() {
		var older = new UpdateCheck.Asset("belis-skylyrics-0.8.0+1.21.11.jar", "https://x/1", null);
		var wanted = new UpdateCheck.Asset("belis-skylyrics-0.9.0+1.21.11.jar", "https://x/2", null);
		var release = new UpdateCheck.Release("0.9.0", List.of(older, wanted));
		assertEquals(wanted, UpdateCheck.pick(release, "1.21.11"));
		assertNull(UpdateCheck.pick(release, "1.21.1"), "1.21.1 is not 1.21.11");
		assertNull(UpdateCheck.pick(new UpdateCheck.Release("0.9.0", List.of(older)), "1.21.11"), "an older release's jar is not this release's");
		assertNull(UpdateCheck.pick(new UpdateCheck.Release("0.9.0", List.of(new UpdateCheck.Asset("x-0.9.0+1.21.11.jar", "https://x/3", null))), "1.21.11"));
	}

	@Test
	void anAssetWithoutADownloadAddressIsNotOffered() {
		var release = UpdateCheck.parse("{\"tag_name\":\"v1.0.0\",\"assets\":[{\"name\":\"a.jar\"},{\"name\":\"b.jar\",\"browser_download_url\":\"https://x/b.jar\"}]}");
		assertNotNull(release);
		assertEquals(List.of("b.jar"), release.assets().stream().map(UpdateCheck.Asset::name).toList());
	}

	// ---- Tell me / Install

	/** "Tell me" never says an update is already in: only Install may look at the folder for a jar that another game put there. */
	@Test
	void tellMeNeverReportsTheUpdateAsDownloadedEvenWhenItsJarIsAlreadyInTheFolder() throws Exception {
		byte[] data = jarBytes();
		Files.write(dir.resolve(NAME), data);
		Updater.Notice n = Updater.look(Updates.NOTIFY, () -> latest("0.2.0", NAME, data), new Scripted(u -> Reply.ok(data)), null, dir,
				"0.1.0+1.21.11", "1.21.11", null, id -> null);
		assertNotNull(n);
		assertFalse(n.downloaded());
	}

	/** An Install that can't swap (the jar is not a plain file in mods) only tells: it doesn't read a remembered refusal as an answer. */
	@Test
	void installWithoutAPlainJarOnlyTellsAndLeavesTheRememberedRefusalAlone() throws Exception {
		byte[] data = jarBytes();
		UpdateCheck.Asset asset = asset(data);
		Path memory = dir.resolve("cache").resolve("update-refused.json");
		Refusal.of(asset, id -> "1", new Needs.Unmet("Fabric API", List.of(">=9.9.9"))).write(memory);
		assertTrue(Files.isRegularFile(memory));
		Updater.Notice n = Updater.look(Updates.INSTALL, () -> latest("0.2.0", NAME, data), new Scripted(u -> Reply.ok(data)), null, dir,
				"0.1.0+1.21.11", "1.21.11", memory, id -> "1");
		assertNotNull(n);
		assertFalse(n.downloaded());
		assertNull(n.needs(), "the player is told to update by hand, not that a refused jar needs something");
		assertTrue(Files.isRegularFile(memory), "the refusal is kept");
	}

	/** A cut-off update keeps the thread's interrupt, so the game closing still stops it. */
	@Test
	void anInterruptedDownloadKeepsTheInterruptAndTellsThePlayer() throws Exception {
		byte[] data = jarBytes();
		Path old = Files.writeString(dir.resolve(OLD), "old");
		Scripted net = new Scripted(u -> {
			throw new InterruptedException("closing");
		});
		try {
			Updater.Notice n = Updater.update(Updates.INSTALL, net, old, new UpdateCheck.Release("0.2.0", List.of(asset(data))), asset(data));
			assertFalse(n.downloaded());
			assertTrue(Thread.currentThread().isInterrupted(), "the interrupt is not swallowed");
		} finally {
			Thread.interrupted();
		}
		assertEquals(List.of(OLD), jars(dir));
	}

	// ---- install: what may be downloaded and what is kept

	/** An asset name that is a path is never installed: it would put a jar outside the mods folder. */
	@Test
	void anAssetNameThatIsAPathIsRefusedWithoutADownload() throws Exception {
		byte[] data = jarBytes();
		Path mods = Files.createDirectories(dir.resolve("mods"));
		Path old = Files.writeString(mods.resolve(OLD), "old");
		String name = "../" + NAME;
		Scripted net = new Scripted(u -> Reply.ok(data));
		assertFalse(Updater.install(net, old, new UpdateCheck.Asset(name, URL, sha(data)), id -> null));
		assertEquals(List.of(), net.requests);
		assertFalse(Files.exists(dir.resolve(NAME)));
		assertEquals(List.of(OLD), jars(mods));
	}

	/** A download redirected away from GitHub's hosts is refused, and nothing changes in the mods folder. */
	@Test
	void aDownloadRedirectedToAnotherSiteIsRefused() throws Exception {
		byte[] data = jarBytes();
		Path old = Files.writeString(dir.resolve(OLD), "old");
		Scripted net = new Scripted(u -> u.getHost().equals("github.com") ? Reply.to(302, "https://evil.example/" + NAME) : Reply.ok(data));
		assertFalse(Updater.install(net, old, asset(data), id -> null));
		assertEquals(List.of(URL), net.requests, "the other site was never asked");
		assertEquals(List.of(OLD), jars(dir));
		try (var left = Files.list(dir)) {
			assertEquals(1, left.count(), "no .part left");
		}
	}

	/** The right bytes under the wrong version (a jar of another release named like this one) are not installed. */
	@Test
	void aJarWhoseVersionIsNotTheOneItsNameSaysIsDiscarded() throws Exception {
		byte[] other = jarOf("0.3.0+1.21.11");
		Path old = Files.writeString(dir.resolve(OLD), "old");
		assertFalse(Updater.install(new Scripted(u -> Reply.ok(other)), old, asset(other), id -> null));
		assertEquals(List.of(OLD), jars(dir));
		assertEquals("old", Files.readString(old));
	}

	/** A half-written jar under the new name (a crash, with the old jar gone) is not taken for the update: the real one is fetched. */
	@Test
	void aBrokenJarUnderTheNewNameWithTheOldOneGoneIsReplacedByTheRealUpdate() throws Exception {
		assumeFalse(windows(), "Windows swaps through a script after the game has quit");
		byte[] data = jarBytes();
		Files.writeString(dir.resolve(NAME), "half a jar");
		Path gone = dir.resolve(OLD);
		Scripted net = new Scripted(u -> Reply.ok(data));
		assertTrue(Updater.install(net, gone, asset(data), id -> null));
		assertEquals(1, net.requests.size(), "it was downloaded, not taken as done");
		assertArrayEquals(data, Files.readAllBytes(dir.resolve(NAME)));
		assertEquals(List.of(NAME), jars(dir));
	}

	/** The player removed the old jar while the game ran: the update still goes in, next to other mods (they are not SkyLyrics). */
	@Test
	void anUpdateIsAddedWhenThePlayerRemovedTheOldJarAndOnlyOtherModsAreThere() throws Exception {
		assumeFalse(windows(), "Windows swaps through a script after the game has quit");
		byte[] data = jarBytes();
		Files.write(dir.resolve("sodium.jar"), zipWith("fabric.mod.json", "{\"id\":\"sodium\",\"version\":\"1\"}"));
		Files.write(dir.resolve("not-a-zip.jar"), new byte[] {1, 2, 3});
		Path gone = dir.resolve(OLD);
		assertTrue(Updater.install(new Scripted(u -> Reply.ok(data)), gone, asset(data), id -> null));
		assertArrayEquals(data, Files.readAllBytes(dir.resolve(NAME)));
	}

	/** Two games: the other one's rename made the new name, so ours goes over it, even with a third SkyLyrics jar in the folder. */
	@Test
	void theNewNameAnotherGameMadeIsReplacedEvenWhenAnotherReleasesJarIsInTheFolder() throws Exception {
		assumeFalse(windows(), "Windows swaps through a script after the game has quit");
		byte[] data = jarBytes();
		Files.writeString(dir.resolve(NAME), "the other game's old jar, taken to the new name");
		Files.write(dir.resolve("belis-skylyrics-0.1.5+1.21.11.jar"), jarOf("0.1.5+1.21.11"));
		Path gone = dir.resolve(OLD);
		assertTrue(Updater.install(new Scripted(u -> Reply.ok(data)), gone, asset(data), id -> null));
		assertArrayEquals(data, Files.readAllBytes(dir.resolve(NAME)));
	}

	/** Exactly 5 redirects are followed, a sixth is not. */
	@Test
	void aDownloadFollowsFiveRedirectsAndNotSix() throws Exception {
		byte[] data = jarBytes();
		for (int redirects : new int[] {5, 6}) {
			Path file = dir.resolve("part" + redirects);
			Scripted net = new Scripted(u -> {
				String p = u.getPath();
				int hop = p.startsWith("/hop") ? Integer.parseInt(p.substring(4)) : 0;
				return hop < redirects ? Reply.to(302, "https://github.com/hop" + (hop + 1)) : Reply.ok(data);
			});
			boolean got = Updater.fetch(net, "https://github.com/hop0", file, Updater.MAX_DOWNLOAD, Updater::allowedRedirect);
			assertEquals(redirects == 5, got, redirects + " redirects");
			assertEquals(6, net.requests.size(), "the first ask and five hops, never more");
		}
		assertTrue(Files.exists(dir.resolve("part5")));
	}

	/** A 404 or a 500 page is no jar, and a rate-limit or error answer is no release even when its body looks like one. */
	@Test
	void anErrorAnswerIsNeverTakenForTheJarOrForTheRelease() throws Exception {
		byte[] data = jarBytes();
		assertFalse(Updater.fetch(new Scripted(u -> new Reply(404, Map.of(), data)), URL, dir.resolve("a.part"), Updater.MAX_DOWNLOAD, Updater::allowedRedirect));
		String release = latest("0.2.0", NAME, data);
		assertNull(Updater.fetchReply(new Scripted(u -> new Reply(403, Map.of(), release.getBytes(StandardCharsets.UTF_8))),
				"https://api.github.com/repos/arbelonson-source/belis-skylyrics/releases/latest", Updater::allowedApiRedirect));
		assertEquals(release, Updater.fetchReply(new Scripted(u -> Reply.ok(release.getBytes(StandardCharsets.UTF_8))),
				"https://api.github.com/repos/arbelonson-source/belis-skylyrics/releases/latest", Updater::allowedApiRedirect));
	}

	/** A file that is no jar, or a jar with no fabric.mod.json, is never "valid" or "already in". */
	@Test
	void aFileWithoutAModJsonIsNeitherValidNorAlreadyIn() throws Exception {
		byte[] noJson = zipWith("readme.txt", "hi");
		Path jar = Files.write(dir.resolve("a.jar"), noJson);
		assertFalse(Updater.valid(jar, sha(noJson), null), "the checksum matches, but it is no mod");
		Path garbage = Files.write(dir.resolve("b.jar"), new byte[] {1, 2, 3});
		assertFalse(Updater.alreadyIn(garbage, new UpdateCheck.Asset(NAME, URL, null)));
		assertFalse(Updater.alreadyIn(jar, new UpdateCheck.Asset(NAME, URL, sha(noJson))));
		byte[] good = jarBytes();
		assertTrue(Updater.alreadyIn(Files.write(dir.resolve("c.jar"), good), asset(good)));
	}

	// ---- clean-up and paths

	/** A link in the folder that looks like a leftover is left alone (only plain old files of ours go). */
	@Test
	void anOldLinkNamedLikeALeftoverIsNotDeleted() throws Exception {
		Path real = Files.createFile(dir.resolve("players-own-file"));
		Path link = dir.resolve("belis-skylyrics-0.1.0.jar.part");
		try {
			Files.createSymbolicLink(link, real);
		} catch (IOException | UnsupportedOperationException e) {
			org.junit.jupiter.api.Assumptions.assumeTrue(false, "no symbolic links here");
		}
		Files.setLastModifiedTime(real, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() - 3 * 24L * 3600 * 1000));
		assertEquals(0, Updater.cleanLeftovers(dir, System.currentTimeMillis()));
		assertTrue(Files.isSymbolicLink(link));
		assertTrue(Files.exists(real));
	}

	/** The swap refuses a path of 250 characters, not 251 (Windows PowerShell 5.1 can't open one of 260 with what the swap adds). */
	@Test
	void theSwapPathLimitHoldsExactlyAtItsEdge() {
		Path base = dir.resolve("m").toAbsolutePath();
		// the old jar's set-aside name adds 14 characters: the longest allowed is 235 characters, with 249 in all
		int oldLen = Path.of(base + "x").toString().length();
		Path target = base.resolve("t.jar");
		Path ok = Path.of(base + "x".repeat(235 - oldLen + 1));
		Path tooLong = Path.of(base + "x".repeat(236 - oldLen + 1));
		assertEquals(235, ok.toAbsolutePath().toString().length());
		assertTrue(Updater.swapPathsSafe(ok, target));
		assertFalse(Updater.swapPathsSafe(tooLong, target));
	}

	// ---- the Windows way: staged jar and script

	/** The Windows swap stages the checked download under its waiting name and touches nothing else until the game has quit. */
	@Test
	void theWindowsWayStagesTheDownloadAndLeavesTheOldJarAlone() throws Exception {
		Path old = Files.writeString(dir.resolve(OLD), "old");
		Path part = Files.writeString(dir.resolve(NAME + ".7.part"), "new");
		Path target = dir.resolve(NAME);
		assertTrue(Updater.installLater(old, part, target));
		Path waiting = dir.resolve(NAME + ".7.new");
		assertEquals("new", Files.readString(waiting));
		assertFalse(Files.exists(part));
		assertEquals("old", Files.readString(old));
		assertFalse(Files.exists(target));
	}

	/** A folder the swap can't carry (a new line in its name) gets no staged jar. */
	@Test
	void theWindowsWayRefusesAPathItCannotCarry() throws Exception {
		Path odd;
		try {
			odd = Files.createDirectories(dir.resolve("a\nb"));
		} catch (java.nio.file.InvalidPathException | IOException e) {
			org.junit.jupiter.api.Assumptions.assumeTrue(false, "this system has no folder name with a new line");
			return;
		}
		Path old = Files.writeString(odd.resolve(OLD), "old");
		Path part = Files.writeString(odd.resolve(NAME + ".7.part"), "new");
		assertFalse(Updater.installLater(old, part, odd.resolve(NAME)));
		assertTrue(Files.exists(part), "nothing was staged");
		assertFalse(Files.exists(odd.resolve(NAME + ".7.new")));
	}

	/** The script cleans up what it staged, keeps trying about as long as an antivirus may hold the files, and clears read-only. */
	@Test
	void theSwapScriptDropsItsStagedJarWhenItGivesUpAndTriesLongEnough() {
		String script = Updater.swapScript();
		assertTrue(script.contains("if(-not $up){SkyDrop $w;exit 0}"), "step one gives up: the staged jar goes, the old one stays");
		assertTrue(script.contains("if(-not $done){SkyDrop $w}"), "step two gives up: the staged jar goes");
		assertTrue(script.contains("$i -lt 20 -and -not $up") && script.contains("Start-Sleep -Seconds 3"), "step one: about a minute");
		assertTrue(script.contains("$i -lt 30 -and -not $done") && script.contains("Start-Sleep -Seconds 1"), "step two: half a minute");
		assertTrue(script.contains("-Name IsReadOnly -Value $false"), "a read-only jar in the way is made writable");
	}

	/** A PowerShell 7 parent's module path would confuse Windows PowerShell 5.1: it is not handed down. */
	@Test
	void theSwapProcessDoesNotHandDownThePowerShellModulePath() {
		ProcessBuilder builder = Updater.swapProcess("powershell.exe", Path.of("o.jar"), Path.of("w.new"), Path.of("t.jar"), 1);
		assertFalse(builder.environment().containsKey("PSModulePath"));
	}

	// ---- what the jar needs, what is remembered, what a manager keeps

	private static JsonObject depends(String json) {
		return JsonParser.parseString(json).getAsJsonObject();
	}

	/** Fabric Loader too old for the new jar is a reason not to install, like Minecraft and Fabric API. */
	@Test
	void aLoaderThatIsTooOldRefusesTheJar() {
		Needs.Unmet unmet = Needs.unmet(depends("{\"fabricloader\":\">=0.99.0\"}"), id -> id.equals("fabricloader") ? "0.16.0" : null);
		assertNotNull(unmet);
		assertEquals("Fabric Loader", unmet.name());
		assertNull(Needs.unmet(depends("{\"fabricloader\":\">=0.15.0\"}"), id -> "0.16.0"));
	}

	/** A requirement list with something that isn't a version in it is not understood, so the jar is not installed. */
	@Test
	void aRequirementListWithANonStringIsNotInstalled() {
		assertNotNull(Needs.unmet(depends("{\"minecraft\":[\"~1.21.11\",{\"x\":1}]}"), id -> "1.21.11"));
		assertNull(Needs.unmet(depends("{\"minecraft\":[\"~1.21.11\",\"~26.1\"]}"), id -> "1.21.11"));
	}

	/** What can't be understood (a requirement, or the running version) is never a yes. */
	@Test
	void aRequirementOrAVersionThatCanNotBeUnderstoodIsNotMet() {
		assertNotNull(Needs.unmet(depends("{\"minecraft\":\">=\"}"), id -> "1.21.11"), "a bare >= is no version");
		assertNotNull(Needs.unmet(depends("{\"minecraft\":[\"~99.0\",\">=\"]}"), id -> "1.21.11"), "a bad entry is not a yes");
		assertNull(Needs.unmet(depends("{\"minecraft\":[\">=\",\"~1.21.11\"]}"), id -> "1.21.11"), "a good entry still counts beside a bad one");
		assertNotNull(Needs.unmet(depends("{\"minecraft\":\"1.21.11\"}"), id -> ""));
		assertNull(Needs.unmet(depends("{\"minecraft\":\"1.21.11\"}"), id -> "1.21.11"));
	}

	@Test
	void aRefusalFileThatIsTooBigOrNamesNothingIsNoMemory() throws Exception {
		byte[] data = jarBytes();
		Path file = dir.resolve("update-refused.json");
		Refusal.of(asset(data), id -> "1", new Needs.Unmet("Fabric API", List.of(">=9.9.9"))).write(file);
		String text = Files.readString(file);
		assertNotNull(Refusal.read(file));
		Files.writeString(file, text + " ".repeat(17 * 1024));
		assertNull(Refusal.read(file), "bigger than 16 KB");
		Files.writeString(file, text.replace("\"name\":\"Fabric API\"", "\"name\":\"\""));
		assertNull(Refusal.read(file), "a refusal with no name to show");
	}

	/** A jar the CurseForge app lists in the game folder is kept even when the mods folder was moved elsewhere (-Dfabric.modsFolder). */
	@Test
	void aJarInAMovedModsFolderIsStillKeptWhenTheGameFolderListsIt() throws Exception {
		Path game = Files.createDirectories(dir.resolve("game"));
		Path jar = Files.writeString(Files.createDirectories(dir.resolve("elsewhere").resolve("mods")).resolve(OLD), "old");
		assertFalse(Updater.launcherKeeps(jar, game));
		Files.writeString(game.resolve("minecraftinstance.json"), "{\"installedAddons\":[{\"fileNameOnDisk\":\"" + OLD + "\"}]}");
		assertTrue(Updater.launcherKeeps(jar, game));
	}

	/** Only a file in the pack's mods folder with our exact name counts, not a longer name ending with it or another folder's file. */
	@Test
	void aPrismPackListingAnotherFileThatEndsWithOurNameKeepsNothing() throws Exception {
		Path instance = Files.createDirectories(dir.resolve("prism"));
		Path game = Files.createDirectories(instance.resolve(".minecraft"));
		Path jar = Files.writeString(Files.createDirectories(game.resolve("mods")).resolve(OLD), "old");
		Files.writeString(instance.resolve("instance.cfg"), "[General]\nManagedPack=true\n");
		Files.createDirectories(instance.resolve("mrpack"));
		Path index = instance.resolve("mrpack").resolve("modrinth.index.json");
		for (String path : new String[] {"mods/other-" + OLD, "resourcepacks/" + OLD, "config/" + OLD}) {
			Files.writeString(index, "{\"files\":[{\"path\":\"" + path + "\"}]}");
			assertFalse(Updater.launcherKeeps(jar, game), path);
		}
		Files.writeString(index, "{\"files\":[{\"path\":\"mods/" + OLD + "\"}]}");
		assertTrue(Updater.launcherKeeps(jar, game));
	}

	/** A packwiz manifest of more than 4 MB is not read (a hostile or broken file can't stall the start). */
	@Test
	void aHugePackwizManifestIsNotRead() throws Exception {
		Path pack = Files.createDirectories(dir.resolve("pack"));
		Path jar = Files.writeString(Files.createDirectories(pack.resolve("mods")).resolve(OLD), "old");
		String list = "{\"cachedFiles\":{\"x\":{\"cachedLocation\":\"mods/" + OLD + "\"}}}";
		Files.writeString(pack.resolve(Updater.PACKWIZ_MANIFEST), list);
		assertTrue(Updater.packwizKeeps(jar));
		Files.writeString(pack.resolve(Updater.PACKWIZ_MANIFEST), list + " ".repeat(4 * 1024 * 1024));
		assertFalse(Updater.packwizKeeps(jar));
	}
}
