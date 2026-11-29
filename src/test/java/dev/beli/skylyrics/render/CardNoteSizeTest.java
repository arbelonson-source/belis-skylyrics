package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Font;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * The note the Record card shows between lines is a letter of Minecraft's pixel font whichever letters are chosen: none
 * of the smooth fonts the mod brings has a ♪, so it comes from Minecraft's font. With the smooth letters it was drawn at
 * their 0.75 size, so each of its pixels came out 2 or 3 screen pixels by turns at GUI scale 3 (1 or 2 at GUI scale 2),
 * as the top bar's note did at 0.85 ({@link BarNoteSizeTest}). It now gets whole screen pixels per letter pixel.
 */
class CardNoteSizeTest {
	@Test
	void theNoteGetsWholeScreenPixelsWithEitherLetters() {
		for (int gui = 1; gui <= 6; gui++) {
			for (boolean smooth : new boolean[] {true, false}) {
				float wanted = smooth ? 0.75f : 1;
				float pixels = RecordCard.restSize(smooth, gui) * gui;
				String at = "GUI scale " + gui + (smooth ? ", smooth letters" : ", Minecraft's letters") + ": " + pixels;
				assertEquals(Math.round(pixels), pixels, 0.001f, at + " screen pixels a letter pixel");
				assertTrue(pixels >= 1, "never smaller than one screen pixel per letter pixel, " + at);
				assertTrue(Math.abs(pixels - wanted * gui) <= 0.5f + 0.001f, "as near the text's size as whole pixels allow, " + at);
			}
		}
		// GUI scale 3, as in the pictures: 2 screen pixels a letter pixel with the smooth letters, 3 with Minecraft's
		assertEquals(2 / 3f, RecordCard.restSize(true, 3), 0.001f);
		assertEquals(1f, RecordCard.restSize(true, 2), 0.001f);
		assertEquals(0.75f, RecordCard.restSize(true, 4), 0.001f, "already whole at GUI scale 4");
		assertEquals(1f, RecordCard.restSize(false, 3), 0.001f, "Minecraft's letters keep their whole size");
	}

	@Test
	void noSmoothFontTheModBringsHasTheNote() throws Exception {
		// Why the note is sized as pixel art: if a font with a ♪ is ever added, the smooth size may be right again
		System.setProperty("java.awt.headless", "true");
		int note = RecordCard.REST.codePointAt(0);
		JsonObject json;
		try (var r = new InputStreamReader(open("/assets/skylyrics/font/lyrics.json"), StandardCharsets.UTF_8)) {
			json = JsonParser.parseReader(r).getAsJsonObject();
		}
		int fonts = 0;
		for (JsonElement e : json.getAsJsonArray("providers")) {
			JsonObject p = e.getAsJsonObject();
			if (!"ttf".equals(p.get("type").getAsString())) {
				continue;
			}
			String file = p.get("file").getAsString().replace("skylyrics:", "");
			try (InputStream in = open("/assets/skylyrics/font/" + file)) {
				assertFalse(Font.createFont(Font.TRUETYPE_FONT, in).canDisplay(note), file + " has a ♪");
			}
			fonts++;
		}
		assertTrue(fonts > 0, "the smooth letters' fonts were read");
	}

	private static InputStream open(String path) {
		InputStream in = CardNoteSizeTest.class.getResourceAsStream(path);
		if (in == null) {
			throw new IllegalStateException("missing resource " + path);
		}
		return in;
	}
}
