package dev.beli.skylyrics.dev;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class DevPadTest {
	@Test
	void buttonsAreInSdlsOrder() {
		assertEquals(0, DevPad.button("a"));
		assertEquals(1, DevPad.button(" B "));
		assertEquals(4, DevPad.button("back"));
		assertEquals(6, DevPad.button("start"));
		assertEquals(9, DevPad.button("lb"));
		assertEquals(14, DevPad.button("right"));
		assertThrows(IllegalArgumentException.class, () -> DevPad.button("z"));
	}

	@Test
	void aPressStaysDownForFramesAndTimeBeforeTheNext() {
		DevPad.Presses presses = new DevPad.Presses();
		List<String> seen = new ArrayList<>();
		presses.add(new DevPad.Step("one", 150_000_000L, down -> seen.add("one " + down)));
		presses.add(new DevPad.Step("two", 150_000_000L, down -> seen.add("two " + down)));
		// Quick frames: four of them are not yet long enough
		for (long now = 0; now < 10; now++) {
			presses.frame(now * 1_000_000L, seen::add);
		}
		assertEquals(List.of("one true"), seen);
		presses.frame(200_000_000L, seen::add);
		assertEquals(List.of("one true", "one false"), seen);
		// Slow frames: long enough at once, but still four of them
		for (long frame = 1; frame <= 3; frame++) {
			presses.frame(200_000_000L + frame * 1_000_000_000L, seen::add);
		}
		assertEquals(2, seen.size());
		presses.frame(5_000_000_000L, seen::add);
		assertEquals(List.of("one true", "one false", "one"), seen);
		presses.frame(5_100_000_000L, seen::add);
		assertEquals("two true", seen.get(3));
	}

	@Test
	void stickPushesAreChecked() {
		assertEquals(new DevPad.Stick(-1f, 0.5f, 300), DevPad.Stick.parse("-1", "0.5", "300"));
		assertThrows(IllegalArgumentException.class, () -> DevPad.Stick.parse("2", "0", "300"));
		assertThrows(IllegalArgumentException.class, () -> DevPad.Stick.parse("0", "NaN", "300"));
		assertThrows(IllegalArgumentException.class, () -> DevPad.Stick.parse("0", "0", "0"));
	}
}
