---
drive_mode: autopilot
---

# Feature: M3 WP5 — Acceptance (cold-boot unlock, release build)

**Workflow:** feature
**State:** Completed 2026-12-13
**Created:** 2026-12-13

## Problem Statement
M3's exit criterion is a cold boot unlocked from the phone: the operator taps Unlock at the FileVault screen, passes a fresh biometric, the stored password is typed over Bluetooth HID, and ⏎ is pressed separately. Each of the five stored-password conditions (arch → Security model) must be shown with evidence. Everything up to WP4 runs in the debug app with a dummy. WP5 puts the release build on the Pixel, the operator stores the **real** password themselves (the agent never sees it), and the next natural restart serves **WP1 and WP5 together**: Unlock first, typing in Keyboard & mouse mode as the fallback. The verdict is recorded in `probes.md` §M3 acceptance, provisional until the restart is reported. No 3rd-party dependency (platform Bluetooth/Keystore/biometric APIs, all probed in M1/WP4b). WP4's review MAJOR (the per-key link check) was fixed first (c03fa31).

## Context
- Plan: `workflow-system/product/wbs.md` → WP5 (5.1–5.3) and WP1 (1.1–1.2). Design: `arch.md` → "Milestone 3 design detail", "Security model".
- Precedent: `probes.md` §"M2 acceptance (WP6, 2026-12-12)" (release build, `adb install -r`, `pm grant`, the debug → release hand-over).
- Guards: `scripts/check-release-signing.sh` (default = product release APK), `scripts/check-manifest-permissions.sh <apk>`, `scripts/check-ui-safe-area.sh`.
- Runtime: `runtimes.md` → `zsh -lc './gradlew assembleRelease'`.
- Phone state at start: the debug app's HID service is stopped and its vault is empty. The release app has no process. The M2 soak capture (`probes/m2wp6/run-2026-12-12/`) is **no longer streaming**: the adb server wasn't running at restore, so its `logcat` died. Its file is kept as is, and dogfood feedback stays with SURFACE-2026-12-12-M2-DOGFOOD-FEEDBACK.
- Hygiene: the real password never reaches the agent, a log, a probe or a commit. Logs carry counts and flag names only. Unlock is never tested on the logged-in Mac.

## Work Tree

