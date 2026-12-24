package dev.beli.skylyrics.dev;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import com.mojang.blaze3d.platform.NativeImage;
import dev.beli.skylyrics.util.Platform;
import net.minecraft.client.CameraType;
//? if >=1.21.2 {
import net.minecraft.client.InactivityFpsLimit;
//?}
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.server.MinecraftServer;

import dev.beli.skylyrics.SkyLyricsClient;
import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.gui.SkyLyricsScreen;
import dev.beli.skylyrics.lyrics.LrcParser;
import dev.beli.skylyrics.lyrics.LyricsService;
import dev.beli.skylyrics.lyrics.SitesDown;
import dev.beli.skylyrics.media.DemoSource;

/**
 * Development-only remote control, so the mod can be checked on a hidden screen without a keyboard.
 * Write commands, one per line, to {@code skylyrics-test.txt} in the game folder; the file is read
 * once and deleted. Commands: {@code look <yaw> <pitch>}, {@code gui [tab]}, {@code preview},
 * {@code close}, {@code press <button text>}, {@code hud on|off}, {@code view <0-2>} (first person, behind, in front),
 * {@code lines <a | b | c>} (test lines in place of the demo song's), {@code plain <a | b | c>} (the same as lyrics without timing), {@code cmd <server command>}, {@code guiscale <n>} (0 = auto), {@code lang <code>},
 * {@code shot <name>} (saves the game frame alone to {@code screenshots/<name>.png}, without anything
 * the desktop draws on top), {@code uncap} (no frame limit, vsync or idle slowdown), {@code fps [seconds]} (logs the frame
 * rate over that long), {@code frames <label> <seconds>} (times every rendered frame for that long, 1 to 600 s, and logs
 * one line, {@code FRAMES label=<label> frames=<n> avg_ms=<x> p95_ms=<y> max_ms=<z> p50_ms=<m> p99_ms=<w>}: milliseconds from one frame's
 * start to the next's, the average, the 95th percentile, the longest, the median and the 99th percentile; run {@code uncap} first, or the
 * frame limit is what is measured; a script can {@code wait FRAMES label=<label>} for it), {@code skipdraw on|off} (skips SkyLyrics'
 * drawing, see {@link SkipDraw}, so a {@code frames} run can be compared with and without it), {@code memory <label>} (collects garbage, then logs
 * {@code MEMORY label=<label> used_mb=<n> max_mb=<n> mod_threads=<n> threads=<n>}: the heap the game keeps, the threads named
 * SkyLyrics and all threads; compare it at the start, middle and end of a long run), {@code key <NAME> [ctrl] [shift] [alt]} (a key press and release on the open screen, plus the
 * typed character for letters, digits and space; names: A-Z, 0-9, F1-F25, TAB, ENTER, SPACE, ESCAPE, UP, DOWN, LEFT,
 * RIGHT, PAGE_UP, PAGE_DOWN, HOME, END, BACKSPACE, INSERT, DELETE; before 1.21.9 Ctrl/Shift/Alt only reach code that
 * reads the real keyboard state, so they have no effect there), {@code keydown <NAME> [mods]} and {@code keyup <NAME> [mods]}
 * (only the press or only the release: two keydowns with a sleep between are a held key and its repeat),
 * {@code heap <label>} (collects garbage, then logs {@code HEAP label=.. used_mb=.. committed_mb=.. max_mb=.. nonheap_mb=.. direct_mb=..} and
 * {@code COUNTS label=.. skylyrics_textures=.. lyrics_cache_files=..} plus the size of every non-empty cache of ours), {@code cycle <songs> <seconds>}
 * (made-up songs with their own timed lyrics and generated covers, one after another, until {@code cycle off}; logs {@code CYCLE song=.. round=..}),
 * {@code madeup <n>} (made-up song n on at once),
 * {@code lookagain on|off} (the Music tab's Lyrics row offers "Look again" over the demo's or a made-up song's lyrics, as it
 * does over a player's, for a picture of it; no lyrics lookup is made, not even when the button is pressed),
 * {@code sitesdown on|off} (every lyrics site lookup fails as if the site can't be reached, so the "can't reach the lyrics
 * sites" row and its Retry can be checked; a saved answer and a .lrc beside the song still show; logs "Test hook: the lyrics
 * sites are down ..." or "... are back"),
 * {@code type <text>} (typed characters on the open screen)
 * and {@code hover <x> <y>} (moves the mouse over the open screen, in scaled GUI pixels). These do nothing but log
 * when no screen is open.
 * <p>
 * Controller (needs the Controlify mod, {@code extra_mods=controlify}): {@code pad connect} plugs in a virtual SDL gamepad,
 * which Controlify reads like a real one (only the hardware is made up). {@code pad press <button>} presses one button
 * ({@code a b x y back guide start ls rs lb rb up down left right}) for one reading of it (a frame, or a game tick); when it has been let go it logs
 * "Test hook: pad pressed <button>; screen=.. focus=.. mode=.. pointer=.. moves=.." (pointer: Controlify's own mouse
 * pointer; moves: how often SkyLyrics' screens moved their focus for this press).
 * On SkyLyrics' own screens it says their own focus instead of Minecraft's: "screen=SkyLyricsScreen tab='..' focus='..'
 * value='..'" and "screen=LibraryScreen section='..' focus='cover 1 ..' opened='..'" (a script can {@code expect} these).
 * {@code pad stick <x> <y> <ms>} pushes the left stick (-1 to 1, right and down above 0), which moves that pointer.
 * {@code pad bind <part of an action's id> <button>} gives one of Controlify's actions a button, as its controls screen
 * does: {@code pad bind skylyrics.open_settings left}. {@code pad status} logs where things stand.
 * <p>
 * {@code use} presses the Use key (right click) once, as a click would: with the player looking at a bed at night they
 * lie down, and an item like a spyglass starts to be used. {@code hold use on} keeps the Use key held down (a spyglass
 * stays up) and {@code hold use off} lets go. A held key is let go by itself when the world closes, so it can't stay stuck.
 * <p>
 * {@code hold <mapping> <ms>} holds a key binding down for that many milliseconds, then lets go by itself, as the player
 * holding the key would: {@code hold key.playerlist 2000} shows the player list, {@code hold key.sneak 500} sneaks (the full name
 * of the binding as options.txt has it without {@code key_}; {@code playerlist} alone also works). An unknown name logs
 * "Test hook: no key mapping ..." and nothing else happens.
 * <p>
 * {@code unbind <mapping>} unbinds a key binding, as Escape on it in Controls does, without saving options.txt:
 * {@code unbind skylyrics.open_settings} or {@code unbind skylyrics.library} (names as for {@code hold}). It logs
 * "Test hook: unbound ...", or "Test hook: no key mapping ..." for an unknown name.
 * <p>
 * {@code debug on|off} opens or closes the F3 debug screen, as the F3 key does. {@code debug where} logs "Test hook: debug
 * where: ..." with how far down SkyLyrics last saw each of F3's columns reach ("none seen lately" when it saw none).
 * {@code debug scale <n>} sets the GUI scale F3 is drawn at (26.3 and later; -1 the game's own, 0 Auto).
 * <p>
 * World changes: {@code pause} opens the pause menu, as Escape does in a world ({@code pause nomenu} pauses as F3 + Esc
 * does, with no menu drawn). {@code quit} leaves the world to the title
 * screen, as the pause menu's "Save and Quit to Title" does (the single-player world is saved before the command returns).
 * {@code join <world folder name>} (e.g. {@code join SkyTest}) joins that single-player world from the title screen, as
 * quick play does. {@code inventory} opens the player's inventory screen (the survival one; the creative inventory shows no
 * paper doll, so run {@code cmd gamemode survival @p} first). {@code chat} opens the chat screen with an empty line, as the
 * T key does ({@code close} closes it). Each only logs "Test hook: ... (not in a world)" or similar when used in the wrong
 * state: {@code pause}, {@code quit}, {@code inventory} and {@code chat} need a world ({@code pause} and {@code chat} also
 * no screen open), {@code join} needs the title screen or any state without a world.
 * <p>
 * {@code burst <name> <count> <everyMs>} grabs the game frame {@code count} times (1 to 60), {@code everyMs} apart (0 = every
 * rendered frame), one grab per rendered frame, and saves them as {@code screenshots/<name>_00.png}, {@code _01}, ...
 * The frames are kept in memory and only written (on another thread) after the last grab, so encoding does not slow
 * the frames being caught. {@code burstat <name> <count> <everyMs>} first waits until the lyrics move to the next line
 * (so the first frame is the crosshair flash's peak, the start of a slide), and gives up after 10 s. One burst at a time.
 * <p>
 * {@code click <x> <y>} left-clicks and releases at that spot of the open screen, in scaled GUI pixels. {@code scroll <amount>}
 * scrolls the open screen's centre by that much (negative scrolls the other way; fractions like 0.1 are a trackpad's small
 * steps), and {@code scroll <x> <y>} scrolls sideways by {@code x} too, as the game gives it (up to 26.2 above 0 is to the
 * left, from 26.3 to the right). {@code search <text>} types into the
 * settings screen's search box. {@code screen <class name>} opens another mod's screen by class name (e.g. Mod Menu's list).
 * {@code title} opens the title screen, which {@code screen} can't in the production client. {@code set <field> <value>} changes
 * one config field without saving it (the settings screen saves everything when it closes). {@code fastlines <ms> <a | b | c>} is {@code lines} with one line every
 * {@code ms} milliseconds. {@code attack on|off} holds the Attack key down or lets go.
 * {@code meteor [yaw] [elevation]} starts one shooting star right now (it needs the sky shown at night with the
 * {@code shootingStars} setting on; otherwise it logs why not). Without numbers it starts where the camera looks, at the
 * camera's elevation kept within the 42 to 70 degrees stars fall from; {@code yaw} is a player's yaw in degrees (as
 * {@code look} takes) and {@code elevation} is degrees above the horizon, used as given (5 to 85). It logs
 * "Test hook: meteor started". A star lasts about a second, so follow it with {@code burst}.
 * <p>
 * NeoForge only: {@code mods <mod id>} opens the Mods list with that mod selected, as a click on it does, and logs whether
 * its Config button is on ({@code press Config} then presses it). {@code controls} opens Options > Controls > Key Binds
 * ({@code controls skylyrics} scrolls it to this mod's keys). {@code dbus} connects to the Linux session bus the way the
 * music reader does and logs "Test hook: Linux music reader (dbus) works: ..." or "Test hook: could not load the Linux music
 * reader (dbus)" with the cause.
 * <p>
 * {@code barprobe} logs, at INFO with "Test hook: barprobe" in each line, the numbers the top bar used for its next
 * frame that draws a lyric line: the line's layout, the box its text and highlight are cut to, each word's measured and
 * drawn width and glyph edges, the highlight box and the pose matrices (pose and glyph edges only where the game version offers them).
 * <p>
 * {@code song <title> | <artist>} has the demo song reported with that title and artist (the artist after the last "|"),
 * so a check can show odd song details in the bar and on the Record card; {@code \}{@code uXXXX} stands for that
 * character (an emoji's style selector {@code \}{@code uFE0F}, Arabic letters). It keeps the demo's length, lyrics and
 * player, and the bar treats it as a song change. {@code song} alone goes back to the demo's own name. It logs
 * "Test hook: the demo song is now ...".
 * <p>
 * {@code songlength <seconds>} has the demo song reported with that length ({@code 0}: none, as a browser sends at first;
 * the demo still loops every 78 s). {@code songlength 0}, then {@code song <title> | <artist>} (which keeps that length),
 * then {@code songlength 78} plays a song whose length comes in a while after its name. It logs
 * "Test hook: the demo song's length is now ... s".
 * <p>
 * {@code seek <seconds>} moves the demo song to that second (decimal, e.g. {@code seek 12.5}); a leading sign is relative to
 * now ({@code seek -3} three seconds back, {@code seek +3} forward). It goes through the tracker like the Now playing bar's
 * click, so the lyrics notice the jump as they would a player's seek; the position shows from the next poll. Only the demo
 * song can be seeked: otherwise it logs "Test hook: seek needs the demo song". {@code where} logs the position and the line
 * the lyrics show there, e.g. "Test hook: at 23.40 s, line 5 'Six seven eight'" (line -1 before the first line).
 * <p>
 * {@code shaders} logs "Test hook: shaders on" or "Test hook: shaders off": whether Iris reports a shader pack in use,
 * the answer the sky drawing goes by (game-check.sh's shader pack option checks it).
 * <p>
 * {@code option <name> <value>} sets one of the game's own video options for this run, as Video Settings does, without
 * saving options.txt: {@code option renderDistance 4} (chunks; the world and a server's view distance follow within a
 * tick), {@code option clouds off|fast|fancy}, {@code option cloudRange 32} (Cloud Distance in chunks, 1.21.6 and newer;
 * older versions only log that they have none). It logs "Test hook: option ... is now ...".
 * <p>
 * Resources: {@code reload} loads every resource again, as F3 + T does. {@code pack <id> on|off} turns a resource pack on
 * or off as the Resource Packs screen does, saved in options.txt, and reloads when that changed the packs in use:
 * {@code pack high_contrast on} is Accessibility > High Contrast, {@code pack programmer_art on} the built-in Programmer
 * Art. An unknown id logs "Test hook: pack ... ignored" with the ids there are. {@code unicode on|off} sets Options >
 * Language > Force Unicode Font (the letters change in place, with no reload) and logs "Test hook: Force Unicode Font is
 * now ...". Whenever the loading screen goes away (any reload, also from {@code lang}) the hook logs
 * "Test hook: resources reloaded", so a script can {@code wait resources reloaded}.
 * <p>
 * {@code music pause} and {@code music play} pause or play the music, as the play/pause key does, only when it isn't so
 * already (it reads the player's last poll, so leave a moment after the song starts). The song stays where it is, and
 * {@code seek} still moves a paused demo song, which stays paused. It logs "Test hook: music pause sent" (or play), or
 * "Test hook: the music is already paused" (or playing).
 */
