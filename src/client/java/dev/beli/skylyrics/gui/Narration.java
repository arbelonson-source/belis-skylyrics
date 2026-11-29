package dev.beli.skylyrics.gui;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

import dev.beli.skylyrics.Formats;
import dev.beli.skylyrics.Tr;

/** The words the Narrator says for the mod's screens and messages, built from texts that are already translated. */
public final class Narration {
	private Narration() {
	}

	/**
	 * A message above the hotbar as the Narrator gets it: the values filled into it said with their units as words, as
	 * the settings' own rows say them ("Timing for this song: +0.10 seconds", "+0,10 секунды" in Russian), where the
	 * message shows "+0.10 s" and "+0,10 сек.". Any other message is said as it shows.
	 */
	public static Component spoken(Component message) {
		if (!(message.getContents() instanceof TranslatableContents words) || !message.getSiblings().isEmpty()) {
			return message;
		}
		Object[] args = words.getArgs().clone();
		boolean changed = false;
		for (int i = 0; i < args.length; i++) {
			if (args[i] instanceof String value) {
				String said = speakable(value, Tr.t("percent"), Tr.t("degrees"), Tr.t("times"), Tr.t("seconds"));
				changed |= !said.equals(value);
				args[i] = said;
			}
		}
		return changed ? Component.translatableWithFallback(words.getKey(), words.getFallback(), args) : message;
	}

	/** The parts as one phrase: blanks left out and a part that only repeats the one before it said once. */
	static String join(String... parts) {
		StringBuilder out = new StringBuilder();
		String last = null;
		for (String part : parts) {
			if (part == null || part.isBlank() || part.strip().equalsIgnoreCase(last)) {
				continue;
			}
			if (!out.isEmpty()) {
				out.append(", ");
			}
			out.append(part.strip());
			last = part.strip();
		}
		return out.toString();
	}

	/** "Layout, choice, Arc, 1 of 3": a picker's name, what it is, what is picked and where it sits (already said, like "1 of 3"). */
	static String choice(String name, String kind, String value, String place) {
		return join(name, kind, value, place);
	}

	/**
	 * What the settings screen says while the preview may show: then only the preview's own words are on screen (what it
	 * shows and how to go back), so those, not the Preview button the keyboard is still on; else {@code otherwise}.
	 */
	static String previewOr(boolean previewing, String preview, String otherwise) {
		return previewing ? preview : otherwise;
	}

	/** A button the keyboard is on: "Try again, button". */
	static String button(String label, String kind) {
		return join(label, kind);
	}

	/** The search box: "Search, text box, what is typed so far". */
	static String searchBox(String name, String kind, String typed) {
		return join(name, kind, typed);
	}

	/** A song or playlist card: the section when it just changed, an error if one shows, title, artist (or song count) and "3 of 50". */
	static String card(String section, String error, String title, String under, String place) {
		return join(section, error, title, under, place);
	}

	/**
	 * A value as it is said aloud: "40%" is "40 percent", "-10°" "-10 degrees", "1.5×" "1.5 times", "+0.50 s" "+0.50
	 * seconds". The units are the game language's ("40 %" in French, "+0,50 сек." in Russian, see {@link Formats}).
	 */
	static String speakable(String value, String percent, String degrees, String times, String seconds) {
		String said = value.replace(" %", "%").replace("%", " " + percent).replace("°", " " + degrees).replace("×", " " + times);
		String unit = Formats.afterNumber(Formats.SECONDS);
		int number = said.length() - unit.length();
		return !unit.isEmpty() && number > 0 && said.endsWith(unit) && Character.isDigit(said.charAt(number - 1))
				? said.substring(0, number) + " " + seconds : said;
	}

	/** What the Narrator says after Ctrl+Tab: the tab, and the row the keyboard lands on there when there is one. */
	static String tab(String name, String kind, String place, String row) {
		return join(choice(name, kind, "", place), row);
	}

	/** A row the keyboard is on; one that is listed in the search but hidden in its tab says it is not in use now. */
	static String row(String narration, boolean hidden, String notInUse) {
		return join(narration, hidden ? notInUse : "");
	}

	/** The section or playlist the library names once it has just changed, or nothing. */
	static String section(boolean say, boolean playlistOpen, String playlistName, String sectionName) {
		return !say ? "" : playlistOpen ? playlistName : sectionName;
	}

	/** What an empty list is doing: loading, an error, or empty. Nothing when there are cards. */
	static String shelfState(int count, boolean loaded, boolean busy, String error, String loading, String empty) {
		if (count > 0 || !error.isEmpty()) {
			return "";
		}
		return busy || !loaded ? loading : empty;
	}

	/** The number of search results, said on the search box line; nothing before anything is typed. */
	static String resultCount(boolean typed, boolean busy, int count, String searching, String none, String one, String many) {
		if (!typed) {
			return "";
		}
		if (busy) {
			return searching;
		}
		return count == 1 ? one : count == 0 ? none : many;
	}

	/** The sign-in card: what it says and the button the keyboard is on (Enter presses the first one before any arrow key). */
	static String signIn(String text, String open, String made, int focus, String kind) {
		return join(text, button(focus <= 0 ? open : made, kind));
	}

	/** The line under a song's title, with "Now playing" added when it is the song that is playing. */
	static String underPlaying(String under, boolean current, String nowPlaying) {
		return join(under, current ? nowPlaying : "");
	}

	/** A row's words with its hint after them, for the moment the row gets the keyboard (not on every value change). */
	static String hinted(String narration, String hint) {
		return join(narration, hint);
	}

	/**
	 * What is said once as the keyboard lands on a row: its words, its place among the rows that show ("Selected list row
	 * 3 out of 12", the game's own words) and its hint, in the order vanilla says a list entry's title, position and hint.
	 */
	static String landed(String words, String place, String hint) {
		return join(words, place, hint);
	}

	/**
	 * What Esc in the search box (or in the search results) says: that the search is cleared when something was typed,
	 * then where the keyboard is now, the row or button it is on ({@code focused}), else the tab. Without it Esc said
	 * nothing, and a second Esc closed the settings.
	 */
	static String searchCleared(boolean typed, String cleared, String focused, String tab) {
		return join(typed ? cleared : "", focused.isBlank() ? tab : focused);
	}

	/** Whether the search's result count is spoken: while typing, or just after a recent search was picked. */
	static boolean countsResults(boolean typing, boolean afterChip) {
		return typing || afterChip;
	}

	/** A song or playlist tile as the keyboard lands on it: the card and what Enter does with it. */
	static String tile(String card, String action) {
		return join(card, action);
	}

	/**
	 * What a list says while the keyboard is in it on no card: what it is doing ({@code state}: loading, empty, a search's
	 * result count) when there is something to say, else how many cards it has ({@code one} or {@code many}, like "40
	 * songs"), so the end of "Loading" is heard.
	 */
	static String listState(String state, int count, String one, String many) {
		return !state.isEmpty() || count <= 0 ? state : count == 1 ? one : many;
	}

	/**
	 * The line under the songs as the keyboard is on it: {@code loadingWord} ("Loading") while the next page is being tried
	 * again, else why it failed and the Try again button that Enter presses.
	 */
	static String footer(boolean loading, String loadingWord, String error, String tryAgain, String kind) {
		return loading ? loadingWord : join(error, button(tryAgain, kind));
	}
}
