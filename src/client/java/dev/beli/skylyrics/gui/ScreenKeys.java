package dev.beli.skylyrics.gui;

import java.util.function.Consumer;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

/** Key decisions of the settings and library screens, kept free of the screens so they can be tested. */
final class ScreenKeys {
	private ScreenKeys() {
	}

	/** Whether GLFW's Ctrl modifier bit is set: the real Ctrl key, which on a Mac is not Cmd (GLFW_MOD_CONTROL is 2). */
	static boolean hasCtrlBit(int modifiers) {
		return (modifiers & 2) != 0;
	}

	/**
	 * The real Ctrl key, also on a Mac. On 1.21.9 and 1.21.10 KeyEvent.hasControlDown() is Cmd on a Mac (and there is no
	 * hasControlDownWithQuirk), so Ctrl+Tab would be the app switcher's Cmd+Tab; from 1.21.11 on, and in LegacyInput before 1.21.9, it is the real key.
	 */
	static boolean realCtrl(KeyEvent event) {
		//? if >=1.21.9 && <1.21.11 {
		/*return hasCtrlBit(event.modifiers());
		*///?} else {
		return event.hasControlDown();
		//?}
	}

	/** Keys that type a character on a keyboard: space, digits, punctuation and letters. */
	static boolean typesCharacter(int key) {
		//? if >=26.3 {
		/*// SDL scancodes: letters 4 to 29, digits 30 to 39, then space and punctuation up to 56, plus the extra key of
		// European keyboards ("<>", 100), like GLFW's 161 and 162 below
		return key >= 4 && key <= 39 || key >= 44 && key <= 56 || key == 100;
		*///?} else {
		// GLFW codes 32 to 96, plus 161 and 162
		return key >= 32 && key <= 96 || key == 161 || key == 162;
		//?}
	}

	/**
	 * Whether the library's own key closes it. A letter typed on the library starts a search, so a bound letter key
	 * (like N) closes only with Ctrl (Cmd on a Mac) held and Alt not: Ctrl+Alt is AltGr and Option is Alt, which type letters; Esc is the plain way out. Not while typing or when the key is still held from opening.
	 */
	static boolean libraryKeyCloses(boolean typing, boolean canSearch, int key, boolean ctrl, boolean alt, boolean heldFromOpen) {
		if (typing || heldFromOpen) {
			return false;
		}
		return ctrl && !alt || !canSearch || !typesCharacter(key);
	}

	/**
	 * The settings tab a key goes to, like tabs in a browser: Ctrl+Tab and Ctrl+Page Down the next (1), Ctrl+Shift+Tab and
	 * Ctrl+Page Up the one before (-1); 0 for any other key. Ctrl is the real Ctrl key, or the edit-shortcut key (Cmd on
	 * a Mac).
	 */
	static int tabStep(KeyEvent event) {
		if (!realCtrl(event) && !event.hasControlDownWithQuirk()) {
			return 0;
		}
		if (event.isCycleFocus()) {
			return event.hasShiftDown() ? -1 : 1;
		}
		if (event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_PAGEUP) {
			return -1;
		}
		return event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_PAGEDOWN ? 1 : 0;
	}

	/** Which way the keyboard focus moves: Shift reverses only Tab, the arrows go by their own direction. */
	static int focusDir(boolean cycleFocus, boolean shift, boolean up) {
		return cycleFocus ? (shift ? -1 : 1) : (up ? -1 : 1);
	}

	/** Modifier bits as GLFW (and so the key events) give them: Shift 1, Ctrl 2, Alt 4, Super 8. */
	static boolean shiftIn(int modifiers) {
		return (modifiers & 1) != 0;
	}

	static boolean altIn(int modifiers) {
		return (modifiers & 4) != 0;
	}

	/** The edit-shortcut key as Minecraft 1.21.9+ reads it from the event: Super (Cmd) on a Mac, Ctrl elsewhere. */
	static boolean editShortcutIn(int modifiers, boolean onMac) {
		return (modifiers & (onMac ? 8 : 2)) != 0;
	}

