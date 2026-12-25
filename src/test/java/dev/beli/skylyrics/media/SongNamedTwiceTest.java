package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * Arabic, Hebrew and Russian channels often name a video twice, "Artist - Song (Official Music Video) | الفنان - الأغنية": once in Latin
 * letters and once in their own. The song is looked up by the side the title starts with, which is the side the artist is read
 * from too; with both sides in it nothing is found. The real titles are from public video pages (2026-12-25).
 */
class SongNamedTwiceTest {
	private static void looksUp(String title, String artist, String searched) {
		Track t = TitleCleaner.clean(new Track(title, "Some Uploads", "", 0, "", "firefox"));
		assertEquals(artist, t.artist(), title);
		assertEquals(searched, TitleCleaner.forSearch(t.title()), title);
	}

	@Test
	void latinFirstThenArabicAfterABar() {
		looksUp("Balqees - Drama (Official Music Video) | بلقيس - دراما", "Balqees", "Drama");
		looksUp("Haifa Wehbe x Saint Levant - BAHIBEK (Official Music Video) | هيفاء وهبي & سانت ليڤانت - بحبك", "Haifa Wehbe x Saint Levant", "BAHIBEK");
		looksUp("Marwan Khoury - El Ana | مروان خوري - الأنا (  فيديو كليب حصري) | 2024", "Marwan Khoury", "El Ana");
		looksUp("Sabren Elnegily - Eenta Meen (Official Video Clip)| صابرين النجيلي - أنت مين (فيديو كليب حصري)", "Sabren Elnegily", "Eenta Meen");
		looksUp("Hanoda Princess - Marhab Bel Sheta (Official Music Video 2026) | هنوده☃️- مرحب بالشتاء🥶 ", "Hanoda Princess", "Marhab Bel Sheta");
		// an "I" for a bar, and a tag or a year between the two sides
		looksUp("TUL8TE, Saint Levant - Nano I تووليت، ساينت ليفانت - نانو (Official Music Video)", "TUL8TE, Saint Levant", "Nano");
		looksUp("Elissa - Halali | Official Music Video | اليسا - حلالي", "Elissa", "Halali");
		looksUp("Bahaa Sultan - Marthnash | Official Music Video 2024 | بهاء سلطان - مارتحناش", "Bahaa Sultan", "Marthnash");
		looksUp("Bahaa Sultan - Ana Mn Gherak | 2024 | بهاء سلطان - انا من غيرك (من فيلم الهوى سلطان)", "Bahaa Sultan", "Ana Mn Gherak");
		looksUp("Ahmed Batshan - Ba'ad Gheyabo (Official Music Video) [2020] | (أحمد بتشان– بعد غيابه (الكليب الرسمي", "Ahmed Batshan", "Ba'ad Gheyabo");
	}

	@Test
	void latinFirstThenArabicAfterASlashADashOrTheTag() {
		looksUp("Nancy Ajram - Bastafizzak (Official Music Video) / نانسي عجرم - بستفزك", "Nancy Ajram", "Bastafizzak");
		looksUp("Elissa - Krahni [Official Music Video] (2019) / اليسا - كرهني", "Elissa", "Krahni");
		looksUp("Rawan - Kan Ya Ma Kan (LYRICS) /روان - كان يا ما كان كلمات", "Rawan", "Kan Ya Ma Kan");
		looksUp("Amr Diab & Orange - Lola El Banat (Official Music Video) - عمرو دياب  واورنچ - لولا البنات", "Amr Diab & Orange", "Lola El Banat");
		looksUp("Haifa Wehbe - Nogha (Official Music Video) هيفاء وهبي - نوغا", "Haifa Wehbe", "Nogha");
		looksUp("Akhras x Wadih El Cheikh - ATARI (Official Music Video) أخرس ووديع الشيخ - أتاري", "Akhras x Wadih El Cheikh", "ATARI");
	}

	@Test
	void hebrewAndRussianToo() {
		looksUp("Noam Bettan - Michelle | Official Israeli entry | Eurovision Song Contest 2026 | נועם בתן - מישל", "Noam Bettan", "Michelle");
		looksUp("Beri Weber - BeLolkim - Official Music Video | באלקים - בערי - קליפ רשמי | (old music video)", "Beri Weber", "BeLolkim");
		looksUp("Made Up Band - Paper Moon (Official Video) | Выдуманная группа - Бумажная луна", "Made Up Band", "Paper Moon");
		looksUp("Made Up Band - Paper Moon / Выдуманная группа - Бумажная луна (Официальный клип)", "Made Up Band", "Paper Moon");
	}

	/** The other way round, with a slash, or with a year or a vowel mark ending the first side: a plain "| Latin" was cut already. */
	@Test
	void theirOwnLettersFirst() {
		looksUp("רביד פלוטניק - מוזיקה טובה / Ravid Plotnik - Good Music", "רביד פלוטניק", "מוזיקה טובה");
		looksUp("الحسن عادل - مات [2026] | Alhassan Adel - Maat", "الحسن عادل", "مات");
		looksUp("شيرين - تباعاً تباعاً | Sherine - Tebaa’n Tebaa’n 2026", "شيرين", "تباعاً تباعاً");
	}

	/** What says it is another recording may stand on the second side only: then nothing goes, as the sung song's lyrics don't fit it. */
	@Test
	void anotherRecordingStaysWhole() {
		for (String title : List.of("Kelma | رامى صبرى - كلمة كاريوكي", "Kelma / رامى صبرى - كلمة (ريمكس)", "Paper Moon | Группа - Песня (минус)", "Paper Moon | Karaoke | Группа - Песня",
				"Paper Moon | DJ Someone Remix | להקה - שיר", "Paper Moon | להקה - שיר (קאבר)", "Paper Moon | Группа - Песня (Sped Up)", "Paper Moon | موسيقى فقط")) {
			assertEquals(title, TitleCleaner.forSearch(title), title);
		}
		assertEquals("Paper Moon (Remix)", TitleCleaner.forSearch("Paper Moon (Remix) | Группа - Песня"));
	}

	/** One name that mixes the letters, or two songs' names, is no song named twice. */
	@Test
	void namesWithBothLettersStay() {
		for (String title : List.of("Love / Любовь", "Love - Любовь", "Bestseller Хит", "Paper Moon / Silver Docks - Part", "Привет / Hello", "Я и Ты / You And I", "Paper Moon | Silver Docks",
				"MASLA7JIYA/مصلحجية", "Hello Привет - Remix")) {
			assertEquals(title, TitleCleaner.forSearch(title), title);
		}
	}

	@Test
	void aLongTitleIsReadAtOnce() {
		for (String part : List.of(" | ", " / ", " - ", " I ", " ", "(", "[2020]", "a / ש - ", "| ب - ")) {
			String title = "Band - Song" + part.repeat(3000) + "فرقة - أغنية";
			assertTimeoutPreemptively(Duration.ofSeconds(2), () -> TitleCleaner.forSearch(TitleCleaner.clean(new Track(title, "", "", 0, "", "firefox")).title()));
			assertTimeoutPreemptively(Duration.ofSeconds(2), () -> TitleCleaner.sameSong(title, title + " "));
		}
	}
}
