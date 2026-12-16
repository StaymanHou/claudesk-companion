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
- Send (⌘↵). Focusing the Prompt editor (⌘⇧O, WP1) folds into Dictate (WP5).

WP3 builds this surface **without dictation**: Dictate is a disabled placeholder until WP5. It also builds the M4 deliverable "which buttons were used": a per-key **usage record**.

**Revised at spec review (operator, 2026-12-16):**
- no trackpad; a **scroll strip** instead;
- agent keys **not** labelled with plain numbers (plain numbers are for typing numbers);
- the **token keys** (1–5, A–C; agreed 2026-12-08, `vh` dropped 2026-12-16) and a hard-coded **shortcut row** join WP3;
- **no Prompt key**: Dictate will focus the Prompt editor itself (prior `no-setup-only-keys`);
- Usage moves off the main screen.

## User Stories
- As the operator, travelling with only the Mac mini, a monitor and the phone, I want to switch to the workspace whose agent needs me with one tap on the phone, so that I don't need a keyboard to move between agents.
- As the operator, I want to answer a CC menu (a number, a letter, ↑/↓, Enter, Esc) right after an agent key, so that I can unblock an agent from the phone.
- As the operator, I want to scroll Claude Code's output from the phone while I dictate, so that I can read long agent messages and talk at the same time.
- As the operator, I want one-tap macOS shortcuts (⌘Tab and a few more), so that common moves don't need Keyboard & mouse mode.
- As the operator, I want to send with a deliberate swipe on the same key I dictate with, so that the dictation flow ends under the same thumb, and neither a stray tap nor a resting thumb can send.
- As the operator, I want the app to reopen in the mode I last used, so that Companion mode is one launch away on a working day.
- As the operator (tuning the button set for M5), I want a count of every key press with Copy, so that the dogfood day says which keys earned their place and which were never touched.

## Acceptance Criteria

**Mode**
1. A **Companion** segment joins the mode switcher, after Keyboard & mouse. Switching is one tap, and the two labels fit without wrapping.
2. The selected mode is saved in DataStore (`CompanionSettings.lastMode`) and restored at launch through `Mode.fromName`. An unknown or missing name falls back to Keyboard & mouse.

