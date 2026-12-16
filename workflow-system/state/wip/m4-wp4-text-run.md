---
drive_mode: autopilot
---

# Feature: M4 WP4 — `HidItem.TextRun`: long text as one stoppable item

**Workflow:** feature
**State:** verify-codify (phase 1 complete)
**Created:** 2026-12-16
**WBS:** `workflow-system/product/wbs.md` → WP4 (size S). **Design:** `arch.md` → "Milestone 4 design detail" → `HidItem.TextRun`.

## Problem Statement

`HidHub.sendText` queues one `Key` item per character. That suits Gboard's per-keystroke commits, but WP5's dictated prompts run to thousands of characters (about 24 ms each at M2's timing: roughly 15 s for a median prompt, up to 3 min for the longest). Such a prompt must type as **one queue item**:
- with progress and a **Stop**;
- refusing other input while it types ("Typing the prompt — nothing else sent");
- stopping at the first failed `sendReport`;
- finishing exactly once.

The way to get there: generalize `SecretRun`'s loop into a shared `KeyRun` and type `HidItem.TextRun` on it, at WP1's **0 ms** text pace. The stored-password path (`HidItem.Secret`) must behave exactly as before: same 40 ms pace, zeroing, result types and refusal, and M3's `SecretRunTest` passes without changes. No third-party dependency: the probe this feature depends on (WP1) is complete.

**Inputs carried in:**
- **Backlog SURFACE-2026-12-15-M4-DICTATION-STREAM-TO-PROMPT (high; WP5 decides it).** WP5 may stream finished segments into the Prompt panel instead of delivering the draft once. Then text runs come back-to-back, and a second run arriving while one types is refused (the `visible-block-over-silent-buffer` rule). So WP4 keeps `sendTextRun` cheap and gives each run a result callback, which lets WP5 chain the next segment from the phone side when the previous one finishes. WP4 adds no HID-side queue of runs (no buffering).
- **A deviation from WBS 4.3, disclosed here:** the WBS says Stop can only be unit-tested, "because the dry run doesn't type". This plan makes the dry-run text run **walk the same `KeyRun` loop at real timing against a link that sends nothing**, on its own thread. Progress, Stop and the refusal of other input then become observable on the phone with nothing reaching the Mac, so verify-self can drive them. The secret's dry run is unchanged (instant, `HID dry-run: secret: N keys`).

## Work Tree

- [x] Phase 1: `KeyRun` loop, `HidItem.TextRun`, and `HidHub.sendTextRun` (no UI)
  **Observable outcomes:**
  - CLI: `./scripts/verify-auto.sh` exits 0 (ktlint, lint, unit tests, assembleDebug, manifest guard, input-safety pins).
  - CLI: `git diff --stat <phase-base> -- app/src/test/java/com/claudesk/companion/hid/SecretRunTest.kt` is empty (M3's secret tests unchanged), and `zsh -lc './gradlew testDebugUnitTest --tests "*SecretRunTest"'` passes.
  - CLI: `zsh -lc './gradlew testDebugUnitTest --tests "*KeyRunTest" --tests "*TextRunTest" --tests "*HidHubTest"'` passes. The new tests cover:
    - progress `typed/total` reported per key;
    - cancel between keys → `Stopped(n)`, with nothing sent after the cancel and a final all-keys-up report;
    - the first failed send → `Dropped(n)`, nothing sent after;
    - a link that throws → `Dropped`, finished once;
    - not ready → `Refused`;
    - no service → `NotRunning`;
    - a second run while one types → `Refused`;
    - other `send` / pointer / secret input refused while a run types, with the notice `Typing the prompt — nothing else sent`;
    - the safety deadline unblocks input;
    - finish-once across every path;
    - redacted `toString()` = `TextRun(N keys)`;
    - text pace 0 ms, secret pace still 40 ms (a fake link's recorded sleeps).
  - CLI: the untypable check: `sendTextRun("ab🙂c")` runs 3 keys and sets the strip notice to `Not sent: 🙂` (TypeResult rule). No characters appear in any log line (unit test over the captured `HidHub.log`).
  **Alignment questions:**
  - none (no user-facing surface in this phase)
  - [x] P1.1 `KeyRun` (`hid/KeyRun.kt`): the shared loop. Per key: press, 12 ms, release, 12 ms, then the item's pace. It reports progress, checks a cancel flag between keys, and stops at the first failed send. After a stop it sends one all-up report if the last press may still be down. Each press report is zeroed once sent. `SecretRun.run` delegates to it, keeping its public API, `SecretResult` and 40 ms.  <!-- status: done -->
  - [x] P1.2 `HidItem.TextRun`: not a data class; owns its packed keys (`usage | mods << 8`, from `KeyMapper`); has `size`, a `cancel()` flag, a progress `StateFlow`, `finish(TextResult)` exactly once, and a redacted `toString`. `TextResult` = `Typed` / `Stopped(n)` / `Dropped(n)` / `Refused` / `NotRunning`, counts only. `steps()` errors on it; `reportCount()` counts it.  <!-- status: done -->
  - [x] P1.3 `HidService.execTextRun`: refused through `LinkController` like any input when the link isn't ready, otherwise typed on the HID thread with `KeyRun` at `TEXT_PACE_MS = 0`. Logs `HID text: sent N/M` (counts only).  <!-- status: done -->
  - [x] P1.4 `HidHub.sendTextRun(text, onResult): TypeResult`, plus `textRun: StateFlow<TextRunProgress?>` and `stopTextRun()`. The secret's in-flight / refusal / deadline logic becomes "one run at a time": the secret keeps `Typing the password …`, a text run uses `Typing the prompt — nothing else sent`, and the deadline is size × (24 ms + pace) × a margin + grace. **Dry run:** the same `KeyRun` on a background thread against a sending-nothing link at real timing, logging `HID dry-run: text: N keys` at the start and `HID dry-run: text: <typed|stopped> n/N` at the end. While a text run types (dry run included), `send` and the pointer refuse before they log a dry-run line.  <!-- status: done -->
  - [x] P1.5 Unit tests: `KeyRunTest`, `TextRunTest`, `HidHubTest` additions (the list in the outcomes above).  <!-- status: done -->
  - [x] verify-auto  <!-- status: done -->
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, `verify-auto: OK` (ktlint, lint, 700 unit tests, assembleDebug, merged-manifest guard: 8 permissions OK, input-safety pins: 8 scripts OK)
    — evidence: `git diff --stat a32b77e -- …/hid/SecretRunTest.kt` → empty (M3's secret tests unchanged); SecretRunTest 11/11 pass
    — evidence: KeyRunTest 7/7, TextRunTest 12/12, HidHubTest 32/32 (11 new text-run cases: one item + progress + refusal of keys/text/pointer/secret with `Typing the prompt — nothing else sent`, second run refused, text refused while the password types, NotRunning ×2, Stop, deadline 3×100 ms + 10 s → cancelled + NotRunning, `ab🙂c` → 3 keys + `Not sent: 🙂`, nothing typable → Typed(0), paced dry run refuses input and stops at `stopped 1/5`, no log line spells the text, input count)
  - [x] verify-self  <!-- status: done (runner subagent, 4/4 PASS) -->
    - [x] gate — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, `verify-auto: OK` (manifest guard 8 permissions OK; input-safety pins 8 scripts OK)
    - [x] secret path unchanged — evidence: `git diff --stat a32b77e -- …/SecretRunTest.kt` → empty; `--tests "*SecretRunTest"` → 11/11 pass
    - [x] new tests cover every listed case — evidence: `--tests "*KeyRunTest" --tests "*TextRunTest" --tests "*HidHubTest"` → 7 + 12 + 32 pass; each case mapped to a named test. Cancel ends on a release report, so no key is left held. The HidHubTest diff only adds lines: the existing send/secret/pointer tests (the integration boundary) are untouched and pass
    - [x] untypable + log hygiene — evidence: `ab🙂c` → 3 keys + `Not sent: 🙂`. The 10 log() calls added since a32b77e interpolate only counts and kind words; the dry-run test asserts no log line contains the text
  - [x] verify-human — zero admissible leaves (F11)  <!-- status: done; autopilot auto-advance, digest printed -->
  - [x] verify-codify  <!-- status: done -->
    Test scope: full — suite not long (runtimes.md `./scripts/verify-auto.sh`: last warm run 5s)
    — evidence: the Phase 1 build already wrote the unit tests (KeyRunTest 7, TextRunTest 12, 11 HidHubTest cases), and they cover every outcome. Codify added the missing case "during a dry-run text run the trackpad and the password are refused too" (it failed, see Test Triage), fixed `openPointerSink`, and re-ran: `zsh -lc './scripts/verify-auto.sh'` → exit 0, HidHubTest 33/33
    — integration boundary: the hub's existing entry points (`send`, `sendSecret`, `openPointerSink`) are covered through HidHubTest, which calls them directly. HidService's `execTextRun` is Android-bound: no JVM test. Phase 2's on-device driver covers it in the dry run, and a real run comes with WP5's greenlit verify-human

- [ ] Phase 2: progress + Stop in the strip, debug seed, on-device dry-run check  <!-- status: in-progress -->
  **Relevance check (before Phase 2):**
  - Requester still needs this: yes — WP5's Deliver builds on it
  - Requirements unchanged: yes — WBS WP4 / arch unchanged this session
  - Solution still feasible: yes — Phase 1 landed the hub side; the strip is a small addition
  - No superior alternative discovered: yes
  **Verdict:** proceed
  **Observable outcomes:**
  - CLI: `./scripts/verify-auto.sh` exits 0, and the new driver passes `scripts/check-adb-input-safety.sh`'s pins (sources `lib-adb-guard.sh`, `guard` before every touch, `dry_tap` only, no `input text` / `keyevent`).
  - CLI (state-changing, phone: installs the debug APK and turns the debug dry run on, then off on exit): `bash probes/m4wp4/drive-textrun.sh dry` on the unlocked Pixel exits 0 and asserts all of the following.
    - **Start:** after `am start -f 0x24000000 … --ez hidDryRun true --ei textRunDemo 1500`, `adb logcat -d -s 'Companion:*'` (marked by the phone's clock) shows `HID dry-run: text: 1500 keys`.
    - **Progress:** a `uiautomator dump` taken mid-run shows a strip node matching `Typing the prompt — \d+/1500` and a clickable `Stop`. A second dump shows a higher count.
    - **Refusal:** while the run types, a `dry_tap` on a Companion key logs `HID input refused (typing the prompt`, and no `HID dry-run: 1 items` line appears for it.
    - **Stop:** `dry_tap` on `Stop` logs `HID dry-run: text: stopped n/1500` with 0 < n < 1500. The next dump has no `Typing the prompt` node and no `Stop`.
    - **Full run:** a second seed of 200 runs to `HID dry-run: text: typed 200/200`.
    - **Hygiene:** no logcat line contains the seeded text (the driver greps for a marker word that only the seed contains).
  - CLI: `./scripts/check-ui-safe-area.sh com.claudesk.companion.debug "Typing the prompt"` passes, run while a seeded run is mid-way: the strip's progress row and Stop sit inside the safe area.
  - CLI: `bash probes/test-check-probes.sh` passes, including a `probes/m4wp4/test-drive-textrun.sh` self-test (stub `adb`: refuses the release package, aborts when the start line is missing).
  **Alignment questions:**
  - Strip copy and placement in action: `Typing the prompt — 340/1500` with **Stop** on the strip's button slot (the screenshot is captured mid-run). Is this where you want progress and Stop while a prompt types?
  - (decision) What a stopped run leaves on the strip. My default: a notice `Stopped after N of M keys — the rest wasn't sent`, cleared by the next input. A drop reads `Link dropped after N of M keys — the rest wasn't sent`. Build note: "keys", not "characters", because an Option-layer character (é) takes two keys, so a count of characters would be wrong.
  - [x] P2.1 `ConnectionStrip`: while `HidHub.textRun` is non-null, show `Typing the prompt — n/N` and a **Stop** button (`HidHub.stopTextRun()`), in place of the contextual button. On finish, show the stopped / dropped notice. Repeat `HidHub.DRY_RUN_BANNER` as before.  <!-- status: done -->
  - [x] P2.2 Debug seed `--ei textRunDemo N` in `src/debug` (`CompanionDebugExtras`; the release twin does nothing): builds N characters of generated ASCII text containing a marker word, and calls `HidHub.sendTextRun`.  <!-- status: done -->
  - [x] P2.3 `probes/m4wp4/drive-textrun.sh dry`: debug app only, banner-gated, phone-clock log marks, mid-run assertions from `adb logcat -d`, `install_if_changed` with a timeout. Plus `test-drive-textrun.sh`, wired into `probes/test-check-probes.sh`, and the Stop / Companion labels in the input-safety pin list if they need it.  <!-- status: done -->
  - [x] verify-auto  <!-- status: done -->
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, `verify-auto: OK` (ktlint, lint, unit tests, assembleDebug, manifest guard OK, input-safety pins: 9 scripts, 7 HID-button scripts, OK, so the new driver passes the pins)
    — evidence: `bash probes/test-check-probes.sh` → `83 passed, 0 failed` (includes the new `m4wp4: test-drive-textrun.sh`, 15/15: progress parser, release app refused before any adb call, every seed with `--ez hidDryRun true`, no raw input, exit trap turns the dry run off)
    — evidence: StripViewTest 10/10 (new: count + Stop over every state, typing notice not repeated), HidHubTest 36/36 (new: 1 Hz count with the last key always shown, stop/drop notices with counts cleared by the next key or gesture, full run clears the typing notice, a newer notice left alone)
    — evidence: `bash -n drive-textrun.sh`, `py_compile strip_text.py`, `compileReleaseKotlin` (the release twin of the debug extras) → all exit 0
  - [x] verify-self  <!-- status: done (run 1: 3/4 PASS, the post-Stop notice missing in the Off state → in-place fix; run 2, fresh runner: all PASS) -->
    - [x] gate + input-safety pins — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, `check-adb-input-safety: 9 input-sending script(s) checked, 7 HID-button script(s) / OK`
    - [x] device driver (state-changing, phone, dry run) — evidence: `bash probes/m4wp4/drive-textrun.sh dry com.claudesk.companion.debug …/textrun2` → exit 0, `0 failure(s)`. Start `HID dry-run: text: 1500 keys`; progress `Typing the prompt — 123/1500` → 484, with Stop; Workspace 1 mid-run → `HID input refused (typing the prompt, 1 items)` + `companion key=agent1 refused`, no dry-run send; Stop → `HID dry-run: text: stopped 1126/1500`; after Stop, no progress line and no Stop, and the notice `Stopped after 1126 of 1500 keys — the rest wasn't sent`; full run `typed 200/200`; the marker word appears in none of the 14 log lines
    - [x] safe area mid-run — evidence: the driver's `check-ui-safe-area.sh` → `checked 94 node(s) … against safe area y 121-2337 (screen 1080x2400) / OK`
    - [x] guard self-tests — evidence: `bash probes/test-check-probes.sh` → `83 passed, 0 failed` (includes m4wp4 15/15; the driver returns before any tap when the start line is missing, `dry()`'s seed check)
    - [x] align: strip copy and placement mid-run — evidence: `/private/tmp/claude-501/s/544806880951/scratchpad/textrun2/strip-midrun.png` (`Typing the prompt — 203/1500` · Stop · Mac, in the strip under Dictate)
    - [x] align (decision): stop notice — evidence: `/private/tmp/claude-501/s/544806880951/scratchpad/textrun2/strip-after-stop.png` (`Off — keyboard link stopped` / `Stopped after 1126 of 1500 keys — the rest wasn't sent` · Connect · Mac)
  - [ ] verify-human  <!-- status: NOT-STARTED -->
  - [ ] verify-codify  <!-- status: NOT-STARTED -->

**Out of scope:**
- `ClaudeskActions.deliverText` and the Deliver key are WP5's, built on `sendTextRun`.
- A greenlit real run on the Mac is optional and rides with WP5's verify-human (WBS 4.3).

## Current Node
- **Path:** Feature > Phase 2 > verify-human
- **Active scope:** Phase 2 verify-human
- **Blocked:** none
- **Unvisited:** Phase 2 verify-codify, then ship
- **Open discoveries:** none
- **Build notes (Phase 2):**
  - The strip's count moves at most once a second (`HidHub.PROGRESS_EVERY_MS`) and always on the last key. At 40 updates a second the screen would never go idle for a `uiautomator dump`, and the operator gains nothing from it.
  - The run-end notice is cleared by the next key or trackpad gesture, or by a new run; a newer notice is left alone.
  - The driver doesn't install the APK itself, matching the m4wp3 driver: it needs the debug build installed (`./gradlew installDebug` ran first, as the outcome declares). The plan's `install_if_changed` was dropped.
  - The safe-area check runs inside the driver, mid-run, with "Stop" as the expected text.
- **Build notes (Phase 1):** `KeyLink` replaces `SecretLink`, which stays as a typealias, so M3's code and tests read unchanged. A cancel is checked before each key's press (after the previous release), so no key is ever left held and no extra all-up report is needed (the plan's P1.1 allowed for one). `HidHub`'s one in-flight slot holds either kind of run. Input refusal now comes before the dry-run log for both kinds (the secret's dry run is instant, so it can't be in flight then). `TextResult.Typed(0)` is reported at once when nothing is typable.

## Test Triage — HidHubTest "during a dry-run text run the trackpad and the password are refused too"
Classification: code regression against the plan (the new test is correct; Phase 1 code missed a case): P1.4 says the pointer refuses while a text run types "dry run included", but `openPointerSink` built a dry-run sink that always reported ready, so a gesture during a dry-run text run logged as a dry-run send
Confidence: high
Evidence: `HubPointerSink.ready = dryRun || linkReady()`, and `HidHub.openPointerSink` passed `dryRun = debugDryRun` regardless of a run in flight
Action: auto-fixed in codify: `dryRun = debugDryRun && busy() == null`, so a gesture that starts during a run takes the real path and is refused (log + `Typing the prompt` notice); re-ran the tests

## Discoveries
[SHORTCUT-2026-12-16] P2.1 (verify-self) — the Off state (Disconnect, and the driver's `hidDisconnect`) dropped every notice, so a run cut by Disconnect said nothing about the unsent rest. Extended P2.1's `stripView`: Off keeps a run's stop or drop notice (`HidHub.isRunEndNotice`), with a StripViewTest case, and the driver saves its two screenshots. Re-verified by a freshly spawned runner: the driver exits 0.
[CODIFY-FIX-2026-12-16] Phase 1 — the dry-run pointer sink ignored an in-flight text run (found while codifying; fixed in place, test added). Not a verify-human item: zero leaves, and the fix only brings the code in line with P1.4's stated behaviour.
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->
