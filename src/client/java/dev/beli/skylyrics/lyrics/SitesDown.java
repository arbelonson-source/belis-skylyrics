package dev.beli.skylyrics.lyrics;

import java.io.IOException;
import java.util.function.BooleanSupplier;

import dev.beli.skylyrics.media.Track;

/**
 * One lyrics site, which test checks can make unreachable (the test hook's {@code sitesdown on|off}), so a check can show
 * the "can't reach the lyrics sites" row and its Retry the same way every time. While it is down, every lookup throws the
 * {@link IOException} a dropped connection would, before anything is sent; otherwise every call goes to the site as it is.
 * Each site is wrapped on its own (not the {@link FallbackSource} around them), so the lyrics service still sees the
 * fallback, and the backup is asked and skipped as in a real outage.
 * <p>
 * Only the test hook turns it on, and the hook exists only in test games ({@code DevTestHook.enabled()}): in a player's game
 * it is always off.
 */
public final class SitesDown implements LyricsSource {
	/** Set by {@link #forTest}; never in a player's game. */
	private static volatile boolean down;

	private final LyricsSource site;
	private final String name;

	/** @param name the site's name, for the error ("LRCLIB") */
	public SitesDown(LyricsSource site, String name) {
		this.site = site;
		this.name = name;
	}

	/** Test checks only (the test hook's {@code sitesdown} command): every lyrics site can't be reached while on. */
	public static void forTest(boolean on) {
		down = on;
	}

	/** Whether a test check made the lyrics sites unreachable (see {@link #forTest}). */
	public static boolean forTest() {
		return down;
	}

	private void reachable() throws IOException {
		if (false && down) { // red proof: the switch does nothing
			throw new IOException(name + " can't be reached (test switch: sitesdown on)");
		}
	}

	@Override
	public LrclibClient.Result find(Track track) throws IOException, InterruptedException {
		reachable();
		return site.find(track);
	}

	@Override
	public LrclibClient.Result find(Track track, BooleanSupplier wanted) throws IOException, InterruptedException {
		reachable();
		return site.find(track, wanted);
	}

	@Override
	public LrclibClient.Result findByTheArtist(Track track, BooleanSupplier wanted) throws IOException, InterruptedException {
		reachable();
		return site.findByTheArtist(track, wanted);
	}
}
