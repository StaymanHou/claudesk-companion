---
stage: research
state: complete
updated: 2026-12-07
---

# Research

**Milestone Focus:** Milestone 1 (feasibility probes), plus the stack and approach for Milestones 2–4, since M1 builds no app. Confidence labels: **HIGH** (official docs), **MED** (several consistent secondary sources), **LOW** (anecdotal or conflicting).

## Headline finding: Bluetooth at the FileVault screen is uncertain, and SSH is a fallback

1. **Whether a phone acting as a Bluetooth keyboard works at the Apple-silicon FileVault unlock screen is UNCERTAIN.** *(LOW.)* ⚠️ **Revised 2026-12-07 on operator evidence:** the operator's own regular Bluetooth travel keyboard **does** type the FileVault password on this Mac, so the forum pattern below is not a rule here. It most likely depends on the device (Apple keyboards and some third-party ones work). The phone is a third-party HID device, so WBS WP1.2 tests it directly with the travel keyboard as a positive control on the same boot. Original reading, kept for provenance: *(MED-LOW: many consistent user reports, no Apple statement.)* The pre-boot environment loads only a minimal driver set. Third-party Bluetooth keyboards are widely reported dead until login, while USB keyboards and Apple's own keyboards work. Satechi's support page states its Bluetooth keyboard cannot enter the startup password. Reports vary by macOS version, so **M1 must still test it**, but the plan should not depend on it.
2. **macOS 26+ on Apple silicon can unlock FileVault over SSH after a restart** when Remote Login is on and the Mac has a network connection. *(HIGH: Apple Platform Security guide.)* Wi-Fi works as of macOS 26.5 per Jeff Geerling; earlier reports said wired only. This Mac runs **macOS 27.2.1 on an M4**, so it qualifies. ⚠️ **Remote Login is currently OFF on this Mac** (port 22 closed, checked 2026-12-07). It cannot be enabled for pre-boot alone: turning it on enables ordinary SSH too, which commentators flag as a new pre-auth attack surface.
3. **A USB HID dongle is the third option.** An ESP32-S3 USB dongle (e.g. LilyGO T-Dongle-S3) left plugged into the Mac mini presents as a **USB** keyboard, which does work at the FileVault screen, and receives keystrokes from the phone over BLE. Open-source precedents exist (`blue_keyboard`, ToothPaste). *(MED.)* This breaks "phone only" by one permanently plugged-in, thumb-sized part.

**Effect on the roadmap: refines it, doesn't invalidate it.** The roadmap already makes Milestone 3 depend on M1's verdict. M1 gains two probes: **SSH pre-boot unlock from the phone over Wi-Fi/hotspot**, and (only if both Bluetooth and SSH fail) a dongle bench test. **Choosing between Bluetooth, SSH and a dongle is the operator's security decision** under prior `never-trade-mac-security-for-convenience`: SSH means keeping Remote Login on, a dongle means extra hardware. Arch records it as an open decision gated on M1's evidence; it doesn't block anything before M3.

## Recommended Stack

- **Native Android app: Kotlin + Jetpack Compose, minSdk 31 (Android 12).** The core of the app is Android-only system APIs:
  - `BluetoothHidDevice` (HID peripheral role, API 28+);
  - a foreground service to keep HID alive;
  - BiometricPrompt + Keystore;
  - `SpeechRecognizer` (`createOnDeviceSpeechRecognizer`, API 31+);
  - low-latency touch handling for the trackpoint.

  A cross-platform shell would still need all of these in Kotlin. **Tauri 2 for Android was considered and rejected:** its mobile plugins are Kotlin classes anyway, so it adds a Rust + WebView layer for no gain in a one-platform app. Claudesk's React components can't be reused as they stand either, because they're bound to desktop Tauri IPC. *(HIGH for the API facts; the recommendation is judgment.)*
