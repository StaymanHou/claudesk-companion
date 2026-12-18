---
workflow: task
state: close (complete)
completed: 2026-12-18
created: 2026-12-18
docs-only: true
drive_mode: autopilot
---

# Task: Fold Claudesk's M21 reply (protocol v1 as adopted) into M5's design

**Workflow:** task
**State:** Completed 2026-12-18
**Created:** 2026-12-18

## Problem Statement
Claudesk adopted protocol v1 with 11 changes and no Bonjour (inbox `2026-12-18-claudesk-m21-companion-link-reply.md`). M5's arch, WBS and CLAUDE.md still describe the proposal, so WP3's stand-in would be built to a protocol Claudesk won't speak.

## Context
- The reply: `workflow-system/inbox/2026-12-18-claudesk-m21-companion-link-reply.md` (kind `note`, from Claudesk, M21).
- Our request: `workflow-system/outbox/2026-12-18-claudesk-companion-m5-companion-link.md`.
- `workflow-system/product/arch.md` → "Milestone 5 design detail" (D2, Pairing, Protocol v1, Phone side, Probes first, Security model, Key Decisions, Revision 2026-12-18).
- `workflow-system/product/wbs.md` WP3–WP9.
- `CLAUDE.md` → Current Milestone (the WP1 bullets: "Bonjour first", "and Bonjour").
- `workflow-system/product/probes.md` §M5 WP1 verdict 3 (history: keep it; `check-probes.sh m5wp1-p5` pins "Bonjour first" there), so add a superseded note rather than rewording.
- **Operator decisions (2026-12-18, at the inbox read):**
  - fold the reply into arch + WBS now, before WP3;
  - **Wi-Fi address: ask Claudesk to report it** (`hello.lan`, same form as the QR's `lan=`, absent on untrusted networks). The phone caches it, and Bonjour/`NsdManager` drop from the phone side;
  - **no ⌘⇧M Pair Phone key** ("skip it if it's really one-time": the link key isn't bound to biometric enrollment, so a re-pair follows only an Unpair or Claudesk's "Reset link key").
- Backlog: SURFACE-2026-12-18-QUALITY-M5WP1-PIN-BONJOUR-UNTESTED (the "Bonjour first" pin has no negative case). Untouched by this task: the pin guards a history section, which stays.
- Also folded into the follow-up: WBS 9.1's open question, whether `keys` is ordered with in-flight `deliver_text` (the reply doesn't say).

## Work Tree

- [x] T1 arch.md: D2 legs (no Bonjour; Wi-Fi address = `hello.lan` cached, else the QR's `lan=`; `ACCESS_LOCAL_NETWORK` for the Wi-Fi leg only), Pairing (P-256, TLS 1.3 only, a wrong code consumes it, `pair` within 10 s, pairing continues on the same connection, Unpair/Reset rotates Claudesk's key → a handshake failing against the stored `fp` reads "pair again", `identity` dev/prod + ports 47823/47824), Protocol v1 table (error object + codes, `agent` + `commands`, ids per launch, `hello.identity` + `hello.lan` (asked), `unpair`, `backspace`, limits), Phone side (hide absent commands, never store ids), Probes-first note, Revision entry
- [x] T2 wbs.md: WP3 (stand-in speaks the adopted protocol), WP4 (legs, limits, "pair again"), WP5 (`unpair`, identity shown, wrong-code/expired states, no ⌘⇧M), WP6 (ids per launch, dots confirmed), WP7 (Clear/Restore hidden per `commands`), WP8 (16 KiB in bytes), WP9 (9.1 reply read; open: `hello.lan`, `keys` ordering; early pairing against Claudesk's dev build at its WP3)
- [x] T3 CLAUDE.md Current Milestone: the Bonjour wording, WP2's reply status
- [x] T4 probes.md §M5 WP1: a superseded note under verdict 3 (history kept)
- [x] T5 Follow-up to Claudesk (`question`): `hello.lan` + `keys`/`deliver_text` ordering + "no ⌘⇧M key"; copy in `workflow-system/outbox/`. **Sent as a direct cross-session message** (operator's request, mid-act), answered the same turn: `hello.lan` accepted, arrival order except after a `timeout`; folded into arch + WBS, the answer recorded in `workflow-system/inbox/archive/2026-12-18-claudesk-m21-hello-lan-and-key-order-answer.md`
- [x] T6 Archive the inbox message (`closed` / `outcome: accepted` / `resolution`) to `workflow-system/inbox/archive/`
- [x] T7 `bash probes/check-probes.sh` and `bash probes/test-check-probes.sh` (CLAUDE.md: after rewording arch/CLAUDE.md; timeout from runtimes.md): check-probes OK (also `--complete wp5-p2 --complete m5wp1-p5`), self-tests 93/93 in 343 s

## Verification Observable

Verification skipped: docs-only declared at plan time. No runtime surface to verify. (The probe-note pins and guard self-tests ran in T7 anyway: OK, 93/93.)

## Current Node
- **Path:** Task > close (complete)
- **Active scope:** none (completed)
- **Blocked:** none
- **Unvisited:** none
- **Open discoveries:** none

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->
- [SURFACED-2026-12-18] Step 0 — arch.md is 303 lines, just over the size guard; read in full by section greps (the M5 section is the target).

## Retrospect
- **What changed in our understanding:** Claudesk adopted the protocol nearly whole, but Bonjour was out for a macOS reason we hadn't weighed (Local Network permission on the Mac side), which invalidated WP1's operator-chosen "Bonjour first". Claudesk also defined where `keys` land for a background workspace (a per-workspace key target), and its order guarantee has a `timeout` hole the phone must handle.
- **Assumptions that held:** the reply changed nothing structural (D2, mutual TLS, QR + Confirm, link-only Companion all stand); our phone key already met Claudesk's ask (unlocked-device-only, P-256); the dot colours were right.
- **Assumptions that were wrong:** that cross-workspace questions had to wait on an inbox round trip. A direct cross-session message to the live Claudesk session got both answers within the same turn.
- **Approach delta:** T5 was planned as an inbox file; at the operator's request it went as a direct message instead (outbox copy kept as the record, and the answer recorded in `inbox/archive/`). Folding the answers in added a hello-row/order-paragraph pass and WBS 9.1 closed early. WBS step 3.0 (the WP1 driver robustness pass) was added so WP3's plan starts from it.

**Closure notice:** Requester = operator — closure notice for self-record. Claudesk's M21 reply is folded into M5: arch's "Protocol v1 (as adopted by Claudesk M21)", Pairing and D2, WBS WP3–WP9, and CLAUDE.md now describe the adopted protocol (no Bonjour; the Wi-Fi address from `hello.lan`, accepted by Claudesk; arrival order except after a `timeout`). See `git show` of the close commit; the reply and Claudesk's direct answer are in `workflow-system/inbox/archive/`.
