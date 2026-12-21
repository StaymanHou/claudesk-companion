---
stage: arch
state: complete
updated: 2026-12-18
---

# Architecture — Claudesk Companion

**Milestone:** **Milestone 5, the Claudesk link (local)**: designed 2026-12-18, see "Milestone 5 design detail". M1–M4 are closed: M1 probes (2026-12-09), M2 keyboard & mouse mode (2026-12-12, go), M3 biometric login key (2026-12-13, go), M4 companion mode over Bluetooth (2026-12-18, go, provisional; the dogfood day is carried by backlog SURFACE-2026-12-17-M4-DOGFOOD-DAY-VERDICT). Their design detail and the M2–M4 revision log are archived with their milestones (`archive/milestone-2-keyboard-and-mouse-mode/arch-m2-design-detail.md`, `archive/milestone-3-biometric-login-key/arch-m3-design-detail.md`, `archive/milestone-4-companion-mode-over-bluetooth/arch-m4-design-detail.md` and `arch-revisions-m2-to-m4.md`). Through M4 the phone talks to the Mac **only over Bluetooth HID** (D1, 2026-12-09). **M5 adds a second channel, a mutually authenticated TLS link to Claudesk over Tailscale or a trusted Wi-Fi (D2, 2026-12-18)**. **Companion mode moves onto it entirely:** it acts on Claudesk directly, never through OS keystrokes, with the shortcut row as the one HID exception (prior `companion-talks-to-claudesk-not-the-os`, 2026-12-18). Bluetooth HID stays for Keyboard & mouse, Unlock and Launch Claudesk. M6 and M7 are not designed here: only their seams are reserved (see "Forward compatibility").

## Tech Stack

