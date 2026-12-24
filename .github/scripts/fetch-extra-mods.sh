#!/usr/bin/env bash
# Downloads popular Fabric or NeoForge mods from Modrinth for a test game (screenshots.yml's extra_mods input).
# Usage: fetch-extra-mods.sh "<slug,slug,...>" <game version> <folder>
# LOADER=neoforge picks NeoForge builds, else Fabric ones.
# Per slug: the newest build for that game version, its primary file and its required dependencies (one level; on Fabric
# and Quilt without fabric-api, sodium, iris and modmenu, which the test game has). A slug with no build is logged and skipped. What was fetched goes to the
# job summary.
set -u
SLUGS=$1 VER=$2 DEST=$3
SUMMARY=${GITHUB_STEP_SUMMARY:-/dev/null}
mkdir -p "$DEST"
export DEST VER SUMMARY
python3 -I - "$SLUGS" <<'PY'
import json, os, sys, urllib.parse, urllib.request

dest, ver, summary = os.environ["DEST"], os.environ["VER"], os.environ["SUMMARY"]
done = set()
neoforge = os.environ.get("LOADER") == "neoforge"
loader, loader_name = ("neoforge", "NeoForge") if neoforge else ("fabric", "Fabric")
lines = []

def get(url):
    req = urllib.request.Request(url, headers={"User-Agent": "skylyrics-ci"})
    with urllib.request.urlopen(req, timeout=60) as r:
        return json.load(r)

def newest(project):
    q = urllib.parse.urlencode({"loaders": json.dumps([loader]), "game_versions": json.dumps([ver])})
    versions = get("https://api.modrinth.com/v2/project/%s/version?%s" % (urllib.parse.quote(project), q))
    return versions[0] if versions else None

def fetch(project, why):
    if project in done:
        return None
    done.add(project)
    try:
        v = newest(project)
    except Exception as e:
        print("extra mod %s: lookup failed (%s), skipped" % (project, e))
        lines.append("- `%s`: lookup failed, skipped" % project)
        return None
    if v is None:
        print("extra mod %s: no %s build for %s, skipped" % (project, loader_name, ver))
        lines.append("- `%s`: no %s build for %s, skipped" % (project, loader_name, ver))
        return None
    files = [f for f in v["files"] if f.get("primary")] or v["files"][:1]
    name = os.path.basename(files[0]["filename"])
    urllib.request.urlretrieve(files[0]["url"], os.path.join(dest, name))
    print("extra mod %s: %s (%s)%s" % (project, name, v["version_number"], why))
    lines.append("- `%s` %s: `%s`%s" % (project, v["version_number"], name, why))
    return v

for slug in [s.strip() for s in sys.argv[1].split(",") if s.strip()]:
    # The Fabric test game already plays these (a second copy, of another version, stops the game at start). The NeoForge
    # one plays only what is fetched here
    if not neoforge:
        done.update(("fabric-api", "sodium", "iris", "modmenu"))
    v = fetch(slug, "")
    if v is None:
        continue
    for dep in v.get("dependencies", []):
        if dep.get("dependency_type") == "required" and dep.get("project_id"):
            try:
                pid = get("https://api.modrinth.com/v2/project/%s" % dep["project_id"])["slug"]
            except Exception:
                continue
            fetch(pid, " (needed by %s)" % slug)

with open(summary, "a") as f:
    f.write("\n### Extra mods in this game\n" + ("\n".join(lines) or "none") + "\n")
PY
