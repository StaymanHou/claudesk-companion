---
drive_mode: autopilot
---

# Feature: M4 WP6 — Acceptance (a working day from the phone, release build)

**Workflow:** feature
**State:** finalize (complete)
**Completed:** 2026-12-18 (M4: go, provisional)
**Created:** 2026-12-17

## Problem Statement
M4's exit criterion is one real working (or conference) day driving Claudesk from the phone: Companion mode's keys and prompts entered by **Dictate**, with no headset or physical keyboard. WP1–WP5 are built and verified, but only in the debug app. The release app on the Pixel is still the build from before WP3, so it has no Companion keys, no dictation and no usage record. WP6 puts the current code (a2357a4) on the phone as a release build. It keeps the paired Mac and the stored password: same key, `adb install -r`, no uninstall. Then it tells the operator what to do on the day and what to report. It records the outcome in `probes.md` §M4 acceptance, and turns the button-set findings into a backlog item for M5's WBS. As for M2 and M3, the verdict comes from **dogfood feedback plus passive evidence**: the usage record's Copy text (persisted in DataStore, so it survives the phone being unplugged) and any `Companion` log lines captured while the phone is plugged in. No session is scheduled. No product code is planned, and there is no 3rd-party dependency: the platform `SpeechRecognizer` was probed in WP2 and Bluetooth HID in M1/M2.

