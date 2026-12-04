package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Where a title, artist or album that is too long is cut. */
class TrackCutGapsTest {
	@Test
	void aSpaceOnlyInTheFirstHalfDoesNotShortenTheCutToAFewLetters() {
		assertEquals("aa bbbbbbb", Track.cap("aa bbbbbbbbbbbbbbbb", 10));
	}

	@Test
	void aCutAtASpaceLeavesNoSpacesAtTheEnd() {
		assertEquals("ab", Track.cap("ab   cdefgh", 5));
	}
}