- **Language: Kotlin** (current stable, K2 compiler). The app is built on Android-only system APIs (HID device, biometric + Keystore, speech, foreground services), and Kotlin is their first-class language. (research.md)
- **UI: Jetpack Compose (Material 3), dark theme only**, matching Claudesk's always-dark rule. Compose's pointer-input APIs give the trackpad low-latency, multi-touch finger positions without a custom `View`.
- **Bluetooth HID: platform `android.bluetooth.BluetoothHidDevice`** (Classic Bluetooth HID device role), with one combined keyboard + mouse report descriptor. No third-party Bluetooth library.
- **Biometrics + secrets: `androidx.biometric` 1.4.0 (+ `biometric-compose`), its new launcher API (`rememberAuthenticationLauncher`, `AuthenticationRequest.Biometric` with `Strength.Class3(CryptoObject)`, the former `BIOMETRIC_STRONG`), + an Android Keystore AES-GCM key.** No `androidx.security:security-crypto` (deprecated). See "Security model" and `archive/milestone-3-biometric-login-key/arch-m3-design-detail.md`.
- **Speech: platform `android.speech.SpeechRecognizer`**: on-device when available, else the default recognizer.
- **SSH: none.** D1 picked Bluetooth HID (2026-12-09), so no SSH client library is added.
- **Claudesk link (M5): platform TLS 1.3 (`javax.net.ssl`, Conscrypt) over a plain `Socket`, newline-delimited JSON** (`kotlinx.serialization`), a client certificate from an **Android Keystore** EC key. There is no HTTP or WebSocket library (no OkHttp). **QR scanning: Google code scanner** (`com.google.android.gms:play-services-code-scanner`; no `CAMERA`). The transport is D2 (Tailscale + trusted Wi-Fi); see "Milestone 5 design detail".
- **Build:** Gradle (Kotlin DSL) with the wrapper checked in, **Android Gradle Plugin 9.5.x** with its **built-in Kotlin** (no `org.jetbrains.kotlin.android` plugin; `org.jetbrains.kotlin.plugin.compose` for the Compose compiler; the Kotlin version is the one AGP bundles unless something forces newer), **Compose BOM 2026.08.00 or newer** (needs compileSdk 37, AGP ≥ 9.1.1), version catalog (`gradle/libs.versions.toml`) with exact patch versions pinned at scaffold time. **minSdk 31** (`createOnDeviceSpeechRecognizer`, the Android 12 Bluetooth permission model), targetSdk/compileSdk = current stable. _[Confirmed by the operator at WP5, 2026-12-09: the Pixel 8a (API 37) installs it. The `<oneplus>` (Android 9) is out of product testing: it can't be a Bluetooth keyboard, hold the unlock key or dictate offline (`probes.md` §WP4 capability table), so lowering minSdk for it would buy layout checks only.]_
- **Lint and format:** Android Lint + ktlint via `org.jlleitschuh.gradle.ktlint` (15.x, which supports built-in Kotlin; its `ktlintCheck` task is the one `verify-auto.sh` runs). Warnings are errors in the verify gate.
- **Tests:** JUnit 5 (plain JUnit Jupiter, `testOptions.unitTests.all { it.useJUnitPlatform() }`, no third-party Android JUnit plugin, since every planned test is a local JVM test) + `kotlin.test` for pure JVM logic. Device-level checks run on the development phone, the **Pixel 8a** (see "Verification"). _[2026-12-08, operator, final: the Pixel 8a is the dev phone. An earlier same-day plan used the `<oneplus>`, but WP4 found it can't be a Bluetooth keyboard.]_ The emulator has no Bluetooth HID, so it isn't a verification target for HID.
- **Database / infrastructure:** none. Settings go in Jetpack DataStore (paired-device address, pointer speed). The only secret is the encrypted password blob (see below). No server of our own. There was no network permission in M2–M4 (D1 = Bluetooth HID); from M5 the app holds `INTERNET` for the Claudesk link only. The link's pins (Claudesk's certificate fingerprint) go in DataStore, and the phone's private key stays in Keystore.
- **Application id:** `com.claudesk.companion`. Debug builds install as `com.claudesk.companion.debug` (`applicationIdSuffix`), a separate app beside the release one, so a debug install never replaces the release app whose key must never change.

## Dev Environment

**Host-based (opt-out from Docker), with justification:**
- Android builds deploy to a **physical phone over `adb`** (USB or wireless debugging). Docker Desktop on macOS cannot pass USB devices through, and the emulator has no Bluetooth HID, which is the app's core. The same reasoning Claudesk records for Tauri applies: the toolchain targets host hardware.
- **Toolchain (installed at WBS WP3, 2026-12-08):** OpenJDK 21 (Homebrew `openjdk@21`; the Temurin cask needs sudo), the Android command-line tools (Homebrew cask `android-commandlinetools`) with `platform-tools`, `platforms;android-37.x` and `build-tools;37.0.0`, and `adb` from Homebrew `android-platform-tools`. Gradle comes from the wrapper. `JAVA_HOME` and `ANDROID_HOME` are set in `~/.zprofile`, so non-login shells (the agent's) run Gradle as `zsh -lc './gradlew …'`.
- **Canonical commands** (all from the repo root):
  - `./scripts/verify-auto.sh`: the **single per-phase verify-auto gate**. Runs `./gradlew ktlintCheck lintDebug testDebugUnitTest assembleDebug`, then the manifest-permission guard (see "Security model") and the input-safety pins (`scripts/check-adb-input-safety.sh`: every script that sends adb input uses the focus guard).
  - `./gradlew installDebug` (or `adb install -r app/build/outputs/apk/debug/app-debug.apk`) to deploy.
  - `adb logcat -s 'Companion:*'` to read the app's log tag.
  - `scripts/check-ui-safe-area.sh <package> "<expected text>"`: the on-device layout guard (app in front, phone unlocked). Every text-bearing or clickable node must lie inside the safe area read from `dumpsys window`. Self-tested from fixtures by `scripts/test-check-ui-safe-area.sh`.
  - Release: `./gradlew assembleRelease`, signed by the operator's release key. The keystore path and passwords come from `~/.gradle/gradle.properties` and **never enter the repo**.

## System Design

One Android app with a mode switcher. Long-lived Bluetooth state lives in one foreground service; the UI binds to it.

```mermaid
flowchart LR
  subgraph Phone["Android app (com.claudesk.companion)"]
    UI["Compose UI<br/>ModeSwitcher: Keyboard&Mouse | Companion"]
    KB["KeyboardMode<br/>soft-keyboard bridge + modifier/arrow/Esc row"]
    TP["Trackpad<br/>finger delta × speed gain"]
    CM["CompanionMode<br/>agent keys, prompt, send, dictate, arrows, Enter"]
    ACT["ClaudeskActions (interface)<br/>HidClaudeskActions (M4) · LinkClaudeskActions (M5)"]
    LINK["LinkHub (M5)<br/>mutual TLS 1.3, JSON lines<br/>tailnet leg + trusted Wi-Fi leg"]
    DIC["Dictation<br/>SpeechRecognizer"]
    VAULT["PasswordVault<br/>Keystore + BiometricPrompt"]
    UNL["Unlocker (interface)<br/>HidUnlocker (D1 = Bluetooth HID)"]
    HID["HidService (foreground)<br/>BluetoothHidDevice proxy, registration,<br/>reconnect, report queue"]
    MAP["KeyMapper (pure)<br/>char/chord → HID usage + modifiers (US layout)"]
  end
  MAC["Mac mini<br/>(any app; Claudesk hotkeys)"]
  CDK["Claudesk companion listener (M5, built by Claudesk)<br/>tailnet address; Wi-Fi address on trusted networks only"]
  UI --> KB & TP & CM
  CM --> ACT
  CM --> DIC --> ACT
  ACT --> HID
  ACT --> LINK
  LINK -- "TLS over Tailscale or trusted Wi-Fi" --> CDK
  LINK -- "workspaces, status, focus" --> CM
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
  - `state: StateFlow<HidState>` (Unregistered / Registered / Connecting / Connected / Error). Which host is connected is the service's business (`HostPolicy`), not a field of the state.
  - **As built (M2):** callers reach the service through `HidHub` (the process-wide handle) and enqueue `HidItem`s (key, chord, text, wait, pointer). The link and lifecycle rules are pure, unit-tested classes: `LinkController` (connect, readiness, retry, timeout), `HostPolicy` (which host is adopted), `IdleStopPolicy` and `UiPresence` (idle stop).
- **`KeyMapper`** (`hid/`, **pure**): maps a character or named chord to an HID usage ID plus modifier bits, for a **US ANSI** Mac layout. It also builds the report descriptor bytes. Fully unit-tested; the layout assumption is checked live in M1.
- **`Trackpad`** (`pointer/`, revised 2026-12-12 from a trackpoint): a laptop-style trackpad. One finger moves the pointer by its movement (position control, a mild speed-based gain), two fingers scroll, and a tap on the pad does nothing. Dedicated Left/Right click buttons sit below it. A frame-paced loop emits about 100 reports/s while a finger is down. One setting: pointer speed.
- **`KeyboardMode`** (`ui/keyboard/`): a focused text field that forwards each committed character and IME action to `HidService.sendText`/`sendChord`, plus an on-screen row for what a soft keyboard lacks: ⌘ ⌥ ⌃ ⇧ as sticky modifiers, Esc, Tab, arrows, Enter, Delete. Also the **Launch Claudesk** macro (⌘Space → "Claudesk" → ↵, with short waits between steps).
- **`ClaudeskActions`** (`companion/`, **interface**): the companion's vocabulary of Claudesk operations: `focusWorkspace(n)`, `focusPrompt()`, `sendPrompt()`, `deliverText(text)`, `arrow(dir)`, `enter()`, `escape()`. **M4's only implementation, `HidClaudeskActions`, expresses each one as a Claudesk hotkey** (verified in `../claudesk` 2026-12-07):

  | Action | Hotkey |
  |---|---|
  | `focusWorkspace(n)` | ⌘⇧1–⌘⇧9 (promote the Nth filmstrip tile) |
  | `focusPrompt()` | ⌘⇧O (M4 WP1: Claudesk v0.11.3 made ⌘⇧O always focus the Prompt editor, caret at the end; re-checked 2026-12-16; see "Milestone 4 design detail") |
  | `sendPrompt()` | ⌘↵ |
  | `deliverText(text)` | one `HidItem.TextRun` at the caret (dictation focuses the Prompt editor once, when it starts) |

  This interface is the **stable seam** for M5, where a `LinkClaudeskActions` can replace or augment it. It plays the role Claudesk's own `CcSession` trait plays.
- **`CompanionMode`** (`ui/companion/`): the control surface:
  - nine agent keys labelled by slot (no status until M5);
  - Prompt, Send, and Dictate (tap to start and stop; swipe up to send);
  - arrows, Enter, Esc;
  - a usage record (per-key counts) for tuning the button set (the M4 deliverable).
- **`Dictation`** (`speech/`): a pure `DictationSession` over a `RecognizerPort` (adapter: `SpeechRecognizer`, on-device first, else the default one, recording which ran). Tap Dictate to start, tap again to stop; continuous capture. **Near-streaming:** each finished segment, after `VocabularyFixups`, is typed into the Prompt panel as soon as it arrives (`ClaudeskActions.deliverText`), so the operator reads it on the Mac and corrects by dictating. Send stays its own press. Revised 2026-12-16 (operator; replaces the 2026-12-13 phone draft + Deliver); see "Milestone 4 design detail".
- **`PasswordVault`** (`secrets/`): stores one secret (the Mac login password) under the security model below. **As built (M3 WP2):** the biometric prompt sits outside the vault. `beginStore()` → prompt with its cipher → `store(session, CharArray)`; `beginUnlock()` → prompt → `withPassword(session) { pw -> … }` (the plaintext exists only inside the callback, as a `CharArray` zeroed after); `clear()`; `state: StateFlow<VaultState>` (`Empty` / `Stored` / `Invalidated`). It has no Android imports: `VaultKey` (the Keystore) and `FileBlobStore` sit behind interfaces.
- **`Unlocker`** (`unlock/`, **interface**): `unlock(password: CharArray)`. D1 (2026-12-09) picked Bluetooth HID, so the one implementation is `HidUnlocker`: it types the password over HID through `HidService`'s report queue, with **no Enter**. No SSH or dongle implementation is built.

### Package layout (single `:app` module; split only when a second module earns it)

```
app/src/main/java/com/claudesk/companion/
  hid/        HidService, HidHub, HidItem, HidState, SecretRun → KeyRun (shared by Secret and TextRun, M4), LinkController / HostPolicy / IdleStopPolicy / UiPresence (pure), KeyMapper, HidDescriptor, PointerSink
  settings/   CompanionSettings (DataStore)
  pointer/    Trackpad (UI), PointerSpeedSheet, PointerMotion / TrackpadGain / OneEuroFilter / TwoFingerScroll / ScrollMapper / ReportPacer (pure), PointerController
  companion/  ClaudeskActions, HidClaudeskActions, KeyUsage (M4)
  speech/     DictationSession (pure), RecognizerPort, AndroidRecognizer, VocabularyFixups (pure)  (M4)
  link/       LinkHub, LinkProtocol (pure), LinkClaudeskActions, PairingFlow (pure), LinkKey (Keystore)  (M5)
  secrets/    PasswordVault, VaultKey (Keystore), VaultBlob (pure: file format), PasswordRule (pure: allowed characters)  (M3)
  unlock/     Unlocker, HidUnlocker (D1), UnlockKeys (pure: password → key items, never Enter)  (M3)
  ui/         ModeSwitcher, ConnectionStrip, keyboard/ (KeyboardMode, HidInputConnection, ImeTranslator, ModifierRow), unlock/ (UnlockKey, MacPasswordSheet) (M3), companion/ (CompanionMode, AgentKeys, NavCluster, DictationView, UsageView) (M4)
app/src/test/  pure JVM tests (KeyMapper, PointerMotion and the trackpad maths, HidClaudeskActions sequences, descriptor bytes)
scripts/verify-auto.sh (the gate), check-manifest-permissions.sh, check-release-signing.sh + release-cert.sha256, check-adb-input-safety.sh, check-ui-safe-area.sh, check-ime-bridge.sh, check-hid-hello.sh, lib-adb-guard.sh + lib-mac-focus.sh (the phone-side and Mac-side input guards), test-*.sh
probes/       probe notes' checks and the per-WP device drivers (m2wp2/ … m2wp6/; the throwaway M1 harness is archived at tag m1-probe-harness)
```

## Data Flow (M2–M4)

- **Typing:** IME commit → `KeyboardMode` → `HidService.sendText` → `KeyMapper` → report queue → Bluetooth HID → the Mac's focused app.
- **Pointing:** finger position → 1€ filter → movement × `TrackpadGain` → `(dx, dy)` about 100 Hz → `HidItem.Pointer` → Mac cursor.
- **Agent key N:** `CompanionMode` → `HidClaudeskActions.focusWorkspace(N)` → `sendChord(⌘⇧N)` → Claudesk promotes tile N.
- **Dictation (M4, near-streaming):** tap Dictate → `focusPrompt()` (⌘⇧O, once) → `SpeechRecognizer` on the phone → each committed segment → `VocabularyFixups` → `deliverText` → one short `HidItem.TextRun` into the Prompt panel, while the operator keeps talking (segments that arrive while one types wait their turn on the phone, in order) → the partial (words still being recognized) shows only on the phone → the operator reads the text on the Mac and corrects by dictating ("no, I meant …") → tap Dictate to stop (the last segment still types) → swipe up on Dictate to send (⌘↵). Dictation never sends a prompt by itself.
- **Agent key N → menu answer (M4):** ⌘⇧N promotes tile N, and Claudesk focuses its CC terminal → ↑/↓ and Enter pick an `AskUserQuestion` option directly.
- **Cold-boot unlock (M3):** Unlock key (link ready to the paired Mac) → cipher initialised for decrypt → biometric prompt with that `CryptoObject` → Keystore decrypts the stored blob (`vault-a.bin` or `vault-b.bin`) into a `CharArray` → `HidUnlocker` maps it to one redacted `HidItem.Secret` (no Enter, ever) → HID queue → the FileVault field → the plaintext and key arrays are zeroed. The operator presses ⏎ themselves.

## Milestone 4 design detail (archived)

Companion mode over Bluetooth HID, as built through WBS WP9 (M4 closed go, provisional, 2026-12-18): `archive/milestone-4-companion-mode-over-bluetooth/arch-m4-design-detail.md`. From M5, Companion no longer falls back to it: with the link down, Companion's Claudesk keys are disabled (prior `companion-talks-to-claudesk-not-the-os`). Only the shortcut row still goes over HID.

## Milestone 5 design detail

Scope: **the Claudesk link (local)**: live status on the agent keys, and **every Companion key as a direct call into Claudesk** (focus a workspace, terminal keys, deliver text, send, Clear, Restore, scroll a panel, drive the project picker, bring Claudesk to the front). Shortcut row excepted. It runs over a **paired, mutually authenticated** connection. Source: `research.md` (2026-12-18, with its operator revision) and the four M5 backlog inputs (button-set findings, zh dictation, the two scroll items).
- **Claudesk builds the listener, not this repo.** It goes as one `feature-request` to `../claudesk/workflow-system/inbox/` (copy in `workflow-system/outbox/`), carrying the protocol below as the proposal. Claudesk decides the implementation (vision principle 7).
- **Companion talks to Claudesk, not the OS** (operator, 2026-12-18, M5 WP2 verify-human; prior `companion-talks-to-claudesk-not-the-os`). Every Companion key that acts on Claudesk is a link call that names its workspace, so it works **whether Claudesk is in front or not** and can't land in another window.
  - **There is no HID fallback for those keys:** with the link down they are disabled ("Claudesk link is off").
  - A **Focus Claudesk** key (`activate`) brings the window forward when the operator wants to look.
  - **The one exception is the shortcut row** (⌘Tab, ⌘Space, ⌃↑, ⌘C, ⌘V, ⌘Z), which stays as HID keystrokes, by the operator's choice.
  - Bluetooth HID otherwise serves Keyboard & mouse mode, Unlock and Launch Claudesk, unchanged.
  - This replaces the arch's first draft (HID as Companion's fallback, plus "focus-aware" refusals while Claudesk isn't in front).

### D2: the transport is hybrid (operator, 2026-12-18)
- **Tailscale, always.** Claudesk listens on its tailnet address (100.x), never on `0.0.0.0`. The phone reaches it through the Tailscale app's VPN. That path works on client-isolated conference or hotel Wi-Fi, and it is M7's transport already.
- **Direct Wi-Fi, only on networks the operator marks trusted** (home, office, the phone's own hotspot). On those networks only, Claudesk also listens on its Wi-Fi address. **There is no Bonjour** (Claudesk M21, 2026-12-18: on macOS every Bonjour operation needs the Local Network privacy permission, a prompt plus Info.plist entries, while plain TCP listening needs none). This is the offline and fast path. Probed (WP1, 2026-12-18): away from home Tailscale was slower: through a relay on the hotspot (DERP, ~300 ms a connect against ~65 ms for direct Wi-Fi there) and ~400 ms on cellular; with no upstream at all, an already-up Tailscale found a direct path after one 5 s timeout (a cold start offline is untested). Direct Wi-Fi works either way.
  - **Claudesk identifies a network by its default gateway's MAC address + subnet**, read from the routing and ARP tables. No permission is needed. The Wi-Fi name (SSID) needs Location Services on macOS 14.4+ (research), so it isn't used. A spoofed gateway only opens the port: an unpaired device still fails the TLS handshake.
  - Trust is a per-network switch in Claudesk, **off by default**, with an "untrust" (confirm-free, since it is reversible). The listener **closes on the Wi-Fi address the moment the Mac's network changes**, and reopens only on a network trusted before.
- **The phone tries both legs together** (tailnet address, plus the Wi-Fi address on this network: **the last one Claudesk reported**, in `hello.lan` on either leg or in the pairing QR's `lan=`, cached on the phone; operator, 2026-12-18, after Claudesk dropped Bonjour. It replaces WP1's "Bonjour first, else the last address Claudesk reported". `hello.lan` is accepted by Claudesk and ships with its Wi-Fi listener WP; until then the QR's `lan=` is the only source).
  - **Only the Wi-Fi leg needs `ACCESS_LOCAL_NETWORK`** (probed WP1: the Wi-Fi leg fails silently without it, a TCP timeout; the tailnet leg doesn't need it). *As built (WP4, D-c):* no dialog appears on its own. With a Wi-Fi address known and the grant missing, the Wi-Fi leg is skipped (`link: wifi leg skipped reason=permission`), the tailnet leg proceeds, and the strip shows `Direct Wi-Fi to Claudesk needs local network access` with **Allow**, which asks for the permission; a grant reconnects with both legs, a denial keeps the notice. **The first leg whose `hello` arrives wins** (D-e: in TLS 1.3 only the first read proves Claudesk accepted the client certificate); the loser is closed at once; connect + handshake time out at 5 s a leg. **One Wi-Fi address is cached** (D-a): the QR's `lan=` seeds it, any `hello.lan` replaces it, a `hello` without `lan` keeps it. Both legs authenticate identically, so the carrier never changes what the phone trusts.
- **With no leg up, the app shows "Claudesk link: off"** on the connection strip, and every Companion key except the shortcut row is disabled with that reason (prior `visible-block-over-silent-buffer`). Keyboard & mouse is unaffected.

### Pairing (QR, operator 2026-12-18) and authentication
- **Mutual TLS 1.3 with pinned keys on both sides.** There's no CA and no PSK crypto: the QR code carries Claudesk's key fingerprint out of band, so Android's TLS (Conscrypt) and Rust's (`rustls`) do the cryptography. That takes the place of research's Noise `XXpsk3` (research → Revision).
  - **The phone's key** is an Android Keystore EC P-256 key (non-exportable, `setUnlockedDeviceRequired(true)`; **StrongBox**, probed WP1: a signature ~40 ms, a connect still ~90 ms on Wi-Fi; the TEE only if StrongBox key generation fails), with a self-signed certificate, used through an `X509ExtendedKeyManager`. **Claudesk requires exactly this:** an ECDSA P-256 client certificate, TLS 1.3 only, the client certificate mandatory. It also asked (M21) that the key work only while the phone is unlocked, since a paired phone is the operator's keyboard with no per-command confirm: `setUnlockedDeviceRequired(true)` already does that. It needs no biometric per connection: the link is not a secret, and the phone is unlocked whenever the app is in front. *As built (WP4 P3.8, operator chose to keep the flag):* when Keystore still refuses the key after an unlock (seen twice in WP4, keystore2 `LOCKED` while Android counted the phone unlocked), the handshake failure is classified by asking the key (`LinkKey.canSign()`), and the link reads `Refused(key_locked)` (strip: `Link refused: unlock the phone with your PIN`), never a network error; it doesn't retry until the UI returns.
  - **Claudesk's key** is Claudesk's business: P-256 / SHA-256, self-signed; `fp` is the SHA-256 of its DER encoding, in hex.
- **The ceremony:**
  1. In Claudesk, the operator clicks "Pair phone". It shows a QR code, `claudesk-companion://pair?v=1&ts=…&lan=…&fp=…&code=…`: `v`, tailnet `host:port` **if Tailscale is up** (`ts=` is optional since Claudesk M21 WP5, 2026-12-21: on a trusted network with Tailscale down the QR carries `lan=` alone; the phone needs at least one of the two, and a `lan`-only pairing goes straight to the Wi-Fi leg; phone side in WBS WP6), the Wi-Fi `host:port` if the current network is trusted, `fp` (the SHA-256 of Claudesk's certificate) and `code` (128-bit, single use, expires after 2 minutes).
  2. The phone scans it with **Google's code scanner** (`play-services-code-scanner`; **no `CAMERA` permission**, probed WP1). Its module may need a first-use download: the phone checks with `ModuleInstallClient` and shows "Getting the scanner ready…" while `installModules` runs. It also brings Google's telemetry transport (`datatransport`: `INTERNET` + `ACCESS_NETWORK_STATE`, both on M5's list anyway), **accepted by the operator** (WP1). The scan result is never logged (its length only).
  3. The phone connects, pins `fp`, and sends `pair {code, phone_label}` under its client certificate, **within 10 s of the handshake**; on a pairing connection `pair` is the only message accepted. **Any attempt consumes the code, right or wrong:** a wrong code closes the connection, and the operator clicks "New code" in Claudesk for another.
  4. Claudesk asks **"Pair this phone?"**; the operator clicks Confirm. Claudesk pins the phone's certificate and the phone stores Claudesk's.
  5. **Pairing finishes on the same connection:** after `result {ok: true}` it continues authenticated, and `hello`, `workspaces` and `focus` follow on it. The phone doesn't reconnect. Later connections need no QR.
- **One phone ↔ one Claudesk** (vision: one phone paired to one Mac). Pairing again replaces the old pin. **Unpair** on either side asks first (prior `confirm-destructive-actions`) and deletes the pins and the phone's key; the phone's side sends `unpair {}` when the link is up. **Unpair on either side, and Claudesk's "Reset link key", give Claudesk a new key**, so the old `fp` is dead: **a handshake that fails against the stored `fp` reads on the phone as "Pair again"**, not as a network error. There is no Pair Phone key on the phone (Claudesk offered ⌘⇧M over HID; operator, 2026-12-18: skipped, pairing is one-time, since the phone's link key isn't bound to biometric enrollment).
- **Logs:** no addresses, names, fingerprints or codes; the leg (`tailnet`/`wifi`) and counts only (repo hygiene + the M4 "no text in logcat" rule).

### Protocol v1 (as adopted by Claudesk M21, 2026-12-18)
Claudesk took the link as its milestone **M21** and adopted the proposal with 11 changes (reply `workflow-system/inbox/archive/2026-12-18-claudesk-m21-companion-link-reply.md`). The table is the adopted protocol. Newline-delimited JSON over the TLS stream, the same shape as Claudesk's hook socket, with **snake_case field names exactly as Claudesk's serde DTOs** (its IPC convention). Workspaces are addressed by `workspace_id`, never by slot, so a reorder can't redirect a call.
- **`workspace_id`s last one Claudesk launch** (`ws-N`, reset at every start). Each `workspaces` snapshot is authoritative, and the phone never stores an id across a reconnect.
- Each request carries `req_id`, and Claudesk answers **`result {req_id, ok, error?}`, where `error` is `{code, message}`**. The phone branches on `code` (`unknown_workspace`, `surface_absent`, `too_large`, `bad_request`, `timeout`, `pairing_declined`, `not_in_pairing_mode`, `internal`); `message` is plain words it may show.

| Direction | Message | Meaning |
|---|---|---|
| C → P | `hello {protocol, claudesk_version, identity, lan?}` | first line; the phone refuses the link visibly on a protocol mismatch. **`identity`** is `prod` or `dev`, shown on the phone so a dev build paired for testing is never mistaken for the real one (prod listens on 47823, dev on 47824; the port travels in the QR). **`lan`** is the Wi-Fi listener's `host:port`, the QR's `lan=` form, present only while the current network is trusted and the Wi-Fi listener is up, a fresh value on every `hello` (asked 2026-12-18 at the operator's request, **accepted by Claudesk** as its protocol delta 12; live on Claudesk's dev build since M21 WP5, 2026-12-21: absent, no key, whenever the Wi-Fi listener is down) |
| C → P | `workspaces {items: [{slot, workspace_id, name, display_state, remote, agent, commands}]}` | full ordered snapshot in filmstrip order, on connect and on any change (open, close, reorder; **there is no rename**: a workspace's name comes from its folder and never changes while it is open). **`slot`** is 1–9, as ⌘⇧digit addresses the tile, and **`null` from the 10th tile on** (Claudesk M21 WP3 as-built). **`agent`** is `claude` or `agy`. **`commands`** is the subset of `["clear", "session_restore"]` that workspace supports right now, exactly when Claudesk shows those buttons (Restore only with the workflow feature gate on; an `agy` workspace may have `[]`): **the phone hides a key that is absent**, and one sent anyway gets `surface_absent` |
| C → P | `status {workspace_id, display_state, link?}` | from the status broadcaster through **`display_state`** (`idle`, `running`, `awaiting_input`, `background_work`, `unknown`; the filmstrip's funnel), so a verify-human pause reads `awaiting_input` (blue) as on the filmstrip. An `agy` workspace sends only the states its hooks report; `link` is present only while the remote-link overlay is live |
| C → P | `focus {claudesk_active, workspace_id?, panel}` | the center-stage workspace (Dictate's and the keys' target), where keys land inside it (`panel`: `prompt`/`terminal`/`picker`/`other`, shown on the phone), and whether Claudesk is in front (shown on the phone as information only, never gating a key); sent on every change |
| P → C | `focus_workspace {workspace_id}` | bring Claudesk to the front and promote that workspace; sets its key target to `terminal` |
| P → C | `deliver_text {workspace_id, text}` | append to that workspace's Prompt draft, with the caret at the end; **never sends**; UTF-8, so any language; **at most 16 KiB of UTF-8 bytes** (中文 is 3 bytes a character), else `too_large`; an empty string is a no-op success. Sets the key target to `prompt` |
| P → C | `send_prompt {workspace_id}` | the Send button's action; only ever on a separate press |
| P → C | `run_command {workspace_id, command: clear\|session_restore}` | what the header buttons do; only for a command in that workspace's `commands` |
| P → C | `scroll {workspace_id, panel: left\|right, lines}` | scroll a panel, no pointer involved; `lines` clamped to ±500 |
| P → C | `keys {workspace_id, keys}` | deliver keys to **that workspace's key target in Claudesk** (the CC terminal, left, or the Prompt editor, right), **not through macOS**: named keys (`up`/`down`/`left`/`right`/`enter`/`esc`/`tab`/**`backspace`**) and text tokens of at most 8 characters (`"1"`…`"5"`, `"A"`…`"C"`); **at most 64 entries a call**, else `too_large`. After an agent tile they answer `AskUserQuestion` in the terminal; after dictation the tokens go into the Prompt (operator: numbers and letters are hard to dictate). In the Prompt editor `enter` is a newline and never sends |
| P → C | `activate {}` | bring Claudesk's window to the front (the Focus Claudesk key) |
| P → C | `new_workspace {}` · `picker {action: up\|down\|enter\|cancel}` | open the project picker and move through it |
| P → C | `unpair {}` | the phone's Unpair; same effect as Unpair in Claudesk, answered with `result` before the connection closes |
| both | `ping` / `pong` every 10 s | a leg with no pong in 25 s counts as down |

**Where `keys` land (Claudesk M21).** Claudesk keeps a per-workspace key target, `terminal` (the default) or `prompt`: real focus inside Claudesk updates it, `focus_workspace` sets `terminal` and `deliver_text` sets `prompt`. `keys` go to that target **for any workspace, center stage or not** (macOS has one real focus, so this is what "the focused element inside a background workspace" means). `focus.panel` reports the center-stage workspace's target, or `picker`/`other`. **Order (Claudesk, 2026-12-18):** requests on one connection are handled strictly in arrival order, one at a time, so a `keys` sent after a `deliver_text`, before its `result`, lands after the text, in the Prompt. **Except after a `timeout` error** (no webview answer within 5 s; since M21 WP4, 2026-12-21, every request also has **one overall deadline of about 7 s**, past which Claudesk answers `timeout` and runs the next queued request; WP6 checks the phone's 10 s request timeout against it, including time spent queued behind earlier requests): that request's effect is unknown and may apply late, after the next one. So after a `timeout` the phone doesn't assume order: it holds `keys` for that workspace until a fresh `deliver_text` succeeds or the next snapshot re-syncs it.

Also in the request, with no protocol change: **the filmstrip divider after tile 5** (positional, shown from 6 workspaces; **shipped** by Claudesk as a separate task), and `focus_workspace` focusing the CC terminal as ⌘⇧N does today. ⌘⇧O focusing the Prompt editor already shipped (v0.11.3).

### Phone side (`link/`, new package)
- **`LinkHub`** (the one link, like `HidHub`): it runs while the UI is in front, plus the same 10-minute idle stop as HID (`UiPresence`/`IdleStopPolicy`), inside the existing process. **No new foreground-service type.** *As built (WP4, 2026-12-19):* Android 17 cuts a backgrounded process's network a few seconds after the UI leaves unless a foreground service holds it, so the link outlives the UI until the idle stop only while `HidService`'s FGS runs (a paired Mac, reachable or not); otherwise it drops (`ui=away`) and reconnects in ~100 ms on return (SURFACE-2026-12-19-LINK-NEEDS-HID-FGS-IN-BACKGROUND). It owns the legs, the handshake, the reader loop and `state: StateFlow<LinkState>` (`NotPaired`/`Off`/`Connecting`/`Up(leg)`/`Refused(reason)`). *As built (WP4, D-d):* `Refused(protocol | pair_again | key_locked)` doesn't retry until the network changes, the UI comes back or the pins change; network failures retry with backoff 1, 2, 4, 8, 16, 30 s (cap), reset by a network change, the UI's return, or a connection that stayed up ≥ 30 s. Health: a 1 s tick pings every 10 s and drops a leg silent for 25 s (`reason=silent`). The strip's second line shows the state ([`linkView`](../../app/src/main/java/com/claudesk/companion/ui/LinkView.kt)). Network changes come through `ConnectivityManager` callbacks.
- **`LinkProtocol`** (**pure**): message encode/decode, `req_id` matching (and, after a `timeout` error, `keys` held until the workspace re-syncs), the `error {code, message}` object, protocol-version check, the limits (`keys` ≤ 64 entries and tokens ≤ 8 characters, `deliver_text` ≤ 16 KiB of UTF-8 bytes, `scroll` ±500) checked before sending, the snapshot → `AgentTiles` model. Unit-tested against fixture lines.
- **`LinkClaudeskActions : ClaudeskActions`**: the M5 implementation behind the M2 seam, and **the only one Companion's Claudesk keys use**. Companion UI keeps calling `ClaudeskActions`, which grows `terminalKeys`, `activate`, `runCommand`, `scroll` and `picker`. With the link down every call is refused visibly. `HidClaudeskActions` retires from Companion. The shortcut row keeps sending its chords through `HidHub` directly, a separate path (`ShortcutRow`).
- **`PairingFlow`** (pure state machine + adapters): scan → connect → `pair` → wait for Claudesk's Confirm → store the pins, then carry on as the link on the same connection. Cancelled, expired, wrong (`pairing_declined`, the code is spent) and "not in pairing mode" each show why. A handshake failing against the stored `fp` → "Pair again".
  - *As built (WP5, 2026-12-21; plan D-a…D-h in `workflow-system/state/wip/m5-wp5-pairing.md`):*
    - **Where:** a **Claudesk panel** (bottom sheet) from the strip's link line, beside the Mac panel; the line itself offers **Pair** while not paired. No settings screen (prior `input-device-first`).
    - **Scanner:** `QrScanner` port, `GmsQrScanner` (QR only; "Getting the scanner ready…" while the module installs). The payload's length only in logs.
    - **Flow:** `LinkHub.pairUri` stops the link while pairing (pins kept) and runs `PairingFlow` on a pairing thread, **one leg at a time** (the Wi-Fi leg only when the tailnet leg failed before `pair` was sent: every attempt spends the code). `LinkConnection.openPairing` pins the QR's `fp`, sends `pair {req_id, code, phone_label}` at once (`phone_label` = `Build.MODEL`, operator-approved), waits ≤ 130 s for the `result`, and on `ok` reads `hello` on the same connection, which the engine adopts (pins stored first).
    - **Ends and words:** unreachable, key mismatch, not pairing (a TLS alert: Claudesk has no pairing open), code refused (EOF after `pair`), declined, timed out, dropped, key locked, invalid, cancelled — each with its message (`PairingFlow.message`). The QR has no timestamp, so expiry is Claudesk's answer, not a phone check.
    - **Re-pair and Unpair:** a failed re-pair restarts the link on the old pins; Pair again and Unpair confirm in a dialog; Unpair sends `unpair {}` when up (≤ 5 s for its `result`), then deletes the pins and the link key.
- **Agent tiles** show **name + status dot** from `workspaces`/`status`, ordered as the filmstrip, with up to 9 tiles + New. The dot colours mirror Claudesk's `App.css` palette (running `#d97757`, idle `#6e7681`, awaiting_input `#539bf5`, background_work `#a371f7`, unknown `#484f58`; **confirmed by Claudesk M21**: the source of truth is its `src/App.css` `.status-dot-*`). Link down → the tiles are disabled (no ⌘⇧N fallback). The paired Claudesk's `identity` shows when it's `dev`.
- **Keys** (tokens, ⏎, arrows, Esc) → `keys` to the center-stage workspace (`focus.workspace_id`), landing wherever Claudesk has focus inside it (terminal or Prompt), with Claudesk in front or not. The phone shows the target from `focus.panel`. **An agent tile → `focus_workspace`, which also brings Claudesk to the front** (operator, 2026-12-18). **Focus Claudesk** → `activate`. With the link down, none of them sends anything.
- **Dictation over the link:**
  - **Link only:** the HID typing path (`TextRun`, ⌘⇧O) retires from Companion. Dictate pins the center-stage `workspace_id` when it starts. Each committed segment becomes one `deliver_text` to that workspace, with the M4 one-run-at-a-time chaining kept, now on the `result`.
  - Swipe-to-send becomes `send_prompt` to the same workspace. Everything else about near-streaming stays as M4 built it (no draft, Send its own press).
  - **A leg drop mid-dictation ends it** the way an HID drop did in M4 ("Not typed — say it again:"). There is no HID path to fail over to.
- **Languages** (backlog SURFACE-2026-12-17-DICTATION-OTHER-LANGUAGES-ZH): a language switch on the Dictate key's long-press (English / 中文); the link carries UTF-8, so no language limit. `AndroidRecognizer` takes the locale, and a model check (`checkRecognitionSupport`, `triggerModelDownload`) runs before the first use. **Mandarin's tag is the recognizer's own, `cmn-Hans-CN`**, taken from `checkRecognitionSupport`'s lists: both recognizers refuse `zh-CN` (probed WP1). The model is a one-time ~4-minute download; on-device mean CER 5.8 % on TTS prompts (go, operator bar ≤ 10 %). An English term inside Mandarin speech can drop. `VocabularyFixups` and the punctuation counts stay English-only.
- **Scroll strip back on** while the link is up (`CompanionTuning.SCROLL_STRIP` becomes link-gated), with a left/right target toggle (backlog option (a), SURFACE-2026-12-16-SCROLL-THE-RIGHT-PANEL-TOO). `PointerHoming` isn't used on the link path.
- **Clear and Restore follow each workspace's `commands`:** a key absent for the center-stage workspace is hidden, not disabled.
- **The button set** is settled at the WBS from SURFACE-2026-12-17-M5-BUTTON-SET-FINDINGS and the dogfood day's Usage Copy, if it has arrived. New keys: **Focus Claudesk**, Clear, Restore (separate keys, operator 2026-12-17), and picker ↑/↓/⏎ reusing the arrows and ⏎ while the picker is open (Claudesk reports it through `focus.panel = picker`). The shortcut row stays as it is (HID).

### Probes first (WBS WP1, M1-style, before building on them)
**Probed 2026-12-18; verdicts in `probes.md` §M5 WP1:** (1) only the Wi-Fi leg and Bonjour need `ACCESS_LOCAL_NETWORK`; (2) Bonjour works on the hotspot (181 ms; moot since Claudesk M21 dropped Bonjour); (3) Tailscale installed on the Pixel (the operator cleared the always-on VPN slot as part of the install step); (4) no `CAMERA`, the module was already on the phone. Also: StrongBox for the link key, and zh as `cmn-Hans-CN` (go). The bullets above carry the changes.
1. **The Android 17 local-network permission on both legs:** does a TCP connect to a 100.x tailnet address need `ACCESS_LOCAL_NETWORK` with target SDK 37 (undocumented), and does the Wi-Fi leg time out without it, as documented? A debug probe activity that connects to a `nc -l` on the Mac's tailnet and LAN addresses. No Claudesk needed.
2. **Discovery on the phone's hotspot:** with the Mac joined to the Pixel's hotspot, does `NsdManager` on the phone see a Bonjour service the Mac advertises (`dns-sd -R`)? If not, the Wi-Fi leg uses the last-known address learned over the tailnet leg.
3. **Tailscale on the phone:** is it already installed and logged in? Does another VPN app hold the always-on slot? This is a question for the operator, asked in the WBS, not a probe.
4. **Google code scanner:** its merged-manifest permissions (`CAMERA` must not appear) and the first-use module download.

### M5 verification additions
- **verify-auto:** `LinkProtocol` (every message in both directions, unknown fields ignored, the version mismatch), `PairingFlow` states, every Companion key mapping to its link call (and to nothing with the link down), the shortcut row still on HID, the dictation link path (pinned workspace, chaining on `result`, a drop ending it), and the merged-manifest guard with M5's allow-list.
- **verify-self (agent):**
  - **The phone against a fake listener before Claudesk ships its side:** a tiny local stand-in (`probes/m5wp3/fake-claudesk.py`, built in WP3: Python + `ssl`, pinned certificates, Claudesk's pairing rules) on the Mac's tailnet address, which logs requests and plays scripted `workspaces`/`status`/`focus`. No Mac input, no greenlight needed. Phone side: dry run, `dry_tap` drivers as in M4.
  - **The security exit check:** from the Mac itself (`openssl s_client` with no client certificate, or the wrong one) and from a second tailnet device if there is one: handshake refused. On an untrusted network, nothing listens on the Wi-Fi address (`nc -z` times out).
- **verify-human (operator):** the QR pairing ceremony; a day where the agent keys agree with the filmstrip (the exit criterion); dictation into a named workspace with Claudesk behind another app; Clear/Restore in `../claudesk-scratch`; the hotspot offline case.

## Security model

Prior `never-trade-mac-security-for-convenience` and the five grill conditions (vision principle 5):

1. **Hardware-backed key:** AES-256-GCM Keystore key, `setIsStrongBoxBacked(true)`, falling back to TEE only if StrongBox is unavailable. The app records which one it got and shows it in settings. Also `setUnlockedDeviceRequired(true)` (M3 research): Keystore refuses the key while the phone is locked.
2. **A fresh strong biometric on every use:** `setUserAuthenticationRequired(true)` + `setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG)` (timeout 0 means per-operation, bound to a `CryptoObject`). **Both fingerprint and face are accepted** (operator, 2026-12-09, WP4b: both are `BIOMETRIC_STRONG` on the Pixel 8a and both unlocked the per-use StrongBox key). Because the face sensor may stop before it sees a face, the Unlock key opens the prompt only on an explicit tap and offers "try face again" (backlog SURFACE-2026-12-09-M3-FACE-PROMPT-TIMING).
3. **New biometric enrollment invalidates the key:** `setInvalidatedByBiometricEnrollment(true)`. On `KeyPermanentlyInvalidatedException` the vault clears itself and asks for the password to be set again.
4. **Never backed up:** `android:allowBackup="false"` plus `dataExtractionRules` excluding everything. The ciphertext lives in app-private storage only.
5. **Only to the paired Mac, never with an automatic Enter (HID path):** the Unlock key is enabled only while the link is ready to the paired Mac (as built in M2, `HostPolicy` drops any other host, so a ready link *is* the paired Mac). **No Enter can come from the password itself either:** `PasswordRule` accepts printable ASCII only (U+0020–U+007E), because `KeyMapper` turns `\n`/`\r` into Return and `\t` into Tab (M3 research). A mis-aimed press types into whatever the Mac has focused but never submits it (vision: the reason for this condition).

**The Claudesk link (M5)** is a remote shell into yolo-mode sessions (vision principle 5), so:
- it is **mutually authenticated with pinned keys**: no unpaired device gets past the TLS handshake on any leg;
- Claudesk listens on the **tailnet address always, and on a Wi-Fi address only on an operator-trusted network** (D2), never on `0.0.0.0`;
- `deliver_text` never sends, and `send_prompt` only follows a separate press;
- pairing needs a code from Claudesk's screen and a Confirm click on the Mac;
- the phone's key is non-exportable and works only while the phone is unlocked.

The exit criterion's security check runs on every leg (see "M5 verification additions").

**Permission minimalism, enforced mechanically:** in M2–M4 the manifest may request only `BLUETOOTH_CONNECT`, `BLUETOOTH_ADVERTISE` (for discoverability), `RECORD_AUDIO`, `USE_BIOMETRIC`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE` and `POST_NOTIFICATIONS`. **`INTERNET` was forbidden through M4** (D1 = Bluetooth HID, 2026-12-09). **M5 allow-list** (in the guard since WP4) = the seven above + `INTERNET`, `ACCESS_NETWORK_STATE` (network-change callbacks) and `ACCESS_LOCAL_NETWORK` (target SDK 37; the Wi-Fi leg only, probed WP1; asked only from the strip's Allow, D-c). **`CAMERA` stays forbidden** (the code scanner runs in Play services). The guard's list changes in the same WP that adds the permission. `scripts/check-manifest-permissions.sh` checks the **merged** manifest of the built APK (`aapt2 dump permissions` on `app/build/outputs/apk/…`, because libraries can inject permissions) against this allow-list and is part of `verify-auto.sh`. `scripts/check-release-signing.sh` fails any release APK not signed by the key pinned in `scripts/release-cert.sha256`.

**Repo hygiene:** no real hostnames, Tailscale names, Bluetooth device names or account names in docs, probe notes or code. Use placeholders (`<mac-mini>`, `<pixel>`).

## Verification

- **verify-auto:** `./scripts/verify-auto.sh` (lint, ktlint, unit tests, assemble, merged-manifest permission guard).
- **verify-self:** the agent installs on the development phone (the Pixel 8a) over `adb` and reads `adb logcat`. It **cannot** observe the Mac side of HID by itself, except through Mac-side instruments it can run:
  - `ioreg -r -c IOHIDDevice`, captured **while the phone is sending input**, to confirm a live HID keyboard + mouse (`system_profiler SPBluetoothDataType` shows the phone as "Mobile Phone", and not connected whenever the link is down; M1's off-the-shelf app idled the link off, while our own link stays up);
  - a scratch text file or a `TextEdit` window it reads back after phone-typed input;
  - `log stream --predicate 'subsystem == "com.apple.bluetooth"'` for drops.

  - `scripts/check-ui-safe-area.sh` after any UI change (edge-to-edge: no control under the status, cutout or gesture bar). The Pixel's keyguard is secure, so the guard refuses a locked phone rather than check the lock screen.

  Pointer feel, biometric prompts and the FileVault screen are **operator-only** checks (verify-human).
- **A cold-boot check needs the operator:** it reboots the Mac the agent runs on, so the agent can't do it.

## Forward compatibility (reserved, not built)

- **M6 session mode:** a renderer for one workspace's CC pane (**D3**: xterm.js in a WebView vs. a native terminal view; decided at M6). It needs a Claudesk-side pane stream, which becomes protocol v2 messages on the same link (`pane_subscribe {workspace_id}` → `pane_frame …`). M5's line-JSON framing must not assume small messages: the 16 KB cap is on `deliver_text`, not on the frame.
- **M7 remote:** the tailnet leg *is* M7's transport. M7 adds Tailscale-at-boot on the Mac, out-of-range behaviour and the "disconnected" state, not a new carrier.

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
- **M2 HID code provenance: our own + Apache-2.0 WearMouse, no GPL** (operator, 2026-12-09, chose the recommended option): M2 starts from the M1 harness's own descriptor and registration code, copies from Google's WearMouse sample (Apache-2.0, notice kept) where useful, and only reads Bluetooth Remote (GPL-3.0). Why: keeps the repo's licence open for a later public release at no cost. Resolves backlog SURFACE-2026-12-08-M2-HID-CODE-REUSE-LICENSE.
- **Soft-keyboard bridge through our own `InputConnection`, not key events** (2026-12-09, research): Gboard writes text via `commitText`/composing, not key events, so the keyboard mode owns the `InputConnection` and keeps no local text. Spiked first in M2; the diffed text field is the fallback.
- ~~**Wake on demand buffers input, with a timeout** (2026-12-09)~~ **Superseded 2026-12-11 (M2 WP3, operator):** **block, don't buffer.** Buffered keys flushed at Bluetooth CONNECTED reached the Mac only partly (it drops the first reports right after a connection). Now the link counts as ready only when the Mac can take keys; the app connects by itself while its UI is in front; input controls are disabled until ready, and nothing is queued (prior `visible-block-over-silent-buffer`). Also measured: our link doesn't idle off by itself (it stayed up 11+ min), and the operator chose to keep it up.
- **Trackpad, not trackpoint** (operator, 2026-12-12, M2 WP5 verify-human): position control with a mild speed-based gain and a 1€ filter; two-finger scroll; **a tap on the pad does nothing**; **dedicated Left/Right click buttons** (operator). Why: the operator expects the phone to feel like the laptop trackpad they know, where the pointer follows the finger and stops when it stops, not like a game joystick. Rejected: the TrackPoint-style rate control with optional negative inertia that M2 research had proposed.
- **M3 biometric API: `androidx.biometric` 1.4.0's launcher API, not the legacy `BiometricPrompt`** (2026-12-12, research): it takes a `ComponentActivity` (ours), is Compose-native, and offers a custom "Try face again" fallback in the prompt on Android 36.1+. The legacy class plus `FragmentActivity` is the fallback.
- **The stored password is printable ASCII only** (2026-12-12, research): `KeyMapper` maps newline to Return and tab to Tab, so allowing control characters could break condition 5. Refused at set time, with a message.
- **The password is one redacted queue item (`HidItem.Secret`)**: no interleaving, no usages in logs or the dry-run summary, zeroed after the run.
- **The ciphertext is a file in `noBackupFilesDir`, not DataStore or `EncryptedSharedPreferences`** (2026-12-12, research): `security-crypto` is deprecated and points to Keystore + `File`; one blob needs no serializer, and `clear()` deletes it exactly.
- **A mis-aimed Unlock is guarded by copy, not detection** (2026-12-12): HID can't tell the FileVault screen from a logged-in desktop. The vision's condition 5 (no Enter) already accepts that a mis-aimed press types into the focused field without submitting it; the prompt subtitle and the post-run strip say what happened. Common-sense default; no prior governs it.
- **M4 dictation is near-streaming: each finished segment is typed into the Prompt panel as it arrives** (operator, 2026-12-15, applied 2026-12-16; **replaces** "drafts on the phone and delivers once", 2026-12-13). The operator corrects by speaking while watching the Mac, never by editing a draft, so there is no draft panel, no Deliver and no Discard. Partials stay on the phone (a self-revising partial would need backspace rewrites over HID). The 2026-12-15 correction first sat in the backlog as "decide at WP5's spec" and WP4 built progress + Stop for the old design before it was applied: memory `propagate-design-corrections-immediately`.
- **M4 text is one stoppable queue item per segment (`HidItem.TextRun`)**, sharing `SecretRun`'s loop (`KeyRun`): it stops at the first failed send, takes a cancel, and refuses other input while it types. No progress line or Stop on screen: Dictate is the one control. Per-character `Key` items stay for Gboard's commits.
- **M4 Prompt focus is probed, not assumed** (2026-12-13): Claudesk focuses the Prompt editor only when the panel becomes the front one, and an agent key focuses the CC terminal. The probed `focusPrompt()` sequence is the workaround; the Claudesk-side fix waits for M5's request.
- **M4 stays on the platform recognizer** (2026-12-13, research): ML Kit GenAI speech is alpha, its Basic mode matches the platform API, its Advanced mode is Pixel 10 only, and its merged-manifest permissions are unknown under the `INTERNET` ban. Embedded models (whisper.cpp, sherpa-onnx) add native code and model size for no measured gain. Revisit only if the Pixel's WER is clearly worse than the 12–14 % the operator accepted.
- **Keyboard & mouse uses Gboard's plain text field** (operator, M4 WP7, 2026-12-17; **revises** M2's visible-password choice): `EditorFlags` `0x80001` / `0x10000001`, so Gboard's mic and glide work; auto-correct (bridged as Backspaces + text), the missing number row and Gboard learning typed words are accepted.
- **Red is for errors only** on the Companion screen (operator, M4 WP9, 2026-12-18): the Dictate key shows listening in blue, typing in amber and a waiting send in green; red marks untyped words.
- **US ANSI layout assumption** for HID text: the operator's Mac layout, confirmed live in M1. Untypable characters are reported, never dropped.
- **D2 — M5 transport: hybrid, Tailscale always + direct Wi-Fi on operator-trusted networks** (operator, 2026-12-18, chose option C of three after **ruling out Bluetooth**: "definitely not bluetooth", no reason given). Research had recommended BLE GATT beside HID (no listener, no new permission, offline). The operator's pick keeps the M7 carrier from day one and an offline path on the phone's hotspot. Rejected: BLE GATT and a vendor HID channel (Bluetooth, operator); Tailscale only (fails with no internet); direct Wi-Fi only (a listener on every network the Mac joins, against vision principle 5). `[PRIOR: works-offline-over-marginal-accuracy]` is satisfied by the trusted-Wi-Fi leg; `[PRIOR: never-trade-mac-security-for-convenience]` by the tailnet-only default, trust off by default, and mutual TLS on both legs.
- **Mutual TLS 1.3 with pinned certificates, not Noise** (2026-12-18, arch): once QR pairing carries Claudesk's fingerprint out of band, a PSK handshake buys nothing. TLS keeps the cryptography in audited stacks (Conscrypt, rustls) rather than unaudited Noise libraries, and the phone's key can live in Keystore.
- **QR pairing with a Confirm on the Mac, Google code scanner** (operator, 2026-12-18): no `CAMERA` permission. The HID-typed secret and a short code + PAKE were the alternatives.
- **The Wi-Fi address comes from Claudesk, not discovery** (operator, 2026-12-18, at the read of Claudesk's M21 reply): Claudesk won't run Bonjour (macOS's Local Network permission), so the phone caches the address Claudesk reports (`hello.lan`, accepted by Claudesk 2026-12-18; the QR's `lan=` until it ships). Rejected: QR only (a changed address or a network trusted after pairing would need a re-pair) and a phone-side subnet scan (slow and noisy).
- **Trusted networks are keyed by gateway MAC + subnet, not SSID** (2026-12-18, arch): macOS 14.4+ hides the SSID without Location Services, and a spoofed gateway still meets mutual TLS.
- **Companion talks to Claudesk, not the OS** (operator, 2026-12-18, M5 WP2 verify-human; prior `companion-talks-to-claudesk-not-the-os`): every Companion key that acts on Claudesk is a link call (keys via `keys` into whatever is focused inside the workspace, terminal or Prompt; dictation via `deliver_text`; an agent tile also brings Claudesk forward), with a Focus Claudesk key and **no HID fallback**. The shortcut row (⌘Tab, ⌘Space, ⌃↑, ⌘C/V/Z) stays HID, the operator's exception. Bluetooth HID otherwise serves Keyboard & mouse, Unlock and Launch Claudesk. This replaces the first arch draft's HID fallback and its focus-aware refusals.

## Open decisions

- ~~**D2 — M5 transport**~~ decided 2026-12-18 (Key Decisions).
- **D3 — M6 renderer** (M6).

## Revision 2026-12-18 (M5 arch)

M5 designed ("Milestone 5 design detail"). **D2 = hybrid**: Tailscale always, direct Wi-Fi on trusted networks (operator; Bluetooth ruled out). Pairing is a QR code + a Confirm on the Mac, scanned with Google's code scanner. Authentication is mutual TLS 1.3 with pinned certificates, in place of research's Noise proposal. The M4 design detail is archived to `archive/milestone-4-companion-mode-over-bluetooth/arch-m4-design-detail.md` (size guard). The permission allow-list grows by `INTERNET`, `ACCESS_NETWORK_STATE` and `ACCESS_LOCAL_NETWORK` in M5.

**Same day, at M5 WP2 verify-human (operator):** Companion talks to Claudesk, not the OS. Every Companion key is a link call that works whether Claudesk is in front or not; there is a Focus Claudesk key (`activate`) and no HID fallback; the shortcut row is the HID exception. The protocol gains `keys` (to the element focused inside the workspace: terminal or Prompt) and `activate`, an agent tile also brings Claudesk forward, and `focus` is narrowed to information. The router and the focus-aware refusals are gone. New prior `companion-talks-to-claudesk-not-the-os` (supersedes `wait-for-the-claudesk-link-over-focus-dependent-workarounds`).

**Same day, after the M5 WP1 probe:** only the Wi-Fi leg and Bonjour need `ACCESS_LOCAL_NETWORK` (asked at first Wi-Fi-leg use); the Wi-Fi address is Bonjour first, else the last one Claudesk reported (operator); the link key is StrongBox; the code scanner stays, Google's telemetry transport accepted (operator); Mandarin is `cmn-Hans-CN`. Evidence: `probes.md` §M5 WP1.

**Same day, Claudesk's M21 reply** (operator read 2026-12-18): protocol v1 adopted with 11 changes, folded into "Protocol v1 (as adopted by Claudesk M21)" and "Pairing": the `error {code, message}` object; `agent` + `commands` per workspace (absent Clear/Restore hidden); per-launch `workspace_id`s; `hello.identity` (dev/prod, ports 47823/47824); `unpair {}`; pairing finishing on the same connection; `backspace` and the size limits; Claudesk's `display_state` wire strings; **no Bonjour**, so the Wi-Fi address comes from Claudesk (`hello.lan`, asked directly at the operator's request and accepted). Claudesk also confirmed requests apply in arrival order, except after a `timeout` error. Pairing details: a wrong code is spent, `pair` within 10 s, ECDSA P-256 + TLS 1.3 only, and Unpair/Reset gives Claudesk a new key ("Pair again"). No ⌘⇧M Pair Phone key (operator). Dot colours confirmed.
