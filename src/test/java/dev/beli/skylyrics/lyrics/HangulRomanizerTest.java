package dev.beli.skylyrics.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * Revised Romanization of Korean worked out by {@link HangulRomanizer}: the plain letters, then each sound change between
 * neighbouring syllables, then some song phrases, and that anything that is not Hangul is left as it was.
 */
class HangulRomanizerTest {
	private static void check(String hangul, String expected) {
		assertEquals(expected, HangulRomanizer.romanize(hangul), hangul);
	}

	@Test
	void plainSyllables() {
		check("사랑해", "saranghae");
		check("안녕하세요", "annyeonghaseyo");
		check("감사합니다", "gamsahamnida");
		check("어머니", "eomeoni");
		check("서울", "seoul");
		check("의사", "uisa");
		check("별", "byeol");
		check("괜찮아", "gwaenchana");
		check("고마워", "gomawo");
		check("뭐해", "mwohae");
		check("꿈", "kkum");
		check("따뜻해", "ttatteutae");
		check("짜증", "jjajeung");
		check("한글", "hangeul");
	}

	@Test
	void aFinalBeforeASilentInitialMovesOverToIt() {
		check("먹어", "meogeo");
		check("한국어", "hangugeo");
		check("옷이", "osi");
		check("있어", "isseo");
		check("밖에", "bakke");
		check("꽃이", "kkochi");
		check("앞에", "ape");
		check("달이", "dari");
		check("방이", "bangi"); // ng stays where it is
	}

	@Test
	void twoLettersAtTheEndSplitUpBeforeAVowel() {
		check("읽어", "ilgeo");
		check("맑은", "malgeun");
		check("앉아", "anja");
		check("없어", "eopseo");
		check("값이", "gapsi");
		check("삶이", "salmi");
		check("넓어", "neolbeo");
	}

	@Test
	void aSilentHAtTheEndOfASyllable() {
		check("좋아", "joa");
		check("많아", "mana");
		check("싫어", "sireo");
		check("놓소", "noso");
	}

	@Test
	void twoLettersAtTheEndLoseOneBeforeAConsonantOrTheEnd() {
		check("읽다", "ikda");
		check("읽고", "ilgo");
		check("닭", "dak");
		check("값", "gap");
		check("여덟", "yeodeol");
		check("같다", "gatda");
		check("있다", "itda");
	}

	@Test
	void nasalisation() {
		check("국물", "gungmul");
		check("입니다", "imnida");
		check("앞마당", "ammadang");
		check("닫는", "danneun");
		check("있는", "inneun");
		check("빛나다", "binnada");
		check("독립", "dongnip");
		check("종로", "jongno");
		check("심리", "simni");
		check("좋네", "jonne");
	}

	@Test
	void anLNextToAnN() {
		check("신라", "silla");
		check("칼날", "kallal");
		check("설날", "seollal");
		check("달라", "dalla");
		check("사랑", "sarang"); // a lone l before a vowel is r
	}

	@Test
	void aspirationWithH() {
		check("좋다", "jota");
		check("축하", "chuka");
		check("입학", "ipak");
		check("좋지", "jochi");
		check("못해", "motae");
		check("많고", "manko");
		check("싫다", "silta");
		check("앉히다", "anchida");
		check("읽히다", "ilkida");
	}

	@Test
	void palatalisation() {
		check("같이", "gachi");
		check("굳이", "guji");
		check("해돋이", "haedoji");
		check("밭이", "bachi");
		check("굳히다", "guchida");
	}

	@Test
	void tensionIsNotWritten() {
		check("학교", "hakgyo");
		check("먹고", "meokgo");
		check("합격", "hapgyeok");
		check("맛있다", "masitda");
	}

	@Test
	void songPhrases() {
		check("사랑해 너무너무", "saranghae neomuneomu");
		check("보고 싶어", "bogo sipeo");
		check("나는 너를 사랑해", "naneun neoreul saranghae");
		check("우리 함께 가요", "uri hamkke gayo");
		check("별이 빛나는 밤", "byeori binnaneun bam");
		check("잊지 마", "itji ma");
		check("괜찮아, 괜찮아!", "gwaenchana, gwaenchana!");
	}

	@Test
	void aWordIsAloneAndTheSpaceBetweenWordsKeepsThemApart() {
		check("밥 먹어", "bap meogeo"); // no liaison across the space
		check("한국 어", "hanguk eo");
	}

	@Test
	void whatIsNotHangulPassesThrough() {
		check("", "");
		check("baby", "baby");
		check("Hello, World 2024!", "Hello, World 2024!");
		check("사랑해 baby", "saranghae baby");
		check("Oh 사랑 Oh", "Oh sarang Oh");
		check("♪ 사랑 ♪", "♪ sarang ♪");
		check("(사랑해)", "(saranghae)");
		check("ㅋㅋㅋ", "ㅋㅋㅋ"); // lone letters are not syllables
		check("あおい", "あおい");
		check("100% 좋아", "100% joa");
	}

	@Test
	void hangulIsOnlyRecognisedInSyllables() {
		assertTrue(HangulRomanizer.hasHangul("사랑해"));
		assertTrue(HangulRomanizer.hasHangul("Oh 사랑"));
		assertFalse(HangulRomanizer.hasHangul(""));
		assertFalse(HangulRomanizer.hasHangul("baby"));
		assertFalse(HangulRomanizer.hasHangul("あおい"));
		assertFalse(HangulRomanizer.hasHangul("ㅋㅋㅋ"));
		assertTrue(HangulRomanizer.hasHangul("가"));
		assertTrue(HangulRomanizer.hasHangul("힣"));
		assertFalse(HangulRomanizer.hasHangul("\uABFF\uD7A4"), "just outside the syllable block");
	}

	@Test
	void everySyllableGivesLettersAndNeverFails() {
		// all 11,172 syllables alone, in pairs with a few neighbours, and in a long run
		StringBuilder all = new StringBuilder();
		for (char c = '가'; c <= '힣'; c++) {
			String one = HangulRomanizer.romanize(String.valueOf(c));
			assertFalse(one.isEmpty(), "U+" + Integer.toHexString(c));
			assertTrue(one.chars().allMatch(ch -> ch >= 'a' && ch <= 'z'), one);
			for (String next : List.of("아", "가", "나", "하", "라")) {
				assertTrue(HangulRomanizer.romanize(c + next).chars().allMatch(ch -> ch >= 'a' && ch <= 'z'), c + next);
			}
			all.append(c);
		}
		assertFalse(HangulRomanizer.romanize(all.toString()).isEmpty());
	}
}
