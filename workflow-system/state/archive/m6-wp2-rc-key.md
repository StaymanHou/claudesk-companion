---
drive_mode: autopilot
---

# Feature: The RC key (Milestone 6 WP2), against the stand-in Claudesk

**Workflow:** feature
**State:** Completed 2026-12-24
**Created:** 2026-12-24
**Entry:** spec (complex feature)

## Problem Statement
Away from the Mac's keyboard, the operator can steer Claude Code from Companion but can't read a whole session or answer in it from the phone. The Claude app does that well, but only once Remote Control is on, and turning it on means typing `/rc` on the Mac. One key in Companion should do both: turn Remote Control on in the center-stage workspace if it is off, and open that exact session in the Claude app. This WP is the phone's half, checked against the stand-in; the real Claudesk is WP3.

## User Stories
- As the operator, I tap **RC** and land in the center-stage workspace's live session in the Claude app.
- As the operator, when it can't open, I see why in plain words and nothing else happens.

## Acceptance Criteria
1. **The key:** RC sits beside Focus, Clear and Restore. It is hidden when the center-stage workspace doesn't offer `remote_session` (so with today's Claudesk, whenever the link is up). It is disabled with the link down, while dictating, while the project picker is open, and while an RC request is pending.
2. **The tap:** one tap sends `run_command {workspace_id, command: "remote_session"}` for the center-stage workspace, in the same ordered queue as the other keys. Never a keystroke.
3. **Waiting:** the key reads "RC…" until the outcome. Other keys keep working. One request at a time.
4. **Success:** on `remote_session {state: "on"}` for the workspace asked about, on the same connection, the phone opens `claude://code/<session_id>` in the Claude app (package `com.anthropic.claude`). Switching workspace while waiting doesn't change which session opens.
5. **Failure is visible:** a refusal, `state: "failed"`, a malformed ID, a link drop, or no push within 25 s of Claudesk accepting shows one notice above the keys, and the key works again. Claudesk's own words win. For `waiting_for_answer` without words: "Answer the open question first, then tap RC."
6. **Claude app missing:** "The Claude app isn't installed."
7. **Nothing pops up over the operator:** if Companion isn't in front when the push arrives, nothing opens, then or later.
8. **Ignored:** a push nobody asked for, for another workspace, from an earlier connection, or after the time limit.
9. **ID check:** only `(cse|session)_[A-Za-z0-9]+`, matched whole, goes into the link. The ID never reaches a log; the log has the outcome and the duration.
10. **No new permission and no `<queries>` entry;** the merged-manifest guard passes unchanged.
11. **Layout:** the row passes the safe-area check, and a screenshot shows no clipped label, including during "RC…".
12. **On the Pixel:** a driver checks each stand-in outcome (already on, slow, refused, failed, silent, late) in the dry run. At least one real open from our own app lands in the right session.

## Out of Scope
- Claudesk's half and the end-to-end check (WP3).
- Turning Remote Control off, or showing whether it is on.
- Opening a workspace that isn't at center stage; RC on agent tiles.
- Any session content over our link; any change for remote use (M7).

## Technical Constraints
- Design: `arch.md` → "Milestone 6 design detail". Request sent to Claudesk: `2026-12-24-claudesk-companion-remote-session-command.md`. Claudesk accepted it (`2026-12-24-claudesk-remote-session-command-accepted.md`): not built, no date, and **the wire shape is provisional** until it messages us with its spec. So every wire name lives only in `LinkProtocol`, its fixtures and the stand-in, and a rename stays a small edit.
- Third-party probe: done 2026-12-24 (`probes.md` §M6 Remote Control trial). Not yet tested: opening the link from our own app rather than adb. It is Phase 2's first task, since it needs the operator's OK and the phone.
- `SessionHandoff` is pure and unit-tested; `ClaudeAppLauncher` is a thin adapter.
- Opening the Claude app takes the phone away from Companion, so the driver uses a debug switch that records the open instead of doing it. The one real open needs the operator's OK first.

## Asked
- Key label? **RC** (operator, 2026-12-24), in place of "Session".
- Tell the Claudesk session to read its inbox? **No, wait for its reply** (operator, 2026-12-24). The reply came the same day.

## Assumed
1. Waiting shows as "RC…", not "Opening…", so the narrow key doesn't change width.
2. No confirmation tap: RC deletes nothing, and Remote Control can be disconnected on the Mac.
3. The 25 s start when Claudesk accepts the request, so keys queued ahead don't use them up.
4. No cancel while waiting; leaving Companion is enough to stop the open.
5. Usage is counted as `rc`, like any other key.
6. With the link down the key stays visible but disabled, as Clear and Restore do.
7. `[PRIOR: visible-block-over-silent-buffer]` leaning: no automatic retry, and no delayed open on return to Companion. Flag if wrong.

## Open Questions
None that block planning.

## Work Tree

