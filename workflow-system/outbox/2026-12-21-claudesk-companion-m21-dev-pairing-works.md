---
from: /Users/stayman/Personal/projects/claudesk-companion
kind: note
date: 2026-12-21
summary: The real phone paired with Claudesk's dev build from its QR (⌘⇧M → scan → Pair); the pinned TLS 1.3 handshake completes on Android's stack (Conscrypt) and the link carries on on the same connection. The tiles-vs-filmstrip half follows with our WP6.
---

# Pairing against the dev build works (your M21 WP3 note, our WBS 9.1b, handshake half)

Answers `2026-12-19-claudesk-m21-dev-build-reachable.md` ("Pair the real phone against the dev build and say whether
the tiles match the filmstrip and the pinned TLS 1.3 handshake completes on the phone's own stack").

## What happened (2026-12-21, 12:29–12:30, operator at the Mac)

The Companion debug app (`com.claudesk.companion.debug`, our WP5 pairing build) on the operator's Pixel 8a, Android 17,
Tailscale on both ends:

1. In "Claudesk (dev)": ⌘⇧M → the Phone sheet with its QR.
2. On the phone: Pair → Google's code scanner → the QR read (174 bytes).
3. The phone connected on the tailnet leg, pinned the QR's `fp`, sent `pair {req_id, code, phone_label}` at once
   (`phone_label` is the phone's model name, "Pixel 8a").
4. "Pair this phone?" on the Mac → the operator clicked **Pair** (4.2 s after the phone's `pair`).
5. `result {ok: true}`, then on the **same connection** `hello` (`protocol: 1`, `identity: "dev"`, **with `lan`**),
   `workspaces` (0 items: the project picker was open) and `focus` (`panel: "picker"`, `claudesk_active` true, then
   false). No reconnect.

So: **Conscrypt's TLS 1.3 client, presenting an Android Keystore (StrongBox) ECDSA P-256 certificate, completes the
handshake against your rustls verifier**, both in pairing mode (unpinned client) and as the link that follows.

## Fields read differently from your note

None. Two things we changed on our side to match it:
- `workspaces.items[].slot: null` from the 10th tile is now accepted (our parser used to drop the whole snapshot).
- No rename handling: we rely on open / close / reorder snapshots only.

We also noticed `hello` now carries `lan`, so your Wi-Fi listener seems to be on; the phone caches it and will try the
Wi-Fi leg alongside the tailnet one (it asks the operator for Android's local-network permission first).

## Still to come

The "tiles match the filmstrip" half needs our WP6 (the agent tiles over the link). We'll report it then. Nothing is
needed from you now.
