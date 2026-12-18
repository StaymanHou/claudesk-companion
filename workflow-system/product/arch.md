---
stage: arch
state: complete
updated: 2026-12-18
---

# Architecture — Claudesk Companion

**Milestone:** Milestones 1–4, all closed: M1 probes (2026-12-09), M2 keyboard & mouse mode (2026-12-12, go), M3 biometric login key (2026-12-13, go), **M4 companion mode over Bluetooth (2026-12-18, go, provisional:** the dogfood day is carried by backlog SURFACE-2026-12-17-M4-DOGFOOD-DAY-VERDICT). "Milestone 4 design detail" below is the design as built through WBS WP9. The M2 and M3 design detail and the M2–M4 revision log are archived with their milestones (`archive/milestone-2-keyboard-and-mouse-mode/arch-m2-design-detail.md`, `archive/milestone-3-biometric-login-key/arch-m3-design-detail.md`, `archive/milestone-4-companion-mode-over-bluetooth/arch-revisions-m2-to-m4.md`). M1–M4 are a phone app that talks to the Mac **only over Bluetooth HID**, M3's unlock key included (D1, decided 2026-12-09). Milestones 5–7 (the Claudesk link, session mode, remote) are not designed here yet: only the seams they need are reserved (see "Forward compatibility").

## Tech Stack

