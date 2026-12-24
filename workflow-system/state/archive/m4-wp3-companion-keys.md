---
drive_mode: autopilot
---

# Feature: M4 WP3 — Companion mode: keys and `HidClaudeskActions`

**Workflow:** feature
**State:** Completed 2026-12-16 (shipped 6e88ee2; review-quality → refactor 6392e2e; finalized)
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


Problem statement unchanged (2026-12-16, F9b from Phase 1 verify-self): the failures were an accessibility-tree split (each key's label on a child node, its click/enabled state on the parent), a 2.5 s hint the check couldn't catch, and a clipped label. The keys behaved correctly (29/29 presses sent the right chord or key; with no link all were disabled where they act).
Problem statement unchanged (2026-12-16, F9b from Phase 3 verify-self): the usage record behaved as specified on the phone (32 rows, +2/+1, persisted, Copy logs a count); the failure was the driver's node parser, which a newly clickable ⋯ next to ⌘Z exposed.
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
10c. **[Deferred to M5 at Phase 2 verify-human, 2026-12-16: the pointer jump at each scroll start was "terrible"; the strip is hidden behind `CompanionTuning.SCROLL_STRIP` (off), its code and tests kept.]** A vertical strip: one finger dragging along it sends mouse-wheel reports (up = scroll up, as on a trackpad), sized like M2's two-finger scroll (`ScrollMapper`).
   - The Mac scrolls **whatever is under its pointer**, whatever has focus. So it scrolls Claude Code's output while the caret stays in the Prompt editor.
   - **The phone puts the pointer there itself** (operator, 2026-12-16: "I don't want to have to always remember to park the pointer"). At the start of each scroll gesture, before the first wheel report:
     - it **homes** the pointer with a large up-left move, which pins it in the **top-left corner** whatever its start;
     - it **nudges** the pointer into the left panel in small paced steps, aimed at about (360, 350) points of the 1920×1080 display (revised at build from (480, 430), so a 0.5–2.5× macOS acceleration error still lands in the left half in the operator's day-to-day layout: Claudesk near full screen, 50/50 split).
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
- **Middle:** ~~the scroll strip on the left~~ (hidden until M5, Phase 2 verify-human; when it returns it is flush with the 16 dp padding, operator: "remove the margin"). Right of it are the **typing keys**, `1`–`5` on one row and `A` `B` `C` **⏎** on the next (⏎ spans two columns; operator: these all add characters to the prompt box, unlike the function keys). Below them are the **arrows**: ← and → span two rows, with ↑ over ↓ in the middle.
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

- [x] Phase 1: Companion mode, `ClaudeskActions` and the keys  <!-- status: done 2026-12-16 -->
  **Observable outcomes:**
  - CLI: `./scripts/verify-auto.sh` exits 0. New unit tests pin `HidClaudeskActions`:
    - ⌘⇧1–9 → Chord(GUI|SHIFT, 1–9); 0 and 10 → no item;
    - ⌘⇧O; ⌘↵;
    - each token's `KeyMapper` key (`A` = Shift+a);
    - ⏎, the arrows, Esc;
    - the six shortcut chords (⌘Tab, ⌘Space, ⌃↑, ⌘C, ⌘V, ⌘Z);
    - a refused press (secret typing) returns `Refused` and sends nothing.
    
    The merged-manifest guard passes (no `VIBRATE`).
  - CLI (state-changing, debug app on the Pixel, dry run only): `probes/m4wp3/drive-companion.sh dry com.claudesk.companion.debug` exits 0. Through banner-gated `dry_tap`, every key logs its press, and the dry-run summary follows it:
    - `companion key=agent1`…`agent9`, then `HID dry-run: 1 items (keys=0 chords=1 …)`;
    - `tok1`…`tok5`, `tokA`…`tokC`, then `keys=1`;
    - `enter`, `up` `down` `left` `right`, `esc`, then `keys=1`;
    - each shortcut, then `chords=1`.
    
    Assertions read `adb logcat -d` from a clock-based mark.
  - CLI (debug app, `--ez hidDryRun false --ez hidDisconnect true`): a `uiautomator dump` shows every Companion key `enabled="false"`.
  - CLI: `scripts/check-ui-safe-area.sh com.claudesk.companion.debug "Companion"` exits 0 with Companion mode in front.
  - CLI: after the driver selects Companion and `relaunch`es the app (clear-task), the dump shows the Companion segment selected (mode memory).
  - Console: the run has no `AndroidRuntime` FATAL in logcat.
  **Alignment questions:**
  - The layout in your hand (v4 shape, minus the swipe and scroll, which come in Phase 2): key sizes, spacing, Esc up top. Still what you want?
  - Agent tiles with no numbers, only position (v2 A) and the "last sent" outline: does the outline help, or is it noise?
  - Shortcut set in action (⌘Tab, ⌘Space, ⌃↑, ⌘C, ⌘V, ⌘Z): any to swap?
  - Haptics: does a press feel distinct from a refused press?
  - [x] P1.1 `Mode.Companion` + `CompanionSettings.lastMode` (DataStore; `CompanionApp` reads and writes it; `Mode.fromName`'s production caller)  <!-- status: done -->
  - [x] P1.2 `companion/ClaudeskActions` (interface) + `HidClaudeskActions` (pure item sequences) + a `Press` result (`Sent` / `Refused` / `NotReady`). `HidHub` gains a send that reports refusal (secret typing) instead of only setting the notice  <!-- status: done -->
  - [x] P1.3 `ui/companion/`:
    - `CompanionMode`, the screen;
    - `ShortcutRow` (Esc + 6 chords + ⋯ placeholder);
    - `AgentTiles` (5 + 4, `contentDescription` "Workspace N", last-sent outline);
    - `TypingKeys` (1–5 / A B C ⏎);
    - `ArrowKeys` (← → two rows tall, `KeyRepeat.during` with its `finally`);
    - the Dictate/Send key as a placeholder (a tap shows "Dictation comes in WP5"; no swipe yet);
    - a scroll-strip placeholder slot.
    
    Gating via `controlsEnabled`. Haptics `VirtualKey` / `Reject`. Each press logs `companion key=<name>` (names only)  <!-- status: done -->
  - [x] P1.4 `probes/m4wp3/drive-companion.sh dry|disabled|mode` (sources `lib-adb-guard.sh`; `dry_tap` only; clock-based log marks) + its offline self-test; `check-adb-input-safety.sh` pins it  <!-- status: done -->
  - [x] verify-auto  <!-- status: done 2026-12-16 -->
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0 (`verify-auto: OK`: ktlint, lint, 630 unit tests / 0 failures incl. HidClaudeskActionsTest 18, CompanionControllerTest 6, ModeTest 4, HidHubTest send-outcome; merged-manifest guard: 8 permissions, no VIBRATE/INTERNET; input-safety pins: 8 input-sending scripts, 6 HID-button scripts)
    — evidence: `bash probes/m4wp3/test-drive-companion.sh` → exit 0 (`25 passed, 0 failed`: companion_nodes.py, logcheck.py, driver shape)
    — evidence: `bash scripts/test-check-adb-input-safety.sh` → exit 0 (`87 passed, 0 failed`, incl. the 5 Companion-label cases)
    — re-run after F9b (2026-12-16): `zsh -lc './scripts/verify-auto.sh'` → exit 0 (631 unit tests / 0 failures, incl. the new `dictateUnavailable` case; manifest guard 8 permissions; pins OK); `bash probes/m4wp3/test-drive-companion.sh` → 32 passed (Compose control-node shapes incl. the widened touch target); `bash scripts/test-check-adb-input-safety.sh` → 102 passed (pop-ups held/restored ×6, covered tap point ×6, relaunch MainActivity retry ×2); `bash -n` on lib-adb-guard.sh and drive-companion.sh → ok
  - [x] verify-self  <!-- status: done 2026-12-16 (full re-run after F9b: 6/6 PASS) -->
    — full re-run (fresh subagent, 2026-12-16, after F9b):
      — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0; HidClaudeskActionsTest 18/18, CompanionControllerTest 7/7; manifest 8 permissions, no VIBRATE
      — evidence: `bash probes/m4wp3/drive-companion.sh all com.claudesk.companion.debug tmp/m4wp3-p1b/drive` → exit 0 in 177 s, 35 ok, "drive-companion all: 0 failure(s)": 29 keys clickable/enabled/≥ 48 dp; each press = `companion key=<name>` + exactly one dry-run item (15 chords, 14 keys); Dictate sends nothing; mode memory both ways; no link → all 29 disabled; heads-up pop-up setting 1 before and after
      — evidence: `bash scripts/check-ui-safe-area.sh com.claudesk.companion.debug "Companion"` → exit 0, 95 nodes inside y 121–2337
      — evidence: `adb logcat -d -T <mark>` → 0 AndroidRuntime E/F, crash buffer empty
      — align evidence: tmp/m4wp3-p1b/companion.png (layout; tile 9 outlined; ⌘Space whole; ⋯ dim placeholder, whole)
    — first run (before F9b):
    - [x] P1.vs.1 verify-auto gate + unit tests + manifest (no VIBRATE)  <!-- status: PASS -->
      — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0; HidClaudeskActionsTest 18 / CompanionControllerTest 6 pass; merged manifest VIBRATE count 0
    - [x] P1.vs.2 drive-companion.sh dry: every key's press + dry-run summary  <!-- status: fixed in F9b, re-verified 2026-12-16 -->
      — fixes: `companion_nodes.py` reads the control (the unlabelled parent whose bounds hold the label node: Compose 1.13's dump shape, as for Material's own buttons; wider for keys under 48 dp); the Dictate hint is asserted from its log line (`companion key=dictate unavailable`); arrows send on touch-down (a quick ↑ tap was lost to KeyRepeat's async first send); `lib-adb-guard.sh`: pop-ups paused during a run + restored, a covered tap point refused, `relaunch` waits for MainActivity and re-sends a swallowed first intent (an install left the HID probe activity in front)
      — re-verify: `bash probes/m4wp3/drive-companion.sh dry com.claudesk.companion.debug tmp/m4wp3-p1/rev` → exit 0, 32 ok lines, "drive-companion dry: 0 failure(s)"; heads-up setting 1 before and after
    - [x] P1.vs.3 no link → every key disabled  <!-- status: fixed in F9b, re-verified 2026-12-16 -->
      — re-verify: `bash probes/m4wp3/drive-companion.sh disabled com.claudesk.companion.debug tmp/m4wp3-p1/rev2` → exit 0, "ok - no link: all 29 Companion keys disabled"
    - [x] P1.vs.4 check-ui-safe-area "Companion"  <!-- status: PASS -->
      — evidence: `bash scripts/check-ui-safe-area.sh com.claudesk.companion.debug "Companion"` → exit 0, "checked 95 node(s) … y 121-2337 … OK"
    - [x] P1.vs.5 mode memory across relaunch  <!-- status: PASS -->
      — evidence: drive.log "ok - Keyboard & mouse selected → a relaunch opens Keyboard & mouse", "ok - Companion selected → a relaunch opens Companion"
    - [x] P1.vs.6 no AndroidRuntime FATAL  <!-- status: PASS -->
      — evidence: `adb logcat -d -T <mark>` → 0 E/F AndroidRuntime lines; crash buffer 0 lines
    - [x] P1.vs.7 "⌘Space" clipped to "⌘Spac" in the shortcut row  <!-- status: fixed in F9b, re-verified 2026-12-16 -->
      — re-verify: screenshot tmp/m4wp3-p1/top-rev.png: "Esc ⌘Tab ⌘Space ⌃↑ ⌘C ⌘V ⌘Z ⋯", all whole (weights by label length, 12 sp)
    - [x] align: layout / last-sent outline / shortcut set — evidence: tmp/m4wp3-p1/companion.png (tile 9 outlined after pressing 1–9; ⌘Space clipped)  <!-- status: CAPTURED -->
    - [x] align: haptics — evidence: undrivable (feel in the hand); code path `feel(haptic, Press)`  <!-- status: CAPTURED -->
  - [x] verify-human  <!-- status: done 2026-12-16 (F13); operator asked why the scroll strip has a left margin: intentional (Android back-gesture zone, 30 dp), moved to Phase 2 as a decision -->
    - [x] P1.verify-human.1 Happy path on the real Mac (`../claudesk-scratch`, debug app with the link): agent tiles 1–3 promote the matching filmstrip tiles; right after a tile, `1` / `A` / ↑↓ + ⏎ answer an `AskUserQuestion`; ⌘Tab / ⌘Space / ⌃↑ do what they say; a press refused while no link is up feels different. (kind a + d: types on the shared Mac, haptics are feel)  <!-- status: ok (operator 2026-12-16: "all good for now") -->
    - [x] P1.verify-human.2 Layout in the hand (evidence tmp/m4wp3-p1b/companion.png): key sizes, spacing, Esc up top, the Dictate placeholder ("Dictation comes with WP5" on tap, spec Assumed 6), the shortcut row's narrow keys (Esc ~40 dp wide; Compose widens its touch target to 48 dp). Still what you want? (kind a/b)  <!-- status: ok (operator 2026-12-16: "all good for now") -->
    - [x] P1.verify-human.3 Agent tiles without numbers (v2 A) + the "last sent" outline (tile 9 in the screenshot): helps, or noise? (kind a)  <!-- status: ok (operator 2026-12-16: "all good for now") -->
    - [x] P1.verify-human.4 Shortcut set (⌘Tab, ⌘Space, ⌃↑, ⌘C, ⌘V, ⌘Z): any to swap? (kind a)  <!-- status: ok (operator 2026-12-16: "all good for now") -->
  - [x] verify-codify  <!-- status: done 2026-12-16 -->
    Test scope: full — suite not long (runtimes.md `./scripts/verify-auto.sh` Last 26s; this run 5s)
    — new: `DriverKeyTableTest` (2): probes/m4wp3/keys.tsv lists every CompanionKey once, in order, with its usage name and description, and each row's kind (chord / key) is what the key sends. Existing coverage kept: HidClaudeskActionsTest 18, CompanionControllerTest 7, ModeTest 4, HidHubTest send-outcome; drive-companion self-test 32; guard/pin self-test 102. The consuming surface (the app's Companion mode on the Pixel) is driven end to end by `probes/m4wp3/drive-companion.sh all` (verify-self evidence above), incl. quick arrow taps.
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0 (DriverKeyTableTest tests=2 failures=0); `bash probes/m4wp3/test-drive-companion.sh` → 32 passed; `bash scripts/test-check-adb-input-safety.sh` → 102 passed

- [x] Phase 2: Swipe-to-send and the scroll strip  <!-- status: done 2026-12-16 (send-then-Docs added; scroll strip built, then switched off until M5 at verify-human) -->
  **Relevance check (before Phase 2):**
  - Requester still needs this: yes — the operator chose swipe-to-send (B + drag fill) and the scroll strip at spec review, and approved Phase 1 with the strip's margin left to Phase 2.
  - Requirements unchanged: yes — plus the strip-margin decision added at Phase 1 verify-human.
  - Solution still feasible: yes — the pointer sink, ScrollMapper and KeyRepeat patterns exist; the homing nudge is an estimate verified on the Mac later.
  - No superior alternative discovered: yes — none (Claudesk-side scroll is M5).
  **Verdict:** proceed
  **Observable outcomes:**
  - CLI: `./scripts/verify-auto.sh` exits 0, with new unit tests:
    - `SendSwipe` (pure):
      - fill = travel / threshold, clamped;
      - the threshold crossed once (the tick);
      - release past it → `Send`, release short → `Short`;
      - cancel → nothing;
      - movement under touch slop → `Tap`.
    - `PointerHoming` (pure):
      - the home burst is enough −127/−127 reports to pin any display up to 8K in the top-left corner;
      - the nudge is small paced steps summing to the target, aimed at (360, 350) points of 1920×1080 (revised at build from (¼ w, 40 % h): a 0.5–2.5× acceleration error then stays inside the left half, x 180–900, y 175–875);
      - no report has buttons.
    - `HidClaudeskActions.scroll`: home + nudge happen once per gesture, before the first wheel report.
  - CLI (state-changing, debug app on the Pixel, dry run only): `probes/m4wp3/drive-companion.sh swipe` exits 0, using `dry_drag` on the Dictate/Send key:
    - a long swipe logs `companion key=send` then `HID dry-run: 1 items (keys=0 chords=1 …)`;
    - a short swipe logs `companion key=sendShort` and no dry-run send;
    - a tap logs the WP5 hint, not a send;
    - after `--ei sendSwipeDp 60` (a debug extra in `src/debug`), a 70 dp swipe sends.
  - CLI (state-changing, debug app, dry run only): `probes/m4wp3/drive-companion.sh scroll` exits 0. A `dry_drag` down the strip logs one `companion key=scroll` and one pointer-gesture summary whose first reports are the home burst, then the nudge, then non-zero wheel.
  - CLI: the strip's bounds in the dump lie outside `dumpsys window` `systemGestures` (left), or the app logs that it sets `systemGestureExclusion` on it.
  - CLI (state-changing, debug app, dry run only): a `dry_drag` down the strip starting inside the 30 dp edge zone (debug variant flush with the padding) and one starting outside it: each logs one `companion key=scroll`, and the app never leaves the front (no back navigation) — evidence for the margin decision.
  - CLI: `check-ui-safe-area.sh` still exits 0.
  **Alignment questions:**
  - Swipe-to-send threshold by feel: try `sendSwipeDp` 60 / 100 / 140 on the live Mac (a typed draft in `../claudesk-scratch`). Which feels right? It becomes the constant.
  - The drag fill: clear enough while your eyes are on the Mac (with the threshold tick)?
  - The scroll strip in action: the Mac pointer jumps to the left panel at each scroll start. OK, or distracting?
  - (decision) Strip speed: one wheel notch per 16 dp (M2's two-finger scroll). Too fast or too slow for reading CC output?
  - (decision) The strip's left margin (operator, Phase 1 verify-human: "why the margin to the left of the scroll strip?"). It's the 30 dp back-gesture zone (16 dp padding + 14 dp inset). Options: keep the inset; or flush with the 16 dp padding + `systemGestureExclusion` on the strip (Android honours ≤ 200 dp per edge, the strip is ~380 dp tall). verify-self drags at both insets and logs any back gesture; the operator tries both by feel.
  - [x] P2.1 `SendSwipe` (pure state machine) + the Dictate/Send key's drag fill, tick (`GestureThresholdActivate`), `Confirm` on send, spring-back, `finally` reset; usage names `send` / `sendShort`  <!-- status: done -->
  - [x] P2.2 Debug tuning hook in `src/debug` (`--ei sendSwipeDp N`, logged as `companion sendSwipeDp=N`), with a release no-op; the threshold is one named constant  <!-- status: done -->
  - [x] P2.3 `PointerHoming` (pure) + `ClaudeskActions.scroll` session (home + nudge once, then `ScrollMapper` wheel reports through `HidHub.openPointerSink`, closed in a `finally`); the strip UI clear of the back-gesture edge  <!-- status: done -->
  - [x] P2.4 Driver: `drive-companion.sh swipe|scroll` (`dry_drag`; durations asserted from app-logged values, never host sleeps)  <!-- status: done -->
  - [x] P2.5 **Send, then Docs** (operator change request while dogfooding, 2026-12-16: "after the prompt got sent out, I'd love to have it automatically switch to the Docs tab … that's basically my default flow … probably don't need a key for that"). A completed swipe-to-send sends ⌘↵ (`sendPrompt()`) and then, only if that was sent, ⌘⇧K (a new `ClaudeskActions.showDocs()`). No new key. Checked in `../claudesk` (read-only): ⌘⇧K selects the Docs panel and doesn't toggle it (`panelHost.ts` `panelForChord`, gated by the workflow-features gate, which the operator has on); `PromptPanel.send` reads, injects, archives and clears the draft inside the ⌘↵ keydown, so a ⌘⇧K right after can't lose the prompt. Unit tests: the send sequence; Docs not sent when the send was refused. Device: the swipe's dry-run lines show two chords. verify-human: the Docs tab comes up after a real send.  <!-- status: done 2026-12-16 -->
  - [x] verify-auto  <!-- status: done 2026-12-16 -->
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0 (`verify-auto: OK`; SendSwipeTest 7, PointerHomingTest 9, HidClaudeskActionsTest 20 incl. the scroll session, CompanionControllerTest 9, DriverKeyTableTest 2; manifest 8 permissions; pins OK)
    — evidence: `zsh -lc './gradlew assembleRelease'` → BUILD SUCCESSFUL (the src/release no-op `CompanionDebugExtras` compiles)
    — evidence: `bash probes/m4wp3/test-drive-companion.sh` → 37 passed (node_box incl. "a layout container is not the control"); `bash -n probes/m4wp3/drive-companion.sh` → ok
    — after the F12 back-loop (strip off, 2026-12-16): `zsh -lc './scripts/verify-auto.sh'` → exit 0; `./gradlew assembleRelease` → BUILD SUCCESSFUL; `test-drive-companion.sh` → 40 passed; `bash -n drive-companion.sh` → ok; the strip renders only `if (CompanionTuning.SCROLL_STRIP)` (false)
    — after P2.5 (2026-12-16): `zsh -lc './scripts/verify-auto.sh'` → exit 0 (HidClaudeskActionsTest 21 incl. "showDocs is cmd shift K"; CompanionControllerTest 9 incl. Docs only after a sent prompt); `test-drive-companion.sh` → 40 passed (chord2); `test-check-adb-input-safety.sh` → 102 passed (relaunch focus must hold)
  - [x] verify-self  <!-- status: done 2026-12-16 (P2.1–P2.4 full run + P2.5 scoped re-check) -->
    - [x] P2.vs.8 (P2.5) swipe re-check: 150 dp → two one-chord sends (⌘↵, ⌘⇧K) + `companion key=send`; short / tap / tuned threshold as before  <!-- status: PASS -->
      — evidence: `bash probes/m4wp3/drive-companion.sh swipe com.claudesk.companion.debug tmp/m4wp3-p25v/drive` → exit 0, 0 failures; swipe-150.log two "HID dry-run: 1 items (keys=0 chords=1 …)" lines then "companion key=send"; HidClaudeskActionsTest "showDocs is cmd shift K", CompanionControllerTest calls [sendPrompt, showDocs, sendPrompt] (Docs skipped after a refused send); crash buffer empty; heads-up 1/1
    - [x] align: Send, then Docs — two chords per send in the dry run; the Docs tab on the real Mac is the operator's to see  <!-- status: CAPTURED -->
    - [x] P2.vs.9 after F12 (strip off): `drive-companion.sh all` → exit 0, 41/41 (keys 29/29; swipe incl. two chords; scroll "skipped"; mode; disabled); no "Scroll strip" node; "Type 1" / "Arrow left" at x 42 px (16 dp padding); safe area 93 nodes OK; crash buffer empty; heads-up 1/1  <!-- status: PASS -->
      — evidence: tmp/m4wp3-p2f/drive.log "drive-companion all: 0 failure(s)"; tmp/m4wp3-p2f/ui.xml; tmp/m4wp3-p2f/safe-area.log
    - [x] align: the screen without the strip — tmp/m4wp3-p2f/companion.png (keys span 42–1038 px; no clipped text)  <!-- status: CAPTURED -->
    - [x] P2.vs.1 gate + SendSwipe / PointerHoming / scroll-session tests  <!-- status: PASS (plan text drift on the nudge target fixed: see the outcome) -->
      — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0; SendSwipeTest 7/7, PointerHomingTest 9/9, HidClaudeskActionsTest 20/20, CompanionControllerTest 9/9; cancel sends nothing by construction (`SendSwipe` decides only in `release()`; `DictateSendKey` acts only on a non-null `end`)
    - [x] P2.vs.2 swipe: 150 dp → send + one chord; 75 dp → sendShort, nothing; tap → dictate unavailable; sendSwipeDp 60 → 75 dp sends  <!-- status: PASS -->
      — evidence: `bash probes/m4wp3/drive-companion.sh all com.claudesk.companion.debug tmp/m4wp3-p2v/drive` → exit 0, 0 failures (incl. the Phase 1 regression: 29/29 keys)
    - [x] P2.vs.3 scroll: one `companion key=scroll`, the 185-item homing batch, then a wheel-only gesture (scroll=12)  <!-- status: PASS -->
      — evidence: scroll-default.log "HID dry-run: 185 items (keys=0 chords=0 waits=61 pointers=124)", "pointer gesture 12 reports (buttons=0 motion=0 scroll=12 …)"; order fixed in `HidScroll.begin()`
    - [x] P2.vs.4 strip outside the back-gesture zone (x 79 px vs zone end 78 px) + `systemGestureExclusion`  <!-- status: PASS -->
    - [x] P2.vs.5 drag inside the zone (flush strip, x=60 px) and outside: each scrolled 12 notches, the app stayed in front  <!-- status: PASS -->
    - [x] P2.vs.6 safe area 95 nodes OK; no crash; heads-up setting 1/1  <!-- status: PASS -->
    - [x] align: threshold — dry-run: 100 dp default: 150 sent, 75 short; 60 dp: 75 sent (feel is the operator's)  <!-- status: CAPTURED -->
    - [x] align: drag fill — at rest no fill (tmp/m4wp3-p2v/companion.png); fill/tick/confirm in code  <!-- status: CAPTURED -->
    - [x] align: pointer jump — one 185-item batch (~0.4 s+) per scroll start; landing on the Mac not measured (greenlit check not run)  <!-- status: CAPTURED -->
    - [x] align (decision): strip speed — 206 dp of drag → 12 notches (~17 dp/notch)  <!-- status: CAPTURED -->
    - [x] align (decision): margin — default strip at 30 dp (x 79), flush at 16 dp (x 42) inside the zone (ends 78): an in-zone drag scrolled, no back gesture  <!-- status: CAPTURED -->
    - [ ] P2.vs.7 (optional, greenlit) `drive-homing.sh` landing on the Mac  <!-- status: UNVERIFIED: undrivable — needs the operator's Mac greenlight; covered at verify-human instead -->
    - [ ] (optional, needs the operator's greenlight, ~1 min) `MAC_GREENLIGHT=1 probes/m4wp3/drive-homing.sh`: the real app (link up) scrolls once, the Mac cursor's landing point is read with Quartz `NSEvent.mouseLocation` (read-only), and the driver asserts it lies in the left half and between 15 % and 85 % height. Without the greenlight, it moves to verify-human  <!-- status: NOT-STARTED -->
  - [x] verify-human  <!-- status: done 2026-12-16 (F13 after the F12 strip back-loop) -->
    - [x] P2.verify-human.1 Happy path on the real Mac (`../claudesk-scratch`, debug app linked): a typed draft, swipe up → it sends and the Docs tab shows (P2.5); a short swipe and a resting thumb send nothing; the drag fill + tick readable with eyes on the Mac; threshold by feel (60 / 100 / 140 dp via `sendSwipeDp`, agent relaunches on request). (kind a + d: feel, the shared Mac)  <!-- status: ok (operator 2026-12-16: \"send is good\"; threshold stays 100 dp) -->
    - [x] P2.verify-human.2 Scroll strip on the real Mac: pointer anywhere, caret in the Prompt editor → the strip scrolls CC's output; where the pointer lands after the jump (P2.vs.7, the greenlit landing check not run); the jump itself OK or distracting? (kind a + d)  <!-- status: resolved: strip off until M5 (operator rejected the pointer jump); the strip-less layout approved 2026-12-16 ("ok") -->
    - [x] P2.verify-human.3 (decision) Strip speed: ~17 dp of drag per wheel notch (206 dp → 12 notches) — keep, faster, slower?  <!-- status: decided: tune later, with the strip (operator: "should feel similar to the two-finger scroll in trackpad mode") -->
    - [x] P2.verify-human.4 (decision) Strip margin: keep the 30 dp inset, or flush with the 16 dp padding (evidence: a flush strip scrolled from inside the back-gesture zone with no back navigation; exclusion is honoured for ≤ 200 dp of the ~344 dp strip)  <!-- status: decided: flush (operator: "remove the margin"); default inset 0 when the strip returns -->
    - [x] P2.verify-human.5 (decision) Right-panel scrolling (backlog SURFACE-2026-12-16-SCROLL-THE-RIGHT-PANEL-TOO): build in WP3 now, or later; and which shape  <!-- status: decided: later, with the strip (M5) -->
  - [x] verify-codify  <!-- status: done 2026-12-16 -->
    Test scope: full — suite not long (runtimes.md `./scripts/verify-auto.sh` Last 5s; this run ~5s)
    — new: `CompanionTuningTest` (2) pins the operator's verify-human decisions (send threshold 100 dp; strip off until M5; flush inset). Existing coverage kept: SendSwipeTest 7, PointerHomingTest 9, HidClaudeskActionsTest 21 (scroll session, showDocs), CompanionControllerTest 9 (Docs only after a sent prompt), DriverKeyTableTest 2. The consuming surface (Companion mode on the Pixel) is driven end to end by `drive-companion.sh all` (41/41, verify-self).
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, 656 unit tests / 0 failures; `test-drive-companion.sh` → 40 passed; `test-check-adb-input-safety.sh` → 102 passed

- [x] Phase 3: The usage record  <!-- status: done 2026-12-16 -->
  **Relevance check (before Phase 3):**
  - Requester still needs this: yes — WP6's dogfood day judges the button set by these counts (M4 deliverable "which buttons were used").
  - Requirements unchanged: yes, with two carry-overs from Phase 2: the `scroll` row is listed only while `CompanionTuning.SCROLL_STRIP` is on (it's off until M5, so a 0 there would say nothing); `send` counts one completed swipe even though it now also sends ⌘⇧K (Docs is part of the send, not its own key).
  - Solution still feasible: yes — DataStore and the sheet pattern (`PointerSpeedSheet`, banner repeated) exist.
  - No superior alternative discovered: yes — none.
  **Verdict:** proceed
  **Build choices (assumed, flag if wrong):**
  - ⋯ opens one bottom sheet ("More") whose content is the Usage view, not a drop-down menu with a single "Usage" item: one tap fewer, and a sheet is a window the driver already knows how to read (a drop-down is a second popup window). Later items (WP5) join the same sheet.
  - ⋯ works with the link down: reading the counts sends nothing.
  - The sheet lists the usage names in two columns, in screen order (shortcut row, agent tiles; typing keys, arrows, Dictate/Send), zeros dimmed so "never touched" stands out, plus a total.
  - `dictate` stays 0 until WP5 (the "comes with WP5" tap isn't counted as dictation).
  **Observable outcomes:**
  - CLI: `./scripts/verify-auto.sh` exits 0, with new unit tests:
    - `UsageCounts` (pure): increment, every name present with zeros, refused not counted;
    - the Copy text: one `name count` line per key, in screen order, zeros included.
  - CLI (state-changing, debug app, dry run only): `probes/m4wp3/drive-companion.sh usage` exits 0:
    - it reads the Usage sheet's counts (⋯ → Usage; the sheet repeats `DRY_RUN_BANNER`);
    - it taps `agent2` twice and `tokA` once;
    - it reopens the sheet and asserts +2 / +1, others unchanged.
  - CLI: after `relaunch`, the counts persist (DataStore).
  - CLI: the debug app's Copy puts the table on the clipboard; the driver confirms the sheet logs `companion usage copied lines=N` (a count, never the content).
  **Alignment questions:**
  - The Usage sheet: does it show what you'll want to read after the dogfood day?
  - Refused presses not counted (spec Assumed 1): still right now you see the counts?
  - [x] P3.1 `UsageCounts` (pure) + DataStore persistence in `CompanionSettings`, counted on every `Sent` press  <!-- status: done -->
    — `companion/UsageCounts.kt` (`UsageCounts`, `UsageNames`: screen order, `scroll` only while the strip is on); `CompanionController` gains `count` (sent presses only, a hold once, `send` / `sendShort` / `scroll`; the WP5 Dictate hint isn't counted); `CompanionSettings.usage` / `countUsage` (one `usage.<name>` int each, incremented in one DataStore transaction); `CompanionHub.attach(context)` from `MainActivity.onCreate`. Tests: UsageCountsTest 7, CompanionControllerTest +4 (13)
  - [x] P3.2 ⋯ menu → `UsageSheet` (counts, zeros included, Copy; repeats `DRY_RUN_BANNER`)  <!-- status: done -->
    — ⋯ opens the sheet directly (build choice above), always enabled; two 16-row columns, zeros dimmed, a total; each row one node "Usage <name> <count>"; Copy → clipboard + `companion usage copied lines=N`; opens fully expanded (the columns are taller than half the screen)
  - [x] P3.3 Driver: `drive-companion.sh usage`  <!-- status: done -->
    — 32 rows; agent2 ×2 + tokA ×1 → +2/+1, the rest unchanged (`usage_counts.py diff`); Copy's log line; persistence read from the DataStore file via `run-as` (no force-stop, per the guard rules) and decoded (`usage_counts.py store`); in `all`. Self-test 52 (+12)
  - [x] verify-auto  <!-- status: done 2026-12-16 -->
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0 (`verify-auto: OK`: ktlint, lint, 667 unit tests / 0 failures incl. UsageCountsTest 7, CompanionControllerTest 13; merged-manifest guard 8 permissions; input-safety pins OK)
    — evidence: `bash probes/m4wp3/test-drive-companion.sh` → exit 0, 52 passed (usage_counts.py sheet/store/diff, incl. a multi-byte varint and a truncated file)
    — evidence: `bash -n probes/m4wp3/drive-companion.sh` → ok; `python3 -I -m py_compile probes/m4wp3/usage_counts.py` → ok
    — re-run after F9b (2026-12-16): `zsh -lc './scripts/verify-auto.sh'` → exit 0 (`verify-auto: OK`); `bash probes/m4wp3/test-drive-companion.sh` → 55 passed (+3 clipped-control cases); `python3 -I -m py_compile probes/m4wp3/companion_nodes.py` → ok
  - [x] verify-self  <!-- status: done 2026-12-16 (full re-run after F9b: 4/4 PASS, 2 CAPTURED) -->
    — full re-run (fresh subagent, 2026-12-16, after F9b; installed build current, no app/ change since f2c826d):
      — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, 667 tests / 0 failures (UsageCountsTest 7, CompanionControllerTest 13)
      — evidence: `bash probes/m4wp3/drive-companion.sh all com.claudesk.companion.debug tmp/m4wp3-p3v2/all` → exit 0 in 316 s, "drive-companion all: 0 failure(s)": Usage sheet 32 rows; agent2 7→9, tokA 5→6, the other 30 unchanged; Copy "companion usage copied lines=32"; DataStore file = the sheet's 31 non-zero counts (counts carried over from earlier runs and relaunches); Phase 1/2 regression (29 keys incl. ⌘Z, swipe, scroll skipped, mode, disabled) all ok
      — evidence: `test-drive-companion.sh` → 55 passed; `check-ui-safe-area.sh … "Companion"` → exit 0, 63 nodes; crash buffer since 14:00:35.951 → 0 lines; no Companion log line is a `name count` row (21 post-run buffer lines + 68 driver-captured lines; the buffer wrapped, the captures cover the earlier steps)
      — align evidence: tmp/m4wp3-p3/usage-sheet.png (same build); CompanionControllerTest's four counting tests
    — first run (before F9b):
    — run: fresh subagent, 2026-12-16; outputs tmp/m4wp3-p3/; phone unlocked throughout, nothing reached the Mac
    - [x] P3.vs.1 gate + UsageCountsTest 7 / CompanionControllerTest 13  <!-- status: PASS -->
      — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK", 667 tests / 0 failures
    - [x] P3.vs.2 `drive-companion.sh usage`  <!-- status: fixed in F9b, re-verified 2026-12-16 -->
      — fix: `companion_nodes.py` also takes an unlabelled parent clipped up to 40 px a side if it still covers ≥ 75 % of its label (self-test +3: clipped 10 px enabled / disabled pass, under 75 % falls back); the failing run's two real dumps (tmp/m4wp3-p3/usage/ui.xml enabled, tmp/m4wp3-p3/all/ui.xml disabled) now pass
      — re-verify: inside `drive-companion.sh all` below: "Usage sheet: 32 rows", "agent2 +2, tokA +1, the other 30 counts unchanged", "Copy → 'companion usage copied lines=32'", "DataStore file on disk holds the sheet's 31 non-zero counts"
      — evidence: `bash probes/m4wp3/drive-companion.sh usage com.claudesk.companion.debug tmp/m4wp3-p3/usage` → exit 1, "FAIL - keys not on screen" (companion_nodes.py: "cmdZ: 'Shortcut ⌘Z' is not clickable")
      — cause: ⋯ became clickable in Phase 3, and its widened 48 dp touch area ([939..1065] around a visible [965..1038]) clips ⌘Z's control node to [834..939] while ⌘Z's label is [844..949]. `companion_nodes.py`'s containment rule then falls back to the label node (never clickable; always enabled). A tap there still goes to ⌘Z (Compose prefers the node whose real bounds hold the touch over a neighbour's widened area), so the app is right and the parser is wrong
      — app behaviour confirmed by a scratch copy of the same steps minus that check (tmp/m4wp3-p3/usage-manual.log → exit 0): 32 rows; agent2 +2, tokA +1, the other 30 unchanged after a relaunch; Copy line; DataStore file = sheet
    - [x] P3.vs.3 counts persist (DataStore)  <!-- status: PASS -->
      — evidence: tmp/m4wp3-p3/usage-manual/usage-store.txt "agent2 2 / tokA 1" = the sheet's non-zero counts after a clear-task relaunch; later screenshot agent2 3 / tokA 2 after more relaunches
    - [x] P3.vs.4 Copy logs `companion usage copied lines=32`, never the content  <!-- status: PASS -->
      — evidence: usage-copy.log "I Companion: companion usage copied lines=32"; 0 logcat lines matching a `name count` row across 84 Companion lines
    - [x] P3.vs.5 regression `drive-companion.sh all`  <!-- status: fixed in F9b, re-verified 2026-12-16 -->
      — re-verify: `bash probes/m4wp3/drive-companion.sh all com.claudesk.companion.debug tmp/m4wp3-p3r/all` → exit 0 in 317 s, 46 ok, "drive-companion all: 0 failure(s)" (29 keys enabled ≥ 48 dp incl. ⌘Z; 29/29 presses; swipe 4/4; scroll skipped; usage 4/4; mode 2/2; no link → all 29 disabled); log tmp/m4wp3-p3r-all.log
      — evidence: exit 1 in 285 s, "drive-companion all: 3 failure(s)" (tmp/m4wp3-p3/all.log); disabled dump: ⌘Z label [844,331][949,457], control [844,331][939,457] enabled=false
    - [x] P3.vs.6 safe area 63 nodes OK; crash buffer empty  <!-- status: PASS -->
      — evidence: `check-ui-safe-area.sh … "Companion"` → exit 0; `adb logcat -d -b crash -T <mark>` → 0 lines
    - [x] align: the Usage sheet — tmp/m4wp3-p3/usage-sheet.png (banner, "Usage", "35 presses", two columns esc…agent9 / tok1…sendShort, all 32 rows visible, dictate 0 dimmed, footer + Copy)  <!-- status: CAPTURED -->
    - [x] align: refused presses not counted — CompanionControllerTest "the usage record counts a press that went out, never a refused or unsent one" (+ held arrow once, scroll refused, send refused)  <!-- status: CAPTURED -->
  - [x] verify-human  <!-- status: done 2026-12-16 (F13; operator: "all good") -->
    - [x] P3.verify-human.1 Happy path in the hand (debug app on the phone, dry run, Companion mode): press a few keys, ⋯ → the Usage sheet, see them counted; Copy and paste it somewhere on the phone. Is this the sheet you'll want after the dogfood day? (kind a; evidence tmp/m4wp3-p3/usage-sheet.png)  <!-- status: ok (operator 2026-12-16: "all good") -->
    - [x] P3.verify-human.2 Counting rules, now visible: refused presses not counted (spec Assumed 1); a held arrow counts once; a send counts once as `send` though it also shows Docs; `sendShort` counted; the "comes with WP5" Dictate tap not counted. Still right? (kind b)  <!-- status: ok (operator 2026-12-16: "all good") -->
    - [x] P3.verify-human.3 ⋯ opens the Usage sheet directly, not a drop-down with one "Usage" item (build choice). OK? (kind b)  <!-- status: ok (operator 2026-12-16: "all good") -->
  - [x] verify-codify  <!-- status: done 2026-12-16 -->
    Test scope: full — last phase
    — new: `DriverUsageContractTest` (3) pins the app↔driver contract: the driver finds ⋯ by "More" and Copy by "Copy usage"; every sheet row (`usageRow`) matches `usage_counts.py`'s ROW pattern and parses back to its name and count; the driver's expected row count is `UsageNames.all().size` (32). Existing coverage kept: UsageCountsTest 7, CompanionControllerTest 13 (counting rules the operator approved); the consuming surface (⋯ → the Usage sheet on the Pixel, counts, persistence, Copy) is driven end to end by `drive-companion.sh usage` / `all` (verify-self, 0 failures).
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, 670 unit tests / 0 failures (DriverUsageContractTest 3/3); `bash probes/test-check-probes.sh` → exit 0, 81 passed (220 s); `test-drive-companion.sh` → 55 passed; `test-check-adb-input-safety.sh` → 102 passed

## Code-Quality Review

Reviewed 2026-12-16 by the code-quality-reviewer subagent, window `3a7ed81^..6e88ee2` (ship commit). 1 CRITICAL → F40 (refactor, drive_mode=autopilot).

### Strengths
- The `ClaudeskActions` seam is kept cleanly. `CompanionMode` → `CompanionController` → `ClaudeskActions`, and `Press` keeps `hid.SendOutcome` out of the interface, so M5 can put a network link behind it without a UI change.
- Gesture decisions are pure, and cancellation sends nothing. `SendSwipe` decides only on release; `DictateSendKey`, `ScrollStrip` and `keyInput` reset their visual state in a `finally`, and `HidScroll.close()` runs from one.
- Driver↔app contracts are pinned by tests: `DriverKeyTableTest` (keys.tsv ↔ `CompanionKey`, order and HID kind) and `DriverUsageContractTest` (sheet labels ↔ driver).
- The logging rules hold: names and counts only; the debug extras live in `src/debug`, with a no-op twin in `src/release`.
- `lib-adb-guard.sh` got real, self-tested hardening: heads-up pop-ups paused and restored, a covered tap point refused, `relaunch` needs MainActivity focus to hold.

### Issues
**CRITICAL**
- [FIXED in refactor] [probes/m4wp3/drive-companion.sh:168] `since "$m" | grep -qF "companion sendSwipeDp=60" && ok … || no …` pipes into `grep -q` under `set -uo pipefail`, which CLAUDE.md bans (the SIGPIPE race seen 2026-12-11). A positive check, so the risk is a false FAIL; one-line fix (`>/dev/null`). CRITICAL because it breaks a convention that exists to defend against a known failure, and no pin caught it.

**MAJOR**
- [FIXED in refactor: `Dictate` + `Scroll strip` added to HID_LABELS] [scripts/check-adb-input-safety.sh:41-44 / CompanionMode.kt:279,203] The rule-6 HID label list lacks `"Dictate"` (the Dictate/Send key: a swipe sends ⌘↵ then ⌘⇧K) and `"Scroll strip"`. A future driver that names only "Dictate" and uses a raw `input swipe` would pass the pin.
- [FIXED in refactor: the test reads HID_LABELS from the script, and checks Dictate / Scroll strip too] [CompanionControllerTest.kt:105] The "every description starts with a word the input-safety pin knows" test hard-codes its own copy of the prefixes instead of reading `HID_LABELS` from `check-adb-input-safety.sh`. Deleting a prefix from the shell list would leave the test green and the pin gone.
- [FIXED in refactor: added; runner 82 passed] [probes/test-check-probes.sh:~217] `probes/m4wp3/test-drive-companion.sh` (55 checks) isn't in the aggregate "all guard self-tests" runner, though its sibling `m4wp1/test-drive-focus.sh` is.

**MINOR**
- [BACKLOGGED: backlog-quality-findings.md] [scripts/lib-adb-guard.sh:54-80] `_popups_hold` chains its restore by `eval`-ing `trap -p EXIT` and re-chains only on the next `guard`. A driver that sets its own EXIT trap after its last `guard` would drop the restore (latent: every current driver sets its trap first), leaving heads-up notifications off on the phone.
- [BACKLOGGED: backlog-quality-findings.md] [hid/HidHub.kt:379] `SendOutcome.sent` is used only by `HidHubTest`. A second definition of "sent" that can drift from `Press.sent`.
- [BACKLOGGED: backlog-quality-findings.md] [companion/CompanionKeys.kt:58] `workspace` is derived from `ordinal <= Agent9.ordinal`, so reordering the enum would silently change which chord each key sends. An explicit field would be order-independent.
- [FIXED in refactor: comment added] [ui/Mode.kt:15] The companion object was renamed `Lookup` (to avoid a clash with the `Companion` enum entry) without a comment saying why.
- [BACKLOGGED: backlog-quality-findings.md] [companion/SendSwipe.kt:65] `CompanionTuning` (mode-wide tuning incl. `SCROLL_STRIP`) lives in the swipe file, so it is hard to find.

### Assessment
The implementation is well-built and moves the codebase forward. The seam, the pure state machines (`SendSwipe`, `PointerHoming`, `UsageCounts`) and the controller are small, unit-tested, and documented with the why behind each operator decision; the scroll strip is a disciplined deferral behind one constant tied to a backlog item. The weak spots are all in the tooling around the app: one banned `| grep -q` in the new driver, the input-safety label list missing the control that sends ⌘↵, the test meant to pin that list duplicating it, and the new self-test missing from the aggregate runner. Each fix is small; none needs a redesign.

### If you disagree
Operator: mark any finding `[DISMISSED]` in this section before `feature-finalize` archives the WIP.

## Current Node
- **Path:** Feature > done (finalized 2026-12-16)
- **Active scope:** refactor done 2026-12-16: the CRITICAL, 3 MAJORs and 1 MINOR fixed (gate OK, CompanionControllerTest 13, input-safety 102, guard runner 82); 4 MINORs backlogged (`## Code-quality findings — m4-wp3-companion-keys`). Finalize next. Shipped 2026-12-16 (local main; no remote). Full suite reused from the Phase 3 codify run (`Test scope: full — last phase`, 670/0 + guard self-tests 81); gate re-run → `verify-auto: OK`; `assembleRelease` → signed by the pinned key (`check-release-signing.sh` OK). Review-quality next
- **Blocked:** none
- **Unvisited:** none
- **Open discoveries:** SURFACE-2026-12-16-ADB-GUARD-MISSES-HEADS-UP-NOTIFICATIONS (fixed; closes at finalize), SURFACE-2026-12-16-KEYREPEAT-QUICK-TAP-CAN-DROP-THE-PRESS (M2, open), SURFACE-2026-12-16-SCROLL-STRIP-DEFERRED-TO-M5 + SURFACE-2026-12-16-SCROLL-THE-RIGHT-PANEL-TOO (→ M5)

## Discoveries
- [SURFACED-2026-12-16] feature-spec — arch.md exceeds size guard (478 lines); read headings plus the System Design and "Milestone 4 design detail" sections in full instead of the first 100 lines, since WP3's design lives there. Consider summarizing.
- [SURFACED-2026-12-16] Phase 1 re-verify (F9b) — **a guarded dry_tap landed on another app's heads-up notification.** During `drive-companion.sh dry`, the ⌘Z tap (top row, y≈488 px) opened a chat app: the next UI dump showed that app in front. Nothing was typed (a single tap). `guard` checks `mCurrentFocus`, and a heads-up notification draws over the top of the screen without taking focus, so the guard passed. No phone taps until the guard covers overlays. Backlog SURFACE-2026-12-16-ADB-GUARD-MISSES-HEADS-UP-NOTIFICATIONS.
- [SURFACED-2026-12-16] Phase 1 re-verify (F9b) — a quick ↑ tap sent nothing: `KeyRepeat.during`'s first send is async and a fast lift cancels it. Companion arrows now send on touch-down; M2's ModifierRow has the same shape: backlog SURFACE-2026-12-16-KEYREPEAT-QUICK-TAP-CAN-DROP-THE-PRESS.
- [SURFACED-2026-12-16] Phase 2 — operator: the right panel (Docs) needs scrolling too. Backlog SURFACE-2026-12-16-SCROLL-THE-RIGHT-PANEL-TOO; decide WP3-or-later at Phase 2 verify-human.

## Retrospect
- **What changed in our understanding:**
  - Compose 1.13's `uiautomator dump` puts a key's label on a child node and its click/enabled state on the parent. A neighbour's widened 48 dp touch area can clip that parent's reported bounds, so driver parsers must match control to label by overlap, not containment (Phase 1 and Phase 3 both back-looped on this).
  - `adb` guards keyed on window focus miss overlays: a heads-up notification took a guarded tap. The guard now pauses pop-ups and refuses a covered tap point.
  - `KeyRepeat.during`'s async first send loses quick taps (backlog for M2's row).
- **Assumptions that held:** the `ClaudeskActions` seam with a `Press` result; pure state machines (`SendSwipe`, `PointerHoming`, `UsageCounts`) carrying the logic; the dry run as the only path for device checks (no Mac focus needed all WP); DataStore for the counts.
- **Assumptions that were wrong:**
  - The scroll strip's pointer homing: built and tested to spec, but the pointer jump before each scroll was rejected in the hand. It is off until M5, where Claudesk can scroll its own panel.
  - A layout drawn up front was not final: the operator folded Send into Dictate (swipe), dropped the Prompt key, and added send-then-Docs while dogfooding.
- **Approach delta:**
  - Phase 2 gained P2.5 (⌘⇧K after a send) from a mid-phase change request, and the strip was switched off at verify-human (F12).
  - Phase 3's ⋯ opens the Usage sheet directly rather than a one-item menu.
  - Review-quality's CRITICAL was another `| grep -q` under pipefail (backlog SURFACE-2026-12-13-PIPE-INTO-GREP-Q-NEEDS-A-PIN still wants a mechanical pin).
  - The refactor after F40 had no modeled edge back to finalize; finalize ran anyway, as review-quality's text asks.

## Closure
> **Feature complete:** M4 WP3 Companion mode has shipped. The phone now has a Companion mode that drives Claudesk with one-tap keys (agent tiles, answer tokens, arrows, Esc, macOS shortcuts), a swipe-up Send that then shows the Docs tab, and a per-key usage record with Copy under ⋯. Try it from the mode switcher; the dogfood day (WP6) is where the counts matter.

Requester = operator — closure notice for self-record.
