---
drive_mode: autopilot
---

# Feature: M4 WP7 — Keyboard & mouse: the plain text field (Gboard's mic)

**Workflow:** feature
**State:** Completed 2026-12-17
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

- [x] Phase 1: Plain text field + config-B shapes pinned + device check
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
  - [x] verify-auto — evidence:
    - `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK" (ktlint, lint, unit tests, assembleDebug, manifest + input-safety pins)
    - `ImeTranslatorTest` 21/0 (7 new plain-text / voice-typing cases); `EditorFlagsTest` 3/0 (`0x80001`, `0x10000001`, no-override default)
    - `bash scripts/test-check-ime-bridge.sh` → 20 passed, 0 failed (old visible-password and incognito flags fail)
  - [x] verify-self (subagent; one dry-run check-ime-bridge run, no other input). Integration boundary: the existing "Type here" session — driven by `check-ime-bridge.sh` on the debug app.
    - [x] gate + flags pinned — evidence: `verify-auto.sh` exit 0; `EditorFlagsTest` 3/0 (0x80001, variation 0, 0x10000001, no-learning bit clear)
    - [x] plain-text / voice shapes — evidence: `ImeTranslatorTest` 21/0, the 7 named cases at lines 120–189 assert exact HID action lists
    - [x] bridge-check self-test — evidence: `test-check-ime-bridge.sh` 20/0; pinned `0x80001 / 0x10000001`; old `0x80091` fails and is named; incognito options fail
    - [x] one HID service, debug build current — evidence: release unregistered 17:56:46 (operator's "user disconnect", not idle stop) before the debug app's first line 17:58:02; release pidof empty; phone debug base.apk SHA-256 a164cddb… == built
    - [x] consuming surface: "Type here" session — evidence: `check-ime-bridge.sh com.claudesk.companion.debug` exit 0; `IME session start inputType=0x80001 imeOptions=0x10000001`; `commitText(len=1, 1)` → `HID dry-run: 1 items (keys=1 …)`; no typed text in the log
    - [x] Gboard's mic key — evidence: "Gboard voice key: 'Use voice typing' (enabled)" (exact enabled label; the disabled one reads "…, Voice input not supported here", probes.md §M4 WP7)
    - [x] safe area — evidence: `check-ui-safe-area.sh com.claudesk.companion.debug "Keyboard & mouse"` 17 nodes OK
    - [x] align: voice typing on the Mac — evidence: mic key live; partial-stays-on-phone tests green; nothing typed on the Mac by the agent
    - [x] align: auto-correct + glide back — evidence: the two unit tests; probes.md §M2 WP2 config B (auto-correct, glide, no number row, long-press digits)
  - [x] verify-human (operator, 2026-12-17: "both good")
    - [ ] P1.verify-human.1 Voice typing in Keyboard & mouse mode on your Mac (debug app "Companion DEBUG", link live): Type here → Gboard mic → speak; arrives as said, finished words once? (kind a) — "good"
    - [ ] P1.verify-human.2 Auto-correct + glide back (accepted cost): try a shell-like line and some glide; still what you want? (kind a) — "good"
  - [x] verify-codify — consuming-surface coverage added: `KeyboardBridgeTest` (HidInputConnection → HidImeSink → ImeTranslator → HidHub → link) gains "Gboard voice typing types only the finished words, once" and "Gboard's auto-correct reaches the Mac as Backspaces then the fixed word" (16/0). Already covered: `ImeTranslatorTest` (7 shapes), `EditorFlagsTest` (flags), `check-ime-bridge.sh` + self-test (device session flags, one dry-run key, Gboard's mic key enabled).
    Test scope: full — last phase → `zsh -lc './scripts/verify-auto.sh'` exit 0 "verify-auto: OK" (782 unit tests, 59 suites, 0 failures)

## Current Node
- **Path:** Feature > finalize (complete)
- **Active scope:** none (archived)
- **Blocked:** none
- **Unvisited:** none; next WBS WP8 (New workspace key)
- **Open discoveries:** none

## Ship
- Full suite: reused the last-phase codify run (`Test scope: full — last phase`, `verify-auto.sh` exit 0, 782 unit tests, 0 failures); nothing changed after it.
- Cleanup: tree clean, no TODOs in the touched files. Local repo, no remote: nothing to push.
- Phone left with the **debug** app's HID service live (dry run off, after the operator's verify-human typing); the release app (b43c124, pre-WP7) is stopped. WP6 rebuilds and reinstalls release after WP9.

## Code-Quality Review — m4-wp7-plain-text-field

Window 8032ab2^..04aedea. Reviewer: code-quality-reviewer subagent, 2026-12-17.

### Strengths
- Evidence-driven: the device probe found the second blocker (incognito disables the mic); the translator was left unchanged because the 7 new shape tests passed, only its KDoc was corrected.
- Pins carry negatives: `EditorFlagsTest` asserts the variation mask and the learning bit; the bridge self-test fails the old visible-password flags (naming them) and the incognito options.
- `KeyboardBridgeTest` adds consuming-surface coverage (voice partials, auto-correct) beyond `ImeTranslatorTest`.
- `check-ime-bridge.sh` checks the outcome the operator wanted (the mic key, exact enabled label) and reports both failures before exiting.
- The correction was propagated to arch, WBS 7.1, CLAUDE.md and probes.md the same session; the accepted cost (Gboard learning typed words) is stated in KDoc and arch.

### Issues
**CRITICAL**
- (none)

**MAJOR**
- (none)

**MINOR**
- [arch.md:153] still says Gboard never composes under the flags; voice typing now composes. → backlogged
- [EditorFlags.kt:36-43, CompanionDebugExtras.kt:30-32] the override persists until reset/process death, not "the next session". → backlogged
- [ImeTranslatorTest.kt:152] `SessionStart(0x80001, 0x11000001)` mixes new and rejected flags. → backlogged
- [test-check-ime-bridge.sh:51-52] no offline case pins the exact voice-key match; incognito case lacks the "names what it saw" assertion. → backlogged
- [check-ime-bridge.sh:131-134] the tab `dry_tap` exits 3 before the banner shows, defeating the retry loop. → backlogged
- [check-ime-bridge.sh:126] the exit trap leaves the debug HID service live (pre-existing; hit twice here). → backlogged

### Assessment
Small and well built: two constants plus a debug-override accessor, with the risk carried by pinned tests and a device check of the mic key. Debug hooks follow the `CompanionTuning` pattern (set only from src/debug). The only debt is documentation drift and small hardening gaps in the device-check script; none affect correctness. Gboard learning typed words was an explicit operator decision.

### If you disagree
Mark a finding `[DISMISSED]` here before `feature-finalize` archives this file.

## Retrospect
- **What changed in our understanding:** Gboard's mic is gated by two flags, not one: the visible-password variation **and** `IME_FLAG_NO_PERSONALIZED_LEARNING` (Gboard's incognito) each turn it off in every field type. M2 WP2 had only measured auto-correct, glide and the number row, never the mic.
- **Assumptions that held:** The bridge already handled plain-text Gboard: auto-correct's `deleteSurroundingText` + `commitText`, glide's leading space and voice typing's composing partials all passed new tests with no translator change. One HID service at a time worked once the operator stopped the release app.
- **Assumptions that were wrong:** That dropping the visible-password variation alone would enable the mic. That `check-ime-bridge.sh` opens on Keyboard & mouse: since M4 the app reopens in its last mode, so the check now selects the tab.
- **Approach delta:** A probe step was added mid-build: new debug extras `imeInputType`/`imeOptions` compared six flag pairs on the phone, and the operator decided at once to drop the no-learning flag too. Also an end-to-end `KeyboardBridgeTest` pair at codify. The operator stopped the release app themselves, instead of the planned launcher intent and idle stop.

**Feature complete:** Requester = operator — closure notice for self-record. M4 WP7 has shipped: Keyboard & mouse mode's "Type here" now gives Gboard's mic and glide, and dictated or typed words reach the Mac (auto-correct included). Try it from Keyboard & mouse → Type here → Gboard's mic; `scripts/check-ime-bridge.sh` checks it in the dry run.

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->
- [FOUND-2026-12-17] P1.4 — the plan assumed dropping visible-password was enough for Gboard's mic; the device probe showed `IME_FLAG_NO_PERSONALIZED_LEARNING` (incognito) also disables it. Operator decided at once (drop it); recorded in probes.md §M4 WP7, arch, WBS 7.1, CLAUDE.md.
