package dev.beli.skylyrics.dev;

import java.util.Set;

/**
 * The test hook's {@code skipdraw on|off}: with it on, the entry points below are skipped as if muted (see
 * {@code Guard.skipForTest}), so a {@code frames} measurement sees the game with SkyLyrics' drawing taken out, a closer
 * baseline than "Lyrics off" (which still runs the sky setup, the renderer's per-frame work, the hat and the mixins).
 * The crosshair falls back to the game's own, as it does when ours fails. Song reading, ticks and keys still run.
 */
final class SkipDraw {
	/** Every Guard name on the drawing path, and the per-frame bookkeeping that only feeds it (checked in SkipDrawTest). */
	static final Set<String> NAMES = Set.of(
			"sky effects",
			"lyrics in the world",
			"lyrics on the HUD",
			"now-playing bar",
			"record card",
			"hat",
			"crosshair",
			"world view matrices",
			"sky fog colour",
			"debug screen text",
			"music toast drawn",
			"jade panel",
			"wthit panel",
			"title screen lyrics",
			"lyrics on the title screen");

	private SkipDraw() {
	}

	/** "on" or "off" (any case, spaces round it allowed). Throws IllegalArgumentException otherwise. */
	static boolean parse(String arg) {
		return switch (arg.strip().toLowerCase(java.util.Locale.ROOT)) {
			case "on" -> true;
			case "off" -> false;
			default -> throw new IllegalArgumentException("expected: skipdraw on|off");
		};
	}

	/** What the Guard is given for {@code on} or {@code off}: the names, or null for none. */
	static Set<String> names(boolean on) {
		return on ? NAMES : null;
	}
}
