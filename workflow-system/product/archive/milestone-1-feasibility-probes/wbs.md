---
stage: wbs
state: complete
updated: 2026-12-09
---

# WBS — Milestone 1: Feasibility probes

**Scope:** Milestone 1 only. Milestones 2–7 are tracked in `roadmap.md` and are decomposed just-in-time when M1 closes.

**Output of the whole milestone:** `workflow-system/product/probes.md` holds a verdict (**go / no-go / workaround**) for every premise in roadmap M1, each with its evidence. The milestone ends when the operator has chosen the FileVault unlock path (arch **D1**).

**Design priors consulted:**
- `[PRIOR: never-trade-mac-security-for-convenience]`: agrees with making the SSH probe (WP2) conditional on the Bluetooth test failing, so Remote Login is turned on only if needed, only for the probe, and back off afterwards; and with leaving D1 to the operator.
- `input-device-first` and `one-interface-no-app-switching` don't govern probe scoping (over-infer guard), so they're not applied.

**Probe-note hygiene (all WPs):** no real hostnames, Tailscale names, Bluetooth device names or account names in `probes.md` or `probes/`. Use `<mac-mini>`, `<pixel>`, `<oneplus>`.

---

### WP1: Probe — The Pixel as a Bluetooth keyboard and mouse (off-the-shelf app), FileVault screen first ✅ SHIPPED 2026-12-07 (commit 1d84a88)
**Type:** probe
**Milestone:** 1
**Dependencies:** none
**Size:** S
**Learning objective:** Can the Pixel 8a act as a Classic-Bluetooth HID keyboard + mouse for this Mac mini (macOS 27.2.1)? **First and foremost: does it type at the FileVault unlock screen after a cold boot**, where the operator's regular Bluetooth travel keyboard already works? Then, once logged in: does it type Claudesk's hotkeys and prompt text faithfully, and does it stay connected?
**Timebox:** half a day (plus a 1-hour soak running in the background)
**Success criterion:** `probes.md` §WP1 records:
- whether the HID-device role works on the Pixel 8a;
- pairing steps;
- **the FileVault-screen verdict for the phone, beside the travel keyboard's result on the same boot** (the positive control);
- a pass/fail table for each hotkey and character class;
- reconnect behaviour after a Mac reboot;
- disconnects per hour.

**Tasks:**
- [x] 1.1 Install an off-the-shelf Bluetooth HID keyboard/mouse app on the Pixel (one that says it needs no server on the computer, e.g. `com.bench.hid`; used: `io.github.jqssun.btremote`). Pair it with the Mac and record the steps and any pairing code prompt. If the Pixel lacks the HID-device role, record that and repeat on the OnePlus when available.
- [x] 1.2 **FileVault screen, with a positive control** (moved here from WP2 on 2026-12-07: the operator reports their regular Bluetooth travel keyboard already types the FileVault password on this Mac, which contradicts the forum reports research leaned on). **Operator-run**, because the agent's own host reboots: the agent writes the step list beforehand and records the result afterwards. With both the travel keyboard and the phone paired and in range, cold-boot the Mac. At the FileVault screen:
  - (i) **control:** type a few characters on the travel keyboard and confirm the dots appear, then clear them;
  - (ii) **subject:** type a few characters from the phone app and record whether dots appear, and how long after power-on the phone was usable;
  - (iii) unlock normally (with either device).

  Record the travel keyboard's make/model (no device names). Also try the lock screen after sleep with the phone. Verdicts:
  - **control passes, phone passes** → Bluetooth HID is D1's leading path and WP2 is skipped;
  - **control passes, phone fails** → the gap is phone-specific; run WP2, and note whether the phone shows as connected at all;
  - **control fails** → this macOS build changed; record it, then run WP2.
