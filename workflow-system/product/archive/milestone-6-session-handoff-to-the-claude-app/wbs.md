---
stage: wbs
state: complete
updated: 2026-12-24
---

# WBS — Milestone 6: Session handoff to the Claude app

**Scope:** Milestone 6 only. M7 is tracked in `roadmap.md` and is re-scoped when M6 closes.

**Output:** an **RC** key (label: operator, 2026-12-24) in Companion. One tap turns on Remote Control in the center-stage workspace's Claude Code session (if it is off) and opens that session in the Claude app.

**Exit (roadmap M6):** from Companion, one tap opens the chosen workspace's live session in the Claude app; with it on, the operator answers an `AskUserQuestion` and sends a follow-up prompt entirely from the phone.

**Inputs:** `arch.md` → "Milestone 6 design detail" (flow, protocol, rules, phone side); `research.md`; `probes.md` §M6 Remote Control trial.

**Cross-repo dependency (the critical path):** Claudesk builds its half. WP1 asks on day one, WP2 is built against the stand-in meanwhile, and WP3 starts once Claudesk replies that its half has shipped.

**No probe WP:** the trial and research of 2026-12-24 already answered the outside unknowns on the operator's own Mac and Pixel (link formats, bypass mode, busy session, `AskUserQuestion`, the saved ID, `/rc` over an open question). The one left, opening the link from our own app, is WP2's first task.

**Design priors consulted:**
- `[PRIOR: one-interface-no-app-switching]` (narrowed 2026-12-24) agrees: one tap lands in the exact session.
- `[PRIOR: visible-block-over-silent-buffer]` agrees: the key shows "RC…", and every refusal or timeout is shown. Nothing is retried or queued silently.
- `[PRIOR: companion-talks-to-claudesk-not-the-os]` agrees: the key is a link request, off while the link is down.
- `[PRIOR: red-means-error-only]` governs the failure text's colour.

**Operator decision (2026-12-24):** Remote Control turns on only when the operator taps RC, never for every session.

---

### WP1: Feature request to Claudesk
**Description:** one self-contained message to Claudesk's inbox with the protocol additions, the rules and what "done" looks like.
**Milestone:** 6
**Dependencies:** none
**Size:** XS
**Tasks:**
- [x] 1.1 Write the request: `remote_session` in `commands`, `run_command remote_session` answered at once, the pushed `remote_session` message, and the `waiting_for_answer` error code
- [x] 1.2 Include the evidence for each rule: `/rc` submitted as the answer to an open question; the menu when it is already on; the `bridge-session` record's values on connect, disconnect, reconnect and `/clear`; Claude Code 2.1.358
- [x] 1.3 Ask what Claudesk decides for: a draft in the terminal's input, SSH workspaces, and how it tells an open question from a verify-human pause
- [x] 1.4 Put it in `../claudesk/workflow-system/inbox/`, with a copy in `workflow-system/outbox/` (`2026-12-24-claudesk-companion-remote-session-command.md`, 2026-12-24)
- [x] 1.5 Fold Claudesk's reply into `arch.md` and WP2: its spec is approved with our wire shape unchanged (`2026-12-24-claudesk-remote-session-wire-shape.md`). A second message will name the build. It added `req_id` to the push at our request (`2026-12-24-claudesk-companion-remote-session-req-id.md`)

### WP2: The RC key, against the stand-in ✅ SHIPPED 2026-12-24 (commit de64ca1)
**Description:** the whole phone side, built and checked on the Pixel with the stand-in Claudesk.
**Milestone:** 6
**Dependencies:** none to start; protocol changes in Claudesk's reply to WP1 are folded in
**Size:** M
**Tasks:**
- [x] 2.1 Opening a `claude://code/<id>` link from our own app on the Pixel (so far only from adb), and the words when the Claude app is missing
- [x] 2.2 `LinkProtocol`: `Command.RemoteSession`, `Inbound.RemoteSession`, the `waiting_for_answer` code, the ID check; fixture tests
- [x] 2.3 `SessionHandoff` (pure) and its tests: one at a time, the right workspace and connection only, 25 s limit, link drop, Companion no longer in front
- [x] 2.4 `ClaudeAppLauncher` and `CompanionKey.RemoteControl` beside Focus, Clear and Restore: hidden without the command, off while dictating or while the picker is open, "RC…" while waiting
- [x] 2.5 Stand-in: scripted outcomes (already on, slow, refused, failed, silent, late); a driver that checks each on the Pixel with the dry run on
- [x] 2.6 Safe-area check and a screenshot of the row: one more key must not crowd it or clip a label

### WP3: Real Claudesk, end to end, and release ✅ SHIPPED 2026-12-24 (commit 6ea7e2b)
**Description:** the two halves together, then the release build.
**Milestone:** 6
**Dependencies:** WP2; Claudesk's half shipped
**Size:** S
**Tasks:**
- [x] 3.0 Claudesk's push carries `req_id` (agreed 2026-12-24): the phone ignores a push whose `req_id` isn't the one it waits for. Nothing was renamed; the four minor review findings were fixed 2026-12-24
- [x] 3.1 (2026-12-24, `probes.md` §M6 WP3) Agent checks with Claudesk Dev and a scratch workspace: Remote Control off, already on, busy, after `/clear`, after a disconnect, bypass mode, and an open question refused without being answered
- [x] 3.2 (operator, 2026-12-24: done) Operator check: tap RC, answer an `AskUserQuestion` and send a prompt from the phone (the exit criterion)
- [x] 3.3 (2026-12-24: installed; Claude Code 2.1.358; RC appears once the installed Claudesk is updated to 0.12.2) Install the release build; note in `probes.md` which Claude Code version the saved-ID format was checked on
- [x] 3.4 Re-scope M7 in `roadmap.md` with the operator (2026-12-24: closed together with M6, no separate build)

---

## Ordering

**WP1 → WP2 rationale:** Claudesk's work has the longest wait, and its reply can still change the protocol, so asking comes first. WP2 doesn't wait for the reply, because the stand-in covers it.

**WP2 → WP3 rationale:** WP2 proves every failure path, which is hard to provoke on the real Claudesk. WP3 is then only about the two halves agreeing.

**Critical path:** WP1 → Claudesk's build → WP3. **Parallel:** WP2.
