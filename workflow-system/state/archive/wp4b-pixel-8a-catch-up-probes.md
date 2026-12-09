---
drive_mode: autopilot
---

# Feature: WP4b: Catch-up: Pixel 8a capability probes

**Workflow:** feature
**State:** Completed 2026-12-09 (ship 2eb97e5; finalize archived)
**Created:** 2026-12-09
**WBS:** Milestone 1 → WP4b (`workflow-system/product/wbs.md`)

## Problem Statement
WP4 ran on the `<oneplus>` while the Pixel 8a wasn't a dev phone. The operator has since made the 8a the dev phone and put M3 back in its slot, so the Pixel 8a column of `probes.md` §WP4's capability table ("deferred to M3" / "not measured") has to be filled in before WP5, where the operator decides **D1** and the product minSdk. Every probe is already in the throwaway harness (`probes/harness/`, minSdk 28): `keystore`, `crypt`, `crypt-reset`, `speech-caps`, `bt-enable`, `hid-register`. No 3rd-party dependency: these are platform APIs, and checking them is the point. The output is evidence, not code: the Pixel 8a column, with raw `PROBE` values, plus the facts WP5 needs.

**Plan-level decisions** (each can be overridden at verify-human):
- **Agent first, one operator sitting.** Phase 1 is agent-only once the phone is on adb (one operator touch: plug in, allow USB debugging). Phase 2 puts every biometric touch into one batched sitting with a printed step list (memory: lead with agent evidence; the operator is time-constrained).
- **`speech-caps` gets one addition:** on API 33+, `SpeechRecognizer.checkRecognitionSupport(en-US)` on the on-device recognizer, logging installed / pending / supported / online languages. Installed en-US on-device means offline dictation works, which answers "offline?" without toggling airplane mode on the operator's main phone. Dictation **accuracy** isn't re-measured here (that's M4, backlog SURFACE-2026-12-08-M4-DICTATION-DESIGN-INPUTS).
- **`hid-register` only, no typing.** Our code getting the HID role is the open question. Typing and chords were dropped in WP4 (WP1's open-source app is the proof). If WP1's app (`io.github.jqssun.btremote`) still holds the HID registration, `registerApp=false` is a valid, recorded result, and the agent says why. The harness unregisters when it stops (`force-stop`), so the phone's HID state is left as it was.
- **Release install:** `assembleRelease` → `check-release-signing.sh` → `adb install` of the release-signed harness (app id `com.claudesk.companion.probe`, separate from the `.debug` one). The agent records the `adb install` output and a phone screenshot (`adb exec-out screencap`) for any developer-verification prompt, then **uninstalls the release harness**. The debug harness stays until WP5.4 archives the harness.
- **Never the real password.** `crypt` uses the fixed dummy string `wp4-dummy-secret`.
- **Hygiene:** no adb serial, Bluetooth name or account in the repo. `Pixel 8a` is a stock model name (`probes/.hygiene-allow`). Set `ANDROID_SERIAL` from `adb devices` if both phones are attached, and never write it down.

## Work Tree

- [x] Phase 1: Pixel 8a on adb + agent-only probes (WBS 4b.1, 4b.2)  <!-- done 2026-12-09: StrongBox granted; offline en-US installed (both recognizers); our code gets the HID role; release adb install, no developer-verification prompt -->
  **Observable outcomes:**
  - CLI: `cd probes/harness && zsh -lc './gradlew assembleDebug lintDebug'` exits 0; lint shows only the 3 warnings WP3 accepted (NewerVersionAvailable, DataExtractionRules, MissingApplicationIcon). `probes/harness/check-permissions.sh` (debug APK) exits 0, with no `INTERNET`.
  - CLI: `adb devices -l` lists one device with `model:Pixel_8a` in state `device` (not `unauthorized`).
  - CLI: `adb shell getprop ro.build.version.release`, `ro.build.version.sdk` and `ro.build.version.security_patch` print the Android version, API level and patch level (recorded in `probes.md`).
  - CLI (state-changing, Pixel: installs the debug harness, grants `RECORD_AUDIO` and `BLUETOOTH_CONNECT` with `pm grant`): `adb shell am start -n com.claudesk.companion.probe.debug/com.claudesk.companion.probe.MainActivity --es probe keystore` → `files/probe.log` (`adb shell run-as com.claudesk.companion.probe.debug cat files/probe.log`) has a `PROBE keystore` line with `sdk=`, `canAuthStrong=`, `featStrongbox=`, `featFingerprint=`, `featFace=` and `result=` (with `security=STRONGBOX|TRUSTED_ENVIRONMENT|…` on `result=ok`). `adb logcat -d -b crash` has no harness crash.
  - CLI: `--es probe speech-caps` logs a `PROBE speech-caps` line with `onDevice=true|false`, then (API 33+) one `PROBE speech-support recognizer=on-device|default` line each with `result=ok enUS=installed|pending|supported|online-only|none` and the four list sizes (or `result=unavailable|error err=<code>|exception`).
  - CLI (state-changing, Pixel: turns Bluetooth on via `bt-enable` only if it's off): `--es probe hid-register` logs `PROBE hid-register proxy=… registerApp=… appStatus=…` (or the exact failure, which is then the result). After the harness is closed with BACK (`adb shell input keyevent KEYCODE_BACK`; onDestroy releases the proxy), the log shows `appStatus=unregistered` and `proxy=disconnected`. _[Amended 2026-12-09: `force-stop` kills without callbacks, so BACK is the observable exit.]_
  - CLI (state-changing, Pixel: installs, then uninstalls, the release harness): `zsh -lc './gradlew assembleRelease'` exits 0; `probes/harness/check-release-signing.sh` on the release APK exits 0; `adb install` of it prints `Success` (or the verification error verbatim); a phone screenshot is saved to the scratchpad; `adb uninstall com.claudesk.companion.probe` prints `Success`.
  - CLI: `probes.md` §WP4 gains a "Pixel 8a catch-up (WP4b)" section with the raw `PROBE` lines and device facts, and `probes/check-probes.sh` exits 0.
  **Alignment questions:**
  - none (the facts are measured; what they mean for D1 and minSdk is WP5's)
  - [x] P1.1 `speech-caps`: add `checkRecognitionSupport(en-US)` on the on-device recognizer (API 33+; `n/a(API<n>)` below). Log the four language lists, or the error code. Must not crash when on-device recognition is unavailable.  <!-- done 2026-12-09: `speech-caps` now also calls `support()`: one `PROBE speech-support` line per recognizer (on-device if available, and default), `enUS=` classification + list sizes (the full lists are long, so sizes only); errors/exceptions logged, recognizer destroyed in every path. Build + lint: exit 0, only the 3 WP3-accepted warnings; check-permissions.sh OK (6 permissions) -->
  - [x] P1.2 Pixel 8a on adb (operator: Developer options → USB debugging, plug in, allow the computer). Agent: `adb devices -l`, `getprop` version/SDK/patch.  <!-- done 2026-12-09: on the USB bus but adb empty, `usb_read failed e00002ed` (not responding); server restarts (also ADB_LIBUSB=1) didn't help; the operator turned USB debugging off/on + replugged → `device … model:Pixel_8a`. Android 17 / API 37, patch 2026-10-05, verifiedboot green; features strongbox_keystore=300, fingerprint, biometrics.face. Gotcha added to CLAUDE.md -->
  - [x] P1.3 Install the debug harness; grant permissions; run `keystore`, `speech-caps`, `hid-register` (`bt-enable` first if needed); `force-stop`.  <!-- done 2026-12-09: keystore result=ok strongbox=granted security=STRONGBOX perUse timeout=0 type=2 invalidateOnEnroll=true; speech-support: on-device + default both enUS=installed (offline should work); the default service calls back 3× (CANNOT_CHECK_SUPPORT, then ok, ok; repeatable) → P1.1 follow-up: callbacks numbered `cb=` + error 14 named; hid-register proxy=connected registerApp=true appStatus=registered; exit via BACK (onDestroy → release) → appStatus=unregistered, proxy=disconnected (force-stop would skip the callbacks). Bluetooth was already on; btremote not installed. Crash buffer 0 -->
  - [x] P1.4 Release build → signing check → `adb install` (record any developer-verification prompt) → screenshot → `adb uninstall`.  <!-- done 2026-12-09: assembleRelease 6 s; check-release-signing.sh OK (pinned key); adb install Success, no prompt (screenshot scratchpad/wp4b-release-install.png); cold start Status ok + `harness started … id=com.claudesk.companion.probe` + PROBE keystore result=ok (scratchpad/wp4b-release-running.png); uninstall Success. Edge-to-edge seen → SURFACE -->
  - [x] P1.5 Write `probes.md` §WP4 "Pixel 8a catch-up (WP4b)": device facts + raw lines; mark the backlog SURFACE-2026-12-08-WP4-PIXEL-ADB-SETUP resolved at finalize.  <!-- done 2026-12-09: new §WP4 subsection (device, adb gotcha, keystore, speech, HID, release install, edge-to-edge); raw lines (services= redacted) in probes/wp4b/results-2026-12-09.log; check-probes.sh exit 0 -->
  - [ ] Edge-to-edge insets on API 37 (harness title under the status bar)  <!-- status: SURFACED: M2 screens must apply window insets → backlog SURFACE-2026-12-09-M2-EDGE-TO-EDGE-INSETS -->
  - [x] verify-auto  <!-- done 2026-12-09 -->
    — evidence: `cd probes/harness && zsh -lc './gradlew assembleDebug lintDebug -q'` → exit 0; SARIF rules = DataExtractionRules, MissingApplicationIcon, NewerVersionAvailable (the 3 WP3-accepted)
    — evidence: `probes/harness/check-permissions.sh` → exit 0, "checked 6 requested permission(s) … OK" (no INTERNET)
    — evidence: `probes/check-probes.sh` → exit 0 (hygiene + completed-phase structure checks on the new §WP4 subsection and probes/wp4b/)
    — evidence: `probes/test-check-probes.sh` → 31 passed, 0 failed
    — evidence: the Pixel's adb serial (`adb get-serialno`) grep across the repo (excl. .git, build) → 0 files
  - [x] verify-self  <!-- done 2026-12-09 (runner subagent): 8/8 PASS. Integration boundary: SpeechProbe.kt is consumed by MainActivity's `--es probe speech-caps` dispatch, driven warm (onNewIntent) and cold (force-stop + am start, LaunchState COLD). Out of fence: the runner cleared the device crash buffer (`adb logcat -b crash -c`) before the probes; harmless, but it means "0 crash lines" covers this run only -->
    - [x] O1 build + lint + permission guard  — evidence: `gradlew assembleDebug lintDebug` → exit 0; lint "0 errors, 3 warnings" (the WP3-accepted 3); `check-permissions.sh` → exit 0, 6 permissions OK, no INTERNET
    - [x] O2 adb device  — evidence: `adb devices -l` → one `device … product:akita model:Pixel_8a` (serial redacted)
    - [x] O3 version facts  — evidence: getprop → 17 / 37 / 2026-10-05 (matches probes.md)
    - [x] O4 keystore, cold start  — evidence: `PROBE keystore sdk=37 canAuthStrong=SUCCESS featStrongbox=true featFingerprint=true featFace=true result=ok created=false strongbox=existing security=STRONGBOX insideSecureHw=true perUse=api30:timeout=0:type=2 invalidateOnEnroll=true userAuthRequired=true` (`created=false strongbox=existing`: `install -r` kept the key from the build run); crash buffer 0 lines
    - [x] O5 speech-caps + speech-support (consuming surface, warm + cold)  — evidence: both runs → default cb=1 `CANNOT_CHECK_SUPPORT`, cb=2/cb=3 `ok enUS=installed installed=3 pending=0 supported=34 online=0`; on-device cb=1 `ok enUS=installed installed=1 pending=0 supported=36 online=0` (matches probes.md; triple callback reproduces)
    - [x] O6 hid-register + release on BACK  — evidence: Bluetooth already on (no bt-enable); `proxy=connected registerApp=true` → `appStatus=registered plugged=major=0x0100`; after KEYCODE_BACK → `appStatus=unregistered plugged=none`, `proxy=disconnected`
    - [x] O7 release install  — evidence: `assembleRelease` → exit 0; `check-release-signing.sh` → exit 0, pinned key OK; `adb install` → Success, no prompt (scratchpad/wp4b-release-install.png); `adb uninstall` → Success; only the .debug package remains
    - [x] O8 probes.md section  — evidence: probes.md "### Pixel 8a catch-up (WP4b, 2026-12-09)" with values matching today's live run; `check-probes.sh` → exit 0. (The capability table's Pixel column still says "deferred to M3": that's Phase 2's P2.3)
  - [x] verify-human  <!-- done 2026-12-09 — zero admissible leaves (F11); autopilot; digest printed. Assumed: the runner's out-of-fence crash-buffer clear (harmless); probes.md keeps the first run's `created=true strongbox=granted` keystore line (a re-run shows `created=false strongbox=existing`) -->
  - [x] verify-codify  <!-- done 2026-12-09: new `wp4b-p1` structure check in probes/check-probes.sh: the "Pixel 8a catch-up" heading, the device line (Android/API/patch), the raw PROBE keystore line, the offline-speech verdict, the HID-role verdict, the release-install "No prompt" line, and that every unelided `PROBE …` / `result=ok enUS=…` value quoted in the section is in probes/wp4b/results-2026-12-09.log (so the evidence can't drift from the data). Self-test 4f: keystore value edited → exit 1; speech-support value edited → exit 1; no-prompt verdict dropped → exit 1. `wp4b-p1` appended to probes/completed-phases. Integration boundary (SpeechProbe.kt ← `--es probe speech-caps`): the on-device dispatch isn't a repo test (it needs the phone, as in WP4); its logged output is pinned through the raw-log cross-check instead -->
    Test scope: full — suite not long (no runtime data; the probe suites run in seconds; the harness build + lint ran in verify-self with no code change since)
    — evidence: `shellcheck probes/check-probes.sh probes/test-check-probes.sh` → exit 0
    — evidence: `probes/check-probes.sh` (now enforces wp4b-p1) → exit 0, OK
    — evidence: `probes/test-check-probes.sh` → 34 passed, 0 failed (includes test-check-permissions and test-score-dictation)

- [x] Phase 2: Biometric sitting + Pixel 8a column (WBS 4b.3, 4b.4)  <!-- done 2026-12-09: fingerprint + face both unlock the per-use StrongBox key; new enrollment invalidates it; Pixel 8a column measured; operator: unlock key accepts face + fingerprint -->
  **Relevance check (before Phase 2):**
  - Requester still needs this: yes — D1 at WP5 needs the per-use-biometric and invalidation evidence
  - Requirements unchanged: yes
  - Solution still feasible: yes — Phase 1: StrongBox key created; `dumpsys biometric` shows fingerprint (modality 2) and face (modality 8) both at strength 15 (= `BIOMETRIC_STRONG`), 3 fingerprints + 1 face enrolled
  - No superior alternative discovered: yes
  **Verdict:** proceed
  **Observable outcomes:**
  - CLI (operator touches; state-changing, Pixel: creates and deletes the harness key, and the operator enrolls then removes a test fingerprint): `files/probe.log` holds, in order:
    - `PROBE crypt` with `result=ok` and a round-trip match from the **fingerprint** run (the first `crypt`: encrypt + decrypt, 2 prompts);
    - `PROBE crypt` `result=ok` from the **face** run (1 prompt), or the exact error if face isn't strong or isn't enrolled;
    - after the test fingerprint is enrolled: `PROBE crypt` with `KeyPermanentlyInvalidatedException`;
    - after it's removed: `PROBE keystore regen=true … result=ok`, then `crypt-reset` and a `crypt` with `result=ok`.
  - CLI: `adb shell dumpsys fingerprint` shows the same fingerprint count as before the sitting (the test finger is gone). The agent reads the count only.
  - CLI: `probes.md` §WP4's capability table has a measured Pixel 8a column (StrongBox, per-use strong key, fingerprint strong, face strong, enrollment invalidation, on-device speech, offline speech, HID role from our code, release install) with raw values. The "WP5 inputs" paragraph is updated with facts only, and the stale Pixel 7a column is marked dropped. `probes/check-probes.sh` exits 0.
  **Alignment questions:**
  - Face as a strong biometric (if it passes): would you want the unlock key to accept face as well as fingerprint, or fingerprint only? (decision, input to M3; record your answer, don't build anything)
  - The finished capability table and WP5 inputs: anything missing that you need for D1 and the minSdk decision?
  - [x] P2.1 Print the one-sitting step list (fingerprint crypt → face crypt → enroll test finger → crypt → remove test finger → agent runs regen + reset + crypt). The agent fires each probe over adb; the operator only touches and enrolls.  <!-- done 2026-12-09: driver script probes/wp4b/biometric-sitting.sh (copied from the scratchpad at ship) fires each probe, waits for its result line in files/probe.log, detects enrollment/removal from the `dumpsys fingerprint` count, and reads the per-modality `acceptCrypto` counters (fingerprint vs face), so which modality unlocked the key is measured, not just reported -->
  - [x] P2.2 Run the sitting; read `files/probe.log` after each step.  <!-- done 2026-12-09 09:49–09:54: A fingerprint roundtrip=match (fp acceptCrypto 0→2); B face first try: prompt on fingerprint only (dumpsys biometric: face state 4 stopped, fingerprint state 3 authenticating), operator cancelled → code=13, retry at eye level roundtrip=match (face acceptCrypto 5→6, fp unchanged); C test finger enrolled (3→4) → `result=invalidated exception=KeyPermanentlyInvalidatedException`, no prompt; D removed (→3) → regen `created=true strongbox=granted` → fingerprint roundtrip=match (fp 2→4). Raw lines + counters appended to probes/wp4b/results-2026-12-09.log -->
  - [ ] Face prompt timing (one observation: face sensor stopped while the prompt waited on fingerprint; unlock prompt should open while looking)  <!-- status: SURFACED: M3 unlock UX → backlog SURFACE-2026-12-09-M3-FACE-PROMPT-TIMING -->
  - [x] P2.3 Fill the Pixel 8a column + WP5 inputs in `probes.md`; update the WBS WP4b checkboxes.  <!-- done 2026-12-09: capability table Pixel 8a column measured (+ rows: key invalidated by new enrollment, release adb install); Pixel 7a column marked dropped; WP5 inputs: dev phone, stored-password conditions 1–3 met on the 8a, face timing, offline dictation expected, install path; biometric-sitting bullet in §Pixel 8a catch-up; the old 'Pixel 8a: deferred' lines annotated as caught up; WBS 4b.1–4b.4 ticked; check-probes.sh exit 0 -->
  - [x] verify-auto  <!-- done 2026-12-09 (docs-only phase: probes.md, wbs.md, backlog, raw log) -->
    — evidence: `probes/check-probes.sh` → exit 0, OK (wp4-p1 / wp4-p3 / wp4b-p1 structure + raw-log cross-check still pass after the table rewrite)
    — evidence: `probes/test-check-probes.sh` → 34 passed, 0 failed
    — evidence: capability table rows → 14 rows × 5 pipes each (4 columns, consistent)
    — evidence: every unelided `PROBE …` quote in §"Pixel 8a catch-up" → 6/6 found in probes/wp4b/results-2026-12-09.log
    — evidence: the Pixel's adb serial, recursive grep of the repo (incl. .git) → 0 files
  - [x] verify-self  <!-- done 2026-12-09 (runner subagent, read-only: no probes fired): 2 PASS, 1 FAIL-cosmetic fixed in place via the shortcut (see Discoveries) and re-verified PASS by a fresh runner; 2 CAPTURED. No integration boundary — docs and the raw log only -->
    - [x] O1 sitting sequence in files/probe.log  — evidence: live probe.log = results log lines 29–44 in order, 09:49:04–09:54:15: fingerprint encrypt ok + decrypt `roundtrip=match`; face first try `code=13 msg=Cancel` → retry `roundtrip=match` (09:51:26); `result=invalidated exception=KeyPermanentlyInvalidatedException` (09:53:32); `keystore … created=true strongbox=granted` (09:53:59; the harness logs no `regen=true` token, `created=true` after an existing key is the regen); crypt-reset + fingerprint `roundtrip=match` (09:54:15). Live counters fingerprint `acceptCrypto` 4, face 6 = the driver's END line
    - [x] O2 test finger removed  — evidence: `dumpsys fingerprint` first `"count"` (user 0) → 3 = START count
    - [x] O3 probes.md table + WP5 inputs  — evidence: first run FAIL-cosmetic (face-timing claim rested on `acquireCrypto=0`, which reads 0 even after successful face unlocks; on-device speech cell said "supported" without a recognition run; Environment line stale). Fixed → fresh runner PASS: `acquire` appears only in a disclaimer; face timing presented as "one observation", "likely" cause; on-device "available … no recognition run"; offline "expected"; WP5 inputs make no D1/minSdk decision; Environment line = Android 17 / API 37 / 2026-10-05; `check-probes.sh` exit 0; `test-check-probes.sh` 34/34
    - [x] align: face as well as fingerprint for the unlock key? (decision)  — evidence: face retry `roundtrip=match`, face `acceptCrypto` 5 → 6, fingerprint unchanged; both sensors `oemStrength: 15`; first face try: prompt on fingerprint only (face `state: 4`, fingerprint `state: 3`), cancelled; probes.md §"Pixel 8a catch-up" Face bullet, table row "Face as BIOMETRIC_STRONG", WP5 "Face timing (one observation)"
    - [x] align: anything missing from the table / WP5 inputs for D1 and minSdk?  — evidence: probes.md §WP4 capability table (12 rows; `<oneplus>` / Pixel 8a measured / Pixel 7a dropped) and §WP5 inputs (9 bullets)
  - [x] verify-human  <!-- done 2026-12-09 (F13): operator approved both leaves -->
    - [x] P2.verify-human.1: the capability table + WP5 inputs — anything missing for D1 and the minSdk decision?  <!-- operator 2026-12-09: "good" (nothing missing) -->
    - [x] P2.verify-human.2: (decision) unlock key: face + fingerprint, or fingerprint only? (input to M3, nothing built)  <!-- operator 2026-12-09: A, face + fingerprint (the agent's recommendation; no further why stated, so no design prior proposed). Recorded in arch.md → Security model condition 2 and backlog SURFACE-2026-12-09-M3-FACE-PROMPT-TIMING -->
  - [x] verify-codify  <!-- done 2026-12-09: new `wp4b-p2` structure check in probes/check-probes.sh: the biometric-sitting bullet, the table header (Pixel 8a measured / Pixel 7a dropped), the enrollment-invalidation row, the Pixel 8a face-strong cell, the WP5 stored-password-conditions input, no "deferred to M3" left in the Pixel 8a column, and the quoted final fingerprint / face `acceptCrypto` values equal the raw log's `# END` line. Self-test 4g (Pixel cell back to "deferred to M3" → exit 1; face counter edited → exit 1; invalidation row dropped → exit 1). `wp4b-p2` appended to probes/completed-phases. No integration boundary — docs and the raw log only; the biometric behaviour itself needs the operator's finger/face, so its logged output is what's pinned -->
    Test scope: full — last phase
    — evidence: `shellcheck probes/check-probes.sh probes/test-check-probes.sh` → exit 0
    — evidence: `probes/check-probes.sh` (enforces wp1-p1 … wp4b-p2) → exit 0, OK
    — evidence: `probes/test-check-probes.sh` → 37 passed, 0 failed (includes test-check-permissions and test-score-dictation)
    — evidence: `cd probes/harness && zsh -lc './gradlew assembleDebug lintDebug -q'` → exit 0; lint = the 3 WP3-accepted warnings; `check-permissions.sh` → OK

## Current Node
- **Path:** Feature > complete (archived)
- **Active scope:** finalize (review-quality done: 0 CRITICAL, 1 MAJOR + 3 MINOR auto-backlogged)
- **Blocked:** none
- **Unvisited:** none
- **Open discoveries:** SURFACE-2026-12-09-M2-EDGE-TO-EDGE-INSETS (low, M2); SURFACE-2026-12-09-M3-FACE-PROMPT-TIMING (medium, M3)

## Code-Quality Review — wp4b-pixel-8a-catch-up-probes

### Strengths
- The evidence is tied to raw data. `wp4b-p1` and `wp4b-p2` compare unelided `PROBE …` quotes with the saved log, skip `…`-elided quotes on purpose, and stop the Pixel column from going back to "deferred to M3".
- Negative tests in 4f and 4g cover six realistic ways the claims could drift.
- Repo hygiene holds: the `services=` list is redacted with a note, there is no serial, name or account, and the WIP records a serial grep with 0 hits.
- The probe records the odd API behaviour (`cb=` numbering exposed error-then-two-ok) and turns it into a product rule. The API-level and unavailable branches log a result instead of crashing.
- probes.md stays facts-only for WP5, and the operator's face + fingerprint decision is copied into arch.md condition 2.

### Issues
**CRITICAL**
- (none)

**MAJOR**
- [probes/wp4b/biometric-sitting.sh:38,66 / probes/wp4b/results-2026-12-09.log:26-45 / probes/check-probes.sh wp4b-p2] The Phase 2 raw log is a hand-written transcript (the driver saves nothing), so the `acceptCrypto` pin compares two agent-written texts, and the re-run driver's output isn't readable by the checker. → backlog SURFACE-2026-12-09-QUALITY-SITTING-LOG-HAND-TRANSCRIBED

**MINOR**
- [SpeechProbe.kt:137,143] `rec.destroy()` runs in every callback, including the leading `CANNOT_CHECK_SUPPORT`, the opposite of the recorded lesson. → SURFACE-2026-12-09-QUALITY-SPEECH-SUPPORT-DESTROY-ON-FIRST-CALLBACK
- [probes.md speech bullet / check-probes.sh] The default-recognizer quote isn't verbatim and has no `…`, so it's neither checked nor deliberately skipped. → SURFACE-2026-12-09-QUALITY-SPEECH-QUOTE-NOT-VERBATIM
- [check-probes.sh wp4b-p2 / test 4g] A missing log gives the wrong error message; the face match is unanchored; no self-test covers a missing or changed END line. → SURFACE-2026-12-09-QUALITY-WP4B-P2-GUARD-GAPS

### Assessment
Well built for an M1 probe package: durable, facts-only evidence, and the guard extends the `wpN-pM` pattern with matching negative tests. The main debt is where the evidence came from: the Phase 2 counter pin checks against a hand-written transcript, and the reusable driver doesn't produce what the checker reads. The harness Kotlin is fine as throwaway code. Its only risk is the cleanup pattern being copied into M4.

### If you disagree
Edit this section and mark a finding `[DISMISSED]` before `feature-finalize` archives the WIP.

## Retrospect
- **What changed in our understanding:**
  - The Pixel 8a meets every phone-side stored-password condition: StrongBox key, strong biometric on every use, invalidation on new enrollment.
  - **Face** counts as a strong biometric here, not just fingerprint. The operator chose to accept both for the M3 unlock key.
  - en-US speech is installed on the device for both recognizers, so offline dictation is expected, unlike on the `<oneplus>`.
  - Our own code gets the HID device role.
  - Android 17 adds no developer-verification step for an adb sideload.
- **Assumptions that held:** every probe was already in the harness; the plan only had to add `checkRecognitionSupport`. The "agent first, one batched sitting" shape worked: the operator touched the phone in one ~5-minute sitting, plus plugging it in.
- **Assumptions that were wrong:**
  - adb didn't see the phone at first (USB `e00002ed`) until USB debugging was toggled off and on. Gotcha now in CLAUDE.md.
  - The default recognizer calls back three times (`CANNOT_CHECK_SUPPORT`, then `ok` twice), so callbacks had to be numbered.
  - `force-stop` skips `onDestroy`, so the HID release had to be observed through BACK.
  - The first face try didn't register a face scan; it worked on retry at eye level.
  - Face `acquire`/`acquireCrypto` read 0 on this phone even after successful face unlocks, so my first write-up cited a counter that proves nothing. verify-self caught it, and the text was corrected to the sensor states seen during the prompt.
- **Approach delta:**
  - The plan said to watch for `force-stop`; BACK was used instead.
  - Modality was measured from per-modality `acceptCrypto` counters, not reported by the operator.
  - A sitting driver script (`probes/wp4b/biometric-sitting.sh`) polled the log and the enrollment count, so the operator only touched the phone.
  - The face step needed one retry, fired by hand between the script's steps.
  - Review-quality flagged that the sitting's counter lines in the raw log were hand-written (backlogged, MAJOR).

## Communicate
> **Feature complete:** WP4b (Pixel 8a catch-up probes) has shipped. The dev phone can hold the Mac-password unlock key the way the security model requires, with fingerprint or face, and can be a Bluetooth keyboard from our own code. Evidence: `workflow-system/product/probes.md` §WP4 "Pixel 8a catch-up" and the capability table.

Requester = operator — closure notice for self-record.

## Ship
- 2026-12-09: Full suite: reused the last-phase codify run (`Test scope: full — last phase`, 37/37 + harness build/lint/guard OK). After it, only `probes/wp4b/biometric-sitting.sh` was added (the sitting driver, from the scratchpad) plus doc path updates: `shellcheck` exit 0, `check-probes.sh` OK, `test-check-probes.sh` 37/37. Committed on `main`, not pushed (no remote; the df59a1f adb-serial decision is still open before any first push).

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->
[SHORTCUT-2026-12-09] P2.3 / Phase 2 verify-self O3 — the probes.md text written in P2.3 overclaimed the first face try (cited `acquireCrypto=0`, which is always 0 on this phone) and called on-device speech "supported" without a recognition run; reworded in place to the observed `dumpsys biometric` sensor states (one observation, likely cause), "available … no recognition run", plus the stale Environment phone line; same correction in the raw log comment, the backlog SURFACE and this WIP. Re-verified by a freshly spawned verify-self runner → PASS.
