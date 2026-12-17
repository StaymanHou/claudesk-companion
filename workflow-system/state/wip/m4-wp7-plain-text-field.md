---
drive_mode: autopilot
---

# Feature: M4 WP7 — Keyboard & mouse: the plain text field (Gboard's mic)

**Workflow:** feature
**State:** plan (complete)
**Created:** 2026-12-17

## Problem Statement
Keyboard & mouse mode's "Type here" surface reports `TYPE_CLASS_TEXT | TYPE_TEXT_VARIATION_VISIBLE_PASSWORD | TYPE_TEXT_FLAG_NO_SUGGESTIONS` (`EditorFlags.INPUT_TYPE` = `0x80091`). M2 WP2 chose that variation because it was the only setting that kept Gboard key-like (no auto-correct). It also turns off Gboard's mic, glide typing and emoji panel. After WP6's first release run, the operator asked for Gboard's built-in voice typing in this mode. They picked "Plain text now" (2026-12-17): drop the variation, and accept auto-correct, the missing number row and long-press digits. The bridge already handles the plain-text call shapes M2 WP2 logged (config B): auto-correct comes as `deleteSurroundingText(n, 0)` + `commitText`, which the bridge sends as n Backspaces + text. `commitCorrection` sends nothing. Composing text is sent only when it's committed, which is what voice typing's growing `setComposingText` partials need. So this WP is a flag change, plus unit tests pinning the config-B shapes, plus a device check that the session reports the new flags and Gboard shows its mic. There is no 3rd-party dependency beyond Gboard, which was probed in M2 WP2. Voice typing itself needs the operator's voice (verify-human).

## Context
- WBS: `workflow-system/product/wbs.md` → WP7 (7.1–7.3), "Revised 2026-12-17". arch → "KeyboardMode: the soft-keyboard bridge" → EditorInfo flags (revised 2026-12-17).
- Evidence for the call shapes: `probes.md` §M2 WP2 call-log table, column B (`inputType=0x80001`).
- Code: `ui/keyboard/EditorFlags.kt` (+ `EditorFlagsTest`), `ImeTranslator.kt` (+ `ImeTranslatorTest`), `HidInputConnection.kt` (`commitCorrection` → `ImeCall.Other`), `scripts/check-ime-bridge.sh` (pins `INPUT_TYPE=0x80091`; + `test-check-ime-bridge.sh` fixtures).
- Phone state: the **release** app's HID service is connected (WP6), and its passive capture runs. Device checks use the **debug** app in the dry run, so the release service has to stop first: bring the launcher to the front with `am start -a android.intent.action.MAIN -c android.intent.category.HOME`, an intent and not an input event. The release app's idle stop then ends its service 10 min later, which its log shows. Never force-stop it, and never run both services at once (CLAUDE.md).
- Safety: Gboard taps only through `dry_tap` (the banner-gated lib). Nothing reaches the Mac; voice typing on the Mac is the operator's own run at verify-human.

## Work Tree

