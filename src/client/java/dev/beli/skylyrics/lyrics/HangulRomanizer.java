package dev.beli.skylyrics.lyrics;

import java.util.ArrayList;
import java.util.List;

/**
 * Korean written in Latin letters, worked out here with no network and no dictionary: the Revised Romanization the Korean
 * government publishes, as it is spoken (so 국물 is "gungmul", not "gukmul").
 *
 * <p>Each Hangul syllable (U+AC00 to U+D7A3) is taken apart into its first consonant, vowel and last consonant. A run of
 * syllables with nothing between them is one word, and between the neighbours of a word the usual sound changes are applied
 * before the letters are written:
 * <ul>
 *   <li>a last consonant before a silent first one moves over to it (먹어 "meogeo"); of two last consonants the second
 *       moves (읽어 "ilgeo"), and an H is silent (좋아 "joa", 많아 "mana");</li>
 *   <li>a last consonant before another consonant, or at the end, shrinks to one of k, n, t, l, m, p, ng (읽다 "ikda",
 *       값 "gap");</li>
 *   <li>k, t, p before n or m, and m or ng before r, turn to ng, n, m and n (국물 "gungmul", 종로 "jongno");</li>
 *   <li>n next to r makes both l (신라 "silla"), and r after a last l is l;</li>
 *   <li>H with g, d, j, b makes k, t, ch, p, either way round (좋다 "jota", 축하 "chuka");</li>
 *   <li>a last d or t before 이 becomes j or ch (같이 "gachi", 굳이 "guji").</li>
 * </ul>
 * Not written, as in the Revised Romanization: tense sounds (읽다 is "ikda", not "iktta"). Not done: sound changes across a
 * space (the next word is its own word), the few words with their own rules (한자어 like 의견란, 생산량), and hyphens.
 * Everything that is not a syllable (Latin letters, digits, punctuation, spaces, other scripts, lone jamo like ㅋㅋ) is
 * passed through as it is; the romanised syllables are all lower case.
 */
public final class HangulRomanizer {
	private static final int FIRST = 0xAC00, LAST = 0xD7A3;

	/** The first consonants in the order of the Unicode syllables, the vowels and the last consonants (none first). */
	private static final String ONSETS = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ";
	private static final String[] VOWELS = {"a", "ae", "ya", "yae", "eo", "e", "yeo", "ye", "o", "wa", "wae", "oe", "yo", "u", "wo",
			"we", "wi", "yu", "eu", "ui", "i"};
	private static final String[] CODAS = {"", "ㄱ", "ㄲ", "ㄱㅅ", "ㄴ", "ㄴㅈ", "ㄴㅎ", "ㄷ", "ㄹ", "ㄹㄱ", "ㄹㅁ", "ㄹㅂ", "ㄹㅅ", "ㄹㅌ",
			"ㄹㅍ", "ㄹㅎ", "ㅁ", "ㅂ", "ㅂㅅ", "ㅅ", "ㅆ", "ㅇ", "ㅈ", "ㅊ", "ㅋ", "ㅌ", "ㅍ", "ㅎ"};
	private static final int VOWEL_I = 20;

	private HangulRomanizer() {
	}

	/** Whether {@code text} has at least one Hangul syllable. */
	public static boolean hasHangul(String text) {
		for (int i = 0; i < text.length(); i++) {
			if (isSyllable(text.charAt(i))) {
				return true;
			}
		}
		return false;
	}

	private static boolean isSyllable(char c) {
		return c >= FIRST && c <= LAST;
	}

	/** One syllable: its first consonant (a jamo, ㅇ for none), its vowel, and its last consonants (0 to 2 jamo). */
	private static final class Syllable {
		char onset;
		final int vowel;
		String coda;

		Syllable(char c) {
			int n = c - FIRST;
			onset = ONSETS.charAt(n / 588);
			vowel = n % 588 / 28;
			coda = CODAS[n % 28];
		}
	}

