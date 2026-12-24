---
drive_mode: autopilot
---

# Feature: WP4: Probe: phone platform capabilities (re-scoped to the `<oneplus>`)

**Workflow:** feature
**State:** Completed 2026-12-08 (ship 3fd9e12; finalize archived)
**Created:** 2026-12-08
**WBS:** Milestone 1 → WP4 (`workflow-system/product/wbs.md`; re-scoped 2026-12-08)

## Problem Statement
WP5's product-minSdk decision and Milestones 2/4 need to know what the development phone can do from our own code. WP4 extends the throwaway harness (`probes/harness/`, minSdk 28) with capability probes and records them in `probes.md` §WP4. There are no 3rd-party dependencies: these are platform APIs (`androidx.biometric` is the only new library), and checking them is what this probe is for.

**[Updated 2026-12-08: re-scoped by the operator mid-build (F23 back-loop).]** The Pixel 8a is the operator's main phone, not a development or testing phone: no Developer options, Wireless debugging or long-lived USB debugging. Everything the Pixel uniquely answers was a stored-password (M3) question: StrongBox, fingerprint + face as `BIOMETRIC_STRONG`, invalidation on new enrollment, on-device speech, and developer verification. Those all move to **Milestone 3, now last on the roadmap**, together with **D1**. WP4 now runs on the **`<oneplus>`** (OnePlus 3, Android 9, API 28) only. The OnePlus has no StrongBox (`FEATURE_STRONGBOX_KEYSTORE=false`) and its fingerprint sensor doesn't work (operator), so it can never hold the unlock key; WP4 records that and stops there. What remains: dictation accuracy with the **default** recognizer, and **HID from our own code**, including the ⌘⇧O / ⌘↵ Claudesk chords that WP1.3 deferred here. Roadmap, WBS, arch and CLAUDE.md were updated the same day.

**[Operator 2026-12-08, after the P3.2 finding] HID test device:** the operator plans to free up a **Pixel 7a** (a household phone) as the development phone: they get a new main phone, the Pixel 8a is passed on, and the 7a becomes the dev phone. Agent's answer, not yet measured: HID device role very likely (a Pixel); StrongBox yes (Titan M2); fingerprint is Class 3; **face is not** (Pixel 7-series face unlock is weak/Class 1, so the unlock key would be fingerprint-only); on-device speech likely. These get confirmed with the harness (`hid-register`, `keystore`, `speech-caps`) in its first session. P3.3/P3.4 (our-code typing, ⌘⇧O / ⌘↵ chords) were first deferred, then **dropped** (operator, same day): WP1's open-source app working on the Pixel already proves an ordinary app can drive the HID device role, and "we may even borrow some code from it" (GPL-3.0, so borrowing is a license decision → backlog M2). WP4 records "the <oneplus> can't do HID". Consequence for the roadmap: the 7a, not the main phone, can run Milestone 3's probes, and the M3 target device becomes the operator's *new* main phone.

**What was wrong in the first plan:** it made the Pixel the primary device and its adb setup the first step (from SURFACE-2026-12-08-WP4-PIXEL-ADB-SETUP). That assumed the operator was willing to make the Pixel a development phone. They aren't.

**Plan-level decisions** (each can be overridden at verify-human):
- **The agent drives the probes; the operator only speaks and pairs.** Each probe is started by an intent extra (`am start -n …/.MainActivity --es probe <name>`) and also has a button. Each logs one machine-readable `PROBE <name> key=value …` line under the `Companion` tag (spaces in values become `_`).
- **Never the real password.** The keystore/crypt probes (built in Phase 1) use the fixed dummy string `wp4-dummy-secret`. They stay in the harness for Milestone 3's Pixel session. At WP5.4 the harness is archived, not deleted, so that code survives.
- **Legacy Bluetooth permissions in the harness only, capped at API 30.** On API 28, HID needs `BLUETOOTH` + `BLUETOOTH_ADMIN`, which aren't on the M1–M4 allowlist. The harness declares them with `android:maxSdkVersion="30"`, and the guard accepts them only that way. The product allowlist is decided with product minSdk at WP5.
- **Dictation on the `<oneplus>`: live speech, no record/replay.** Replaying recorded audio into a recognizer (`EXTRA_AUDIO_SOURCE`) needs API 33, so the operator speaks each prompt live: the **10-prompt sample online**, plus **3 prompts in airplane mode** (`EXTRA_PREFER_OFFLINE`), to learn whether the default recognizer works offline at all. That's 13 utterances. Google's server recognizer is a fair proxy for what the Pixel's default recognizer would do online; on-device accuracy is an M3/M4 question on the Pixel.
- **HID: the `<oneplus>` pairs with the Mac as a new device.** The WP1 pairing was the Pixel's. Text goes to a scratch TextEdit document; the chords go to the **scratch workspace** (`../claudesk-scratch/`), never a real project's session. The agent confirms on the Mac with `ioreg -r -c IOHIDDevice` (captured while sending), reads the TextEdit document via AppleScript, and takes a Mac `screencapture` for the chords.

## Work Tree

