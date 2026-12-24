#!/usr/bin/env bash
# Which systems build.yml builds on, as a JSON list for its matrix. GitHub has few Macs to give (on 2026-12-24 295 of 444 Mac
# jobs never got one, and a batch waited hours for its own), so a branch somebody is still working on asks for them only when
# it changes something a Mac does differently. What lands is always built on all three.
#
# Usage: build-systems.sh <event> <ref> < changed-files
#   changed-files: one path a line, against main; a line "?" says they couldn't be worked out
set -euo pipefail
event=$1
ref=$2
all='["ubuntu-24.04","windows-2025","macos-15"]'
some='["ubuntu-24.04","windows-2025"]'
changed=$(cat)

case $event/$ref in
	push/refs/heads/main | push/refs/heads/land/* | push/refs/heads/release/* | push/refs/heads/next/*) echo "$all"; exit ;;
	push/refs/heads/*) ;;
	*) echo "$all"; exit ;; # a tag, a pull request from a fork: nobody builds it on a Mac before it lands
esac

# The Mac reader and its scripts, code that saves files or swaps the mod's jar (each system has its own rules for that), and
# whatever says how the mod is built
mac='^\?$'
mac+='|^src/(client|main|test)/java/dev/beli/skylyrics/media/Mac'
mac+='|^src/(client|main|test)/java/dev/beli/skylyrics/(update/|util/(Safe|Private)File)'
mac+='|\.(kts|toml|applescript|scpt)$|^gradle|^\.github/workflows/build\.yml$|^\.github/scripts/build-systems\.sh$'
if grep -Eq "$mac" <<< "$changed"; then echo "$all"; else echo "$some"; fi
