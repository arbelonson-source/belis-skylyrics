#!/usr/bin/env bash
# Tests the Java check at the start of game-check.sh with stand-in java programs: each bad Java must stop the script with
# one clear line before it downloads anything or makes a folder, and a good one must let it go on. Needs no network.
set -u
here=$(cd "$(dirname "$0")" && pwd)
check=$here/game-check.sh
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
fail=0

# fake_java dir exit-code version-line: a stand-in java in dir that prints a version (as java does, on stderr) and exits
fake_java() {
	mkdir -p "$1"
	printf '#!/bin/sh\necho %q >&2\necho "OpenJDK Runtime Environment" >&2\nexit %s\n' "$3" "$2" > "$1/java"
	chmod +x "$1/java"
}
# A curl that always fails, on every run's PATH, so a run that gets past the Java check stops at its first download
# (nothing is fetched, also when the check is missing)
mkdir -p "$tmp/nocurl"
printf '#!/bin/sh\nexit 22\n' > "$tmp/nocurl/curl"
chmod +x "$tmp/nocurl/curl"
# Only the tools the script uses before the Java check: no java anywhere on this PATH
mkdir -p "$tmp/nojava"
ln -s "$(command -v realpath)" "$tmp/nojava/realpath"
ln -s "$tmp/nocurl/curl" "$tmp/nojava/curl"

n=0
# run name want-exit want-text version env...: plays game-check.sh in a fresh folder with that environment (a PATH given
# there must start with $tmp/nocurl)
run() {
	local name=$1 want_exit=$2 want=$3 ver=$4
	shift 4
	n=$((n + 1))
	local dir=$tmp/run$n
	mkdir -p "$dir"
	local out got_exit=0
	out=$(cd "$dir" && env -u JAVA_HOME -u GITHUB_STEP_SUMMARY PATH="$tmp/nocurl:$PATH" OUT="$dir/out" "$@" "$BASH" "$check" "$ver" none.txt 2>&1) || got_exit=$?
	local made
	made=$(cd "$dir" && find . -mindepth 1 -maxdepth 1 -printf '%f ')
	local bad=""
	if [ "$want_exit" = refuse ]; then
		[ "$got_exit" = 1 ] || bad="exit $got_exit, wanted 1"
		[ -z "$made" ] || bad="$bad; made [$made] before stopping"
		[ "$(grep -c '::error' <<< "$out")" = 1 ] || bad="$bad; wanted one error line"
	else
		# got past the check: the folders are made, then the stand-in curl stops it
		[ -d "$dir/out" ] || bad="never got past the Java check"
	fi
	grep -qF -- "$want" <<< "$out" || bad="$bad; no \"$want\" in the output"
	if [ -z "$bad" ]; then
		echo "ok   $name: $(grep -m1 -E '::error|^Java [0-9]' <<< "$out")"
	else
		echo "FAIL $name: $bad"
		while IFS= read -r l; do echo "     | $l"; done <<< "$out"
		fail=1
	fi
}

fake_java "$tmp/j21/bin" 0 'openjdk version "21.0.5" 2024-10-15'
fake_java "$tmp/j25/bin" 0 'openjdk version "25.0.1" 2025-10-21'
fake_java "$tmp/j17/bin" 0 'openjdk version "17.0.12" 2024-07-16'
fake_java "$tmp/j8/bin" 0 'java version "1.8.0_402"'
fake_java "$tmp/j25ea/bin" 0 'openjdk version "25-ea" 2025-09-16'
fake_java "$tmp/jexit9/bin" 9 'openjdk version "25.0.1" 2025-10-21'
fake_java "$tmp/jjunk/bin" 0 'something else entirely'
mkdir -p "$tmp/empty" "$tmp/noexec/bin"
printf '#!/bin/sh\n' > "$tmp/noexec/bin/java"

run "JAVA_HOME without bin/java" refuse "JAVA_HOME is $tmp/empty, but it has no runnable bin/java" 26.4 JAVA_HOME="$tmp/empty"
run "JAVA_HOME java not executable" refuse "JAVA_HOME is $tmp/noexec, but it has no runnable bin/java" 1.21.11 JAVA_HOME="$tmp/noexec"
run "26.4 on Java 21 (JAVA_HOME)" refuse "Minecraft 26.4 needs Java 25; found 21" 26.4 JAVA_HOME="$tmp/j21"
run "26.1.2 on Java 21 (PATH)" refuse "Minecraft 26.1.2 needs Java 25; found 21" 26.1.2 PATH="$tmp/nocurl:$tmp/j21/bin:$PATH"
run "1.21.11 on Java 17" refuse "Minecraft 1.21.11 needs Java 21; found 17" 1.21.11 JAVA_HOME="$tmp/j17"
run "1.21.1 on Java 8" refuse "Minecraft 1.21.1 needs Java 21; found 8" 1.21.1 JAVA_HOME="$tmp/j8"
run "java -version exits 9" refuse "-version\" failed (exit 9)" 26.4 JAVA_HOME="$tmp/jexit9"
run "no version in java -version" refuse "could not read a Java version" 26.4 JAVA_HOME="$tmp/jjunk"
run "no java at all" refuse "no Java: JAVA_HOME is not set and there is no java on PATH" 26.4 PATH="$tmp/nojava"
run "JAVA_HOME wins over PATH" refuse "found 17 ($tmp/j17/bin/java)" 26.4 JAVA_HOME="$tmp/j17" PATH="$tmp/nocurl:$tmp/j25/bin:$PATH"
run "26.4 on Java 25" pass "Java 25: $tmp/j25/bin/java" 26.4 JAVA_HOME="$tmp/j25"
run "26.4 on Java 25-ea (PATH)" pass "Java 25: $tmp/j25ea/bin/java" 26.4 PATH="$tmp/nocurl:$tmp/j25ea/bin:$PATH"
run "1.21.11 on Java 21" pass "Java 21: $tmp/j21/bin/java" 1.21.11 JAVA_HOME="$tmp/j21"
run "1.21.11 on Java 25" pass "Java 25: $tmp/j25/bin/java" 1.21.11 JAVA_HOME="$tmp/j25"
exit $fail
