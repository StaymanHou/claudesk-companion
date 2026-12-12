---
drive_mode: autopilot
---

# Feature: M2 WP6 — Milestone 2 acceptance (soak, trackpad feel, a full session)

**Workflow:** feature
**State:** Completed 2026-12-12 (ship 71cd507)
**Created:** 2026-12-12
**Entry:** plan (small/simple: a probe WP; no new models, no architecture decisions)
**WBS:** Milestone 2, WP6 (tasks 6.1–6.4). Depends on WP4 and WP5; both shipped.

## Problem Statement
Milestone 2 closes when the release-signed app replaces the travel keyboard and mouse for real work. WP6 is the acceptance probe. It installs the release build, runs an ~1 h soak during ordinary work, takes the operator's trackpad-feel notes and pointer-speed default, and asks one yes/no: "a full working session after login with no physical keyboard or mouse touched". The results go in `probes.md` §M2 acceptance.

Two inputs reshape the WBS text:
- **The soak.** Our link doesn't idle off (SURFACE-2026-12-11-M2-WP6-SOAK-LINK-DOESNT-IDLE; the operator kept it up), so "failed wakes over an hour of idle" would count nothing. The soak instead counts wakes after **forced drops**: Disconnect → Connect from the Mac panel, Mac sleep → wake, and walking out of range and back. It also reads the phone's battery drain over the hour of connected idle.
- **The drag fix comes first.** A Left/Right hold ends when the thumb slides off the button (SURFACE-2026-12-12-QUALITY-BUTTON-HOLD-ENDS-ON-SLIDE-OFF, MAJOR). WP6's hand-on drag check would just rediscover it, so it is fixed first.

**Out of scope:**
- The other WP5 MINORs.
- SURFACE-2026-12-12-DRIVE-KEYBOARD-TRAP-BEFORE-GREENLIGHT. WP6 runs no `drive-keyboard.sh mac`.
- The pending design prior `familiar-device-feel`.

**Back-loop F9b (Phase 1, 2026-12-12): problem statement unchanged.** The app fix was right: the runner timed the release at the lift, ~4.9 s into the drag. The device check was wrong. Its mid-drag "still held" check ran before the finger was down, because `dry_drag`'s guard takes ~2.9 s. Its end check can't tell an early release from a late one. Fix: `HubPointerSink` logs the gesture's length (`ms=`), and the check asserts it.

**Rules for this WP:**
- **The agent never sends input to the Mac.** The operator does all typing and pointing on the Mac, by hand.
- Agent-side checks are phone-side (adb, logcat, uiautomator) or read-only on the Mac (`ioreg`, `system_profiler`).

## Work Tree