	/** {@code text} with each word of Hangul written in Latin letters and everything else as it was. */
	public static String romanize(String text) {
		StringBuilder out = new StringBuilder(text.length() * 2);
		List<Syllable> word = new ArrayList<>();
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (isSyllable(c)) {
				word.add(new Syllable(c));
				continue;
			}
			flush(word, out);
			out.append(c);
		}
		flush(word, out);
		return out.toString();
	}

	private static void flush(List<Syllable> word, StringBuilder out) {
		if (word.isEmpty()) {
			return;
		}
		for (int i = 0; i + 1 < word.size(); i++) {
			soundChange(word.get(i), word.get(i + 1));
		}
		Syllable end = word.get(word.size() - 1);
		end.coda = end.coda.isEmpty() ? "" : String.valueOf(said(end.coda));
		char before = 0;
		for (Syllable s : word) {
			write(s, before, out);
			before = s.coda.isEmpty() ? 0 : s.coda.charAt(0);
		}
		word.clear();
	}

	/**
	 * What happens between a syllable and the one after it: the last consonants of {@code a} and the first consonant of {@code b}
	 * change. Afterwards {@code a} has no last consonant or one of ㄱ ㄴ ㄷ ㄹ ㅁ ㅂ ㅇ, and {@code b}'s first consonant may be another.
	 */
	private static void soundChange(Syllable a, Syllable b) {
		String coda = a.coda;
		if (coda.isEmpty()) {
			return;
		}
		char last = coda.charAt(coda.length() - 1);
		if (b.onset == 'ㅇ') {
			// A last consonant moves over to the silent first one, but ㅇ (ng) stays and ㅎ is silent
			if (coda.equals("ㅇ")) {
				return;
			}
			if (last == 'ㅎ') {
				coda = coda.substring(0, coda.length() - 1);
			}
			if (coda.isEmpty()) {
				a.coda = "";
				return;
			}
			last = coda.charAt(coda.length() - 1);
			a.coda = coda.substring(0, coda.length() - 1);
			b.onset = b.vowel == VOWEL_I && (last == 'ㄷ' || last == 'ㅌ') ? (last == 'ㄷ' ? 'ㅈ' : 'ㅊ') : last;
			return;
		}
		if (b.onset == 'ㅎ') {
			aspirate(a, b);
			return;
		}
		if (last == 'ㅎ') {
			// A silent H that makes the next g, d, j, b aspirated; before n or m it is a t (놓는 "nonneun"); else it is gone
			coda = coda.substring(0, coda.length() - 1);
			if ("ㄱㄷㅈㅂ".indexOf(b.onset) >= 0) {
				b.onset = aspirated(b.onset);
				a.coda = coda;
				return;
			}
			if (coda.isEmpty()) {
				if ("ㄴㅁ".indexOf(b.onset) < 0) {
					a.coda = "";
					return;
				}
				coda = "ㄷ";
			}
		}
		char r = said(coda);
		if (coda.equals("ㄹㄱ") && b.onset == 'ㄱ') {
			r = 'ㄹ'; // 읽고 "ilgo", but 읽다 "ikda"
		}
		char next = b.onset;
		if (next == 'ㄹ') {
			if (r == 'ㄱ' || r == 'ㅂ') {
				next = 'ㄴ';
				r = r == 'ㄱ' ? 'ㅇ' : 'ㅁ';
			} else if (r == 'ㅁ' || r == 'ㅇ') {
				next = 'ㄴ';
			} else if (r == 'ㄴ') {
				r = 'ㄹ';
			}
		} else if (next == 'ㄴ' || next == 'ㅁ') {
			if (r == 'ㄱ') {
				r = 'ㅇ';
			} else if (r == 'ㄷ') {
				r = 'ㄴ';
			} else if (r == 'ㅂ') {
				r = 'ㅁ';
			} else if (r == 'ㄹ' && next == 'ㄴ') {
				next = 'ㄹ';
			}
		}
		b.onset = next;
		a.coda = String.valueOf(r);
	}

	/** {@code a}'s last consonants before the H that starts {@code b}: a k, t or p sound joins it (축하 "chuka"), else the H stays. */
	private static void aspirate(Syllable a, Syllable b) {
		String coda = a.coda;
		char last = coda.charAt(coda.length() - 1);
		if (last == 'ㅎ') { // one H is enough
			a.coda = coda.substring(0, coda.length() - 1);
			if (!a.coda.isEmpty()) {
				a.coda = String.valueOf(said(a.coda));
			}
			return;
		}
		if (coda.length() == 2 && "ㄴㄹ".indexOf(coda.charAt(0)) >= 0 && "ㄱㅂㅈㅌㅍ".indexOf(last) >= 0) {
			a.coda = coda.substring(0, 1); // 읽히다 "ilkida", 앉히다 "anchida": the first stays, the second joins the H
			b.onset = aspirated(last);
			return;
		}
		char r = said(coda);
		if (r == 'ㄱ' || r == 'ㄷ' || r == 'ㅂ') {
			boolean d = coda.equals("ㄷ") || coda.equals("ㅌ");
			b.onset = d && b.vowel == VOWEL_I ? 'ㅊ' : coda.equals("ㅈ") ? 'ㅊ' : aspirated(r); // 굳히다 "guchida"
			a.coda = "";
		} else {
			a.coda = String.valueOf(r);
		}
	}

	/** The aspirated twin of a consonant that has one (ㄱ ㄷ ㅈ ㅂ), else the consonant itself. */
	private static char aspirated(char c) {
		return switch (c) {
			case 'ㄱ' -> 'ㅋ';
			case 'ㄷ' -> 'ㅌ';
			case 'ㅈ' -> 'ㅊ';
			case 'ㅂ' -> 'ㅍ';
			default -> c;
		};
	}

	/** The one consonant (ㄱ ㄴ ㄷ ㄹ ㅁ ㅂ ㅇ) that these last consonants are said as before another consonant or at the end of a word. */
	private static char said(String coda) {
		return switch (coda) {
			case "ㄱㅅ", "ㄹㄱ" -> 'ㄱ';
			case "ㄴㅈ", "ㄴㅎ" -> 'ㄴ';
			case "ㄹㅁ" -> 'ㅁ';
			case "ㄹㅂ", "ㄹㅅ", "ㄹㅌ", "ㄹㅎ" -> 'ㄹ';
			case "ㄹㅍ", "ㅂㅅ" -> 'ㅂ';
			default -> switch (coda.charAt(0)) {
				case 'ㄱ', 'ㄲ', 'ㅋ' -> 'ㄱ';
				case 'ㄷ', 'ㅅ', 'ㅆ', 'ㅈ', 'ㅊ', 'ㅌ', 'ㅎ' -> 'ㄷ';
				case 'ㅂ', 'ㅍ' -> 'ㅂ';
				default -> coda.charAt(0); // ㄴ ㄹ ㅁ ㅇ
			};
		};
	}

	private static void write(Syllable s, char before, StringBuilder out) {
		switch (s.onset) {
			case 'ㄱ' -> out.append('g');
			case 'ㄲ' -> out.append("kk");
			case 'ㄴ' -> out.append('n');
			case 'ㄷ' -> out.append('d');
			case 'ㄸ' -> out.append("tt");
			case 'ㄹ' -> out.append(before == 'ㄹ' ? 'l' : 'r');
			case 'ㅁ' -> out.append('m');
			case 'ㅂ' -> out.append('b');
			case 'ㅃ' -> out.append("pp");
			case 'ㅅ' -> out.append('s');
			case 'ㅆ' -> out.append("ss");
			case 'ㅈ' -> out.append('j');
			case 'ㅉ' -> out.append("jj");
			case 'ㅊ' -> out.append("ch");
			case 'ㅋ' -> out.append('k');
			case 'ㅌ' -> out.append('t');
			case 'ㅍ' -> out.append('p');
			case 'ㅎ' -> out.append('h');
			default -> { } // ㅇ: nothing before the vowel
		}
		out.append(VOWELS[s.vowel]);
		if (!s.coda.isEmpty()) {
			out.append(switch (s.coda.charAt(0)) {
				case 'ㄱ' -> "k";
				case 'ㄴ' -> "n";
				case 'ㄷ' -> "t";
				case 'ㄹ' -> "l";
				case 'ㅁ' -> "m";
				case 'ㅂ' -> "p";
				case 'ㅇ' -> "ng";
				default -> "";
			});
		}
	}
}
