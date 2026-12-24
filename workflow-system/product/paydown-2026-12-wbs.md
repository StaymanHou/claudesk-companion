---
shape: temporary-wbs
cycle: backlog-paydown-2026-12
created: 2026-12-24
status: in-progress
parent-backlog: workflow-system/state/backlog.md (+ backlog-quality-findings.md)
---

# Backlog paydown, between Milestones 5 and 6 (temporary WBS)

**Not a roadmap milestone.** It reserves no milestone number and is **deleted on completion** (last section). Finding bodies stay in the two backlog files; this file only groups and orders them. IDs are shortened: the `SURFACE-` prefix is dropped.

**Scoring** (`util-backlog-paydown`): impact = feature value + code quality × chance of being touched again; effort is measured against this project's own WPs (an M5 WP = Medium); risk = the chance of a break the test suite misses. Cheap + safe is always swept. Order: deletions, then low risk before high, then impact, then shared files.

**Rules for every WP**
- Drive it with `/task-plan`, or `/feature-refactor` where noted. On close: the CHANGELOG line, then delete the entry **and** its stub in the same commit.
- **Don't edit `probes/m2wp6/soak.sh`** while the dogfood capture runs (bash is still reading it).
- **Ask the operator before any run on the phone**: it carries the release app for their real work. Mac-side typing still needs the greenlight.
- Run independent checks at the same time, but never two copies of `test-check-probes.sh` or two Gradle runs.

## Work packages

### WP1: Delete what is already resolved [low · XS · none]
Checked against the code on 2026-12-24.
- [x] 2026-12-09-QUALITY-MODE-FROMNAME-UNUSED: `ModeSwitcher.kt:53` now restores the last mode through it.
- [x] 2026-12-09-QUALITY-SPEECH-SUPPORT-DESTROY-ON-FIRST-CALLBACK: `AndroidLanguageModels.kt:69` holds an early error and waits for the real result; the harness is archived.
- [x] 2026-12-08-QUALITY-SPEECH-FINISH-TIMEOUT-UNMARKED: `DictationSession.kt:164` logs `end timeout`; the harness is archived.
- [x] 2026-12-08-QUALITY-RUNTIMES-COLD-ENTRY: it describes the archived harness's build, and the entry already says so.

### WP2: The gate and its guards [high · S · low]
- [x] 2026-12-09-QUALITY-GATE-SKIPS-GUARD-SELFTESTS (MAJOR): run `scripts/test-*.sh` from `verify-auto.sh`, side by side. Seven take under 1 s each; `test-check-adb-input-safety.sh` takes 57 s, so split its cases into parallel groups first, dropping none.
- [x] 2026-12-13-PIPE-INTO-GREP-Q-NEEDS-A-PIN: a new check in the gate. Sites today: `biometric-sitting.sh:27` and seven in `test-check-probes.sh`. `grep -m1` reading a here-string into `grep -m1` needs a ruling in the allow-list (5 drivers).
- [x] 2026-12-09-QUALITY-SAFE-AREA-SIDE-INSETS
- [x] 2026-12-09-QUALITY-SAFE-AREA-EXIT-CONTRACT
- [x] 2026-12-11-FLAKY-HYGIENE-FIXTURE-2B: `fresh()` still leaves dot-directories behind.

### WP3: Device drivers and stand-in tests [high · M · low]
- [x] 2026-12-16-QUALITY-POPUPS-RESTORE-TRAP-ORDER: first, since the phone was found with pop-ups off.
- [x] 2026-12-12-DRIVE-KEYBOARD-TRAP-BEFORE-GREENLIGHT: `drive-keyboard.sh:119` and `:173`.
- [x] 2026-12-15-DRIVE-UNLOCK-LINE-COUNT-LOG-MARKS: `drive-unlock.sh:103`.
- [x] 2026-12-12-DRIVERS-READ-UNFLUSHED-LOGCAT-FILE: still mid-run in `drive-keyboard.sh:59-60` and `drive-pointer.sh:91-92`; `drive-dictation.sh` is gone. Leave `soak.sh`'s audit until the capture stops.
- [x] 2026-12-12-QUALITY-DRIVE-SHEET-RUNAS-FAILURE-PASSES
- [x] 2026-12-12-QUALITY-SPEED-MODE-RESTORE
- [x] 2026-12-12-QUALITY-TOUCH-STREAM-DUPLICATION
- [x] 2026-12-17-QUALITY-VOICE-KEY-MATCH-UNPINNED
- [x] 2026-12-17-QUALITY-TAB-TAP-ABORTS-RETRY-LOOP
- [x] 2026-12-17-QUALITY-IME-CHECK-LEAVES-DEBUG-HID-LIVE
- [x] 2026-12-21-QUALITY-STANDIN-PAIR-REPLACE-FLAKY: the `sleep 1` at `:519`; wait for `got hello`.

