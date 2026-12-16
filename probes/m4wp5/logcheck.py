"""M4 WP5: check one dictation's log (phone side, debug dry run). No text is ever in these lines: counts only.

    python3 -I logcheck.py <log-file>

Reads `adb logcat -s Companion:*` lines and checks, in order:
  - start: a `companion key=dictate` line, and exactly one dry-run send before `dictation: start
    recognizer=<name>`: the ⌘⇧O chord (`1 items (keys=0 chords=1 …)`). The log should begin at the tap;
  - delivery: each `dictation: segment k keys=N fixups=F` (k = 1, 2, … in order) is followed by its own
    `HID dry-run: text: N keys` with the same N, and every run ends `HID dry-run: text: typed N/N`;
  - after `dictation: idle`, no further text run starts.
Prints one `key=value` summary line (recognizer, segments, fixups, after_stop, idle) and one `FAIL: …` line per
problem. Exit 0 when every check holds, 1 otherwise, 2 on usage.
"""

import re
import sys

CHORD = re.compile(r"HID dry-run: 1 items \(keys=0 chords=1 waits=0 pointers=0\)")
ANY_SEND = re.compile(r"HID dry-run: \d+ items ")
START = re.compile(r"dictation: start recognizer=(\w+)")
SEGMENT = re.compile(r"dictation: segment (\d+) keys=(\d+) fixups=(\d+)")
RUN = re.compile(r"HID dry-run: text: (\d+) keys")
TYPED = re.compile(r"HID dry-run: text: typed (\d+)/(\d+)")
ENDED = re.compile(r"HID dry-run: text: (stopped|dropped|refused|not running) ")


def check(lines):
    fails = []
    tap = next((i for i, l in enumerate(lines) if "companion key=dictate" in l and "companion key=dictate " not in l), None)
    start = next((i for i, l in enumerate(lines) if START.search(l)), None)
    recognizer = START.search(lines[start]).group(1) if start is not None else "none"
    if tap is None:
        fails.append("no 'companion key=dictate' line (the Dictate tap)")
    if start is None:
        fails.append("no 'dictation: start recognizer=' line")
    if tap is not None and start is not None:
        # The tap's own line comes after its chord (the controller records a press once it returned), so the
        # window is everything before listening began.
        between = lines[:start]
        chords = [l for l in between if CHORD.search(l)]
        sends = [l for l in between if ANY_SEND.search(l)]
        if len(chords) != 1 or len(sends) != 1:
            fails.append(f"between the tap and the start: {len(chords)} cmd-shift-O chord(s), {len(sends)} send(s); want exactly one chord")
    stop = next((i for i, l in enumerate(lines) if "dictation: stop" in l), None)
    idle = next((i for i, l in enumerate(lines) if "dictation: idle" in l), None)

    segs, runs, typed = [], [], []
    for i, l in enumerate(lines):
        m = SEGMENT.search(l)
        if m:
            segs.append((i, int(m.group(1)), int(m.group(2)), int(m.group(3))))
        m = RUN.search(l)
        if m:
            runs.append((i, int(m.group(1))))
        m = TYPED.search(l)
        if m:
            typed.append((int(m.group(1)), int(m.group(2))))
        if ENDED.search(l):
            fails.append(f"a text run ended short: {l.strip()[-60:]}")
    if not segs:
        fails.append("no 'dictation: segment' line")
    if [s[1] for s in segs] != list(range(1, len(segs) + 1)):
        fails.append(f"segment numbers out of order: {[s[1] for s in segs]}")
    if len(runs) != len(segs):
        fails.append(f"{len(segs)} segment line(s) but {len(runs)} text run(s)")
    for (si, k, keys, _), (ri, n) in zip(segs, runs):
        if ri < si or keys != n:
            fails.append(f"segment {k}: keys={keys}, its run 'text: {n} keys' (line {ri} vs segment line {si})")
    if sorted(typed) != sorted((n, n) for _, n in runs):
        fails.append(f"typed results {typed} don't match the runs {[n for _, n in runs]}")
    if idle is None:
        fails.append("no 'dictation: idle' line")
    elif any(ri > idle for ri, _ in runs):
        fails.append("a text run started after 'dictation: idle'")
    after_stop = sum(1 for s in segs if stop is not None and s[0] > stop)
    summary = (
        f"recognizer={recognizer} segments={len(segs)} fixups={sum(s[3] for s in segs)} "
        f"after_stop={after_stop} stop={'yes' if stop is not None else 'no'} idle={'yes' if idle is not None else 'no'}"
    )
    return summary, fails


def main(argv):
    if len(argv) != 2:
        print(__doc__.strip().splitlines()[2].strip(), file=sys.stderr)
        return 2
    with open(argv[1], encoding="utf-8", errors="replace") as f:
        lines = f.read().splitlines()
    summary, fails = check(lines)
    print(summary)
    for x in fails:
        print("FAIL: " + x)
    return 1 if fails else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