**Keys and actions**
3. Companion mode shows:
   - **nine agent keys**, identified by **position, mirroring Claudesk's filmstrip** (left to right = ⌘⇧1…⌘⇧9; the index is stable while Claudesk runs, `filmstripTiles.ts`). They have **no plain-number labels**; the form is picked in the v2 mockup (Open Questions). The key last pressed is marked as "last sent". That's the phone's own memory, not Claudesk's state.
   - **token keys** `1` `2` `3` `4` `5` `A` `B` `C`: each types its text on the Mac, wherever focus is (CC's terminal answers a menu; the Prompt editor gets the text).
     - Measured set from backlog SURFACE-2026-12-08-M4-DICTATION-DESIGN-INPUTS (6).
     - No newline key: Enter in the Prompt editor already inserts a newline (WP1).
     - No `vh` key (operator, 2026-12-16): Claude reads a bare "1 … 2 …" as vh1/vh2 in context, so typing `1` is enough.
   - ⏎ beside `A` `B` `C` (with the typing keys), and the arrows ↑ ↓ ← → (← and → two rows tall);
   - **one Dictate/Send key** across the bottom row. In WP3 a tap shows "Dictation comes in WP5"; in WP5 a tap starts / stops dictation, focusing the Prompt editor itself first. **Swipe up = Send ⌘↵**, with a drag fill (see "Layout decisions"). There is no separate Send key;
   - a **shortcut row**, hard-coded: Esc, ⌘Tab, ⌘Space, Mission Control (⌃↑), ⌘C, ⌘V, ⌘Z;
   - a **scroll strip** (AC 10c);
   - a small **⋯** menu holding Usage (AC 12).
4. `companion/ClaudeskActions` (interface) has:
   - `focusWorkspace(n)`, `focusPrompt()` (kept for WP5's Dictate; no key of its own), `sendPrompt()`;
   - `arrow(dir)`, `enter()`, `escape()`;
   - `typeToken(token)`, `shortcut(s)`, `scroll(lines)`.
   
   `deliverText` is WP5's.
5. `HidClaudeskActions` maps them to pure `HidItem` sequences, unit-tested:
   - `focusWorkspace(n)` = Chord(⌘⇧, n) for 1–9; any other n is rejected (no item sent);
   - `focusPrompt()` = one Chord(⌘⇧, O) (WP1);
   - `sendPrompt()` = Chord(⌘, Return);
   - arrows, Enter and Esc = bare keys;
   - each token = its one `KeyMapper` key;
   - each shortcut = its chord (⌘Tab, ⌘Space, ⌃↑, ⌘C, ⌘V, ⌘Z);
   - `scroll(n)` = `HidItem.Pointer(wheel = n)` reports, no movement and no buttons.
6. Companion UI calls only `ClaudeskActions`, never `HidHub` or `HidService` directly (the stable seam for M5).

**Gating and feedback**
7. Every Companion control is disabled until the link is ready (`HidState.Connected`), exactly like Keyboard & mouse mode, or enabled in the debug dry run (`controlsEnabled`).
8. While the stored password is being typed (`HidHub.typingSecret()`), a press is refused: nothing is sent, and the strip says why (M3's notice). WP4 extends this to text runs.
9. Haptics through `LocalHapticFeedback`: `VirtualKey` on an accepted press, `Reject` on a refused one. The merged manifest gains no permission (no `VIBRATE`): the manifest guard passes unchanged.
10. Arrows repeat while held, through `KeyRepeat.during` (cancelled in its `finally`). If a key is disabled mid-hold (the link drops), the repeat stops. No other key repeats.

**Scroll strip** (operator, 2026-12-16: "a scroll bar that can let me scroll the left panel up and down without having to switch back to the keyboard and mouse mode … I'm talking while reading")
10c. A vertical strip: one finger dragging along it sends mouse-wheel reports (up = scroll up, as on a trackpad), sized like M2's two-finger scroll (`ScrollMapper`).
   - The Mac scrolls **whatever is under its pointer**, whatever has focus. So it scrolls Claude Code's output while the caret stays in the Prompt editor.
   - **The phone puts the pointer there itself** (operator, 2026-12-16: "I don't want to have to always remember to park the pointer"). At the start of each scroll gesture, before the first wheel report:
     - it **homes** the pointer with a large up-left move, which pins it in the **top-left corner** whatever its start;
     - it **nudges** the pointer to the left panel's middle in small paced steps, aimed at about (¼ width, 40 % height) of the 1920×1080 display. That's about (480, 430) in the operator's day-to-day layout: Claudesk near full screen, 50/50 split.
     - The nudge is an estimate. macOS speeds up fast pointer moves, so small steps keep the distance close to linear, and the target allows about ±200 px. verify-human confirms it lands in the CC panel.
     - It is pure: `HidClaudeskActions.scroll` = home + nudge + wheel reports, unit-tested.
     - The whole sequence goes through the one HID queue, so nothing interleaves.
   - **Why the top-left:** the operator's hot corners (read 2026-12-16): top-left and top-right do nothing, bottom-left = Launchpad, bottom-right = Mission Control. Homing must never touch a bottom corner. If the operator ever sets a top-left hot corner, homing would trigger it.
   - **M5 refinement:** with the network link, Claudesk can scroll its CC panel on command, which is exact and needs no pointer.
   - The gesture loop cancels in a `finally` (M2 rule).
   - The strip stays clear of Android's back-gesture edge: about 30 dp on each side, measured from `dumpsys window` `systemGestures`. If it can't, it uses `systemGestureExclusion`.
   - A drag counts once in the usage record as `scroll`.

**Usage record**
11. Each accepted press increments a per-key count in DataStore:
    - the keys are `agent1`…`agent9`, `tok1`…`tok5`, `tokA` `tokB` `tokC`, `up` `down` `left` `right` `enter` `esc`, `send` and `sendShort` (a swipe released short), each shortcut (`cmdTab` …), and `scroll`, plus `dictate`, reserved for WP5;
    - each press logs one line, `companion key=<name>`: names only, never text;
    - a refused press (secret typing) is **not** counted as used; it logs `companion key=<name> refused`;
    - the counting is pure and unit-tested.
12. A **Usage** view, reached from the ⋯ menu, lists every key with its count, including the zeros ("never touched" is the point). It offers **Copy**, which puts a plain-text table on the clipboard.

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
    - a token key answers a numbered / lettered question in CC, and types into the Prompt editor when that has focus;
    - the scroll strip scrolls CC's output with the caret in the Prompt editor, the pointer having started anywhere (homing + nudge land in the CC panel on the operator's monitor);
    - the shortcuts do what they say;
    - **swipe-to-send:** it sends a typed draft; a short swipe sends nothing; a thumb resting on the key sends nothing; the threshold is tuned by feel with `sendSwipeDp`, and the chosen value is recorded;
    - a quick feel check: key size, spacing, haptics.

## Out of Scope
- **Dictation** (WP5): the Dictate key stays a disabled placeholder; no `RECORD_AUDIO` request, no draft panel, no Deliver. (Token keys are no longer WP5's: they type straight to the Mac from WP3.)
- **`HidItem.TextRun` / `deliverText`** (WP4/WP5). `deliverText` exists on the interface only once WP5 needs it, or as a declared member WP3 doesn't call. Plan's choice; WP3 sends no text.
- **Workspace names and status on the agent keys** (M5: needs Claudesk's listener). No phone-side names either (operator: "I don't want to set names").
- A trackpad in Companion mode (operator: the top switcher is enough for pointing).
- A customizable shortcut row: hard-coded for now (operator: "hardcoded might be also fine").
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
- `[PRIOR: no-setup-only-keys]` (new, 2026-12-16) agrees: no Prompt key; Dictate focuses the Prompt editor itself (WP5).
- `[PRIOR: group-keys-by-effect]` (new, 2026-12-16) agrees: ⏎ beside A B C with the token keys; arrows apart; Esc in the top row.

## Open Questions
- [x] All settled at spec review (2026-12-16). The swipe threshold is tuned by feel at verify-human (below).

## Layout decisions (operator, 2026-12-16; mockups in `docs/reference/m4-wp3-companion-layout/`; the verdict below governs, not the drawings)
- **Agent keys = v2 A:** blank tiles in two rows (5 + 4), read left to right like Claudesk's filmstrip wrapped after the 5th (⌘⇧1…⌘⇧9). No numbers or names. The last tile the phone sent is outlined.
- **Top:** the shortcut row (**Esc**, ⌘Tab, ⌘Space, ⌃↑, ⌘C, ⌘V, ⌘Z, ⋯ → Usage), then the agent tiles. Esc lives up here: it's rarely used, so it isn't prominent (operator).
- **Middle:** the **scroll strip on the left**, for the left thumb, inset ~30 dp from the edge, clear of Android's back gesture. Right of it are the **typing keys**, `1`–`5` on one row and `A` `B` `C` **⏎** on the next (⏎ spans two columns; operator: these all add characters to the prompt box, unlike the function keys). Below them are the **arrows**: ← and → span two rows, with ↑ over ↓ in the middle.
- **Bottom:** **one Dictate/Send key across the full row**, under the right thumb, as in chat apps (operator: "the dictation button is almost always located in the lower right corner"). **Send ⌘↵ folds into it** (operator: "can we somehow just fold that into the dictation button?"): tap = start / stop dictation (WP5); **swipe up = Send** (operator picked "B + drag fill", 2026-12-16). There is no separate Send key.
  - **Swipe-to-send:** the key fills as the thumb travels up (the progress feedback the operator asked for). A haptic tick fires at the threshold, and releasing past it sends ⌘↵ (`sendPrompt()`). Released short, it springs back and nothing is sent. Movement beyond touch slop means a swipe, never a tap, so the two can't be confused. A thumb resting on the key can't send.
  - **The threshold starts at ~100 dp** (the WhatsApp/Telegram lock distance) and is **tuned by feel at verify-human** (operator: "I'll have to feel it to decide"). It is one named constant. A debug-only extra (`--ei sendSwipeDp N`, `src/debug`) changes it without a rebuild, so the operator can try several values in one sitting; the chosen value goes into the constant.
  - The gesture sends nothing until release, so a cancelled gesture (the link drops mid-swipe) sends nothing; the `finally` resets the fill.
  - Usage record: `send` counts a completed swipe; `sendShort` counts a swipe released short (it shows whether the threshold is too long).
  - In WP3 (no dictation yet), a tap shows "Dictation comes in WP5", and the send gesture works.
  - This replaces WP5's "Deliver → Send ⌘↵ under the thumb for 60 s". WP5's spec takes it as an input.

## Elicitation record
**Asked:**
- At spec review the operator first asked for pointer access. After the v1 mockup they settled it as no trackpad, plus a scroll strip.
- **Agent-key labels.** Q: numbers, names the operator sets, or names pulled into M4? A: none of those. Plain numbers are reserved for typing numbers, and no hand-set names. So the keys mirror the filmstrip by position (v2 mockup).
- **Prior.** Q: record `no-setup-only-keys`? A: "Record it as written" (design-priors.md).

**Assumed** (defaults taken without asking; flag any that are wrong):
1. A refused press (secret typing) isn't counted as "used". It logs `refused` instead.
1b. Shortcut set (hard-coded): ⌘Tab, ⌘Space, ⌃↑ (Mission Control), ⌘C, ⌘V, ⌘Z. Swapping one is a one-line change; the usage counts guide it. It resolves backlog SURFACE-2026-12-15-COMMON-MACOS-SHORTCUTS at WP3's finalize.
1c. Token keys type immediately (no draft). That is consistent with the streaming direction of backlog SURFACE-2026-12-15-M4-DICTATION-STREAM-TO-PROMPT, which WP5's spec still settles.
2. Usage counts are cumulative since install, with no Reset in WP3. Debug and release are separate apps, so their counts are separate too.
3. The Usage view (from the ⋯ menu) is a sheet (its own window). Like `PointerSpeedSheet`, it repeats `HidHub.DRY_RUN_BANNER` while the dry run is on, so the driver's `dry_tap` can work inside it.
4. Arrows repeat with the M2 timing (400 ms, then every 50 ms). Every other key fires once per tap.
5. `focusWorkspace(n)` outside 1–9 sends nothing (a programming error, caught by a test), not a clamp.
6. The Dictate placeholder is rendered disabled with a "WP5" / "soon" cue. It isn't hidden, so the layout the operator picks is the layout WP5 fills.
7. Mode memory is written on every switch. A first launch (nothing saved) opens Keyboard & mouse.
8. Esc gets no confirmation, even though it interrupts a running CC turn: one keystroke recovers it (arch already decided this).
9. The haptic is played by the UI on the press (accepted vs refused), which needs to know the outcome. So `ClaudeskActions` calls report whether the press was sent or refused (e.g. a small sealed `Press` result). Plan's detail.

## Work Tree
<!-- Written by /feature-plan. -->

## Current Node
- **Path:** Feature > spec
- **Active scope:** spec complete → feature-plan
- **Blocked:** none
- **Unvisited:** feature-plan, build/verify phases, ship, review-quality, finalize
- **Open discoveries:** none

## Discoveries
- [SURFACED-2026-12-16] feature-spec — arch.md exceeds size guard (478 lines); read headings plus the System Design and "Milestone 4 design detail" sections in full instead of the first 100 lines, since WP3's design lives there. Consider summarizing.
