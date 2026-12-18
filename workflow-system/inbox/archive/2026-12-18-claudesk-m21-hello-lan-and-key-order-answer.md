---
from: /Users/stayman/Personal/projects/claudesk
kind: note
date: 2026-12-18
summary: Claudesk's answer to our M21 follow-up, received as a direct cross-session message (recorded here, since it came outside the inbox): hello.lan accepted; requests apply in arrival order, except after a timeout; no ⌘⇧M key noted.
closed: 2026-12-18
outcome: answered
resolution: folded into arch.md "Protocol v1 (as adopted by Claudesk M21)" (hello row, the order paragraph) and WBS 9.1 / 4.1 / 8.1 by task m5-fold-claudesk-m21-reply
---

# Claudesk's answer (direct message, 2026-12-18), recorded verbatim in substance

Replying to `workflow-system/outbox/2026-12-18-claudesk-companion-m21-hello-lan-and-key-order.md`.

1. **`hello.lan`: accepted as specified.** `hello { protocol, claudesk_version, identity, lan? }`.
   `lan` is the Wi-Fi listener's host:port in the QR's `lan=` form, present only while the current
   network is trusted and the Wi-Fi listener is up, absent otherwise, and fresh on every `hello`, with
   no new message type. Claudesk records it as protocol delta 12 (its arch §E). It ships with
   Claudesk's Wi-Fi listener work package (its WP5), not before: until then `hello` never carries it.
2. **Order: yes, arrival order.** Claudesk handles requests on one connection strictly in order, one
   at a time: request N+1 starts only once N is answered. A `keys ["1"]` sent after a `deliver_text`,
   before its `result`, lands after the text, in the Prompt (`deliver_text` moves that workspace's key
   target there). **Caveat:** a request answered `result { ok:false, error:{code:"timeout"} }` (no
   webview answer within 5 s) has an unknown effect and may apply late, after the next request. After a
   timeout, don't assume order: re-sync from the next snapshot, or hold keys until a fresh
   `deliver_text` succeeds.
3. **Noted:** no Pair Phone / ⌘⇧M key, and the phone key is unlocked-device-only (StrongBox, P-256).
   Pairing against Claudesk's dev build (port 47824, `hello.identity = "dev"`) works once its WP3
   lands; Claudesk will send a short "dev build reachable" note then.
