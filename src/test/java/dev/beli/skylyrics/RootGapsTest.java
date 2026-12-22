package dev.beli.skylyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import dev.beli.skylyrics.lyrics.LyricLine;
import dev.beli.skylyrics.lyrics.Lyrics;
import dev.beli.skylyrics.media.Track;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Gaps a mutation sweep of the root package found: what no other test of these small classes pinned down. */
class RootGapsTest {
	private String languageWas;
	private Language before;

	@BeforeEach
	void setUp() throws Exception {
		languageWas = Formats.testLanguage;
		before = Language.getInstance();
		clearMade();
	}

	@AfterEach
	void tearDown() throws Exception {
		Formats.testLanguage = languageWas;
		Language.inject(before);
		clearMade();
	}

	private static void clearMade() throws Exception {
		Field made = Formats.class.getDeclaredField("MADE");
		made.setAccessible(true);
		Arrays.fill((Object[]) made.get(null), null);
		Field count = Formats.class.getDeclaredField("madeCount");
		count.setAccessible(true);
		count.setInt(null, 0);
	}

	/** The game's language with only these lang entries, as a lang file would have them. */
	private static void speaking(Map<String, String> texts) {
		Language was = Language.getInstance();
		Language.inject(new Language() {
			@Override
			public String getOrDefault(String key, String fallback) {
				return texts.getOrDefault(key, fallback);
			}

			@Override
			public boolean has(String key) {
				return texts.containsKey(key);
			}

			@Override
			public boolean isDefaultRightToLeft() {
				return false;
			}

			@Override
			public FormattedCharSequence getVisualOrder(FormattedText text) {
				return was.getVisualOrder(text);
			}
		});
	}

	// Formats

	@Test
	void unitsWithoutALangTextAreWrittenInEnglish() {
		speaking(Map.of());
		Formats.testLanguage = "en_us";
		assertEquals("+0.25 s", Formats.seconds("%+.2f", 0.25));
		assertEquals("40%", Formats.percent(40));
		assertEquals("0.50 s", Formats.seconds("%.2f", 0.5));
		assertEquals("7%", Formats.percent(7));
	}

	@Test
	void aLangTextsUnitIsWrittenAroundTheNumber() {
		speaking(Map.of("skylyrics.format.seconds", "%s сек.", "skylyrics.format.percent", "%s %%"));
		Formats.testLanguage = "ru_ru";
		assertEquals("+0,25 сек.", Formats.seconds("%+.2f", 0.25));
		assertEquals("40 %", Formats.percent(40));
	}

	@Test
	void whatAUnitWritesAfterTheNumberIsTheNarratorsWord() {
		speaking(Map.of());
		assertEquals(" s", Formats.afterNumber(Formats.SECONDS));
		assertEquals("%", Formats.afterNumber(Formats.PERCENT));
		speaking(Map.of("skylyrics.format.seconds", "%s сек.", "skylyrics.format.percent", "%s %%"));
		assertEquals(" сек.", Formats.afterNumber(Formats.SECONDS));
		assertEquals(" %", Formats.afterNumber(Formats.PERCENT));
		// A unit that goes before the number leaves nothing to say after it
		speaking(Map.of("skylyrics.format.x", "~%s"));
		assertEquals("", Formats.afterNumber(new Formats.Unit("skylyrics.format.x", "~%s")));
		assertEquals("", Formats.afterNumber(new Formats.Unit("skylyrics.format.nothing", "$%s")));
	}

	@Test
	void aUnitTextThatCannotBeFilledInFallsBackToTheEnglishOne() {
		// "%d" can't take the number's text: the English unit is used, not an error on every frame
		speaking(Map.of("skylyrics.format.seconds", "%d s", "skylyrics.format.percent", "%d%%"));
		Formats.testLanguage = "en_us";
		assertEquals("+0.25 s", Formats.seconds("%+.2f", 0.25));
		assertEquals("40%", Formats.percent(40));
	}

	@Test
	void textsMadeForOnePatternAreNeverGivenForAnother() {
		Formats.testLanguage = "en_us";
		// Many patterns of the one number: some share a probe path in the table, none may get another's text
		for (int i = 0; i < 40; i++) {
			String pattern = "%.2f" + "x".repeat(i);
			assertEquals("1.25" + "x".repeat(i), Formats.number(pattern, 1.25));
		}
		for (int i = 39; i >= 0; i--) {
			String pattern = "%.2f" + "x".repeat(i);
			assertEquals("1.25" + "x".repeat(i), Formats.number(pattern, 1.25));
		}
	}

