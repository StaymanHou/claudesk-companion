# Changelog

## 2026-12-09

- **Feature shipped:** WP4b: the Pixel 8a probes WP4 deferred were caught up on the dev phone (Android 17). It holds a StrongBox unlock key that both fingerprint and face unlock, every use, and new enrollment invalidates; en-US speech is installed on the device; our own code gets the Bluetooth HID role; and a release-signed adb install shows no developer-verification prompt.
- **Backlog resolved:** SURFACE-2026-12-08-WP4-PIXEL-ADB-SETUP — the Pixel 8a is on adb (USB debugging), and WP4b ran the deferred `hid-register`, `speech-caps` and release-install checks on it.
- **Milestone:** WP4b: Catch-up — Pixel 8a capability probes

## 2026-12-08

- **Feature shipped:** WP3: the Mac now builds, signs and installs Android apps, proven by a throwaway Kotlin/Compose probe harness running on the OnePlus test phone and signed with the operator's newly created, backed-up and pinned release key.
- **Milestone:** WP3: Environment — Android toolchain and probe harness
- **Feature shipped:** WP4: phone capability probes ran on the OnePlus test phone. It can't be a Bluetooth keyboard or hold the unlock key; Google's online dictation scored 12–14 % WER on the operator's long-prompt style, with streaming working and no offline mode; the Pixel 8a becomes the development phone and the biometric login key (M3) moves to the end of the roadmap.
- **Backlog resolved:** SURFACE-2026-12-08-QUALITY-PERM-GUARD-SDK23 — the harness permission guard now checks `uses-permission-sdk-23` lines, with a 9-case self-test (WP4 Phase 1).
- **Backlog resolved:** SURFACE-2026-12-08-ARCH-DEV-PHONE-HAS-NO-HID-DEVICE — the operator made the Pixel 8a the development phone; its adb setup is tracked by SURFACE-2026-12-08-WP4-PIXEL-ADB-SETUP.
- **Milestone:** WP4: Probe — Phone platform capabilities

## 2026-12-07

- **Feature shipped:** WP1 probe: the Pixel 8a works as a Bluetooth HID keyboard + mouse for the Mac, including at the FileVault screen after a cold boot, so the pre-boot SSH probe is skipped and Remote Login stays off.
- **Milestone:** WP1: Probe — The Pixel as a Bluetooth keyboard and mouse (off-the-shelf app), FileVault screen first
