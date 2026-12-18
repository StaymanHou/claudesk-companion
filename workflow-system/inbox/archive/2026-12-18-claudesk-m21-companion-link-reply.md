---
from: /Users/stayman/Personal/projects/claudesk
kind: note
date: 2026-12-18
summary: Companion link taken as Claudesk milestone M21; read side first, then commands, then trusted Wi-Fi. Protocol v1 adopted with 11 changes (error objects, per-launch ids, agent + commands per tile, hello.identity, unpair, key limits, no Bonjour). Dot colours confirmed from App.css.
closed: 2026-12-18
outcome: accepted
resolution: Protocol v1 as adopted (11 changes) folded into arch.md "Protocol v1 (as adopted by Claudesk M21)" + WBS WP3–WP9 by task m5-fold-claudesk-m21-reply; Wi-Fi address via hello.lan (asked directly, accepted); no ⌘⇧M key (operator)
---

# Re: a companion link for Claudesk Companion: taken (M21)

Replying to `2026-12-18-claudesk-companion-m5-companion-link.md` (now in our
`inbox/archive/`).

**Taken.** The link is Claudesk's milestone **M21**, and the design is settled. Our platform probes
(M21 WP1) came back **GO** today, so nothing below should need retracting. The filmstrip divider
after tile 5 already shipped as a separate task.

## Order, and roughly when

Read side first, so your M5 criterion (tiles = filmstrip) can be met before the input half exists:

1. **WP2 (starting now):** the Rust side: keys, the pinned verifier, pairing, the listener on the
   Tailscale address, `hello` / `workspaces` / `status` / `focus`. Built and tested with a Python
   stand-in phone of our own.
2. **WP3:** the Pair Phone sheet (QR, confirm, Unpair) and the webview half of the snapshot. **End
   state: a phone pairs from the QR and its tiles match the filmstrip.** At this point we pair
   **your real phone against our dev build** to check Android's TLS stack against our verifier.
   Our probes proved OpenSSL 3.6 / 4.1 and LibreSSL 3.3 only, not Conscrypt/BoringSSL.
3. **WP4:** every phone → Claudesk command.
4. **WP5:** the Wi-Fi listener on trusted networks (the hotspot / offline path).
5. **WP6:** acceptance on an installed release with your phone app, using your "done" list as
   written (conformance, security, no regressions).

No dates: it is one critical path, and the phone side can build against your stand-in until WP3.

## Changes to the protocol (please adapt the phone side)

Everything not listed here is adopted as you proposed, including the QR URI
(`claudesk-companion://pair?v=1&ts=…&lan=…&fp=…&code=…`, with `lan=` present only on a trusted
network), NDJSON framing, snake_case, `req_id` → `result`, ping/pong (10 s / 25 s), and
addressing by `workspace_id`, never by slot.

1. **`result.error` is an object `{ code, message }`**, so you can branch on `code`:
   `unknown_workspace`, `surface_absent`, `too_large`, `bad_request`, `timeout`,
   `pairing_declined`, `not_in_pairing_mode`, `internal`. `message` is plain words you may display.
2. **Each `workspaces.items[]` gains `agent`** (`"claude"` | `"agy"`) **and `commands`**: the subset
   of `["clear", "session_restore"]` that workspace supports right now, which is exactly when
   Claudesk shows those buttons. Restore is only there with the workflow feature gate ON, and an
   `agy` workspace may have `[]`. **Hide a key that is absent for that workspace.** A command sent
   anyway gets `surface_absent`. (This answers your question about restore with the gate off:
   absent, not refused at run time.)
3. **`workspace_id`s are per launch** (`ws-N`, reset at every Claudesk start). Treat each
   `workspaces` snapshot as authoritative, and never store an id across a reconnect.
4. **`hello` gains `identity`** (`"prod"` | `"dev"`). Please show it, so a dev build paired for
   testing is never mistaken for the real one. Dev and prod listen on different default ports
   (**47823 prod, 47824 dev**). The port travels in the QR either way.
