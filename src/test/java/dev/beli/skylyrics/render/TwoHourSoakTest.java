package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntToLongFunction;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mojang.blaze3d.platform.NativeImage;

import dev.beli.skylyrics.SkyLyricsClient;
import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.lyrics.LrclibClient;
import dev.beli.skylyrics.lyrics.LyricsService;
import dev.beli.skylyrics.lyrics.LyricsSource;
import dev.beli.skylyrics.media.HeardLibrary;
import dev.beli.skylyrics.media.MediaSource;
import dev.beli.skylyrics.media.MediaTracker;
import dev.beli.skylyrics.media.Snapshot;
import dev.beli.skylyrics.media.Track;
import net.minecraft.resources.Identifier;

/**
 * A two-hour listening session at the real poll rate (14,400 polls of 500 ms, no waiting: the player is scripted): a new
 * song every 3 minutes (40 slots over 31 different songs, so nine come back), three players taking turns, pauses, seeks,
 * empty reads, a few outages, covers arriving late, lyrics found / not found / failing, a timing set on every song. After
 * the first hour and again at the end every collection the parts hold (found by reflection, so a new one is checked too),
 * every executor's live jobs, the files on disk and the threads must be bounded by the number of different songs (the
 * threads: the same at both marks), however many polls and plays it took. The polls don't wait for real time, so the cover
 * threads and the Recently heard writer may have had none to work in by a mark (a busy runner): each mark waits for them first.
 */
class TwoHourSoakTest {
	private static final int POLL_MS = 500;
	private static final int SLOT_POLLS = 360; // 3 minutes
	private static final int SLOTS = 40;
	private static final int POLLS = SLOTS * SLOT_POLLS; // 2 hours
	private static final String[] PLAYERS = {"spotify", "firefox", "mpv"};

	/** A player that says what the test tells it to, and lets the test know when a poll has been taken in. */
	private static final class Scripted implements MediaSource {
		private volatile Snapshot reading = Snapshot.NOTHING;
		private volatile Throwable failure;
		private volatile String name = "Scripted";
		final Semaphore control = new Semaphore(0);

		@Override
		public Snapshot poll() {
			return reading;
		}

		@Override
		public Throwable failing() {
			return failure;
		}

		@Override
		public void playPause() {
			control.release(); // runs on the tracker's thread after the poll before it: that poll is done
		}

		@Override
		public void next() {
		}

		@Override
		public void previous() {
		}

		@Override
		public String displayName() {
			return name;
		}
	}

	/** Which song plays in a slot: 31 different ones over 40 slots. */
	private static int songAt(int slot) {
		return slot * 7 % 31;
	}

	private static Track song(int id, boolean withCover) {
		return new Track("Song " + id, "Artist " + (id % 9), "Album " + id, 180_000,
				withCover ? "https://example.test/cover/" + id : "", PLAYERS[id % 3], "");
	}

	@SuppressWarnings("unchecked")
	private static <T> T field(Object o, String name) throws Exception {
		Field f = o.getClass().getDeclaredField(name);
		f.setAccessible(true);
		return (T) f.get(o);
	}

	/** Every entry in every collection and map the object holds, and every executor queue; the fields by name, for the message. */
	private static int held(Object o, StringBuilder what) throws Exception {
		int total = 0;
		for (Field f : o.getClass().getDeclaredFields()) {
			if (Modifier.isStatic(f.getModifiers())) {
				continue;
			}
			f.setAccessible(true);
			Object v = f.get(o);
			int n = v instanceof Collection<?> c ? c.size() : v instanceof Map<?, ?> m ? m.size() : v instanceof ThreadPoolExecutor e ? live(e) : 0;
			if (n > 0) {
				what.append(' ').append(o.getClass().getSimpleName()).append('.').append(f.getName()).append('=').append(n);
			}
			total += n;
		}
		return total;
	}

