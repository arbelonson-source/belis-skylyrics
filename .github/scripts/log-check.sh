#!/usr/bin/env bash
# Reads a game log (latest.log) and prints the first line of every entry that says SkyLyrics went wrong, one per line.
# Exits 1 when there is one, 0 when the log is clean, 2 when the log can't be read. game-check.sh runs it after a check
# with STRICT_LOG=true (boot.yml): a normal boot must log none of these. .github/scripts/test-log-check.sh tests it.
#
# Usage: bash .github/scripts/log-check.sh run-prod/logs/latest.log
#
# An entry is a log line with its time, thread and level ("[01:53:52] [Render thread/ERROR]: ...") plus the lines after it
# that have none (a stack trace, the rest of a long message). latest.log prints no logger names, so a SkyLyrics line is
# found by what it says. What counts, the one list (change it here, and add a case to test-log-check.sh):
#   - only WARN, ERROR and FATAL entries; INFO never counts ("Reloading ResourceManager: ..., skylyrics" is fine)
#   - an entry that names SkyLyrics anywhere, any case: a SkyLyrics thread ("SkyLyrics album art/WARN"), a logger name on
#     loaders that print one ("[SkyLyrics/]"), a stack trace through dev.beli.skylyrics (also another mod's error that
#     passes through our code), a Mixin warning or error naming dev.beli.skylyrics.mixin or skylyrics.client.mixins.json,
#     a resource of ours (skylyrics:core/painted_sky). The repository's name in a folder path ("belis-skylyrics") doesn't
#     count: every file of a check lives under /home/runner/work/belis-skylyrics/
#   - one of the mod's own messages that doesn't name it, OWN below (Guard's lines first)
# Never counts (HARMLESS below): the test hook's own warnings; game-check.sh already lists those as hook warnings.
#
# Not visible in any log: a require = 0 mixin injector that matches nothing on a version (Mixin says nothing unless
# -Dmixin.debug.injectors, which crashes instead). MixinInjectionsTest and the pictures are the check for that.
set -u

OWN=(
	# Guard (util/Guard.java): a hook threw; its first error (after an optional context tag) and the count after it
	'Error in .*; its drawing pauses for a few seconds'
	'[0-9]+ more error\(s\) in .* in the last minute'
	# ScreenFault (gui/ScreenFault.java): a SkyLyrics screen threw
	'Error in .* \(.*\); it closed back to the screen'
	'Error in .* while it closed'
	'Another error in .* after its first'
	'could not close after its error'
	# media/
	'Media poll failed, carrying on'
	'Track change step .* failed'
	'Cover change step .* failed'
	"Couldn't read the music player"
	"Couldn't read Spotify or Music"
	"Couldn't read Windows' media controls"
	'Spotify sign-in'
	# render/ and compat/
	"Couldn't load the painted sky's shader"
	"Couldn't reach the Iris API"
	"Iris's shader question failed"
	# config/ and the files the mod keeps
	"Couldn't read the settings file"
	"Couldn't save settings"
	'Settings file (had problems|is far too big|isn.t valid text)'
	'Settings not saved'
	'The settings (file|writer)'
	"Couldn't start the settings writer"
	"Couldn't keep a copy of the damaged"
	'[Rr]ecently heard (songs|file)'
	"Couldn't limit access to .* to your account"
	# lyrics/
	"Couldn't get lyrics"
	'The lyrics file beside a song took over'
	# update/ (updates are off in a check; any of these means the updater ran anyway)
	'Update download refused'
	'Update not downloaded'
	'Could not install the update'
	'Downloaded update .* failed its check'
)
HARMLESS=(
	'^Test hook'
)

log=${1:?usage: log-check.sh <latest.log>}
[ -r "$log" ] || { echo "log-check: can't read $log" >&2; exit 2; }

join() { local IFS='|'; printf '%s' "$*"; }
OWN_RE=$(join "${OWN[@]}") HARMLESS_RE=$(join "${HARMLESS[@]}") awk '
	# Names SkyLyrics, leaving out the repository name in folder paths (/home/runner/work/belis-skylyrics/...)
	function named(s) {
		s = tolower(s)
		gsub(/belis-skylyrics/, "", s)
		return s ~ /skylyrics/
	}
	function flush() {
		if (first != "" && level ~ /^(WARN|ERROR|FATAL)$/ && msg !~ ENVIRON["HARMLESS_RE"] \
				&& (named(text) || msg ~ ENVIRON["OWN_RE"])) {
			print substr(first, 1, 300)
			bad++
		}
		first = ""; text = ""; msg = ""; level = ""
	}
	{ sub(/\r$/, "") }
	# A new entry: "[time] [thread/LEVEL]" at the start (also "[time] [thread/LEVEL] [logger/]: " on other loaders)
	match($0, /^\[[^]]*\] \[[^]]*\/(TRACE|DEBUG|INFO|WARN|ERROR|FATAL)\]/) {
		flush()
		head = substr($0, 1, RLENGTH)
		level = head; sub(/\]$/, "", level); sub(/.*\//, "", level)
		first = $0; text = $0
		at = index($0, "]: ")
		msg = at ? substr($0, at + 3) : substr($0, RLENGTH + 1)
		next
	}
	{ text = text "\n" $0 }
	END { flush(); exit bad ? 1 : 0 }
' "$log"
