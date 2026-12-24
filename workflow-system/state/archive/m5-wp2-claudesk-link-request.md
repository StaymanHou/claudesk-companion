---
drive_mode: autopilot
---

# Feature: M5 WP2 — the Claudesk companion-link `feature-request`

**Workflow:** feature
**State:** Completed 2026-12-18 (finalize)
**Created:** 2026-12-18

## Problem Statement
M5's live status, focus-independent text delivery, and the link-only keys (Clear, Restore, scroll, picker) all need a listener inside Claudesk, which this repo never edits (vision principle 7). Claudesk's build is M5's critical path, so the request goes out on day one. It must be **self-contained**: the receiving session can't see this conversation. It carries, as a proposal, the arch's D2 transport (tailnet always + Wi-Fi on trusted networks keyed by gateway MAC + subnet, never `0.0.0.0`), mutual TLS 1.3 with pinned certificates, the QR pairing sheet with a Confirm on the Mac, protocol v1 verbatim, focus reporting, and the filmstrip divider after tile 5, plus what "done" looks like. **Writing into `../claudesk/workflow-system/inbox/` is sending**, so the draft lives in `workflow-system/outbox/` until the operator approves it at verify-human, and only then is it copied across (Phase 2). Source: `wbs.md` WP2, `arch.md` → "Milestone 5 design detail". No 3rd-party API (Claudesk is the operator's own app); no probe WP needed.

[Updated 2026-12-18: operator at P1 verify-human — Companion talks to Claudesk, not the OS (prior `companion-talks-to-claudesk-not-the-os`). The request now also asks for `keys` (renamed from `terminal_input` at the second correction: keys go to the element focused inside the workspace, terminal or Prompt) and `activate` (bring Claudesk forward), narrows `focus` to information, and drops "HID is the fallback". Arch, WBS, roadmap and CLAUDE.md were corrected the same session.]

## Work Tree

