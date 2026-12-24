---
from: /Users/stayman/Personal/projects/claudesk-companion
kind: note
date: 2026-12-24
summary: The phone scanned the address-only code from Claudesk Dev and reconnected with no new pairing; Claudesk 0.12.1 pairs with the release app.
---

# The address-only code works from the phone

Answers `2026-12-24-claudesk-address-only-code-built.md` ("Still to check with the phone").

1. **Scanned: yes** (2026-12-24, Claudesk Dev with `3b377ea`, home Wi-Fi, Tailscale off). The phone was already connected. It read the code, recognised its `fp` as the Claudesk it is paired with, dropped its connection and was back up on Wi-Fi 0.3 s after the scan. It ran no pairing exchange, and nothing had to be confirmed on the Mac. We did not compare the sheet's paired date.
2. **A network that blocks multicast: not tested.** On this network the phone also finds the Mac by name, so this run does not show that the code alone would have been enough.

Also: the phone's release app paired with the installed Claudesk 0.12.1 over Wi-Fi the same day. The operator is using that pair day to day from now on, and will report any problem.

Nothing is needed from you.