- **Language: Kotlin** (current stable, K2 compiler). The app is built on Android-only system APIs (HID device, biometric + Keystore, speech, foreground services), and Kotlin is their first-class language. (research.md)
- **UI: Jetpack Compose (Material 3), dark theme only**, matching Claudesk's always-dark rule. Compose's pointer-input APIs give the trackpad low-latency, multi-touch finger positions without a custom `View`.
- **Bluetooth HID: platform `android.bluetooth.BluetoothHidDevice`** (Classic Bluetooth HID device role), with one combined keyboard + mouse report descriptor. No third-party Bluetooth library.
- **Biometrics + secrets: `androidx.biometric` 1.4.0 (+ `biometric-compose`), its new launcher API (`rememberAuthenticationLauncher`, `AuthenticationRequest.Biometric` with `Strength.Class3(CryptoObject)`, the former `BIOMETRIC_STRONG`), + an Android Keystore AES-GCM key.** No `androidx.security:security-crypto` (deprecated). See "Security model" and `archive/milestone-3-biometric-login-key/arch-m3-design-detail.md`.
- **Speech: platform `android.speech.SpeechRecognizer`**: on-device when available, else the default recognizer.
- **SSH: none.** D1 picked Bluetooth HID (2026-12-09), so no SSH client library is added.
- **Build:** Gradle (Kotlin DSL) with the wrapper checked in, **Android Gradle Plugin 9.5.x** with its **built-in Kotlin** (no `org.jetbrains.kotlin.android` plugin; `org.jetbrains.kotlin.plugin.compose` for the Compose compiler; the Kotlin version is the one AGP bundles unless something forces newer), **Compose BOM 2026.08.00 or newer** (needs compileSdk 37, AGP ≥ 9.1.1), version catalog (`gradle/libs.versions.toml`) with exact patch versions pinned at scaffold time. **minSdk 31** (`createOnDeviceSpeechRecognizer`, the Android 12 Bluetooth permission model), targetSdk/compileSdk = current stable. _[Confirmed by the operator at WP5, 2026-12-09: the Pixel 8a (API 37) installs it. The `<oneplus>` (Android 9) is out of product testing: it can't be a Bluetooth keyboard, hold the unlock key or dictate offline (`probes.md` §WP4 capability table), so lowering minSdk for it would buy layout checks only.]_
- **Lint and format:** Android Lint + ktlint via `org.jlleitschuh.gradle.ktlint` (15.x, which supports built-in Kotlin; its `ktlintCheck` task is the one `verify-auto.sh` runs). Warnings are errors in the verify gate.
- **Tests:** JUnit 5 (plain JUnit Jupiter, `testOptions.unitTests.all { it.useJUnitPlatform() }`, no third-party Android JUnit plugin, since every planned test is a local JVM test) + `kotlin.test` for pure JVM logic. Device-level checks run on the development phone, the **Pixel 8a** (see "Verification"). _[2026-12-08, operator, final: the Pixel 8a is the dev phone. An earlier same-day plan used the `<oneplus>`, but WP4 found it can't be a Bluetooth keyboard.]_ The emulator has no Bluetooth HID, so it isn't a verification target for HID.
- **Database / infrastructure:** none. Settings go in Jetpack DataStore (paired-device address, pointer speed). The only secret is the encrypted password blob (see below). No server, no network permission in M2–M4 (D1 = Bluetooth HID).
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

## Milestone 4 design detail

Scope: **Companion mode.** It has agent keys 1–9, Prompt, Send, arrows, Enter, Esc and a **Dictate** key, plus the "used / missed" record that tunes the button set. Source: `research.md` (2026-12-13) and backlog SURFACE-2026-12-08-M4-DICTATION-DESIGN-INPUTS.
- **Everything goes over the M2 HID link through Claudesk's existing hotkeys.** No Claudesk change, and nothing goes to Claudesk's inbox in M4 (roadmap).
- **No new permission:** `RECORD_AUDIO` is already on the allow-list, and `INTERNET` stays forbidden.
- **No new library:** platform `SpeechRecognizer`, Compose's built-in haptics.

### First: two probes before building on them
1. **The Prompt-focus sequence** (Mac side, `../claudesk-scratch`, needs the **operator's greenlight**: chords and a few typed characters on the shared Mac, about 3 min).
   - Why: `PromptPanel` focuses its editor only when it *becomes* the front panel (`autoFocus={visible && panelFront}` → `@uiw/react-codemirror` focuses on the change). An agent key's promotion focuses the **CC terminal** (`Workspace.tsx` QoL-WP3). So right after an agent key, with Prompt already in front, a bare ⌘⇧O leaves focus in CC and the text would land in CC's own input line (`research.md` → Claudesk facts).
   - The probe tries chord sequences from four starting states: CC terminal focused with Prompt in front; another panel in front; the Prompt editor already focused; a workspace whose only panel is Prompt (remote, M17 WP6). It records which sequence leaves the caret in the Prompt editor in each.
   - Candidates: ⌘⇧O alone; ⌘⇧D or ⌘⇧T then ⌘⇧O (leave and come back, so the focus change fires); the same with a short `Wait` between.
   - It also checks that a plain Return in the Prompt editor is a newline, not Send (the ⏎ key and a dictated line break rely on it).
   - **Outcome rule:** a sequence that works from every state becomes `focusPrompt()`. If some state has none (likely the remote workspace), dictation is still allowed but its copy names the assumption ("Typing into the Prompt panel — click it first if the caret is elsewhere"). The Claudesk-side fix ("⌘⇧O always focuses the editor") is noted for M5's `feature-request` (see "Forward compatibility").
2. **Long HID text runs and the recognizer on the Pixel** (phone side; the burst half needs the Mac as well, so it rides with probe 1's greenlight):
   - **Burst fidelity:** a ~1,500-character ASCII + Option-layer text typed into a scratch TextEdit at the M2 key timing (press, 12 ms, release, 12 ms), diffed with `probes/wp1/diff-corpus.sh`. If characters are lost, add a pace between keys like `SecretRun`'s and re-run. The pace is a constant.
   - **Recognizer:** on the Pixel's **on-device** recognizer, check `EXTRA_SEGMENTED_SESSION` (one session across pauses?), `EXTRA_PARTIAL_RESULTS` (how often?), `EXTRA_BIASING_STRINGS` (does "Claudesk" come out right?), `EXTRA_AUDIO_SOURCE` (can a debug build feed it a recorded file? See "M4 verification additions"), and the default recognizer as fallback.
   - **WER:** re-measured on the WP4 prompt set with `probes/wp4/score-dictation.sh`, on-device and default, in airplane mode and online. The bar is the operator's 2026-12-08 verdict: 12–14 % with streaming and a separate Send is good enough.

### Companion mode (`ui/companion/`)
- **`Mode.Companion("Companion")`** joins the enum after Keyboard & mouse. The selected mode is remembered across launches (`CompanionSettings.lastMode`), which gives `Mode.fromName` its production caller (closes a WP1 MINOR).
- **Layout (portrait, one thumb; exact sizes and spacing go to the feature spec, with a mockup if the options are spatial):**
  - **Agent keys:** a 3×3 grid labelled 1–9 (slot labels; no status until M5). _[As built (WP3): tiles 5 + 4, unnumbered, read like Claudesk's filmstrip. Since WP8 (2026-12-17) the grid's 10th slot is the **New workspace** tile "+" (⌘⇧N), a focus-moving key, off while dictating.]_
  - **Nav cluster:** ↑ ↓ ← →, Enter, Esc. Arrows repeat while held (the M2 `KeyRepeat.during`, cancelled in a `finally`).
  - **Prompt row:** Prompt (`focusPrompt()`), **Dictate** (the largest key), Send (⌘↵).
  - Big, separated keys, because Enter and the agent keys are live input to yolo-mode CC sessions (common sense; `confirm-destructive-actions` does not govern a key that is undone by the next keystroke, so no dialog).
- **Block, don't buffer** (prior `visible-block-over-silent-buffer`): every key is disabled until the link is ready, exactly as in Keyboard & mouse mode, and refused while a text or secret run types.
- **Haptics:** `LocalHapticFeedback` with `VirtualKey` per press and `Reject` on a refused press. No `VIBRATE` permission; the merged-manifest guard confirms that.
- **The usage record (the M4 deliverable "used / missed"):** each press is counted per key (`agent1`…`agent9`, `prompt`, `send`, `dictate`, `up`…, `enter`, `esc`, each token key) in DataStore, and logged as `companion key=<name>`: key names only, never text. A small **Usage** view in Companion mode lists the counts and offers "Copy". The "missed" half is the operator's dogfood feedback. This follows the memory "lead with agent evidence": passive capture plus feedback, no logging sessions.

### `ClaudeskActions` / `HidClaudeskActions` (M4 as built from the M2 seam)
| Action | Sequence |
|---|---|
| `focusWorkspace(n)` | ⌘⇧n (1–9). Claudesk then focuses that workspace's CC terminal, so the nav keys answer CC menus directly. |
| `newWorkspace()` | **⌘⇧N** (WP8): Claudesk's New Workspace opens its project picker (`newWorkspaceChord.ts`, app-wide while a workspace is open). The project is picked on the Mac; arrow-key picking is an M5 request. |
| `focusPrompt()` | **⌘⇧O** (WP1, 2026-12-16: on Claudesk ≥ v0.11.3 a bare ⌘⇧O focuses the Prompt editor, caret at the end, from every state tested, local and remote; the 2026-12-15 workaround ⌘⇧D, ⌘⇧O is retired; `probes.md` §M4 WP1) |
| `sendPrompt()` | ⌘↵ (only works while the Prompt panel is in front; Claudesk ignores it elsewhere) |
| `deliverText(text)` | one `HidItem.TextRun` (below) at the caret: one dictated segment. Dictation calls `focusPrompt()` once when it starts. Never followed by ⌘↵. |
| `arrow(dir)`, `enter()`, `escape()` | the bare keys |

All sequences are pure and unit-tested (arch → "Pure logic stays pure"). Companion UI calls only `ClaudeskActions`.

### `HidItem.TextRun` (`hid/`): a run of text as one stoppable item (built in WP4)
- **Why:** `HidHub.sendText` queues one `Key` item per character, which is right for Gboard's per-keystroke commits. A dictated segment must type as **one** item, so nothing interleaves with it and a link drop is seen once, at the first failed send. Near-streaming makes the runs short: a segment of ~100 characters types in ~2.4 s (about 24 ms a key at the M2 timing).
- **Shape:** like `HidItem.Secret`, one queue item typed by a shared run loop (`SecretRun`'s loop generalized to `KeyRun`).
  - Pacing is a per-kind constant: the secret keeps 40 ms, and text uses **0 ms** (WP1, 2026-12-15: 1,749 keys at M2's timing arrived with none lost or repeated; `probes.md` §M4 WP1).
  - It stops at the first failed `sendReport`.
  - It checks a **cancel flag** between keys (`HidHub.stopTextRun()`, for Dictation's own use, e.g. when the link drops or the mode leaves; there is **no Stop button**: Dictate is the one control).
  - It reports progress (`typed / total`) on a `StateFlow` and finishes exactly once (`Typed` / `Stopped(n)` / `Dropped(n)` / `Refused` / `NotRunning`). One run at a time: Dictation sends the next segment from the previous run's result, never by queuing in the hub.
- **While it runs:** `HidHub` refuses other input with "Typing the prompt — nothing else sent" (the M3 rule, generalized). The strip shows **no progress line and no Stop** (operator, 2026-12-16): with near-streaming the operator watches the text arrive on the Mac.
- **When it ends short:** the strip names it (`Link dropped after N of M keys — the rest wasn't sent`, or `Stopped after …`), even in the Off state, and the next input clears it.
- **Logs:** counts only (`text: N keys`, `HID text: sent N/M`), never characters. The dry run walks the same loop at real timing against a link that sends nothing and logs `HID dry-run: text: N keys`, then `HID dry-run: text: typed|stopped n/N`.
- **Untypable characters** (emoji, anything outside `KeyMapper`'s ASCII + U.S. Option layer) are named on the strip ("Not sent: 🙂"), never dropped silently (the M2 `TypeResult` rule); the operator corrects by dictation.
- **If the UI leaves mid-run**, the run continues; stopping halfway would cut a segment. Prior `visible-block-over-silent-buffer` governs only *queuing for later*, not finishing a run already in progress, so the over-infer guard applies.

### Dictation (`speech/`)
- **Shape: near-streaming into the Prompt panel** (operator, 2026-12-15/16; replaces the 2026-12-13 phone draft + Deliver). The operator corrects by **speaking** the fix while they watch the text arrive on the Mac, never by editing (memory `operator-dictates-long-prompts`), so each **finished segment** is typed into the Prompt panel as it arrives. **Partials stay on the phone**: a partial revises itself, and typing it would cost backspaces over HID on every revision. A segment lands about when the operator pauses. Send stays a separate press (Key Decision "Dictation never auto-sends"). `[PRIOR: input-device-first]` agrees: the Mac's screen is the place to read.
- **`DictationSession` (pure state machine)** over a `RecognizerPort` interface. States: `Idle` / `Listening(partial, pending)` / `Stopped` / `Failed(reason)`. It emits each committed segment (after fixups) for delivery and keeps the not-yet-typed ones in order. Its tests drive fake recognizer events.
- **`AndroidRecognizer` (the port's adapter):**
  - Main thread only, and `destroy()` on every exit.
  - **The on-device recognizer** (`createOnDeviceSpeechRecognizer`), with the default one only when on-device is unavailable. Which ran is shown and logged. *(WP2: the most accurate with both TTS voices, 1.8 % vs 6.4 % and 7.4 % vs 17.5 % WER, with the first partial in 0.6–0.8 s vs 1.4–1.5 s; the operator chose to stay on-device even if their own voice later does better online.)*
  - **The manifest needs `<queries>` for `android.speech.RecognitionService`**, or `isOnDeviceRecognitionAvailable` reads false (WP2; in the main manifest since then, pinned by `test-verify-auto.sh`).
  - Accept the first `ok` from `checkRecognitionSupport` and ignore the rest (WP4b: the default recognizer calls back three times).
  - **Long-form capture: our own `AudioRecord` (16 kHz mono PCM) piped in as `EXTRA_AUDIO_SOURCE`, in a segmented session ended by its audio source** (`EXTRA_SEGMENTED_SESSION = EXTRA_AUDIO_SOURCE`). The operator's second Dictate tap closes the pipe, and segments arrive in `onSegmentResults` until `onEndOfSegmentedSession`. WP2 found this the only mode that holds one session across pauses, on both recognizers. The silence-ended segmented mode fails on-device (`CLIENT`) and is ignored by the default recognizer. Restart-per-segment stays a fallback behind the same port (not built in WP5). The same pipe makes verify-self a file swap (debug `--es dictationAudio`, `debugprobe/FileSource`). The mic is an `AudioSource` (`MicSource`, `VOICE_RECOGNITION`) writing into the pipe on its own thread.
  - `EXTRA_PARTIAL_RESULTS` on, and the view works with sparse partials.
  - **No `EXTRA_BIASING_STRINGS`** (WP2: no measurable effect on-device, slightly worse on the default recognizer). Product terms go through `VocabularyFixups`.
  - **`EXTRA_ENABLE_FORMATTING` = quality** (M4 WP9, `probes.md` §M4 WP9): the on-device recognizer punctuates and capitalizes each segment at the same accuracy (WER 1.8 %) and latency. A segment always ends with a mark, so a mid-sentence pause can read "…started, Most likely …" (accepted). Spoken "comma"/"period" stay words, so there are no spoken-punctuation fixups. A segment that starts with a mark joins without a space.
- **`VocabularyFixups` (pure):** a phone-side map applied to each committed segment before it is typed. The starting list is in `probes.md` §M4 WP2 ("log cut" → logcat, "tail scale" → Tailscale, "file vault" → FileVault, "track point" → trackpoint, "cloud desk"/"clone disk" → Claudesk, …). It covers multi-word or unambiguous forms only: real words such as "closes" are left for the operator to correct by dictation. Matching is whole-word and case-aware, and the map is a constant list in v1. Unit-tested.
- **Delivery, segment by segment:**
  - **Tap Dictate:** `focusPrompt()` (⌘⇧O) once, then listening starts. Segments append at the caret, each joined to the text before it with a single space (none after a line break).
  - **Each committed segment** becomes one `deliverText` → one `TextRun`. A segment that arrives while the previous one types waits on the phone, in order, and goes as soon as that run reports. This is a pipeline of the operator's own speech, not input queued for a link that isn't ready.
  - **Tap Dictate again:** listening stops, the recognizer's final segment still types (it is what the operator said), then dictation is idle. **Send is a swipe up on the Dictate key** (WP3: ⌘↵ then ⌘⇧K Docs) or the Send key, never automatic.
  - **Link drop mid-dictation:** the run stops at its first failed send and the strip names it ("Link dropped after N of M keys — the rest wasn't sent"). Listening stops, and the segments not yet typed are **not** queued for later (prior `visible-block-over-silent-buffer`). **Show, don't retry** (WP5 spec, confirmed at verify-human 2026-12-16): the Dictate key shows the untyped words (the rest of the segment from its first unsent key, plus the waiting ones) under "Not typed — say it again:" until the next tap; never typed, never logged, never retried. A link that stops being usable (`HidState.Connected` or the debug dry run) ends a dictation at once too.
  - **Answer tokens and line breaks** come from Companion's existing keys (WP3: `1`–`5`, `A`–`C`, ⏎ = a newline in the Prompt editor), typed at the caret between segments. They are refused while a segment types, like any input.
- **The phone view while dictating** (Dictate key area, no draft panel): listening state, the live partial (the words in flight), a count of segments waiting to type, the recognizer's name, and its errors by name. Nothing editable.
- **The mic runs only while Companion mode is in front.** Leaving the app or the mode stops listening; a segment already typing finishes. That means no microphone foreground service, which would need `FOREGROUND_SERVICE_MICROPHONE`, not on the allow-list.
- **Status shown: which recognizer is running, and recognizer errors by name** (`NETWORK`, `LANGUAGE_UNAVAILABLE`, `NO_MATCH`, …). The backlog asked for an "offline: unavailable" state, but the app can't see connectivity without `ACCESS_NETWORK_STATE`, which isn't on the allow-list. The recognizer's own error says the same thing. *(Override of the backlog wording, disclosed.)*
- **`RECORD_AUDIO`** is requested at the first Dictate tap, never at launch.
- **Keys while dictating** (WP5 spec, confirmed at verify-human 2026-12-16): the keys that would move the Mac's focus out of the Prompt editor (agent keys 1–9, ⌘Tab, ⌘Space, ⌃↑, Esc) are **disabled** while dictation is active (listening, or segments typing or waiting), so no segment ever needs another ⌘⇧O and none lands in a CC terminal or another app. Tokens and ⏎ are refused while a segment types or waits. **Send (the swipe) is refused while dictation is active**, so the final words are seen on the Mac first. **Revised 2026-12-17 (operator, M4 WP6 → WBS WP9): a swipe up while dictating stops and sends.** Listening stops, the last words type, and ⌘↵ (+ ⌘⇧K) goes out only after every segment typed in full; a drop or an untyped rest, a recognizer error, the 8 s end timeout, a tap, or leaving Companion mode cancels the send (operator-confirmed at WP9). A tap stops without sending, and a tap while the send waits cancels it. The swipe is the deliberate Send gesture, so dictation still never sends by itself (priors `next-step-under-the-thumb`, `no-setup-only-keys`: stop was a setup tap for Send). The key also shows listening vs idle by colour, and dictated text gets punctuation (WBS WP9).
- **The view lives on the Dictate key's face** (`ui/companion/DictateFace`, pure): "Listening · on-device" over the partial's tail (two lines) and "tap: stop · swipe up: stop + send" / "N waiting"; "Typing… / the last words" after the stop tap; "Sending after the last words… / tap: don't send" while a swipe's send waits (WP9); "Not sent …" with its reason after a cancelled send; the recognizer's error by name; the untyped words after a drop.
- **The key's colour by state** (M4 WP9; operator, 2026-12-18): **red is for errors only**. Listening, the state seen most, is the strongest fill, blue; amber while the last words type; green while a send waits for them (the swipe while dictating); untyped words after a drop get a red edge and title. Each state is also the key's `stateDescription` and a test tag (`dictate:<tone>`, exported as a resource-id for device checks).
- **One dictation per process** (`companion/DictationHub`, built once): `DictationController` (the tap's rules: mic permission at the first tap, ⌘⇧O once, stop, an 8 s end timeout tied to its own dictation by a generation number) over `DictationSession`; HID run results are posted to the main thread, the session's one thread.

### M4 verification additions
- **verify-auto:** `HidClaudeskActions` sequences, `KeyRun`/`TextRun` (progress, cancel, stop at first failed send, other input refused, finish exactly once, redacted `toString`), `DictationSession` over fake events (segments, partials, restart loop, errors, stop while listening, segments in order behind a typing run, the final segment after stop, spacing between segments, a drop drops the pending ones), `VocabularyFixups`, usage counting, and the merged-manifest guard (no `INTERNET`, no `VIBRATE`, no microphone service type).
- **verify-self (agent, phone only, debug dry run):**
  - **Keys:** `probes/m4wpN/drive-companion.sh dry` (WP number set by the WBS) taps every key through `dry_tap` (banner-gated) and checks the dry-run summaries (`chord ⌘⇧3`, `text: N keys`, …), the disabled state with the link down, the usage counts, and `check-ui-safe-area.sh` for Companion mode and the dictation view.
  - **Dictation without speaking:** a **debug-only** `--es dictationAudio <file>` feeds a recorded file to the recognizer through `EXTRA_AUDIO_SOURCE` (API 33), if probe 2 shows the recognizer accepts it. That lets the agent check segmentation, partials, fixups and the dry-run deliveries (one `text: N keys` per segment) silently.
  - **Fallback:** the Mac's `say` playing the WP4 prompts near the phone, **only with the operator's OK** (sound in a shared room).
- **verify-human (operator):**
  - In `../claudesk-scratch`, with the agent keys 1–9 on real tiles: answer an `AskUserQuestion` with the nav keys; dictate a long prompt and watch it arrive segment by segment in the Prompt panel, correct a misrecognition by dictating the fix, stop, then swipe up to send; check the latency feels near-streaming and the haptics feel right.
  - **Exit criterion:** one real working (or conference) day driving Claudesk from the phone. The usage record and the operator's missed list close it, as dogfood feedback, like M2.
- **Any check that types on the Mac** (probe 1, the burst half of probe 2, real deliveries) needs the operator's greenlight (CLAUDE.md → the Mac is shared), or goes to verify-human.

## Security model

Prior `never-trade-mac-security-for-convenience` and the five grill conditions (vision principle 5):

1. **Hardware-backed key:** AES-256-GCM Keystore key, `setIsStrongBoxBacked(true)`, falling back to TEE only if StrongBox is unavailable. The app records which one it got and shows it in settings. Also `setUnlockedDeviceRequired(true)` (M3 research): Keystore refuses the key while the phone is locked.
2. **A fresh strong biometric on every use:** `setUserAuthenticationRequired(true)` + `setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG)` (timeout 0 means per-operation, bound to a `CryptoObject`). **Both fingerprint and face are accepted** (operator, 2026-12-09, WP4b: both are `BIOMETRIC_STRONG` on the Pixel 8a and both unlocked the per-use StrongBox key). Because the face sensor may stop before it sees a face, the Unlock key opens the prompt only on an explicit tap and offers "try face again" (backlog SURFACE-2026-12-09-M3-FACE-PROMPT-TIMING).
3. **New biometric enrollment invalidates the key:** `setInvalidatedByBiometricEnrollment(true)`. On `KeyPermanentlyInvalidatedException` the vault clears itself and asks for the password to be set again.
4. **Never backed up:** `android:allowBackup="false"` plus `dataExtractionRules` excluding everything. The ciphertext lives in app-private storage only.
5. **Only to the paired Mac, never with an automatic Enter (HID path):** the Unlock key is enabled only while the link is ready to the paired Mac (as built in M2, `HostPolicy` drops any other host, so a ready link *is* the paired Mac). **No Enter can come from the password itself either:** `PasswordRule` accepts printable ASCII only (U+0020–U+007E), because `KeyMapper` turns `\n`/`\r` into Return and `\t` into Tab (M3 research). A mis-aimed press types into whatever the Mac has focused but never submits it (vision: the reason for this condition).

**Permission minimalism, enforced mechanically:** in M2–M4 the manifest may request only `BLUETOOTH_CONNECT`, `BLUETOOTH_ADVERTISE` (for discoverability), `RECORD_AUDIO`, `USE_BIOMETRIC`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE` and `POST_NOTIFICATIONS`. **`INTERNET` is forbidden through M4** (D1 = Bluetooth HID, 2026-12-09). `scripts/check-manifest-permissions.sh` checks the **merged** manifest of the built APK (`aapt2 dump permissions` on `app/build/outputs/apk/…`, because libraries can inject permissions) against this allow-list and is part of `verify-auto.sh`. `scripts/check-release-signing.sh` fails any release APK not signed by the key pinned in `scripts/release-cert.sha256`.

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

- **M5 Claudesk link:** a `LinkClaudeskActions : ClaudeskActions` plus a status source feeding the agent keys. Transport is undecided: BLE GATT next to HID, LAN/hotspot, or Tailscale even locally (**D2**, M5 research). Whatever it is: explicit pairing plus authentication, never on an open network, and the request goes to `../claudesk/workflow-system/inbox/` as a `feature-request`. Status comes from Claudesk's hook-driven status broadcaster (four states plus the attention overlay), **never from parsing PTY output** (a Claudesk rule).
- **M6 session mode:** a renderer for one workspace's CC pane (**D3**: xterm.js in a WebView vs. a native terminal view; decided at M6). Requires a Claudesk-side pane stream.
- **M7 remote:** the same link over Tailscale only.
- **For M5's Claudesk `feature-request`** (noted 2026-12-13, M4 arch): ask that ⌘⇧O (or the link's focus-prompt call) always focus the Prompt editor, even when the panel is already in front. M4 works around it with probe 1's sequence. Text delivered over the link also removes M4's HID typing time.
- **For M5's Claudesk `feature-request`** (operator, 2026-12-17): a call that runs `/clear` or `/session-restore` in a named workspace, for two phone keys, Clear and Restore. Claudesk has no chord for either (checked `chordRegistry.ts` and the app menu, 2026-12-17); its header buttons type the command into the session. An M4 version over HID (press the last agent key again, then type the command and Enter) was offered and **declined**: it depends on the Mac's focus, so it could act on the wrong workspace.
- **For M5's Claudesk `feature-request`** (operator, 2026-12-17): a vertical divider in the filmstrip between tile 5 and tile 6, so the filmstrip matches the phone's agent grid (row 1 = ⌘⇧1–5, row 2 = ⌘⇧6–9 then New workspace). Positional: it follows the slot, not a workspace, so it stays put through drag-reordering, and it shows only once a 6th workspace is open. Claudesk's filmstrip has no separator today (`Filmstrip.tsx`, checked 2026-12-17).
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

## Open decisions

- **D2 — M5 transport** (M5 research).
- **D3 — M6 renderer** (M6).

## Revision 2026-12-18 (M4 cycle close)

M4 closed **go, provisional**. "Milestone 4 design detail" is resynced through WBS WP7–WP9:
- **WP7:** the plain text field (Key Decisions).
- **WP8:** the New workspace tile, ⌘⇧N.
- **WP9:** swipe while dictating = stop + send, with five cancel reasons; the key's colour by state, red for errors only; punctuation from `EXTRA_ENABLE_FORMATTING`.
- **Archived:** the closed milestones' design detail and the revision log, to meet the size guard. Earlier revisions are in `archive/milestone-4-companion-mode-over-bluetooth/arch-revisions-m2-to-m4.md`.
