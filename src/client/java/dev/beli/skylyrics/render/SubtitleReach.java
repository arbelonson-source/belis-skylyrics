package dev.beli.skylyrics.render;

import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * The box the game's subtitles cover ({@link TopBarLayout#subtitleBox}), kept while the same subtitles show in the same
 * font, language and screen size: the game keeps an entry (and its text) while the sound goes on, so the texts are
 * measured again only when one comes or goes, not every frame (or the fonts are loaded again: {@code reloads} is
 * {@link LyricsFont#reloadCount}). Render thread only.
 */
final class SubtitleReach {
	/** Reads a subtitle entry's text, and measures a text in a font. */
	interface Read {
		Object text(Object entry);

		int width(Object font, Object text);

		/** The width of the "&lt; &gt;" marks and their spaces around each text. */
		int margin(Object font);
	}

	private final Read read;
	private Object[] texts = new Object[0];
	private int count;
	private @Nullable Object font, language;
	private int guiW = -1, guiH = -1;
	private long reloads;
	private float @Nullable [] box;

	SubtitleReach(Read read) {
		this.read = read;
	}

	/** The subtitles' box for the entries {@code shown}, null when none show. Don't change the array it gives. */
	float @Nullable [] box(List<?> shown, Object font, Object language, long reloads, int guiW, int guiH) {
		int n = shown.size();
		if (n == 0) {
			return null;
		}
		if (same(shown, n, font, language, reloads, guiW, guiH)) {
			return box;
		}
		if (texts.length < n) {
			texts = new Object[Math.max(n, 2 * texts.length)];
		}
		int widest = 0;
		for (int i = 0; i < n; i++) {
			Object text = read.text(shown.get(i));
			texts[i] = text;
			widest = Math.max(widest, read.width(font, text));
		}
		for (int i = n; i < count; i++) {
			texts[i] = null;
		}
		count = n;
		this.font = font;
		this.language = language;
		this.guiW = guiW;
		this.guiH = guiH;
		this.reloads = reloads;
		box = TopBarLayout.subtitleBox(guiW, guiH, n, widest, read.margin(font));
		return box;
	}

	private boolean same(List<?> shown, int n, Object font, Object language, long reloads, int guiW, int guiH) {
		if (box == null || n != count || font != this.font || language != this.language || reloads != this.reloads || guiW != this.guiW
				|| guiH != this.guiH) {
			return false;
		}
		for (int i = 0; i < n; i++) {
			if (read.text(shown.get(i)) != texts[i]) {
				return false;
			}
		}
		return true;
	}
}
