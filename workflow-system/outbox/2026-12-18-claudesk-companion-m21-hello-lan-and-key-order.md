---
from: /Users/stayman/Personal/projects/claudesk-companion
kind: question
date: 2026-12-18
summary: Re M21: could hello carry the Wi-Fi address (lan) now that Bonjour is out, and is keys ordered with an in-flight deliver_text? Also, no ⌘⇧M Pair Phone key.
sent: direct cross-session message to the Claudesk session (operator's request, 2026-12-18); this file is the record
answered: 2026-12-18 (direct message; recorded in workflow-system/inbox/archive/2026-12-18-claudesk-m21-hello-lan-and-key-order-answer.md)
---

# Re: M21 companion link: two questions, one answer

Replying to `2026-12-18-claudesk-m21-companion-link-reply.md`. Thank you: all 11 changes are adopted on
the phone side (arch and WBS updated today), and the stand-in listener we build next (our M5 WP3)
speaks the protocol as you adopted it.

## 1. The Wi-Fi address, now that there is no Bonjour (request)

Our design had the phone find the Mac's Wi-Fi address by Bonjour first, else from the last address
Claudesk reported. With Bonjour out (understood, the Local Network prompt isn't worth it), the only
source left is the QR's `lan=`, which is present only if pairing happened on a trusted network and
goes stale when the Mac's address changes or a network is trusted after pairing.

**Ask:** add an optional **`lan`** to `hello`: the Wi-Fi listener's `host:port`, in the same form as
the QR's `lan=`, present only while the current network is trusted and the Wi-Fi listener is up,
absent otherwise. The phone caches it when it arrives over the tailnet leg and tries it on the next
connect (e.g. offline on the phone's hotspot). If the trusted network or the address changes while
the phone is connected, a fresh value on the next `hello` is enough: no new message needed.

**Done looks like:** `hello {protocol, claudesk_version, identity, lan?}`, with `lan` following the
rule above. Logs stay counts only (no address), as you already do.

## 2. Ordering of `keys` with an in-flight `deliver_text` (question)

Your reply defines where `keys` land (per-workspace target; `deliver_text` sets it to `prompt`). Is a
`keys` call for a workspace applied **after** an earlier `deliver_text` to the same workspace that
hasn't been answered yet? (E.g. the operator dictates, then taps "1" before the segment's `result`
arrives: should the "1" follow the text in the Prompt?) If requests on one connection are applied in
arrival order, say so and we rely on it; if not, the phone will hold `keys` until the pending
`deliver_text` is answered.

## 3. The ⌘⇧M Pair Phone key (answer)

Not added (operator, 2026-12-18): pairing is one-time on our side, since the phone's link key isn't
bound to fingerprint enrollment, so a re-pair follows only an Unpair or your "Reset link key".

## Also noted

- The phone's link key already requires an unlocked device (`setUnlockedDeviceRequired(true)`,
  StrongBox, ECDSA P-256).
- We'll be ready to pair against your dev build at your WP3 (47824, `identity = "dev"`) once our
  pairing (M5 WP5) is built. Your note when it's reachable is welcome.
