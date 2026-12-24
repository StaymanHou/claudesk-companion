---
drive_mode: autopilot
---

# Feature: M2 WP2 — Probe: the soft-keyboard bridge with Gboard on the Pixel

**Workflow:** feature
**State:** Completed 2026-12-09 (shipped 3b78b2f)
**Created:** 2026-12-09

## Problem Statement
Keyboard mode (WP4) has to forward every soft-keyboard keystroke to the Mac with no local text buffer: the Mac's focused field is the document. Gboard writes text through the editor's `InputConnection` (`commitText`, composing, `deleteSurroundingText`) rather than key events, so design A takes over that connection with our own `HidInputConnection`, built on Compose's `PlatformTextInputModifierNode` → `establishTextInputSession` → `createInputConnection`. It uses the flags `TYPE_CLASS_TEXT | NO_SUGGESTIONS | VISIBLE_PASSWORD`, no `CAP_SENTENCES`, and `IME_FLAG_NO_PERSONALIZED_LEARNING | NO_EXTRACT_UI` (arch → "KeyboardMode: the soft-keyboard bridge"). Nobody knows yet what Gboard actually calls per keystroke under these flags: whether it composes or auto-corrects anyway, and whether Backspace on an empty editor sends anything at all (research: LOW confidence, forum folklore). This probe builds the bridge with logging only (no HID; WP3 owns `HidService`), runs the WBS keystroke list on the Pixel, and records a call-log table and a verdict in `probes.md` §M2 WP2: **design A works**, or **fall back to B** (a diffed `BasicTextField`). The bridge code is kept for WP4. Timebox: half a day. No 3rd-party service: Gboard's behaviour *is* the probe's subject, and the platform APIs need no account or network.

## Work Tree

