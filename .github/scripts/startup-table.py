#!/usr/bin/env python3
"""Reads the game log of a .github/checks/startup.txt run and prints what SkyLyrics cost at game start.

Usage: python3 -I .github/scripts/startup-table.py <path to latest.log> [limit_ms]
Anything over limit_ms (default 50) is marked "<-- OVER".
"""
import re
import sys
from datetime import datetime

LIMIT = float(sys.argv[2]) if len(sys.argv) > 2 else 50.0
TIME = re.compile(r"^\[(\d\d:\d\d:\d\d)\]")


def stamp(line):
    m = TIME.match(line)
    return datetime.strptime(m.group(1), "%H:%M:%S") if m else None


def mark(ms):
    return "  <-- OVER %g ms" % LIMIT if ms > LIMIT else ""


def main():
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    with open(sys.argv[1], encoding="utf-8", errors="replace") as f:
        lines = f.read().splitlines()

    steps, frames, first_frames, before_mod = [], {}, [], None
    events = {}
    wanted = [
        ("Loading Minecraft", "Fabric: Loading Minecraft"),
        ("Beli's SkyLyrics", "SkyLyrics: ready line"),
        ("Reloading ResourceManager", "Minecraft: resources start reloading"),
        ("Test hook: resources reloaded", "Minecraft: resources reloaded"),
        ("joined the game", "world: player joined"),
    ]
    for line in lines:
        m = re.search(r"Test hook: startup (frame \d+|game-running-before-the-mod|[a-z-]+) ([0-9.]+)( ms)?\s*$", line)
        if m:
            name, ms = m.group(1), float(m.group(2))
            if name.startswith("frame "):
                first_frames.append((name, ms))
            elif name == "game-running-before-the-mod":
                before_mod = ms
            else:
                steps.append((name, ms))
            continue
        m = re.search(r"FRAMES label=(\S+) frames=(\d+) avg_ms=([0-9.]+) p95_ms=([0-9.]+) max_ms=([0-9.]+)", line)
        if m:
            frames[m.group(1)] = (int(m.group(2)), float(m.group(3)), float(m.group(4)), float(m.group(5)))
            continue
        for needle, label in wanted:
            if needle in line and label not in events and stamp(line):
                if needle == "Beli's SkyLyrics" and " ready" not in line:
                    continue
                events[label] = stamp(line)

    if not steps:
        sys.exit("no 'Test hook: startup <step> <ms>' lines in the log: was this run on the check/startQG54 build?")

    print("SkyLyrics' own start (onInitializeClient, on the render thread)")
    total = 0.0
    for name, ms in steps:
        if name == "total":
            total = ms
            continue
        print("  %-32s %8.1f ms%s" % (name, ms, mark(ms)))
    print("  %-32s %8.1f ms%s" % ("TOTAL SkyLyrics start", total, mark(total)))
    if before_mod is not None:
        print("  (the game had been running %.0f ms when the mod's start began)" % before_mod)

    print("\nLog timestamps (whole seconds, so +-1 s)")
    base = events.get("Fabric: Loading Minecraft")
    for label, t in sorted(events.items(), key=lambda kv: kv[1]):
        off = (t - base).total_seconds() if base else 0
        print("  %s  %-36s +%d s" % (t.strftime("%H:%M:%S"), label, off if off >= 0 else off + 86400))

    print("\nFrame times (ms between the starts of frames)")
    for label, text in (("start", "first 20 s from the mod's start (loading screen included)"),
                        ("world-first", "first 5 s in the world"),
                        ("settled", "after 30 s more, the baseline")):
        if label in frames:
            n, avg, p95, mx = frames[label]
            print("  %-12s n=%-5d mean %7.2f  p95 %7.2f  max %7.2f   %s%s" % (label, n, avg, p95, mx, text, mark(max(avg, p95))))
        else:
            print("  %-12s not measured" % label)
    if "world-first" in frames and "settled" in frames:
        a, b = frames["world-first"], frames["settled"]
        print("  first minus settled: mean %+.2f ms, p95 %+.2f ms" % (a[1] - b[1], a[2] - b[2]))

    if first_frames:
        print("\nThe first frames one by one (the first 10, then any over %g ms)" % LIMIT)
        for name, ms in first_frames:
            print("  %-10s %8d ms%s" % (name, ms, mark(ms)))
    print("\nFrames during the resource reload include Minecraft's own work, not only the mod's: read them against the")
    print("timestamps above. Mean/p95 marked OVER with a settled mean also over the limit mean a slow machine, not the mod.")


main()
