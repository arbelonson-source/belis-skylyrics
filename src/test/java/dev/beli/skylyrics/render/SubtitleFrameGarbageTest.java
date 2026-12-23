package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;

import com.sun.management.ThreadMXBean;
import org.junit.jupiter.api.Test;

/**
 * A Record card in the bottom right keeps clear of the game's subtitles: while the same ones show, their texts aren't
 * measured again every frame, and the box is still what measuring them would give.
 */
class SubtitleFrameGarbageTest {
	/** A subtitle entry as the game keeps it: its text stays while the sound goes on. */
	private record Entry(String text) {}

	private static final Object FONT = new Object(), OTHER_FONT = new Object(), LANG = new Object(), OTHER_LANG = new Object();
	private int measured;

	private final SubtitleReach reach = new SubtitleReach(new SubtitleReach.Read() {
		@Override
		public Object text(Object entry) {
			return ((Entry) entry).text();
		}

		@Override
		public int width(Object font, Object text) {
			measured++;
			return ((String) text).length() * (font == FONT ? 6 : 5);
		}

		@Override
		public int margin(Object font) {
			measured++;
			return 18;
		}
	});

	private float[] box(List<?> shown, Object font, Object lang, long reloads, int w, int h) {
		return reach.box(shown, font, lang, reloads, w, h);
	}

	@Test
	void theSameSubtitlesAreMeasuredOnce() {
		List<Entry> shown = new ArrayList<>(List.of(new Entry("Footsteps"), new Entry("Zombie groans")));
		assertNull(box(List.of(), FONT, LANG, 0, 480, 270), "none show");
		float[] first = box(shown, FONT, LANG, 0, 480, 270);
		assertArrayEquals(TopBarLayout.subtitleBox(480, 270, 2, 13 * 6, 18), first);
		measured = 0;
		for (int i = 0; i < 1000; i++) {
			assertEquals(first, box(shown, FONT, LANG, 0, 480, 270));
		}
		assertEquals(0, measured, "measured again while the same subtitles show");

		// A new sound: measured again, and the box grows
		shown.add(new Entry("Door creaks open slowly"));
		assertArrayEquals(TopBarLayout.subtitleBox(480, 270, 3, 23 * 6, 18), box(shown, FONT, LANG, 0, 480, 270));
		// One goes
		shown.remove(2);
		assertArrayEquals(first, box(shown, FONT, LANG, 0, 480, 270));
		// The same words in a new entry (another sound with the same subtitle): the same box
		shown.set(0, new Entry("Splashing"));
		assertArrayEquals(TopBarLayout.subtitleBox(480, 270, 2, 13 * 6, 18), box(shown, FONT, LANG, 0, 480, 270));
		// Another font, language, font reload or screen size
		assertArrayEquals(TopBarLayout.subtitleBox(480, 270, 2, 13 * 5, 18), box(shown, OTHER_FONT, LANG, 0, 480, 270));
		measured = 0;
		box(shown, OTHER_FONT, OTHER_LANG, 0, 480, 270);
		assertEquals(3, measured, "another language");
		measured = 0;
		box(shown, OTHER_FONT, OTHER_LANG, 1, 480, 270);
		assertEquals(3, measured, "the fonts loaded again");
		assertArrayEquals(TopBarLayout.subtitleBox(320, 180, 2, 13 * 5, 18), box(shown, OTHER_FONT, OTHER_LANG, 1, 320, 180));
		assertNull(box(List.of(), FONT, LANG, 0, 480, 270), "all gone");
	}

	@Test
	void aSteadyFrameBuildsNothing() {
		List<Entry> shown = List.of(new Entry("Footsteps"), new Entry("Zombie groans"), new Entry("Rain"));
		ThreadMXBean mx = (ThreadMXBean) ManagementFactory.getThreadMXBean();
		for (int i = 0; i < 200_000; i++) {
			box(shown, FONT, LANG, 0, 480, 270);
		}
		long id = Thread.currentThread().getId();
		long before = mx.getThreadAllocatedBytes(id);
		for (int i = 0; i < 10_000; i++) {
			box(shown, FONT, LANG, 0, 480, 270);
		}
		long used = mx.getThreadAllocatedBytes(id) - before;
		System.out.println("Subtitle box bytes per 10000 frames: " + used);
		assertTrue(used < 100_000, "allocated " + used + " bytes for 10000 frames");
	}
}