- [x] 1.3 Hotkeys in Claudesk (installed build): ⌘⇧1–⌘⇧9 (switch workspace), ⌘⇧O (Prompt panel: does it **focus the editor** so typing lands in it, or only switch tabs?), ⌘↵ (send), arrows and Enter in the workspace picker and in a CC `AskUserQuestion` menu, Esc. Use a scratch workspace (`../claudesk-scratch/`), never a real project's session. **Re-scoped 2026-12-07:** recorded by HID equivalence (the app had no ⌘ key); the phone-side ⌘⇧O/⌘↵ check moved to 4.4.
- [x] 1.4 Text fidelity: type a fixed corpus into (a) TextEdit and (b) Claudesk's Prompt panel: letters, digits, `` ` ~ ! @ # $ % ^ & * ( ) - _ = + [ ] { } \ | ; : ' " , . < > / ? ``, a multi-line block, and a non-ASCII sample (é, —, “”, emoji). Diff the result against the corpus and note any editor auto-pairing in the Prompt panel. **Re-scoped 2026-12-07:** (b) skipped by the operator; auto-pairing ruled out from Claudesk's source. The agent reads the TextEdit and Prompt results itself (file / Claudesk draft); the operator does the typing.
- [x] 1.5 Reconnect: reboot the Mac, log in **by hand**, and record whether the phone reconnects as a keyboard without re-pairing, and how long it takes. **Re-scoped 2026-12-07:** answered by the 1.2 cold boot (no re-pair; on-demand ~1 s wake).
- [x] 1.6 Soak: an hour of connected idle plus occasional typing. The agent counts disconnects from `log stream --predicate 'subsystem == "com.apple.bluetooth"'` (or `system_profiler SPBluetoothDataType` samples). **Re-scoped 2026-12-07: deferred to M2** (the link is on demand, so idle disconnects measure nothing; soak our own `HidService`). Backlog SURFACE-2026-12-07-M2-HID-SOAK-AND-POINTER-BASELINE.
- [x] 1.7 Pointer baseline: a few minutes using the off-the-shelf app's touchpad and noting what feels wrong. This is input for M2's trackpoint curve, not a pass/fail item. **Re-scoped 2026-12-07: deferred to M2** (same backlog item).

**WP1 → WP2 rationale:** WP2 exists only for the case WP1.2 can't cover. If the phone types at the FileVault screen, the SSH path is unnecessary and Remote Login never needs to be turned on (prior `never-trade-mac-security-for-convenience`).

---

### WP2: Probe — Pre-boot SSH unlock (CONDITIONAL) ⏭ SKIPPED 2026-12-07 (WP1.2 passed: the phone types at the FileVault screen; Remote Login stays OFF)
**Type:** probe
**Milestone:** 1
**Dependencies:** WP1.2. **Run only if** the phone failed at the FileVault screen (whether or not the travel keyboard passed). Skipped otherwise; record "skipped: WP1.2 passed" in `probes.md`.
**Size:** S (operator-driven reboots)
**Learning objective:** Can the phone unlock FileVault after a cold boot of this M4 Mac mini through **macOS 26+ pre-boot SSH unlock**, over a known Wi-Fi network and over the Pixel's hotspot?
**Timebox:** half a day
**Success criterion:** `probes.md` §WP2 has a verdict for Wi-Fi and for the hotspot. It records the exact steps that worked (client app, what the pre-boot prompt looked like, the disconnect/reconnect Apple describes) and the time from power-on to desktop.

**Tasks:**
- [ ] 2.1 **With the operator's explicit OK**, turn on Remote Login (System Settings → General → Sharing). Note the pre-probe state (**off**, checked 2026-12-07). From an off-the-shelf Android SSH client on the Pixel, cold-boot and connect over the usual Wi-Fi, then over the Pixel's hotspot (the Mac must have joined the hotspot once beforehand). Record whether pre-boot SSH accepts the password and unlocks, and what the client sees.
- [ ] 2.2 **Restore Remote Login to OFF** after the probe, unless the operator decides otherwise, and record the final state in `probes.md`. ⚠️ This is the step not to forget.
- [ ] 2.3 If SSH also fails: write a short proposal for the USB-HID dongle path (ESP32-S3 board, firmware precedent, cost, lead time) instead of buying anything. Hardware purchase is the operator's call and becomes a new WP via SURFACE-IN.

