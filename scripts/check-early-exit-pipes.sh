#!/usr/bin/env bash
# Finds pipes into a grep that stops reading early: `… | grep -q …` and `… | grep -m1 …`. Under `set -o pipefail` the
# writer gets SIGPIPE, so a match turns into a failure depending on timing, and a negated pin (`! … | grep -q`) passes
# when the forbidden text is there (CLAUDE.md; M4 WP2 and WP3 review CRITICALs). Use a here-string (`grep -q … <<<"$x"`)
# or `| grep … >/dev/null`.
#
#   scripts/check-early-exit-pipes.sh [root]     # root defaults to this repo; scans scripts/ and probes/ (*.sh)
#
# Every script counts, with or without pipefail: lines get copied. `|| grep -q` is a list, not a pipe. A pipe at the end
# of a line (or before a backslash) is joined to the next one. Prints `path:line` per hit. Exit: 0 none, 1 found, 2 usage.
set -uo pipefail
root="${1:-$(cd "$(dirname "$0")/.." && pwd)}"
[[ -d "$root/scripts" ]] || { echo "no scripts/ under $root" >&2; exit 2; }
python3 -I - "$root" <<'PY'
import pathlib, re, sys
root = pathlib.Path(sys.argv[1])
PIPE = re.compile(r"(?<!\|)\|&?\s*(?:command\s+)?(?:/usr/bin/)?[ef]?grep\s+(?:-(?!-\s)\S+\s+)*?(?:-[A-Za-z]*[qm]|--quiet|--silent|--max-count)")
hits = scanned = 0
for d in ("scripts", "probes"):
    for f in sorted((root / d).rglob("*.sh")):
        if f.name == "test-check-early-exit-pipes.sh":  # its fixtures are such pipes
            continue
        scanned += 1
        carry, start = "", 0
        for n, line in enumerate(f.read_text(errors="replace").splitlines(), 1):
            if line.lstrip().startswith("#"):
                continue
            whole = carry + line
            first = start or n
            if re.search(r"(?<!\|)\|\s*\\?$", whole) or whole.endswith("\\"):
                carry, start = whole.rstrip("\\") + " ", first
                continue
            carry, start = "", 0
            if PIPE.search(whole):
                print(f"{f.relative_to(root)}:{first}: pipes into a grep that exits early (-q / -m)")
                hits += 1
print(f"check-early-exit-pipes: {scanned} script(s), {hits} early-exit pipe(s)")
sys.exit(1 if hits else 0)
PY
