---
drive_mode: autopilot
---

# Feature: M4 WP8, a New workspace key (⌘⇧N)

**Workflow:** feature
**State:** plan (complete)
**Created:** 2026-12-17

## Problem Statement
After the first release run (2026-12-17) the operator asked for a Companion key that starts a new Claudesk workspace, so a new session doesn't need the Mac's keyboard. Claudesk opens its project picker on ⌘⇧N (`../claudesk/src/components/workspace/newWorkspaceChord.ts`: ⌘ + Shift + "n", registered app-wide while a workspace is open; a no-op while the picker is already up). Choosing the project still happens on the Mac: arrow-key picking is an M5 request (backlog SURFACE-2026-12-17-M5-BUTTON-SET-FINDINGS). The key goes through `ClaudeskActions` like every other key, counts in the usage record, and moves the Mac's focus (the picker takes it), so it is disabled while dictating. WBS → WP8 (tasks 8.1–8.2). No 3rd-party dependency; no Claudesk change.

**Placement (agent's default, disclosed; `[PRIOR: group-keys-by-effect]` agrees):** the blank 10th slot of the agent-tile grid (5 + 4 + blank), as a tile with a "+" on it. It's a function key about workspaces, so it sits with the workspace keys, away from the typing keys, and it fills a gap rather than crowding the shortcut row (already 8 keys, ⌘Space needing extra width). It inherits the tiles' "off while dictating". The operator confirms it at verify-human (Alignment question below).

## Work Tree

- [ ] Phase 1: New workspace key  <!-- status: NOT-STARTED -->
  **Observable outcomes:**
  - CLI: `./scripts/verify-auto.sh` exits 0. Its unit tests include: `HidClaudeskActions.newWorkspace()` sends exactly one `HidItem.Chord(MOD_GUI or MOD_SHIFT, Usage.letter('n'))`; `CompanionController.press(NewWorkspace)` logs `companion key=newWorkspace` and counts `newWorkspace`; it is refused while dictation is active (`companion key=newWorkspace refused`, nothing sent) and `enabled(NewWorkspace, active = true)` is false; `UsageNames.all()` lists `newWorkspace` right after `agent9`; `DriverKeyTableTest` passes with `probes/m4wp3/keys.tsv` holding a `newWorkspace	Workspace new	chord` row.
  - CLI (state-changing, debug app on the Pixel, dry run only): `probes/m4wp3/drive-companion.sh dry com.claudesk.companion.debug <out>` passes with **30** keys: "Workspace new" is on screen, clickable, enabled, ≥ 48 dp, and a `dry_tap` on it logs `companion key=newWorkspace` and exactly one dry-run chord line.
  - CLI (debug app, no link): `drive-companion.sh disabled …` reports all 30 keys disabled.
  - CLI (debug app, dry run, file audio): `probes/m4wp5/drive-dictation.sh dry …` reports "Workspace new" disabled while listening and enabled again once idle (added to its `gate_tsv`).
  - CLI (debug app, dry run, `usage`): the Usage sheet has a `Usage newWorkspace <n>` row; `drive-companion.sh usage …` passes with the extra row unchanged.
  - CLI: `./scripts/check-ui-safe-area.sh com.claudesk.companion.debug "Workspace 1"` exits 0 with Companion in front.
  - CLI: `bash probes/test-check-probes.sh` exits 0 (the driver self-tests: `test-drive-companion.sh`'s count of 29 becomes 30).
  **Alignment questions:**
  - (decision) Placement: the "+" tile in the agent grid's empty 10th slot (screenshot from verify-self). Is that where you want it, and is "+" clear enough, or should it read "New"?
  - On the Mac (operator, release or debug build with the link up, Claudesk with a workspace open): press the new key. Does Claudesk's project picker open, as with ⌘⇧N on the keyboard?
  - [ ] P1.1 `ClaudeskActions.newWorkspace(): Press` + `HidClaudeskActions.NEW_WORKSPACE` (⌘⇧N); unit test of the sequence  <!-- status: NOT-STARTED -->
  - [ ] P1.2 `CompanionKey.NewWorkspace("newWorkspace", "+", "Workspace new")` after `Agent9`; `workspace` stays 0 for it (the ordinal getter already gives 0 after `Agent9`; a test pins it); add it to `FOCUS_MOVING`; `act()` branch; `UsageNames.top()` lists it after the agents; controller tests (log, count, refused while dictating)  <!-- status: NOT-STARTED -->
  - [ ] P1.3 `CompanionMode`: the agent grid's 10th slot renders the New key as a tile with a "+" (same size, same disabled-while-dictating and link gating as the tiles, never outlined as "last sent"); KDoc layout line updated  <!-- status: NOT-STARTED -->
  - [ ] P1.4 Drivers: `probes/m4wp3/keys.tsv` row; `drive-companion.sh` 29 → 30 (header, messages) and `test-drive-companion.sh`; `drive-dictation.sh` `gate_tsv` gains the key  <!-- status: NOT-STARTED -->
  - [ ] P1.5 Docs: arch → `ClaudeskActions` table gets `newWorkspace()` = ⌘⇧N and the Companion layout line; CLAUDE.md WP3 line "29 keys" → 30 and the WP8 bullet  <!-- status: NOT-STARTED -->
  - [ ] verify-auto  <!-- status: NOT-STARTED -->
  - [ ] verify-self  <!-- status: NOT-STARTED -->
  - [ ] verify-human  <!-- status: NOT-STARTED -->
  - [ ] verify-codify  <!-- status: NOT-STARTED -->

## Current Node
- **Path:** Feature > Phase 1 > P1.1
- **Active scope:** P1.1
- **Blocked:** none
- **Unvisited:** none beyond Phase 1 (then ship → review-quality → finalize; then WBS WP9, then WP6)
- **Open discoveries:** none

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->
