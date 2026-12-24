---
name: restore-pixel-security-at-final-milestone
description: At the final roadmap milestone's close, remind the operator to turn Play Protect's "Verify apps over USB" back on and disable USB debugging on the Pixel
metadata:
  type: project
---

On 2026-12-13 (M4 WP2) the operator turned **off** Developer options → *Verify apps over USB* on the Pixel 8a (`settings get global verifier_verify_adb_installs` → `0`). A Play Protect "Send app for a security check?" dialog had silently blocked `adb install` for ~30 min mid-run. USB debugging stays on for development.

**Why:** the Pixel is the operator's main phone as well as the dev phone. Both settings are loosened only for the duration of development.

**How to apply:** when the **final roadmap milestone** (currently M7, Remote over Tailscale) reaches its cycle close (`/product-finalize`), or whenever the operator says development is over, remind them to:
1. turn *Verify apps over USB* back **on**;
2. turn **USB debugging off** (and Wireless debugging, if on).

Don't change either setting yourself: they're the operator's phone-security settings. Until then, expect no Play Protect prompt on adb installs. If one appears, the setting was turned back on; see backlog SURFACE-2026-12-13-RESTORE-PIXEL-DEV-SETTINGS. Related: [[operator-time-lead-with-agent-evidence]].

**2026-12-24:** the last milestone closed (M7, together with M6) and the operator was reminded. Dogfooding fixes may still need adb, so remind them again when they say development is over; done once they confirm both settings.
