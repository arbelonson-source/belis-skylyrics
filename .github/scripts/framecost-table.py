#!/usr/bin/env python3
"""Reads the FRAMES lines of a framecost.txt check and prints a markdown table.

Usage: framecost-table.py <latest.log | game.log | artifact folder> [more files]

A line looks like (DevTestHook's `frames`):
  [12:00:01] [Render thread/INFO] (SkyLyrics) Test hook: FRAMES label=world-r1 frames=1200 avg_ms=8.31 p95_ms=11.02 max_ms=40.12
Labels are <state>-r<run>: off, world, arc, lines, off2. The cost is the mean frame time against the lyrics-off mean of the
same run (the average of its off and off2 windows, which also shows the drift), in ms and in percent.
"""
import os
import re
import sys

LINE = re.compile(r"FRAMES label=(\S+) frames=(\d+) avg_ms=([\d.]+) p95_ms=([\d.]+) max_ms=([\d.]+)")
ORDER = ["off", "world", "arc", "lines", "off2"]
NAMES = {"off": "lyrics off", "world": "World", "arc": "Arc", "lines": "Lines", "off2": "lyrics off (again)"}


def read(paths):
    rows = {}
    for path in paths:
        if os.path.isdir(path):
            path = os.path.join(path, "latest.log") if os.path.exists(os.path.join(path, "latest.log")) else os.path.join(path, "game.log")
        with open(path, encoding="utf-8", errors="replace") as f:
            for text in f:
                m = LINE.search(text)
                if not m:
                    continue
                state, _, run = m.group(1).rpartition("-r")
                if state in ORDER and run.isdigit():
                    # a label that is in both latest.log and game.log is the same measurement: the last one wins
                    rows[(int(run), state)] = (int(m.group(2)), float(m.group(3)), float(m.group(4)), float(m.group(5)))
    return rows


def table(rows):
    out = ["| state | run | frames | mean ms | p95 ms | max ms | cost vs off (ms) | cost vs off (%) |",
           "|---|---|---|---|---|---|---|---|"]
    for run in sorted({r for r, _ in rows}):
        base = [rows[(run, s)][1] for s in ("off", "off2") if (run, s) in rows]
        mean_off = sum(base) / len(base) if base else None
        for state in ORDER:
            if (run, state) not in rows:
                continue
            n, avg, p95, mx = rows[(run, state)]
            if mean_off is None or state in ("off", "off2"):
                cost = "-"
                pct = "-"
            else:
                cost = "%+.2f" % (avg - mean_off)
                pct = "%+.1f%%" % ((avg - mean_off) / mean_off * 100) if mean_off else "-"
            out.append("| %s | %d | %d | %.2f | %.2f | %.2f | %s | %s |" % (NAMES[state], run, n, avg, p95, mx, cost, pct))
        if len(base) == 2:
            out.append("| (drift: off to off again) | %d | | %+.2f | | | | %+.1f%% |" % (
                run, rows[(run, "off2")][1] - rows[(run, "off")][1],
                (rows[(run, "off2")][1] - rows[(run, "off")][1]) / rows[(run, "off")][1] * 100))
    return "\n".join(out)


def main(argv):
    if len(argv) < 2:
        print(__doc__)
        return 2
    rows = read(argv[1:])
    if not rows:
        print("No FRAMES label=<state>-r<run> lines found.", file=sys.stderr)
        return 1
    print(table(rows))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
