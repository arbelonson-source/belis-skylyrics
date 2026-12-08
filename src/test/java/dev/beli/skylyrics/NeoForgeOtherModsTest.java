package dev.beli.skylyrics;

//? if neoforge {
/*import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

// How NeoForge's Jade and WTHIT find the top bar's hooks. The classes are only read as bytes: loading them needs the mods.
class NeoForgeOtherModsTest {
	@Test
	void jadeFindsItsPluginByTheAnnotation() throws IOException {
		assertTrue(classText("JadeCompat").contains("Lsnownee/jade/api/WailaPlugin;"));
	}

	@Test
	void wthitFindsItsPluginInTheJarsList() throws IOException {
		try (InputStream list = getClass().getResourceAsStream("/waila_plugins.json")) {
			assertNotNull(list, "waila_plugins.json is not in the NeoForge jar");
			assertTrue(new String(list.readAllBytes(), StandardCharsets.UTF_8).contains("dev.beli.skylyrics.compat.WthitCompat"));
		}
		assertTrue(classText("WthitCompat").contains("mcp/mobius/waila/api/IWailaClientPlugin"));
	}

	private String classText(String name) throws IOException {
		try (InputStream in = getClass().getResourceAsStream("/dev/beli/skylyrics/compat/" + name + ".class")) {
			assertNotNull(in, name + " is not compiled for NeoForge");
			return new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
		}
	}
}
*///?}
