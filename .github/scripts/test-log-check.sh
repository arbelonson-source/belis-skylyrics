#!/usr/bin/env bash
# Tests log-check.sh (what game-check.sh's STRICT_LOG, boot.yml's test, fails on) with made-up game logs: a clean boot as
# the J88 release sweep's logs print it must pass, and each kind of SkyLyrics error added to it must fail. Needs no network.
set -u
here=$(cd "$(dirname "$0")" && pwd)
check=$here/log-check.sh
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
fail=0

# What a clean boot logs (from the sweep's latest.log files, 1.21.x and 26.x): other mods' warnings, the runner's missing
# sound card, GPU and Realms sign-in, the mod's own INFO lines, and a test hook warning (game-check.sh lists those itself)
cat > "$tmp/clean.log" <<'EOF'
[01:53:40] [main/INFO]: Loading Minecraft 26.4 with Fabric Loader 0.18.4
[01:53:40] [main/INFO]: Loading 12 mods:
	- skylyrics 0.9.0+26.4
[01:53:45] [main/WARN]: Reference map 'iris.refmap.json' for mixins.iris.json could not be read. If this is a development environment you can ignore this message
[01:53:45] [main/WARN]: Force-disabling mixin 'features.render.world.sky.LevelRendererMixin' as rule 'mixin.features.render.world.sky' (added by mods [iris]) disables it and children
[01:53:45] [main/WARN]: Could not find any graphics adapters! Probably the device is not on a bus we can probe, or there are no devices supporting 3D acceleration.
[01:53:45] [main/WARN]: Sodium has applied one or more workarounds to prevent crashes or other issues on your system: [NO_ERROR_CONTEXT_UNSUPPORTED]
[01:53:52] [Download-2/ERROR]: Failed to fetch user properties
com.mojang.authlib.exceptions.MinecraftClientHttpException: Failed to read from https://api.minecraftservices.com/player/attributes due to 401
	at knot//com.mojang.authlib.minecraft.client.MinecraftClient.readInputStream(MinecraftClient.java:111)
[01:53:52] [Render thread/INFO]: Beli's SkyLyrics 0.9.0+26.4 ready (placement SKY, demo true) [SkyLyrics 0.9.0+26.4, layout WORLD, lyrics LRCLIB+NetEase, player MprisSource]
[01:53:52] [Render thread/INFO]: Reloading ResourceManager: vanilla, fabric-api, iris, skylyrics, sodium
[01:53:53] [Render thread/ERROR]: Error starting SoundSystem. Turning off sounds & music
[01:53:53] [Render thread/ERROR]: Error while loading the narrator
java.lang.UnsatisfiedLinkError: Unable to load library 'flite': /home/runner/work/belis-skylyrics/belis-skylyrics/mod/run-prod-26.4/natives/libflite.so
[01:53:54] [IO-Worker-3/ERROR]: Couldn't connect to realms
[01:53:58] [Render thread/WARN]: Requested post effect does not exist: minecraft:end_of_frame
[01:54:01] [Render thread/INFO]: Test hook: screen dev.beli.skylyrics.gui.SkyLyricsScreen
[01:54:02] [Render thread/WARN]: Test hook command failed: press Respawn
java.lang.IllegalStateException: no button Respawn
	at knot//dev.beli.skylyrics.dev.DevTestHook.tick(DevTestHook.java:401)
[01:54:02] [Render thread/WARN]: Test hook: unknown command keydown
[01:54:03] [Render thread/INFO]: Stopping!
EOF

n=0
# case name want(pass|fail) text-to-add [want-text]: the clean log plus that text must pass or fail, and on fail print want-text
case_() {
	local name=$1 want=$2 add=$3 show=${4:-}
	n=$((n + 1))
	local log=$tmp/case$n.log out got=0 bad=""
	{ cat "$tmp/clean.log"; [ -z "$add" ] || printf '%s\n' "$add"; } > "$log"
	out=$(bash "$check" "$log" 2>&1) || got=$?
	if [ "$want" = pass ]; then
		[ "$got" = 0 ] || bad="exit $got, wanted 0"
		[ -z "$out" ] || bad="$bad; printed lines on a clean log"
	else
		[ "$got" = 1 ] || bad="exit $got, wanted 1"
		[ -z "$show" ] || grep -qF -- "$show" <<< "$out" || bad="$bad; no \"$show\" in what it printed"
	fi
	if [ -z "$bad" ]; then
		echo "ok   $name${out:+: $(head -n 1 <<< "$out" | cut -c1-120)}"
	else
		echo "FAIL $name: $bad"
		while IFS= read -r l; do echo "     | $l"; done <<< "$out"
		fail=1
	fi
}

