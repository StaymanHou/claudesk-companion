---
drive_mode: autopilot
---

# Feature: M2 WP1: App scaffold, verify gate and UI shell

**Workflow:** feature
**State:** finalize (complete)
**Completed:** 2026-12-09 (ship commit 21378af)
**Created:** 2026-12-09

## Problem Statement

Milestone 2 has no product app yet: `app/` doesn't exist, and `scripts/verify-auto.sh`, the gate every later WP runs, hasn't been written. WP1 (`workflow-system/product/wbs.md`) does three things:
- scaffolds the `:app` module on the M2 toolchain (AGP 9.5 with built-in Kotlin, the Compose BOM, compileSdk/targetSdk 37, minSdk 31, ktlint-gradle, plain JUnit Jupiter);
- wires the verify gate and release signing, after first paying down the guard MINORs that gate depends on, plus the `*.p12` ignore gap;
- puts the edge-to-edge, dark-only UI shell with the mode switcher on the Pixel 8a.

There's no HID, no keyboard and no trackpoint yet. Design source: `arch.md` → Tech Stack + "Milestone 2 design detail" → UI shell. No 3rd-party service is involved: the toolchain versions were checked in `research.md` (M2).

## Work Tree

- [x] Phase 1: Guards, Gradle scaffold, verify gate, release signing  <!-- status: done -->
  **Observable outcomes:**
  - CLI: `bash probes/test-check-probes.sh` and `bash scripts/test-check-manifest-permissions.sh` exit 0 after the two wp5 MINOR fixes. The Open-decisions fixture line is inserted right after the `## Open decisions` heading. The permission guard's loop reads one field (`while read -r perm`), with no `_maxsdk`.
  - CLI: `git check-ignore -q x.p12 && git check-ignore -q x.pfx` exits 0.
  - CLI: `zsh -lc './scripts/verify-auto.sh'` exits 0. It runs `ktlintCheck lintDebug testDebugUnitTest assembleDebug`, then `check-manifest-permissions.sh` on `app/build/outputs/apk/debug/app-debug.apk`. The test report shows ≥ 1 JUnit Jupiter test executed (`app/build/test-results/testDebugUnitTest/*.xml` has `tests="N"`, N ≥ 1, `failures="0"`).
  - CLI: `aapt2 dump permissions` on the debug APK lists only allowlisted permissions (none at all is fine in WP1), and no `INTERNET` / `USE_FINGERPRINT`. `aapt2 dump badging` shows `package: name='com.claudesk.companion.debug'` (debug) / `'com.claudesk.companion'` (release), `sdkVersion:'31'`, `targetSdkVersion:'37'`.
  - CLI: `zsh -lc './gradlew assembleRelease'` exits 0 and `scripts/check-release-signing.sh app/build/outputs/apk/release/app-release.apk` exits 0 (the pinned key). The agent never reads or prints `~/.gradle/gradle.properties`.
  - CLI: the merged manifest (`app/build/intermediates/merged_manifests/…/AndroidManifest.xml` or `aapt2 dump xmltree`) has `allowBackup=false` and a `dataExtractionRules` reference.
  - CLI: a negative check of the gate. Temporarily add `<uses-permission android:name="android.permission.INTERNET"/>`; `verify-auto.sh` exits non-zero naming INTERNET; revert. (State-changing: a temporary edit to the project's own manifest, reverted in the same step.)
  **Alignment questions:**
  - none
  - [x] P1.1 Fix SURFACE-2026-12-09-QUALITY-WP5-OPEN-DECISIONS-FIXTURE-ORDER (`probes/test-check-probes.sh` 4i: insert after the heading) and SURFACE-2026-12-09-QUALITY-PERM-GUARD-DEAD-MAXSDK-PARSE (one-branch `sed`, `while read -r perm`); self-tests green.  <!-- status: done -->
  - [x] P1.2 `.gitignore`: add `*.p12` and `*.pfx` to the signing-keys block (wp3 quality MAJOR, the `*.p12` part).  <!-- status: done -->
  - [x] P1.3 Gradle scaffold: `settings.gradle.kts`, the root and `app/build.gradle.kts`, `gradle/libs.versions.toml` with exact pins (AGP 9.5.x, the Compose compiler plugin matching the bundled Kotlin, Compose BOM ≥ 2026.08.00, activity-compose, material3, ktlint-gradle 15.x, junit-jupiter), the wrapper, `gradle.properties` (no secrets). Resolve the newest stable patch versions from Google Maven / the plugin portal at scaffold time.  <!-- status: done -->
  - [x] P1.4 `app/`: `namespace`/`applicationId com.claudesk.companion`, compileSdk/targetSdk 37, minSdk 31, `testOptions.unitTests.all { useJUnitPlatform() }`, lint `warningsAsErrors`, manifest with `allowBackup=false` + `dataExtractionRules` (`res/xml/data_extraction_rules.xml` excluding everything) + `fullBackupContent=false`; a minimal `MainActivity` placeholder; one trivial pure JVM test (e.g. a `BuildInfo` constant or a tiny pure function) proving the Jupiter wiring.  <!-- status: done -->
  - [x] P1.5 Release signing config reading `CLAUDESK_RELEASE_*` from Gradle properties (absent → release stays unsigned and the signing check fails loudly; never a debug-key fallback).  <!-- status: done -->
  - [x] P1.6 `scripts/verify-auto.sh` (`set -euo pipefail`, run from the repo root, needs `zsh -lc` for `ANDROID_HOME`): Gradle tasks, then the permission guard on the debug APK. Record the first timed run in `runtimes.md`.  <!-- status: done -->
  - [x] verify-auto  <!-- status: done -->
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0; ktlintCheck + lintDebug (warningsAsErrors) + testDebugUnitTest (1 test, 0 failures) + assembleDebug; "checked 1 requested permission(s) for com.claudesk.companion.debug / OK / verify-auto: OK"
    — evidence: `bash -n` + `shellcheck` on verify-auto.sh, check-manifest-permissions.sh, test-check-probes.sh → exit 0, no findings
    — evidence: `bash scripts/test-check-manifest-permissions.sh` → "10 passed, 0 failed"; `bash probes/test-check-probes.sh` → "52 passed, 0 failed" (4i was failing before P1.1)
    — evidence: `./gradlew assembleRelease` → exit 0 (17s); `check-release-signing.sh app-release.apk` → "signed by the pinned release key … OK"; aapt2 badging: package `com.claudesk.companion`, minSdk 31, targetSdk 37; xmltree: allowBackup=false, fullBackupContent=false, dataExtractionRules set
  - [x] verify-self  <!-- status: done (runner subagent, 7/7 PASS) -->
    - [x] O1 guard self-tests: `test-check-probes.sh` → "52 passed, 0 failed"; `test-check-manifest-permissions.sh` → "10 passed, 0 failed"; fixture at :121 uses `/^## Open decisions/a\`; guard :48 `while read -r perm`; no `_maxsdk`
    - [x] O2 `git check-ignore -q x.p12 && git check-ignore -q x.pfx` → exit 0
    - [x] O3 `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK"; AppInfoTest tests="1" failures="0" (Jupiter)
    - [x] O4 aapt2: only `<pkg>.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` in debug and release; no INTERNET/USE_FINGERPRINT; packages `.debug` / release as expected; `minSdkVersion:'31'` (aapt2 37 spells it that way, not `sdkVersion`), `targetSdkVersion:'37'`
    - [x] O5 `./gradlew assembleRelease` → exit 0; `check-release-signing.sh` → "signed by the pinned release key (63b6f0104e02…) OK"; gradle.properties not read
    - [x] O6 merged manifests (debug + release): `allowBackup="false"`, `dataExtractionRules="@xml/data_extraction_rules"`; xmltree agrees, `fullBackupContent=false`
    - [x] O7 negative gate (declared state change): with INTERNET → verify-auto exit 1, "FAIL: INTERNET is forbidden through M4"; manifest restored (`cmp` exit 0); gate re-run → exit 0
  - [x] verify-human  <!-- status: done --> — zero admissible leaves (F11)
  - [x] verify-codify  <!-- status: done -->
    Test scope: full — suite not long (runtimes.md `./scripts/verify-auto.sh` 53s cold; probe self-tests ~30s)
    — added: `scripts/test-verify-auto.sh` (22 structural cases: the gate's wiring, including that it runs the permission guard on the debug APK; the p12/pfx/jks/keystore ignores; allowBackup/dataExtractionRules; no INTERNET in the source manifest; exact catalog pins; warningsAsErrors; release signing only from Gradle properties), wired into `probes/test-check-probes.sh`. Mutation-checked: a dropped guard call, allowBackup=true, a `+` pin and a committed password each fail it.
    — added to `scripts/test-check-manifest-permissions.sh`: an sdk-23 allowlisted permission passes (pins the one-branch name parse); USE_FINGERPRINT fails (the M3 trap)
    — evidence: verify-auto.sh → exit 0; test-check-probes.sh → "53 passed, 0 failed"; test-check-manifest-permissions.sh → "12 passed, 0 failed"; check-probes.sh → OK

- [x] Phase 2: Edge-to-edge UI shell with the mode switcher, on the Pixel  <!-- status: done -->
  **Relevance check (before Phase 2):**
  - Requester still needs this: yes — the shell is the frame every M2 mode (keyboard, trackpoint) lives in
  - Requirements unchanged: yes — arch → UI shell (edge-to-edge, safeDrawing, ModeSwitcher, connection strip) unchanged
  - Solution still feasible: yes — Phase 1's toolchain builds Compose; the Pixel is the target
  - No superior alternative discovered: yes
  **Verdict:** proceed
  **Observable outcomes:**
  - CLI: `verify-auto.sh` still exits 0, with a unit test of the pure mode model (`Mode` enum / switcher state: one mode, `KeyboardMouse`, the default).
  - CLI: `adb install -r` of the debug APK → `Success`; `adb shell am start -W -n com.claudesk.companion.debug/com.claudesk.companion.MainActivity` (release: `com.claudesk.companion/.MainActivity`) → `Status: ok`; `adb logcat -d -s 'AndroidRuntime:E'` shows no FATAL for `com.claudesk.companion`.
  - CLI: `adb shell uiautomator dump` + pull shows nodes for the mode switcher (text "Keyboard & mouse") and the connection strip (text includes "Not connected" or the placeholder state). **Every node's bounds lie inside the safe area**: top ≥ the status-bar/cutout inset, bottom ≤ screen height − the navigation/gesture inset (insets read from `adb shell dumpsys window` → `InsetsState` / `statusBars` and `navigationBars` frames).
  - CLI: `adb exec-out screencap -p` → a screenshot saved under `tmp/` (gitignored) shows a dark background (sampled pixel luminance low at the centre and corners).
  - CLI: the release APK installs and cold-starts the same way (`am start -W` `Status: ok`), signing check OK.
  **Alignment questions:**
  - The shell on your Pixel (screenshot + live): the mode switcher at the top and the connection strip at the bottom, dark Material 3. Now that you see it, is this the frame you want the keyboard and trackpoint to live in? (This decides where the switcher and the strip sit for every later mode.)
  - [x] P2.1 Theme: Material 3 dark-only `ColorScheme` (no `isSystemInDarkTheme()` branching), `enableEdgeToEdge()` in `MainActivity`.  <!-- status: done -->
  - [x] P2.2 `ui/ModeSwitcher`: a pure `Mode` model (one value in M2) + a composable switcher row; `Scaffold(contentWindowInsets = WindowInsets.safeDrawing)`; a placeholder body for Keyboard & mouse; a placeholder connection strip ("Not connected") as the bottom bar.  <!-- status: done -->
  - [x] P2.3 Unit test for the mode model; ktlint/lint clean.  <!-- status: done -->
  - [x] P2.4 Install on the Pixel (debug, then release), cold-start, capture the uiautomator dump + screenshot into `tmp/`.  <!-- status: done -->
  - [x] verify-auto  <!-- status: done -->
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK" (ktlint + lint warningsAsErrors on the new ui/ files; permission guard OK)
    — evidence: test results: ModeTest tests="4" failures="0"; AppInfoTest tests="1" failures="0"
    — evidence: `grep isSystemInDarkTheme|lightColorScheme app/src/main/java` → only the comment in Theme.kt that forbids it (no call); `enableEdgeToEdge()` in MainActivity, `WindowInsets.safeDrawing` on Scaffold + both bars
  - [x] verify-self  <!-- status: done (runner subagent, 5/5 PASS + 1 CAPTURED) -->
    - [x] O1 gate: `verify-auto.sh` → exit 0; ModeTest tests="4" failures="0" (one mode, KeyboardMouse is the default, restore by name, fallback)
    - [x] O2 debug: `adb install -r` → Success; `am start -W` → "Status: ok / LaunchState: COLD / TotalTime: 421"; FATAL count 0. (The first start right after the install landed WARM on systemui's package-update screen; a clean force-stop + start was COLD into our activity.)
    - [x] O3 safe area y 121–2337 (statusBars [0,0][1080,121], navigationBars [0,2337][1080,2400]): "Keyboard & mouse" [391,175][757,237], "Not connected" [42,2243][1038,2305], placeholder [97,1214][983,1286]; no app node outside it (the root/decor containers span the screen by design)
    - [x] O4 dark: `tmp/vs-p2-shell.png` luma 18/255 at the centre, 38/255 at all four corners
    - [x] O5 release: assembleRelease OK; signing → "pinned release key (63b6f0104e02…) OK"; install Success; cold start "Status: ok / LaunchState: COLD / TotalTime: 151"; FATAL 0
    - [x] align: the shell frame (switcher top, strip bottom, dark M3): is this the frame the keyboard and trackpoint should live in? — evidence: `tmp/vs-p2-shell.png`; the debug app is live in the foreground on the Pixel
  - [x] verify-human  <!-- status: done (operator approved, 2026-12-09) -->
    - [x] P2.verify-human.1: the shell frame on the Pixel (switcher top, strip bottom, dark M3): is this the frame the keyboard and trackpoint should live in? — operator: "good"  <!-- status: done -->
  - [x] verify-codify  <!-- status: done -->
    Test scope: full — last phase
    — added: `scripts/check-ui-safe-area.sh` (an on-device layout guard: every text-bearing or clickable app node inside the safe area read from `dumpsys window`; expected texts on screen; refuses a locked phone with exit 2; `--from-files` for offline checks). It's reusable by WP4/WP5 ("no key or nub under the bars"). Live on the Pixel: "checked 3 node(s) of com.claudesk.companion.debug against safe area y 121-2337 … OK".
    — added: `scripts/test-check-ui-safe-area.sh` (10 fixture cases: inside passes; under the status bar, over the navigation bar, an unlabelled clickable, and a missing text all fail; edges pass; other packages are ignored; app absent; bad dump / usage → 2), wired into `probes/test-check-probes.sh`
    — added to `scripts/test-verify-auto.sh`: dark only (no `lightColorScheme`/`isSystemInDarkTheme` outside comments; a mutation is caught), `enableEdgeToEdge()`, `contentWindowInsets = WindowInsets.safeDrawing`
    — the Mode model was already covered by `ModeTest` (4 cases): not duplicated
    — evidence: verify-auto.sh → exit 0; test-check-probes.sh → "54 passed, 0 failed"; test-verify-auto.sh → "25 passed"; test-check-ui-safe-area.sh → "10 passed"; check-probes.sh → OK

## Current Node
- **Path:** Feature > done (archived)
- **Active scope:** finalize (review-quality done: 0 CRITICAL, 2 MAJOR + 3 MINOR auto-backlogged)
- **Blocked:** none
- **Unvisited:** none
- **Open discoveries:** 5 code-quality findings (backlog-quality-findings.md § m2-wp1-app-scaffold)

## Code-Quality Review

## Code-Quality Review — m2-wp1-app-scaffold (ship 21378af, 2026-12-09)

### Strengths
- Release signing fails loudly: `app/build.gradle.kts:37` always attaches the release config, read only from `CLAUDESK_RELEASE_*` Gradle properties, so a missing property breaks `assembleRelease` instead of producing an unsigned or debug-signed APK. The `.debug` suffix keeps debug installs from replacing the release app.
- The comments explain why, not what (compileSdk 37.2, the disabled lint nags, the safe-area guard skipping containers).
- `scripts/check-ui-safe-area.sh` is a well-built reusable tool: clear exit codes, it refuses a locked phone, `--from-files` makes it testable, and it has a 10-case self-test.
- The guard fixes landed before the gate depended on them (fixture 4i was already failing on the live docs).
- `scripts/test-verify-auto.sh` pins security settings the APK-level guard can't see, and was mutation-checked.

### Issues
**CRITICAL**
- (none)

**MAJOR**
- [scripts/verify-auto.sh:15-18, probes/test-check-probes.sh:174-175] The gate doesn't run the self-tests for its own guards. `test-verify-auto.sh`, `test-check-ui-safe-area.sh` and `test-check-manifest-permissions.sh` run only inside the M1 probe self-test runner. CLAUDE.md says to run only `verify-auto.sh`, so nothing on the normal path notices the gate being weakened. → SURFACE-2026-12-09-QUALITY-GATE-SKIPS-GUARD-SELFTESTS
- [CLAUDE.md:18, :53, :76-80; arch.md:23] The docs aren't updated for the `.debug` package id or the new `scripts/check-ui-safe-area.sh` guard. Both live only in the WIP build notes, so a later session could launch the stale release build by the documented id. → SURFACE-2026-12-09-QUALITY-DOCS-DEBUG-ID-AND-SAFE-AREA-GUARD

**MINOR**
- [scripts/check-ui-safe-area.sh:58-64, :78] Only the top and bottom insets are checked; side insets (cutout or nav bar in landscape, side gesture zones) and `rotation` are ignored. → SURFACE-2026-12-09-QUALITY-SAFE-AREA-SIDE-INSETS
- [scripts/check-ui-safe-area.sh:26, :53, :78] A node without `bounds` crashes with exit 1 (should be 2); with several adb devices attached it reports "adb: no device". → SURFACE-2026-12-09-QUALITY-SAFE-AREA-EXIT-CONTRACT
- [ui/Mode.kt:17] `Mode.fromName` has no production caller (only `ModeTest`); it's a speculative hook for the DataStore "last mode" setting. → SURFACE-2026-12-09-QUALITY-MODE-FROMNAME-UNUSED

### Assessment
The scaffold is well built and adds little debt. The Gradle setup is minimal and pinned; the security settings are each put in place and pinned by a structural check; the Compose shell is small and clear. The weakness is where the new pieces are hooked up: the self-tests hang off an M1 probe runner instead of the gate people are told to run, and the debug package id and the reusable safe-area guard live only in a WIP about to be archived, not in CLAUDE.md. Both fixes are cheap.

### If you disagree
Edit this section and mark a finding `[DISMISSED]` before `feature-finalize` archives the WIP.

## Build notes (Phase 1, 2026-12-09)
- **Pins:** the plan said "resolve the newest stable patch versions". The M1 harness had already proven **AGP 9.5.3 / Kotlin 2.4.21 / Compose BOM 2026.12.00** (newer than research's 2026.08.00) and the Gradle 9.9.3 wrapper on this machine, so those were reused; the wrapper was restored byte-exact from tag `m1-probe-harness`. New: ktlint-gradle 15.0.0, JUnit 5.14.5 (kept on 5.x to match the docs; 6.1.3 exists), kotlin-test-junit5 2.4.21, activity-compose 1.13.0. compileSdk is `release(37) { minorApiLevel = 2 }`: BOM 2026.12 needs 37.1+ (a harness finding).
- **Debug is `com.claudesk.companion.debug`** (an `applicationIdSuffix`). It's a separate app from the release build, so a debug install never collides with the release app, whose key must never change. The Phase 1/2 outcomes were adjusted to name the debug package.
- **Lint:** `warningsAsErrors`, with three version-nag checks disabled (`GradleDependency`, `AndroidGradlePluginVersion`, `NewerVersionAvailable`), so the gate can't go red overnight because a new library was published. The first gate run failed on `MissingApplicationIcon` (the gate working); the fix is a vector adaptive icon (a key grid + a red TrackPoint dot, with a monochrome layer).
- **Fixture 4i** was failing on the live docs before the fix. This cycle's arch.md gained a `## Revision` section after `## Open decisions`, which is exactly the break the finding predicted.
- **Release APK:** not minified (no R8) yet. Fine for M2; revisit if size matters (debug is ~33 MB, mostly Compose).
- `runtimes.md` gains `./scripts/verify-auto.sh` (53s cold).

## Build notes (Phase 2, 2026-12-09)
- **The Pixel was locked behind a secure keyguard:** the first dump showed the lock screen (the app had launched behind it). The operator unlocked it once (the test phone stays awake while plugged in). If a later on-device check meets the keyguard again, `dumpsys window | grep isKeyguardShowing` tells you before you trust a dump.
- **The first on-device look caught a wrapping label:** the one-segment switcher wrapped "Keyboard & / mouse" onto two lines. It's now a full-width `SingleChoiceSegmentedButtonRow` with single-line labels, so M4/M6 segments will share the width evenly.
- Insets on the Pixel 8a (1080×2400): status bar/cutout 0–121, mandatory top gesture 0–153, navigation bar 2337–2400, side gestures 78 px. Shell bounds: the switcher label at 175–237, the strip text at 2243–2305.
- The debug and release builds are both installed side by side (`com.claudesk.companion.debug` / `com.claudesk.companion`).

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->

## Retrospect
- **What changed in our understanding:**
  - The M1 harness had already proven a newer toolchain (AGP 9.5.3, Kotlin 2.4.21, Compose BOM 2026.12.00) than research found online (BOM 2026.08), so our own archived code was the better version source.
  - The Pixel's secure keyguard silently turns a `uiautomator dump` into a dump of the lock screen.
- **Assumptions that held:**
  - AGP 9's built-in Kotlin with ktlint-gradle 15 and plain JUnit 5 (`useJUnitPlatform`) worked first time with no third-party Android test plugin.
  - The permission guard catches INTERNET end to end through the gate.
  - `safeDrawing` insets keep the shell off the system bars on API 37.
- **Assumptions that were wrong:**
  - Fixture 4i's fragility wasn't hypothetical: this cycle's own arch revision had already broken it.
  - "Every node inside the safe area" needed a definition, because edge-to-edge containers legitimately span the screen.
  - A one-segment switcher wrapped its label. Only the on-device look caught it.
- **Approach delta:**
  - Gained a debug `applicationIdSuffix`, an adaptive icon (lint's MissingApplicationIcon), three disabled version-nag lint checks, and a reusable `check-ui-safe-area.sh` with a self-test (codified from the verify-self procedure for WP4/WP5).
  - One physical step from the operator: unlocking the phone.

## Closure
> **Feature complete:** M2 WP1 (app scaffold, verify gate and UI shell) has shipped. The product app now builds on the M2 toolchain behind a single verify gate, release-signs with the pinned key, and shows the dark, edge-to-edge shell with the mode switcher on the Pixel. To see it: `zsh -lc './scripts/verify-auto.sh'`, then open "Claudesk Companion" (debug) on the Pixel.

Requester = operator: closure notice for self-record.