public final class DevTestHook {
	private final Path file = Platform.gameDir().resolve("skylyrics-test.txt");
	private int countdown;
	/** Whether the resource loading screen was up last tick, so the end of a reload is logged once. */
	private boolean wasLoading;
	/** Ticks left of a frame-rate measurement, and the rate it saw each second so far. */
	private int fpsLeft;
	private final List<Integer> fpsSeen = new ArrayList<>();
	/** A {@code frames} measurement in progress (null when none): its label, when it ends, and the frame times so far. */
	private FrameStats.Plan framesPlan;
	private long framesEnd;
	private FrameStats framesStats;
	/** When the last rendered frame started, to time the next one against. */
	private long lastFrameStart;

	/** The running hook, for the per-frame call; null whenever the hook is off. */
	private static volatile DevTestHook active;
	/** A burst in progress: waiting for a line change, then grabbing, then waiting for the pictures to arrive. */
	private BurstPlan.Burst burst;
	private boolean burstWaiting;
	private long burstWaitStart;
	private float lastSince = Float.NaN;
	private long burstStart;
	private int burstTaken;
	private NativeImage[] burstImages;
	private AtomicInteger burstArrived;

	public DevTestHook() {
		active = this;
	}

	/** Whether {@code hold use on} has the Use key held down. */
	private boolean holdingUse;
	/** Key bindings held down by {@code hold <mapping> <ms>}, with their release times. */
	private final DevKeys.HoldSchedule<net.minecraft.client.KeyMapping> holds = new DevKeys.HoldSchedule<>();

	/** Called once per rendered frame by the game loop; a no-op unless the test hook is on. */
	public static void frame(Minecraft client) {
		DevTestHook hook = active;
		if (hook != null) {
			if (hook.holdingUse && client.level == null) {
				hook.holdingUse = false; // the world closed: never leave the key stuck down
				client.options.keyUse.setDown(false);
			}
			hook.keepHolds(client);
			hook.pad.frame(what -> hook.padState(client, what));
			hook.timeFrame();
			try {
				hook.onFrame(client);
			} catch (RuntimeException e) {
				SkyLyricsClient.LOG.warn("Test hook burst failed", e);
				hook.abortBurst();
			}
		}
	}

	/** The made-up gamepad of the {@code pad} commands. */
	private final DevPad pad = new DevPad(message -> SkyLyricsClient.LOG.info("Test hook: {}", message));

	private void pad(Minecraft client, String arg) {
		String[] words = arg.strip().split("\\s+");
		switch (words[0]) {
			case "connect" -> pad.connect();
			case "press" -> pad.press(words[1]);
			case "stick" -> pad.stick(words[1], words[2], words[3]);
			case "bind" -> pad.bind(words[1], words[2]);
			case "status" -> padState(client, "status");
			default -> SkyLyricsClient.LOG.warn("Test hook: unknown command pad {}", arg);
		}
	}

	private void padState(Minecraft client, String what) {
		SkyLyricsClient.LOG.info("Test hook: {}", DevPad.line(what, currentScreen(client), pad.state()));
	}

	/** Adds the time since the last frame started to a running {@code frames} measurement, and logs it when its time is up. */
	private void timeFrame() {
		long now = System.nanoTime();
		long before = lastFrameStart;
		lastFrameStart = now;
		if (framesPlan == null || before == 0) {
			return;
		}
		if (now >= framesEnd) {
			SkyLyricsClient.LOG.info(framesStats.line(framesPlan.label()));
			framesPlan = null;
			framesStats = null;
		} else {
			framesStats.add(now - before);
		}
	}

	/** "frames <label> <seconds>": starts timing every rendered frame; the result is logged as one FRAMES line. */
	private void frames(String arg) {
		FrameStats.Plan plan = FrameStats.parse(arg);
		if (framesPlan != null) {
			SkyLyricsClient.LOG.warn("Test hook: frames {} ignored, {} is still being measured", plan.label(), framesPlan.label());
			return;
		}
		framesStats = new FrameStats();
		framesEnd = System.nanoTime() + plan.seconds() * 1_000_000_000L;
		framesPlan = plan;
		SkyLyricsClient.LOG.info("Test hook: measuring frames {} for {} s", plan.label(), plan.seconds());
	}

	/**
	 * "memory <label>": collects garbage, then logs {@code MEMORY label=<label> used_mb=.. max_mb=.. mod_threads=.. threads=..}
	 * (the heap the game keeps, the threads named SkyLyrics, all threads), for a long run to compare at its start, middle and end.
	 * A script can {@code wait MEMORY label=<label>}.
	 */
	private static void memory(String arg) {
		String label = arg.strip();
		System.gc();
		System.gc();
		Runtime rt = Runtime.getRuntime();
		int mod = 0;
		java.util.Set<Thread> all = Thread.getAllStackTraces().keySet();
		for (Thread t : all) {
			if (t.getName().startsWith("SkyLyrics")) {
				mod++;
			}
		}
		SkyLyricsClient.LOG.info("Test hook: {}", FrameStats.memoryLine(label, rt.totalMemory() - rt.freeMemory(), rt.maxMemory(), mod, all.size()));
	}

