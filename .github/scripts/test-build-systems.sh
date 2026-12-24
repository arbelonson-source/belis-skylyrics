#!/usr/bin/env bash
# Tests for build-systems.sh: each case is "Mac or not | event | ref | changed files".
set -u
here=$(cd "$(dirname "$0")" && pwd)
fail=0
check() {
	local want=$1 event=$2 ref=$3; shift 3
	local got
	got=$(printf '%s\n' "$@" | bash "$here/build-systems.sh" "$event" "$ref")
	case $want in
		mac) want='["ubuntu-24.04","windows-2025","macos-15"]' ;;
		no) want='["ubuntu-24.04","windows-2025"]' ;;
	esac
	if [ "$got" = "$want" ]; then echo "ok   $event $ref [$*] -> $got"
	else echo "FAIL $event $ref [$*]: wanted $want, got '$got'"; fail=1; fi
}
J=src/client/java/dev/beli/skylyrics
T=src/test/java/dev/beli/skylyrics
# What lands, whatever it changes
check mac push refs/heads/main README.md
check mac push refs/heads/land/batch288 $J/media/TitleCleaner.java
check mac push refs/heads/release/0.9.1 README.md
check mac push refs/heads/next/0.10 ""
check mac push refs/tags/v0.9.1 ""
check mac pull_request refs/pull/12/merge README.md
# A branch somebody works on
check no push refs/heads/fix/firstArtistB288 $J/media/TitleCleaner.java $J/lyrics/LrclibClient.java .github/release-notes/next.md
check no push refs/heads/feat/mainland $J/gui/SkyLyricsScreen.java
check no push refs/heads/fix/land/x README.md
check no push refs/heads/feat/sameAsMain ""
check no push refs/heads/check/x .github/checks/pictures.txt .github/workflows/screenshots.yml .github/scripts/game-check.sh
check no push refs/heads/fix/machine $J/render/MachineNoise.java
# ... that changes something a Mac does differently
check mac push refs/heads/fix/keptPlay README.md $J/media/MacMediaSource.java
check mac push refs/heads/test/x-red $T/media/MacAppleScriptTest.java
check mac push refs/heads/fix/x $J/util/SafeFile.java
check mac push refs/heads/fix/x $J/util/PrivateFile.java
check mac push refs/heads/fix/x $J/update/Updater.java
check mac push refs/heads/fix/x build.gradle.kts
check mac push refs/heads/fix/x stonecutter.properties.toml
check mac push refs/heads/fix/x gradle/wrapper/gradle-wrapper.properties
check mac push refs/heads/ci/x .github/workflows/build.yml
# ... or whose changes couldn't be worked out
check mac push refs/heads/fix/x '?'
exit $fail
