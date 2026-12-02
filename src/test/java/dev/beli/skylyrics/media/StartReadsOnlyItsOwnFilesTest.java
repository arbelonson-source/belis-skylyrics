package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.beli.skylyrics.util.SafeFile;

/** The cache folder at start holds up to 3,000 lyrics files: starting the game may list it, but must never read them. */
class StartReadsOnlyItsOwnFilesTest {
	@TempDir
	Path dir;

	@Test
	void startReadsOnlyTheHeardListAndTheSignIn() throws Exception {
		for (int i = 0; i < 3000; i++) {
			Files.writeString(dir.resolve("lyrics-" + i + ".json"), "{}");
		}
		Files.writeString(dir.resolve("heard.json"), "{\"songs\":[]}");
		Files.writeString(dir.resolve("spotify-login.json"), "{}");
		List<String> read = new CopyOnWriteArrayList<>();
		SafeFile.Reader counting = f -> {
			read.add(f.getFileName().toString());
			return Files.readString(f, java.nio.charset.StandardCharsets.UTF_8);
		};

		HeardLibrary heard = new HeardLibrary(dir.resolve("heard.json"), () -> true, HeardLibrary.NO_OPENER, counting);
		new SpotifyWebSource(() -> "", dir.resolve("spotify-login.json"), () -> false, counting);
		heard.flush();

		assertEquals(java.util.Set.of("heard.json", "spotify-login.json"), new java.util.HashSet<>(read));
		assertEquals(2, read.size(), read.toString());
	}
}
