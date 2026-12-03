#!/usr/bin/env bash
# Usage: may-be-latest.sh <tag being released> [published release tags...]
# Prints "true" when the release may be marked "latest" (the in-game updater follows GitHub's latest release), or
# "false" when a higher version is already published. Versions are compared as numbers (0.10.0 > 0.9.0), never by
# date. Pre-release tags (1.0.0-beta.1, the same rule as UpdateCheck.compare) never count, and never become latest.
# The tag itself in the published list is ignored, so a re-run of the same tag still says "true".
set -u
tag=${1:?usage: may-be-latest.sh <tag> [published tags...]}
shift
plain() { [[ $1 =~ ^[vV]?[0-9]+(\.[0-9]+)*$ ]]; }

if ! plain "$tag"; then
  echo false
  exit 0
fi
mine=${tag#[vV]}
highest=$mine
for other in "$@"; do
  plain "$other" || continue
  other=${other#[vV]}
  # sort -V compares the dot-separated parts as numbers
  if [ "$(printf '%s\n%s\n' "$highest" "$other" | sort -V | tail -n 1)" = "$other" ]; then
    highest=$other
  fi
done
if [ "$highest" = "$mine" ]; then echo true; else echo false; fi
