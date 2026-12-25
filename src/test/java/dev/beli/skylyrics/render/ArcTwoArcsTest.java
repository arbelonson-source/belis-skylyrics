package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** "Long lines: two arcs": where a long Arc line is cut in two, and how the two halves are placed. */
class ArcTwoArcsTest {
	private static final float LETTER = 5.5f, WIDE = 9.5f, SPACE = 3f;
	// Made-up lines
	private static final String ENGLISH = "Before the morning came I set a little paper boat on the water in a quiet street, and the face you made when you laughed and said we would meet again is one I still remember now.";
	private static final String KOREAN = "새벽이 오기 전 조용한 골목에서, 작은 종이배를 물 위에 띄우며 \"우리 다시 만날 수 있겠지\"라고 웃던 너의 옆모습을, 지금도 계속 기억하고 있어.";
	private static final String JAPANESE = "夜明け前の静かな街角で、小さな紙の舟を水に浮かべたら、「また会えるよね」と笑った君の横顔を、今もずっと覚えている。";
	private static final String CHINESE = "在天亮之前安静的街角，我把一只小小的纸船放进水里，你笑着说「我们一定还会再见面的」，那张侧脸我到现在也一直记得。";

	private record Line(LyricsRenderer.ArcWords split, float[] widths, boolean[] pause, boolean[] part) {
		static Line of(String text) {
			LyricsRenderer.ArcWords split = LyricsRenderer.arcWords(text);
			List<String> words = split.words();
			float[] widths = new float[words.size()];
			boolean[] pause = new boolean[widths.length];
			for (int i = 0; i < widths.length; i++) {
				widths[i] = (float) words.get(i).codePoints().mapToDouble(c -> c < 0x2E80 ? LETTER : WIDE).sum();
				pause[i] = LyricsRenderer.endsWithPause(words.get(i));
			}
			return new Line(split, widths, pause, new boolean[widths.length]);
		}

		int middle() {
			return ArcLayout.splitPoint(widths, pause, part, split.tight(), SPACE, 0, widths.length, 1, Float.POSITIVE_INFINITY);
		}

		String upTo(int word) {
			StringBuilder b = new StringBuilder();
			for (int i = 0; i < word; i++) {
				b.append(split.words().get(i));
				if (i + 1 < word && !split.tight()[i]) {
					b.append(' ');
				}
			}
			return b.toString();
		}

		List<ArcLayout.Group> layout(boolean two, float room) {
			return ArcLayout.layout(two, widths, pause, part, split.tight(), SPACE, 42, ArcLayout.straight(widths.length, false), room);
		}
	}

	@Test
	void cutsAtTheCommaNearTheMiddle() {
		assertEquals("Before the morning came I set a little paper boat on the water in a quiet street,", Line.of(ENGLISH).upTo(Line.of(ENGLISH).middle()));
		String korean = Line.of(KOREAN).upTo(Line.of(KOREAN).middle());
		assertTrue(KOREAN.startsWith(korean + " "), "cut between two words: " + korean);
		assertEquals("夜明け前の静かな街角で、小さな紙の舟を水に浮かべたら、", Line.of(JAPANESE).upTo(Line.of(JAPANESE).middle()));
		assertEquals("在天亮之前安静的街角，我把一只小小的纸船放进水里，", Line.of(CHINESE).upTo(Line.of(CHINESE).middle()));
	}

	@Test
	void cutsAtASpaceNearTheMiddleWithoutPunctuation() {
		for (String text : List.of(ENGLISH.replaceAll("[,.]", ""), KOREAN.replaceAll("[,.\"]", ""))) {
			Line line = Line.of(text);
			String first = line.upTo(line.middle());
			assertTrue(text.startsWith(first + " "), "never inside a word: " + first);
			assertEquals(0.5, first.length() / (double) text.length(), 0.06, first);
		}
		for (String text : List.of(JAPANESE, CHINESE)) {
			Line line = Line.of(text.replaceAll("[、。，「」]", ""));
			int cut = line.middle();
			assertEquals(line.widths().length / 2.0, cut, 2.0);
			assertTrue("ゃゅょっャュョッー".indexOf(line.split().words().get(cut).charAt(0)) < 0, "a row may start here");
		}
	}

	@Test
	void aMarkFarFromTheMiddleDoesNotUnbalanceTheHalves() {
		Line line = Line.of("Oh, " + ENGLISH.replaceAll("[,.]", ""));
		String first = line.upTo(line.middle());
		assertTrue(first.length() > 70, first);
	}

