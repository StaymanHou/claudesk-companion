"""M4 WP5: check one dictation's log (phone side, debug dry run). No text is ever in these lines: counts only.

    python3 -I logcheck.py <log-file> [--send | --cancelled <reason>]

Reads `adb logcat -s Companion:*` lines and checks, in order:
  - start: a `companion key=dictate` line, and exactly one dry-run send before `dictation: start
    recognizer=<name>`: the ⌘⇧O chord (`1 items (keys=0 chords=1 …)`). The log should begin at the tap;
  - delivery: each `dictation: segment k keys=N fixups=F [marks=M]` (k = 1, 2, … in order) is followed by its own
    `HID dry-run: text: N keys` with the same N, and every run ends `HID dry-run: text: typed N/N`;
  - after `dictation: idle`, no further text run starts.
M4 WP9, the swipe while dictating (stop, then send):
  - `--send`: a `companion key=dictateSend` line, then `dictation: send armed`; `dictation: send` comes after
    `dictation: idle` and after the last text run's typed result; exactly two dry-run sends follow it, both
    single chords (⌘↵, then ⌘⇧K), then `companion key=send`; no `dictation: send cancelled`;
  - `--cancelled <reason>`: `companion key=dictateSend`, `dictation: send cancelled reason=<reason>`, no
    `dictation: send` line, and no dry-run send after listening began (the ⌘⇧O is the only one). With
    `--cancelled drop` the delivery checks are skipped (the dropped run ends short by design).
Prints one `key=value` summary line (recognizer, segments, fixups, marks, after_stop, idle) and one `FAIL: …` line per
problem. Exit 0 when every check holds, 1 otherwise, 2 on usage.
"""

import re
import sys

CHORD = re.compile(r"HID dry-run: 1 items \(keys=0 chords=1 waits=0 pointers=0\)")
ANY_SEND = re.compile(r"HID dry-run: \d+ items ")
START = re.compile(r"dictation: start recognizer=(\w+)")
SEGMENT = re.compile(r"dictation: segment (\d+) keys=(\d+) fixups=(\d+)(?: marks=(\d+))?")
RUN = re.compile(r"HID dry-run: text: (\d+) keys")
TYPED = re.compile(r"HID dry-run: text: typed (\d+)/(\d+)")
ENDED = re.compile(r"HID dry-run: text: (stopped|dropped|refused|not running) ")


def check(lines, send=None):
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
            segs.append((i, int(m.group(1)), int(m.group(2)), int(m.group(3)), int(m.group(4) or 0)))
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
    for (si, k, keys, _, _), (ri, n) in zip(segs, runs):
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
        f"recognizer={recognizer} segments={len(segs)} fixups={sum(s[3] for s in segs)} marks={sum(s[4] for s in segs)} "
        f"after_stop={after_stop} stop={'yes' if stop is not None else 'no'} idle={'yes' if idle is not None else 'no'}"
    )
    if send == "drop":
        # A dropped leg ends short by design: keep only the start checks, then the cancel's own.
        keep = ("no 'companion key=dictate'", "no 'dictation: start", "between the tap")
        fails = [f for f in fails if f.startswith(keep)]
    if send is not None:
        fails += check_send(lines, send, start, idle, runs)
    return summary, fails


SEND_LINE = "dictation: send"
CANCEL = re.compile(r"dictation: send cancelled reason=(\w+)")


def check_send(lines, send, start, idle, runs):
    """The stop-then-send leg (M4 WP9). `send` is "send" or the expected cancel reason."""
    fails = []
    swipe = next((i for i, l in enumerate(lines) if "companion key=dictateSend" in l and "companion key=dictateSend " not in l), None)
    armed = next((i for i, l in enumerate(lines) if "dictation: send armed" in l), None)
    sent = next((i for i, l in enumerate(lines) if l.rstrip().endswith(SEND_LINE)), None)
    cancels = [(i, CANCEL.search(l).group(1)) for i, l in enumerate(lines) if CANCEL.search(l)]
    if swipe is None:
        fails.append("no 'companion key=dictateSend' line (the swipe while dictating)")
    if armed is None:
        fails.append("no 'dictation: send armed' line")
    sends_after_start = [i for i, l in enumerate(lines) if ANY_SEND.search(l) and start is not None and i > start]
    if send == "send":
        if cancels:
            fails.append(f"the send was cancelled (reason={cancels[0][1]})")
        if sent is None:
            fails.append("no 'dictation: send' line")
            return fails
        if idle is None or sent < idle:
            fails.append("'dictation: send' before 'dictation: idle'")
        typed = [i for i, l in enumerate(lines) if TYPED.search(l)]
        if typed and sent < typed[-1]:
            fails.append("'dictation: send' before the last text run's typed result")
        after = [i for i in sends_after_start if i > sent]
        if len(after) != 2 or not all(CHORD.search(lines[i]) for i in after):
            fails.append(f"after 'dictation: send': {len(after)} dry-run send(s), want exactly two single chords (cmd-return, cmd-shift-K)")
        if [i for i in sends_after_start if i < sent]:
            fails.append("a chord went out between listening and 'dictation: send'")
        if any(ri > sent for ri, _ in runs):
            fails.append("a text run after 'dictation: send'")
        if not any("companion key=send" == l.rstrip()[-len("companion key=send"):] for l in lines[sent:]):
            fails.append("no 'companion key=send' after 'dictation: send'")
    else:
        if sent is not None:
            fails.append("'dictation: send' logged: the send went out despite the cancel")
        if [r for _, r in cancels] != [send]:
            fails.append(f"cancel reasons {[r for _, r in cancels]}, want ['{send}']")
        if sends_after_start:
            fails.append(f"{len(sends_after_start)} dry-run send(s) after listening began, want none (no cmd-return)")
    return fails


def main(argv):
    send = None
    if len(argv) == 3 and argv[2] == "--send":
        send = "send"
    elif len(argv) == 4 and argv[2] == "--cancelled":
        send = argv[3]
    elif len(argv) != 2:
        print(__doc__.strip().splitlines()[2].strip(), file=sys.stderr)
        return 2
    with open(argv[1], encoding="utf-8", errors="replace") as f:
        lines = f.read().splitlines()
    summary, fails = check(lines, send)
    print(summary)
    for x in fails:
        print("FAIL: " + x)
    return 1 if fails else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
