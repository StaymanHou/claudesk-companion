---
drive_mode: autopilot
---

# Feature: M5 WP7 — Link-only keys: Clear, Restore, scroll both panels, project picker; the button set

**Workflow:** feature
**State:** Completed 2026-12-23
**Created:** 2026-12-23
**WBS:** `workflow-system/product/wbs.md` → WP7 (7.1–7.5)

## Problem Statement

Companion's keys now reach Claudesk over the link (WP6), but it still can't do the things only the link makes possible: run Clear or Restore, scroll either panel, or pick a project once New workspace has opened the picker (today the arrows go to the terminal behind it). The operator also asked for keys for the short replies they use most, chosen from measured use. Those additions need a layout decision, because the screen is already full.

First comes a cleanup phase: WP6's 2 MAJOR + 10 MINOR review findings, and the older link drivers that lose the operator's real pairing. The phrase count and the layout mockup run in the same phase, so the operator's one pause there settles the layout before any new key is built.

**Boundaries and decisions taken at plan time (disclosed):**
- **Dictate/Send stays on HID until WP8**, as in WP6.
- **Phrase keys go as `keys`, not `deliver_text`.** *Changes WBS 7.1a's assumption* that a phrase over 8 characters needs `deliver_text`: one `keys` call takes up to 64 entries, so a longer phrase is split into tokens of ≤ 8 characters. It lands where the other token keys land (terminal after a tile press, Prompt after dictation). It needs no Bluetooth, and **⏎ or Send is always a separate press**.
- **While the picker is open** (`focus.panel = picker`): ↑/↓/⏎/Esc send `picker {up|down|enter|cancel}`, even with no workspace in focus. Tokens, phrases, ←/→, Clear and Restore are disabled, since they would act on a workspace hidden behind the picker. *Changes WP6*, where a token pressed over the picker still went to that workspace.
- **Clear and Restore are off while dictating**, like the other focus-moving keys.
- **Scroll direction follows touch:** finger up = later content = positive `lines` (Claudesk: negative = up).
- **The HID scroll path is deleted** (`HidScroll`, `PointerHoming`, `SCROLL_STRIP`, `stripInsetDp`): the operator rejected the pointer jump, and nothing else uses it. Git keeps it.
- **3rd-party probe:** not needed. Claudesk is the operator's own app; the protocol is in its `companion-link.md` §E/§F, mirrored by the WP3 stand-in, and released in Claudesk v0.12.0.
- **Backlog:** no high-priority item. The M4 dogfood day hasn't reported, so the layout proposal has no usage counts for the existing keys.

## Work Tree

