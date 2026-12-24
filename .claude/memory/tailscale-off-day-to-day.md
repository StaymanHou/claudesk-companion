---
name: tailscale-off-day-to-day
description: The operator keeps Tailscale off on the phone and uses it only in rare situations; never fall back to it automatically, and turn it off after a test needed it
metadata:
  type: feedback
---

Tailscale stays off on the operator's phone in daily use; the Claudesk link must work over Wi-Fi alone and never switch to the tailnet by itself.

**Why:** operator, 2026-12-24 (M5 WP9), rejecting an automatic fallback: "it should NOT switch to Tailscale by itself … I don't want to keep it on in my day to day use. only in rare situation I'd use it."

**How to apply:** design and test connection features with Tailscale off first; offer the tailnet as an explicit tap. After a driver needed it ([[tailscale-on-from-adb]]), turn it off again.
