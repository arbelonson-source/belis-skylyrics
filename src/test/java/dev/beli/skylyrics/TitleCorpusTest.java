package dev.beli.skylyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import dev.beli.skylyrics.media.TitleCleaner;
import dev.beli.skylyrics.media.Track;

/**
 * Real titles from Spotify, YouTube and other sites in a browser, radio streams and tag editors, in many languages, each read
 * the way it was checked to be right (title-corpus.tsv says how the lines are made). A rule for one kind of title can read
 * another kind wrong; this shows which.
 */
class TitleCorpusTest {
	@TestFactory
	List<DynamicTest> everyTitleInTheCorpusIsStillReadTheSame() throws IOException {
		String text;
		try (InputStream in = TitleCorpusTest.class.getResourceAsStream("/title-corpus.tsv")) {
			assertNotNull(in, "title-corpus.tsv");
			text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
		List<DynamicTest> tests = new ArrayList<>();
		int number = 0;
		for (String line : text.split("\r?\n")) { // a Windows checkout may end the lines with CR LF
			number++;
			if (line.isBlank() || line.startsWith("#")) {
				continue;
			}
			String[] f = line.split("\t", -1);
			String name = number + ": " + String.join(" | ", f);
			tests.add(DynamicTest.dynamicTest(name, () -> check(f, name)));
		}
		assertTrue(tests.size() > 300, "corpus lines: " + tests.size());
		return tests;
	}

	private static void check(String[] f, String name) {
		switch (f[0]) {
			case "clean" -> {
				assertEquals(9, f.length, name);
				Track t = TitleCleaner.clean(new Track(f[2], f[3], f[5], 200_000, "", f[1], f[4]));
				assertEquals(f[6], t.title(), "shown title");
				assertEquals(f[7], t.artist(), "shown artist");
				assertEquals(f[8], TitleCleaner.forSearch(t.title()), "search title");
			}
			case "search" -> {
				assertEquals(4, f.length, name);
				assertEquals(f[2], TitleCleaner.forSearch(f[1]), "forSearch");
				assertEquals(f[3], TitleCleaner.withoutVersionBrackets(f[1]), "withoutVersionBrackets");
			}
			case "same" -> {
				assertEquals(4, f.length, name);
				assertEquals(Boolean.parseBoolean(f[3]), TitleCleaner.sameSong(f[1], f[2]), "sameSong");
			}
			case "main" -> {
				assertEquals(3, f.length, name);
				assertEquals(f[2], TitleCleaner.mainArtist(f[1]), "mainArtist");
			}
			default -> throw new AssertionError("unknown kind: " + name);
		}
	}
}
