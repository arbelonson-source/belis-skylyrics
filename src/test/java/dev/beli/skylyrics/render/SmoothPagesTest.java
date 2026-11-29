package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Font;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

/**
 * Which font page a letter of one of our fonts goes on. Our own TrueType letters go on the smooth pages; a letter our
 * fonts lack is borrowed from Minecraft's pixel font, and it goes on a sharp page, never on a smooth one where it was
 * blurred in the sky. The font mixins ask {@link SmoothPages} while Minecraft puts a letter on a page.
 */
class SmoothPagesTest {
	/** One of the game's TrueType letters, which the font mixin makes an {@link RgbaGlyph}. */
	private static final class TrueTypeLetter implements RgbaGlyph {
		boolean picture;

		@Override
		public void skylyrics$asPicture() {
			picture = true;
		}
	}

	@Test
	void ourTrueTypeLettersGoOnSmoothPagesOnly() {
		TrueTypeLetter letter = new TrueTypeLetter();
		boolean before = SmoothPages.begin("skylyrics", letter);
		try {
			assertTrue(letter.picture, "kept as a picture");
			assertTrue(SmoothPages.newPageSmooth(), "a page made for it is a smooth one");
			assertTrue(SmoothPages.takes(true));
			assertFalse(SmoothPages.takes(false), "a sharp page must not take it");
		} finally {
			SmoothPages.end(before);
		}
	}

	@Test
	void aLetterBorrowedFromMinecraftsFontGoesOnASharpPage() {
		// A letter from Minecraft's pixel images or its unifont: not a TrueType letter
		Object borrowed = new Object();
		boolean before = SmoothPages.begin("skylyrics", borrowed);
		try {
			assertFalse(SmoothPages.newPageSmooth(), "a page made for it keeps Minecraft's sharp pixels and size");
			assertFalse(SmoothPages.takes(true), "a smooth page must not take it");
			assertTrue(SmoothPages.takes(false));
		} finally {
			SmoothPages.end(before);
		}
	}

	@Test
	void otherFontsAreLeftAsTheyAre() {
		TrueTypeLetter letter = new TrueTypeLetter();
		boolean before = SmoothPages.begin("minecraft", letter);
		try {
			assertFalse(letter.picture, "another font's letter is not changed");
			assertFalse(SmoothPages.newPageSmooth());
			assertTrue(SmoothPages.takes(false));
		} finally {
			SmoothPages.end(before);
		}
	}

	@Test
	void afterALetterIsPlacedPagesAreMadeAsMinecraftMakesThem() {
		assertFalse(SmoothPages.newPageSmooth());
		SmoothPages.end(SmoothPages.begin("skylyrics", new TrueTypeLetter()));
		assertFalse(SmoothPages.newPageSmooth(), "a page made after the stitch is an ordinary one");
		assertTrue(SmoothPages.takes(false));
	}

	/** The test game check (.github/checks/rtl229.txt) shows these, so they must be letters our fonts borrow. */
	private static final String BORROWED = "夜空に歌う별빛노래ดาวบนฟ้า☀☂☕⚡★";

	@Test
	void theLettersTheCheckShowsAreBorrowedInEveryOneOfOurFonts() throws Exception {
		System.setProperty("java.awt.headless", "true");
		List<String> ours = new ArrayList<>();
		for (String name : new String[] {"lyrics", "bold", "round", "script", "world", "world_bold", "world_round", "world_script"}) {
			List<Font> fonts = new ArrayList<>();
			JsonObject json;
			try (var in = new InputStreamReader(open("/assets/skylyrics/font/" + name + ".json"), StandardCharsets.UTF_8)) {
				json = JsonParser.parseReader(in).getAsJsonObject();
			}
			for (JsonElement e : json.getAsJsonArray("providers")) {
				JsonObject p = e.getAsJsonObject();
				if ("ttf".equals(p.get("type").getAsString())) {
					try (InputStream in = open("/assets/skylyrics/font/" + p.get("file").getAsString().replace("skylyrics:", ""))) {
						fonts.add(Font.createFont(Font.TRUETYPE_FONT, in));
					}
				}
			}
			BORROWED.codePoints().forEach(cp -> {
				if (fonts.stream().anyMatch(f -> f.canDisplay(cp))) {
					ours.add(name + ": " + new String(Character.toChars(cp)));
				}
			});
			// The English line the check compares with is drawn by our own letters
			assertTrue("Glow".codePoints().allMatch(cp -> fonts.stream().anyMatch(f -> f.canDisplay(cp))), name);
		}
		assertEquals(List.of(), ours, "letters our fonts have after all");
	}

	private static InputStream open(String path) {
		InputStream in = SmoothPagesTest.class.getResourceAsStream(path);
		if (in == null) {
			throw new IllegalStateException("missing resource " + path);
		}
		return in;
	}
}
