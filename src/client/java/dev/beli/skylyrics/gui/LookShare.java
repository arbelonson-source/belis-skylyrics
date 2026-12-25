package dev.beli.skylyrics.gui;

import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.client.gui.Font;
import org.jspecify.annotations.Nullable;

import dev.beli.skylyrics.Tr;
import dev.beli.skylyrics.config.LookCode;
import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.gui.Controls.Button;
import dev.beli.skylyrics.gui.Controls.Buttons;

/**
 * The Themes card's rows for sharing a look: one copies it as a code ({@link LookCode}) and pastes a friend's, the other
 * shows after a paste and brings back the look from before it, once.
 */
final class LookShare {
	/**
	 * The player's own look from before the last paste, or null with nothing to undo. Kept while the game runs, not with the
	 * screen: the settings are closed to see the new look in the sky, and the way back has to be there when they open again.
	 */
	private static @Nullable SkyLyricsConfig before;
	/** The look the last paste gave. */
	private static @Nullable SkyLyricsConfig given;

	private final SkyLyricsConfig cfg;
	private final Supplier<String> clipboard;
	private final Consumer<String> toClipboard;
	private final Consumer<String> tell;
	/** What the last press did, shown under the row's name for as long as the look is still the one it was said of. */
	private String said = "";
	private @Nullable SkyLyricsConfig saidOf;

	/** {@code tell} has the Narrator say what a press did. */
	LookShare(SkyLyricsConfig cfg, Supplier<String> clipboard, Consumer<String> toClipboard, Consumer<String> tell) {
		this.cfg = cfg;
		this.clipboard = clipboard;
		this.toClipboard = toClipboard;
		this.tell = tell;
	}

	Controls.Row[] rows() {
		Controls.Row code = new CodeRow(new Button(Tr.t("Copy look"), this::copy), new Button(Tr.t("Paste look"), this::paste))
				.describe(() -> saidOf != null && LookCode.same(saidOf, cfg) ? said : invite());
		Controls.Row undo = new Buttons(Tr.t("Undo paste"), Tr.t("Back to your old look"), new Button(Tr.t("Undo"), this::undo))
				.when(() -> before != null).handsTo(code); // not on to the Colour card, where a second Enter changes a setting
		return new Controls.Row[] {code, undo};
	}

	private static String invite() {
		return Tr.t("Share it with a friend");
	}

	private static String copied() {
		return Tr.t("Code copied");
	}

	private static String pasted() {
		return Tr.t("Look pasted");
	}

	private static String noCode() {
		return Tr.t("That isn't a look code");
	}

	private static String undone() {
		return Tr.t("Your old look is back");
	}

	private void copy() {
		toClipboard.accept(LookCode.encode(cfg));
		say(copied());
	}

	private void paste() {
		SkyLyricsConfig look = LookCode.decode(clipboard.get());
		if (look == null) {
			say(noCode());
			return;
		}
		if (!LookCode.same(look, cfg)) {
			// One friend's look after another's, untouched in between: the way back stays the player's own look
			if (before == null || given == null || !LookCode.same(given, cfg)) {
				before = snapshot();
			}
			given = look;
			LookCode.copy(look, cfg);
		}
		say(pasted());
	}

	private void undo() {
		if (before != null) {
			LookCode.copy(before, cfg);
			before = null;
			say(undone());
		}
	}

	private void say(String what) {
		said = what;
		saidOf = snapshot();
		tell.accept(what);
	}

	private SkyLyricsConfig snapshot() {
		SkyLyricsConfig look = new SkyLyricsConfig();
		LookCode.copy(cfg, look);
		return look;
	}

	/** For tests: nothing to undo, as in a game just started. */
	static void forget() {
		before = null;
		given = null;
	}

	/** The row with the two buttons. */
	private static final class CodeRow extends Buttons {
		CodeRow(Button... buttons) {
			super(Tr.t("Look code"), invite(), buttons);
		}

		/** The search finds the row by its buttons too: "Copy look" isn't in its name. */
		@Override
		String searchText() {
			return super.searchText() + " " + Tr.t("Copy look") + " " + Tr.t("Paste look");
		}

		@Override
		String englishSearchText() {
			return super.englishSearchText() + " Copy look Paste look";
		}

		/**
		 * As wide as the widest of the texts that come and go under the name: with only the one that shows, a press that
		 * changed it could move the buttons to another line, away from the mouse that just pressed them.
		 */
		@Override
		int descWidth(Font font) {
			int widest = font.width(invite());
			for (String what : new String[] {copied(), pasted(), noCode(), undone()}) {
				widest = Math.max(widest, font.width(what));
			}
			return widest;
		}

		/** What a press did is told by itself each time, so the row's own words leave it out: it was said twice. */
		@Override
		String narratedDesc() {
			return invite();
		}
	}
}
