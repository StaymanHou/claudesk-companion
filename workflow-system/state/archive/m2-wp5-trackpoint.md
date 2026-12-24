---
drive_mode: autopilot
---

# Feature: M2 WP5 — Trackpoint (pointing, clicks, scroll)

**Workflow:** feature
**State:** Completed 2026-12-12 (ship 14b40ca)
**Created:** 2026-12-12
**Entry:** spec (complex feature)
**WBS:** Milestone 2, WP5 (tasks 5.1–5.6). Depends on WP3 (HidService) and WP4 (the final layout); both shipped.

## Problem Statement

The phone types on the Mac (WP4) but can't point. To replace the travel mouse (roadmap M2 exit), Keyboard & mouse mode needs an on-screen trackpoint that moves the Mac's pointer precisely and comfortably, two buttons that click and drag, and a scroll control, all in the same mode as typing, one tap apart (`one-interface-no-app-switching`). Pointer feel is judged by the operator in WP6. WP5 builds the controls, the curve and the settings that session will tune.

[Updated 2026-12-12: the root problem is unchanged (point, click and scroll on the Mac from the phone), but the control model changed. The operator expects a MacBook-style **trackpad** (the pointer follows the finger and stops when it stops; lift and re-place to go further), not a joystick-like trackpoint. See "Spec revision — 2026-12-12".]

## User Stories

- As the operator, I want to hold and push an on-screen nub so the Mac's pointer moves: slowly and precisely for small offsets, quickly but capped for large ones.
- As the operator, I want left and right buttons, where press-and-hold drags (select text, move a window), so I can click anything a mouse can.
- As the operator, I want to scroll (vertical and horizontal) from the phone, so long pages and the Claudesk filmstrip are reachable.
- As the operator, I want typing and pointing in one mode, one tap apart: the soft keyboard up for typing, the trackpoint when it's down.
- As the operator, I want to adjust pointer speed and turn negative inertia on and off, so the WP6 feel session can tune the defaults without a rebuild.

## Acceptance Criteria

1. **`TransferCurve` (pure, `pointer/`, unit-tested):** maps the nub's offset (dp, 2-D) to a pointer velocity:
   - zero inside a dead zone;
   - an accelerating ramp;
   - a smooth (C¹) approach to a velocity **plateau** (the cap).
   - Its tests prove it monotonic in offset magnitude, capped at the plateau, zero in the dead zone and direction-preserving.