- [ ] Phase 1: Plain text field + config-B shapes pinned + device check  <!-- status: in-progress -->
  **Observable outcomes:**
  - CLI: `zsh -lc './scripts/verify-auto.sh'` exits 0. `EditorFlagsTest` pins `INPUT_TYPE == 0x80001` (TEXT | NO_SUGGESTIONS, no `VARIATION_VISIBLE_PASSWORD`, no `CAP_*`, no `AUTO_CORRECT`) and `IME_OPTIONS == 0x10000001` (none | no extract UI; **revised at build 2026-12-17**: no `NO_PERSONALIZED_LEARNING`, operator "drop it, get the mic").
  - CLI: `ImeTranslatorTest` has cases for the plain-text shapes, each with the HID result asserted:
    - auto-correct `t e h` + `beginBatchEdit`, `deleteSurroundingText(3,0)`, `commitCorrection`, `commitText("the ")`, `endBatchEdit` → `t` `e` `h`, 3× Backspace, `the `;
    - glide `commitText(" hello")` → the text with its leading space;
    - `finishComposingText` with nothing composing → nothing sent;
    - paste `finishComposingText` + `commitText(p)` → p once;
    - voice-typing-shaped `setComposingText("hel")`, `setComposingText("hello wor")`, `commitText("hello world")` → only `hello world`, once;
    - `setComposingText("hi")` + `finishComposingText` → `hi` once;
    - a session end while composing → nothing sent.
  - CLI: `bash scripts/test-check-ime-bridge.sh` exits 0, with the fixture's pinned line now `inputType=0x80001`. An old `0x80091` line fails, and the failure names it.
  - CLI (state-changing, the test phone): the release app's HID service is stopped by its own idle stop after the launcher intent, shown by its stop line in `adb logcat -d -s 'Companion:*'`, before the debug app starts. The debug build of this code is installed (`installDebug`, only if the APK changed, with a timeout).
  - CLI (state-changing, the test phone; dry run, banner-gated): `scripts/check-ime-bridge.sh com.claudesk.companion.debug` exits 0. The log has `IME session start inputType=0x80001 imeOptions=0x10000001`, a Gboard `a` reaches the HID layer as one dry-run key, and no typed text is in the log.
  - CLI (dry run, banner-gated): a `uiautomator dump --windows` taken while Gboard is up for "Type here" shows Gboard's voice-typing key (its content-desc, found live and recorded) present and enabled. A dump under the old flags (the WP2 record) had it disabled, which is the operator's complaint.
  - CLI: `scripts/check-ui-safe-area.sh com.claudesk.companion.debug "Keyboard & mouse"` exits 0.
  **Alignment questions:**
  - Voice typing in Keyboard & mouse mode, on your Mac, wherever you choose to type: tap "Type here" → Gboard's mic → speak a sentence. Does it arrive on the Mac as you said it (partials stay on the phone; the finished words type once)? Is this what you meant?
  - Auto-correct and glide are back in this mode (the cost you accepted): type a short shell-like line and a few words with glide. Now that you see it, still what you want?
  - [x] P1.1 `EditorFlags.INPUT_TYPE` → `TYPE_CLASS_TEXT | TYPE_TEXT_FLAG_NO_SUGGESTIONS`; KDoc and `EditorFlagsTest` updated — 0x80001, variation mask 0 asserted
  - [x] P1.2 `ImeTranslatorTest`: the config-B / voice-typing shapes above (fix `ImeTranslator` only if one fails); `ImeTranslator`'s KDoc no longer says Gboard never composes — 7 new cases, all green with no translator change (21 tests)
  - [x] P1.3 `check-ime-bridge.sh` `INPUT_TYPE=0x80001` + its self-test fixtures; add the voice-key check (content-desc found live) — pins `0x80001`/`0x10000001`; fails unless Gboard's exact "Use voice typing" key (enabled) is present; selects the Keyboard & mouse tab if the app reopens in Companion; self-test 20/0 (old visible-password flags and incognito options fail)
  - [x] P1.4 Device: launcher intent → wait for the release idle stop → `installDebug` → `check-ime-bridge.sh` (dry run) + voice key + safe area — the operator stopped the release service themselves (17:56:46 "HID unregistered and proxy closed"); debug installed (guarded); first run: mic still **disabled** under `0x80001`/`0x11000001` → probe with new debug extras `--ei imeInputType/imeOptions` (probes.md §M4 WP7): `NO_PERSONALIZED_LEARNING` (incognito) disables the mic in every field type, visible-password disables it too → operator chose "drop it, get the mic" → `IME_OPTIONS` `0x10000001`; final `check-ime-bridge.sh` exit 0 (`inputType=0x80001 imeOptions=0x10000001`, one dry-run key, "Use voice typing" enabled); `check-ui-safe-area.sh … "Keyboard & mouse"` 17 nodes OK. ⚠️ check-ime-bridge's exit trap relaunches the debug app with the dry run **off**, so the debug HID service is live afterwards (nothing typed): disconnect it before the release app is used again
  - [ ] verify-auto  <!-- status: NOT-STARTED -->
  - [ ] verify-self  <!-- status: NOT-STARTED -->
  - [ ] verify-human  <!-- status: NOT-STARTED -->
  - [ ] verify-codify  <!-- status: NOT-STARTED -->

## Current Node
- **Path:** Feature > Phase 1 > verify-auto
- **Active scope:** P1.verify-auto
- **Blocked:** none
- **Unvisited:** verify-self → verify-human → verify-codify; then ship → review-quality → finalize; next WBS WP8
- **Open discoveries:** none

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->
- [FOUND-2026-12-17] P1.4 — the plan assumed dropping visible-password was enough for Gboard's mic; the device probe showed `IME_FLAG_NO_PERSONALIZED_LEARNING` (incognito) also disables it. Operator decided at once (drop it); recorded in probes.md §M4 WP7, arch, WBS 7.1, CLAUDE.md.
