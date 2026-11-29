package dev.beli.skylyrics.render;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.sun.management.ThreadMXBean;

import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.lyrics.LrclibClient;
import dev.beli.skylyrics.lyrics.LyricLine;
import dev.beli.skylyrics.lyrics.Lyrics;
import dev.beli.skylyrics.lyrics.LyricsService;
import dev.beli.skylyrics.media.MediaSource;
import dev.beli.skylyrics.media.MediaTracker;
import dev.beli.skylyrics.media.Snapshot;
import dev.beli.skylyrics.media.Track;

/**
 * A made-up song with synced lyrics, paused halfway through its second line, as the music player and the lyrics lookup
 * hand it to the top bar and the Record card: the same reading every frame, so a frame's garbage is all the bar's own.
 */
final class PausedSong implements AutoCloseable {
	static final Lyrics LYRICS = new Lyrics(List.of(new LyricLine(1000, "Neon skyline over the water tonight"),
			new LyricLine(5000, "Every word is written in the stars above"), new LyricLine(9000, "Paper lanterns drifting slowly home"),
			new LyricLine(13000, "Silver rivers singing in the dark"), new LyricLine(17000, "One more chorus")), true, false);
	static final Track TRACK = new Track("Midnight Signal on the Long Way Home", "Aurora Lane", "Night Drive", 201_000, "", "spotify");
	/** Where the song is paused: halfway through the second line. */
	static final long AT_MS = 7000;

	final SkyLyricsConfig cfg = new SkyLyricsConfig();
	final MediaTracker tracker;
	final LyricsService service;
	final NowPlayingHud hud;
	private final Path cache;

	PausedSong() throws Exception {
		set(SkyLyricsConfig.class, null, "instance", cfg);
		tracker = new MediaTracker(new MediaSource() {
			@Override
			public Snapshot poll() {
				return Snapshot.NOTHING;
			}

			@Override
			public void playPause() {
			}

			@Override
			public void next() {
			}

			@Override
			public void previous() {
			}

			@Override
			public String displayName() {
				return "Test player";
			}
		}, () -> false);
		set(MediaTracker.class, tracker, "snapshot", new Snapshot(TRACK, AT_MS - LyricsRenderer.LEAD_MS, false, System.nanoTime()));
		cache = Files.createTempDirectory("skylyrics-paused-song");
		service = new LyricsService(t -> new LrclibClient.Result(null, null, false), cache);
		set(LyricsService.class, service, "current", new LyricsService.Snapshot(TRACK, LYRICS, LyricsService.State.READY));
		hud = new NowPlayingHud(tracker, service, null);
	}

	static void set(Class<?> owner, Object on, String name, Object value) throws Exception {
		Field f = owner.getDeclaredField(name);
		f.setAccessible(true);
		f.set(on, value);
	}

	@Override
	public void close() throws IOException {
		try {
			set(SkyLyricsConfig.class, null, "instance", null);
		} catch (Exception e) {
			throw new IOException(e);
		}
		Files.deleteIfExists(cache);
	}

	interface Frame {
		void run() throws Throwable;
	}

	/** Bytes one frame allocates once the JIT has settled. */
	static long perFrame(String what, Frame frame) throws Throwable {
		for (int i = 0; i < 30_000; i++) {
			frame.run();
		}
		ThreadMXBean mx = (ThreadMXBean) ManagementFactory.getThreadMXBean();
		long id = Thread.currentThread().getId();
		int frames = 5000;
		long before = mx.getThreadAllocatedBytes(id);
		long t0 = System.nanoTime();
		for (int i = 0; i < frames; i++) {
			frame.run();
		}
		long ns = (System.nanoTime() - t0) / frames;
		long used = (mx.getThreadAllocatedBytes(id) - before) / frames;
		System.out.println(what + ": " + used + " bytes a frame, " + ns + " ns");
		return used;
	}
}
