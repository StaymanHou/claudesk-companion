#!/usr/bin/env bash
# Finds checks that can never fail: `[[ … ]]; check "message $(cmd)" $?`. Bash runs the $(…) in the message first, and
# that resets $?, so the check gets the substitution's status (0) instead of the test's. Nineteen checks in the M5 link
# drivers passed whatever happened until 2026-12-23 (M5 WP7 verify-self). Save the status first:
#   [[ … ]]; st=$?; check "message $(cmd)" $st
#
#   scripts/check-lost-status.sh [root]     # root defaults to this repo; scans scripts/ and probes/ (*.sh)
#
# Prints one `path:line` per hit. Exit: 0 none, 1 found, 2 usage. $((…)) is arithmetic and doesn't reset $?.
set -uo pipefail
root="${1:-$(cd "$(dirname "$0")/.." && pwd)}"
[[ -d "$root/scripts" ]] || { echo "no scripts/ under $root" >&2; exit 2; }
python3 -I - "$root" <<'PY'
import pathlib, re, sys
root = pathlib.Path(sys.argv[1])
# A check helper at command position (`pair_end ok "…"` passes ok as an argument: not a check).
CALL = re.compile(r'(?:^\s*|[;&|{]\s*|\b(?:then|do|else)\s+)(?:check|ok|no|expect)\s+(?=["\'])')


def lost(args):
    """True if a $(…) or `…` is expanded before the first bare $? in one simple command's arguments."""
    i, quote, sub = 0, None, False
    while i < len(args):
        c = args[i]
        if quote == "'":
            quote = None if c == "'" else quote
        elif c == "\\":
            i += 1
        elif c == "'" and quote is None:
            quote = "'"
        elif c == '"':
            quote = None if quote == '"' else '"'
        elif args.startswith("$((", i):
            i = close(args, i + 1)
        elif args.startswith("$(", i):
            sub = True
            i = close(args, i + 1)
        elif c == "`":
            sub = True
        elif args.startswith("$?", i):
            return sub
        elif c in ";&|#" and quote is None:
            return False
        i += 1
    return False


def close(s, i):
    """Index of the ) matching the ( at i (quotes inside are skipped roughly: enough for one line)."""
    depth, q = 0, None
    while i < len(s):
        c = s[i]
        if c == "\\":
            i += 1
        elif q:
            q = None if c == q else q
        elif c in "'\"":
            q = c
        elif c == "(":
            depth += 1
        elif c == ")":
            depth -= 1
            if depth == 0:
                return i
        i += 1
    return len(s)


hits = scanned = 0
for d in ("scripts", "probes"):
    for f in sorted((root / d).rglob("*.sh")):
        if f.name == "test-check-lost-status.sh":  # its fixtures are such checks
            continue
        scanned += 1
        for n, line in enumerate(f.read_text(errors="replace").splitlines(), 1):
            if line.lstrip().startswith("#"):
                continue
            if any(lost(line[m.end():]) for m in CALL.finditer(line)):
                print(f"{f.relative_to(root)}:{n}: $? is read after a $(…) in the message, so this check can't fail")
                hits += 1
print(f"check-lost-status: {scanned} script(s), {hits} lost status(es)")
sys.exit(1 if hits else 0)
PY
