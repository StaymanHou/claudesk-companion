"""M4 WP1 (pure, read-only): exact character diff of a typed burst against its corpus.

  python3 -I probes/m4wp1/diff_burst.py <corpus.txt> <typed.txt>

Prints `PASS chars=N` when the typed text equals the corpus (a trailing newline and CR/LF line ends are
normalised), else `FAIL chars=N dropped=D doubled=X inserted=I replaced=R substitutions=S` and one line per
difference: its kind, the corpus position as line:col, and the code points involved (so invisible
differences show). A replacement matching a known macOS text substitution (smart quotes or dashes) counts
as `substitution`, not HID loss. A dropped character equal to a neighbour is still `dropped`; an extra
copy of an adjacent character is `doubled`, any other extra character `inserted`.
Exit codes: 0 PASS, 1 FAIL, 2 usage.

TextEdit also auto-corrects whole words even with Substitutions off ("Correct Spelling Automatically" and
line-start capitalisation; the 2026-12-15 sitting saw logcat → logical, keystore → keystone, the → The). So when
every line has the same number of words and each differing pair is two plain words (letters and apostrophes),
the result is `PASS-AUTOCORRECT chars=N words=W` (exit 0) with each pair listed: no key was lost or doubled over
HID, TextEdit rewrote words. Any other difference is still FAIL.
"""
import re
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


WORD = re.compile(r"[A-Za-z']+")


def hid_shaped(x, y):
    """y is x with one key lost or one key repeated: what an HID drop looks like (keys are never swapped)."""
    if len(y) == len(x) - 1:
        return any(x[:i] + x[i + 1 :] == y for i in range(len(x)))
    if len(y) == len(x) + 1:
        return any(y[:i] + y[i + 1 :] == x and y[i] in (y[i - 1 : i] + y[i + 1 : i + 2]) for i in range(len(y)))
    return False


def autocorrect_only(exp, got):
    """The word pairs TextEdit rewrote, or None if any difference isn't a whole-word swap."""
    el, gl = norm(exp).split("\n"), norm(got).split("\n")
    if len(el) != len(gl):
        return None
    pairs = []
    for n, (a, b) in enumerate(zip(el, gl), 1):
        wa, wb = a.split(" "), b.split(" ")
        if len(wa) != len(wb):
            return None
        for x, y in zip(wa, wb):
            if x == y:
                continue
            # Strip shared leading/trailing punctuation, then both cores must be plain words.
            core = lambda t: t.strip(".,;:!?\"()")
            if x[: len(x) - len(x.lstrip(".,;:!?\"()"))] != y[: len(y) - len(y.lstrip(".,;:!?\"()"))]:
                return None
            if not (WORD.fullmatch(core(x)) and WORD.fullmatch(core(y))):
                return None
            if hid_shaped(core(x), core(y)):
                return None  # a lost or repeated key inside a word is HID loss, not auto-correct
            pairs.append(f"  autocorrect line {n}: {core(x)!r} -> {core(y)!r}")
    return pairs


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
    ac = autocorrect_only(exp, got)
    if ac:
        print(f"PASS-AUTOCORRECT chars={n} words={len(ac)}")
        print("\n".join(ac))
        return 0
    print(f"FAIL chars={n} " + " ".join(f"{k}={v}" for k, v in counts.items()))
    print("\n".join(lines))
    return 1


if __name__ == "__main__":
    sys.exit(main(sys.argv))
