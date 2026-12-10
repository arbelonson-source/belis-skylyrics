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
	void aStickPushStaysDownForFramesAndTimeBeforeTheNext() {
		DevPad.Presses presses = new DevPad.Presses();
		List<String> seen = new ArrayList<>();
		presses.add(DevPad.Step.push("one", 150_000_000L, down -> seen.add("one " + down)));
		presses.add(DevPad.Step.push("two", 150_000_000L, down -> seen.add("two " + down)));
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
	void aButtonIsDownForExactlyOneFrameAtAnyFrameRate() {
		// From 1000 frames a second to one every 2 seconds. Controlify reads the pad once a frame and repeats a D-pad
		// it still sees down 500 ms later, so the button must be up again at the first frame after it went down
		for (long frame : new long[] {1_000_000L, 16_000_000L, 500_000_000L, 2_000_000_000L}) {
			DevPad.Presses presses = new DevPad.Presses();
			List<String> seen = new ArrayList<>();
			presses.add(DevPad.Step.tap("down", down -> seen.add("down " + down)));
			presses.add(DevPad.Step.tap("next", down -> seen.add("next " + down)));
			presses.frame(0, seen::add);
			assertEquals(List.of("down true"), seen);
			presses.frame(frame, seen::add);
			assertEquals(List.of("down true", "down false"), seen);
			// Then it settles before it is reported, and only after that does the next press start
			long now = frame;
			while (seen.size() == 2) {
				now += frame;
				presses.frame(now, seen::add);
			}
			assertEquals("down", seen.get(2));
			assertEquals(true, now - frame >= 150_000_000L && now - frame >= 4 * frame);
			presses.frame(now + frame, seen::add);
			assertEquals("next true", seen.get(3));
		}
	}

	@Test
	void stickPushesAreChecked() {
		assertEquals(new DevPad.Stick(-1f, 0.5f, 300), DevPad.Stick.parse("-1", "0.5", "300"));
		assertThrows(IllegalArgumentException.class, () -> DevPad.Stick.parse("2", "0", "300"));
		assertThrows(IllegalArgumentException.class, () -> DevPad.Stick.parse("0", "NaN", "300"));
		assertThrows(IllegalArgumentException.class, () -> DevPad.Stick.parse("0", "0", "0"));
	}
}
