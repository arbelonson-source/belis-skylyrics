package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The Recently heard list across the update and back: {@code upgrade/heard-0.8.0.json} is a list as v0.8.0's writer saved
 * it (its field names, Gson's escapes for = and &amp;, a Hebrew title with its direction marks, a Windows cover file), and
 * {@link #read080} and {@link #toJson080} are v0.8.0's reader and writer, copied as released.
 */
class Heard080FileTest {
	@TempDir
	Path dir;

	private final List<HeardLibrary> made = new ArrayList<>();

	@AfterEach
	void settle() {
		made.forEach(HeardLibrary::flush);
	}

	private Path file() {
		return dir.resolve("heard.json");
	}

	private static String resource(String name) throws Exception {
		try (InputStream in = Heard080FileTest.class.getResourceAsStream("/upgrade/" + name)) {
			assertNotNull(in, name);
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	// ---- v0.8.0's HeardLibrary.readSongs, text, number and toJson, as released ----

	private static final int CAP_080 = 200;

	static List<HeardLibrary.Entry> read080(String text) {
		List<HeardLibrary.Entry> out = new ArrayList<>();
		JsonElement root = new Gson().fromJson(text, JsonElement.class);
		if (root == null || !root.isJsonObject()) {
			throw new IllegalStateException("not a JSON object");
		}
		JsonElement songs = root.getAsJsonObject().get("songs");
		if (songs == null || songs.isJsonNull()) {
			return out;
		}
		if (!songs.isJsonArray()) {
			throw new IllegalStateException("\"songs\" is not a list");
		}
		for (JsonElement e : songs.getAsJsonArray()) {
			try {
				if (!e.isJsonObject()) {
					continue;
				}
				JsonObject o = e.getAsJsonObject();
				String title = text080(o, "title");
				if (title.isEmpty()) {
					continue;
				}
				HeardLibrary.Entry entry = new HeardLibrary.Entry(title, text080(o, "artist"), text080(o, "album"), Math.max(0, number080(o, "lengthMs")),
						text080(o, "cover"), text080(o, "uri"), text080(o, "player"));
				if (out.stream().noneMatch(x -> x.key().equals(entry.key())) && out.size() < CAP_080) {
					out.add(entry);
				}
			} catch (RuntimeException bad) {
				// One bad song doesn't cost the rest
			}
		}
		return out;
	}

	private static String text080(JsonObject o, String name) {
		JsonElement e = o.get(name);
		return e != null && e.isJsonPrimitive() ? dev.beli.skylyrics.util.TextCut.limit(e.getAsString(), 1000) : "";
	}

	private static long number080(JsonObject o, String name) {
		JsonElement e = o.get(name);
		try {
			return e != null && e.isJsonPrimitive() ? e.getAsLong() : 0;
		} catch (NumberFormatException ex) {
			return 0;
		}
	}

	static String toJson080(List<HeardLibrary.Entry> entries) {
		JsonArray array = new JsonArray();
		for (HeardLibrary.Entry e : entries) {
			JsonObject o = new JsonObject();
			o.addProperty("title", e.title());
			o.addProperty("artist", e.artist());
			o.addProperty("album", e.album());
			o.addProperty("lengthMs", e.lengthMs());
			o.addProperty("cover", e.coverUrl());
			o.addProperty("uri", e.uri());
			o.addProperty("player", e.player());
			array.add(o);
		}
		JsonObject root = new JsonObject();
		root.add("songs", array);
		return new Gson().toJson(root);
	}

	// ----

	/** A song as 0.8.0 had it, as this version shows it: the names without hidden marks, everything else exactly as saved. */
	private static HeardLibrary.Entry shown(HeardLibrary.Entry e) {
		return new HeardLibrary.Entry(Track.clean(e.title()), Track.clean(e.artist()), Track.clean(e.album()), e.lengthMs(), e.coverUrl(), e.uri(), e.player());
	}

	@Test
	void aList080SavedComesBackWholeAfterTheUpdate() throws Exception {
		String text = resource("heard-0.8.0.json");
		List<HeardLibrary.Entry> had = read080(text);
		assertEquals(5, had.size());
		assertTrue(had.get(2).coverUrl().contains("sqp=") && had.get(2).uri().contains("&list="), "Gson's escapes read back");
		Files.writeString(file(), text);
		List<HeardLibrary.Entry> now = HeardLibrary.read(file());
		assertEquals(had.stream().map(Heard080FileTest::shown).toList(), now, "every song, in its order, with its address, cover and player");
		assertEquals("שיר הלילה", now.get(3).title());
	}

	@Test
	void theListThisVersionSavesIsReadWholeBy080AndComesBackAfter080SavedIt() throws Exception {
		Files.writeString(file(), resource("heard-0.8.0.json"));
		List<HeardLibrary.Entry> had = HeardLibrary.read(file());
		HeardLibrary lib = new HeardLibrary(file(), () -> true, HeardLibrary.NO_OPENER);
		made.add(lib);
		Track heard = new Track("Neon Skyline", "Beli", "Night Drive", 215_000, "https://example.test/cover.jpg", "spotify", "spotify:track:9zY8xW7vU6tS5rQ4pO3nM2");
		lib.record(heard);
		lib.flush();

		List<HeardLibrary.Entry> in080 = read080(Files.readString(file()));
		assertEquals(had.size() + 1, in080.size());
		assertEquals(new HeardLibrary.Entry("Neon Skyline", "Beli", "Night Drive", 215_000, "https://example.test/cover.jpg", "spotify:track:9zY8xW7vU6tS5rQ4pO3nM2", "spotify"),
				in080.get(0));
		assertEquals(had, in080.subList(1, in080.size()), "0.8.0 gets every song back with every field");

		Files.writeString(file(), toJson080(in080)); // 0.8.0 hears nothing new and saves
		assertEquals(in080, HeardLibrary.read(file()), "and this version reads 0.8.0's save whole again");
	}
}