- [x] Phase 1: Protocol, the pure handoff, and the stand-in's outcomes (no phone)
  No user-facing surface yet, so every outcome is a command.
  **Observable outcomes:**
  - CLI: `zsh -lc './gradlew testDebugUnitTest'` exits 0 with new cases in `LinkProtocolTest`: `remote_session` on/failed decode, a missing `workspace_id` or unknown `state` is Malformed, `waiting_for_answer` maps to its own code, `run_command remote_session` encodes, and the ID check refuses `""`, `foo_1`, `cse_`, `cse_a/b`, `cse_a\n` and accepts `cse_A1` and `session_A1`
  - CLI: `SessionHandoffTest` passes: open on a matching push (also when it comes before the `ok`), other workspace / other connection / unasked / late ignored, refused, failed with and without words, bad ID, 25 s limit counted from the `ok`, link drop, not in front, second ask refused while pending, usable again after every end
  - CLI: `LinkClaudeskActionsTest` passes: the RC request goes through the ordered queue behind pending keys, and its result reaches the handoff
  - CLI: `bash probes/m5wp3/test-fake-claudesk.sh` exits 0 with cases for each `--fault remote-session=<on|slow|failed|silent|late|bad-id|waiting>`; no session ID in `requests.jsonl` or stdout
  **Alignment questions:**
  - none
  - [x] P1.1 `LinkProtocol`: `Command.RemoteSession`, `Inbound.RemoteSession`, `ErrorCode.WaitingForAnswer`, `RemoteSessionId` check; fixture tests
  - [x] P1.2 `LinkEngine`/`LinkHub`: pass a `remote_session` push to one listener on the thread that settles results; log type only
  - [x] P1.3 `companion/SessionHandoff` (pure) and tests
  - [x] P1.4 `LinkClaudeskActions`: the RC request in the queue, its result handed to the handoff
  - [x] P1.5 Stand-in: `remote_session` in `COMMANDS`, the push, the scripted outcomes, a fixture, self-test cases
  - [x] verify-auto
    - evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK" (ktlint, lint, unit tests, build, permission guard, 10 self-tests)
    - evidence: `bash probes/m5wp3/test-fake-claudesk.sh` → exit 0, "134 passed, 0 failed", 9 of them for `remote-session`
  - [x] verify-self (runner, 2026-12-24)
    - [x] Protocol cases — evidence: `./gradlew testDebugUnitTest --rerun` → exit 0, 1073 tests, 0 failures; LinkProtocolTest 25/25
    - [x] Handoff cases, bodies read against the code, none vacuous — evidence: SessionHandoffTest 12/12
    - [x] RC in the ordered queue; the push through the live link's `LinkEngine.onLine` — evidence: LinkClaudeskActionsTest 42/42, LinkHubTest 40/40
    - [x] Stand-in outcomes — evidence: `bash probes/m5wp3/test-fake-claudesk.sh` → exit 0, 134 passed; no session ID in its logs
  - [x] verify-human — zero admissible leaves (F11)
  - [x] verify-codify — one case added (`--session-id-file`); the rest was covered in build. Boundary: `LinkEngine.onLine`, tested in `LinkHubTest`
    - Test scope: full — suite not long (gate 21 s; `probes/test-check-probes.sh` 64 s, 132 passed)