- [x] Phase 1: Release build on the phone, real password stored
  **Observable outcomes:**
  - CLI: `zsh -lc './gradlew assembleRelease'` exits 0; `scripts/check-release-signing.sh` exits 0 (pinned cert); `scripts/check-manifest-permissions.sh app/build/outputs/apk/release/app-release.apk` exits 0 (no `INTERNET`, no `USE_FINGERPRINT`).
  - CLI (state-changing, the test phone): `adb install -r app/build/outputs/apk/release/app-release.apk` prints `Success`, and `dumpsys package com.claudesk.companion` shows a `lastUpdateTime` of today. Same key, so the pairing and settings are kept.
  - CLI (state-changing, the test phone): with the debug HID service stopped first (`--ez hidDisconnect true`, which logs "HID unregistered and proxy closed"), launching the release app logs `connect requested → ready in N ms` (or `link ready (Mac-initiated)`) within 15 s, from the release uid in `adb logcat -d -s 'Companion:*'`. Nothing is typed on the Mac.
  - CLI: `scripts/check-ui-safe-area.sh com.claudesk.companion "Keyboard & mouse"` exits 0, and a fresh `uiautomator dump` of the release app contains the Unlock key's label.
  - CLI (after the operator's Set): the release uid's log has a `vault key security=StrongBox … invalidateOnEnroll=true unlockedDeviceRequired=true` line and a `prompt result=` line naming a success. No line contains anything but flag names and counts (grep the release-uid lines for the sheet's input: there are none).
  **Alignment questions:**
  - Set the **real** Mac password in the release app: Mac panel → Mac password → Set → type it → biometric. Does the sheet now say a password is stored? (The agent doesn't see or type it.)
  - Optional, condition 3 demo: enroll a new fingerprint or face, then open the sheet. Does it read *invalidated* (forcing a fresh Set)? Skip it and condition 3 rests on WP4b + `KeyInfo`, as WBS 5.3 allows.
  - [x] P1.1 `assembleRelease` + release-signing + merged-manifest guards
  - [x] P1.2 Stop the debug HID service, `adb install -r` the release APK, grant any missing runtime permissions with `pm grant`, launch, confirm the link is ready
  - [x] P1.3 Safe-area check + the Unlock key present in the release UI (empty vault → opens the sheet; no tap needed for the check)
  - [x] verify-auto — evidence (no source changed this phase; the code is c03fa31, gate green at the task close):
    - `zsh -lc './gradlew -q assembleRelease'` → exit 0 (24s)
    - `scripts/check-release-signing.sh` → exit 0, "signed by the pinned release key (63b6f0104e02…)"
    - `scripts/check-manifest-permissions.sh app/build/outputs/apk/release/app-release.apk` → exit 0, "checked 7 requested permission(s)"
    - the installed `base.apk` pulled from the phone: same SHA-256 as the built APK (1 unique hash); `check-release-signing.sh <pulled apk>` → exit 0
  - [x] verify-self (subagent, read-only; no input sent to the phone or Mac)
    - [x] release guards — evidence: `check-release-signing.sh` → exit 0 "signed by the pinned release key (63b6f0104e02…)"; `check-manifest-permissions.sh <release apk>` → exit 0 "checked 7 requested permission(s)"
    - [x] install in place — evidence: `dumpsys package` → lastUpdateTime=2026-12-13 15:43:24, firstInstallTime=2026-12-09 (data kept); installed base.apk SHA-256 2f045b5f…636b == built APK
    - [x] link ready, nothing typed — evidence: release pid 11492 "HID connect requested → ready in 2263 ms" 2.4 s after start, no Pair step; debug app not running; 0 secret/send/vault/prompt lines
    - [x] safe area + Unlock key — evidence: `check-ui-safe-area.sh com.claudesk.companion "Keyboard & mouse"` → exit 0 (15 nodes); dump has text="Unlock" enabled="true"
    - [x] vault key / prompt lines after the Set: superseded by P1.verify-human.1 (the operator set it and waived the log read)
    - [x] align: real-password Set — evidence: pre-Set dump shows "Connected to the Mac", "Unlock" (enabled), "Mac" panel entry (scratchpad vs-ui.xml)
    - [x] align: optional enrollment demo — evidence: no pre-state; operator-optional
  - [x] verify-human (operator, 2026-12-13)
    - [x] P1.verify-human.1 Real password set in the release app: "tested. all good". The operator waived the log read ("you don't need to read the log"), so the post-Set `vault key …` / `prompt result=` lines were **not** read. Condition 1's evidence for Phase 2 rests on the same code's debug `vaultSelfTest` (WP2) and the WP3/WP4 `vault key` lines, noted as such.
    - [x] P1.verify-human.2 The sheet reads stored: "good".
    - [x] P1.verify-human.3 Enrollment demo: skipped (operator). Condition 3 rests on WP4b + KeyInfo.
  - [x] verify-codify — no new tests: the phase changed no product code. Release signing and the permission allowlist are already pinned by `check-release-signing.sh` / `check-manifest-permissions.sh` (+ their self-tests); the install, link and password Set are device/operator facts recorded above. The debug-only label (`app/src/debug/res/values/strings.xml`) is a resource with no behaviour to regress; `aapt2 dump badging` showed "Companion DEBUG" vs "Claudesk Companion". No integration boundary in product code.
    Test scope: full — suite not long (runtimes.md `./scripts/verify-auto.sh` Last 26s) → `./scripts/verify-auto.sh` exit 0 "verify-auto: OK" (7s)

- [x] Phase 2: Acceptance record and the restart (WP1 + WP5)
  **Observable outcomes:**
  - CLI: `workflow-system/product/probes.md` has a `## M3 acceptance (WP1 + WP5, <date>)` section with: the release build facts; the five conditions, each with its evidence (1 the release `KeyInfo` line; 2 a prompt on every Unlock, from `UnlockSteps`/`PromptFlow` tests + the WP4 live check; 3 WP4b + `KeyInfo` invalidate-on-enroll, or the operator's demo; 4 the extraction rules + `noBackupFilesDir` + `allowBackup` in the merged manifest; 5 the `UnlockKeys` unit tests + "Enter pressed separately"); the restart instructions; WP1's and WP5's verdict lines. `bash probes/test-check-probes.sh` exits 0, which includes the hygiene scan of probe notes.
  - CLI: `aapt2 dump xmltree` (or `apkanalyzer manifest print`) on the release APK shows `allowBackup=false` (or the extraction rules that exclude the vault file), quoted as condition 4's evidence.
  - CLI (after the operator's restart, if within ~3 min of logcat history or still in the buffer): the release uid's log shows `prompt result=` (success), one `HID secret: sent N/N` with N equal to the `secret: N keys` count, and no automatic Return. If the buffer has wrapped, the operator's report is the evidence, recorded as such.
  **Alignment questions:**
  - At your next natural restart (or power-on after a shutdown): FileVault screen → open the release app → wait for ready → **Unlock** → fingerprint/face → the dots appear → press **⏎ Log in** → desktop. Did it work? If it didn't connect, or the dot count was short, say what you saw, then fall back to typing the password in Keyboard & mouse mode and say whether *that* worked (WP1's original test).
  - (decision) If the restart hasn't happened by the time Phase 2 is otherwise done: close WP5 as **go, provisional** with a backlog item carrying the restart verdict (as M2's dogfood item does)? Recommended: yes.
  - [x] P2.1 Write `probes.md` §M3 acceptance: the five conditions with their evidence, the release facts, and the restart instructions (also put in chat before the restart)
  - [x] P2.2 Recorded the operator's report and the full-count real-password run; WP1/WP5 cold boot not yet observed, accepted by the operator, carried by the backlog item
  - [x] P2.3 Backlog SURFACE-2026-12-13-M3-RESTART-UNLOCK-VERDICT carries the restart; `probes.md` marks M3 go, provisional (confirmed by the operator at verify-human)
  - [x] verify-auto — evidence (docs-only phase; no source changed):
    - `bash probes/test-check-probes.sh` → exit 0, "74 passed, 0 failed" (118s)
    - `bash probes/check-probes.sh` → exit 0, "checked 9 runtime names against probes.md + probes/ OK" (hygiene: no real names in the new section)
  - [x] verify-self (subagent, read-only)
    - [x] probes.md §M3 acceptance complete and every claim backed — evidence: each cited flag/test checked against code, tests, archives; `bash probes/check-probes.sh` → exit 0. Two FAILED-cosmetic citation slips (row 1's WP3 quote lacked `authType=BIOMETRIC_STRONG`; row 2's "prompted each time" overstated one live Unlock), corrected in place by the orchestrator.
    - [x] condition 4 on the release APK — evidence: `aapt2 dump xmltree` → allowBackup=false, fullBackupContent=false, dataExtractionRules → every domain excluded from cloud backup and device transfer
    - [x] restart log lines: superseded by P2.verify-human.2 (the operator accepted it without the cold boot; the 16:28 full-count run was recorded)
    - [x] align: restart steps — evidence: probes.md restart block (4 steps); release pid 11492 running with HidService in the foreground; debug not running
    - [x] align: (decision) go, provisional — evidence: backlog SURFACE-2026-12-13-M3-RESTART-UNLOCK-VERDICT + the probes.md verdict line citing it
  - [x] verify-human (operator, 2026-12-13)
    - [x] P2.verify-human.1 (decision) Close WP5/M3 now: operator "close now" (2026-12-13).
    - [x] P2.verify-human.2 FileVault restart: accepted by the operator without it ("I have faith in it. it will work. I'll just let you know later if it doesn't"). Evidence so far: phone log 16:28:26 `prompt result=authenticated`, 16:28:27 `HID secret: sent` full count (sent equal to total; the number is not recorded) (operator: "works well"; not a cold boot — Mac boot 15:36 predates the install). Carried by SURFACE-2026-12-13-M3-RESTART-UNLOCK-VERDICT.
  - [x] verify-codify — no new tests: the phase is an evidence record (`probes.md`, backlog). Its claims cite existing tests (verified to exist and assert them by verify-self); the probe-notes hygiene is pinned by `check-probes.sh` + `test-check-probes.sh` (74/74). No integration boundary in product code.
    Test scope: full — last phase → `./scripts/verify-auto.sh` exit 0 "verify-auto: OK" (Gradle up to date since Phase 1's full run; no source changed); `bash probes/test-check-probes.sh` 74/0 earlier this phase

## Current Node
- **Path:** Feature > finalize (complete)
- **Active scope:** none (archived) (P2.1, P2.3 done; P2.2 waits on the restart)
- **Blocked:** none
- **Unvisited:** none after Phase 2
- **Open discoveries:** none

## Code-Quality Review — m3-wp5-acceptance

Window c03fa31^..ba843e7 (the task fix the release build ships, plus WP5). Reviewer: code-quality-reviewer subagent, 2026-12-13.

### Strengths
- SecretRun's KDoc claim holds against every `HidService` state writer (callbacks via `handler.post`, Pair/Forget/reconnect posted, teardown posted behind the run), so the removed per-key `ready()` was dead code. Its removal loses no guard (`dispatch` refuses a not-ready link; `dropLink()` clears `host` and the phase in one HID-thread step).
- The rejected alternative (callback-written flag) and its reason are in arch.md.
- The new drop test asserts the exact event sequence after a failure.
- The probes.md five-condition table matches code and tests, and is candid that the StrongBox→TEE fallback needs device evidence.

### Issues
**CRITICAL**
- (none)

**MAJOR**
- [probes.md:484, backlog.md:14, this WIP, ship commit message] The real password's length (the `HID secret: sent N/N` count) was committed. **[FIXED 2026-12-13]** Scrubbed to "full count (sent equal to total)" everywhere, the backlog item's instructions now say record full/short and never the number, CLAUDE.md's M3 rules gained that line, and the unpushed ship commit was amended (ba843e7 → e57320c) so no tracked file or message carries it. The old object stays only in the local reflog until it expires.

**MINOR**
- [SecretRun.kt:31, arch.md Unlocker] "A drop shows up as `sendReport` returning false" overstates it: reports sent before the stack notices the drop return true and are lost; `Typed` means handed to the stack, not received. → backlogged
- [HidService.kt:583] `secretLink.send`'s null `hid`/`host` branch fails silently (no log/drop/notice), unlike the `sendReport` failure path; unreachable under the dispatch invariant but unmarked. → backlogged
- [SecretRunTest.kt:94] The new drop test overlaps `a failed press stops before counting that key`. → backlogged
- [HidService.kt:291] The foreground notification title is hardcoded "Claudesk Companion", so debug and release still look alike in the notification shade. → backlogged

### Assessment
The code change is small and correct and reduces debt; the WP5 record is thorough and checks out. The one real problem was security hygiene (the real password's length in the committed record), fixed before finalize.

### If you disagree
Mark a finding `[DISMISSED]` here before `feature-finalize` archives this file.

## Retrospect
- **What changed in our understanding:** "Counts only" was designed for logcat, but for the **real** password the count *is* its length, so it must never be recorded in a file or commit. The rule now says so (CLAUDE.md M3 rules). Separately, "same code as debug" can't prove the release key got StrongBox, because `VaultKey` falls back to TEE; only the release key's own `vault key` line proves it, and an accidental read supplied it.
- **Assumptions that held:** The release build installs in place with data kept and re-adopts the Mac by itself (~2.3 s). The five conditions were already demonstrable from WP2–WP4 evidence plus the release manifest.
- **Assumptions that were wrong:** That the operator would report a restart before close: they accepted the cold boot on trust and will report only a failure. That they could tell the two apps apart: both had the same name and icon, so the debug build got its own label mid-phase.
- **Approach delta:** Phase 2's restart leaf closed on the operator's word, not an observation, and M3 is go, provisional (like M2). The review's MAJOR (the password length in the record) was fixed by scrubbing and amending the unpushed ship commit, not backlogged.

**Feature complete:** Requester = operator — closure notice for self-record. M3 WP5 has shipped: the release app holds the real Mac password under the five stored-password conditions and types it on Unlock after a fresh biometric, never pressing Enter. See `probes.md` §M3 acceptance; the cold-boot verdict rides on SURFACE-2026-12-13-M3-RESTART-UNLOCK-VERDICT.

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->
- [DISCLOSED-2026-12-13] P2 verify-self — the runner's link-state capture (`logcat … | head -2`) printed the release app's post-Set `vault key …` line (key flags only), which the operator had waived reading. Disclosed to the operator, and cited in probes.md condition 1 because it proves the release key got StrongBox (`VaultKey` can fall back to TEE).
- [FIXED-2026-12-13] P1.verify-human — the operator couldn't tell the debug and release apps apart on the launcher (same name and icon). The debug build is now labelled "Companion DEBUG" (`app/src/debug/res/values/strings.xml`); release stays "Claudesk Companion" and its APK is byte-identical (SHA-256 2f045b5f…). Debug reinstalled, not launched.
