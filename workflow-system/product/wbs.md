---
stage: wbs
state: complete
updated: 2026-12-26
---

# WBS — Milestone 8: Dogfood wave 1

**Scope:** Milestone 8 only: the six backlog items SURFACE-2026-12-25-*. Feedback given after 2026-12-26 goes to the next wave.

**Exit (roadmap M8):** away from the Mac's screen, over the tailnet, the operator opens a listed project, opens an unlisted existing folder and creates a new one, all from the phone; and a dictate → send → answer round needs no tap whose only purpose is to move focus or switch a tab.

**Inputs:** `arch.md` → "Milestone 8 design detail"; `research.md`.

**Cross-repo dependency (the critical path):** Claudesk builds its half of everything except WP2. WP1 asks on day one, WP3–WP5 are built against the stand-in meanwhile, and WP6 starts once Claudesk's half has shipped.

**No probe WP:** no outside service or SDK is new, and the environment is proven. The one contract that isn't ours, Claudesk's, is settled by its reply to WP1.

**Design priors consulted:**
- `[PRIOR: no-setup-only-keys]` agrees: Dictate shows the Prompt itself, and Send moves the target back itself.
- `[PRIOR: companion-talks-to-claudesk-not-the-os]` agrees: all of it goes over the link, nothing as keystrokes.
- `[PRIOR: visible-block-over-silent-buffer]` agrees: keys with nothing to act on under ◨ are disabled, and an open with no answer says so and isn't retried.
- `[PRIOR: input-device-first]` leaning **a bare list (name, folder hint, "open")**, a selection rather than content: no filter, settings or previews. Flag if wrong.
- `[PRIOR: tailscale-only-by-choice]` agrees: Retry Wi-Fi is about Wi-Fi only; nothing switches by itself.

**Operator decisions:** one target for all keys (2026-12-26); folders kept simple (2026-12-25); Docs still opens after a Send, and the toggle goes to ◧ (assumed 2026-12-25, confirmed with the target decision 2026-12-26).

---

### WP1: Feature request to Claudesk
**Description:** one self-contained message to Claudesk's inbox with the protocol additions, the rules and what "done" looks like.
**Milestone:** 8
**Dependencies:** none
**Size:** XS
**Tasks:**
- [x] 1.1 Write the request from arch's "Protocol additions", with the evidence for each rule, in an order Claudesk can ship in parts (focus and keys first, projects second)
- [x] 1.2 Put it in `../claudesk/workflow-system/inbox/`, with a copy in `workflow-system/outbox/` (`2026-12-26-claudesk-companion-panel-keys-and-projects.md`, 2026-12-26)
- [ ] 1.3 Fold Claudesk's reply into `arch.md` and WP3–WP5

### WP2: Retry Wi-Fi whenever Claudesk can't be reached ✅ SHIPPED 2026-12-26 (commit ee2b3b9)
**Description:** the existing retry, offered on the one-row link line; Scan code and Use tailnet move to the Claudesk panel (operator, 2026-12-26). Phone only.
**Milestone:** 8
**Dependencies:** none
**Size:** XS
**Tasks:**
- [x] 2.1 `linkView` offers one button: Retry Wi-Fi when Claudesk can't be reached, Allow when the grant is missing; the Claudesk panel offers Scan code and Use tailnet; `LinkViewTest`, `ClaudeskPanelModelTest`
- [x] 2.2 `ConnectionStrip`: the link line on one row like the Bluetooth line (operator, 2026-12-26); safe-area check and a screenshot
- [x] 2.3 Check on the Pixel against an unreachable stand-in: a tap starts a new Wi-Fi round at once

