---
stage: probes
state: in-progress
updated: 2026-12-08
---

# Milestone 1 probes: evidence and verdicts

One section per WBS work package (`wbs.md`). Every roadmap-M1 premise ends with a **go / no-go / workaround** verdict and the evidence behind it. Device and host names are placeholders (`<mac-mini>`, `<pixel>`, `<oneplus>`); `probes/check-probes.sh` enforces this against the machine's real names at runtime.

## Environment

- **Mac:** `<mac-mini>`, Apple silicon (M4), macOS 27.2.1 (build 26B131).
- **Phone:** `<pixel>` (Pixel 8a). Android version / patch level: _recorded in WP4.5_.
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
- The end-to-end phone check moves to **WP4.4**, where our own code sends ⌘⇧O and ⌘↵. It's checked once, with the code that ships.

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
- **WP1.3 Claudesk hotkeys:** go by equivalence (HID chords = travel keyboard). Phone-side ⌘⇧O/⌘↵ re-test moved to WP4.4. The product keyboard needs a real ⌘ key.
- **WP1.4 Text fidelity:** workaround. Printable ASCII is faithful; non-ASCII isn't offered or is dropped silently, so M2's `KeyMapper` must translate (Option sequences) or report via `TypeResult`.
- **WP1.5 Reconnect after Mac reboot:** go. No re-pair; on-demand link, ~1 s wake.
- **WP1.6 Soak:** deferred to M2 (measures our own `HidService`).
- **WP1.7 Pointer baseline:** deferred to M2 (feel notes against our trackpoint).

**WP1 verdict:** go. The Pixel 8a works as a Bluetooth HID keyboard + mouse for this Mac, including at the FileVault screen after a cold boot. Bluetooth HID is the leading D1 path; WP2 (SSH) is skipped and Remote Login stays off. Carry into M2: a real ⌘ modifier, non-ASCII handling, on-demand reconnect.

## WP3: Environment and probe harness

### Harness

- **Where:** `probes/harness/` is a standalone Gradle project, throwaway, never shipped, and archived or deleted at WP5.4.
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

