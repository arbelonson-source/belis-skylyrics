package dev.beli.skylyrics;

import java.util.IllegalFormatException;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListSet;

import net.minecraft.client.resources.language.I18n;
import net.minecraft.locale.Language;

public final class Tr {
	private static final Map<String, String> KEYS = new ConcurrentHashMap<>();

	/** What each translated text was written as in English, so a search can match the English words too. */
	private static final Map<String, Set<String>> SOURCE = new ConcurrentHashMap<>();

	private Tr() {
	}

	/** The translation of an English UI text, or the English itself when the language has none. */
	public static String t(String english, Object... args) {
		String key = KEYS.computeIfAbsent(english, Tr::key);
		//? if >=26.1 {
		/*if (net.minecraft.locale.Language.getInstance().has(key)) {
		*///?} else {
		if (I18n.exists(key)) {
		//?}
			String shown = I18n.get(key, args);
			if (args.length == 0 && !shown.equals(english)) {
				remember(shown, english);
			}
			return shown;
		}
		return args.length == 0 ? english : String.format(Locale.ROOT, english, args);
	}

	/** The lang key of a name and its value joined, "%s: %s" in English. */
	private static final String LABEL = "skylyrics.format.label";

	/**
	 * A name and its value as the game language joins them: "Settings: K" in English, "Paramètres : K" in French, which
	 * writes a space before a colon (Canadian French too, as Minecraft's own fr_ca does).
	 */
	public static String label(String name, String value) {
		try {
			return String.format(Locale.ROOT, pattern(LABEL, "%s: %s"), name, value);
		} catch (IllegalFormatException e) {
			return name + ": " + value;
		}
	}

	/**
	 * The game language's text for {@code key} as its lang file has it, blanks ("%s") and "%%" unfilled, or {@code english}
	 * when it has none. Not formatted, so asking for it makes nothing: the same text comes back each time.
	 */
	static String pattern(String key, String english) {
		return Language.getInstance().getOrDefault(key, english);
	}

	/** Notes that {@code shown} is how {@code english} reads in this language; several English texts may share one. */
	static void remember(String shown, String english) {
		SOURCE.computeIfAbsent(shown, k -> new ConcurrentSkipListSet<>()).add(english);
	}

	/**
	 * Every English a shown text was translated from, joined by a space in a stable order, or the text itself when it
	 * is English or not from {@link #t}.
	 */
	public static String english(String shown) {
		if (shown == null) {
			return "";
		}
		Set<String> all = SOURCE.get(shown);
		return all == null || all.isEmpty() ? shown : String.join(" ", all);
	}

	private static final java.util.regex.Pattern NON_ALNUM = java.util.regex.Pattern.compile("[^a-z0-9]+");
	private static final java.util.regex.Pattern EDGES = java.util.regex.Pattern.compile("^_+|_+$");
	private static final java.util.regex.Pattern TAIL = java.util.regex.Pattern.compile("_+$");

	/** The lang key for an English text: "skylyrics.ui." + slug. */
	public static String key(String english) {
		String slug = EDGES.matcher(NON_ALNUM.matcher(english.toLowerCase(Locale.ROOT)).replaceAll("_")).replaceAll("");
		if (slug.length() > 48) {
			slug = TAIL.matcher(slug.substring(0, 48)).replaceAll("");
		}
		return "skylyrics.ui." + slug;
	}
}
