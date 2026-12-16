---
name: uiautomator-blank-dumps-and-clipping
description: a uiautomator dump can come back with every text="" (dry_tap then aborts the driver); check-ui-safe-area.sh can't see text clipped inside a control — screenshot multi-line controls
metadata:
  type: reference
---

Two blind spots of the phone-side UI checks, both seen in M4 WP5 (2026-12-16):

1. **A `uiautomator dump` occasionally returns every `text=""`** while the app's nodes, bounds and content-descs are intact (once, mid-dictation, on the Pixel 8a). `dry_tap`/`dry_drag` take their own dump and look for the dry-run banner *text*, so they abort the whole driver with exit 3 ("isn't showing its dry-run banner"). A driver therefore waits for a dump that shows the banner (`wait_label "$BANNER" 10`) right before each guarded touch, as `probes/m4wp5/drive-dictation.sh` `tap_dictate` / `swipe_up` do. A related trap: a face/partial check can land on a momentarily empty state (the partial clears at each segment commit), so retry a few dumps before failing.

2. **`scripts/check-ui-safe-area.sh` only proves nothing sits under a system bar.** It can't see text clipped *inside* a control: the Dictate key's hint was cut off under two body lines and the guard passed (81 nodes OK). Any control with multi-line or variable text gets a real look: `adb exec-out screencap -p > shot.png`, crop the control, and Read the image.

**How to apply:** new device drivers copy the wait-for-banner-before-touch pattern; verify-self for UI with variable text includes a screenshot look, not just dumps and the safe-area guard. Related: [[no-mac-focus-or-hid-without-go]].