### WP4: The name scan covers what the rule covers [medium · S · low]
A trial scan (names never printed) found hits in **20 files under `workflow-system/`**, none elsewhere and none in commit messages. Find what they are, then scrub or allow-list them.
- [x] 2026-12-07-QUALITY-HYGIENE-SCAN-SCOPE (MAJOR)
- [x] 2026-12-07-QUALITY-HYGIENE-FAIL-OPEN
- [x] 2026-12-07-QUALITY-HYGIENE-TAILSCALE-NAMES
- [x] 2026-12-08-QUALITY-HYGIENE-EXCLUDE-BY-NAME

### WP5: Probe notes, scorers and the speech probe [low · S · low]
- [x] 2026-12-09-QUALITY-SITTING-LOG-HAND-TRANSCRIBED (MAJOR): the honest fix. The driver can't run without the archived harness, so label the counter lines as transcribed instead of rebuilding it.
- [x] 2026-12-09-QUALITY-WP4B-P2-GUARD-GAPS
- [x] 2026-12-09-QUALITY-SPEECH-QUOTE-NOT-VERBATIM
- [x] 2026-12-07-QUALITY-DIFF-CORPUS-SUBST-TAG
- [x] 2026-12-07-QUALITY-CHECK-PROBES-USAGE-EXIT
- [x] 2026-12-07-QUALITY-BT-SNAPSHOT-MALFORMED-BASELINE
- [x] 2026-12-08-QUALITY-CHECK-PROBES-WER-FORMAT-HELPER
- [x] 2026-12-13-QUALITY-PROBE-FAIL-NO-START-LINE
- [x] 2026-12-13-QUALITY-CAPS-DESTROY-CANCELLED
- [x] 2026-12-13-QUALITY-SCORE-ALL-KEYERROR
- [x] 2026-12-13-QUALITY-M4WP2-GUARD-CACHE-AND-REGEX
- [x] 2026-12-13-QUALITY-M4WP2-PROSE-FIGURES-UNGUARDED

### WP6: App tidy-up, no behaviour change [low · S · low] (`/feature-refactor`)
- [x] 2026-12-11-QUALITY-LAUNCH-KDOC-INTERLEAVE
- [x] 2026-12-11-QUALITY-IMETRANSLATOR-LIFETIME-KDOC
- [x] 2026-12-11-QUALITY-SETSTATEIFNOSERVICE-PUBLIC
- [x] 2026-12-11-QUALITY-MOD-DESCRIPTION-CONSTANTS
- [x] 2026-12-11-QUALITY-KEYMAPPERTEST-RELATIVE-PATHS
- [x] 2026-12-12-QUALITY-TRACKPOINT-NAMES-REMAIN
- [x] 2026-12-12-QUALITY-VAULT-TEST-REOPEN-IDIOM
- [x] 2026-12-12-QUALITY-PROMPTFLOW-DEAD-COMPLETING-FIELD
- [x] 2026-12-12-QUALITY-PACKEDPRINTABLE-ALLOCATES-KEY
- [x] 2026-12-12-QUALITY-UNLOCKKEYMODEL-FILE-AND-TEST-PLACEMENT
- [x] 2026-12-12-QUALITY-PROMPTFLOW-WIRING-DUPLICATED
- [x] 2026-12-12-QUALITY-HIDHUBTEST-RESET-LEAVES-SECRET-IN-FLIGHT: the field is now `runInFlight`.
- [x] 2026-12-13-QUALITY-SENDREPORT-FALSE-OVERSTATES-DROP
- [x] 2026-12-13-QUALITY-SECRETLINK-NULL-BRANCH-SILENT
- [x] 2026-12-13-QUALITY-SECRETRUN-DROP-TESTS-OVERLAP
- [x] 2026-12-16-QUALITY-SENDOUTCOME-SENT-TEST-ONLY
- [x] 2026-12-17-QUALITY-IME-OVERRIDE-LIFETIME-DOC
- [x] 2026-12-17-QUALITY-SESSIONSTART-FIXTURE-MIXED-FLAGS

### WP7: Fixes the operator can see [high · S · low-medium]
Each with a unit test.
- [x] 2026-12-16-KEYREPEAT-QUICK-TAP-CAN-DROP-THE-PRESS: a quick arrow or ⌫ tap can be lost. Send the first press inside `KeyRepeat.during`, and drop the workaround in `CompanionMode.kt:830-838`.
- [x] 2026-12-24-ALLOW-LOCAL-NETWORK-LOOKS-DEAD-AFTER-THE-GRANT: `MainActivity.kt:64` restarts the link but never clears the pairing's failed end.
- [x] 2026-12-13-QUALITY-NOTIFICATION-TITLE-NOT-APP-NAME
- [x] 2026-12-12-QUALITY-INVALIDATED-COPY-TOO-NARROW
- [x] 2026-12-18-QUALITY-DICTATESEND-COUNTS-ARMS: only the second swipe while already armed; no new haptic.
- [x] 2026-12-11-QUALITY-STRIPVIEW-NOTICE-STRING-MATCH
- [x] 2026-12-11-QUALITY-ENQUEUE-PARTIAL-NOTICE
- [x] 2026-12-18-QUALITY-NO-ERROR-TONE: a red edge, no fill, like "not typed", when the recognizer fails.

