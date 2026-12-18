---
drive_mode: autopilot
---

# Feature: M4 WP8, a New workspace key (⌘⇧N)

**Workflow:** feature
**State:** finalize (complete)
**Completed:** 2026-12-17
**Ship:** full suite reused from the last-phase codify run (Test scope: full — last phase, 787 tests, 0 failed; gate incl. ktlint, lint, manifest guard, input-safety pins); no cleanup needed (no TODOs, no scratch files in the tree); local repo, no remote: the ship commit is the release
**Created:** 2026-12-17

## Problem Statement
After the first release run (2026-12-17) the operator asked for a Companion key that starts a new Claudesk workspace, so a new session doesn't need the Mac's keyboard. Claudesk opens its project picker on ⌘⇧N (`../claudesk/src/components/workspace/newWorkspaceChord.ts`: ⌘ + Shift + "n", registered app-wide while a workspace is open; a no-op while the picker is already up). Choosing the project still happens on the Mac: arrow-key picking is an M5 request (backlog SURFACE-2026-12-17-M5-BUTTON-SET-FINDINGS). The key goes through `ClaudeskActions` like every other key, counts in the usage record, and moves the Mac's focus (the picker takes it), so it is disabled while dictating. WBS → WP8 (tasks 8.1–8.2). No 3rd-party dependency; no Claudesk change.

