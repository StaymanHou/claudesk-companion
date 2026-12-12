---
stage: research
state: complete
updated: 2026-12-09
---

# Research

**Milestone Focus:** Milestone 2: Keyboard & mouse mode. The operator's own app replaces the travel keyboard and mouse after login (roadmap M2). It covers the app skeleton with a mode switcher, `HidService` (registration, pairing, reliable on-demand wake), typing with a real ⌘ and non-ASCII handling, the trackpoint, the Launch Claudesk macro, and window insets. M1's evidence is in `probes.md`; M1's research is archived at `archive/milestone-1-feasibility-probes/research.md`. This pass checks only what M2 builds on and what has moved since 2026-12-07.

Confidence labels: **HIGH** = official docs or our own M1 evidence; **MED** = one good source, or inference from docs; **LOW** = anecdotal or unverified.

## Headline findings

1. **The stack holds.** Nothing found here invalidates the roadmap or arch. Kotlin + Compose + platform `BluetoothHidDevice`, with no third-party Bluetooth library, is still right. **P5 → arch.**
2. **The riskiest M2 piece is the soft-keyboard bridge, not Bluetooth.** Gboard writes text through `InputConnection.commitText` / `setComposingText` and doesn't send key events for letters. So "forward each keystroke" means taking over the editor's `InputConnection`, not listening for key events. This needs a short spike at the start of the M2 work. *(HIGH: the API; MED: how Gboard behaves, which has to be measured.)*
3. **A permissively licensed HID reference exists:** `ginkage/wearmouse` is **Apache-2.0**. That settles most of the GPL code-reuse question (see "Backlog items folded in").
4. **The build toolchain moved to AGP 9**, which has Kotlin built in. That changes how the Kotlin and ktlint plugins are applied (see "Recommended Stack → Build"). JUnit 5 can run without a third-party Android plugin.

## Recommended Stack

### Build (versions as of 2026-12-09; pin exact patch versions in the version catalog at scaffold time)

