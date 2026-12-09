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

# wp4-phone-platform-capabilities — 2026-12-08

## SURFACE-2026-12-08-QUALITY-SPEECH-FINISH-TIMEOUT-UNMARKED
- **Source:** feature:review-quality (ship 7720921)
- **Severity:** MINOR
- **Location:** (tag `m1-probe-harness`) probes/harness/app/src/main/java/com/claudesk/companion/probe/SpeechProbe.kt:111
- **Summary:** If the 4 s timeout after `next()` fires before the last segment's `onResults`, `finish(r, "none")` logs it exactly like a normal finish, so words lost that way score as recognizer deletions.
- **Why it matters:** the M3/M4 dictation reruns reuse this probe code (from tag `m1-probe-harness`, or ported into the product), and "dropped words" is the evidence behind never-auto-send.
- **Suggested action:** log `finishedBy=timeout|result` on the dictate line; carry the distinction into M4's continuous-capture code.
- **Priority:** low
- **Status:** open

## SURFACE-2026-12-08-QUALITY-HID-PROBE-THREAD-CONFINEMENT
- **Source:** feature:review-quality (ship 7720921)
- **Severity:** MINOR
- **Location:** (tag `m1-probe-harness`) probes/harness/app/src/main/java/com/claudesk/companion/probe/HidProbe.kt:38-40; ProbeLog.kt:27-41
- **Summary:** `hid` is written on the main thread and read on the `hid-reports` thread; `registered`/`host` the reverse; `ProbeLog.result` touches the Compose list and the log file from both. No `@Volatile` or confinement.
- **Why it matters:** fine for the throwaway probe, but M2's `HidService` and logger will start from this shape.
- **Suggested action:** in M2, confine HID state to the single report-queue thread (or a state holder behind it) and post log lines to the main thread; don't copy the probe's field layout.
- **Priority:** low
- **Status:** open

## SURFACE-2026-12-08-QUALITY-CHECK-PROBES-WER-FORMAT-HELPER
- **Source:** feature:review-quality (ship 7720921)
- **Severity:** MINOR
- **Location:** probes/check-probes.sh:126, :146
- **Summary:** The scorer-to-percent conversion (`sed … wer=0\.([0-9])([0-9])([0-9]) … | sed 's/^0//'`) is duplicated and silently assumes WER < 1 and a three-digit "NN.N %" form in the doc.
- **Why it matters:** the M3/M4 reruns will add rows; a WER of 1.000 or a doc that writes "10 %" would mis-compare.
- **Suggested action:** one `wer_pct()` helper (awk `printf "%.1f"`), used by both checks, plus a self-test case for WER ≥ 1.
- **Priority:** low
- **Status:** open

# wp4b-pixel-8a-catch-up-probes — 2026-12-09

## SURFACE-2026-12-09-QUALITY-SITTING-LOG-HAND-TRANSCRIBED
- **Source:** feature:review-quality (ship 2eb97e5)
- **Severity:** MAJOR
- **Location:** probes/wp4b/biometric-sitting.sh:38,66; probes/wp4b/results-2026-12-09.log:26-45; probes/check-probes.sh (wp4b-p2 `# END` parse)
- **Summary:** The Phase 2 part of the raw log is a hand-written transcript. The driver prints `[HH:MM:SS] START/END …` to stdout and saves nothing, so the `# START` / `# after A:` / `# END` counter lines were typed in. `wp4b-p2` checks probes.md's `acceptCrypto` values against that typed `# END` line.
- **Why it matters:** the modality evidence (fingerprint vs face) is checked against text the agent wrote, not tool output. The driver is meant for re-runs (M3), but its output isn't in a form the checker reads.
- **Suggested action:** have the driver `tee` a machine-readable log (e.g. `probes/wp4b/sitting-<date>.log`: the PROBE lines plus `COUNTERS step=<A|B|C|D|END> fp=<n> face=<n>` lines) and make `wp4b-p2` parse that. The current hand-written transcript can stay as a note, with the counters cross-checked against the live `dumpsys` values recorded in verify-self.
- **Priority:** medium
- **Status:** open

## SURFACE-2026-12-09-QUALITY-SPEECH-SUPPORT-DESTROY-ON-FIRST-CALLBACK
- **Source:** feature:review-quality (ship 2eb97e5)
- **Severity:** MINOR
- **Location:** (tag `m1-probe-harness`) probes/harness/app/src/main/java/com/claudesk/companion/probe/SpeechProbe.kt:137,143
- **Summary:** `rec.destroy()` runs in every `checkRecognitionSupport` callback, including the default recognizer's leading `CANNOT_CHECK_SUPPORT` error, so the recognizer is destroyed before the real `ok` arrives, and then destroyed twice more.
- **Why it matters:** it's throwaway harness code, but it's the opposite of the lesson probes.md records ("accept the first `ok`, ignore the rest"). Copied into M4's `Dictation`, it would tear the recognizer down on the leading error.
- **Suggested action:** at M4 (`speech/Dictation`), take the first `ok` result, treat a leading error as provisional, and destroy once. Note it in M4 planning; don't fix the harness.
- **Priority:** low
- **Status:** open

