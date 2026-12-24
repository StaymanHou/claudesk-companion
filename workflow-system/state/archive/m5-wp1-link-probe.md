---
drive_mode: autopilot
---

# Feature: M5 WP1 — the link probe (network legs, Keystore TLS, hotspot discovery, code scanner, zh-CN)

**Workflow:** feature
**State:** Completed 2026-12-18 (finalize)
**Created:** 2026-12-18

## Problem Statement
M5's link core (WP4) has to choose its permission requests, leg order, discovery and key storage. Five platform assumptions behind those choices are unverified on the Pixel 8a (API 37, target SDK 37):
1. which legs need the runtime `ACCESS_LOCAL_NETWORK` grant (a missing grant shows up as a **timeout**, not an error, and its effect on 100.64/10 is undocumented);
2. whether a Keystore EC key can do the TLS 1.3 client handshake through Conscrypt, StrongBox vs TEE, and how long it takes;
3. whether Bonjour (`NsdManager`) finds the Mac on the phone's hotspot;
4. whether Google's code scanner keeps `CAMERA` (and anything else unexpected) out of the merged manifest, and how long its module download takes;
5. whether zh-CN is available to the on-device recognizer, and how well it does.

The output is a `probes.md` §M5 WP1 entry with a go / workaround / no-go verdict per question, and arch updated where a verdict changes it. Source: `wbs.md` WP1, `arch.md` → "Milestone 5 design detail" → "Probes first", `research.md` (2026-12-18). 3rd-party pieces: Google's code scanner (Play services) and Tailscale on the phone. **This WP is itself the probe for both.**

