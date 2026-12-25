package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * Video titles in Hebrew, Arabic and Russian say "official clip" in their own words, "(קליפ רשמי)", "(فيديو كليب)", "| Премьера
 * клипа": they aren't the song's name, and with them on it no lyrics are found. The tags are as real channels write them; names
 * with no real title at hand are made up.
 */
class VideoWordsOtherScriptsTest {
	private static void video(String title, String artist, String song) {
		video(title, artist, song, song);
	}

	/** A video's title in a browser: the band, the song shown, and the song looked up. */
	private static void video(String title, String artist, String shown, String searched) {
		Track t = TitleCleaner.clean(new Track(title, "Some Uploads", "", 0, "", "firefox"));
		assertEquals(artist, t.artist(), title);
		assertEquals(shown, t.title(), title);
		assertEquals(searched, TitleCleaner.forSearch(t.title()), title);
	}

	@Test
	void hebrewVideoWordsAreNotTheSongsName() {
		video("פול טראנק - אין מילים איתך (קליפ רשמי)", "פול טראנק", "אין מילים איתך"); // "words" in the song's own name stays
		video("הדג נחש - זמן להתעורר (קליפ רשמי)", "הדג נחש", "זמן להתעורר");
		video("שמחה פרידמן - מאיר בלילה (הקליפ הרשמי)", "שמחה פרידמן", "מאיר בלילה");
		video("עומר אדם - תל אביב (קליפ רשמי)", "עומר אדם", "תל אביב");
		video("עומר אדם - וואי לי - הקליפ הרשמי!", "עומר אדם", "וואי לי");
		video("עומר אדם - בן 32 (Prod. By Bleu) קליפ רשמי", "עומר אדם", "בן 32 (Prod. By Bleu)", "בן 32");
		video("להקת הדגמה - שיר בדוי | קליפ רשמי", "להקת הדגמה", "שיר בדוי");
		video("להקת הדגמה - שיר בדוי | הקליפ הרשמי", "להקת הדגמה", "שיר בדוי");
		video("להקת הדגמה - שיר בדוי [וידאו קליפ רשמי]", "להקת הדגמה", "שיר בדוי");
		video("להקת הדגמה - שיר בדוי (אודיו רשמי)", "להקת הדגמה", "שיר בדוי");
		video("להקת הדגמה - שיר בדוי (עם מילים)", "להקת הדגמה", "שיר בדוי");
		video("להקת הדגמה - שיר בדוי (מילים)", "להקת הדגמה", "שיר בדוי");
		video("להקת הדגמה - שיר בדוי (בהשתתפות זמרת בדויה)", "להקת הדגמה", "שיר בדוי (בהשתתפות זמרת בדויה)", "שיר בדוי");
	}

	@Test
	void arabicVideoWordsAreNotTheSongsName() {
		video("عمرو دياب - تملي معاك (فيديو كليب)", "عمرو دياب", "تملي معاك");
		video("فرقة وهمية - أغنية مخترعة (الفيديو الرسمي)", "فرقة وهمية", "أغنية مخترعة");
		video("فرقة وهمية - أغنية مخترعة (الكليب الرسمي)", "فرقة وهمية", "أغنية مخترعة");
		video("فرقة وهمية - أغنية مخترعة (حصرياً)", "فرقة وهمية", "أغنية مخترعة");
		video("فرقة وهمية - أغنية مخترعة (حصريا) | 2024", "فرقة وهمية", "أغنية مخترعة | 2024", "أغنية مخترعة");
		video("فرقة وهمية - أغنية مخترعة (مع الكلمات)", "فرقة وهمية", "أغنية مخترعة");
		video("فرقة وهمية - أغنية مخترعة [كلمات]", "فرقة وهمية", "أغنية مخترعة");
		video("فرقة وهمية - أغنية مخترعة | فيديو كليب", "فرقة وهمية", "أغنية مخترعة");
		video("فرقة وهمية - أغنية مخترعة فيديو كليب", "فرقة وهمية", "أغنية مخترعة");
		video("فرقة وهمية - أغنية مخترعة (بمشاركة مطربة وهمية)", "فرقة وهمية", "أغنية مخترعة (بمشاركة مطربة وهمية)", "أغنية مخترعة");
	}