	/**
	 * Lets go of the held key bindings whose time is up and presses the others again. Vanilla resets keys when a screen
	 * opens or closes and when the window changes focus, so a hold is pressed anew every frame and tick until its time ends.
	 */
	private void keepHolds(Minecraft client) {
		for (net.minecraft.client.KeyMapping mapping : holds.expire(System.nanoTime() / 1_000_000L)) {
			mapping.setDown(false);
			SkyLyricsClient.LOG.info("Test hook: released {}", mapping.getName());
		}
		for (net.minecraft.client.KeyMapping mapping : holds.held()) {
			mapping.setDown(true);
		}
	}

	/** "hold <mapping> <ms>": presses a key binding as its key would and lets go after the time, even if the script moves on. */
	private void hold(Minecraft client, String arg) {
		Boolean legacy = DevKeys.legacyUse(arg);
		if (legacy != null) {
			holdingUse = legacy;
			client.options.keyUse.setDown(holdingUse);
			return;
		}
		DevKeys.Hold hold = DevKeys.parseHold(arg);
		net.minecraft.client.KeyMapping found = null;
		for (net.minecraft.client.KeyMapping mapping : client.options.keyMappings) {
			if (mapping.getName().equals(hold.mapping())) {
				found = mapping;
				break;
			}
		}
		if (found == null) {
			SkyLyricsClient.LOG.warn("Test hook: no key mapping {}", hold.mapping());
			return;
		}
		if (!holds.held().contains(found)) {
			// As the keyboard handler does on a key press: the click is counted too (Use and Attack read clicks, not the down state)
			com.mojang.blaze3d.platform.InputConstants.Key key = com.mojang.blaze3d.platform.InputConstants.getKey(found.saveString());
			if (key.getValue() != com.mojang.blaze3d.platform.InputConstants.UNKNOWN.getValue()) {
				net.minecraft.client.KeyMapping.click(key);
			}
		}
		holds.hold(found, System.nanoTime() / 1_000_000L, hold.ms());
		found.setDown(true);
		SkyLyricsClient.LOG.info("Test hook: holding {} for {} ms", hold.mapping(), hold.ms());
	}

	/**
	 * "bind <mapping> <key>": puts the key on the binding, as picking it in Controls does (not saved), so {@code hold} can
	 * press a binding that starts with no key, like the timing keys: "bind skylyrics.lyrics_late period".
	 */
	private static void bind(Minecraft client, String arg) {
		DevKeys.Bind bind = DevKeys.parseBind(arg);
		for (net.minecraft.client.KeyMapping mapping : client.options.keyMappings) {
			if (mapping.getName().equals(bind.mapping())) {
				mapping.setKey(com.mojang.blaze3d.platform.InputConstants.getKey(bind.key()));
				net.minecraft.client.KeyMapping.resetMapping();
				SkyLyricsClient.LOG.info("Test hook: {} is on {}", bind.mapping(), bind.key());
				return;
			}
		}
		SkyLyricsClient.LOG.warn("Test hook: no key mapping {}", bind.mapping());
	}

	/** "unbind <mapping>": the binding's key becomes the unknown key, as Escape on it in Controls sets it (not saved). */
	private static void unbind(Minecraft client, String arg) {
		String name = DevKeys.mappingName(arg);
		for (net.minecraft.client.KeyMapping mapping : client.options.keyMappings) {
			if (mapping.getName().equals(name)) {
				mapping.setKey(com.mojang.blaze3d.platform.InputConstants.UNKNOWN);
				net.minecraft.client.KeyMapping.resetMapping();
				SkyLyricsClient.LOG.info("Test hook: unbound {}", name);
				return;
			}
		}
		SkyLyricsClient.LOG.warn("Test hook: no key mapping {}", name);
	}

	private void startBurst(String arg, boolean atLineChange) {
		BurstPlan.Burst parsed = BurstPlan.parse(arg);
		if (burst != null) {
			SkyLyricsClient.LOG.warn("Test hook: a burst is already running, {} ignored", parsed.name());
			return;
		}
		burst = parsed;
		burstTaken = 0;
		burstImages = new NativeImage[parsed.count()];
		burstArrived = new AtomicInteger();
		burstWaiting = atLineChange;
		burstWaitStart = System.nanoTime();
		lastSince = Float.NaN;
		if (atLineChange) {
			SkyLyricsClient.LOG.info("Test hook: burst {} waits for the next lyric line", parsed.name());
		}
	}

	private void abortBurst() {
		if (burstImages != null) {
			for (NativeImage image : burstImages) {
				if (image != null) {
					image.close();
				}
			}
		}
		burst = null;
		burstImages = null;
		burstWaiting = false;
	}

	private void onFrame(Minecraft client) {
		if (burst == null || burstTaken >= burst.count()) {
			return;
		}
		long now = System.nanoTime();
		if (burstWaiting) {
			float since = SkyLyricsClient.get().renderer().secondsSinceFlashStart();
			boolean changed = BurstPlan.lineChanged(lastSince, since);
			lastSince = since;
			if (!changed) {
				if (BurstPlan.gaveUp(now - burstWaitStart)) {
					SkyLyricsClient.LOG.warn("Test hook: burst {} gave up, the lyrics did not move to a new line in 10 s", burst.name());
					burst = null;
					burstImages = null;
					burstWaiting = false;
				}
				return;
			}
			burstWaiting = false;
		}
		if (burstTaken == 0) {
			burstStart = now;
			SkyLyricsClient.LOG.info("Test hook: burst {} starts, {} frames every {} ms", burst.name(), burst.count(), burst.everyMs());
		}
		if (BurstPlan.due(burstTaken, now - burstStart, burst.everyMs())) {
			grabFrame(client, burstTaken++);
		}
	}

	/** Takes the game frame as the {@code shot} command does, keeping the picture in memory. */
	private void grabFrame(Minecraft client, int index) {
		NativeImage[] images = burstImages;
		AtomicInteger arrived = burstArrived;
		BurstPlan.Burst mine = burst;
		java.util.function.Consumer<NativeImage> keep = image -> {
			images[index] = image;
			if (arrived.incrementAndGet() == mine.count()) {
				writeBurst(client.gameDirectory.toPath().resolve("screenshots"), mine, images);
			}
		};
		//? if >=26.2 {
		/*Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), keep);
		*///?} else if >=1.21.5 {
		Screenshot.takeScreenshot(client.getMainRenderTarget(), keep);
		//?} else {
		/*keep.accept(Screenshot.takeScreenshot(client.getMainRenderTarget()));
		*///?}
		if (index == mine.count() - 1) {
			burst = null;
		}
	}

	/** Encodes and writes the pictures off the render thread, closing each one. */
	private static void writeBurst(Path dir, BurstPlan.Burst done, NativeImage[] images) {
		Thread writer = new Thread(() -> {
			int written = 0;
			try {
				Files.createDirectories(dir);
				for (int i = 0; i < images.length; i++) {
					try {
						images[i].writeToFile(dir.resolve(BurstPlan.fileName(done.name(), i) + ".png"));
						written++;
					} catch (IOException e) {
						SkyLyricsClient.LOG.warn("Test hook: could not write burst frame {}", i, e);
					} finally {
						images[i].close();
					}
				}
			} catch (IOException e) {
				SkyLyricsClient.LOG.warn("Test hook: could not create {}", dir, e);
				for (NativeImage image : images) {
					image.close();
				}
			}
			SkyLyricsClient.LOG.info("Test hook: burst {} wrote {} of {} files to {}", done.name(), written, images.length, dir);
		}, "skylyrics-burst-writer");
		writer.setDaemon(true);
		writer.start();
	}

	/** On in the dev game, and in runProductionClient, which sets -Dskylyrics.testHook=true. */
	public static boolean enabled() {
		return TestHookSwitch.enabled();
	}

	/** The made-up songs {@code cycle} plays: how many, how many ticks each is shown, the one on now, ticks left for it. */
	private int cycleSongs;
	private int cycleTicks;
	private int cycleIndex;
	private int cycleLeft;

	/**
	 * "cycle <songs> <seconds>": plays made-up songs 0 to songs-1 one after another, each for that many seconds, then again from
	 * the first, until "cycle off". Each has its own timed lyrics and its own generated cover picture (written to memcycle/ in
	 * the game folder), so the song changes go through the same cover and lyrics paths a player's do. Logs "CYCLE song=<n>
	 * round=<r>" at every change. For .github/checks/memory.txt; "heap <label>" reads what the game keeps.
	 */
	private void cycle(Minecraft client, String arg) {
		String[] a = arg.strip().split("\\s+");
		if (a[0].equals("off")) {
			cycleSongs = 0;
			DemoSource.songForTest("", "", "", null);
			SkyLyricsClient.LOG.info("Test hook: cycle off");
			return;
		}
		cycleSongs = Math.max(1, Math.min(500, Integer.parseInt(a[0])));
		cycleTicks = Math.max(20, (int) Math.round(Double.parseDouble(a[1]) * 20));
		cycleIndex = -1;
		cycleLeft = 0;
		SkyLyricsClient.LOG.info("Test hook: cycle {} songs, {} ticks each", cycleSongs, cycleTicks);
	}

	private void cycleTick(Minecraft client) {
		if (cycleSongs <= 0 || --cycleLeft > 0) {
			return;
		}
		cycleLeft = cycleTicks;
		cycleIndex++;
		try {
			MemoryCheck.play(client, cycleIndex % cycleSongs);
			SkyLyricsClient.get().tracker().seek(0);
			SkyLyricsClient.LOG.info("Test hook: CYCLE song={} round={}", cycleIndex % cycleSongs, cycleIndex / cycleSongs);
		} catch (RuntimeException e) {
			SkyLyricsClient.LOG.warn("Test hook: cycle could not play song {}", cycleIndex, e);
		}
	}