	/** The library's search text after pasting {@code clip}: odd spaces become one, and what typing would refuse is dropped. */
	static String libraryPasted(String query, String clip) {
		return SettingsSearch.pasted(query, clip);
	}

	/**
	 * The code of the letter a shortcut compares: on 26.3 the keycode of the letter the layout types
	 * ({@code event.shortcutKey()}), because {@code event.key()} is the scancode of the key's place; before it the GLFW key code.
	 */
	static final int LETTER_C;
	static final int LETTER_X;
	static final int LETTER_F;

	static {
		//? if >=26.3 {
		/*LETTER_C = com.mojang.blaze3d.platform.InputConstants.KEYCODE_C;
		LETTER_X = com.mojang.blaze3d.platform.InputConstants.KEYCODE_X;
		LETTER_F = com.mojang.blaze3d.platform.InputConstants.KEYCODE_F;
		*///?} else {
		LETTER_C = com.mojang.blaze3d.platform.InputConstants.KEY_C;
		LETTER_X = com.mojang.blaze3d.platform.InputConstants.KEY_X;
		LETTER_F = com.mojang.blaze3d.platform.InputConstants.KEY_F;
		//?}
	}

	/** Ctrl+C (0) or Ctrl+X (1) on the search box; -1 for any other key. {@code letter} is as for {@link #LETTER_C}. */
	static int copyOrCut(int letter, boolean ctrl, boolean shift, boolean alt) {
		// Like vanilla: Ctrl+Alt is AltGr (and Option on a Mac is Alt), which types letters
		return !ctrl || shift || alt ? -1 : letter == LETTER_C ? 0 : letter == LETTER_X ? 1 : -1;
	}

	/** The letter a shortcut compares, as {@link #LETTER_C} is: the layout's letter on 26.3, the key code before it. */
	static int shortcutLetter(KeyEvent event) {
		//? if >=26.3 {
		/*return event.shortcutKey();
		*///?} else {
		return event.key();
		//?}
	}

	/**
	 * Ctrl+C or Ctrl+X (Cmd on a Mac) in a search box (settings and song library) holding {@code query}: puts the text on
	 * {@code clipboard} and returns what the box holds after it (nothing after a cut); null for any other key. An empty
	 * box leaves the clipboard as it was.
	 */
	static @Nullable String copyOrCut(KeyEvent event, String query, Consumer<String> clipboard) {
		int copy = copyOrCut(shortcutLetter(event), event.hasControlDownWithQuirk(), event.hasShiftDown(), event.hasAltDown());
		if (copy < 0) {
			return null;
		}
		if (query.isEmpty()) {
			return query;
		}
		clipboard.accept(query);
		return copy == 1 ? "" : query;
	}

	/**
	 * Whether a press of mouse button {@code button} is the screen's own key (Open settings, Open song library) bound to
	 * that button, so that it closes the screen as the key does from the keyboard: the settings footer says "Button 4 or
	 * Esc to close". The left button never is: every control on the screens is clicked with it, so a key bound to it (odd,
	 * as it attacks too) leaves the clicks as clicks. The screens give the right button no job, so a key there closes them.
	 */
	static boolean closesOnMouse(@Nullable KeyMapping key, int button) {
		return button != ClickRescue.left() && onMouseButton(key, button);
	}

	/** Whether {@code key} is bound to mouse button {@code button}. */
	static boolean onMouseButton(@Nullable KeyMapping key, int button) {
		if (key == null) {
			return false;
		}
		//? if >=1.21.9 {
		return key.matchesMouse(new net.minecraft.client.input.MouseButtonEvent(0, 0, new net.minecraft.client.input.MouseButtonInfo(button, 0)));
		//?} else {
		/*return key.matchesMouse(button);
		*///?}
	}

	/** Whether the key is Ctrl+F, the settings search. {@code letter} is as for {@link #LETTER_C}. */
	static boolean isCtrlF(int letter, boolean ctrl, boolean shift, boolean alt) {
		return ctrl && !shift && !alt && letter == LETTER_F;
	}

	/** A typed character is ignored while the key that opened the library is still held: its repeats are not a search. */
	static boolean acceptsTypedChar(boolean heldFromOpen) {
		return !heldFromOpen;
	}
}
