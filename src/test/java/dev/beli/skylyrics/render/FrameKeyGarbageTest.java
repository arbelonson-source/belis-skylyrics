package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.management.ThreadMXBean;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.management.ManagementFactory;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import org.junit.jupiter.api.Test;

/** Cache hits and idle checks that run every frame build nothing on the heap. */
class FrameKeyGarbageTest {
	private static final ThreadMXBean MX = (ThreadMXBean) ManagementFactory.getThreadMXBean();
	private static final Object FONT = new Object(), LANG = new Object();

	private static long bytes(Runnable r) {
		for (int i = 0; i < 200_000; i++) {
			r.run();
		}
		long id = Thread.currentThread().getId();
		long before = MX.getThreadAllocatedBytes(id);
		for (int i = 0; i < 10_000; i++) {
			r.run();
		}
		return MX.getThreadAllocatedBytes(id) - before;
	}

	@Test
	void widthHitAllocatesNothing() {
		WidthCache cache = new WidthCache(8);
		WidthCache.Measure measure = (f, s, t) -> t.length();
		cache.get(FONT, Style.EMPTY, "hello", LANG, measure);
		long used = bytes(() -> cache.get(FONT, Style.EMPTY, "hello", LANG, measure));
		System.out.println("WidthCache hit bytes per 10000: " + used);
		assertTrue(used < 100_000, "allocated " + used + " bytes for 10000 cache hits");
	}

	@Test
	void widthStillChangesWithItsInputs() {
		WidthCache cache = new WidthCache(8);
		WidthCache.Measure measure = (f, s, t) -> t.length();
		assertEquals(5f, cache.get(FONT, Style.EMPTY, "hello", LANG, measure));
		assertEquals(6f, cache.get(FONT, Style.EMPTY, "hello!", LANG, measure));
		assertEquals(5f, cache.get(FONT, Style.EMPTY, "hello", LANG, measure));
		assertEquals(2, cache.size());
		cache.get(FONT, Style.EMPTY.withBold(true), "hello", LANG, measure);
		assertEquals(3, cache.size());
	}

	@Test
	void visualHitAllocatesNothingAndFollowsItsInputs() {
		var a = NowPlayingHud.visual("12:34", Style.EMPTY);
		assertSame(a, NowPlayingHud.visual("12:34", Style.EMPTY));
		assertNotSame(a, NowPlayingHud.visual("12:35", Style.EMPTY));
		assertNotSame(a, NowPlayingHud.visual("12:34", Style.EMPTY.withBold(true)));
		assertSame(a, NowPlayingHud.visual("12:34", Style.EMPTY));
		long used = bytes(() -> NowPlayingHud.visual("12:34", Style.EMPTY));
		System.out.println("visual hit bytes per 10000: " + used);
		assertTrue(used < 100_000, "allocated " + used + " bytes for 10000 cache hits");
	}

	@Test
	void noStringIsBuiltWhileNoActionBarShows() {
		Component text = Component.literal("Now playing");
		assertFalse(NowPlayingHud.actionBarShowing(0, text));
		assertFalse(NowPlayingHud.actionBarShowing(40, (Component) null));
		assertFalse(NowPlayingHud.actionBarShowing(40, Component.literal("")));
		assertTrue(NowPlayingHud.actionBarShowing(40, text));
		long used = bytes(() -> NowPlayingHud.actionBarShowing(0, text));
		System.out.println("actionBar idle bytes per 10000: " + used);
		assertTrue(used < 100_000, "allocated " + used + " bytes for 10000 idle checks");
	}

	/**
	 * A message kept up above the hotbar (servers often show one all the time) is read once, not every frame, and a new
	 * message is read again: an empty one is how servers clear it.
	 */
	@Test
	void aShowingActionBarIsReadOnce() {
		Component text = Component.translatable("Now playing %s", Component.literal("a song"));
		assertTrue(NowPlayingHud.actionBarShowing(40, text));
		long used = bytes(() -> NowPlayingHud.actionBarShowing(40, text));
		System.out.println("actionBar showing bytes per 10000: " + used);
		assertTrue(used < 100_000, "allocated " + used + " bytes for 10000 checks of the same message");
		assertFalse(NowPlayingHud.actionBarShowing(40, Component.literal("")), "a new, empty message");
		assertTrue(NowPlayingHud.actionBarShowing(40, text), "the first one again");
		assertFalse(NowPlayingHud.actionBarShowing(0, text), "its time is up");
		assertTrue(NowPlayingHud.actionBarShowing(40, Component.literal("Another")));
	}

	/**
	 * A client mod may keep one message object on the action bar and add to it or empty it in place (vanilla and servers
	 * hand over a new one each time): it is read again within a tick, as the message's time left moves on, and still
	 * read only once while the tick lasts.
	 */
	@Test
	void anActionBarMessageChangedInPlaceIsReadAgainNextTick() {
		MutableComponent text = Component.empty();
		assertFalse(NowPlayingHud.actionBarShowing(40, text), "empty");
		text.append("Hello");
		assertTrue(NowPlayingHud.actionBarShowing(39, text), "the same object, now with words, a tick later");
		long used = bytes(() -> NowPlayingHud.actionBarShowing(39, text));
		System.out.println("actionBar changed-in-place bytes per 10000 in one tick: " + used);
		assertTrue(used < 100_000, "allocated " + used + " bytes for 10000 checks within one tick");
		text.getSiblings().clear();
		assertFalse(NowPlayingHud.actionBarShowing(38, text), "the same object emptied in place, a tick later");
	}

	/**
	 * The top bar's clock changes once a minute: a frame in between builds nothing, not even the time of day to see whether
	 * the minute changed (it asked for one every frame, twice with debug lines pinned).
	 */
	@Test
	void theClockBuildsNothingWhileTheMinuteLasts() throws Throwable {
		NowPlayingHud hud = new NowPlayingHud(null, null, null);
		MethodHandle clock = MethodHandles.privateLookupIn(NowPlayingHud.class, MethodHandles.lookup())
				.findVirtual(NowPlayingHud.class, "clock", MethodType.methodType(String.class));
		String[] shown = new String[1];
		long used = bytes(() -> {
			try {
				shown[0] = (String) clock.invokeExact(hud);
			} catch (Throwable e) {
				throw new AssertionError(e);
			}
		});
		System.out.println("clock bytes per 10000 frames: " + used);
		assertFalse(shown[0].isEmpty());
		assertTrue(used < 100_000, "allocated " + used + " bytes for 10000 frames of the clock");
	}
}