- [x] Phase 1: Permission guard, probe scaffolding, keystore/biometric rows (WBS 4.1, 4.2 on the `<oneplus>`)  <!-- done 2026-12-08: <oneplus> can't hold the unlock key (no StrongBox, fingerprint sensor dead); guard closes the sdk-23 gap; Pixel → M3 -->
  **Observable outcomes:**
  - CLI: `cd probes/harness && ./gradlew assembleDebug lintDebug` exits 0, and the debug APK depends on `androidx.biometric`. Lint shows only the 3 warnings WP3 accepted.
  - CLI: `probes/harness/check-permissions.sh` (debug APK) exits 0, and the merged manifest has no `INTERNET` and no `USE_FINGERPRINT`. `probes/harness/test-check-permissions.sh` exits 0, with cases that **fail** on (a) `uses-permission-sdk-23: name='android.permission.INTERNET'`, (b) `BLUETOOTH` with no `maxSdkVersion`, (c) `BLUETOOTH` with `maxSdkVersion='31'`, and **pass** on (d) `BLUETOOTH`/`BLUETOOTH_ADMIN` with `maxSdkVersion='30'`.
  - CLI (state-changing, `<oneplus>`: installs the debug harness): `adb shell am start -n com.claudesk.companion.probe.debug/com.claudesk.companion.probe.MainActivity --es probe keystore` → within 5 s, `adb logcat -d -s 'Companion:*'` has one `PROBE keystore` line with `sdk=28`, `canAuthStrong=`, `featStrongbox=false`, `featFingerprint=`, `featFace=n/a(API28)` and a `result=` field (`ok`, or `gen-error` with its cause). No crash in `adb logcat -d -b crash`.
  - CLI: a second `am start … --es probe crypt` to the running harness logs a `PROBE crypt` line (`result=no-key` when key generation failed), and `--es probe bogus` logs `PROBE dispatch result=unknown-probe`.
  - CLI: `probes.md` §WP4 has the keystore/biometric rows for `<oneplus>` (raw `PROBE` values plus the operator's "fingerprint sensor not working"). The Pixel column says "deferred to Milestone 3". `probes/check-probes.sh` exits 0.
  **Alignment questions:**
  - none (the scope decisions were the operator's, made in-session 2026-12-08)
  - [x] P1.1 Permission guard: match `^uses-permission(-sdk-23)?:`, accept `BLUETOOTH`/`BLUETOOTH_ADMIN` only with `maxSdkVersion ≤ 30`, and add `test-check-permissions.sh` (`--from-dump` fixtures for cases a–d).  <!-- done 2026-12-08: test-check-permissions.sh 9/9 pass; shellcheck clean; mutation check: the HEAD guard passes an sdk-23 INTERNET dump (exit 0), the new one fails it -->
  - [x] P1.2 Harness probe scaffolding: an intent-extra dispatcher (`probe=<name>`, also on buttons), a `PROBE` log-line helper, and a simple dark list screen. Add `androidx.biometric` to the version catalog and declare `USE_BIOMETRIC`.  <!-- done 2026-12-08: androidx.biometric 1.4.0 (current stable); MainActivity is a FragmentActivity (BiometricPrompt), launchMode singleTop so `am start --es probe X` reaches a running harness via onNewIntent (checked: "intent has been delivered to currently running top-most instance" → PROBE line); ProbeLog (spaces → `_`). androidx.biometric injected USE_FINGERPRINT into the merged manifest; the guard caught it; removed with tools:node="remove" (pre-API 28 only). Lint: only the 3 warnings WP3 accepted. Gotchas: an XML comment may not contain `--`; Gradle from the Bash tool needs `zsh -lc` (ANDROID_HOME is in ~/.zprofile) -->
  - [x] P1.3 `keystore` probe (WBS 4.1): AES-256-GCM, `setIsStrongBoxBacked(true)` with a TEE fallback on `StrongBoxUnavailableException`, per-use strong auth (API 30+ `setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG)`, else `setUserAuthenticationValidityDurationSeconds(-1)`), `setInvalidatedByBiometricEnrollment(true)`. Read `KeyInfo` and log the result. `regen=true` deletes and recreates the key.  <!-- done 2026-12-08: device facts (canAuthStrong, FEATURE_STRONGBOX_KEYSTORE / FINGERPRINT / FACE) are logged even when generation fails; a generation error is a `result=gen-error` line, never a crash (the first <oneplus> run crashed the activity with "At least one fingerprint must be enrolled…") -->
  - [x] P1.4 `crypt` probe (WBS 4.1/4.2): encrypt + decrypt `wp4-dummy-secret` through `BiometricPrompt` + `CryptoObject` (`BIOMETRIC_STRONG`). Log `authType`, the round-trip match, and `KeyPermanentlyInvalidatedException` / error codes.  <!-- done 2026-12-08 (code; device runs in P1.5/P1.7): the first `crypt` encrypts (1 prompt) and chains the decrypt (1 prompt); later runs decrypt only (1 touch each, for the fingerprint/face runs). `crypt-reset` forgets the ciphertext. BiometricPrompt reports only "biometric", not which modality, so the operator says which one they used -->
  - [x] P1.5 Run on the `<oneplus>`.  <!-- done 2026-12-08: `PROBE keystore sdk=28 canAuthStrong=NONE_ENROLLED featStrongbox=false featFingerprint=true featFace=n/a(API28) result=gen-error exception=InvalidAlgorithmParameterException cause=IllegalStateException msg=At_least_one_fingerprint_must_be_enrolled…`; operator: the fingerprint sensor doesn't work, so no enrollment and no crypt run is possible. `crypt` → `result=no-key`; `bogus` → `unknown-probe`. -->
  - [x] P1.6 Write `probes.md` §WP4: scope note (re-scoped; Pixel → M3), the `<oneplus>` keystore/biometric rows, the permission-guard change, the USE_FINGERPRINT injection.  <!-- done 2026-12-08: §WP4 Scope / Probe harness additions / Keystore and biometrics; check-probes.sh exit 0 -->
  - [x] P1.7 Rewrite backlog SURFACE-2026-12-08-WP4-PIXEL-ADB-SETUP to target Milestone 3 (one short USB-only Pixel session, then debugging off + authorization revoked), not WP4.  <!-- done 2026-12-08: retargeted to product:wbs (Milestone 3) with the one-sitting session recipe -->
  - [x] verify-auto  <!-- done 2026-12-08 -->
    — evidence: `zsh -lc './gradlew assembleDebug lintDebug'` → exit 0; lint warnings = NewerVersionAvailable, DataExtractionRules, MissingApplicationIcon (the 3 WP3 accepted)
    — evidence: `aapt2 dump permissions app-debug.apk` → USE_BIOMETRIC + own DYNAMIC_RECEIVER only (no INTERNET, no USE_FINGERPRINT); APK contains androidx.biometric
    — evidence: `probes/harness/check-permissions.sh` → exit 0, OK (2 permissions)
    — evidence: `probes/harness/test-check-permissions.sh` → exit 0, 9 passed, 0 failed
    — evidence: `shellcheck check-permissions.sh test-check-permissions.sh` → exit 0
    — evidence: `probes/check-probes.sh` → exit 0, OK; `probes/test-check-probes.sh` → exit 0, 23 passed
  - [x] verify-self  <!-- done 2026-12-08 (runner subagent): 5/5 PASS, no state changed beyond the declared debug install. Integration boundary: P1.1 modified the existing CLI check-permissions.sh (driven against the real debug APK, O2) and MainActivity's UI (cold-started on the <oneplus> with the probe extra, O3) -->
    - [x] O1 build + lint  — evidence: `zsh -lc './gradlew assembleDebug lintDebug -q'` → exit 0; SARIF = NewerVersionAvailable, DataExtractionRules, MissingApplicationIcon (1 each); APK has META-INF/androidx.biometric_biometric.version
    - [x] O2 permission guard + self-test  — evidence: `check-permissions.sh` → exit 0, "checked 2 requested permission(s) … OK"; aapt2 → USE_BIOMETRIC + own DYNAMIC_RECEIVER only; `test-check-permissions.sh` → exit 0, 9 passed (a/b/c fail as expected, d passes)
    - [x] O3 keystore probe, cold start  — evidence: force-stop → `am start … --es probe keystore` → `PROBE keystore sdk=28 canAuthStrong=NONE_ENROLLED featStrongbox=false featFingerprint=true featFace=n/a(API28) result=gen-error …` ~110 ms after start; crash buffer empty; process alive; screenshot scratchpad/harness-wp4.png
    - [x] O4 onNewIntent dispatch  — evidence: `--es probe crypt` → `PROBE crypt result=no-key`; `--es probe bogus` → `PROBE dispatch result=unknown-probe probe=bogus`; same pid, crash buffer empty
    - [x] O5 probes.md §WP4  — evidence: <oneplus> row quotes the PROBE line verbatim (matches today's log char for char), sensor-not-working noted, "Pixel 8a: deferred to Milestone 3."; `check-probes.sh` → exit 0
  - [x] verify-human  <!-- done 2026-12-08 — zero admissible leaves (F11); autopilot; digest printed. Assumed: the guard's capped-legacy-Bluetooth acceptance (harness only; product allowlist decided at WP5) -->
  - [x] verify-codify  <!-- done 2026-12-08: new `wp4-p1` structure check in probes/check-probes.sh (WP4 / Scope / Keystore headings, the <oneplus> raw PROBE keystore line, "Pixel 8a: deferred to Milestone 3", the sdk-23 guard note, the USE_FINGERPRINT note); self-test 4c (Pixel deferral dropped → exit 1; PROBE line mangled → exit 1) and 14b (test-check-permissions.sh runs inside test-check-probes.sh, so one suite covers the guard's consuming CLI); `wp4-p1` appended to probes/completed-phases. The keystore probe's on-device behaviour isn't codified as a repo test: it needs the phone; the logged values are pinned in probes.md instead. -->
    Test scope: full — suite not long (no runtime data; the probe suites run in seconds; the harness build was last run in verify-self with no code change since)
    — evidence: `shellcheck probes/check-probes.sh probes/test-check-probes.sh` → exit 0
    — evidence: `probes/check-probes.sh` (now enforces wp4-p1) → exit 0, OK
    — evidence: `probes/test-check-probes.sh` → 26 passed, 0 failed
    — evidence: `probes/harness/test-check-permissions.sh` → 9 passed, 0 failed

- [x] Phase 2: Dictation with the default recognizer (WBS 4.3, `<oneplus>`)  <!-- done 2026-12-08: online WER 14.2 % raw / 12.0 % lenient, "good enough" (operator) with streaming + a separate Send; offline: none on the <oneplus> -->
  **Relevance check (before Phase 2):**
  - Requester still needs this: yes — Dictate is a core M4 key; the operator kept speech in WP4's re-scope
  - Requirements unchanged: yes — re-scoped to the `<oneplus>` the same day; this phase was planned that way
  - Solution still feasible: yes — the default recognizer is `com.google.android.googlequicksearchbox/…GoogleRecognitionService` (Google app 16.31), and `adb shell cmd connectivity airplane-mode enable|disable` exists on this Android 9 build, so the agent toggles airplane mode
  - No superior alternative discovered: yes
  **Verdict:** proceed
  **Observable outcomes:**
  - CLI: `probes/harness/check-permissions.sh` still exits 0 with `RECORD_AUDIO` added; no `INTERNET`.
  - CLI (state-changing, `<oneplus>`: `adb shell pm grant … RECORD_AUDIO`): `--es probe speech-caps` logs `PROBE speech-caps available=<isRecognitionAvailable> service=<default recognizer component> onDevice=n/a(API28)`.
  - CLI: `probes/wp4/dictation-prompts.txt` holds 10 prompts in the operator's normal vocabulary (Claude Code / Claudesk / git / Gradle terms, file names, numbers), with no real names (`probes/check-probes.sh` exits 0).
  - CLI (operator speaks; state-changing: airplane mode on the `<oneplus>`, toggled by the operator or over adb where Android 9 allows, and restored afterwards): logcat holds `PROBE dictate network=online idx=1..10 text=… err=none|<code>` (10 lines) and `PROBE dictate network=airplane idx=1..3 …` (3 lines, where an error code is a valid result).
  - CLI: `probes/wp4/score-dictation.sh <prompts> <results>` exits 0 and prints the word error rate (WER) and exact-match count per condition. Its self-test `probes/wp4/test-score-dictation.sh` exits 0 on known pairs (identical → WER 0; one substitution in 5 words → 0.20; case and punctuation ignored).
  - CLI: `probes.md` §WP4 has the speech rows and the dictation table (condition → WER, exact matches, the notable misrecognitions). `probes/check-probes.sh` exits 0.
  **Alignment questions:**
  - The 10 prompts in `probes/wp4/dictation-prompts.txt`: are these what you'd actually dictate? Only you know your vocabulary; edit them before you speak.
  - The dictation results: is the accuracy good enough to dictate prompts into a yolo-mode session, with Send always a separate press? That's your judgment on the numbers and the misrecognitions.
  - [x] P2.1 `RECORD_AUDIO` + the `speech-caps` probe.  <!-- done 2026-12-08: RECORD_AUDIO (granted via `pm grant`) + a `<queries>` for RecognitionService; `PROBE speech-caps sdk=28 available=true onDevice=n/a(API28) services=com.google.android.googlequicksearchbox/com.google.android.voicesearch.serviceapi.GoogleRecognitionService mic=true prompts=10` -->
  - [x] P2.2 `dictate` probe: shows the next prompt, listens, and logs the result.  <!-- done 2026-12-08, revised the same day to **continuous mode** after the operator said their dictation is mostly long prompts: one SpeechRecognizer session ends at the first pause, so the probe restarts the recognizer after every segment and joins the segments until the operator taps **Next** (or `--es probe next`). It logs `segments=`, `empties=` (NO_MATCH/SPEECH_TIMEOUT restarts) and `gapMs=` (time between segments, where words can be lost); the silence-length extras are passed as hints. A fatal error (anything else) ends the prompt at once. Agent smoke: a silent prompt 10 + adb `next` → `segments=0 empties=2 gapMs=140 err=none`, no crash; screenshot shows Next above a scrolling prompt. Error codes 10–13 (API 31 constants) are named, because the API 28 Google recognizer returns 13 -->
  - [x] P2.3 Draft the prompts.  <!-- done 2026-12-08, at `probes/wp4/assets/dictation-prompts.txt` (the harness bundles that dir as assets, so the phone shows the exact file that gets scored). **Modelled on the operator's real dictation** (operator: "read my default CC profile's transcripts"): `~/.claude/projects` main sessions hold 11 blocks labelled `[Dictated via speech recognition — may contain transcription errors.]` (2026-10-07 → 2026-12-07). Median 104 words, p25 56, p75 248, max 1241; conversational, self-correcting, and full of product names the current recognizer (Mac dictation) mangles ("Claude desk"/"CloudTask" for Claudesk, "tail scale", "blues twos" for Bluetooth, "1Plus"). The 10 prompts were rewritten in that style at those lengths (22 → ~200 words, ~950 words total) using the project's vocabulary. No colleague names or work content are copied (the repo stays public-ready); the transcripts were read locally only. A first draft of 10 short prompts was replaced -->
  - [x] P2.4 `probes/wp4/score-dictation.sh` (normalized word-level Levenshtein WER) + self-test.  <!-- done 2026-12-08: awk; normalization = lower case, punctuation → space, digits 0–20 → words, `_` → space; an error counts as every reference word missed. `test-score-dictation.sh` 15/15; shellcheck clean -->
  - [x] P2.5 Run: speech-caps (agent); 10 online + 3 airplane prompts.  <!-- done 2026-12-08: the operator read all 10 online prompts (continuous mode, ~7 min); the agent collected the 3 airplane prompts (LANGUAGE_UNAVAILABLE, no speech needed). Android 9's 1 MB main log buffer rolled over and lost prompts 1–4 from logcat; they were recovered from the harness screen (`uiautomator dump` + scroll; the dump was deleted from /sdcard afterwards). The harness now also appends every PROBE line to files/probe.log (`run-as … cat files/probe.log`) -->
  - [x] P2.6 Score; write the `probes.md` §WP4 speech rows + dictation table.  <!-- done 2026-12-08: online WER 14.2 % raw / 12.0 % lenient (new `--lenient` flag, self-test 17/17); 0 exact; 42 dropped words (4.6 %), including a "don't" (negation flip); product names fail consistently; 1–7 segments per prompt, ≤1.1 s restart gap. Airplane: 100 % (error 13). Raw lines saved to probes/wp4/results-2026-12-08.log; check-probes.sh exit 0 -->
  - [x] verify-auto  <!-- done 2026-12-08 -->
    — evidence: `zsh -lc './gradlew assembleDebug lintDebug'` → exit 0; lint = the 3 WP3-accepted warnings only
    — evidence: `aapt2 dump permissions` → USE_BIOMETRIC, RECORD_AUDIO, own DYNAMIC_RECEIVER (no INTERNET); APK contains assets/dictation-prompts.txt
    — evidence: `check-permissions.sh` → OK; `test-check-permissions.sh` → 9 passed
    — evidence: `probes/wp4/test-score-dictation.sh` → 17 passed, 0 failed; `shellcheck probes/wp4/*.sh` → exit 0
    — evidence: `probes/check-probes.sh` → OK; `probes/test-check-probes.sh` → 26 passed
  - [x] verify-self  <!-- done 2026-12-08 (runner subagent): 7/7 PASS + 2 CAPTURED; airplane mode re-run live and restored (disabled, airplane_mode_on=0); nothing left on /sdcard. Integration boundary: MainActivity UI + dispatcher changed (Next button, dictate/next/stop extras) — driven on the phone (O7) -->
    - [x] O1 permission guard with RECORD_AUDIO  — evidence: `check-permissions.sh` → exit 0, "checked 3 requested permission(s) … OK"; aapt2 → RECORD_AUDIO present, no INTERNET
    - [x] O2 speech-caps  — evidence: `pm grant … RECORD_AUDIO` → exit 0; files/probe.log → `PROBE speech-caps sdk=28 available=true onDevice=n/a(API28) services=…GoogleRecognitionService mic=true prompts=10`
    - [x] O3 prompts file  — evidence: `probes/wp4/assets/dictation-prompts.txt` (moved path, accepted) → 10 prompts, 908 words, project vocabulary; `check-probes.sh` → exit 0
    - [x] O4 dictation results (online 10 + airplane 3)  — evidence: results-2026-12-08.log → 10 × `network=online … err=none` with text, 3 × `network=airplane … err=LANGUAGE_UNAVAILABLE`; live airplane re-run → 3 × LANGUAGE_UNAVAILABLE (193–315 ms), done=3/3, restored disabled
    - [x] O5 scorer + self-test  — evidence: `test-score-dictation.sh` → 17 passed; raw → `wer=0.142 exact=0`, airplane `wer=1.000 errors=3`; `--lenient` → `wer=0.120` (both match probes.md)
    - [x] O6 probes.md speech section  — evidence: speech rows + table (908 words, 14.2 % / 12.0 %, exact 0; airplane error 13) + misrecognition list + negation example; `check-probes.sh` → exit 0. Note: prose says "907 in all" / "191 words" (lenient tokenization) vs table/wc 908 / 192
    - [x] O7 continuous mode on the phone (consuming surface: MainActivity + dictate/next extras)  — evidence: silent `dictate online 1–1` + `next` → `PROBE dictate … segments=0 empties=2 gapMs=92 err=none text=`, `done=1/1`; crash buffer 0 lines; process alive; screenshot scratchpad/wp4-p2-verify.png: Next pill above the prompt
    - [x] align: prompts representative?  — evidence: words per prompt 22, 36, 55, 69, 74, 90, 108, 121, 141, 192 (908 total); topics: backlog/handoff, logcat, workspace picker, drive mode, trackpoint, FileVault/password storage, one interface, verify-human scope, conference setup
    - [x] align: accuracy good enough for yolo-mode with a separate Send?  — evidence: raw `wer=0.142`, lenient `wer=0.120`, exact 0/10. Worst meaning changes: idx 9 "propose a change to the skill **don't** change anything yet" → "propose a change to the scale anything yet"; idx 1 "add it to the backlog" → "attitude to the background"; idx 7 "fine as long as it only types … never presses enter" → "fun as soon as … never passes enter" + "and then recommend one" dropped
  - [x] verify-human  <!-- done 2026-12-08 (F13): operator approved -->
    - [x] P2.verify-human.1: are the 10 transcript-modelled prompts representative of what you dictate?  <!-- approved implicitly 2026-12-08: the operator asked for the transcript modelling, read all 10 aloud, and raised no objection when answering vh2 -->
    - [x] P2.verify-human.2: is 12–14 % WER (with the dropped-negation case) good enough for yolo-mode dictation, with Send always a separate press?  <!-- operator 2026-12-08: "it's good enough", but wants a streaming experience like Mac dictation (recognized text in near-real time, to correct a disastrously wrong key word on the spot) → backlog M4 item (7); P3.6 added to measure partial-result latency -->
  - [x] verify-codify  <!-- done 2026-12-08: new `wp4-p2` structure check in probes/check-probes.sh: the Speech heading, the offline verdict (no, LANGUAGE_UNAVAILABLE), the online table row, the never-auto-send line, and that the table's raw **and** lenient WER equal what `score-dictation.sh` computes from the saved `results-2026-12-08.log`, so the evidence can't drift from the data. Self-tests 4d (WER edited to 9.9 % → exit 1; offline verdict dropped → exit 1) and 14c (test-score-dictation.sh runs inside test-check-probes.sh). `wp4-p2` appended to probes/completed-phases. The live recognizer behaviour isn't a repo test (it needs the phone and a speaker); its numbers are pinned via the saved results instead. -->
    Test scope: full — suite not long (no runtime data; the probe suites run in seconds; no harness code changed since verify-self's build)
    — evidence: `shellcheck probes/check-probes.sh probes/test-check-probes.sh` → exit 0
    — evidence: `probes/check-probes.sh` (now enforces wp4-p2) → exit 0, OK
    — evidence: `probes/test-check-probes.sh` → 29 passed, 0 failed (includes test-check-permissions 9/9 and test-score-dictation 17/17)

- [x] Phase 3: HID from our own code + Claudesk chords; capability table close-out (WBS 4.4, `<oneplus>`)  <!-- done 2026-12-08: <oneplus> has no HID Device service; HID-from-our-code + chords dropped (WP1 is the proof); streaming go; capability table + WP5 inputs written -->
  **Relevance check (before Phase 3):**
  - Requester still needs this: yes — HID is the product's core (M2, M4)
  - Requirements unchanged: yes, plus P3.6 (streaming) added at the operator's request
  - Solution still feasible: **no, on the `<oneplus>`** — found during P3.2: its Bluetooth stack has no HID Device service
  - No superior alternative discovered: n/a
  **Verdict:** pause-and-reassess → resolved 2026-12-08: the operator chose a Pixel 7a as the HID dev phone; HID checks deferred to it; P3.5/P3.6 continue on the <oneplus>
  **Observable outcomes:**
  - CLI: `probes/harness/check-permissions.sh` exits 0 with `BLUETOOTH_CONNECT` and the capped legacy pair; no `INTERNET`.
  - CLI (state-changing, `<oneplus>`): `--es probe hid-register` logs `PROBE hid-register proxy=connected registerApp=true appStatus=registered`, or the exact failure (`registerApp=false`, `SecurityException`, …), which is then the recorded result.
  - CLI (state-changing, `<oneplus>` + Mac: pairs the OnePlus as a new Bluetooth device and types into a scratch TextEdit document): `--es probe hid-type text=wp4` logs `PROBE hid-type sent=3 connected=true`. `ioreg -r -c IOHIDDevice` captured during the send shows one Bluetooth-transport device with usage pairs (1,6) and (1,2). The scratch document's text, read via `osascript`, contains `wp4`.
  - CLI (state-changing, `<oneplus>` + Claudesk scratch workspace `../claudesk-scratch/`): `--es probe hid-chord chord=cmd-shift-o` then `hid-type text=wp4 chord` puts `wp4 chord` into the scratch workspace's Prompt editor (Mac `screencapture` → `tmp/`). `hid-chord chord=cmd-enter` sends the draft (a follow-up `screencapture` shows it sent). Each step is logged as a `PROBE hid-chord` line.
  - CLI: `probes.md` §WP4 holds the **capability table** (rows: StrongBox, per-use strong auth, fingerprint strong, face strong, default speech online, default speech offline, HID registerApp, HID typing, ⌘ chords; columns: `<oneplus>`, Pixel = "deferred to M3" except where WP1 already answered it; cells: supported / not / degraded / n/a + the raw value), and a "WP5 inputs" paragraph (facts only, no decision). `probes/check-probes.sh` exits 0.
  - CLI: backlog SURFACE-2026-12-08-ARCH-MINSDK-VS-ONEPLUS-TEST-DEVICE's Context points to §WP4 and records that the `<oneplus>` is now the development phone (the decision stays with WP5).
  _[Amended 2026-12-08: the `<oneplus>` has no HID Device service, so outcome 2 records `proxy=bind-timeout`; outcomes 3 and 4 (hid-type into TextEdit, chords into the scratch workspace) were **dropped by the operator** (WP1's open-source app is the proof). Added: CLI (state-changing, `<oneplus>`): `--es probe dictate … from 7 to 7` with the operator reading logs `PROBE dictate … partials=<n>` with n > 0 (streaming, P3.6). The capability-table outcome's columns are `<oneplus>` / Pixel 8a / Pixel 7a (planned).]_
  **Alignment questions:**
  - ⌘⇧O → typed text → ⌘↵ in the scratch workspace: watching it on the Mac, does it behave the way the Companion mode needs (the Prompt panel takes focus, the draft lands, Send sends)? That's your judgment of the Claudesk UX; the agent supplies the screenshots.
  - The capability table and WP5 inputs: is anything missing that you need for the product-minSdk decision?
  - [x] P3.1 `BLUETOOTH_CONNECT` + the capped `BLUETOOTH`/`BLUETOOTH_ADMIN`; a minimal keyboard report descriptor (modifier byte + 6 keys); the `hid-register` / `hid-type` / `hid-chord` probes (profile proxy `HID_DEVICE`, `registerApp`, `connect(bondedMac)`, `sendReport` press + release; ASCII only).  <!-- done 2026-12-08: HidProbe (keyboard report 1 + mouse report 2 descriptor, SUBCLASS1_COMBO, one serialized queue thread, bind timeout), probes bt-enable / hid-register / hid-connect / hid-type / hid-chord; guard OK on the real APK (6 permissions, `maxSdkVersion='30'` on the legacy pair) -->
  - [x] P3.2 `hid-register` on the `<oneplus>`.  <!-- done 2026-12-08: `proxy=bind-timeout`; system log "Could not bind to Bluetooth HID Device Service"; `dumpsys bluetooth_manager` has HidHostService but no HidDeviceService → the OnePlus 3 can't act as a Bluetooth keyboard/mouse from any app. Bluetooth had been off: `svc bluetooth enable` crashes as the shell user on Android 9, so the harness enables it (`probe=bt-enable`) -->
  - [x] P3.3 (dropped) Pair the `<oneplus>` with the Mac (operator confirms on the Mac if prompted). Open a scratch TextEdit document (agent: `open -a TextEdit` + `osascript`), run `hid-type`, capture `ioreg` during the send, and read the document back.  <!-- dropped 2026-12-08 (operator): "the open source app works, so that is already proof". WP1's off-the-shelf app (`io.github.jqssun.btremote`) drives the same platform `BluetoothHidDevice` API from an ordinary app on the Pixel, so our own code would repeat that proof. ⌘ chords are plain HID modifier bits; they get exercised in M2. The <oneplus> result (no HID Device service) stands -->
  - [x] P3.4 (dropped) Claudesk scratch workspace: focus it, then `hid-chord cmd-shift-o`, `hid-type`, `hid-chord cmd-enter`, with a `screencapture` after each step.  <!-- dropped 2026-12-08 (operator), with P3.3 -->
  - [x] P3.5 Close out `probes.md` §WP4 (table + WP5 inputs); update the minSdk SURFACE's Context.  <!-- done 2026-12-08: §WP4 HID section, Streaming section, the capability table (<oneplus> measured / Pixel 8a / Pixel 7a expected) and WP5 inputs (facts only); minSdk SURFACE gets a WP4-evidence line; check-probes.sh exit 0 -->
  - [x] P3.6 [Added 2026-12-08, operator asked for streaming dictation] Streaming check: the `dictate` probe also shows partial results live (`EXTRA_PARTIAL_RESULTS` → `onPartialResults`) and logs the first-partial latency + partial count per segment. The operator reads one prompt while at the phone for P3.3/P3.4. Outcome: `PROBE dictate … partials=<n> firstPartialMs=<ms>` and the screen showing text updating as they speak.  <!-- done 2026-12-08: the operator read prompt 7 → `partials=216 segments=4 empties=9 gapMs=1585 err=none`, lenient WER 16.7 % (probes/wp4/results-2026-12-08-streaming.log). Operator: "the heard: line shows the desired shape of the experience", but the growing line pushed the prompt off-screen → M4 needs a bounded, auto-scrolling live area. firstPartialMs=33410 isn't a latency (the clock started on background noise before reading began) -->
  - [x] verify-auto  <!-- done 2026-12-08 -->
    — evidence: `zsh -lc './gradlew assembleDebug lintDebug'` → exit 0; lint = the 3 WP3-accepted warnings only
    — evidence: `check-permissions.sh` → OK, 6 permissions (BLUETOOTH/BLUETOOTH_ADMIN `maxSdkVersion='30'`, BLUETOOTH_CONNECT, RECORD_AUDIO, USE_BIOMETRIC, own DYNAMIC_RECEIVER), no INTERNET
    — evidence: `score-dictation.sh --lenient … results-2026-12-08-streaming.log` → `wer=0.167` (matches probes.md)
    — evidence: `probes/check-probes.sh` → OK; `probes/test-check-probes.sh` → 29 passed
  - [x] verify-self  <!-- done 2026-12-08 (runner subagent): 7/7 PASS (O3/O4 = dropped by operator, not run; nothing typed into the Mac, Claudesk untouched) + 2 CAPTURED. Integration boundary: MainActivity dispatcher/UI (HID probes, live "heard:" line) — driven on the phone (O2, O3/O4 safe-fail, O7) -->
    - [x] O1 permission guard  — evidence: `check-permissions.sh` → exit 0, 6 permissions; aapt2 → BLUETOOTH + BLUETOOTH_ADMIN `maxSdkVersion='30'`, BLUETOOTH_CONNECT, no INTERNET
    - [x] O2 hid-register (consuming surface: MainActivity + hid-register extra)  — evidence: `PROBE hid-register proxy=bind-timeout hint=no_HidDeviceService_in_this_BT_stack`; logcat "Could not bind to Bluetooth HID Device Service"; dumpsys → HidHostService only; crash buffer 0
    - [x] O3 hid-type (dropped by operator)  — evidence: not run against the Mac; safe-fail check `--es probe hid-type --es text wp4` → `PROBE hid-type result=not-connected`, no crash
    - [x] O4 chords (dropped by operator)  — evidence: not run; safe-fail `hid-chord cmd-shift-o` → `result=not-connected`, no crash
    - [x] O5 capability table + WP5 inputs  — evidence: probes.md `### WP4 capability table` (3 columns, 10 rows) + `### WP5 inputs (facts, no decision)`; `check-probes.sh` → exit 0
    - [x] O6 minSdk SURFACE context  — evidence: backlog line "WP4 evidence (2026-12-08): probes.md §WP4 capability table + WP5 inputs … Pixel 7a as the dev phone (Android 13+)"; decision stays with WP5
    - [x] O7 streaming (P3.6)  — evidence: saved log `partials=216 … err=none`; `score-dictation.sh --lenient` → `wer=0.167` (= probes.md); live silent run → `partials=0 firstPartialMs=-1 err=none`, `done=7/7`, crash buffer 0, screenshot scratchpad/wp4-p3-verify.png
    - [x] align: ⌘ chords in the scratch workspace  — evidence: dropped by operator with O3/O4; nothing to show
    - [x] align: capability table / WP5 inputs complete?  — evidence: probes.md §WP4 capability table + WP5 inputs (verbatim in the runner report)
  - [x] verify-human  <!-- done 2026-12-08 (F13): operator approved -->
    - [x] P3.verify-human.1: is anything missing from the capability table / WP5 inputs that you need for the product-minSdk decision?  <!-- operator 2026-12-08: after asking whether the OnePlus can test the Codex-Micro-style companion experience (answer: layout and feel yes; keys driving Claudesk no, through M4 — they go over Bluetooth HID; from M5 the network link would work), the verdict was "ok, that's really no good then with oneplus". Nothing missing. Recorded as a WP5 input (not the WP5 decision itself) -->
  - [x] verify-codify  <!-- done 2026-12-08: new `wp4-p3` structure check in probes/check-probes.sh (HID heading + the "no `HidDeviceService`" finding, the streaming heading + verdict, the capability-table header with the <oneplus>/Pixel 8a/Pixel 7a columns, the HID row, WP5 inputs; the streaming WER must equal `score-dictation.sh --lenient` on the saved line). Self-test 4e (HID finding softened → exit 1; streaming WER edited → exit 1). `wp4-p3` appended to probes/completed-phases. HID-on-device and live speech aren't repo tests (they need the phone, a Mac pairing or a speaker); their results are pinned via probes.md + the saved logs -->
    Test scope: full — last phase
    — evidence: `zsh -lc './gradlew assembleDebug lintDebug assembleRelease'` → exit 0 (18 s warm); lint = the 3 accepted warnings
    — evidence: `check-permissions.sh` debug → OK; release APK → OK
    — evidence: `check-release-signing.sh` → "signed by the pinned release key (63b6f0104e02…)" OK
    — evidence: `test-check-permissions.sh` → 9 passed; `test-score-dictation.sh` → 17 passed
    — evidence: `shellcheck` → exit 0; `probes/check-probes.sh` (enforces wp1-p1…wp4-p3) → OK; `probes/test-check-probes.sh` → 31 passed, 0 failed

**verify-auto gate for every phase** (there is no `scripts/verify-auto.sh` until M2; Gradle via `zsh -lc` so `ANDROID_HOME` loads): `cd probes/harness && ./gradlew assembleDebug lintDebug` + `probes/harness/check-permissions.sh` + `probes/harness/test-check-permissions.sh` + `shellcheck` on the changed scripts + `probes/check-probes.sh` + `probes/test-check-probes.sh` (+ `probes/wp4/test-score-dictation.sh` from Phase 2). **verify-codify** adds `wp4-p<N>` structure checks to `probes/check-probes.sh` (as WP1/WP3 did) and appends the phase id to `probes/completed-phases`.

## Current Node
- **Path:** Feature > done (archived)
- **Active scope:** none
- **Blocked:** none
- **Unvisited:** none
- **Open discoveries:** SURFACE-2026-12-08-M2-BIOMETRIC-INJECTS-USE-FINGERPRINT, SURFACE-2026-12-08-M4-DICTATION-DESIGN-INPUTS (both note-and-continue)

## Code-Quality Review

## Code-Quality Review — wp4-phone-platform-capabilities
_Reviewer subagent, ship 3fd9e12 vs base 5296815, 2026-12-08. drive_mode autopilot → 0 CRITICAL, 1 MAJOR, 6 MINOR._

### Strengths
- The recorded numbers are checked by script: wp4-p2/p3 rerun `score-dictation.sh` on the saved raw PROBE lines and fail if `probes.md` drifts (14.2 / 12.0 / 16.7 % reproduced by the reviewer).
- A real permission-guard bypass was closed (an INTERNET via `uses-permission-sdk-23` passed with exit 0), plus the capped-legacy-Bluetooth rule, with a 9-case self-test run inside `test-check-probes.sh`. A good template for M2's `scripts/check-manifest-permissions.sh`.
- Failures are logged as results instead of crashing (gen-error with its root cause, bind-timeout with a hint, LANGUAGE_UNAVAILABLE), and negative findings name their cause.
- Hygiene and security: HidProbe logs device class only; the keystore probe only ever uses DUMMY_SECRET; the injected USE_FINGERPRINT was caught and removed.
- ProbeLog writes one format to logcat and a file; the dictation prompts were modelled on the operator's dictation without copying any.

### Issues
**CRITICAL**
- (none)

**MAJOR**
- [CLAUDE.md:5, :65, :96, :128] CLAUDE.md contradicted itself on the Pixel 8a's role (the device policy said "not a dev phone"; Prerequisites/Conventions still assumed it was one) and listed the dropped HID scope under WP4. — **Resolved in place 2026-12-08, before finalize:** the operator then made the Pixel 8a the dev phone. The device-policy line, the WP4 status, Remaining and the overview were rewritten, and Prerequisites (line 65) and Conventions (line 96) are now correct as written. No backlog entry.

**MINOR**
- [SpeechProbe.kt:111] When the 4 s timeout after `next()` fires before the last `onResults`, it logs exactly like a normal finish, so harness losses read as recognizer deletions. → backlogged (SURFACE-2026-12-08-QUALITY-SPEECH-FINISH-TIMEOUT-UNMARKED).
- [probes.md:210, :216, :231] 907 vs 908 word counts. — **Fixed in place:** "908 in all (907 after the lenient folding)"; "42 of 907 (lenient count)".
- [probes.md:192] Stale Phase 1 merged-manifest permissions bullet. — **Fixed in place:** now lists the final 6 permissions.
- [probes.md:209] "`EXTRA_PREFER_OFFLINE` changes nothing" was beyond the evidence. — **Fixed in place:** "its effect alone wasn't isolated".
- [HidProbe.kt:38-40, ProbeLog.kt:27-41] Cross-thread state (`hid`, `registered`, `host`, ProbeLog's list and file) has no confinement or `@Volatile`, and M2's HidService/logger would start from this shape. → backlogged (SURFACE-2026-12-08-QUALITY-HID-PROBE-THREAD-CONFINEMENT).
- [check-probes.sh:126, :146] The duplicated WER-to-percent `sed` handles only WER < 1 and a three-digit format. → backlogged (SURFACE-2026-12-08-QUALITY-CHECK-PROBES-WER-FORMAT-HELPER).

### Assessment
For a throwaway harness this is well built and the evidence can be trusted: every headline number is recomputed from saved raw output by a guard, the permission-guard bypass was fixed with a self-test, and the negative findings record their root cause. The shell work is a suitable template for M2's `scripts/`. The only things M2 could inherit wrongly are the loose cross-thread state and logging. The main debt was in the docs (CLAUDE.md contradictions, a few `probes.md` slips), now fixed.

### If you disagree
Edit this section and mark a finding `[DISMISSED]` before `feature-finalize` archives the WIP.

## Retrospect
- **What changed in our understanding:**
  - The OnePlus 3 test phone can't be a Bluetooth keyboard: its stack has no HID Device service, a vendor switch no app can turn on. It has no StrongBox, its fingerprint sensor is dead, and it has no on-device or offline speech, so it can show layout and feel at most until M5's network link. That flipped the device strategy twice in one day and ended with the **Pixel 8a as the dev phone**.
  - The operator dictates **long** prompts (median ~100 words; their transcripts label every dictated block). One SpeechRecognizer session ends at the first pause, so dictation needs continuous capture.
  - Google's online recognizer: 12–14 % WER on that style, "good enough" with streaming and a separate Send. It drops words, including a "don't", which is the concrete evidence for never-auto-send. Product names fail consistently.
  - The operator wants streaming (live text to fix a bad word on the spot) and token keys. Measured from 8,808 typed prompts: `1`–`5`, `A`–`C`, `vh`, newline.
- **Assumptions that held:** the platform APIs behave as documented on API 28 (StrongBox fallback, per-use auth via `-1`, partial results); the merged-manifest guard catches library-injected permissions (it caught `USE_FINGERPRINT`); agent-driven probes over adb extras + logcat keep operator time to touches and speech.
- **Assumptions that were wrong:**
  - That the Pixel was available for probes. It was the main phone; the operator first deferred M3, then made it the dev phone after all.
  - That any Android 9 phone can act as a HID device. It's vendor-optional.
  - That short command-style prompts were a fair dictation sample.
  - That `svc bluetooth enable` works from adb on Android 9. It crashes as the shell user.
  - That logcat keeps a 7-minute session. Android 9's 1 MB buffer rolled over; the screen and a new `probe.log` file saved the data.
- **Approach delta:** the plan was revised mid-build (F23) to run on the OnePlus only, with M3 + D1 deferred to the end of the roadmap. Dictation moved from single-shot to continuous mode with transcript-modelled prompts, and airplane mode was collected by the agent. HID-from-our-code and the chords were dropped (WP1 is the proof); streaming (P3.6) was added. Three code-quality MINORs went to the backlog, and the MAJOR plus three doc MINORs were fixed before finalize.

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->
[SURFACED-2026-12-08] Phase 1 → product:wbs (M2) — androidx.biometric injects USE_FINGERPRINT into the merged manifest; the product's M2 manifest needs the same `tools:node="remove"` (or the guard fails) → backlog SURFACE-2026-12-08-M2-BIOMETRIC-INJECTS-USE-FINGERPRINT
[SURFACED-2026-12-08] Phase 2 → product:wbs (M4) — dictation design inputs: continuous capture, a vocabulary fix-up map, never auto-send (a dropped "don't"), an offline-unavailable state, re-measure on the Pixel → backlog SURFACE-2026-12-08-M4-DICTATION-DESIGN-INPUTS
[SURFACED-2026-12-08] Phase 3 → product:arch — the dev phone `<oneplus>` has no Bluetooth HID Device service, so the product's core (M2 keyboard/mouse, M4 companion keys) can't be developed or tested on it. Only the Pixel (WP1) is known HID-capable → backlog SURFACE-2026-12-08-ARCH-DEV-PHONE-HAS-NO-HID-DEVICE (pause-and-escalate, F26)
