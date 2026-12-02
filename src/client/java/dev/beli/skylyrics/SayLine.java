package dev.beli.skylyrics;

import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.network.chat.Component;

import dev.beli.skylyrics.lyrics.LyricLine;
import dev.beli.skylyrics.lyrics.Lyrics;
import dev.beli.skylyrics.media.Track;

/**
 * The key that has the Narrator say the lyric line being sung now, with the song's name and artist. The lyrics are drawn
 * words in the sky that the Narrator can't see; a player who can't read them well asks for the line when they want it.
 */
final class SayLine {
	private final KeyPresses presses;

	/** @param presses the key's own: once per press, so holding the key doesn't say the line over and over */
	SayLine(KeyPresses presses) {
		this.presses = presses;
	}

	/**
	 * Call once per game tick with the clicks of the key since the last tick and whether it is down now. On a fresh press
	 * the phrase is worked out ({@code phrase}, only then) and handed to {@code narrator}.
	 */
	void tick(int clicks, boolean down, Supplier<Component> phrase, Consumer<Component> narrator) {
		if (presses.acts(clicks, down) > 0) {
			narrator.accept(phrase.get());
		}
	}

	/**
	 * What is said for the song {@code track} with {@code lyrics} at the song time {@code timeMs} (the time the sky shows,
	 * with the timing settings in it): the line being sung and the song; in a gap the next line; with no words ahead "no
	 * words right now" and the song; "No song playing"; "Lyrics off".
	 */
	static Component phrase(boolean lyricsOn, Track track, Lyrics lyrics, long timeMs) {
		if (!lyricsOn) {
			return Component.translatable("skylyrics.lyrics.off");
		}
		if (track.title().isBlank() && track.artist().isBlank()) {
			return Component.translatable("skylyrics.timing.none");
		}
		Component song = track.artist().isBlank() ? Component.literal(track.title())
				: track.title().isBlank() ? Component.literal(track.artist())
				: Component.translatable("skylyrics.say.song", track.title(), track.artist());
		LyricLine sung = lyrics.get(lyrics.sungIndexAt(timeMs));
		if (sung != null) {
			return Component.translatable("skylyrics.say.line", sung.text().strip(), song);
		}
		LyricLine next = lyrics.nextLineAfter(timeMs);
		return next != null ? Component.translatable("skylyrics.say.next", next.text().strip(), song)
				: Component.translatable("skylyrics.say.silent", song);
	}
}
