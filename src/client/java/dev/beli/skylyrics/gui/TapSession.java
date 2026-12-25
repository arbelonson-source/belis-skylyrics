package dev.beli.skylyrics.gui;

import java.util.function.LongSupplier;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;

import dev.beli.skylyrics.Tr;
import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.lyrics.LyricLine;
import dev.beli.skylyrics.lyrics.Lyrics;
import dev.beli.skylyrics.lyrics.TapSync;
import dev.beli.skylyrics.media.Track;
import dev.beli.skylyrics.render.LyricsRenderer;

/**
 * What the Tap to sync screen shows and does, without the screen: the song playing now is followed, taps go to a
 * {@link TapSync}, and once they agree the song's own timing is saved, with one Undo. Until then nothing is changed.
 */
final class TapSession {
	/**
	 * The song as it plays now. {@code status} is what the Music tab says of its lyrics (looking, none found);
	 * {@code placed} is false for a player that never says how far into the song it is.
	 */
	record Song(Track track, Lyrics lyrics, String status, long positionMs, boolean playing, boolean placed) {
	}

	enum Page {
		/** Waiting for taps on the coming lines. */
		ASK,
		/** This song can't be tapped along to: {@link TapSession#words} says why. */
		CANT,
		/** The new timing is saved. */
		DONE,
		/** The taps say that the song is in time as it is. */
		ALREADY,
		/** The taps don't agree. */
		MIXED,
		/** The lyrics are further off than a timing can be. */
		TOO_FAR,
		/** The timing from before is back. */
		UNDONE
	}

	/** Presses this soon after the last tap are more of the tapping, not a press of the button that has just come up. */
	static final long SETTLE_NS = 1_000_000_000L;
	private static final long NOTE_NS = 3_000_000_000L;

	private final Supplier<Song> heard;
	private final SkyLyricsConfig cfg;
	private final Runnable save;
	private final LongSupplier clock;

	private Page page = Page.CANT;
	private String reason = "";
	private @Nullable Song now;
	private @Nullable TapSync sync;
	/** The song being tapped along to, or that was, with its lyrics. */
	private Track track = Track.NONE;
	private Lyrics lyrics = Lyrics.NONE;
	/** The song's own timing before the taps changed it. */
	private int before;
	private String note = "";
	private long notedAt;
	private int notes;
	private long turnedAt;
	private long tappedAt = Long.MIN_VALUE / 2;

	TapSession(Supplier<Song> heard, SkyLyricsConfig cfg, Runnable save, LongSupplier clock) {
		this.heard = heard;
		this.cfg = cfg;
		this.save = save;
		this.clock = clock;
		turnedAt = clock.getAsLong() - SETTLE_NS;
	}

	/** Called every frame, and before every tap: reads where the song is. */
	void frame() {
		Song song = heard.get();
		now = song;
		if (page != Page.ASK && page != Page.CANT) {
			return; // how it went stays up, also when the next song starts
		}
		String why = cant(song);
		if (why != null) {
			reason = why;
			sync = null;
			page = Page.CANT;
			return;
		}
		if (sync == null || !same(song.track(), track) || !song.lyrics().sameWords(lyrics)) {
			track = song.track();
			lyrics = song.lyrics();
			sync = new TapSync(lyrics, cfg.syncOffsetMs, cfg.songOffset(track), SkyLyricsConfig.MAX_SONG_OFFSET);
			note = "";
			page = Page.ASK;
		}
		if (song.playing()) {
			sync.at(song.positionMs());
		}
	}

	/** The same song for its timing: title and artist, as the lyrics are looked up (an album that comes late is no new song). */
	private static boolean same(Track a, Track b) {
		return a.title().equals(b.title()) && a.artist().equals(b.artist());
	}

	/** Why this song can't be tapped along to, or null when it can. */
	private static @Nullable String cant(Song song) {
		if (song.track().isNone() || song.lyrics().isEmpty()) {
			return song.status();
		}
		if (!TapSync.canTime(song.lyrics())) {
			return Tr.t("This song has too few timed lines to tap along to");
		}
		return song.placed() ? null : Tr.t("This player doesn't say how far into the song it is, so taps can't set the timing");
	}

