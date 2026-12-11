#!/usr/bin/env bash
# Plays a SkyLyrics check on a virtual screen: starts one Minecraft version with the mod built from the current
# folder, always with the demo song, plays a plain list of test hook commands (DevTestHook) and keeps the pictures
# and the game's log. Used by .github/workflows/screenshots.yml; needs Linux with xvfb-run, Mesa, curl, jq and unzip.
#
# Usage, from the mod's folder (after ./gradlew :<version>:assemble):
#   OUT=out bash .github/scripts/game-check.sh 26.3 .github/checks/example.txt
# OUT is where the pictures and logs go (default check-out), SIZE the window (default 1280x720), GRAPHICS the
# graphics backend 26.x asks for (opengl, the default; vulkan; or default, the game's own pick), SHADERPACK a shader pack
# for Iris (see below; empty = none), LOADER quilt to play on Quilt Loader instead of Fabric Loader (empty = Fabric), or
# neoforge for the 1.21.11-neoforge node: a real NeoForge client (official installer, neoforge-client.py) with the built
# jar in its mods folder, as a player has it; other mods only from EXTRA_MODS_DIR (fetch-extra-mods.sh), and a SHADERPACK
# needs Iris among them. A session bus is started for the Linux music reader.
#
# GAME_LANG (a Minecraft language code like he_il, de_de or ja_jp; empty = en_us) is the game's language from its very first
# frame (options.txt "lang:"), not switched later. NEW_PLAYER=true plays the first minute of a brand-new player: the settings
# file says the tour was never seen (introSeen false; the demo song stays on, the checks need it), and the game stops at the
# TITLE SCREEN, where the tour opens, instead of quick-playing into the world; the script joins the world itself ("join SkyTest",
# then "wait joined the game"). See .github/checks/firstminute.txt.
#
# RELEASE_JAR (a release tag like v0.8.0; empty = the normal check) plays a RELEASED jar instead of a fresh build, with the
# in-game updater on (updates INSTALL), and checks that the updater takes it to the newest release (UPDATE_TO, default what
# github.com/<repo>/releases/latest points at): see update_check below. The script file then only needs commands that
# released version knows (.github/checks/updater.txt has none that matter).
#
# The script file has one test hook command per line (the list is in the Javadoc of DevTestHook.java), plus:
#   # ...              a comment; blank lines are skipped too
#   sleep <seconds>    waits (decimals are fine)
#   wait <text>        waits up to 120 s for a game log line with that text, e.g. "wait world line starts over"
#   expect <text>      like wait, but the run FAILS if no log line with that text (plain text) comes within 30 s. It looks
#                      at what the game logged since the commands before it were sent, so put it right after them,
#                      e.g. "pad press down" then "expect pad pressed down; screen=SkyLyricsScreen tab='Lyrics'"
# Commands on lines next to each other go to the game together and run in the same game tick, in order; a sleep,
# wait or expect line (or the end of the file) sends what came before it. After sending, this waits until the game has read
# them, every `shot` picture is saved and every `burst` is written, and warns about commands the hook couldn't run.
# The game always plays the demo song: a script that turns demoMode off is refused before the game starts.
set -euo pipefail

VER=${1:?usage: game-check.sh <minecraft version> <script file>}
SCRIPT=${2:?usage: game-check.sh <minecraft version> <script file>}
OUT=$(realpath -m "${OUT:-check-out}")
SIZE=${SIZE:-1280x720}
GRAPHICS=${GRAPHICS:-opengl}
SUMMARY=${GITHUB_STEP_SUMMARY:-/dev/null}
HERE=$(realpath -m "$(dirname "$0")")
WORK=$(realpath -m .check)
# build.gradle.kts: runProductionClient plays 1.21.11 in run-prod and every other version in run-prod-<version>
if [ "$VER" = 1.21.11 ]; then RUN=$(realpath -m run-prod); else RUN=$(realpath -m "run-prod-$VER"); fi
# build.neoforge.gradle.kts: the NeoForge node has its own game folder
PROJECT=$VER
if [ "${LOADER:-}" = neoforge ]; then PROJECT=$VER-neoforge; RUN=$(realpath -m "run-prod-$PROJECT"); fi
NEO=$WORK/neoforge
BUS=""
LOG=$RUN/logs/latest.log
GAME=""
RELEASE_JAR=${RELEASE_JAR:-}
GAME_LANG=${GAME_LANG:-en_us}
NEW_PLAYER=${NEW_PLAYER:-}
[ "$NEW_PLAYER" = true ] || NEW_PLAYER=""
QUICK_PLAY=SkyTest
[ -z "$NEW_PLAYER" ] || QUICK_PLAY="" # a new player starts at the title screen
[[ $GAME_LANG =~ ^[a-z]{2,3}_[a-z]{2,4}$ ]] || { echo "::error title=game check::GAME_LANG must look like he_il, not $GAME_LANG"; exit 1; }
UPDATE_TO=${UPDATE_TO:-}
REPO=${GITHUB_REPOSITORY:-arbelonson-source/belis-skylyrics}
mkdir -p "$OUT" "$WORK" "$RUN/saves" "$RUN/config"
: > "$OUT/hook-warnings.txt"

