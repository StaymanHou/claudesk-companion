# Code-quality findings

Full bodies of findings auto-backlogged by `feature-review-quality`. Each feature gets a `# <feature> — <date>` section; `backlog.md` carries one pointer per feature. On resolve, delete the body here **and** its pointer stub in `backlog.md`, in the same commit as the `**Backlog resolved:**` CHANGELOG line.

# wp1-phone-bt-keyboard-probe — 2026-12-07

## SURFACE-2026-12-07-QUALITY-HYGIENE-SCAN-SCOPE
- **Source:** feature:review-quality (ship 1d84a88)
- **Severity:** MAJOR
- **Location:** probes/check-probes.sh:110-112
- **Summary:** The name-hygiene scan covers only `probes.md` and `probes/`; CLAUDE.md's convention also covers docs and commits. The WIP/archive and `backlog.md` (where raw `ioreg`/`bt-snapshot` output lands) and commit messages aren't scanned.
- **Why it matters:** WP3/WP4 will reuse this as "the hygiene guard"; a green OK overstates coverage.
- **Suggested action:** add `workflow-system/state/` (wip, archive, backlog*) to the targets, plus an optional `git log --format=%B` pass; extend `test-check-probes.sh`.
- **Priority:** medium
- **Status:** open

## SURFACE-2026-12-07-QUALITY-HYGIENE-FAIL-OPEN
- **Source:** feature:review-quality (ship 1d84a88)
- **Severity:** MINOR
- **Location:** probes/check-probes.sh:93-100
- **Summary:** If `jq` is missing or `system_profiler`/`tailscale` fails, the Bluetooth/Tailscale names silently drop out and the check still says OK.
- **Suggested action:** fail (or warn loudly) when a name source errors or returns nothing unexpectedly.
- **Priority:** low
- **Status:** open

## SURFACE-2026-12-07-QUALITY-HYGIENE-TAILSCALE-NAMES
- **Source:** feature:review-quality (ship 1d84a88)
- **Severity:** MINOR
- **Location:** probes/check-probes.sh:98-100
- **Summary:** Tailscale collects only `.Self.HostName`, not the tailnet/MagicDNS suffix or peer names.
- **Suggested action:** add `.MagicDNSSuffix` and peer `HostName`s before M7 relies on it.
- **Priority:** low
- **Status:** open

## SURFACE-2026-12-07-QUALITY-DIFF-CORPUS-SUBST-TAG
- **Source:** feature:review-quality (ship 1d84a88)
- **Severity:** MINOR
- **Location:** probes/wp1/diff-corpus.sh:48-55
- **Summary:** `substitution_like` considers only `replace` opcodes, so a line with a smart quote plus a doubled key is tagged `substitution?`; the case-flip rule isn't anchored to line start.
- **Suggested action:** tag only when every non-equal opcode is a known substitution pair (and case flips only at line/sentence start); add a self-test case. Fix before reusing it for M2 `KeyMapper`/`TypeResult` validation.
- **Priority:** low
- **Status:** open

## SURFACE-2026-12-07-QUALITY-CHECK-PROBES-USAGE-EXIT
- **Source:** feature:review-quality (ship 1d84a88)
- **Severity:** MINOR
- **Location:** probes/check-probes.sh:32
- **Summary:** `--complete` with no argument exits 1 (check failed) via `${2:?}` instead of 2 (usage).
- **Suggested action:** explicit arg check → exit 2; add to the self-test.
- **Priority:** low
- **Status:** open

## SURFACE-2026-12-07-QUALITY-BT-SNAPSHOT-MALFORMED-BASELINE
- **Source:** feature:review-quality (ship 1d84a88)
- **Severity:** MINOR
- **Location:** probes/wp1/bt-snapshot.sh:14-17,39
- **Summary:** A readable but malformed baseline makes `jq` fail inside a process substitution (not caught by `set -e`), so every device shows as new; a device without an address prints `XX:XX:XX:XX::`.
- **Suggested action:** validate the baseline with `jq -e` up front (exit 2); render a missing address as `(no address)`.
- **Priority:** low
- **Status:** open