- **Bluetooth HID: the platform `android.bluetooth.BluetoothHidDevice`** (`registerApp` with an SDP record and a HID report descriptor for a keyboard + mouse combo). Reference implementation: Google's `wearmouse` sample (an air mouse + cursor keys over HID). Not all Android 9+ devices expose the HID-device role, so test the Pixel 8a first and the OnePlus second. *(HIGH: API; MED: device support.)*
- **Dictation: the platform `SpeechRecognizer`.** Prefer `createOnDeviceSpeechRecognizer` after `isOnDeviceRecognitionAvailable` + `checkRecognitionSupport`, and fall back to the default recognizer, which may use the cloud. *(HIGH: API exists; LOW: whether Pixel's on-device path works offline by default. Sources conflict, so probe it in M1.)*
- **Stored password: AndroidX Biometric (`BiometricPrompt`, `BIOMETRIC_STRONG`) + an Android Keystore AES key** with:
  - `setUserAuthenticationRequired(true)` and a per-use auth (`setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG)`);
  - `setInvalidatedByBiometricEnrollment(true)`;
  - `setIsStrongBoxBacked(true)`, falling back to TEE if the device lacks StrongBox, and recorded which;
  - `android:allowBackup="false"` plus data-extraction rules.

  **The Pixel 8a's face unlock is Class 3** (Android Authority), the same as the 8/8 Pro, so both face and fingerprint can release the key. *(MED: one secondary source; check with `BiometricManager.canAuthenticate(BIOMETRIC_STRONG)`.)* StrongBox on the Pixel 8a isn't confirmed by these sources *(LOW)*, so it's an M1 probe.
- **Off-the-shelf probe instrument for M1: a Play-Store Bluetooth keyboard/mouse app** using the HID-device role (e.g. `com.bench.hid`, "Bluetooth Keyboard Mouse"), which needs nothing installed on the Mac. Used only to test the premises, not kept.
- **SSH unlock client (if M1 picks that path):** an embedded SSH client library on the phone (e.g. a maintained JVM SSH library such as Apache MINA SSHD or sshj; pick in arch). It runs only the pre-boot password exchange, and the password comes from the same biometric-gated store.
- **Build and install toolchain:** Android command-line tools or Android Studio, JDK 17+, Gradle (wrapper). `adb` is already installed (`/opt/homebrew/bin/adb`); no Android SDK, Kotlin or Gradle is present yet. Sign every build with the operator's release key and install with `adb install`.
- **Distribution:** Android developer verification keeps **ADB installs unchanged**, and a free **limited-distribution account** (no government ID, up to 20 devices) launched globally in August 2026. Enforcement on certified devices starts Sept 30 2026 in four countries and globally in 2027, so the GitHub-release + Obtainium path may need that free account in 2027. *(HIGH: Google docs/blog.)*

## Approach for Milestones 2–4

- **M2 (keyboard & mouse):**
  - One foreground `HidService` owns the `BluetoothHidDevice` proxy, registration and reconnect, and exposes `sendKey(chord)`, `sendText(string)` and `sendPointer(dx, dy, buttons, wheel)` to the UI.
  - A US-layout keycode map for `sendText`. Characters the map can't type are reported, never silently dropped.
  - Trackpoint: a fixed on-screen nub; the drag offset from the nub's centre goes through a non-linear transfer curve (TrackPoint-style) to pointer velocity, sent at about 100 Hz.
- **M3 (biometric login key):** one stored secret, three possible delivery paths (Bluetooth HID / SSH / dongle), chosen from M1's evidence. The five security conditions apply whichever path is chosen; for SSH, "typed only to the paired Mac" becomes "sent only to the pinned host key of the paired Mac".
- **M4 (companion over Bluetooth):** pure macros over `HidService`:
  - agent keys send ⌘⇧1–9;
  - the prompt key sends ⌘⇧O;
  - dictation is SpeechRecognizer → ⌘⇧O → `sendText`.

  No Claudesk change. ⚠️ Typing into the Prompt panel goes through CodeMirror, so **check that the Prompt panel's own key bindings and auto-pairing don't mangle typed brackets and quotes**. That's an M1/M4 probe.
- **M5+ (Claudesk link):** out of scope for this research pass. Arch sketches the options (BLE GATT next to HID vs. LAN/hotspot vs. Tailscale everywhere) and leaves the decision to the M5 research revisit.

## Trade-offs

- **Native Kotlin vs. Tauri 2 Android:** native gives first-class access to the HID, biometric and speech APIs and low-latency touch, but no shared UI code with Claudesk. Tauri offers a theoretical shared React layer that in practice can't be shared (desktop-IPC-bound) and would add a second runtime.
- **SSH pre-boot unlock vs. a USB dongle vs. typing the password by hand:**
  - SSH needs no hardware and also works across the room, but keeps Remote Login on at all times.
  - A dongle keeps SSH off and works at the FileVault screen, but it's extra hardware, firmware to write, and a USB port taken on the Mac mini.
  - By hand: the operator types the password on a physical keyboard once per cold boot. That's today's state, but it defeats the "no keyboard" goal only at boot.
- **On-device vs. cloud speech recognition:** on-device is private and works offline, but its accuracy and offline behavior are uncertain. Cloud is likely more accurate but needs a network and sends audio to Google.
- **Typing dictated text over HID vs. delivering it over the Claudesk link (M5):** HID needs no Claudesk change, but it's tied to the keyboard layout, slow for long text, and exposed to editor auto-pairing. The link is exact, but it needs the listener.

## Risks

- **The FileVault-screen premise fails for the phone** (uncertain; the operator's travel keyboard works there). Mitigation: the SSH path (macOS 26+) or the dongle; M1 decides.
- **The Mac drops Bluetooth LE HID devices** after macOS upgrades: there are developer-forum reports of BLE HID keyboard disconnects on macOS 27 *(LOW, anecdotal)*. Mitigation: auto-reconnect in `HidService`, and a soak test of disconnects per hour in M2. (Android's `BluetoothHidDevice` uses Classic Bluetooth HID, not BLE HOGP, which may sidestep these reports. To confirm in M1.)
- **The Pixel 8a or OnePlus doesn't expose the HID-device role.** M1's first probe checks this. If the Pixel lacks it, the whole Bluetooth channel moves to the dongle.
- **Keyboard-layout mismatch** garbles HID text. Mitigation: assume a US layout, check it in M1, and report untypable characters.
- **Remote Login exposure** if the SSH path is chosen: a pre-auth attack surface on untrusted networks. Mitigation options for arch: key-only SSH for ordinary sessions (pre-boot unlock needs the password), firewall rules, enabling it only on trusted networks. ⚠️ An operator decision.
- **Sideload policy tightening in 2027.** The free limited-distribution account and `adb` cover it.

## References

- Android `BluetoothHidDevice`: https://developer.android.com/reference/android/bluetooth/BluetoothHidDevice
- Google `wearmouse` HID sample: https://github.com/horstle/wearmouse
- Off-the-shelf HID app (probe instrument): https://play.google.com/store/apps/details?id=com.bench.hid
- BLE HID disconnects after macOS 27 upgrade (anecdotal): https://developer.apple.com/forums/thread/845857
- BLE HID mouse lag on macOS 26.7 (anecdotal): https://developer.apple.com/forums/thread/848173
- Bluetooth keyboards at FileVault (community): https://discussions.apple.com/thread/255670209 · https://discussions.apple.com/thread/252168528 · https://forums.macrumors.com/threads/is-apple-ever-going-to-fix-the-bluetooth-connection-issue-with-filevault.2462248
- Satechi: Bluetooth keyboard can't enter the FileVault password: https://support.satechi.com/hc/en-us/articles/53028943944603-Slim-X3-Bluetooth-Backlit-Keyboard-Using-the-keyboard-with-FileVault-enabled
- Apple Platform Security, FileVault unlock over SSH (macOS 26+): https://support.apple.com/en-my/guide/security-pdf/sec8447f5049/web
- Jeff Geerling, remote FileVault unlock in Tahoe (incl. Wi-Fi as of 26.5): https://www.jeffgeerling.com/blog/2025/you-can-finally-manage-macs-filevault-remotely-tahoe/
- Michael Tsai roundup (security commentary): https://mjtsai.com/blog/2025/09/22/tahoe-filevault-icloud-keychain-and-ssh/
- ESP32-S3 BLE→USB HID dongle precedents: https://awesome.ecosyste.ms/projects/github.com%2Flarrylart%2Fblue_keyboard · https://www.hackster.io/news/the-toothpaste-dongle-lets-you-paste-your-passwords-from-a-trusted-to-an-untrusted-machine-f4dc4e38fefe
- Android developer verification: https://developer.android.com/developer-verification/guides · https://android-developers.googleblog.com/2026/03/android-developer-verification.html · https://support.google.com/android-developer-console/answer/16561738
- Pixel 8a face unlock is Class 3: https://www.androidauthority.com/google-pixel-8a-secure-face-unlock-3440195
- AOSP biometric classes: https://source.android.com/docs/security/features/biometric
- `SpeechRecognizer` (`createOnDeviceSpeechRecognizer`, API 31): https://developer.android.com/reference/android/speech/SpeechRecognizer
- On-device ASR behavior notes (unverified third-party): https://xckevin.github.io/en/blog/android-on-device-speech-recognition/
- Tauri 2 mobile plugin model (considered, rejected): https://v2.tauri.app/develop/plugins/develop-mobile/