## Context
- Plan: `workflow-system/product/wbs.md` → WP6 (6.1–6.4). Design: `arch.md` → "Milestone 4 design detail".
- Precedents: `probes.md` §"M2 acceptance (WP6, 2026-12-12)" (release install, debug → release hand-over, a passive capture, go provisional) and `workflow-system/state/archive/m3-wp5-acceptance.md` (same two-phase shape).
- Guards: `scripts/check-release-signing.sh`, `scripts/check-manifest-permissions.sh <apk>` (the M2–M4 allow-list, no `INTERNET`), `scripts/check-ui-safe-area.sh`.
- Runtime: `runtimes.md` → `zsh -lc './gradlew assembleRelease'` (timeout 140000).
- Phone state at start: the Pixel is attached over USB. The debug app's HID service was left **connected** with the dry run off (WP5's verify-human), so stop it first (`--ez hidDisconnect true`). The release app lacks `RECORD_AUDIO`. Its first Dictate tap shows Android's mic dialog, which is the designed flow, so it is **not** pre-granted with `pm grant`.
- Usage record: `UsageCounts` lives in the release app's own DataStore (`CompanionSettings.usage`). The release app has never had Companion mode, so its counts start at zero. The debug app's counts are separate and don't count. The release build isn't minified, so the `companion key=` / `dictation:` / `text:` lines exist in its logcat.
- Hygiene: logs and records carry key names and counts only, no dictated text (M4 rule). Nothing is typed on the Mac by the agent. The day's typing is the operator's.
- Backlog for `/product-finalize` after WP6 (not this WP's scope): SURFACE-2026-12-16-ARCH-MD-SIZE-GUARD (listed twice in `backlog.md`, so dedupe it there), SURFACE-2026-12-16-CLAUDE-MD-OVER-40K, SURFACE-2026-12-16-QUALITY-DEBUG-HOOKS-IN-MAIN. Related M5 items 6.4 should cite: SURFACE-2026-12-16-SCROLL-STRIP-DEFERRED-TO-M5, SURFACE-2026-12-16-SCROLL-THE-RIGHT-PANEL-TOO.

## Work Tree

- [x] Phase 1: Release build on the phone, passive capture running
  **Observable outcomes:**
  - CLI: `zsh -lc './gradlew assembleRelease'` exits 0; `scripts/check-release-signing.sh` exits 0 ("signed by the pinned release key"); `scripts/check-manifest-permissions.sh app/build/outputs/apk/release/app-release.apk` exits 0 (allow-list only: no `INTERNET`, no `USE_FINGERPRINT`, `RECORD_AUDIO` present).
  - CLI (state-changing, the test phone): the debug app's HID service is stopped with `am start -n com.claudesk.companion.debug/com.claudesk.companion.MainActivity -f 0x10008000 --ez hidDisconnect true`, and `adb logcat -d -s 'Companion:*'` shows "HID unregistered and proxy closed" from the debug uid.
  - CLI (state-changing, the test phone): `adb install -r app/build/outputs/apk/release/app-release.apk` (with a timeout; abort naming a Play Protect dialog if one appears) prints `Success`. `dumpsys package com.claudesk.companion` shows `lastUpdateTime` today and the original `firstInstallTime`, so data is kept. The installed `base.apk` pulled from the phone has the built APK's SHA-256.
  - CLI (state-changing, the test phone): launching the release app (`am start -n com.claudesk.companion/.MainActivity`) logs `connect requested → ready in N ms` or `link ready (Mac-initiated)` from the release uid within 15 s, with no Pair step. The debug app has no running process (`pidof com.claudesk.companion.debug` is empty). Nothing is typed on the Mac: 0 `companion key=` / `text:` / `secret:` lines.
  - CLI: `scripts/check-ui-safe-area.sh com.claudesk.companion "<the opened mode's label>"` exits 0, and a fresh `uiautomator dump` of the release app (deleted before the dump, keyguard checked) shows a `Companion` mode tab, so the build has the M4 UI. No tap is needed.
  - CLI (state-changing, host file only): a passive capture streams `adb logcat -s 'Companion:*'` to `probes/m4wp6/run-2026-12-17/companion.log` in the background. `.gitignore` gains `probes/m4wp6/run-*/` and `git check-ignore` confirms the file is ignored. The stream dies if the phone is unplugged; the usage Copy is the robust source.
  **Alignment questions:**
  - none (installing in place and re-adopting the Mac are agent-checked; the day itself is Phase 2)
  - [x] P1.1 `assembleRelease` + release-signing + merged-manifest guards — `assembleRelease` exit 0 (25 s); signing "signed by the pinned release key (63b6f0104e02…)"; manifest guard "checked 8 requested permission(s)" OK (`aapt2 dump permissions`: the 7 allow-listed incl. `RECORD_AUDIO`, + AndroidX's own `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`; no `INTERNET`, no `USE_FINGERPRINT`)
  - [x] P1.2 Stop the debug HID service; `adb install -r` the release APK (timeout, Play Protect abort); launch; confirm the link is ready and the APK hash matches — the debug app had **no process** at start (its service had idle-stopped), so the `hidDisconnect` launch was skipped: starting a cold debug process connects for ~0.5 s first (SURFACE-2026-12-12-DEBUG-HID-CONNECTS-BEFORE-HIDDISCONNECT). `adb install -r` (90 s guard) → `Success`, no Play Protect dialog; lastUpdateTime 2026-12-17 17:34:40, firstInstallTime 2026-12-09 12:52:31 (data kept); installed base.apk SHA-256 ddc5fd14ef051ab5… == built APK. Launch → release uid 10395 `HID connect requested → ready in 1158 ms`, no Pair step; 0 key/text/secret lines; debug pid empty
  - [x] P1.3 Safe-area check + the `Companion` tab present in the release UI — opened in Keyboard & mouse; `check-ui-safe-area.sh com.claudesk.companion "Keyboard & mouse"` → 17 nodes OK; dump has text="Companion" (the M4 tab), "Connected to the Mac", "Unlock"
  - [x] P1.4 `.gitignore` `probes/m4wp6/run-*/`; start the passive logcat capture in the background — `git check-ignore` → .gitignore:10; `adb logcat -v threadtime -v uid -s 'Companion:*'` streaming since 17:34:5x into `probes/m4wp6/run-2026-12-17/companion.log` (background task; it ends if the phone is unplugged or adb restarts)
  - [x] verify-auto — evidence (only `.gitignore` changed; no source changed, the code is a2357a4):
    - `git check-ignore -v probes/m4wp6/run-2026-12-17/companion.log` → exit 0, `.gitignore:10:probes/m4wp6/run-*/`
    - `git ls-files -ci --exclude-standard` → 0 tracked files newly ignored
    - `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK" (2.5 s, warm)
    - release guards (P1.1): `check-release-signing.sh` exit 0, `check-manifest-permissions.sh <release apk>` exit 0
  - [x] verify-self (subagent, read-only; nothing sent to the phone or Mac). No integration boundary: no product code changed (only `.gitignore`).
    - [x] release guards — evidence: `check-release-signing.sh` → exit 0 "signed by the pinned release key (63b6f0104e02…)"; `check-manifest-permissions.sh <release apk>` → exit 0 "checked 8 requested permission(s)"; aapt2: the 7 allow-listed (RECORD_AUDIO present; no INTERNET/USE_FINGERPRINT) + AndroidX's own receiver permission
    - [x] one HID service (literal `hidDisconnect` step replaced: the debug app had no process) — evidence: `pidof com.claudesk.companion.debug` empty; 0 debug-uid (10390) lines in the buffer; `dumpsys activity services` → only `com.claudesk.companion/.hid.HidService`
    - [x] install in place — evidence: lastUpdateTime=2026-12-17 17:34:40, firstInstallTime=2026-12-09 12:52:31; pulled base.apk SHA-256 ddc5fd14ef051ab5… == built APK
    - [x] link ready, nothing typed — evidence: release uid 10395 `HID connect requested → ready in 1158 ms` (17:35:02.071, 1.2 s after service start, `plugged=computer`, no Pair); `companion key=`/`text:`/`secret:` → 0/0/0 in the buffer and the capture
    - [x] safe area + Companion tab — evidence: `check-ui-safe-area.sh com.claudesk.companion "Keyboard & mouse"` → exit 0 (17 nodes); fresh dump (keyguard off, focus = release MainActivity) has text="Companion" and "Keyboard & mouse"
    - [x] passive capture — evidence: `pgrep -fl 'adb logcat'` → pid 5708 `-s Companion:*`; `git check-ignore -v` → .gitignore:10; file holds the launch lines through "ready in 1158 ms"
  - [x] verify-human — zero admissible leaves (F11); digest printed, advanced per drive_mode=autopilot (2026-12-17)
  - [x] verify-codify — no new tests: the phase changed no product code. Release signing and the permission allow-list are pinned by `check-release-signing.sh` / `check-manifest-permissions.sh` (+ their self-tests); the install, link and capture are device facts recorded above; the `.gitignore` rule is checked by `git check-ignore`. No integration boundary — no product code touched.
    Test scope: full — suite not long (runtimes.md `./scripts/verify-auto.sh` Last 53s cold, 2–20s warm) → `zsh -lc './scripts/verify-auto.sh'` exit 0 "verify-auto: OK"

  **Phase 1 re-run on the WP7–WP9 code (2026-12-18, after WP9 shipped; HEAD 7341f63):**
  - [x] R1.1 `zsh -lc './gradlew assembleRelease'` → exit 0 (8 s, warm); `check-release-signing.sh` → "signed by the pinned release key (63b6f0104e02…)"; `check-manifest-permissions.sh <release apk>` → "checked 8 requested permission(s)" OK.
  - [x] R1.2 One HID service: the debug app had a process (pid 2916) but **no HidService** (`dumpsys activity services`). Its `--ez hidDisconnect true` launch logged only `debug hidDisconnect=true` (nothing to unregister). `timeout 90 adb install -r <release apk>` → `Success`, with no Play Protect dialog. `lastUpdateTime=2026-12-18 11:11:27`, `firstInstallTime=2026-12-09 12:52:31` (data kept). The pulled `base.apk` SHA-256 `e5648b50d34baa93…` equals the built APK.
  - [x] R1.3 Release launch: `HID connect requested → ready in 1070 ms` (11:11:31, `host=computer`, no Pair). No `companion key=`/`text:`/`secret` lines. The release MainActivity has focus.
  - [x] R1.4 The UI has the WP7–WP9 build: a fresh dump shows `Companion`, `Keyboard & mouse`, `Dictate` with `resource-id="dictate:idle"` (WP9's tone tag), and "Connected to the Mac". `check-ui-safe-area.sh com.claudesk.companion "Dictate"` → OK.
  - [x] R1.5 The passive capture restarted: `adb logcat -v threadtime -v uid -s 'Companion:*'` → `probes/m4wp6/run-2026-12-18/companion.log` (background; `git check-ignore` → `.gitignore:10`). The 2026-12-17 capture died with the Mac restart overnight.

- [x] Phase 2: The dogfood day, the acceptance record and M5's button-set findings
  **Observable outcomes:**
  - CLI: the chat (and `probes.md`) carries the day's instructions (6.2): open the release app ("Claudesk Companion", not "Companion DEBUG") → Companion → first Dictate tap → allow the mic → work the day; afterwards ⋯ → Usage → **Copy** and paste it, plus what was missed or awkward, any moment a keyboard or headset was needed, and notable mishearings.
  - CLI: `workflow-system/product/probes.md` has a `## M4 acceptance (WP6, <date>)` section with: the release build facts from Phase 1; the day (yes/no, with the moments a keyboard or headset was needed); the usage counts split into used and never touched (from the operator's Copy, or from the capture's `companion key=` counts, labelled with its source); the missed list; dictation notes (recognizer, mishearings proposed for `VocabularyFixups`, counts from the capture's `dictation:` / `text:` lines); and the verdict (go, or go provisional with a backlog item). `bash probes/check-probes.sh` exits 0 (hygiene) and `bash probes/test-check-probes.sh` exits 0.
  - CLI: `grep -c "companion key=" probes/m4wp6/run-2026-12-17/companion.log` and the `dictation:` / `text: N keys` counts are quoted in the record as passive evidence (or "capture ended at <time>: unplugged" if the stream died). The record contains no dictated text: no capture line beyond key names, counts and states is copied in.
  - CLI: `workflow-system/state/backlog.md` has a `## SURFACE-<date>-M5-BUTTON-SET-FINDINGS` item (Target level: product:wbs, M5). It lists the keys that earned a place, the never-touched keys, and the candidates (Stage ⇧⌘↵, New workspace ⌘⇧N, hold-to-talk, an Approve key) marked missed / not missed per the operator's report. It cites the two scroll items.
  - CLI (decision path, if the day hasn't happened by the time the rest is done): a backlog item `SURFACE-<date>-M4-DOGFOOD-DAY-VERDICT` carries the day, and `probes.md` says **M4: go, provisional**, citing it. `wbs.md` WP6 is not marked shipped by this skill (finalize does that).
  **Alignment questions:**
  - The working day itself: drive Claudesk from the release app for a real day, with prompts by dictation, then Copy the Usage view and tell me what was missed or awkward. Did the day work without a keyboard or headset?
  - First Dictate on the release app: the mic dialog appears once, then dictation types into the Prompt panel as it did in the debug app. Still what you want on the release build?
  - The M5 button-set item as drafted from your report: are the "earned a place" and "missed" lists right?
  - (decision) If the day hasn't happened when Phase 2 is otherwise ready: close WP6 now as **go, provisional**, with a backlog item carrying the day's verdict (as M2 and M3 did)? Recommended: yes.
  - [x] P2.1 Post the day's instructions in chat and put them in `probes.md` §M4 acceptance with the Phase 1 release facts — section appended (release facts, capture, the day's 4 steps, pending slots, verdict pointer); `bash probes/check-probes.sh` OK; instructions go in chat with verify-human
  - [x] P2.2 Record the operator's report + the usage counts + the capture's counts; propose fixups from mishearings — **handed to SURFACE-2026-12-17-M4-DOGFOOD-DAY-VERDICT** (operator, 2026-12-18: close before the day). Real use so far recorded in `probes.md` §M4 acceptance (the first release run, the WP9 sitting).
  - [x] P2.3 Write the M5 button-set backlog item (6.4) — SURFACE-2026-12-17-M5-BUTTON-SET-FINDINGS, seeded (key set, scroll items, the four candidates); the used/never-touched/missed lists are pending the day
  - [x] P2.4 The verdict line: **M4: go, provisional** in `probes.md` §M4 acceptance, carried by SURFACE-2026-12-17-M4-DOGFOOD-DAY-VERDICT (refreshed: build 7341f63, the 2026-12-18 capture path). The capture (`run-2026-12-18`) is left running for the day; the backlog item says to stop it when done.
  - [x] verify-auto — evidence (docs only: probes.md, backlog.md, this WIP):
    - `bash probes/check-probes.sh` → exit 0, "checked 9 runtime names against probes.md + probes/ OK" (hygiene)
    - `grep -c '^## M4 acceptance' probes.md` → 1; the two new SURFACE headings → 2 (unique)
    - the Mac's LocalHostName in backlog.md / this WIP → 0 (hygiene outside check-probes' scope)
  - [x] verify-self (subagent, read-only; nothing sent to the phone or Mac). No integration boundary: docs only.
    - [x] the day's instructions in probes.md — evidence: §M4 acceptance "The day (instructions given to the operator)" steps 1–4 (release app by name, mic once, the day, ⋯ → Usage → Copy + missed/awkward/keyboard-or-headset/mishearings); the chat copy goes out with verify-human
    - [x] §M4 acceptance slots + release facts — evidence: all slots present, day-dependent ones "pending"; SHA-256 ddc5fd14… installed == built; dumpsys 17:34:40 / 2026-12-09; capture has "ready in 1158 ms"; aapt2 7 allow-listed + AndroidX receiver perm; `git diff --stat a2357a4 HEAD -- app/` empty; "no Companion before" holds (last release install 2026-12-13, Companion shipped 2026-12-16); `bash probes/check-probes.sh` OK. test-check-probes deferred to codify
    - [x] capture counts quoted in the record — **carried to SURFACE-2026-12-17-M4-DOGFOOD-DAY-VERDICT** (the day closed provisional, 2026-12-18; the 2026-12-17 capture died with the Mac restart, and the 2026-12-18 one streams to `run-2026-12-18`). Was:  <!-- status: UNVERIFIED: undrivable — the operator's dogfood day hasn't happened; now: capture alive (pid 5708), gitignored, 12 HID/state lines, companion key=/dictation:/text: 0/0/0; the record copies in no capture lines -->
    - [x] M5 button-set item — evidence: backlog.md SURFACE-2026-12-17-M5-BUTTON-SET-FINDINGS, target product:wbs (M5), the four candidates, cites both scroll items (present); key set matches `CompanionKeys.kt` (29 keys) + `UsageNames`; used/missed pending the day
    - [x] decision path drafted — evidence: SURFACE-2026-12-17-M4-DOGFOOD-DAY-VERDICT lists what to collect; probes.md verdict line cites it (go, provisional as the path, pending the decision); wbs.md WP6 not marked shipped
    - [x] align: the working day — evidence: release pid 10046 live, debug none; capture's last line "HID state Connected" 17:35:02; no companion/dictation lines yet
    - [x] align: first Dictate on release — evidence: `dumpsys package` → RECORD_AUDIO granted=false, so the first tap shows the dialog
    - [x] align: M5 item as drafted — evidence: backlog.md SURFACE-2026-12-17-M5-BUTTON-SET-FINDINGS ("Known so far" / "Pending from the day")
    - [x] align: (decision) close as go, provisional — evidence: backlog.md SURFACE-2026-12-17-M4-DOGFOOD-DAY-VERDICT + probes.md verdict line
  - [x] verify-human  <!-- status: done 2026-12-18 (operator decided: go, provisional; the day carried by the backlog) -->
    - [x] P2.verify-human.1 The working day from the release app — **carried to SURFACE-2026-12-17-M4-DOGFOOD-DAY-VERDICT** (operator, 2026-12-18). Was: (first Dictate → mic dialog once; prompts by dictation; Usage → Copy + missed/awkward/keyboard-or-headset moments/mishearings) (kind a + d; also feeds the capture-counts leaf)  <!-- status: carried (see text) -->
      - 2026-12-17 17:42–17:43, the first real use of the release app (capture, release uid 10395): agent2, agent1; Dictate's first tap → mic dialog (`dictate not-sent`), `mic permission granted` → listening at once (on-device); 2 segments, 28 + 24 keys, each `HID text: sent N/N`, 0 fixups; a swipe-to-send while dictating `refused` (as designed); stop; then `send`. The operator's next message reached this workspace as a labelled dictated block whose two segments match the counts (27 + 1 joining space, 24). Not yet the working day.
      - 2026-12-17 operator feedback after first use (dictated): "Otherwise feels like it's all good." Three findings:
        1. **Keyboard & mouse mode:** switch Gboard off the visible-password field so its built-in voice typing (mic key) is enabled; "since now we have the unlock feature" a password-style field isn't needed. (That variation was chosen at M2 WP2 to stop auto-correct, not for passwords: probes.md §M2 WP2, config B brought auto-correct, no number row, glide + emoji back.)
        2. **New workspace key (⌘⇧N)** wanted now; arrow-key selection in Claudesk's project picker can wait for M5 so Claudesk isn't changed for this alone.
        3. **Punctuation:** dictation gives none; period and comma wanted. (`AndroidRecognizer` sets no `EXTRA_ENABLE_FORMATTING`; WP2 never probed it.)
    - [x] P2.verify-human.2 The M5 button-set item as drafted — answered as far as possible before the day (WP7–WP9 built from the first run; the used/missed lists carried by the backlog item). Was:: the four candidates and the "keep used / drop never-touched" rule right? (kind a)  <!-- status: carried (see text) -->
    - [x] P2.verify-human.3 (decision) — **2026-12-18, operator: close now as go, provisional** ("just do it then", after the release build of WP7–WP9 was installed), replacing 2026-12-17's "hold open". Was: Close WP6 now as go, provisional (SURFACE-2026-12-17-M4-DOGFOOD-DAY-VERDICT carries the day), or hold WP6 open until the day (kind c)  <!-- status: decided 2026-12-17: **hold open** (operator); and build the findings first: "before M4 closes, replan the wbs" → WBS WP7 (plain text field, 'Plain text now'), WP8 (New workspace), WP9 (Dictate colour, swipe up stops and sends, punctuation); WP6 re-runs 6.1 on their release build -->
      - 2026-12-17 (operator, a 4th finding): colour-code the Dictate key by state, and let a swipe up while dictating stop and send (tap still stops only) → WBS WP9
  - [x] verify-codify  <!-- status: done 2026-12-18 -->
    — no new tests: WP6 changed no product code (only `probes.md`, backlog, this WIP, `.gitignore`). The record's hygiene is checked by `bash probes/check-probes.sh` → OK (2 s). Test scope: full — last phase; the gate last ran on the identical code (WP9 codify 8ea91c6, `./scripts/verify-auto.sh` 828/0), with no app change since. Phase 2's outcome `bash probes/test-check-probes.sh` → exit 0, "85 passed, 0 failed" (252 s, 2026-12-18, at finalize after the review noted it unrecorded).

## Current Node
- **Path:** Feature > complete (archived)
- **Active scope:** none
- **Blocked:** none
- **Unvisited:** `/product-finalize` (M4 cycle close)
- **Open discoveries:** none

## Code-Quality Review

### Code-Quality Review — m4-wp6-acceptance (2026-12-18, ship 0570e98; WP6's own commits and files only)

#### Strengths
- The release facts match across the WIP, `probes.md` and the backlog: both builds, SHA matches, ready-in times, install times, permission count.
- The verdict wording is consistent ("go, provisional (operator, 2026-12-18)", carried by the dogfood-day item), following M2 and M3.
- Hygiene holds: placeholders only, and no capture text beyond key names and counts. Deviations from the plan, like the skipped `hidDisconnect` and the dead capture, are recorded with their reasons.

#### Issues
**CRITICAL** — none.
**MAJOR**
1. The WIP tree had an unchecked "capture counts" leaf under `[x]` parents, with stale status tags on P2.verify-human.1/.2. → **fixed at finalize** (carried to the dogfood-day item; tags cleaned).
**MINOR**
2. `probes.md` said the usage record "starts at zero", but the Copy will be cumulative since the 2026-12-17 first run. → **fixed** (noted in `probes.md` and the dogfood-day item: read the day as a difference).
3. The `probes.md` lead named only a2357a4, and the capture paragraph was in the present tense. → **fixed** (both builds in the lead; the 2026-12-17 capture in the past tense).
4. The backlog key set said "WP3, 29 keys" without the + tile. → **fixed** (30 keys since WP8).
5. `runtimes.md` lost the slow observation, which belongs to `test-check-probes.sh`. → **fixed** (timed run recorded).
6. Phase 2's `test-check-probes.sh` outcome had no recorded evidence. → **fixed** (the timed run quoted in verify-codify).
7. The WIP header was stale. → **fixed**.
8. CLAUDE.md's WP6 line and `wbs.md`'s progress note were stale. → **fixed at finalize**.

#### Assessment
The record keeping is careful and accurate. The debt was staleness from WP6's two passes (a first run, a hold, a re-run on WP7–WP9), and it's corrected before archiving. The cumulative Usage Copy was the one item that could mislead M5 planning, and the dogfood-day item now says to read it as a difference.

#### If you disagree
Mark a finding `[DISMISSED]` before `feature-finalize` archives the WIP.

## Ship (2026-12-18)
- Cleanup: nothing to remove; tree clean.
- Full suite: reused (`Test scope: full — last phase`; no app or script change since WP9's codify run, 828/0: `git diff --stat e90dd63 HEAD -- app scripts` is empty).
- Fast checks: `ktlintCheck` exit 0; `check-adb-input-safety.sh` OK; `check-probes.sh` OK.
- Release: the release build of 7341f63 is installed on the phone (Phase 1 re-run); local repo, no remote.

## Retrospect
- **What changed in our understanding:**
  - The first release run was the most valuable part of acceptance. One short real use produced four product findings (Gboard's mic, a New workspace key, punctuation, the Dictate key's state and stop-and-send), which became WP7–WP9. Holding WP6 open so the day would run on the fixed build was the right call.
  - The usage record is cumulative across installs, so a day's counts need a baseline.
- **Assumptions that held:**
  - An in-place release install keeps the bonded Mac and the stored password, twice over (same key).
  - The passive capture and the Usage Copy are enough evidence without a scheduled session.
  - The provisional close follows the M2/M3 precedent.
- **Assumptions that were wrong:**
  - The plan expected the day before close. The operator closed provisional instead, so the day is carried.
  - The 2026-12-17 capture didn't survive the Mac's overnight restart.
  - The usage record "starts at zero" was true only until the first run.
- **Approach delta:**
  - WP6 turned from a single acceptance step into a feedback gate. The first release run replanned the WBS (WP7–WP9), 6.1 was re-run on 7341f63, and the close was provisional.
  - Review-quality found only documentation staleness from the two passes, fixed before archiving.

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->