	/**
	 * The jobs an executor still means to run. A retry cancelled when the next song came stays in the queue until its delay
	 * (at most 60 s) is over, so cancelled ones are not counted: the delay, not the session, bounds them.
	 */
	private static int live(ThreadPoolExecutor e) {
		int n = 0;
		for (Runnable r : e.getQueue()) {
			if (!(r instanceof java.util.concurrent.Future<?> f) || !f.isCancelled()) {
				n++;
			}
		}
		return n;
	}

	private static Set<Thread> skyThreads() {
		Set<Thread> out = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
		for (Thread t : Thread.getAllStackTraces().keySet()) {
			if (t.getName().startsWith("SkyLyrics") && t.isAlive()) {
				out.add(t);
			}
		}
		return out;
	}

	/**
	 * Lets the background work catch up, as it would have long ago in a session that took real hours: every cover asked for
	 * is loaded and handed over to the next frames, and the Recently heard list is saved. What is still held after that is
	 * kept, not merely late.
	 */
	private static void settle(CoverCache covers, AtomicInteger loaded, HeardLibrary heard) throws Exception {
		Map<?, ?> asked = field(covers, "covers");
		Collection<?> waiting = field(covers, "waiting"), ready = field(covers, "ready");
		Collection<Thread> loaders = field(covers, "threads");
		long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
		// a loader parked again has also handed over the cover it just made
		while (!waiting.isEmpty() || loaded.get() < asked.size() || !loaders.stream().allMatch(t -> t.getState() == Thread.State.WAITING)) {
			assertTrue(System.nanoTime() < end, "covers still loading after a minute: " + loaded.get() + " of " + asked.size() + " done, " + waiting.size() + " waiting");
			Thread.sleep(1);
		}
		while (!ready.isEmpty()) {
			assertTrue(System.nanoTime() < end, "covers the frames never took: " + ready.size());
			covers.upload();
		}
		assertTrue(heard.flush(60_000), "Recently heard was still being saved after a minute");
	}