- [x] Phase 2: The key, the launcher, and the Pixel
  **Relevance check (before Phase 2):** still needed: yes (spec approved today); requirements unchanged: yes (Claudesk's shape is provisional, known); feasible: yes; no better alternative: yes. **Verdict:** proceed
  Everything on the phone needs the operator's OK first: it is their main phone.
  **Observable outcomes:**
  - CLI (state-changing, the Pixel: debug build installed, the operator's pairing set aside and put back, dry run on): `probes/m6wp2/drive-rc.sh` exits 0, each stand-in outcome matched to its log line and notice; the open is recorded, not done
  - CLI: with the stand-in not offering `remote_session`, a UI dump has no "Command RC" node; with the link down the node is there and disabled; while pending its text is "RC…" and it is disabled, and another key still sends
  - CLI (state-changing, the Pixel; needs the operator's OK): one real open from our own app brings `com.anthropic.claude` to the front (`dumpsys activity`)
  - CLI: with Companion sent to the background before the push, nothing opens and the log says why; nothing opens on return
  - CLI: `scripts/check-ui-safe-area.sh` exits 0, and a screenshot of the row shows no clipped label with RC and with "RC…"
  - CLI: `./scripts/verify-auto.sh` exits 0: the permission allow-list is unchanged and there is no new `<queries>` entry; no session ID in the captured log
  **Alignment questions:**
  - The row with RC in it, and the notice text beside it: still easy to hit and read?
  - One real RC open: does it land in the session you expected?
  - "RC…" while waiting, no cancel, no confirmation: now that you see it, still what you want?
  - [x] P2.1 `ClaudeAppLauncher` + a debug switch that records the open instead of doing it; one real open from our app
  - [x] P2.2 `CompanionKey.RemoteControl` (usage `rc`, "Command RC"), `LINK` and `FOCUS_MOVING`, disabled while pending; controller tests
  - [x] P2.3 The Claudesk line: RC beside Restore, "RC…", widths; wiring of the handoff, the 25 s timer and Companion-in-front
  - [x] P2.4 `probes/m6wp2/drive-rc.sh` with its self-test in `probes/test-check-probes.sh`
  - [x] verify-auto
    - evidence: `./scripts/verify-auto.sh` → exit 0 (permission allow-list unchanged, no new `<queries>` entry)
    - evidence: `probes/m6wp2/test-drive-rc.sh` → 27 passed
  - [x] verify-self (on the Pixel, operator's go 2026-12-24; run directly with the driver, not by the runner subagent, so one session held the phone)
    - [x] Seven outcomes — evidence: `drive-rc.sh outcomes` → 0 failed; two opens recorded, 25.0 s limit, the late push ignored, the key 1 went out while RC waited (before the notice-size fix below, which changes only the text's size)
    - [x] Layout — evidence: `drive-rc.sh look` → 0 failed, after the fix; safe area OK; no clipped label with RC or "RC…"
    - [x] Away — evidence: `drive-rc.sh away` → 0 failed, outcome=not_in_front, nothing opened on return
    - [x] Real open — evidence: `drive-rc.sh real` → `companion rc open sent`, `com.anthropic.claude` in front
    - [x] Found and fixed: the longest notice was cut after two lines at the phone's 1.15 text size; notices now shrink to fit three lines (run-2026-12-24-look2/rc-notice.png)
  - [x] verify-human
    - [x] P2.verify-human.1 The real open landed in the scratch session ("RC test session") — operator: good (2026-12-24)
    - [x] P2.verify-human.2 The row with RC, and the smaller notice text: easy to hit and read? — operator: all good (2026-12-24)
    - [x] P2.verify-human.3 "RC…" while waiting, no cancel, no confirmation: still right now that it's visible? — operator: all good (2026-12-24)
  - [x] verify-codify — covered by `CompanionTilesTest`, `CompanionControllerTest`, `UsageCountsTest`, `DriverKeyTableTest` and the on-device driver `probes/m6wp2/drive-rc.sh` (its self-test is in the probe suite)
    - Test scope: full — last phase (gate exit 0, 13 s; probe suite 133 passed, 63 s)

## Current Node
- **Path:** finalized
- **Active scope:** none
- **Blocked:** none
- **Unvisited:** none
- **Open discoveries:** the push names no request (SURFACE-2026-12-24-RC-PUSH-NAMES-NO-REQUEST)

## Discoveries
- [SURFACED-2026-12-24] feature-spec — arch.md exceeds size guard (340 lines); read its Milestone 6 section only.
- [SURFACED-2026-12-24] Phase 1 — the pushed `remote_session` names a workspace, not a request, so a late push can answer a newer tap in the same workspace. Logged as SURFACE-2026-12-24-RC-PUSH-NAMES-NO-REQUEST.
- [NOTE-2026-12-24] Phase 2 — a text check of the Claude app's screen (`uiautomator dump /dev/tty`) found nothing, with no positive control, so it says nothing about which session opened; the operator judges that.

## Code-Quality Review
**2026-12-24, `6535091`: 0 CRITICAL, 0 MAJOR, 4 MINOR** (all backlogged, `backlog-quality-findings.md` → "m6-wp2-rc-key"). The reviewer traced the main thread, the control thread and the timer: no path opens a session twice, leaves the key stuck, or lets a stale answer end a newer tap. Two small windows were accepted: Companion leaving the front between the check and the open, and a tap landing just as the previous tap's notice appears. To dismiss a finding, mark it `[DISMISSED]` here.

## Retrospect
- **What changed in our understanding:** Claudesk accepted the request the same day but has no date, so the wire names stay provisional; the push should name the request it answers. The Claude app opens from our own app with no permission and no `<queries>` entry.
- **Assumptions that held:** the saved `cse_` ID opens the right session; the ordered queue and the notice line took RC without new plumbing; hiding the key until Claudesk offers it makes shipping early safe.
- **Assumptions that were wrong:** that a three-line notice fits: at the phone's 1.15 text size it was cut after two lines, and only a screenshot showed it (the safe-area check and the dumped text both passed).
- **Approach delta:** the waiting label is "RC…", not "Opening…". The stand-in plays a list of outcomes over one connection, so one short run covers all seven. The on-device checks were run directly, not by the runner subagent, so one session held the phone.

**Closure:** Requester = operator — closure notice for self-record. The RC key has shipped on the phone side: one tap opens the center-stage workspace's session in the Claude app. It appears once Claudesk offers `remote_session` (M6 WP3).
