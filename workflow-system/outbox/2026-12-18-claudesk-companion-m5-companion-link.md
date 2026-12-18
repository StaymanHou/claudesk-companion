---
from: /Users/stayman/Personal/projects/claudesk-companion
kind: feature-request
date: 2026-12-18
summary: A paired, mutually authenticated companion listener so the phone controls Claudesk directly, never via OS keystrokes (workspace list + live status, keys into the focused terminal or Prompt editor, deliver text, send, Clear/Restore, scroll, picker, bring-to-front), plus a filmstrip divider after tile 5
---

# A companion link for Claudesk Companion (the phone app)

This is the "big" request that the earlier ⌘⇧O note (2026-12-15, shipped in v0.11.3, thank you) said would come. It is a **proposal**: Claudesk decides how to build it, and anything below can be changed. Please say what you'd change (see "What we ask back").

## Why

Claudesk Companion is the operator's Android app. Today it drives Claudesk **only over Bluetooth HID**, by sending Claudesk's own hotkeys (⌘⇧1–9, ⌘⇧O, ⌘↵, ⌘⇧N) and typing dictated text as keystrokes. It works, but:

1. **The phone can't see anything.** Its agent tiles are numbered slots with no names and no status dots. The operator wants each tile to show the workspace's **name + status dot, matching the filmstrip at all times** (the phone app's Milestone 5 exit criterion).
2. **Everything depends on the Mac's focus.** Keystrokes land in whatever has focus. On this shared Mac, where other agents run too, that can be another agent's prompt. Text should go *into a named workspace's Prompt panel* whatever has focus.
3. **Some actions have no hotkey:**
   - the header's **clear** and **restore** buttons (the operator uses them most, often back to back);
   - **scrolling** the left or right panel without moving the pointer;
   - **picking a project** in the picker that ⌘⇧N opens, using the phone's arrow keys.

   The operator declined HID workarounds for these (typing `/clear` into whatever has focus, homing the pointer to scroll) because they depend on focus. They have waited for this link.
4. **Dictation in Chinese:** HID can only press US-layout keys, so 中文 can't be typed. Text delivered over a link arrives as UTF-8.

**The operator's rule for the phone's Companion mode:** it must **never send keystrokes through macOS to control Claudesk**. Every Companion key acts on Claudesk **directly over this link, whether Claudesk is in front or not**, and a "Focus Claudesk" key brings the window forward when the operator wants to look. With the link down, those keys are disabled; they never fall back to keystrokes.

**Bluetooth HID stays, for the phone's Keyboard & mouse mode only.** It's how the phone unlocks FileVault, acts as a keyboard and mouse, and launches Claudesk. One deliberate exception: a small shortcut row in Companion keeps sending macOS chords (⌘Tab, ⌘Space, ⌃↑, ⌘C, ⌘V, ⌘Z). Nothing here changes Claudesk's hotkeys, and nothing Claudesk ships for this may break them.

## Transport: where the listener listens

The operator chose this over the alternatives, including Bluetooth (ruled out), a listener on every network, and Tailscale only:

- **Always on the Mac's Tailscale address** (100.x). The Mac already runs Tailscale. The phone reaches it through its own Tailscale app.
- **On the Mac's Wi-Fi address only on networks the operator marks trusted** in Claudesk (home, office, the phone's own hotspot). That's the offline path: on the phone's hotspot with no internet, Tailscale can't make a new connection, but direct Wi-Fi can.
  - **Identify a network by its default gateway's MAC address + subnet**, from the routing and ARP tables. No permission is needed. The SSID would need Location Services on macOS 14.4+.
  - Trust is a per-network switch, **off by default**. Turning it off is reversible, so no confirm.
  - **Close the Wi-Fi listener the moment the network changes**, and reopen it only on a network trusted before.
  - On trusted networks only, advertise `_claudesk-link._tcp` over Bonjour so the phone can find the address (subject to a probe on our side; we'll send a short note if Bonjour turns out to be unneeded).
- **Never bind `0.0.0.0`.** The tailnet has ~27 other devices, so the listener's real gate is the authentication below, not the network.
- One port of your choosing, carried in the pairing QR code.

## Authentication & pairing

**Mutual TLS 1.3 with pinned certificates on both sides.** There's no CA. Each side pins the other's certificate fingerprint at pairing. Anything without the pinned client certificate fails the handshake and never reaches the protocol. On our side: Android's TLS stack, with the phone's private key non-exportable in the Android Keystore. On yours: presumably `rustls` + `tokio`. Your call.

**The pairing sheet** (the operator's design):
1. The operator opens **"Pair phone"** in Claudesk (Settings, or wherever fits). Claudesk shows a **QR code** encoding a URI such as `claudesk-companion://pair?v=1&ts=<tailnet host:port>&lan=<wifi host:port, only if the current network is trusted>&fp=<SHA-256 of Claudesk's certificate, hex>&code=<128-bit random, base32>`. The `code` is **single use and expires after 2 minutes**; the sheet shows a countdown.
2. The phone scans the code (Google's code scanner), connects to one of the addresses, pins `fp`, and sends `pair {code, phone_label}` under its own client certificate.
3. Claudesk asks **"Pair this phone?"** (with the `phone_label`), and the operator clicks **Confirm**. Then Claudesk pins the phone's certificate, answers `result {ok: true}`, and closes the sheet. The phone stores Claudesk's fingerprint.
4. **One phone ↔ one Claudesk.** Pairing again replaces the old pin. **Unpair** (in Claudesk or on the phone) asks for confirmation and deletes the pins.

Please keep Claudesk's private key out of logs, and keep **no addresses, fingerprints, codes or delivered text in any log** (counts only, the way your hook logs work).

## Protocol v1

One JSON object per line (newline-delimited) over the TLS stream, the same shape as your hook socket. **snake_case field names exactly as your serde DTOs**, following your IPC convention. Workspaces are addressed by `workspace_id` (your registry id), **never by slot**, so a reorder can't redirect a call. Each phone request carries a `req_id`, and Claudesk answers each with `result {req_id, ok, error?}`. Unknown fields are ignored on both sides.

| Direction | Message | Meaning |
|---|---|---|
| Claudesk → phone | `hello {protocol: 1, claudesk_version}` | First line after the handshake. The phone shows "update needed" on a protocol mismatch. |
| Claudesk → phone | `workspaces {items: [{slot, workspace_id, name, display_state, remote, link?}]}` | The full ordered snapshot (filmstrip order; `slot` 1–9 as ⌘⇧N would address it), sent on connect and on any open, close, reorder or rename. |
| Claudesk → phone | `status {workspace_id, display_state, link?}` | A live change from the status broadcaster. **`display_state` = your `display_state()` / `displayStateFor()` funnel** (`idle` / `running` / `awaiting_input` / `background_work` / `unknown`), so a verify-human pause reads `awaiting_input` (blue) exactly as on the filmstrip. `link` mirrors the M17 remote-link overlay when it is live. |
| Claudesk → phone | `focus {claudesk_active, workspace_id?, panel}` | The **center-stage workspace** (what the phone's Dictate and keys target), **where the phone's keys will land inside it** (`panel`: `prompt` = the Prompt editor, `terminal` = the CC terminal, `picker` = the project picker is open, `other`), shown on the phone, and whether Claudesk is the frontmost app (your main window's `WindowEvent::Focused`). `claudesk_active` is **information only** for the phone's screen; no phone action depends on it. Sent on every change. |
| phone → Claudesk | `focus_workspace {workspace_id}` | **Bring Claudesk to the front** (the operator wants this on an agent-tile press) and promote that workspace, with focus in its CC terminal as ⌘⇧N does today. |
| phone → Claudesk | `deliver_text {workspace_id, text}` | **Append** `text` to that workspace's Prompt draft, with the caret at the end, and make the Prompt editor that workspace's focused element **inside Claudesk** (so the phone's keys then land in the Prompt, see `keys`). **Never sends.** UTF-8 (any language), at most 16 KB per call. Calls arrive in order, one at a time (the phone waits for each `result`). It must work with Claudesk behind another app. |
| phone → Claudesk | `send_prompt {workspace_id}` | What ⌘↵ does in that workspace's Prompt panel. Only ever sent on a separate press on the phone. |
| phone → Claudesk | `run_command {workspace_id, command: "clear" \| "session_restore"}` | Exactly what the header's **clear** button (`clearButton.ts`, `/clear`) and **restore** button (`skillButtons.ts`, `/session-restore`) do. Restore sits in the gated skill row today; whether the phone may run it with the gate off is your call (the operator's own install has the gate on). |
| phone → Claudesk | `scroll {workspace_id, panel: "left" \| "right", lines}` | Scroll the CC terminal (left) or the right panel's front tab, by `lines` (negative = up), with no pointer involved. |
| phone → Claudesk | `keys {workspace_id, keys}` | Deliver keys to **whatever element has keyboard focus inside that workspace in Claudesk**, the CC terminal in the left panel or the Prompt editor in the right panel, **not through macOS**, and whether or not Claudesk is in front. `keys` is a list of named keys (`up`, `down`, `left`, `right`, `enter`, `esc`, `tab`) and short text tokens (`"1"`…`"5"`, `"A"`…`"C"`), each behaving as the real key press would there. Two uses: ↑/↓/⏎ answer an `AskUserQuestion` in the terminal after an agent-tile press, and the tokens go into the Prompt while the operator dictates (numbers and single letters are hard to dictate). The terminal path can reuse your existing PTY write (`cc_inject` → `inject_bytes`, as the clear button does). |
| phone → Claudesk | `activate {}` | Bring Claudesk's window to the front (the phone's Focus Claudesk key). |
| phone → Claudesk | `new_workspace {}` | What ⌘⇧N does: open the project picker. |
| phone → Claudesk | `picker {action: "up" \| "down" \| "enter" \| "cancel"}` | Move through, choose in, or close the open picker (`ProjectPicker` / `PickerOverlay`). `focus.panel = "picker"` while it's open. |
| both | `ping` / `pong` | Every 10 s; no `pong` within 25 s means the connection is down. |

Everything stays a **display/command surface**. Status comes from your hook-driven broadcaster, never from PTY parsing (your rule, which we rely on).

## The filmstrip divider

A **vertical divider between tile 5 and tile 6** in `Filmstrip.tsx`, so the filmstrip reads like the phone's two rows of tiles (row 1 = ⌘⇧1–5, row 2 = ⌘⇧6–9 + New workspace). It is positional: it follows the slot, not a workspace, so it stays put through drag-reordering, and it shows only once a 6th workspace is open. No protocol involvement. Asked by the operator on 2026-12-17.

## What "done" looks like

- **Conformance:** the phone repo builds a stand-in listener (`probes/m5wp3/fake-claudesk`, Python) that speaks this protocol. Its request/response transcript is the reference. Claudesk's listener passes when the phone, built against the stand-in, works against Claudesk unchanged: tiles match the filmstrip through open, close, reorder, rename and a verify-human pause; text lands in a named workspace's Prompt panel, ↑/↓/⏎ answer an `AskUserQuestion` in its terminal, and tokens land in the Prompt after dictation, all with Claudesk behind another app; send, clear, restore, scroll, the picker and `activate` all work.
- **Security check (the phone app's exit criterion):**
  - on the tailnet and on a trusted Wi-Fi address, a TLS client with **no** certificate, or the **wrong** one, is refused at the handshake (`openssl s_client`);
  - on an untrusted network, **nothing listens** on the Mac's Wi-Fi address;
  - a used or expired pairing code is refused.
- **No regressions:** with the link unused, Claudesk behaves exactly as today, and the hotkeys the phone sends over Bluetooth still work.

## What we ask back

A reply to `/Users/stayman/Personal/projects/claudesk-companion/workflow-system/inbox/` with:
- whether you'll take it, and roughly when (it's the phone app's critical path; the phone side is built against the stand-in meanwhile);
- anything in the protocol, pairing or trusted-network design you'd change. We'll adapt the phone side rather than ask you to bend Claudesk's architecture;
- confirmation of the status-dot colours the phone should mirror. We read `App.css`: running `#d97757`, idle `#6e7681`, awaiting `#539bf5`, background `#a371f7`, unknown `#484f58`. Tell us if a different source of truth should be used.

Thanks!
