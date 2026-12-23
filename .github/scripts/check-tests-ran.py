"""Checks by name that tests which skip themselves off their system (no PowerShell, no osascript...) really ran here.

    check-tests-ran.py <TestClass> <testName>...

Reads every version's JUnit report of the class in this job (versions/*/build/test-results/test). Classes marked
@SameOnEveryVersion run on three versions only and are skipped whole on the others, so a report may be missing or have
every test skipped; but at least one version in the job must have run each named test (the build gives every CI shard
one full-test version), and a report that ran the class must have run them all. Counting skips broke each time a test
with a POSIX stand-in helper (skipped on Windows) was added, hence the names.
"""
import glob
import sys
import xml.etree.ElementTree as ET

cls, must = sys.argv[1], sys.argv[2:]
reports = sorted(glob.glob(f"versions/*/build/test-results/test/TEST-dev.beli.skylyrics.media.{cls}.xml"))
ran, bad = [], False
for report in reports:
    root = ET.parse(report).getroot()
    print(report, {k: root.get(k) for k in ("tests", "skipped", "failures", "errors")})
    cases = {c.get("name").split("(")[0]: c for c in root.iter("testcase")}  # reports say "name()"
    broken = [n for n, c in cases.items() if c.find("failure") is not None or c.find("error") is not None]
    if broken:
        print("  failed:", broken)
        bad = True
    if all(c.find("skipped") is not None for c in cases.values()):
        print("  skipped whole on this version (@SameOnEveryVersion)")
        continue
    missing = [n for n in must if n not in cases or cases[n].find("skipped") is not None]
    if missing:
        print("  not run:", missing)
        bad = True
    else:
        ran.append(report)
if not ran:
    print(f"no version in this job ran {cls}'s {must}")
    bad = True
sys.exit(1 if bad else 0)
