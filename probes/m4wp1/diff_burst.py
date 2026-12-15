"""M4 WP1 (pure, read-only): exact character diff of a typed burst against its corpus.

  python3 -I probes/m4wp1/diff_burst.py <corpus.txt> <typed.txt>

Prints `PASS chars=N` when the typed text equals the corpus (a trailing newline and CR/LF line ends are
normalised), else `FAIL chars=N dropped=D doubled=X inserted=I replaced=R substitutions=S` and one line per
difference: its kind, the corpus position as line:col, and the code points involved (so invisible
differences show). A replacement matching a known macOS text substitution (smart quotes or dashes) counts
as `substitution`, not HID loss. A dropped character equal to a neighbour is still `dropped`; an extra
copy of an adjacent character is `doubled`, any other extra character `inserted`.
Exit codes: 0 PASS, 1 FAIL, 2 usage.
"""
import difflib
import sys

SUBST = {("'", "’"), ("'", "‘"), ('"', "“"), ('"', "”"), ("--", "—"), ("-", "–")}


def norm(t):
    return t.replace("\r\n", "\n").replace("\r", "\n").rstrip("\n")


def pos(text, i):
    line = text.count("\n", 0, i) + 1
    col = i - (text.rfind("\n", 0, i) + 1) + 1
    return f"{line}:{col}"


def cps(s):
    return " ".join(f"U+{ord(c):04X}" for c in s) or "-"


def diff(exp, got):
    exp, got = norm(exp), norm(got)
    counts = {"dropped": 0, "doubled": 0, "inserted": 0, "replaced": 0, "substitutions": 0}
    out = []
    sm = difflib.SequenceMatcher(None, exp, got, autojunk=False)
    for op, i1, i2, j1, j2 in sm.get_opcodes():
        if op == "equal":
            continue
        a, b = exp[i1:i2], got[j1:j2]
        if op == "delete":
            kind = "dropped"
            counts[kind] += len(a)
        elif op == "insert":
            # The aligner may put an extra copy on either side of its twin, so look both ways.
            prev = got[j1 - 1] if j1 > 0 else ""
            nxt = got[j2] if j2 < len(got) else ""
            kind = "doubled" if len(set(b)) == 1 and b[0] in (prev, nxt) else "inserted"
            counts[kind] += len(b)
        else:
            kind = "substitution" if (a, b) in SUBST else "replaced"
            counts["substitutions" if kind == "substitution" else "replaced"] += max(len(a), len(b))
        out.append(f"  {kind} at {pos(exp, i1)}: expected {cps(a)} typed {cps(b)}")
    return exp == got, len(exp), counts, out


def main(argv):
    if len(argv) != 3:
        print(__doc__.strip().split("\n")[2], file=sys.stderr)
        return 2
    try:
        exp = open(argv[1], encoding="utf-8").read()
        got = open(argv[2], encoding="utf-8").read()
    except OSError as e:
        print(f"unreadable: {e}", file=sys.stderr)
        return 2
    same, n, counts, lines = diff(exp, got)
    if same:
        print(f"PASS chars={n}")
        return 0
    print(f"FAIL chars={n} " + " ".join(f"{k}={v}" for k, v in counts.items()))
    print("\n".join(lines))
    return 1


if __name__ == "__main__":
    sys.exit(main(sys.argv))
