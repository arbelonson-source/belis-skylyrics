package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;

import org.junit.jupiter.api.Test;

/**
 * The first artist of a long text of marks (variation selectors, accents on one letter) is found quickly: the search
 * for "," "&" "feat." reads only the first {@link TitleCleaner#MAX_TEXT} letters, like the other patterns. Over the whole
 * text, each word edge it tried looked back over every mark before it, so 12,000 variation selectors took seconds
 * (found by the fuzz test of the title cleaner once its cases reached its long texts).
 */
class TitleCleanerMarksTest {
	@Test
	void aLongRunOfMarksIsReadQuickly() {
		for (String marks : new String[] {"️".repeat(12_000), "e" + "́".repeat(12_000), "A" + "️".repeat(12_000) + ", B"}) {
			String main = assertTimeoutPreemptively(Duration.ofSeconds(1), () -> TitleCleaner.mainArtist(marks));
			assertEquals(marks.strip(), main, "a join past the first " + TitleCleaner.MAX_TEXT + " letters is not looked for");
		}
	}

	@Test
	void aJoinInTheFirstLettersStillCuts() {
		assertEquals("A" + "́".repeat(150), TitleCleaner.mainArtist("A" + "́".repeat(150) + " & B" + "️".repeat(12_000)));
	}
}