2. **Negative inertia** (Barrett et al., CHI '95): an optional term that amplifies *changes* in offset. It's a setting, **off by default**. With it off, the output is exactly the plain curve (tested).
3. **Sub-pixel remainder:** the integer counts sent per report carry the fractional remainder forward, so a slow, steady push still moves the pointer. A test proves N small steps add up to the right total.
4. **Report loop:** while the nub is held, a `withFrameNanos` loop sends at most about **100 reports/s** (coalesced, so a 120 Hz display doesn't double the rate). Each report's X/Y stays within ±127 (larger moves are split or clamped). Every report goes through `HidHub` → `HidService`'s single queue (`HidItem.Pointer`). Nothing bypasses the queue.
5. **⚠️ Cancellation-safe gestures (the WP4 CRITICAL rule):** the pointer loop, any held button and any scroll gesture stop in a `finally`. A gesture that's **cancelled** (link drops and controls disable, mode or app leaves, a second pointer steals it) sends nothing more. If a button was held, one **buttons-up** report is sent when the link is still ready. When it isn't, the Mac's own disconnect resets the button state. Unit tests cover cancel-mid-drag and cancel-mid-push.
6. **Clicks and drag:** a Left and a Right button. Tap = click (press + release). **Press-and-hold** keeps the button down while held, and the nub moves the pointer meanwhile (a drag). Release sends buttons-up.
7. **Scroll:** a scroll control whose drag maps vertical movement to the **wheel** byte and horizontal movement to **AC Pan** (both already in the descriptor). It uses its own sub-unit remainder and the same ~100 reports/s cap.
8. **Block, don't buffer (`visible-block-over-silent-buffer`):** the nub, buttons and scroll are disabled unless the link is ready (or the debug dry run is on), like WP4's controls. Pointer items that arrive while it isn't ready are refused, never queued.
9. **No log flood:**
   - A refused or dry-run pointer stream logs **one line per gesture** (item counts), not one per report.
   - The refusal notice is set once, not 100×/s.
   - No coordinate streams in logcat.
10. **Mode layout (5.4):** within Keyboard & mouse mode, **IME up** shows the type area + modifier row (WP4, unchanged in function), and **IME down** shows the trackpoint area (nub, buttons, scroll) filling the space. One visible key switches between them (bring the keyboard up / dismiss it). Launch Claudesk stays reachable. Every control sits inside the safe area (`check-ui-safe-area.sh` passes in both states). If the arrangement isn't obviously right after a first try on the Pixel, run `/util-option-mockup` for 2–3 layouts and let the operator pick.
11. **Settings (5.5):** DataStore-backed:
    - **pointer speed** (scales the plateau and ramp together; default = the curve's tuned default);
    - **negative inertia** on/off (default off).
    - They're edited in a small Pointer panel reachable from the mode, and the loop picks up changes without restarting the app.
12. **Device checks (5.6):**
    - Agent, phone-side, in the dry run, banner-gated `dry_tap`/`dry_hold`, nothing reaching the Mac: the nub and buttons produce pointer items at the expected rate (from the one-line summaries), and the safe-area guard passes in both layout states.
    - Agent, with the operator's greenlight only (`MAC_GREENLIGHT=1`, time stated up front): `ioreg -r -c IOHIDDevice` shows mouse usage (1,2) while the phone drags, and the pointer moves, clicks and scrolls.
    - Feel is WP6's operator session, not a WP5 gate.
13. **Gate:** `./scripts/verify-auto.sh` green (ktlint, lint-as-errors, unit tests, assemble, the manifest permission guard, the input-safety pins). Any new device driver under `scripts/` or `probes/` sources `lib-adb-guard.sh` and passes `check-adb-input-safety.sh`. No new permissions.

## Out of Scope

- Pointer-feel tuning and choosing the negative-inertia default: WP6's operator session.
- Tap-on-nub-to-click ("press to select"), gestures (two-finger scroll on the nub, pinch), a middle button. The descriptor has a third button bit, but no UI for it.
- A full Settings screen. Only the Pointer panel for the WP5 parameters.
- Landscape-specific layouts. The app rotates; WP5 makes portrait good and landscape at least usable (safe area holds).
- Backlog items not touched by WP5:
  - FAKE-PAIRED-MAC-KEEPS-LIVE-LINK;
  - WP6-SOAK-LINK-DOESNT-IDLE;
  - the HostPolicy pairing gap;
  - the WP4 HID_LABELS MINOR.

## Technical Constraints

- **No 3rd-party dependency.** Platform `BluetoothHidDevice` only. The mouse role was proven in M1 WP1 (the off-the-shelf touchpad moved the Mac pointer; `ioreg` showed (1,2)). No probe WP needed.
- **Descriptor already final:** report 2 = 3 buttons + 8-bit relative X, Y, wheel, AC Pan (`HidDescriptor.mouseReport`, byte-tested). `HidItem.Pointer` exists and is one report, no sleep. WP5 changes no descriptor bytes.
- **The queue rule:** each `HidItem` is its own HID-thread message (WP4). `LinkController.onInput` refuses while not ready and asks for a connect (idempotent while Connecting), so a refused 100 Hz stream doesn't storm connects. It does storm the refusal log/notice today, hence AC 9.
- **Dry-run logging today is per `send`:** `HidHub.send` logs one line per call in the dry run. The pointer loop sends per report, so the coalescing of AC 9 must be in the pointer path (or a per-gesture summary), not by changing WP4's per-send line for keys.
- **Code provenance:** our own code; WearMouse (Apache-2.0) may be read and copied with its notice kept; GPL Bluetooth Remote is read only.
- **Pure logic stays pure** (`TransferCurve`, negative inertia, the remainder accumulator, the report coalescer, scroll mapping): JVM-tested with JUnit Jupiter. Compose code stays thin.
- **Package:** `pointer/` (arch → Package layout: `Trackpoint` UI, `TransferCurve`); the layout switch lives in `ui/keyboard/KeyboardMode.kt` (or a sibling).
- **Mac-side checks:** a pointer moving on the shared Mac also counts as taking its input (a click lands in whatever's under the pointer). Pointer reports to the real Mac need the operator's greenlight, the same as typing (CLAUDE.md, memory `no-mac-focus-or-hid-without-go`).
- **Device check hygiene:** taps on labelled nodes only; `dry_tap`/`dry_hold` while the dry-run banner shows; a nub "push" is a held `input swipe` / touch stream on the nub node, which `check-adb-input-safety.sh` must accept (or be extended to pin).

**Design priors consulted:**
- `[PRIOR: one-interface-no-app-switching]` agrees with typing and pointing in one mode, one tap apart (AC 10).
- `[PRIOR: input-device-first]` agrees with the trackpoint filling the screen when the IME is down, with no mirrored content.
- `[PRIOR: visible-block-over-silent-buffer]` agrees with AC 8: pointer input disabled and refused, never queued, while the link isn't ready.
- `confirm-destructive-actions` doesn't govern WP5: no destructive action (resetting pointer settings to defaults is one tap and reversible). Over-infer guard.
- `never-trade-mac-security-for-convenience` doesn't govern WP5.

## Elicitation

**Asked:** none. The one consequential unknown, how the phone is held during pointer use, is settled by 5.4's try-first-on-the-Pixel step (and a mockup if needed), not by guessing now. Flag it at this spec review if you already know.

**Assumed** (defaults taken without asking; any one is cheap to change):
1. **Grip:** portrait, phone flat on the desk or in one hand. Nub on the upper part of the trackpoint area, Left/Right buttons below it within thumb reach, the scroll control as a strip along the right edge (5.4's first try).
2. **Nub geometry:** the nub is a fixed circle; the finger may start anywhere on it, and the offset is measured from the touch-down point (not the nub's centre), so there's no jump on touch-down. The offset is capped at a max radius (the plateau is reached before it). This deviates from arch's "drag offset from its centre" wording: touch-down point = centre of the gesture.
3. **Buttons:** tap = click, hold = drag. No double-click helper (two taps make a double-click on the Mac). No tap-on-nub click.
4. **Scroll direction:** dragging up on the strip sends a positive wheel value (like pushing a mouse wheel away). macOS's own "Natural scrolling" setting for mice then decides what content does. No invert setting in WP5; verify-human judges it, and WP6 can add one.
5. **Pointer speed** is one slider scaling ramp + plateau together (not separate dead zone, ramp and plateau sliders). The dead zone and curve shape stay code constants until WP6 asks for more.
6. **Report pacing:** a schedule that advances 10 ms per report and never sends more than one per frame, summing motion across frames, so 60 Hz gives ~60/s and 120 Hz ~100/s (gaps of 8.3 or 16.7 ms). An all-zero report (no motion, buttons unchanged) is never sent. [Corrected 2026-12-12 from "≥10 ms since the last report", which can't give ~100/s at 120 Hz.]
7. **Button state is owned by the pointer controller** (one `buttons` bitmask): every motion report carries the current buttons, so a drag's motion reports keep the button down. Buttons-up is one explicit report.
8. **Pointer controls disable as one group** with WP4's controls (`controlsEnabled(ready, dryRun)`).
9. **Layout switching:** the IME's visibility (`WindowInsets.ime`) decides which group shows, and a "⌨ Keyboard" / "Pointer" key toggles focus on the type area. No separate persistent toggle state, and the last-mode setting isn't needed in M2.
10. **The refusal notice** for pointer input reuses `HidHub.NOT_READY` ("Not connected yet — nothing sent"), set once per gesture.

## Open Questions

- [ ] None blocking. 5.4's layout is decided on-device (try first, mockup if not obvious). Curve constants are first guesses for WP6 to tune.

## Spec revision — 2026-12-12 (operator, at P2 verify-human): trackpad, not trackpoint

**Why:** at P2.verify-human.2 the operator rejected the control model: "it should not be like a joystick in a mobile game. It should more or less feel like the trackpad on a laptop": the pointer follows the finger and stops when the finger stops, and you lift and re-place the finger to keep going (clutching). A quick-research pass (libinput, Android `AccelerationCurve`, Apple's Mouse settings, the 1€ filter) confirmed that desktop trackpads use **position control with a velocity-dependent gain**. The operator approved the revision and decided the gestures below.

**Superseded ACs:**
- **AC 1** (TransferCurve: dead zone → ramp → plateau, from push distance);
- **AC 2** (negative inertia);
- **AC 7** (scroll strip);
- **AC 11's** negative-inertia switch;
- **spec Assumed 2** (offset from the touch-down point) and **Assumed 4/5's** strip and speed-curve wording.

**Replaced by:**
- **R1 Trackpad motion (position control):** while one finger is down on the pad, each display frame moves the pointer by the finger's movement since the last frame × `countsPerDp` × a mild **velocity-dependent gain** (1× when slow, up to about 2× when fast; the Mac applies its own mouse acceleration on top, so the phone's curve stays mild). The pointer stops when the finger stops, and lifting and re-placing the finger keeps going. The sub-count remainder, the ~100 reports/s pacing, the ±127 split and the no-all-zero rule carry over from Phase 1.
- **R2 Jitter:** a **1€ filter** (Casiez et al., CHI 2012) on the finger position, tuned so the pointer still stops within a few tens of ms when the finger stops. A small **touch slop** (3 dp) before motion starts, so resting a finger doesn't nudge the pointer.
- **R3 Tapping the pad does nothing** (operator). No tap-to-click, no two-finger tap, no tap-and-drag. Clicks come **only from the dedicated Left/Right buttons** (operator: "yes, dedicated left/right buttons"); hold a button and move a finger on the pad to drag.
- **R4 Two-finger scroll** on the pad replaces the scroll strip. The two fingers' midpoint movement → wheel (vertical) and AC Pan (horizontal), paced, with a remainder. Direction as Assumed 4: finger up = positive wheel, and the Mac's Natural-scrolling setting for mice applies. A gesture that becomes two-finger stops moving the pointer and scrolls until all fingers lift.
- **R5 Settings:** **Pointer speed** only (scales `countsPerDp`).
- **Kept:** AC 3–6, 8–10 and 12–13 (remainder, pacing, cancel-in-a-finally, buttons with hold = drag, block-don't-buffer, per-gesture logs, layout switch, device checks, gate).

## Work Tree

- [x] Phase 1: Pointer logic and the HID path (pure, JVM-tested)
  **Observable outcomes:**
  - CLI: `./scripts/verify-auto.sh` exits 0, and its unit-test run includes new `pointer/` test classes covering:
    - `TransferCurve`: monotonic, capped at the plateau, zero in the dead zone, direction-preserving, C¹ at the plateau join;
    - negative inertia: off gives exactly the plain curve; on amplifies a step change and settles back to the curve;
    - the remainder accumulator: N sub-pixel steps add up to the right integer total; X/Y never exceed ±127 per report;
    - the report pacer: at most one report per frame and about one per 10 ms on average: every frame at 60 Hz (~60/s), ~100/s at 120 Hz, at most one catch-up report after a stall; no all-zero reports; [wording corrected 2026-12-12 at P1 verify-self: "≤1 per 10 ms" contradicted "120 Hz ~100/s"]
    - scroll mapping: vertical gives wheel, horizontal gives pan, each with its own remainder;
    - `PointerGesture` (the gesture controller): cancel mid-push sends nothing more; cancel mid-drag with the link ready sends exactly one buttons-up; with the link not ready, cancel sends nothing; every motion report carries the held buttons; release sends buttons-up.
  - CLI: a `HidHub` unit test shows a 200-report dry-run (or refused) pointer gesture logs **one** summary line and sets the notice **once** (AC 9). (A refused gesture logs the sink's line plus the service's one refusal line for the single forwarded report: per gesture, not per report.)
  - CLI: `rg -n "dx=|dy=" app/src/main/java` shows no log line with pointer coordinates.
  **Alignment questions:**
  - none (pure logic; the curve's feel is WP6's)
  - [x] P1.1 `pointer/TransferCurve.kt`: offset (dp, 2-D) → velocity (px/s), from dead zone, ramp and plateau constants and a `speed` scale (spec Assumed 5); the curve-shape constants are code.
  - [x] P1.2 `pointer/NegativeInertia.kt` (offset-change amplification with decay; identity when off) and `pointer/Remainder.kt` (fractional carry and the ±127 split/clamp).
  - [x] P1.3 `pointer/ReportPacer.kt` (frame time → a 10 ms-per-report schedule, at most one per frame; sums motion across frames; skips all-zero) and `pointer/ScrollMapper.kt` (drag px → wheel/pan counts).
  - [x] P1.4 `pointer/PointerController.kt` (planned as PointerGesture.kt): owns the `buttons` bitmask (Assumed 7) and the send-per-report path to `HidHub`. The pointer loop and the button/scroll holds run in a `try … finally` modelled on `KeyRepeat.during` (AC 5); a buttons-up report on cancel goes out only when the link is ready.
  - [x] P1.5 Log and notice coalescing for pointer streams (AC 9): a per-gesture summary in `HidHub`'s dry-run line and the service's refusal log and notice, without changing WP4's per-send key lines.
  - [x] P1.6 Unit tests for all of the above (JUnit Jupiter, injected clocks; no Android).
  - [x] verify-auto — evidence (2026-12-12):
    - `zsh -lc './scripts/verify-auto.sh'` → exit 0, `verify-auto: OK`: ktlintCheck, lintDebug (warnings as errors), testDebugUnitTest, assembleDebug, the manifest guard (`OK`, no new permissions) and the input-safety pins (`OK`).
    - Test results: 441 tests, 0 failures. The new suites: TransferCurveTest 5, NegativeInertiaTest 3, RemainderTest 3, ReportPacerTest 2, PointerMotionTest 7, ScrollMapperTest 3, PointerControllerTest 7, PointerSinkTest 5, HidHubPointerSinkTest 2.
    - `rg -n "dx=|dy=" app/src/main/java` → exit 1 (no coordinate log lines).
  - [x] verify-self — runner subagent, 2026-12-12 (first run: 1 PASS, 2 FAIL; fixed in place, then re-checked by a fresh runner):
    - [x] Gate + pointer/ coverage. evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0. Every sub-claim is pinned by a passing test, including the cancel test with the frame loop in the outer scope, as in Compose. The pacer claim is PASS after the wording correction: ≤1 report per frame, 58–61/s at 60 Hz, 95–101/s at 120 Hz, at most one catch-up after a stall, never all-zero.
    - [x] Notice and log once per gesture (AC 9). evidence: HidHubPointerSinkTest 4/4. Through the real HidHub: a dry run of 200 reports gives 1 line; refused with a link attached gives `link.sent.size == 1` (so HidService's Refused → log + setNotice fires once) and 1 sink line; with no service it gives `notice == NOT_RUNNING` and 1 line.
    - [x] No coordinate logs. evidence: `rg -n "dx=|dy=" app/src/main/java` → exit 1; no log call interpolates a `HidItem.Pointer`.
  - [x] verify-human — zero admissible leaves (F11); digest printed, advanced per drive_mode=autopilot (2026-12-12)
  - [x] verify-codify — no new tests: every verified behaviour already has a test written at P1.6, plus the two HidHubPointerSinkTest cases added at verify-self. The integration boundary (`HidHub.send` → `deliver` refactor) is covered by HidHubTest's send cases and "keys in the dry run still log per send".
    Test scope: full — suite not long (runtimes.md `./scripts/verify-auto.sh` Last 53s cold, 19s warm). `zsh -lc './scripts/verify-auto.sh'` → exit 0, 443 tests, 0 failures, 0 errors.

- [x] Phase 2: Trackpad UI and the keyboard ↔ pointer layout (reworked from the trackpoint, spec revision 2026-12-12)
  **Relevance check (before Phase 2):**
  - Requester still needs this: yes. WP5 is on the M2 critical path to WP6.
  - Requirements unchanged: yes. The spec was approved today and nothing has changed.
  - Solution still feasible: yes. Phase 1's controller and sink are in place.
  - No superior alternative discovered: yes.
  **Verdict:** proceed
  **Observable outcomes:**
  - CLI: `./scripts/verify-auto.sh` exits 0, including `check-adb-input-safety.sh` with the new `dry_drag` helper pinned (and its self-test in `scripts/test-*.sh`).
  - CLI (phone, debug app, `--ez hidDryRun true`, IME down): `./scripts/check-ui-safe-area.sh com.claudesk.companion.debug "Left click"` exits 0: the trackpad and Left/Right click all sit inside the safe area.
  - CLI (phone, dry run, IME up after tapping the keyboard key): `./scripts/check-ui-safe-area.sh com.claudesk.companion.debug "Type here"` exits 0, and the modifier row is present (WP4 layout intact).
  - CLI (phone, dry run): `probes/m2wp5/drive-pointer.sh dry` runs, using banner-gated `dry_drag`/`dry_tap`/`dry_hold` only. [Revised 2026-12-12 for the trackpad, spec revision R1–R4.] Checks:
    - the pad shows Trackpad, Left click, Right click and Type here (no Trackpoint, no scroll strip);
    - an 80 dp one-finger move gives one `HID dry-run: pointer gesture` line with motion in 100–340 counts;
    - a resting finger (1 s) and a tap on the pad give no gesture line;
    - Left and Right click taps each give 2 reports (press + buttons-up);
    - it exits 0.
    Two-finger scroll can't be driven by adb (one finger only): ScrollMapperTest covers the mapping, and the Phase 3 Mac check covers scroll on the Mac.
  - CLI (phone, link not ready: after Disconnect): the trackpad and the buttons are `enabled=false` in a fresh UI dump. [As built: `probes/m2wp5/drive-pointer.sh disabled` uses the new debug extra `--ez hidDisconnect true|false` (the Mac panel's Disconnect/Connect), so the check needs no taps. The safety pin forbids direct taps in a script that names the pad's labels.]
  - CLI: `./scripts/check-ime-bridge.sh com.claudesk.companion.debug` still exits 0 (the WP4 bridge is unbroken by the layout switch).
  **Alignment questions:**
  - Layout (Assumed 1 + 9, revised): a full-width trackpad, Left/Right click below, no scroll strip. The keyboard key brings the IME up. Still what you want? (the operator said "works ok" to the first try; re-shown because the pad changed)
  - Trackpad feel (spec revision R1–R4): the pointer follows the finger and stops when it stops; lift and re-place to go further; two fingers scroll; a tap does nothing; hold Left + move to drag. Does it feel like a laptop trackpad?
  - [x] P2.1 `pointer/Trackpoint.kt` composable: the nub (touch-down point = gesture origin, offset capped at a max radius), driving `PointerGesture` through a `withFrameNanos` loop; disabled unless `controlsEnabled(ready, dryRun)`.
  - [x] P2.2 Left/Right buttons (tap = click, hold = drag; multi-touch with the nub) and the scroll strip (vertical → wheel, horizontal → pan), all through `PointerGesture`.
  - [x] P2.3 The mode layout (5.4): `KeyboardMode` shows the pointer area when the IME is down (`WindowInsets.ime`) and the type area + modifier row when it's up; one key toggles; Launch Claudesk stays reachable; the debug buttons stay debug-only.
  - [x] P2.4 `dry_drag <pkg> <x1> <y1> <x2> <y2> <ms>` in `scripts/lib-adb-guard.sh` (banner check + `guard`, then `input swipe`); pinned in `check-adb-input-safety.sh`; self-tested.
  - [x] P2.5 `probes/m2wp5/drive-pointer.sh dry` (sources the lib; taps labelled nodes from a fresh dump; streams logcat for the run).
  - [x] P2.6 (spec revision R1–R2) Replace `TransferCurve` + `NegativeInertia` with trackpad motion: `TrackpadGain` (velocity → gain), `OneEuroFilter` (pure), and `PointerMotion` rewritten to take the finger's position (with slop) per frame. Unit tests: the pointer stops when the finger stops, slow moves are 1×, fast moves are up to about 2×, the filter cuts jitter and settles in tens of ms, slop, the remainder.
  - [x] P2.7 (R3–R4) The pad UI: one full-width "Trackpad" (no strip, no tap action); a second finger switches the gesture to two-finger scroll (midpoint → ScrollMapper); Left/Right click below. Update HID_LABELS (Trackpad; drop Trackpoint/Scroll) and drive-pointer.sh (a drag moves, a hold sends nothing, a tap sends nothing, clicks are 2 reports).
  - [x] verify-auto — evidence (2026-12-12, after the trackpad rework; the first pass, against the trackpoint, was also green):
    - `zsh -lc './scripts/verify-auto.sh'` → exit 0, `verify-auto: OK`: ktlint, lint as errors, 443 unit tests / 0 failures, assembleDebug, the manifest guard, input-safety pins OK (5 input scripts, 4 HID-button scripts; HID_LABELS has Trackpad).
    - New and changed suites: TrackpadGainTest 3, OneEuroFilterTest 4, PointerMotionTest 8 (stops when the finger stops, slop, no jump, slow 1× / fast boosted, rates, creep, speed, ±127), PointerControllerTest 7, ScrollMapperTest 3, all 0 failures.
    - `bash scripts/test-check-adb-input-safety.sh` → 74 passed, 0 failed. `bash -n probes/m2wp5/drive-pointer.sh` → ok.
  - [x] verify-self — runner subagent, 2026-12-12, after the trackpad rework: 7/7 PASS, 2 alignment captures. Nothing reached the Mac. (First pass, against the trackpoint: 6/6, `p2vs/`.)
    - [x] Gate + pins. evidence: `verify-auto.sh` → exit 0; dry_drag pinned; self-test 74/74.
    - [x] Safe area, keyboard down. evidence: `check-ui-safe-area.sh … "Left click" "Right click" "Trackpad" "Type here"` → exit 0, 12 nodes; Trackpad [42,762][1038,1927].
    - [x] Safe area, keyboard up + WP4 layout. evidence: exit 0, 54 nodes; ⌘⌥⌃⇧ off, Esc, Tab, arrows, Delete, Return and Pointer present; 0 "Trackpad" nodes; mInputShown=true.
    - [x] drive-pointer dry. evidence: exit 0. 80 dp move → "65 reports (motion=149)". Resting finger and tap → no gesture line. Left and Right → "2 reports (buttons=1)" each.
    - [x] Disabled after Disconnect. evidence: `drive-pointer.sh disabled` → exit 0; the pad and both buttons enabled=false; the link back after Connect.
    - [x] The consuming surface, the WP4 bridge on the changed KeyboardMode. evidence: `check-ime-bridge.sh` → exit 0, "checked 12 Companion line(s) / OK".
    - [x] Cancellation (AC 5), code read. evidence: the pad goes through controller.push (one finger) and controller.scroll (two), the buttons through holdButton; nothing else sends HidItem.Pointer.
    - [x] align: Layout (revised) — evidence: `/private/tmp/claude-501/s/044500174178/scratchpad/p2vs2/kbd-down.png`, `/private/tmp/claude-501/s/044500174178/scratchpad/p2vs2/kbd-up.png`
    - [x] align: Trackpad feel — evidence: move 149 counts; hold and tap send nothing. 80 dp in 800 ms and in 400 ms both gave 149: adb's MOVEs can't go fast enough to show the speed gain, so a real finger is needed (`/private/tmp/claude-501/s/044500174178/scratchpad/p2vs2/speed-logcat.txt`).
    - Runner observations on the two-finger branch (code read, not defects): (a) once scrolling, lifting one finger keeps the other one scrolling until all lift → a decision at verify-human; (b) a finger lifting while another lands in the same event didn't re-anchor → fixed in place (re-anchor on any change of the finger set; gate green, `drive-pointer.sh dry` 0 failures after reinstall); (c) a few unsent one-finger counts are dropped at the switch to scroll → accepted (sub-count).
  - [x] verify-human — operator approved 2026-12-12 (after the F12 rework: 2b "all good", decision 3 = A)
    - [x] P2.verify-human.1: Layout first try (Assumed 1 + 9), in hand on the Pixel. Screenshots: ime-down-dry.png / ime-up-dry.png. Still what you want? — operator 2026-12-12: "works ok"
    - [x] P2.verify-human.2: Push measured from the touch-down point (Assumed 2): FAILED 2026-12-12 (the operator wanted a trackpad, not a joystick); resolved by spec revision R1–R5, re-asked as 2b.
    - [x] P2.verify-human.2b (re-ask after the rework): the trackpad in hand: the pointer follows the finger and stops when it stops, lift and re-place, two fingers scroll, a tap does nothing, hold Left + move to drag. Does it feel like a laptop trackpad? (Layout re-shown: a full-width pad, no strip.) — operator 2026-12-12: "all good"
    - [x] P2.verify-human.3 (decision): after a two-finger scroll, when one finger lifts and the other stays: A) the remaining finger does nothing until it lifts (recommended, closest to a Mac trackpad) / B) it keeps scrolling (as built) — operator 2026-12-12: **A**. Applied in Trackpad.kt: once fewer than two fingers remain, the scroll ends and the rest of the touch is swallowed. Gate green; `drive-pointer.sh dry` 0 failures after reinstall.
  - [x] verify-codify — new: `pointer/TwoFingerScroll.kt`, the two-finger logic moved out of Compose so it can be tested. TwoFingerScrollTest 4: the midpoint scrolls; a third finger landing re-anchors; a finger swap in one event re-anchors; **decision A** (down to one finger ends the scroll for the touch, even if a second lands again). Trackpad.kt uses it. The rest was already covered by P2.6's tests and the device driver.
    Test scope: full — suite not long (runtimes.md `./scripts/verify-auto.sh` Last 53s cold, ~20s warm). `zsh -lc './scripts/verify-auto.sh'` → exit 0, 447 tests, 0 failures; `bash probes/test-check-probes.sh` → 69 passed, 0 failed; after reinstall, `probes/m2wp5/drive-pointer.sh dry` → 0 failures.

- [x] Phase 3: Pointer settings, and the Mac-side check
  **Relevance check (before Phase 3):**
  - Requester still needs this: yes. Speed is the one knob the operator's feel tuning needs (R5).
  - Requirements unchanged: no, revised. R5 drops the negative-inertia switch, so the panel is a speed slider only. The Mac check is narrowed to a move (ioreg + pointer location): the operator already moved, clicked, dragged and scrolled the real Mac at P2.verify-human.2b, and an agent-driven click could land wherever the pointer is on the shared Mac.
  - Solution still feasible: yes.
  - No superior alternative discovered: yes.
  **Verdict:** proceed with the revised scope.
  **Observable outcomes:** [revised 2026-12-12 for spec revision R5 and the narrowed Mac check]
  - CLI: `./scripts/verify-auto.sh` exits 0, including `PointerSettingsTest` (default 1.0; clamp to 0.25–4 and NaN → default; the gain uses the stored speed; the label).
  - CLI: `bash scripts/test-check-adb-input-safety.sh` passes, including the `hid_move` cases (both guards → DOWN/MOVE/UP; Mac guard fails → exit 3; no greenlight → exit 4; pin for its mac_guard line).
  - CLI (phone, dry run): the Speed key opens a panel with "Pointer speed", the value ("1.00×"), a "Pointer speed slider", "Default speed" and the dry-run banner. The panel passes `check-ui-safe-area.sh` (dialog-root caveat: SURFACE-2026-12-11-SAFE-AREA-GUARD-DIALOG-ROOT; if the guard can't see the sheet, check the bounds from the dump).
  - CLI (phone, dry run, state-changing: the app's own DataStore, restored to 1.00×): `probes/m2wp5/drive-pointer.sh speed` exits 0. The slider minimum reads 0.25× and the maximum 4.00×. The same 80 dp move gives over 4× more motion at maximum than at minimum. 4.00× survives a relaunch. Default speed → 1.00×.
  - CLI (phone): `drive-pointer.sh dry` and `disabled` still exit 0 (no regression from the Speed key).
  - CLI (**Mac, ONLY with the operator's greenlight**, `MAC_GREENLIGHT=1`, ~1 min stated up front; moves the pointer, no clicks or keys): `drive-pointer.sh mac` exits 0. The pointer location (JXA `NSEvent.mouseLocation`, read-only) changed across a 120 dp `hid_move`, and `ioreg -a -r -c IOHIDDevice` sampled during the move shows a Bluetooth device, vendor 0x00E0, with usage pair (1,2). Without the greenlight this goes to verify-human.
  **Alignment questions:**
  - The Speed panel (R5: one slider, 0.25–4×, the Mac's Tracking speed on top): enough to tune the trackpad's feel, and is 1.00× a good default?
  - [x] P3.1 `CompanionSettings`: `pointerSpeed` (float, default 1.0) as a Flow; the pointer path collects it live (a new touch uses the current value). [R5: no negative-inertia setting] `pointer/PointerSettings.kt` (clamp, label, gain) + `PointerSettingsTest`.
  - [x] P3.2 The Pointer panel (`PointerSpeedSheet`, a bottom sheet from the "Speed" key next to Launch Claudesk while the keyboard is down): the slider (saved when the finger leaves), the value, Default speed, and the dry-run banner repeated in the sheet (it is its own window, so dry_tap can see it). [R5]
  - [x] P3.3 `drive-pointer.sh mac` (moves only; `hid_move` in `lib-mac-focus.sh`, greenlight-gated, pinned and self-tested) and `drive-pointer.sh speed`. [Narrowed: no agent clicks or scrolls on the shared Mac; the operator already did those in hand at P2.verify-human.2b.]
  - [x] P3.4 Docs: arch → "Trackpad" (replaces "Trackpoint + TransferCurve") + a Key Decision + "Revision 2026-12-12"; wbs WP5 rewritten as built, and WP6 6.3 and its criterion now cover trackpad feel and the speed default; roadmap M2 bullet; CLAUDE.md structure + WP5 bullet. `probes/check-probes.sh` → 0.
  - [x] verify-auto — evidence (2026-12-12):
    - `zsh -lc './scripts/verify-auto.sh'` → exit 0, `verify-auto: OK`: 451 tests, 0 failures (PointerSettingsTest 4 new), no compiler warnings, manifest guard OK, input-safety pins OK.
    - `bash scripts/test-check-adb-input-safety.sh` → 79 passed, 0 failed (new: the hid_move guards, the no-greenlight exit 4, the mac_guard pin, a caller that doesn't source lib-mac-focus).
    - `bash -n probes/m2wp5/drive-pointer.sh scripts/lib-mac-focus.sh` → ok. `bash probes/check-probes.sh` → OK (hygiene).
  - [x] verify-self — 5/5 phone and CLI outcomes PASS; the Mac outcome passed under the greenlight at verify-human
    - [x] Gate + PointerSettingsTest. evidence: `verify-auto.sh` → exit 0; PointerSettingsTest 4/4.
    - [x] hid_move self-test. evidence: `test-check-adb-input-safety.sh` → 79 passed, 0 failed (both guards → DOWN/MOVEs/UP; Mac guard fails → 3; no greenlight → 4; mac_guard pin).
    - [x] Speed panel. evidence: dry_tap Speed → "Pointer speed", "1.00×", the slider [37,1758][1043,1874], "Default speed", the banner; `check-ui-safe-area.sh … "Pointer speed"` → exit 0, 11 nodes (the sheet was visible to the guard).
    - [x] `drive-pointer.sh speed`. evidence: exit 0. 0.25× → 37 counts, 4× → 597 for the same 80 dp move; 4.00× survives a relaunch; Default → 1.00× (restored; the next dry run moved 149).
    - [x] No regression. evidence: `drive-pointer.sh dry` and `disabled` → exit 0.
    - [x] Mac move (ioreg (1,2) + the pointer moves). Run at verify-human with the operator's greenlight (P3.verify-human.2): PASS.
    - [x] align: Speed panel — evidence: `/private/tmp/claude-501/s/044500174178/scratchpad/p3vs/speed-panel.png`; the same 80 dp move gave 0.25× 37 / 1.00× 149 / 4.00× 597 counts.
  - [x] verify-human — the operator approved (2026-12-12)
    - [x] P3.verify-human.1: Speed panel in hand (R5: one slider, 0.25–4×, the Mac's Tracking speed on top): enough to tune the feel, and is 1.00× a good default? — operator 2026-12-12: "good" (1.00× stays the default)
    - [x] P3.verify-human.2 (destructive, needs OK): `MAC_GREENLIGHT=1 probes/m2wp5/drive-pointer.sh mac` (~1 min: a scratch TextEdit document takes focus, the Mac pointer moves ~120 dp worth, no clicks or keys), for ioreg (1,2) + the pointer-moved evidence. Or accept the operator's in-hand use at P2.verify-human.2b instead. — operator greenlight "go" 2026-12-12. Ran `MAC_GREENLIGHT=1 probes/m2wp5/drive-pointer.sh mac` → exit 0: the pointer moved (400 513) → (526 513); ioreg during the move showed a Bluetooth HID device, vendor 0x00E0, usage (1,2). The scratch document was closed unsaved.
  - [x] verify-codify — new: `probes/m2wp5/test-drive-pointer.sh` (stub adb/osascript/open). `mac` without MAC_GREENLIGHT exits 4 with **zero** Mac or phone calls (the P3 verify-self finding); an unknown mode or wrong arg count is usage (exit 2). It fails against the old code (which called adb before refusing). Wired into `probes/test-check-probes.sh`. Everything else was already pinned: PointerSettingsTest, the hid_move cases in test-check-adb-input-safety, and the speed/dry/disabled driver modes as device checks.
    Test scope: full — last phase. `gradlew clean` then `zsh -lc './scripts/verify-auto.sh'` → exit 0 (15 s): 451 tests, 0 failures, 0 errors across 30 suites; `bash probes/test-check-probes.sh` → 70 passed, 0 failed; `bash scripts/test-check-adb-input-safety.sh` → 79 passed; all `scripts/test-*.sh` pass.

## Code-Quality Review — m2-wp5-trackpoint

Ship 14b40ca, 2026-12-12. Reviewer subagent: 0 CRITICAL, 2 MAJOR, 4 MINOR. drive_mode=autopilot, so all six were auto-backlogged (`backlog-quality-findings.md` → `# m2-wp5-trackpoint — 2026-12-12`).

### Strengths
- The pure/impure split is followed. The trackpad maths is pure and unit-tested piece by piece, and the stop rules sit in `PointerController`, outside Compose, so the WP4 CRITICAL rule is tested directly.
- `HubPointerSink` logs once per gesture with no coordinates, sends one report to be refused and counts the rest (block, don't buffer), and decides the dry run once per gesture.
- The safety pins grew with the drivers (`dry_drag`, `hid_move`, HID_LABELS, mutation self-tests). `test-drive-pointer.sh` pins the verify-self TextEdit-on-refusal finding.
- The drivers follow the shell conventions in CLAUDE.md (no `grep -q` at the end of a pipe, `</dev/null`, streamed logcat, a fresh dump each time).
- The spec change mid-feature is well recorded across arch.md, the Key Decision and the revision log.

### Issues
**CRITICAL**
- (none)

**MAJOR**
- [workflow-system/product/vision.md:23, :63; roadmap.md:46; wbs.md:11, :17; CLAUDE.md:8; arch.md:173] The trackpoint-to-trackpad change only partly reached the product docs. vision.md still rules out "a full-screen touchpad", and the M2 exit criteria still say "trackpoint feel". — WP6 acceptance and later planning read these. The vision.md change needs the operator's OK.
- [pointer/Trackpad.kt:172] `holdButton(bit) { waitForUpOrCancellation() }` ends when the thumb slides off the button's area, not only when it lifts, so a Left-hold drag can drop early. The KDoc ("returns when the finger lifts") claims more than the code does. — Fails safe (releases), but drag is a spec'd gesture.

**MINOR**
- [pointer/PointerController.kt:10, PointerSink.kt:6, test-check-adb-input-safety.sh:108, check-ui-safe-area.sh:5] Names from the rejected design remain: "trackpoint", `push`, "nub".
- [probes/m2wp5/drive-pointer.sh:40, :262] The usage `sed -n '2,36p'` misses the last header line (exit codes 3 and 4).
- [probes/m2wp5/drive-pointer.sh:22] The `speed` mode resets to 1.00× rather than restoring the previous value, and only on success; an early return leaves 0.25× or 4× saved.
- [scripts/lib-adb-guard.sh:103, lib-mac-focus.sh:87] `dry_drag` and `hid_move` duplicate the touch-stream loop; drive-pointer.sh computes dp offsets in three places.

### Assessment
Well built, and it leaves the codebase better. The rules that are hard to get right are pinned mechanically: stop in a `finally`, block don't buffer, log once per gesture, no coordinates. The debt is mostly documents (vision.md and the M2 exit criteria still describe the trackpoint), plus one code item: the button hold ending when the thumb leaves the button's area.

### If you disagree
Mark a finding `[DISMISSED]` here before `feature-finalize` archives the WIP.

## Retrospect
- **What changed in our understanding:** the operator wants the phone to behave like the device they already know (a laptop trackpad), not like a TrackPoint. The M2 research had picked rate control on the strength of IBM's TrackPoint literature, but the plan's premise (offset → velocity, negative inertia) was a stand-in for force that a touchscreen can't feel, and a laptop trackpad's position control is what the hand expects. A quick-research pass confirmed it: desktop trackpads (libinput, Android's AccelerationCurve) use position control with a velocity-dependent gain.
- **Assumptions that held:**
  - The phase split: Phase 1's pure plumbing survived the model change untouched. That covers the queue, sink, remainder, pacer, scroll mapper and the cancel-in-a-finally controller, so the rework was about 300 lines of maths and UI.
  - The dry-run banner gate.
  - One log line per gesture.
  - Block, don't buffer.
- **Assumptions that were wrong:**
  - The control model itself (trackpoint → trackpad, operator, at P2 verify-human).
  - That adb could drive every gesture. It's one finger, so the two-finger scroll and a held button during a move are unit-tested (`TwoFingerScroll`, `PointerControllerTest`) and the operator checked them by hand.
  - That a tap on an M3 Slider sets it: inside a ModalBottomSheet it needs a drag.
  - That the dry-run banner is visible from a bottom sheet: the sheet is its own window, so the banner is repeated there.
- **Approach delta:**
  - Spec revision R1–R5 mid-feature: TransferCurve and NegativeInertia were deleted and replaced by TrackpadGain + OneEuroFilter + a position-control PointerMotion.
  - The scroll strip became two-finger scroll, a tap on the pad does nothing, and dedicated buttons stayed (operator).
  - Decision A: down to one finger ends a scroll.
  - Settings shrank to one speed slider.
  - The Mac check was narrowed to a move; clicks and scroll were left to the operator's hand on the shared Mac.
  - Two fixes in verify-self: Mac mode now refuses before its trap; the scroll re-anchors on a finger swap.
- **Communicate:** **Feature complete:** M2 WP5 Trackpad has shipped (commit 14b40ca). The phone's Keyboard & mouse mode now has a laptop-style trackpad (one finger points, two scroll, a tap does nothing) with dedicated Left/Right click buttons and a pointer-speed slider, sharing the screen with the soft keyboard one tap apart. To see it, put the keyboard down in Keyboard & mouse mode. Requester = operator: closure notice for self-record.

## Current Node
- **Path:** Feature > complete (archived)
- **Active scope:** none. WP5 shipped (14b40ca) and finalized 2026-12-12.
- **Blocked:** none
- **Unvisited:** none (next: M2 WP6 acceptance)
- **Open discoveries:** none (review findings backlogged: `backlog-quality-findings.md` → `# m2-wp5-trackpoint — 2026-12-12`)

## Discoveries
[SHORTCUT-2026-12-12] P1.verify-self — The runner FAILed two outcomes. (1) The pacer outcome's wording "≤1 report per 10 ms" contradicted the plan's own "120 Hz ~100/s"; the code meets spec AC 4, so only the wording was corrected (outcome, Assumed 6, P1.3). (2) "Notice once" wasn't pinned through HidHub: two HidHubPointerSinkTest cases were added (an extension of P1.6's test). A fresh runner subagent re-checked both: PASS.
[SHORTCUT-2026-12-12] P3.3 (drive-pointer.sh mac) — The verify-self runner found, by reading the code, that `macrun` set its TextEdit-closing EXIT trap before the greenlight check, so a run without MAC_GREENLIGHT would still `tell application "TextEdit"` on the shared Mac; also a pointer parked at the screen edge would read as a false "didn't move". Fixed in place: `_mac_greenlit` first, and the move heads toward the screen centre. A fresh runner re-checked with stub osascript/adb/open: exit 4, 0 stub calls; branch logic confirmed; pins OK.