- [x] Phase 1: The logging bridge in the app
  **Observable outcomes:**
  - CLI: `zsh -lc './scripts/verify-auto.sh'` exits 0. New JVM tests cover the pure pieces: the `ImeCall` log-line formatter (every call kind, with arguments; control characters escaped, e.g. `\n`, so one call is one log line) and the `EditorInfo` flag builder (exact `inputType` and `imeOptions` bits: `CAP_*` and `AUTO_CORRECT` absent).
  - CLI: the merged-manifest permission guard still passes (no new permission: the probe needs none).
  - CLI (state-changing: installs the debug build on the Pixel): `zsh -lc './gradlew installDebug'` exits 0. `am start -n com.claudesk.companion.debug/com.claudesk.companion.MainActivity`, then a tap on the "Type here" surface brings Gboard up: `dumpsys input_method | grep -E 'mInputShown|mServedView'` shows the IME shown for our window.
  - CLI: on that tap, `adb logcat -d -s 'Companion:*'` contains one `IME session start` line naming the `EditorInfo` (`inputType=0x…`, `imeOptions=0x…`) with the exact values the flag builder's unit test pins.
  - CLI: a Gboard key tap driven by the agent (`adb shell input tap <x> <y>` on Gboard's `a` key, its position read from a `uiautomator dump` or a screenshot) produces at least one `IME …` logcat line (e.g. `commitText("a", 1)` or `setComposingText(…)`), proving the connection is ours and logging.
  - CLI: `scripts/check-ui-safe-area.sh com.claudesk.companion.debug "Type here"` exits 0 with the app in front (the phone unlocked; `isKeyguardShowing=false`).
  - CLI: `grep -rn 'Log\.' app/src/main/java/com/claudesk/companion/ui/keyboard/` shows only the `Companion` tag (`AppInfo.LOG_TAG`), and no log line can carry a Mac address (none is known to this code).
  **Alignment questions:**
  - "Type here" surface in action (a screenshot of the Keyboard & mouse mode with Gboard up): fine as a probe surface? It's the seed of WP4's typing area, and the final layout (modifier row, trackpoint) comes in WP4/WP5. *(decision: the surface shows no echo of typed text, per `input-device-first` and "no local text"; only a small "last IME call" readout for the probe.)*
  - [x] P1.1 `ui/keyboard/ImeCall.kt` (pure): a sealed type for every `InputConnection` call the bridge receives (commitText, setComposingText, setComposingRegion, finishComposingText, deleteSurroundingText, deleteSurroundingTextInCodePoints, sendKeyEvent, performEditorAction, commitCompletion, commitCorrection, setSelection, getTextBeforeCursor/AfterCursor/SelectedText, getExtractedText, beginBatchEdit/endBatchEdit, performContextMenuAction, commitContent, performPrivateCommand, clearMetaKeyStates, requestCursorUpdates, reportFullscreenMode, closeConnection, and a catch-all for the rest) with a `logLine()` formatter. Unit tests.  <!-- status: done -->
  - [x] P1.2 `ui/keyboard/EditorFlags.kt` (pure): builds the arch's `inputType` / `imeOptions` values. Unit tests pin the exact bits.  <!-- status: done -->
  - [x] P1.3 `ui/keyboard/HidInputConnection.kt`: an `InputConnection` that keeps no local text, reports every call to an `ImeCallSink` (Phase 1: a logcat sink under tag `Companion`), and answers the getters with an empty editor by default. A probe switch (`emptySentinel`, off by default) makes the getters report a one-character sentinel before the cursor, for WP2.3. The sink interface is the seam WP4 swaps for `HidService`.  <!-- status: done -->
  - [x] P1.4 `ui/keyboard/HidTextInput.kt`: a `Modifier` element + `PlatformTextInputModifierNode` (focusable; a tap focuses it and starts `establishTextInputSession { startInputMethod(request) }`, whose `createInputConnection(EditorInfo)` fills `EditorInfo` from `EditorFlags` and returns `HidInputConnection`). It logs `IME session start` / `IME session end`.  <!-- status: done -->
  - [x] P1.5 Keyboard & mouse mode: replace the placeholder with a "Type here" surface using the modifier, a "last IME call" readout, and a debug-only "Empty-editor sentinel" toggle. No `imePadding()` stacked on top of Scaffold's safe-drawing insets.  <!-- status: done -->
  - [x] verify-auto  <!-- status: done -->
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, `verify-auto: OK` (ktlint, lint with warnings as errors, unit tests, assembleDebug, merged-manifest guard `checked 1 requested permission(s)`)
    — evidence: `EditorFlagsTest` 3/3 pass and `ImeCallTest` 6/6 pass (`app/build/test-results/testDebugUnitTest/`)
    — evidence: lint report: 2 × `ModifierNodeInspectableProperties`, severity Hint (layout-inspector nicety, not a warning)
  - [x] verify-self  <!-- status: done (runner subagent, 2026-12-09) -->
    - [x] gate + unit tests — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, `verify-auto: OK`; EditorFlagsTest 3/3 and ImeCallTest 6/6 (every `ImeCall` kind; control-char escaping; INPUT_TYPE 0x80091 with the CAP/AUTO_CORRECT/MULTI_LINE mask 0; IME_OPTIONS 0x11000001)
    - [x] permission guard — evidence: `checked 1 requested permission(s) … OK`; aapt2: only the AndroidX `…DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, no INTERNET
    - [x] install + IME shown for our window — evidence: `./gradlew installDebug` → exit 0; after the tap `dumpsys input_method`: `mInputShown=true`, `mImeWindowVis=3`, `hasVisibleConnection=true`, `mServedView=AndroidComposeView`, `curEditorInfo` package `com.claudesk.companion.debug`
    - [x] `IME session start` with the pinned flags — evidence: logcat `IME session start inputType=0x80091 imeOptions=0x11000001 sentinel=off` ×2 then `closeConnection()` (the framework creates the connection twice; both carry the pinned values)
    - [x] Gboard key tap logged — evidence: `adb shell input tap 111 1917` (Gboard `a`) → `IME commitText("a", 1)`, `IME -> updateSelection(0, 0)`; the on-screen readout updated
    - [x] safe-area guard — evidence: fresh launch, `check-ui-safe-area.sh … "Type here"` → exit 0 (7 nodes, safe area y 121-2337); IME up with "Typing goes to the Mac" → exit 0
    - [x] logging only under `Companion`, no Mac address — evidence: one call site `KeyboardMode.kt:57 Log.d(AppInfo.LOG_TAG, "IME $line")`; no bluetooth/address references in `ui/keyboard/`
    - [x] align: "Type here" surface as the probe surface — evidence: /private/tmp/claude-501/s/644259757628/scratchpad/v-ime-up.png (Gboard up), /private/tmp/claude-501/s/644259757628/scratchpad/v-after-a.png (after `a`: no echo, only the readout)
    - [x] After Back hides Gboard the box stays focused, so its label still reads "Typing goes to the Mac" (a tap brings the keyboard back). Cosmetic; accepted at P1.verify-human.2.
  - [x] verify-human  <!-- status: done (operator, 2026-12-09) -->
    - [x] P1.verify-human.1 (decision) The "Type here" surface as the probe surface: no echo of typed text, only a "Last IME call" readout. Evidence: v-ime-up.png, v-after-a.png. Operator: yes.
    - [x] P1.verify-human.2 (cosmetic) After Back the label still reads "Typing goes to the Mac". Operator: accept (WP4 rebuilds the surface).
  - [x] verify-codify  <!-- status: done -->
    Test scope: full — suite not long (`./scripts/verify-auto.sh` Last 53s cold, ~5s warm, runtimes.md; plus `bash probes/test-check-probes.sh`)
    — evidence: new `HidInputConnectionTest` 8/8 (batch-once reporting, unbalanced end, sentinel getters, consumed editor actions, closeConnection reset); `zsh -lc './scripts/verify-auto.sh'` → exit 0, `verify-auto: OK`
    — evidence: consuming surface (Keyboard & mouse mode on the Pixel): new `scripts/check-ime-bridge.sh com.claudesk.companion.debug` → exit 0 (`checked 9 IME line(s)`, `OK`): it starts the app, taps "Type here", finds Gboard's `a` key by label in `uiautomator dump --windows` and taps it, then requires the pinned `IME session start` followed by `IME commitText("a", 1)`
    — evidence: `scripts/test-check-ime-bridge.sh` 13/13 (its `--find` / `--check-log` modes), registered in `probes/test-check-probes.sh` → 55 passed, 0 failed

- [x] Phase 2: The Gboard probe run and the verdict
  **Relevance check (before Phase 2):**
  - Requester still needs this: yes — WP2's verdict gates WP4 (critical path).
  - Requirements unchanged: yes — the WBS keystroke list and success criterion stand.
  - Solution still feasible: yes, and easier — `uiautomator dump --windows` lists Gboard's keys by label, so P2.1 drives them by name (`check-ime-bridge.sh --find`), not by screenshot coordinates.
  - No superior alternative discovered: yes — Phase 1's first reads (`a` → `commitText`, empty Backspace → `KEYCODE_DEL`) favour design A; the probe confirms or refutes across the list.
  **Verdict:** proceed
  **Observable outcomes:**
  - CLI: an agent-driven run with Gboard on the Pixel (taps, long-presses and multi-point motion events through `adb shell input tap|swipe|motionevent` on Gboard key positions read from `uiautomator dump`/screenshots), with logcat captured to `probes/m2wp2/calls-<date>.log`, covers: letters, digits, symbols (via the `?123` layer), space, Backspace with text, Backspace on an empty editor, Enter, a long-press alternate (é), an emoji, and a glide word. Each keystroke in the run is bracketed by a `MARK <keystroke>` log line that the driver writes (`adb shell log -t Companion …`), so the table can be built from the log rather than from memory.
  - CLI: the empty-editor Backspace is measured twice: sentinel off, and (if off logs no call) sentinel on. Both results are in the log.
  - CLI: `probes.md` gains `## M2 WP2: Soft-keyboard bridge (Gboard, Pixel 8a)` with a call-log table (keystroke → `InputConnection` calls, drawn from the captured log), the Gboard version (`dumpsys package com.google.android.inputmethod.latin | grep versionName`), whether it composed or auto-corrected anyway, and a `**Verdict:**` line: `design A works` or `fall back to B`, with the reason.
  - CLI: `probes/check-probes.sh --complete m2wp2-p2` exits 0: the section, the table and the verdict line exist; every keystroke in the WBS list has a table row; and every call named in the table appears in the captured log (the table can't claim a call the log never saw).
  - CLI: `probes/check-probes.sh` hygiene passes (no real device or host name in the notes or the log).
  - CLI (only if B wins): arch → "KeyboardMode: the soft-keyboard bridge" names B as the design, with the reason (the P12 SURFACE-IN, small).
  **Alignment questions:**
  - Clipboard paste and a real-hand typing sample: the operator types for a minute or two (a sentence with a typo Gboard would normally fix, one paste from the clipboard bar, and a glide word or two). The agent shows the resulting log rows: do they match what you saw on the phone? (Clipboard paste needs a real clipboard entry, which adb can't set on Android 16+.)
  - Verdict in action: given the table, do you agree with A (or B)? It decides how WP4 is built.
  - [x] P2.1 `probes/m2wp2/drive-gboard.sh`: finds Gboard's key positions (from `uiautomator dump` content descriptions, falling back to the screenshot layout), and drives the keystroke list with `MARK` lines; it saves the log under `probes/m2wp2/`. Every `adb shell` gets `</dev/null`, it honours `ANDROID_SERIAL`, and it refuses to run while `isKeyguardShowing=true`.  <!-- status: done -->
  - [x] P2.2 Run it with the sentinel off. If the empty-editor Backspace logs nothing, run that step again with the sentinel on (WP2.3).  <!-- status: done -->
  - [x] P2.3 (replaced: every keystroke was agent-driven, paste included; see Discoveries) The operator's short typing sample (paste, a typo, glide), captured to the same log with a `MARK operator-sample` bracket.  <!-- status: done -->
  - [x] P2.4 Write `probes.md` §M2 WP2 (the table, the Gboard version, composing/auto-correct, the verdict); extend `probes/check-probes.sh` with the `m2wp2-p2` structure check and the table ↔ log cross-check, plus its self-test in `probes/test-check-probes.sh`.  <!-- status: done -->
  - [x] P2.5 If B wins: arch update. If A wins with the sentinel: record the sentinel as WP4's default in arch → KeyboardMode (one line).  <!-- status: done -->
  - [x] verify-auto  <!-- status: done -->
    — evidence: `bash -n probes/m2wp2/drive-gboard.sh` → exit 0; `shellcheck -S warning` on the driver, `check-ime-bridge.sh` and its self-test → exit 0 (one deliberate word split marked SC2206)
    — evidence: `probes/check-probes.sh --complete m2wp2-p2` → exit 0, `OK` (section, verdict, 11 keystroke rows, table ↔ raw-log cross-check, hygiene of 7 runtime names)
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, `verify-auto: OK` (EditorFlagsTest now 4/4 with the probe-variant test)
  - [x] verify-self  <!-- status: done (three runner passes, 2026-12-09; see SHORTCUT entries) -->
    - [x] agent-driven run covers the WBS list, each step under a MARK — evidence: `probes/m2wp2/calls-2026-12-09.log` (safe, checked driver 16:45–16:51; 20 MARKs per config A/B; usage history: only our app resumed); an independent rerun earlier matched every keystroke step
    - [x] empty-editor Backspace measured fresh, sentinel off and on — evidence: A/B/C `backspace-empty` is each config's first step, before any commit → `sendKeyEvent(DOWN/UP KEYCODE_DEL(67))` in all three
    - [x] probes.md §M2 WP2 table, Gboard version, composing/auto-correct, verdict — evidence: cell-by-cell check vs the log found no wrong call (cosmetic omissions fixed afterwards: B paste/typo cells, the paste method line, the finishComposingText line); `**Verdict:** design A works`
    - [x] `probes/check-probes.sh --complete m2wp2-p2` → exit 0, `OK`; `bash probes/test-check-probes.sh` → 60 passed, 0 failed
    - [x] hygiene — evidence: `probes/check-probes.sh` → OK (7 runtime names); only 😀 and `pasted-probe-<cfg>` in the log
    - [x] arch (only if B wins) — evidence: not triggered; arch says "design A confirmed", fallback "not needed, WP2"
    - [x] driver safety review — evidence: `guard` right before every `input tap` / `motionevent DOWN`; no `input text`/`keyevent`/`keycombination`; only `am start` is our own app; `ProbeClip` is debug-only; `shellcheck` → 0
    - [x] regression on Phase 1's surface — evidence: `./scripts/check-ime-bridge.sh com.claudesk.companion.debug` → exit 0; `check-ui-safe-area.sh … "Type here" "Visible-password variation"` → exit 0 (9 nodes)
    - [x] align: real-hand sample (replaced by agent-driven paste/typo/glide) — evidence: log rows per config (A paste `commitText("pasted-probe-A", 1)`; B typo auto-corrected; B glide `commitText(" hello", 1)`)
    - [x] align: verdict in action — evidence: verdict line + A vs B rows (typo, glide, digits, long-press default, emoji); screenshots /private/tmp/claude-501/s/644259757628/scratchpad/gboard-config-A.png and /private/tmp/claude-501/s/644259757628/scratchpad/gboard-config-B.png
  - [x] verify-human  <!-- status: done (operator, 2026-12-09) -->
    - [x] P2.verify-human.1 (decision) Verdict design A + keep the visible-password variation (key-like: no auto-correct, number row; costs glide + emoji panel) vs drop it (glide + emoji, but auto-correct, suggestions, no number row). Evidence: probes.md §M2 WP2 table; gboard-config-A.png / gboard-config-B.png. Operator: **A** (keep the visible-password variation).
    - [x] P2.verify-human.2 (needs you) Since the guarded run (16:45), has any new "probe" draft appeared in your chat app? Operator: none (consistent with the Settings-search seed as the cause).
  - [x] verify-codify  <!-- status: done -->
    Test scope: full — last phase
    — evidence: `probes/completed-phases` gains `m2wp2-p2`, so `probes/check-probes.sh` now always enforces the section, the 11 keystroke rows, the table ↔ raw-log cross-check, the operator's decision line and the driver-safety checks (no text/key injection, no other app launched, every tap / touch-down directly preceded by `guard`); `probes/check-probes.sh` → OK
    — evidence: `bash probes/test-check-probes.sh` → 64 passed, 0 failed (9 m2wp2-p2 cases: real tree passes; bad verdict, missing row, table call not in the log, missing log, missing operator line, unguarded tap, text injection, another app launched all caught)
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0 (AppInfo 1, EditorFlags 4, HidInputConnection 8, ImeCall 6, Mode 4: all pass); consuming surface: `./scripts/check-ime-bridge.sh com.claudesk.companion.debug` → exit 0 (`checked 9 IME line(s)`)

## Code-Quality Review

**Review — m2-wp2-ime-bridge-probe (ship 3b78b2f, 2026-12-09):** 0 CRITICAL, 2 MAJOR, 3 MINOR. All auto-backlogged per drive_mode=autopilot to `workflow-system/state/backlog-quality-findings.md` § m2-wp2-ime-bridge-probe — 2026-12-09 (pointer in `backlog.md`).

### Strengths
- `ImeCall` makes every `InputConnection` call plain data with a pure, unit-tested `logLine()` (escaping, code points).
- The probe evidence is checked mechanically: the table ↔ raw-log cross-check, with negative self-tests that prove the pins bite.
- The response to the safety incident was structural: a guard before every touch-down, a clear-task relaunch, `ProbeClip`, enforced pins with injected-violation tests.
- Gboard keys are found by accessibility label, never by coordinates; one helper serves the check and the driver.
- The platform quirks WP4 needs are documented where it will read them (fresh connection per call, batch-depth floor, arch KeyboardMode).

### Issues
**CRITICAL**
- (none)

**MAJOR**
- [scripts/check-ime-bridge.sh:104-123] Live taps without the focus guard, and a force-stop relaunch; the safety pins scan only the driver. Same incident class. → SURFACE-2026-12-09-QUALITY-IME-CHECK-UNGUARDED-TAPS (high)
- [ui/keyboard/*] Probe-only flags (sentinel, no-password variant) still threaded through the bridge kept for WP4. → SURFACE-2026-12-09-QUALITY-PROBE-FLAGS-IN-KEPT-BRIDGE

**MINOR**
- [HidInputConnection.kt:72,111] The "edits" header includes informational calls (`commitCorrection`). → SURFACE-2026-12-09-QUALITY-EDITS-SECTION-HEADER
- [ProbeClip.kt, KeyboardMode.kt] Probe hooks in `src/main`, behind a duplicated runtime debuggable check. → SURFACE-2026-12-09-QUALITY-PROBE-HOOKS-IN-MAIN
- [probes/check-probes.sh:277-278] The guard pin only matches the `sh input` prefix. → SURFACE-2026-12-09-QUALITY-GUARD-PIN-PREFIX

### Assessment
The bridge code is small and well-structured, with the `ImeCallSink` seam where WP4 needs it, and the probe infrastructure is unusually disciplined. Two debts: the incident lessons were applied to only one of the two scripts that send real taps (fix before `check-ime-bridge.sh` runs again), and probe-only branches are still threaded through code arch has retired. Both are cheap; neither blocks WP3/WP4.

### If you disagree
Edit this section and mark a finding `[DISMISSED]` before feature-finalize archives the WIP.

## Retrospect
- **What changed in our understanding:** the password-style variation (`VISIBLE_PASSWORD`), not `NO_SUGGESTIONS`, is what keeps Gboard key-like: without it Gboard auto-corrects and shows suggestions anyway, rewriting text it remembers typing even though the editor reports none. Gboard sends Backspace and Enter as key events and Shift as key events too. Every Gboard keystroke, paste included, is agent-drivable (`uiautomator dump --windows` labels the keys).
- **Assumptions that held:** design A (our own `InputConnection`, no local text); no composing under the arch flags; long-press alternates arrive precomposed.
- **Assumptions that were wrong:** the empty-editor Backspace trap (research LOW) didn't occur: no sentinel needed. The plan assumed the operator had to type the paste/glide/long-press sample: the agent drove all of it. And the plan assumed `adb shell input` was a harmless way to seed the clipboard: it typed into another app (the safety incident).
- **Approach delta:** added a debug flag-variant switch (config B) to show the glide/auto-correct trade-off, which became the operator's decision. The probe driver needed several hardening rounds, each caught by a fresh verify-self runner: the logcat ring buffer overflowed, the device shell re-parses `log` arguments, the empty-editor step wasn't fresh, stale UI dumps silently ran B as A, the Settings detour was replaced by `ProbeClip`, and every touch is now focus-guarded. Verify-self re-ran three times via the in-place shortcut.

## Closure
> **Feature complete:** M2 WP2 (soft-keyboard bridge probe) has shipped. Gboard drives our own `InputConnection` key by key under the arch flags (design A), so WP4 builds keyboard mode on `ui/keyboard/` as is. Evidence: `probes.md` §M2 WP2 and `scripts/check-ime-bridge.sh` on the Pixel.

Requester = operator — closure notice for self-record.

## Current Node
- **Path:** Feature > finalized (archived)
- **Active scope:** none
- **Blocked:** none
- **Unvisited:** none (Phase 2 is the last phase)
- **Open discoveries:** SURFACE-2026-12-09-M2-WP4-TYPED-TEXT-IN-LOGCAT; SURFACE-2026-12-09-M6-SESSION-VIA-CLAUDE-APP-REMOTE-CONTROL (operator idea, roadmap)

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->
- [NOTE-2026-12-09] Phase 1 — Default taken (not in the spec/arch): `imeOptions` uses `IME_ACTION_NONE`, so Enter is a plain Return (no Done/Go). Phase 2 records what Gboard sends for Enter under it. Not a SURFACE (bridge-internal).
- [NOTE-2026-12-09] Phase 1 — On the Pixel, `createInputConnection` runs twice per session start and the first connection is closed straight away. Each call now builds its own `HidInputConnection`. WP4 keeps this (no shared connection state).
- [NOTE-2026-12-09] Phase 1 — First on-device read, ahead of Phase 2: Gboard's `a` → `commitText("a", 1)` (no composing); Backspace on the empty editor → `sendKeyEvent(DOWN/UP KEYCODE_DEL)`. Gboard shows its incognito icon (no personalised learning took effect).
- [SURFACED-2026-12-09] WP4 (product:wbs) — The probe's logcat sink logs every committed character, ungated by build type. Right for WP2; WP4 must not ship it (backlog SURFACE-2026-12-09-M2-WP4-TYPED-TEXT-IN-LOGCAT).
- [NOTE-2026-12-09] Phase 2 — Plan deviation (P2.3): the operator typing sample wasn't needed. `uiautomator dump --windows` lists Gboard's keys by label, `input motionevent` drives long-press and glide, and the clipboard-bar paste is driven by copying in the Settings search field (Ctrl+A / Ctrl+C) and tapping Gboard's "Paste item" chip. Every keystroke in the WBS list was agent-driven, which saved operator time.
- [NOTE-2026-12-09] Phase 2 — Scope addition: a debug-only "Visible-password variation" switch (config B), added once glide and emoji turned out off under A. It shows the trade-off: the variation keeps Gboard key-like, and dropping it brings glide back along with auto-correct and no number row. The operator decides at verify-human whether to keep it.
- [NOTE-2026-12-09] Phase 2 — The driver's first runs lost most of the log: the device's logcat ring buffer overflows during a several-minute run, so the driver now streams `adb logcat` to the file. The device shell also re-parses `adb shell log` arguments, so `MARK` lines are single-quoted.
- [SURFACED-2026-12-09] product:roadmap M6 — operator idea: Session mode via the official Claude app with Remote Control enabled per session, instead of building it. Conflicts with `one-interface-no-app-switching` (backlog SURFACE-2026-12-09-M6-SESSION-VIA-CLAUDE-APP-REMOTE-CONTROL).
- [SHORTCUT-2026-12-09] Phase 2 verify-self (probes.md outcome, COSMETIC) — the runner found two wrong table cells. The B typo row left out the logged `commitCorrection(…)`, and B's emoji was "no emoji key", but the driver had missed the bottom-row "Emoji button" and the emoji labels (`😀 emoji`). Fixed the P2.1 driver's emoji step (bottom-row key first; 😀 from the Smileys grid, never Recents), regenerated `probes/m2wp2/calls-2026-12-09.log` (every other step identical; B emoji now `commitText("😀" [U+1F600], 1)`), corrected the P2.4 table and the session-count line. Re-verified by a fresh runner subagent.
- [SHORTCUT-2026-12-09] Phase 2 verify-self re-check (BLOCKING) — the fresh runner found the "Backspace on an empty editor (fresh session)" row wasn't fresh: the paste step ran first. Fix: the P2.1 driver runs the empty-editor Backspace first, in a fresh session. Re-verified by a fresh runner (below).
- [NOTE-2026-12-09] **Safety incident, P2.1 driver (operator-reported):** a draft containing "probe-C" appeared in one of the operator's chat apps on the computer. Cause: the driver's clipboard seed opened Settings search and ran `adb shell input text "pasted-probe-<cfg>"` + Ctrl+A/C. The phone's usage history shows Telegram (open in the background) coming to the front at the end of each seed step, and the chat app synced the draft. Nothing was sent: no Enter followed the seed, and Telegram never came up during the keystroke lists. Operator chose option 1: (a) `ProbeClip` (debug-only `--es probeClip` launch extra) fills the clipboard from our own app, and the Settings detour is gone; (b) `guard()` checks before every input action that our app's window has focus (mCurrentFocus) and aborts with exit 3 otherwise. It was tested both ways without sending input; (c) a clear-task relaunch instead of force-stop, so no other app surfaces between configs (usage history over the final run: only our app resumed). Lesson worth capturing at reflect: injected adb input goes to whatever has focus, so check focus before every injection and never route input through another app.
- [NOTE-2026-12-09] Phase 2 — Driver robustness fixes found on the way: (1) a stale on-device dump file made a failed dump look like success, so "config B" silently ran as A in one run (its log was discarded). Dumps now delete old files first, switches are confirmed after one tap, and each config is confirmed from its own `session start` line. (2) Gboard offers no toolbar chip for a clip the focused app copied itself, so the paste goes through the clipboard panel, closed again with "Hide clipboard". (3) The emoji step polls for 😀.
- [SHORTCUT-2026-12-09] Phase 2 — regenerated `probes/m2wp2/calls-2026-12-09.log` with the safe, checked driver (2 sessions each: A `0x80091`, B `0x80001`, C sentinel on). Every step matched the earlier runs; the table now quotes `commitCorrection(…#25…)` and the method/safety/session lines are updated. Re-verified by a fresh runner.