- [x] Phase 1: WP6 review fixes, drivers that keep the real pairing, the phrase count and the layout proposal (WBS 7.1, 7.1a)
  **Observable outcomes:**
  - CLI: `zsh -lc './scripts/verify-auto.sh'` exits 0. `LinkHubTest` gains cases for: a network change while the UI is away in `AskLeg` → the UI's return tries Wi-Fi first; Use tailnet then new pins adopted → the next attempt is Wi-Fi. `LinkClaudeskActionsTest` gains: the link drops with a `keys` in flight whose callback never comes → after the link is up again a key press is sent.
  - CLI: `grep -rnE 'LegRace|both start|start together|losers' app/src` prints nothing, and `LinkEngine.kt` is shorter than its current 764 lines.
  - CLI (state-changing, phone: debug app's pins): `linkPinsSave` sent twice logs `link: debug pins save skipped reason=backup_exists` the second time, and the first backup is what `linkPinsRestore` puts back.
  - CLI (state-changing, phone): `bash probes/m5wp4/drive-link.sh request <out>` and `bash probes/m5wp5/drive-pair.sh ok <out>` pass; after each, logcat shows `link: debug pins restored paired=yes`. A mode that deletes the link key (`strip`, `unpair`, `panel`, `all`) exits 2 with an explanation, before touching the phone, unless `ALLOW_REPAIR=1` is set.
  - CLI: with a stub adb that never logs `pins restored`, `test-drive-companion-link.sh` sees the exit trap print a loud warning naming the recovery.
  - CLI: `python3 -I probes/m5wp7/count-short-replies.py` on its synthetic fixture prints the expected counts (user turns only; case and trailing punctuation folded; tool results, slash commands, system reminders and pasted blocks excluded). On the real transcripts it exits 0 and prints aggregates only: phrase, count, share of sessions. Its output goes to the gitignored `probes/m5wp7/run-*/`, and `git status` shows no phrase list.
  - Browser: the local mockup file, loaded in headless Playwright, shows 2–3 phone-sized layouts, each with Clear, Restore, the scroll strip with its ◧/◨ toggle, the phrase keys and every kept key; no console error, and no control overlapping another or overflowing the 411 dp width.
  **Alignment questions:**
  - Which layout: A, B or C (the mockup, with a recommendation), and which phrases from the measured list get a key?
  - (decision) Clear with one tap, or guarded? Claudesk's own Clear button doesn't confirm (the old conversation stays reachable through `/resume`), but the prior `confirm-destructive-actions` leans to a dialog. Proposal: a second tap on the same key ("Clear?" for 3 s).
  - (decision) May the reviewed top phrases and their counts be written into the repo?
  - [x] P1.1 MAJOR LEGRACE-DEAD-RACE-AND-STALE-DOCS: replace `LegRace` with `LegFailure` (the enum and the failure → verdict mapping, `Backoff` in its own file); the engine keeps one attempt (leg + generation), no map or thread loop; rewrite the docs, and the "legs together" wording in arch and CLAUDE.md
  - [x] P1.2 MAJOR PINS-BACKUP-NOT-IDEMPOTENT: `savePins` refuses when a backup exists (a driver treats that as saved); the exit trap waits for `pins restored` and warns if it never comes; a static pin in the self-test
  - [x] P1.3 SURFACE-2026-12-21-LINK-DRIVERS-DONT-RESTORE-PAIRING: P1.2's save/restore becomes `probes/lib-link-pins.sh`, used by `drive-companion-link.sh`, `drive-link.sh`, `drive-pair.sh`, `drive-panel.sh` and `drive-allow.sh`; the `ALLOW_REPAIR=1` gate on modes that delete the key; self-tests
  - [x] P1.4 Engine MINORs with tests: a network change leaves `AskLeg` while the UI is away; `adopt` resets the leg choice; the `keys` queue clears when the link leaves `Up`
  - [x] P1.5 Remaining MINORs: rename `SHORTCUTS` to `SHORTCUT_ROW_LAYOUT`; remove `lastAgent`/`outlinedAsLastSent`; make `CompanionController.shortcuts` required; the `focusWorkspace` doc; `drive-panel.sh`'s confirm loop; the gate source test's comment; the `--one-connection` doc bullet
  - [x] P1.6 `probes/m5wp7/count-short-replies.py` + synthetic fixture + self-test; run it on the real transcripts, local output only
  - [x] P1.7 The layout proposal: 2–3 options as a local HTML mockup (`/util-option-mockup`; not published, since it shows the operator's phrases), rendered and checked before showing it, with a recommendation
  - [x] verify-auto
    — evidence: `./scripts/verify-auto.sh` → exit 0 (ktlint, lint, unit tests, assembleDebug, permission guard, input-safety pins: 13 scripts)
    — evidence: self-tests, 0 failed: drive-link 42, drive-pair 23, drive-panel 21, drive-allow 15, drive-companion-link 42, count-short-replies 4
  - [x] verify-self (runner subagent, 2026-12-23; the two phone drivers re-run by the orchestrator with Tailscale on)
    - [x] gate + the three named tests really assert their cases — evidence: `verify-auto.sh` → exit 0; LinkHubTest 28, LinkClaudeskActionsTest 15, 0 failures
    - [x] no LegRace leftovers — evidence: grep prints nothing; `LinkEngine.kt` 748 lines
    - [x] a second `linkPinsSave` keeps the first backup — evidence: logcat `save skipped reason=backup_exists`, backup file unchanged, then `restored paired=yes`
    - [x] drivers keep the real pairing — evidence: `drive-link.sh request` → 0 failed, `drive-pair.sh ok` → 0 failed, each followed by `debug pins restored paired=yes` (a first run failed only because Tailscale was off on the phone; it was turned on for the re-run and off again)
    - [x] key-deleting modes refused without `ALLOW_REPAIR=1` — evidence: 5 modes → exit 2, 0 adb calls
    - [x] a restore that never answers warns loudly — evidence: `test-drive-companion-link.sh` → 42 passed
    - [x] phrase count — evidence: self-test 4 passed; real run exit 0, 40 rows of aggregates, nothing in `git status`
    - [x] mockup — evidence: Playwright: 0 console errors, 0 overlaps, 0 clipped, 0 outside 411 dp (C's second page isn't drawn)
    - [x] align: layout and phrases — evidence: `probes/m5wp7/run-2026-12-23/layouts.html`, `short-replies.tsv`
    - [x] align: Clear one tap or guarded — evidence: none before Phase 2 (placement only)
    - [x] align: phrases in the repo — evidence: `short-replies.tsv` (gitignored)
  - [x] verify-human (operator, 2026-12-23: "A and all good")
    - [x] P1.verify-human.1 layout **A**: one screen; Focus / Clear / Restore + the key-target line in one row; a scroll strip with the ◧/◨ key above it, left of the key block; 1–5; A–C + ⏎; two rows of four phrase keys; ← ↑ ↓ → in one row; Dictate unchanged
    - [x] P1.verify-human.2 phrases, in this order: continue, all good, ok, go / yes, done, approve, hand off. A phrase key types only; ⏎ is its own press
    - [x] P1.verify-human.3 Clear needs a second tap: the key reads "Clear?" for 3 s
    - [x] P1.verify-human.4 the eight phrases and their counts may go in the repo; the full list stays local
  - [x] verify-codify
    Test scope: full — suite not long (gate ~35 s + `test-check-probes.sh` 153 s in `runtimes.md`)
    No new tests beyond the build's: LinkHubTest, LinkClaudeskActionsTest, BackoffTest, LegFailureTest and PinsBackupTest cover the app; the five driver self-tests (consuming surface: the drivers' own commands) and `test-count-short-replies.sh` cover the scripts.

- [x] Phase 2: The chosen layout with Clear, Restore, the phrase keys and the project picker (WBS 7.1, 7.2, 7.4)
  **Relevance check (before Phase 2):** still needed: yes (operator chose layout A today); requirements unchanged: yes; feasible: yes (protocol released in Claudesk v0.12.0); no better alternative: yes. **Verdict:** proceed
  **Observable outcomes:**
  - CLI: `zsh -lc './scripts/verify-auto.sh'` exits 0, with unit tests for: the key → request table (`run_command` clear / session_restore, `picker` actions, phrase tokenizing: every chunk ≤ 8 characters and the chunks join back to the phrase); the enable/visible rule per `commands`, picker, dictation and link state; `picker` and `keys` sharing one ordered queue.
  - CLI (state-changing, phone + stand-in): `bash probes/m5wp6/drive-companion-link.sh commands <out>` passes: with center stage on a workspace offering both commands, Clear and Restore are on screen and each press logs one `run_command` for that workspace in the stand-in; on a workspace with `commands: ["clear"]` Restore isn't in the dump; with `[]` neither is.
  - CLI (state-changing, phone + stand-in): mode `picker` passes: New → `target-picker`; ↓ ↓ ↑ ⏎ log `picker` down, down, up, enter in order and no `keys`; the picked workspace becomes the center tile; New then Esc logs `cancel`. While the picker is open, a token and Clear read disabled. The same holds with no workspace open.
  - CLI (state-changing, phone + stand-in): mode `phrases` passes: each phrase key logs one `keys` request whose entries are all ≤ 8 characters, with no `enter`, `send_prompt` or `deliver_text`; logcat carries the key's name and never its words.
  - CLI (read-only on the phone): with the dry run and Bluetooth off, every new key is enabled while the link is up; with the stand-in stopped, every one is disabled. `scripts/check-ui-safe-area.sh com.claudesk.companion.debug "Focus Claudesk"` passes, and a screenshot shows no clipped cap at font scale 1.0 and 1.3.
  **Alignment questions:**
  - On the phone against Claudesk Dev: New → arrows → ⏎ picks a project; Clear, then Restore, on a scratch workspace; a phrase, then ⏎. Does the flow feel right?
  - The chosen layout on the real phone: are the sizes and places still what you want, now that you hold it?
  - Tokens and phrases off while the picker is open: still what you want?
  - [x] P2.1 `ClaudeskActions` + `LinkClaudeskActions`: `runCommand`, `picker`, `phrase`; `keys` and `picker` go through one ordered queue (a failure drops what is behind it and says how many)
  - [x] P2.2 `CompanionKey` entries (Clear, Restore, phrases) with usage names and log names; the one enable/visible rule extended with `commands` and the picker; the Clear guard as decided
  - [x] P2.3 `CompanionMode` rebuilt to the chosen layout; the key-target line covers the picker with no workspace; the usage sheet lists the new keys
  - [x] P2.4 Driver modes `commands`, `picker`, `phrases` + stand-in fixtures; `target`'s token-over-picker check reversed; input-safety pins cover the new descriptions; self-tests
  - [x] verify-auto — evidence: `zsh -lc './scripts/verify-auto.sh'` → 0 (ktlint, lint, unit tests, permissions, input safety, 0 lost statuses); `bash probes/test-check-probes.sh` → 104 passed, 0 failed in 117 s; `drive-companion.sh usage` → 45 rows, 0 failures
  - [x] verify-self
    - [x] commands — evidence: `drive-companion-link.sh commands` → 0; stand-in log: one `clear`, one `session_restore`, both ws-1; single taps on Clear (alpha, beta) sent nothing; Restore absent on beta, both absent on gamma
    - [x] picker — evidence: mode `picker` → 0; New, down, down, up, enter, New, cancel in order, no `keys`, with and without a workspace open
    - [x] phrases — evidence: mode `phrases` → 0; eight one-token `keys` requests (8,8,2,2,3,4,7,8 characters), logcat `phrase1`…`phrase8` only (exact words: unit test)
    - [x] every other mode of the driver, `drive-link.sh both|many` — evidence: 14 runs, 0 failures after the lost-status fix; pairing restored each time
    - [x] Companion screen at text sizes 1.0 / 1.15 / 1.3 — evidence: `probes/m5wp6/run-2026-12-23-p2b/nine-1.0`, `nine-1.3`, `legs-1.3`: nothing clipped; safe area OK
    - [x] align: layout on the real phone — evidence: `probes/m5wp6/run-2026-12-23-p2/commands/commands.png`, `probes/m5wp6/run-2026-12-23-p2b/nine-1.0/tiles-nine.png`
    - [x] align: tokens and phrases off over the picker — evidence: `probes/m5wp6/run-2026-12-23-p2/picker/picker.png`
  - [x] verify-human
    - [x] P2.verify-human.1 Main flow against Claudesk Dev: New → arrows → ⏎; Clear, then Restore, on a scratch workspace; a phrase, then ⏎ — operator, 2026-12-23: "all good"
    - [x] P2.verify-human.2 Layout A in the hand: sizes and places still right? — operator, 2026-12-23: "all good"
    - [x] P2.verify-human.3 Tokens and phrases off while the picker is open: still right? — operator, 2026-12-23: "all good"
  - [x] verify-codify — unit tests for the queue, picker, phrases, enable/visible rule and Clear guard, driver modes `commands|picker|phrases`; gate → 0, guard suite → 104 passed, 0 failed
    Test scope: full — suite not long (runtimes.md: guard suite 117 s)

- [x] Phase 3: The scroll strip over the link, both panels (WBS 7.3, 7.5)
  **Relevance check (before Phase 3):** still needed: yes (both scroll SURFACEs open); requirements unchanged: yes; feasible: yes (Claudesk scrolls both panels; negative `lines` = towards the top, so finger up = positive); no better alternative: yes. **Verdict:** proceed
  **Observable outcomes:**
  - CLI: `zsh -lc './scripts/verify-auto.sh'` exits 0, with unit tests for: finger up → positive `lines`; one `scroll` in flight, movement meanwhile summed into the next one and clamped to ±500; a failed scroll drops the remainder; the gesture ending sends what is left once.
  - CLI (state-changing, phone + stand-in): `drive-companion-link.sh scroll <out>` passes: `dry_drag` up on the strip logs `scroll` with `panel=left` and positive lines, down logs negative; after the toggle, `panel=right`. The logged lines add up to the app's own count. With `--fault slow=0.5`, one drag makes fewer requests than wheel steps and loses none. With the stand-in stopped, the strip reads disabled.
  - CLI (state-changing, phone + stand-in): a drag starting at the strip's outer edge scrolls and the app stays in front (no back navigation).
  - CLI: `grep -rnE 'PointerHoming|HidScroll|SCROLL_STRIP|stripInset' app/src` prints nothing; `CompanionTuning` is no longer in `SendSwipe.kt`; `drive-companion.sh` has no `scroll` mode and its self-test passes.
  **Alignment questions:**
  - On the phone against Claudesk Dev: scroll the Claude Code panel, then toggle to Docs and scroll it. Are the speed and direction right (it uses the trackpad's 16 dp per step)?
  - The ◧/◨ toggle stays where you left it: still what you want, or should it follow what you last did (right after a Send, left after a tile)?
  - [x] P3.1 `LinkClaudeskActions.scroll(panel)`: a `ScrollSession` with one request in flight and summed remainders, on `ScrollMapper`
  - [x] P3.2 The strip and its ◧/◨ toggle on screen, link-gated by the one enable rule; usage count `scroll`
  - [x] P3.3 Delete the HID scroll path and move `CompanionTuning` to its own file (deferred M4 WP3 MINOR)
  - [x] P3.4 Driver mode `scroll` + self-test; retire `drive-companion.sh scroll`; arch/CLAUDE.md as-built notes
  - [x] P3.5 (from verify-human.1) 6.4 dp a line, momentum, press to stop, silent end; the Docs request to Claudesk (`workflow-system/outbox/2026-12-23-claudesk-companion-docs-scroll-moves-the-document.md`)
  - [x] verify-auto — evidence: gate → 0; guard suite → 104 passed, 0 failed in 117 s; `drive-companion.sh usage` → 46 rows, 0 failures; `grep -rnE 'PointerHoming|HidScroll|SCROLL_STRIP|stripInset' app/src` → nothing
  - [x] verify-self
    - [x] scroll — evidence: `drive-companion-link.sh scroll` → 0; stand-in: 7 × +1 left (finger up), 7 × -1 right (finger down) = the app's counts; 0.5 s answers: 6 requests, 7 of 7 lines; refused: one request, one notice
    - [x] edge drag — evidence: 7 lines from 20 dp off the screen edge, the app stays in front
    - [x] keys, picker, phrases, commands, down, nine — evidence: each → 0 in the new layout; strip and toggle disabled with the link down
    - [x] text sizes 1.0 / 1.15 / 1.3 — evidence: `probes/m5wp6/run-2026-12-23-p3/nine-*`, `scroll/`: nothing clipped
    - [x] HID scroll path gone — evidence: grep empty; `drive-companion.sh scroll` → 2 (usage)
    - [x] P3.5 re-verified — evidence: `drive-companion-link.sh scroll` → 0: a 300 px drag = 17 lines; a 3000 dp/s flick = 222 lines, all arrived, ends by itself; a press during a fling → nothing goes out after it; end of the content → one refusal, no notice; gate → 0, guard suite → 104 passed
    - [x] align: speed and direction — evidence: a 300 px drag = 7 lines (16 dp a line), content follows the finger
    - [x] align: the toggle stays put — evidence: `run-2026-12-23-p3v/scroll/scroll-left.png`, `scroll-right.png`
  - [x] verify-human
    - [x] P3.verify-human.1 Scroll the Claude Code panel, toggle, scroll Docs, against Claudesk Dev: speed and direction right? — operator, 2026-12-23: 2–3× faster; momentum after release, a press stops it at once; on Docs scroll the document, not the list (Claudesk: request sent). Fixed in P3.5; re-ask; re-asked 2026-12-23: "all good"
    - [x] P3.verify-human.2 The toggle stays where it was left — operator, 2026-12-23: good
    - [x] P3.verify-human.3 The end of the content stops silently — operator, 2026-12-23: good
  - [x] verify-codify — unit tests: direction, one in flight, sums, clamp, silent end, other refusals, stop, link drop, enable rule, toggle, speed; driver mode `scroll` with the fling checks; stand-in `scroll-room`
    Test scope: full — last phase (gate → 0; guard suite → 104 passed, 0 failed)

## Current Node
- **Path:** Feature > done
- **Active scope:** none
- **Blocked:** none
- **Unvisited:** none
- **Open discoveries:** none

## Ship
- 2026-12-23, on `main` (no remote). Full suite: reused the last-phase codify run (Test scope: full — last phase; gate → 0, guard suite → 104 passed); no source change since. Release build → signed by the pinned key, permissions OK. Not installed on the phone's release app.

## Code-Quality Review — m5-wp7-link-only-keys

### Strengths
- One ordered queue for `keys`, `picker` and `run_command`, with scroll on its own line; pure, tested enable/visible rules; `LegRace` replaced by a single attempt; `check-lost-status.sh` in the gate; one pins save/restore path for all link drivers.

### Issues
**CRITICAL**
- (none)

**MAJOR**
- [CLAUDE.md:194] the WP6 bullet still told agents to re-pair after any driver run — fixed at finalize, not backlogged.
- The strip's gesture and fling state machine (stop on press, hand-off to the fling, the refusal latch, the minimum fling speed, the debug velocity) lives in the 889-line `CompanionMode.kt` with no JVM test. (SURFACE-2026-12-23-QUALITY-SCROLL-GESTURE-UNTESTED-IN-COMPOSABLE)
- `Phrase`'s "One line each to swap" is false: a swap also touches the `CompanionKey` entry, `act()`, `probes/m4wp3/keys.tsv` and the driver's `PHRASES` array and lengths. (SURFACE-2026-12-23-QUALITY-PHRASE-SWAP-NOT-ONE-LINE)

**MINOR**
- A refused scroll clears every pending target and sets one global `scrollStuck`, whichever workspace or panel it was for. (SURFACE-2026-12-23-QUALITY-SCROLL-REFUSAL-NOT-PER-TARGET)
- Clear's guard checks the composed center stage, but `runCommand` picks its target again from the live view. (SURFACE-2026-12-23-QUALITY-CLEAR-TARGET-REREAD)
- A leftover pins backup always counts as the real pairing, and a genuine re-pair doesn't clear it. (SURFACE-2026-12-23-QUALITY-PINS-BACKUP-SURVIVES-REPAIR)
- `CompanionMode`'s KDoc still says the last tile sent is outlined and "Everything else is HID". (SURFACE-2026-12-23-QUALITY-COMPANIONMODE-KDOC-STALE)
- "Reconnect with both legs" survives in `LocalNetworkAsk.kt`, `ConnectionStrip.kt`, `MainActivity.kt` (twice) and `CompanionDebugExtras.kt`. (SURFACE-2026-12-23-QUALITY-BOTH-LEGS-WORDING-LEFT)
- `CompanionModeGateSourceTest`'s comment and allow-list still call the scroll strip HID-only. (SURFACE-2026-12-23-QUALITY-GATE-SOURCE-TEST-STRIP-HID)
- arch.md still gives the enable rule as `enabled(…, tiles, hasTarget)`. (SURFACE-2026-12-23-QUALITY-ARCH-ENABLE-RULE-SIGNATURE)

### Assessment
Leaves the codebase in better shape than it found it; no correctness problem needs a refactor before finalize. The two races were found by reading and not reproduced. The debt is gesture logic in `CompanionMode.kt` and prose that still describes the replaced design.

### If you disagree
Mark a finding `[DISMISSED]` here before finalize archives this file.

## Discoveries
- [2026-12-23] Phase 3 — problem statement unchanged: the strip works; the operator wants it to feel like a phone's own scrolling, and Docs needs a Claudesk change.
- [SURFACED-2026-12-23] Phase 3 — later (operator): moving through the Docs list from the phone, and the other right-panel tabs (backlog SURFACE-2026-12-23-RIGHT-PANEL-NAVIGATION).
- [2026-12-23] Phase 2 — 19 driver checks (`check "… $(cmd)" $?`) could never fail: the substitution resets `$?`. Fixed; `scripts/check-lost-status.sh` now runs in the gate. WP4–WP6 evidence from those lines was void; all but `drive-panel.sh`'s safe-area line (needs `ALLOW_REPAIR=1`) are re-run in this phase.
- [2026-12-23] Phase 2 — CORRECTION: the "Clear's guard held the old workspace" bug reported at verify-human never existed: `Key` already reads its latest callback (`rememberUpdatedState(press)`). The redundant fix and its source test are removed in Phase 3; the driver's workspace-switch check stays.
- [2026-12-23] Phase 2 — at text size 1.3 the strip's Wi-Fi question wrapped a word per line and crushed the key rows; it now has its own line.
- [SURFACED-2026-12-23] Phase 2 — `LinkHubTest` "an ended pairing clears…" failed once in ~7 runs: the test reads the log right after the state flips, and the hub logs just after. Left as is (backlog SURFACE-2026-12-23-LINKHUBTEST-LOG-RACE).
- [2026-12-23] Guard suite sped up from 568 s to 153 s (the session was told to make slow commands finish sooner): `test-check-probes.sh` runs its self-tests in a pool and its cases in four groups; `check-probes.sh` scans for all names in one pass. Same 103 cases; planted failures still reported.
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->

## Retrospect
- **What changed in our understanding:** scrolling from a phone has to feel like the phone's own (faster, with momentum, silent at the end), not like the trackpad's wheel. And 19 of our own device checks could never fail, so some WP4–WP6 evidence proved nothing until it was re-run.
- **Assumptions that held:** the protocol covered every key with no change; one ordered queue for keys, picker and commands; Clear with a second tap; the layout chosen from a mockup survived real use.
- **Assumptions that were wrong:** "same feel as the trackpad" was the right scroll speed; Claudesk's right-panel scroll would move the document on Docs (it moves the list); a bug I reported in Clear's guard, which a closer read showed never existed.
- **Approach delta:** Phase 3 gained P3.5 (speed, momentum, silent end) after the operator tried it. Not planned: the lost-status scanner in the gate, the guard suite's speed-up (568 s to 117 s), and the strip's Wi-Fi question on its own line.

**Feature complete:** M5 WP7 has shipped. Companion now clears and restores sessions, types short replies, picks projects and scrolls both Claudesk panels over the link. Try it in the debug app against Claudesk Dev. Requester = operator — closure notice for self-record.
