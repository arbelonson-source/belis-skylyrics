package dev.beli.skylyrics.media;

import java.util.Map;

import org.freedesktop.dbus.types.UInt64;
import org.freedesktop.dbus.types.Variant;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/** The song a reader makes of what a player sends, for tests outside this package (the readers' parsing is package-private). */
public final class AsRead {
	private AsRead() {
	}

	/** The Linux reader's song for a player on {@code busName} ("org.mpris.MediaPlayer2.firefox") that plays this. */
	public static Track linux(String busName, String title, String artist, String album, String url) {
		if (MprisSource.discCheck.timeoutMs == DiscFolderCheck.LOOK_TIMEOUT_MS) {
			// The game's own check: a test's folders are on this machine's disk and always answer, however busy it is
			MprisSource.discCheck.timeoutMs = 30_000;
		}
		Map<String, Variant<?>> meta = Map.of(
				"xesam:title", new Variant<>(title),
				"xesam:artist", new Variant<>(new String[] {artist}, "as"),
				"xesam:album", new Variant<>(album),
				"mpris:length", new Variant<>(new UInt64(200_000_000L)),
				"xesam:url", new Variant<>(url));
		Map<String, Variant<?>> all = Map.of("PlaybackStatus", new Variant<>("Playing"), "Position", new Variant<>(10_000_000L),
				"Rate", new Variant<>(1.0), "Metadata", new Variant<>(meta, "a{sv}"));
		MprisSource.Reading reading = MprisSource.reading(busName, all, () -> 0L);
		return reading == null ? Track.NONE : reading.track();
	}

	/** The Windows reader's song for a media session of the app {@code id} ("chrome.exe", "Spotify.exe") that plays this. */
	public static Track windows(String id, String title, String artist, String album) {
		JsonObject o = new JsonObject();
		o.addProperty("index", 0);
		o.addProperty("id", id);
		o.addProperty("title", title);
		o.addProperty("artist", artist);
		o.addProperty("album", album);
		o.addProperty("status", "Playing");
		o.addProperty("rate", 1.0);
		o.addProperty("positionMs", 5_000);
		o.addProperty("startMs", 0);
		o.addProperty("endMs", 200_000);
		o.addProperty("updatedMs", 0);
		o.addProperty("cover", "");
		JsonArray list = new JsonArray();
		list.add(o);
		JsonObject reply = new JsonObject();
		reply.addProperty("ok", true);
		reply.add("sessions", list);
		return WindowsMediaSource.sessions(reply, 1_000_000).getFirst().track();
	}

	/** The Mac reader's song for the Music app's internet radio station {@code station} playing the stream line {@code stream}. */
	public static Track mac(String station, String stream) {
		return MacMediaSource.parse("Music\tplaying\t\t\t" + station + "\t\t" + station + "\t\t\t" + stream + "\n").players().getFirst().track();
	}
}
