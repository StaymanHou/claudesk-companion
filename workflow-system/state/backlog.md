# Backlog

## SURFACE-2026-12-08-M2-HID-CODE-REUSE-LICENSE
- **Source:** feature:build (WP4 Phase 3)
- **Target level:** product:arch (M2 `hid/`)
- **Type:** gap
- **Summary:** The operator would like to "borrow some code" from WP1's off-the-shelf HID app (Bluetooth Remote, `io.github.jqssun.btremote`, F-Droid), which is **GPL-3.0**. Copying its code makes this app GPL-3.0 once distributed or once the repo goes public (it's kept public-ready). Reading it for reference (descriptor layout, connection handling) carries no obligation.
- **Context:** WP4's harness already has a working keyboard + mouse descriptor and HID registration code (`probes/harness/…/HidProbe.kt`); arch's HidService / HidDescriptor / ReportQueue design is our own.
- **Suggested action:** at M2 arch/plan, the operator chooses: (a) reference only, writing our own (default, no licence change), or (b) adopt GPL-3.0 for the repo and reuse code.
- **Priority:** medium
- **Status:** pending

## SURFACE-2026-12-08-ARCH-DEV-PHONE-HAS-NO-HID-DEVICE
- **Source:** feature:build (WP4 Phase 3)
- **Target level:** product:arch
- **Type:** gap
- **Summary:** The development phone `<oneplus>` (OnePlus 3, Android 9) has no Bluetooth HID Device service (`dumpsys bluetooth_manager`: HidHostService only; `registerApp` never binds). No app can make it a keyboard or mouse, so the product's core (M2 keyboard/mouse, M4 companion keys and chords) can't be built or tested on it. The only phone known to work as HID is the Pixel 8a (WP1), the operator's main phone, which they don't want as a dev phone.
- **Context:** `probes.md` §WP4 HID from our own code. It feeds the WP5 product-minSdk decision (SURFACE-2026-12-08-ARCH-MINSDK-VS-ONEPLUS-TEST-DEVICE): if the OnePlus can't test HID, there's little reason to lower minSdk for it.
- **Decision (operator, 2026-12-08):** a **Pixel 7a** (freed up from the household) becomes the development phone; the operator gets a new main phone and the Pixel 8a is passed on.
- **Suggested action:** first session on the 7a (M2 start): enable USB debugging; one quick confirmation that its HID device role works (the harness's `hid-register`, or the WP1 app). The operator considers WP1's open-source app proof that an ordinary app can drive HID, so our-code typing and the ⌘ chords are not separate probes; they're exercised by M2 itself. Then `keystore`, `crypt` (fingerprint; face is expected weak on the 7a) and `speech-caps` for M3. Update CLAUDE.md's test-device lines then.
- **Priority:** high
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
- **Operator's view (2026-12-08, WP4 verify-human):** "that's really no good then with oneplus". The OnePlus can't exercise the companion keys end to end before M5. This points toward keeping minSdk 31 with the Pixel 7a as the dev phone; WP5 records the decision.
- **Suggested action:** WP4 builds a capability table for both phones (StrongBox, biometric class, on-device speech, HID registerApp). At WP5, next to D1, the operator decides: product minSdk 28 with feature gating (unlock key disabled without StrongBox), or keep 31 and treat the OnePlus as a harness-only test device.
- **Priority:** medium
- **Status:** pending

## SURFACE-2026-12-08-WP4-PIXEL-ADB-SETUP
- **Source:** feature:build (WP3 Phase 1); retargeted 2026-12-08 (WP4 re-scope)
- **Target level:** product:wbs (Milestone 3)
- **Type:** gap
- **Summary:** The Pixel 8a has never been on adb, and on 2026-12-08 the operator ruled out making it a development phone. Its capability probes (StrongBox, fingerprint + face as `BIOMETRIC_STRONG`, invalidation on new enrollment, on-device speech, developer verification of a release install) moved from WP4 to Milestone 3, which is now last on the roadmap.
- **Context:** the probes exist in the harness (`keystore`, `crypt`; `probes.md` §WP4). The operator doesn't want the main phone tied up, or USB debugging left on for long.
- **Suggested action:** M3's first WP is **one short Pixel session, USB only** (no Wireless debugging): USB debugging on → install the harness (debug + release; the release install answers developer verification) → keystore, fingerprint crypt, face crypt, the enroll-a-test-fingerprint invalidation check, speech-caps → uninstall the harness, turn USB debugging off, revoke the USB authorizations. Batch every operator touch into that one sitting. Then D1.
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
- **Pointer:** 6 open findings: 3 MAJOR (the permission guard misses `uses-permission-sdk-23`; `.gitignore` lacks `*.p12`; the adb serial is in commit df59a1f) and 3 MINOR (an empty fingerprint pin passes; the hygiene exclusion matches names not gitignore; the runtimes cold entry). Two more MINORs (stale WIP lines, the open adb tcpip port) were resolved at finalize. Details in [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md).
- **Priority:** medium (MAJOR), low (rest)
- **Status:** pending
- **Pickup shape:** one small task before WP4 reuses check-permissions.sh: the two MAJOR fixes are one-liners plus self-test cases. The serial in df59a1f needs a decision before any first push.