- [x] Phase 1: A button hold survives the thumb sliding off the button
  **Observable outcomes:**
  - CLI: `zsh -lc './scripts/verify-auto.sh'` exits 0.
  - CLI (phone only, dry run): `probes/m2wp5/drive-pointer.sh dry com.claudesk.companion.debug <out>` exits 0, including a new check. A 2.4 s `dry_drag` starts on **Left click** and ends on the pad's centre (off the button). It logs exactly one `HID dry-run: pointer gesture` line (2 reports, buttons=1, motion=0), and the line's `ms=` is ≥ 2000. That field is the gesture's length, press → lift; a hold that ended when the finger left the button would read ~500. The old taps still give "2 reports, 1 with buttons". [Revised 2026-12-12 at the F9b back-loop: "~150 dp" and "no buttons-up before the drag's end" had no observable; the sink now logs `ms=`.]
  - CLI: `bash probes/m2wp5/test-drive-pointer.sh` and `bash scripts/test-check-adb-input-safety.sh` exit 0 (the safety pins cover the new drag).
  - CLI: `grep -n "waitForUpOrCancellation" app/src/main/java/com/claudesk/companion/pointer/Trackpad.kt` finds nothing in the button's hold, and the `PointerController.holdButton` KDoc says the hold ends on lift.
  **Alignment questions:**
  - none (the hand-on drag feel is Phase 3's trackpad session)
  - [x] P1.1 In `Trackpad.kt`'s click button, replace `waitForUpOrCancellation()` with a small `awaitLift(pointerId)` helper. It loops on `awaitPointerEvent()` until that pointer's change is no longer pressed, ignoring bounds and consumption. It stays cancellable, so `holdButton`'s `finally` still releases.  <!-- status: done -->
  - [x] P1.2 Fix the `PointerController.holdButton` KDoc (PointerController.kt:34): the hold ends on lift or cancellation, not when the finger leaves the button.  <!-- status: done -->
  - [x] P1.3 Add the slide-off check to `drive-pointer.sh dry`: a `dry_drag` from Left click's centre to a point on the pad. Assert one gesture with the press held to the end. Update the header's usage text, and fix the `sed -n '2,36p'` usage range in passing (it currently cuts off exit codes 3 and 4).  <!-- status: done -->
  - [x] P1.4 (F9b back-loop) `HubPointerSink`'s dry-run summary gains `ms=` (open → close, monotonic clock, injectable `nowMs`); a PointerSinkTest pins it. The slide-off check asserts `ms >= 2000` instead of a mid-drag sleep. Re-verify: `drive-pointer.sh dry` → 0 failures, "slide-off: the press lasted to the lift, 4798 ms".  <!-- status: done -->
  - [x] verify-auto  <!-- status: done (re-run after F9b) -->
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK" (ktlint, lintDebug, unit tests incl. the new PointerSinkTest hold-length case, assembleDebug, manifest guard, input-safety pins: 5 scripts)
    — evidence: `gradlew testDebugUnitTest --tests PointerSinkTest` → exit 0 (the `ms=` summary pinned: 2345 ms and 4800 ms cases)
    — evidence: `bash probes/m2wp5/test-drive-pointer.sh` → exit 0, "4 passed, 0 failed"; `bash scripts/test-check-adb-input-safety.sh` → exit 0, "79 passed, 0 failed"
  - [x] verify-self  <!-- status: done (re-run after F9b) -->
    - [x] verify-auto.sh → exit 0, "verify-auto: OK"; installed APK sha256 030e9e83… = the fresh build — evidence: wp6-p1-rerun/verify-auto.log
    - [x] drive-pointer.sh dry → exit 0, 7/7 ok; slide-off: one gesture "2 reports (buttons=1 motion=0 scroll=0 ms=4639)"; Left/Right taps 2 reports buttons=1 (ms=4, 6). The runner judged the check discriminating: `ms=` is timed in-app from press to release, the finger is off the button by the 2nd of 12 moves, an early release would read ~0.5–0.8 s, and a lift-held drag can't be under 2400 ms. — evidence: "ok - slide-off: the press lasted to the lift, 4639 ms"
    - [x] test-drive-pointer.sh "4 passed"; test-check-adb-input-safety.sh "79 passed"; the pins' tap pattern covers `dry_drag` — evidence: exit 0 both
    - [x] grep waitForUpOrCancellation → KDoc only (Trackpad.kt:190); the hold calls `awaitLift(down.id)` (:173); holdButton KDoc says it ends on lift — evidence: grep
    - First run (before F9b): the app fix was confirmed by timestamps (release at the lift, ~4.9 s in), but the old slide-off check was vacuous → P1.4.
  - [x] verify-human  <!-- status: done --> — zero admissible leaves (F11)
  - [x] verify-codify  <!-- status: done -->
    Test scope: full — suite not long (runtimes.md `./scripts/verify-auto.sh` Last 53s cold, 15s warm)
    — coverage: `PointerSinkTest` pins the `ms=` summary (unit, written at P1.4). The consuming surface, the Left click button in Keyboard & mouse mode, is codified as the on-device scenario `drive-pointer.sh dry` → slide-off (`ms >= 2000`). There's no JVM-level test of `awaitLift`: Compose pointer input needs a device (no compose-ui-test or Robolectric in the gate), so the device driver is the regression test.
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK"; `bash probes/test-check-probes.sh` → "70 passed, 0 failed"; `scripts/test-check-adb-input-safety.sh` "79 passed"; `probes/m2wp5/test-drive-pointer.sh` "4 passed"

- [x] Phase 2: Release build on the Pixel + the soak counter
  **Observable outcomes:**
  - CLI: `zsh -lc './gradlew assembleRelease'` exits 0, and `scripts/check-release-signing.sh` exits 0 (signed by the pinned key).
  - CLI (state-changing, phone: installs the release app `com.claudesk.companion` beside the debug one): `adb install -r app/build/outputs/apk/release/app-release.apk` → `Success`. `adb shell pm list packages com.claudesk.companion` lists both ids. No developer-verification prompt appears (as in M1).
  - CLI: `scripts/check-manifest-permissions.sh` passes on the release merged manifest.
  - CLI (state-changing, phone: Disconnect in the debug app via `--ez hidDisconnect true`, then start the release app): the release app's logcat (`adb logcat --pid $(adb shell pidof com.claudesk.companion)`) shows `HID app registered`, `HID pairedMac adopted` (or an already-remembered Mac), and `HID state Connected` within 15 s. The debug app no longer holds the link. `scripts/check-ui-safe-area.sh com.claudesk.companion "Keyboard & mouse"` passes on the release app.
  - CLI: `bash probes/m2wp6/test-soak.sh` exits 0. `probes/m2wp6/soak.sh count <logcat-file>` reads the app's own wake log (LinkController/HidService lines). Run on fixture logs, it reports `key=value` lines:
    - `wakes`: the link became ready, either `requested` ("connect requested → ready in N ms") or `mac_initiated`, with `ready_ms_max` and `ready_ms_median`;
    - `drops`: "HID conn state=disconnected";
    - `failed_wakes`: "HID connect failed after N ms" (the app's 5 s connect timeout);
    - `down_at_end`: the last "HID state" isn't Connected;
    - `refused`, `pointer_refused`, `send_failed`;
    - `stops`: the service-stop reasons.

    Each fixture gives the expected numbers. One fixture shows a reconnect that never completes and is counted as `failed_wakes=1 down_at_end=1`. [Revised 2026-12-12 at build: the app already logs connect success and failure, so `count` parses those lines instead of inferring a 30 s window from state lines.]
  - CLI: `probes/m2wp6/soak.sh start <out>` starts a background `adb logcat -T` stream, filtered to the release app's lines, into `<out>/logcat.txt`, and records `dumpsys battery` level + time in `<out>/battery-start.txt`. It is read-only on the phone. `soak.sh stop <out>` stops that stream (pid file), records `battery-end.txt` and prints the count + battery drain. A dry start/stop over ~10 s produces both files and `drops=0`, `failed_wakes=0`, `down_at_end=0` lines. `SOAK_SINCE` back-fills from an earlier phone time.
  - CLI: `probes/check-probes.sh` and `scripts/check-adb-input-safety.sh` pass with the new `probes/m2wp6/` files.
  **Alignment questions:**
  - none
  - [x] P2.1 `assembleRelease` → `check-release-signing.sh` → `adb install -r` the release APK on the Pixel (WBS 6.1). Record the build time in `runtimes.md`.  <!-- status: done: assembleRelease 23s, signing check "signed by the pinned release key", manifest guard OK (6 permissions), `adb install -r` → Success (replaced the WP1-era 2026-12-09 release install, same key) -->
  - [x] P2.2 Hand the HID link from the debug app to the release app: Disconnect in debug (debug extra), then launch release. Confirm the release app adopts the Mac and reaches Connected. If both apps contend for the HID registration, record how, and document the switch-over in CLAUDE.md.  <!-- status: done: debug stopped via `--ez hidDisconnect true` ("HID unregistered and proxy closed"); release first launch showed the runtime-permission dialog (the WP1-era install had none granted) → granted with `pm grant` (BLUETOOTH_CONNECT/ADVERTISE, POST_NOTIFICATIONS: the debug app's same set); release: registerApp ok, pairedMac adopted (plugged), "connect requested → ready in 2116 ms", Connected; safe-area guard OK on release. Switch-over documented in CLAUDE.md -->
  - [x] P2.3 `probes/m2wp6/soak.sh` (`start` / `stop` / `count`): a bash 3.2 log parser over the app's own lines (`HID state …`, `HID conn state=…`, `HID connect requested`, `HID input refused`, `HID send failed`) plus the logcat stream and battery snapshots. It reads no typed text (the app logs none).  <!-- status: done: probes/m2wp6/soak.sh start/stop/count; the app already logs the wake instrument (LinkController: "connect requested → ready in N ms" / "link ready (Mac-initiated)" / "connect failed after N ms"), so `count` parses those instead of inferring wakes from state lines. SOAK_SINCE back-fills a late start. Two bugs found by running it: the background stream held the caller's stdout (start never returned under `$(…)`), and the device shell split the `date` format -->
  - [x] P2.4 `probes/m2wp6/test-soak.sh` with fixture logs: a clean hour; 3 forced drops all recovered; one reconnect that never completes; refused input while down.  <!-- status: done: probes/m2wp6/test-soak.sh, 13 cases (count fixtures, de-dup + midnight, other tags, empty; start/stop against a stub adb; unplugged drain; usage) -->
  - [x] verify-auto  <!-- status: done -->
    — evidence: `bash -n probes/m2wp6/soak.sh probes/m2wp6/test-soak.sh` → exit 0
    — evidence: `bash probes/m2wp6/test-soak.sh` → exit 0, "test-soak: 13 passed, 0 failed"
    — evidence: `shellcheck -S warning probes/m2wp6/*.sh` → exit 0, no findings
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK"; `bash probes/check-probes.sh` → OK (hygiene over the new probe files)
  - [x] verify-self  <!-- status: done -->
    - [x] assembleRelease → exit 0; check-release-signing.sh → "signed by the pinned release key (63b6f0104e02…) OK" — evidence: wp6-p2-verify/assemble.txt, signing.txt
    - [x] release install: the pulled base.apk sha256 = app-release.apk (990b67a0f50d…); both package ids listed; no verification screen in the event log (only a background Play Protect scan) — evidence: pm list packages, lastUpdateTime 11:21:15
    - [x] check-manifest-permissions.sh on the release APK → "checked 6 requested permission(s) … OK", no INTERNET — evidence: exit 0
    - [x] hand-over: release logcat "HID app registered" 11:22:09.732 → "HID pairedMac adopted (plugged)" → "connect requested → ready in 2116 ms" → "HID state Connected" 11:22:11.853 (~2.2 s after the post-grant resume); the debug app has no running service ("HID unregistered and proxy closed" 11:21:28); safe-area guard on release → "checked 13 node(s) … OK" — evidence: logcat --uid, dumpsys activity services
    - [x] test-soak.sh "13 passed"; all 9 strings `count` matches have a producer in app/…/hid/ exactly as written (LinkController.kt:115/:124, HidService.kt:244/:462/:534/:572/:632, PointerSink.kt:70) — evidence: grep -rnF 9/9
    - [x] live soak.sh start/stop 10 s → drops=0 failed_wakes=0 down_at_end=0, battery n/a (powered); SOAK_SINCE back-fill → lines=12 wakes=1 ready_ms_max=2116; no logcat stream left after stop — evidence: wp6-p2-verify/dry, since
    - [x] check-probes.sh OK; check-adb-input-safety.sh OK (soak.sh sends no input) — evidence: exit 0 both
  - [x] verify-human  <!-- status: done --> — zero admissible leaves (F11)
  - [x] verify-codify  <!-- status: done -->
    Test scope: full — suite not long (runtimes.md `./scripts/verify-auto.sh` Last 53s cold, 15s warm)
    — coverage: test-soak.sh cases 1–9 cover `count`/`start`/`stop` (scenario level: fixture logs + a stub adb). New case 10 pins the coupling the soak depends on: every log line `count` matches has a producer in `app/…/hid/`, and `soak.sh` still matches each one. Negative control: renaming "HID connect failed after" in a copy of the app → "FAIL - no producer in the app for: 'HID connect failed after '". test-soak.sh is now run by `probes/test-check-probes.sh` (14c). The release install and hand-over are one-off device steps, documented in CLAUDE.md rather than tested.
    — evidence: `bash probes/m2wp6/test-soak.sh` → "15 passed, 0 failed"; `zsh -lc './scripts/verify-auto.sh'` → "verify-auto: OK"; `bash probes/test-check-probes.sh` → "71 passed, 0 failed" (incl. "m2wp6: test-soak.sh passes")

- [x] Phase 3: The operator's acceptance session (soak + trackpad feel + a full session)  <!-- note: the hour-long session and soak were deferred to dogfooding by the operator -->
  **Observable outcomes:**
  - CLI: `probes/m2wp6/soak.sh start <out>` is running before the operator starts (pid alive, `logcat.txt` growing), with the release app Connected.
  - CLI: a session sheet at `<out>/SESSION.md` lists the operator's steps:
    - ~60 min of ordinary work using only the phone;
    - 5 Disconnect → Connect cycles from the Mac panel;
    - one Mac sleep → wake;
    - one walk out of Bluetooth range and back;
    - a few minutes of pointing, clicking, hold-Left drag and two-finger scroll;
    - trying the Speed panel and naming a default.
  - CLI (read-only, Mac): one `ioreg -r -c IOHIDDevice` capture, taken while the operator is typing, shows the Bluetooth HID device with vendor 0x00E0 and usage pairs (1,6) + (1,2). This is the release build as the live HID device.
  **Alignment questions:**
  - Soak: did any input ever fail to arrive after a drop (a wake you had to repeat or work around)? (operator-held: only you saw the Mac's side.)
  - Trackpad feel: notes on pointing, clicks, hold-Left drag (now that the slide-off fix is in) and two-finger scroll. (operator-held)
  - Pointer-speed default: keep 1.00× or set another value? (decision)
  - Full session: a full working session after login with no physical keyboard or mouse touched, yes/no? What forced a fallback, if anything? (operator-held)
  - vision.md wording (decision; backlog SURFACE-2026-12-12-QUALITY-TRACKPAD-DOCS-STALE). Replace "an on-screen trackpoint (IBM TrackPoint "red dot" feel), not a full-screen touchpad" (:23) with "an on-screen laptop-style trackpad with dedicated Left/Right click buttons", and "the trackpoint feel" (:63) with "the trackpad feel". OK?
  - [x] P3.1 Make sure the release app is Connected, then run `soak.sh start` into `probes/m2wp6/run-<date>/`. The run dir is gitignored if it holds raw logcat. Only the counts go into probes.md.  <!-- status: done: the release build (11:21) postdates the Phase 1 edits (Trackpad 11:09, PointerSink 11:14); the strip reads "Connected to the Mac"; `soak.sh start probes/m2wp6/run-2026-12-12` → stream from phone time 11:33:15, battery 100% powered; the run dir is gitignored (`probes/m2wp6/run-*/`); the stream survives between tool calls (pid alive in a later call) -->
  - [x] P3.2 Write `SESSION.md` (the operator's steps above, with a place for notes), and open it for the operator.  <!-- status: done: probes/m2wp6/run-2026-12-12/SESSION.md written. Not `open`ed: project CLAUDE.md forbids taking the shared Mac's focus, so the steps go in chat -->
  - [x] verify-auto  <!-- status: done (no code changed in this phase; the run dir is gitignored) -->
    — evidence: `git status --short probes/m2wp6/` → only the tracked soak.sh/test-soak.sh (untracked as a whole dir, run-2026-12-12/ excluded by .gitignore); `bash probes/check-probes.sh` → OK; stream pid alive
  - [x] verify-self  <!-- status: done -->
    - [x] capture running: pid 42891 + child `adb logcat … --uid=10395,1010395 -T 12-12 11:33:15.000` (the release uid), device attached; strip "Connected to the Mac"; installed release sha256 = the local build (990b67a0…) — evidence: ps, uiautomator dump, soak.sh count → lines=0 (idle link)
    - [x] SESSION.md has all six steps; each is possible in the release app (Mac panel Disconnect/Connect: ConnectionStrip.kt:126/:131; Speed → PointerSpeedSheet 0.25–4× + Default speed). Runner note: the Mac panel closes after Disconnect, so Connect is the strip's button; the sheet was updated to say so — evidence: uiautomator nodes 'Mac', 'Speed', 'Trackpad', 'Left click', 'Right click'
    - [x] ioreg (idle, link up): a Bluetooth IOHIDUserDevice, VendorID 224 (0x00E0), DeviceUsagePairs (1,6) (1,2) (1,1); the debug app has no HidService. A capture during typing is still to come in the session — evidence: wp6-p3-verify/ioreg.txt
    - [x] align: soak / trackpad feel / full session — the evidence comes from the session (capture empty so far: drops=0 failed_wakes=0)
    - [x] align: speed default (decision) — the source default is 1.00× (TrackpadGain.DEFAULT_SPEED); the stored value isn't readable (release isn't debuggable; the panel needs a tap)
    - [x] align: vision.md wording (decision) — L23 "…pointing uses an on-screen trackpoint (IBM TrackPoint "red dot" feel), not a full-screen touchpad."; L63 "…HID typing of dictated text, the trackpoint feel."
  - [x] verify-human (the session itself: the operator works ~1 h and answers the alignment questions)  <!-- status: done; the hour-long session was deferred to dogfooding by the operator -->
    - [x] P3.verify-human.1: full session, phone only, with no physical keyboard or mouse: yes/no, any fallback  <!-- status: DEFERRED by the operator (2026-12-12): "I won't be using it for 1 hour tho. I guess i'll just naturally dogfood it once it's released. and provide feedback afterward" → backlog SURFACE-2026-12-12-M2-DOGFOOD-FEEDBACK -->
    - [x] P3.verify-human.2: soak: did input ever fail to arrive after a drop (Disconnect/Connect ×5, Mac sleep/wake, out of range)?  <!-- status: DEFERRED to dogfooding (same reply). The capture stays running (probes/m2wp6/run-2026-12-12, from 11:33) to count natural use → SURFACE-2026-12-12-M2-DOGFOOD-FEEDBACK -->
    - [x] P3.verify-human.3: trackpad-feel notes (pointing, clicks, hold-Left drag with thumb drift, two-finger scroll)  <!-- status: operator: "all good" (the feel was approved in hand at WP5; the hold-Left drift fix isn't yet tried in hand, so it goes to dogfood feedback) -->
    - [x] P3.verify-human.4: (decision) pointer-speed default: keep 1.00× or another value  <!-- status: keep 1.00× ("all good" to the recommendation) -->
    - [x] P3.verify-human.5: (decision) vision.md :23/:63 trackpoint → trackpad wording  <!-- status: approved ("all good" to the recommendation) → P4.3 -->
  - [x] verify-codify  <!-- status: done -->
    Test scope: full — suite not long (runtimes.md `./scripts/verify-auto.sh` 15s warm)
    — coverage: no code changed in this phase. The kept speed default 1.00× is already pinned by `PointerSettingsTest` (`assertEquals(1f, PointerSettings.DEFAULT_SPEED)`). Session answers are data for Phase 4, not behaviour.
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → "verify-auto: OK"; the soak stream is still alive

- [x] Phase 4: Record the verdicts and close the M2 exit criteria
  **Observable outcomes:**
  - CLI: `soak.sh count probes/m2wp6/run-2026-12-12/logcat.txt` prints the counts so far. [Revised 2026-12-12: the operator deferred the hour-long session to dogfooding, so the capture keeps running (no `stop`) and SURFACE-2026-12-12-M2-DOGFOOD-FEEDBACK carries the stop + final count.]
  - CLI: `workflow-system/product/probes.md` has a `## M2 acceptance (WP6)` section recording:
    - the soak: duration, drops by cause, wakes, failed wakes (target 0) and battery drain;
    - the trackpad-feel notes;
    - the chosen speed default;
    - the full-session yes/no with any fallback;
    - an overall M2 verdict.

    `probes/check-probes.sh` passes on it (hygiene: no real device or host names).
  - CLI: if the operator picked a speed default other than 1.00×, `PointerSettings.DEFAULT_SPEED` equals it, a unit test pins it, and `verify-auto.sh` exits 0. Otherwise no code change.
  - CLI: every failed wake or fallback has a backlog SURFACE, or was fixed before close (`grep -c "SURFACE-2026-12-" workflow-system/state/backlog.md` grows by the number of failures). SURFACE-2026-12-07-M2-HID-SOAK-AND-POINTER-BASELINE and SURFACE-2026-12-11-M2-WP6-SOAK-LINK-DOESNT-IDLE are ready to resolve at finalize. [Revised 2026-12-12: no failures were observed; the deferred measurement is SURFACE-2026-12-12-M2-DOGFOOD-FEEDBACK. The two older soak items are superseded: the pointer baseline is done, the soak was reshaped and its instrument built, and the measurement moves to the new item.]
  - CLI: if the operator approved the wording, `grep -n -i "trackpoint" workflow-system/product/vision.md` returns nothing.
  **Alignment questions:**
  - none (the verdicts are the operator's own Phase 3 answers, recorded)
  - [x] P4.1 `soak.sh stop`; write probes.md §M2 acceptance from the counts and the operator's answers (WBS 6.4).  <!-- status: done: probes.md §M2 acceptance (WP6, 2026-12-12) written: release build, drag hold, soak instrument + live capture counts (wakes=0 drops=0 failed_wakes=0; 85 lines of the operator's typing, IME lengths only), pointer (1.00× kept), verdicts, M2 go provisional; frontmatter updated 2026-12-12; check-probes.sh OK -->
  - [x] P4.2 Apply the speed default (if changed), with a test.  <!-- status: no-op: 1.00× kept (operator); already pinned by PointerSettingsTest -->
  - [x] P4.3 Apply the vision.md wording (if approved).  <!-- status: done: vision.md :23 → "an on-screen laptop-style trackpad with dedicated Left/Right click buttons", :63 → "the trackpad feel"; `grep -i trackpoint vision.md` → none -->
  - [x] P4.4 Each failure → a backlog SURFACE (or a fix, if small and the operator wants it before M2 closes).  <!-- status: done: no failures observed. Added SURFACE-2026-12-12-M2-DOGFOOD-FEEDBACK (the deferred full session + soak, with the stop/count command) -->
  - [x] verify-auto  <!-- status: done -->
    — evidence: `bash probes/check-probes.sh` → OK (hygiene over probes.md §M2 acceptance); `grep -c '^## SURFACE-2026-12-12-M2-DOGFOOD-FEEDBACK' backlog.md` → 1; `grep -n '^## M2 acceptance' probes.md` → present; `grep -ci trackpoint vision.md` → 0
  - [x] verify-self  <!-- status: done -->
    - [x] `soak.sh count` on the live capture → lines=85 (the operator's typing, IME lengths only) wakes=0 drops=0 failed_wakes=0; stream pid 42891 alive, no stop run — evidence: exit 0
    - [x] probes.md §M2 acceptance: every claim matches the evidence (6 permissions/no INTERNET, the pm grant, 2116 ms, the operator quote, the counts, 1.00×, ioreg); the deferral is recorded honestly (soak and full session "not run", M2 "go, provisional"); check-probes OK. Cosmetic, fixed in place: the slide-off line misquote → verbatim "2 reports (buttons=1 motion=0 scroll=0 ms=4639)"; added the n/a battery note (capture started on mains at 100%) — evidence: runner cross-check, PointerSink.kt:68
    - [x] speed 1.00× kept: DEFAULT_SPEED = 1f pinned by PointerSettingsTest; the app diff is Phase 1 files only — evidence: grep, git diff --stat
    - [x] backlog: SURFACE count 11 → 12 (only the new DOGFOOD-FEEDBACK item); it stands alone and its stop/count commands match soak.sh's interface; the two old soak items are ready to resolve at finalize — evidence: grep -c
    - [x] vision.md: no "trackpoint"; the diff is exactly 3 hunks (updated:, L23, L63) and reads correctly — evidence: git diff
  - [x] verify-human  <!-- status: done --> — zero admissible leaves (F11)
  - [x] verify-codify  <!-- status: done -->
    Test scope: full — last phase
    — coverage: a docs-only phase. No new behaviour; the soak counter's pins (test-soak.sh case 10) and PointerSettingsTest already cover what the docs claim.
    — evidence: `gradlew clean` then `zsh -lc './scripts/verify-auto.sh'` → "verify-auto: OK" (20s); `bash probes/test-check-probes.sh` → "71 passed, 0 failed" (110s)

## Code-Quality Review — m2-wp6-acceptance

### Strengths
- The drag-hold fix is small and in the right place. `awaitLift(down.id)` (Trackpad.kt:195-200) follows one pointer to its lift and stays cancellable, so `holdButton`'s `finally` still releases the button. That keeps the "every gesture loop cancels in a `finally`" convention, and its KDoc says why it differs from `waitForUpOrCancellation`.
- The F9b back-loop replaced a check that could not fail with one that can: `ms=` from an injected monotonic clock, pinned by a unit test, and asserted on the device against an early release of about 500 ms.
- `test-soak.sh` case 10 ties each counted log line to the app line that writes it, with a recorded negative control.
- `soak.sh` follows the project's shell rules: pipefail-safe, `</dev/null` on every adb shell, the device-shell quoting, a detached stream, no input sent, and raw captures gitignored.
- The docs are honest about what was not run: the soak and the full session are "not run", the verdict is "go, provisional", and the backlog item gives exact commands.

### Issues
**CRITICAL**
- (none)

**MAJOR**
- [probes/m2wp6/soak.sh:27,32,57,73] `down_at_end` ("the last `HID state` line isn't Connected") is part of the soak's pass rule, but the app's logging doesn't support it in either direction.
  - **False pass:** a service stop (idle stop, user Disconnect) detaches before `teardown()`, and the final Unregistered isn't logged (HidService.kt:154-159, 588, 630-633), so a log that ends with the link stopped reads `down_at_end=0`.
  - **False fail:** a Mac-sleep drop while the app is in the background logs `HID state Registered` and never reconnects (`connectIfWanted` needs `uiVisible`, :219-222), so it reads `down_at_end=1` although nothing failed.
  - Fixture 2 (test-soak.sh:38-40) shows a sequence the detach-first path doesn't log.
  - This matters because the instrument turns M2's "go, provisional" into a final verdict, and dogfooding will hit both cases.

**MINOR**
- [probes/m2wp5/drive-pointer.sh:148, :201] `read -r … <<<"$(box …)" || {…}` never takes the `||` branch: a here-string always gives `read` a line. If the node is missing, the banner-gated `dry_drag` runs from (0,0) into the status bar. Capture the output into a variable and check it is non-empty first.
- [probes/m2wp6/test-soak.sh:146-153] The "soak.sh still matches" grep scans the whole file, header included. 6 of the 9 patterns appear in the header, so deleting the awk regexes wouldn't fail the test. Restrict the grep to the `count()` body.
- [probes/m2wp6/soak.sh:51-61; test-soak.sh:89-91] Only `lines` is limited to ` Companion: `. The other matchers fire on any tag, so the "other tags ignored" fixture claims more than it tests.
- [probes/m2wp6/soak.sh:94,118-124] `stop` and `start` trust `stream.pid` without checking that the pid is still the stream, which is a risk after a reboot. A stream blocked in `adb wait-for-device` handles TERM late, so it can be orphaned.
- [CLAUDE.md:46] The Project Structure `probes/` line doesn't list `m2wp6/`.

### Assessment
The app change is minimal and correct, and the probe tooling is careful and well tested. The main gap is meaning: `down_at_end` and the header's pass rule assume a scripted session with the app in front. Detach-before-teardown and background-only reconnect make that signal unreliable in the unscripted dogfooding that M2's final verdict now depends on, so fix it before the dogfood `soak.sh stop`. The other findings are small test-strength and guard-correctness fixes.

### If you disagree
Edit this section and mark a finding `[DISMISSED]` before `feature-finalize` archives the WIP.

## Retrospect
- **What changed in our understanding:**
  - An on-device check can pass while proving nothing. The first slide-off check's mid-drag sleep fired before the touch-down (the guard takes ~2.9 s), and its end check couldn't tell an early release from a late one. Logging the gesture's own length (`ms=`) made the check able to fail.
  - The app already logged a wake instrument (LinkController's "ready in N ms" / "connect failed"). Reading it beat inferring wakes from state lines.
- **Assumptions that held:**
  - The release key and the WP1-era install upgraded in place.
  - The release app adopted the bonded Mac by itself, ready in ~2 s.
  - The drag fix was a two-line change.
- **Assumptions that were wrong:**
  - **The hour-long soak and full session would run inside WP6.** The operator deferred them to natural dogfooding, so M2 closes as go, provisional.
  - **The release install would be ready to use.** It had none of its runtime permissions, so it opened in the system dialog, and they were granted with `pm grant`.
  - **soak.sh would work first time.** It had two bugs that only a live run showed: the background stream held the caller's stdout, and the device shell split the `date` format.
  - **The soak's `down_at_end` pass rule would hold.** The review found it assumes a scripted, UI-in-front session; a backlogged MAJOR covers it.
- **Approach delta:**
  - Phase 1 back-looped once (F9b) to rework the vacuous check.
  - Phase 2 parsed the app's wake log instead of state lines, and added `SOAK_SINCE` for back-fill.
  - Phase 3 became a deferral, with the capture left running.
  - Phase 4 recorded "not run" honestly rather than a soak result.

**Closure (requester = operator; for your own record):** M2 WP6 has shipped. The release app is on the phone and holds the link, the drag hold survives a drifting thumb, and a soak capture counts your everyday use. M2 is go, provisional, until your dogfood feedback, tracked in backlog SURFACE-2026-12-12-M2-DOGFOOD-FEEDBACK.

## Current Node
- **Path:** Feature > finalize (complete) → refactor (F18: the review's 1 MAJOR + 5 MINOR, all in WP6's own files)
- **Active scope:** none
- **Blocked:** none
- **Unvisited:** none
- **Open discoveries:** SURFACE-2026-12-12-M2-DOGFOOD-FEEDBACK

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->
[SURFACED-2026-12-12] Phase 3 verify-human — the operator deferred the hour-long session to dogfooding → SURFACE-2026-12-12-M2-DOGFOOD-FEEDBACK.
[F9b-2026-12-12] P1.verify-self — The runner found the new slide-off check vacuous: its mid-drag check fired before the finger was down, and its end check couldn't tell an early release from a late one. The app fix itself was confirmed by timestamps. The check was reworked around a logged hold length (P1.4).