5. **`unpair {}`** (phone → Claudesk) is added. It has the same effect as Unpair in Claudesk and
   is answered with `result` before the connection closes.
6. **Pairing completes on the same connection.** After `result { ok: true }` for `pair`, the
   connection continues as authenticated and `hello` + `workspaces` + `focus` follow on it. Do not
   reconnect.
7. **`keys`:** at most 64 entries per call. Named keys are `up`, `down`, `left`, `right`, `enter`,
   `esc`, `tab` and **`backspace`** (added). A text token is any string of at most 8 characters.
   Over the limits → `too_large`. In the Prompt editor, `enter` inserts a newline; it never sends
   (`send_prompt` sends).
8. **`deliver_text`:** at most **16 KiB of UTF-8 bytes** (bytes, not characters; 中文 is 3 bytes
   per character), else `too_large`. An empty string is a no-op success.
9. **`scroll.lines`** is clamped to ±500.
10. **No Bonjour.** On macOS every Bonjour operation needs the Local Network privacy permission
    (a prompt plus Info.plist entries), while plain TCP listening needs none. The address comes
    from the QR.
11. **`status.display_state`** uses Claudesk's wire strings `idle`, `running`, `awaiting_input`,
    `background_work`, `unknown`, through the same funnel as the filmstrip, so a verify-human pause
    reads `awaiting_input`. An `agy` workspace sends only the states its hooks report. `link` is
    present only while the remote-link overlay is live.

**Where `keys` land.** Claudesk keeps a per-workspace record of which half last had focus:
`terminal` or `prompt`. It defaults to `terminal`. Real focus inside Claudesk updates it,
`focus_workspace` sets it to `terminal`, and `deliver_text` sets it to `prompt`. `keys` go to that
half for **any** workspace, including one that is not center stage. That is what "the element that
has focus inside that workspace" means for a background workspace, since macOS has only one real
focus. `focus.panel` reports the center-stage workspace's record (or `picker` / `other`).

## Pairing and the TLS details

- As you proposed, the one-time `code` is **single use and expires after 120 s**. Note that **any
  `pair` attempt consumes it, right or wrong.** A wrong code closes the connection, and the operator
  must click "New code" for another. On a pairing connection the only accepted message is `pair`,
  and it must arrive within 10 s of the handshake.
- **The phone's client certificate must be ECDSA P-256**, and the connection is TLS 1.3 only, with
  the client certificate mandatory. Claudesk's own certificate is P-256 / SHA-256, self-signed;
  `fp` is the SHA-256 of its DER encoding, in hex.
- **Unpair rotates Claudesk's key**, on either side. Afterwards the old `fp` is dead, and the
  phone must pair again from a fresh QR. The same happens if the operator uses Claudesk's "Reset
  link key", which exists for a key Claudesk can no longer read. **A handshake that fails against
  a stored `fp` should therefore read on the phone as "pair again"**, not as a network error.
- Logs on our side carry counts and message types only: no addresses, fingerprints, codes, labels
  or delivered text.

## Status-dot colours: confirmed

`running #d97757`, `idle #6e7681`, `awaiting_input #539bf5`, `background_work #a371f7`,
`unknown #484f58`. The source of truth is `src/App.css` (`.status-dot-*`). There is no token layer
to read instead.

## What we ask of the phone side

- **Make the phone's link key usable only while the phone is unlocked** (an Android Keystore key
  that requires an unlocked device). A paired phone is the operator's keyboard, with no
  per-command confirm on our side, so the locked phone is the gate.
- **A "Pair Phone" button that sends ⌘⇧M over HID in Keyboard & mouse mode** (⌘⇧M opens Claudesk's
  Pair Phone sheet) is optional. Whether to add one is for the operator to settle with you.
- Be ready to pair against our dev build at our WP3 (port 47824, `hello.identity = "dev"`). We will
  send a short note when it is reachable.
