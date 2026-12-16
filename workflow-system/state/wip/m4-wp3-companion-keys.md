---
drive_mode: autopilot
---

# Feature: M4 WP3 — Companion mode: keys and `HidClaudeskActions`

**Workflow:** feature
**State:** spec
**Created:** 2026-12-16
**Entry:** spec (complex feature)
**Source:** `workflow-system/product/wbs.md` → WP3; `arch.md` → "Milestone 4 design detail" → "Companion mode", "`ClaudeskActions` / `HidClaudeskActions`"

## Problem Statement

The app has one mode, Keyboard & mouse. To drive Claudesk from the phone without a keyboard (the M4 exit: a working day driving Claudesk from the phone), the operator needs a **Companion** mode. It is a control surface of big, separate keys that send Claudesk's existing hotkeys over the M2 HID link:
- agent keys 1–9 (⌘⇧1–9: promote filmstrip tile N; Claudesk then focuses that workspace's CC terminal);
- the nav keys (arrows, Enter, Esc) that answer CC's `AskUserQuestion` menus;
- Prompt (⌘⇧O focuses the Prompt editor, WP1) and Send (⌘↵).

WP3 builds this surface **without dictation**: Dictate is a disabled placeholder until WP5. It also builds the M4 deliverable "which buttons were used": a per-key **usage record**.

## User Stories
- As the operator, travelling with only the Mac mini, a monitor and the phone, I want to switch to the workspace whose agent needs me with one tap on the phone, so that I don't need a keyboard to move between agents.
- As the operator, I want to answer a CC menu (↑/↓, Enter, Esc) right after an agent key, so that I can unblock an agent from the phone.
- As the operator, I want Prompt and Send keys, so that the WP5 dictation flow has its two ends and I can send a draft I've already typed.
- As the operator, I want the app to reopen in the mode I last used, so that Companion mode is one launch away on a working day.
- As the operator (tuning the button set for M5), I want a count of every key press with Copy, so that the dogfood day says which keys earned their place and which were never touched.

## Acceptance Criteria

**Mode**
1. A **Companion** segment joins the mode switcher, after Keyboard & mouse. Switching is one tap, and the two labels fit without wrapping.
2. The selected mode is saved in DataStore (`CompanionSettings.lastMode`) and restored at launch through `Mode.fromName`. An unknown or missing name falls back to Keyboard & mouse.

**Keys and actions**
3. Companion mode shows:
   - nine agent keys labelled 1–9;
   - ↑ ↓ ← →, Enter (⏎) and Esc;
   - Prompt and Send (⌘↵);
   - a **Dictate** placeholder: disabled, and visibly "coming" (not a dead control mistaken for a broken one).
   
   The arrangement is the one the operator picks in the layout mockup (Open Questions).
4. `companion/ClaudeskActions` (interface) has `focusWorkspace(n)`, `focusPrompt()`, `sendPrompt()`, `arrow(dir)`, `enter()`, `escape()`. `deliverText` is declared for WP5 but not implemented in WP3 (see Out of Scope).
5. `HidClaudeskActions` maps them to pure `HidItem` sequences, unit-tested:
   - `focusWorkspace(n)` = Chord(⌘⇧, n) for 1–9; any other n is rejected (no item sent);
   - `focusPrompt()` = one Chord(⌘⇧, O) (WP1);
   - `sendPrompt()` = Chord(⌘, Return);
   - arrows, Enter and Esc = bare keys.
6. Companion UI calls only `ClaudeskActions`, never `HidHub` or `HidService` directly (the stable seam for M5).

**Gating and feedback**
7. Every Companion key is disabled until the link is ready (`HidState.Connected`), exactly like Keyboard & mouse mode, or enabled in the debug dry run (`controlsEnabled`).
8. While the stored password is being typed (`HidHub.typingSecret()`), a press is refused: nothing is sent, and the strip says why (M3's notice). WP4 extends this to text runs.
9. Haptics through `LocalHapticFeedback`: `VirtualKey` on an accepted press, `Reject` on a refused one. The merged manifest gains no permission (no `VIBRATE`): the manifest guard passes unchanged.
10. Arrows repeat while held, through `KeyRepeat.during` (cancelled in its `finally`). If a key is disabled mid-hold (the link drops), the repeat stops. Agent keys, Enter, Esc, Prompt and Send never repeat.

**Usage record**
11. Each accepted press increments a per-key count in DataStore. The keys are `agent1`…`agent9`, `prompt`, `send`, `up`, `down`, `left`, `right`, `enter`, `esc`, plus `dictate` reserved for WP5. Each press logs one line, `companion key=<name>`: names only, never text.
    - A refused press (secret typing) is **not** counted as used. It logs `companion key=<name> refused`.
    - The counting is pure and unit-tested.
12. A **Usage** view, reached from Companion mode, lists every key with its count, including the zeros ("never touched" is the point). It offers **Copy**, which puts a plain-text table on the clipboard.

**Device checks**
13. `probes/m4wp3/drive-companion.sh dry` (sources `lib-adb-guard.sh`; every tap is a banner-gated `dry_tap`) checks:
    - every key's dry-run summary in logcat (`chord ⌘⇧3`, `key ↑`, …);
    - with the link down and no dry run, every key is disabled;
    - the Usage view's counts went up by the presses made.
    
    `check-adb-input-safety.sh` pins the driver.
14. `scripts/check-ui-safe-area.sh com.claudesk.companion.debug "Companion"` passes with Companion mode in front.
15. `./scripts/verify-auto.sh` is green: ktlint, lint, unit tests, the manifest guard and the input-safety pins.
16. **verify-human** in `../claudesk-scratch` (operator):
    - the agent keys promote the right tiles;
    - right after an agent key, ↑/↓ + Enter answer an `AskUserQuestion`;
    - Prompt puts the caret in the Prompt editor, and Send sends it;
    - a quick feel check: key size, spacing, haptics.

## Out of Scope
- **Dictation** (WP5): the Dictate key stays a disabled placeholder; no `RECORD_AUDIO` request, no draft panel, no token keys, no Deliver.
- **`HidItem.TextRun` / `deliverText`** (WP4/WP5). `deliverText` exists on the interface only once WP5 needs it, or as a declared member WP3 doesn't call. Plan's choice; WP3 sends no text.
- **Workspace status on the agent keys** (M5: needs Claudesk's listener).
- Additional Claudesk keys (Stage ⇧⌘↵, New workspace ⌘⇧N, an Approve key): candidates that WP6's dogfood feedback decides for M5.
- Resetting the usage counts (the release and debug apps keep separate counts, so dry-run presses never pollute the release record).
- Landscape layout. Portrait only, like the rest of the app.
- Launch Claudesk and Unlock on the Companion screen: they stay in Keyboard & mouse mode, one tap away.

## Technical Constraints
- **No 3rd-party dependency:** platform Bluetooth HID (M2), Compose's built-in haptics, DataStore (already in). The probe check doesn't apply. The one external fact, Claudesk's hotkeys, was re-verified today (`../claudesk` `chordRegistry.ts` at v0.11.3: ⌘⇧1–9 promotes tile N; ⌘⇧O per WP1, `probes.md` §M4 WP1).
- **The M2 HID queue is the only path.** `HidClaudeskActions` builds `HidItem`s and hands them to `HidHub.send`, so chords never interleave (one serialized queue). The dry run logs each through `HidHub.summary`.
- **Permission minimalism:** the merged manifest stays on the M2–M4 allow-list. Haptics via `LocalHapticFeedback` need no permission.
- **Debug-only hooks go in `src/debug`** (M4 rule). WP3 should need none beyond the existing `hidDryRun` / `hidDisconnect` extras.
- **Logs:** key names only (`companion key=agent3`).
- **Gesture loops cancel in a `finally`** (M2 WP4 CRITICAL): reuse `KeyRepeat.during`, as `ModifierRow` does.
- **The device driver never types on the Mac.** It runs in the dry run only; anything that reaches the Mac is verify-human. Mid-run assertions read `adb logcat -d`, with clock-based marks (CLAUDE.md `am start` bullet).
- **The edge-to-edge safe area** is checked, not eyeballed (`check-ui-safe-area.sh`).
- **Existing code to build on:**
  - `ui/Mode.kt` (enum + `fromName`, no production caller yet);
  - `ui/ModeSwitcher.kt` (`CompanionApp`: the `rememberSaveable` mode, to be backed by `lastMode`);
  - `settings/CompanionSettings.kt`;
  - `ui/keyboard/Modifiers.kt` (`KeyRepeat`, `Usage` constants, `controlsEnabled` in `KeyboardMode.kt`);
  - `hid/HidHub.kt` (`send`, `typingSecret`, `dryRun`, `summary`);
  - `hid/HidDescriptor` modifier bits.

## Design priors consulted
- `[PRIOR: one-interface-no-app-switching]` agrees: Companion is a mode of the one app, one tap from Keyboard & mouse, and it remembers the last mode.
- `[PRIOR: visible-block-over-silent-buffer]` agrees: keys stay disabled until the link is ready, and a press during a secret run is refused with a reason, never queued.
- `[PRIOR: input-device-first]` agrees: the screen shows only controls (no workspace content, no status until M5).
- `[PRIOR: confirm-destructive-actions]` does **not** govern Enter, Esc or an agent key: the next keystroke undoes them (over-infer guard), so they get no dialog. It would govern a usage-count reset, which is out of scope.

## Open Questions
- [ ] **Layout (operator's choice, spatial → `/util-option-mockup`):** how the 3×3 agent grid, the nav cluster (arrows + Enter + Esc) and the Prompt / Dictate / Send row are arranged in portrait for one thumb, and where the Usage view's entry sits. Decided with a side-by-side mockup before `/feature-plan`. No research needed.

## Elicitation record
**Asked:** none at spec entry. The one operator-owned, expensive-to-reverse decision (the layout) goes to the mockup instead of prose.

**Assumed** (defaults taken without asking; flag any that are wrong):
1. A refused press (secret typing) isn't counted as "used". It logs `refused` instead.
2. Usage counts are cumulative since install, with no Reset in WP3. Debug and release are separate apps, so their counts are separate too.
3. The Usage view is a sheet (its own window). Like `PointerSpeedSheet`, it repeats `HidHub.DRY_RUN_BANNER` while the dry run is on, so the driver's `dry_tap` can work inside it.
4. Arrows repeat with the M2 timing (400 ms, then every 50 ms). Enter, Esc, agent keys, Prompt and Send fire once per tap.
5. `focusWorkspace(n)` outside 1–9 sends nothing (a programming error, caught by a test), not a clamp.
6. The Dictate placeholder is rendered disabled with a "WP5" / "soon" cue. It isn't hidden, so the layout the operator picks is the layout WP5 fills.
7. Mode memory is written on every switch. A first launch (nothing saved) opens Keyboard & mouse.
8. Esc gets no confirmation, even though it interrupts a running CC turn: one keystroke recovers it (arch already decided this).
9. The haptic is played by the UI on the press (accepted vs refused), which needs to know the outcome. So `ClaudeskActions` calls report whether the press was sent or refused (e.g. a small sealed `Press` result). Plan's detail.

## Work Tree
<!-- Written by /feature-plan. -->

## Current Node
- **Path:** Feature > spec
- **Active scope:** spec review + layout mockup
- **Blocked:** feature-plan waits on the layout choice
- **Unvisited:** layout mockup (util-option-mockup), feature-plan, build/verify phases, ship, review-quality, finalize
- **Open discoveries:** none

## Discoveries
- [SURFACED-2026-12-16] feature-spec — arch.md exceeds size guard (478 lines); read headings plus the System Design and "Milestone 4 design detail" sections in full instead of the first 100 lines, since WP3's design lives there. Consider summarizing.
