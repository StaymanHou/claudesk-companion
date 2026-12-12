---
stage: wbs
state: complete
updated: 2026-12-12
---

# WBS — Milestone 2: Keyboard & mouse mode

**Scope:** Milestone 2 only. Milestones 3–7 are tracked in `roadmap.md` and are decomposed just-in-time when M2 closes.

**Output of the whole milestone:** the operator's own app, release-signed and installed over `adb` on the Pixel 8a, replaces the travel keyboard and mouse after login. **Exit (roadmap M2):** a full working session on the Mac using only the phone for keyboard and pointer, including a soak of about an hour with no failed wakes and the operator's trackpad-feel notes.

**Inputs:** `research.md` (M2) and `arch.md` → "Milestone 2 design detail". Code provenance: our own code + Apache-2.0 WearMouse, no GPL (operator, 2026-12-09).

**Design priors consulted:**
- `[PRIOR: one-interface-no-app-switching]` agrees with building the **mode switcher shell in WP1**, even though M2 has only one mode, and with typing and pointing living in **one mode, one tap apart** (WP5), never as separate screens you navigate between.
- `[PRIOR: input-device-first]` agrees with spending the phone's screen on controls: the modifier row above the IME, and the trackpad filling the screen when the IME is down. No mirrored text preview beyond what the bridge needs.
- `never-trade-mac-security-for-convenience` doesn't govern M2's WP boundaries: M2 stores no secret and changes no Mac setting (over-infer guard). macOS's auto-capitalisation stays a Mac setting we don't touch.

**Hygiene (all WPs):** no real hostnames, Bluetooth device names or account names in code, docs, logs or commits; the paired Mac's address lives only in DataStore on the phone and never in a log line (log `<mac>`).

---

### WP1: App scaffold, verify gate and UI shell ✅ SHIPPED 2026-12-09 (commit 24ed201)
**Description:** The product's `:app` module on the M2 toolchain, with the verify-auto gate that every later WP runs and the edge-to-edge UI shell with the mode switcher. No HID yet.
**Milestone:** 2
**Dependencies:** none
**Size:** M
**Tasks:**
- [x] 1.1 Pay down the two wp5 quality MINORs in the guards before `verify-auto.sh` depends on them: the self-test fixture that depends on section order; the dead `maxSdkVersion` parsing in `check-manifest-permissions.sh` (`backlog-quality-findings.md` § wp5-m1-verdict-and-d1).
- [x] 1.2 Gradle project: wrapper, version catalog with exact pins, AGP 9.5.x with built-in Kotlin, the Compose compiler plugin, Compose BOM (≥ 2026.08.00), `compileSdk`/`targetSdk` 37, `minSdk` 31, `applicationId com.claudesk.companion`, `org.jlleitschuh.gradle.ktlint` 15.x, plain JUnit Jupiter with `useJUnitPlatform()`. One trivial JVM test proves the test wiring.
- [x] 1.3 Release signing from `~/.gradle/gradle.properties` (`CLAUDESK_RELEASE_*`, never read or printed by the agent); `assembleRelease` passes `scripts/check-release-signing.sh`. Add `*.p12` to `.gitignore` while here (the wp3 quality MAJOR: the release key is PKCS12, and only `*.jks` / `*.keystore` are ignored today).
- [x] 1.4 `scripts/verify-auto.sh`: `./gradlew ktlintCheck lintDebug testDebugUnitTest assembleDebug`, then `check-manifest-permissions.sh` on the built APK. Lint warnings are errors. Add a `runtimes.md` entry after the first timed run.
- [x] 1.5 Manifest: `allowBackup="false"` + `dataExtractionRules` excluding everything (needed by M3 anyway, costs nothing now). No `INTERNET`, no `androidx.biometric`.
- [x] 1.6 UI shell: one `Activity`, Material 3 **dark only**, `enableEdgeToEdge()`, `Scaffold(contentWindowInsets = WindowInsets.safeDrawing)`, a `ModeSwitcher` with the one mode (Keyboard & mouse), and a placeholder connection strip. Resolves SURFACE-2026-12-09-M2-EDGE-TO-EDGE-INSETS.
- [x] 1.7 Install on the Pixel (debug and release builds); screenshot shows nothing under the status bar, cutout or gesture bar.

**WP1 → WP2 rationale:** the spike needs an installable app on the Pixel and the gate it'll be checked against. The scaffold is low-risk and proves the AGP 9 toolchain (the youngest part of the stack) before any product code depends on it.