	@Test
	void theTextsMadeAreEmptiedWhenThreeQuartersFull() {
		Formats.testLanguage = "en_us";
		String first = Formats.number("%.3f", 0.001);
		// 48 texts fill three quarters of the 64 slots: all still kept, the first among them
		for (int i = 1; i < 48; i++) {
			Formats.number("%.3f", 0.001 + i);
		}
		assertSame(first, Formats.number("%.3f", 0.001));
		// The next one empties the table before it is kept
		Formats.number("%.3f", 0.001 + 48);
		String again = Formats.number("%.3f", 0.001);
		assertEquals(first, again);
		assertNotSame(first, again);
	}

	@Test
	void anEmptyedTableIsFilledAgainFromItsFirstText() {
		Formats.testLanguage = "en_us";
		for (int i = 0; i < 49; i++) {
			Formats.number("%.3f", 0.001 + i);
		}
		// Only the last text made since the table was emptied is kept now
		String last = Formats.number("%.3f", 0.001 + 48);
		assertSame(last, Formats.number("%.3f", 0.001 + 48));
		String one = Formats.number("%.3f", 0.001);
		assertSame(one, Formats.number("%.3f", 0.001));
	}

	@Test
	void theLanguagesCompanionTextsAreSeparate() {
		// The same number in two languages is two texts, kept side by side
		Formats.testLanguage = "de_de";
		String de = Formats.number("%.2f", 1.5);
		Formats.testLanguage = "en_us";
		String en = Formats.number("%.2f", 1.5);
		assertEquals("1,50", de);
		assertEquals("1.50", en);
		Formats.testLanguage = "de_de";
		assertEquals("1,50", Formats.number("%.2f", 1.5));
	}

	@Test
	void theClockFollowsTheGameLanguageExceptInPlacelessEnglish() {
		java.util.Locale computer = java.util.Locale.getDefault(java.util.Locale.Category.FORMAT);
		Formats.testLanguage = "de_de";
		assertEquals(java.util.Locale.forLanguageTag("de-DE"), Formats.clockLocale());
		Formats.testLanguage = "fr_ca";
		assertEquals(java.util.Locale.forLanguageTag("fr-CA"), Formats.clockLocale());
		for (String code : new String[] {"en_us", "en_pt", "en_ud"}) {
			Formats.testLanguage = code;
			assertEquals(computer, Formats.clockLocale(), code);
		}
		// A language Java has no times for follows the computer
		Formats.testLanguage = "tlh_aa";
		assertEquals(computer, Formats.clockLocale());
		Formats.testLanguage = "en_gb";
		assertEquals(java.util.Locale.forLanguageTag("en-GB"), Formats.clockLocale());
	}

	@Test
	void pirateSpeakIsEnglishAndOtherCodesKeepTheirPlace() {
		assertEquals(java.util.Locale.ENGLISH, Formats.locale("en_pt"));
		assertEquals(java.util.Locale.forLanguageTag("en-UD"), Formats.locale("en_ud"));
		assertEquals(java.util.Locale.forLanguageTag("pt-PT"), Formats.locale("pt_pt"));
	}

	@Test
	void aLanguageSwitchIsSeenAtOnce() {
		Formats.testLanguage = "de_de";
		assertEquals("1,5", Formats.number("%.1f", 1.5));
		Formats.testLanguage = "en_us";
		assertEquals("1.5", Formats.number("%.1f", 1.5));
		assertEquals(java.util.Locale.getDefault(java.util.Locale.Category.FORMAT), Formats.clockLocale());
		Formats.testLanguage = "de_de";
		assertEquals(java.util.Locale.GERMANY, Formats.clockLocale());
	}

	// Input handling

	@Test
	void clicksOfOneTickAddUp() {
		AttackPress attack = new AttackPress();
		attack.clicked(1);
		attack.clicked(0);
		assertTrue(attack.pressed(true, false), "a later empty look does not erase the click");
	}

	@Test
	void aKeyHeldUnderAScreenIsNotRememberedAsHeld() {
		AttackPress attack = new AttackPress();
		assertFalse(attack.pressed(false, true));
		// The screen closes with the key still down and the game swings: the world never saw the key down, so it is a fresh press
		attack.clicked(1);
		assertTrue(attack.pressed(true, true));
	}

	@Test
	void aKeyAtZeroIsAskedAbout() {
		assertTrue(ClosedByKey.asksKeyboard(true, 0));
	}

	// Track change

	@Test
	void aNewSongSetsItsStepsGoingInOrder() {
		List<String> order = new ArrayList<>();
		SkyLyricsClient.trackChanged(null, () -> order.add("cover"), () -> order.add("heard"), () -> order.add("lyrics"),
				() -> order.add("flash"));
		assertEquals(List.of("cover", "heard", "lyrics", "flash"), order);
	}