annotate() { # text: one line for a GitHub annotation
	sed 's/%/%25/g; s/\r//g' | sed ':a;N;$!ba;s/\n/%0A/g'
}

# The game's java process: started with the test hook, running in the run folder (never any other java)
game_java() {
	local p
	for p in /proc/[0-9]*; do
		[ "$(cat "$p/comm" 2>/dev/null)" = java ] || continue
		tr '\0' ' ' < "$p/cmdline" 2>/dev/null | grep -q 'skylyrics.testHook' || continue
		[ "$(readlink "$p/cwd" 2>/dev/null)" = "$RUN" ] || continue
		echo "${p#/proc/}"
		return 0
	done
	return 1
}

stop_game() {
	[ -n "$GAME" ] || return 0
	local java
	java=$(game_java || true)
	if [ -n "$java" ]; then
		kill "$java" 2>/dev/null || true
		for _ in $(seq 30); do kill -0 "$java" 2>/dev/null || break; sleep 1; done
		kill -9 "$java" 2>/dev/null || true
	fi
	for _ in $(seq 30); do kill -0 "$GAME" 2>/dev/null || break; sleep 1; done
	kill "$GAME" 2>/dev/null || true
	GAME=""
}

collect() { # copies the pictures, logs and crash reports to $OUT
	if [ -d "$RUN/screenshots" ]; then
		find "$RUN/screenshots" -maxdepth 1 -name '*.png' -exec cp {} "$OUT/" \;
	fi
	if [ -f "$LOG" ]; then cp "$LOG" "$OUT/latest.log"; fi
	if [ -d "$RUN/crash-reports" ]; then cp -r "$RUN/crash-reports" "$OUT/"; fi
	if [ -f "$WORK/server/server.log" ]; then cp "$WORK/server/server.log" "$OUT/server.log"; fi
	return 0
}

fail() { # message [log file]: stops with an error annotation carrying the end of the log
	local tail=""
	if [ -f "${2:-}" ]; then tail=$(tail -n 40 "$2" | annotate); fi
	echo "::error title=game check $VER::$1%0A$tail"
	echo "**Failed:** $1" >> "$SUMMARY"
	stop_game
	collect
	exit 1
}

warn() {
	echo "$1" >> "$OUT/hook-warnings.txt"
	echo "::warning title=game check $VER::$(printf '%s' "$1" | annotate)"
}