### WP3: One target: keys, Dictate and Send
**Description:** the ◧/◨ toggle aims every key; Dictate shows the Prompt at the tap; a Send puts the keys back on Claude Code.
**Milestone:** 8
**Dependencies:** none to start (stand-in); Claudesk's reply to WP1 is folded in
**Size:** M
**Tasks:**
- [ ] 3.1 `LinkProtocol`: `hello.features`, `focus.right_tab`, `show_prompt`, `keys.panel`; fixture tests; the stand-in learns them
- [ ] 3.2 `KeyTargetPolicy` (pure): the automatic moves, which keys work under each target, the older-Claudesk rule; tests
- [ ] 3.3 `LinkClaudeskActions` and `CompanionController.enabled` on the target: `keys {panel}`, or `scroll` for ↑ ↓ on a tab other than the Prompt; the target line shows where keys land
- [ ] 3.4 Dictate sends `show_prompt` when it starts; a refusal never stops it
- [ ] 3.5 After a successful Send the toggle goes to ◧; a refused Send leaves it
- [ ] 3.6 Driver on the Pixel (dry run on, stand-in): each move, each target, an older Claudesk

### WP4: Projects on the phone: list and open
**Description:** "+" opens a sheet with Claudesk's projects; a tap opens one; the folder-trust question is asked on the phone.
**Milestone:** 8
**Dependencies:** WP3 (`hello.features`, stand-in); Claudesk's reply to WP1 is folded in
**Size:** M
**Tasks:**
- [ ] 4.1 `LinkProtocol`: `list_projects`, `open_project`, `answer_trust` and their pushes; fixture tests; the stand-in learns them (slow, refused, silent, asks trust)
- [ ] 4.2 `ProjectsModel` (pure): loading, list, opening, trust, failed, no answer; one open at a time; stale and foreign `req_id`s ignored; link drop; tests
- [ ] 4.3 `ProjectsSheet`: rows with name, hint and "open"; loading, empty and failure states; the older-Claudesk "+" unchanged
- [ ] 4.4 Logs carry counts and outcomes only; driver on the Pixel; safe-area check and screenshots

### WP5: New folder and existing folder
**Description:** from the same sheet, create a folder in a projects folder, or open one that isn't listed.
**Milestone:** 8
**Dependencies:** WP4
**Size:** S
**Tasks:**
- [ ] 5.1 `LinkProtocol`: `roots`, `list_folders`, `open_folder`, `create_folder`; fixture tests; stand-in
- [ ] 5.2 Choose a projects folder (the last one used is remembered); none set → say where to set them in Claudesk
- [ ] 5.3 New folder: name field (typed or Gboard's mic), the name rules checked before sending, one create per tap
- [ ] 5.4 Open a folder: the flat list of unlisted subfolders, with its cap shown
- [ ] 5.5 Driver on the Pixel; safe-area check with the keyboard up

### WP6: Real Claudesk, end to end, and release
**Description:** the two halves together, then the release build.
**Milestone:** 8
**Dependencies:** WP2–WP5; Claudesk's half shipped
**Size:** S
**Tasks:**
- [ ] 6.1 Against Claudesk Dev with a scratch workspace and a scratch projects folder: every new message, and a never-trusted folder
- [ ] 6.2 The operator's exit check, over the tailnet with the Mac's screen out of view
- [ ] 6.3 Release build installed (and the installed Claudesk updated by the operator); close the six backlog items

---

## Order and dependencies
- **WP1 → the rest:** Claudesk's build is the longest wait, so it is asked first.
- **WP2 next:** small, needs nobody, and useful at once; it reaches the release app with the rest of the wave (operator, 2026-12-26: "install after we finish the entire wave").
- **WP3 → WP4:** WP3 is what the operator meets on every prompt, and it brings the feature list WP4 needs.
- **WP4 → WP5:** the sheet, the outcome push and the trust question are proven on listed projects before anything creates a folder.
- **Critical path:** WP1 → Claudesk's build → WP6. **Parallel:** WP2, and WP3 → WP4 → WP5 on the stand-in.

## Session Handoff — 2026-12-26 09:11
Handed off. See `workflow-system/state/.session.md` to restore.
