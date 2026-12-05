package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.mojang.blaze3d.platform.NativeImage;

import dev.beli.skylyrics.BadServer;
import dev.beli.skylyrics.BadServer.Mode;
import net.minecraft.resources.Identifier;

/**
 * A cover server that hangs, answers junk or hangs up half way through the picture must never make the render thread
 * wait: the frame's calls (get, which starts the download, and upload, which puts finished covers on the GPU) answer at
 * once with "not ready" (the no-cover tile), the cover then ends as a plain failure (retried later, never an error dump),
 * and the next cover still loads.
 */
class BadNetworkCoverTest {
	@TempDir
	Path dir;

	private BadServer server;
	private CoverCache cache;

	@BeforeEach
	void start() throws Exception {
		server = new BadServer();
		cache = new CoverCache(dir);
		cache.toImage = image -> BlankImages.blank(); // no native memory in unit tests
		cache.textures = new CoverCache.Textures() {
			@Override
			public void register(Identifier id, NativeImage image) {
			}

			@Override
			public void release(Identifier id) {
			}
		};
	}

	@AfterEach
	void stop() {
		cache.close();
		server.close();
	}

	private static byte[] png() throws Exception {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "png", out);
		return out.toByteArray();
	}

	private Object coverOf(String url) throws Exception {
		Field f = cache.getClass().getDeclaredField("covers");
		f.setAccessible(true);
		return ((Map<?, ?>) f.get(cache)).get(url);
	}

	private static long failedAt(Object cover) throws Exception {
		Field f = cover.getClass().getDeclaredField("failedAt");
		f.setAccessible(true);
		return f.getLong(cover);
	}

	@ParameterizedTest
	@EnumSource(value = Mode.class, names = {"HANG", "JUNK", "JUNK_BODY", "HALF_BODY"})
	void aBadCoverServerNeverHoldsTheFrameAndTheNextCoverStillLoads(Mode mode) throws Exception {
		server.mode(mode);
		String url = server.url("/cover/a.png");
		assertNull(cache.get(url), "a cover not loaded yet is the no-cover tile");
		assertTrue(server.awaitRequests(1, 20_000), "the download reached the server");

		// Render frames while the download is stuck or failing: each is get() for every cover on screen and one upload()
		double worst = BadServer.slowestMs(20_000, () -> {
			assertNull(cache.get(url));
			cache.upload();
		});
		assertTrue(worst < BadServer.CALL_BOUND_MS, "a frame's cover call took " + worst + " ms with the server " + mode);
		if (mode == Mode.HANG) {
			server.release(); // the real client's timeout
		}
		// It ends as a plain failure: marked failed (tried again later), no cover, no exception out of the frame
		Object cover = coverOf(url);
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
		while (failedAt(cover) == 0 && System.nanoTime() < until) {
			assertNull(cache.get(url));
			LockSupport.parkNanos(2_000_000);
		}
		assertTrue(failedAt(cover) != 0, "the failed download was never marked failed");
		assertTrue(BadServer.slowestMs(5_000, () -> {
			assertNull(cache.get(url));
			cache.upload();
		}) < BadServer.CALL_BOUND_MS);

		// The network is back: another cover loads and shows
		server.mode(Mode.GOOD);
		server.good(png(), "image/png");
		String next = server.url("/cover/b.png");
		until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
		while (cache.get(next) == null && System.nanoTime() < until) {
			cache.upload();
			LockSupport.parkNanos(2_000_000);
		}
		assertNotNull(cache.get(next), "the next cover never loaded");
	}
}
