#!/usr/bin/env python3
"""M5 WP1: character error rate of the recognizer's transcripts of our own zh TTS fixture.

    python3 -I probes/m5wp1/score-cer.py <prompts.txt> <result.log>

<result.log> holds `PROBE dictate … idx=N … text=…` lines (probes/m4wp2/run-probe.sh). Both sides are
normalised before comparing: punctuation (Unicode P*) and whitespace/underscores (the probe log's space
stand-in) are dropped and Latin letters are lower-cased, so the score is about the characters heard.
CER = Levenshtein distance / reference length. A prompt with no result line scores 1.0 (missing).
`lines=` counts result lines, `heard=` the ones with a non-empty transcript.
Prints one line per prompt and a mean line; exit 0, or 2 on bad input.
"""
import sys
import unicodedata


def norm(s):
    return "".join(c.lower() for c in s if not unicodedata.category(c).startswith("P") and not c.isspace() and c != "_")


def lev(a, b):
    prev = list(range(len(b) + 1))
    for i, ca in enumerate(a, 1):
        cur = [i]
        for j, cb in enumerate(b, 1):
            cur.append(min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + (ca != cb)))
        prev = cur
    return prev[-1]


def cer(ref, hyp):
    r, h = norm(ref), norm(hyp)
    if not r:
        return 0.0 if not h else 1.0
    return lev(r, h) / len(r)


def main():
    if len(sys.argv) != 3:
        print("usage: score-cer.py <prompts.txt> <result.log>", file=sys.stderr)
        return 2
    try:
        prompts = [l.strip() for l in open(sys.argv[1], encoding="utf-8") if l.strip()]
        lines = open(sys.argv[2], encoding="utf-8").read().splitlines()
    except OSError as e:
        print(f"score-cer: {e.__class__.__name__}", file=sys.stderr)
        return 2
    hyps = {}
    for line in lines:
        if not line.startswith("PROBE dictate") or " idx=" not in line or " text=" not in line:
            continue
        head, text = line.split(" text=", 1)
        f = dict(kv.split("=", 1) for kv in head.split()[2:] if "=" in kv)
        hyps[int(f["idx"])] = text
    scores = []
    for i, ref in enumerate(prompts, 1):
        if i in hyps:
            c = cer(ref, hyps[i])
            print(f"idx={i} ref_chars={len(norm(ref))} cer={c:.3f}")
        else:
            c = 1.0
            print(f"idx={i} ref_chars={len(norm(ref))} cer=1.000 missing")
        scores.append(c)
    # heard = prompts with a non-empty transcript (a refused prompt has a result line but no text).
    heard = sum(1 for t in hyps.values() if norm(t))
    print(f"mean_cer={sum(scores) / len(scores):.3f} prompts={len(scores)} lines={len(hyps)} heard={heard}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