	/** The player heard the line now. */
	void tap() {
		frame();
		if (page != Page.ASK || sync == null || now == null) {
			return;
		}
		if (!now.playing()) {
			say(Tr.t("The music is paused"));
			return;
		}
		switch (sync.tap(now.positionMs())) {
			case COUNTED -> {
				tappedAt = clock.getAsLong();
				note = "";
			}
			case EARLY -> say(Tr.t("Too early. Wait until you hear the line"));
			case DOUBLE -> say(Tr.t("One tap for each line"));
			case NOTHING -> {
			}
		}
		switch (sync.step()) {
			case WAITING -> {
			}
			case DONE -> {
				before = cfg.songOffset(track);
				cfg.setSongOffset(track, sync.timing());
				save.run();
				turn(Page.DONE);
			}
			case ALREADY -> turn(Page.ALREADY);
			case MIXED -> turn(Page.MIXED);
			case TOO_FAR -> turn(Page.TOO_FAR);
		}
	}

	/** Another line than the one shown, which was sung already. */
	void skip() {
		frame();
		if (page == Page.ASK && sync != null && now != null && now.playing()) {
			sync.skip(now.positionMs());
		}
	}

	/** Puts the timing from before the taps back. */
	void undo() {
		if (page == Page.DONE) {
			cfg.setSongOffset(track, before);
			save.run();
			turn(Page.UNDONE);
		}
	}

	/** Starts over, with the song that plays now. */
	void again() {
		sync = null;
		turn(Page.CANT);
		frame();
	}

	private void turn(Page to) {
		page = to;
		note = "";
		turnedAt = clock.getAsLong();
	}

	private void say(String words) {
		note = words;
		notedAt = clock.getAsLong();
		notes++;
	}

	Page page() {
		return page;
	}

	/** Whether how it went has only just come up, so that a press now is one more tap. */
	boolean settling() {
		return page != Page.ASK && page != Page.CANT && clock.getAsLong() - turnedAt < SETTLE_NS;
	}

	/** The song this is about, "" for none. */
	String song() {
		return track.isNone() ? "" : Narration.join(track.title(), track.artist());
	}

	/** The words at the top of the page: what to do now, or how it went. */
	String words() {
		return switch (page) {
			case ASK -> line() == null ? Tr.t("No more lines to come. Start the song over, or wait for the next one") : Tr.t("Tap when you hear this line:");
			case CANT -> reason;
			case DONE -> Tr.t("In time now");
			case ALREADY -> Tr.t("This song is in time already");
			case MIXED -> Tr.t("Those taps were too far apart to tell");
			case TOO_FAR -> Tr.t("These lyrics are more than 5 seconds off. They may be for another version of the song");
			case UNDONE -> Tr.t("The old timing is back");
		};
	}

	/** The smaller words under them, "" for none. */
	String under() {
		return switch (page) {
			case ASK, CANT -> "";
			case DONE, UNDONE -> Tr.label(Tr.t("This song"), SkyLyricsScreen.seconds(cfg.songOffset(track)));
			case ALREADY, MIXED, TOO_FAR -> Tr.t("Nothing was changed");
		};
	}

	/** {@link #under} as the Narrator says it: "+1.20 seconds", not "+1.20 s". */
	String spokenUnder() {
		return Narration.speakable(under(), Tr.t("percent"), Tr.t("degrees"), Tr.t("times"), Tr.t("seconds"));
	}

	/** The line to tap on, null when there is none to come. */
	@Nullable String line() {
		LyricLine line = page != Page.ASK || sync == null ? null : lyrics.get(sync.line());
		return line == null ? null : line.sungText();
	}

	/** Once the taps are over: the line sung now as the lyrics show it, "" between lines or when another song plays. */
	String sungNow() {
		if (now == null || page != Page.DONE && page != Page.ALREADY && page != Page.UNDONE || !same(now.track(), track)) {
			return "";
		}
		LyricLine line = lyrics.get(lyrics.sungIndexAt(LyricsRenderer.songTime(now.positionMs(), cfg, track)));
		return line == null ? "" : line.sungText();
	}

	/** How many taps agree so far. */
	int agreed() {
		return page == Page.ASK && sync != null ? sync.agreed() : 0;
	}

	/** Why the last press wasn't counted, for a few seconds; "" for nothing. */
	String note() {
		return clock.getAsLong() - notedAt < NOTE_NS ? note : "";
	}

	/** How many notes there have been, so that the same words twice are said twice. */
	int notes() {
		return notes;
	}

	/** Nanoseconds since the last tap that counted. */
	long sinceTap() {
		return clock.getAsLong() - tappedAt;
	}
}
