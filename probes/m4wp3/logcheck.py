"""Logcat matching for probes/m4wp3/drive-companion.sh (self-test: test-drive-companion.sh).

The driver reads the log from a clock mark taken just before one tap, so the window holds one press.

    python3 -I logcheck.py <logcat.txt> press <usage> <chord|key>
        The log holds the line "companion key=<usage>" (exactly, at the end of a line: not "refused" or
        "not-sent"), and exactly one "HID dry-run:" line, one item of that kind:
          chord → "HID dry-run: 1 items (keys=0 chords=1 waits=0 pointers=0)"
          key   → "HID dry-run: 1 items (keys=1 chords=0 waits=0 pointers=0)"
          chord2 → exactly two lines, each one chord (swipe-to-send: ⌘↵, then ⌘⇧K for the Docs tab)
        (HidHub logs the dry-run line before the controller logs the press.) Exit 0 yes; 1 the press is
        logged but the dry-run lines are wrong; 3 the press isn't logged (yet).
    python3 -I logcheck.py <logcat.txt> quiet
        No "HID dry-run:" line at all. Exit 0 yes, 1 no.

Exit 2 for bad usage.
"""
import re, sys

WANT = {
    "chord": "HID dry-run: 1 items (keys=0 chords=1 waits=0 pointers=0)",
    "key": "HID dry-run: 1 items (keys=1 chords=0 waits=0 pointers=0)",
}
COUNT = {"chord": 1, "key": 1, "chord2": 2}
KIND = {"chord2": "chord"}
a = sys.argv[1:]
ok_usage = len(a) >= 2 and ((a[1] == "press" and len(a) == 4 and a[3] in COUNT) or (a[1] == "quiet" and len(a) == 2))
if not ok_usage:
    print(__doc__, file=sys.stderr)
    sys.exit(2)
lines = open(a[0], encoding="utf-8", errors="replace").read().splitlines()
dry = [l for l in lines if "HID dry-run:" in l]
if a[1] == "quiet":
    sys.exit(1 if dry else 0)
pat = re.compile(r"companion key=" + re.escape(a[2]) + r"\s*$")
if not any(pat.search(l) for l in lines):
    sys.exit(3)
want = WANT[KIND.get(a[3], a[3])]
if len(dry) == COUNT[a[3]] and all(l.rstrip().endswith(want) for l in dry):
    sys.exit(0)
print(f"companion key={a[2]}: dry-run lines {dry!r}, want exactly {COUNT[a[3]]} x {want!r}", file=sys.stderr)
sys.exit(1)
