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

# wp3-android-toolchain-and-harness — 2026-12-08

## SURFACE-2026-12-08-QUALITY-PERM-GUARD-SDK23
- **Source:** feature:review-quality (ship df59a1f)
- **Severity:** MAJOR
- **Location:** probes/harness/check-permissions.sh:53
- **Summary:** The permission parser matches only `^uses-permission: name=`. `aapt2 dump permissions` also prints `uses-permission-sdk-23: name='…'`, so INTERNET requested that way bypasses the "INTERNET always fails" guard.
- **Why it matters:** this is the library-injection case the CLAUDE.md permission rule exists for, and the script is the likely template for M2's `scripts/check-manifest-permissions.sh`.
- **Suggested action:** match `^uses-permission(-sdk-23)?: name=`; add a self-test case with an sdk-23 INTERNET line. Carry it into M2's guard.
- **Priority:** medium
- **Status:** open

## SURFACE-2026-12-08-QUALITY-GITIGNORE-P12
- **Source:** feature:review-quality (ship df59a1f)
- **Severity:** MAJOR
- **Location:** .gitignore:30-31
- **Summary:** "Signing keys NEVER enter the repo" ignores `*.jks` / `*.keystore` but not `*.p12`, and the release key is PKCS12 `.p12`.
- **Why it matters:** if the never-rotate key is ever copied into the tree, `git add -A` would commit it.
- **Suggested action:** add `*.p12` (and `*.pfx`) to the signing-keys block.
- **Priority:** medium
- **Status:** open

## SURFACE-2026-12-08-QUALITY-ADB-SERIAL-IN-WIP
- **Source:** feature:review-quality (ship df59a1f)
- **Severity:** MAJOR
- **Location:** WIP wp3-android-toolchain-and-harness (verify-self O4 and other evidence lines); commit df59a1f
- **Summary:** The test phone's real adb serial (a unique hardware identifier) was recorded verbatim. It was redacted to `<oneplus-serial>` in the WIP at finalize, but the ship commit df59a1f (local-only, never pushed) still contains it.
- **Why it matters:** the repo-hygiene convention (public-ready) bans device identifiers the same way it bans Bluetooth device names, and the hygiene scan doesn't cover the WIP (see SURFACE-2026-12-07-QUALITY-HYGIENE-SCAN-SCOPE).
- **Suggested action:** before any first push, rewrite or squash df59a1f (or accept it, since a phone serial is low-sensitivity). Widen the hygiene scan to the WIP/archive and add `adb get-serialno` to its runtime name sources.
- **Priority:** medium
- **Status:** open

## SURFACE-2026-12-08-QUALITY-EMPTY-PIN-PASSES
- **Source:** feature:review-quality (ship df59a1f)
- **Severity:** MINOR
- **Location:** probes/check-probes.sh:103-104
- **Summary:** If probes/harness/release-cert.sha256 is missing or empty, `pin` is `""` and `grep -qF ""` always matches, so the fingerprint-consistency check passes without checking anything.
- **Suggested action:** require `${#pin} -eq 95`, else `err`; add a self-test case.
- **Priority:** low
- **Status:** open

## SURFACE-2026-12-08-QUALITY-HYGIENE-EXCLUDE-BY-NAME
- **Source:** feature:review-quality (ship df59a1f)
- **Severity:** MINOR
- **Location:** probes/check-probes.sh:147-149
- **Summary:** `--exclude-dir=build/.gradle/.kotlin` excludes by directory name, not by gitignore. A future tracked `build/` dir would be skipped silently, and the comment says "gitignored".
- **Suggested action:** build the corpus from `git ls-files -co --exclude-standard` (fold into SURFACE-2026-12-07-QUALITY-HYGIENE-SCAN-SCOPE).
- **Priority:** low
- **Status:** open

## SURFACE-2026-12-08-QUALITY-RUNTIMES-COLD-ENTRY
- **Source:** feature:review-quality (ship df59a1f)
- **Severity:** MINOR
- **Location:** runtimes.md:9
- **Summary:** The 144s "cold build" came from a first run that failed the AAR-metadata check after downloading everything, and the warm ~20s success isn't in History.
- **Suggested action:** add the 20s warm observation to History, label the 144s as cold-with-downloads (failed at AAR check), and re-measure a true cold build at M2 setup.
- **Priority:** low
- **Status:** open