## SURFACE-2026-12-09-QUALITY-SPEECH-QUOTE-NOT-VERBATIM
- **Source:** feature:review-quality (ship 2eb97e5)
- **Severity:** MINOR
- **Location:** workflow-system/product/probes.md (Pixel 8a catch-up → Speech, default recognizer); probes/check-probes.sh (wp4b-p1 speech-support match)
- **Summary:** the default-recognizer quote `enUS=installed installed=3 supported=34` drops `pending=0 online=0` and has no `…`, so the raw-log check neither matches nor skips it on purpose. The same goes for the backticked values in table cells.
- **Why it matters:** the "offline expected on both recognizers" claim rests partly on the line the guard doesn't check.
- **Suggested action:** quote the default line in full (`result=ok enUS=installed installed=3 pending=0 supported=34 online=0`) or mark it with `…`.
- **Priority:** low
- **Status:** open

## SURFACE-2026-12-09-QUALITY-WP4B-P2-GUARD-GAPS
- **Source:** feature:review-quality (ship 2eb97e5)
- **Severity:** MINOR
- **Location:** probes/check-probes.sh (wp4b-p2); probes/test-check-probes.sh (4g)
- **Summary:** a missing raw log is reported as "lacks the sitting's END counters line", not "missing file". The face pattern `→ $face` has no closing anchor (`→ 60` passes for 6), and no self-test covers a missing or changed `# END` line.
- **Why it matters:** small gaps in the guard's error messages and coverage.
- **Suggested action:** add a missing-file branch, anchor the face match (`→ $face[^0-9]`), and add a self-test case. Best folded into the QUALITY-SITTING-LOG-HAND-TRANSCRIBED fix.
- **Priority:** low
- **Status:** open

# wp5-m1-verdict-and-d1 — 2026-12-09

## SURFACE-2026-12-09-QUALITY-WP5P2-PINS-LIVING-DOCS
- **Source:** feature:review-quality (ship c92cd5d)
- **Severity:** MAJOR
- **Location:** probes/check-probes.sh (`wp5-p2` case); probes/completed-phases (`wp5-p2`)
- **Summary:** `wp5-p2` is a permanent completed-phase check, and it pins exact wording in documents that keep changing: arch.md ("**Product minSdk 31, kept**", the Tech Stack `minSdk 31` line), roadmap.md ("**Path (D1): Bluetooth HID.**") and CLAUDE.md ("**D1 = Bluetooth HID**", the Kotlin/minSdk line). It also bans `SshUnlocker` / `DongleUnlocker` in all three. Every earlier completed-phase check guards only the frozen evidence in `probes.md`. The script's header comment still says it checks `probes.md` structure only.
- **Why it matters:** routine later edits will fail a "Milestone-1 probe-notes check" with M1 phase names: the product-finalize roadmap resync, closing M3, a minSdk change, or a history note that names a rejected unlocker. Whoever hits it has to work out why a probes script is policing arch prose.
- **Suggested action:** either drop `wp5-p2` from `completed-phases`, keeping it as a one-off verify-codify check (`--complete wp5-p2`), or move the decision-consistency checks into a docs-consistency script named for what it guards. Update the check-probes.sh header (it now also reads scripts/, arch, roadmap and CLAUDE.md). Best done at the M1 close (`/product-finalize`), before the roadmap resync.
- **Priority:** medium
- **Status:** open

## SURFACE-2026-12-09-QUALITY-WP5-OPEN-DECISIONS-FIXTURE-ORDER
- **Source:** feature:review-quality (ship c92cd5d)
- **Severity:** MINOR
- **Location:** probes/test-check-probes.sh (4i, "D1 back under Open decisions")
- **Summary:** the negative case appends its line at the end of `arch.md`, so it's caught only because `## Open decisions` happens to be the file's last section.
- **Why it matters:** adding a section after Open decisions would break the self-test for a reason unrelated to the guard.
- **Suggested action:** insert the fixture line right after the `## Open decisions` heading (`sed '/^## Open decisions/a\'`).
- **Priority:** low
- **Status:** open

## SURFACE-2026-12-09-QUALITY-PERM-GUARD-DEAD-MAXSDK-PARSE
- **Source:** feature:review-quality (ship c92cd5d)
- **Severity:** MINOR
- **Location:** scripts/check-manifest-permissions.sh (the `while read` loop and its two-branch `sed`)
- **Summary:** `maxSdkVersion` is still captured, through a two-branch `sed` with `-e "t"`, only to be thrown away as `_maxsdk`.
- **Why it matters:** this is dead parsing in the guard M2's `verify-auto.sh` will depend on.
- **Suggested action:** a single `s/^uses-permission(-sdk-23)?: name='([^']+)'.*/\2/p` and `while read -r perm`; the self-test stays green.
- **Priority:** low
- **Status:** open

## SURFACE-2026-12-09-QUALITY-ARCH-GUARD-DESCRIPTION-DRIFT
- **Source:** feature:review-quality (ship c92cd5d)
- **Severity:** MINOR
- **Location:** workflow-system/product/arch.md (Security model "Permission minimalism"; package layout `scripts/` line); CLAUDE.md project tree
- **Summary:** arch says `scripts/check-manifest-permissions.sh` reads `app/build/intermediates/merged_manifests/...`, but the guard reads the built APK with `aapt2 dump permissions` (`app/build/outputs/apk/…`). Both layouts also leave out `check-release-signing.sh` and `release-cert.sha256`, which now live in `scripts/`.
- **Why it matters:** this will mislead whoever writes `verify-auto.sh` in M2.
- **Suggested action:** reword arch to "the built APK's merged manifest via `aapt2 dump permissions`", and list the signing guard and pin in both layouts.
- **Priority:** low
- **Status:** open
