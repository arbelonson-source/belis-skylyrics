package dev.beli.skylyrics.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * Every web client the game builds keeps the same three promises, so a new one can't forget them: it has a connect time
 * limit, it never follows a redirect by itself to wherever it leads (by hand, with a check, or not at all), and it never picks
 * its own proxy, so the one Java (or the system) is set up with is used. HttpClient.newHttpClient() has no time limit at all.
 */
class HttpClientsGuardTest {
	private static final Path SOURCES = Path.of("src/client/java/dev/beli/skylyrics");

	@Test
	void everyClientHasAConnectTimeLimitNoOwnProxyAndNoAutomaticRedirects() throws IOException {
		Pattern builder = Pattern.compile("HttpClient\\s*\\.\\s*newBuilder\\(\\)([^;]*);");
		List<String> bad = new ArrayList<>();
		int clients = 0;
		try (Stream<Path> files = Files.walk(SOURCES)) {
			for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
				String text = Files.readString(file);
				if (text.contains("HttpClient.newHttpClient()")) {
					bad.add(file + ": newHttpClient() has no time limit");
				}
				Matcher m = builder.matcher(text);
				while (m.find()) {
					clients++;
					String chain = m.group(1);
					if (!chain.contains(".connectTimeout(")) {
						bad.add(file + ": no connectTimeout in " + chain.strip());
					}
					if (chain.contains(".proxy(") || chain.contains(".authenticator(")) {
						bad.add(file + ": its own proxy or login in " + chain.strip());
					}
					if (chain.contains(".followRedirects(") && !chain.contains("Redirect.NEVER")) {
						bad.add(file + ": follows redirects by itself in " + chain.strip());
					}
				}
			}
		}
		assertTrue(clients >= 7, "found only " + clients + " clients: has the pattern gone stale?");
		assertEquals(List.of(), bad);
	}
}
