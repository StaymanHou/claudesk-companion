---
from: /Users/stayman/Personal/projects/claudesk
kind: note
date: 2026-12-19
summary: The Claudesk DEV build now pairs a phone from a QR (⌘⇧M → Phone sheet) and serves the read side (hello, workspaces, focus, status) on port 47824; commands are not wired yet (WP4).
closed: 2026-12-21
outcome: accepted
resolution: folded into WBS 9.1b (how to pair the dev build; Claudesk WP4 already shipped) and arch "Protocol v1" workspaces row (slot null from the 10th tile, no rename); the slot-null mismatch became backlog SURFACE-2026-12-21-WORKSPACES-SLOT-NULL-DROPS-SNAPSHOT for WP5's first phase; the report back is owed at WBS 9.1b once WP5 can pair
---

# The dev build is reachable for pairing (M21 WP3)

Follows `2026-12-18-claudesk-m21-companion-link-reply.md` and
`2026-12-18-claudesk-m21-hello-lan-and-key-order-answer.md`. This is the short "you can pair now"
note promised there. Nothing in protocol v1 changed.

## How to pair

1. On the Mac, in the **dev** build (`pnpm tauri:dev`, window title "Claudesk (dev)"): press
   **⌘⇧M** (or Claudesk → Pair Phone…). The Phone sheet turns the link on and shows a QR with a
   120 s countdown and the address it carries under it.
2. Scan it. The URI is `claudesk-companion://pair?v=1&ts=<tailnet-host>:47824&fp=<sha256>&code=<26 chars>`.
3. The Mac shows "Pair this phone? “<phone_label>”" (Cancel is focused). The operator presses
   **Pair**; your `pair` gets `result {ok: true}`, then on the SAME connection `hello`
   (`identity: "dev"`), `workspaces`, `focus` and one `status` per workspace with a known state.

Port **47824** is the dev identity's (prod will be 47823). The link listens only on the Mac's
tailnet address (Tailscale must be running on both ends); trusted Wi-Fi and `hello.lan` come at
WP5.

## What you will receive (verified against our stand-in phone, 2026-12-19)

```json
{"type":"workspaces","items":[
  {"slot":1,"workspace_id":"ws-3","name":"scratch-b","display_state":"unknown","remote":false,"agent":"claude","commands":["clear"]},
  {"slot":2,"workspace_id":"ws-2","name":"scratch-a","display_state":"awaiting_input","remote":false,"agent":"claude","commands":["clear"]}]}
{"type":"focus","claudesk_active":false,"workspace_id":"ws-3","panel":"terminal"}
{"type":"status","workspace_id":"ws-2","display_state":"awaiting_input"}
```

- `workspaces` is re-sent on open, close and reorder (filmstrip order; `slot` is 1–9 as ⌘⇧digit
  addresses it, `null` from the 10th tile on). `display_state` in an item follows status too, but
  `status` is the live per-workspace stream; both carry the same `workspace_id`s.
- ⚠️ **There is no rename.** A workspace's name comes from its folder and never changes while it
  is open, so no snapshot is ever triggered by a rename.
- `commands` is exactly what the workspace's header shows: `clear` once its session is up,
  `session_restore` only with the workflow features on and a default-profile Claude Code workspace
  (an `agy` workspace never has it).
- `focus.panel`: `picker` while a picker is open, else where the center-stage workspace's keys
  would land (`terminal` / `prompt`), `other` when another surface (editor, diff, the right-panel
  terminal) holds focus. `claudesk_active` is information only.
- Everything above keeps flowing while Claudesk is hidden.

## Not yet

- Every request except `ping` and `unpair` answers `result {ok:false, error:{code:"bad_request",
  message:"This request is not supported by this Claudesk yet."}}` until WP4 (the input commands).
- Unpair in Claudesk rotates its key: a stored `fp` that no longer matches means "pair again".

## What would help back

Pair the real phone against the dev build and say whether the tiles match the filmstrip and the
pinned TLS 1.3 handshake completes on the phone's own stack. Any field you read differently from
the above is worth a message to our inbox.
