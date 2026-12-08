---
drive_mode: autopilot
---

# Feature: WP3: Android toolchain, probe harness and release signing key

**Workflow:** feature
**State:** Completed 2026-12-08 (ship df59a1f; finalize archived)
**Created:** 2026-12-08
**WBS:** Milestone 1 → WP3 (`workflow-system/product/wbs.md`)

## Problem Statement
Milestone 1 still needs an Android build path. WP4's capability checks (StrongBox, biometric class, on-device speech, HID from our own code) can only be answered by code that calls those APIs, and nothing can be built on this host yet. The 2026-12-08 host survey found: no usable JDK (`/usr/bin/java` is the macOS stub; Homebrew's keg-only `openjdk` 26 is installed but not on `PATH` or `java_home`), no Android SDK or command-line tools, no `ANDROID_HOME`, no `~/.gradle/`. `adb` 37.0.1 is present but lists no device. WP3 proves the arch "Dev Environment" toolchain end to end. It stands up a **throwaway probe harness** in `probes/harness/` (never shipped; archived or deleted at WP5.4) and creates the operator's **release signing key**, which must never be lost or rotated. No product code is written. There are no 3rd-party API dependencies: only the Android SDK, Gradle and Homebrew, which are the toolchain under test.

**Plan-level decisions** (each can be overridden at verify-human):
- **JDK: Temurin LTS via Homebrew cask (`temurin@21`), not the keg-only `openjdk` 26.** A JDK newer than what the current Gradle/AGP/Kotlin officially run on is a known source of opaque build failures. 21 is the long-supported baseline for AGP 8/9 and Gradle 8/9. If at build time the current stable AGP requires a newer JDK, take the newest LTS it supports and record why. The brew `openjdk` 26 is left alone (not uninstalled).
- **SDK: Homebrew cask `android-commandlinetools`, not Android Studio.** It is CLI-only and agent-drivable. `ANDROID_HOME` is set in `~/.zprofile` (a declared change outside the repo, which arch "Dev Environment" calls for). The packages are `platform-tools`, `platforms;android-<current stable>` and `build-tools;<matching>`. The brew `android-platform-tools` `adb` stays the one on `PATH` (CLAUDE.md names `/opt/homebrew/bin/adb`).
- **The harness's application id is `com.claudesk.companion.probe`** (debug: `…probe.debug` via `applicationIdSuffix`). It must never collide with the product's `com.claudesk.companion`, and the debug and release harness builds can be installed side by side without a signature-mismatch uninstall.
- **The harness requests no permissions in WP3.** WP4 adds the Bluetooth, mic and biometric ones as it needs them. The merged manifest is checked for `INTERNET` (forbidden) from the start, so libraries can't add it unnoticed.
- **The hygiene scan must skip gitignored build output.** `probes/check-probes.sh` greps all of `probes/`. Gradle output (`build/`, `.gradle/`, `.kotlin/`) and `local.properties` contain absolute paths with the account name, so without the exclusion the scan fails as soon as the harness builds. P2.1 adds the exclusion (with a self-test case). The wider scope finding (SURFACE-2026-12-07-QUALITY-HYGIENE-SCAN-SCOPE) stays a separate backlog item and is not folded in here.
- **[Operator 2026-12-08] WP3 runs on the `<oneplus>`, not the Pixel.** WP3 proves the toolchain and the harness, and any Android 12+ phone does that. WP4's capability probes must still run on the Pixel (the target device), so connecting the Pixel over adb (USB + Wi-Fi) moves to the start of WP4. Where the outcomes below say "the Pixel", read `<oneplus>`. The one extra check was its Android version. _[Superseded 2026-12-08: it runs Android 9, so the harness minSdk is 28; see the next decision.]_
- **[Operator 2026-12-08] The `<oneplus>` is a OnePlus 3 on Android 9 (API 28, patch 2019-10), and it will be the main testing device. The harness's minSdk is 28** (the product's stays 31 per arch). This supersedes the minSdk 31 in Phase 2's outcome. WP4's API 30/31 calls go behind `Build.VERSION.SDK_INT` checks. The product-minSdk question is logged for arch (SURFACE-2026-12-08-ARCH-MINSDK-VS-ONEPLUS-TEST-DEVICE) and decided at WP5 with WP4 evidence. Wi-Fi adb on Android 9 uses the legacy `adb tcpip 5555` + `adb connect` route; the "Wireless debugging" toggle and `adb pair` need Android 11+.
- **The operator types the signing-key passwords; the agent never sees or chooses them.** The operator runs `keytool` interactively in their own terminal and fills the password values in `~/.gradle/gradle.properties` themselves. The agent writes only the property *names* and the Gradle `signingConfig` that reads them. Passwords never appear in the transcript, the repo or a log. Only the certificate's SHA-256 fingerprint, which is public, is recorded.

