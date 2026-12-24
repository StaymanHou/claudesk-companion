---
stage: probes
state: complete
updated: 2026-12-13
---

# Probes: evidence and verdicts (Milestones 1–2)

One section per probe work package: Milestone 1's WPs (`archive/milestone-1-feasibility-probes/wbs.md`), then Milestone 2's probe WPs (`wbs.md`). Every roadmap-M1 premise ends with a **go / no-go / workaround** verdict (or **not run** for a conditional probe whose trigger never fired) and the evidence behind it. Device and host names are placeholders (`<mac-mini>`, `<pixel>`, `<oneplus>`); `probes/check-probes.sh` enforces this against the machine's real names at runtime.

## Milestone 1 verdicts

WBS 5.1 (2026-12-09). One row per premise in roadmap Milestone 1's deliverables, in that order. Each verdict comes from the evidence section it links to; this table only summarizes it.

| # | Premise (roadmap M1) | Verdict | Why (one line) | Evidence |
|---|---|---|---|---|
| 1 | The phone pairs with the Mac as a keyboard + mouse (off-the-shelf HID app) | **go** | Mac-initiated pairing; keyboard, mouse, pointer and consumer usages registered | [Pairing](#pairing), [WP1 verdicts](#wp1-verdicts) |
| 2 | It types at the Apple-silicon **FileVault** screen after a cold boot | **go** | Phone dots appeared on the same boot as the travel-keyboard control, with no re-pairing | [FileVault screen](#filevault-screen) |
| 3 | It types at the ordinary login window | **go (by inference)** | Not run on its own: with FileVault on, the cold-boot login *is* the FileVault screen (row 2), and the post-boot lock screen (row 4) has the same full Bluetooth stack as the login window | [FileVault screen](#filevault-screen), [Lock screen after sleep](#lock-screen-after-sleep) |
| 4 | It types at the lock screen after sleep | **go** | Typed after ~1 s of on-demand reconnect | [Lock screen after sleep](#lock-screen-after-sleep) |
| 5 | The Mac reconnects to it after a reboot with no one logged in | **go** | No re-pair after power-off; the link idles off and wakes on input in ~1 s | [Reconnect](#reconnect) |
| 6 | SSH pre-boot FileVault unlock (only if row 2 failed) | **not run (conditional, not triggered)** | Row 2 passed, so WP2 was skipped and Remote Login stays off | [FileVault screen](#filevault-screen) (WP2 line) |
| 7 | ESP32-S3 BLE→USB-HID dongle (only if Bluetooth and SSH both failed) | **not run (conditional, not triggered)** | Row 2 passed | (none needed) |
| 8 | Claudesk's hotkeys (⌘⇧O, ⌘⇧1–9), arrows and Enter work over it | **go (by equivalence)** | Phone chords arrive as ordinary HID keyboard reports, as from the travel keyboard that drives Claudesk daily. Not sent from the phone: the off-the-shelf app has no ⌘ key, and our own code registered the HID role (WP4b) but wasn't asked to type. First real phone-side chords: M2 | [Hotkeys](#hotkeys), [Pixel 8a catch-up](#pixel-8a-catch-up-wp4b-2026-12-09) |
| 9 | Text typed over HID survives intact | **workaround** | Printable ASCII is exact; non-ASCII (`é — “”` 🙂) isn't offered or is silently dropped. M2's `KeyMapper` translates to Option sequences or reports it through `TypeResult` | [Text fidelity](#text-fidelity) |
| 10 | Pixel 8a: a strong biometric for a Keystore key; StrongBox | **go** | StrongBox granted; fingerprint **and** face both `BIOMETRIC_STRONG` and both unlock a per-use key; new enrollment invalidates it | [Pixel 8a catch-up](#pixel-8a-catch-up-wp4b-2026-12-09), [WP4 capability table](#wp4-capability-table) |
| 11 | Android developer verification for a personal sideloaded app on the Pixel | **go** | Release-signed `adb install` on Android 17 → `Success`, no prompt | [Pixel 8a catch-up](#pixel-8a-catch-up-wp4b-2026-12-09), [Release signing](#release-signing-wp34-2026-12-08) |

**Also measured (not roadmap-M1 premises):**
- **Dictation** (`<oneplus>`, default recognizer, online): 14.2 % raw / 12.0 % lenient WER on the operator's long-prompt style, "good enough" (operator); streaming partials work; product names fail consistently; a dropped "don't" shows why Send stays separate. Pixel: en-US installed for both recognizers, so offline is expected; accuracy is re-measured in M4. ([Speech recognition](#speech-recognition-wbs-43-oneplus-2026-12-08), [Streaming dictation](#streaming-dictation-operator-request-oneplus-2026-12-08))
- **The `<oneplus>`** can't be a Bluetooth keyboard (no `HidDeviceService`), can't hold the unlock key (no StrongBox, dead fingerprint sensor) and has no offline speech. It can show layout and feel only. ([WP4 capability table](#wp4-capability-table))
- **Our own code gets the HID device role on the Pixel 8a** (`registerApp=true`), and releases it on exit. ([Pixel 8a catch-up](#pixel-8a-catch-up-wp4b-2026-12-09))

**Milestone 1 verdict: go.** Every core premise holds on the Pixel 8a and this Mac, including typing at the FileVault screen after a cold boot. The one workaround (non-ASCII text) is a `KeyMapper` job in M2. The SSH and dongle fallbacks weren't needed. What's left of the M1 exit criterion is the operator's **D1** and product-minSdk decisions (WBS 5.2).

## Environment

- **Mac:** `<mac-mini>`, Apple silicon (M4), macOS 27.2.1 (build 26B131).
- **Phone:** `<pixel>` (Pixel 8a). Android 17 (API 37), security patch 2026-10-05: recorded in WP4b (§WP4 "Pixel 8a catch-up").
- **Test phone:** `<oneplus>` (OnePlus 3, model `ONEPLUS A3000`; its firmware reports device codename `OnePlus3T`, shared with the 3T). Android 9 (API 28), security patch 2019-10-01. The operator's main testing device from WP3 on. It runs the probe harness (minSdk 28); the product's minSdk 31 doesn't install on it (open question for WP5).
- **Toolchain:** (recorded 2026-12-08, WP3.1)
  - JDK: OpenJDK 21.0.13.1 (Homebrew `openjdk@21`; the Temurin cask needs sudo). Registered with `java_home` through a user-level symlink in `~/Library/Java/JavaVirtualMachines/`. `JAVA_HOME` comes from `/usr/libexec/java_home -v 21` in `~/.zprofile`.
  - Android SDK: Homebrew cask `android-commandlinetools` (cmdline-tools 22.0, cask build 15859902). `ANDROID_HOME=/opt/homebrew/share/android-commandlinetools`. `sdkmanager` now prints a deprecation notice pointing at the new `android sdk` CLI, but still works.
  - SDK packages: `platforms;android-37.0` (rev 2), `build-tools;37.0.0`, `platform-tools` 37.0.3.
  - `adb` on `PATH`: Homebrew `android-platform-tools` 37.0.1 (`/opt/homebrew/bin/adb`). The SDK's own copy isn't on `PATH`.
  - adb transport to the `<oneplus>`: USB, and Wi-Fi by the legacy `adb tcpip 5555` + `adb connect <ip>:5555` route. Android 9 has no "Wireless debugging" toggle or `adb pair` (those are Android 11+).
  - Gradle / AGP / Kotlin (probe harness, WP3.3): Gradle 9.9.3 (wrapper, distribution SHA-256 pinned), AGP 9.5.3 (built-in Kotlin), Kotlin Compose plugin 2.4.21, Compose BOM 2026.12.00, activity-compose 1.13.0. compileSdk 37.2: Compose 2026.12 needs 37.1+, and AGP installed `platforms;android-37.2` on demand. `buildToolsVersion` is pinned to 37.0.0; left unset, AGP downloads its own default, build-tools 36.0.0.

## WP1: The Pixel as a Bluetooth keyboard and mouse (off-the-shelf app)

Plan and progress: `workflow-system/state/wip/wp1-phone-bt-keyboard-probe.md`.

### App

| Field | Value |
|---|---|
| App / package id | Bluetooth Remote, `io.github.jqssun.btremote` (F-Droid, GPL-3.0; a wrapper of an Android-TV remote app) |
| Version | 0.0.7 (F-Droid, added 2026-06-21) |
| Requests `INTERNET`? | No (F-Droid permission list, checked 2026-12-07) |
| Other permissions | Bluetooth scan/connect/advertise, location (legacy BT scan), network state, foreground service (connectedDevice), notifications, run at startup, wake lock |
| Says it needs no computer-side software? | Yes; lists macOS as a supported host (claim inherited from upstream, not version-specific) |
| Chosen over | `io.appground.blek` (fallback: mature but carries ads/trackers), `dev.arnv.bluke` (README: macOS unsupported), `com.bench.hid` (closed source, permissions undocumented) |

### Pairing

- **Baseline (before pairing):** 4 known devices, none connected (2 keyboards, 1 mouse, 1 headset). Saved at `tmp/wp1-bt-baseline.json` (gitignored).
- **HID-device role on the Pixel 8a:** **yes.** The Mac registers a Bluetooth HID device from the phone (vendor `0x00E0` Google) whose report descriptor (121 bytes) exposes Consumer Control (0x0C/0x01), Keyboard (0x01/0x06), Mouse (0x01/0x02) and Pointer (0x01/0x01).
- **Steps (Mac-initiated pairing worked):** on the Mac, open System Settings → Bluetooth (the Mac is discoverable while that page is open). In the app: menu → *Pairing from the remote device* → allow Android to make the phone visible. The phone appears in the Mac's *Nearby Devices* → **Connect** → confirm on both sides. macOS then opens **Keyboard Setup Assistant** (it saw a new keyboard).
- **First-connect gotcha:** right after pairing, taps on the phone sent nothing even though the Mac showed the HID device as connected. Input started after the operator worked the app's own device/keyboard screens; the exact step wasn't isolated. If it recurs, check first that the app shows the Mac as connected and that typing happens on the app's keyboard screen.
- **Pairing-code prompt:** confirmed on both sides (numeric comparison).
- **Mac sees it as (via `probes/wp1/bt-snapshot.sh`):** one new device, connected, Bluetooth minor type **"Mobile Phone"** (not "Keyboard"). The HID usages above are what make it act as a keyboard + mouse.
- **Logged-in sanity check:** phone typed `hello world 123` into a plain-text TextEdit file and the file read back `Hello world 123`, an exact match except the capital H, which is **Android IME auto-capitalization** (not HID). Phone touchpad moves the Mac pointer. An earlier line typed into a terminal showed **repeated characters** (`11111111111`, `ttest`), so auto-repeat/duplication goes to WP1.4.
- **⚠️ The app's keyboard has no ⌘ (Cmd) key** (confirmed 2026-12-07: no Win/Meta/Super/⊞ key anywhere in the app either). ⌘S had to be pressed on the physical keyboard. Phase 2 (WP1.3 hotkeys) must check for a Win/Meta/Super key (that is ⌘ on a Mac) or a full PC-keyboard layout in the app; otherwise switch to the fallback app for WP1.3. Doesn't affect the FileVault test (plain characters only).

### FileVault screen

Cold boot with the travel keyboard (positive control) and the phone both paired and in range. Steps: `probes/wp1/cold-boot-steps.md`. **The real password is typed only on the travel keyboard.**

| Check | Result |
|---|---|
| Travel keyboard make/model (no device name) | Logitech K380 |
| (i) Control: travel keyboard dots appear | yes |
| (ii) Subject: phone dots appear | **yes** (operator, 2026-12-07: "it works") |
| Phone shown as connected at the FileVault screen | yes (the app showed connected) |
| Seconds from power-on to the phone being usable | not measured; no wait worth reporting (operator found it hard to time) |
| (iii) Unlocked with | travel keyboard. The phone typed only throwaway characters shaped like the password (same character classes), so **no real password passed through the third-party app** |

Cold boot confirmed on the Mac side: `uptime` 5 min when the operator returned (2026-12-07 19:59).

**Operator observation (daily-use cost, not a pass/fail):** the Mac password has special characters that are easy on a physical keyboard but awkward on the Android keyboard. Typing it from the phone works but is fiddly. That is exactly the friction Milestone 3's **biometric unlock key** removes (the stored password is sent as HID reports, with no on-screen typing), and it now has a confirmed delivery path.

**FileVault verdict:** control passes, phone passes
**WP2:** skipped (WP1.2 passed). Remote Login stays OFF and the pre-boot SSH probe isn't needed. Bluetooth HID is D1's leading path.

### Lock screen after sleep

| Check | Result |
|---|---|
| Phone types at the lock screen after sleep | yes |
| Seconds after wake until the phone typed | ~1 s reconnect lag after going idle (operator estimate, hard to time); acceptable |

**Live HID capture (20:04, phone touchpad active):** `ioreg` shows one Bluetooth HID device, vendor `0x00E0` product `0x410F`, usages (0x0C,1) consumer, (1,6) keyboard, (1,2) mouse, (1,1) pointer, 121-byte descriptor; `bt-snapshot.sh` shows it **connected**.

After the reboot and login, `bt-snapshot.sh` shows the phone paired but **not connected** while idle. The link comes back on demand when the app sends input, which is the ~1 s lag above. Phase 3 (reconnect, soak) measures this properly.

**Lock-screen verdict:** pass

### Text fidelity

Corpus: `probes/wp1/corpus.txt` (8 lines: letters, digits, two symbol lines, a 3-line block, non-ASCII `é — “” 🙂`). Diff: `probes/wp1/diff-corpus.sh <corpus> <typed>` gives a per-class PASS/FAIL, flags likely macOS/Android substitutions, and lists differing code points.

**Mac text-substitution settings at test time (read-only, `defaults read`):** global smart quotes / smart dashes / spelling correction: unset (macOS default, on); auto-capitalisation: on (1); period on double-space: on (1). TextEdit SmartQuotes/SmartDashes/RichText: unset (default). So for the TextEdit run, the document's Edit → Substitutions / Spelling items are switched off **per document** (no system setting changed). The Claudesk Prompt panel is a web editor and does its own thing, which is part of what's measured.

**(a) TextEdit run (2026-12-07, Bluetooth Remote, substitutions off for the document):**

| Class | Result | Note |
|---|---|---|
| letters | PASS* | only the first letter differs (`t`→`T`); `THE QUICK BROWN FOX` and every mid-line letter exact |
| digits | PASS | `0123456789` exact, no doubled keys |
| symbols-1 `` ` ~ ! @ # $ % ^ & * ( ) - _ = + `` | PASS | exact |
| symbols-2 `[ ] { } \ \| ; : ' " , . < > / ?` | PASS | exact, straight quotes kept |
| multi-line (3 lines, 2-space indent) | PASS* | newlines + leading spaces exact; each line's first letter capitalised |
| non-ascii `é — “” 🙂` | **FAIL** | `é — “”` aren't offered by the app's keyboard on the phone (couldn't be entered); 🙂 could be entered on the phone but **nothing arrived** on the Mac (silently dropped) |

\* The only letter differences are sentence/line-start capitalisation by **macOS "Capitalize words automatically"** (global `NSAutomaticCapitalizationEnabled = 1`; not covered by TextEdit's per-document Substitutions menu). Operator observed the same. Not HID loss: the pattern touches only first letters.

**Reading so far:** the phone's HID keyboard delivers the full printable-ASCII set faithfully. Non-ASCII does not arrive through this app: it isn't offered, or (emoji) it is dropped silently. A HID keyboard sends key positions, not characters, so `é`/`—`/`“”` need macOS Option-key sequences (⌥e e, ⌥⇧-, ⌥[ / ⌥⇧[), and emoji have no key at all. For M2+, **dictated or typed text with non-ASCII needs a different delivery path** (Option-sequence translation in `KeyMapper`, or the M5 network link), and `TypeResult` must report those characters, not drop them.

**(b) Claudesk Prompt panel run: skipped by the operator (2026-12-07), not measured.** The operator had already typed into it informally and saw no problems, and chose not to repeat the symbol lines. The main Prompt-specific risk, the editor **auto-pairing** brackets/quotes, is ruled out from Claudesk's source (read-only): the Prompt panel is CodeMirror with `basicSetup={false}` (`src/components/workspace/prompt/PromptPanel.tsx:419`), its extensions (`promptExtensions.ts`) include no `closeBrackets`, and Claudesk's own test `promptExtensions.test.ts:226` pins that. The HID path is the same as (a), so the ASCII result carries over. Residual risk: anything Prompt-specific beyond auto-pairing, which M4 will exercise for real.

**Text-fidelity verdict:** workaround. Printable ASCII is faithful (go). Non-ASCII is not offered or is silently dropped, so M2's `KeyMapper` must translate (Option sequences) or report via `TypeResult`. macOS auto-capitalisation applies to anything typed, so not a HID issue.

### Hotkeys

**Not run from the phone. Operator decision (2026-12-07), recorded by equivalence.** Bluetooth Remote has no ⌘ key, and a second app (`io.appground.blek`) just to send chords wasn't worth the operator's time, because:
- macOS gets the phone's chords as ordinary HID keyboard reports (Phase 1 live capture: usage 0x01/0x06), the same as from the travel keyboard. Claudesk binds key events, not devices, and the travel keyboard already drives every chord daily.
- The end-to-end phone check moves to **WP4.4**, where our own code sends ⌘⇧O and ⌘↵. It's checked once, with the code that ships. _[2026-12-09, WP5: this re-test never ran. The `<oneplus>` has no HID role, and WP4b only registered the role on the Pixel, so the first phone-side chords (and the ⌘⇧O focus check below) are sent in M2.]_

| Chord | Context | Result |
|---|---|---|
| ⌘⇧1–⌘⇧9, ⌘⇧O, ⌘↵, ⌘A, ⌘C, ↑ ↓ ← →, Enter, Esc | workspace / picker / `AskUserQuestion` menu / Prompt panel | N/A from the phone (no ⌘ in app); equivalent to the travel keyboard; re-tested in WP4.4 |
| ⌘⇧O focus | Prompt panel | source: editor has `autoFocus={visible && panelFront}` (`PromptPanel.tsx:422`), so it focuses when the panel comes to the front. Confidence medium for re-show vs. first open; WP4.4 confirms |

**Hotkeys verdict:** go (by equivalence). Requirement for M2: the product keyboard needs a real ⌘ modifier, which the off-the-shelf app lacked.

### Reconnect

Answered by the Phase 1 cold boot (2026-12-07), so no separate reboot was run:
- After a full shutdown and power-on, the phone **typed at the FileVault screen without re-pairing**, and the app showed connected.
- After login, the phone stays paired; the link **idles to not_connected** and **wakes on demand in ~1 s** when the app sends input (seen at the lock screen after sleep, and live at 20:04 when touchpad input brought the HID device up in `ioreg`).
- Not measured: an exact power-on-to-usable time (the operator found it hard to time; no wait worth reporting).
- Unknown: whether the operator had to tap anything in the app before the phone typed at FileVault (operator doesn't remember). Worth watching in M2, given the first-connect gotcha in §Pairing.

**Reconnect verdict:** go

### Soak

**Soak:** deferred to M2 (operator decision, 2026-12-07). The planned 1-hour "disconnects per hour" count assumed a steady link. Phase 1 showed the link is on demand (idle-off, ~1 s wake), so idle disconnects are expected behaviour, not failures. The real question, whether the link wakes reliably every time you type, is measured on **our own `HidService`** in M2, where the reconnect handling is built. Tracked in `workflow-system/state/backlog.md`.

### Pointer baseline

Input for M2's trackpoint curve, not pass/fail. **Deferred to M2** (operator decision, 2026-12-07). The off-the-shelf touchpad works (moves the Mac pointer; the live capture shows mouse usage 0x01/0x02); feel notes are taken against M2's own trackpoint instead. Tracked in the backlog.

### WP1 verdicts

- **WP1.1 HID role + pairing:** go. Mac-initiated pairing; keyboard + mouse usages; the app lacks a ⌘ key (Phase 2 risk).
- **WP1.2 FileVault screen:** **go.** The phone types at the FileVault screen after a cold boot; the control passed on the same boot. WP2 skipped.
- **WP1.3 Claudesk hotkeys:** go by equivalence (HID chords = travel keyboard). Phone-side ⌘⇧O/⌘↵ re-test moved to WP4.4 _(never ran; now M2, see §Hotkeys)_. The product keyboard needs a real ⌘ key.
- **WP1.4 Text fidelity:** workaround. Printable ASCII is faithful; non-ASCII isn't offered or is dropped silently, so M2's `KeyMapper` must translate (Option sequences) or report via `TypeResult`.
- **WP1.5 Reconnect after Mac reboot:** go. No re-pair; on-demand link, ~1 s wake.
- **WP1.6 Soak:** deferred to M2 (measures our own `HidService`).
- **WP1.7 Pointer baseline:** deferred to M2 (feel notes against our trackpoint).

**WP1 verdict:** go. The Pixel 8a works as a Bluetooth HID keyboard + mouse for this Mac, including at the FileVault screen after a cold boot. Bluetooth HID is the leading D1 path; WP2 (SSH) is skipped and Remote Login stays off. Carry into M2: a real ⌘ modifier, non-ASCII handling, on-demand reconnect.

## WP3: Environment and probe harness

### Harness

- **Where:** `probes/harness/` is a standalone Gradle project, throwaway, never shipped, and archived or deleted at WP5.4. _(Archived 2026-12-09, see "Harness archived" below.)_
- **Identity:** application id `com.claudesk.companion.probe`. The debug build is `…probe.debug` (`applicationIdSuffix`), so debug and release can sit side by side. It never uses the product's `com.claudesk.companion`.
- **SDK levels:** minSdk 28, because the operator's test phone `<oneplus>` runs Android 9; the product stays at 31. targetSdk 37, compileSdk 37.2.
- **UI:** Kotlin + Compose Material 3, dark only. A single screen titled "Companion probe harness", showing the API level and version.
- **Merged-manifest permissions (debug APK, `apkanalyzer manifest permissions`):** only `com.claudesk.companion.probe.debug.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. AndroidX core declares that signature-level permission for itself; it isn't a platform permission. **No `INTERNET`.**

### Build and run (`<oneplus>`, 2026-12-08)

- `./gradlew assembleDebug`: the cold first build took 144s (wrapper + dependency download); a warm rebuild takes about 20s. Both are logged in `runtimes.md`. The debug APK is about 33 MB (no minification).
- `./gradlew installDebug` (with `ANDROID_SERIAL` set, because the phone is attached over both USB and Wi-Fi) → `Installed on 1 device`.
- `am start -W -n com.claudesk.companion.probe.debug/com.claudesk.companion.probe.MainActivity` → `Status: ok`, TotalTime 1234 ms.
- `adb logcat -s 'Companion:*'` → `I Companion: harness started version=0.1-probe id=com.claudesk.companion.probe.debug sdk=28`.
- **Gotchas:** `am start -W` hangs while the screen is asleep behind the lock screen (it waits for the first draw). The test phone stays awake while plugged in (`settings put global stay_on_while_plugged_in 3`, AC + USB). The operator chose to keep that while it's the test phone (2026-12-08). The first try, `svc power stayon usb` (value 2), didn't hold, because the phone reports the Mac's USB-C port as an **AC** charger (`mPlugType=1`). Undo with `stay_on_while_plugged_in 0`. Quote the logcat filter (`'Companion:*'`): zsh treats the bare form as a glob.

### Release signing (WP3.4, 2026-12-08)

- **Key:** created by the operator in their own terminal (`probes/wp3/signing-key-steps.md`); the agent never saw the password. PKCS12 keystore with one `PrivateKeyEntry`, alias `claudesk-companion`, RSA 4096, certificate self-signed SHA384withRSA, DN `CN=Claudesk Companion`. Valid 2026-12-08 → 2054-04-25 (10 000 days).
- **Backup:** the operator confirmed (2026-12-08) one password-manager entry with the password, the `.p12` file and the alias.
- **Where:** `~/Keys/` (mode 700; the keystore itself is mode 600), outside every repo and not iCloud-synced. Path and password come only from `~/.gradle/gradle.properties` (mode 600), as `CLAUDESK_RELEASE_STORE_FILE` / `_STORE_PASSWORD` / `_KEY_ALIAS` / `_KEY_PASSWORD`. PKCS12 uses one password for both store and key.
- **Certificate SHA-256 (public):** `63:B6:F0:10:4E:02:81:B5:1E:76:1B:C1:1A:7D:01:A2:1F:B7:35:4C:E4:CB:E0:D6:5C:D4:75:7A:E7:19:DF:CD`. Every future product build must carry this fingerprint.
- **Harness wiring:** the `release` `signingConfig` reads the four properties and is always attached. Without them, `assembleRelease` fails at `:app:validateSigningRelease` ("Keystore file not set for signing config release"), so the build never silently produces an unsigned APK.
- **Release build:** `./gradlew assembleRelease` → `app-release.apk`. `apksigner verify --print-certs` → `Verifies`, v2 scheme, 1 signer, certificate SHA-256 `63b6f010…19dfcd`, the same as the keystore. Permission guard → OK (only the APK's own DYNAMIC_RECEIVER permission).
- **Install on `<oneplus>`:** `adb install -r app-release.apk` → `Performing Streamed Install` / `Success`, with no developer-verification prompt or warning. Android 9 predates developer verification; the Pixel answers that question at WP4.5. `pm list packages` shows both `com.claudesk.companion.probe` and `com.claudesk.companion.probe.debug`. The release build launches (`Status: ok`) and logs `I Companion: harness started version=0.1-probe id=com.claudesk.companion.probe sdk=28`. Package flags: `HAS_CODE ALLOW_CLEAR_USER_DATA` (not `DEBUGGABLE`).

### Harness archived (WP5.4, 2026-12-09)

- **Tag:** `m1-probe-harness` (annotated, local) marks commit `cdab3b9`, the last one with the full harness: 19 tracked files. `probes/harness/` is gone from the tree. To read or rebuild it: `git checkout m1-probe-harness -- probes/harness`.
- **Moved, not deleted:** the guards M2's `verify-auto.sh` reuses now live in `scripts/`:
  - `check-permissions.sh` → `scripts/check-manifest-permissions.sh`. At product minSdk 31 it no longer accepts the harness-only legacy `BLUETOOTH` / `BLUETOOTH_ADMIN`.
  - `test-check-permissions.sh` → `scripts/test-check-manifest-permissions.sh`.
  - `check-release-signing.sh` → `scripts/check-release-signing.sh`.
  - `release-cert.sha256` → `scripts/release-cert.sha256`.
  The default APK paths now point at the product's future `app/build/outputs/…`.
- **Still useful for M2:** the HID descriptor and registration code (`HidProbe.kt`) and the StrongBox / per-use biometric key code (`KeystoreProbe.kt`), read from the tag.
- **On the Pixel:** the debug harness (`com.claudesk.companion.probe.debug`) is uninstalled at WP5.4, which also deletes its test StrongBox key. That key only ever protected the dummy string.

## WP4: Phone platform capabilities

### Scope (re-scoped 2026-12-08, operator)

WP4 runs on the development phone `<oneplus>` (OnePlus 3, Android 9, API 28) only. The Pixel 8a is the operator's main phone, not a development phone: no Developer options, Wireless debugging or long-lived USB debugging. Its questions (StrongBox, fingerprint + face as strong biometrics, invalidation on new enrollment, on-device speech, developer verification) were all stored-password questions. They moved to **Milestone 3, now last on the roadmap**, together with **D1**. The harness's `keystore` / `crypt` probes are kept for that Pixel session.

### Probe harness additions

- **Driving:** every probe runs from a button, or from adb: `adb shell am start -n com.claudesk.companion.probe.debug/com.claudesk.companion.probe.MainActivity --es probe <name>`. The activity is `singleTop`, so a probe sent to a running harness arrives via `onNewIntent` (am prints "intent has been delivered to currently running top-most instance"). Each step logs one `PROBE <name> key=value …` line under the `Companion` tag. Spaces in values become `_`. An unknown name logs `PROBE dispatch result=unknown-probe`.
- **Library:** `androidx.biometric` 1.4.0 (current stable). `MainActivity` is a `FragmentActivity`, because `BiometricPrompt` needs one.
- **Injected permission:** `androidx.biometric` adds `android.permission.USE_FINGERPRINT` to the merged manifest (for the pre-API 28 `FingerprintManager` path). The permission guard caught it. With minSdk 28 it's never used, so the harness removes it with `tools:node="remove"`. M2's product manifest needs the same (backlog SURFACE-2026-12-08-M2-BIOMETRIC-INJECTS-USE-FINGERPRINT).
- **Permission guard (`probes/harness/check-permissions.sh`):** it now also checks `uses-permission-sdk-23:` lines. Before, an INTERNET requested that way passed, exit 0. It accepts the legacy `BLUETOOTH` / `BLUETOOTH_ADMIN` only with `maxSdkVersion ≤ 30` (harness only, for HID on Android 9). Self-test: `probes/harness/test-check-permissions.sh`, 9 cases.
- **Merged-manifest permissions (debug APK, final WP4 state):** `USE_BIOMETRIC`, `RECORD_AUDIO`, `BLUETOOTH` + `BLUETOOTH_ADMIN` (both `maxSdkVersion='30'`), `BLUETOOTH_CONNECT`, plus the APK's own `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. That's 6; no `INTERNET`, no `USE_FINGERPRINT`. Phase 1 had only the first and the last.

### Keystore and biometrics (WBS 4.1, 4.2)

The probe asks for an AES-256-GCM key, StrongBox first (TEE fallback), that needs a strong biometric on every use (`setUserAuthenticationValidityDurationSeconds(-1)` on API 28; `setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG)` on API 30+) and is invalidated by new enrollment. It only ever protects the dummy string `wp4-dummy-secret`.

- **`<oneplus>`, 2026-12-08:** `PROBE keystore sdk=28 canAuthStrong=NONE_ENROLLED featStrongbox=false featFingerprint=true featFace=n/a(API28) result=gen-error exception=InvalidAlgorithmParameterException cause=IllegalStateException msg=At_least_one_fingerprint_must_be_enrolled_to_create_keys_requiring_user_authentication_for_every_use`.
  - No StrongBox (`FEATURE_STRONGBOX_KEYSTORE` false).
  - Fingerprint hardware is declared, but the sensor doesn't work (operator), so nothing can be enrolled. Android then refuses to create a per-use-auth key at all.
  - No face (the API 29 feature flag doesn't exist on API 28).
  - `crypt` → `result=no-key`.
  - **Verdict:** the `<oneplus>` can't hold the unlock key, because stored-password conditions 1 and 2 fail. The first run crashed the harness on that exception. The probe now logs it as a result.
- **Pixel 8a:** deferred to Milestone 3. _Caught up in WP4b on 2026-12-09: StrongBox, fingerprint + face, enrollment invalidation all supported (see "Pixel 8a catch-up" below)._

### Speech recognition (WBS 4.3, `<oneplus>`, 2026-12-08)

- **Capabilities:** `PROBE speech-caps sdk=28 available=true onDevice=n/a(API28) services=com.google.android.googlequicksearchbox/com.google.android.voicesearch.serviceapi.GoogleRecognitionService mic=true`. The default recognizer is the Google app (16.31). On-device recognition (`createOnDeviceSpeechRecognizer`, API 31) and audio-file input (`EXTRA_AUDIO_SOURCE`, API 33) don't exist on Android 9.
- **Offline (airplane mode, switched by the agent over adb and restored):** **no.** All 3 prompts fail in 136–266 ms with `err=LANGUAGE_UNAVAILABLE` (error 13, an API 31 constant that the API 28 service returns anyway), before any speech, because there's no offline en-US pack. (`EXTRA_PREFER_OFFLINE` was set for these runs; its effect alone wasn't isolated.)
- **The sample is modelled on the operator's real dictation.** Their Claude Code transcripts label every dictated block: 11 since 2026-10, median 104 words, p25 56, p75 248, max 1241. They are long, conversational and self-correcting. The 10 prompts (`probes/wp4/assets/dictation-prompts.txt`, 22 → 192 words, 908 in all (907 after the lenient folding)) follow that style and length with the project's vocabulary. No transcript content was copied.
- **Long prompts need continuous capture.** One `SpeechRecognizer` session ends at the first pause, so the probe restarts the recognizer after every segment and joins the segments until the operator taps Next. The long prompts came in 1–7 segments each, with 0–1.1 s of total restart gap per prompt. The silence-length extras (3 s) didn't stop the splitting.
- **Accuracy, online (operator reading, scored by `probes/wp4/score-dictation.sh`):**

| Condition | Prompts | Words | Errors | WER (raw) | WER (lenient¹) | Substitutions / deletions / insertions (lenient) | Exact |
|---|---|---|---|---|---|---|---|
| Default recognizer, online | 10 | 908 | 129 | **14.2 %** | **12.0 %** | 51 / 42 / 16 | 0 |
| Default recognizer, airplane | 3 | 113 | n/a | 100 % (error 13) | n/a | n/a | 0 |

¹ Lenient folds spelling-only variants: "one plus" = "oneplus", "track point", "hand off", "key store", "log in", "okay" = "ok", "we will" = "we'll". To reproduce: `probes/wp4/score-dictation.sh [--lenient] probes/wp4/assets/dictation-prompts.txt probes/wp4/results-2026-12-08.log` (raw `PROBE` lines saved there). The substitution/deletion/insertion split comes from an alignment backtrace in the agent's one-off analysis, not from the script.

- **Per prompt (lenient WER, segments):** 1: 18 % (1), 2: 11 % (2), 3: 9 % (1), 4: 7 % (2), 5: 23 % (4), 6: 9 % (4), 7: 14 % (2), 8: 9 % (4), 9: 12 % (7), 10: 12 % (4). There's no length trend: the 191-word prompt scored like the 36-word one.
- **Product names fail consistently:**
  - Claudesk → "come out to pass", "cloud desk"
  - Claude → "cloud", "cold"
  - FileVault → "profile vault", "file about"
  - Tailscale → "tail scale", "tile scale"
  - adb logcat → "a tv"
  - backlog → "background", "back clock"
  - skill → "scale"
  - prompts → "promise"
- **Dropped words are the risky kind.** 42 of 907 words (4.6 %, lenient count) were dropped, some at segment joins ("when I tapped the", "and then recommend one after that"). In prompt 9, "**don't** change anything yet" became "propose a change to the scale anything yet". Dropping a negation flips the instruction. This is direct evidence for the **never auto-send** rule: the operator has to read before pressing Send.
- **Logging gotcha:** Android 9's 1 MB main log buffer rolled over during the 7-minute session and lost prompts 1–4. They were recovered from the harness screen (`uiautomator dump`, then deleted from the phone). The harness now also appends every `PROBE` line to an app-private file: `adb shell run-as com.claudesk.companion.probe.debug cat files/probe.log`.
- **Not measured here (Pixel, Milestone 3 / M4):** on-device recognition, the Pixel's default recognizer, `EXTRA_BIASING_STRINGS` (API 33 vocabulary hints).

### HID from our own code (WBS 4.4, `<oneplus>`, 2026-12-08)

- **Harness:** `HidProbe`: profile proxy `HID_DEVICE` → `registerApp` with one keyboard (report 1) + mouse (report 2) descriptor, `SUBCLASS1_COMBO`; one serialized report queue thread; probes `bt-enable`, `hid-register`, `hid-connect`, `hid-type`, `hid-chord` (`cmd-shift-o`, `cmd-enter`). Permissions: `BLUETOOTH` + `BLUETOOTH_ADMIN` capped `maxSdkVersion 30`, `BLUETOOTH_CONNECT`; the guard passes on the real APK (6 permissions, no INTERNET).
- **`<oneplus>`: the phone can't be a Bluetooth keyboard at all.** `PROBE hid-register proxy=bind-timeout hint=no_HidDeviceService_in_this_BT_stack`. The system logs `E BluetoothHidDevice: Could not bind to Bluetooth HID Device Service with Intent { act=android.bluetooth.IBluetoothHidDevice }`, and `dumpsys bluetooth_manager` lists `HidHostService` but **no `HidDeviceService`**. The HID *device* role is a vendor build switch (`profile_supported_hidd`), not a permission, so no app on this phone can act as a keyboard or mouse. That also means the ⌘⇧O / ⌘↵ chords can't be sent from it.
- **Bluetooth was off on the phone.** `adb shell svc bluetooth enable` crashes on Android 9 (the shell user lacks `BLUETOOTH_ADMIN`). The harness switches it on itself (`probe=bt-enable`, `BluetoothAdapter.enable()`, allowed without a dialog up to API 32).
- **Pixel 8a:** WP1 showed its HID device role works (off-the-shelf app, including at the FileVault screen). `registerApp` from our own code on it: **supported** (WP4b, 2026-12-09).

### Streaming dictation (operator request, `<oneplus>`, 2026-12-08)

- **Why:** the operator wants Mac-dictation-style streaming: the recognized text shows in near-real time, so a disastrously wrong key word can be corrected on the spot.
- **Probe:** `EXTRA_PARTIAL_RESULTS` → `onPartialResults`, shown live as a "heard:" line above the prompt. Prompt 7 read once: `segments=4 empties=9 gapMs=1585 partials=216 err=none`, lenient WER 16.7 % (`probes/wp4/results-2026-12-08-streaming.log`).
- **Verdict:** **go.** The default recognizer streams partials on Android 9: 216 updates over one 108-word prompt, several per second. The operator says the "heard:" line "shows the desired shape of the experience". `firstPartialMs=33410` is not a latency: the clock started at the first beginning-of-speech event, which background noise triggered while the phone waited before the operator began reading.
- **UX lesson (operator):** the live line grew until it pushed the text being read off-screen. The M4 live transcript needs a **bounded, auto-scrolling area** that shows the newest words, never one that grows into the rest of the screen.

### Pixel 8a catch-up (WP4b, 2026-12-09)

The Pixel 8a became the dev phone on 2026-12-08, so WP4b runs the Pixel-only probes on it with the same debug harness. Raw lines: `probes/wp4b/results-2026-12-09.log` (the speech-caps `services=` value is redacted to the default service, because the full list names other installed apps).

- **Device:** Pixel 8a, **Android 17 (API 37)**, security patch **2026-10-05**, verified boot `green`. Features: `strongbox_keystore` (version 300), `fingerprint`, `biometrics.face`, `bluetooth`. Product minSdk 31 installs here.
- **adb gotcha:** the phone showed on the Mac's USB bus (debugging interface present) but adb never listed it. The adb server log repeated `usb_read failed with status: e00002ed` (not responding) once a second, and restarting the server, including with `ADB_LIBUSB=1`, didn't help. **Fix: turn USB debugging off and on in Developer options, then replug.** No new authorization prompt appears if "Always allow from this computer" was ticked before.
- **Keystore (old 4.1):** `PROBE keystore sdk=37 canAuthStrong=SUCCESS featStrongbox=true featFingerprint=true featFace=true result=ok created=true strongbox=granted security=STRONGBOX insideSecureHw=true perUse=api30:timeout=0:type=2 invalidateOnEnroll=true userAuthRequired=true`. **StrongBox: granted.** The key needs a strong biometric on every use (`timeout=0`, `type=2` = `AUTH_BIOMETRIC_STRONG`) and is invalidated by new enrollment. Stored-password conditions 1–3 are satisfied at key creation; the fingerprint, face and invalidation runs are Phase 2.
- **Biometric sitting (old 4.1/4.2, operator, 2026-12-09):** the agent fired each probe, and read which modality unlocked the key from the per-modality `acceptCrypto` counters (`dumpsys fingerprint` / `dumpsys face`), because `BiometricPrompt` only reports `authType=biometric`.
  - **Fingerprint** (front camera covered): `PROBE crypt step=encrypt result=ok authType=biometric`, then `PROBE crypt step=decrypt result=ok roundtrip=match authType=biometric`. Fingerprint `acceptCrypto` 0 → 2; face unchanged.
  - **Face:** on the first try the prompt waited on fingerprint only (the operator saw no face scan). While it was open, `dumpsys biometric` showed both sensors eligible (`Eligible:{0 1 }`), but the face sensor `state: 4` (stopped) and the fingerprint sensor `state: 3` (authenticating). The operator cancelled (`result=error code=13 msg=Cancel`). On the retry, at eye level with the camera uncovered: `roundtrip=match`, face `acceptCrypto` 5 → 6, fingerprint unchanged. **Face unlocks the per-use StrongBox key.** `dumpsys biometric` lists both sensors at strength 15 (`BIOMETRIC_STRONG`). (Face `acquire`/`acquireCrypto` read 0 on this phone even after successful unlocks, so those counters say nothing about the first try.)
  - **New enrollment:** with a test fingerprint enrolled (3 → 4), `PROBE crypt result=invalidated exception=KeyPermanentlyInvalidatedException`, and no prompt was shown. After it was removed (back to 3), `keystore regen=true` made a new StrongBox key (`created=true strongbox=granted`), and fingerprint `crypt` round-tripped again (`acceptCrypto` 2 → 4).
- **Speech (WP4b addition):** `speech-caps` now also calls `SpeechRecognizer.checkRecognitionSupport(en-US)` (API 33) on each recognizer and logs one `PROBE speech-support` line per callback.
  - `PROBE speech-caps sdk=37 available=true onDevice=true … mic=true`. The default recognizer (`Settings.Secure voice_recognition_service`) is Google's speech services (`com.google.android.tts/…GoogleTTSRecognitionService`), not the Google app as on the `<oneplus>`.
  - On-device recognizer: `result=ok enUS=installed installed=1 pending=0 supported=36 online=0`.
  - Default recognizer: `result=ok enUS=installed installed=3 pending=0 supported=34 online=0`. It calls back **three times**: first `err=CANNOT_CHECK_SUPPORT` (error 14), then the same `ok` result twice. That happened on all 3 runs, so a product caller must accept the first `ok` and ignore the rest.
  - **Verdict:** en-US is **installed on the device** for both recognizers, so **offline dictation should work on the Pixel**, unlike the `<oneplus>`. Dictation *accuracy* on the Pixel isn't re-measured here (M4).
- **HID from our own code (old 4.4):** `PROBE hid-register proxy=connected registerApp=true`, then `appStatus=registered plugged=major=0x0100` (the bonded Mac, a Computer-class device). **Our code gets the HID device role on the Pixel 8a.** `dumpsys bluetooth_manager` lists `HidDeviceService`. When the harness closes, `appStatus=unregistered plugged=none` and `proxy=disconnected`, so nothing is left registered. WP1's open-source app is no longer installed, so there was no contention for the role.
- **Release install, developer verification (old 4.5):** `assembleRelease` → `check-release-signing.sh` OK (the pinned release key) → `adb install` → `Success`. **No prompt** on the phone (screenshot after the install: Developer options, unchanged), and the release harness cold-starts and logs its `PROBE keystore … result=ok` line. `dumpsys package`: `installerPackageName=null packageSource=1`. Then `adb uninstall` → `Success`. **Verdict:** sideloading over adb with the operator's own key works on Android 17 with no developer-verification step. The debug harness stays installed for Phase 2 and until WP5.4.
- **Edge-to-edge:** on API 37 the harness's title draws under the status bar (target SDK 37 enforces edge-to-edge). It's harmless in the harness, but the product's Compose screens must apply window insets from M2 on.

### WP4 capability table

| Capability | `<oneplus>` (OnePlus 3, Android 9, measured) | Pixel 8a (dev phone, Android 17, measured in WP4b) | Pixel 7a (plan dropped 2026-12-08) |
|---|---|---|---|
| StrongBox key | **not** (`featStrongbox=false`) | **supported** (`strongbox=granted security=STRONGBOX`) | — |
| Per-use strong biometric key | **not** (fingerprint sensor dead → `NONE_ENROLLED`, keygen refused) | **supported** (`perUse=api30:timeout=0:type=2`; every `crypt` needed a fresh touch or look) | — |
| Fingerprint as `BIOMETRIC_STRONG` | **not** (sensor doesn't work) | **supported** (encrypt + decrypt `roundtrip=match`; fingerprint `acceptCrypto` 0 → 2) | — |
| Face as `BIOMETRIC_STRONG` | n/a (no face hardware flag on API 28) | **supported** (decrypt `roundtrip=match`; face `acceptCrypto` 5 → 6, fingerprint unchanged). First try: face sensor stopped, prompt on fingerprint only; worked on retry at eye level | — |
| Key invalidated by new enrollment | n/a (no key) | **supported** (`KeyPermanentlyInvalidatedException`, no prompt shown; regen then works) | — |
| Default speech, online | **supported**: WER 14.2 % raw / 12.0 % lenient on the operator's long-prompt style; "good enough" (operator) | not re-measured (M4) | — |
| Default speech, offline | **not** (`LANGUAGE_UNAVAILABLE`, no offline en-US pack) | **expected yes** (`enUS=installed` on the default recognizer; not dictated offline) | — |
| On-device speech (API 31+) | n/a (API 28) | **available** (`onDevice=true`, `enUS=installed`); no recognition run (M4) | — |
| Streaming partial results | **supported** (216 partials / prompt) | not measured (M4) | — |
| Bluetooth HID device role | **not** (no `HidDeviceService` in the BT stack) | **supported** (WP1 off-the-shelf app, incl. the FileVault screen; WP4b `registerApp=true` from our own code) | — |
| HID from our own code + ⌘ chords | n/a (no HID role) | registration **supported** (WP4b); typing + chords exercised in M2 | — |
| Release-signed `adb install` (developer verification) | `Success` (WP3) | **`Success`, no prompt** (Android 17, patch 2026-10-05) | — |

_Update, later on 2026-12-08 (operator): the **Pixel 8a is the dev phone**. The Pixel 7a plan is dropped, and the 8a column now describes the dev phone._

_Update 2 (operator, 2026-12-08): **M3 is back in its original slot**, and the Pixel 8a column's "deferred to M3" cells were caught up in **WP4b** on 2026-12-09 (before WP5 and D1)._

### WP5 inputs (facts, no decision)

- The `<oneplus>` can run UI work and online dictation. It **can't** be a Bluetooth keyboard, can't hold the unlock key, and has no on-device or offline speech. Lowering the product's minSdk to 28 for it would buy UI and dictation testing only, not the core.
- HID development needs a HID-capable phone. The **Pixel 8a** is the dev phone (Android 17, API 37, so minSdk 31 installs there), and our own code gets the HID device role on it (WP4b). The Pixel 7a plan is dropped.
- **D1 is back at WP5** (M3 restored to its slot). WP1 showed Bluetooth HID types at the FileVault screen.
- **Stored-password conditions on the Pixel 8a (WP4b):** (1) StrongBox key: met; (2) a strong biometric on every use: met, with **both fingerprint and face** accepted as `BIOMETRIC_STRONG`; (3) invalidated by new enrollment: met (`KeyPermanentlyInvalidatedException`). Conditions (4) no backup and (5) delivered only to the paired Mac are product-design properties, not phone capabilities, so WP4b doesn't test them.
- **Face timing (one observation):** on the first face try the face sensor had stopped while the prompt still waited on fingerprint (`dumpsys biometric`: face `state: 4`, fingerprint `state: 3`), and the operator saw no face scan; the retry at eye level worked. Likely cause: the face sensor's short window when the prompt opens. Not measured beyond this one try. An unlock key that relies on face should open its prompt while the operator is looking at the phone, and offer a way to retry face.
- **Offline dictation on the Pixel 8a is expected** (`enUS=installed` on both recognizers), unlike the `<oneplus>`. Its accuracy is an M4 measurement.
- **Install path:** sideloading the release-signed build over `adb` on Android 17 shows no developer-verification step.
- **Operator's read of this table (2026-12-08):** "that's really no good then with oneplus". Through M4 the companion keys act by sending Bluetooth keystrokes, so on the OnePlus they'd light up and nothing would happen in Claudesk. It can show layout and feel only, until M5's network link.
- M4 Dictate inputs are in backlog SURFACE-2026-12-08-M4-DICTATION-DESIGN-INPUTS: continuous capture, streaming in a bounded live view, a vocabulary fix-up map, never auto-send, token keys `1`–`5` / `A`–`C` / `vh` / newline.

## M2 WP2: Soft-keyboard bridge (Gboard, Pixel 8a)

**Question (WBS WP2):** with our own `InputConnection` and the arch's flags, what exactly does Gboard call per keystroke? Does it compose or auto-correct anyway, and does Backspace on an empty editor send anything?

- **Setup (2026-12-09):** the debug app's Keyboard & mouse mode, a "Type here" surface on `HidInputConnection` (`app/src/main/java/com/claudesk/companion/ui/keyboard/`), which keeps no local text and logs every call (`IME …`, tag `Companion`). Gboard 18.6.8, Android 17, Pixel 8a.
- **Method:** `probes/m2wp2/drive-gboard.sh` drives Gboard itself. Keys are found by their accessibility labels in `uiautomator dump --windows`. Taps, long-presses and glides are real touch events (`input tap` / `input motionevent`) on Gboard's window, so Gboard handles them as keystrokes. The paste comes from Gboard's clipboard: the debug app puts the probe string on the clipboard itself (`--es probeClip`), and the driver taps the clip in Gboard's toolbar when it's offered (config A) or in Gboard's clipboard panel otherwise (config B). Each step is bracketed by a `MARK` line in the same log, and each configuration is confirmed from its own `session start` line before any keystroke. Every keystroke in the WBS list was agent-driven, so no operator typing session was needed.
- **Safety:** `adb shell input` types into whatever has focus, and Gboard is shared by every app, so the driver checks before every input action that the app's own window has focus, and aborts otherwise. It never opens another app. (An earlier version filled the clipboard through the Settings search field, and its keystrokes left a draft in a chat app that came to the front; that version was replaced, and its log discarded.)
- **Raw log:** `probes/m2wp2/calls-2026-12-09.log` (one run of the three configurations; the table below quotes it).
- **Configurations** (debug switches in the app):
  - **A, the design flags:** `inputType=0x80091` (`TEXT | VISIBLE_PASSWORD | NO_SUGGESTIONS`), `imeOptions=0x11000001` (`ACTION_NONE | NO_PERSONALIZED_LEARNING | NO_EXTRACT_UI`).
  - **B, without the visible-password variation:** `inputType=0x80001`, to see what that variation buys and costs.
  - **C, A plus the empty-editor sentinel:** the getters report one space before the cursor.

### Call-log table

Calls as logged, in order. Every edit is followed by our own `-> updateSelection(0, 0)` report (left out here). Gboard's getter calls (`getTextBeforeCursor(4096, 1)` and the like, all answered `""`) are left out too.

| Keystroke | A: design flags | B: no visible-password variation | C: sentinel on |
|---|---|---|---|
| letters (`h`, `i`) | `commitText("h", 1)`, `commitText("i", 1)` | same as A | same as A |
| Shift, then `A` | `sendKeyEvent(DOWN KEYCODE_SHIFT_LEFT(59))`, `sendKeyEvent(UP KEYCODE_SHIFT_LEFT(59) meta=0x1)`, `commitText("A", 1)` | same as A | not run |
| digits (`1`, `2`) | `commitText("1", 1)`, `commitText("2", 1)` | no number row: the taps hit the `q`/`w` digit hints → `commitText("q", 1)`, `commitText("w", 1)` | not run |
| symbols (`@`, `#`, via `?123`) | `commitText("@", 1)`, `commitText("#", 1)` | same as A | not run |
| space | `commitText(" ", 1)` | same as A | not run |
| Backspace with text (after `x`) | `commitText("x", 1)`, then `sendKeyEvent(DOWN KEYCODE_DEL(67))`, `sendKeyEvent(UP KEYCODE_DEL(67))` | same as A | after `i`: same key events |
| Backspace on an empty editor (fresh session) | `sendKeyEvent(DOWN KEYCODE_DEL(67))`, `sendKeyEvent(UP KEYCODE_DEL(67))` | same as A | same as A |
| Enter | `sendKeyEvent(DOWN KEYCODE_ENTER(66))`, `sendKeyEvent(UP KEYCODE_ENTER(66))` | same as A | not run |
| period | `commitText(".", 1)` | same as A | not run |
| double space | `commitText(" ", 1)` twice (no auto-period) | same as A | not run |
| typo `teh` + space | `commitText("t", 1)` … `commitText("h", 1)`, `commitText(" ", 1)` (**not corrected**) | `commitText("t", 1)` … `commitText("h", 1)`, then **auto-corrected:** `beginBatchEdit()`, `deleteSurroundingText(3, 0)`, `commitCorrection(CorrectionInfo{#25 "" -> "the "})`, `commitText("the ", 1)`, `endBatchEdit()` | not run |
| long-press alternate (`e`, popup default) | `commitText("é" [U+00E9], 1)` | the default is the digit hint: `commitText("3", 1)` | not run |
| long-press alternate (`e`, slide to `è`) | `commitText("è" [U+00E8], 1)` | same as A | not run |
| emoji | **refused:** the emoji key shows "This app does not support images here" and no panel opens | the panel opens (bottom-row emoji key); 😀 → `commitText("😀" [U+1F600], 1)` | not run |
| glide (`h-e-l-o`) | **off:** only the key under the finger at release, `commitText("o", 1)` | **works:** `commitText(" hello", 1)` (one call, with a leading space) | not run |
| paste from the clipboard bar | `commitText("pasted-probe-A", 1)` | `finishComposingText()`, `commitText("pasted-probe-B", 1)` | not run |

### Findings

- **No composing in any configuration.** Under A and B every keystroke is a prompt `commitText` or a key event. `setComposingText` was never called. (B adds stray `finishComposingText()` calls: at session start, before the paste, and when the session ends.)
- **No auto-correct under A.** `teh ` stays `teh `, and a double space stays two spaces. Under B Gboard shows a suggestion strip after typing and auto-corrects, both *despite* `NO_SUGGESTIONS`, rewriting text it remembers typing: we report an empty editor, yet it sends `deleteSurroundingText(3, 0)`. So **the visible-password variation is what keeps Gboard key-like.**
- **Backspace is always a key event:** `KEYCODE_DEL` down/up, on an empty editor too, with or without the sentinel (C behaves exactly like A). **The sentinel isn't needed** (WBS 2.3 not triggered).
- **Enter is a key event** (`KEYCODE_ENTER`), not `performEditorAction`, under `IME_ACTION_NONE`.
- **Shift is reported as key events** (`KEYCODE_SHIFT_LEFT` down/up) before the already-upper-case `commitText("A", 1)`.
- **Long-press alternates commit precomposed characters** (`é` U+00E9, `è` U+00E8), never `e` + a combining accent.
- **What A costs:** glide typing and Gboard's emoji panel are off. B gets both back (an emoji arrives as one `commitText`), but brings auto-correct, loses the number row, and long-pressing `e` gives a digit.
- **Session plumbing:** a session start calls `createInputConnection` twice and closes the first connection at once (in the recorded run, two `session start` lines per configuration; earlier runs logged more, from extra session restarts), so each call gets its own `HidInputConnection`.

### What WP4 takes from this

- `commitText(text)` → `HidService.sendText(text)` (a paste is one call carrying the whole string). Non-ASCII from long-press goes through `KeyMapper`'s Option sequences (é = ⌥E e), and an emoji is reported by `TypeResult` as untypable.
- `KEYCODE_DEL` → Backspace; `KEYCODE_ENTER` → Return. **Modifier-only key events (`KEYCODE_SHIFT_*`) are dropped**: the case is already in the committed text, and the real ⌘ ⌥ ⌃ ⇧ come from the modifier row.
- `deleteSurroundingText(n, 0)` → n Backspaces. Not seen under A, but cheap and correct if Gboard ever sends it.
- No sentinel and no composing handling needed. The probe's debug switches (sentinel, visible-password variation) go in WP4.

**Verdict:** design A works. Under the arch's flags Gboard sends each keystroke as a prompt `commitText` or a `KEYCODE_DEL` / `KEYCODE_ENTER` key event, with no composing and no auto-correct, and Backspace on an empty editor is covered natively. The cost is no glide typing and no emoji panel (emoji aren't typable over HID anyway).

**Operator (2026-12-09, WP2 verify-human):** A, keeping the visible-password variation: no glide, and no auto-correct reaching prompts or shell commands.


## M2 WP4: The Mac's U.S. Option layer (2026-12-11)

**Method:** `probes/m2wp4/option-table.swift` reads the Mac's own layout data (`com.apple.keylayout.US`, the layout this Mac uses) and types key sequences with `UCKeyTranslate`, carrying dead-key state. It is read-only: no focus, no window, no keys sent. This replaces the plan's Keyboard Viewer check, which would have taken the shared Mac's focus. `--dump` lists the whole Option layer, and check mode types every row of `KeyMapper`'s exported map (`app/build/keymap/keymap.tsv`, written by `KeyMapperTest`). `probes/m2wp4/check-option-table.sh` wraps it.

**What the layer holds:**
- **Single keys:** 91 ⌥ / ⌥⇧ keys type a character. Among them: `–` ⌥-, `—` ⌥⇧-, `“ ”` ⌥[ / ⌥⇧[, `‘ ’` ⌥] / ⌥⇧], `…` ⌥;, `ç` ⌥C, `€` ⌥⇧2, `•` ⌥8, `°` ⌥⇧8, and the no-break space ⌥Space.
- **Dead keys:** five, matching arch's list:
  - ⌥E: acute on a e i o u;
  - ⌥\`: grave on a e i o u;
  - ⌥I: circumflex on a e i o u;
  - ⌥U: diaeresis on a e i o u y;
  - ⌥N: tilde on a n o.

  Each takes its upper-case base with ⇧. With J, ⌥E gives `j` + a combining accent (two code points), so it isn't in the table. Dead key + Space gives the spacing accent, which a single ⌥⇧ key also types.
- **Where both exist, the single key wins** (`Î` = ⌥⇧D, not ⌥I then ⇧I).

**Result:** `KeyMapper`'s table has 223 rows (95 printable ASCII + 128 Option-layer characters). Every row matched the layout data (`rows=223 mismatches=0`). A deliberately broken row (`é` → ⌥E A) was reported as a mismatch (`got U+00E1`, exit 1).

## M2 acceptance (WP6, 2026-12-12)

**What was run:** the release build on the `<pixel>`, a fix for the drag hold, and the soak instrument. The hour-long acceptance session (the soak with forced drops, and a full working session with no physical keyboard or mouse) was **deferred by the operator to natural dogfooding**: "I won't be using it for 1 hour tho. I guess i'll just naturally dogfood it once it's released. and provide feedback afterward." Tracked as backlog SURFACE-2026-12-12-M2-DOGFOOD-FEEDBACK.

**Release build:**
- `assembleRelease`, signed by the pinned release key (`scripts/check-release-signing.sh`).
- The merged manifest has 6 permissions and no `INTERNET`.
- `adb install -r` over the WP1-era release install (same key, so data is kept). No developer-verification prompt.
- **First launch** showed the runtime-permission dialog, because that install had never been granted any. The three permissions (Bluetooth connect/advertise, notifications) were granted with `adb shell pm grant`.
- **Hand-over:** the debug app's HID service was stopped first (`--ez hidDisconnect true`). The release app then registered, auto-adopted the bonded `<mac-mini>`, and logged "connect requested → ready in 2116 ms".
- The Mac's `ioreg` shows one Bluetooth HID device, vendor 0x00E0, with usages (1,6) keyboard and (1,2) mouse.
- The safe-area guard passes on the release app.

**Drag hold (backlog MAJOR SURFACE-2026-12-12-QUALITY-BUTTON-HOLD-ENDS-ON-SLIDE-OFF):**
- **The bug:** a Left/Right hold ended when the thumb slid off the button, because `waitForUpOrCancellation` returns on leaving bounds.
- **The fix:** the hold now waits for that pointer to lift (`awaitLift`).
- **The check:** `probes/m2wp5/drive-pointer.sh dry` gained a slide-off case. A 2.4 s drag from Left click onto the pad logs one gesture, "2 reports (buttons=1 motion=0 scroll=0 ms=4639)". The new `ms=` field is the press → lift length, so an early release would read about 500.
- Not yet tried in hand: that is part of the dogfood feedback.

**Soak instrument (`probes/m2wp6/soak.sh`):**
- **Reshaped** per SURFACE-2026-12-11-M2-WP6-SOAK-LINK-DOESNT-IDLE: our link stays up, so it counts wakes after **forced drops** rather than idle wakes.
- **Data source:** it parses the app's own wake log (`LinkController`: "connect requested → ready in N ms", "link ready (Mac-initiated)", "connect failed after N ms") and `HidService`'s state, refusal and stop lines.
- **Output:** `wakes`, `drops`, `failed_wakes`, `final` (the link's state at the end, with the stop reason if the service stopped), `connecting_at_end`, `refused`, `send_failed` and stop reasons. It adds battery drain when the phone is unplugged at both ends. A soak passes on `failed_wakes=0 connecting_at_end=0 send_failed=0`. A `registered` or `stopped(…)` final state is normal in unscripted use: the app reconnects only with its UI in front, and a stop is logged by its stop lines rather than a final state line. (WP6 refactor; it replaces `down_at_end`, which misread both cases.)
- **Self-test** (`test-soak.sh`, run by `probes/test-check-probes.sh`): fixture logs, a stub adb, and a pin that fails if the app renames a line the soak counts.
- **Capture:** running since 11:33 on the release app's uid (`probes/m2wp6/run-2026-12-12/`, gitignored), so natural use is counted. At WP6 close it held only the operator's typing (soft-keyboard bridge lines: lengths and key codes, no text): `wakes=0 drops=0 failed_wakes=0 down_at_end=0`. It started on mains power at 100%, so its battery line will read n/a unless the phone is unplugged at both start and stop.

**Pointer:**
- Trackpad feel: the operator says "all good". It was approved in hand at WP5 (2026-12-12).
- **Pointer-speed default:** **1.00×**, kept (operator).

**Verdicts:**
- **Release build installed and live:** go.
- **Trackpad feel / speed default:** go, 1.00×.
- **Soak (failed wakes after forced drops, target 0):** **not run**. The instrument is ready; the measurement comes from dogfooding.
- **Full session with no physical keyboard or mouse:** **not run**. The operator's dogfood feedback answers it.

**M2 verdict: go, provisional.** Every M2 deliverable is built and verified on the device. The two exit criteria that need an hour of the operator's real use (the full session, and the soak with no failed wakes) close with the dogfood feedback. Any failure it reports becomes a fix or a backlog item.

**Dogfood feedback (2026-12-15): go, final.** The operator: "both good" (M2 and M3). The soak capture on the release app (`probes/m2wp6/run-2026-12-12/`, stopped 2026-12-15; the stream had already ended, after 176 min) counted `wakes=2 failed_wakes=0 connecting_at_end=0 send_failed=0 drops=0 refused=0`, ready in 1652 ms median / 2091 ms max, idle stops only. The full no-keyboard session is answered by the operator's word.


## M3 acceptance (WP1 + WP5, 2026-12-13)

**What was run:** the release build with the Unlock key on the `<pixel>`, and the operator's **real** Mac password stored in it. The cold-boot unlock (WP5) and WP1's question (does **our** app type at the FileVault screen?) ride on the operator's **next natural restart** together. WP4's review MAJOR was fixed first (commit c03fa31): a password run stops at the first failed `sendReport`; there is no per-key link check (it couldn't see a mid-run drop).

**Release build:**
- `assembleRelease` (24 s), signed by the pinned release key (`check-release-signing.sh`: `63b6f0104e02…`). The merged manifest requests 7 permissions, all on the allowlist: no `INTERNET`, no `USE_FINGERPRINT`.
- `adb install -r` over the M2 release install: `lastUpdateTime` 2026-12-13, `firstInstallTime` 2026-12-09 kept (an update in place, data kept). The installed `base.apk` has the same SHA-256 as the build.
- On launch the release app auto-adopted the bonded `<mac-mini>`: "HID connect requested → ready in 2263 ms", with no Pair step and nothing typed. The safe-area guard passes (15 nodes), and **Unlock** is on the Keyboard & mouse screen.
- The debug build is now labelled **"Companion DEBUG"** on the launcher (a debug-only `app_name`), so it can't be confused with the release **"Claudesk Companion"**. The operator couldn't tell them apart before.
- **The real password** was set by the operator in the release app (Mac → Mac password → Set, biometric), and the sheet reads it as stored. The agent never saw it, and at the operator's word did not read the post-Set log (one key-flags line was seen by accident; see condition 1).

**The five stored-password conditions (arch → Security model), each with its evidence:**

| # | Condition | Evidence | Verdict |
|---|---|---|---|
| 1 | Hardware-backed key (StrongBox), usable only while the phone is unlocked | Same `VaultKey` code in debug and release (`setIsStrongBoxBacked`, `setUnlockedDeviceRequired(true)`). Debug `vaultSelfTest` on this `<pixel>` (WP2): `security=STRONGBOX … unlockedDeviceRequired=true`. WP3's dummy Set logged `vault key security=STRONGBOX perUse=true authType=BIOMETRIC_STRONG invalidateOnEnroll=true unlockedDeviceRequired=true`. The operator waived reading the release app's post-Set log, but a verify-self link-state capture printed its first buffered line by accident: the **release** key's `vault key security=STRONGBOX perUse=true authType=BIOMETRIC_STRONG invalidateOnEnroll=true unlockedDeviceRequired=true` (16:06:23, key flags only). That matters because `VaultKey` falls back to TEE if StrongBox is refused, so the shared code alone doesn't prove StrongBox. | **go** |
| 2 | A fresh strong biometric on every use | `setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG)` (timeout 0 = per operation, bound to a `CryptoObject`). The self-test showed an unauthenticated use **refused** (`unauthenticatedUse=refused refusedBy=IllegalBlockSizeException`; keystore2 `KEY_USER_NOT_AUTHENTICATED`). `UnlockFlowTest`: a cancelled or failed prompt sends nothing, and Try face again sends nothing until it passes. WP4's device check `keys`: no secret without a biometric. The live lock-screen check prompted (one Unlock, one biometric), and the two operator dry-run captures each logged `prompt result=authenticated`. | **go** |
| 3 | New enrollment invalidates the key | `setInvalidatedByBiometricEnrollment(true)`; the self-test reads `invalidateOnEnroll=true` from `KeyInfo`. WP4b on this `<pixel>`: enrolling a 4th fingerprint gave `KeyPermanentlyInvalidatedException` with no prompt. The vault reads that as `Invalidated` and asks for a new Set (`PasswordVaultTest`). The operator skipped the release-app demo. | **go** |
| 4 | Never backed up | Release APK manifest (`aapt2 dump xmltree`): `allowBackup=false`, `fullBackupContent=false`, `dataExtractionRules` → `data_extraction_rules.xml`, which excludes every domain from cloud backup and device transfer (`BackupRulesTest`). The ciphertext is in `noBackupFilesDir` (`VaultHub` → `FileBlobStore`). | **go** |
| 5 | Only to the paired Mac, never with an automatic Enter | The Unlock key is enabled only while the link is ready, and `HostPolicy` drops any other host, so a ready link is the paired Mac (`HostPolicyTest`, `UnlockFlowTest`). `PasswordRule` accepts printable ASCII only (`PasswordRuleTest`). `UnlockKeysTest`: each of the 95 printable characters is one character key with at most Shift. `UnlockFlowTest`: `HidUnlocker` never enqueues Return, for every allowed character. `SecretRunTest`: a run never sends Return. The "⏎ Log in" offer needs its own tap. WP4's live check: the dummy's dots at the lock screen, ⏎ pressed separately. | **go** |

**The restart (WP1 + WP5), operator steps:**
1. Before: nothing to do. The release app is installed, paired and holds the password.
2. At the FileVault screen after the next natural restart (or a power-on after a shutdown): open **Claudesk Companion** → wait for "Connected to the Mac" → tap **Unlock** → fingerprint or face → the dots appear → tap **⏎ Log in** → desktop.
3. If it didn't connect, or the dot count looked short, say what you saw, then fall back to typing the password with Gboard in Keyboard & mouse mode and ⏎ (WP1's original test), and say whether that worked.
4. Tell the agent "worked" or what happened. A short dot count means raising the 40 ms pace (`SecretRun.KEY_PACE_MS`).

**Verdicts:**
- **Release build with the real password stored:** go.
- **Five conditions:** go, each with the evidence above.
- **Real password through Unlock (16:28, release app):** `prompt result=authenticated`, then a full `HID secret: sent` count (sent equal to total): every character sent, no short count. The real password's count is deliberately not recorded (it is its length). The operator reported "works well". The Mac's boot time (15:36) predates the release install, so this wasn't a cold boot.
- **WP1 (our app at the FileVault screen):** **not yet observed** with this build.
- **WP5 (cold-boot unlock with the Unlock key):** **not yet observed**. The operator accepted it without the restart: "I have faith in it. it will work. I'll just let you know later if it doesn't."

**M3 verdict: go, provisional.** The cold boot is carried by backlog SURFACE-2026-12-13-M3-RESTART-UNLOCK-VERDICT and closes on the operator's word, or reopens if a restart fails, as M2's verdict did with dogfooding.

**Operator report (2026-12-15): go, final.** The operator: "both good" (M2 and M3). The Mac last booted 2026-12-15 17:03. The phone's log no longer held that run's `prompt result=` / `HID secret:` lines, so the WP1 and WP5 verdicts rest on the operator's word, as planned.

## M4 WP1: Prompt focus and long HID text runs (2026-12-15)

**Questions (WBS M4 WP1):** which chord sequence leaves the caret in Claudesk's Prompt editor from every starting state? Is a plain Return there a newline, not Send? Does a ~1,500-character burst arrive intact at M2's key timing?

**Method:** one greenlit Mac sitting of about 5 min (operator, 2026-12-15 18:57–19:02), the production Claudesk app, the `scratch-a` workspace at center stage.
- Input came from the debug app's `HidProbeActivity` over the M2 link, driven by `am start` extras (`probes/m4wp1/drive-focus.sh`): no taps and no Gboard. Its allow-list refuses ⌘↵, ⇧⌘↵ and Return as chords.
- **Readback:** Claudesk's accessibility tree, read-only through System Events (`probes/m4wp1/ax-focus.sh`). It gives the focused element (CodeMirror's `.cm-content` inside the Prompt slot vs the CC pane's xterm textarea), the front panel and the Prompt editor's value length and line count. It never gives text. `screencapture -x` isn't available, because the agent has no Screen Recording permission.
- **Guard:** before every send, the driver checks that Claudesk is in front and that the active tile's workspace name (its AXHelp) starts with `scratch-`.
- A marker was typed only after the tree showed the Prompt editor focused, and then read back from the editor's value. Nothing was ever typed into a CC input line.

**Focus results** (`tmp/m4wp1-sitting/results.tsv`, gitignored):

| Starting state | How it was built | ⌘⇧D, ⌘⇧O | ⌘⇧O alone |
|---|---|---|---|
| A: Prompt in front, CC pane focused (right after an agent key) | ⌘⇧O, then agent key 1, then agent key 4 (scratch-a); the tree confirmed slot=prompt, focus=cc | **Prompt editor, marker landed** | **stays in the CC pane** (nothing typed) |
| B: another panel in front (Docs) | as found | **Prompt editor, marker landed** | not run (a panel change fires `autoFocus` anyway) |
| C: Prompt editor already focused | after B | **Prompt editor, marker landed** | not run |
| D: a workspace whose only panel is Prompt (remote) | **not tested**: the only remote workspace open is a real project | — | — |

The control reproduces the research finding: after an agent key, a bare ⌘⇧O leaves focus in Claude Code, where typed text would land in CC's own input line.

**Return:** a line break in the Prompt editor, not a Send. After marker, Return, marker, the editor had more lines and still held the second marker. A Send empties the draft, so the draft being intact is the evidence that nothing was sent; the probe also can't send ⌘↵. CodeMirror's AX value doesn't count lines 1:1 (an empty editor reads as `"\n"`, and one Return added 3 separators), so the driver checks lines relatively. scratch-a has no Claude Code transcripts on disk, so the transcript-growth check had nothing to compare.

**Burst:** `probes/m4wp1/burst-corpus.txt` (1,708 characters, 15 lines: the WP1 corpus, five of the operator-style prompts and all 149 single-code-point Option-layer characters) went as one `sendText` (1,749 keys) into a scratch TextEdit document at M2's timing, with **no pace**. It took ~45 s.
- `diff_burst.py` → `PASS-AUTOCORRECT chars=1708 words=7`. **No key was lost or repeated.** Every symbol and every Option-layer character arrived exactly.
- The 7 differences are TextEdit's own corrections, which stay on with Substitutions off: line-start capitals (the, line ×2, indented) and spelling auto-correct (logcat → logical, keystore → keystone, Claudesk → Claude's).
- The diff now treats a whole-word swap between plain words as auto-correct, except when it is the original word with one key lost or repeated, which is what an HID drop looks like.

**Verdicts:**
- **`focusPrompt()` = ⌘⇧D, ⌘⇧O**, with no wait. It works from states A, B and C. The Diff panel shows briefly before Prompt returns.
- **State D (remote, Prompt-only workspace): not covered.** If ⌘⇧D has no panel to show there, ⌘⇧O changes nothing and the caret stays where it was. Per arch's outcome rule, Deliver's copy names the assumption ("Typing into the Prompt panel — click it first if the caret is elsewhere"). The Claudesk-side fix ("⌘⇧O always focuses the editor") goes into M5's `feature-request`.
- **Return in the Prompt editor is a newline**, so a dictated draft's line breaks can be typed as Return.
- **Text-run pace: 0 ms.** M2's timing (press, 12 ms, release, 12 ms) carried 1,749 keys intact, so WP4's `TextRun` adds no pace. Revisit only if a dogfood Deliver ever shows a lost key.

### Re-check on Claudesk v0.11.3 (2026-12-16): a bare ⌘⇧O now works everywhere

At the operator's request (2026-12-15), the companion asked Claudesk to make ⌘⇧O always focus the Prompt editor (`workflow-system/outbox/2026-12-15-claudesk-companion-cmd-shift-o-always-focuses-prompt.md`). Claudesk shipped it in **v0.11.3** (fix `dabb392`; reply `workflow-system/inbox/archive/2026-12-16-claudesk-cmd-shift-o-focus-shipped-v0.11.3.md`). The installed app was 0.11.3, and the running process had started after the install.

**Method:** one greenlit sitting (2026-12-16 09:15–09:19), the same driver and accessibility readback. Two scratch workspaces:
- `scratch-a` (local, tile 6);
- `scratch-remote`, a **remote** workspace on a throwaway local ssh host (`probes/m4wp1/remote-scratch/`: a Docker container on 127.0.0.1 with a stub `claude` that passes Claudesk's preflight). Like any remote workspace, its only panels are Prompt (and Docs, which is absent here because the remote host has no workflow system).

State A was built by switching between the two scratch tiles, so no other workspace was touched. Afterwards the active tile was read back as `scratch-remote`. Results (`tmp/m4wp1-sitting2/results.tsv`, gitignored):

| Workspace | Starting state | Bare ⌘⇧O |
|---|---|---|
| scratch-a | A: Prompt in front, CC pane focused (right after an agent key) | **Prompt editor, marker landed** |
| scratch-a | B: another panel in front (Terminal) | **Prompt editor, marker landed** |
| scratch-a | C: Prompt editor already focused | **Prompt editor, marker landed** |
| scratch-remote | A: Prompt in front, CC pane focused (right after an agent key) | **Prompt editor, marker landed** |

Both drafts were cleared afterwards. Driver notes: the Diff panel's slot isn't one the accessibility reader names, so state B used the Terminal panel; ⌘⇧K isn't on the probe's allow-list, so the probe refused it and nothing was sent.

**Verdict (supersedes the 2026-12-15 one above): `focusPrompt()` = a bare ⌘⇧O**, with no Diff flash. It covers local and remote workspaces, including right after an agent key. Deliver's copy needs no "click into the Prompt panel first" caveat. The other 2026-12-15 verdicts stand: Return is a newline, and the text-run pace is 0 ms.

## M4 WP2: the Pixel's recognizer (2026-12-13)

**Question (WBS M4 WP2):** for WP5's Dictate key, does a segmented session hold one session across pauses, how often do partials arrive, do biasing strings fix the product terms, and how do the on-device and default recognizers compare on the operator's long-prompt style?

**Method (silent, agent-only):**
- **Audio:** macOS `say -o` renders the 10 WP4 prompts (`probes/wp4/assets/dictation-prompts.txt`, 908 words) to files, with a 1.2 s pause after each sentence. That's `probes/m4wp2/make-audio.sh`: no sound, no Mac focus. Two voices: **Samantha** (the main set) and **Reed** (the spot check).
- **The probe:** a debug-only activity (`app/src/debug/…/debugprobe/`) plays each file **in real time** into a pipe given as `EXTRA_AUDIO_SOURCE`, so nobody speaks. It never starts the debug app's HID service.
- **Driver and scorer:** `probes/m4wp2/run-probe.sh` / `run-matrix.sh`, with raw lines in `probes/m4wp2/results/<config>.log`, scored by the unchanged WP4 scorer through `probes/m4wp2/score-all.sh`.
- **Limit:** WER here is **relative**. TTS voices aren't the operator, and the voice alone moves the on-device WER from 1.8 % to 7.4 %. The operator's own accuracy comes from WP6's dogfooding. The bar stays their 2026-12-08 verdict: 12–14 % is good enough with streaming and a separate Send.

**Capture modes (prompt 1, `results/p1-*.log`, `p1t-*.log`):**
- **File input works on both recognizers**, but only with the `<queries>` entry for `android.speech.RecognitionService` in the manifest. Without it `isOnDeviceRecognitionAvailable` reads false.
- **Segmented, ended by the audio source** (`EXTRA_SEGMENTED_SESSION = EXTRA_AUDIO_SOURCE`): **one session across every pause**, on both recognizers. Segments arrive in `onSegmentResults` (4.7 per prompt), and the session ends at `onEndOfSegmentedSession` once the pipe closes. No audio lost (`lostMs=0` on all 70 prompt runs).
- **Segmented, ended by silence** (`EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS`): the on-device recognizer ends with `CLIENT` and no segments, and the default one ignores the mode (a normal session that ends at the first pause). **Not usable.**
- **Restart (no segmented session) with file input:** the session runs past the pauses to the end of the file, then returns an empty final despite the partials. File input can't measure this mode. (On the `<oneplus>` mic in WP4 it ended at pauses with real finals.)

**Matrix (all segmented, audio-ended; 10 prompts each):**

| config | WER raw | WER lenient | product terms | segments/prompt | partials/s | first partial (median) | errors |
|---|---|---|---|---|---|---|---|
| default-seg-bias | 7.4 % | 6.0 % | 4/15 | 4.7 | 5.2 | 1.3 s | 0 |
| default-seg-nobias-offline | 1.8 % | 0.6 % | 8/15 | 4.7 | 6.3 | 0.6 s | 0 |
| default-seg-nobias | 6.4 % | 5.0 % | 4/15 | 4.7 | 5.2 | 1.4 s | 0 |
| ondevice-seg-bias | 1.8 % | 0.6 % | 8/15 | 4.7 | 6.3 | 0.6 s | 0 |
| ondevice-seg-nobias | 1.8 % | 0.6 % | 8/15 | 4.7 | 6.3 | 0.6 s | 0 |
| reed-default-seg-nobias | 17.5 % | 16.2 % | 2/15 | 4.7 | 4.4 | 1.5 s | 0 |
| reed-ondevice-seg-nobias | 7.4 % | 6.4 % | 5/15 | 4.7 | 5.5 | 0.8 s | 0 |

- **Partials per prompt** (mean over the 10 prompts, from the raw logs) and the first-partial range: on-device **192**, first at 410–790 ms (median 641 ms); default **160**, at 1,170–2,455 ms (median 1,406 ms). With Reed: on-device 194 at 670–1,009 ms; default 152 at 1,431–2,771 ms.
- **The default recognizer with `EXTRA_PREFER_OFFLINE` scores exactly like the on-device one** (same WER, partial rate and first-partial time), so it apparently runs the same on-device model.
- **Biasing (`EXTRA_BIASING_STRINGS`) does nothing useful:** the same WER on-device (the text differs slightly), and slightly worse on the default recognizer (7.4 % vs 6.4 %).
- **With Samantha, every product term the on-device recognizer misses is a spacing or near-sound error** that a phone-side map can fix ("tail scale", "log cut", "file vault", "track point"). With Reed, some misses are ordinary words ("closes", "keystone", "ad", "end of") that a map can't safely rewrite, so those stay for the operator to correct in the draft. The default recognizer drops words and invents phrases ("will never call the school", "that blood cat").

**Product-term misses (reference → output):**
- **On-device, Samantha:** logcat → "log cut" / "logcut"; tailscale → "tail scale" (×2); trackpoint → "track point"; filevault → "file vault" (×2). Claudesk, adb, OnePlus, Pixel, keystore and handoff came out right.
- **On-device, Reed:** keystore → "keystone"; handoff → "end of"; claudesk → "closes" / "clone disk"; trackpoint → "track point" (×2); filevault → "file world" / "file vault"; tailscale → "tail scale"; adb → "ad".

### Choices for WP5

**Choice for WP5 — recognizer:** the **on-device** recognizer (`createOnDeviceSpeechRecognizer`), with the default recognizer as the fallback only when the on-device one is unavailable. It's the most accurate with both voices (1.8 % vs 6.4 %, and 7.4 % vs 17.5 %), streams sooner (first partial 0.6–0.8 s vs 1.4–1.5 s) and more often (5.5–6.3 vs 4.4–5.2 partials/s), and works with no network.

**Choice for WP5 — capture:** **our own `AudioRecord` capture (16 kHz mono PCM) piped in as `EXTRA_AUDIO_SOURCE` in an audio-ended segmented session.** The operator's Stop closes the pipe and ends the session. It's the only mode that holds one session across pauses, and the silence-ended mode isn't usable. Restart-per-segment stays a fallback only. (Backlog SURFACE-2026-12-13-M4-DICTATION-CAPTURE-VIA-AUDIO-SOURCE carries the arch revision.)

**Choice for WP5 — biasing:** **off.** It has no measurable effect on-device. Product terms go through the phone-side `VocabularyFixups` instead.

**Starting `VocabularyFixups` list** (multi-word or unambiguous forms only; single real words such as "closes", "keystone", "ad" and "end of" are left alone, because rewriting them would corrupt ordinary speech):
- "log cut", "logcut", "log code", "log cart" → logcat
- "tail scale" → Tailscale
- "track point" → trackpoint
- "file vault", "file world", "profile vault", "profile world" → FileVault
- "key store" → keystore
- "cloud desk", "claude desk", "clone disk" → Claudesk
- "hand off" → handoff
- "a tv" → adb (WP4, `<oneplus>`)

**Silent verify-self for WP5:** **yes.** Because WP5 feeds the recognizer through the same pipe, a debug `dictationAudio` extra can replace the mic with one of these files and check segments, partials, fixups and the draft with no sound.

## M4 WP7: Gboard's mic in the "Type here" field (2026-12-17)

**Question:** after dropping the visible-password variation (operator, "Plain text now"), does Gboard offer voice typing in Keyboard & mouse mode?

**Method:** debug app in the dry run, with the new debug extras `--ei imeInputType N --ei imeOptions N` (src/debug). For each flag pair: relaunch, tap "Type here" (banner-gated `dry_tap`), take `uiautomator dump --windows`, and read Gboard's mic key. Gboard 18.6.8, `<pixel>`.

| inputType | imeOptions | Gboard's mic key |
|---|---|---|
| `0x80091` (text, visible password, no suggestions; the M2 flags) | `0x11000001` (none, no learning, no extract UI) | "Use voice typing, Voice input not supported here", disabled |
| `0x80091` | `0x10000001` (learning allowed) | disabled (same label); the number row is present |
| `0x80001` (plain text, no suggestions) | `0x11000001` | disabled |
| `0x80001` | `0x10000001` | **"Use voice typing", enabled** |
| `0x1` (plain text) | `0x11000001` | disabled |
| `0x1` | `0x10000001` | **enabled** |

**Findings:**
- **`IME_FLAG_NO_PERSONALIZED_LEARNING` turns the mic off in every field type.** Gboard treats it as incognito.
- **The visible-password variation turns it off even with learning allowed.** So the mic needs both changes.
- `TYPE_TEXT_FLAG_NO_SUGGESTIONS` makes no difference to the mic.

**Decision (operator, 2026-12-17): "Drop it, get the mic."** The flags are `0x80001` / `0x10000001`. Gboard may learn typed words in this mode, as in any other app. The Mac password goes through Unlock, not Gboard. `scripts/check-ime-bridge.sh` now also fails if the mic key is missing or disabled.

## M4 WP9: punctuation from the on-device recognizer (2026-12-18)

**Question (WBS M4 WP9.1):** does the on-device recognizer punctuate dictation when asked (`EXTRA_ENABLE_FORMATTING`, API 33+), without costing accuracy or latency? If not, should spoken "comma" / "period" become marks through `VocabularyFixups`?

**Method (silent, agent-only, as WP2):**
- **The same 10 WP4 prompts** (Samantha, `say -o`), fed through `EXTRA_AUDIO_SOURCE` into the on-device recognizer in an audio-ended segmented session, with formatting **off** and **`FORMATTING_OPTIMIZE_QUALITY`**. Driver: `FORMATTING=off|quality bash probes/m4wp2/run-probe.sh dictate …`. Raw lines are in `probes/m4wp2/results/ondevice-seg-p-{off,fmt-quality}.log`.
- **A spoken-punctuation fixture:** 3 short prompts with "comma", "period" and "question mark" spoken, plus 1 s pauses (`probes/m4wp9/spoken-punct.txt`, reference `spoken-punct-ref.txt`, audio `make-audio.sh Samantha s probes/m4wp9/spoken-punct.txt`). Raw lines: `results/ondevice-seg-s-{off,fmt-quality}.log`.
- **Scorer:** `probes/m4wp2/score-punct.py` (self-test `test-score-punct.sh`). Each output word is aligned with the reference, and a mark counts as matched when the same mark follows the same word. WER is computed with punctuation and case stripped.

**Results (matched / in the reference / heard):**

| config | WER | periods | commas | question marks | first partial (median) | end after the audio (median) | segments |
|---|---|---|---|---|---|---|---|
| ondevice-seg-p-off | 1.8 % | 0 / 43 / 0 | 0 / 58 / 0 | 0 / 4 / 0 | 648 ms | 1,646 ms | 47 |
| ondevice-seg-p-fmt-quality | 1.8 % | 34 / 43 / 55 | 26 / 58 / 46 | 2 / 4 / 4 | 660 ms | 1,675 ms | 53 |
| ondevice-seg-s-off | 40.5 % | 0 / 5 / 0 | 0 / 4 / 0 | 0 / 1 / 0 | | | |
| ondevice-seg-s-fmt-quality | 40.5 % | 0 / 5 / 5 | 0 / 4 / 2 | 0 / 1 / 2 | | | |

- **Formatting is honoured, at no cost:** the same WER, the same latency, no errors (`err=none` on all 13 runs). The text gets sentence periods, most clause commas, question marks and capitals ("Can you check … again? I think …").
- **Its one quirk is at segment boundaries.** A segment always ends with a mark and the next starts with a capital, so a pause mid-sentence can read "…things started, Most likely next session. We'll …". The extra periods (55 heard against 43 in the reference) come from there. The operator corrects by dictating, so this is accepted for now. Dropping the mark and the capital at a mid-sentence boundary would be guesswork, because the recognizer can't tell the phone a sentence goes on.
- **Spoken punctuation is not converted**, with formatting on or off: "comma" and "period" stay words (hence the 40.5 % WER against the punctuated reference). So the fallback (spoken words as fixups) would be needed only if formatting weren't honoured.

**Choice for WP9:** **formatting on** (`EXTRA_ENABLE_FORMATTING` = `FORMATTING_OPTIMIZE_QUALITY`) in `AndroidRecognizer`; no spoken-punctuation fixups. `DictationSession` joins a segment that starts with a mark without a space (none seen in this run, but kept so a leading mark never floats).

## M5 WP1: the link's network legs, Keystore TLS, Bonjour, the code scanner, zh-CN (2026-12-18)

**Questions (WBS M5 WP1):** which legs need `ACCESS_LOCAL_NETWORK` (target SDK 37)? Can a Keystore EC key do the TLS 1.3 client handshake, StrongBox vs TEE, and how fast? Does Bonjour find the Mac on the phone's hotspot? Does Google's code scanner keep `CAMERA` out of the merged manifest? Is zh-CN usable on the on-device recognizer?

**Method:**
- **A separate `probe` build type** (`com.claudesk.companion.probe`, `app/src/probe/`): it requests `INTERNET`, `ACCESS_NETWORK_STATE` and `ACCESS_LOCAL_NETWORK`, so the debug and release APKs stay `INTERNET`-free until M5 WP4. `LinkProbeActivity` runs `key`/`export`/`connect`/`discover`/`scanner-module`/`scan` from intent extras and logs `PROBE …` lines: leg, counts, timings and exception class names, never an address, port, name or fingerprint.
- **The Mac side** is `probes/m5wp1/tls-echo.py`: mutual TLS 1.3, bound to one named address (wildcards refused), and trusting only the phone's exported certificates, pinned by SHA-256. The phone pins the listener's certificate the same way. Driver: `probes/m5wp1/drive-link.sh wifi|tailnet|discover|scanner|scan <out>` (self-tests: `test-tls-echo.sh`, `test-drive-link.sh`).
  - Each connect cell runs granted first as the positive control, and a denied cell's failure counts as a block only after that.
  - Each run restores the grant, and a hygiene grep runs over every log.
- **zh-CN** uses the M4 WP2 file path: 5 Mandarin prompts, Tingting `say -o` → `EXTRA_AUDIO_SOURCE` in the product's settings (on-device, segmented audio session, formatting quality, no biasing). Driver: `LANG_TAG=… probes/m4wp2/run-probe.sh caps|download|dictate`; score: `probes/m5wp1/score-cer.py`.
- **Networks:** home Wi-Fi; the Pixel's hotspot with the Mac joined (an operator step); and the same hotspot with the Pixel's Wi-Fi client off, on cellular, then with no upstream (operator OK). Raw runs are in gitignored `probes/m5wp1/run-2026-12-18/`.

**Results:**

| Leg × condition | `ACCESS_LOCAL_NETWORK` granted | denied | Per connect (tcp / tls / echo, medians) |
|---|---|---|---|
| Wi-Fi, home (2 runs) | 20/20 | **0/20, TCP timeout (5 s), no errno** | 10–12 / 13–18 / 58–65 ms |
| Wi-Fi, home, Tailscale up | 6/6 | 0/6, TCP timeout | 10–12 / 15 / 59–60 ms |
| Wi-Fi, the Pixel's hotspot (phone also on home Wi-Fi) | 6/6 | 0/6, TCP timeout | 5–6 / 10 / 50–51 ms |
| Wi-Fi, hotspot, phone on cellular | 6/6 | 0/6, TCP timeout | 5–6 / 13–67 / 51–52 ms |
| Tailnet, home (2 runs) | 16/16 | **16/16** | 8–14 / 11–71 / 59–64 ms |
| Tailnet, hotspot, mobile data on and off (relayed, DERP; phone also on home Wi-Fi) | 12/12 | 12/12 | 52–115 / 67–80 / 153–174 ms |
| Tailnet, phone on cellular only | 6/6 | 6/6 | 65–109 / 83–158 / 194–234 ms |
| Tailnet, no upstream at all | 5/6 | 6/6 | first connect timed out, then direct: 5–12 / 8–52 / 36–55 ms |

- **Keystore TLS client key** (EC P-256, Keystore's own self-signed certificate, `X509ExtendedKeyManager` + an exact-SHA-256 `TrustManager`, Conscrypt):
  - **StrongBox:** generation 112–162 ms, a SHA256withECDSA signature 36–52 ms (median of 9 per key; 15 key runs in all);
  - **TEE:** generation 8–50 ms, a signature 2–8 ms.
  - Both report the level asked for (`KeyInfo.securityLevel`), and both handshake with no difference a connect can see.
  - In TLS 1.3 the client's `startHandshake()` returns before the server has checked the client certificate, so only the first application read proves acceptance.
- **Bonjour** (`NsdManager` discover + `registerServiceInfoCallback`, `_claudesk-link._tcp`, advertised by `dns-sd -R`):
  - with the grant: found and resolved to IPv4 in 376–566 ms at home and **181 ms on the hotspot**, then 3/3 pinned connects to the resolved service every time;
  - without the grant: **nothing found** (15 s, no error).
  - **Never hand NsdManager an executor you shut down:** it delivers `onServiceInfoCallbackUnregistered` after you unregister, and a terminated executor crashes the process.
- **Google code scanner** (`play-services-code-scanner` 16.1.0, probe build only):
  - **no `CAMERA`** anywhere;
  - it adds **`INTERNET` and `ACCESS_NETWORK_STATE`** through Google's telemetry transport (`com.google.android.datatransport:transport-backend-cct` / `transport-runtime`), plus ML Kit's delegate activity, discovery service, init provider and datatransport's scheduler service and receiver (read with `probes/m5wp1/manifest-sources.py`);
  - the module was already on the Pixel (`areModulesAvailable` in 46–274 ms), so a first-use download couldn't be timed;
  - one real scan of an 83-character dummy QR shown on the Mac read first time (`ok=true len=83`).
- **zh-CN:**
  - both recognizers **refuse the tag `zh-CN`** (`LANGUAGE_NOT_SUPPORTED`, for download and dictation alike). Their own tag is **`cmn-Hans-CN`**, listed by `checkRecognitionSupport`;
  - on-device it was `supported`, not installed; `triggerModelDownload(cmn-Hans-CN)` → success in **240 s** on Wi-Fi;
  - dictation: **mean CER 5.8 %** in two runs (per prompt 3.3 / 0 / 0 / 21.2 / 4.5 %), with full-width punctuation. The 21 % prompt lost its leading English identifier ("把 README"); the others are one homophone each. The default recognizer scored the same.

**Verdicts:**
1. **`ACCESS_LOCAL_NETWORK`: go, needed for the Wi-Fi leg only.** The **Wi-Fi leg and Bonjour need it**, and a missing grant is a silent timeout or an empty discovery. **The tailnet leg doesn't** (40/40 denied connects across every network). So WP4 asks for it at first need of the Wi-Fi leg (a trusted network), not at install, and treats a Wi-Fi-leg timeout with the grant missing as "permission needed", not "Claudesk down".
2. **Keystore TLS: go, StrongBox.** A StrongBox signature costs ~40 ms and the connect still lands at ~90 ms total on Wi-Fi. TEE remains the fallback if StrongBox key generation fails.
3. **Bonjour on the hotspot: go** (found + resolved in 181 ms, 3/3 pinned connects; nothing without the grant). Operator choice (verify-human): **Bonjour first; if it finds nothing, the last address Claudesk reported** (over the tailnet, or in the pairing QR).
   - **Superseded 2026-12-18 (Claudesk's M21 reply):** Claudesk won't advertise over Bonjour (on macOS it needs the Local Network permission), so the phone uses the address Claudesk reports (`hello.lan`, accepted, or the QR's `lan=`; operator). The verdict stands as a record of the probe.
4. **Tailscale everywhere tried: go, with two facts for WP4.**
   - Away from home it was slower: **through a relay on the hotspot** (DERP confirmed by `tailscale ping`, ~300 ms a connect), and ~400 ms on cellular (relay not confirmed there: that check printed nothing).
   - With no upstream, an already-up Tailscale **found a direct path after one 5 s timeout**; a cold start offline is untested.
   - So trying both legs together (arch D2) matters: on a trusted hotspot the Wi-Fi leg is ~5× faster.
5. **Code scanner: go** (no `CAMERA`; one real scan read first time, `len=83`; operator, verify-human: keep it, its Google telemetry transport accepted; "good enough" as the pairing step). WP5 handles a missing module ("Getting the scanner ready…" + `installModules`).
6. **zh-CN: go** at 5.8 % CER (operator bar: ≤ 10 % = go). WP8 passes **`cmn-Hans-CN`**, the recognizer's own tag, taken from `checkRecognitionSupport`, never a hard-coded `zh-CN`. The model is a one-time ~4-minute download. An English term inside Mandarin speech can drop (one sample).

## M5 WP4: the local-network grant from the strip's Allow (2026-12-19)

- **Setup:** the debug app on the Pixel (API 37), a Wi-Fi address remembered, `ACCESS_LOCAL_NETWORK` not granted (the driver had revoked it), `BLUETOOTH_CONNECT` granted. The strip showed `Direct Wi-Fi to Claudesk needs local network access` + **Allow**.
- **Result (the operator tapped Allow):** **no dialog appeared.** The permission controller's `GrantPermissionsActivity` opened and closed within the same frame, and the app's `RequestPermission` callback logged `link: local network grant=yes`; `dumpsys package` then read `ACCESS_LOCAL_NETWORK: granted=true, flags=[USER_SET|…]`, and the reconnect tried both legs (`legs tried=2`).
- **Why:** on this build `ACCESS_LOCAL_NETWORK` belongs to the **Nearby devices** permission group, which `BLUETOOTH_CONNECT` (granted for the HID link) already holds, so Android grants it silently. In practice Allow is a one-tap grant for this operator; a dialog would appear only if Nearby devices had been denied.
- **Note for drivers:** `pm revoke` of `ACCESS_LOCAL_NETWORK` ends the app's process (a runtime-permission revoke always does); the next start comes back without the grant.

## M4 acceptance (WP6, 2026-12-17)

**What was run:** the release build of the M4 code on the `<pixel>`: a2357a4 on 2026-12-17 (the first release run), then **7341f63** with WP7–WP9 on 2026-12-18 (see "Re-install" below), and a passive capture of its `Companion` log. The exit criterion (one real working or conference day driving Claudesk from the phone, prompts by dictation, no headset or physical keyboard) is the operator's **dogfood day**, unscheduled, as for M2.

**Release build:**
- `assembleRelease`, signed by the pinned release key (`scripts/check-release-signing.sh`). The merged manifest requests the 7 allow-listed permissions (`RECORD_AUDIO` new since M3) plus AndroidX's own app-private receiver permission. No `INTERNET`, no `USE_FINGERPRINT`.
- `adb install -r` over the M3 release install (same key, data kept: first installed 2026-12-09, updated 2026-12-17). No Play Protect dialog. The installed APK's SHA-256 matches the build.
- **Hand-over:** the debug app had no process (its service had idle-stopped), so no `hidDisconnect` launch was needed. Only the release `HidService` runs. The release app adopted the bonded `<mac-mini>` with no Pair step: "connect requested → ready in 1158 ms". Nothing was typed on the Mac.
- The safe-area guard passes on the release app (Keyboard & mouse, 17 nodes), and its UI has the **Companion** tab.
- `RECORD_AUDIO` was **not** pre-granted: the first Dictate tap shows Android's mic dialog, the designed flow.
- The usage record started at zero on 2026-12-17: it lives in the release app's own DataStore, and that app never had Companion mode before. The debug app's counts are separate. **It is cumulative:** the first release run's presses (2026-12-17) are in it, and the 2026-12-18 in-place install kept them. So the day's Copy must be read against a baseline Copy taken before the day, or as a difference from the first run.

**Passive capture (2026-12-17):** `adb logcat -v threadtime -v uid -s 'Companion:*'` streamed to `probes/m4wp6/run-2026-12-17/companion.log` (gitignored) from 17:34 until the Mac restarted overnight. Since 2026-12-18 it streams to `run-2026-12-18/`. It holds key names, counts and states only (`companion key=…`, `dictation: …`, `text: N keys`). It ends when the phone is unplugged or adb restarts, so the Usage view's **Copy** is the robust record.

**The day (instructions given to the operator):**
1. Open **Claudesk Companion** (the release app, not "Companion DEBUG") → **Companion**.
2. The first **Dictate** tap asks for the microphone once: allow it.
3. Work a real day from the phone: agent keys, Prompt, Dictate (tap to start, tap to stop), swipe up on Dictate to Send, arrows/⏎/Esc for `AskUserQuestion`. Keyboard & mouse mode is one tap away for anything else.
4. Afterwards: **⋯ → Usage → Copy** and paste it, and say: what you missed or found awkward; any moment a keyboard or headset was needed; notable mishearings (for `VocabularyFixups`).

**Re-install on the WP7–WP9 code (2026-12-18):** WP6 was held open after the first release run (2026-12-17) so the day runs on the fixes it asked for. The release build of 7341f63 is signed by the pinned key, requests the same 8 permissions, installed in place (data kept, SHA-256 match, no Play Protect dialog) and re-adopted the Mac ("ready in 1070 ms"). Its UI shows WP9's Dictate key. The debug app's keyboard service wasn't running. A new capture streams to `probes/m4wp6/run-2026-12-18/companion.log` (the 2026-12-17 one died with the Mac's restart). What's new for the day:
- **Keyboard & mouse:** "Type here" is a plain text field, so Gboard's mic (voice typing) and glide work (WP7).
- **Companion:** a **+** tile after Workspace 9 opens Claudesk's project picker (⌘⇧N); the project is still chosen on the Mac (WP8).
- **Dictate:** the key is blue while listening, amber while the last words type, and green while a send waits; red only marks untyped words. A **swipe up while dictating stops and sends** once the last words have typed (a tap still only stops, and a tap while it's green cancels the send). Dictated text arrives punctuated (WP9).

**Day report:** not yet. The operator chose to close WP6 before the day (2026-12-18: "just do it then"), so the day is carried by backlog SURFACE-2026-12-17-M4-DOGFOOD-DAY-VERDICT. Real use so far:
- **2026-12-17, the first release run** (a2357a4): agent keys, a first Dictate (mic dialog once, then 2 segments typed in full, 0 fixups), a refused swipe while dictating (as designed then), stop, Send. Its feedback became WBS WP7–WP9.
- **2026-12-18, the WP9 sitting** (debug app, the operator's own dictation, live over HID): 3 segments typed in full with punctuation (1, 2 and 3 marks), then a swipe up mid-speech: the last segment typed, then ⌘↵ went out. The operator: "works as meant", punctuation "good enough, keep it".

**Usage counts (used / never touched):** pending the day (the release app's Usage Copy; the capture `probes/m4wp6/run-2026-12-18/companion.log` as a cross-check).

**Missed list:** from the first run: Gboard's mic in Keyboard & mouse, a New workspace key, punctuation, the Dictate state colour, and stop-and-send in one swipe. All five were built in WP7–WP9. Arrow-key picking in Claudesk's project picker waits for M5. The rest is pending the day.

**Dictation notes:** on-device recognizer, now with formatting (punctuation). No mishearings reported yet.

**Verdicts:**
- **Release build installed and live:** go.
- **The first release run's findings (WP7–WP9):** go. Built, verified on the phone, and approved by the operator.
- **The working day:** **not yet run.** The operator closed WP6 before it (2026-12-18).

**M4 verdict: go, provisional** (operator, 2026-12-18). Every M4 deliverable is built, verified on the device and installed in the release app (7341f63). The exit criterion that needs a real day of use is carried by backlog SURFACE-2026-12-17-M4-DOGFOOD-DAY-VERDICT and closes on the operator's report, as M2's and M3's verdicts did. The button-set findings for M5 are in SURFACE-2026-12-17-M5-BUTTON-SET-FINDINGS.

## M5 WP9: the real Claudesk (2026-12-24)

Claudesk Dev built from `f15cf1c` (has `show_docs`), the debug app on the Pixel 8a, scratch workspaces. Tools: `probes/m5wp9/`.

**Security exit check: pass** (`check-refusals.sh`)
- Tailnet and trusted Wi-Fi address: no client certificate, a wrong P-256 certificate and TLS 1.2 are each refused with 0 bytes of application data. No wildcard listener.
- Trust turned off: nothing listens on the Wi-Fi address; the phone's connect to it is refused while it can ping the Mac; the tailnet address still refuses unpaired clients.
- Not tried: an unpaired client from a second tailnet device.

**End to end** (`drive-real.sh`): dictation from an audio file, Send and `show_docs` reached the scratch session on Wi-Fi (Tailscale off) and on the tailnet over cellular. Claudesk stayed behind the front app. Pairing by QR over Wi-Fi: ~5 s from scan to paired.

**Finding the Mac**
- The first run failed: the Mac's Wi-Fi address had changed and the phone knew only the old one.
- macOS answers a one-shot multicast DNS question for its own `.local` name, and the reverse question for its address, with Claudesk uninvolved. The phone gets the answer in ~0.1 s and is connected ~0.2 s after it starts, with Tailscale off.
- Not tried: a real move between places (WBS 10.0), and a network that blocks multicast.

## M5 acceptance (WP10, 2026-12-24)

**What was run:** the release build of the WP10 tree on the `<pixel>`, paired with the installed Claudesk v0.12.1 (which has `show_docs`, the Docs scroll fix and the address-only code), and a passive capture of its log (`probes/m5wp10/day.sh`, raw runs gitignored).

**Final build against the real Claudesk Dev** (debug app, Trust on, Tailscale off): `drive-real.sh moved` and `wifi` 0 failed each. One wording change in the Claudesk panel came after them.

**Release build**
- Signed by the pinned key; 11 allow-listed permissions. `adb install -r` over the 2026-12-18 install kept the app's data. The stored password's survival wasn't checked separately.
- Paired by QR over Wi-Fi on the second scan. The first ended for lack of `ACCESS_LOCAL_NETWORK`: the code's Wi-Fi address is skipped without it. Android then granted it with no dialog, and the panel didn't show that (backlog SURFACE-2026-12-24-ALLOW-LOCAL-NETWORK-LOOKS-DEAD-AFTER-THE-GRANT).
- `identity=prod`, link on Wi-Fi, 3 workspaces. The operator: "works well".

**Address-only code:** scanned from Claudesk Dev; same Claudesk recognised, back on Wi-Fi in 0.3 s, no pairing exchange. Not tried on a network that blocks multicast.

**Capture so far** (10:52 to 11:41, paired since 11:28): 1 Wi-Fi up, 0 drops, 0 refusals, 0 failed legs, no tailnet. Too short to judge a day, and it holds no dictation or Send.

**The working day: not yet run.** Also open: a real move between home and office, and an off-Wi-Fi stretch.

**M5 verdict: go, provisional** (operator, 2026-12-24: "consider acceptance passed provisionally. I'll dogfood it"). The security exit check passed in WP9. The day is carried by backlog SURFACE-2026-12-24-M5-DOGFOOD-DAY-VERDICT.

## M6 Remote Control trial (2026-12-24)

Question: can the official Claude app replace our own Session mode? **Verdict: yes, good enough (operator).** Setup: Claude Code 2.1.358 in a scratch workspace (manual permission mode, Team login), Claude for Android 1.261218.19 on the Pixel, Tailscale off.

- `/rc` typed mid-session connected within 12 s and printed `https://claude.ai/code/session_<id>`.
- `claude://code/session_<id>` sent from adb opened that session in the Claude app, including messages from before `/rc`. A later reply appeared without a refresh.
- `claude://code/cse_<id>` (the ID Claude Code saves in the transcript) also works: checked from the app's "New session" screen, so the link did the navigating.
- From the phone, the operator sent a message, got the reply, and had Claude create a file.
- A plain `https://claude.ai/code/session_…` link resolved to Android's app chooser on this phone, so use the `claude://` form.
- Second round the same day: a bypass-mode session, `/rc` while busy, `AskUserQuestion` answered on the phone, and the saved ID's behaviour all passed (`research.md`, M6). A question left alone for 10 minutes stayed open. **The link sent from our own app** (M6 WP2, 2026-12-24): one tap on RC in the debug app brought the Claude app to the front in the right session (operator), using the saved `cse_` ID, with no permission and no `<queries>` entry.

## Phone checks after the December paydown (2026-12-24)

Debug build of `5a88eba` on the Pixel, in the dry run, Tailscale on for the link drivers only. **All passed**; they had not run since the paydown.

- `check-ime-bridge.sh`; `drive-keyboard.sh dry` (11 checks); the RC key's `all` (37), after the review fixes.
- Companion over the link `all` (75); dictation over the link `all` (85).
- Pairing: every mode but `unpair`. Link: every mode but `export` and `strip`. Local-network Allow: `denied`.
- **The panel after Allow** (new: `drive-allow.sh allowed`): a pairing that failed for lack of the grant reads "Allowed. Scan the code again." once it is given. The grant came from adb, so Android's own dialog was not part of the check.
- **Not run:** `unpair`, `strip` and `drive-panel.sh`, which delete the link key (the operator would have to pair again), and the unlock driver (needs the operator's biometric).

## M6 WP3: RC against the real Claudesk (2026-12-24)

Claudesk Dev 0.12.2 (`34f3c69`), Claude Code 2.1.358, debug build of `9f8e4b2` on the Pixel. The phone recorded each open instead of doing it, except in the operator's own try. Two scratch workspaces: `scratch-a` in bypass mode, `scratch-b` in manual mode.

| Case | Remote Control before | Result on the phone |
|---|---|---|
| idle, bypass mode | off | opening, 580 ms |
| busy (`sleep 45` running), after a disconnect | off | opening, 588 ms |
| idle | on | opening, 33 ms |
| busy | on | opening, 84 ms |
| after `/clear` | on | opening, 30 ms |
| manual mode | on | opening, 74 ms |
| `AskUserQuestion` open | on | opening, 29 ms; the question stayed open |
| `AskUserQuestion` open | off | refused with `waiting_for_answer`, 71 ms; the question stayed open |
| first use in a Claude config | off | Claude Code opens its consent dialog; `failed` after 19 s, "Answer it first"; a second tap is refused, 95 ms |

- **The operator's try:** one tap opened the Claude app (`companion rc open sent`, 32 ms); they confirmed the steps: answering the question and sending a prompt from the phone.
- **Going back and forth:** with the Claude app in front the link dropped after about 5 s (Android's background network cut). Bringing Companion back by adb reconnected in 116 ms.
- **Not tried:** turning it on from off in manual mode without the consent dialog; a draft set aside in the terminal (`surface_absent`).
- **Found on the way:** after a dictation, Return goes to the Prompt editor, so answering a question with Companion's keys takes a tap on the workspace's tile first (by design since M5: `deliver_text` moves the focus record to the prompt).
- The network was a third location: Claudesk listened on the tailnet only until the operator trusted the Wi-Fi, then the phone came up on Wi-Fi by itself.