	@Test
	void russianVideoWordsAreNotTheSongsName() {
		video("Zivert - Эгоистка | Премьера клипа", "Zivert", "Эгоистка");
		video("Макс Барских & Zivert — Bestseller | ПРЕМЬЕРА КЛИПА", "Макс Барских & Zivert", "Bestseller");
		video("Макс Барских & Zivert — Bestseller (Премьера клипа, 2021)", "Макс Барских & Zivert", "Bestseller");
		video("Выдуманная группа - Песня без имени (Официальный клип)", "Выдуманная группа", "Песня без имени");
		video("Выдуманная группа - Песня без имени (ОФИЦИАЛЬНОЕ ВИДЕО)", "Выдуманная группа", "Песня без имени");
		video("Выдуманная группа - Песня без имени (премьера песни)", "Выдуманная группа", "Песня без имени");
		video("Выдуманная группа - Песня без имени (Видеоклип)", "Выдуманная группа", "Песня без имени");
		video("Выдуманная группа - Песня без имени (текст песни)", "Выдуманная группа", "Песня без имени");
		video("Выдуманная группа - Песня без имени | Премьера песни 2024", "Выдуманная группа", "Песня без имени");
		video("Выдуманная группа - Песня без имени официальный клип", "Выдуманная группа", "Песня без имени");
		video("Баста - Сансара (при уч. Диана Арбенина, Скриптонит)", "Баста", "Сансара (при уч. Диана Арбенина, Скриптонит)", "Сансара");
		video("Выдуманная группа - Песня без имени (при участии Гостьи)", "Выдуманная группа", "Песня без имени (при участии Гостьи)", "Песня без имени");
	}

	/** "Song | Name" with the song in Hebrew, Arabic or Russian letters and only Latin ones after it: the artist again, or a translation. */
	@Test
	void theLatinNameAfterABarIsNotLookedUp() {
		video("אביתר בנאי - עד מחר | Evyatar Banai", "אביתר בנאי", "עד מחר | Evyatar Banai", "עד מחר");
		video("محمد عبده - الأماكن | Mohammed Abdu", "محمد عبده", "الأماكن | Mohammed Abdu", "الأماكن");
		video("Выдуманная группа - Песня | Made Up Band", "Выдуманная группа", "Песня | Made Up Band", "Песня");
		// both in Latin letters, or another recording after the bar: as before
		assertEquals("Paper Moon | Nova Lane", TitleCleaner.forSearch("Paper Moon | Nova Lane"));
		for (String other : List.of("שיר בדוי | DJ Someone Remix", "Песня | Karaoke", "Песня | Sped Up", "أغنية | Instrumental", "Песня | Cover by Someone")) {
			assertEquals(other, TitleCleaner.forSearch(other), other);
		}
	}

	/** What says it is another recording stays, as "(Karaoke Video)" and "(Remix)" do in English: the sung song's lyrics don't fit it. */
	@Test
	void anotherRecordingKeepsItsMark() {
		for (String tag : List.of("(קליפ קריוקי)", "(קריוקי עם מילים)", "(פלייבק עם מילים)", "(רמיקס - קליפ רשמי)", "(קאבר - קליפ רשמי)", "(караоке с текстом)",
				"(Ремикс, премьера клипа)", "(минус, текст песни)", "(кавер, видео)", "(كاريوكي مع الكلمات)", "(ريمكس - فيديو كليب)", "(הופעה חיה)", "(концерт)")) {
			video("Some Band - Song Name " + tag, "Some Band", "Song Name " + tag);
		}
	}

	/** The same letters as part of a name, or alone where they may be the song's name, stay. */
	@Test
	void namesWithTheseWordsStay() {
		video("זמר בדוי - מילים", "זמר בדוי", "מילים");
		video("זמר בדוי - עם מילים", "זמר בדוי", "עם מילים");
		video("זמר בדוי - קליפה (עם ישראל חי)", "זמר בדוי", "קליפה (עם ישראל חי)"); // "peel"; "the people of Israel live", not "with"
		video("Группа - Клип", "Группа", "Клип");
		video("Группа - Премьера", "Группа", "Премьера");
		video("Группа - Клипер (Аудиотория)", "Группа", "Клипер (Аудиотория)");
		video("فرقة - كلمات", "فرقة", "كلمات");
		// Outside a browser nothing is cut from what is shown
		assertEquals("שיר (קליפ רשמי)", TitleCleaner.clean(new Track("שיר (קליפ רשמי)", "זמר", "", 0, "", "spotify")).title());
	}

	/** One of these words with a year may be the song itself ("كلمات", "Премьера"), as "Madonna - Music 2000" is: only two of them are a tag. */
	@Test
	void aSongNamedLikeATagKeepsItsNameWithAYear() {
		video("ماجدة الرومي - كلمات 1991", "ماجدة الرومي", "كلمات 1991");
		video("Группа - Премьера 2024", "Группа", "Премьера 2024");
		video("זמר בדוי - מילים 2024", "זמר בדוי", "מילים 2024");
		video("Группа - Песня | Клип 2026", "Группа", "Песня"); // after a "|" the song has been named already
		video("להקת הדגמה - הקליפ הרשמי 2024", "Some Uploads", "להקת הדגמה");
	}