	public void tick(Minecraft client) {
		pad.tick(what -> padState(client, what));
		keepHolds(client);
		cycleTick(client);
		boolean loadingNow = loading(client);
		if (wasLoading && !loadingNow) {
			SkyLyricsClient.LOG.info("Test hook: resources reloaded");
		}
		wasLoading = loadingNow;
		if (fpsLeft > 0 && --fpsLeft % 20 == 0) {
			fpsSeen.add(client.getFps());
			if (fpsLeft == 0) {
				// The first second still counts frames from before the command
				List<Integer> seen = fpsSeen.subList(1, fpsSeen.size());
				SkyLyricsClient.LOG.info("Test hook: fps average {} lowest {} over {}s",
						seen.stream().mapToInt(Integer::intValue).average().orElse(0),
						seen.stream().mapToInt(Integer::intValue).min().orElse(0), seen.size());
			}
		}
		if (--countdown > 0) {
			return;
		}
		countdown = 10;
		if (!Files.exists(file)) {
			return;
		}
		List<String> lines;
		try {
			lines = Files.readAllLines(file);
			Files.delete(file);
		} catch (IOException e) {
			SkyLyricsClient.LOG.warn("Test hook could not read {}", file, e);
			return;
		}
		for (String line : lines) {
			String trimmed = line.strip();
			if (!trimmed.isEmpty()) {
				run(client, trimmed);
			}
		}
	}

	/**
	 * "lines a | b | c": swaps the demo song's lyrics for these test lines, one every four seconds, looping over the
	 * song, so other scripts (Arabic, Hebrew) can be checked. Only for short test phrases, never real lyrics.
	 */
	private static void lines(Minecraft client, String arg) {
		swapLyrics(LrcParser.parseSynced(TimedLrc.of(arg, 4000, DemoSource.TRACK.lengthMs())));
	}

	/**
	 * "romaji a | b | c": gives the lines of the lyrics on show (the demo song's, or those of "lines") these romaji in turn, a
	 * part for each line with words, so a check can show the small line under the sung one (the demo has none of its own).
	 * "romaji" alone takes them away again. Made-up test phrases only, never real lyrics.
	 */
	private static void romaji(String arg) {
		dev.beli.skylyrics.lyrics.Lyrics shown = SkyLyricsClient.get().lyrics().lyrics();
		String[] parts = arg.isBlank() ? new String[0] : arg.strip().split("\\s*\\|\\s*");
		java.util.List<dev.beli.skylyrics.lyrics.LyricLine> lines = new java.util.ArrayList<>();
		int next = 0;
		for (dev.beli.skylyrics.lyrics.LyricLine line : shown.lines()) {
			String romaji = parts.length == 0 || line.isBreak() ? "" : parts[next++ % parts.length];
			lines.add(line.withRomaji(romaji));
		}
		swapLyrics(new dev.beli.skylyrics.lyrics.Lyrics(lines, shown.synced(), shown.instrumental()));
	}

	/**
	 * "translated a / x | b / y": like "lines", but each "a / x" is two lines with the same stamp, an original and its
	 * translation, as some lyrics sites write them. Made-up test phrases only, never real lyrics.
	 */
	private static void translated(String arg) {
		swapLyrics(LrcParser.parseSynced(TimedLrc.sameStamp(arg, 4000, DemoSource.TRACK.lengthMs())));
	}

	// "lrc [00:08.00]<00:08.00>a <00:11.00>b | [00:12.00]c": raw LRC lines, given as written (enhanced LRC's word stamps
	// too), cut at "|". Made-up test phrases only, never real lyrics.

	/**
	 * "lrclib {json}": shows what this LRCLIB answer would (one song's JSON on one line, with "hasWordSync" and "lyricsfile"
	 * for word times), and logs how many of its lines are timed word by word. Made-up answers only, never real lyrics.
	 */
	private static void lrclib(String arg) {
		SkyLyricsClient.get().lyrics().swapAnswerForTest(arg);
		dev.beli.skylyrics.lyrics.Lyrics shown = SkyLyricsClient.get().lyrics().lyrics();
		long timed = java.util.stream.IntStream.range(0, shown.lines().size()).filter(shown::wordTimed).count();
		SkyLyricsClient.LOG.info("Test hook: lrclib answer with {} lines, {} timed word by word", shown.lines().size(), timed);
	}

	/** "fastlines ms a | b | c": like "lines", but one line every {@code ms} milliseconds (fast songs, rap). */
	private static void fastLines(String arg) {
		String[] stepAndLines = arg.split("\\s+", 2);
		swapLyrics(LrcParser.parseSynced(TimedLrc.of(stepAndLines.length > 1 ? stepAndLines[1] : "", Integer.parseInt(stepAndLines[0]),
				DemoSource.TRACK.lengthMs())));
	}

	/** "plain a | b | c": like "lines", but as lyrics without timing, spread over the demo song the way plain lyrics are. */
	private static void plain(String arg) {
		swapLyrics(LrcParser.parsePlain(String.join("\n", arg.split("\\s*\\|\\s*")), DemoSource.TRACK.lengthMs()));
	}

	private static void swapLyrics(dev.beli.skylyrics.lyrics.Lyrics lyrics) {
		SkyLyricsClient.get().lyrics().swapLyricsForTest(lyrics);
	}

	/** "scroll -1": up and down only; "scroll 0.5 0": sideways by 0.5 and not up or down. */
	private static double scrollX(String arg) {
		String[] xy = arg.strip().split("\\s+");
		return xy.length > 1 ? Double.parseDouble(xy[0]) : 0;
	}

	private static double scrollY(String arg) {
		String[] xy = arg.strip().split("\\s+");
		return Double.parseDouble(xy[xy.length > 1 ? 1 : 0]);
	}

	/** "seek 12.5" / "seek -3": moves the demo song through the tracker, as the Now playing bar's click does. */
	private static void seek(String arg) {
		dev.beli.skylyrics.media.MediaTracker tracker = SkyLyricsClient.get().tracker();
		if (!DemoSource.PLAYER.equals(tracker.track().player())) {
			SkyLyricsClient.LOG.warn("Test hook: seek needs the demo song");
			return;
		}
		long target = SeekArg.targetMs(arg.strip(), tracker.positionMs(), DemoSource.TRACK.lengthMs());
		tracker.seek(target);
		SkyLyricsClient.LOG.info("Test hook: seeking to {} s", String.format(java.util.Locale.ROOT, "%.2f", target / 1000.0));
	}

	/** "music pause" / "music play": the music's play/pause, as the play/pause key presses it, only when it isn't so already. */
	private static void music(String arg) {
		boolean play = switch (arg.strip()) {
			case "play" -> true;
			case "pause" -> false;
			default -> throw new IllegalArgumentException("music needs play or pause: '" + arg + "'");
		};
		dev.beli.skylyrics.media.MediaTracker tracker = SkyLyricsClient.get().tracker();
		if (tracker.playing() == play) {
			SkyLyricsClient.LOG.info("Test hook: the music is already {}", play ? "playing" : "paused");
		} else {
			tracker.playPause();
			SkyLyricsClient.LOG.info("Test hook: music {} sent", play ? "play" : "pause");
		}
	}

	/** "where": logs the song position and the line the lyrics show there (the renderer's own time: offset and lead included). */
	private static void where() {
		SkyLyricsClient mod = SkyLyricsClient.get();
		dev.beli.skylyrics.media.Track track = mod.tracker().track();
		long position = mod.tracker().positionMs();
		dev.beli.skylyrics.lyrics.Lyrics lyrics = mod.lyrics().lyrics();
		int index = lyrics.indexAt(position + SkyLyricsConfig.get().offsetFor(track) + dev.beli.skylyrics.render.LyricsRenderer.LEAD_MS);
		dev.beli.skylyrics.lyrics.LyricLine line = lyrics.get(index);
		SkyLyricsClient.LOG.info("Test hook: at {} s, line {} '{}'", String.format(java.util.Locale.ROOT, "%.2f", position / 1000.0), index,
				line == null ? "" : line.text());
	}

	/** "option renderDistance 4" / "option clouds fancy" / "option cloudRange 32": a video option, as Video Settings sets it (not saved). */
	private static void option(Minecraft client, String arg) {
		VideoOption.Setting setting = VideoOption.parse(arg);
		net.minecraft.client.Options options = client.options;
		switch (setting.kind()) {
			case RENDER_DISTANCE -> {
				options.renderDistance().set(setting.chunks());
				SkyLyricsClient.LOG.info("Test hook: option renderDistance is now {} (drawn {})", options.renderDistance().get(),
						options.getEffectiveRenderDistance());
			}
			case CLOUDS -> {
				options.cloudStatus().set(net.minecraft.client.CloudStatus.valueOf(setting.clouds()));
				SkyLyricsClient.LOG.info("Test hook: option clouds is now {}", options.cloudStatus().get());
			}
			case CLOUD_RANGE -> {
				//? if >=1.21.6 {
				options.cloudRange().set(setting.chunks());
				SkyLyricsClient.LOG.info("Test hook: option cloudRange is now {}", options.cloudRange().get());
				//?} else {
				/*SkyLyricsClient.LOG.warn("Test hook: option cloudRange is not in this version (its clouds reach a fixed distance)");
				*///?}
			}
		}
	}

