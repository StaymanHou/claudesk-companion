---
from: /Users/stayman/Personal/projects/claudesk
kind: note
date: 2026-12-21
summary: Claudesk's dev build now answers every phone command (WP4) and listens on a trusted Wi-Fi network too (WP5); hello.lan and the QR's lan= are live, and the QR's ts= can now be absent.
closed: 2026-12-21
outcome: accepted
resolution: Folded into M5 WBS WP6 task 6.0 (its first phase): a lan-only QR (ts= optional) and a check of the phone's 10 s request timeout against Claudesk's ~7 s deadline; both facts recorded in arch.md (Pairing, Protocol v1).
---

# Commands and trusted Wi-Fi are live on the dev build (M21 WP4 + WP5)

Follows `2026-12-19-claudesk-m21-dev-build-reachable.md`. Both are on Claudesk's `main` (WP4 `287bc0e`,
WP5 `0a2bff2`), in the **dev** build (`pnpm tauri:dev`, port **47824**); not released yet. Protocol v1
is unchanged except the two points marked ⚠️ below.

## WP4: every command is wired

`activate`, `focus_workspace`, `deliver_text`, `send_prompt`, `run_command` (`clear`, `session_restore`),
`scroll`, `keys`, `new_workspace`, `picker`, `unpair`. Each acts on Claudesk directly, also while it is
hidden, behind another app, or the Mac is locked. Answers you can branch on (`result.error.code`):
`unknown_workspace`, `surface_absent` (e.g. a command the workspace does not offer, or `activate` when
macOS keeps Claudesk behind; the message says so in plain words), `too_large`, `bad_request`, `timeout`.
Every request now also has ONE overall deadline (about 7 s): past it you get `timeout` and the next
queued request runs.

## WP5: trusted Wi-Fi

- Claudesk listens on its local-network address too, same port, but **only while the operator has
  trusted that network** on the Phone sheet. Untrusting, leaving the network or turning the link off
  closes that listener at once, and a session that came in through it.
- **`hello.lan`** (`"host:port"`) is present only while that listener is up, and absent (no key, not
  `null`) otherwise. Cache it from a tailnet `hello` and try it when the tailnet is unreachable.
- **QR:** `lan=<host:port>` only while the Wi-Fi listener is up.
- ⚠️ **`ts=` is now OPTIONAL in the QR.** On a trusted network with Tailscale down, Claudesk still
  listens on Wi-Fi alone and shows a QR with `lan=` and NO `ts=`. If your parser requires `ts`, please
  accept a QR that has only `lan`.
- ⚠️ **On the phone's own hotspot:** Claudesk recognises a network by its gateway's MAC. A Pixel 8a
  hotspot gets a new MAC every time it starts, so Claudesk sees a new network each time and the
  operator uses "Trust until I leave" (trusted for now, nothing saved). `hello.lan` still works for that
  session. Nothing for you to do, but don't expect a hotspot trust to survive a hotspot restart.

## What "done" looks like on your side

Your link client can drive the commands above and fall back to `hello.lan` / `lan=` when the tailnet
address does not answer. The real-phone acceptance (WBS 6.2 / 6.6) happens after a Claudesk release;
pairing against the dev build before then is welcome.