**Plan decisions (disclosed):**
- **A separate `probe` build type, not `src/debug`** (deviates from WBS 1.1's wording). The probe needs `INTERNET`, which stays forbidden until WP4. The gate's merged-manifest guard checks the **debug** APK, so putting it in `src/debug` would turn the gate red or need an exemption. A `probe` build type (`initWith(debug)`, id `com.claudesk.companion.probe`, label "Companion PROBE", sources in `app/src/probe/`) keeps the debug and release APKs `INTERNET`-free. It's also a third app on the phone, with its own grants and Keystore, so it never touches the debug or release app's HID service, vault or pairing. The build type is removed in WP4, when `INTERNET` becomes legitimate.
- **zh-CN lives in the debug app's existing `SpeechProbe`** (a `lang` extra), with no new permission. Its result lines carry the recognizer's transcript of **our own TTS fixture**, as M4 WP2 did. The WBS's "counts only" rule concerns the operator's speech, which never enters a probe.
- **Order: everything the agent can do without Tailscale on the phone first** (Phases 1–3), then the operator visit (Phase 4: Tailscale tailnet leg, hotspot, one QR scan), batched into one visit.
- **No Mac focus or typing anywhere.** The Mac-side pieces are a Python listener bound to one address, `dns-sd -R`, and `say -o` (writes a file, activates nothing).

## Work Tree

- [x] Phase 1: The probe app and the Wi-Fi leg — Keystore TLS × `ACCESS_LOCAL_NETWORK`
  **Observable outcomes:**
  - CLI: `./scripts/verify-auto.sh` exits 0. The debug APK's merged manifest is still `INTERNET`-free (the guard runs on it unchanged).
  - CLI: `zsh -lc './gradlew assembleProbe'` exits 0. `scripts/check-manifest-permissions.sh app/build/outputs/apk/probe/app-probe.apk` lists exactly the debug set + `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_LOCAL_NETWORK` (it exits 1 on `INTERNET`, as expected; the run is recorded). `aapt2 dump badging` on the release APK shows no `LinkProbeActivity`.
  - CLI: `probes/m5wp1/tls-echo.py --bind 0.0.0.0` (and `::`, empty) exits 2 and listens on nothing. `test-tls-echo.sh` passes: bind refusal; `openssl s_client` with no client certificate → handshake refused; with a non-pinned client certificate → refused; with the pinned one → one echoed JSON line.
  - CLI (state-changing, the probe app's own grant and Keystore): `probes/m5wp1/drive-link.sh wifi <out>` binds the listener to the Mac's LAN address only and runs {`ACCESS_LOCAL_NETWORK` granted, revoked} × {StrongBox, TEE}, 5 connects each. The **granted** cells run first as the positive control. The driver reads a revoked cell's failure as a block only if the granted control passed in the same run. Each cell writes `PROBE connect leg=wifi perm=… ks=… ok=… phase=… tcp_ms=… tls_ms=… rtt_ms=… err=… errno=…` lines (the failure reason is `phase`/`err`/`errno`; wording aligned to the build at P1 verify-human). `ks=` is the hardware the key actually got (`KeyInfo.securityLevel`), not what was asked for.
  - CLI: `grep -E '([0-9]{1,3}\.){3}[0-9]{1,3}|[0-9a-f]{64}'` over the run's `Companion` logcat lines and `probe.log` finds nothing (no address, no fingerprint).
  - CLI: during the run, `ps`/`lsof -nP -iTCP -sTCP:LISTEN` shows the listener on one named address, never `*:`.
  **Alignment questions:**
  - none (the verdicts are measured; their reading goes to Phase 5)
  - [x] P1.1 `probe` build type in `app/build.gradle.kts` (`initWith(debug)`, `applicationIdSuffix ".probe"`, `matchingFallbacks += "debug"`); `app/src/probe/AndroidManifest.xml` (`INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_LOCAL_NETWORK`; `LinkProbeActivity` exported behind `android.permission.DUMP`, `singleTop`); `app/src/probe/res/values/strings.xml` ("Companion PROBE").  <!-- status: done -->
  - [x] P1.2 `LinkProbe` + `LinkProbeActivity` (`app/src/probe/java/…/linkprobe/`), with its own `ProbeLog` (or the debug one via a shared source dir), logging a `start` line at once. Commands from extras: `key ks=strongbox|tee` (EC P-256 `PURPOSE_SIGN`, Keystore's own self-signed certificate; logs the security level it got), `export` (the public certificate only, to `files/link-probe-client.pem`), `connect host= port= pin= leg= n=` (TLS 1.3 through Conscrypt, an `X509ExtendedKeyManager` over the Keystore key, a `TrustManager` that accepts only the exact pinned SHA-256; separate TCP and handshake timings; a timeout classified as `reason=timeout`; sends `{"probe":"hello"}` and expects one line back). It logs `perm=` from `checkSelfPermission(ACCESS_LOCAL_NETWORK)`. Host, port and pin go in by extra and are never logged.  <!-- status: done -->
  - [x] P1.3 `probes/m5wp1/tls-echo.py`: `ssl` server bound to the one `--bind` address (refuses wildcard/empty), its own throwaway server key + certificate made by `openssl` into gitignored `probes/m5wp1/run-*/`, `CERT_REQUIRED` with the phone's exported certificate as the only CA, and an exact SHA-256 check of the presented client certificate. It echoes `{"ok":true}` per line and logs counts only. Plus `probes/m5wp1/test-tls-echo.sh`.  <!-- status: done -->
  - [x] P1.4 `probes/m5wp1/drive-link.sh wifi|tailnet|discover|scanner|all <out>`: `install_if_changed` (copied from `probes/m4wp2/run-probe.sh`, with its Play Protect timeout), the probe app's `-f 0x24000000` start + `start`-line wait, `pm grant`/`revoke` `ACCESS_LOCAL_NETWORK`, cert export via `run-as`, listener start/stop with a trap, phone-clock log marks, results to `<out>`. No `adb shell input` (nothing to tap), so it doesn't need `lib-adb-guard`. Confirm that with `check-adb-input-safety.sh`.  <!-- status: done -->
  - [x] P1.5 Run the Wi-Fi matrix; save the raw results under gitignored `probes/m5wp1/run-<date>/`, with a short summary for Phase 5.  <!-- status: done -->
  **Build notes (2026-12-18):**
  - The probe build type can't share `src/release/java` (AGP 9's `java.directories += …` didn't reach the built-in Kotlin compile), so `app/src/probe/java/…/CompanionDebugExtras.kt` is a copy of release's no-op.
  - In TLS 1.3 the client's `startHandshake()` returns before the server has checked the client certificate, so `tls_ms` (~18 ms) doesn't include the client's signature. The client's flight and the server's verdict land in `rtt_ms` (the echo). The real per-connect cost is tcp + tls + rtt.
  **Phase 1 results (Wi-Fi leg, run `probes/m5wp1/run-2026-12-18/wifi/`, gitignored):**
  - granted × StrongBox: 5/5, tcp 10 / tls 18 / rtt 58 ms (medians); granted × TEE: 5/5, 12 / 18 / 65 ms.
  - denied × StrongBox and denied × TEE: 0/5, every attempt `phase=tcp err=timeout` (5 s), no errno. That's the documented symptom, confirmed against a positive control in the same run.
  - Keys: StrongBox gen 126 ms, a signature 37 ms (median of 9); TEE gen 15 ms, a signature 3 ms. Both report the level asked for.
  - The listener was on one address (`LISTEN one-address`); hygiene grep clean over probe.log, logcat, the listener log and the summary.
  - [x] verify-auto  <!-- status: done 2026-12-18 -->
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK" (ktlint incl. `ktlintProbeSourceSetCheck`, lintDebug, unit tests, assembleDebug; merged-manifest guard "checked 8 requested permission(s) for com.claudesk.companion.debug / OK"; input-safety pins OK, 17 s)
    — evidence: `./gradlew assembleRelease lintProbe` → exit 0 (the probe variant lints clean under warnings-as-errors)
    — evidence: release APK: `aapt2 dump xmltree` has 0 `LinkProbeActivity`, `dump permissions` has 0 `INTERNET`; `check-manifest-permissions.sh <release apk>` → OK (8 permissions); `check-release-signing.sh` → OK
    — evidence: `scripts/check-manifest-permissions.sh app-probe.apk` → exit 1 as expected: INTERNET, ACCESS_NETWORK_STATE, ACCESS_LOCAL_NETWORK are the only additions (11 permissions)
    — evidence: `bash probes/m5wp1/test-tls-echo.sh` → "test-tls-echo: PASS" (12 checks); `bash -n drive-link.sh` → ok
  - [x] verify-self  <!-- status: done 2026-12-18 (subagent) -->
    - [x] O1 gate — evidence: `./scripts/verify-auto.sh` → exit 0, "verify-auto: OK"; debug APK 8 permissions, no INTERNET/ACCESS_NETWORK_STATE/ACCESS_LOCAL_NETWORK, no LinkProbe class
    - [x] O2 probe APK — evidence: `assembleProbe` → exit 0; guard on app-probe.apk → exit 1 on exactly INTERNET, ACCESS_NETWORK_STATE, ACCESS_LOCAL_NETWORK (11 permissions); release APK badging/manifest/dex: 0 `LinkProbe`
    - [x] O3 listener — evidence: `tls-echo.py --bind 0.0.0.0|::|""` → exit 2 each, nothing listening; `test-tls-echo.sh` → PASS (12 checks)
    - [x] O4 Wi-Fi matrix  <!-- status: done (a cosmetic note on the field name was resolved as a plan-wording fix at verify-human: Assumed) -->
      — evidence: `drive-link.sh wifi …/verify-self-wifi` → exit 0 in 60 s; granted×StrongBox 5/5 (tcp 10 / tls 13 ms), granted×TEE 5/5 (12 / 17 ms), denied×StrongBox 0/5 and denied×TEE 0/5 (`tcp/timeout`); `ks=` from `KeyInfo.securityLevel`; grant false before = false after (restored). This repeats the build run's result.
    - [x] O5 hygiene — evidence: the address/fingerprint grep over probe.log, logcat.txt (40 Companion lines) and listener.log → 0/0/0
    - [x] O6 one address — evidence: `lsof` during the run: 1 listening socket, not a wildcard, the Mac's en0 address; listen-check.txt "LISTEN one-address"; no listener left after
  - [x] verify-human  <!-- status: done 2026-12-18 --> — zero admissible leaves (F11)
  - [x] verify-codify  <!-- status: done 2026-12-18 -->
    Test scope: full — suite not long (runtimes.md: verify-auto 17s + test-check-probes 257s = 274s < 300s)
    — new: `probes/m5wp1/test-drive-link.sh` (stub adb + ipconfig, the real listener on 127.0.0.1): normal run, the positive control (no denied cell without it), grant restored both ways, locked phone refused, hygiene exit 6. 15/15. It caught one driver bug (triage above), fixed.
    — wired `test-tls-echo.sh` and `test-drive-link.sh` into `probes/test-check-probes.sh` (and its scratch copy excludes `m5wp1/run-*/`)
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → "verify-auto: OK"; `bash probes/test-check-probes.sh` → exit 0, "87 passed, 0 failed" (274 s)

- [x] Phase 2: zh-CN on the on-device recognizer
  **Observable outcomes:**
  - CLI: `./scripts/verify-auto.sh` exits 0.
  - CLI: `LANG_TAG=zh-CN bash probes/m4wp2/run-probe.sh caps` writes a `PROBE caps lang=zh-CN ondevice=installed|pending|supported|online-only|unsupported` line. The en-US default is unchanged (`run-probe.sh caps` with no `LANG_TAG` still writes `lang=en-US`, and `test-run-probe.sh` passes).
  - CLI (state-changing, the phone's recognizer models): if zh-CN is `supported` but not installed, `run-probe.sh download zh-CN` triggers `triggerModelDownload`, and a later `caps` reads `installed`. The time is recorded.
  - CLI: `bash probes/m4wp2/make-audio.sh Tingting z probes/m5wp1/zh-prompts.txt` writes 5 PCM files (a zh_CN voice; a sentence pause after `。？！`). `run-probe.sh dictate zh-ondevice ondevice false false true z 1 5` with `LANG_TAG=zh-CN` writes 5 result lines. `probes/m5wp1/score-cer.py` prints a per-prompt and mean character error rate against `zh-prompts.txt` (punctuation and spaces stripped).
  **Alignment questions:**
  - (decision) The zh-CN go bar: I've set **mean CER ≤ 10% on the 5 TTS prompts = go**, 10–25% = workaround (usable with correction by re-dictating), > 25% or unavailable = no-go (WP8 drops 中文 or uses the default recognizer online). Is that the bar you want?
  - [x] P2.1 `SpeechProbe`: a `lang` extra (default `en-US`) used for `EXTRA_LANGUAGE`, the caps status and `checkRecognitionSupport`; a `download` command (`triggerModelDownload`, logs the callback outcome and ms). `run-probe.sh`: a `LANG_TAG` env, passed through and logged in `lang=`, plus the `download` subcommand; `test-run-probe.sh` updated.  <!-- status: done -->
  - [x] P2.2 `make-audio.sh`: also pause after `。？！` (today only `. ? !` + space). `probes/m5wp1/zh-prompts.txt`: 5 short Mandarin prompts in the operator's register (a coding instruction, a question, a list, one with an English identifier, one long sentence).  <!-- status: done -->
  - [x] P2.3 `probes/m5wp1/score-cer.py` (+ `test-score-cer.sh`: identical → 0, one substitution in 10 chars → 0.1, empty hypothesis → 1.0).  <!-- status: done -->
  - [x] P2.4 Run caps → (download) → dictate → score, and save the results.  <!-- status: done -->
  **Build notes (2026-12-18):**
  - The caps result is on the existing `PROBE speech-support recognizer=… lang=<tag> langStatus=installed|pending|supported|online-only|none matches=<the recognizer's tags for that language>` line, not a new `PROBE caps …` line. en-US runs log `lang=en-US`, and `enUS=` stays for the M4 scorers.
  - **Both recognizers refuse the tag `zh-CN`** (`triggerModelDownload` → `LANGUAGE_NOT_SUPPORTED` in 100 ms; dictation → `LANGUAGE_NOT_SUPPORTED` on all 5 prompts, on-device and default). Their own tag is **`cmn-Hans-CN`**, which `checkRecognitionSupport` lists. So the Phase 2 outcome's `LANG_TAG=zh-CN` runs became `cmn-Hans-CN` runs, with the `zh-CN` failures kept as a finding. `langStatus` matches `zh-CN` against `cmn-Hans-CN` through the probe's zh/cmn family rule, but the recognizer itself does not.
  **Phase 2 results (run `probes/m5wp1/run-2026-12-18/zh/`, gitignored; voice Tingting, 5 prompts of 5–12 s; segmented audio session, `EXTRA_ENABLE_FORMATTING` quality, preferOffline, no biasing, the M4 product's settings):**
  - Before: on-device `cmn-Hans-CN` = `supported` (not installed); default = `installed`. `download cmn-Hans-CN` → progress 5/27/50/81/100 → `success` in **240 s** (Wi-Fi); after it, on-device = `installed`.
  - Dictation, on-device `cmn-Hans-CN`: **mean CER 0.058**. Per prompt: 0.033 (`值`→`直`, a homophone), 0, 0, **0.212** (the leading `把 README` was dropped: the prompt with an English identifier), 0.045. 5/5 heard, 1 segment each, no errors, full-width punctuation present. Latency ms ≈ audio + 1.6 s.
  - Dictation, default `cmn-Hans-CN`: identical CERs (0.058). Default `zh-CN` and on-device `zh-CN`: 5/5 `LANGUAGE_NOT_SUPPORTED`.
  - [x] verify-auto  <!-- status: done 2026-12-18 -->
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK" (ktlint + lintDebug over the changed `SpeechProbe`/`SpeechProbeActivity`, unit tests, assembleDebug; the debug APK still has 8 permissions; input-safety pins OK)
    — evidence: `bash probes/m4wp2/test-run-probe.sh` → "13 passed, 0 failed" (the driver still works with `LANG_TAG` unset); `bash probes/m4wp2/test-score-all.sh` → exit 0 (the M4 scorers read the lines with the new `lang=` field)
    — evidence: `bash probes/m5wp1/test-score-cer.sh` → PASS (8 checks); `bash -n make-audio.sh` → ok
  - [x] verify-self  <!-- status: done 2026-12-18 (subagent + a shortcut re-verify) -->
    - [x] O1 gate — evidence: `./scripts/verify-auto.sh` → exit 0, "verify-auto: OK" (and again after the shortcut fix, 3 s warm)
    - [x] O2 caps — evidence (after the shortcut fix): `LANG_TAG=zh-CN run-probe.sh caps` → ondevice `lang=zh-CN langStatus=none matches=cmn-Hans-CN,cmn-Hant-TW,zh-Hant-TW,zh-TW`; `LANG_TAG=cmn-Hans-CN` → `langStatus=installed`; no LANG_TAG → `lang=en-US langStatus=installed`; `test-run-probe.sh` → 13/13. (The line is `PROBE speech-support …` not `PROBE caps …`: plan wording, recorded in the build notes.)
    - [x] O3 download — evidence: the build log `zh/download-cmn-Hans-CN.log` → progress 5→100, `success ms=240268`; `zh/download-zh-CN.log` → `error ms=100 err=LANGUAGE_NOT_SUPPORTED`; caps after → on-device `installed` (not re-run, by design)
    - [x] O4 audio + dictate + score — evidence: `make-audio.sh Tingting z …` → z01–z05 (8.4/5.0/7.4/7.8/12.3 s), the 。？！ pause adds 1.2 s per sentence (z01 8.4 s vs 7.25 s without); a fresh dictate `cmn-Hans-CN` → 5/5 lines, `mean_cer=0.058 lines=5 heard=5`; `zh-CN` → 5× `LANGUAGE_NOT_SUPPORTED`, `lines=5 heard=0`
    - [x] align: the zh go bar (decision) — evidence: on-device `cmn-Hans-CN`, segmented, fmt quality, no biasing: #1 0.033 (值→直), #2 0, #3 0, #4 0.212 (the leading 把 README dropped), #5 0.045 (句→依据); mean 0.058 in both runs. `zh-CN` is refused at once (66–145 ms).
  - [x] verify-human  <!-- status: done 2026-12-18 -->
    - [x] P2.verify-human.1 (decision): the zh go bar (≤ 10 % go / 10–25 % workaround / > 25 % no-go); measured 5.8 % → **go**. Operator, 2026-12-18: "A" (keep the bar), "I assume it would be good enough". The dropped English term in a mixed prompt (#4) is a known limit for WP8, not a bar change.
  - [x] verify-codify  <!-- status: done 2026-12-18 -->
    Test scope: full — suite not long (runtimes.md: verify-auto ~17s + test-check-probes 274s = ~291s < 300s)
    — new cases in `probes/m4wp2/test-run-probe.sh` (the consuming CLI): `lang en-US` by default, `LANG_TAG` reaches the dictate and caps intents (caps saved as `caps-<tag>.log`), `download` exits 0 on its result line and saves `download-<tag>.log`, and a download that never starts exits 4 within 15 s. 18/18.
    — wired `probes/m5wp1/test-score-cer.sh` into `probes/test-check-probes.sh`
    — not codified: `SpeechProbe.status()`'s exact-tag match (debug-only probe code, no unit seam; verified on the device by the shortcut re-verify) and the 。？！ pause in `make-audio.sh` (needs `say`; verified by verify-self's render lengths)
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → "verify-auto: OK"; `bash probes/test-check-probes.sh` → exit 0, "88 passed, 0 failed" (288 s)

- [x] Phase 3: The code scanner's manifest and module (agent side)
  **Observable outcomes:**
  - CLI: `./scripts/verify-auto.sh` exits 0. The scanner is a `probeImplementation` dependency only, so the debug APK's permission list is unchanged.
  - CLI: `aapt2 dump permissions` on the probe APK, diffed against Phase 1's list, shows exactly what the scanner injects. **`android.permission.CAMERA` is absent.** Every other injected permission is named in the results.
  - CLI (state-changing, Play services module on the phone): `drive-link.sh scanner <out>` runs the probe's `scanner-module` command (`ModuleInstallClient.areModulesAvailable`, then `installModules` if missing). It logs `PROBE scanner module=available|installed|failed ms=…`.
  **Alignment questions:**
  - none (the scan itself is in Phase 4's operator visit)
  - [x] P3.1 Pin `play-services-code-scanner` (and `play-services-base` for `ModuleInstall` if separate) in `gradle/libs.versions.toml`; `probeImplementation` only.  <!-- status: done -->
  - [x] P3.2 `LinkProbe`: `scanner-module` and `scan` commands (`GmsBarcodeScanning`, QR only; `scan` logs `ok=`, `ms=` and the decoded payload's **length** only).  <!-- status: done -->
  - [x] P3.3 Run it; record the permission diff and the module timing.  <!-- status: done -->
  **Build notes (2026-12-18):**
  - Pinned `play-services-code-scanner` 16.1.0 (the latest on Google Maven, 2026-12-18), `probeImplementation` only. It brings `play-services-base` 18.1.0, which already has `ModuleInstall`, so no separate pin is needed.
  - The probe already requested `INTERNET` and `ACCESS_NETWORK_STATE`, so the before/after `aapt2 dump permissions` diff is empty by construction. The real source of each permission comes from AGP's merger blame report, read by the new `probes/m5wp1/manifest-sources.py` (it marks our `tools:node="remove"` strips as `[removed]`).
  **Phase 3 results (`probes/m5wp1/run-2026-12-18/scanner/`, gitignored):**
  - **No `CAMERA`** anywhere in the merged manifest.
  - **The scanner adds `INTERNET` and `ACCESS_NETWORK_STATE`** through Google's telemetry transport (`com.google.android.datatransport:transport-backend-cct` 2.3.3 / `transport-runtime` 2.2.6, which the scanner's POM depends on). Both are on WP4's planned allow-list anyway, but the scanner ships Google's logging transport ("CCT" / Firelog).
  - It also adds components: `GmsBarcodeScanningDelegateActivity`, `MlKitComponentDiscoveryService`, `MlKitInitProvider`, `GoogleApiActivity`, datatransport's `TransportBackendDiscovery` + `JobInfoSchedulerService` + `AlarmManagerSchedulerBroadcastReceiver`, and Firebase component-registrar meta-data.
  - Module: `drive-link.sh scanner` → `module=available ms=274`. The scanner module was already on this Pixel, so a first-use download time **can't be measured here** (Play services modules can't be uninstalled from adb).
  - [x] verify-auto  <!-- status: done 2026-12-18 -->
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK"; debug APK still "checked 8 requested permission(s)"
    — evidence: `./gradlew lintProbe assembleRelease` → exit 0 (`ScannerProbe` lints clean)
    — evidence: `aapt2 dump xmltree` manifests: debug and release have 0 `GmsBarcodeScanningDelegateActivity` and 0 `datatransport`; probe has 1 and 4. The probe APK has 0 `CAMERA`
    — evidence: `bash probes/m5wp1/test-drive-link.sh` → 15/15 (the scanner branch didn't disturb the wifi/tailnet path); `py_compile manifest-sources.py` → ok
  - [x] verify-self  <!-- status: done 2026-12-18 (subagent) -->
    - [x] O1 gate — evidence: `./scripts/verify-auto.sh` → exit 0, debug APK "checked 8 requested permission(s)"; the scanner only as `probeImplementation` (app/build.gradle.kts:87); the debug/release merger reports mention neither code-scanner nor datatransport (0/0)
    - [x] O2 what the scanner injects — evidence: `manifest-sources.py` → `INTERNET <- app/src/probe, transport-backend-cct:2.3.3`; `ACCESS_NETWORK_STATE <- app/src/probe, transport-backend-cct:2.3.3, transport-runtime:2.2.6`, confirmed in the cached AAR manifests (code-scanner, barcode-scanning-common and transport-api declare none); CAMERA = 0 in the probe/debug/release manifests, the merger report and every cached scanner/mlkit/transport/play-services/firebase AAR; no camera feature; the plain aapt2 diff is empty by construction
    - [x] O3 module — evidence: `drive-link.sh scanner` → exit 0, `PROBE scanner module=available ms=46` (also in logcat); `test-drive-link.sh` → 15/15 (the existing wifi path, the consuming surface)
  - [x] verify-human  <!-- status: done 2026-12-18 -->
    - [x] P3.verify-human.1 (decision, tradeoff): the code scanner ships Google's datatransport telemetry (INTERNET + ACCESS_NETWORK_STATE, a JobScheduler service). Operator, 2026-12-18: **A, keep it** for WP5's QR pairing; the scan payload stays out of logs (length only).
    - [x] P3.verify-human.2 (decision, evidence gap): the first-use download time can't be measured (the module is already on this Pixel). Operator, 2026-12-18: **A, accept**. WP5 handles a missing module anyway ("Getting the scanner ready…" + `installModules`).
  - [x] verify-codify  <!-- status: done 2026-12-18 -->
    Test scope: nearby — long suite (runtimes.md: verify-auto 17s + bash probes/test-check-probes.sh 288s = 305s ≥ 300s)
    — new: `probes/m5wp1/test-manifest-sources.sh` (fixture merger report: our manifest + a merging library, a stripped permission → `[removed]`, a library-only CAMERA printed, non-permission blocks skipped, usage/missing exit 2). PASS.
    — new cases in `probes/m5wp1/test-drive-link.sh` (the consuming CLI): `scanner` mode with module available → 0, missing → installed → 0, failed → 1, no grant change and no listener. 19/19.
    — wired `test-manifest-sources.sh` into `probes/test-check-probes.sh` (the full suite runs at the last phase)
    — not codified: the scanner staying out of the debug APK. The gate's merged-manifest guard already fails if it leaks (its datatransport brings INTERNET into any APK it reaches)
    — evidence: `verify-auto.sh` → OK; test-drive-link 19/19; test-manifest-sources PASS; test-tls-echo PASS; `check-probes.sh` → 0; `bash -n test-check-probes.sh` → ok

- [x] Phase 4: The operator visit — tailnet leg, Bonjour at home and on the hotspot, one QR scan
  **Observable outcomes:**
  - CLI: `adb shell pm list packages` includes Tailscale, and `adb shell ip -4 addr` shows a `tun` interface with a 100.64/10 address (checked, not printed).
  - CLI (state-changing, the probe app's grant and Keystore): `drive-link.sh tailnet <out>` binds the listener to the Mac's tailnet address only, and runs {granted, revoked} × {StrongBox, TEE} × 5, granted first as the control. Results as in Phase 1 with `leg=tailnet`.
  - CLI: `drive-link.sh discover <out>` at home: the Mac runs `dns-sd -R <instance> _claudesk-link._tcp local <port>` (a placeholder instance name, never the machine's name). The probe's `NsdManager` discovery logs `PROBE discover found=N resolve_ms=…`, then connects to the resolved service (`ok=` as in Phase 1). Run with the grant and without.
  - CLI (state-changing, the phone's mobile data via `svc data`, restored on exit): on the hotspot (the operator joins the Mac to it), `drive-link.sh discover` and `drive-link.sh wifi` (the hotspot address) once each, then `drive-link.sh tailnet` with the phone's mobile data on, then off.
  - CLI: the operator's scan of a QR (a PNG the driver writes; the operator opens it on any screen) logs `PROBE scan ok=true len=…`, and the first-use time if the module wasn't already there.
  - CLI: the hygiene grep from Phase 1 is clean over every run.
  **Alignment questions:**
  - The scanner as you met it: was opening it and scanning quick enough to be your pairing step (WP5), or did anything in its UI get in the way?
  - (decision) If discovery fails on the hotspot, the planned workaround is: the Wi-Fi leg uses the last address Claudesk reported over the tailnet leg (arch "Probes first" 2). That works only while the tailnet leg is up at least once per network. Accept, or have the QR carry it?
  - [x] P4.1 `LinkProbe`: a `discover type= timeout= connect=` command (`NsdManager` discover + resolve; counts and timings only; with `connect=true` it connects to the resolved host using the pin passed in).  <!-- status: done -->
  - [x] P4.2 `drive-link.sh`: `tailnet` and `discover` modes (`dns-sd -R` in the background, killed by the trap), the `svc data` toggle with a restore trap, and the QR PNG (`qrencode`, or Python if absent) for the scan.  <!-- status: done -->
  **Build notes (2026-12-18):**
  - `discover` uses `registerServiceInfoCallback` (API 34) and prefers an IPv4 address. **First run crashed the probe:** NSD delivers `onServiceInfoCallbackUnregistered` after unregistering, and the callback executor had been shut down → `RejectedExecutionException` on NSD's handler thread → process death (`logcat -b crash`). Fixed with one long-lived executor. **WP4 note:** never hand NsdManager an executor you shut down.
  - `drive-link.sh`: `discover` (dns-sd -R `companion-probe` `_claudesk-link._tcp`, granted then denied), `scan` (CoreImage QR with a 4-module quiet zone, dummy 83-char payload, waits for the operator), `MOBILE_DATA=off` for `tailnet` (`svc data`, restored on exit), and the Wi-Fi leg now binds the Mac's Wi-Fi device (`networksetup`, `MAC_IF` overrides), not en0 (the Mac mini's Ethernet).
  **Home discovery (agent, before the visit; `probes/m5wp1/run-2026-12-18/discover-home/`):** granted → `found=1 found_ms=362 resolve_ms=376 ipv4=true`, then 3/3 pinned connects to the resolved service (tcp 10 / tls 15 / rtt 54 ms); denied → `found=0`, `timeout-none-found` after 15 s (silent, no error). Listener on one address; hygiene clean.
  - [x] P4.3 **Pause for the operator**: install Tailscale on the Pixel; then, in one visit, the hotspot join and the scan. Write the steps out first, with an estimate (~10 min).  <!-- status: done 2026-12-18 -->
  **Visit step 1 (operator, 2026-12-18): Tailscale installed on the Pixel** (`com.tailscale.ipn`, a `tun1` 100.64/10 /32 address; mobile data on).
  **Tailnet leg from home (`probes/m5wp1/run-2026-12-18/tailnet-home/`), net=wifi+vpn:** granted × StrongBox 5/5 (tcp 12 / tls 17 / rtt 64 ms), granted × TEE 5/5 (13 / 17 / 62), **denied × StrongBox 5/5 (11 / 16 / 61), denied × TEE 5/5 (10 / 18 / 60)**. **The tailnet leg doesn't need `ACCESS_LOCAL_NETWORK`.** Listener on the Mac's tailnet address only; hygiene clean.
  **With Tailscale active (`wifi-vpn/`, `discover-vpn/`):** the Wi-Fi leg is unchanged (granted 3/3 + 3/3, denied 0/3 + 0/3 TCP timeout); Bonjour unchanged (granted found + resolved in 566 ms, 3/3 connects; denied found 0).
  **Visit step 2a (operator: the Mac joined the Pixel's hotspot, 2026-12-18). The phone stayed on home Wi-Fi too (STA + AP), so every run is `net=wifi+vpn`:**
  - Bonjour on the hotspot (`discover-hotspot/`): granted → found + resolved in 181 ms, IPv4, 3/3 connects (tcp 6 / tls 13 / rtt 51); denied → found 0.
  - Wi-Fi leg on the hotspot (`wifi-hotspot/`): granted 3/3 + 3/3 (tcp 5–6 / tls 10 / rtt 50–51); denied 0/3 + 0/3 TCP timeout.
  - Tailnet leg on the hotspot, mobile data on (`tailnet-hotspot-data-on/`) and off (`…-data-off/`): 12/12 each, granted and denied alike, but **~3× slower** (tcp 52–115 / tls 67–80 / rtt 153–174 ms). `tailscale ping` from the Mac: **3/3 via a DERP relay**, no direct path. Mobile data off changed nothing because the phone still reached the internet over home Wi-Fi; **the no-upstream case is not yet measured.**
  **Visit step 2b (operator OK, 2026-12-18): the Pixel's Wi-Fi client off (`svc wifi disable`); the hotspot stayed up and the Mac stayed on it. Restored afterwards (Wi-Fi + mobile data on):**
  - **Cellular only** (`tailnet-cell-data-on/`, `net=cell+vpn`): tailnet 12/12, granted and denied alike, ~**400 ms** a connect (tcp 65–109 / tls 83–158 / rtt 194–234). Relay not confirmed (the DERP check printed nothing this time).
  - **No upstream at all** (mobile data off too; `tailnet-no-upstream/`, `net=vpn`): tailnet 11/12. **The first connect timed out (5 s)**, then every connect went through at ~70 ms (tcp 5–12 / tls 8–52 / rtt 36–55): Tailscale fell back to a **direct path over the hotspot**. Caveat: Tailscale was already up before the upstream went away; a cold start offline is untested.
  - Wi-Fi leg with the phone on cellular (`wifi-hotspot-phone-cell/`): granted 3/3 + 3/3 (tcp 5–6 / rtt 51–52).
  **The scan (operator, 2026-12-18; `scan/`):** a CoreImage QR (83-char dummy payload, 4-module quiet zone) opened on the Mac; the scanner read it: `PROBE scan ok=true ms=45489 len=83`, length matches. The 45 s runs from the scanner opening to the read, including the operator getting to the screen: not a UX figure. The phone came off USB during the scan; the result was in `probe.log` and the driver read it on reconnect.
  **Restored after the visit:** hotspot off, the Mac and the phone on home Wi-Fi, mobile data on.
  - [x] P4.4 Run the tailnet matrix, home discovery, then the hotspot runs and the scan; save the results.  <!-- status: done -->
  - [x] verify-auto  <!-- status: done 2026-12-18 -->
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK" (debug APK still 8 permissions; input-safety pins OK)
    — evidence: `./gradlew lintProbe` → exit 0 (`discover` + the executor fix lint clean)
    — evidence: `bash -n drive-link.sh` → ok; `test-drive-link.sh` → 19/19 (wifi/tailnet/scanner paths intact after the discover/scan/MOBILE_DATA/Wi-Fi-device changes)
    — evidence: hygiene grep (IPv4 or 64-hex) over every run's probe.log, logcat.txt and listener.log under `run-2026-12-18/` → 0 matches
  - [x] verify-self  <!-- status: done 2026-12-18 (subagent) -->
    - [x] O1 Tailscale — evidence: `pm list packages` → com.tailscale.ipn; `ip -4 addr` → tun1 inside 100.64/10 (checked with `ipaddress`, not printed)
    - [x] O2 tailnet matrix — evidence (live): `N=3 drive-link.sh tailnet …/verify-self-p4/tailnet` → exit 0, 4 cells 3/3 incl. denied, net=wifi+vpn, rtt 59–64 ms, one address, hygiene clean; recorded `tailnet-home/` → 4 × 5/5
    - [x] O3 home Bonjour — evidence (live): `drive-link.sh discover …/verify-self-p4/discover` → granted found=1 resolve 425 ms ipv4, 3/3 connects; denied found=0 (`timeout-none-found`); placeholder instance `companion-probe`; one address
    - [x] O4 hotspot + mobile data  <!-- status: done from the visit's recorded driver output (the runner may not toggle the hotspot/Wi-Fi/data, so it audited instead of re-driving: UNVERIFIED-for-re-drive, evidence substitution) -->
      — evidence: the summaries + listen-checks of discover-hotspot (found=1, 181 ms, 3/3; denied 0), wifi-hotspot (granted 3/3 + 3/3, denied 0/3 + 0/3), tailnet-hotspot-data-on/off (12/12 + 12/12, rtt 153–174), tailnet-cell-data-on (12/12, net=cell+vpn, rtt 194–234), tailnet-no-upstream (11/12, net=vpn, rtt 36–55), wifi-hotspot-phone-cell (granted 3/3 + 3/3); 7/7 "LISTEN one-address"
    - [x] O5 scan — evidence: `scan/driver.out` → `PROBE scan ok=true ms=45489 len=83`, "payload length matches"; qr.png viewed: a QR with a white quiet zone; no first-use line (the module was already present, Phase 3)
    - [x] O6 hygiene — evidence: the grep over 63 probe.log/logcat.txt/listener.log/summary.txt files in all 20 run dirs → 0 matches
    - [x] align: the scanner as met — evidence: one scan, ok first time, len matches; the 45.5 s isn't a UX figure (it includes reaching the screen)
    - [x] align (decision): the Wi-Fi leg's fallback if discovery fails on the hotspot — evidence: discovery did **not** fail on the hotspot (181 ms, 3/3); the tailnet leg worked everywhere tried (hotspot 12/12 + 12/12 relayed, cellular 12/12, no upstream 11/12 direct after one timeout)
  - [x] verify-human  <!-- status: done 2026-12-18 -->
    - [x] P4.verify-human.1 (a): the scanner as met. Operator, 2026-12-18: "good enough" to be the pairing step (WP5).
    - [x] P4.verify-human.2 (decision): the Wi-Fi leg's address. Operator, 2026-12-18: **A**: Bonjour first, else the last address Claudesk reported (over the tailnet, or in the pairing QR).
  - [x] verify-codify  <!-- status: done 2026-12-18 -->
    Test scope: nearby — long suite (runtimes.md: verify-auto 17s + bash probes/test-check-probes.sh 288s = 305s ≥ 300s)
    — new cases in `probes/m5wp1/test-drive-link.sh` (the consuming CLI, stub adb/dns-sd/swift): `discover` granted finds + connects (`leg=bonjour`) and denied finds nothing → 0; no granted connect → exit 1 with no denied run; the dns-sd advertisement is gone after the run (by its own PID); `MOBILE_DATA=off` turns data off for the run and back on at exit, and leaves it off if it was off; `scan` length match → 0, mismatch → 1. 26/26 (one case's own check fixed: triage above).
    — not codified: `LinkProbe.discover` (probe code, no unit seam; driven live twice and on the hotspot); the no-upstream / cellular network behaviour (needs the operator's hotspot; recorded in the visit runs)
    — evidence: test-drive-link 26/26; `verify-auto.sh` → OK; `lintProbe` → 0; test-tls-echo PASS; `check-probes.sh` → 0

- [x] Phase 5: Verdicts — `probes.md` §M5 WP1, arch and WBS
  **Observable outcomes:**
  - CLI: `probes.md` has a `## M5 WP1:` section with one verdict line (go / workaround / no-go) for each of the five questions, each citing its measured numbers.
  - CLI: arch's "Probes first" says probed with the date, and every bullet a verdict changes is updated (permission set and when it's asked, StrongBox vs TEE for `LinkKey`, leg discovery). WBS WP4.2/4.3/4.4 and WP8 point to the verdicts. CLAUDE.md lists the probe app and its drivers.
  - CLI: `bash probes/test-check-probes.sh` passes after the arch rewording (CLAUDE.md rule). `probes/check-probes.sh` passes on the new `probes.md` section (no real names).
  **Alignment questions:**
  - Any verdict that changes the arch's design (e.g. TEE instead of StrongBox, no Bonjour, `ACCESS_LOCAL_NETWORK` asked for on the tailnet leg too): agree with the change?
  - [x] P5.1 Write `probes.md` §M5 WP1.  <!-- status: done -->
  - [x] P5.2 Update `arch.md` (Probes first + affected bullets), `wbs.md` (WP1 ✅ + WP4/WP8 notes), CLAUDE.md (tools line; the probe build type and how to remove it in WP4).  <!-- status: done -->
  - [x] P5.3 Run `bash probes/test-check-probes.sh` (~4.5 min).  <!-- status: done -->
  **Build notes (2026-12-18):**
  - `probes.md` §M5 WP1 has method, a results table (the connect tallies recounted from every run's `summary.txt`), and six verdicts.
  - `arch.md`:
    - D2 now covers relayed versus direct Tailscale and the Wi-Fi address order;
    - the permission is scoped to the Wi-Fi leg;
    - StrongBox for the link key;
    - the scanner module and its telemetry;
    - `cmn-Hans-CN`;
    - Probes first is marked probed;
    - a revision note.
  - `wbs.md`: WP1 ✅; 4.2, 4.3, 4.4, 5.2 and 8.2 carry the verdicts; the Tailscale fact updated.
  - `CLAUDE.md`: the WP1 line with verdicts and tools (incl. how WP4 removes the probe build type), the Tailscale and local-network facts, `m5wp1/` in the tree.
  - `research.md`: the two unknowns are marked resolved.
  - `test-check-probes.sh` → 89/89 (309 s).
  - [x] verify-auto  <!-- status: done 2026-12-18 -->
    — evidence: `bash probes/check-probes.sh` → exit 0 (the new `probes.md` section passes the real-name scan)
    — evidence: `probes.md` §M5 WP1 → 6 numbered verdict lines
    — evidence: the diff's added lines in CLAUDE.md + workflow-system/product → 0 IPv4 / 64-hex matches; 0 matches for the Mac's ComputerName, LocalHostName and account name (read at runtime, never printed)
    — evidence: `bash probes/test-check-probes.sh` → 89/89 (P5.3, after the rewording)
  - [x] verify-self  <!-- status: done 2026-12-18 (subagent + a shortcut re-verify) -->
    - [x] O1 the probes.md section — evidence: 6 numbered verdicts, all matching the operator's WIP decisions. Every figure was recounted from the raw summaries: the tallies, the per-leg ranges, 40/40 denied tailnet, Bonjour 376–566 / 181 ms, scanner 46–274 ms + `len=83`, zh 5.8 % (3 runs), 240268 ms. Four cosmetic mismatches were fixed by the shortcut (see Discoveries) and re-verified exactly against all 30 key lines and the Wi-Fi medians.
    - [x] O2 arch/WBS/CLAUDE.md — evidence: arch "Probed 2026-12-18" + D2, LinkKey, pairing step 2 and Languages updated; WBS 4.2/4.3/4.4/5.2/8.2 cite WP1; CLAUDE.md lists the probe build type and drivers; no stale phrase left ("can't make a new connection", "if handshake time allows", "if WP1 says so"). Two cosmetic fixes by the shortcut: WBS WP1 tasks now `[x]`, and the always-on claim attributed to the operator.
    - [x] O3 guards — evidence: `check-probes.sh` → 0 (after the fixes too); added lines 0 IPv4/64-hex/ts.net; `test-check-probes.sh` 89/89 at P5.3, re-run after the fixes (see verify-codify)
    - [x] align: the arch changes that verdicts made — evidence: (1) D2 Tailscale wording (agent reading); (2) Wi-Fi address Bonjour first then last-known (operator, P4.vh.2); (3) `ACCESS_LOCAL_NETWORK` for the Wi-Fi leg only (agent reading), asked at the first Wi-Fi-leg attempt + "permission needed" on a timeout (agent design); (4) LinkKey = StrongBox, TEE only if generation fails (agent reading); (5) the scanner: module handling + telemetry accepted (operator, P3.vh.1/2, P4.vh.1); (6) zh `cmn-Hans-CN` (agent reading) + go bar (operator, P2.vh.1)
  - [x] verify-human  <!-- status: done 2026-12-18 -->
    - [x] P5.verify-human.1 (a): the arch changes that are the agent's reading of the data (`ACCESS_LOCAL_NETWORK` asked at the first Wi-Fi-leg use + "permission needed"; StrongBox, TEE fallback; `cmn-Hans-CN` from the recognizer's list; the measured Tailscale wording). Operator, 2026-12-18: "good".
  - [x] verify-codify  <!-- status: done 2026-12-18 -->
    Test scope: full — last phase
    — new: the `m5wp1-p5` pin in `probes/check-probes.sh`: the §M5 WP1 heading, six `go` verdicts, and the facts WP4/WP5/WP8 build on (the tailnet leg doesn't need the grant, `cmn-Hans-CN`, Bonjour first). Listed in `probes/completed-phases`, so every check run enforces it. The raw runs are gitignored (they hold the listener's key), so the figures stay pinned by verify-self's recount, not by the pin.
    — new cases in `probes/test-check-probes.sh`: the real tree passes; a missing verdict, the tag reverted to `zh-CN`, and the tailnet verdict dropped are each caught.
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → "verify-auto: OK"; `bash probes/test-check-probes.sh` → exit 0, "93 passed, 0 failed" (316 s)

## Current Node
- **Path:** Feature > done (archived 2026-12-18)
- **Active scope:** none
- **Blocked:** none
- **Unvisited:** none (Phase 5 is the last)
- **Open discoveries:** none

## Test Triage — test-drive-link.sh "no denied cell run without a control"
Classification: code regression in the new driver (the test is correct): `drive-link.sh` checked the positive control *after* running a denied cell, so with a failed control it still ran one denied cell before aborting.
Confidence: high
Evidence: the abort check sat after the cell's `probe_cmd`/`wait_line` in the cell loop; the stub run logged one `…-wifi-denied-strongbox` intent.
Action: moved the check before the cell runs; re-ran the self-test.

## Test Triage — test-drive-link.sh "discover: the dns-sd advertisement is gone after the run"
Classification: test defect in the case just written: its check `pgrep -f "sleep 300"` matches any process on the shared Mac, not the stub the driver started
Confidence: high
Evidence: nothing matched `sleep 300` seconds later, and the driver's real-`dns-sd` run left none (`pgrep -fl "dns-sd -R companion-probe"` → none after the home run)
Action: the stub writes its own PID to `$STUB_DIR/dnssd.pid` before `exec sleep`; the case checks `kill -0` on that PID

## Ship (2026-12-18)
- Full suite: reused the last-phase codify run (`Test scope: full — last phase`, `test-check-probes.sh` 93/93 + gate OK); only cleanup since (a stray `probes/m5wp1/__pycache__/`, never tracked).
- Fast checks at ship: `verify-auto.sh` OK, `lintProbe` 0, `check-probes.sh` 0.
- Release: the repo has no remote (private/local), so the ship is the commit on `main`. The probe build is a debug-signed probe app, not a release: nothing is installed for the operator.
- A Claudesk reply arrived in `workflow-system/inbox/` (untracked, unread; read on "read the inbox").

## Code-Quality Review — m5-wp1-link-probe

Ship a4dbf4c, base d952e08. Reviewer: code-quality-reviewer subagent, 2026-12-18.

### Strengths
- **The probe stays out of the shipped app.** The probe build type (separate app id, `app/src/probe/`, `probeImplementation`) keeps the debug and release APKs free of `INTERNET` and `CAMERA`, so the gate's guard still checks the real product. Removal at WP4 is written into both `build.gradle.kts` and CLAUDE.md.
- **`tls-echo.py` enforces the M5 safety rules in code:** no wildcard bind, `CERT_REQUIRED` plus an exact SHA-256 match, no address or pin printed. `test-tls-echo.sh` tests each rule.
- **The driver reads results carefully:** a positive control before any denied cell, the grant restored on exit, a locked phone refused, intent-only driving. `test-drive-link.sh` tests each against a stub adb and the real listener.
- **Logging is safe:** exception class names and errno names only, never messages; host, port and pin never logged; `ipv4=` only.
- **Hard-won lessons live in the code:** the NSD executor's lifetime, the TLS 1.3 client-certificate timing. The `m5wp1-p5` pin comes with negative tests.

### Issues
**CRITICAL**
- (none)

**MAJOR**
- [probes/m5wp1/drive-link.sh:180-189] `MOBILE_DATA=off` turns mobile data off unconditionally, but restores it only when the saved state was exactly `1`. An empty or `null` reading leaves the phone's mobile data off after the run. Suggested fix: refuse unless the saved state is `0` or `1`, or restore to on when unknown. → backlog `SURFACE-2026-12-18-QUALITY-MOBILE-DATA-RESTORE-ASYMMETRIC`

**MINOR**
- [drive-link.sh:196,267] The log filter uses the Mac's clock against phone timestamps; filter on the run id instead. → `…-DRIVER-LOG-FILTER-MAC-CLOCK`
- [drive-link.sh:218,293-297] The hygiene checks pass vacuously on an empty or missing file. → `…-DRIVER-HYGIENE-VACUOUS-PASS`
- [drive-link.sh:295] The address regex misses IPv6 and `.local` names. → `…-DRIVER-HYGIENE-REGEX-NARROW`
- [drive-link.sh:242,263] The positive control is run-wide, not per key store. → `…-DRIVER-CONTROL-NOT-PER-STORE`
- [LinkProbeActivity.kt:55] `onCreate` replays the intent on recreate, and the old probe leaks. → `…-LINKPROBE-ONCREATE-REPLAYS-INTENT`
- [drive-link.sh:55] `front()` pipes into `head` under pipefail (copied from m4wp2). → `…-DRIVER-FRONT-PIPES-INTO-HEAD`
- [tls-echo.py:125-129] The `makefile` object isn't closed. → `…-TLS-ECHO-MAKEFILE-NOT-CLOSED`
- [check-probes.sh:323] The m5wp1-p5 "Bonjour first" pin has no negative test. → `…-M5WP1-PIN-BONJOUR-UNTESTED`
- [scripts/verify-auto.sh:15] The gate doesn't build or lint the probe variant. → `…-GATE-SKIPS-PROBE-VARIANT`

### Assessment
Well-built probe tooling. Its safety rules are enforced in code and tested with stubs, and the Kotlin is small and readable, a good first draft for WP4's link core. The weak spots are the driver's edge cases: mobile data restored asymmetrically, a log filter on the Mac's clock, and hygiene checks that pass when there's nothing to check. None affected this run's verdicts, but they're worth fixing before WP3 copies the pattern. Debt is low and time-bounded: everything probe-only is removed at WP4.

### If you disagree
Edit this section and mark a finding `[DISMISSED]` before `feature-finalize` archives the WIP.

## Retrospect
- **What changed in our understanding:**
  - The tailnet leg doesn't need `ACCESS_LOCAL_NETWORK`; the Wi-Fi leg and Bonjour do, and fail silently without it (a timeout, an empty discovery).
  - Away from home, Tailscale relays (~300–400 ms a connect); with no upstream, an already-up Tailscale goes direct after one timeout.
  - The recognizers want `cmn-Hans-CN`, not `zh-CN`.
  - The code scanner brings Google's telemetry transport (INTERNET + ACCESS_NETWORK_STATE).
- **Assumptions that held:**
  - A Keystore EC key (StrongBox too) does the TLS 1.3 client handshake through Conscrypt with no visible cost.
  - Bonjour works on the phone's hotspot.
  - No CAMERA.
  - A silent TTS-file probe answers the zh question.
- **Assumptions that were wrong:**
  - "Put the probe in `src/debug`" would have broken the gate (INTERNET), hence the separate build type.
  - The plan's "mobile data off" test didn't remove the phone's upstream (it stayed on home Wi-Fi); a Wi-Fi-off run (operator OK) was needed.
  - A first NSD run crashed the probe (an executor shut down too early).
  - The `zh-CN` tag was refused outright.
- **Approach delta:**
  - The probe build type instead of `src/debug`.
  - The CER and manifest-sources helpers were added.
  - Two extra no-upstream runs.
  - Verdicts were recounted from raw summaries after verify-self found the first write-up's ranges understated.
  - The code-quality review's driver findings were backlogged for one pass before WP3 copies the driver.

## Closure
> **Feature complete:** M5 WP1 (the link probe) has shipped. It measured, on the Pixel, everything WP4's link core and WP5/WP8 build on: which legs need the local-network permission, StrongBox TLS timing, Bonjour on the hotspot, the code scanner's manifest, and Mandarin dictation. The verdicts are in `probes.md` §M5 WP1 and the updated arch/WBS.
Requester = operator — closure notice for self-record.

## Discoveries
[SHORTCUT-2026-12-18] P5.verify-self O1/O2 — the doc figures and wording verify-self found off: the Keystore ranges (all 15 runs per store), the Wi-Fi home tcp/tls range, verdict 4's cellular-relay claim (now hotspot-only, as measured), numbers in verdicts 3 and 5, WBS WP1 tasks checked, arch's always-on claim attributed to the operator; the WIP's cellular note too. Re-verified by a fresh verify-self subagent (all PASS; check-probes 0).
[SHORTCUT-2026-12-18] P2.verify-self O2 — `SpeechProbe.status()` matched the language family, so `LANG_TAG=zh-CN caps` read `installed` for a tag the recognizer refuses; it now matches the exact tag (and the unused `sameLanguage` went). `score-cer.py` printed `heard=` = result lines; it now prints `lines=` and `heard=` = non-empty transcripts (self-test updated). Both extend code written in P2.1/P2.3; re-verified by a fresh verify-self subagent (caps zh-CN → `none`, cmn-Hans-CN → `installed`, en-US unchanged; scorer `lines=5 heard=0` on the refused run, `heard=5` on the good one; test-run-probe 13/13; gate OK).
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->
