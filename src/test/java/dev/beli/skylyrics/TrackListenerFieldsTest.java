package dev.beli.skylyrics;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * The tracker tells of a new song on its own thread ("SkyLyrics media", MediaTracker.pollInner), and what it calls then
 * (the cover, Recently heard, the lyrics and the bar's song flash, wired up by {@code listen(tracker, ...)} in
 * SkyLyricsClient) changes fields that a frame reads on the game thread. A plain field written there need not be seen by
 * the game thread: the new song's title flash was such a field (NowPlayingHud.shownAt). So every field a listener writes
 * outside a {@code synchronized} block must be volatile, atomic or final. A write inside one follows its class's own lock
 * (LyricsService's fetchLock, AlbumArt's accept, HeardLibrary's lock). The sources are read as text, with the listener's
 * own method only (not what it calls in turn).
 */
class TrackListenerFieldsTest {
	private static final Path SOURCES = Path.of("src/client/java");
	private static final Path CLIENT = SOURCES.resolve("dev/beli/skylyrics/SkyLyricsClient.java");

	/** A listener the client hands the tracker: {@code art::load}, or {@code heard.record(...)} inside a lambda. */
	private record Target(String type, String method) {
	}

	/** Comments, strings and character literals blanked out (same length, line breaks kept), so brackets in them don't count. */
	static String code(String text) {
		StringBuilder out = new StringBuilder(text);
		int i = 0;
		while (i < text.length()) {
			char c = text.charAt(i);
			int end;
			if (c == '/' && i + 1 < text.length() && text.charAt(i + 1) == '/') {
				end = text.indexOf('\n', i);
				end = end < 0 ? text.length() : end;
			} else if (c == '/' && i + 1 < text.length() && text.charAt(i + 1) == '*') {
				end = text.indexOf("*/", i + 2);
				end = end < 0 ? text.length() : end + 2;
			} else if (c == '"' && text.startsWith("\"\"\"", i)) {
				end = text.indexOf("\"\"\"", i + 3);
				end = end < 0 ? text.length() : end + 3;
			} else if (c == '"' || c == '\'') {
				end = i + 1;
				while (end < text.length() && text.charAt(end) != c) {
					end += text.charAt(end) == '\\' ? 2 : 1;
				}
				end = Math.min(text.length(), end + 1);
			} else {
				i++;
				continue;
			}
			for (int k = i; k < end; k++) {
				if (out.charAt(k) != '\n') {
					out.setCharAt(k, ' ');
				}
			}
			i = end;
		}
		return out.toString();
	}

	/** The index of the bracket that closes the one opened just before {@code from}. */
	private static int closing(String code, int from, char open, char close) {
		int depth = 1;
		for (int i = from; i < code.length(); i++) {
			char c = code.charAt(i);
			if (c == open) {
				depth++;
			} else if (c == close && --depth == 0) {
				return i;
			}
		}
		return code.length();
	}

	/** The listeners handed over by {@code listen(tracker, ...)} in onInitializeClient. */
	static List<Target> targets(String client) {
		String code = code(client);
		Matcher call = Pattern.compile("(?<![\\w.])listen\\(\\s*tracker\\s*,").matcher(code);
		assertTrue(call.find(), "listen(tracker, ...) not found in SkyLyricsClient");
		String args = code.substring(call.end(), closing(code, call.end(), '(', ')'));
		List<Target> out = new ArrayList<>();
		Matcher use = Pattern.compile("\\b(\\w+)(?:::|\\.)(\\w+)").matcher(args);
		while (use.find()) {
			Matcher field = Pattern.compile("(?m)^\\t(?:private |static |public |protected )*([A-Z]\\w*)\\s+" + use.group(1) + "\\s*[;=]")
					.matcher(code);
			if (field.find()) {
				out.add(new Target(field.group(1), use.group(2)));
			}
		}
		return out;
	}

	private static Path sourceOf(String type) throws IOException {
		try (Stream<Path> walk = Files.walk(SOURCES)) {
			return walk.filter(f -> f.getFileName().toString().equals(type + ".java")).findFirst()
					.orElseThrow(() -> new AssertionError(type + ".java not found under " + SOURCES));
		}
	}

	/** The bodies of the class's methods of that name (every overload), and whether each is synchronized as a whole. */
	private record Body(int head, int start, int end, boolean locked) {
	}

	private static List<Body> bodies(String code, String method) {
		List<Body> out = new ArrayList<>();
		Matcher head = Pattern.compile("(?m)^\\t[^\\n;=(]*\\b" + method + "\\(").matcher(code);
		while (head.find()) {
			int params = closing(code, head.end(), '(', ')');
			int open = code.indexOf('{', params);
			int semi = code.indexOf(';', params);
			if (open < 0 || semi >= 0 && semi < open) {
				continue; // abstract, or not a declaration
			}
			out.add(new Body(head.start(), open + 1, closing(code, open + 1, '{', '}'), head.group().contains("synchronized ")));
		}
		return out;
	}

	/** The class's own fields (declared one tab in, several to a line too), with what is in front of their names. */
	private static List<String[]> fields(String code) {
		List<String[]> out = new ArrayList<>();
		Matcher m = Pattern.compile("(?m)^\\t(?!return\\b|throw\\b)([\\w@][^\\n;=(){}]*?)\\s+(\\w+)\\s*(?=[=;,])").matcher(code);
		while (m.find()) {
			String head = m.group(1);
			out.add(new String[] {m.group(2), head});
			// More names on the same line: "private float width = -1, widthFrom, widthTo;"
			int depth = 0;
			for (int i = m.end(); i < code.length() && code.charAt(i) != ';'; i++) {
				char c = code.charAt(i);
				if (c == '(' || c == '{' || c == '[') {
					depth++;
				} else if (c == ')' || c == '}' || c == ']') {
					depth--;
				} else if (c == ',' && depth == 0) {
					Matcher next = Pattern.compile("\\s*(\\w+)\\s*(?=[=;,])").matcher(code).region(i + 1, code.length());
					if (next.lookingAt()) {
						out.add(new String[] {next.group(1), head});
					}
				}
			}
		}
		return out;
	}

	private static boolean safe(String declaration) {
		return Pattern.compile("\\b(?:volatile|final)\\b|\\bAtomic\\w+").matcher(declaration).find();
	}

	/** Whether {@code at} lies inside a {@code synchronized (...) { }} block of {@code body}. */
	private static boolean underLock(String code, Body body, int at) {
		Matcher sync = Pattern.compile("\\bsynchronized\\s*\\(").matcher(code).region(body.start(), body.end());
		while (sync.find()) {
			int open = code.indexOf('{', closing(code, sync.end(), '(', ')'));
			if (open >= 0 && at > open && at < closing(code, open + 1, '{', '}')) {
				return true;
			}
		}
		return false;
	}

	/** The fields of {@code type} that its {@code method} writes outside a lock, while being neither volatile, atomic nor final. */
	static List<String> unsafeWrites(String type, String method, String source) {
		String code = code(source);
		List<Body> bodies = bodies(code, method);
		assertFalse(bodies.isEmpty(), type + "." + method + " not found");
		List<String> out = new ArrayList<>();
		for (String[] field : fields(code)) {
			String name = field[0];
			Pattern write = Pattern.compile("(?<![\\w.])(?:this\\.)?" + name
					+ "\\s*(?:[-+*/%&|^]|<<|>>>?)?=(?!=)|(?:\\+\\+|--)\\s*(?:this\\.)?" + name + "\\b|(?<![\\w.])" + name + "\\s*(?:\\+\\+|--)");
			// A local or parameter of that name: "long shownAt = ...", "for (Entry old : ...)", "(Track track)"
			Pattern local = Pattern.compile("(\\w+|[>\\]])\\s+" + name + "\\s*[=;:,)]");
			for (Body body : bodies) {
				boolean shadowed = false;
				for (Matcher l = local.matcher(code.substring(body.head(), body.end())); l.find();) {
					shadowed |= !Set.of("return", "throw", "case", "yield", "else", "new", "instanceof").contains(l.group(1));
				}
				Matcher w = write.matcher(code).region(body.start(), body.end());
				while (w.find()) {
					if (shadowed && !w.group().contains("this.")) {
						continue;
					}
					if (!body.locked() && !underLock(code, body, w.start()) && !safe(field[1])) {
						out.add(type + "." + name + " (" + field[1].strip() + ")");
					}
				}
			}
		}
		return out;
	}

	@Test
	void theScanFindsTheListeners() throws IOException {
		List<Target> targets = targets(Files.readString(CLIENT, StandardCharsets.UTF_8));
		// The scan must find them at all, or the check below passes on nothing
		for (Target t : List.of(new Target("AlbumArt", "load"), new Target("HeardLibrary", "record"), new Target("LyricsService", "load"),
				new Target("NowPlayingHud", "flash"))) {
			assertTrue(targets.contains(t), t + " not found in " + targets);
		}
	}

	@Test
	void theScanSeesAPlainFieldWrittenOutsideALock() {
		String sample = """
				class Sample {
					private long plain;
					private volatile long seen;
					private final java.util.concurrent.atomic.AtomicLong count = new java.util.concurrent.atomic.AtomicLong();
					private long guarded;
					private final Object lock = new Object();

					void tell() {
						long local = 1; // "plain = 2" in a comment is not a write
						plain = System.nanoTime();
						seen = local;
						count.incrementAndGet();
						synchronized (lock) {
							guarded++;
						}
					}
				}
				""";
		List<String> found = unsafeWrites("Sample", "tell", sample);
		assertTrue(found.size() == 1 && found.getFirst().startsWith("Sample.plain "), found.toString());
	}

	@Test
	void everyFieldATrackListenerWritesIsSafeToReadOnTheGameThread() throws IOException {
		Set<String> unsafe = new LinkedHashSet<>();
		for (Target t : targets(Files.readString(CLIENT, StandardCharsets.UTF_8))) {
			unsafe.addAll(unsafeWrites(t.type(), t.method(), Files.readString(sourceOf(t.type()), StandardCharsets.UTF_8)));
		}
		if (!unsafe.isEmpty()) {
			fail("written on the tracker's thread (\"SkyLyrics media\") and read by frames on the game thread, so make each volatile "
					+ "or atomic (or write it under its class's lock, or hand the work to the game thread): " + unsafe);
		}
	}
}