**WP2 → WP3 rationale:** the unlock verdict (WP1.2, plus WP2 if needed) is the one finding that can reshape Milestone 3 and possibly the hardware story, so it comes before investing in the toolchain. WP3's environment work depends on nothing in WP1–2, so it can run in parallel if the operator is busy with reboots.

---

### WP3: Environment — Android toolchain and probe harness ✅ SHIPPED 2026-12-08 (commit 3e96d8c)
**Type:** build (environment)
**Milestone:** 1
**Dependencies:** none (can run in parallel with WP1–2)
**Size:** S
**Description:** Prove the host-based Android toolchain end to end, as arch "Dev Environment" describes, and stand up the throwaway **probe harness** app that WP4 needs. The harness is not the product app: it lives in `probes/harness/`, is never shipped, and is deleted or archived at M1 close.
**Tasks:**
- [x] 3.1 Install the JDK (17+), the Android command-line tools and SDK packages (`platform-tools`, a current `platforms;android-<N>`, `build-tools`). Set `ANDROID_HOME`. Record exact versions in `probes.md` §Environment. `adb` is already present.
- [x] 3.2 Pixel: enable developer options plus USB and wireless debugging. `adb devices` lists it, over both USB and Wi-Fi.
- [x] 3.3 Generate the minimal harness (Kotlin + Compose, minSdk 31) with the Gradle wrapper. `./gradlew assembleDebug installDebug` runs, the harness opens on the Pixel, and `adb logcat -s Companion:*` shows its start line.
- [x] 3.4 Create the operator's **release signing key** (stored outside the repo; path and passwords in `~/.gradle/gradle.properties`) and confirm a release-signed harness build installs. **The operator keeps the key.** Losing or rotating it forces an uninstall later.
- [x] 3.5 Add a `runtimes.md` entry for the first full Gradle build, which is the long one.

**As shipped (2026-12-08):** this ran on the operator's test phone `<oneplus>` (a OnePlus 3 on Android 9), not the Pixel. The harness is therefore minSdk 28, and the product stays at 31. Wi-Fi adb used the legacy `adb tcpip` route, since Android 9 has no Wireless debugging. 3.2's Pixel adb setup moves to WP4 (backlog SURFACE-2026-12-08-WP4-PIXEL-ADB-SETUP). JDK: Homebrew `openjdk@21`, because the Temurin cask needs sudo. Release key: PKCS12 `.p12` under `~/Keys/`, backed up; the fingerprint is pinned in `probes/harness/release-cert.sha256` (moved to `scripts/release-cert.sha256` at WP5.4). Evidence: `probes.md` §Environment + §WP3.

**WP3 → WP4 rationale:** WP4's platform-capability checks (StrongBox, biometric class, on-device speech) can only be answered by code calling the APIs, so they need the harness.

---

### WP4: Probe — Phone platform capabilities (Pixel 8a) ✅ SHIPPED 2026-12-08 (commit 3fd9e12)

**Re-scoped 2026-12-08 (operator):** WP4 runs on the `<oneplus>` only. The Pixel 8a is the operator's main phone and isn't to be a development or testing phone. The Pixel-only questions (4.1 StrongBox key, 4.2 fingerprint + face, on-device speech, 4.5 developer verification) move to Milestone 3, which is now last on the roadmap. The harness's keystore/crypt probes are kept for that. What WP4 still answers, on the `<oneplus>`: the permission guard (sdk-23 + capped legacy Bluetooth), that the OnePlus can't hold the unlock key (no StrongBox; fingerprint sensor not working), dictation accuracy with the default recognizer (online, plus a short airplane-mode check), and HID `registerApp` + typing + the ⌘⇧O / ⌘↵ chords from our own code. The original text follows.