**Placement (agent's default, disclosed; `[PRIOR: group-keys-by-effect]` agrees):** the blank 10th slot of the agent-tile grid (5 + 4 + blank), as a tile with a "+" on it. It's a function key about workspaces, so it sits with the workspace keys, away from the typing keys, and it fills a gap rather than crowding the shortcut row (already 8 keys, ⌘Space needing extra width). It inherits the tiles' "off while dictating". The operator confirms it at verify-human (Alignment question below).

## Work Tree

- [x] Phase 1: New workspace key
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
  - [x] P1.1 `ClaudeskActions.newWorkspace(): Press` + `HidClaudeskActions.NEW_WORKSPACE` (⌘⇧N); unit test of the sequence  <!-- status: done 2026-12-17 -->
  - [x] P1.2 `CompanionKey.NewWorkspace("newWorkspace", "+", "Workspace new")` after `Agent9`; `workspace` stays 0 for it (the ordinal getter already gives 0 after `Agent9`; a test pins it); add it to `FOCUS_MOVING`; `act()` branch; `UsageNames.top()` lists it after the agents; controller tests (log, count, refused while dictating)  <!-- status: done 2026-12-17 -->
  - [x] P1.3 `CompanionMode`: the agent grid's 10th slot renders the New key as a tile with a "+" (same size, same disabled-while-dictating and link gating as the tiles, never outlined as "last sent"); KDoc layout line updated  <!-- status: done 2026-12-17 -->
  - [x] P1.4 Drivers: `probes/m4wp3/keys.tsv` row; `drive-companion.sh` 29 → 30 (header, messages) and `test-drive-companion.sh`; `drive-dictation.sh` `gate_tsv` gains the key  <!-- status: done 2026-12-17 -->
  - [x] P1.5 Docs: arch → `ClaudeskActions` table gets `newWorkspace()` = ⌘⇧N and the Companion layout line; CLAUDE.md WP3 line "29 keys" → 30 and the WP8 bullet  <!-- status: done 2026-12-17 -->
  - [x] verify-auto  <!-- status: done 2026-12-17 -->
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK" (ktlint, lint, 785 unit tests 0 failed, assembleDebug, manifest guard 8 permissions, input-safety pins 10 scripts). First two runs failed and were fixed in build scope: a ktlint line length in `CompanionControllerTest` (ktlintFormat), then `UsageCountsTest` screen order and `DriverUsageContractTest` (the driver's Usage row count 32 → 33).
    — evidence: `bash probes/m4wp3/test-drive-companion.sh` → exit 0, "55 passed, 0 failed" (centre count now read from keys.tsv)
    — evidence: `bash probes/test-check-probes.sh` → exit 0, "84 passed, 0 failed"; `bash -n probes/m4wp5/drive-dictation.sh` → exit 0
  - [x] verify-self  <!-- status: done 2026-12-17 (runner subagent; Pixel, debug app, dry run only) -->
    - [x] outcome 1 (gate) and 7 (probe self-tests) — evidence: verified at verify-auto (above)
    - [x] outcome 2 — evidence: `drive-companion.sh dry` → exit 0, "30 Companion keys: clickable, enabled in the dry run, >= 48 dp (126 px)", "Workspace new → companion key=newWorkspace + one chord"; press log `HID dry-run: 1 items (keys=0 chords=1 …)` then `companion key=newWorkspace`
    - [x] outcome 3 — evidence: `drive-companion.sh disabled` → exit 0, "no link: all 30 Companion keys disabled"
    - [x] outcome 4 — evidence: `drive-dictation.sh dry` → run 2 exit 0, "focus-moving keys disabled while listening (Workspace 1, Workspace new, Shortcut ⌘Tab)", "enabled again once idle", "0 failure(s)". Run 1 exited 1 on an unrelated check (its streamed `all.log` missed the `dictation: start` line; the live check saw it): driver flake, added to SURFACE-2026-12-12-DRIVERS-READ-UNFLUSHED-LOGCAT-FILE
    - [x] outcome 5 — evidence: `drive-companion.sh usage` → exit 0, "Usage sheet: 33 rows", sheet row "Usage newWorkspace 1", Copy "lines=33"
    - [x] outcome 6 — evidence: `check-ui-safe-area.sh com.claudesk.companion.debug "Workspace 1"` → exit 0, "checked 65 node(s) … OK"
    - [x] align: placement — evidence: screenshot `/private/tmp/claude-501/s/509692376075/scratchpad/wp8-self/companion-grid-top.png`: "+" tile is the 10th cell (row 2, far right, under tile 5), same size/outline/title bar as the tiles, "+" centred and legible (dim in the capture: link off)
    - [x] align: Mac picker opens — evidence: operator at verify-human (P1.verify-human.1)
    - [x] cosmetic: tile title-bar hairline pokes past the rounded corners (all tiles, since WP3; not WP8) — accepted to backlog by the operator: SURFACE-2026-12-17-QUALITY-TILE-TITLEBAR-CORNERS
  - [x] verify-human  <!-- status: done 2026-12-17 (F13) -->
    - [x] P1.verify-human.1 (kind d) On the Mac: with the debug app connected and Claudesk in front (a workspace open), "+" opens Claudesk's project picker  <!-- status: done 2026-12-17: operator "picker opened" -->
    - [x] P1.verify-human.2 (kind c, decision) Placement: "+" tile in the grid's 10th slot; "+" vs "New"  <!-- status: done 2026-12-17: operator "keep +" -->
    - [x] P1.verify-human.3 (kind c) Cosmetic: tile title-bar corners (pre-existing): backlog vs fix now; recommended backlog  <!-- status: done 2026-12-17: operator "backlog" (SURFACE-2026-12-17-QUALITY-TILE-TITLEBAR-CORNERS stays) -->
  - [x] verify-codify  <!-- status: done 2026-12-17 -->
    Test scope: full — last phase
    — added: `CompanionKey.TILES` (agents + NewWorkspace) and `outlinedAsLastSent()` pulled out of `CompanionMode` so the grid rules are pure; tests "the tile grid is the nine agent keys then New workspace, two full rows of five" and "only the agent tile sent last is outlined, never New workspace". Already covered (not duplicated): ⌘⇧N sequence, log/count, refused + disabled while dictating, usage order and row count, driver key table. The Mac-side picker is outside the unit suite (operator-verified).
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK", 787 unit tests, 0 failed

## Code-Quality Review — m4-wp8-new-workspace-key

(Ship 5e5513a, base 500118f; reviewer subagent, 2026-12-17. 0 CRITICAL, 0 MAJOR, 3 MINOR: auto-backlogged per drive_mode=autopilot.)

### Strengths
- The key goes only through the `ClaudeskActions` seam (`newWorkspace()`, `NEW_WORKSPACE` built like `FOCUS_PROMPT`, one exhaustive `act()` branch); the M5 link swap stays clean.
- Grid order and the last-sent outline moved from the composable into pure, tested `CompanionKey.TILES` / `outlinedAsLastSent()`.
- The drivers read the key count from `keys.tsv` (no pipe), tied to `CompanionKey.entries` by `DriverKeyTableTest`.
- "Workspace new" falls under the existing `Workspace ` HID-label pin, so any driver tap on it is banner-gated.
- Docs moved with the code; the driver flake was folded into the existing SURFACE.

### Issues
**CRITICAL**
- (none)

**MAJOR**
- (none)

**MINOR**
- [CompanionMode.kt:123] the tile grid is disabled as a block while dictating, not per key through `controller.enabled` → SURFACE-2026-12-17-QUALITY-TILE-GRID-ENABLED-NOT-PER-KEY
- [UsageCounts.kt:32] `top()` restates `TILES` → SURFACE-2026-12-17-QUALITY-USAGE-TOP-RESTATES-TILES
- [CompanionKeys.kt:61] `workspace` relies on enum order next to a non-agent entry → SURFACE-2026-12-17-QUALITY-WORKSPACE-BY-ORDINAL

### Assessment
A small, well-contained addition that leaves the code better than it found it: it follows every existing seam, pins the new behaviour, and moves two pieces of implicit layout knowledge into pure tested code. The only debt is two restated rules (`FOCUS_MOVING` in the grid's enabled flag, `TILES` in `UsageNames.top()`) and the ordinal `workspace`; none is a correctness problem today.

### If you disagree
Edit this section and mark a finding `[DISMISSED]` before `feature-finalize` archives the WIP.

## Current Node
- **Path:** Feature > done (archived 2026-12-17)
- **Active scope:** none
- **Blocked:** none
- **Unvisited:** none (next: WBS WP9, then WP6)
- **Open discoveries:** none (logged to backlog)

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->
[SURFACED-2026-12-17] Phase 1 verify-self — tile title-bar hairline pokes past the rounded corners (pre-existing, WP3): SURFACE-2026-12-17-QUALITY-TILE-TITLEBAR-CORNERS
[SURFACED-2026-12-17] Phase 1 verify-self — drive-dictation.sh's logcheck read a streamed all.log that missed its first line once: added to SURFACE-2026-12-12-DRIVERS-READ-UNFLUSHED-LOGCAT-FILE

## Retrospect
- **What changed in our understanding:** Claudesk has no shortcut for its header's clear and restore buttons; they type `/clear` and `/session-restore` into the session. The operator wants both, plus a filmstrip divider after tile 5, but in M5's Claudesk request rather than as M4 HID typing (focus-dependent). All three are in roadmap/arch M5.
- **Assumptions that held:** ⌘⇧N over HID opens Claudesk's project picker (operator, first try); the agent grid's empty 10th slot takes a key with no layout change; the existing dictation focus gate covers a new focus-moving key by joining `FOCUS_MOVING`.
- **Assumptions that were wrong:** none about the feature. The gate caught two hard-coded counts the plan missed (`UsageCountsTest`'s screen order and the driver's Usage row count, 32 → 33); the driver key count is now read from `keys.tsv`.
- **Approach delta:** as planned, plus a codify step that moved the grid order and the last-sent outline into pure `CompanionKey.TILES` / `outlinedAsLastSent()` for unit tests. The review's 3 MINORs (the grid's block-level enabled flag, `UsageNames.top()` restating `TILES`, ordinal `workspace`) are backlogged for WP9, which touches the same keys.

**Closure:** Requester = operator — closure notice for self-record.
> **Feature complete:** M4 WP8, the New workspace key, has shipped. Companion's "+" tile (the agent grid's 10th slot) sends ⌘⇧N, opening Claudesk's project picker; it's off while dictating and counted as `newWorkspace`. Verified on the Mac by the operator at verify-human ("picker opened"); it reaches the release app with WP6's next release build.

