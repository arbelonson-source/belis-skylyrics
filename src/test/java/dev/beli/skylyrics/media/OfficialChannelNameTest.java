package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;

import org.junit.jupiter.api.Test;

/**
 * "The official channel" in Hebrew, Arabic or Russian behind a singer's name is no part of the name, as "Official" in English isn't:
 * with it on, "Song - Singer" on the singer's own channel was read as a song by "Song", and a title with no dash showed the channel
 * as the singer. The channel names are real ones' forms (2026-12-25), most with made-up names.
 */
class OfficialChannelNameTest {
	private static void reads(String title, String channel, String artist, String song) {
		Track t = TitleCleaner.clean(new Track(title, channel, "", 0, "", "firefox"));
		assertEquals(artist + " | " + song, t.artist() + " | " + t.title(), title + " @ " + channel);
	}

	@Test
	void theChannelIsTheSinger() {
		reads("שיר בדוי", "זמר בדוי - הערוץ הרשמי", "זמר בדוי", "שיר בדוי");
		reads("שיר בדוי", "זמר בדוי הערוץ הרשמי", "זמר בדוי", "שיר בדוי");
		reads("שיר בדוי", "זמר בדוי -הערוץ הרשמי", "זמר בדוי", "שיר בדוי");
		reads("שיר בדוי", "\u202Bזמר בדוי (הערוץ הרשמי)\u202C\u200E", "זמר בדוי", "שיר בדוי");
		reads("שיר בדוי", "זמר בדוי - העמוד הרשמי", "זמר בדוי", "שיר בדוי");
		reads("أغنية مخترعة", "مطرب وهمي - القناة الرسمية", "مطرب وهمي", "أغنية مخترعة");
		reads("أغنية مخترعة", "مطرب وهمي | القناه الرسميه", "مطرب وهمي", "أغنية مخترعة");
		reads("Песня без имени", "Выдуманная группа - Официальный канал", "Выдуманная группа", "Песня без имени");
		reads("Песня без имени", "Выдуманная группа -- официальный канал", "Выдуманная группа", "Песня без имени");
		reads("Песня без имени", "Выдуманная группа (Официальный канал)", "Выдуманная группа", "Песня без имени");
		// in front of the name in Latin letters, and twice for two singers
		reads("שיר בדוי", "זמר בדוי הערוץ הרשמי Made Up Singer", "זמר בדוי Made Up Singer", "שיר בדוי");
		reads("שיר בדוי", "זמר בדוי - הערוץ הרשמי ו-זמרת אחרת - הערוץ הרשמי", "זמר בדוי ו-זמרת אחרת", "שיר בדוי");
	}

	@Test
	void theSongBeforeTheSingerOnTheirOwnChannel() {
		reads("קעקוע של כאב - עוזי פוקס (הקליפ הרשמי, 2024)", "עוזי פוקס - הערוץ הרשמי", "עוזי פוקס", "קעקוע של כאב");
		reads("أغنية مخترعة - مطرب وهمي (فيديو كليب)", "مطرب وهمي القناة الرسمية", "مطرب وهمي", "أغنية مخترعة");
		reads("Песня без имени - Выдуманная группа (Официальный клип)", "Выдуманная группа | Официальный канал", "Выдуманная группа", "Песня без имени");
		// the usual order stays
		reads("עוזי פוקס - קעקוע של כאב (הקליפ הרשמי)", "עוזי פוקס - הערוץ הרשמי", "עוזי פוקס", "קעקוע של כאב");
	}

	/** A channel that writes its singer's name in both letters is named by either. */
	@Test
	void aChannelNamedInBothLetters() {
		reads("استغنيت - كامل ايهاب ( الكليب الرسمي ) | ESTAGHNET - KAMEL EHAB", "كامل إيهاب - Kamel Ehab", "كامل ايهاب", "استغنيت");
		reads("Estaghnet - Kamel Ehab (Official Video)", "كامل إيهاب - Kamel Ehab", "Kamel Ehab", "Estaghnet");
		reads("Kamel Ehab - Estaghnet (Official Video)", "كامل إيهاب - Kamel Ehab", "Kamel Ehab", "Estaghnet");
		reads("كامل ايهاب - Kamel Ehab", "كامل إيهاب - Kamel Ehab", "كامل ايهاب", "Kamel Ehab"); // both its names: the first is as good as any
	}

	/** The words alone, in front of a name, or part of another one stay. */
	@Test
	void otherChannelNamesStay() {
		reads("שיר בדוי", "הערוץ הרשמי", "הערוץ הרשמי", "שיר בדוי");
		reads("Песня", "Официальный канал группы Пример", "Официальный канал группы Пример", "Песня");
		reads("أغنية", "القناة الرسمية للفنان مثال", "القناة الرسمية للفنان مثال", "أغنية");
		reads("שיר בדוי", "ערוץ קריוקי", "ערוץ קריוקי", "שיר בדוי");
		reads("Paper Moon", "Nova Lane Official", "Nova Lane", "Paper Moon");
		reads("Paper Moon", "Officialnye", "Officialnye", "Paper Moon");
	}

	@Test
	void aLongChannelNameIsReadAtOnce() {
		for (String part : new String[] {" ", " - ", "(", "הערוץ ", "הערוץ הרשמי ", "официальный "}) {
			String channel = "Nova" + part.repeat(20_000) + "Lane";
			assertTimeoutPreemptively(Duration.ofSeconds(2), () -> TitleCleaner.clean(new Track("Paper Moon - Silver", channel, "", 0, "", "firefox")));
		}
	}
}