## Work Tree

- [x] Phase 1: Host toolchain + Pixel over adb (WBS 3.1, 3.2)  <!-- done 2026-12-08 on the <oneplus> (Android 9): JDK 21 + SDK 37 installed, adb over USB + Wi-Fi (legacy tcpip) -->
  **Observable outcomes:**
  - CLI: `/usr/libexec/java_home -v 21` exits 0, and `"$(/usr/libexec/java_home -v 21)/bin/java" -version` reports a Temurin 21.x runtime (or the newer LTS P1.1 records with a reason).
  - CLI: in a fresh login shell (`zsh -lc`), `echo $ANDROID_HOME` prints a non-empty path that exists, and `sdkmanager --list_installed` lists `platform-tools`, one `platforms;android-<N>` and one `build-tools;<ver>`, all exiting 0.
  - CLI: `zsh -lc 'command -v adb'` prints `/opt/homebrew/bin/adb`. One `adb` stays first on `PATH`, so the SDK's copy doesn't shadow it.
  - CLI: `adb devices -l` lists the Pixel as `device` (not `unauthorized`) over **USB**, and in a separate check over **Wi-Fi** (an `adb-…._adb-tls-connect._tcp` or `ip:port` serial). `adb -s <serial> shell getprop ro.product.model` prints `Pixel 8a` both ways.
    _[Amended 2026-12-08, operator: the device is the `<oneplus>`. `ro.product.manufacturer` is OnePlus and `ro.build.version.sdk` is 28 (Android 9; harness minSdk 28), both ways. The Pixel adb check moves to WP4.]_
  - CLI: `probes/check-probes.sh` exits 0, and `probes.md` §Environment's `**Toolchain:**` line holds the exact JDK, command-line tools, platform, build-tools and platform-tools versions, not the `_recorded in WP3.1_` stub.
  **Alignment questions:**
  - none (the version picks are recorded with reasons; the Pixel's debugging toggles are a physical step, not a judgement)
  - [x] P1.1 Install the JDK: `brew install --cask temurin@21` (check the current AGP's JDK requirement first). Confirm via `java_home -v 21`.  <!-- done 2026-12-08: DEVIATION: the temurin@21 cask is a .pkg needing sudo, so used Homebrew `openjdk@21` 21.0.13.1 (same OpenJDK 21, no sudo), registered with java_home by a user-level symlink ~/Library/Java/JavaVirtualMachines/openjdk-21.jdk; `java_home -v 21` → exit 0 -->
  - [x] P1.2 Install the SDK: `brew install --cask android-commandlinetools`; accept licenses (`yes | sdkmanager --licenses`); `sdkmanager "platforms;android-<N>" "build-tools;<ver>" "platform-tools"` with N = current stable compileSdk. Add `ANDROID_HOME` (and `JAVA_HOME` pinned to the chosen JDK) to `~/.zprofile` (declared change outside the repo). Keep `/opt/homebrew/bin/adb` first on `PATH`.  <!-- done 2026-12-08: cmdline-tools 22.0 (cask build 15859902; sdkmanager prints a deprecation notice pointing at the new `android sdk` CLI, still works); platforms;android-37.0 r2, build-tools;37.0.0, platform-tools 37.0.3 in $ANDROID_HOME=/opt/homebrew/share/android-commandlinetools; ~/.zprofile appended (JAVA_HOME via java_home -v 21, ANDROID_HOME; no PATH change needed: the cask links sdkmanager/apkanalyzer into /opt/homebrew/bin); zsh -lc → adb=/opt/homebrew/bin/adb; backup of the old ~/.zprofile in the session scratchpad -->
  - [x] P1.3 Pixel over USB: the operator plugs in the Pixel (developer options + USB debugging on) and taps **Allow** on the RSA prompt. The agent confirms `adb devices -l`.  <!-- done 2026-12-08 on the <oneplus>: `adb devices -l` → `device usb:… model:ONEPLUS_A3000 device:OnePlus3T`; manufacturer OnePlus, Android 9, sdk 28, patch 2019-10-01 -->
  - [x] P1.4 Pixel over Wi-Fi: the operator opens Developer options → Wireless debugging → "Pair device with pairing code" and reads out the code + port. The agent runs `adb pair` / `adb connect` and confirms with the USB cable unplugged.  <!-- done 2026-12-08 on the <oneplus>, legacy route (Android 9 has no Wireless debugging): `adb tcpip 5555` over USB, `adb connect <ip>:5555` → `device`, `adb -s <ip>:5555 shell getprop ro.build.version.sdk` → 28 over the TCP transport. The port stays open on the LAN until the phone reboots or `adb usb`. Closed at finalize 2026-12-08: `adb usb` → reconnect refused, service.adb.tcp.port=0. Gotcha: `adb shell` inside a heredoc script eats the script's stdin, so use </dev/null -->
  - [x] P1.5 Record the exact versions in `probes.md` §Environment (no host or device names).  <!-- done 2026-12-08: §Environment Toolchain + Test phone lines; check-probes.sh exit 0 (7 runtime names: 5 BT devices + host/account names minus allow-listed stock models) -->
  - [x] verify-auto  <!-- done 2026-12-08 -->
    — evidence: `zsh -n ~/.zprofile` → exit 0
    — evidence: `zsh -lc` login shell → `$ANDROID_HOME` exists, `$JAVA_HOME/bin/java -version` → openjdk 21.0.13.1, `command -v adb` → /opt/homebrew/bin/adb; exit 0
    — evidence: `probes/check-probes.sh` → exit 0, OK
    — evidence: `probes/test-check-probes.sh` → exit 0, 12 passed, 0 failed
  - [x] verify-self  <!-- done 2026-12-08 (runner subagent): 5/5 PASS, no state changed; no integration boundary (host toolchain + docs only) -->
    - [x] O1 JDK 21  — evidence: `java_home -v 21` → exit 0, Homebrew openjdk@21 home; `java -version` → openjdk 21.0.13.1 (Homebrew build)
    - [x] O2 ANDROID_HOME + sdkmanager  — evidence: `zsh -lc` → ANDROID_HOME=/opt/homebrew/share/android-commandlinetools (exists); `sdkmanager --list_installed` → exit 0: build-tools;37.0.0, platform-tools 37.0.3, platforms;android-37.0 r2
    - [x] O3 adb on PATH  — evidence: `zsh -lc 'which -a adb'` → only /opt/homebrew/bin/adb (37.0.1)
    - [x] O4 device over USB + Wi-Fi  — evidence: `adb devices -l` → `<oneplus-serial> device … ONEPLUS_A3000` and `<ip>:5555 device … ONEPLUS_A3000`; getprop manufacturer/sdk → OnePlus/28 on both serials
    - [x] O5 check-probes + versions  — evidence: `probes/check-probes.sh` → exit 0; probes.md §Environment versions match host (`sdkmanager --version` 22.0, cask 15859902, brew android-platform-tools 37.0.1)
  - [x] verify-human  <!-- done 2026-12-08 — zero admissible leaves (F11); autopilot; digest printed; device + harness minSdk decided by the operator in-session -->
  - [x] verify-codify  <!-- done 2026-12-08: no integration boundary (host toolchain + probe notes only). New `wp3-p1` structure check in probes/check-probes.sh (recorded Toolchain line, JDK, SDK packages, adb USB+Wi-Fi transport, test-phone Android/API line) + self-test case 4b (toolchain line reverted to the stub → exit 1); `wp3-p1` appended to probes/completed-phases. Host-install state itself (JDK, SDK) isn't codified as a repo test: it's machine state, and Phase 2's Gradle build exercises it on every run. -->
    Test scope: full — suite not long (no runtime data; the probe suite runs in seconds)
    — evidence: `shellcheck probes/check-probes.sh probes/test-check-probes.sh` → exit 0
    — evidence: `probes/check-probes.sh` (now enforces wp3-p1) → exit 0, OK
    — evidence: `probes/test-check-probes.sh` → 13 passed, 0 failed

- [x] Phase 2: Probe harness builds, installs and logs (WBS 3.3, 3.5)  <!-- done 2026-12-08: harness builds via the wrapper, installs and logs on the <oneplus>; no INTERNET; permission guard added -->
  **Observable outcomes:**
  - CLI: `cd probes/harness && ./gradlew assembleDebug` exits 0 using the checked-in wrapper (`gradlew`, `gradle/wrapper/gradle-wrapper.{jar,properties}`) and a version catalog (`gradle/libs.versions.toml`); `minSdk = 31`, Kotlin + Compose (Material 3, dark only).
  - CLI (state-changing, the Pixel: installs the debug harness app): `./gradlew installDebug` exits 0. `adb shell am start -W -n com.claudesk.companion.probe.debug/com.claudesk.companion.probe.MainActivity` reports `Status: ok`. Within 5 s, `adb logcat -d -s Companion:*` contains a harness start line (`Companion: harness started` + app version + `Build.VERSION.SDK_INT`).
  - CLI: the debug APK's merged manifest (`apkanalyzer manifest permissions` or `aapt2 dump permissions`) lists **no** `android.permission.INTERNET`. Any permission it does list is recorded in `probes.md` §WP3.
  - CLI: `probes/check-probes.sh` exits 0 *after* a build (so `probes/harness/build/` and `.gradle/` exist), and `probes/test-check-probes.sh` exits 0, including a new case: a planted name inside a `build/` dir is ignored, while the same name in a tracked harness source file is caught.
  - CLI: `git status --porcelain probes/harness` shows no `build/`, `.gradle/`, `.kotlin/` or `local.properties` paths (all gitignored).
  - CLI: `runtimes.md` exists in the canonical runtime-registry shape with an entry for the cold first `./gradlew assembleDebug` (Last, Use timeout, History).
  **Alignment questions:**
  - The harness on the Pixel: the agent sends a screenshot (`adb exec-out screencap -p` → `tmp/`, opened with `open`). Is a dark, mostly empty "Companion probe harness" screen the right starting point for WP4's capability screens? (low stakes: the harness is throwaway)
  - [x] P2.1 Make `probes/check-probes.sh` skip gitignored build output (`build/`, `.gradle/`, `.kotlin/`, `local.properties`) and add the self-test case to `probes/test-check-probes.sh`.  <!-- done 2026-12-08: grep --exclude-dir=build/.gradle/.kotlin --exclude=local.properties, and -I (binary files: the first real build showed gradle-wrapper.jar surfacing as "Binary file <path-with-account> matches"); self-test 2b: build output, local.properties and a name-bearing binary skipped, the name in tracked harness source caught. Mutation check: dropping -I fails the test -->
  - [x] P2.2 Generate the harness by hand under `probes/harness/`: `settings.gradle.kts`, root + `:app` `build.gradle.kts`, `gradle/libs.versions.toml` (current stable AGP, Kotlin, Compose BOM), wrapper (current stable Gradle; generated via a one-off `gradle wrapper` from Homebrew or the distribution zip), `MainActivity` with a dark M3 theme and a `Log.i("Companion", …)` start line. Its own `.gitignore` is not needed (the root one covers it).  <!-- done 2026-12-08: AGP 9.5.3 (built-in Kotlin), Kotlin Compose plugin 2.4.21, Compose BOM 2026.12.00, activity-compose 1.13.0, Gradle 9.9.3 wrapper (generated from a sha256-verified distribution in the scratchpad, distributionSha256Sum pinned). minSdk 28 (operator), targetSdk 37, compileSdk 37.2 via `release(37) { minorApiLevel = 2 }` (Compose 2026.12 needs 37.1+), buildToolsVersion 37.0.0 -->
  - [x] P2.3 First cold `./gradlew assembleDebug` with an explicit long timeout (Rule 1 estimate: no registry yet; it downloads Gradle + dependencies). Record the wall-clock time in a new `runtimes.md`.  <!-- done 2026-12-08: cold 144s (43s wrapper/plugins + 101s first build, which failed the AAR-metadata compileSdk check after downloading everything); after the compileSdk fix, 20s warm → BUILD SUCCESSFUL. runtimes.md created (Use timeout 276000) -->
  - [x] P2.4 `installDebug`, launch, read logcat; check merged-manifest permissions; add a `## WP3: Environment and probe harness` section to `probes.md` (harness id, build and run evidence, permissions).  <!-- done 2026-12-08: installDebug → Installed on 1 device; am start -W → Status: ok, TotalTime 1234; logcat → `I Companion: harness started version=0.1-probe id=com.claudesk.companion.probe.debug sdk=28`; permissions → only …DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION, no INTERNET; screenshot tmp/wp3-harness-debug.png. State change beyond the plan: stay-awake while plugged in on the test phone (am start -W hangs while it's asleep behind the lock screen). Kept by the operator. Final value `settings put global stay_on_while_plugged_in 3` (AC+USB, set in P3.3); undo with value 0 -->
  - [x] verify-auto  <!-- done 2026-12-08 -->
    — evidence: `shellcheck probes/check-probes.sh probes/test-check-probes.sh` → exit 0
    — evidence: `cd probes/harness && ./gradlew assembleDebug lintDebug` → exit 0; lint 0 errors, 3 warnings, all accepted for the throwaway harness: NewerVersionAvailable (Kotlin 2.5.0, deliberately not taken), DataExtractionRules (allowBackup deprecated on 12+; the product already must add dataExtractionRules per arch Security model #4), MissingApplicationIcon
    — evidence: `probes/test-check-probes.sh` → 15 passed, 0 failed
    — evidence: `probes/check-probes.sh` → exit 0, OK (after a build: build/, .gradle/, .kotlin/ and the wrapper jar present)
  - [x] verify-self  <!-- done 2026-12-08 (runner subagent): 6/6 PASS + 1 CAPTURED. Integration boundary: P2.1 modified the existing CLI probes/check-probes.sh, and its consuming surface (the command itself, after a real build) was driven in O4 -->
    - [x] O1 assembleDebug via wrapper + catalog  — evidence: `./gradlew assembleDebug` → exit 0, BUILD SUCCESSFUL (warm); app/build.gradle.kts:19 `minSdk = 28` (amended); MainActivity.kt:32 `darkColorScheme()`, no light branch
    - [x] O2 installDebug + launch + logcat  — evidence: installDebug → `Installed on 1 device`; `am start -W` → Status: ok, TotalTime 2180; logcat → `I Companion: harness started version=0.1-probe id=com.claudesk.companion.probe.debug sdk=28`
    - [x] O3 no INTERNET  — evidence: aapt2 + apkanalyzer → only `…probe.debug.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`; recorded in probes.md §WP3
    - [x] O4 check-probes after build (consuming surface) + self-test  — evidence: `probes/check-probes.sh` → exit 0 with app/build/ + .gradle/ present; `probes/test-check-probes.sh` → 15 passed, incl. build-output-skipped + tracked-source-caught
    - [x] O5 build output gitignored  — evidence: `git status --porcelain --untracked-files=all probes/harness` → 11 source/wrapper paths, 0 build/.gradle/.kotlin/local.properties
    - [x] O6 runtimes.md entry  — evidence: shape: runtime-registry; Last 144s (cold), Use timeout 276000 (= ceil(144*1.5+60)*1000), History
    - [x] align: harness screen as WP4's starting point  — evidence: tmp/wp3-harness-verify.png (1080×1920): dark screen, title "Companion probe harness", "Milestone 1 throwaway. WP4 adds capability screens here.", "Android API 28 · 0.1-probe"
    - Runner note: the phone's model `ONEPLUS A3000` is a **OnePlus 3**, not a 3T (the firmware codename `OnePlus3T` misled the agent); corrected in probes.md, the WIP and the backlog.
  - [x] verify-human  <!-- done 2026-12-08 (F13) -->
    - [x] P2.verify-human.1: harness screen (tmp/wp3-harness-verify.png) as WP4's starting point — operator: ok
    - [x] P2.verify-human.2: (decision) keep the test phone on `svc power stayon usb`, or revert — operator: keep it awake while on USB
  - [x] verify-codify  <!-- done 2026-12-08: integration boundary = probes/check-probes.sh (consuming surface), pinned by self-test 2b (build output, local.properties and a name-bearing binary skipped; tracked harness source caught). New: probes/harness/check-permissions.sh (aapt2-based merged-manifest guard: INTERNET always fails, else CLAUDE.md M1–4 allowlist + the APK's own DYNAMIC_RECEIVER permission) + 4 self-test cases; `wp3-p2` structure check (WP3 section, Harness, Build and run, identity line, No INTERNET, start log line, Gradle/AGP/Kotlin versions); `wp3-p2` appended to probes/completed-phases -->
    Test scope: full — suite not long (runtimes.md: harness assembleDebug warm ~20s; probe scripts run in seconds)
    — evidence: `shellcheck` on check-probes.sh, test-check-probes.sh, harness/check-permissions.sh → exit 0
    — evidence: `cd probes/harness && ./gradlew assembleDebug lintDebug` → exit 0
    — evidence: `probes/harness/check-permissions.sh` → exit 0, "checked 1 requested permission(s) for com.claudesk.companion.probe.debug"
    — evidence: `probes/check-probes.sh` (now enforces wp3-p1 + wp3-p2) → exit 0
    — evidence: `probes/test-check-probes.sh` → 19 passed, 0 failed

- [x] Phase 3: Release signing key + a release-signed install (WBS 3.4)  <!-- done 2026-12-08: operator key (PKCS12, ~/Keys, backed up), release harness signed + pinned, installed on the <oneplus> next to debug -->
  **Relevance check (before Phase 3):**
  - Requester still needs this: yes, the release key is a WBS 3.4 deliverable, and the product needs it from M2
  - Requirements unchanged: yes, except the device is the `<oneplus>` (operator, already recorded)
  - Solution still feasible: yes, the JDK keytool and AGP signingConfig are both present
  - No superior alternative discovered: yes
  **Verdict:** proceed
  **Observable outcomes:**
  - CLI: the keystore file named by `~/.gradle/gradle.properties` exists **outside** the repo (`git -C <repo> ls-files --error-unmatch <path>` fails, and the path is not under the repo root), and `keytool -list -keystore <path>` shows one `PrivateKeyEntry` (the operator types the store password; the agent reads only the entry type and the SHA-256 fingerprint).
  - CLI: `~/.gradle/gradle.properties` defines the four signing property names (store file, store password, key alias, key password) and `grep -c` finds none of them in any tracked repo file except as *names* in `probes/harness/app/build.gradle.kts`. The values never appear in `git grep`.
  - CLI: `cd probes/harness && ./gradlew assembleRelease` exits 0. `apksigner verify --print-certs` on the release APK exits 0, and its SHA-256 matches the keystore's fingerprint from `keytool`.
  - CLI (state-changing, the Pixel: installs the release harness next to the debug one): `adb install -r <release apk>` exits 0 (`Success`). `adb shell pm list packages com.claudesk.companion.probe` lists both `…probe` and `…probe.debug`. Launching `…probe` writes the logcat start line. Any developer-verification prompt or `pm install` warning is recorded (feeds WP4.5).
  - CLI: `probes/check-probes.sh` exits 0, and `probes.md` §WP3 records the release-signing evidence (cert SHA-256, validity end date, keystore type) and **no** paths containing the account name and no passwords.
  **Alignment questions:**
  - (decision) Keystore location and backup: proposed `~/Keys/claudesk-companion-release.jks` (outside every repo, not iCloud-synced by default), plus a copy of the file and both passwords in the operator's password manager. Is that where you want it, and is the backup done? (A lost key means uninstalling the product later, which wipes the stored password and pairing.)
  - (decision) Validity and identity: proposed 10 000 days (about 27 years), RSA 4096, a minimal DN (`CN=Claudesk Companion`) with no personal or organisational names. OK?
  - [x] P3.1 Write the operator's step card (`probes/wp3/signing-key-steps.md`): the exact `keytool -genkeypair` command (interactive passwords), where to put the file, the four `~/.gradle/gradle.properties` lines with placeholder values to fill in, and the backup step. Open it for the operator with `open`.  <!-- done 2026-12-08: one zsh paste block (keytool PKCS12 at ~/Keys/claudesk-companion-release.p12, chmod 700/600; `read -rs` writes the 4 properties so no editor and no echo); `.p12` instead of the plan's `.jks` because the JDK default store type is PKCS12, where key password = store password (one password); the snippet parses (`zsh -n`); check-probes OK -->
  - [x] P3.2 Operator runs the steps in their own terminal (or as a `! keytool …` line) and fills in `gradle.properties`.  <!-- done 2026-12-08: the operator ran the block in Terminal.app; keystore stored; "done". Agent check (no secret printed): ~/Keys 700, keystore 600, gradle.properties 600; 4 properties each defined once and non-empty; store == key password; keystore outside the repo and untracked; `keytool -list -storepass:env` (password read from gradle.properties) → PKCS12, 1 PrivateKeyEntry, CN=Claudesk Companion, RSA 4096, valid to 2054-04-25, SHA-256 63:B6:…:DF:CD. Backup in the password manager: operator to confirm at verify-human -->
  - [x] P3.3 Add a `release` `signingConfig` to the harness that reads the four properties (and fails clearly if they are missing, rather than silently producing an unsigned APK). Build `assembleRelease`, verify it with `apksigner`, install it, launch it.  <!-- done 2026-12-08: assembleRelease → exit 0; apksigner → Verifies (v2), 1 signer, SHA-256 63b6f010…19dfcd = keystore; check-permissions on the release APK → OK; adb install -r → Success (no developer-verification prompt); pm list → both …probe and …probe.debug; launch → Status: ok, logcat start line with id=com.claudesk.companion.probe; flags not DEBUGGABLE. Stay-awake fix: the phone reports the Mac's USB-C as AC (mPlugType=1), so value 2 (USB) never applied; set stay_on_while_plugged_in=3 (AC+USB) to honour the operator's 'keep awake while plugged in'. Earlier: signingConfig added (CLAUDESK_RELEASE_STORE_FILE / _STORE_PASSWORD / _KEY_ALIAS / _KEY_PASSWORD via providers.gradleProperty, always attached to release); sad path checked before the key existed: assembleRelease → exit 1 at :app:validateSigningRelease "Keystore file not set for signing config release", no APK produced. Build/verify/install waits on P3.2 -->
  - [x] P3.4 Record the evidence in `probes.md` §WP3 (fingerprint, validity, no paths, no secrets).  <!-- done 2026-12-08: probes.md §WP3 "Release signing" (fingerprint, validity, keystore type, wiring, install evidence; only ~-relative paths, no secrets) -->
  - [x] verify-auto  <!-- done 2026-12-08 -->
    — evidence: `cd probes/harness && ./gradlew assembleRelease lintDebug` → exit 0; lint 0 errors, 3 warnings (same accepted three)
    — evidence: secret scan (value read from gradle.properties, never printed): password found in 0 working-tree files (tracked + untracked non-ignored), 0 `git log --all -p` hits, 0 build-output files
    — evidence: `git ls-files | grep -iE '\.(p12|jks|keystore)$'` → 0
    — evidence: `zsh -n` on the step-card snippet → exit 0
    — evidence: `probes/check-probes.sh` → exit 0, OK
  - [x] verify-self  <!-- done 2026-12-08 (runner subagent): 5/5 PASS + 2 CAPTURED; password never printed (keytool -storepass:env). Integration boundary: P3.3 modified the existing harness app/build.gradle.kts; consuming surface `./gradlew assembleRelease` driven in O3 -->
    - [x] O1 keystore outside repo, 1 PrivateKeyEntry  — evidence: `git ls-files --error-unmatch ~/Keys/claudesk-companion-release.p12` → exit 128; keytool → PKCS12, 1 entry, alias claudesk-companion, PrivateKeyEntry, SHA-256 63:B6:…:DF:CD
    - [x] O2 properties defined; no value in repo  — evidence: 4 properties non-empty, gradle.properties 600; names only in probes.md / build.gradle.kts / step card / WIP; `git grep -F <value>` → not found; untracked + working-tree + `git log --all -p` hits → 0
    - [x] O3 assembleRelease + apksigner match (consuming surface)  — evidence: `./gradlew assembleRelease` → exit 0 (UP-TO-DATE, the 09:47 APK); apksigner → Verifies, v2, 1 signer, SHA-256 63b6f010…19dfcd = keytool
    - [x] O4 release install next to debug  — evidence: `adb install -r` → Success (no warning, no developer-verification prompt); pm list → …probe.debug + …probe; am start → Status: ok; logcat start line id=com.claudesk.companion.probe; tmp/wp3-release-harness-launch.png
    - [x] O5 probes.md evidence, no secrets  — evidence: check-probes → OK; §WP3 has PKCS12, validity to 2054-04-25, full SHA-256; account name / /Users/ / password hits in probes.md → 0/0/0
    - [x] align: (decision) location + backup  — evidence: ~/Keys/claudesk-companion-release.p12 (600) in ~/Keys (700, real dir, not a symlink), outside iCloud Drive and Desktop & Documents; backup: operator-only
    - [x] align: (decision) validity + identity  — evidence: Owner = Issuer = CN=Claudesk Companion; valid 2026-12-08 → 2054-04-25; RSA 4096; SHA384withRSA
  - [x] verify-human  <!-- done 2026-12-08 (F13) -->
    - [x] P3.verify-human.1: (decision) keystore location ~/Keys/claudesk-companion-release.p12 + password-manager backup — operator: backed up; location kept
    - [x] P3.verify-human.2: (decision) identity CN=Claudesk Companion, RSA 4096, valid to 2054 — operator: keep
  - [x] verify-codify  <!-- done 2026-12-08: integration boundary = the harness build (`./gradlew assembleRelease`), pinned end to end by probes/harness/check-release-signing.sh (apksigner: exactly 1 signer whose SHA-256 = probes/harness/release-cert.sha256, the public pin) + 4 self-test cases (pinned ok / other key / unverifiable / two signers) + a live rejection of the debug-signed APK; `wp3-p3` structure check (Release signing heading, cert SHA-256 line, backup line, install Success line, and probes.md fingerprint == the pin); `wp3-p3` appended to completed-phases. The missing-properties sad path (validateSigningRelease fails, no APK) was verified live before the key existed; not automated, because it needs an isolated GRADLE_USER_HOME (full re-download) -->
    Test scope: full — last phase
    — evidence: `./gradlew assembleDebug assembleRelease lintDebug` → exit 0
    — evidence: check-permissions on debug + release APKs → OK, OK
    — evidence: `probes/harness/check-release-signing.sh` → OK (63b6f0104e02…); on the debug APK → exit 1 "signed by a different key"
    — evidence: `probes/check-probes.sh` (wp1-p1..p3, wp3-p1..p3) → exit 0
    — evidence: `probes/test-check-probes.sh` → 23 passed, 0 failed
    — evidence: `shellcheck` on all 4 probe scripts → exit 0

## Retrospect
- **What changed in our understanding:**
  - The operator's main test device is a OnePlus 3 on Android 9, not the Pixel. That splits the work: the harness is minSdk 28, and the product's minSdk 31 becomes an open WP5 question.
  - Current Compose (BOM 2026.12) needs compileSdk 37.1+, which AGP 9 expresses as `release(37) { minorApiLevel = 2 }`.
  - Some phones report a Mac's USB-C port as an AC charger, so "stay awake on USB" doesn't hold.
- **Assumptions that held:**
  - The host-based toolchain installs and works end to end without Android Studio.
  - A hand-written Gradle project with a pinned wrapper builds first try, once the compileSdk was fixed.
  - The operator can create the release key without the agent ever seeing the password.
  - The merged manifest stays INTERNET-free.
- **Assumptions that were wrong:**
  - That the Temurin cask installs without sudo (it's a `.pkg`).
  - That the Pixel would be the WP3 device. The OnePlus has no Wireless debugging (Android 11+).
  - That model `ONEPLUS A3000` is a 3T (it's a OnePlus 3; the firmware codename misled us).
  - That `am start -W` returns with the screen off.
  - That `grep -r` output always has `file:line:` shape (binary files print "Binary file … matches").
- **Approach delta:**
  - The JDK came from Homebrew `openjdk@21`, not Temurin.
  - Wi-Fi adb used the legacy `tcpip` route; the Pixel adb setup moved to WP4.
  - The keystore is PKCS12 `.p12`, not `.jks`.
  - Two guards were added beyond the plan: the merged-manifest permission guard and the pinned-signature guard, both with self-tests.
  - The hygiene scan now skips build output and binaries.

## Closure
> **Feature complete:** WP3 (Android toolchain, probe harness and release signing key) has shipped. This Mac can now build, sign and install Android apps: a throwaway harness runs on the OnePlus test phone, and the operator's release key is created, backed up and pinned. To see it in action, run `cd probes/harness && ./gradlew installDebug`; evidence is in `probes.md` §WP3.

Requester = operator — closure notice for self-record.

## Code-Quality Review
<!-- feature-review-quality 2026-12-08, ship df59a1f; drive_mode=autopilot → MAJOR + MINOR auto-backlogged (backlog-quality-findings.md § wp3-android-toolchain-and-harness — 2026-12-08). Dismiss a finding by marking it [DISMISSED] before finalize archives this file. -->

### Strengths
- Release signingConfig always attached and read only from ~/.gradle/gradle.properties, so a missing key fails loudly at validateSigningRelease (verified live).
- Secret handling: no-echo operator prompts, `-storepass:env` checks, only the public fingerprint committed and pinned twice (signing guard + check-probes).
- Both new guards take saved tool output (`--from-dump` / `--from-output`), so the self-test covers pass and fail paths without a device. Plus a mutation check on `-I`.
- Supply chain pinned (wrapper distributionSha256Sum, buildToolsVersion); comments explain the why.

### Issues
**CRITICAL**
- (none)

**MAJOR**
- [probes/harness/check-permissions.sh:53] The parser matches only `^uses-permission:`, so `uses-permission-sdk-23: name='…INTERNET'` slips past the "INTERNET always fails" guard, and M2 will likely copy the gap. → backlog SURFACE-2026-12-08-QUALITY-PERM-GUARD-SDK23
- [.gitignore:30-31] It ignores `*.jks` / `*.keystore` but not `*.p12`, the format actually in use. → backlog SURFACE-2026-12-08-QUALITY-GITIGNORE-P12
- [WIP verify-self O4 + elsewhere] The test phone's real adb serial (a hardware identifier) is in the WIP and in commit df59a1f (local-only, unpushed). → backlog SURFACE-2026-12-08-QUALITY-ADB-SERIAL-IN-WIP. **[REDACTED in place 2026-12-08 at finalize; df59a1f still holds the serial, so rewrite or squash it before any first push.]**

**MINOR**
- [probes/check-probes.sh:103-104] A missing or empty release-cert.sha256 makes `grep -qF ""` pass, so the fingerprint check checks nothing. → backlog
- [probes/check-probes.sh:147-149] `--exclude-dir=build/.gradle/.kotlin` matches directory names, not gitignore; scanning `git ls-files -co --exclude-standard` would match the comment. → backlog
- [WIP] Stale entries: P1.2 left `[ ]` under a `[x]` Phase 1; the API-31 wording at lines 21/33; the old `svc power stayon false` undo. → resolved in place at finalize
- [WIP P1.4] The legacy `adb tcpip 5555` port: no record that it was closed. → closed at finalize (`adb usb`)
- [runtimes.md:9] The 144s figure came from a run that failed the AAR check; the warm ~20s run isn't in History. → backlog

### Assessment
Well built for throwaway M1 work: a small, current Gradle project, and reusable read-only guards with clear exit codes and test seams, which make good seeds for M2's verify-auto. The real debt is in those guards' edges (the sdk-23 permission lines, the empty-pin pass, name-based exclusion) and in the repo safety nets lagging build-time decisions (`.p12` not ignored, a hardware serial in the WIP). Fix these before M2 copies the guards.

## Current Node
- **Path:** Feature > finalize (complete)
- **Active scope:** none (archived)
- **Blocked:** none
- **Unvisited:** none
- **Open discoveries:** SURFACE-2026-12-08-WP4-PIXEL-ADB-SETUP (note-and-continue); SURFACE-2026-12-08-ARCH-MINSDK-VS-ONEPLUS-TEST-DEVICE (deferred to WP5 with WP4 evidence; not blocking WP3)

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->
[SURFACED-2026-12-08] Phase 1 → product:arch: the operator's main test device is the Android 9 `<oneplus>`, but the product's minSdk is 31 and the OnePlus 3 likely lacks StrongBox (stored-password condition 1) → backlog SURFACE-2026-12-08-ARCH-MINSDK-VS-ONEPLUS-TEST-DEVICE
[SURFACED-2026-12-08] Phase 1 → product:wbs (WP4): WP3 ran on the `<oneplus>` (operator), so WP3.2's Pixel adb setup (USB + Wi-Fi) is now WP4's first step → backlog SURFACE-2026-12-08-WP4-PIXEL-ADB-SETUP