### WP2: Probe — the soft-keyboard bridge with Gboard on the Pixel ✅ SHIPPED 2026-12-09 (commit 646a112)
**Type:** probe
**Milestone:** 2
**Dependencies:** WP1
**Size:** S
**Learning objective:** With our own `InputConnection` (via `PlatformTextInputModifierNode` → `establishTextInputSession` → `createInputConnection`), and the flags `TEXT | NO_SUGGESTIONS | VISIBLE_PASSWORD`, no `CAP_SENTENCES`, `NO_PERSONALIZED_LEARNING`, what exactly does Gboard call, per keystroke?
- letters, digits, symbols, space;
- Backspace with text and on an **empty** editor;
- Enter;
- long-press alternates (é);
- emoji;
- glide typing;
- paste from the clipboard bar.

Does it compose or auto-correct anyway?
**Timebox:** half a day
**Result:** design A works (`probes.md` §M2 WP2); the operator kept the visible-password variation (no glide, no auto-correct). The sentinel isn't needed.
**Success criterion:** `probes.md` gains §M2 WP2 with a call log table (keystroke → `InputConnection` calls) and a verdict: **design A works** (each keystroke is a prompt `commitText` or a delete/key event, and an empty-editor Backspace is covered, natively or with the sentinel) **or fall back to B** (the diffed `BasicTextField`), with the reason. The bridge code that WP4 builds on is kept, not thrown away.
**Tasks:**
- [x] 2.1 A logging `HidInputConnection` (no HID): every `InputConnection` call and its arguments go to logcat under tag `Companion`.
- [x] 2.2 Run the keystroke list on the Pixel with Gboard. The agent drives what `adb shell input` can (text, keyevents); the operator types the rest for a few minutes (glide, long-press, emoji, clipboard).
- [x] 2.3 Try the empty-editor sentinel if Backspace is silent on an empty editor.
- [x] 2.4 Record the table and the verdict in `probes.md`. If B wins, update arch's "KeyboardMode" section (a P12 SURFACE-IN to arch, small).

**WP2 → WP3 rationale:** the IME bridge is the riskiest unknown in M2 (research headline 2). The HID link was already proven from our own code in M1 (WP4b), so it carries less risk and goes second. WP3 and the tail of WP2 can overlap if the probe waits on the operator.

