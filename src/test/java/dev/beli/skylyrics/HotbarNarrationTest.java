package dev.beli.skylyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.GameNarrator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.beli.skylyrics.gui.SkyLyricsScreen;

/**
 * What the Narrator hears when a key of the mod writes a message above the hotbar. The message shows the timing the way
 * the settings write it ("+0.10 s", "+0,10 сек." in Russian); the Narrator says the unit as a word, as it does for the
 * Timing setting itself, instead of a lone letter "s" or "сек".
 */
class HotbarNarrationTest {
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

	private Minecraft game;
	/** What shows above the hotbar: the game's Gui, or from 26.2 on its Hud. */
	private Object hotbar;

	@BeforeEach
	void game() throws Exception {
		HEARD.clear();
		game = make(Minecraft.class);
		Gui gui = make(Gui.class);
		hotbar = gui;
		for (Field f : Gui.class.getDeclaredFields()) {
			if (!Modifier.isStatic(f.getModifiers()) && f.getName().equals("hud")) {
				hotbar = make(f.getType());
				f.setAccessible(true);
				f.set(gui, hotbar);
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
			}
		}
	}

	private static <T> T make(Class<T> type) throws Exception {
		Class<?> unsafe = Class.forName("sun.misc.Unsafe");
		Field f = unsafe.getDeclaredField("theUnsafe");
		f.setAccessible(true);
		return type.cast(unsafe.getMethod("allocateInstance", Class.class).invoke(f.get(null), type));
	}

	/** The mod's own way of writing a message above the hotbar (a key turned the lyrics off, moved their timing). */
	private void tell(Component message) throws Exception {
		Method tell = SkyLyricsClient.class.getDeclaredMethod("tell", Minecraft.class, Component.class);
		tell.setAccessible(true);
		try {
			tell.invoke(null, game, message);
		} catch (InvocationTargetException e) {
			throw new AssertionError("tell threw", e.getCause());
		}
	}

	private String shown() throws Exception {
		Field f = hotbar.getClass().getDeclaredField("overlayMessageString");
		f.setAccessible(true);
		Object message = f.get(hotbar);
		assertNotNull(message, "nothing shows above the hotbar");
		return ((Component) message).getString();
	}

	/** Lyrics are late, pressed once for a song: its timing goes 0.10 s later. */
	private void lateOnce() throws Exception {
		tell(Component.translatable("skylyrics.timing.song", SkyLyricsScreen.seconds(100)));
	}

	@Test
	void theTimingKeysMessageIsSaidWithTheUnitAsAWord() throws Exception {
		String[][] languages = {
			{"en_us", "Timing for this song: +0.10 s", "Timing for this song: +0.10 seconds"},
			{"de_de", "Timing für diesen Song: +0,10 s", "Timing für diesen Song: +0,10 Sekunden"},
			{"ru_ru", "Синхронизация этой песни: +0,10 сек.", "Синхронизация этой песни: +0,10 секунды"},
			// Written number first, so a right-to-left game shows "+0.10 s" the right way round (TimingReadoutTest)
			{"he_il", "+0.10 s :תזמון לשיר הזה", "+0.10 שניות :תזמון לשיר הזה"},
		};
		for (String[] language : languages) {
			try (InLanguage in = InLanguage.of(language[0])) {
				HEARD.clear();
				lateOnce();
				assertEquals(language[1], shown(), language[0] + ": shown above the hotbar");
				assertEquals(List.of(language[2]), HEARD, language[0] + ": said");
			}
		}
	}

	@Test
	void aTimingBackAtZeroAndAnEarlyOneAreSaidAsWordsToo() throws Exception {
		try (InLanguage in = InLanguage.of("uk_ua")) {
			String seconds = Tr.t("seconds");
			tell(Component.translatable("skylyrics.timing.song", SkyLyricsScreen.seconds(0)));
			tell(Component.translatable("skylyrics.timing.song", SkyLyricsScreen.seconds(-1500)));
			String template = Tr.pattern("skylyrics.timing.song", "%s");
			assertEquals(List.of(String.format(java.util.Locale.ROOT, template, "0 " + seconds),
					String.format(java.util.Locale.ROOT, template, "-1,50 " + seconds)), HEARD);
		}
	}

	@Test
	void aMessageWithoutANumberIsSaidAsItShows() throws Exception {
		try (InLanguage in = InLanguage.of("en_us")) {
			tell(Component.translatable("skylyrics.lyrics.off"));
			tell(Component.translatable("skylyrics.timing.none"));
			assertEquals(List.of("Lyrics off", "No song playing"), HEARD);
			assertEquals("No song playing", shown());
		}
	}
}