trim() {
	local s=$1
	s=${s#"${s%%[![:space:]]*}"}
	printf '%s' "${s%"${s##*[![:space:]]}"}"
}

# The window size and the script: checked before anything starts
[[ $SIZE =~ ^([0-9]+)x([0-9]+)$ ]] || fail "SIZE must look like 1280x720, not $SIZE"
SCREEN_W=$((BASH_REMATCH[1] > 1920 ? BASH_REMATCH[1] : 1920))
SCREEN_H=$((BASH_REMATCH[2] > 1080 ? BASH_REMATCH[2] : 1080))
[ -f "$SCRIPT" ] || fail "no script file $SCRIPT"
mapfile -t LINES < <(sed 's/\r$//' "$SCRIPT")
for raw in "${LINES[@]}"; do
	line=$(trim "$raw")
	if [[ ${line,,} =~ ^set[[:space:]]+demomode([[:space:]]+(.*))?$ ]] && [ "$(trim "${BASH_REMATCH[2]}")" != true ]; then
		fail "the script turns the demo song off (\"$line\"); checks always play the demo song"
	fi
	if [[ $line =~ ^sleep[[:space:]]+ ]] && ! [[ $line =~ ^sleep[[:space:]]+[0-9]+(\.[0-9]+)?$ ]]; then
		fail "bad sleep line in the script: \"$line\" (seconds, like sleep 2.5)"
	fi
done

if [ "${LOADER:-}" = neoforge ]; then
	[ "$VER" = 1.21.11 ] || fail "NeoForge is only set up for 1.21.11"
	[ -z "$RELEASE_JAR" ] || fail "NeoForge plays no release jar"
	# NeoForge's own loading window needs more of a graphics card than the virtual screen has
	echo 'earlyWindowControl = false' > "$RUN/config/fml.toml"
	# The built jar alone in the mods folder, as a player installs it
	mapfile -t jars < <(find "versions/$PROJECT/build/libs" -maxdepth 1 -name 'belis-skylyrics-*-neoforge.jar' 2>/dev/null)
	[ "${#jars[@]}" = 1 ] || fail "expected one NeoForge jar in versions/$PROJECT/build/libs, found: ${jars[*]:-none} (./gradlew :$PROJECT:assemble)"
	mkdir -p "$RUN/mods"
	find "$RUN/mods" -maxdepth 1 -name '*.jar' -delete
	cp "${jars[0]}" "$RUN/mods/"
	if [ -n "${EXTRA_MODS_DIR:-}" ]; then
		find "$EXTRA_MODS_DIR" -maxdepth 1 -name '*.jar' -exec cp {} "$RUN/mods/" \;
	fi
	if [ -n "${SHADERPACK:-}" ] && [ -z "$(find "$RUN/mods" -maxdepth 1 -iname 'iris*.jar' -print -quit)" ]; then
		fail "a shader pack on NeoForge needs Iris: add iris to extra_mods"
	fi
	JAR_NAME=$(basename "${jars[0]}")
	NEO_VERSION=$(sed -n 's/^deps\.neoforge *= *"\(.*\)"/\1/p' stonecutter.properties.toml)
	[ -n "$NEO_VERSION" ] || fail "stonecutter.properties.toml names no deps.neoforge"
	# The Java a player's launcher starts this Minecraft with is 21; the runner has it beside the build's 25
	export JAVA=${JAVA_HOME_21_X64:+$JAVA_HOME_21_X64/bin/java}
	JAVA=${JAVA:-java}
	echo "Installing NeoForge $NEO_VERSION"
	python3 -I "$HERE/neoforge-client.py" install "$NEO" "$VER" "$NEO_VERSION" > "$OUT/neoforge-install.log" 2>&1 \
		|| fail "NeoForge $NEO_VERSION could not be installed" "$OUT/neoforge-install.log"
	# A session bus, so the bundled dbus-java has something to talk to (the test hook's "dbus" command)
	if command -v dbus-daemon > /dev/null; then
		rm -f "$WORK/bus"
		dbus-daemon --session --nofork --address="unix:path=$WORK/bus" > "$OUT/dbus.log" 2>&1 &
		BUS=$!
		trap 'kill "$BUS" 2>/dev/null || true' EXIT
		export DBUS_SESSION_BUS_ADDRESS="unix:path=$WORK/bus"
	fi
fi

# A world to stand in, made by the same version's dedicated server (its worlds open fine in single player).
# Peaceful, so nothing attacks the player at night; creative, like the SkyTest world of the local test games.
mkdir -p "$WORK/server"
meta=$(curl -sSf --retry 5 https://piston-meta.mojang.com/mc/game/version_manifest_v2.json \
	| jq -r --arg v "$VER" '.versions[] | select(.id == $v) | .url')
[ -n "$meta" ] || fail "Mojang's version list has no Minecraft $VER"
server_url=$(curl -sSf --retry 5 "$meta" | jq -r '.downloads.server.url')
curl -sSf --retry 5 -o "$WORK/server/server.jar" "$server_url"
WORLD_VERSION=$(unzip -p "$WORK/server/server.jar" version.json | jq -r '.world_version')
if [ ! -f "$RUN/saves/SkyTest/level.dat" ]; then
	(
		cd "$WORK/server"
		echo "eula=true" > eula.txt
		printf '%s\n' level-name=SkyTest level-seed=skylyrics online-mode=false view-distance=4 gamemode=creative \
			difficulty=peaceful spawn-protection=0 > server.properties
		# Keep the server's input open until the world is ready, then tell it to stop
		( for _ in $(seq 450); do grep -q 'Done (' server.log 2>/dev/null && break; sleep 2; done; echo stop; sleep 15 ) \
			| timeout 900 java -Xmx2G -jar server.jar --nogui > server.log 2>&1 || true
	)
	[ -f "$WORK/server/SkyTest/level.dat" ] || fail "the server didn't make a world" "$WORK/server/server.log"
	rm -rf "$RUN/saves/SkyTest"
	cp -r "$WORK/server/SkyTest" "$RUN/saves/SkyTest"
	rm -f "$RUN/saves/SkyTest/session.lock"
fi

# Demo song on, no update downloads (with RELEASE_JAR: updates on, as a player has them). Everything else as a new player
# has it; the script changes the rest with `set`.
if [ -n "$RELEASE_JAR" ]; then
	cat > "$RUN/config/skylyrics.json" <<'EOF'
{ "demoMode": true, "updates": "INSTALL" }
EOF
elif [ -n "$NEW_PLAYER" ]; then
	# A file with no "introSeen" counts as an old player's (the tour is skipped), so the flag is written out as false
	cat > "$RUN/config/skylyrics.json" <<'EOF'
{ "demoMode": true, "updates": "OFF", "introSeen": false }
EOF
else
	cat > "$RUN/config/skylyrics.json" <<'EOF'
{ "demoMode": true, "updates": "OFF" }
EOF
fi
# No first-start screens, a small render distance (the virtual screen draws in software), GUI scale 2, no sound,
# no slowdown when the window has no focus. The version line keeps the game from "updating" these options (26.x
# would put the graphics backend back to its own pick).
cat > "$RUN/options.txt" <<EOF
version:$WORLD_VERSION
onboardAccessibility:false
skipMultiplayerWarning:true
joinedFirstServer:true
tutorialStep:none
renderDistance:6
simulationDistance:5
guiScale:2
soundCategory_master:0.0
pauseOnLostFocus:false
inactivityFpsLimit:"minimized"
preferredGraphicsBackend:"$GRAPHICS"
lang:$GAME_LANG
EOF

# A shader pack (SHADERPACK: a Modrinth project name like complementary-reimagined, or a https link to a pack's .zip) goes
# into the game's shaderpacks folder and Iris is told to use it. Without SHADERPACK the folder is left as it is.
SHADERPACK=${SHADERPACK:-}
if [ -n "$SHADERPACK" ]; then
	mkdir -p "$RUN/shaderpacks"
	if [[ $SHADERPACK == https://* ]]; then
		pack_url=$SHADERPACK
	else
		[[ $SHADERPACK =~ ^[a-z0-9_-]+$ ]] || fail "SHADERPACK must be a Modrinth project name (like complementary-reimagined) or a https link, not $SHADERPACK"
		api=https://api.modrinth.com/v2/project/$SHADERPACK/version
		# The newest version made for this Minecraft version, else the newest of all (packs mostly work on any version)
		versions=$(curl -sSf --retry 5 -A skylyrics-game-check --get --data-urlencode "game_versions=[\"$VER\"]" "$api" || echo '[]')
		if [ "$(jq length <<< "$versions")" = 0 ]; then
			versions=$(curl -sSf --retry 5 -A skylyrics-game-check "$api") || fail "Modrinth has no shader pack called $SHADERPACK"
		fi
		pack_url=$(jq -r '.[0].files | (map(select(.primary)) + .)[0].url // empty' <<< "$versions")
		[ -n "$pack_url" ] || fail "no downloadable file for the shader pack $SHADERPACK"
	fi
	pack_file=$(basename "${pack_url%%\?*}")
	[[ $pack_file == *.zip && $pack_file =~ ^[A-Za-z0-9._+-]+$ ]] || fail "the shader pack file is not a plain .zip name: $pack_file"
	curl -sSfL --retry 5 -A skylyrics-game-check -o "$RUN/shaderpacks/$pack_file" "$pack_url" || fail "could not download the shader pack $pack_url"
	printf 'enableShaders=true\nshaderPack=%s\n' "$pack_file" > "$RUN/config/iris.properties"
	echo "Shader pack: $pack_file ($pack_url)"
	echo "- shader pack: \`$pack_file\`" >> "$SUMMARY"
fi

# RELEASE_JAR: the released jar goes into the game's own mods folder (where the updater looks for the jar it replaces; the
# built jar is left out, -Pjar_from_mods in build.gradle.kts), downloaded from the public release address.
OLD_VER=""
NEW_VER=""
if [ -n "$RELEASE_JAR" ]; then
	[[ $RELEASE_JAR =~ ^v[0-9][A-Za-z0-9._-]*$ ]] || fail "RELEASE_JAR must be a release tag like v0.8.0, not $RELEASE_JAR"
	OLD_VER=${RELEASE_JAR#v}
	NEW_VER=${UPDATE_TO#v}
	if [ -z "$NEW_VER" ]; then
		# github.com/<repo>/releases/latest answers with a redirect to the newest release's tag page
		latest=$(curl -sSI --retry 5 -o /dev/null -w '%{redirect_url}' "https://github.com/$REPO/releases/latest" || true)
		[[ $latest == */releases/tag/v* ]] || fail "could not read the newest release from github.com/$REPO/releases/latest (got \"$latest\")"
		NEW_VER=${latest##*/v}
	fi
	[[ $NEW_VER =~ ^[0-9][A-Za-z0-9._-]*$ ]] || fail "UPDATE_TO must be a version like 0.9.0, not $NEW_VER"
	[ "$NEW_VER" != "$OLD_VER" ] || fail "RELEASE_JAR $RELEASE_JAR is already the newest release, there is nothing to update to"
	mkdir -p "$RUN/mods" "$WORK/release"
	if [ -n "$(find "$RUN/mods" -maxdepth 1 -name 'belis-skylyrics*' -print -quit)" ]; then
		fail "the mods folder $RUN/mods already holds a SkyLyrics file; start from a fresh run folder"
	fi
	OLD_NAME=belis-skylyrics-$OLD_VER+$VER.jar
	NEW_NAME=belis-skylyrics-$NEW_VER+$VER.jar
	curl -sSfL --retry 5 -A skylyrics-game-check -o "$RUN/mods/$OLD_NAME" \
		"https://github.com/$REPO/releases/download/$RELEASE_JAR/$OLD_NAME" || fail "could not download $OLD_NAME from release $RELEASE_JAR"
	curl -sSfL --retry 5 -A skylyrics-game-check -o "$WORK/release/$NEW_NAME" \
		"https://github.com/$REPO/releases/download/v$NEW_VER/$NEW_NAME" || fail "release v$NEW_VER has no $NEW_NAME"
	[ "$(unzip -p "$RUN/mods/$OLD_NAME" fabric.mod.json | jq -r .version)" = "$OLD_VER+$VER" ] \
		|| fail "$OLD_NAME does not hold mod version $OLD_VER+$VER"
	[ "$(unzip -p "$WORK/release/$NEW_NAME" fabric.mod.json | jq -r .version)" = "$NEW_VER+$VER" ] \
		|| fail "$NEW_NAME does not hold mod version $NEW_VER+$VER"
	OLD_SHA=$(sha256sum "$RUN/mods/$OLD_NAME" | cut -d' ' -f1)
	NEW_SHA=$(sha256sum "$WORK/release/$NEW_NAME" | cut -d' ' -f1)
	echo "Updater check: $OLD_NAME ($OLD_SHA) should become $NEW_NAME ($NEW_SHA)"
fi

rm -f "$LOG" "$RUN/skylyrics-test.txt"
# 26.3 opens its window with SDL and asks for an sRGB-capable OpenGL window. The virtual screen has none, so without
# this SDL finds no window type, the game falls back to Vulkan and Iris crashes there (it calls OpenGL). The pictures
# are read from the game's own frame, not from the window, so they don't change.
export SDL_OPENGL_FORCE_SRGB_FRAMEBUFFER=skip
# The runner has no sound card, so the game turned its sound off and never played music (no "Now Playing" toast). OpenAL
# Soft's null driver gives it a silent one.
export ALSOFT_DRIVERS=null
start_game() { # the game in the background, its console in $1
	if [ "${LOADER:-}" = neoforge ]; then
		LIBGL_ALWAYS_SOFTWARE=1 xvfb-run -a -s "-screen 0 ${SCREEN_W}x${SCREEN_H}x24" \
			python3 -I "$HERE/neoforge-client.py" run "$NEO" "$VER" "$NEO_VERSION" "$RUN" -Dskylyrics.testHook=true -- \
			${QUICK_PLAY:+--quickPlaySingleplayer "$QUICK_PLAY"} --width "${SIZE%x*}" --height "${SIZE#*x}" \
			> "$1" 2>&1 &
		GAME=$!
		CONSOLE=$1
		return
	fi
	LIBGL_ALWAYS_SOFTWARE=1 xvfb-run -a -s "-screen 0 ${SCREEN_W}x${SCREEN_H}x24" \
		./gradlew --no-configuration-cache ":$PROJECT:runProductionClient" ${QUICK_PLAY:+-PquickPlay="$QUICK_PLAY"} -PwindowSize="$SIZE" ${LOADER:+-Ploader="$LOADER"} ${EXTRA_MODS_DIR:+-Pextra_mods_dir="$EXTRA_MODS_DIR"} ${RELEASE_JAR:+-Pjar_from_mods=true} \
		> "$1" 2>&1 &
	GAME=$!
	CONSOLE=$1
}
start_game "$OUT/game.log"

new_lines() { # from line: the game log after that line
	tail -n "+$(($1 + 1))" "$LOG" 2>/dev/null || true
}
log_lines() {
	if [ -f "$LOG" ]; then wc -l < "$LOG"; else echo 0; fi
}
alive() { # game.log has the game's own log too, and also what it says as it crashes
	kill -0 "$GAME" 2>/dev/null || fail "the game stopped" "$CONSOLE"
}
wait_log() { # extended regex, seconds, from line [-F for plain text]: waits for a new game log line that matches
	local i
	for ((i = 0; i < $2 * 5; i++)); do
		if new_lines "$3" | grep -q "${4:--E}" -- "$1"; then return 0; fi
		alive
		sleep 0.2
	done
	return 1
}

# The mod says whether the demo song is on as it starts; stop at once if it isn't
await_world() { # settle seconds, console log: the mod has started (demo song on) and the world is open
	wait_log "Beli's SkyLyrics .* ready" 1200 0 || fail "the mod didn't start" "$2"
	ready=$(grep -m1 "Beli's SkyLyrics .* ready" "$LOG")
	case $ready in
		*"demo true"*) ;;
		*) fail "the demo song is off: $ready" ;;
	esac
	if [ -n "$NEW_PLAYER" ] && [ "$2" = "$OUT/game.log" ]; then
		# Stays on the title screen (where the tour opens); the script joins the world itself
		echo "At the title screen; letting the tour open"
		sleep 15
		return 0
	fi
	wait_log "joined the game" 600 0 || fail "the world didn't open" "$LOG"
	echo "In the world; letting the chunks and the demo song settle"
	sleep "$1"
}
await_world 20 "$OUT/game.log"

BATCH=()
SENT_AT=0
send() { # sends the commands gathered so far and waits until the game has done them
	((${#BATCH[@]})) || return 0
	local c name shots=() bursts=() i
	SENT_AT=$(log_lines)
	for c in "${BATCH[@]}"; do
		case $c in
			"shot "*)
				name=$(trim "${c#shot }")
				shots+=("$name")
				rm -f "$RUN/screenshots/$name.png"
				;;
			"burst "* | "burstat "*)
				read -r _ name _ <<< "$c"
				bursts+=("$name")
				;;
		esac
	done
	printf '%s\n' "${BATCH[@]}" > "$RUN/skylyrics-test.tmp"
	mv "$RUN/skylyrics-test.tmp" "$RUN/skylyrics-test.txt"
	printf '> %s\n' "${BATCH[@]}"
	for ((i = 0; i < 300; i++)); do
		[ -f "$RUN/skylyrics-test.txt" ] || break
		alive
		sleep 0.2
	done
	[ ! -f "$RUN/skylyrics-test.txt" ] || fail "the game didn't read: ${BATCH[*]}" "$LOG"
	for name in "${shots[@]}"; do
		for ((i = 0; i < 300; i++)); do
			[ -f "$RUN/screenshots/$name.png" ] && break
			alive
			sleep 0.2
		done
		[ -f "$RUN/screenshots/$name.png" ] || warn "no picture $name"
	done
	for name in "${bursts[@]}"; do
		wait_log "burst $name (wrote|gave up)|$name ignored" 180 "$SENT_AT" || warn "burst $name wasn't written in 3 minutes"
	done
	BATCH=()
	new_lines "$SENT_AT" | grep -E "Test hook command failed|Test hook: (unknown command|no key mapping)|Test hook: .*(ignored|gave up|could not)" \
		| while IFS= read -r bad; do warn "$bad"; done || true
}

# With a shader pack: the mod must see it on (builds from before the "shaders" command only warn, check the pictures then)
if [ -n "$SHADERPACK" ]; then
	BATCH=("shaders")
	send
	if ! new_lines "$SENT_AT" | grep -q "Test hook: shaders on"; then
		warn "Iris does not report the shader pack $pack_file as in use (or this build has no shaders command): the pictures may be without shaders"
	fi
	{
		echo "- shaders: $(new_lines "$SENT_AT" | grep -m1 -o 'Test hook: shaders.*' || echo 'no answer')"
		grep -i -m6 'iris.*\(shader\|pack\)' "$LOG" | sed 's/^/  - /' || true
	} >> "$SUMMARY"
fi

# The frame rate the virtual screen manages, for the summary
BATCH=("fps 5")
send
wait_log "Test hook: fps average" 40 "$SENT_AT" || true
FPS=$(new_lines "$SENT_AT" | grep -m1 -o "fps average.*" || echo "not measured")

for raw in "${LINES[@]}"; do
	line=$(trim "$raw")
	case $line in
		"" | "#"*) ;;
		sleep\ * | sleep$'\t'*)
			send
			sleep "$(trim "${line#sleep}")"
			;;
		wait\ * | wait$'\t'*)
			send
			text=$(trim "${line#wait}")
			echo "waiting for: $text"
			wait_log "$text" 120 "$SENT_AT" -F || warn "the log never showed: $text"
			;;
		expect\ * | expect$'\t'*)
			send
			text=$(trim "${line#expect}")
			echo "expecting: $text"
			wait_log "$text" 30 "$SENT_AT" -F || fail "the log did not show what the script expects: $text" "$LOG"
			;;
		*) BATCH+=("$line") ;;
	esac
done
send
sleep 3 # pictures still being written

# RELEASE_JAR: the released jar has been playing with updates on. The updater must have found the newest release's jar for
# this Minecraft version, checked it and put it in the mods folder in place of itself (on Linux at once; Windows swaps when
# the game quits, which this does not cover). Then the game is restarted once and must run the new version.
mods_listing() { find "$RUN/mods" -maxdepth 1 -mindepth 1 -printf '%f %s bytes\n' | sort; }
update_check() {
	local i bad found="" listing
	local ok="Updated SkyLyrics: $NEW_NAME replaces $OLD_NAME"
	# What the 0.8.0 updater says when it gives up (HTTP error, no jar for this version, failed check, bad download)
	bad='Update check skipped|Update check got HTTP|has no jar for Minecraft|Update download|Downloaded update .* failed its check|Update not downloaded|Could not install the update|Could not remove the old jar'
	{
		echo "### Updater check: $OLD_NAME to $NEW_NAME"
		echo "- played $RELEASE_JAR with updates INSTALL; the newest release is v$NEW_VER"
	} >> "$SUMMARY"
	for ((i = 0; i < 300; i++)); do
		if grep -qF "$ok" "$LOG"; then found=yes; break; fi
		if grep -qE "$bad" "$LOG"; then break; fi
		alive
		sleep 1
	done
	echo "- updater lines of the first start:" >> "$SUMMARY"
	{ grep -E "Updated SkyLyrics|Update |update |SkyLyrics.*(is out|downloaded)" "$LOG" | head -8 | sed 's/^/  - `/; s/$/`/'; } >> "$SUMMARY" || true
	if [ -z "$found" ] && grep -qE "Update check got HTTP (403|429)" "$LOG"; then
		# The updater asks GitHub's API without a sign-in, 60 times an hour per address, and runners share addresses
		echo "- **FAILED: GitHub's API turned the update check away (HTTP 403/429, its limit for the runner's shared address); run it again**" >> "$SUMMARY"
		fail "GitHub's API turned the update check away (rate limit for the runner's shared address): run it again, this says nothing about the updater" "$LOG"
	fi
	if [ -z "$found" ]; then
		echo "- **FAILED: the updater did not install $NEW_NAME in 5 minutes**" >> "$SUMMARY"
		fail "the updater of $RELEASE_JAR did not install $NEW_NAME (log line \"$ok\" never came)" "$LOG"
	fi
	listing=$(mods_listing)
	{ echo "- mods folder after the update, before the restart:"; sed 's/^/  - /' <<< "$listing"; } >> "$SUMMARY"
	echo "Mods folder after the update:"; echo "$listing"
	check_mods_folder "after the update"
	# Quit the game and start it again, as the player does
	stop_game
	cp "$LOG" "$OUT/before-restart.log" 2>/dev/null || true
	rm -f "$LOG" "$RUN/skylyrics-test.txt"
	start_game "$OUT/game-restart.log"
	await_world 5 "$OUT/game-restart.log"
	listing=$(mods_listing)
	{ echo "- mods folder after the restart:"; sed 's/^/  - /' <<< "$listing"; } >> "$SUMMARY"
	echo "Mods folder after the restart:"; echo "$listing"
	check_mods_folder "after the restart"
	local running
	running=$(grep -m1 "Beli's SkyLyrics .* ready" "$LOG" | sed -E "s/.*Beli's SkyLyrics ([^ ]+) ready.*/\1/") || true
	echo "- game after the restart: SkyLyrics \`$running\` ($(grep -m1 -o 'Loading Minecraft.*' "$LOG" | cut -c1-90))" >> "$SUMMARY"
	if [ "$running" != "$NEW_VER+$VER" ]; then
		echo "- **FAILED: the game runs SkyLyrics $running, expected $NEW_VER+$VER**" >> "$SUMMARY"
		fail "after the restart the game runs SkyLyrics $running, not $NEW_VER+$VER" "$LOG"
	fi
	if grep -qE "SkyLyrics.*(ERROR|Exception)|\[SkyLyrics\].*(ERROR|WARN)" "$LOG"; then
		warn "the restarted game logged SkyLyrics errors or warnings: $(grep -m3 -E 'SkyLyrics.*(ERROR|Exception)|\[SkyLyrics\].*(ERROR|WARN)' "$LOG" | cut -c1-200 | tr '\n' ' ')"
	fi
	echo "- **Passed:** $OLD_NAME was replaced by $NEW_NAME (same sha256 as the release download: \`$NEW_SHA\`), and the game restarted on $running" >> "$SUMMARY"
	echo "Updater check passed"
}
check_mods_folder() { # when: exactly the new jar, byte for byte the release's, no old jar, no leftovers
	local have sha
	have=$(find "$RUN/mods" -maxdepth 1 -mindepth 1 -name 'belis-skylyrics*' -printf '%f\n' | sort)
	if [ "$have" != "$NEW_NAME" ]; then
		echo "- **FAILED $1: the mods folder holds [$(tr '\n' ' ' <<< "$have")], expected only $NEW_NAME**" >> "$SUMMARY"
		fail "$1 the mods folder holds [$(tr '\n' ' ' <<< "$have")] and not only $NEW_NAME"
	fi
	sha=$(sha256sum "$RUN/mods/$NEW_NAME" | cut -d' ' -f1)
	if [ "$sha" != "$NEW_SHA" ]; then
		echo "- **FAILED $1: $NEW_NAME has sha256 $sha, the release's file has $NEW_SHA**" >> "$SUMMARY"
		fail "$1 the installed $NEW_NAME is not the release's file (sha256 $sha, release $NEW_SHA)"
	fi
}
if [ -n "$RELEASE_JAR" ]; then update_check; fi

# No screenshots folder at all when the script takes no pictures (the updater check): find fails then, and pipefail would stop here
pictures=$(find "$RUN/screenshots" -maxdepth 1 -name '*.png' 2>/dev/null | wc -l || true)
demo_after=$(grep -o '"demoMode"[^,}]*' "$RUN/config/skylyrics.json" || true)
{
	echo "### Minecraft $VER"
	echo "- mod: $(git rev-parse --short HEAD 2>/dev/null || echo '?'), script: \`$SCRIPT\`, window $SIZE"
	echo "- graphics: $(grep -m1 -o "graphics backend.*" "$LOG" || true) $(grep -m1 -o "GPU: .*" "$LOG" || echo '?')"
	echo "- frame rate: $FPS"
	echo "- pictures: $pictures; settings file at the end: $demo_after"
	if [ "${LOADER:-}" = neoforge ]; then
		echo "- NeoForge $NEO_VERSION, real client, \`$JAR_NAME\` in mods ($(stat -c %s "$RUN/mods/$JAR_NAME") bytes)"
		echo "- $(grep -m1 -o 'Linux music reader (dbus).*\|could not load the Linux music reader.*' "$LOG" || echo 'music reader: not checked (no dbus command in the script)')"
		echo "- mods folder: $(find "$RUN/mods" -maxdepth 1 -name '*.jar' -printf '%f ' )"
		echo "- lines about mixins failing: $(grep -c -i 'mixin.*\(error\|fail\|exception\)\|InvalidInjectionException\|MixinApplyError' "$LOG" || true)"
	fi
	if [ -s "$OUT/hook-warnings.txt" ]; then
		echo "- hook warnings:"
		sed 's/^/  - /' "$OUT/hook-warnings.txt"
	fi
} >> "$SUMMARY"
stop_game
collect
ls -la "$OUT"
