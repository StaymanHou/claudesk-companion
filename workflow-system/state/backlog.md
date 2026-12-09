# Backlog

## SURFACE-2026-12-09-M3-FACE-PROMPT-TIMING
- **Source:** feature:build (WP4b Phase 2)
- **Target level:** product:wbs (M3 unlock key)
- **Type:** gap
- **Summary:** On the Pixel 8a, face is a strong biometric that unlocks the per-use StrongBox key. But on the first try the face sensor had stopped while the crypto `BiometricPrompt` still waited on fingerprint, so the operator saw no face scan (one observation; likely the face sensor's short window when the prompt opens).
- **Context:** WP4b's first face try: `dumpsys biometric` showed face `state: 4` (stopped) and fingerprint `state: 3` (authenticating), the prompt waited on fingerprint only, and the operator cancelled. The retry at eye level worked (`probes.md` §WP4 "Pixel 8a catch-up"). The unlock key flow fires at a cold-booted Mac's FileVault screen, often with the phone held low or on a desk.
- **Suggested action:** M3 design: open the unlock prompt only on an explicit tap (the operator is then looking at the phone), and give a "try face again" path (re-open the prompt) rather than forcing fingerprint. Operator's answer (WP4b verify-human, 2026-12-09): the unlock key accepts **face and fingerprint** (recorded in arch.md → Security model, condition 2).
- **Priority:** medium
- **Status:** pending

## SURFACE-2026-12-09-M2-EDGE-TO-EDGE-INSETS
- **Source:** feature:build (WP4b Phase 1)
- **Target level:** product:wbs (M2 UI shell)
- **Type:** gap
- **Summary:** On the Pixel 8a (Android 17, API 37) the harness title draws under the status bar: target SDK 35+ enforces edge-to-edge, and the harness applies no window insets.
- **Context:** `probes.md` §WP4 "Pixel 8a catch-up (WP4b)", screenshot from the release-install check. The product targets the current SDK, so every Compose screen (ModeSwitcher, keyboard, trackpoint, companion keys) is drawn edge-to-edge too. A trackpoint or key under the gesture bar or a cutout would be hard to hit.
- **Suggested action:** in M2's UI-shell work, wrap screens in `Scaffold`/`safeDrawingPadding()` (or `WindowInsets.safeDrawing`) and check on the Pixel that the top and bottom controls clear the status and gesture bars.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-08-M2-HID-CODE-REUSE-LICENSE
- **Source:** feature:build (WP4 Phase 3)
- **Target level:** product:arch (M2 `hid/`)
- **Type:** gap
- **Summary:** The operator would like to "borrow some code" from WP1's off-the-shelf HID app (Bluetooth Remote, `io.github.jqssun.btremote`, F-Droid), which is **GPL-3.0**. Copying its code makes this app GPL-3.0 once distributed or once the repo goes public (it's kept public-ready). Reading it for reference (descriptor layout, connection handling) carries no obligation.
- **Context:** WP4's harness already has a working keyboard + mouse descriptor and HID registration code (`probes/harness/…/HidProbe.kt`); arch's HidService / HidDescriptor / ReportQueue design is our own.
- **Suggested action:** at M2 arch/plan, the operator chooses: (a) reference only, writing our own (default, no licence change), or (b) adopt GPL-3.0 for the repo and reuse code.
- **Priority:** medium
- **Status:** pending

