package dev.beli.skylyrics.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The number that changes whenever Force Unicode Font or Japanese glyph variants does: widths and cuts cached before
 * that change are wrong after it, with no resource reload to say so. Made with a game that has just its two options.
 */
class GlyphModeTest {
	private Field instance;
	private Object before;

	@BeforeEach
	void rememberTheGame() throws Exception {
		for (Field f : Minecraft.class.getDeclaredFields()) {
			if (Modifier.isStatic(f.getModifiers()) && f.getType() == Minecraft.class) {
				f.setAccessible(true);
				instance = f;
			}
		}
		before = instance.get(null);
	}

	@AfterEach
	void putTheGameBack() throws Exception {
		instance.set(null, before);
	}

	private static <T> T make(Class<T> type) throws Exception {
		Class<?> unsafe = Class.forName("sun.misc.Unsafe");
		Field f = unsafe.getDeclaredField("theUnsafe");
		f.setAccessible(true);
		return type.cast(unsafe.getMethod("allocateInstance", Class.class).invoke(f.get(null), type));
	}

	private static void set(Object on, String name, Object value) throws Exception {
		Field f = on.getClass().getDeclaredField(name);
		f.setAccessible(true);
		f.set(on, value);
	}

	/** An option that reads {@code value}, as the game's own does. */
	@SuppressWarnings("unchecked")
	private static OptionInstance<Boolean> option(boolean value) throws Exception {
		OptionInstance<Boolean> option = make(OptionInstance.class);
		set(option, "value", value);
		return option;
	}

	private Options options(boolean forceUnicode, boolean japanese) throws Exception {
		Options options = make(Options.class);
		set(options, "forceUnicodeFont", option(forceUnicode));
		set(options, "japaneseGlyphVariants", option(japanese));
		return options;
	}

	private Minecraft game(Options options) throws Exception {
		Minecraft game = make(Minecraft.class);
		set(game, "options", options);
		instance.set(null, game);
		return game;
	}

	@Test
	void eachOptionHasItsOwnBit() throws Exception {
		game(options(false, false));
		assertEquals(0, GlyphMode.current());
		game(options(true, false));
		assertEquals(1, GlyphMode.current(), "Force Unicode Font");
		game(options(false, true));
		assertEquals(2, GlyphMode.current(), "Japanese glyph variants");
		game(options(true, true));
		assertEquals(3, GlyphMode.current(), "both");
	}

	@Test
	void everyCombinationIsAnotherNumber() throws Exception {
		Set<Integer> seen = new HashSet<>();
		for (boolean unicode : new boolean[] {false, true}) {
			for (boolean japanese : new boolean[] {false, true}) {
				game(options(unicode, japanese));
				assertTrue(seen.add(GlyphMode.current()), "unicode " + unicode + ", japanese " + japanese);
			}
		}
	}

	@Test
	void anOptionChangedInPlaceIsSeenAtOnce() throws Exception {
		Minecraft game = game(options(false, false));
		assertEquals(0, GlyphMode.current());
		set(game.options.forceUnicodeFont(), "value", true); // the options screen's toggle: same Options, same game
		assertEquals(1, GlyphMode.current());
		set(game.options.japaneseGlyphVariants(), "value", true);
		assertEquals(3, GlyphMode.current());
		set(game.options.forceUnicodeFont(), "value", false);
		assertEquals(2, GlyphMode.current());
		set(game.options.japaneseGlyphVariants(), "value", false);
		assertEquals(0, GlyphMode.current());
	}

	@Test
	void noGameYetIsZero() throws Exception {
		instance.set(null, null);
		assertEquals(0, GlyphMode.current());
	}

	@Test
	void aGameWithoutItsOptionsYetIsZero() throws Exception {
		game(null); // the game is made before its options are read
		assertEquals(0, GlyphMode.current());
	}

	@Test
	void aChangedModeIsNotTheNoGameNumber() throws Exception {
		instance.set(null, null);
		int none = GlyphMode.current();
		game(options(true, false));
		assertNotEquals(none, GlyphMode.current(), "a game with an option on must not read as no game");
	}
}
