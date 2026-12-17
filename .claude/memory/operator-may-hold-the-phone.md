---
name: operator-may-hold-the-phone
description: The operator dictates to this workspace from the release app on the test Pixel; check and ask before a device step that switches apps or stops a HID service
metadata:
  type: feedback
---

The test Pixel is also the operator's input device during sessions: they dictate prompts into this workspace from the **release** app (Companion → Dictate), so the phone may be in their hand and its HID service carrying their typing. Before a device step that brings another app to the front, installs/launches the debug app, or stops a HID service, check `adb shell dumpsys window | grep mCurrentFocus` and the latest `companion key=` / `dictation:` lines (e.g. the passive capture or `adb logcat -d -s 'Companion:*'`); if the release app is in front or was used in the last few minutes, ask first and say roughly how long you need the phone.

**Why:** 2026-12-17 (M4 WP7) the plan was to send the launcher intent and wait for the release app's idle stop, but the operator was mid-dictation on it (17:54); taking the phone would have cut their input channel. Asked instead; they stopped the release app themselves ("I just stopped the release app").

**How to apply:** treat the phone like the shared Mac ([[no-mac-focus-or-hid-without-go]]) whenever the operator is active on it: dry-run checks are safe for the Mac, but switching apps or HID services on the phone still needs their OK. Related: [[operator-dictates-long-prompts]].
