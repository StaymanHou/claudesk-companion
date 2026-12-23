"""M5 WP8: did the dictated segments arrive, in order, where they were meant to? No text is read or printed.

    python3 -I check-delivery.py <logcat> <requests.jsonl> [--sends N] [--ws ws-1] [--min-segments N] [--lost N]

Compares the app's own log (`dictation: segment K bytes=B fixups=F marks=M`) with what the stand-in was asked
(`deliver_text` records: ws, text_bytes, ok). Every segment must have arrived as one ok deliver_text of the same size, in
order, all for <ws>; exactly N `send_prompt` (default 0), after the last text and for <ws>; no other request type, and no
`HID` input line in the app's log. `--lost N`: the last N segments may have no ok record (a drop or a refusal mid-run).
Prints `segments=… after_stop=… fixups=… marks=… delivered=… sends=…`, then one `FAIL: …` line per problem.
Exit 0 ok, 1 a problem, 2 usage. Segments over 16 KiB (which go in pieces) are out of its scope.
"""
import argparse
import json
import re
import sys

SEG = re.compile(r"dictation: segment (\d+) bytes=(\d+) fixups=(\d+) marks=(\d+)")


def main():
    ap = argparse.ArgumentParser(add_help=False)
    ap.add_argument("log")
    ap.add_argument("requests")
    ap.add_argument("--sends", type=int, default=0)
    ap.add_argument("--ws", default="ws-1")
    ap.add_argument("--min-segments", type=int, default=1)
    ap.add_argument("--lost", type=int, default=0)
    a = ap.parse_args()
    try:
        lines = open(a.log, encoding="utf-8", errors="replace").read().splitlines()
        reqs = [json.loads(x) for x in open(a.requests, encoding="utf-8") if x.strip()]
    except (OSError, ValueError) as e:
        print(f"cannot read: {e.__class__.__name__}", file=sys.stderr)
        return 2
    segs, after_stop, stopped, bad = [], 0, False, []
    for x in lines:
        m = SEG.search(x)
        if m:
            segs.append(tuple(int(v) for v in m.groups()))
            after_stop += stopped
        elif "dictation: stop" in x:
            stopped = True
        elif re.search(r"Companion: HID (dry-run|send|text|input)", x):
            bad.append("the app sent something over HID")
    if [s[0] for s in segs] != list(range(1, len(segs) + 1)):
        bad.append(f"segment numbers {[s[0] for s in segs]}")
    if len(segs) < a.min_segments:
        bad.append(f"{len(segs)} segments, want >= {a.min_segments}")
    reqs = [r for r in reqs if r.get("type") not in ("ping", "pong")]
    texts = [r for r in reqs if r.get("type") == "deliver_text" and r.get("ok")]
    sends = [r for r in reqs if r.get("type") == "send_prompt"]
    want, got = [s[1] for s in segs], [r.get("text_bytes") for r in texts]
    if got != want[: len(got)] or len(want) - len(got) not in range(a.lost + 1):
        bad.append(f"delivered bytes {got}, the app's segments {want}")
    if any(r.get("ws") != a.ws for r in texts + sends):
        bad.append(f"a request for another workspace than {a.ws}: {sorted({str(r.get('ws')) for r in texts + sends})}")
    if len(sends) != a.sends:
        bad.append(f"{len(sends)} send_prompt, want {a.sends}")
    if sends and texts and reqs.index(sends[0]) < reqs.index(texts[-1]):
        bad.append("send_prompt before the last text")
    other = sorted({str(r.get("type")) for r in reqs} - {"deliver_text", "send_prompt"})
    if other:
        bad.append(f"other requests: {other}")
    print(f"segments={len(segs)} after_stop={after_stop} fixups={sum(s[2] for s in segs)} marks={sum(s[3] for s in segs)} "
          f"delivered={len(texts)} sends={len(sends)}")
    for b in dict.fromkeys(bad):
        print(f"FAIL: {b}")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
