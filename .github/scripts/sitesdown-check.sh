#!/usr/bin/env bash
# Plays .github/checks/sitesdown-retry.txt on 1.21.11 (or the version given) with the isolated VLC fixture: Retry while the
# test hook's "sitesdown on" makes every lyrics site unreachable, a .lrc that shows during the outage, and Look again once the
# sites are back, with a +3000 ms song timing set first and still saved at the end. Linux only: needs everything
# game-check.sh needs, plus dbus-run-session, python3-dbus and python3-gi (the fixture player, check-mpris-player.py).
#
# Usage, from the mod's folder (after ./gradlew :1.21.11:assemble):
#   OUT=check-sitesdown bash .github/scripts/sitesdown-check.sh [version]
# Pictures: sitesdown-error.png (the "Couldn't reach the lyrics sites" row after Retry), sitesdown-local.png (the .lrc's
# lines during the outage), sitesdown-back.png (after Look again with the sites back: "Nothing newer found. Keeping these
# lyrics." when the machine has internet). All song words are made up.
set -euo pipefail
if [ "${1:-}" != --isolated ]; then
	exec dbus-run-session -- bash "$0" --isolated "${1:-1.21.11}"
fi
VER=$2
OUT=$(realpath -m "${OUT:-check-sitesdown}")
if [ "$VER" = 1.21.11 ]; then RUN=$(realpath -m run-prod); else RUN=$(realpath -m "run-prod-$VER"); fi
fixture=$(mktemp -d)
watcher=""
player=""
cleanup() {
	[ -z "$watcher" ] || kill "$watcher" 2>/dev/null || true
	[ -z "$player" ] || kill "$player" 2>/dev/null || true
	wait 2>/dev/null || true
	rm -rf -- "$fixture"
}
trap cleanup EXIT

# The player: "VLC Fixture Song" by "Fixture Artist", playing at 5 s, from VLC.flac (no .lrc beside it yet)
touch "$fixture/VLC.flac"
printf 'Playing\n' > "$fixture/state"
python3 .github/scripts/check-mpris-player.py "$fixture/state" "$fixture/VLC.flac" VLC &
player=$!
sleep 2
kill -0 "$player" || { echo "::error title=sitesdown check::the VLC fixture didn't start"; exit 1; }

# Pictures land in the game's screenshots folder: the .lrc comes after the error picture, and goes after the local one
shots=$RUN/screenshots
rm -f "$shots/sitesdown-error.png" "$shots/sitesdown-local.png" "$shots/sitesdown-back.png"
(
	deadline=$((SECONDS + 2400))
	until [ -s "$shots/sitesdown-error.png" ]; do
		((SECONDS < deadline)) || exit 1
		sleep 1
	done
	printf '[00:00.00]Unshifted local words\n[00:07.00]Offset kept local words\n[00:30.00]Later local words\n' > "$fixture/write.lrc"
	mv "$fixture/write.lrc" "$fixture/VLC.lrc"
	until [ -s "$shots/sitesdown-local.png" ]; do
		((SECONDS < deadline)) || exit 1
		sleep 1
	done
	rm -f "$fixture/VLC.lrc"
) &
watcher=$!

EMPTY_MEDIA_CHECK=true OUT="$OUT" bash .github/scripts/game-check.sh "$VER" .github/checks/sitesdown-retry.txt

# The song's timing, set before the outage, is still +3000 ms and the only one saved
config=$RUN/config/skylyrics.json
jq '{songOffsets, syncOffsetMs}' "$config" > "$OUT/saved-timing.json"
if ! jq -e '(.songOffsets | to_entries | map(.value)) == [3000] and (.syncOffsetMs // 0) == 0' "$config" > /dev/null; then
	echo "::error title=sitesdown check::the song timing isn't +3000 ms: $(cat "$OUT/saved-timing.json")"
	exit 1
fi
[ ! -s "$OUT/hook-warnings.txt" ] || { echo "::error title=sitesdown check::the hook warned:"; cat "$OUT/hook-warnings.txt"; exit 1; }
echo "sitesdown check passed: $(jq -c . "$OUT/saved-timing.json")"
