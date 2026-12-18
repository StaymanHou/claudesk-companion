"""M4 WP9: punctuation in the recognizer's output, scored against the reference prompts.

    python3 -I score-punct.py <prompts-file> <results.log>...

Each results log is `run-probe.sh dictate` output: one `PROBE dictate network=<label> … idx=N … text=<words>`
line per prompt, words joined by `_` (ProbeLog's encoding). Prompt N is line N of <prompts-file> (blank lines
skipped, as make-audio.sh does; `[[slnc …]]` commands removed).

For each log it prints one row:
  label  prompts  wer=<WER % with punctuation and case stripped>
  .=<matched>/<reference>/<heard>  ,=…  ?=…
A mark is matched when the same mark follows the same aligned word in the reference and in the output
(difflib alignment on lowercased, punctuation-free words). Exit 0, or 2 on usage / unreadable input.
"""

import difflib
import re
import sys

MARKS = ".,?"
LINE = re.compile(r"PROBE dictate network=(\S+) .*?\bidx=(\d+)\b.*?\btext=(.*)$")


def prompts(path):
    out = []
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = re.sub(r"\[\[[^\]]*\]\]", " ", line).strip()
            if line:
                out.append(" ".join(line.split()))
    return out


def tokens(text):
    """[(word, mark)] where mark is the punctuation right after the word ('' if none)."""
    out = []
    for raw in text.split():
        mark = raw[-1] if raw[-1] in MARKS else ""
        word = re.sub(r"[^\w']", "", raw).lower()
        if word:
            out.append((word, mark))
        elif mark and out:
            out[-1] = (out[-1][0], mark)
    return out


def edits(a, b):
    prev = list(range(len(b) + 1))
    for i, x in enumerate(a, 1):
        cur = [i]
        for j, y in enumerate(b, 1):
            cur.append(min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + (x != y)))
        prev = cur
    return prev[-1]


def score(ref_text, hyp_text):
    ref, hyp = tokens(ref_text), tokens(hyp_text)
    rw, hw = [w for w, _ in ref], [w for w, _ in hyp]
    counts = {m: [0, 0, 0] for m in MARKS}  # matched, reference, heard
    for _, m in ref:
        if m:
            counts[m][1] += 1
    for _, m in hyp:
        if m:
            counts[m][2] += 1
    for blk in difflib.SequenceMatcher(a=rw, b=hw, autojunk=False).get_matching_blocks():
        for k in range(blk.size):
            rm, hm = ref[blk.a + k][1], hyp[blk.b + k][1]
            if rm and rm == hm:
                counts[rm][0] += 1
    return edits(rw, hw), len(rw), counts


def main(argv):
    if len(argv) < 3:
        print(__doc__.strip().splitlines()[2].strip(), file=sys.stderr)
        return 2
    try:
        refs = prompts(argv[1])
    except OSError as e:
        print(f"cannot read prompts: {e}", file=sys.stderr)
        return 2
    for path in argv[2:]:
        try:
            lines = open(path, encoding="utf-8", errors="replace").read().splitlines()
        except OSError as e:
            print(f"cannot read {path}: {e}", file=sys.stderr)
            return 2
        label, n, err, words = "?", 0, 0, 0
        total = {m: [0, 0, 0] for m in MARKS}
        for line in lines:
            m = LINE.search(line)
            if not m:
                continue
            label, idx, text = m.group(1), int(m.group(2)), m.group(3).replace("_", " ")
            if not 1 <= idx <= len(refs):
                continue
            e, w, c = score(refs[idx - 1], text)
            n, err, words = n + 1, err + e, words + w
            for k in MARKS:
                total[k] = [a + b for a, b in zip(total[k], c[k])]
        wer = 100.0 * err / words if words else 0.0
        marks = "  ".join(f"{k}={total[k][0]}/{total[k][1]}/{total[k][2]}" for k in MARKS)
        print(f"{label}  prompts={n}  wer={wer:.1f}%  {marks}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