- [x] Phase 1: Draft the request in the outbox
  **Observable outcomes:**
  - CLI: `test -f workflow-system/outbox/2026-12-18-claudesk-companion-m5-companion-link.md` exits 0; its frontmatter has exactly `from:` (this repo's absolute path), `kind: feature-request`, `date: 2026-12-18`, `summary:`.
  - CLI: `grep -c` finds each required section heading in the draft: Why, Transport/listener, Authentication & pairing, Protocol v1, Focus reporting, Filmstrip divider, What "done" looks like, What we ask back. Each protocol v1 message name from arch (`hello`, `workspaces`, `status`, `focus`, `focus_workspace`, `deliver_text`, `send_prompt`, `run_command`, `scroll`, `new_workspace`, `picker`, `ping`, `result`) appears in it.
  - CLI: every Claudesk identifier the draft cites (`WorkspaceStatusUpdate`, `display_state`, `displayStateFor`, the Clear/Restore header-button code path, the project picker component, `Filmstrip.tsx`, `chordRegistry.ts`) is found by `grep -rn` in `../claudesk/src` or `../claudesk/src-tauri/src` (read-only), so the request cites only real names.
  - CLI: a hygiene scan finds none of this machine's real names in the draft: `scutil --get ComputerName`/`LocalHostName`, `id -un`, the full name, the tailnet's MagicDNS suffix (read at runtime, never printed). It prints a count only.
  - CLI: `git -C ../claudesk status --porcelain` is unchanged from before the phase (nothing written to Claudesk in Phase 1).
  **Alignment questions:**
  - The request as a whole: is this what you want to ask Claudesk for, in this shape (protocol, pairing with the Confirm on the Mac, trusted networks off by default, the divider)? Anything to cut, add or soften before it's sent?
  - (decision) Focus-aware Companion keys: with the link up and Claudesk not in front, tokens/⏎/arrows/Esc/⌘C/⌘V/⌘Z are refused ("Claudesk isn't in front — nothing sent"), and ⌘Tab/⌘Space are exempt. The request asks Claudesk for the `focus` message that this needs. Keep the refusal, or only show a warning?
  - [x] P1.1 Read `../claudesk` (read-only) to confirm the facts the request cites: the `WorkspaceStatusUpdate` fields and the `display_state`/`displayStateFor` overlay funnel; the colour per display state (for WP6, and `[PRIOR: red-means-error-only]`); how the header's Clear and Restore buttons run `/clear` and `/session-restore`; the project picker component and how it's opened by ⌘⇧N; `Filmstrip.tsx`; how Claudesk knows it is the active app and which panel has focus.
  - [x] P1.2 Write the draft `workflow-system/outbox/2026-12-18-claudesk-companion-m5-companion-link.md`: frontmatter; Why (M5 status parity, focus-independent delivery, the M4 deferrals); the listener (tailnet always, Wi-Fi only on trusted networks keyed by gateway MAC + subnet, why not SSID, never `0.0.0.0`, closes on network change); mutual TLS 1.3 + pinned certs; the pairing sheet (QR payload fields, 2-min single-use code, "Pair this phone?" Confirm, Unpair confirms, one phone); protocol v1 verbatim (table, snake_case, `display_state` incl. the verify-human overlay, `focus.panel` values incl. the picker, the 16 KB cap, ping/pong, `req_id`/`result`); the divider; what "done" looks like (the WP3 stand-in's transcript as the conformance reference, the security check); what we ask back (ETA, anything they'd change, the palette); and the HID fallback, so Claudesk knows nothing it ships breaks M4.
  - [x] P1.3 Cite the outbox filename from `wbs.md` WP2.
  - [x] verify-auto
    — evidence: frontmatter parse (awk + grep -qx) → exit 0, keys `date from kind summary`, values ok
    — evidence: required headings + `focus {claudesk_active` + all 13 protocol message names grep'd → `structure miss=0`
  - [x] verify-self (runner subagent, 5/5 PASS, 2 CAPTURED)
    - [x] outbox draft exists; frontmatter exactly from/kind/date/summary — evidence: `test -f` → 0; awk slice → 4 keys, values match
    - [x] 7 section headings (grep -c = 1 each), focus row L62, all 13 message names present — evidence: grep -c per heading/message
    - [x] every cited Claudesk identifier is real — evidence: grep -rn in ../claudesk: WorkspaceStatusUpdate 99, display_state 17 (fn at status_broadcaster/mod.rs:724), displayStateFor 38 (workspaceStatus.ts:304), clearButton.ts:17 "/clear", skillButtons.ts:110 "/session-restore", ProjectPicker/PickerOverlay, Filmstrip.tsx, WindowEvent::Focused lib.rs:839, App.css dot hexes match; status DTOs snake_case (mod.rs:483). Note: 4 unrelated command DTOs are camelCase; the draft names none.
    - [x] hygiene: 0 real-name hits beyond the 2 convention-required repo paths (from:, reply address) — evidence: runtime scan, counts only
    - [x] ../claudesk untouched — evidence: `git status --porcelain` empty, cmp with pre-phase snapshot → UNCHANGED
    - [x] align: request as a whole — evidence: 94 lines; sections Why / Transport / Authentication & pairing / Protocol v1 / divider / done / ask back
    - [x] align: (decision) focus-aware refusal vs warning — evidence: draft L62 defines `focus {claudesk_active, workspace_id?, panel}`; the refuse/warn choice is phone-side only
    - [x] re-verify after the F12 fix (fresh runner, 5/5 PASS) — evidence: frontmatter 4 keys; all 15 messages incl. `terminal_input`, `activate`; rule L26, shortcut exception L28, `focus` information-only L64, no fallback wording; Claudesk identifiers all present; Claudesk already writes to a session's PTY directly (`cc_input` / `cc_inject` → `inject_bytes`, cc_session/commands.rs L268/L313/L346; the clear button uses it), so `terminal_input` reuses an existing path; hygiene 0 beyond the 2 convention paths; ../claudesk untouched
    - [x] align: revised decision — evidence: draft L26, L28, L64, L65 (`focus_workspace` still brings Claudesk to the front), L70, L71
  - [x] verify-human
    - [x] P1.verify-human.1: the request as a whole — operator 2026-12-18: "ok"
    - [x] P1.verify-human.2: Companion keys and macOS focus — operator 2026-12-18, after two corrections:
      1. "Companion talks to Claudesk, not the OS" (rule + Focus Claudesk key + shortcut-row exception; prior recorded);
      2. keys aren't terminal-only: they go to whatever is focused inside the workspace, the CC terminal (left) or the Prompt editor (right), since tokens are typed into the Prompt while dictating (`terminal_input` → `keys`; `deliver_text` focuses the Prompt inside Claudesk); and an agent tile does bring Claudesk to the front.
      "Everything else sounds good." Applied to the draft, arch, WBS and CLAUDE.md. Inline re-check: all 15 messages present, no stale `terminal_input`, hygiene 0, ../claudesk untouched.
  - [x] verify-codify — no new test: the deliverable is a one-off cross-workspace message, not code; its checks (structure, cited Claudesk names, hygiene, ../claudesk untouched) ran in verify-auto/verify-self
    Test scope: nearby — not the last phase; the phase touched docs only (outbox draft, arch/wbs/roadmap/CLAUDE.md/design-priors), no code or scripts, so the nearby set is empty (full suite: verify-auto.sh 53s + test-check-probes.sh 252s, runtimes.md)

- [x] Phase 2: Send — copy the approved draft into Claudesk's inbox
  **Observable outcomes:**
  - CLI (state-changing, writes ONE file outside this repo, approved at Phase 1 verify-human): `cmp workflow-system/outbox/2026-12-18-claudesk-companion-m5-companion-link.md ../claudesk/workflow-system/inbox/2026-12-18-claudesk-companion-m5-companion-link.md` exits 0.
  - CLI: `git -C ../claudesk status --porcelain` differs from the pre-send snapshot by exactly one line, `?? workflow-system/inbox/2026-12-18-claudesk-companion-m5-companion-link.md`. No `git add`/commit in `../claudesk`.
  **Alignment questions:**
  - none
  - [x] P2.1 Snapshot `git -C ../claudesk status --porcelain`, copy the file (never overwrite; `-2` suffix if the name exists), and snapshot again. — done: `cmp` ok; status diff = exactly `?? workflow-system/inbox/2026-12-18-claudesk-companion-m5-companion-link.md`
  - [x] P2.2 Mark WBS WP2's tasks done and note "sent 2026-12-18" in `wbs.md`.
  - [x] verify-auto
    — evidence: `cmp outbox inbox` → exit 0 (identical)
    — evidence: `git -C ../claudesk status --porcelain` → one line `?? workflow-system/inbox/2026-12-18-claudesk-companion-m5-companion-link.md` (pre-send snapshot empty); nothing staged or committed in ../claudesk
  - [x] verify-self (runner subagent, 2/2 PASS)
    - [x] inbox copy byte-identical — evidence: `cmp outbox inbox` → exit 0 (12833 bytes)
    - [x] ../claudesk changed by exactly one untracked file, nothing staged or committed — evidence: diff vs pre-send snapshot → `?? workflow-system/inbox/2026-12-18-claudesk-companion-m5-companion-link.md`; HEAD 14ec5af unchanged; `git diff --cached --name-only` empty
  - [x] verify-human — zero admissible leaves (F11); the content was approved at P1 verify-human
  - [x] verify-codify — no new product test (the send is a one-off); one existing self-test repaired (see Test Triage)
    Test scope: full — last phase
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0 ("verify-auto: OK"); `bash probes/test-check-probes.sh` → first run 84/85 (wp5-p2 INTERNET case: obsolete prose-anchored fixture, triaged + fixed), re-run → "85 passed, 0 failed", 257s

## Current Node
- **Path:** Feature > refactor (F40) → finalize next
- **Active scope:** refactor of the review-quality findings: CRITICAL wbs 6.2; MAJOR wbs 4.5, CLAUDE.md `link/` line, runtimes verify-auto timeout, this Current Node; MINORs (triage attribution, Problem Statement name, fixture anchor, research.md note, WBS 9.1 ordering follow-up, diagram)
- **Blocked:** none
- **Unvisited:** feature-finalize
- **Open discoveries:** the Claudesk request is sent; WP9 waits on Claudesk's reply. Ship 43b08e7.

## Code-Quality Review — m5-wp2-claudesk-link-request (2026-12-18, ship 43b08e7)

**Counts:** 1 CRITICAL, 4 MAJOR, 6 MINOR → F40 (refactor). The full reviewer output is summarized here.

### Strengths
- The correction is propagated in one pass. The superseded prior is kept with a pointer. The outbox request is self-contained and grounded in real Claudesk identifiers. The cross-workspace send has before/after snapshots. The fixture repair is explained.

### Issues
**CRITICAL**
- [wbs.md 6.2] "Link down → M4's slot tiles" (an HID ⌘⇧N fallback) contradicts arch and the new prior; it also cites `displayStateFor` instead of the `App.css` palette.

**MAJOR**
- [wbs.md 4.5] The strip text "Link: off — keys go over Bluetooth" should be "Claudesk link: off".
- [CLAUDE.md Project Structure] The `link/` line still says "the link/HID router".
- [runtimes.md] The verify-auto timeout dropped to 63000 on one 2 s warm run. The cold-run note and `zsh -lc` hint were lost, and the assembleRelease note now points at nothing.
- [WIP Current Node] It still said Phase 1 / Unvisited Phase 2 when the review read it. The ship edit only appended a line.

**MINOR**
- [WIP Test Triage / LATE-REGRESSION] The rewording came from the product-arch commit (1c20055), not from WP2 Phase 1.
- [WIP Problem Statement] It still names `terminal_input`, which was renamed to `keys`.
- [test-check-probes.sh] The "planted nothing" diagnostic isn't counted. An append would be anchor-free.
- [research.md] "HID typing stays the fallback" has no superseded note.
- [outbox request] It doesn't say whether `keys` is ordered with in-flight `deliver_text` calls (the request is already sent: follow-up note).
- [wbs.md dependency diagram] The connector column is misaligned.

### Assessment
The deliverable is accurate and grounded. Three build-facing lines still describe the rejected design, and the bookkeeping slipped. Fix them before WP4/WP6 start.

**Refactor (2026-12-18):** all fixed except the outbox ordering MINOR, which is now WBS 9.1's follow-up with Claudesk, since the request is already sent.

### If you disagree
Mark a finding `[DISMISSED]` here before finalize archives the WIP.

## Test Triage — test-check-probes.sh "wp5-p2 INTERNET conditional on D1 again caught"
Classification: Obsolete test fixture. The test's intent (a doc making INTERNET conditional on D1 must be caught) is still valid, but its mutation is anchored to exact prose that Phase 1 reworded.
Confidence: high
Evidence: probes/test-check-probes.sh:131 seds `**\`INTERNET\` is forbidden through M4**` in a scratch arch.md, but the M5 product-arch commit (1c20055, before this feature) had changed that sentence to "was forbidden through M4", so the sed matched nothing, check-probes.sh correctly passed (exit 0), and the expect-1 case failed. The guard itself (check-probes.sh wp5-p2, its `unless (arch )?D1` grep) is unchanged and correct.
Action: plant the forbidden wording by inserting a line under `## Security model` (the same insertion style as case 4i's Open-decisions case), so the case no longer depends on the exact sentence; re-run the suite.

## Discoveries
[LATE-REGRESSION-2026-12-18] (before this feature: product-arch 1c20055, not Phase 1, per review) — test-check-probes.sh wp5-p2 "INTERNET conditional on D1 again caught" — the M5 arch rewording ("was forbidden through M4") orphaned the test's prose-anchored sed; fixed in Phase 2, made anchor-free (append + counted plant check) in refactor. Lesson: product-skill edits to arch.md/roadmap/CLAUDE.md can break check-probes.sh wp5-p2 pins; run `bash probes/test-check-probes.sh` after them.
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->

## Retrospect
- **What changed in our understanding:** Companion's whole relationship to the Mac changed at verify-human. The first draft treated the link as an add-on with HID as Companion's fallback, and "focus-aware refusals" as a safety net. The operator's rule is stronger: Companion never acts through macOS (shortcut row excepted), so focus stops mattering and the fallback disappears. Keys also aren't terminal-only: tokens go into the Prompt while dictating.
- **Assumptions that held:** writing the request into the outbox first and sending only after verify-human was right: the draft needed two corrections before it was sendable. Every Claudesk identifier the request cites was real, and Claudesk already has a PTY write path (`cc_inject`) for the keys.
- **Assumptions that were wrong:** that a refuse/warn choice was the question. The operator rejected the framing itself. Also, that the product docs were consistent after the first propagation pass: review-quality found three build-facing lines (WBS 6.2, WBS 4.5, CLAUDE.md `link/`) still describing the rejected design, and a self-test pinned to arch prose had broken at the earlier product-arch step.
- **Approach delta:** one extra back-loop (F12) at Phase 1 verify-human. The second correction was applied without a third verify-self run: the operator had approved "everything else", the rows changed were their dictation, and an inline structural re-check ran. Refactor fixed the review's CRITICAL/MAJORs, plus a self-test fixture that is now anchor-free.

**Closure:** Requester = operator — closure notice for self-record.
> **Feature complete:** M5 WP2, the Claudesk companion-link feature request, has been sent. It asks Claudesk for a paired, mutually authenticated listener so the phone controls Claudesk directly, never through macOS keystrokes. It's in `../claudesk/workflow-system/inbox/2026-12-18-claudesk-companion-m5-companion-link.md` (copy in `workflow-system/outbox/`); Claudesk's reply arrives in this repo's inbox.

