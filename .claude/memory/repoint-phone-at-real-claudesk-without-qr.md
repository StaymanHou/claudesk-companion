---
name: repoint-phone-at-real-claudesk-without-qr
description: Put the debug app back on a real Claudesk (e.g. Claudesk Dev.app) without a QR after a driver replaced its pins: read Claudesk's cert fingerprint over TLS, then linkSeed
metadata:
  type: reference
---

After a link driver seeds stand-in pins (`--es linkSeed`), the debug app forgets the real Claudesk's address and certificate pin. But the phone's link key and Claudesk's pin of it survive, so a re-pair (QR + Confirm) isn't needed. Since WP6, `--ez linkPinsSave` / `linkPinsRestore` handle this; use the steps below when the restore didn't run or the backup was lost (backlog SURFACE-2026-12-21-QUALITY-PINS-BACKUP-NOT-IDEMPOTENT).

1. Read the certificate fingerprint over TLS. This is read-only and opens nothing on the Mac's screen. Claudesk refuses the handshake for want of a client certificate, but it has already sent its own:
   ```
   ts=$(/Applications/Tailscale.app/Contents/MacOS/Tailscale ip -4 | head -1)
   echo | openssl s_client -connect "$ts:47824" -tls1_3 </dev/null 2>/dev/null | openssl x509 -outform der 2>/dev/null | shasum -a 256 | cut -d' ' -f1
   ```
   **If the result is `e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855`, that is the SHA-256 of empty input: no certificate came back** (Claudesk isn't running, or the port is wrong). Use 47824 for the dev build and 47823 for prod.
2. Seed the phone. Quote the URI, because `&` splits it in the device shell:
   `adb shell "am start -f 0x10008000 -n com.claudesk.companion.debug/com.claudesk.companion.MainActivity --es linkSeed 'claudesk-companion://pair?v=1&ts=$ts:47824&fp=<fp>'"`
   The log should show `link: seeded`, then `state=up`, then `hello … identity=dev`. The Wi-Fi address comes back from the next `hello.lan`.

Used 2026-12-21 after the operator was asked to re-pair mid-verify (M5 WP6). Related: [[tailscale-on-from-adb]].