	@Test
	void longLinesBecomeTwoCalmArcsOfOneSize() {
		for (String text : List.of(ENGLISH, KOREAN, JAPANESE, CHINESE)) {
			Line line = Line.of(text);
			List<ArcLayout.Group> groups = line.layout(true, 218);
			int cut = line.middle(), n = line.widths().length;
			assertEquals(n, groups.size(), text);
			float scale = groups.get(0).scale();
			assertTrue(scale >= ArcLayout.ARC_MIN_SCALE && scale <= 1, "size " + scale + " " + text);
			for (int i = 0; i < n; i++) {
				ArcLayout.Group g = groups.get(i);
				assertEquals(i, g.from());
				assertEquals(scale, g.scale(), 1e-6f, "one even size");
				assertTrue(Math.abs(g.x()) + line.widths()[i] * scale / 2 <= 218, "on screen: " + g.x());
				if (i > 0 && i != cut) { // along a half, left to right, and bending one way
					ArcLayout.Group before = groups.get(i - 1);
					assertTrue(g.x() > before.x(), "reads left to right at " + i);
					assertTrue(g.angle() <= before.angle() + 1e-3f, "one smooth curve at " + i);
				}
			}
			float lowestUpper = 0;
			for (int i = 0; i < cut; i++) {
				lowestUpper = Math.max(lowestUpper, groups.get(i).y() - groups.get(cut + (n - cut) * i / cut).y());
			}
			assertEquals(0, lowestUpper, 1e-3f, "the first half is above the second: " + text);
		}
	}

	@Test
	void aNarrowScreenGivesEachHalfMoreRows() {
		Line line = Line.of(ENGLISH);
		List<ArcLayout.Group> groups = line.layout(true, 120);
		for (ArcLayout.Group g : groups) {
			assertTrue(Math.abs(g.x()) + line.widths()[g.from()] * g.scale() / 2 <= 120, "on screen: " + g.x());
			assertEquals(groups.get(0).scale(), g.scale(), 1e-6f);
		}
	}

	/**
	 * With a bigger Size (less room) or commas in uneven places, a row was cut so wide that every word shrank to about half
	 * its size: a word is never smaller than {@link ArcLayout#ARC_MIN_SCALE}, the half takes one more row instead.
	 */
	@Test
	void theWordsNeverShrinkBelowTheSmallestSize() {
		String[] some = "the a river lantern of paper morning and still I you we quietly drifting along under silver evening harbour windows slowly".split(" ");
		Random random = new Random(7);
		for (float room : new float[] {206, 137, 103, 68}) { // Size 1, 1.5, 2 and 3 at FOV 70 on a wide screen
			int longOnes = 0, two = 0;
			for (int t = 0; t < 500; t++) {
				StringBuilder text = new StringBuilder();
				for (int i = 14 + random.nextInt(18); i > 0; i--) {
					text.append(some[random.nextInt(some.length)]).append(random.nextInt(7) == 0 ? ", " : " ");
				}
				Line line = Line.of(text.toString().trim());
				if (ArcLayout.rows(line.widths(), line.pause(), line.split().tight()).length <= 2) {
					continue;
				}
				longOnes++;
				List<ArcLayout.Group> groups = ArcLayout.twoArcs(line.widths(), line.pause(), line.part(), line.split().tight(), SPACE, ArcLayout.straight(line.widths().length, false), room);
				if (groups == null) {
					continue;
				}
				two++;
				for (ArcLayout.Group g : groups) {
					assertTrue(g.scale() >= ArcLayout.ARC_MIN_SCALE - 1e-4f, "room " + room + ": size " + g.scale() + " in \"" + text + "\"");
				}
			}
			assertTrue(two >= (room > 100 ? 0.95 : 0.5) * longOnes, "room " + room + ": only " + two + " of " + longOnes + " long lines are two arcs");
		}
	}

	@Test
	void aParagraphKeepsTheUsualLayout() {
		Line line = Line.of((ENGLISH + " ").repeat(20).trim());
		assertNull(ArcLayout.twoArcs(line.widths(), line.pause(), line.part(), line.split().tight(), SPACE, ArcLayout.straight(line.widths().length, false), 218));
	}

	@Test
	void offAndShortLinesAreAsBefore() {
		for (String text : List.of(ENGLISH, KOREAN, JAPANESE, CHINESE)) {
			Line line = Line.of(text);
			same(ArcLayout.fit(line.widths(), line.pause(), line.split().tight(), SPACE, 42, ArcLayout.straight(line.widths().length, false), 218),
					line.layout(false, 218));
		}
		for (String text : List.of("the water was still", "I set a little paper boat on the water", "새벽이 오기 전 조용한 골목에서")) {
			Line line = Line.of(text);
			same(line.layout(false, 218), line.layout(true, 218));
		}
		Line line = Line.of(ENGLISH);
		assertNotNull(ArcLayout.twoArcs(line.widths(), line.pause(), line.part(), line.split().tight(), SPACE, ArcLayout.straight(line.widths().length, false), 218));
	}

	private static void same(List<ArcLayout.Group> want, List<ArcLayout.Group> got) {
		assertEquals(want.size(), got.size());
		for (int i = 0; i < want.size(); i++) {
			ArcLayout.Group a = want.get(i), b = got.get(i);
			assertArrayEquals(new float[] {a.from(), a.to(), a.x(), a.y(), a.angle(), a.scale()},
					new float[] {b.from(), b.to(), b.x(), b.y(), b.angle(), b.scale()}, 1e-6f);
			assertArrayEquals(a.wordX(), b.wordX(), 1e-6f);
		}
	}
}