### WP3: HidService — registration, pairing, wake on demand ✅ SHIPPED 2026-12-11 (commit 6ef70a4)
**Description:** The foreground `HidService` from arch: the HID thread, the descriptor, registration, Mac-initiated pairing, the remembered Mac, and wake on demand with buffering, timeout and the wake log. A debug "type `hello`" button and a test chord prove it end to end before the real keyboard exists.
**Shipped note (2026-12-11):** the wake design changed at verify-human. Buffering was replaced by **block, don't buffer**: proactive connect, ready 300 ms after CONNECTED, input disabled until ready, a 5 s timeout (operator; prior `visible-block-over-silent-buffer`). The link doesn't idle off, so WP6's soak needs forced drops (backlog SURFACE-2026-12-11-M2-WP6-SOAK-LINK-DOESNT-IDLE). Forget asks first (prior `confirm-destructive-actions`).
**Milestone:** 2
**Dependencies:** WP1
**Size:** M
**Tasks:**
- [x] 3.1 `HidDescriptor` (pure): report 1 keyboard (8-byte boot layout), report 2 mouse (3 buttons, 8-bit X/Y, wheel, AC Pan if cheap). Byte-exact unit tests. Sources: our harness's `HidProbe.kt` (`git show m1-probe-harness:…`) and Apache-2.0 WearMouse with the notice kept in any file we copy from.
- [x] 3.2 `HidService` (foreground, `connectedDevice`): one HID thread owning the proxy, `registerApp`, `connect` and `sendReport`; `state: StateFlow<HidState>`; atomic press+release items; chord items; wait items.
- [x] 3.3 Pairing flow: runtime `BLUETOOTH_CONNECT` / `BLUETOOTH_ADVERTISE` requests, discoverable request, numeric comparison, `pairedMac` saved in DataStore, a "Forget this Mac" action.
- [x] 3.4 Wake on demand: connect on input, buffer, flush on CONNECTED; one retry; 3 s timeout drops the buffer with a visible notice and a Reconnect button. The wake log line (`HID wake requested → connected in N ms` / `HID wake failed …`), with the Mac's address redacted.
- [x] 3.5 Lifecycle: start with the UI; explicit Disconnect; stop and unregister after the UI has been gone for a while (pick a value, e.g. 10 min, as a setting); nothing left registered when it stops.
- [x] 3.6 The connection strip shows `HidState` and the last failed wake.
- [x] 3.7 Device check: pair from scratch, then type `hello` straight away (WP1's first-connect gotcha must not recur); `ioreg` shows a live keyboard + mouse while it sends; idle for 2+ min, then press again: it wakes and the input arrives. **First phone-side chords:** ⌘⇧O and ⌘↵ in `../claudesk-scratch` (carried over from M1 WP1.3).

**WP3 → WP4 rationale:** the keyboard mode is a client of `HidService` and of the WP2 bridge verdict, so both must exist first.

### WP4: Keyboard mode — typing, modifiers, non-ASCII, Launch Claudesk ✅ SHIPPED 2026-12-11 (commit 35d909d; refactor 719dab6)
**Description:** `KeyMapper` and the real typing surface: the WP2 bridge wired to `HidService`, the sticky modifier row (the real ⌘), Option-sequence non-ASCII with `TypeResult`, and the Launch Claudesk macro.
**Milestone:** 2
**Dependencies:** WP2 (bridge verdict), WP3
**Size:** M
**Tasks:**
- [x] 4.1 `KeyMapper` (pure, US ANSI): printable ASCII → usage + Shift; the Option-sequence table (⌥E / ⌥N confirmed; ⌥U, ⌥\`, ⌥I, —, –, “ ”, ‘ ’, … confirmed in Keyboard Viewer before pinning); `TypeResult` with `Untypable(chars)`. Unit tests for every table row and for the untypable path.
- [x] 4.2 `HidInputConnection` → `HidService` (design A, or B if WP2 says so): commit → `sendText`, delete → Backspace, Enter → Return; armed modifiers apply to the next character.
- [x] 4.3 Modifier row: ⌘ ⌥ ⌃ ⇧ sticky (tap = next key, long press = lock), Esc, Tab, arrows, Return, Delete; visible armed and locked states.
- [x] 4.4 Untypable characters show on the phone (a short notice naming them), never dropped silently.
- [x] 4.5 Launch Claudesk key: ⌘Space → wait → "Claudesk" → wait → Return, as queue items.
- [x] 4.6 Device check (agent): type the WP1 ASCII corpus (`probes/wp1/corpus.txt`) and the Option table into a scratch TextEdit file with substitutions off, and diff (`probes/wp1/diff-corpus.sh`); ⌘A / ⌘C / ⌘V in that file; no doubled characters in a terminal; Launch Claudesk brings Claudesk up.

**WP4 → WP5 rationale:** typing is used every minute and pointing less, and the trackpad needs the mode's layout (IME up vs. down) that WP4 settles. Both share only `HidService`, so WP5 can start in parallel once WP3 is done if that's useful.

**As built (2026-12-11):**
- 4.1's table is the Mac's whole U.S. Option layer (128 characters), read with `UCKeyTranslate` (`probes/m2wp4/option-table.swift`, read-only), not taken from Keyboard Viewer, which would take the shared Mac's focus.
- 4.6 ran under the operator's greenlight (`probes/m2wp4/drive-keyboard.sh mac`): the corpus had no HID loss, the Option line was exact 128/128, and ⌘A/⌘C/⌘V gave identical text. The operator checked Launch Claudesk and the terminal (a CC session) by hand.

### WP5: Trackpad — pointing, clicks, scroll ✅ SHIPPED 2026-12-12 (commit 219ba33; revised from a trackpoint)
**Description:** The pointer half of Keyboard & mouse mode. The first build was the planned trackpoint (TransferCurve plateau + optional negative inertia, a nub, a scroll strip). The operator rejected it at verify-human ("not like a joystick… like the trackpad on a laptop"), and it became a **trackpad**: one finger moves the pointer (position control, 1€ filter, a mild speed-based gain), two fingers scroll, a tap does nothing, and dedicated Left/Right click buttons sit below. The mode layout: IME up shows the modifier row; IME down shows the trackpad filling the screen; "Type here" and a Pointer key switch between them.
**Milestone:** 2
**Dependencies:** WP3 (WP4 for the final layout)
**Size:** M
**Tasks:**
- [x] 5.1 Pointer maths (pure): `PointerMotion` (filter → gain → sub-count remainder → ~100 reports/s), `TrackpadGain`, `OneEuroFilter`, `TwoFingerScroll`, `ScrollMapper`. Unit tests: stops when the finger stops, slop, no jump, slow 1× / fast boosted, rates, ±127.
- [x] 5.2 `Trackpad` composable + `PointerController` (every gesture stops in a `finally`; per-gesture logs via `PointerSink`).
- [x] 5.3 Left/Right buttons (tap = click, hold = drag); two-finger scroll → wheel + AC Pan; no tap action on the pad.
- [x] 5.4 The mode layout: the keyboard ↔ pointer switch within the one mode.
- [x] 5.5 Settings: pointer speed (0.25–4×), the Speed panel.
- [x] 5.6 Device checks: `probes/m2wp5/drive-pointer.sh` dry / disabled / speed (phone only), and `mac` (ioreg mouse usage + the pointer moves; greenlight only). Feel is WP6's operator session.

**WP5 → WP6 rationale:** the acceptance run needs every M2 capability in place.

### WP6: Milestone 2 acceptance — soak, pointer feel, a full session ✅ SHIPPED 2026-12-12 (commit 71cd507; refactor 696676c; M2 go, provisional)
**Type:** probe
**Milestone:** 2
**Dependencies:** WP4, WP5
**Size:** S
**Learning objective:** Does the release-signed app replace the travel keyboard and mouse for real work? Does the on-demand link wake every time across about an hour? How does the trackpad feel, and what pointer speed suits it?
**Timebox:** about 1.5 h of operator time, mostly background (the soak runs during ordinary work)
**Success criterion:** `probes.md` §M2 acceptance records:
- the soak: duration, wakes, **failed wakes (target 0)**, counted by the agent from the logcat wake lines;
- the operator's trackpad-feel notes and the chosen pointer-speed default;
- a yes/no on "a full working session after login with no physical keyboard or mouse touched", with anything that forced a fallback.

This closes the roadmap M2 exit criteria and resolves SURFACE-2026-12-07-M2-HID-SOAK-AND-POINTER-BASELINE.
**Tasks:**
- [x] 6.1 `assembleRelease` → signing check → `adb install` the release build on the Pixel.
- [x] 6.2 Soak (re-scoped 2026-12-12): the instrument `probes/m2wp6/soak.sh` counts wakes after forced drops (our link doesn't idle). The operator deferred the hour itself to dogfooding: the capture keeps running, and the measurement is SURFACE-2026-12-12-M2-DOGFOOD-FEEDBACK.
- [x] 6.3 Trackpad feel: "all good" (operator); speed default kept at 1.00×. The drag hold was fixed first (slide-off keeps the hold); trying it in hand is part of the dogfood feedback.
- [x] 6.4 Record the verdicts; any failure becomes a backlog SURFACE or a fix before M2 closes.

---

## Dependency map

```
WP1 ──► WP2 (probe: IME bridge) ──┐
  │                               ├──► WP4 (keyboard mode) ──┐
  └──► WP3 (HidService) ──────────┤                          ├──► WP6 (acceptance)
                                  └──► WP5 (trackpad) ───────┘
```

- **Critical path:** WP1 → WP2 → WP4 → WP6 (the IME bridge is the long pole by risk). WP3 is on it too, since WP4 needs it.
- **Parallel tracks:** WP2 and WP3 both start after WP1. WP5 can start as soon as WP3 is done (its final layout step, 5.4, waits on WP4).
- **No 3rd-party service integration** beyond the platform APIs: the Bluetooth HID role was probed in M1 (WP1, WP4b), and Gboard's behaviour is WP2's probe. No orchestration/async layer exists to order after a synchronous path: the HID thread *is* the synchronous path.

## Backlog folded in

- SURFACE-2026-12-09-M2-EDGE-TO-EDGE-INSETS → WP1.6–1.7
- SURFACE-2026-12-07-M2-HID-SOAK-AND-POINTER-BASELINE → WP6
- wp5 quality MINORs (fixture order, dead `maxSdkVersion` parse) → WP1.1
- wp4 quality MINOR (HID probe thread confinement) → WP3.2 (arch → HidService)
- SURFACE-2026-12-08-M2-BIOMETRIC-INJECTS-USE-FINGERPRINT → not M2 (retargeted to M3; M2 adds no `androidx.biometric`)
