package dev.beli.skylyrics.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.google.gson.JsonParser;

import dev.beli.skylyrics.config.SkyLyricsConfig.Updates;
import dev.beli.skylyrics.util.SafeFile;

/** What Updates becomes when the settings file can't tell: a damaged or newer file must never turn automatic installing on. */
class UpdatesFallbackTest {
	@TempDir
	Path dir;

	private Path file() {
		return dir.resolve("skylyrics.json");
	}

	private SkyLyricsConfig load(String text) throws Exception {
		Files.writeString(file(), text);
		return SkyLyricsConfig.load(file(), SafeFile::readText);
	}

	@Test
	void aFileThatIsNotSettingsFallsBackToNotifyAtLoadAndAtStart() throws Exception {
		for (String text : new String[] {"{\"glow\":", "[]", "null", "42", "\u0000\u0000", "{\"glow\":0.4}}}}"}) {
			SkyLyricsConfig c = load(text);
			assertEquals(Updates.NOTIFY, c.updates, text);
			assertEquals(Updates.NOTIFY, c.updatesAtStart(), text);
		}
	}

	@Test
	void aFileThatIsNotValidTextFallsBackToNotify() throws Exception {
		Files.write(file(), new byte[] {'{', (byte) 0xC3, (byte) 0x28, '}'});
		SkyLyricsConfig c = SkyLyricsConfig.load(file(), SafeFile::readText);
		assertEquals(Updates.NOTIFY, c.updates);
	}

	@Test
	void anUpdatesValueThisVersionDoesNotKnowFallsBackToNotify() throws Exception {
		for (String value : new String[] {"\"AUTO_DOWNLOAD\"", "\"\"", "7", "true", "[1]", "{}"}) {
			SkyLyricsConfig c = load("{\"glow\":0.4,\"updates\":" + value + "}");
			assertEquals(Updates.NOTIFY, c.updates, value);
			assertEquals(Updates.NOTIFY, c.updatesAtStart(), value);
			assertEquals(0.4f, c.glow, 1e-6f, "the rest of the file is read as usual: " + value);
		}
	}

	@Test
	void anUnknownUpdatesValueIsStillWrittenBackWhenAnotherSettingIsSaved() throws Exception {
		SkyLyricsConfig c = load("{\"updates\":\"AUTO_DOWNLOAD\",\"glow\":0.4}");
		c.syncOffsetMs = 250;
		c.save(file());
		var disk = JsonParser.parseString(Files.readString(file())).getAsJsonObject();
		assertEquals("AUTO_DOWNLOAD", disk.get("updates").getAsString());
		assertEquals(250, disk.get("syncOffsetMs").getAsInt());
	}

	@Test
	void noFileIsANewPlayerAndKeepsTheDefaultInstall() throws Exception {
		SkyLyricsConfig c = SkyLyricsConfig.load(file(), SafeFile::readText);
		assertEquals(Updates.INSTALL, c.updates);
		assertEquals(Updates.INSTALL, c.updatesAtStart());
	}

	@Test
	void anEmptyOrBlankFileFallsBackToNotifyLikeADamagedOne() throws Exception {
		for (String text : new String[] {"", "  \n", "\uFEFF", " \t\r\n\t "}) {
			SkyLyricsConfig c = load(text);
			assertEquals(Updates.NOTIFY, c.updates, "chars: " + text.length());
			assertEquals(Updates.NOTIFY, c.updatesAtStart(), "chars: " + text.length());
		}
	}

	@Test
	void anEmptyFileKeepsNotifyAfterTheFirstSave() throws Exception {
		SkyLyricsConfig c = load("");
		c.syncOffsetMs = 250;
		c.save(file());
		var disk = JsonParser.parseString(Files.readString(file())).getAsJsonObject();
		assertEquals("NOTIFY", disk.get("updates").getAsString());
		assertEquals(Updates.NOTIFY, SkyLyricsConfig.load(file(), SafeFile::readText).updates);
	}

	@Test
	void aReadableFileWithoutUpdatesKeepsTheDefaultInstall() throws Exception {
		assertEquals(Updates.INSTALL, load("{\"glow\":0.4}").updates);
	}

	@Test
	void updatesNullFallsBackToNotify() throws Exception {
		SkyLyricsConfig c = load("{\"glow\":0.4,\"updates\":null}");
		assertEquals(Updates.NOTIFY, c.updates);
		assertEquals(Updates.NOTIFY, c.updatesAtStart());
		assertEquals(0.4f, c.glow, 1e-6f);
	}

	@Test
	void everyKnownValueLoadsAsItself() throws Exception {
		for (Updates u : Updates.values()) {
			SkyLyricsConfig c = load("{\"updates\":\"" + u.name() + "\"}");
			assertEquals(u, c.updates);
			assertEquals(u, c.updatesAtStart());
		}
	}
}
