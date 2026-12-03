package dev.beli.skylyrics.util;

import java.nio.file.Path;
import java.util.regex.Pattern;

/** Text for the game log: players paste it into bug reports, so their home folder (and so their name) is cut to "~". */
public final class LogText {
	private LogText() {
	}

	/** Replaces every use of {@code home} (either slash style) with "~"; a folder that only starts with the same letters is left alone. */
	public static String redact(String text, String home) {
		if (text == null || home == null) {
			return text;
		}
		String base = home;
		while (!base.isEmpty() && (base.endsWith("/") || base.endsWith("\\"))) {
			base = base.substring(0, base.length() - 1);
		}
		if (base.isEmpty()) {
			return text;
		}
		String result = cut(text, base);
		String slashed = base.replace('\\', '/');
		if (!slashed.equals(base)) {
			result = cut(result, slashed);
		}
		return result;
	}

	private static String cut(String text, String base) {
		StringBuilder out = new StringBuilder(text.length());
		int from = 0;
		int at;
		while ((at = text.indexOf(base, from)) >= 0) {
			int end = at + base.length();
			boolean whole = end == text.length() || text.charAt(end) == '/' || text.charAt(end) == '\\';
			out.append(text, from, at).append(whole ? "~" : base);
			from = end;
		}
		return out.append(text, from, text.length()).toString();
	}

	/** Another player's home folder as it can show in a pasted log: /home/name, /Users/name, C:\\Users\\name (either slash). */
	private static final Pattern OTHER_HOME = Pattern.compile("(?i)(?:/home/|/Users/|[A-Z]:[/\\\\]+Users[/\\\\]+)[^/\\\\\\s\"'<>:*?|]+");
	/** A token or code given as name=value or "name":"value" (sign-in code, verifier, access and refresh tokens, secret). */
	private static final Pattern SECRET_FIELD = Pattern.compile(
			"(?i)((?:\\\\?\")?\\b(?:access_token|refresh_token|id_token|code_verifier|client_secret|code|token)(?:\\\\?\")?\\s*[=:]\\s*(?:\\\\?\")?)(?=[^\"&\\s,;}]{8,})[^\"&\\s,;}]+");
	private static final Pattern BEARER = Pattern.compile("(?i)\\b(Bearer|Basic)\\s+[A-Za-z0-9._~+/=-]+");

	/** Everything a log line must lose before a player pastes it: the real home folder, any other home folder, tokens and sign-in codes. */
	public static String scrub(String text) {
		if (text == null) {
			return null;
		}
		String result = redact(text, System.getProperty("user.home"));
		result = OTHER_HOME.matcher(result).replaceAll(java.util.regex.Matcher.quoteReplacement("~"));
		result = SECRET_FIELD.matcher(result).replaceAll("$1<hidden>");
		return BEARER.matcher(result).replaceAll("$1 <hidden>");
	}

	public static String of(Path path) {
		return path == null ? "null" : scrub(path.toString());
	}

	public static String of(Throwable e) {
		return scrub(String.valueOf(e));
	}

	/**
	 * Where a failure happened: the first few places in the code it went through, as class, method and line. Nothing private
	 * is in these (no paths, no messages), so a warning that leaves out the full trace still says where to look.
	 */
	public static String frames(Throwable e, int count) {
		StringBuilder out = new StringBuilder();
		StackTraceElement[] trace = e.getStackTrace();
		for (int i = 0; i < Math.min(count, trace.length); i++) {
			String type = trace[i].getClassName();
			out.append(i == 0 ? " at " : " < ").append(type.substring(type.lastIndexOf('.') + 1)).append('.')
					.append(trace[i].getMethodName()).append(':').append(trace[i].getLineNumber());
		}
		return out.toString();
	}

	/**
	 * The exception and what caused it, each as its class and message: the technical words (Java's, a server's) a
	 * player is shown a plain sentence for instead.
	 */
	public static String chain(Throwable e) {
		StringBuilder out = new StringBuilder();
		for (int depth = 0; e != null && depth < 6; depth++) {
			if (depth > 0) {
				out.append(", caused by ");
			}
			out.append(e);
			Throwable cause = e.getCause();
			e = cause == e ? null : cause;
		}
		return scrub(out.toString());
	}
}