	@Test
	void twoHoursOfListeningLeaveEveryCollectionQueueFileAndThreadFlat(@TempDir Path dir) throws Exception {
		Set<Thread> before = skyThreads();
		Scripted player = new Scripted();
		MediaTracker tracker = new MediaTracker(player, () -> false);
		var make = LyricsService.class.getDeclaredConstructor(LyricsSource.class, Path.class, IntToLongFunction.class);
		make.setAccessible(true);
		// found for one song in three, "not found" for the next, a failing site for the last (asked again 5 s later)
		LyricsSource site = t -> {
			int id = Integer.parseInt(t.title().substring(5));
			if (id % 3 == 2) {
				throw new IOException("the site is down");
			}
			return id % 3 == 0
					? new LrclibClient.Result("[00:01.00]Line one of " + t.title() + "\n[00:05.00]Line two of " + t.title(), null, false)
					: LrclibClient.Result.NOT_FOUND;
		};
		LyricsService lyrics = make.newInstance(site, dir.resolve("lyrics"), (IntToLongFunction) attempt -> 5_000L);
		HeardLibrary heard = new HeardLibrary(dir.resolve("heard.json"), () -> true, HeardLibrary.NO_OPENER);
		AtomicInteger live = new AtomicInteger();
		CoverCache covers = new CoverCache(dir.resolve("covers"), url -> new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB));
		AtomicInteger loaded = new AtomicInteger();
		covers.toImage = image -> {
			loaded.incrementAndGet();
			return null; // no GPU libraries in a unit test
		};
		covers.textures = new CoverCache.Textures() {
			@Override
			public void register(Identifier id, NativeImage image) {
				live.incrementAndGet();
			}

			@Override
			public void release(Identifier id) {
				live.decrementAndGet();
			}
		};
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		Set<Integer> distinct = new HashSet<>();
		SkyLyricsClient.listen(tracker, t -> {
			covers.get(t.artUrl());
			covers.upload();
		}, t -> heard.record(t, tracker.sourceName()), t -> {
			lyrics.load(t);
			cfg.setSongOffset(t, 100 + t.title().length());
		}, () -> { });
		int[] different = new int[2], collections = new int[2], threadCount = new int[2], lyricsFiles = new int[2];
		StringBuilder[] where = {new StringBuilder(), new StringBuilder()};
		try {
			long nanos = System.nanoTime();
			for (int poll = 0; poll < POLLS; poll++) {
				int slot = poll / SLOT_POLLS, at = poll % SLOT_POLLS;
				int id = songAt(slot);
				distinct.add(id);
				player.name = PLAYERS[id % 3]; // a switch of player every slot
				// a cover arriving a few seconds late on every fourth slot; an outage on every seventh; an empty read now and then
				Track t = song(id, slot % 4 != 0 || at >= 6);
				boolean paused = at >= 100 && at < 140;
				long position = (paused ? 100 : at) * POLL_MS + (at >= 200 ? 40_000 : 0); // a seek forward at 200
				player.failure = slot % 7 == 3 && at >= 20 && at < 30 ? new IOException("player not answering") : null;
				player.reading = at == 50 || at == 51 ? Snapshot.NOTHING : new Snapshot(t, position, !paused, nanos + (long) poll * POLL_MS * 1_000_000L);
				tracker.refresh();
				tracker.playPause();
				assertTrue(player.control.tryAcquire(30, TimeUnit.SECONDS), "poll " + poll + " was never taken in");
				if (poll == POLLS / 2 - 1 || poll == POLLS - 1) {
					int k = poll == POLLS - 1 ? 1 : 0;
					settle(covers, loaded, heard);
					StringBuilder w = where[k];
					different[k] = distinct.size();
					collections[k] = held(tracker, w) + held(lyrics, w) + held(heard, w) + held(covers, w) + held(cfg, w);
					Set<Thread> mine = skyThreads();
					mine.removeAll(before);
					threadCount[k] = mine.size();
					String[] files = dir.resolve("lyrics").toFile().list();
					lyricsFiles[k] = files == null ? 0 : files.length;
				}
			}
		} finally {
			tracker.shutdown();
			lyrics.shutdown();
			heard.flush();
			covers.close();
			for (Object th : (Collection<?>) field(covers, "threads")) {
				((Thread) th).join(5_000);
			}
		}
		assertEquals(31, distinct.size(), "the script plays 31 different songs");
		String msg = " after 1 hour:" + where[0] + " | after 2 hours:" + where[1];
		// per different song: Recently heard (list and its file baseline), the cover cache and the timing; plus the 4 cover
		// threads, covers just loaded and not yet on the GPU, and the lookup still queued
		assertTrue(collections[0] <= 4 * different[0] + 4 + 6 && collections[1] <= 4 * different[1] + 4 + 6, "the parts hold " + collections[0] + " then " + collections[1] + " entries," + msg);
		assertEquals(31, heard.size(), "a song played again is the same entry in Recently heard, not another," + msg);
		assertTrue(cfg.songOffsets.size() <= 31, "one timing per song, not per play: " + cfg.songOffsets.size());
		assertEquals(threadCount[0], threadCount[1], "the mod's threads grew: " + threadCount[0] + " then " + threadCount[1]);
		assertTrue(threadCount[1] <= 4 + 3, "more threads than the tracker, lyrics, heard writer and 4 cover loaders: " + threadCount[1]);
		assertTrue(lyricsFiles[1] <= 31, "saved lyrics files: " + lyricsFiles[1]);
		assertTrue(live.get() <= 31, "covers on the GPU: " + live.get());
		long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		Set<Thread> left;
		while (!(left = skyThreads()).isEmpty() && !before.containsAll(left) && System.nanoTime() < end) {
			Thread.onSpinWait();
		}
		left.removeAll(before);
		left.removeIf(th -> th.getName().equals("SkyLyrics heard")); // the one idle writer, kept until the game's process ends
		assertTrue(left.isEmpty(), "the mod's threads still running after it is closed: " + left);
	}
}
