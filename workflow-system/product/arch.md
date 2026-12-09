---
stage: arch
state: complete
updated: 2026-12-09
---

# Architecture — Claudesk Companion

**Milestone:** Milestones 1–4. M1 is probes only. M2–M4 are a phone app that talks to the Mac **only over Bluetooth HID**, M3's unlock key included (D1, decided 2026-12-09). Milestones 5–7 (the Claudesk link, session mode, remote) are **out of scope** (YAGNI). Only the seams they need are reserved here (see "Forward compatibility").

## Tech Stack

- **Language: Kotlin** (current stable, K2 compiler). The app is built on Android-only system APIs (HID device, biometric + Keystore, speech, foreground services), and Kotlin is their first-class language. (research.md)
- **UI: Jetpack Compose (Material 3), dark theme only**, matching Claudesk's always-dark rule. Compose's pointer-input APIs give the trackpoint low-latency drag deltas without a custom `View`.
- **Bluetooth HID: platform `android.bluetooth.BluetoothHidDevice`** (Classic Bluetooth HID device role), with one combined keyboard + mouse report descriptor. No third-party Bluetooth library.
- **Biometrics + secrets: `androidx.biometric` (`BiometricPrompt`, `BIOMETRIC_STRONG`) + an Android Keystore AES-GCM key.** See "Security model".
- **Speech: platform `android.speech.SpeechRecognizer`**: on-device when available, else the default recognizer.
- **SSH: none.** D1 picked Bluetooth HID (2026-12-09), so no SSH client library is added.
- **Build:** Gradle (Kotlin DSL) with the wrapper checked in, Android Gradle Plugin current stable, version catalog (`gradle/libs.versions.toml`). **minSdk 31** (`createOnDeviceSpeechRecognizer`, the Android 12 Bluetooth permission model), targetSdk/compileSdk = current stable. _[Confirmed by the operator at WP5, 2026-12-09: the Pixel 8a (API 37) installs it. The `<oneplus>` (Android 9) is out of product testing: it can't be a Bluetooth keyboard, hold the unlock key or dictate offline (`probes.md` §WP4 capability table), so lowering minSdk for it would buy layout checks only.]_
- **Lint and format:** Android Lint + ktlint (Gradle plugin). Warnings are errors in the verify gate.
- **Tests:** JUnit 5 + `kotlin.test` for pure JVM logic. Device-level checks run on the development phone, the **Pixel 8a** (see "Verification"). _[2026-12-08, operator, final: the Pixel 8a is the dev phone. An earlier same-day plan used the `<oneplus>`, but WP4 found it can't be a Bluetooth keyboard.]_ The emulator has no Bluetooth HID, so it isn't a verification target for HID.
- **Database / infrastructure:** none. Settings go in Jetpack DataStore (paired-device address, trackpoint sensitivity, mode last used). The only secret is the encrypted password blob (see below). No server, no network permission in M2–M4 (D1 = Bluetooth HID).
- **Application id:** `com.claudesk.companion`.

## Dev Environment

**Host-based (opt-out from Docker), with justification:**
- Android builds deploy to a **physical phone over `adb`** (USB or wireless debugging). Docker Desktop on macOS cannot pass USB devices through, and the emulator has no Bluetooth HID, which is the app's core. The same reasoning Claudesk records for Tauri applies: the toolchain targets host hardware.
- **Toolchain (installed at WBS WP3, 2026-12-08):** OpenJDK 21 (Homebrew `openjdk@21`; the Temurin cask needs sudo), the Android command-line tools (Homebrew cask `android-commandlinetools`) with `platform-tools`, `platforms;android-37.x` and `build-tools;37.0.0`, and `adb` from Homebrew `android-platform-tools`. Gradle comes from the wrapper. `JAVA_HOME` and `ANDROID_HOME` are set in `~/.zprofile`, so non-login shells (the agent's) run Gradle as `zsh -lc './gradlew …'`.
- **Canonical commands** (all from the repo root):
  - `./scripts/verify-auto.sh`: the **single per-phase verify-auto gate**. Runs `./gradlew ktlintCheck lintDebug testDebugUnitTest assembleDebug`, then the manifest-permission guard (see "Security model").
  - `./gradlew installDebug` (or `adb install -r app/build/outputs/apk/debug/app-debug.apk`) to deploy.
  - `adb logcat -s Companion:*` to read the app's log tag.
  - Release: `./gradlew assembleRelease`, signed by the operator's release key. The keystore path and passwords come from `~/.gradle/gradle.properties` and **never enter the repo**.

## System Design

One Android app with a mode switcher. Long-lived Bluetooth state lives in one foreground service; the UI binds to it.

```mermaid
flowchart LR
  subgraph Phone["Android app (com.claudesk.companion)"]
    UI["Compose UI<br/>ModeSwitcher: Keyboard&Mouse | Companion"]
    KB["KeyboardMode<br/>soft-keyboard bridge + modifier/arrow/Esc row"]
    TP["Trackpoint<br/>offset → velocity curve"]
    CM["CompanionMode<br/>agent keys, prompt, send, dictate, arrows, Enter"]
    ACT["ClaudeskActions (interface)<br/>M4 impl: HidClaudeskActions"]
    DIC["Dictation<br/>SpeechRecognizer"]
    VAULT["PasswordVault<br/>Keystore + BiometricPrompt"]
    UNL["Unlocker (interface)<br/>HidUnlocker (D1 = Bluetooth HID)"]
    HID["HidService (foreground)<br/>BluetoothHidDevice proxy, registration,<br/>reconnect, report queue"]
    MAP["KeyMapper (pure)<br/>char/chord → HID usage + modifiers (US layout)"]
  end
  MAC["Mac mini<br/>(any app; Claudesk hotkeys)"]
  UI --> KB & TP & CM
  CM --> ACT
  CM --> DIC --> ACT
  ACT --> HID
  KB --> HID
  TP --> HID
  UI --> VAULT --> UNL
  UNL --> HID
  HID --> MAP
  HID -- "Bluetooth Classic HID" --> MAC
```

### Components

- **`HidService`** (`hid/`): a foreground service (`connectedDevice` type). It owns the `BluetoothHidDevice` profile proxy, `registerApp(sdp, qos, callback)`, the pairing/discoverable flow, reconnect to the remembered Mac on start and on drop, and a **single serialized report queue**: every key press, key release and pointer report goes through one queue, so chords and text never interleave. API:
  - `sendChord(chord)`: press the modifiers + key, then release everything.
  - `sendText(text): TypeResult`: types what it can and reports untypable characters, never dropping them silently.
  - `sendPointer(dx, dy, buttons, wheel)`.
  - `state: StateFlow<HidState>` (Unregistered / Registered / Connecting / Connected(device) / Error).
- **`KeyMapper`** (`hid/`, **pure**): maps a character or named chord to an HID usage ID plus modifier bits, for a **US ANSI** Mac layout. It also builds the report descriptor bytes. Fully unit-tested; the layout assumption is checked live in M1.
- **`Trackpoint`** (`pointer/`): a Compose surface with a fixed nub. The drag offset from the nub's centre maps to pointer velocity through a **pure transfer function** (dead zone → gentle ramp → steeper ramp → cap, TrackPoint-style; parameters in settings). A frame-paced loop emits about 100 reports/s while held. Two click buttons plus a scroll strip.
- **`KeyboardMode`** (`ui/keyboard/`): a focused text field that forwards each committed character and IME action to `HidService.sendText`/`sendChord`, plus an on-screen row for what a soft keyboard lacks: ⌘ ⌥ ⌃ ⇧ as sticky modifiers, Esc, Tab, arrows, Enter, Delete. Also the **Launch Claudesk** macro (⌘Space → "Claudesk" → ↵, with short waits between steps).
- **`ClaudeskActions`** (`companion/`, **interface**): the companion's vocabulary of Claudesk operations: `focusWorkspace(n)`, `focusPrompt()`, `sendPrompt()`, `deliverText(text)`, `arrow(dir)`, `enter()`, `escape()`. **M4's only implementation, `HidClaudeskActions`, expresses each one as a Claudesk hotkey** (verified in `../claudesk` 2026-12-07):

  | Action | Hotkey |
  |---|---|
  | `focusWorkspace(n)` | ⌘⇧1–⌘⇧9 (promote the Nth filmstrip tile) |
  | `focusPrompt()` | ⌘⇧O (Prompt panel) |
  | `sendPrompt()` | ⌘↵ |
  | `deliverText(text)` | `focusPrompt()` then `sendText` |

  This interface is the **stable seam** for M5, where a `LinkClaudeskActions` can replace or augment it. It plays the role Claudesk's own `CcSession` trait plays.
- **`CompanionMode`** (`ui/companion/`): the control surface:
  - nine agent keys labelled by slot (no status until M5);
  - Prompt, Send, Dictate;
  - arrows, Enter, Esc;
  - a "used / missed" note for tuning the button set (the M4 deliverable).
- **`Dictation`** (`speech/`): wraps `SpeechRecognizer`. It chooses the on-device recognizer when `isOnDeviceRecognitionAvailable` and `checkRecognitionSupport` allow it, otherwise the default one, and records which ran. Push-to-talk (hold) and tap-to-toggle. The final text goes to `ClaudeskActions.deliverText`. Nothing is sent before the operator releases or stops.
- **`PasswordVault`** (`secrets/`): stores one secret (the Mac login password) under the security model below. API: `set(password)` (biometric-confirmed), `withPassword(activity) { pw -> … }` (one biometric prompt per call; the plaintext exists only inside the callback, as a `CharArray` that is zeroed after), `clear()`.
- **`Unlocker`** (`unlock/`, **interface**): `unlock(password: CharArray)`. D1 (2026-12-09) picked Bluetooth HID, so the one implementation is `HidUnlocker`: it types the password over HID through `HidService`'s report queue, with **no Enter**. No SSH or dongle implementation is built.

### Package layout (single `:app` module; split only when a second module earns it)

```
app/src/main/java/com/claudesk/companion/
  hid/        HidService, KeyMapper, HidDescriptor, ReportQueue
  pointer/    Trackpoint (UI), TransferCurve (pure)
  companion/  ClaudeskActions, HidClaudeskActions
  speech/     Dictation
  secrets/    PasswordVault
  unlock/     Unlocker, HidUnlocker (D1)
  ui/         ModeSwitcher, keyboard/, companion/, settings/
app/src/test/  pure JVM tests (KeyMapper, TransferCurve, HidClaudeskActions sequences, descriptor bytes)
scripts/verify-auto.sh (M2), check-manifest-permissions.sh, check-release-signing.sh + release-cert.sha256
probes/       M1 probe notes and their checks (the throwaway harness is archived at tag m1-probe-harness)
```

## Data Flow (M2–M4)

- **Typing:** IME commit → `KeyboardMode` → `HidService.sendText` → `KeyMapper` → report queue → Bluetooth HID → the Mac's focused app.
- **Pointing:** nub drag offset → `TransferCurve` → `(dx, dy)` about 100 Hz → `sendPointer` → Mac cursor.
- **Agent key N:** `CompanionMode` → `HidClaudeskActions.focusWorkspace(N)` → `sendChord(⌘⇧N)` → Claudesk promotes tile N.
- **Dictation:** hold Dictate → `SpeechRecognizer` (on the phone) → final text → `deliverText` → ⌘⇧O → `sendText(text)`. The operator presses **Send** (⌘↵) separately: dictation never sends a prompt by itself, so a misrecognition can be fixed first.
- **Cold-boot unlock (M3):** Unlock key → `BiometricPrompt` → Keystore decrypts → `Unlocker.unlock(pw)` → typed over HID, no Enter → the plaintext is zeroed.

## Security model

Prior `never-trade-mac-security-for-convenience` and the five grill conditions (vision principle 5):

1. **Hardware-backed key:** AES-256-GCM Keystore key, `setIsStrongBoxBacked(true)`, falling back to TEE only if StrongBox is unavailable. The app records which one it got and shows it in settings.
2. **A fresh strong biometric on every use:** `setUserAuthenticationRequired(true)` + `setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG)` (timeout 0 means per-operation, bound to a `CryptoObject`). **Both fingerprint and face are accepted** (operator, 2026-12-09, WP4b: both are `BIOMETRIC_STRONG` on the Pixel 8a and both unlocked the per-use StrongBox key). Because the face sensor may stop before it sees a face, the Unlock key opens the prompt only on an explicit tap and offers "try face again" (backlog SURFACE-2026-12-09-M3-FACE-PROMPT-TIMING).
3. **New biometric enrollment invalidates the key:** `setInvalidatedByBiometricEnrollment(true)`. On `KeyPermanentlyInvalidatedException` the vault clears itself and asks for the password to be set again.
4. **Never backed up:** `android:allowBackup="false"` plus `dataExtractionRules` excluding everything. The ciphertext lives in app-private storage only.
5. **Only to the paired Mac, never with an automatic Enter (HID path):** the Unlock key is enabled only while `HidState == Connected(pairedMac)`.

**Permission minimalism, enforced mechanically:** in M2–M4 the manifest may request only `BLUETOOTH_CONNECT`, `BLUETOOTH_ADVERTISE` (for discoverability), `RECORD_AUDIO`, `USE_BIOMETRIC`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE` and `POST_NOTIFICATIONS`. **`INTERNET` is forbidden through M4** (D1 = Bluetooth HID, 2026-12-09). `scripts/check-manifest-permissions.sh` checks the **merged** manifest of the built APK (`aapt2 dump permissions` on `app/build/outputs/apk/…`, because libraries can inject permissions) against this allow-list and is part of `verify-auto.sh`. `scripts/check-release-signing.sh` fails any release APK not signed by the key pinned in `scripts/release-cert.sha256`.

**Repo hygiene:** no real hostnames, Tailscale names, Bluetooth device names or account names in docs, probe notes or code. Use placeholders (`<mac-mini>`, `<pixel>`).

## Verification

- **verify-auto:** `./scripts/verify-auto.sh` (lint, ktlint, unit tests, assemble, merged-manifest permission guard).
- **verify-self:** the agent installs on the development phone (the Pixel 8a) over `adb` and reads `adb logcat`. It **cannot** observe the Mac side of HID by itself, except through Mac-side instruments it can run:
  - `ioreg -r -c IOHIDDevice`, captured **while the phone is sending input**, to confirm a live HID keyboard + mouse (`system_profiler SPBluetoothDataType` shows the phone as "Mobile Phone" and not connected whenever it's idle, because the link is on demand: M1 WP1);
  - a scratch text file or a `TextEdit` window it reads back after phone-typed input;
  - `log stream --predicate 'subsystem == "com.apple.bluetooth"'` for drops.

  Pointer feel, biometric prompts and the FileVault screen are **operator-only** checks (verify-human).
- **A cold-boot check needs the operator:** it reboots the Mac the agent runs on, so the agent can't do it.

## Forward compatibility (reserved, not built)

- **M5 Claudesk link:** a `LinkClaudeskActions : ClaudeskActions` plus a status source feeding the agent keys. Transport is undecided: BLE GATT next to HID, LAN/hotspot, or Tailscale even locally (**D2**, M5 research). Whatever it is: explicit pairing plus authentication, never on an open network, and the request goes to `../claudesk/workflow-system/inbox/` as a `feature-request`. Status comes from Claudesk's hook-driven status broadcaster (four states plus the attention overlay), **never from parsing PTY output** (a Claudesk rule).
- **M6 session mode:** a renderer for one workspace's CC pane (**D3**: xterm.js in a WebView vs. a native terminal view; decided at M6). Requires a Claudesk-side pane stream.
- **M7 remote:** the same link over Tailscale only.
- None of this constrains M2–M4 beyond keeping `ClaudeskActions` the only path from companion UI to the Mac.

## Key Decisions

- **Native Kotlin + Compose, not Tauri 2 for Android:** the app's core is Android system APIs, and Claudesk's React is bound to desktop IPC, so a cross-platform shell would add a runtime for no reuse. (research.md)
- **Bluetooth HID only through M4, with no Claudesk change:** Claudesk's existing hotkeys cover the companion's v1 vocabulary. Vision principle 4.
- **`ClaudeskActions` is the stable seam:** companion UI never calls `HidService` directly, so M5 swaps the implementation, not the UI.
- **One serialized HID report queue:** chords, text and pointer reports interleaving would type wrong characters (a modifier held from one chord leaking into another).
- **Dictation never auto-sends:** a misrecognized prompt reaching a yolo-mode CC session is expensive, and the extra Send press is cheap.
- **Unlock never auto-presses Enter (HID path):** grill condition 5.
- **No `INTERNET` permission through M4, guarded mechanically:** M2–M4 have no network need (D1 chose Bluetooth HID), and a missing permission is the strongest guarantee of that.
- **D1 — FileVault unlock path: Bluetooth HID** (operator, 2026-12-09, WP5; chose the recommended option). M3's unlock key types the stored password over the same HID link at the FileVault screen, never followed by Enter. Why: WP1 proved the phone types at the FileVault screen after a cold boot on this Mac, and WP4b showed the Pixel 8a meets stored-password conditions 1–3 (StrongBox key; a fresh fingerprint or face on every use; invalidated by new enrollment). So Remote Login stays off, the app keeps no network permission, and no extra hardware is needed. Rejected: SSH pre-boot (Remote Login always on, plus `INTERNET`, under prior `never-trade-mac-security-for-convenience`; only needed if Bluetooth had failed); the USB-HID dongle (extra hardware; only needed if Bluetooth and SSH both failed); unlock by hand at boot only (no stored secret, but the special-character password on the phone keyboard after every cold boot, which WP1 found fiddly). Evidence: `probes.md` §Milestone 1 verdicts. **Operator's reasons** (inferred by the agent, confirmed by the operator, 2026-12-09): it's the only path that gives a keyboard-free cold-boot unlock without loosening anything on the Mac; the dongle works against travelling with only a Mac mini, a monitor and a phone; and a stored password is acceptable once the five conditions hold, so convenience wins when security is no worse (prior `never-trade-mac-security-for-convenience`, no new prior).
- **Product minSdk 31, kept** (operator, 2026-12-09, WP5; chose the recommended option): the dev phone is the Pixel 8a (API 37). The `<oneplus>` is out of product testing, since it can show layout at most. Raising to 33 was offered (fewer version checks for dictation extras) and not taken. **Operator's reasons** (inferred, confirmed 2026-12-09): lowering it would add old-Android paths for a layout-only phone, raising it buys nothing needed yet, and 31 is what the arch already assumed.
- **US ANSI layout assumption** for HID text: the operator's Mac layout, confirmed live in M1. Untypable characters are reported, never dropped.

## Open decisions

- **D2 — M5 transport** (M5 research).
- **D3 — M6 renderer** (M6).
