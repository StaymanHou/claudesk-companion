---
drive_mode: autopilot
---

# Feature: M4 WP2: Probe — the Pixel's recognizer for long dictation

**Workflow:** feature
**State:** Completed 2026-12-13 (ship 63b5b13; refactor 6f0150d; finalize archived)
**Created:** 2026-12-13
**WBS:** Milestone 4 → WP2 (`workflow-system/product/wbs.md`)

## Problem Statement
WP5's Dictate key needs four facts about the Pixel 8a's recognizers that the docs don't give and that WP4/WP4b didn't measure:
- whether `EXTRA_SEGMENTED_SESSION` keeps one session across pauses;
- how often `EXTRA_PARTIAL_RESULTS` arrive;
- whether `EXTRA_BIASING_STRINGS` fix the product terms;
- how the on-device and default recognizers compare on the operator's long-prompt style.

WBS WP2's success criterion lists these, plus whether `EXTRA_AUDIO_SOURCE` accepts a file, which would make WP5's dictation testable silently. There's no 3rd-party dependency: these are platform APIs, and checking them is the point. The output is evidence and two choices for WP5 (the primary recognizer; segmented session or restart-per-segment), plus the starting `VocabularyFixups` list. The WER is **relative**: macOS TTS voices, not the operator's. The operator's real accuracy comes from WP6's dogfooding.

**Plan-level decisions** (each can be overridden at verify-human):
- **Silent audio, no operator.** `say -o` renders the WP4 prompt set (`probes/wp4/assets/dictation-prompts.txt`, 10 prompts, 908 words) to files: no sound, no Mac focus (memory: lead with agent evidence). `[[slnc 1200]]` between sentences gives the recognizer real pauses, so segmentation is exercised. Files are converted to 16 kHz mono 16-bit PCM. The generated audio is gitignored (`probes/m4wp2/audio/`), and the generator script is committed.
- **A debug-only probe activity, not MainActivity.** `SpeechProbeActivity` lives in `app/src/debug/` (its own manifest entry), so launching it **never starts the debug app's HID service**: the release app keeps the Mac link (CLAUDE.md: one HID service at a time). It follows the WBS hygiene "debug hooks go in `src/debug`". It reuses the M1 harness's `SpeechProbe.kt` (tag `m1-probe-harness`) where it fits. It creates the recognizer once per run and destroys it on every exit (the WP4b MINOR), and accepts the first `ok` from `checkRecognitionSupport` (WP4b: error 14 first).
- **`RECORD_AUDIO` joins the main manifest now.** It's on the M2–M4 allow-list and WP5 needs it. The recognizer service checks the caller's mic permission even for file input. The agent grants it to the debug app with `pm grant`, and the release app only asks at WP5's first Dictate tap.
- **Offline without airplane mode** (*override of the WBS wording "airplane, switched by the agent"*): the Pixel is the operator's main phone too, and WP4b deliberately avoided toggling airplane mode on it. "Offline" is measured as (a) the **on-device** recognizer, which never uses the network, and (b) the default recognizer with `EXTRA_PREFER_OFFLINE`. If the operator wants a true airplane run, it's one command pair at verify-human.
- **Results come off the phone with `adb logcat -d`** read during the run (CLAUDE.md, M3 WP4 rule), one dump per configuration. Probe lines carry the TTS prompt text, which is our own fixture, not the operator's (the WP4 precedent).
- **Fallback if file input is refused:** with the operator's OK only, play the files aloud with `say` near the phone (sound in a shared room, no focus). Otherwise that recognizer's accuracy moves to WP5's verify-human.
- **Hygiene:** no adb serial or device names in the repo (`ANDROID_SERIAL` from `adb devices` if needed). `probes/check-probes.sh` covers the new probe note.

## Work Tree