	@Test
	void aFailedSongStepLogsNoHomeFolderOrToken() {
		// A cover the player gives as a file path that can't be a path says the whole path in its error
		Runnable broken = () -> {
			throw new java.nio.file.InvalidPathException("/home/zedsecret/Music/a?b.jpg token=abcdefgh12345", "Illegal char <?>");
		};
		try (LogCapture log = new LogCapture()) {
			SkyLyricsClient.trackChanged(null, broken, () -> { }, () -> { }, () -> { });
			List<String> warnings = log.lines().stream().filter(l -> l.startsWith("WARN")).toList();
			assertEquals(1, warnings.size(), log.lines().toString());
			assertTrue(warnings.get(0).contains("'cover'") && warnings.get(0).contains("Illegal char"), warnings.get(0));
			assertFalse(warnings.get(0).contains("zedsecret") || warnings.get(0).contains("abcdefgh12345"), warnings.get(0));
		}
	}

	// Tr

	@Test
	void aTranslatedTextIsRememberedWithItsEnglishButOnlyWithoutArguments() throws Exception {
		try (InLanguage in = InLanguage.of("de_de")) {
			assertEquals("Anzeige", Tr.t("Display"));
			assertEquals("Display", Tr.english("Anzeige"));
			assertEquals("5 Blöcke", Tr.t("%s blocks", 5));
			assertEquals("5 Blöcke", Tr.english("5 Blöcke"), "a text with numbers filled in is not looked up by its English");
		}
	}

	@Test
	void aTextTheLanguageHasNoKeyForIsTheEnglishOneFilledIn() throws Exception {
		try (InLanguage in = InLanguage.of("de_de")) {
			assertEquals("Zzz unwritten text", Tr.t("Zzz unwritten text"));
			assertEquals("Zzz 5 unwritten text", Tr.t("Zzz %s unwritten text", 5));
			assertEquals("Zzz unwritten text", Tr.english("Zzz unwritten text"));
		}
	}

	@Test
	void aTextWithArgumentsHasThemFilledInFromTheLangFile() throws Exception {
		try (InLanguage in = InLanguage.of("fr_fr")) {
			assertEquals("12 blocs", Tr.t("%s blocks", 12));
		}
	}

	@Test
	void aNameAndItsValueAreJoinedAsTheLanguageWritesThem() {
		speaking(Map.of("skylyrics.format.label", "%s : %s"));
		assertEquals("Réglages : K", Tr.label("Réglages", "K"));
		speaking(Map.of());
		assertEquals("Settings: K", Tr.label("Settings", "K"));
	}

	@Test
	void aLabelTextThatCannotBeFilledInIsJoinedWithAColon() {
		speaking(Map.of("skylyrics.format.label", "%d: %d"));
		assertEquals("Settings: K", Tr.label("Settings", "K"));
	}

	// SayLine

	private static final Lyrics LINES = new Lyrics(List.of(new LyricLine(0, "  Padded words  ")), true, false);

	@Test
	void aSungLineIsSaidWithoutItsPadding() throws Exception {
		Track song = new Track("Paper Moon", "Nova Lane", "", 180_000, "", "spotify");
		try (InLanguage in = InLanguage.of("en_us")) {
			assertEquals("Padded words. Paper Moon by Nova Lane", SayLine.phrase(true, song, LINES, 1_000).getString());
		}
	}

	@Test
	void aSongWithAnArtistAndNoTitleIsStillASong() throws Exception {
		Track song = new Track("", "Nova Lane", "", 180_000, "", "spotify");
		try (InLanguage in = InLanguage.of("en_us")) {
			assertEquals("Padded words. Nova Lane", SayLine.phrase(true, song, LINES, 1_000).getString());
		}
	}

	// Operating system

	@Test
	void theOperatingSystemIsRecognisedByItsNameWhateverTheCase() {
		String was = System.getProperty("os.name");
		try {
			System.setProperty("os.name", "Windows 11");
			assertTrue(SkyLyricsClient.windows());
			assertFalse(SkyLyricsClient.mac());
			System.setProperty("os.name", "WINDOWS 10");
			assertTrue(SkyLyricsClient.windows());
			System.setProperty("os.name", "Winter OS");
			assertFalse(SkyLyricsClient.windows());
			System.setProperty("os.name", "Linux on Windows");
			assertFalse(SkyLyricsClient.windows());
			System.setProperty("os.name", "Mac OS X");
			assertTrue(SkyLyricsClient.mac());
			assertFalse(SkyLyricsClient.windows());
			System.setProperty("os.name", "MacOS");
			assertTrue(SkyLyricsClient.mac());
			System.setProperty("os.name", "Linux");
			assertFalse(SkyLyricsClient.mac());
			assertFalse(SkyLyricsClient.windows());
		} finally {
			if (was == null) {
				System.clearProperty("os.name");
			} else {
				System.setProperty("os.name", was);
			}
		}
	}

