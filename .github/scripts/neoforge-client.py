#!/usr/bin/env python3
"""Installs and starts a real NeoForge client, as a player's launcher does (game-check.sh with LOADER=neoforge).

NeoForge comes from its official installer (--install-client); Mojang's libraries and assets, which a launcher
downloads, are fetched here. Then the two version files are put together the way the official launcher reads them.

  neoforge-client.py install <folder> <minecraft> <neoforge>
  neoforge-client.py run <folder> <minecraft> <neoforge> <game folder> <java argument>... -- <game argument>...

JAVA is the java to use (default: java on the PATH).
"""

import concurrent.futures
import hashlib
import json
import os
import subprocess
import sys
import time
import urllib.request
from pathlib import Path

MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
INSTALLER = "https://maven.neoforged.net/releases/net/neoforged/neoforge/{v}/neoforge-{v}-installer.jar"
RESOURCES = "https://resources.download.minecraft.net/"
JAVA = os.environ.get("JAVA") or "java"


def fetch(url):
    for attempt in range(5):
        try:
            request = urllib.request.Request(url, headers={"User-Agent": "skylyrics-game-check"})
            with urllib.request.urlopen(request, timeout=60) as answer:
                return answer.read()
        except OSError:
            if attempt == 4:
                raise
            time.sleep(2 ** attempt)


def download(url, path, sha1=None):
    """Saves url to path unless the right file is there already."""
    if path.is_file() and (sha1 is None or hashlib.sha1(path.read_bytes()).hexdigest() == sha1):
        return
    data = fetch(url)
    if sha1 is not None and hashlib.sha1(data).hexdigest() != sha1:
        sys.exit(f"{url} does not have the expected checksum")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)


def allowed(rules):
    """The launcher's rules, for 64-bit Linux and none of its optional features (the last rule that fits wins)."""
    if not rules:
        return True
    verdict = False
    for rule in rules:
        os_rule = rule.get("os", {})
        if "features" in rule or os_rule.get("name", "linux") != "linux" or os_rule.get("arch", "x86_64") != "x86_64":
            continue
        verdict = rule["action"] == "allow"
    return verdict


def versions(folder, minecraft, neoforge):
    def read(name):
        return json.loads((folder / "versions" / name / f"{name}.json").read_text())

    return read(minecraft), read(f"neoforge-{neoforge}")


def install(folder, minecraft, neoforge):
    folder.mkdir(parents=True, exist_ok=True)
    manifest = json.loads(fetch(MANIFEST))
    entry = next(v for v in manifest["versions"] if v["id"] == minecraft)
    base_file = folder / "versions" / minecraft / f"{minecraft}.json"
    download(entry["url"], base_file, entry["sha1"])
    base = json.loads(base_file.read_text())
    download(base["downloads"]["client"]["url"], base_file.with_suffix(".jar"), base["downloads"]["client"]["sha1"])

    installer = folder / f"neoforge-{neoforge}-installer.jar"
    download(INSTALLER.format(v=neoforge), installer)
    # The installer refuses a folder no launcher has used
    profiles = folder / "launcher_profiles.json"
    if not profiles.exists():
        profiles.write_text('{"profiles":{}}')
    subprocess.run([JAVA, "-jar", installer.name, "--install-client", str(folder)], cwd=folder, check=True)

    base, loader = versions(folder, minecraft, neoforge)
    wanted = []
    for library in base["libraries"] + loader["libraries"]:
        artifact = library.get("downloads", {}).get("artifact")
        if artifact and artifact.get("url") and allowed(library.get("rules")):
            wanted.append((artifact["url"], folder / "libraries" / artifact["path"], artifact["sha1"]))
    index_file = folder / "assets" / "indexes" / f"{base['assetIndex']['id']}.json"
    download(base["assetIndex"]["url"], index_file, base["assetIndex"]["sha1"])
    for asset in json.loads(index_file.read_text())["objects"].values():
        digest = asset["hash"]
        wanted.append((RESOURCES + digest[:2] + "/" + digest, folder / "assets" / "objects" / digest[:2] / digest, digest))
    with concurrent.futures.ThreadPoolExecutor(16) as pool:
        list(pool.map(lambda w: download(*w), wanted))
    print(f"NeoForge {neoforge} for Minecraft {minecraft} installed in {folder} ({len(wanted)} libraries and assets)")


def command(folder, minecraft, neoforge, game, java_args, game_args):
    base, loader = versions(folder, minecraft, neoforge)
    # A library of the loader's replaces Minecraft's library of the same name (without the version)
    libraries = {}
    for library in base["libraries"] + loader["libraries"]:
        artifact = library.get("downloads", {}).get("artifact")
        if artifact and allowed(library.get("rules")):
            parts = library["name"].split(":")
            libraries[(parts[0], parts[1], *parts[3:])] = folder / "libraries" / artifact["path"]
    classpath = [str(p) for p in libraries.values()] + [str(folder / "versions" / minecraft / f"{minecraft}.jar")]
    missing = [p for p in classpath if not Path(p).is_file()]
    if missing:
        sys.exit("not downloaded: " + ", ".join(missing))
    natives = folder / "natives"
    natives.mkdir(exist_ok=True)
    values = {
        "classpath": os.pathsep.join(classpath),
        "classpath_separator": os.pathsep,
        "library_directory": str(folder / "libraries"),
        "natives_directory": str(natives),
        "launcher_name": "skylyrics-game-check",
        "launcher_version": "1",
        "version_name": loader["id"],
        "version_type": "release",
        "game_directory": str(game),
        "assets_root": str(folder / "assets"),
        "assets_index_name": base["assetIndex"]["id"],
        "auth_player_name": "SkyTester",
        "auth_uuid": "00000000000000000000000000000000",
        "auth_access_token": "0",
        "clientid": "0",
        "auth_xuid": "0",
        "user_type": "legacy",
    }

    def filled(kind):
        out = []
        for version in (base, loader):
            for argument in version["arguments"].get(kind, []):
                if isinstance(argument, dict):
                    if not allowed(argument.get("rules")):
                        continue
                    argument = argument["value"]
                for text in [argument] if isinstance(argument, str) else argument:
                    for name, value in values.items():
                        text = text.replace("${" + name + "}", value)
                    out.append(text)
        return out

    return [JAVA, "-Xmx2G", *java_args, *filled("jvm"), loader["mainClass"], *filled("game"), *game_args]


def main():
    action, folder, minecraft, neoforge = sys.argv[1:5]
    folder = Path(folder).resolve()
    if action == "install":
        install(folder, minecraft, neoforge)
        return
    game = Path(sys.argv[5]).resolve()
    split = sys.argv.index("--", 6)
    line = command(folder, minecraft, neoforge, game, sys.argv[6:split], sys.argv[split + 1:])
    if action == "print":
        print("\n".join(line))
        return
    os.chdir(game)
    sys.stdout.flush()
    os.execvp(line[0], line)


if __name__ == "__main__":
    main()