- [x] Phase 1: Audio set + debug speech probe (does file input work?)  <!-- done 2026-12-13; impl done 2026-12-13: file input works on both recognizers; segmented(audio) works; restart and segmented(silence) don't work with file audio -->
  **Observable outcomes:**
  - CLI: `bash probes/m4wp2/make-audio.sh` exits 0 and writes 10 files `probes/m4wp2/audio/p01.pcm` … `p10.pcm` (16 kHz mono s16le, each > 0 bytes, with durations printed), using `say -o` only: no audio device and no app activation (the script uses no `open`/`osascript`). `git check-ignore probes/m4wp2/audio/p01.pcm` exits 0.
  - CLI: `./scripts/verify-auto.sh` exits 0. The merged-manifest guard passes with `RECORD_AUDIO` (allowed) and no `INTERNET`. The release APK's merged manifest has **no** `SpeechProbeActivity` (`aapt2 dump xmltree` on the release APK has no match).
  - CLI (state-changing, Pixel: installs the debug app, `pm grant … RECORD_AUDIO`, `run-as` copies the PCM files into the debug app's files dir): `bash probes/m4wp2/run-probe.sh caps` (`am start -n com.claudesk.companion.debug/com.claudesk.companion.debugprobe.SpeechProbeActivity --es probe caps`) → `adb logcat -d -s 'Companion:*'` has `PROBE speech-caps sdk=37 … onDevice=true` and one `PROBE speech-support recognizer=<on-device|default> … result=ok enUS=…` per recognizer (later callbacks counted, not acted on).
  - CLI (state-changing, Pixel as above): `--es probe dictate --es recognizer ondevice|default --ez segmented true|false --es audio p01.pcm` → one `PROBE dictate recognizer=… seg=… bias=… idx=1 ms=… segments=… partials=… err=<none|NAME> fileInput=<ok|refused> text=…` line per run, for both recognizers. `adb logcat -d -b crash` has no probe crash. `pidof com.claudesk.companion.debug` after the run shows no `HidService` start: there's no `HID connect` line in the debug app's log.
  - CLI: `dumpsys activity services com.claudesk.companion.debug` shows no running `HidService` after a probe run.
  **Alignment questions:**
  - none (mechanics only; the choices come in Phase 2)
  - [x] P1.1 `probes/m4wp2/make-audio.sh`: `say -o` (AIFF) per prompt line, with `[[slnc 1200]]` after each sentence, then `afconvert` to 16 kHz mono LEI16 WAV, then strip the header to raw PCM (python `wave`). `.gitignore` gets `probes/m4wp2/audio/`. Pick one built-in voice and record its name, plus a second voice for one spot check.  <!-- done: Samantha (prefix p; 10 files, 7.9–66.5 s); Reed (prefix r) for Phase 2's spot check -->
  - [x] P1.2 `RECORD_AUDIO` in `app/src/main/AndroidManifest.xml`. `app/src/debug/AndroidManifest.xml` + `app/src/debug/java/com/claudesk/companion/SpeechProbeActivity.kt` (+ `SpeechProbe` and a small `ProbeLog`), ported from the M1 harness's `SpeechProbe.kt`:
    - `caps` (support check per recognizer);
    - `dictate` with `recognizer`, `segmented` (`EXTRA_SEGMENTED_SESSION` = `EXTRA_AUDIO_SOURCE`), `biasing` (`EXTRA_BIASING_STRINGS`: Claudesk, FileVault, Tailscale, adb, OnePlus, Pixel, logcat, keystore, trackpoint, handoff), `preferOffline`, `audio` (a `ParcelFileDescriptor` with `EXTRA_AUDIO_SOURCE` + encoding/rate/channels), and `from`/`to` for a prompt range;
    - restart-per-segment when `segmented=false`, as in the harness;
    - `EXTRA_PARTIAL_RESULTS` counted (count and first-partial ms);
    - destroy on every exit.
    - No HID, no `HidHub`.
    - **As built:** package `debugprobe` (`SpeechProbeActivity`, `SpeechProbe`, `AudioFeeder`, `ProbeLog`). `AudioFeeder` plays the PCM **in real time** into a pipe (`ParcelFileDescriptor.createPipe`), dropping and counting audio while no session listens. It adds `segMode audio|silence`, `silenceMs` and a `trace` flag (callback lines). **The main manifest also needed `<queries>` for `android.speech.RecognitionService`**: without it `isOnDeviceRecognitionAvailable` reads false on the Pixel (the M1 harness had it). WP5 inherits this.
  - [x] P1.3 `probes/m4wp2/run-probe.sh <config…>`: installs the debug app (or skips if current), grants, pushes the PCM via `/data/local/tmp` + `run-as … cp`, starts the activity with `relaunch`-style clear-task flags, waits for the `PROBE dictate … done` line by polling `adb logcat -d`, and saves the dump to `probes/m4wp2/results/<config>.log` (committed: TTS text only). No `input` commands, so the input-safety pins don't apply, and the pin check is run anyway.  <!-- done: results read from the probe's files/probe.log (outlives logcat); env SEGMODE/SILENCE_MS/TRACE -->
  - [x] P1.4 Run `caps` and prompt 1 on both recognizers × `segmented` true/false with file input. Note `fileInput=ok|refused` per recognizer. **If both refuse file input, stop and ask the operator** about the `say`-aloud fallback before Phase 2.  <!-- done 2026-12-13 -->
    - **Result (prompt 1, 7.9 s, `results/p1-*.log`, `p1t-*.log`):**
      - **File input works on both recognizers.**
      - **segmented (`EXTRA_SEGMENTED_SESSION = EXTRA_AUDIO_SOURCE`):** an exact transcript on both. On-device: 2 segments, 52 partials, first partial at 1.0 s. Default: 2 segments, 39 partials, 1.2 s.
      - **restart (no segmented session) with file audio:** the session runs past the pauses to the end of the file, then `onResults` has **0 words** despite 17 words of partials, on both. File input can't measure restart mode. The WP4 mic runs on the `<oneplus>` did end at pauses with real finals.
      - **segmented (silence-ended, `EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS`):** on-device ends with `CLIENT` and no segments. Default ignores the mode: a normal session that ends at the first pause.
      - **So for WP5's mic** the robust path is **our own `AudioRecord` capture piped in as `EXTRA_AUDIO_SOURCE` in a segmented session**: the mode proven here, ended by closing the pipe at the operator's Stop. That also makes verify-self a file swap. A SURFACE was logged for arch.
  - [x] verify-auto  <!-- done 2026-12-13 after one F9 back-loop -->
    — evidence: the first run, `zsh -lc './scripts/verify-auto.sh'` → rc=1, lintDebug `NewApi` ×5 (API 33 calls in `SpeechProbe.kt`). The fix: `@RequiresApi(TIRAMISU)` on `SpeechProbe` and `SpeechProbeActivity`, and `tools:targetApi="tiramisu"` on the debug-manifest activity (it only runs on the Pixel, API 37).
    — evidence: the re-run, `zsh -lc './scripts/verify-auto.sh'` → rc=0, `verify-auto: OK`. The merged-manifest guard reports "checked 8 requested permission(s)… OK" (`RECORD_AUDIO` allowed, no `INTERNET`). The input-safety pins report "7 input-sending script(s) checked… OK" (the m4wp2 scripts send no input).
    — evidence: `zsh -lc './gradlew assembleRelease'` + `aapt2 dump xmltree AndroidManifest.xml`: the release APK has 0 `SpeechProbe` matches and has the `RecognitionService` `<queries>`; the debug APK has 1 `SpeechProbe` match.
    — evidence: `bash probes/m4wp2/run-probe.sh caps` on the fixed build → `speech-caps sdk=37 … onDevice=true`, `speech-support` ok/installed for both recognizers. `dumpsys activity services com.claudesk.companion.debug | grep -c HidService` → 0, and `logcat -b crash` has 0 debug-app lines.
  - [x] verify-self  <!-- done 2026-12-13: 5/5 PASS (feature-verify-self-runner subagent); no integration boundary: debug-only probe activity + scripts, plus a manifest permission and queries entry that nothing in M2/M3 consumes -->
    - [x] make-audio — evidence: `bash probes/m4wp2/make-audio.sh` → exit 0, 10 non-empty files (7.9–66.5 s), "voice=Samantha files=10"; only `say -o` + `afconvert`; `git check-ignore probes/m4wp2/audio/p01.pcm` → 0
    - [x] gate + release manifest — evidence: `zsh -lc './scripts/verify-auto.sh'` → 0, "checked 8 requested permission(s) … OK"; fresh `assembleRelease`, `aapt2 dump xmltree … app-release.apk | grep -c SpeechProbe` → 0, no INTERNET, RECORD_AUDIO present
    - [x] caps — evidence: `bash probes/m4wp2/run-probe.sh caps` → "speech-caps sdk=37 available=true onDevice=true mic=true"; default cb=1 CANNOT_CHECK_SUPPORT, cb=2 ok first=true enUS=installed, cb=3 first=false; ondevice cb=1 ok enUS=installed
    - [x] dictate p01 ×4 — evidence: `run-probe.sh dictate vs-{ondevice,default}-{seg,noseg} … p 1 1` → one idx=1 line each, heard=true err=none; segmented: full transcript, segments=2; restart: text empty, empties=1 (as in P1.4); crash buffer 0 lines; 0 HID lines from the debug pids
    - [x] no debug HidService — evidence: `dumpsys activity services com.claudesk.companion.debug` → "(nothing)"; release `HidService` still isForeground=true, pid unchanged
  - [x] verify-human  <!-- done 2026-12-13 --> — zero admissible leaves (F11)
  - [x] verify-codify  <!-- done 2026-12-13 -->
    Test scope: full — suite not long (runtimes.md: verify-auto.sh 53s cold; test-check-probes.sh 114s; total 137s this run)
    — new pins in `scripts/test-verify-auto.sh` (structural, file-only): the debug probe has no HID code (KDoc/comments ignored); nothing in `src/main` references `debugprobe`; `SpeechProbeActivity` is declared in the debug manifest only; the main manifest's `<queries>` holds `android.speech.RecognitionService`. Negative checks: an injected `import …hid.HidHub` and a manifest with the queries block removed each fail their pin.
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → 0; all 7 `scripts/test-*.sh` → 0 (test-verify-auto 30/30); `bash probes/test-check-probes.sh` → 0, 74/74 (117s); `bash probes/check-probes.sh` → 0.
    — not codified (on purpose): the device behaviour (recognizer outputs) is the probe's evidence, not a regression target; `run-probe.sh`'s log filter is exercised by every run and gets its guard with Phase 2's probes.md section.

- [x] Phase 2: The matrix, scoring, and the choices for WP5  <!-- done 2026-12-13: on-device primary; AudioRecord → pipe → audio-ended segmented session; biasing off; fixups list (operator approved) -->
  **Observable outcomes:**
  - CLI (state-changing, Pixel as in Phase 1): `probes/m4wp2/run-probe.sh` over all 10 prompts for every configuration that Phase 1 showed works. The configurations are recognizer {ondevice, default} × segmented(audio) × biasing {off, on}, plus the default recognizer with `preferOffline`, and a second-voice (Reed) spot check on the best configuration. *[Revised after Phase 1: restart and silence-segmented modes can't be measured with file audio, see P1.4.]* Each saves `probes/m4wp2/results/<config>.log` with 10 `PROBE dictate … idx=1..10` lines.
  - CLI: `probes/wp4/score-dictation.sh probes/wp4/assets/dictation-prompts.txt probes/m4wp2/results/<config>.log` (raw and `--lenient`) prints a WER line per configuration. `bash probes/wp4/test-score-dictation.sh` still passes. A `probes/m4wp2/score-all.sh` writes the table that goes into `probes.md`.
  - CLI: `probes.md` has a `## M4 WP2: the Pixel's recognizer (2026-12-…)` section with:
    - per recognizer: file input, segmented (yes/no plus segments per prompt), the partial rate (partials per prompt and first-partial ms), the biasing effect (WER and product-term hits, off vs on), and WER raw/lenient;
    - **the choices for WP5** (the primary recognizer, the capture strategy);
    - **the starting `VocabularyFixups` list** (each product term the best configuration still gets wrong, with its observed mishearing);
    - whether `dictationAudio` can be WP5's silent verify-self path.

    `bash probes/check-probes.sh` exits 0 (hygiene), and `bash probes/test-check-probes.sh` passes.
  **Alignment questions:**
  - The recognizer and capture choices for WP5, with the WER and partial-rate evidence (TTS voice, relative only): agree with the pick?
  - (decision) If the on-device recognizer is close (within ~2 points WER) but has fewer partials than the default one, which matters more to you: streaming smoothness or working with no network? The plan leans **on-device primary** (works at conferences with bad Wi-Fi) unless its partials are too sparse to correct on the spot.
  - [x] P2.1 Run the matrix (logcat dumps per configuration; the phone's screen stays on, plugged in).  <!-- done 2026-12-13: 5 Samantha configurations + Reed on both recognizers; 70 prompt runs, 0 errors, lostMs=0 throughout -->
    **Relevance check (before Phase 2):** requester still needs this: yes (WP5's recognizer choice). Requirements unchanged: yes, except the restart and silence modes dropped (P1.4). Still feasible: yes, file input works. No superior alternative: yes. **Verdict:** proceed.
    - `probes/m4wp2/run-matrix.sh` runs the configurations in sequence, then brings the release app back to the front. While the probe is in front, the release app idle-stops its HID link after 10 min (by design), and reopening the app reconnects it.
    - **Incident during the first matrix run (2026-12-13):** configuration 1 completed. Configuration 2's `adb install` (the driver re-installed per configuration) waited ~30 min on Play Protect's "Send app for a security check?" dialog until the operator tapped "Don't send". Configurations 2 and 3 then never started: the probe activity was recreated behind another app without its extras and logged nothing, and each waited out 13 min.
    - **Fixes in the driver:** install only when the APK hash changed; a 45 s install timeout that names the Play Protect dialog; the probe logs `start=` at once and the driver aborts within 20 s without it. The operator turned *Verify apps over USB* off until the final milestone (backlog SURFACE-2026-12-13-RESTORE-PIXEL-DEV-SETTINGS, memory). CLAUDE.md's adb gotchas list gained both lessons.
    - Configurations 2–5 re-ran cleanly with the fixed driver (18:05–18:28), then Reed on-device and default (18:28–18:41).
  - [x] P2.2 `score-all.sh`: scores each configuration (raw + lenient), counts product-term hits (Claudesk, FileVault, Tailscale, adb) and segments/partials per prompt, and prints the table.  <!-- done: tested on perfect/mangled fixtures (0 %/15 of 15, and 0.9 %/11 of 15 with the misses listed) -->
  - [x] P2.3 `probes.md` §M4 WP2: the table, the choices, the fixups list, and the silent verify-self verdict. Add a `wp4`-style guard to `check-probes.sh` if a quoted figure could drift from the logs (the WP4 pattern: guard the doc against the raw dumps).  <!-- done -->
    - **Result:**
      - The **on-device** recognizer wins with both voices: Samantha 1.8 % / 0.6 % (vs default online 6.4 %), Reed 7.4 % (vs 17.5 %). It also streams faster: first partial 0.6–0.8 s vs 1.4–1.5 s, and 5.5–6.3 vs 4.4–5.2 partials/s.
      - The default recognizer with `preferOffline` is identical to on-device. Biasing has no effect on-device and is slightly worse on the default recognizer.
      - Choices: on-device primary; `AudioRecord` → pipe → audio-ended segmented session; biasing off; the fixups list in probes.md.
      - The guard is `check-probes.sh` case `m4wp2-p2`: the three choice lines, the verdict, and every matrix row equal to `score-all.sh`'s output from the raw logs. A drifted figure (1.8 → 1.7) fails it.
  - [x] verify-auto  <!-- done 2026-12-13 -->
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → 0, `verify-auto: OK` (the probe's `start=` line and the driver changes build and lint clean).
    — evidence: `bash -n` on all 4 `probes/m4wp2/*.sh` → ok; `bash probes/check-probes.sh --complete m4wp2-p2` → OK; `bash probes/wp4/test-score-dictation.sh` → 17 passed (the WP4 scorer unchanged); `scripts/check-adb-input-safety.sh` → OK.
  - [x] verify-self  <!-- done 2026-12-13: 2 PASS, 1 FAILED-cosmetic, 2 align CAPTURED (feature-verify-self-runner); no integration boundary (debug probe, scripts, a doc section) -->
    - [x] matrix — evidence: 7 config logs, each idx=1..10 once, 10× err=none, `done=10/10`; a one-prompt re-run (`run-probe.sh dictate vs2-ondevice-p1 ondevice true false false p 1 1`) → exit 0, the **same text** as the committed prompt 1, wer=0.000; release app back in front; vs2 log deleted, git clean
    - [x] scoring — evidence: `score-dictation.sh` raw and lenient → a `condition=… wer=` line for all 7 (e.g. ondevice 0.018/0.006, default 0.064/0.050, Reed 0.074 vs 0.175); `test-score-dictation.sh` → 17/17; `score-all.sh` → exit 0, 7 rows
    - [x] probes.md section  <!-- was FAILED-cosmetic; fixed per P2.verify-human.4: (1) the partial rate is given per second, not per prompt as the outcome names (~192 on-device vs ~160 default per prompt); (2) "every product term the on-device recognizer misses is a spacing or near-sound error that a phone-side map can fix" is contradicted by the Reed misses the section leaves unfixed ("closes", "keystone", "ad", "end of"). Everything else present; `check-probes.sh` and `--complete m4wp2-p2` → OK; `test-check-probes.sh` → 74/74 -->
    - [x] align: the recognizer + capture choices — evidence: on-device primary (default as fallback), own AudioRecord → pipe → audio-ended segmented session, biasing off. Samantha: on-device vs default WER 1.8 % vs 6.4 % (lenient 0.6 vs 5.0), terms 8/15 vs 4/15, partials ~192 vs ~160 per prompt, first partial 0.6 s vs 1.4 s. Reed: 7.4 % vs 17.5 %. preferOffline = on-device.
    - [x] align (decision): streaming vs no-network if close — evidence: the scenario didn't come up; on-device leads on both accuracy (4.6 and 10.1 points) and streaming (more partials, earlier first partial)
  - [x] verify-human  <!-- done 2026-12-13: operator approved all 4 leaves (F13) -->
    - [x] P2.verify-human.1: the WP5 recognizer + capture choices (on-device primary; AudioRecord → pipe → audio-ended segmented session; biasing off): agree?  <!-- operator 2026-12-13: Agree -->
    - [x] P2.verify-human.2: (decision) if dogfooding shows your real voice does better on the online recognizer, which wins: accuracy or working offline?  <!-- operator 2026-12-13: stay on-device -->
    - [x] P2.verify-human.3: (evidence gap) offline was measured as on-device + preferOffline, not a real airplane-mode run: accept, or run airplane mode?  <!-- operator 2026-12-13: accept -->
    - [x] P2.verify-human.4: (cosmetic) probes.md copy, partials per prompt + the "a map can fix every miss" overclaim: fix now (recommended) or accept?  <!-- operator 2026-12-13: fix now; done: per-prompt partials (192 vs 160) and the first-partial ranges added; the overclaim scoped to Samantha, with Reed's unmappable misses named -->
  - [x] verify-codify  <!-- done 2026-12-13 -->
    Test scope: full — last phase
    — new: `probes/m4wp2/test-run-probe.sh` (stub adb, 11 cases). An install stuck on Play Protect → exit 3 in 2 s, naming the dialog and "Don't send". No start line → exit 4, naming what's in front. Unchanged APK → no reinstall; changed APK → reinstall. A normal run saves only its own lines.
    — new: `probes/m4wp2/test-score-all.sh` (5 cases, synthetic logs: a perfect row, a mangled row with misses listed, a short log skipped).
    — new: `test-check-probes.sh` m4wp2-p2 cases (real tree passes; drifted figure, missing capture choice and missing raw log each caught). It also runs both new self-tests. `m4wp2-p2` joined `probes/completed-phases`, so the doc-vs-logs guard runs on every check.
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → 0; all 7 `scripts/test-*.sh` → 0; `bash probes/test-check-probes.sh` → 0, 80/80 (146 s, after the slowdown triage below); `bash probes/check-probes.sh` → OK.

## Current Node
- **Path:** Feature > done (archived)
- **Active scope:** none
- **Blocked:** none
- **Unvisited:** none
- **Open discoveries:** SURFACE-2026-12-13-M4-DICTATION-CAPTURE-VIA-AUDIO-SOURCE (arch, note-and-continue)

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->
[SURFACED-2026-12-13] product:arch (M4 Dictation, `AndroidRecognizer`) — the probe shows a segmented session works when it's ended by its audio source (file → pipe), on both recognizers. The silence-ended segmented mode fails (on-device `CLIENT`) or is ignored (default). WP5 should capture the mic itself (`AudioRecord`) and pipe it in as `EXTRA_AUDIO_SOURCE`, rather than rely on restart-per-segment. Also: the `<queries>` entry is needed for the on-device recognizer.

## Test Triage — probes/test-check-probes.sh slowdown (117 s → 268 s)
Classification: not a failure (all 80 cases pass), a performance regression the new probe data caused in the self-test's own scaffolding
Confidence: high
Evidence: `fresh()` runs `cp -R "$repo/probes"` for every case, which now includes the 23 MB of gitignored TTS audio in `probes/m4wp2/audio/` (plus the gitignored soak captures in `probes/m2wp6/run-*/`)
Action: `fresh()` copies `probes/` without those gitignored, regenerable directories (rsync with excludes); no assertion changes. Re-run and time it.
Correction: the re-time still showed 268 s. Timing the pieces found the real cause: `m4wp2-p2` (now in `completed-phases`) re-scores all 7 logs on every `check-probes.sh` run (+2.3 s × ~60 calls). Action: the guard caches the recomputed table under a hash of the raw logs, the scorers and the prompts, so any change to the evidence still re-scores. The rsync exclude is kept (harmless, smaller scratch copies).

## Code-Quality Review

## Code-Quality Review — m4-wp2-recognizer-probe (ship 63b5b13)

### Strengths
- The probe is isolated by construction: a debug-only activity with its own entry point, pinned by `test-verify-auto.sh`.
- The `m4wp2-p2` guard recomputes every quoted matrix row from the raw logs, with a content-hash cache, and its self-test covers drift, a missing choice and a missing log.
- Both incidents became tested driver behaviour (install-once + Play Protect timeout, the start-line abort, `test-run-probe.sh`).
- `SpeechProbe` cleans up on every exit, and `AudioFeeder` counts dropped audio.
- Reproducible evidence: `make-audio.sh`, and the relative-WER limit is stated.

### Issues
**CRITICAL**
- [FIXED in F40 refactor] [scripts/test-verify-auto.sh:54] The "no HID code in the debug probe" pin is `! grep … | grep -Eq …` under `pipefail`. When a forbidden name is present, `grep -q` exits early, the writer gets SIGPIPE, and the negation turns that into a pass (8/8 in the reviewer's simulation). The guard passes in exactly the case it exists to catch, the very pattern CLAUDE.md bans. Its `awk … | grep -q` sibling has the same shape. → **F40 refactor.**

**MAJOR**
- [FIXED in F40 refactor] [probes/m4wp2/run-probe.sh:32,40] `front()` (`… | grep -m1 …` with an `|| echo unknown` fallback) and `install_if_changed` (`… | grep -q package:`) repeat the pattern. In practice they only garble the abort message. → **folded into the F40 refactor** (same pattern, two lines; disclosed: Mode 3 would otherwise auto-backlog it).

**MINOR**
- [SpeechProbe.kt:163-166] `fail()` logs no `start=` line, so the driver reports "never started" and hides the real reason (no mic permission / no on-device recognizer).
- [SpeechProbe.kt:136,157] A dictate within 5 s of `caps` cancels the delayed `destroy()` of the two caps recognizers (a leak).
- [score-all.sh:41-49] An error line with no `segments`/`partials`/`audioMs` fields (e.g. `no-audio-file`) makes the Python raise `KeyError`, and the scorer and guard die.
- [check-probes.sh:297-299] A partial scorer output is cached despite the error; the row regex skips labels with digits or capitals.
- [probes.md §M4 WP2] The prose figures (192/160 partials per prompt, the ms ranges, "70 prompt runs") aren't covered by the row guard.

### Assessment
The WP delivers what a probe should. The serious problem is in the safety net, where the new HID-isolation pin repeats the documented `pipefail` + `grep -q` race in a negated form. The reviewer suggests a mechanical pin that flags `| grep -q` / `| grep -m` in `scripts/` and `probes/`. The rest is edge-path robustness, fine to backlog.

### If you disagree
Mark a finding `[DISMISSED]` here before `feature-finalize` archives this WIP.

## Ship (2026-12-13)
- Cleanup: clean tree, no TODO/FIXME (only `mktemp` templates); all `probes/m4wp2/results/*.log` are cited evidence (Phase 1 one-prompt runs, the verify-self runs, the matrix).
- Full suite: reused the last-phase codify run (Test scope: full — last phase; gate 0, 7 scripts self-tests 0, test-check-probes 80/80, check-probes OK). Nothing changed since.
- Release: local commit on `main` (no remote; nothing pushed), as for M3.

## Refactor (F40, 2026-12-13)
- **Reproduced first:** the old negated pin `! grep -rhvE … | grep -Eq …`, with a forbidden import at the top of a 109 KB file, falsely passed **8/8**; the here-string form 0/8.
- **Fixed:** all four pipe-into-`grep -q` pins in `scripts/test-verify-auto.sh`. That includes two pre-existing ones: the "dark only" pin, negated over all of `src/main` and the same false-pass shape, and the data-extraction-rules pin. Each captures to a variable and greps a here-string, and a header comment says why. `run-probe.sh`'s `front()` and `install_if_changed` no longer pipe into `grep -m1` / `grep -q`.
- **Proof:** in a scratch repo copy, an injected big HID-import file → "debug probe: no HID code" FAILs 5/5, and an injected `lightColorScheme()` → "theme: dark only" FAILs. The real tree passes 30/30, and `test-run-probe.sh` passes 11/11.
- **Full suite:** `verify-auto.sh` → 0; all `scripts/test-*.sh` → 0; `test-check-probes.sh` → 80/80 (145 s).
- **Scope guard:** a mechanical pin against the pattern (and the pre-existing `probes/wp4b/biometric-sitting.sh:27` hit) is new work → backlog SURFACE-2026-12-13-PIPE-INTO-GREP-Q-NEEDS-A-PIN.

## Retrospect
- **What changed in our understanding:**
  - The recognizers accept a pipe as `EXTRA_AUDIO_SOURCE`, so dictation is testable without sound.
  - Only a segmented session ended by its audio source holds one session across pauses; the silence-ended mode is broken or ignored.
  - So the product design changed: the app should capture the mic itself and pipe it in, rather than restart sessions.
  - The on-device recognizer clearly beats the online default (accuracy and streaming), and biasing strings do nothing.
- **Assumptions that held:** file input would work (the WBS bet on it); the on-device recognizer could be offline-capable and good enough; a scorer-backed guard would keep the quoted numbers honest.
- **Assumptions that were wrong:**
  - The on-device recognizer was invisible without a `<queries>` manifest entry.
  - Restart mode isn't measurable with file audio (an empty final).
  - Re-installing the APK per configuration was harmless: it ran into Play Protect's dialog, and `adb install` waited silently for 30 min.
  - A probe launched behind another app would still run: it was recreated without its extras and logged nothing.
  - My own negated `! … | grep -q` pin "worked" because my negative test used a tiny input. The reviewer proved it false-passes 8/8 on a realistic one, and found a pre-existing pin with the same flaw.
- **Approach delta:**
  - The matrix dropped restart and silence modes and gained a second-voice run on both recognizers, to check the ranking wasn't voice-specific.
  - Airplane mode was replaced by on-device + `preferOffline` (operator accepted).
  - The driver gained install-once + a Play Protect timeout and a start-line abort, with a stub-adb self-test.
  - The doc guard gained a content-hash cache after it doubled the self-test runtime.

**Closure:** Feature complete: M4 WP2 (the Pixel recognizer probe) has shipped. It shows WP5's Dictate key should use the on-device recognizer, fed from the app's own mic through a pipe in one segmented session, with no biasing and a phone-side fix-up map. The evidence and choices are in `workflow-system/product/probes.md` §M4 WP2. Requester = operator: closure notice for self-record.

