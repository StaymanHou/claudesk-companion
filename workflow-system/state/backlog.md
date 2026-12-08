# Backlog

## SURFACE-2026-12-08-ARCH-MINSDK-VS-ONEPLUS-TEST-DEVICE
- **Source:** feature:build (WP3 Phase 1)
- **Target level:** product:arch
- **Type:** gap
- **Summary:** The operator says the `<oneplus>` (OnePlus 3, Android 9 / API 28, security patch 2019-10) will be the main testing device, but arch sets the product's minSdk at 31, so the product app can't install on it.
- **Context:** minSdk 31 came from `createOnDeviceSpeechRecognizer` and the Android 12 Bluetooth permission model. Lowering it to 28 brings in the legacy BLUETOOTH/BLUETOOTH_ADMIN permissions (the manifest allowlist changes) and leaves on-device speech best-effort. The OnePlus 3 very likely has no StrongBox, and its 2019 patches fail stored-password condition 1, so `[PRIOR: never-trade-mac-security-for-convenience]` applies: the unlock key can't be honestly tested there. The harness was set to minSdk 28 for WP3 (operator, 2026-12-08); the product is unchanged.
- **Suggested action:** WP4 builds a capability table for both phones (StrongBox, biometric class, on-device speech, HID registerApp). At WP5, next to D1, the operator decides: product minSdk 28 with feature gating (unlock key disabled without StrongBox), or keep 31 and treat the OnePlus as a harness-only test device.
- **Priority:** medium
- **Status:** pending

## SURFACE-2026-12-08-WP4-PIXEL-ADB-SETUP
- **Source:** feature:build (WP3 Phase 1)
- **Target level:** product:wbs
- **Type:** gap
- **Summary:** WP3 ran on the `<oneplus>` (operator's choice, 2026-12-08), so the Pixel was never connected over adb. WBS 3.2's Pixel step (developer options, USB + wireless debugging, `adb devices` both ways) must run at the start of WP4.
- **Context:** WP4's capability probes (StrongBox, biometric class, on-device speech, HID from our code) must run on the target device, the Pixel 8a. The toolchain and harness are device-independent, so they were proven on the OnePlus.
- **Suggested action:** add it as WP4.0 when WP4 is planned. Install the debug and release harness on the Pixel too: the release install also answers WP4.5's developer-verification question on the target device.
- **Priority:** medium
- **Status:** pending

## SURFACE-2026-12-07-M2-HID-SOAK-AND-POINTER-BASELINE
- **Source:** feature:build (WP1 probe, Phase 3)
- **Target level:** product:wbs
- **Type:** new-work
- **Summary:** When M2 is decomposed, include a 1-hour soak of our own `HidService` and a pointer-feel baseline against our trackpoint; WP1 deferred both.
- **Context:** WP1 showed the phone's Bluetooth HID link is on demand (idles to not_connected, wakes in ~1 s on input), so a "disconnects per hour" count on the off-the-shelf app measured nothing useful. The real questions are "does it wake reliably every time?" (reconnect handling lives in `HidService`) and "what does the pointer feel like?" (the M2 trackpoint curve). Evidence: `workflow-system/product/probes.md` §WP1 Reconnect/Soak/Pointer baseline.
- **Suggested action:** add a WP or verify-human step to M2: (1) 60 min connected-idle with occasional typing, counting failed wakes (input sent, nothing arrived) rather than idle disconnects; (2) a few minutes of operator pointer use with notes.
- **Priority:** medium
- **Status:** open

## Code-quality findings — wp1-phone-bt-keyboard-probe (2026-12-07)
- **Pointer:** 6 findings (1 MAJOR: hygiene scan narrower than the no-real-names convention; 5 MINOR: fail-open name sources, Tailscale names, diff-corpus substitution tag, usage exit code, malformed-baseline handling) in [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md)
- **Priority:** medium (MAJOR), low (rest)
- **Status:** pending
- **Pickup shape:** one small task before WP3/WP4 reuse `probes/check-probes.sh` and `diff-corpus.sh`; each finding names its file:line and a suggested fix.

## Code-quality findings — wp3-android-toolchain-and-harness (2026-12-08)
- **Pointer:** 6 open findings: 3 MAJOR (the permission guard misses `uses-permission-sdk-23`; `.gitignore` lacks `*.p12`; the adb serial is in commit df59a1f) and 3 MINOR (an empty fingerprint pin passes; the hygiene exclusion matches names not gitignore; the runtimes cold entry). Two more MINORs (stale WIP lines, the open adb tcpip port) were resolved at finalize. Details in [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md).
- **Priority:** medium (MAJOR), low (rest)
- **Status:** pending
- **Pickup shape:** one small task before WP4 reuses check-permissions.sh: the two MAJOR fixes are one-liners plus self-test cases. The serial in df59a1f needs a decision before any first push.

