package dev.beli.skylyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.SharedConstants;
import net.minecraft.client.GameNarrator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The mod's pop-ups in the game's own pop-up list: one of a kind takes the place of the one before, never one of another
 * kind. Before, all of them took the place of Minecraft's periodic notices: the update news and "can't read your music
 * player", coming at once on a slow start, left only the second on screen (both were still read out).
 */
class PopUpsTest {
	private static final Component UPDATE_TITLE = Component.literal("SkyLyrics 9.9 is out");
	private static final Component UPDATE_BODY = Component.literal("Get it from the GitHub page");
	private static final Component PLAYER_TITLE = Component.literal("SkyLyrics can't read your music player");
	private static final Component PLAYER_BODY = Component.literal("Open the settings (J) → Music to see why");

	/** What the Narrator was handed, in order. */
	static final List<String> HEARD = new ArrayList<>();

	/** The game's Narrator, made without its constructor (that starts the computer's speech): it writes down what it gets. */
	static final class Heard extends GameNarrator {
		private Heard() {
			super(null);
		}

		// 1.21.6 and newer
		public void saySystemNow(Component words) {
			HEARD.add(words.getString());
		}

		public void saySystemQueued(Component words) {
			HEARD.add(words.getString());
		}

		// 1.21.5 and older
		public void sayNow(Component words) {
			HEARD.add(words.getString());
		}

		public void say(Component words) {
			HEARD.add(words.getString());
		}
	}

	/** A font with every letter 6 px wide and no line breaks: a pop-up measures its words when it is made. */
	static final class TestFont extends Font {
		TestFont() {
			//? if >=1.21.9 {
			super(null);
			//?} else {
			/*super(id -> null, false);
			*///?}
		}

		@Override
		public int width(String text) {
			return 6 * text.codePointCount(0, text.length());
		}

		@Override
		public int width(FormattedText text) {
			return width(text.getString());
		}

		@Override
		public int width(FormattedCharSequence text) {
			int[] letters = {0};
			text.accept((i, style, codePoint) -> {
				letters[0]++;
				return true;
			});
			return 6 * letters[0];
		}

		@Override
		public List<FormattedCharSequence> split(FormattedText text, int width) {
			return List.of(FormattedCharSequence.forward(text.getString(), Style.EMPTY));
		}
	}

	private Minecraft game;
	/** The game's pop-up list (ToastManager, ToastComponent on 1.21.1), with its queue of pop-ups waiting to show. */
	private Object toasts;
	private Deque<?> waiting;
	private Field instance;
	private Object gameBefore;