	@Test
	void aFailingCleanUpOfTheOldWorldDoesNotStopTheJoin() throws Exception {
		java.util.concurrent.atomic.AtomicBoolean joined = new java.util.concurrent.atomic.AtomicBoolean();
		WorldLeave leave = new WorldLeave(() -> {
			throw new IllegalStateException("clean-up of the old world failed");
		});
		leave.left();
		try {
			leave.joined(() -> joined.set(true));
			assertTrue(joined.get());
		} finally {
			forgetGuardErrors(); // the guard sits out "leaving a world" for 5 s after it threw: not for the next test
		}
	}

	private static void forgetGuardErrors() throws Exception {
		Field shared = dev.beli.skylyrics.util.Guard.class.getDeclaredField("SHARED");
		shared.setAccessible(true);
		Object guard = shared.get(null);
		Field states = dev.beli.skylyrics.util.Guard.class.getDeclaredField("states");
		states.setAccessible(true);
		((Map<?, ?>) states.get(guard)).clear();
	}

	// Mutants FM01, FM02, KP09, SC22 (TR24 is equal to the real code: see the commit message)

	/** Runs with Minecraft.getInstance() a game whose language manager has this language picked, then puts the old game back. */
	private static String gameLanguageWhenPicked(String picked) throws Exception {
		Field instance = net.minecraft.client.Minecraft.class.getDeclaredField("instance");
		instance.setAccessible(true);
		Object was = instance.get(null);
		try {
			net.minecraft.client.Minecraft game = make(net.minecraft.client.Minecraft.class);
			net.minecraft.client.resources.language.LanguageManager manager =
					make(net.minecraft.client.resources.language.LanguageManager.class);
			for (Field f : manager.getClass().getDeclaredFields()) {
				if (f.getType() == String.class && !java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
					f.setAccessible(true);
					f.set(manager, picked);
				}
			}
			for (Field f : net.minecraft.client.Minecraft.class.getDeclaredFields()) {
				if (f.getType() == net.minecraft.client.resources.language.LanguageManager.class
						&& !java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
					f.setAccessible(true);
					f.set(game, manager);
				}
			}
			assertEquals(picked, manager.getSelected(), "the stand-in game answers with the picked language");
			Formats.testLanguage = null;
			instance.set(null, game);
			return Formats.gameLanguage();
		} finally {
			instance.set(null, was);
		}
	}

	private static <T> T make(Class<T> type) throws Exception {
		Class<?> unsafe = Class.forName("sun.misc.Unsafe");
		Field f = unsafe.getDeclaredField("theUnsafe");
		f.setAccessible(true);
		return type.cast(unsafe.getMethod("allocateInstance", Class.class).invoke(f.get(null), type));
	}

	@Test
	void aBlankGameLanguageIsEnglishNotTheBlankCodeNorAnotherLanguage() throws Exception {
		assertEquals("en_us", gameLanguageWhenPicked(""));
		assertEquals("en_us", gameLanguageWhenPicked("  "));
		assertEquals("de_de", gameLanguageWhenPicked("de_de"));
	}

	@Test
	void aHeldSteppingKeyIsDownForTheNextLook() {
		KeyPresses k = KeyPresses.of("lyrics_late");
		assertEquals(2, k.acts(2, true));
		// The key is still down at the next look: a repeat click is no fresh press
		assertFalse(k.fires(1, true));
	}

	@Test
	void lyricsOnMeansSomeoneIsLooking() throws Exception {
		Field instance = dev.beli.skylyrics.config.SkyLyricsConfig.class.getDeclaredField("instance");
		instance.setAccessible(true);
		Object was = instance.get(null);
		java.lang.reflect.Method looking = SkyLyricsClient.class.getDeclaredMethod("anyoneLooking");
		looking.setAccessible(true);
		try {
			dev.beli.skylyrics.config.SkyLyricsConfig cfg = new dev.beli.skylyrics.config.SkyLyricsConfig();
			instance.set(null, cfg);
			cfg.enabled = true;
			assertTrue((boolean) looking.invoke(null), "Lyrics on");
			cfg.enabled = false;
			assertFalse((boolean) looking.invoke(null), "Lyrics off, no screen of ours open");
		} finally {
			instance.set(null, was);
		}
	}
}
