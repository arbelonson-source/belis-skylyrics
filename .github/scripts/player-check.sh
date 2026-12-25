#!/usr/bin/env bash
# Plays a check that needs a Linux music player whose state changes on the way: .github/checks/cantskip.txt or
# .github/checks/lrcmidplay.txt, with the isolated fixture player (check-mpris-player.py) on a D-Bus session of its own, as
# sitesdown-check.sh does. It never sees the machine's own session bus or players. Linux only: needs everything
# game-check.sh needs, plus dbus-run-session, python3-dbus and python3-gi.
#
# Usage, from the mod's folder (after ./gradlew :1.21.11:assemble):
#   OUT=check-cantskip bash .github/scripts/player-check.sh cantskip [version]
#   OUT=check-lrc bash .github/scripts/player-check.sh lrcmidplay [version]
# The script file says what each picture must show. $OUT/steps.txt has the time of every change made to the player or its
# folder, $OUT/calls.txt the controls the player was asked for. All song words are made up.
set -euo pipefail
if [ "${1:-}" != --isolated ]; then
	case ${1:-} in cantskip | lrcmidplay) ;; *) echo "usage: player-check.sh cantskip|lrcmidplay [version]" >&2; exit 2 ;; esac
	exec dbus-run-session -- bash "$0" --isolated "$1" "${2:-1.21.11}"
fi
CHECK=$2
VER=$3
OUT=$(realpath -m "${OUT:-check-$CHECK}")
if [ "$VER" = 1.21.11 ]; then RUN=$(realpath -m run-prod); else RUN=$(realpath -m "run-prod-$VER"); fi
shots=$RUN/screenshots
mkdir -p "$OUT"
: > "$OUT/steps.txt"
fixture=$(mktemp -d)
watcher=""
player=""
cleanup() {
	[ -z "$watcher" ] || kill "$watcher" 2>/dev/null || true
	[ -z "$player" ] || kill "$player" 2>/dev/null || true
	wait 2>/dev/null || true
	rm -rf -- "${fixture:?}"
}
trap cleanup EXIT

step() { echo "$(date +%T.%N | cut -c1-12) $*" | tee -a "$OUT/steps.txt"; }
state() { # title override, extras: what the player says from now on
	printf 'Playing\n%s\n%s\n' "$1" "$2" > "$fixture/state.new"
	mv "$fixture/state.new" "$fixture/state"
	step "the player says: title '$1', extras '$2'"
}
after() { # picture: waits until this run's game has saved it (one left from an earlier run is older than "started")
	local deadline=$((SECONDS + 2400))
	until [ "$shots/$1.png" -nt "$fixture/started" ] && [ -s "$shots/$1.png" ]; do
		((SECONDS < deadline)) || exit 1
		sleep 0.3
	done
	sleep 0.5
}
words() { # words: a made-up timed text, a line every 4 s from 1 s on
	local i t n=(one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen)
	for i in "${!n[@]}"; do
		t=$((1 + i * 4))
		printf '[%02d:%02d.00]%s %s\n' $((t / 60)) $((t % 60)) "$1" "${n[i]}"
	done
}
save() { # file name, words: the file appears whole, as from a program that writes a copy and renames it
	words "$2" > "$fixture/write.tmp"
	mv "$fixture/write.tmp" "$fixture/$1"
	step "saved $1 ('$2 ...')"
}
take_away() { # file name: the next song has no lyrics file
	mv "$fixture/$1" "$fixture/taken-away"
	step "took $1 away"
}
saved_answer() { # title, words: what the mod keeps after a lyrics site gave the song's lyrics (LyricsService.cacheFile, CacheEntry)
	local id
	id=$(printf 'fixture artist\n%s\n\n40' "${1,,}" | sha256sum | cut -c1-24)
	mkdir -p "$RUN/.cache/skylyrics"
	words "$2" | jq -Rs --argjson at "$(date +%s%3N)" \
		'{synced: ., plain: null, instrumental: false, savedAt: $at, v: 3, backup: false, romaji: null, romajiAsked: true}' \
		> "$RUN/.cache/skylyrics/$id.json"
}

touch "$fixture/VLC.flac" "$fixture/started"
: > "$fixture/calls"

if [ "$CHECK" = cantskip ]; then
	state "" "CanGoNext=false CanGoPrevious=false CanSeek=false"
	(
		after cantskip-neither-keys
		cp "$fixture/calls" "$OUT/calls-neither.txt"
		state "" "CanGoPrevious=false"
		after cantskip-no-previous-done
		state "" "CanGoNext=false"
		after cantskip-no-next
		state "" ""
	) &
	watcher=$!
else
	# Names of their own: a saved answer for "VLC Fixture Song" would stay in the game folder and take sitesdown-check.sh its Retry
	saved_answer "First Fixture Song" "Harbour lamp"
	saved_answer "Second Fixture Song" "Second site"
	state "First Fixture Song" clock
	(
		after lrcmid-1-row
		save VLC.lrc "Harbour lamp"
		after lrcmid-1-filerow
		take_away VLC.lrc
		state "Second Fixture Song" clock
		after lrcmid-2-row
		save VLC.Lrc "Copper kite"
		after lrcmid-2-filerow
		take_away VLC.Lrc
		state "Third Fixture Song" clock
		after lrcmid-3-row
		save VLC.lrc "Velvet teapot"
	) &
	watcher=$!
fi

python3 .github/scripts/check-mpris-player.py "$fixture/state" "$fixture/VLC.flac" VLC &
player=$!
sleep 2
kill -0 "$player" || { echo "::error title=$CHECK::the VLC fixture didn't start"; exit 1; }

EMPTY_MEDIA_CHECK=true OUT="$OUT" bash .github/scripts/game-check.sh "$VER" ".github/checks/$CHECK.txt"
cp "$fixture/calls" "$OUT/calls.txt"
[ ! -s "$OUT/hook-warnings.txt" ] || { echo "::error title=$CHECK::the hook warned:"; cat "$OUT/hook-warnings.txt"; exit 1; }

if [ "$CHECK" = cantskip ]; then
	if [ -s "$OUT/calls-neither.txt" ]; then
		echo "::error title=$CHECK::a player that can't skip or seek was asked to: $(tr '\n' ' ' < "$OUT/calls-neither.txt")"
		exit 1
	fi
	# One Next from the click while only Previous is missing, one from the arrow key at the end, and the click on the bar
	got=$(sed -E 's/^(SetPosition|Seek)$/seek/' "$OUT/calls.txt" | tr '\n' ' ')
	[ "$got" = "Next Next seek " ] || { echo "::error title=$CHECK::the player was asked for: $got(expected Next Next seek)"; exit 1; }
fi
echo "$CHECK check passed"
