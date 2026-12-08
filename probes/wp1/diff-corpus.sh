#!/usr/bin/env bash
# WP1.4 text-fidelity diff (pure, read-only): compares what the phone typed
# against probes/wp1/corpus.txt, one verdict per character class.
#
#   probes/wp1/diff-corpus.sh probes/wp1/corpus.txt tmp/wp1-textedit.txt
#
# Lines are matched by position, and each corpus line belongs to a class (see
# CLASSES below). For each class it prints PASS/FAIL, then for every differing
# line the expected and typed text, plus the exact characters that differ
# (as code points, so invisible differences show).
# Differences that match a known macOS/Android text substitution (smart quotes,
# smart dashes, auto-capitalisation, period-on-double-space) are tagged
# "substitution?" so they aren't mistaken for HID loss.
#
# Exit codes: 0 diff ran (whatever the result), 2 usage / unreadable file.
set -euo pipefail

if [[ $# -ne 2 || ! -r "$1" || ! -r "$2" ]]; then
  echo "usage: $0 <corpus.txt> <typed.txt>" >&2
  exit 2
fi

python3 -I - "$1" "$2" <<'PY'
import sys, difflib, unicodedata

# Class of each corpus line, by 0-based line index.
CLASSES = ["letters", "digits", "symbols-1", "symbols-2",
           "multi-line", "multi-line", "multi-line", "non-ascii"]

SUBST = {("'", "’"), ("'", "‘"), ('"', "“"), ('"', "”"),
         ("-", "–"), ("-", "—")}

def read(p):
    with open(p, encoding="utf-8", errors="replace") as f:
        lines = f.read().replace("\r\n", "\n").split("\n")
    while lines and lines[-1] == "":
        lines.pop()
    return lines

exp, got = read(sys.argv[1]), read(sys.argv[2])
if len(exp) != len(CLASSES):
    print(f"corpus has {len(exp)} lines but CLASSES lists {len(CLASSES)}; update diff-corpus.sh", file=sys.stderr)
    sys.exit(2)

def cp(s):
    return " ".join(f"U+{ord(c):04X}({unicodedata.name(c, '?').lower()})" for c in s) or "(nothing)"

def substitution_like(a, b):
    if a.lower() == b.lower() and a != b:
        return True                      # auto-capitalisation
    if a.replace("  ", ". ") == b:
        return True                      # period on double space
    pairs = [(x, y) for op, i1, i2, j1, j2 in difflib.SequenceMatcher(None, a, b).get_opcodes()
             if op == "replace" for x, y in zip(a[i1:i2], b[j1:j2])]
    return bool(pairs) and all(p in SUBST for p in pairs)

verdict, details = {}, []
for i, cls in enumerate(CLASSES):
    e = exp[i]
    g = got[i] if i < len(got) else None
    ok = (g == e)
    verdict.setdefault(cls, True)
    verdict[cls] &= ok
    if not ok:
        if g is None:
            details.append(f"[{cls}] line {i+1}: MISSING (typed file has only {len(got)} lines)")
            continue
        tag = "  substitution?" if substitution_like(e, g) else ""
        details.append(f"[{cls}] line {i+1}:{tag}\n  expected: {e!r}\n  typed:    {g!r}")
        for op, i1, i2, j1, j2 in difflib.SequenceMatcher(None, e, g).get_opcodes():
            if op != "equal":
                details.append(f"    {op}: expected {cp(e[i1:i2])}  →  typed {cp(g[j1:j2])}")

extra = got[len(CLASSES):]
print(f"{'class':<12} result")
for cls, ok in verdict.items():
    print(f"{cls:<12} {'PASS' if ok else 'FAIL'}")
if extra:
    print(f"{'extra-lines':<12} FAIL ({len(extra)} unexpected trailing line(s))")
print(f"overall      {'PASS' if all(verdict.values()) and not extra else 'FAIL'}")
if details:
    print("\n" + "\n".join(details))
PY
