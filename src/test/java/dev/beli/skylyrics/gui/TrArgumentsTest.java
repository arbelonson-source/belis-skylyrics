package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * {@link TrPlaceholderTest} catches a text with a blank asked for with no values; this is the other half: every
 * {@code Tr.t("... %s ...", a, b)} in the mod gives as many values as the English text has blanks. Too few and the player
 * sees vanilla's "Format error: ..." in every language; too many are silently dropped, which hides a blank left out of
 * the English (and so out of every translation) by mistake.
 */
class TrArgumentsTest {
	private static final Pattern CALL = Pattern.compile("\\bTr\\.t\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
	private static final Pattern BLANK = Pattern.compile("%(?:(\\d+)\\$)?([sd%])");

	/** How many values the call that starts at {@code from} (just after the text) passes: its top level commas, strings and brackets aside. */
	static int values(String source, int from) {
		int depth = 0, count = 0;
		char quote = 0;
		for (int i = from; i < source.length(); i++) {
			char c = source.charAt(i);
			if (quote != 0) {
				if (c == '\\') {
					i++;
				} else if (c == quote) {
					quote = 0;
				}
			} else if (c == '"' || c == '\'') {
				quote = c;
			} else if (c == '(' || c == '[' || c == '{') {
				depth++;
			} else if (c == ')' || c == ']' || c == '}') {
				if (depth == 0) {
					return count; // each top level comma starts one value, the text itself came before them
				}
				depth--;
			} else if (c == ',' && depth == 0) {
				count++;
			}
		}
		throw new IllegalStateException("a Tr.t call that never closes");
	}

	/** How many values a text takes: its highest blank. */
	static int blanks(String text) {
		int unnumbered = 0, highest = 0;
		Matcher m = BLANK.matcher(text);
		while (m.find()) {
			if (m.group(2).equals("%")) {
				continue;
			}
			highest = Math.max(highest, m.group(1) != null ? Integer.parseInt(m.group(1)) : ++unnumbered);
		}
		return highest;
	}

	@Test
	void theCountReadsCallsLikeTheCompilerDoes() {
		assertEquals(0, values("\"Done\")", 6), "no values");
		assertEquals(1, values("\"%s songs\", n)", 10));
		assertEquals(2, values("\"%s of %s\", i + 1, list.size())", 10));
		assertEquals(2, values("\"%s of %s\", Math.max(a, b), \"x,y\")", 10), "commas inside brackets and strings are not values");
		assertEquals(1, values("\"%s\", f(a, b))", 4));
		assertEquals(2, blanks("%s of %s"));
		assertEquals(2, blanks("%2$s ← %1$s"));
		assertEquals(0, blanks("100%% sure"));
	}

	@Test
	void everyTrTCallGivesAsManyValuesAsItsEnglishHasBlanks() throws IOException {
		List<String> wrong = new ArrayList<>();
		int calls = 0, withValues = 0;
		try (Stream<Path> files = Files.walk(Path.of("src/client/java"))) {
			for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
				String source = Files.readString(file, StandardCharsets.UTF_8);
				Matcher m = CALL.matcher(source);
				while (m.find()) {
					String english = m.group(1);
					int given = values(source, m.end()), wanted = blanks(english);
					calls++;
					withValues += wanted > 0 ? 1 : 0;
					if (given != wanted) {
						wrong.add(file.getFileName() + " \"" + english + "\" has " + wanted + " blank(s) and is given " + given);
					}
				}
			}
		}
		assertTrue(calls >= 400 && withValues >= 40, "only " + calls + " calls and " + withValues + " with values were found");
		assertEquals(List.of(), wrong);
	}
}