	/**
	 * "pack id on|off": turns a resource pack on or off as the Resource Packs screen's Done does (saved in options.txt), and
	 * reloads the resources when that changed the packs in use. Accessibility > High Contrast does exactly this with the
	 * pack "high_contrast".
	 */
	private static void pack(Minecraft client, String arg) {
		PackArg.Pack pack = PackArg.parse(arg);
		net.minecraft.server.packs.repository.PackRepository repository = client.getResourcePackRepository();
		if (!repository.isAvailable(pack.id())) {
			SkyLyricsClient.LOG.warn("Test hook: pack {} ignored (no such pack; there are {})", pack.id(), repository.getAvailableIds());
			return;
		}
		boolean changed = pack.on() ? repository.addPack(pack.id()) : repository.removePack(pack.id());
		if (changed) {
			client.options.updateResourcePacks(repository);
		}
		SkyLyricsClient.LOG.info("Test hook: pack {} is now {}{}", pack.id(), pack.on() ? "on" : "off", changed ? ", reloading" : " (it was already)");
	}

	/** Whether the resource loading screen is up (a reload, or the game starting). */
	private static boolean loading(Minecraft client) {
		//? if >=26.2 {
		/*return client.gui.overlay() != null;
		*///?} else {
		return client.getOverlay() != null;
		//?}
	}

	/** "set field value": changes one config field for this run (not saved). */
	private static void set(String arg) {
		String[] kv = arg.split("\\s+", 2);
		// "set field" with nothing after it gives an empty value (a text field becomes empty) instead of an index error
		String text = kv.length > 1 ? kv[1] : "";
		try {
			java.lang.reflect.Field field = SkyLyricsConfig.class.getField(kv[0]);
			Class<?> type = field.getType();
			Object value;
			if (type == boolean.class) {
				value = Boolean.parseBoolean(text);
			} else if (type == int.class) {
				value = Integer.parseInt(text);
			} else if (type == float.class) {
				value = Float.parseFloat(text);
			} else if (type.isEnum()) {
				value = java.util.Arrays.stream(type.getEnumConstants())
						.filter(c -> ((Enum<?>) c).name().equals(text))
						.findFirst().orElseThrow();
			} else {
				value = SetValue.string(text);
			}
			field.set(SkyLyricsConfig.get(), value);
		} catch (ReflectiveOperationException e) {
			throw new IllegalArgumentException("no config field " + kv[0], e);
		}
	}

	/** The Minecraft key code of a {@link DevKeys.Key} name: a GLFW key code, or an SDL scancode on 26.3 and newer. */
	private static int keyCode(String name) {
		char first = name.charAt(0);
		if (name.length() == 1 && first >= 'a' && first <= 'z') {
			return com.mojang.blaze3d.platform.InputConstants.KEY_A + (first - 'a');
		}
		if (name.length() == 1) {
			int digit = first - '0';
			//? if >=26.3 {
			/*return digit == 0 ? com.mojang.blaze3d.platform.InputConstants.KEY_0 : com.mojang.blaze3d.platform.InputConstants.KEY_1 + digit - 1;
			*///?} else {
			return com.mojang.blaze3d.platform.InputConstants.KEY_0 + digit;
			//?}
		}
		if (first == 'f' && Character.isDigit(name.charAt(1))) {
			int n = Integer.parseInt(name.substring(1));
			return n <= 12 ? com.mojang.blaze3d.platform.InputConstants.KEY_F1 + n - 1 : com.mojang.blaze3d.platform.InputConstants.KEY_F13 + n - 13;
		}
		return switch (name) {
			case "space" -> com.mojang.blaze3d.platform.InputConstants.KEY_SPACE;
			case "escape" -> com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE;
			case "enter" -> com.mojang.blaze3d.platform.InputConstants.KEY_RETURN;
			case "tab" -> com.mojang.blaze3d.platform.InputConstants.KEY_TAB;
			case "backspace" -> com.mojang.blaze3d.platform.InputConstants.KEY_BACKSPACE;
			case "insert" -> com.mojang.blaze3d.platform.InputConstants.KEY_INSERT;
			case "delete" -> com.mojang.blaze3d.platform.InputConstants.KEY_DELETE;
			case "right" -> com.mojang.blaze3d.platform.InputConstants.KEY_RIGHT;
			case "left" -> com.mojang.blaze3d.platform.InputConstants.KEY_LEFT;
			case "down" -> com.mojang.blaze3d.platform.InputConstants.KEY_DOWN;
			case "up" -> com.mojang.blaze3d.platform.InputConstants.KEY_UP;
			case "page_up" -> com.mojang.blaze3d.platform.InputConstants.KEY_PAGEUP;
			case "page_down" -> com.mojang.blaze3d.platform.InputConstants.KEY_PAGEDOWN;
			case "home" -> com.mojang.blaze3d.platform.InputConstants.KEY_HOME;
			case "end" -> com.mojang.blaze3d.platform.InputConstants.KEY_END;
			default -> throw new IllegalArgumentException("unknown key " + name);
		};
	}

	/** The open screen, or null in the game world (keys must never reach the world). */
	private static Screen currentScreen(Minecraft client) {
		//? if >=26.2 {
		/*return client.gui.screen();
		*///?} else {
		return client.screen;
		//?}
	}

	/** A typed character as the screen receives it: 1.21.9 to 1.21.11 also carry the modifiers, 26.1 on does not. */
	//? if >=1.21.9 {
	private static net.minecraft.client.input.CharacterEvent charEvent(int codepoint, int modifiers) {
		//? if >=26.1 {
		/*return new net.minecraft.client.input.CharacterEvent(codepoint);
		*///?} else {
		return new net.minecraft.client.input.CharacterEvent(codepoint, modifiers);
		//?}
	}

	//?}
	/** Shows a screen on every version (the screen moved to the Gui class in 26.2). */
	private static void showScreen(Minecraft client, Screen screen) {
		//? if >=26.2 {
		/*client.gui.setScreen(screen);
		*///?} else {
		client.setScreen(screen);
		//?}
	}

	/**
	 * "Save and Quit to Title" as the pause screen's button does it. 1.21.10 and newer call
	 * {@code Minecraft.disconnectFromWorld(Component)}, 1.21.8 the static {@code PauseScreen.disconnectFromWorld(Minecraft, Component)},
	 * and 1.21.5 and older the pause screen's private onDisconnect, whose steps are repeated here for the single-player case.
	 */
	private static void leaveWorld(Minecraft client) {
		//? if >=1.21.10 {
		client.disconnectFromWorld(net.minecraft.client.multiplayer.ClientLevel.DEFAULT_QUIT_MESSAGE);
		//?} else if >=1.21.8 {
		/*net.minecraft.client.gui.screens.PauseScreen.disconnectFromWorld(client, net.minecraft.client.multiplayer.ClientLevel.DEFAULT_QUIT_MESSAGE);
		*///?} else {
		/*client.level.disconnect();
		if (client.isLocalServer()) {
			client.disconnect(new net.minecraft.client.gui.screens.GenericMessageScreen(net.minecraft.network.chat.Component.translatable("menu.savingLevel")));
		} else {
			client.disconnect();
		}
		client.setScreen(new net.minecraft.client.gui.screens.TitleScreen());
		*///?}
	}

	/** "join <folder>": opens a single-player world as quick play does: the same check that it exists, then WorldOpenFlows.openWorld. */
	private static void joinWorld(Minecraft client, String folder) {
		if (folder.isEmpty()) {
			SkyLyricsClient.LOG.warn("Test hook: join needs a world folder name");
		} else if (client.level != null || client.getSingleplayerServer() != null) {
			SkyLyricsClient.LOG.info("Test hook: join {} ignored (already in a world)", folder);
		} else if (!client.getLevelSource().levelExists(folder)) {
			SkyLyricsClient.LOG.warn("Test hook: join {} ignored (no such world folder)", folder);
		} else {
			client.createWorldOpenFlows().openWorld(folder, () -> {
				SkyLyricsClient.LOG.warn("Test hook: join {} was cancelled or failed", folder);
				showScreen(client, new net.minecraft.client.gui.screens.TitleScreen());
			});
		}
	}

	/** What "musictoast" changed in the options, so "musictoast off" can put it back (null = nothing changed). */
	private static Double musicToastMasterBefore;
	private static Double musicToastMusicBefore;
	//? if <1.21.8 {
	/*private static Object musicToastOptionBefore;
	*///?} else if <1.21.11 {
	/*private static Boolean musicToastOptionBefore;
	*///?} else {
	private static net.minecraft.client.MusicToastDisplayState musicToastOptionBefore;
	//?}