### WP8: Debug hooks out of the release app [medium · S-M · medium] (`/feature-refactor`)
`src/debug` + `src/release` already hold `CompanionDebugExtras`; the rest follows that shape. Needs a device run.
- [ ] 2026-12-09-QUALITY-PROBE-HOOKS-IN-MAIN
- [ ] 2026-12-16-QUALITY-DEBUG-HOOKS-IN-MAIN
- [ ] 2026-12-12-DEBUG-HID-CONNECTS-BEFORE-HIDDISCONNECT: `onCreate` handles the extras before `onStart` starts the service, so the likely cause is the phone's bare relaunch after an install (CLAUDE.md, M4 WP1), not our order. **Confirm that on the device before fixing.**
- [ ] 2026-12-11-FAKE-PAIRED-MAC-KEEPS-LIVE-LINK

### WP9: Bluetooth, link and vault edge cases [medium · M · medium]
Last, because a mistake here touches the link in daily use. A failing test first for each.
- [ ] 2026-12-11-QUALITY-HOSTPOLICY-PAIRING-REMEMBERED-ADDRESS (MAJOR): `HostPolicy.kt:28` tests the pairing window before the remembered address.
- [ ] 2026-12-23-QUALITY-LINK-STATE-RACES-RESULTS
- [ ] 2026-12-11-QUALITY-LINKCONTROLLER-TIMEOUT-SNAPSHOT
- [ ] 2026-12-12-QUALITY-DEADLINE-MESSAGE-WRONG-IF-LATE
- [ ] 2026-12-12-QUALITY-GATEPORT-NULL-GATE-SILENT
- [ ] 2026-12-12-QUALITY-GATE-NO-CRYPTO-DOUBLE-MEANING
- [ ] 2026-12-12-QUALITY-VAULTKEY-GENERATE-BROAD-NO-BIOMETRIC

### WP10: Release build to the phone [high · XS · low]
WP6-WP9 reach the operator only through `assembleRelease` + `check-release-signing.sh` + `adb install -r`. **Pause for the operator's go and a good moment.** No finding of its own.

## Discuss: ruled 2026-12-24 (the operator left both to the agent)
- 2026-12-18-QUALITY-NO-ERROR-TONE: **swept**, in WP7.
- [x] 2026-12-12-QUALITY-VAULT-NEWER-BY-MTIME: **Bury** (done in WP1). The fix changes the stored password's file format, for a crash-recovery case whose worst outcome is that the old password survives.

## Scope: what's NOT swept (anchors intact)
- 2026-12-24-M5-DOGFOOD-DAY-VERDICT: waits for the operator's report.
- 2026-12-17-M4-DOGFOOD-DAY-VERDICT: waits for the operator's report and the Usage Copy.
- 2026-12-19-FAKE-CLAUDESK-SELFTEST-FLAKY-IN-SUITE: moved here from WP3; not reproducible on demand, so its failure now prints the server's side.
- 2026-12-17-M5-BUTTON-SET-FINDINGS: waits for the Usage Copy.
- 2026-12-19-LINK-KEY-UNLOCKED-DEVICE-REQUIRED: read with the dogfood capture.
- 2026-12-16-CLAUDE-MD-OVER-40K: `/util-prune-claude-md`, right after this paydown.
- 2026-12-09-M6-SESSION-VIA-CLAUDE-APP-REMOTE-CONTROL: M6 planning.
- 2026-12-23-RIGHT-PANEL-NAVIGATION: new feature work, next milestone's planning.
- 2026-12-19-LINK-NEEDS-HID-FGS-IN-BACKGROUND: decided "keep as built"; revisit at M7.
- 2026-12-13-RESTORE-PIXEL-DEV-SETTINGS: the final milestone's close.
- 2026-12-08-QUALITY-ADB-SERIAL-IN-WIP (MAJOR): before the first push. There is no remote, and rewriting history now would change the commit hashes the docs cite.

## Completion: fold back and delete
1. Confirm every box above is resolved, with its CHANGELOG line, and gone from both backlog files.
2. Carry out the Discuss rulings (a buried item moves to `backlog.md` → `## Buried`).
3. Delete this file.
