package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.media.Track;
import dev.beli.skylyrics.SameOnEveryVersion;

/** 300 songs back to back: no collection the service holds (found by reflection, so a new one is checked too) grows with the song count. */
@SameOnEveryVersion
class LyricsLongSessionTest {
	private static int held(LyricsService service) throws Exception {
		int total = 0;
		for (Field f : LyricsService.class.getDeclaredFields()) {
			if (Modifier.isStatic(f.getModifiers())) {
				continue;
			}
			f.setAccessible(true);
			Object v = f.get(service);
			if (v instanceof Collection<?> c) {
				total += c.size();
			} else if (v instanceof Map<?, ?> m) {
				total += m.size();
			}
		}
		return total;
	}

	@Test
	void threeHundredSongsLeaveTheServiceFlat(@TempDir Path dir) throws Exception {
		LyricsService service = new LyricsService(t -> new LrclibClient.Result(
				"[00:01.00]Line one of " + t.title() + "\n[00:05.00]Line two of " + t.title(), null, false), dir, attempt -> 60_000);
		int[] seen = new int[3];
		int at = 0;
		try {
			for (int i = 1; i <= 300; i++) {
				service.load(new Track("Song " + i, "Artist " + (i % 40), "Album " + i, 200_000, "", "spotify"));
				long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
				while (service.lyrics().isEmpty() && System.nanoTime() < end) {
					Thread.sleep(1);
				}
				assertEquals(2, service.lyrics().lines().size(), "song " + i + " got its lines");
				assertTrue(service.lyrics().lines().getFirst().text().contains("Song " + i), "and they are its own");
				if (i == 50 || i == 150 || i == 300) {
					seen[at++] = held(service);
				}
			}
		} finally {
			service.shutdown();
		}
		for (int s : seen) {
			assertTrue(s <= 8, "the service holds " + s + " entries: " + java.util.Arrays.toString(seen));
		}
		assertTrue(seen[2] <= seen[0] + 1, "the service keeps growing: " + java.util.Arrays.toString(seen));
	}
}
