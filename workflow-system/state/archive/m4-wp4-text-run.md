---
drive_mode: autopilot
---

# Feature: M4 WP4 — `HidItem.TextRun`: long text as one stoppable item

**Workflow:** feature
**State:** Completed 2026-12-16 (finalized)
**Created:** 2026-12-16
**WBS:** `workflow-system/product/wbs.md` → WP4 (size S). **Design:** `arch.md` → "Milestone 4 design detail" → `HidItem.TextRun`.

## Problem Statement

`HidHub.sendText` queues one `Key` item per character. That suits Gboard's per-keystroke commits, but WP5's dictated prompts run to thousands of characters (about 24 ms each at M2's timing: roughly 15 s for a median prompt, up to 3 min for the longest). Such a prompt must type as **one queue item**:
- with progress and a **Stop**;
- refusing other input while it types ("Typing the prompt — nothing else sent");
- stopping at the first failed `sendReport`;
- finishing exactly once.

The way to get there: generalize `SecretRun`'s loop into a shared `KeyRun` and type `HidItem.TextRun` on it, at WP1's **0 ms** text pace. The stored-password path (`HidItem.Secret`) must behave exactly as before: same 40 ms pace, zeroing, result types and refusal, and M3's `SecretRunTest` passes without changes. No third-party dependency: the probe this feature depends on (WP1) is complete.

[Updated 2026-12-16: the operator rejected the strip's progress line and Stop at Phase 2's verify-human ("I want a near-streaming experience"; they had said so on 2026-12-15, but it sat in the backlog). M4 dictation is now near-streaming across arch, the WBS, the roadmap, the vision and CLAUDE.md: each dictated **segment** is one short `TextRun`, the operator reads it on the Mac, and Dictate is the one control. So WP4 delivers the run (refusal, cancel for WP5's own use, the drop notice, the paced dry run) with **no progress or Stop UI**; the progress flow and `stopTextRun()` stay as API for WP5.]

**Inputs carried in:**
- **Near-streaming (decided; was backlog SURFACE-2026-12-15-M4-DICTATION-STREAM-TO-PROMPT, resolved 2026-12-16).** Text runs come back-to-back, one per segment, and a second run arriving while one types is refused. So `sendTextRun` stays cheap and each run has a result callback: WP5 chains the next segment from the phone side when the previous one finishes. No HID-side queue of runs (no buffering).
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

- [x] Phase 2: run-end notices, debug seed, on-device dry-run check (no progress/Stop UI)  <!-- back-loop F12 from verify-human, 2026-12-16, resolved -->
  **Relevance check (before Phase 2):** all four yes (WP5 builds on it; WBS/arch unchanged at the time; feasible; no better alternative). **Verdict:** proceed. **Re-check after the F12 back-loop:** requirements changed (near-streaming), solution still feasible, scope shrinks: proceed with the revised outcomes below.
  **Observable outcomes:**
  - CLI: `./scripts/verify-auto.sh` exits 0, and the new driver passes `scripts/check-adb-input-safety.sh`'s pins (sources `lib-adb-guard.sh`, `guard` before every touch, `dry_tap` only, no `input text` / `keyevent`).
  - CLI (state-changing, phone: installs the debug APK, turns the debug dry run on, then off on exit): `bash probes/m4wp4/drive-textrun.sh dry com.claudesk.companion.debug <out>` on the unlocked Pixel exits 0, asserting:
    - **Start:** `HID dry-run: text: 600 keys` after the `--ez hidDryRun true --ei textRunDemo 600` start;
    - **No progress UI:** mid-run, no `Typing the prompt — n/N` node and no `Stop` on screen;
    - **Refusal:** a `dry_tap` on Workspace 1 mid-run logs `HID input refused (typing the prompt` and no dry-run send (the strip's notice is unit-tested: the driver runs Off, which shows only a run's stop/drop notice; see SHORTCUT below);
    - **Ends by itself:** `HID dry-run: text: typed 600/600`;
    - **Input flows again:** Workspace 1 then logs one dry-run send;
    - **Hygiene:** no log line holds the seed's marker word.
  - CLI: `bash probes/test-check-probes.sh` passes, including `probes/m4wp4/test-drive-textrun.sh` (release app refused before any adb call; every seed with the dry run on; no raw input; exit trap turns the dry run off).
  - CLI: unit tests: StripViewTest (Off keeps a run's stop/drop notice, and only that) and HidHubTest (stop/drop notices with counts, cleared by the next key or gesture; a full run clears the typing notice).
  **Alignment questions:**
  - none (the visible behaviour is the existing refusal notice; WP5's verify-human judges the streaming feel)
  - [x] P2.1 Strip: ~~progress line + Stop~~ **removed after the F12 back-loop** (operator, 2026-12-16: near-streaming). Kept: the run-end notices (`Stopped/Link dropped after N of M keys — the rest wasn't sent`), cleared by the next input, and kept in the Off state (`HidHub.isRunEndNotice`; a Disconnect mid-segment cuts the run).  <!-- status: done -->
  - [x] P2.2 Debug seed `--ei textRunDemo N` in `src/debug` (`CompanionDebugExtras`; the release twin does nothing): N characters of generated ASCII with a marker word, dry run only (refused and logged otherwise), consumed from the intent.  <!-- status: done -->
  - [x] P2.3 `probes/m4wp4/drive-textrun.sh dry` (revised for near-streaming) + `test-drive-textrun.sh`, wired into `probes/test-check-probes.sh`.  <!-- status: done -->
  - [x] verify-auto  <!-- status: done (after the back-loop) -->
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, `verify-auto: OK` (ktlint, lint, unit tests incl. StripViewTest 10/10 and HidHubTest 36/36, assembleDebug, manifest guard OK, input-safety pins 9 scripts OK)
    — evidence: `bash probes/test-check-probes.sh` → `83 passed, 0 failed` (m4wp4 self-test 15/15 on the revised driver)
    — evidence: `grep -rn "StripAction.Stop|typingProgress" app/src` → no matches (progress/Stop UI fully removed)
  - [x] verify-self  <!-- status: done (after the back-loop: run 1 failed only the strip-notice check, an Off-state test artifact → SHORTCUT; run 2 by a fresh runner: all PASS) -->
    - [x] device driver (state-changing, phone, dry run) — evidence: `bash probes/m4wp4/drive-textrun.sh dry com.claudesk.companion.debug …/textrun4` → exit 0, `0 failure(s)`. Start `text: 600 keys`; mid-run no `Typing the prompt — n/N` and no Stop; Workspace 1 mid-run → `HID input refused (typing the prompt, 1 items)`, no send; `typed 600/600`; then Workspace 1 → `HID dry-run: 1 items (… chords=1 …)`; the marker word appears in none of the 10 log lines; exit trap `hidDryRun=off`
    - [x] driver guards — evidence: `test-drive-textrun.sh` → 15/15; `check-adb-input-safety.sh` → 9 scripts OK; the full guard runner was green at verify-auto (83/83)
    - [x] unit tests — evidence: StripViewTest 11/11, including "with the link on, the strip shows the refusal while a text run types" and "Off keeps a text run's stop or drop notice, and only that"; HidHubTest 36/36 (stop/drop notices with counts cleared by the next input; a full run clears the typing notice)
  - [x] verify-human — re-entry: both earlier leaves resolved by the near-streaming revision; zero new admissible leaves (F11)  <!-- status: done; autopilot auto-advance, digest printed with the WP5 defaults as Assumed -->
    - [x] P2.verify-human.1: strip copy + placement of progress and Stop — **rejected** (operator, 2026-12-16): no progress, no Stop; near-streaming. Resolved by removing them (P2.1) and revising arch/WBS/roadmap/vision/CLAUDE.md.
    - [x] P2.verify-human.2: (decision) the stop/drop notice — superseded with .1. The drop notice stays (a link drop mid-segment is real); "Stopped …" fires only if WP5 cancels a run.
  - [x] verify-codify  <!-- status: done -->
    Test scope: full — last phase
    — evidence: the gap was the debug seed's own guard (`textRunDemo` refused with the dry run off), which has no JVM path (src/debug, Android `Intent`). The device driver now checks it with the HID service stopped in the same start: `drive-textrun.sh dry … textrun5` → exit 0, 7/7 incl. "seed guard: with the dry run off, textRunDemo is refused and no run starts". The self-test pin was updated (see Test Triage): 16/16, incl. a negative case
    — evidence (full): `zsh -lc './scripts/verify-auto.sh'` → exit 0, 4 s, 706 unit tests; `bash probes/test-check-probes.sh` → exit 0, `83 passed, 0 failed`, 232 s (runtimes.md updated)
    — integration boundary: the strip (`ConnectionStrip` / `stripView`) is covered by StripViewTest (11, incl. the Off state and the refusal with the link on); the hub's existing entry points by HidHubTest (36); the device path by the driver
  **History (first Phase 2 pass, before the back-loop):** verify-auto green (e8e25af); verify-self run 1 found the Off state hid the stop notice → in-place fix (aa677cd); run 2 all PASS, with screenshots of the progress line and Stop that the operator then rejected.

**Out of scope:**
- `ClaudeskActions.deliverText` and the Deliver key are WP5's, built on `sendTextRun`.
- A greenlit real run on the Mac is optional and rides with WP5's verify-human (WBS 4.3).
- Any progress or Stop UI (operator, 2026-12-16: near-streaming; Dictate is the one control).

## Current Node
- **Path:** Feature > done (archived)
- **Active scope:** none
- **Blocked:** none
- **Unvisited:** session-reflect
- **Open discoveries:** none
- **Build notes (Phase 2):** `textRun`'s count moves at most once a second (no screen shows it now). The run-end notice clears on the next key, gesture or run, and a newer notice is left alone. The driver needs the debug build installed (`./gradlew installDebug`); it doesn't install anything itself.
- **Build notes (Phase 1):** `KeyLink` replaces `SecretLink`, which stays as a typealias, so M3's code and tests read unchanged. A cancel is checked before each key's press (after the previous release), so no key is ever left held and no extra all-up report is needed (the plan's P1.1 allowed for one). `HidHub`'s one in-flight slot holds either kind of run. Input refusal now comes before the dry-run log for both kinds (the secret's dry run is instant, so it can't be in flight then). `TextResult.Typed(0)` is reported at once when nothing is typable.

## Test Triage — HidHubTest "during a dry-run text run the trackpad and the password are refused too"
Classification: code regression against the plan (the new test is correct; Phase 1 code missed a case): P1.4 says the pointer refuses while a text run types "dry run included", but `openPointerSink` built a dry-run sink that always reported ready, so a gesture during a dry-run text run logged as a dry-run send
Confidence: high
Evidence: `HubPointerSink.ready = dryRun || linkReady()`, and `HidHub.openPointerSink` passed `dryRun = debugDryRun` regardless of a run in flight
Action: auto-fixed in codify: `dryRun = debugDryRun && busy() == null`, so a gesture that starts during a run takes the real path and is refused (log + `Typing the prompt` notice); re-ran the tests

## Test Triage — test-drive-textrun.sh "every textRunDemo start also passes --ez hidDryRun true"
Classification: obsolete test, superseded on purpose (not a failure: changed ahead of a deliberate new driver check)
Confidence: high
Evidence: codify adds a driver check that the seed is refused with the dry run off (`--ez hidDryRun false --ez hidDisconnect true --ei textRunDemo 50` → `companion textRunDemo refused (dry run off)`); the old pin forbade any seed without the dry run
Action: the pin now allows a seed with the dry run off only when the same start stops the HID service (`--ez hidDisconnect true`), so even a broken guard couldn't reach the Mac; added a negative case (a seed with neither flag is caught)

## Code-Quality Review — m4-wp4-text-run (2026-12-16, a32b77e..0b5d015)

### Strengths
- `KeyRun` is a real extraction: the secret path is unchanged (zeroing, stop at the first failed send, 40 ms, masking), and `SecretRunTest` passes untouched.
- `HidItem.TextRun` copies `Secret`'s guarantees (compared by identity, redacted, finishes once, a `finally` backstop). The `onProgress` guard stops an expired run's loop from overwriting a later run.
- One `runInFlight` slot under one lock; callbacks fire outside it; the refusal says which run.
- No text in logs, checked by a marker word (`zebrafinch`) in both the driver and HidHubTest.
- The driver follows the shell and adb rules (no `grep -q` pipe, phone-clock marks, `logcat -d`, `dry_tap` only, the release app refused before any adb call).

### Issues
**CRITICAL**
- [hid/HidHub.kt `openPointerSink`] `dryRun = debugDryRun && busy() == null` is decided once, at the gesture's start. A gesture that starts during a dry-run text run takes the real path. If the run ends while the finger is still down, `linkReady()` turns true and `deliver()` queues **real** pointer reports (`deliver()` never checks `debugDryRun`), so pointer motion can reach the shared Mac during a dry run. The HidHubTest case closes the sink before the run ends. — breaks the dry run's "nothing reaches the Mac" guarantee.

**MAJOR**
- [hid/HidHub.kt `textRun` / `TextRunProgress` / 1 Hz throttle] The progress `StateFlow` has no consumer and none planned under near-streaming (Dictation chains from `onResult`). Keeping `stopTextRun()` is sound (arch names its callers); the progress flow is speculative machinery in the hub. — adds code to maintain for a rejected UI.

**MINOR**
- [TextRunner.kt / HidItem.kt / HidHub.kt KDoc] Comments still describe the removed Stop/progress UI.
- [probes/m4wp4/strip_text.py + `progress()`] The parser only checks that a line no code can produce is absent: a check that can't fail.
- [HidHub.kt `isRunEndNotice`] Recognises a notice by its wording (prefix), so the Off-state rule depends on that wording.
- [HidHub.kt `sendTextRun`] `noteUntypable` runs before the refusal, so a refused run still logs and sets the untypable notice.
- [HidHub.kt expiry] An expired text run reports `NotRunning(total)` (sent = 0) even if some keys were typed; the contract should say "unknown progress" so WP5 doesn't resend.
- [HidHubTest dry-run tests] An unsynchronized `logged` list is read across threads, waiting on `Thread.sleep(50)`: could be flaky.

### Assessment
The core is well built; the flaw is where the dry run meets a text run (the 2bb614a fix switched the sink to the real path). Refactor before WP5 adds more dry-run checks. Keep the cancel API; drop the unused progress flow; clean up the stale Stop/progress wording and the parser that can't fail.

### If you disagree
Mark a finding `[DISMISSED]` here before `feature-finalize` archives the WIP.

### Refactor (F40, 2026-12-16)
- **CRITICAL, fixed:** `HidHub.deliver` never queues during a dry run (`if (debugDryRun) return SendOutcome.DryRun`), so a trackpad gesture that outlives a dry-run text run sends nothing. New HidHubTest "a trackpad gesture that outlives a dry-run text run still sends nothing": red with the guard removed, green with it.
- **MAJOR, fixed:** removed the unused progress flow (`HidHub.textRun`, `TextRunProgress`, the 1 Hz throttle, `TextRun.onProgress`); kept `stopTextRun()` (arch names its callers).
- **MINORs, fixed:** stale Stop/progress KDoc (TextRunner, HidItem, HidHub); `strip_text.py` and its fixtures removed (the driver checks only "no Stop"); `noteUntypable` only for an accepted run; `TextResult.NotRunning` documents "sent unknown at the deadline, don't resend"; HidHubTest's log capture is a CopyOnWriteArrayList with a polling wait instead of `Thread.sleep(50)`.
- **MINOR, backlogged:** the run-end notice recognised by its wording (SURFACE-2026-12-16-QUALITY-RUN-END-NOTICE-BY-PREFIX).
- **Re-verified:** `verify-auto.sh` OK; HidHubTest 36, TextRunTest 11, KeyRunTest 7, SecretRunTest 11, StripViewTest 11, all green; `test-drive-textrun.sh` 9/9; the device driver `drive-textrun.sh dry` → 7/7 on the reinstalled debug build.

## Ship (2026-12-16)
- Cleanup: no scratch files in the repo, no TODO/FIXME/debug logging added (`git diff a32b77e -- app probes`).
- Full suite: reused the last-phase codify run (`Test scope: full — last phase`: verify-auto 706 unit tests OK, guard self-tests 83/83); the linters and gate re-run at ship → `verify-auto: OK`.
- Release: local `main`, no remote (sideloaded app; nothing to push). Not a release build: WP6 installs the release app.

## Test Triage — refactor (F40): HidHubTest / TextRunTest progress assertions
Classification: obsolete tests, superseded on purpose (the review's MAJOR removed the unused `HidHub.textRun` progress flow, `TextRunProgress`, the 1 Hz throttle and `TextRun.onProgress`)
Confidence: high
Evidence: the assertions read `HidHub.textRun` / `PROGRESS_EVERY_MS` / `onProgress`, which no longer exist; the behaviour they pinned (a count for a UI) was rejected by the operator
Action: removed those assertions and the throttle test; `KeyRunTest` still pins per-key progress inside the loop (it feeds `sent` for the `finally` backstop). Added a test for the CRITICAL (a gesture that outlives a dry-run text run sends nothing) and made the dry-run log capture thread-safe (CopyOnWriteArrayList + polling instead of `Thread.sleep(50)`)

## Discoveries
[SHORTCUT-2026-12-16] P2.3 (verify-self, after the back-loop) — the driver checked the strip's "Typing the prompt — nothing else sent" mid-run, but it runs with the HID service stopped (Off), and Off shows only a run's stop/drop notice. In real use a run needs the link on, so this was a test artifact, not a product bug. The two strip-notice checks were dropped from the driver (the refusal is asserted by its log line; the notice by HidHubTest/StripViewTest), the outcome text was updated, and a freshly spawned runner re-verified.
[SHORTCUT-2026-12-16] P2.1 (verify-self) — the Off state (Disconnect, and the driver's `hidDisconnect`) dropped every notice, so a run cut by Disconnect said nothing about the unsent rest. Extended P2.1's `stripView`: Off keeps a run's stop or drop notice (`HidHub.isRunEndNotice`), with a StripViewTest case, and the driver saves its two screenshots. Re-verified by a freshly spawned runner: the driver exits 0.
[CODIFY-FIX-2026-12-16] Phase 1 — the dry-run pointer sink ignored an in-flight text run (found while codifying; fixed in place, test added). Not a verify-human item: zero leaves, and the fix only brings the code in line with P1.4's stated behaviour.
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->

## Retrospect
- **What changed in our understanding:** the run is one segment, not a whole prompt. Near-streaming makes text runs short and back-to-back, so the progress line and Stop the plan built for a 3-minute delivery had no job. The operator had said so on 2026-12-15 (and a design prior recorded it), but it sat in the backlog as "decide at WP5's spec".
- **Assumptions that held:** `KeyRun` could be extracted with the secret path untouched (SecretRunTest unchanged throughout); one run slot covers both kinds of run; a paced dry run against a link that sends nothing makes refusal and cancel drivable on the phone without touching the Mac.
- **Assumptions that were wrong:** (1) that a correction parked for a later WP's spec would be safe to build around: it cost a built-then-removed UI and a frustrated operator, and the docs now carry the decision (memory `propagate-design-corrections-immediately`). (2) That switching a dry-run gesture to the real path during a run was a safe way to refuse it: the review found it could send real reports once the run ended mid-gesture (fixed: `deliver` never queues in a dry run). (3) That the driver could read strip notices: it runs with the HID service stopped (Off), which shows only a run's stop/drop notice.
- **Approach delta:** Phase 2 was rebuilt after the operator's rejection (no progress/Stop; the plan docs revised across arch/WBS/roadmap/vision/CLAUDE.md); the progress flow was removed at review; the Off state keeps a run's end notice (a Disconnect mid-segment cuts the run); the driver checks refusal by log and the seed's own dry-run-only guard.

## Closure
> **Feature complete:** M4 WP4 `HidItem.TextRun` has shipped. A dictated segment now types on the Mac as one stoppable item that nothing can interleave with, refuses other keys while it types, and says so on the strip if the link drops mid-segment. Verify it with `bash probes/m4wp4/drive-textrun.sh dry com.claudesk.companion.debug <out>` (dry run, nothing reaches the Mac); WP5's dictation builds on it.

Requester = operator — closure notice for self-record.