## SURFACE-2026-12-08-M4-DICTATION-DESIGN-INPUTS
- **Source:** feature:build (WP4 Phase 2)
- **Target level:** product:wbs (Milestone 4: Dictate key)
- **Type:** gap
- **Summary:** WP4's dictation probe on the `<oneplus>` (default Google recognizer, online) found 14.2 % raw / 12.0 % lenient WER on the operator's long-prompt style. Product names fail consistently (Claudesk → "cloud desk", FileVault → "profile vault", Tailscale → "tile scale", adb → "a tv"); 4.6 % of words were dropped, including a "don't". One SpeechRecognizer session ends at the first pause, and there is no offline recognition on that phone.
- **Context:** `probes.md` §WP4 Speech recognition; raw results in `probes/wp4/results-2026-12-08.log`. The operator dictates mostly long prompts (median ~100 words).
- **Suggested action:** M4's Dictate key: (1) continuous capture (restart per segment, tap to stop), never one recognizer session; (2) a phone-side vocabulary fix-up map for known product terms, plus `EXTRA_BIASING_STRINGS` where API 33+; (3) the recognized text is always shown editable before a separate Send, never auto-sent (a dropped "don't" flips an instruction); (4) a visible "offline: unavailable" state; (5) re-measure on the Pixel (on-device + default) when M3's Pixel session runs. **(6) [Operator 2026-12-08] Token buttons next to Dictate:** `1` `2` `3` … and `A` `B` `C` …, plus a **newline** button. These are almost the only things the operator types while dictating; dictating them is harder than tapping them (they answer numbered or lettered questions, e.g. "1 just for myself", "vh1 good / vh2"). Each tap inserts at the current point of the dictated draft. Newline is a literal line break in the Prompt panel and must **never** act as Send (Send stays ⌘↵ / its own key). **Measured 2026-12-08** over 8,808 typed (non-dictated, non-pasted) prompts in the operator's transcripts, counting answer-shaped lines (a whole line, or a token followed by `.`, `)`, `:`, `-` or a space):
  - **Numbers:** 1 (389), 2 (340), 3 (203), 4 (100), 5 (62), 6 (34), 7–9 (52), 0 (12), ≥ 10 (rare). `1–5` covers **87 %**, `1–6` 89 %.
  - **Letters:** A (110), B (87), C (49), D (6), rest ≤ 3 each. `A–C` covers **93 %**.
  - **Prefixed answers:** `vh` + number (202, verify-human leaf references such as "vh1 good") outnumbers every letter combined; also `wp` (45), `q` (40), `option` (16), `p` (14).
  - **Newlines:** 29 % of typed prompts have more than one line.
  - **Suggested key set:** `1`–`5`, `A`–`C`, `vh`, newline. Anything else is dictated or typed on the soft keyboard.
  **(7) [Operator 2026-12-08] Streaming:** show the recognized text in near-real time, as Mac dictation does, so a disastrously wrong key word can be corrected on the spot rather than after the whole prompt. Android: `RecognizerIntent.EXTRA_PARTIAL_RESULTS` → `onPartialResults`. Correcting a live draft is easiest on the phone (an editable draft, delivered on Send). Streaming partial text into the Mac's Prompt panel over HID would need backspace rewrites on every revision. WP4 P3.6: the default recognizer streams (216 partials in one prompt); the operator confirmed the shape. **UX lesson:** the live transcript needs a bounded, auto-scrolling area (the probe's growing line pushed everything else off-screen). **Operator verdict on accuracy (2026-12-08): 12–14 % WER is good enough, given streaming + a separate Send.**
- **Priority:** medium
- **Status:** pending

## SURFACE-2026-12-08-M2-BIOMETRIC-INJECTS-USE-FINGERPRINT
- **Source:** feature:build (WP4 Phase 1)
- **Target level:** product:wbs
- **Type:** gap
- **Summary:** `androidx.biometric` 1.4.0 injects `android.permission.USE_FINGERPRINT` into the merged manifest. It isn't on the M1–M4 allowlist, so the product's permission guard will fail on M2's first build.
- **Context:** the permission is only used by the pre-API 28 FingerprintManager path. The harness (minSdk 28) removes it with `<uses-permission android:name="android.permission.USE_FINGERPRINT" tools:node="remove" />`; WP4's guard caught it, as the merged-manifest check is meant to.
- **Suggested action:** M2's manifest carries the same `tools:node="remove"` line, with a comment saying why; the guard stays strict.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-08-ARCH-MINSDK-VS-ONEPLUS-TEST-DEVICE
- **Source:** feature:build (WP3 Phase 1)
- **Target level:** product:arch
- **Type:** gap
- **Summary:** The operator says the `<oneplus>` (OnePlus 3, Android 9 / API 28, security patch 2019-10) will be the main testing device, but arch sets the product's minSdk at 31, so the product app can't install on it.
- **Context:** minSdk 31 came from `createOnDeviceSpeechRecognizer` and the Android 12 Bluetooth permission model. Lowering it to 28 brings in the legacy BLUETOOTH/BLUETOOTH_ADMIN permissions (the manifest allowlist changes) and leaves on-device speech best-effort. The OnePlus 3 very likely has no StrongBox, and its 2019 patches fail stored-password condition 1, so `[PRIOR: never-trade-mac-security-for-convenience]` applies: the unlock key can't be honestly tested there. The harness was set to minSdk 28 for WP3 (operator, 2026-12-08); the product is unchanged.
- **WP4 evidence (2026-12-08):** `probes.md` §WP4 capability table + "WP5 inputs". The `<oneplus>` has no Bluetooth HID Device service, no StrongBox, a dead fingerprint sensor and no on-device/offline speech, so it can test UI and online dictation only. The operator plans a Pixel 7a as the dev phone (Android 13+), which installs minSdk 31.
- **Operator's view (2026-12-08, WP4 verify-human):** "that's really no good then with oneplus". The OnePlus can't exercise the companion keys end to end before M5. With the Pixel 8a as the dev phone (decided later that day), this points toward keeping minSdk 31; WP5 records the decision.
- **Suggested action:** WP4 builds a capability table for both phones (StrongBox, biometric class, on-device speech, HID registerApp). At WP5, next to D1, the operator decides: product minSdk 28 with feature gating (unlock key disabled without StrongBox), or keep 31 and treat the OnePlus as a harness-only test device.
- **Priority:** medium
- **Status:** pending