	/** "Without words" and the like say nobody sings: the sung song's lyrics don't belong to it. */
	@Test
	void aTrackWithoutTheSingingKeepsItsMark() {
		for (String tag : List.of("(בלי מילים)", "(ללא מילים)", "(אינסטרומנטלי, אודיו רשמי)", "(موسيقى بدون كلمات)", "(كاروكي مع الكلمات)", "(ريميكس - فيديو كليب)",
				"(инструментал, видео)", "(видео без слов)")) {
			video("Some Band - Song Name " + tag, "Some Band", "Song Name " + tag);
		}
		for (String other : List.of("Песня | Inst.", "Песня | Acappella", "שיר בדוי | Backing Track", "أغنية | Off Vocal")) {
			assertEquals(other, TitleCleaner.forSearch(other), other);
		}
	}

	/** Real titles whose tag has a sign in front of it, is longer, or is followed by the singer's name: no part of the tag is left. */
	@Test
	void aWholeTagGoesWithWhatJoinsItToTheSong() {
		video("ג׳ירפות - יש לי חור בלב בצורה שלך / קליפ רשמי", "ג׳ירפות", "יש לי חור בלב בצורה שלך");
		video("להקת הדגמה - שיר בדוי וידאו קליפ רשמי", "להקת הדגמה", "שיר בדוי");
		video("فرقة وهمية - أغنية مخترعة فيديو كليب الرسمي", "فرقة وهمية", "أغنية مخترعة");
		video("Andrey Allright - Альфонс. Премьера клипа", "Andrey Allright", "Альфонс");
		video("Бахтавар, Ильсия Бадретдинова - Моя Татарка Премьера клипа", "Бахтавар, Ильсия Бадретдинова", "Моя Татарка");
		// a bracket nobody closed doesn't take the song with it
		video("להקת הדגמה - (שיר בדוי (קליפ רשמי)", "להקת הדגמה", "(שיר בדוי");
		// the tag in front of the Latin name after the bar
		assertEquals("אם ירצה השם", TitleCleaner.forSearch("אם ירצה השם - הקליפ הרשמי | Simche Friedman - Im Yirtzeh Hashem"));
		assertEquals("יש לי טאטע", TitleCleaner.forSearch("יש לי טאטע הקליפ הרשמי | Ruli Dikman - Yesh Li Tatte"));
	}

	/** Real titles with the singer or the song once more in Latin letters, or a year, right after the tag's bracket: as after a "|". */
	@Test
	void theLatinNameAfterATagIsNotLookedUp() {
		video("חנן בן ארי - אם תרצי (קליפ רשמי) Hanan Ben Ari", "חנן בן ארי", "אם תרצי | Hanan Ben Ari", "אם תרצי");
		video("אבי אילסון - ארץ ישראל (קליפ רשמי) Avi Ilson - Eretz Israel Official Music Video", "אבי אילסון",
				"ארץ ישראל | Avi Ilson - Eretz Israel Official Music Video", "ארץ ישראל");
		video("لؤي - رضا أمي (فيديو كليب 2024) Luay - Rida Emmi", "لؤي", "رضا أمي | Luay - Rida Emmi", "رضا أمي");
		video("نصرت البدر ورعد الناصري - كشاخ المدينة ( حصريا 2024 ) Video Clip", "نصرت البدر ورعد الناصري", "كشاخ المدينة");
		video("Navai, MONA - Есенин (текст) 2024", "Navai, MONA", "Есенин | 2024", "Есенин");
		video("Татьяна Куртукова - Матушка (Официальный клип) Премьера 2024", "Татьяна Куртукова", "Матушка");
		// more than one such part
		video("איתי לוי - ניו יורק סיטי | NYC (קליפ רשמי) Itay Levi", "איתי לוי", "ניו יורק סיטי | NYC | Itay Levi", "ניו יורק סיטי");
		video("قصي حاتم - اليوم أنت (فيديو كليب حصري) | 2020 | Qusai Hatem - Alyoum Anta (Exclusive Video Clip)", "قصي حاتم",
				"اليوم أنت | 2020 | Qusai Hatem - Alyoum Anta", "اليوم أنت");
		assertEquals("Песня | Name | Karaoke", TitleCleaner.forSearch("Песня | Name | Karaoke"));
		// a guest, another recording, or no artist in front: as before
		video("Группа - Песня (клип) feat. Guest", "Группа", "Песня feat. Guest", "Песня");
		video("Группа - Песня (клип) Remix", "Группа", "Песня | Remix");
		video("שיר בדוי (קליפ רשמי) Made Up", "Some Uploads", "שיר בדוי Made Up");
	}

	@Test
	void aLongTitleOfTheseWordsIsReadAtOnce() {
		for (String word : List.of("קליפ ", "премьера ", "فيديو ", "(קליפ ", "| клипа ", "при уч. ")) {
			String title = "Band - " + word.repeat(400);
			assertTimeoutPreemptively(Duration.ofSeconds(2), () -> TitleCleaner.forSearch(TitleCleaner.clean(new Track(title, "", "", 0, "", "firefox")).title()));
		}
		assertTrue(TitleCleaner.sameSong("עד מחר | Evyatar Banai", "עד מחר"));
	}
}