	@BeforeAll
	static void bootstrap() {
		// A pop-up's sounds (sliding in and out) are the game's registered sounds
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@BeforeEach
	void game() throws Exception {
		HEARD.clear();
		game = make(Minecraft.class);
		Class<?> listType = toastListType();
		toasts = make(listType);
		for (Field f : listType.getDeclaredFields()) {
			if (Modifier.isStatic(f.getModifiers())) {
				continue;
			}
			f.setAccessible(true);
			if (f.getType() == List.class) {
				f.set(toasts, new ArrayList<>());
			} else if (f.getType() == BitSet.class) {
				f.set(toasts, new BitSet());
			} else if (f.getType() == Deque.class) {
				waiting = new ArrayDeque<>();
				f.set(toasts, waiting);
			} else if (f.getType() == Set.class) {
				f.set(toasts, new HashSet<>());
			}
		}
		// The list is the game's up to 26.1, its Gui's from 26.2 on
		Gui gui = make(Gui.class);
		for (Field f : Gui.class.getDeclaredFields()) {
			if (!Modifier.isStatic(f.getModifiers()) && f.getType() == listType) {
				f.setAccessible(true);
				f.set(gui, toasts);
			}
		}
		for (Field f : Minecraft.class.getDeclaredFields()) {
			if (Modifier.isStatic(f.getModifiers())) {
				continue;
			}
			if (f.getType() == GameNarrator.class) {
				f.setAccessible(true);
				f.set(game, make(Heard.class));
			} else if (f.getType() == Gui.class) {
				f.setAccessible(true);
				f.set(game, gui);
			} else if (f.getType() == listType) {
				f.setAccessible(true);
				f.set(game, toasts);
			} else if (f.getType() == Font.class && f.getName().equals("font")) {
				f.setAccessible(true);
				f.set(game, new TestFont());
			}
		}
		// A pop-up measures its words with the font of Minecraft.getInstance()
		instance = Minecraft.class.getDeclaredField("instance");
		instance.setAccessible(true);
		gameBefore = instance.get(null);
		instance.set(null, game);
	}

	@AfterEach
	void noGameLeftBehind() throws Exception {
		instance.set(null, gameBefore);
	}

	/** The type of the game's pop-up list: what SystemToast.addOrUpdate puts a pop-up in. */
	private static Class<?> toastListType() {
		for (Method m : SystemToast.class.getMethods()) {
			if (m.getName().equals("addOrUpdate")) {
				return m.getParameterTypes()[0];
			}
		}
		throw new AssertionError("no SystemToast.addOrUpdate");
	}

	private static <T> T make(Class<T> type) throws Exception {
		Class<?> unsafe = Class.forName("sun.misc.Unsafe");
		Field f = unsafe.getDeclaredField("theUnsafe");
		f.setAccessible(true);
		return type.cast(unsafe.getMethod("allocateInstance", Class.class).invoke(f.get(null), type));
	}

	/** The pop-up of this kind on screen or waiting for its turn, or null. */
	private Object shown(SkyLyricsClient.Pop kind) throws Exception {
		return shown(kind.id);
	}

	private Object shown(SystemToast.SystemToastId id) throws Exception {
		Method find = toasts.getClass().getMethod("getToast", Class.class, Object.class);
		try {
			return find.invoke(toasts, SystemToast.class, id);
		} catch (InvocationTargetException e) {
			throw new AssertionError("getToast threw", e.getCause());
		}
	}

	@Test
	void theUpdateNewsAndTheMusicPlayerPopUpBothShow() throws Exception {
		SkyLyricsClient.toast(game, SkyLyricsClient.Pop.UPDATE, UPDATE_TITLE, UPDATE_BODY);
		SkyLyricsClient.toast(game, SkyLyricsClient.Pop.PLAYER, PLAYER_TITLE, PLAYER_BODY);
		assertEquals(2, waiting.size(), "both pop-ups wait for their turn on screen");
		Object update = shown(SkyLyricsClient.Pop.UPDATE);
		Object player = shown(SkyLyricsClient.Pop.PLAYER);
		assertNotNull(update, "the update news is still there");
		assertNotNull(player);
		assertNotSame(update, player, "the music player's words didn't go into the update's pop-up");
		assertEquals(List.of(UPDATE_TITLE.getString() + ", " + UPDATE_BODY.getString(),
				PLAYER_TITLE.getString() + ", " + PLAYER_BODY.getString()), HEARD, "both read out, in turn");
	}

	@Test
	void noKindTakesThePlaceOfAnother() throws Exception {
		for (SkyLyricsClient.Pop first : SkyLyricsClient.Pop.values()) {
			for (SkyLyricsClient.Pop second : SkyLyricsClient.Pop.values()) {
				if (first == second) {
					continue;
				}
				waiting.clear();
				SkyLyricsClient.toast(game, first, Component.literal("first"), Component.literal("one"));
				SkyLyricsClient.toast(game, second, Component.literal("second"), Component.literal("two"));
				assertEquals(2, waiting.size(), first + " then " + second);
			}
		}
	}

	@Test
	void minecraftsOwnPeriodicNoticeStaysToo() throws Exception {
		// The game's own notices (the play-time ones some countries show) use this place
		SystemToast.addOrUpdate(cast(toasts), SystemToast.SystemToastId.PERIODIC_NOTIFICATION, Component.literal("Minecraft"),
				Component.literal("You have played for 1 hour"));
		SkyLyricsClient.toast(game, SkyLyricsClient.Pop.PLAYER, PLAYER_TITLE, PLAYER_BODY);
		assertEquals(2, waiting.size());
		assertNotNull(shown(SystemToast.SystemToastId.PERIODIC_NOTIFICATION));
	}

	@Test
	void aPopUpOfTheSameKindTakesThePlaceOfTheOneBefore() throws Exception {
		// The music player's pop-up when its reason changes: the internet went down after it said the player can't be read
		SkyLyricsClient.toast(game, SkyLyricsClient.Pop.PLAYER, PLAYER_TITLE, PLAYER_BODY);
		Object before = shown(SkyLyricsClient.Pop.PLAYER);
		SkyLyricsClient.toast(game, SkyLyricsClient.Pop.PLAYER, Component.literal("SkyLyrics can't reach the internet or Spotify"),
				PLAYER_BODY);
		assertEquals(1, waiting.size(), "one pop-up, with the new words");
		assertEquals(before, shown(SkyLyricsClient.Pop.PLAYER));
	}

	//? if >=1.21.2 {
	private static net.minecraft.client.gui.components.toasts.ToastManager cast(Object toasts) {
		return (net.minecraft.client.gui.components.toasts.ToastManager) toasts;
	}
	//?} else {
	/*private static net.minecraft.client.gui.components.toasts.ToastComponent cast(Object toasts) {
		return (net.minecraft.client.gui.components.toasts.ToastComponent) toasts;
	}
	*///?}
}