case_ "a clean boot" pass ""
case_ "Guard: a hook throws (first error, with its trace)" fail \
"[01:54:05] [Render thread/ERROR]: Error in sky lyrics; its drawing pauses for a few seconds (later ones are only counted)
java.lang.IllegalStateException: thrown on purpose
	at knot//dev.beli.skylyrics.render.SkyRenderer.draw(SkyRenderer.java:120)
	at knot//dev.beli.skylyrics.util.Guard.attempt(Guard.java:132)" "Error in sky lyrics"
case_ "Guard: first error with a context tag and no trace" fail \
"[01:54:05] [Render thread/ERROR]: [layout WORLD] Error in world lyrics; its drawing pauses for a few seconds (later ones are only counted)" "Error in world lyrics"
case_ "Guard: only the count line" fail \
"[01:55:05] [Render thread/ERROR]: 2400 more error(s) in sky lyrics in the last minute" "more error(s) in sky lyrics"
case_ "Guard line logged as WARN" fail \
"[01:54:05] [Render thread/WARN]: 12 more error(s) in top bar in the last minute" "more error(s) in top bar"
case_ "a SkyLyrics screen throws (ScreenFault)" fail \
"[01:54:06] [Render thread/WARN]: Another error in the settings (render) after its first: java.lang.NullPointerException" "Another error in the settings"
case_ "Mixin: our mixin can't apply" fail \
"[01:53:44] [main/WARN]: Error loading class: net/minecraft/client/gui/Gui (java.lang.ClassNotFoundException) for mixin dev.beli.skylyrics.mixin.GuiMixin" "dev.beli.skylyrics.mixin.GuiMixin"
case_ "Mixin: our mixin config, error with a trace" fail \
"[01:53:44] [main/ERROR]: Mixin apply failed
org.spongepowered.asm.mixin.throwables.MixinApplyError: Mixin [skylyrics.client.mixins.json:LevelRendererMixin] from phase [DEFAULT] in config [skylyrics.client.mixins.json] FAILED during APPLY" "Mixin apply failed"
case_ "another mod's error with our code in its trace" fail \
"[01:54:07] [Render thread/ERROR]: Unhandled exception in a render callback
java.lang.ArrayIndexOutOfBoundsException: Index 3 out of bounds for length 3
	at knot//net.fabricmc.fabric.impl.client.rendering.WorldRenderContextImpl.render(WorldRenderContextImpl.java:44)
	at knot//dev.beli.skylyrics.render.WorldLyrics.render(WorldLyrics.java:210)" "Unhandled exception in a render callback"
case_ "a warning from a SkyLyrics thread" fail \
"[01:54:08] [SkyLyrics album art/WARN]: Couldn't load a cover: timed out" "SkyLyrics album art/WARN"
case_ "a loader that prints logger names" fail \
"[24Dec2026 01:54:08.123] [Render thread/WARN] [SkyLyrics/]: Couldn't read something" "[SkyLyrics/]"
case_ "our painted sky's shader doesn't load" fail \
"[01:53:52] [Render thread/WARN]: Couldn't load the painted sky's shader, using vanilla's: java.io.FileNotFoundException" "painted sky's shader"
case_ "a shader of ours fails to compile (resource name)" fail \
"[01:53:52] [Render thread/ERROR]: Couldn't compile program skylyrics:core/painted_sky" "skylyrics:core/painted_sky"
case_ "the settings file can't be read" fail \
"[01:53:41] [main/WARN]: Couldn't read the settings file, using defaults: java.io.IOException: denied" "settings file"
case_ "the music player can't be read" fail \
"[01:54:10] [SkyLyrics media/WARN]: Media poll failed, carrying on: java.lang.IllegalStateException" "Media poll failed"
case_ "a SkyLyrics INFO line with an error word" pass \
"[01:54:11] [Render thread/INFO]: Test hook: Error in nothing; its drawing pauses for a few seconds"
case_ "a WARN whose only SkyLyrics is the repository's folder" pass \
"[01:54:12] [main/WARN] [net.neoforged.fml.loading.FMLConfig/CORE]: Configuration file /home/runner/work/belis-skylyrics/belis-skylyrics/mod/run-prod/config/fml.toml is not correct. Correcting"
case_ "a test hook warning with our code in its trace" pass \
"[01:54:13] [Render thread/WARN]: Test hook command failed: scroll -1 0
java.lang.IllegalArgumentException: nothing to scroll
	at knot//dev.beli.skylyrics.dev.DevTestHook.run(DevTestHook.java:763)"
case_ "Windows line ends" fail \
"$(printf '[01:54:14] [Render thread/ERROR]: 3 more error(s) in top bar in the last minute\r')" "more error(s) in top bar"

# A missing log is an error of its own (2), never a pass
out=$(bash "$check" "$tmp/no-such.log" 2>&1)
got=$?
if [ "$got" = 2 ]; then echo "ok   no log file: $out"; else echo "FAIL no log file: exit $got, wanted 2"; fail=1; fi
exit $fail