	/**
	 * Puts vanilla's music toast up or away. Three things keep it from being drawn in a test game, so "on" fixes each: the
	 * game's sound options (the test game has master volume 0, and SoundEngine.play does not start a sound whose volume is 0,
	 * so the music manager never gets a song name), the toast option (ToastManager draws it only when the option allows it,
	 * 1.21.8 and 1.21.10: showNowPlayingToast, 1.21.11 and later: musicToast with a state that renders the toast), and the
	 * toast itself, which the music manager only shows when a track starts. "off" stops the track, takes the toast away and
	 * puts the options back.
	 */
	private static void musicToast(Minecraft client, boolean off) {
		//? if <1.21.8 {
		/*SkyLyricsClient.LOG.info("Test hook: no music toast on this version");
		*///?} else {
		//? if <26.2 {
		net.minecraft.client.gui.components.toasts.ToastManager toasts = client.getToastManager();
		//?} else {
		/*net.minecraft.client.gui.components.toasts.ToastManager toasts = client.gui.toastManager();
		*///?}
		net.minecraft.client.OptionInstance<Double> master = client.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER);
		net.minecraft.client.OptionInstance<Double> music = client.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MUSIC);
		//? if <1.21.11 {
		/*net.minecraft.client.OptionInstance<Boolean> toastOption = client.options.showNowPlayingToast();
		*///?} else {
		net.minecraft.client.OptionInstance<net.minecraft.client.MusicToastDisplayState> toastOption = client.options.musicToast();
		//?}
		if (off) {
			client.getMusicManager().stopPlaying();
			//? if <1.21.11 {
			/*toasts.removeNowPlayingToast();
			*///?} else {
			toasts.setMusicToastDisplayState(net.minecraft.client.MusicToastDisplayState.NEVER);
			//?}
			if (musicToastOptionBefore != null) {
				toastOption.set(musicToastOptionBefore);
				musicToastOptionBefore = null;
			}
			if (musicToastMusicBefore != null) {
				music.set(musicToastMusicBefore);
				musicToastMusicBefore = null;
			}
			if (musicToastMasterBefore != null) {
				master.set(musicToastMasterBefore);
				musicToastMasterBefore = null;
			}
			return;
		}
		if (musicToastMasterBefore == null) {
			musicToastMasterBefore = master.get();
			musicToastMusicBefore = music.get();
			musicToastOptionBefore = toastOption.get();
		}
		master.set(1.0);
		music.set(1.0);
		//? if <1.21.11 {
		/*toastOption.set(true);
		toasts.createNowPlayingToast();
		*///?} else {
		toastOption.set(net.minecraft.client.MusicToastDisplayState.PAUSE_AND_TOAST);
		toasts.setMusicToastDisplayState(net.minecraft.client.MusicToastDisplayState.PAUSE_AND_TOAST);
		//?}
		client.getMusicManager().startPlaying(client.getSituationalMusic());
		// MusicManager shows the toast only for a track that started at once; a track still starting shows it later
		toasts.showNowPlayingToast();
		SkyLyricsClient.LOG.info("Test hook: musictoast song {}", client.getMusicManager().getCurrentMusicTranslationKey());
		//?}
	}

	/** Opens or closes the debug screen (F3). */
	private static void debugScreen(Minecraft client, boolean on) {
		//? if >=1.21.11 {
		client.debugEntries.setOverlayVisible(on);
		//?} else if >=1.21.9 {
		/*client.debugEntries.setF3Visible(on);
		*///?} else {
		/*if (client.getDebugOverlay().showDebugScreen() != on) {
			client.getDebugOverlay().toggleOverlay();
		}
		*///?}
	}

	/**
	 * Sets the GUI scale F3 is drawn at, as the debug options screen (F3 + F6) does from 26.3: -1 keeps the game's GUI
	 * scale, 0 is Auto (as a new game has it), any other number that scale.
	 */
	private static void debugScale(Minecraft client, String arg) {
		//? if >=26.3 {
		/*client.options.debugGuiScale().set(Integer.parseInt(arg.strip()));
		SkyLyricsClient.LOG.info("Test hook: debug scale is now {}", client.options.debugGuiScale().get());
		*///?} else {
		SkyLyricsClient.LOG.warn("Test hook: debug scale {} ignored (F3 has its own GUI scale from 26.3)", arg);
		//?}
	}

	/**
	 * Sets one of F3's lines ("fps", "memory", "system_specs", "player_position"...) to show always, even with F3 closed, or
	 * back to how a new player has it (most only with F3, some never), as the debug options screen (F3 + F6) does from
	 * 1.21.9. The game saves it in debug-profile.json.
	 */
	private static void pinDebugLine(Minecraft client, String name, boolean always) {
		//? if >=1.21.9 {
		//? if >=26.4 {
		/*// 26.4 names F3's lines by keys of a registry, which holds no list to look a name up in: an unknown one just has no effect
		var id = net.minecraft.resources.ResourceKey.create(net.minecraft.client.core.registries.ClientRegistries.DEBUG_SCREEN_ENTRY,
				net.minecraft.resources.Identifier.withDefaultNamespace(name));
		*///?} else {
		net.minecraft.resources.Identifier id = net.minecraft.resources.Identifier.withDefaultNamespace(name);
		if (net.minecraft.client.gui.components.debug.DebugScreenEntries.getEntry(id) == null) {
			SkyLyricsClient.LOG.warn("Test hook: debug pin {} ignored (F3 has no such line)", name);
			return;
		}
		//?}
		net.minecraft.client.gui.components.debug.DebugScreenEntryStatus usual = net.minecraft.client.gui.components.debug.DebugScreenEntries.PROFILES
				.get(net.minecraft.client.gui.components.debug.DebugScreenProfile.DEFAULT)
				.getOrDefault(id, net.minecraft.client.gui.components.debug.DebugScreenEntryStatus.NEVER);
		client.debugEntries.setStatus(id, always ? net.minecraft.client.gui.components.debug.DebugScreenEntryStatus.ALWAYS_ON : usual);
		//?} else {
		/*SkyLyricsClient.LOG.warn("Test hook: debug pin {} ignored (F3's lines can be pinned from 1.21.9)", name);
		*///?}
	}

	//? if neoforge {
	/*// "mods <id>": NeoForge's Mods list with that mod clicked, so its details and Config button show
	private static void modsList(Minecraft client, String id) {
		var screen = new net.neoforged.neoforge.client.gui.ModListScreen(client.screen);
		client.setScreen(screen);
		screen.tick(); // the list is filled by the screen's first tick, not when it opens
		for (var child : screen.children()) {
			if (!(child instanceof net.neoforged.neoforge.client.gui.widget.ModListWidget list)) {
				continue;
			}
			for (var entry : list.children()) {
				if (entry.getInfo().getModId().equals(id)) {
					entry.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(0, 0,
							new net.minecraft.client.input.MouseButtonInfo(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0)), false);
					boolean config = screen.children().stream().anyMatch(c -> c instanceof net.minecraft.client.gui.components.AbstractButton b
							&& b.active && b.getMessage().getString().contains("Config"));
					SkyLyricsClient.LOG.info("Test hook: Mods list shows {} {} ({}), Config button {}", entry.getInfo().getDisplayName(),
							entry.getInfo().getVersion(), id, config ? "on" : "off");
					return;
				}
			}
		}
		SkyLyricsClient.LOG.warn("Test hook: mods {} ignored (the Mods list has no such mod)", id);
	}

	// "controls [name]": Key Binds; with a name, scrolled so the heading above the first key with that name is at the top
	private static void keyBinds(Minecraft client, String name) {
		var screen = new net.minecraft.client.gui.screens.options.controls.KeyBindsScreen(client.screen, client.options);
		client.setScreen(screen);
		if (name.isEmpty()) {
			return;
		}
		// The list's rows are in the keys' sorted order, with a heading row wherever the category changes
		var keys = client.options.keyMappings.clone();
		java.util.Arrays.sort(keys);
		int row = -1;
		Object category = null;
		for (var key : keys) {
			if (key.getCategory() != category) {
				category = key.getCategory();
				row++;
			}
			row++;
			if (!key.getName().contains(name)) {
				continue;
			}
			int heading = row - 1; // the first match is the first of its category in our own names
			for (var child : screen.children()) {
				if (child instanceof net.minecraft.client.gui.screens.options.controls.KeyBindsList list && heading < list.children().size()) {
					list.setScrollAmount(list.scrollAmount() + list.children().get(heading).getY() - list.getY());
					SkyLyricsClient.LOG.info("Test hook: Key Binds scrolled to {} (row {})", key.getName(), row);
					return;
				}
			}
			break;
		}
		SkyLyricsClient.LOG.warn("Test hook: controls {} ignored (no such key in the list)", name);
	}

	// "dbus": the demo song never asks a music player, so this is the only thing in a test game that loads dbus-java
	private static void checkMusicReader() {
		Thread check = new Thread(() -> {
			try {
				SkyLyricsClient.LOG.info("Test hook: Linux music reader (dbus) works: {}", dev.beli.skylyrics.media.MprisSource.selfCheck());
			} catch (Throwable e) { // a missing or unloadable library is an Error, not an Exception
				SkyLyricsClient.LOG.warn("Test hook: could not load the Linux music reader (dbus)", e);
			}
		}, "skylyrics-dbus-check");
		check.setDaemon(true);
		check.start();
	}

	*///?}
	private void run(Minecraft client, String line) {
		String[] parts = line.split("\\s+", 2);
		String arg = parts.length > 1 ? parts[1] : "";
		SkyLyricsClient.LOG.info("Test hook: {}", line);
		try {
			switch (parts[0]) {
				case "look" -> {
					String[] angles = arg.split("\\s+");
					if (client.player != null) {
						client.player.setYRot(Float.parseFloat(angles[0]));
						client.player.setXRot(Float.parseFloat(angles[1]));
					}
				}
				case "gui" -> {
					SkyLyricsScreen screen = new SkyLyricsScreen(null);
					//? if >=26.2 {
					/*client.gui.setScreen(screen);
					*///?} else {
					client.setScreen(screen);
					//?}
					if (!arg.isEmpty()) {
						screen.selectTab(Integer.parseInt(arg));
					}
				}
				case "preview" -> {
					//? if >=26.2 {
					/*if (client.gui.screen() instanceof SkyLyricsScreen screen) {
					*///?} else {
					if (client.screen instanceof SkyLyricsScreen screen) {
					//?}
						screen.setPreview(true);
					}
				}
				//? if >=26.2 {
				/*case "close" -> client.gui.setScreen(null);
				*///?} else {
				case "close" -> client.setScreen(null);
				//?}
				case "screen" -> {
					// Opens another mod's screen by class name, e.g. Mod Menu's list
					try {
						//? if >=26.2 {
						/*client.gui.setScreen((Screen) Class.forName(arg).getConstructor(Screen.class).newInstance(client.gui.screen()));
						*///?} else {
						client.setScreen((Screen) Class.forName(arg).getConstructor(Screen.class).newInstance(client.screen));
						//?}
					} catch (ReflectiveOperationException e) {
						throw new IllegalStateException(e);
					}
				}
				//? if neoforge {
				/*case "mods" -> modsList(client, arg);
				case "controls" -> keyBinds(client, arg);
				case "dbus" -> checkMusicReader();
				*///?}
				case "title" -> {
					// The title screen, which "screen" can't open in the production client (its class name is remapped there)
					//? if >=26.2 {
					/*client.gui.setScreen(new net.minecraft.client.gui.screens.TitleScreen());
					*///?} else {
					client.setScreen(new net.minecraft.client.gui.screens.TitleScreen());
					//?}
				}
				case "search" -> {
					// Types into the settings screen's search box
					//? if >=26.2 {
					/*if (client.gui.screen() instanceof SkyLyricsScreen screen) {
					*///?} else {
					if (client.screen instanceof SkyLyricsScreen screen) {
					//?}
						screen.search(arg);
					}
				}
				case "scroll" -> {
					//? if >=26.2 {
					/*if (client.gui.screen() != null) {
						client.gui.screen().mouseScrolled(client.getWindow().getGuiScaledWidth() / 2.0, client.getWindow().getGuiScaledHeight() / 2.0, scrollX(arg), scrollY(arg));
					*///?} else {
					if (client.screen != null) {
						client.screen.mouseScrolled(client.getWindow().getGuiScaledWidth() / 2.0, client.getWindow().getGuiScaledHeight() / 2.0, scrollX(arg), scrollY(arg));
					//?}
					}
				}
				case "click" -> {
					// x y in scaled GUI pixels, a left click and release
					String[] xy = arg.split("\\s+");
					//? if >=26.2 {
					/*if (client.gui.screen() != null) {
					*///?} else {
					if (client.screen != null) {
					//?}
						//? if >=1.21.9 {
						var e = new net.minecraft.client.input.MouseButtonEvent(Double.parseDouble(xy[0]), Double.parseDouble(xy[1]),
								new net.minecraft.client.input.MouseButtonInfo(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0));
						//? if >=26.2 {
						/*client.gui.screen().mouseClicked(e, false);
						client.gui.screen().mouseReleased(e);
						*///?} else {
						client.screen.mouseClicked(e, false);
						client.screen.mouseReleased(e);
						//?}
						//?} else {
						/*client.screen.mouseClicked(Double.parseDouble(xy[0]), Double.parseDouble(xy[1]), 0);
						client.screen.mouseReleased(Double.parseDouble(xy[0]), Double.parseDouble(xy[1]), 0);
						*///?}
					}
				}
				case "key" -> {
					DevKeys.Key key = DevKeys.parse(arg);
					Screen screen = currentScreen(client);
					if (screen == null) {
						SkyLyricsClient.LOG.info("Test hook: no screen is open, key not sent");
					} else {
						int typed = DevKeys.charFor(key);
						int code = keyCode(key.name());
						//? if >=26.3 {
						/*// SDL: the scancode, then the SDL keycode that Screen's Tab and arrow handling reads, and SDL modifier bits
						int mods = DevKeys.sdlModifiers(key);
						int keycode = DevKeys.sdlKeycode(key, code);
						screen.keyPressed(new net.minecraft.client.input.KeyEvent(code, keycode, mods));
						if (typed != 0) {
							screen.charTyped(charEvent(typed, mods));
						}
						screen.keyReleased(new net.minecraft.client.input.KeyEvent(code, keycode, mods));
						*///?} else if >=1.21.9 {
						int mods = DevKeys.glfwModifiers(key);
						screen.keyPressed(new net.minecraft.client.input.KeyEvent(code, 0, mods));
						if (typed != 0) {
							screen.charTyped(charEvent(typed, mods));
						}
						screen.keyReleased(new net.minecraft.client.input.KeyEvent(code, 0, mods));
						//?} else {
						/*int mods = DevKeys.glfwModifiers(key);
						screen.keyPressed(code, 0, mods);
						if (typed != 0) {
							screen.charTyped((char) typed, mods);
						}
						screen.keyReleased(code, 0, mods);
						*///?}
						SkyLyricsClient.LOG.info("Test hook: sent key {} to {}", arg, screen.getClass().getSimpleName());
					}
				}
				case "keydown", "keyup" -> {
					// Half a key press: "keydown enter", a sleep, "keydown enter" again is a held key and the repeat the computer
					// sends after its repeat delay (the game hands repeats to a screen as more presses); "keyup enter" lets go
					boolean down = parts[0].equals("keydown");
					DevKeys.Key key = DevKeys.parse(arg);
					Screen screen = currentScreen(client);
					if (screen == null) {
						SkyLyricsClient.LOG.info("Test hook: no screen is open, key not sent");
					} else {
						int code = keyCode(key.name());
						//? if >=26.3 {
						/*var event = new net.minecraft.client.input.KeyEvent(code, DevKeys.sdlKeycode(key, code), DevKeys.sdlModifiers(key));
						if (down) {
							screen.keyPressed(event);
						} else {
							screen.keyReleased(event);
						}
						*///?} else if >=1.21.9 {
						var event = new net.minecraft.client.input.KeyEvent(code, 0, DevKeys.glfwModifiers(key));
						if (down) {
							screen.keyPressed(event);
						} else {
							screen.keyReleased(event);
						}
						//?} else {
						/*if (down) {
							screen.keyPressed(code, 0, DevKeys.glfwModifiers(key));
						} else {
							screen.keyReleased(code, 0, DevKeys.glfwModifiers(key));
						}
						*///?}
						SkyLyricsClient.LOG.info("Test hook: sent key {} {} to {}", parts[0], arg, screen.getClass().getSimpleName());
					}
				}
				case "type" -> {
					Screen screen = currentScreen(client);
					if (screen == null) {
						SkyLyricsClient.LOG.info("Test hook: no screen is open, text not sent");
					} else {
						arg.codePoints().forEach(c -> {
							//? if >=1.21.9 {
							screen.charTyped(charEvent(c, 0));
							//?} else {
							/*screen.charTyped((char) c, 0);
							*///?}
						});
						SkyLyricsClient.LOG.info("Test hook: typed {} characters into {}", arg.codePointCount(0, arg.length()), screen.getClass().getSimpleName());
					}
				}
				case "pause" -> {
					if (client.level == null || client.player == null) {
						SkyLyricsClient.LOG.info("Test hook: pause ignored (not in a world)");
					} else if (currentScreen(client) != null) {
						SkyLyricsClient.LOG.info("Test hook: pause ignored (a screen is already open)");
					} else {
						showScreen(client, new net.minecraft.client.gui.screens.PauseScreen(!arg.equals("nomenu")));
					}
				}
				case "quit" -> {
					if (client.level == null) {
						SkyLyricsClient.LOG.info("Test hook: quit ignored (not in a world)");
					} else {
						leaveWorld(client);
					}
				}
				case "join" -> joinWorld(client, arg);
				case "inventory" -> {
					if (client.level == null || client.player == null) {
						SkyLyricsClient.LOG.info("Test hook: inventory ignored (not in a world)");
					} else {
						showScreen(client, new net.minecraft.client.gui.screens.inventory.InventoryScreen(client.player));
					}
				}
				case "chat" -> {
					if (client.level == null || client.player == null) {
						SkyLyricsClient.LOG.info("Test hook: chat ignored (not in a world)");
					} else if (currentScreen(client) != null) {
						SkyLyricsClient.LOG.info("Test hook: chat ignored (a screen is already open)");
					} else {
						// An empty chat line, as the T key opens it; 1.21.10 added whether the text is a kept draft
						//? if >=1.21.10 {
						showScreen(client, new net.minecraft.client.gui.screens.ChatScreen("", false));
						//?} else {
						/*showScreen(client, new net.minecraft.client.gui.screens.ChatScreen(""));
						*///?}
					}
				}
				case "burst" -> startBurst(arg, false);
				case "burstat" -> startBurst(arg, true);
				case "seek" -> seek(arg);
				case "song" -> {
					String[] song = SongArg.parse(arg);
					DemoSource.renameForTest(song[0], song[1]);
					SkyLyricsClient.LOG.info("Test hook: the demo song is now '{}' by '{}'", song[0], song[1]);
				}
				case "songlength" -> {
					long ms = Math.round(Double.parseDouble(arg.strip()) * 1000);
					DemoSource.lengthForTest(ms);
					SkyLyricsClient.LOG.info("Test hook: the demo song's length is now {} s",
							String.format(java.util.Locale.ROOT, "%.1f", Math.max(0, ms) / 1000.0));
				}
				case "songcover" -> {
					// "songcover screenshots/x.png": the demo song gets that picture in the game folder as its album cover
					// (a shot taken earlier will do; the demo has none), "songcover" alone takes it away
					String file = arg.strip();
					DemoSource.coverForTest(file.isEmpty() ? "" : client.gameDirectory.toPath().resolve(file).toUri().toString());
					SkyLyricsClient.LOG.info("Test hook: the demo song's cover is now '{}'", file);
				}
				case "where" -> where();
				case "shaders" -> SkyLyricsClient.LOG.info("Test hook: shaders {}",
						dev.beli.skylyrics.render.ScreenLayer.shadersOn() ? "on" : "off");
				case "music" -> music(arg);
				case "meteor" -> {
					String[] a = arg.isBlank() ? new String[0] : arg.split("\\s+");
					float yaw = a.length > 0 ? Float.parseFloat(a[0]) : client.player != null ? client.player.getYRot() : 0;
					float elev = a.length > 1 ? Float.parseFloat(a[1])
							: dev.beli.skylyrics.render.SkyEffects.meteorElevFor(client.player != null ? client.player.getXRot() : 0);
					SkyLyricsClient.LOG.info("Test hook: {}", SkyLyricsClient.get().sky().startMeteor(yaw, elev));
				}
				case "barprobe" -> {
					dev.beli.skylyrics.render.BarProbe.request();
					SkyLyricsClient.LOG.info("Test hook: barprobe waits for the next top bar lyric frame");
				}
				case "hover" -> {
					String[] xy = arg.split("\\s+");
					Screen screen = currentScreen(client);
					if (screen == null) {
						SkyLyricsClient.LOG.info("Test hook: no screen is open, mouse not moved");
					} else {
						screen.mouseMoved(Double.parseDouble(xy[0]), Double.parseDouble(xy[1]));
						SkyLyricsClient.LOG.info("Test hook: mouse moved over {}", screen.getClass().getSimpleName());
					}
				}
				case "press" -> {
					// Presses the open screen's button whose label contains the text, e.g. "Respawn"
					//? if >=26.2 {
					/*Screen screen = client.gui.screen();
					*///?} else {
					Screen screen = client.screen;
					//?}
					var button = screen == null ? null : screen.children().stream()
							.filter(c -> c instanceof net.minecraft.client.gui.components.AbstractButton b
									&& b.getMessage().getString().contains(arg))
							.map(c -> (net.minecraft.client.gui.components.AbstractButton) c)
							.findFirst().orElseThrow(() -> new IllegalArgumentException("no button " + arg));
					//? if >=1.21.9 {
					button.onPress(new net.minecraft.client.input.MouseButtonEvent(button.getX() + 1, button.getY() + 1,
							new net.minecraft.client.input.MouseButtonInfo(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0)));
					//?} else {
					/*button.onPress();
					*///?}
				}
				//? if >=26.2 {
				/*case "hud" -> { if (client.gui.hud.isHidden() != arg.equals("off")) client.gui.hud.toggle(); }
				*///?} else {
				case "hud" -> client.options.hideGui = arg.equals("off");
				//?}
				case "view" -> client.options.setCameraType(CameraType.values()[Integer.parseInt(arg)]);
				case "lang" -> {
					client.getLanguageManager().setSelected(arg);
					client.options.languageCode = arg;
					client.reloadResourcePacks();
				}
				// F3 + T: every resource is loaded again (fonts, textures, languages) while the song plays on
				case "reload" -> client.reloadResourcePacks();
				case "unicode" -> {
					// Options > Language > Force Unicode Font: the game's letters change in place, with no reload
					client.options.forceUnicodeFont().set(PackArg.onOff(arg));
					SkyLyricsClient.LOG.info("Test hook: Force Unicode Font is now {}", client.options.forceUnicodeFont().get() ? "on" : "off");
				}
				case "pack" -> pack(client, arg);
				case "guiscale" -> {
					client.options.guiScale().set(Integer.parseInt(arg));
					//? if >=26.1 {
					/*client.resizeGui();
					*///?} else {
					client.resizeDisplay();
					//?}
				}
				case "resize" -> {
					// "resize 1920x1080": the window takes this size, as dragging its edge or leaving fullscreen does (the GUI
					// and everything sized from it is laid out again). The test game's virtual screen is the run's size or
					// 1920x1080, whichever is bigger, and the window can't grow past it.
					// setWindowed alone leaves the GUI at the old size until the window's resize event comes in, a frame later
					// or more, while 26.x already draws into the new size: a frame no player gets (the game lays the GUI out
					// with every size change it makes itself), which stopped 26.3 over the mod's clip boxes. So the GUI is laid
					// out again at once, as the game does after F11. "resize 640x480 stale" leaves that out, as before.
					java.util.regex.Matcher size = java.util.regex.Pattern.compile("(\\d{3,5})x(\\d{3,5})( stale)?").matcher(arg.strip());
					if (size.matches()) {
						client.getWindow().setWindowed(Integer.parseInt(size.group(1)), Integer.parseInt(size.group(2)));
						if (size.group(3) == null) {
							//? if >=26.2 {
							/*client.framebufferSizeChanged();
							*///?} else if >=26.1 {
							/*client.resizeGui();
							*///?} else {
							client.resizeDisplay();
							//?}
						}
					} else {
						SkyLyricsClient.LOG.warn("Test hook: resize {} ignored (a size looks like 1280x720)", arg);
					}
				}
				case "cmd" -> {
					MinecraftServer server = client.getSingleplayerServer();
					if (server != null) {
						server.execute(() -> server.getCommands()
								.performPrefixedCommand(server.createCommandSourceStack(), arg));
					}
				}
				// "debug on" or "debug off"; "debug fps", "debug net" and "debug pie" are F3+2, F3+3 and F3+1 (each opens F3 too);
				// "debug pin fps" sets one of F3's lines to show always, "debug unpin fps" back as a new player has it (1.21.9+);
				// "debug where" logs where SkyLyrics last saw F3's text; "debug scale -1" sets F3's own GUI scale (26.3+)
				case "debug" -> {
					String[] words = arg.split("\\s+", 2);
					switch (words[0]) {
						case "fps" -> client.getDebugOverlay().toggleFpsCharts();
						case "net" -> client.getDebugOverlay().toggleNetworkCharts();
						case "pie" -> client.getDebugOverlay().toggleProfilerChart();
						case "pin", "unpin" -> pinDebugLine(client, words.length > 1 ? words[1] : "", words[0].equals("pin"));
						case "where" -> SkyLyricsClient.LOG.info("Test hook: debug where: {}", dev.beli.skylyrics.render.DebugText.describe());
						case "scale" -> debugScale(client, words.length > 1 ? words[1] : "");
						default -> debugScreen(client, arg.equals("on"));
					}
				}
				// "musictoast" shows vanilla's "Now Playing" toast (1.21.8 and later), "musictoast off" takes it away again
				case "musictoast" -> musicToast(client, arg.equals("off"));
				case "use" -> net.minecraft.client.KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.getKey(client.options.keyUse.saveString()));
				case "hold" -> hold(client, arg);
				case "pad" -> pad(client, arg);
				case "unbind" -> unbind(client, arg);
				case "bind" -> bind(client, arg);
				case "attack" -> client.options.keyAttack.setDown(arg.equals("on"));
				case "set" -> set(arg);
				case "option" -> option(client, arg);
				case "lines" -> lines(client, arg);
				case "romaji" -> romaji(arg);
				case "translated" -> translated(arg);
				case "fastlines" -> fastLines(arg);
				case "lrc" -> swapLyrics(LrcParser.parseSynced(String.join("\n", arg.split("\\s*\\|\\s*"))));
				case "lrclib" -> lrclib(arg);
			case "plain" -> plain(arg);
				case "uncap" -> {
					client.options.enableVsync().set(false);
					client.options.framerateLimit().set(260);
					// Otherwise the game drops to 30 fps after a minute without input, which spoils a measurement
					//? if >=1.21.2 {
					client.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
					//?}
				}
				case "frames" -> frames(arg);
				case "skipdraw" -> {
					boolean on = SkipDraw.parse(arg);
					dev.beli.skylyrics.util.Guard.skipForTest(SkipDraw.names(on));
					SkyLyricsClient.LOG.info("Test hook: skipdraw {}", on ? "on" : "off");
				}
				case "memory" -> memory(arg);
				case "heap" -> {
					for (String reading : MemoryCheck.readings(client, arg.strip().isEmpty() ? "now" : arg.strip())) {
						SkyLyricsClient.LOG.info("Test hook: {}", reading);
					}
				}
				case "cycle" -> cycle(client, arg);
				case "madeup" -> {
					MemoryCheck.play(client, Integer.parseInt(arg.strip()));
					SkyLyricsClient.LOG.info("Test hook: made-up song {} is on", arg.strip());
				}
				case "lookagain" -> {
					boolean on = switch (arg.strip()) {
						case "on" -> true;
						case "off" -> false;
						default -> throw new IllegalArgumentException("lookagain needs on or off: '" + arg + "'");
					};
					DemoSource.lookAgainForTest(on);
					SkyLyricsClient.LOG.info("Test hook: Look again over the demo's lyrics is {}", on ? "on" : "off");
				}
				case "sitesdown" -> {
					boolean on = switch (arg.strip()) {
						case "on" -> true;
						case "off" -> false;
						default -> throw new IllegalArgumentException("sitesdown needs on or off: '" + arg + "'");
					};
					SitesDown.forTest(on);
					SkyLyricsClient.LOG.info("Test hook: the lyrics sites are {}", on ? "down (every lookup fails as offline)" : "back");
				}
				case "fps" -> {
					fpsSeen.clear();
					fpsLeft = ((arg.isEmpty() ? 5 : Integer.parseInt(arg)) + 1) * 20;
				}
				//? if >=26.2 {
				/*case "shot" -> Screenshot.grab(client.gameDirectory, arg + ".png", client.gameRenderer.mainRenderTarget(), 1,
				*///?} else if >=1.21.6 {
				case "shot" -> Screenshot.grab(client.gameDirectory, arg + ".png", client.getMainRenderTarget(), 1,
				//?} else {
				/*case "shot" -> Screenshot.grab(client.gameDirectory, arg + ".png", client.getMainRenderTarget(),
				*///?}
						message -> SkyLyricsClient.LOG.info("Test hook: {}", message.getString()));
				default -> SkyLyricsClient.LOG.warn("Test hook: unknown command {}", parts[0]);
			}
		} catch (RuntimeException e) {
			SkyLyricsClient.LOG.warn("Test hook command failed: {}", line, e);
		}
	}
}
