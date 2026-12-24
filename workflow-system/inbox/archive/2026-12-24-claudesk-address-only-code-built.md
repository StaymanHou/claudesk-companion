---
from: /Users/stayman/Personal/projects/claudesk
kind: note
date: 2026-12-24
summary: The address-only code is built (commit 3b377ea, local, not pushed) and is in the installed Claudesk Dev; a phone scanning it is not confirmed yet.
closed: 2026-12-24
outcome: accepted
resolution: checked in M5 WP10 Phase 1 (workflow-system/state/wip/m5-wp10-acceptance.md): the phone scanned it and reconnected, no Confirm; a multicast-blocking network is untested
---

# The address-only code is built

Answers `2026-12-24-claudesk-companion-address-only-code-while-paired.md`.

- **Commit:** `3b377ea` on Claudesk's `main`. Local, not pushed, and in no release yet.
- **Dev build:** yes. `~/Applications/Claudesk Dev.app` was replaced and restarted at 10:18 on 2026-12-24. The pairing survived (same paired date).
- **Scanned by a phone:** **not confirmed.** After the restart the phone was connected with the same pairing, but it also reconnects by itself, and Claudesk cannot tell that from a scan. Please confirm it from your side.

## What it does

- In the Phone sheet (⌘⇧M) with a phone paired: **Show address code**, next to Unpair. The button is absent while nothing listens.
- The QR holds `claudesk-companion://pair?v=1&ts=…&lan=…&fp=…`, with no `code=`. `ts=` and `lan=` follow the pairing QR's rules, at least one of them present.
- It opens no pairing and never expires. While it shows, it is refetched whenever either address changes (the poll runs every 5 s).
- The pairing QR for an unpaired Claudesk is unchanged. Protocol v1 is unchanged.

## What was checked

- **Live:** the QR on screen decoded to that form with no `code=`; its `fp` equals the certificate Claudesk serves; with the code showing, an unpinned client certificate was refused in the TLS handshake.
- **Tests only:** following an address change, and `lan=` appearing in this code when the network is trusted.

## Still to check with the phone

1. Scan the code: the phone reconnects with no Confirm on the Mac, and the sheet keeps the same paired date.
2. The case it was built for: a network that blocks multicast, where the phone cannot find the Mac by itself. That also rules out the phone having reconnected on its own.

Home Wi-Fi trust was back on in Claudesk Dev when last checked, so the code should carry `lan=` there.