## SURFACE-2026-12-08-WP4-PIXEL-ADB-SETUP
- **Source:** feature:build (WP3 Phase 1); retargeted 2026-12-08 (WP4 re-scope; then the Pixel 8a became the dev phone)
- **Target level:** product:wbs (WP4b, the next session: Pixel 8a catch-up probes)
- **Type:** gap
- **Summary:** The Pixel 8a, now the development phone (operator, 2026-12-08), has never been on adb.
- **Context:** WP3's toolchain and harness are device-independent. The WP4 harness already has the M3 probes (`keystore`, `crypt`, `speech-caps`) and `hid-register` for whenever they're wanted.
- **Suggested action:** WP4b's first step (next session, operator 2026-12-08): Developer options → USB debugging (+ Wireless debugging if wanted) → `adb devices` lists `Pixel_8a`. Then three agent-only checks deferred from WP4 (proposed 2026-12-08; the operator can veto): (1) install the debug harness and run `hid-register` (our own code gets the HID role on the 8a's Android version); (2) `speech-caps` (on-device / offline recognition available? feeds M4 Dictate); (3) build and `adb install` the **release**-signed harness and record any developer-verification prompt (old WBS 4.5; decides how the product gets installed in M2). Record them in `probes.md` as a WP4 addendum. With M3 restored to its slot, WP4b also runs the M3 key/biometric probes (keystore, fingerprint + face crypt, enrollment invalidation; see wbs.md WP4b). Still not reopened: re-measuring dictation accuracy (M4). Set `ANDROID_SERIAL` when both phones are attached.
- **Priority:** medium
- **Status:** pending

## SURFACE-2026-12-07-M2-HID-SOAK-AND-POINTER-BASELINE
- **Source:** feature:build (WP1 probe, Phase 3)
- **Target level:** product:wbs
- **Type:** new-work
- **Summary:** When M2 is decomposed, include a 1-hour soak of our own `HidService` and a pointer-feel baseline against our trackpoint; WP1 deferred both.
- **Context:** WP1 showed the phone's Bluetooth HID link is on demand (idles to not_connected, wakes in ~1 s on input), so a "disconnects per hour" count on the off-the-shelf app measured nothing useful. The real questions are "does it wake reliably every time?" (reconnect handling lives in `HidService`) and "what does the pointer feel like?" (the M2 trackpoint curve). Evidence: `workflow-system/product/probes.md` §WP1 Reconnect/Soak/Pointer baseline.
- **Suggested action:** add a WP or verify-human step to M2: (1) 60 min connected-idle with occasional typing, counting failed wakes (input sent, nothing arrived) rather than idle disconnects; (2) a few minutes of operator pointer use with notes.
- **Priority:** medium
- **Status:** open

## Code-quality findings — wp1-phone-bt-keyboard-probe (2026-12-07)
- **Pointer:** 6 findings (1 MAJOR: hygiene scan narrower than the no-real-names convention; 5 MINOR: fail-open name sources, Tailscale names, diff-corpus substitution tag, usage exit code, malformed-baseline handling) in [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md)
- **Priority:** medium (MAJOR), low (rest)
- **Status:** pending
- **Pickup shape:** one small task before WP3/WP4 reuse `probes/check-probes.sh` and `diff-corpus.sh`; each finding names its file:line and a suggested fix.

## Code-quality findings — wp3-android-toolchain-and-harness (2026-12-08)
- **Pointer:** 5 open findings: 2 MAJOR (`.gitignore` lacks `*.p12`; the adb serial is in commit df59a1f) and 3 MINOR (an empty fingerprint pin passes; the hygiene exclusion matches names not gitignore; the runtimes cold entry). Two more MINORs (stale WIP lines, the open adb tcpip port) were resolved at WP3 finalize; the sdk-23 MAJOR was resolved by WP4. Details in [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md).
- **Priority:** medium (MAJOR), low (rest)
- **Status:** pending
- **Pickup shape:** the `*.p12` fix is a one-liner plus a self-test case. The serial in df59a1f needs a decision before any first push.

## Code-quality findings — wp4-phone-platform-capabilities (2026-12-08)
- **Pointer:** 3 open MINOR findings (the speech-finish timeout isn't marked in the log; the HID probe has no thread confinement (an M2 HidService shape warning); a duplicated WER-to-percent helper in check-probes.sh) in [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md). The MAJOR (CLAUDE.md contradictions) and 3 doc MINORs were fixed before finalize.
- **Priority:** low (all)
- **Status:** pending
- **Pickup shape:** the HID confinement note belongs in M2 planning; the other two are one small task before the M3/M4 dictation reruns.

