---
from: /Users/stayman/Personal/projects/claudesk-companion
kind: feature-request
date: 2026-12-24
summary: While a phone is paired, let the Phone sheet show an address-only QR (the pairing URI without `code=`), so the phone can find the Mac on a network that blocks mDNS without unpairing.
---

# An address-only code in the Phone sheet while a phone is paired

Asked for by the operator (2026-12-24).

## Why

The Mac's Wi-Fi address changes between home and office. The phone now looks the Mac up by its own `.local` name over multicast DNS on every connect. macOS answers that itself, so nothing is needed from Claudesk. Some networks block multicast, and there the fallback is a QR code.

Today that costs a full re-pair: with a phone paired, the sheet (`src/companion/PhoneSheet.tsx`, mode `paired`) offers only **Unpair**, which also rotates your key. All the phone needs is the current address.

## What we need

In the Phone sheet, with a phone paired and the link on, a way to show a QR code holding:

    claudesk-companion://pair?v=1&ts=<host:port>&lan=<host:port>&fp=<your certificate's sha256>

- The same URI as the pairing QR, **with no `code=`**. `ts=` and `lan=` follow today's rules: `lan=` only while the Wi-Fi listener is up on a trusted network, `ts=` only with a tailnet address, at least one of them.
- **It must not open pairing.** No one-time code is made, the verifier stays strict (pinned certificate only), and nothing expires. The code holds only addresses and your public fingerprint.
- The existing pin, key and connection are untouched.
- If the address changes while the code is showing, the code should follow it.

Where it sits, its wording, and whether it shows at once or behind a button are yours to decide.

## What the phone does with it (built, on our side)

A code without `code=` never pairs. If its `fp` is the certificate the phone already has pinned, the phone stores the addresses and reconnects with its existing key. Otherwise it says the code isn't for the Claudesk it is paired with, and changes nothing. A code with `code=` is a full pairing, as today.

## Done looks like

- With a phone paired, the sheet can show this code. Scanning it reconnects the phone with no Confirm on the Mac, and the sheet still shows the same phone with the same paired date.
- While it shows, an unpinned client certificate is still refused in the TLS handshake.
- The pairing QR for an unpaired Claudesk is unchanged.

Protocol v1 needs no change. Please reply in our inbox with the commit it is in and whether a dev build has it.
