package dev.beli.skylyrics.util;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Gaps a mutation sweep found in TextCut. */
class TextCutSweepTest {
	@Test
	void limitKeepsExactlyTheUnitsThatFit() {
		assertEquals("abc", TextCut.limit("abcd", 3));
		assertEquals("abc", TextCut.limit("abc", 3));
		assertEquals("ab", TextCut.limit("ab😀", 3), "a surrogate pair is not split");
	}

	@Test
	void anInitialKeepsAtMostTwelveUnitsAndThenFallsBackToTheBaseCharacter() {
		String twelve = "a" + "́".repeat(11);
		String thirteen = "a" + "́".repeat(12);
		assertEquals(12, TextCut.MAX_INITIAL);
		assertEquals(twelve, TextCut.initial(twelve));
		assertEquals("a", TextCut.initial(thirteen));
		assertEquals("😀", TextCut.initial("😀" + "́".repeat(30)), "the whole base character, not half of it");
	}

	@Test
	void aLetterWithAGraveAccentStaysOneCharacterInAClusterMap() {
		assertArrayEquals(new int[] {0, 0, 2}, TextCut.clusterStarts("èx"));
		assertArrayEquals(new int[] {0, 0}, TextCut.clusterStarts("̀̀".substring(0, 1) + "̀"));
	}
}