**Type:** probe
**Milestone:** 1
**Dependencies:** WP3
**Size:** S
**Learning objective:** On the Pixel 8a's Android version, can we:
- (i) get a **StrongBox**-backed AES key bound to a **per-use strong biometric**, invalidated by new enrollment;
- (ii) authenticate with **both** fingerprint and face as `BIOMETRIC_STRONG`;
- (iii) use **on-device** `SpeechRecognizer` (available? works offline? accurate on the operator's technical dictation?);
- (iv) register as a `BluetoothHidDevice` from our own code (the HID-device profile proxy connects, `registerApp` succeeds)?

**Timebox:** half a day
**Success criterion:** `probes.md` §WP4 holds a capability table (supported / not / degraded, with the API result values logged by the harness) plus a dictation accuracy sample (10 prompts in the operator's normal vocabulary, recognized text vs. intended, on-device vs. default, online vs. airplane mode).

**Tasks:**
- [x] 4.1 _(re-scoped: `<oneplus>` measured: no StrongBox, keygen refused; Pixel → M3)_ Harness screen "Keystore": generate an AES-GCM key with `setIsStrongBoxBacked(true)`, `setUserAuthenticationRequired(true)`, `setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG)`, `setInvalidatedByBiometricEnrollment(true)`. Log whether StrongBox was granted (`KeyInfo.securityLevel`). Encrypt and decrypt a dummy secret through `BiometricPrompt` + `CryptoObject` (never the real password in M1).
- [x] 4.2 _(re-scoped: `<oneplus>` fingerprint sensor dead; Pixel fingerprint/face → M3)_ `BiometricManager.canAuthenticate(BIOMETRIC_STRONG)`. The operator completes a prompt with the fingerprint, then with the face, and the harness logs which modality succeeded. Then enroll a new fingerprint, confirm the key reports `KeyPermanentlyInvalidatedException`, and remove the test fingerprint afterwards.
- [x] 4.3 _(done on the `<oneplus>`: online 14.2/12.0 % WER, offline none, streaming go; on-device → M3/M4)_ Speech: log `isOnDeviceRecognitionAvailable` and `checkRecognitionSupport(en-US)`. Run the 10-prompt sample through on-device and default recognizers, online and in airplane mode. The operator speaks; the agent scores the text.
- [x] 4.4 _(`<oneplus>`: no HID Device service; our-code typing + chords dropped by the operator, since WP1's open-source app is the proof)_ HID from our own code: profile proxy for `BluetoothProfile.HID_DEVICE`, `registerApp` with a minimal keyboard descriptor, and type one character to the paired Mac. This confirms that what WP1's off-the-shelf app did is reachable from our code with the permissions arch allows. **Also send ⌘⇧O (does the Prompt editor take focus?) and ⌘↵ to a scratch-workspace draft.** WP1.3 deferred its phone-side chord test here on 2026-12-07 because the off-the-shelf app had no ⌘ key.
- [x] 4.5 _(re-scoped: folded into M2's first Pixel 8a adb session)_ Record the Pixel's Android version and security-patch level, and whether installing the release-signed harness triggered any developer-verification prompt.

**WP4 → WP5 rationale:** D1 needs both the unlock evidence (WP2) and the phone-side security capabilities (WP4: whether the stored-password conditions are achievable at all).

---

### WP4b: Catch-up — Pixel 8a capability probes (operator, 2026-12-08) ✅ SHIPPED 2026-12-09 (commit 5a2c599)
**Type:** probe · **Milestone:** 1 · **Dependencies:** WP4 · **Size:** XS (one session)
**Why:** WP4 ran on the `<oneplus>` while the Pixel wasn't a dev phone; the operator then made the 8a the dev phone and restored M3 to its slot, so the WP4 Pixel probes whose slot passed are caught up in a dedicated session before WP5 (operator: "dedicate next session to catch up").
**Tasks:**
- [x] 4b.1 Pixel 8a on adb (Developer options, USB debugging; Wireless debugging optional) — backlog SURFACE-2026-12-08-WP4-PIXEL-ADB-SETUP.
- [x] 4b.2 Agent-only: `keystore` (StrongBox granted? security level), `speech-caps` (on-device / offline), `hid-register` (our code gets the HID role), release-signed harness install (developer-verification prompt; old 4.5), Android version + patch level.
- [x] 4b.3 Operator touches: `crypt` with fingerprint, then with face; enroll a test fingerprint → `crypt` expects `KeyPermanentlyInvalidatedException` → remove it → `keystore regen=true` → `crypt` ok (old 4.1/4.2). Batch all touches in one sitting.
- [x] 4b.4 Record in `probes.md` §WP4 (Pixel 8a column) — the D1 evidence for WP5.

### WP5: Milestone-1 verdict and the unlock decision (D1) ✅ SHIPPED 2026-12-09 (commit b81dd78)
**Type:** build (docs + decision)
**Milestone:** 1
**Dependencies:** WP1, WP2 (or its recorded skip), WP4
**Size:** XS
**Description:** Turn the probe evidence into decisions and re-plan the next milestones just-in-time.
**Tasks:**
- [x] 5.1 Finish `probes.md`: one go / no-go / workaround verdict per roadmap-M1 premise, each linked to its evidence section. _(2026-12-09: `probes.md` §Milestone 1 verdicts, 11 rows, overall **go**.)_
- [x] 5.2 _[2026-12-08: briefly deferred with M3, then **restored** (operator). Also put the **product-minSdk** decision (SURFACE-2026-12-08-ARCH-MINSDK-VS-ONEPLUS-TEST-DEVICE). Needs the Pixel catch-up probes first (below).]_ Put **D1** to the operator with the evidence. Options: Bluetooth HID / SSH pre-boot (Remote Login stays on: state the exposure and mitigations) / USB dongle / unlock by hand at boot only. Record the choice and its why in `arch.md` → Open decisions (move it to Key Decisions). _(2026-12-09: **D1 = Bluetooth HID**; product **minSdk 31** kept; both in arch.md → Key Decisions.)_
- [x] 5.3 Update `roadmap.md` M3 (and M2 if WP1 surfaced reconnect or drop problems) from the verdicts. _(2026-12-09: M3 names the Bluetooth HID path + WP4b's prompt inputs; M2 gains WP1's carry-overs; revision note added.)_
- [x] 5.4 Archive or delete `probes/harness/`, keeping only notes. _(2026-12-09: archived at tag `m1-probe-harness`; the guards moved to `scripts/`; the debug harness uninstalled from the Pixel.)_

---

## Dependency map

```
WP1 ──► WP2 ──────────┐
                      ├──► WP5
WP3 ──► WP4 ──► WP4b ─┘
```

- **Critical path:** WP1 → (WP2 only if WP1.2 fails) → WP5 (operator-paced: pairing and cold boots).
- **Parallel track:** WP3 → WP4 (agent-paced; needs the operator only for the biometric and speech moments in WP4).
- **No 3rd-party API integrations** in M1 beyond Android/macOS platform APIs, which are themselves the probe subjects.
- **No orchestration or async layer** in M1.
- **No Claudesk-side work** in M1; nothing goes to its inbox yet.

Future milestones (2–7) are tracked in `roadmap.md`.

## Revision 2026-12-07 (operator input)

The operator's regular Bluetooth travel keyboard already types the FileVault password on this Mac, which contradicts the forum reports research leaned on. The FileVault test moved from WP2 into **WP1.2**, right after pairing, with the travel keyboard as its positive control on the same boot. WP2 is now the **conditional** SSH probe, run only if the phone fails there.