- **Android Gradle Plugin 9.5.x** (9.5.0, October 2026, is the newest line found). AGP 9 has **built-in Kotlin**, so the standalone `org.jetbrains.kotlin.android` plugin isn't used with the new DSL. Apply `org.jetbrains.kotlin.plugin.compose` for the Compose compiler. *(HIGH: AGP 9.0 release notes.)*
- **Kotlin:** whatever Kotlin Gradle Plugin version AGP 9.5 bundles, or a pinned newer KGP. 2.5.0 was released on 2026-12-02; the 2.3/2.4 lines are still supported. Don't chase 2.5.0 in week one unless AGP and the ktlint plugin are confirmed with it. *(MED: the release pages disagree a little.)*
- **Compose BOM `2026.08.00`** (Compose 1.12), the newest stable found. It needs **compileSdk 37** and **AGP ≥ 9.1.1**, and both already match the arch (SDK 37 is installed). Check for a newer BOM at scaffold time. *(HIGH: Android Developers blog.)*
- **compileSdk / targetSdk 37, minSdk 31** (unchanged; operator, WP5).
- **ktlint:** `org.jlleitschuh.gradle.ktlint` **15.0.0** (2026-12-07). It has supported "Android projects with new DSL, i.e. built-in Kotlin" since 14.1.0. Its `ktlintCheck` task is the one `verify-auto.sh` names. The alternative is `org.jmailen.kotlinter` 5.7.1, but it renames the tasks, so stay with jlleitschuh. *(HIGH: release notes; MED: no explicit "AGP 9" line.)*
- **JUnit 5 for pure JVM tests: plain JUnit Jupiter + `useJUnitPlatform()`** on the unit-test tasks (`testOptions.unitTests.all { it.useJUnitPlatform() }`). The `mannodermaus` plugin (now `android-junit-framework`, 2.0.2) is only needed for instrumented JUnit 5 tests, and its AGP 9 support isn't stated. Our pure logic (`KeyMapper`, `TransferCurve`, descriptor bytes, chord sequences) runs on the local JVM, so we don't need the plugin. *(MED: AGP passes Gradle's `Test` task through. Confirm with the first test run.)*

### Bluetooth HID (`hid/`)

- **Platform `BluetoothHidDevice`**: `getProfileProxy(HID_DEVICE)` → `registerApp(sdp, null, qos, executor, callback)` → `connect(host)` for an already-paired host → `sendReport(host, id, bytes)` on the interrupt channel. **M1 proved all of this on the Pixel 8a from our own code** (WP4b: `registerApp=true`, `appStatus=registered`). *(HIGH.)*
- **The descriptor:** keyboard (report 1) + mouse (report 2), `SUBCLASS1_COMBO`, the same as the archived harness (`HidProbe.kt` at tag `m1-probe-harness`), which is our own code. Make mouse X/Y **8-bit relative** (±127 per report; at 100 reports/s that's up to ~12,700 px/s, far more than needed) and keep a **sub-pixel remainder** in `TransferCurve`'s caller, so slow drags still move. Add a wheel byte (and AC Pan for horizontal scroll if it's cheap). *(HIGH: HID spec; MED: whether pan is worth it.)*
- **Wake on demand:** M1 showed the link idles to not-connected and wakes in ~1 s when input is sent. `HidService` should: on the first input while `state != Connected`, call `connect(pairedMac)`, **buffer the input in the report queue**, and flush it on `onConnectionStateChanged(CONNECTED)`. Drop the buffer with a visible error after a timeout (for example 3 s), so stale keys never arrive late. Count "input sent but connect didn't complete" as a **failed wake**: the soak metric. *(MED: design inference from M1 evidence; nothing published covers HID-device reconnect.)*
- **The WP1 first-connect gotcha** (input didn't arrive until the off-the-shelf app's own screens had been worked) most likely means the app had registered but not called `connect()`, or was sending to a host it didn't treat as connected. In our design, `HidService` owns the connected-host state and never sends without it, so this can be tested directly: pair, then type straight away. *(LOW: the cause was never isolated.)*
- **Auto-repeat / doubled keys** (WP1 saw `11111111111`, `ttest` in a terminal): a key held down too long because the release report was late. So every press is followed by its release in the same queue item, and the queue never stops between a press and its release. *(MED: inferred from the HID model.)*
- **Foreground service, `connectedDevice` type** (API 34+): declare `FOREGROUND_SERVICE_CONNECTED_DEVICE` and start with the same type as in the manifest. A mismatch crashes. The type also needs a Bluetooth runtime permission (`BLUETOOTH_CONNECT`), which we hold. *(HIGH: docs; both permissions are on the allowlist.)*
- **Discoverability for first pairing:** making the phone discoverable (`ACTION_REQUEST_DISCOVERABLE`) needs the runtime permission **`BLUETOOTH_ADVERTISE`** on API 31+. It's already on the allowlist. Pairing is Mac-initiated, as in WP1 (Mac: Settings → Bluetooth; phone: discoverable → the Mac connects → numeric comparison). Companion Device Manager isn't needed: it's for the phone *finding* a device, and here the Mac finds the phone. *(HIGH: permissions docs; MED: CDM not fitting.)*
- **No `BLUETOOTH_SCAN`** is needed, because the phone never scans. It stays off the allowlist.

### Typing (`ui/keyboard/` + `KeyMapper`)

- **Take over the editor's `InputConnection`.** An IME only falls back to raw key events when the editor reports `TYPE_NULL`. Otherwise it uses `commitText`, `setComposingText`/`finishComposingText`, `deleteSurroundingText` and (sometimes) `sendKeyEvent` for Enter and Delete. *(HIGH: `InputConnection` docs.)* Two ways to get it:
  - **(A, recommended) A custom input node:** Compose's `PlatformTextInputModifierNode` → `establishTextInputSession { startInputMethod(request) }`, where the request's `createInputConnection(EditorInfo)` returns our own `InputConnection`. Translate each call into HID: committed text → `sendText`; delete → Backspace; Enter key or IME action → Return. Keep **no local text buffer**: the Mac's text field is the document. Set `inputType = TEXT | NO_SUGGESTIONS | VISIBLE_PASSWORD` and `IME_FLAG_NO_PERSONALIZED_LEARNING`. In practice that stops Gboard from composing and auto-correcting, so each character is committed straight away. *(MED: the API exists in Compose UI 1.7+; LOW–MED: how Gboard behaves under these flags. **Spike first.**)*
  - (B, fallback) A `BasicTextField` whose changes are diffed (old text → new text → backspaces + new characters). It's simpler, but auto-correct rewrites and composing regions turn into bursts of backspaces, and the field has to be cleared regularly. Use it only if (A) can't get key-like behaviour from Gboard.
  - **The empty-editor backspace trap:** with no local text, some IMEs send `deleteSurroundingText(1,0)` on an empty editor, some send `KEYCODE_DEL`, and some send **nothing at all**. The spike checks Backspace on an empty editor with Gboard on the Pixel. If Gboard sends nothing, keep a one-character sentinel in the reported text. *(LOW: forum folklore; must be measured.)*
- **Auto-capitalisation** comes from both Android's IME (WP1: `hello` → `Hello`) and macOS's "Capitalize words automatically". Leaving out `CAP_SENTENCES` from `inputType` handles the phone side. The Mac side is a Mac setting: we never change it. Note it for the operator.
- **The modifier row:** ⌘ ⌥ ⌃ ⇧ as sticky toggles, which apply to the next key or committed character and then release, plus Esc, Tab, arrows, Return, Delete. A ⌘ press followed by a committed `s` becomes the chord ⌘S. This row is how M2 delivers the "real ⌘" that M1 lacked. *(Design; the HID side is HIGH.)*
- **Non-ASCII via macOS Option sequences (US layout):** these dead keys are verified: **⌥E** (acute: é), **⌥N** (tilde: ñ, ã). These are **from knowledge, to be confirmed in Keyboard Viewer**, with the confirmation recorded as a unit-test table: ⌥U (diaeresis), ⌥\` (grave), ⌥I (circumflex), ⌥⇧- (em dash —), ⌥- (en dash –), ⌥[ / ⌥⇧[ (“ ”), ⌥] / ⌥⇧] (‘ ’), ⌥; (…). Emoji and anything else with no sequence come back as `TypeResult.Untypable(chars)` and show on the phone. Nothing is dropped silently. *(HIGH for ⌥E / ⌥N; MED for the rest; the M2 verify step types the table into TextEdit and reads it back.)*

### Trackpoint (`pointer/`)

- **Displacement, not pressure.** Phone touchscreens don't report real force (Pixel `MotionEvent.pressure` is contact area, not force), so the nub's **drag offset from centre** stands in for TrackPoint force, as the arch already says. *(MED.)*
- **The transfer curve follows IBM's research:** a dead zone → an accelerating ramp → a **velocity plateau** reached smoothly (Rutledge & Selker, "Force-to-Motion Functions for Pointing"; US 5,764,219's parabolic-sigmoid with a plateau). Optionally add **negative inertia** (Barrett, Selker, Rutledge & Olyha, CHI '95): it amplifies *changes* in offset, so starts and stops feel crisp. Smoothing filters made the cursor feel sluggish in their tests. Build the plateau curve first and put negative inertia behind a setting that's **off by default**, for the pointer-feel session to judge. *(HIGH: the research exists; MED: how well it carries over to a touch nub.)*
- **Report pacing:** a frame-paced loop (`withFrameNanos`) at the display rate, coalesced to **about 100 reports/s**, with sub-pixel accumulation. Nothing published measures Android-to-Mac `sendReport` latency, so the pointer-feel session is the instrument. *(LOW: no benchmark found.)*
- Note: an Apple developer-forum thread (macOS 26.7) reports BLE HID mouse lag and dropped reports when Control Center → Sound opens. That's **BLE**; our link is **Classic** HID, so it probably doesn't apply. If the soak shows stalls, look there first. *(LOW.)*

### UI shell

- **Edge-to-edge can't be turned off** when targeting API 36+ (Android 16 removed `windowOptOutEdgeToEdgeEnforcement`). Call `enableEdgeToEdge()`, give `Scaffold` `contentWindowInsets = WindowInsets.safeDrawing` (it covers display cutouts, which `systemBars` doesn't), and use `Modifier.safeDrawingPadding()` outside a `Scaffold`. Don't stack `imePadding()` on a parent that already handles the IME. *(HIGH: Android 16 behaviour changes + Google's Compose edge-to-edge guidance.)*
- **The mode switcher:** one `Activity` with a top-level Compose state for the mode. M2 has one mode, but the switcher exists, per prior `one-interface-no-app-switching` and the roadmap's M2 deliverable. Navigation libraries aren't needed for one level of modes.
- **Settings:** Jetpack DataStore (Preferences) for the paired Mac address, trackpoint parameters and the last mode used. *(HIGH.)*

## Backlog items folded in

- **SURFACE-2026-12-08-M2-HID-CODE-REUSE-LICENSE:** Bluetooth Remote is GPL-3.0, but **`ginkage/wearmouse` is Apache-2.0**: the original sample for the HID Device API, including keyboard + mouse descriptors under `/bluetooth`. Our own harness (`HidProbe.kt`, tag `m1-probe-harness`) already has a working keyboard + mouse descriptor and registration that we wrote. **Recommendation for arch: option (a).** Write our own code from our harness. Consult wearmouse for anything we lack (Apache-2.0 allows copying with the licence notice and attribution kept). Read Bluetooth Remote for reference only. **No GPL adoption.** This is still the operator's call at arch (the backlog item says so). *(HIGH: wearmouse LICENSE file read directly; its Google copyright isn't confirmed, but the README calls it "not an officially supported Google product".)*
- **SURFACE-2026-12-09-M2-EDGE-TO-EDGE-INSETS:** answered above (UI shell). It goes into the scaffold WP as a requirement, checked on the Pixel.
- **SURFACE-2026-12-08-M2-BIOMETRIC-INJECTS-USE-FINGERPRINT:** M2 doesn't need `androidx.biometric` (the unlock key is M3). **Don't add the dependency in M2**, and the issue doesn't arise. When M3 adds it, the manifest carries `<uses-permission android:name="android.permission.USE_FINGERPRINT" tools:node="remove"/>` with a comment, and the guard stays strict. Keep the backlog item, re-targeted to M3. *(HIGH: WP4 evidence.)*
- **SURFACE-2026-12-07-M2-HID-SOAK-AND-POINTER-BASELINE:** gets its own verify step in the M2 WBS:
  - (1) **soak:** about 60 min connected-idle with occasional typing, counting **failed wakes** (a `HidService` log line per wake: requested → connected in N ms, or timed out). The agent can count from logcat.
  - (2) **pointer feel:** the operator's notes on the plateau curve, with and without negative inertia.

  Both are the M2 exit criteria.
- **The code-quality finding on HID probe thread confinement** (wp4, MINOR): `HidService` keeps all proxy calls and `sendReport` on **one dedicated thread** (the report queue's), and `StateFlow` is the only thing other threads read. It's an arch input.
- **The wp5 MINORs** (a self-test fixture that depends on section order; dead `maxSdkVersion` parsing in the permission guard): the "one small task before M2's `verify-auto.sh`" from their pickup shape. Worth a WP0 / first-phase task in the M2 WBS.

## Trade-offs

- **Custom `InputConnection` (A) vs. a diffed text field (B):** A gives key-like, immediate delivery with no local buffer, but relies on IME flags that Gboard may treat differently. B works with any IME but turns auto-correct into backspace storms and needs buffer housekeeping. Spike A first.
- **Buffering input across a wake vs. dropping it:** buffering makes the first keystroke after idle "just work" (about 1 s late). It risks stale input if the wake fails, hence the timeout and the visible error. Dropping is safer but makes the first key after idle a dead press, which is exactly the "failed wake" feel M2 exists to remove.
- **Negative inertia on vs. off:** crisper starts and stops vs. overshoot for a new user. The operator's feel session decides.
- **AGP 9.5 + Kotlin 2.5 (newest) vs. the bundled KGP:** newest gives fewer future migrations, but ktlint/Compose compatibility with Kotlin 2.5 isn't confirmed yet. Take the bundled KGP unless something forces newer.
- **Plain JUnit Jupiter vs. the `android-junit-framework` plugin:** plain needs no third-party plugin and covers every M2 test (all pure JVM). The plugin would only matter for instrumented JUnit 5 tests, which M2 doesn't plan.

## Risks

- **Gboard ignores the no-suggestion flags** and composes anyway, so letters arrive a word at a time or get auto-corrected after the fact. Mitigation: the A/B spike in the first M2 phase. Fallback B handles composing correctly, if less smoothly. *(MED likelihood.)*
- **Backspace on an empty editor sends nothing.** Mitigation: the sentinel-character trick. Measured in the spike.
- **Failed wakes:** `connect()` times out and the Mac doesn't bring the link up. Mitigation: retry once, then a visible "not connected" state with a manual Reconnect button. The soak measures how often it happens.
- **The Mac's own text substitutions** (auto-capitalisation, smart quotes, smart dashes) change what HID delivers into some apps. That's a Mac setting, so we don't touch it (prior `never-trade-mac-security-for-convenience` doesn't govern this, but changing Mac settings needs the operator's OK anyway). Just document it.
- **The AGP 9 ecosystem is young:** a plugin we pick may lag the new DSL. Mitigation: the build uses only first-party plugins + jlleitschuh ktlint (which states built-in-Kotlin support).
- **The macOS Keyboard Setup Assistant** opens on first pairing (WP1). It's harmless (choose ANSI), but the setup steps should mention it.

## References

- AGP release notes (9.5.0, Oct 2026; 9.0 built-in Kotlin, KGP runtime dependency): https://developer.android.com/studio/releases/gradle-plugin , https://developer.android.com/build/releases/agp-9-0-0-release-notes , https://developer.android.com/r/tools/built-in-kotlin
- Jetpack Compose August '26 release (BOM 2026.08.00, Compose 1.12, compileSdk 37, AGP ≥ 9.1.1): https://android-developers.googleblog.com/2026/08/jetpack-compose-august-2026-release.html
- Kotlin releases (2.3.0, 2.3.20, 2.5.0): https://kotlinlang.org/docs/releases.html , https://kotlinlang.org/docs/whatsnew25.html , https://blog.jetbrains.com/kotlin/2026/03/kotlin-2-3-20-released/ , https://endoflife.date/kotlin
- ktlint-gradle releases (15.0.0, 2026-12-07; 14.1.0 built-in Kotlin support): https://github.com/JLLeitschuh/ktlint-gradle/releases
- kotlinter on the Gradle plugin portal (5.7.1): https://plugins.gradle.org/plugin/org.jmailen.kotlinter
- android-junit5 / android-junit-framework releases (2.0.2): https://github.com/mannodermaus/android-junit5/releases
- `BluetoothHidDevice` reference: https://developer.android.com/reference/android/bluetooth/BluetoothHidDevice
- Bluetooth permissions (`BLUETOOTH_ADVERTISE` for discoverability, runtime permissions on API 31+): https://developer.android.com/develop/connectivity/bluetooth/bt-permissions
- BLE background / foreground-service guidance (`connectedDevice`): https://developer.android.com/develop/connectivity/bluetooth/ble/background
- WearMouse (Apache-2.0 HID Device API sample): https://github.com/ginkage/wearmouse , https://raw.githubusercontent.com/ginkage/wearmouse/master/LICENSE , https://github.com/horstle/wearmouse
- `InputConnection` / `BaseInputConnection` reference (commitText, composing text, `TYPE_NULL` → key events): https://developer.android.com/reference/android/view/inputmethod/InputConnection , https://developer.android.com/reference/android/view/inputmethod/BaseInputConnection
- Compose `KeyboardOptions` (`autoCorrectEnabled`): https://developer.android.com/reference/kotlin/androidx/compose/foundation/text/KeyboardOptions , https://developer.android.com/jetpack/compose/text/user-input
- Android 16 behaviour changes (edge-to-edge opt-out removed): https://developer.android.com/about/versions/16/behavior-changes-16
- Insets handling tips for Android 15 edge-to-edge: https://medium.com/androiddevelopers/insets-handling-tips-for-android-15s-edge-to-edge-enforcement-872774e8839b
- Compose edge-to-edge skill guidance: https://developer.android.com/agents/skills/system/edge-to-edge/skill
- macOS: enter accented characters / dead keys: https://support.apple.com/guide/mac-help/mh27474 , https://en.wikipedia.org/wiki/Dead_key
- TrackPoint transfer functions: Barrett, Selker, Rutledge, Olyha, CHI '95 (negative inertia): https://chi1995.chistatic.hosting.acm.org/proceedings/shortppr/rcb_bdy.htm ; US 5,764,219: https://patents.google.com/patent/US5764219 ; US 7,274,355: https://patents.google.com/patent/US7274355 ; overview: https://en.wikipedia.org/wiki/Pointing_stick
- macOS 26.7 BLE HID mouse lag thread (BLE only; context for soak triage): https://developer.apple.com/forums/thread/848173
- M1 evidence: `workflow-system/product/probes.md` §WP1 (Pairing, Text fidelity, Hotkeys, Reconnect), §WP4 (HID from our own code), §WP4b (Pixel 8a catch-up, edge-to-edge).
