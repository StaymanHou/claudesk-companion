# Backlog

## Code-quality findings — m4-wp2-recognizer-probe (2026-12-13)
- **Pointer:** 5 open MINOR findings from the WP2 code-quality review, see [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md) → `# m4-wp2-recognizer-probe — 2026-12-13`. Its CRITICAL (a negated pipe-into-`grep -q` pin that passed when it should fail) and MAJOR (the same pattern in `run-probe.sh`) were fixed in the F40 refactor.
  - 5 MINOR: `fail()` logs no start line; caps recognizers can leak; `score-all.sh` dies on an error line; the guard caches partial output and its row regex is narrow; prose figures unguarded.
- **Priority:** low (all)
- **Status:** deferred — carry to next cycle (M4 closed 2026-12-18)
- **Pickup shape:** WP5 didn't touch the WP2 probe or scorer (it has its own driver), so both halves are a small paydown task: the probe/scorer items in `probes/m4wp2/`, the guard items in `check-probes.sh`.

## Code-quality findings — m3-wp5-acceptance (2026-12-13)
- **Pointer:** 4 open findings from the WP5 (+ SecretRun task) code-quality review, see [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md) → `# m3-wp5-acceptance — 2026-12-13`. (Its MAJOR, the real password's length in the committed record, was fixed before finalize.)
  - 4 MINOR: "`sendReport` false = drop" overstates delivery; `secretLink.send`'s null branch is silent; two overlapping SecretRun drop tests; the notification title ignores the debug label.
- **Priority:** low (all)
- **Status:** deferred — carry to next cycle (M3 closed 2026-12-13)
- **Pickup shape:** fold into the next `hid/` touch; the notification title is a one-liner.

## Code-quality findings — m3-wp4-unlock-key (2026-12-12)
- **Pointer:** 7 open findings from the WP4 (Unlock key + HidUnlocker) code-quality review, see [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md) → `# m3-wp4-unlock-key — 2026-12-12`. (Its MAJOR, the per-key link check, was fixed 2026-12-13.)
  - 7 MINOR: a dead `completing` field; `GatePort` silent on a null gate; the deadline message if the thread is only late; `packedPrintable` allocates a Key per character; `UnlockKeyModel` file/test placement; duplicated PromptFlow wiring; HidHubTest reset leaves a secret in flight.
- **Priority:** low
- **Status:** deferred — carry to next cycle (M3 closed 2026-12-13)
- **Pickup shape:** the MINORs fold into any later `secrets/` / `hid/` touch.

## SURFACE-2026-12-15-DRIVE-UNLOCK-LINE-COUNT-LOG-MARKS
- **Source:** feature:build (M4 WP1 Phase 1)
- **Target level:** product:wbs (a small paydown task)
- **Type:** bug
- **Summary:** `probes/m3wp4/drive-unlock.sh` marks the phone's log by line count (`mark() { dump | wc -l; }`, `since() { dump | tail -n +N; }` over `adb logcat -d`). Once a busy phone's ring buffer wraps (minutes), old lines drop, the count shrinks, and `since` skips the new lines, so a wait times out or an absence check passes vacuously.
- **Context:** M4 WP1's driver had the same shape and failed every wait on its first dry run (2026-12-15); it now marks by the phone's clock: `adb shell "date +'%m-%d %H:%M:%S.%N'" | cut -c1-18`, then `adb logcat -d -s 'Companion:*' -T "$mark"`.
- **Suggested action:** switch drive-unlock.sh's `mark`/`since` to the clock form (copy from `probes/m4wp1/drive-focus.sh`), and pin it in its self-test. Consider amending CLAUDE.md's "mid-run log assertions read the phone's buffer" rule with "mark by time (`-T`), not line count".
- **Priority:** medium
- **Status:** deferred — carry to next cycle (M4 closed 2026-12-18)

## SURFACE-2026-12-13-PIPE-INTO-GREP-Q-NEEDS-A-PIN
- **Source:** feature:refactor (M4 WP2 review CRITICAL)
- **Target level:** product:wbs (a small guard task, any milestone)
- **Type:** tech-debt
- **Summary:** CLAUDE.md bans piping into `grep -q` / `grep -m` under `pipefail`, but nothing enforces it. M4 WP2 shipped two negated pins in `scripts/test-verify-auto.sh` that falsely passed (8/8 on a 109 KB input), and the pre-existing "dark only" pin had the same shape over all of `src/main`. All were fixed in the F40 refactor. One pre-existing hit remains: `probes/wp4b/biometric-sitting.sh:27` (`printf … | grep -qE`, an M1 driver).
- **Context:** the reviewer's assessment: "the pattern keeps recurring, so a mechanical pin is worth considering". It recurred in M4 WP3 (`drive-companion.sh`, review CRITICAL, fixed in its refactor 2026-12-16).
- **Suggested action:** extend `scripts/check-adb-input-safety.sh` (or add `scripts/check-shell-pitfalls.sh`, run by the gate) to flag `| grep -q…` and `| grep -m…` in non-comment lines of `scripts/` and `probes/` `*.sh`, with an allow-list for reviewed exceptions; fix `biometric-sitting.sh:27`; self-test it.
- **Priority:** medium
- **Status:** deferred — carry to next cycle (M4 closed 2026-12-18)

## SURFACE-2026-12-13-RESTORE-PIXEL-DEV-SETTINGS
- **Source:** feature:build (M4 WP2 Phase 2), operator request
- **Target level:** product:finalize (the **final** roadmap milestone's cycle close, currently M7)
- **Type:** gap
- **Summary:** For development, the operator turned **off** Developer options → *Verify apps over USB* on the Pixel 8a (2026-12-13), after Play Protect's "Send app for a security check?" dialog silently blocked a driver's `adb install` for ~30 min. USB debugging is on as well. Both are loosened only while development lasts.
- **Context:** the Pixel is the operator's main phone too. Operator: "when we reach the final milestone, remind me to turn it back on and disable the usb debugging". Memory `restore-pixel-security-at-final-milestone`.
- **Suggested action:** at the final milestone's `/product-finalize`, remind the operator to (1) turn *Verify apps over USB* back on and (2) turn USB debugging off (and Wireless debugging, if on). The operator changes both settings; the agent never does.
- **Priority:** medium
- **Status:** deferred — open on purpose until the final milestone closes

## SURFACE-2026-12-12-DRIVERS-READ-UNFLUSHED-LOGCAT-FILE
- **Source:** feature:verify-human (M3 WP4 Phase 3)
- **Target level:** product:wbs
- **Type:** bug
- **Summary:** Device drivers stream `adb logcat -s 'Companion:*' >"$out/logcat.txt" &` and then grep that file mid-run. `adb logcat` can hold a few quiet lines unflushed until the stream is stopped.
- **Context:**
  - `drive-unlock.sh capture` missed its one `HID dry-run: secret: 6 keys` line this way: it was in the phone's buffer, and in the file only after the stream was killed.
  - A positive check then fails noisily, but an **absence** check ("no prompt line", "no secret line") can pass **vacuously**.
  - drive-unlock.sh is fixed: its waits and `since` read `adb logcat -d`.
  - `probes/m3wp3/drive-sheet.sh` (its end-of-run greps run after `log_stop`, so they are probably safe) and `probes/m2wp4/drive-keyboard.sh` (its `wait_for` / `since` read the streamed file mid-run) use the same pattern.
  - **Seen again 2026-12-17 (M4 WP8 verify-self):** `probes/m4wp5/drive-dictation.sh dry` failed once on `logcheck: no 'dictation: start recognizer=' line`: its streamed `all.log` began at `dictation: segment 1`, though the same run's live `adb logcat -d` check had seen `dictation: start recognizer=ondevice`. The re-run passed. So `logcheck.py` reading the streamed file is flaky at its start as well as its end.
- **Suggested action:** move every mid-run read to `adb logcat -d` (keep the streamed file as the record), or stop the stream before each assertion; then audit the other drivers' absence checks (m2wp5 drive-pointer, m2wp6 soak).
- **Priority:** medium
- **Status:** deferred — carry to next cycle (M3 closed 2026-12-13)

## Code-quality findings — m3-wp3-biometric-prompt-and-sheet (2026-12-12)
- **Pointer:** 4 open findings from the WP3 (biometric prompt + Mac password sheet) code-quality review, see [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md) → `# m3-wp3-biometric-prompt-and-sheet — 2026-12-12`. The 2 MAJORs and 3 MINORs (STALE, public cancel, the composition write) were resolved by M3 WP4 Phase 1.
  - 4 MINOR: `generate`'s broad NO_BIOMETRIC mapping; narrow Invalidated copy; `NO_CRYPTO` double meaning; a `run-as` failure that reads as a pass in drive-sheet.sh.
- **Priority:** low
- **Status:** deferred — carry to next cycle (M3 closed 2026-12-13)
- **Pickup shape:** small; fold into any later `secrets/` change.

## Code-quality findings — m3-wp2-password-vault-core (2026-12-12)
- **Pointer:** 2 open findings from the WP2 (PasswordVault core) code-quality review, see [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md) → `# m3-wp2-password-vault-core — 2026-12-12`. The 4 MAJORs and 2 MINORs were resolved by M3 WP3; the arch-drift MINOR by WP2's finalize.
  - 2 MINOR: newer-blob-by-mtime; a test idiom.
- **Priority:** low
- **Status:** deferred — carry to next cycle (M3 closed 2026-12-13)
- **Pickup shape:** small; fold into any later `secrets/` change.

## SURFACE-2026-12-12-DEBUG-HID-CONNECTS-BEFORE-HIDDISCONNECT
- **Source:** feature:verify-self (M3 WP3 Phase 2)
- **Target level:** product:wbs
- **Type:** bug
- **Summary:** On a cold debug process (right after `installDebug`), a launch with `--ez hidDisconnect true` in the intent still let the debug app's HID service connect to the Mac ("HID connect requested → ready in 1226 ms", "HID state Connected") about 0.5 s **before** "debug hidDisconnect=true" was logged and the service stopped. The same launch on a warm process didn't connect. CLAUDE.md (and `check-vault-selftest.sh`, `drive-sheet.sh`) rely on "launch with `hidDisconnect` in the same intent, so the debug HID service never starts".
- **Context:** M3 WP3 Phase 2 verify-self, run 1, logcat in the session scratchpad (`sheet-run1/logcat.txt` lines 2–3). Nothing was sent: no taps had happened yet, and the service stopped within ~0.6 s. But for that moment two apps' HID services were up, which "one HID service at a time" (CLAUDE.md, M2 WP6) says was never tested, and the release app's link may have dropped. The connect began ~1.5 s before the overrides were handled, so something starts the service before `MainActivity.onCreate` processes the intent's extras (`relaunch` is a single `am start -W`). Pre-existing M2 code, not WP3. **Reproduced** on the Phase 2 re-run (16:02:12, ~0.8 s, again right after `installDebug`), while the release app had no process at all.
- **Suggested action:** find what starts `HidService` on a cold launch before `DebugOverrides.handle` runs (check `onCreate`'s order, any process-start path in `HidHub`, and whether `UiPresence`/`onStart` races `onNewIntent`). Make the debug override apply before any connect (e.g. read the `hidDisconnect` extra in `onCreate` before anything can start the service), then pin it with a cold-launch check: install, launch with `hidDisconnect`, and assert no `HID connect requested` line.
- **Priority:** medium
- **Status:** deferred — carry to next cycle (M3 closed 2026-12-13)

## Code-quality findings — m2-wp5-trackpoint (2026-12-12)
- **Pointer:** 3 open findings from the WP5 (trackpad) code-quality review, see [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md) → `# m2-wp5-trackpoint — 2026-12-12`. Both MAJORs (the vision.md wording, the button hold ending on slide-off) and the driver usage-range MINOR were resolved by M2 WP6.
  - 3 MINOR: leftover trackpoint/nub names; the speed mode's restore; the dry_drag/hid_move duplication.
- **Priority:** low (all)
- **Status:** deferred — carry to next cycle (M2 closed 2026-12-12)
- **Pickup shape:** the MINORs fit any later pointer touch.

## Code-quality findings — m2-wp4-keyboard-mode (2026-12-11)
- **Pointer:** 6 MINOR findings from the WP4 code-quality review (KDoc accuracy ×2, a partial-batch notice, an API visibility, the enum-name ↔ shell-pin coupling, KeyMapperTest's relative paths). See [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md) → `# m2-wp4-keyboard-mode — 2026-12-11`. The CRITICAL and 2 MAJORs were fixed in WP4's refactor.
- **Priority:** low (all)
- **Status:** deferred — carry to next cycle (M2 closed 2026-12-12)
- **Pickup shape:** one small paydown task, or folded into WP5 when it touches the same files.

## SURFACE-2026-12-12-DRIVE-KEYBOARD-TRAP-BEFORE-GREENLIGHT
- **Source:** session-reflect (after M2 WP5)
- **Target level:** product:wbs
- **Type:** bug
- **Summary:** `probes/m2wp4/drive-keyboard.sh` `macrun` (line ~141) and `launchrun` (~195) set their `tell application "TextEdit" to close …` EXIT trap before `mac_focus_scratch` checks MAC_GREENLIGHT, so a run without the greenlight exits 4 and the trap can start TextEdit on the shared Mac. This is the same bug M2 WP5 verify-self found and fixed in `probes/m2wp5/drive-pointer.sh`.
- **Context:** found at WP5 reflect by grepping for the pattern. Not triggered so far, because every WP4 Mac run had the greenlight.
- **Suggested action:** call `_mac_greenlit` first in both functions (as `drive-pointer.sh macrun` now does), and add a stub-binary self-test like `probes/m2wp5/test-drive-pointer.sh` to `probes/m2wp4/test-drive-keyboard.sh`. A one-file task.
- **Priority:** medium
- **Status:** deferred — carry to next cycle (M2 closed 2026-12-12)

## SURFACE-2026-12-11-FAKE-PAIRED-MAC-KEEPS-LIVE-LINK
- **Source:** feature:verify-self (M2 WP4 Phase 2)
- **Target level:** product:wbs
- **Type:** gap
- **Summary:** The debug extra `--es fakePairedMac 00:00:00:00:00:01` only changes which Mac a *new* connect targets. When the link to the real Mac is already up, the app stays "Connected to the Mac", so a check that relies on the fake Mac to make input refusable would still type on the shared Mac.
- **Context:** M2 WP4 Phase 2 verify-self, 2026-12-11. The runner noticed the strip still read Connected after the relaunch and didn't tap. It got a refusing state with Disconnect → Connect (the new service tries the fake Mac and fails after 5 s). From WP4 on, a Gboard tap with a live link types on the Mac.
- **Suggested action:** Make `fakePairedMac=set` drop a live link to any other host (`dropLink` + disconnect), or have it refuse while connected. Note the caveat next to the extras in CLAUDE.md. Meanwhile, device checks that tap keys use `--ez hidDryRun true`.
- **Priority:** medium
- **Status:** deferred — carry to next cycle (M2 closed 2026-12-12)

## SURFACE-2026-12-11-FLAKY-HYGIENE-FIXTURE-2B
- **Source:** feature:verify-codify (M2 WP3 Phase 1)
- **Target level:** product:wbs
- **Type:** bug
- **Summary:** `probes/test-check-probes.sh` test 2b ("build output / local.properties / binary files skipped") fails about 1 in 4 full runs and passes on retry. The same fixture run alone with `check-probes.sh` passed 6/6, so the flake comes from the sequence (shared scratch state between steps, e.g. `fresh()` uses `rm -rf "$scratch"/*`, which leaves dot-directories such as `.gradle`), not from the scanner.
- **Context:** M2 WP3 Phase 1 codify, 2026-12-11. The gate doesn't run the self-tests yet (SURFACE-2026-12-09-QUALITY-GATE-SKIPS-GUARD-SELFTESTS), so this hasn't bitten the gate. It will once it does.
- **Suggested action:** print the scanner's output when 2b fails, run the suite in a loop until it reproduces, and make `fresh()` clear dot-entries too (or use a new mktemp dir per fixture). **Lead (2026-12-11, WP3 codify):** a pipefail + `| grep -q` SIGPIPE race made the guard pins and the wp5-p1 self-test nondeterministic; it was fixed in check-adb-input-safety.sh and check-probes.sh, after which 2b passed 3/3 full runs. Check whether 2b had the same cause (any remaining early-exit reader in a pipe under pipefail) before closing.
- **Priority:** low
- **Status:** deferred — carry to next cycle (M2 closed 2026-12-12)

## SURFACE-2026-12-09-M6-SESSION-VIA-CLAUDE-APP-REMOTE-CONTROL
- **Source:** operator idea, dictated during M2 WP2 (2026-12-09)
- **Target level:** product:roadmap (Milestone 6: Session mode; possibly M7 remote)
- **Type:** gap
- **Summary:** Instead of building Session mode (M6), use the official Claude mobile app. The companion gets a button that turns on Claude Code **Remote Control** for one chosen session, then opens the Claude app, ideally straight to that session. Operator: "could be a good enough solution for me so that we don't have to build it out ourselves."
- **Context:** M6 as planned needs a Claudesk-side stream of one workspace's CC pane plus input into it (an inbox feature-request), and the phone-side rendering. The idea swaps that for (1) a way to enable Remote Control on a specific session from the phone, which probably needs Claudesk (M5's link, or a hotkey/slash command in that session); (2) launching the Claude app, plus a deep link to the session, whose existence is unverified. **Conflicts with `[PRIOR: one-interface-no-app-switching]`**, which says never "go use the other tool for that", even when it's cheaper to build. The operator's own words now favour build cost for this content mode, so the prior may need narrowing (e.g. "controls stay in one app; a full content view may hand off to the official app"), or this stays a stopgap. Also touches `input-device-first` (session mode is the secondary content mode) and M7 (Remote Control may already cover remote use).
- **Suggested action:** at M6 planning (or sooner, in a roadmap revision): (a) quick-research whether Claude Code Remote Control can be enabled per session non-interactively and whether the Claude Android app has a session deep link; (b) put the prior conflict to the operator: narrow the prior, or keep M6 native; (c) if adopted, M6 shrinks to "enable + open" and M7 may shrink too.
- **Priority:** medium
- **Status:** deferred — carry to next cycle (M2 closed 2026-12-12)

## Code-quality findings — wp1-phone-bt-keyboard-probe (2026-12-07)
- **Pointer:** 6 findings (1 MAJOR: hygiene scan narrower than the no-real-names convention; 5 MINOR: fail-open name sources, Tailscale names, diff-corpus substitution tag, usage exit code, malformed-baseline handling) in [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md)
- **Priority:** medium (MAJOR), low (rest)
- **Status:** deferred — carry to next cycle (M1 closed 2026-12-09)
- **Pickup shape:** one small task before WP3/WP4 reuse `probes/check-probes.sh` and `diff-corpus.sh`; each finding names its file:line and a suggested fix.

## Code-quality findings — wp3-android-toolchain-and-harness (2026-12-08)
- **Pointer:** 3 open findings: 1 MAJOR (the adb serial is in commit df59a1f) and 2 MINOR (the hygiene exclusion matches names not gitignore; the runtimes cold entry). Two more MINORs (stale WIP lines, the open adb tcpip port) were resolved at WP3 finalize, the sdk-23 MAJOR by WP4, the empty-pin MINOR by WP5, and the `*.p12` MAJOR by M2 WP1. Details in [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md).
- **Priority:** medium (MAJOR), low (rest)
- **Status:** deferred — carry to next cycle (M1 closed 2026-12-09)
- **Pickup shape:** the serial in df59a1f needs a decision before any first push.

## Code-quality findings — wp4b-pixel-8a-catch-up-probes (2026-12-09)
- **Pointer:** 4 open findings in [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md):
  - 1 MAJOR: the biometric sitting's counter lines in the raw log were typed in, so `wp4b-p2` checks the doc against the agent's own transcript.
  - 3 MINOR: the speech-support probe destroys the recognizer on its first callback (an M4 Dictation warning); a default-recognizer quote isn't verbatim, so the guard skips it; small wp4b-p2 guard gaps.
- **Priority:** medium (MAJOR), low (rest)
- **Status:** deferred — carry to next cycle (M1 closed 2026-12-09)
- **Pickup shape:** one small task before M3 re-runs the sitting: driver `tee`s a machine-readable log, `wp4b-p2` parses it, plus the guard gaps and the quote fix. The destroy-once note goes to M4 planning.

## Code-quality findings — wp4-phone-platform-capabilities (2026-12-08)
- **Pointer:** 2 open MINOR findings (the speech-finish timeout isn't marked in the log; a duplicated WER-to-percent helper in check-probes.sh; the HID thread-confinement finding was resolved by M2 WP3, 2026-12-11) in [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md). The MAJOR (CLAUDE.md contradictions) and 3 doc MINORs were fixed before finalize.
- **Priority:** low (all)
- **Status:** deferred — carry to next cycle (M1 closed 2026-12-09)
- **Pickup shape:** one small task before the M3/M4 dictation reruns.

## Code-quality findings — m2-wp1-app-scaffold (2026-12-09)
- **Pointer:** 4 open findings in [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md) (the docs MAJOR was resolved at WP1 finalize):
  - 1 MAJOR: the gate doesn't run its guards' self-tests.
  - 3 MINOR: the safe-area guard ignores side insets; it breaks its exit-code contract on edge inputs; `Mode.fromName` has no production caller.
- **Priority:** medium (MAJOR), low (rest)
- **Status:** deferred — carry to next cycle (M2 closed 2026-12-12)
- **Pickup shape:** the gate self-test MAJOR is a one-line `verify-auto.sh` step plus a CLAUDE.md line; the MINORs are one small task before WP4/WP5 rely on the safe-area guard.

## Code-quality findings — m2-wp2-ime-bridge-probe (2026-12-09)
- **Pointer:** 1 open finding in [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md): MINOR, probe hooks in `src/main` (ProbeClip, DebugOverrides) rather than a debug source set. The unguarded-taps MAJOR and guard-pin-prefix MINOR were resolved 2026-12-11; the probe-flags MAJOR and edits-header MINOR by M2 WP4.
- **Priority:** low
- **Status:** deferred — carry to next cycle (M2 closed 2026-12-12)
- **Pickup shape:** a small task moving debug hooks to `src/debug` (WP4 added `hidDryRun` and `probeClipB64` there too).

## Code-quality findings — m2-wp3-hidservice (2026-12-11)
- **Pointer:** 3 open findings in [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md) (the CLAUDE.md MAJOR was resolved at WP3 finalize; the single-writer, owner-check, batch-sleep and dropLink MAJORs and the wake-wording, send-after-quit and rebind MINORs by M2 WP4):
  - 1 MAJOR: Pair a Mac is consumed by the old Mac reconnecting (HostPolicy).
  - 2 MINOR: the connect-timeout snapshot; the strip's notice string match.
- **Priority:** medium (MAJOR), low (rest)
- **Status:** deferred — carry to next cycle (M2 closed 2026-12-12)
- **Pickup shape:** the HostPolicy pairing gap is a small task with tests before anyone switches Macs; the MINORs fit any later HidService touch.

## SURFACE-2026-12-16-KEYREPEAT-QUICK-TAP-CAN-DROP-THE-PRESS
- **Source:** feature:build (M4 WP3 Phase 1, F9b re-verify)
- **Target level:** product:wbs (a small fix to Keyboard & mouse mode)
- **Type:** bug
- **Summary:** `KeyRepeat.during` sends a repeating key's first press from a coroutine it has just launched. A quick tap can lift the finger, which cancels that coroutine, before it runs, so the press is lost. M4 WP3's Companion arrows hit it on the Pixel (an adb ↑ tap logged nothing) and now send on touch-down. M2's `ModifierRow` (← ↑ ↓ → ⌫) still uses the old shape (`ModifierRow.kt` `RowKeyCap`).
- **Context:** M2's driver only tests a 1 s hold (`drive-keyboard.sh dry`), never a quick tap, so this was never exercised. On the operator's thumb, an occasional dead arrow / backspace tap would look like a missed touch.
- **Suggested action:** make `KeyRepeat.during` (or `RowKeyCap`) send the first press synchronously on touch-down and schedule only the repeats; add a quick-tap case to `drive-keyboard.sh dry`; a unit test on the schedule.
- **Priority:** medium
- **Status:** deferred — carry to next cycle (M4 closed 2026-12-18)

## SURFACE-2026-12-16-SCROLL-THE-RIGHT-PANEL-TOO
- **Source:** operator (M4 WP3 Phase 2 dogfooding, 2026-12-16)
- **Target level:** product:wbs (M5, together with SURFACE-2026-12-16-SCROLL-STRIP-DEFERRED-TO-M5; operator at Phase 2 verify-human: "right panel scroll will also be later")
- **Type:** new-work
- **Summary:** The scroll strip scrolls only the left (Claude Code) panel: it homes the Mac pointer into the left half. The operator also reads the right panel, especially the Docs tab (which Send now switches to, P2.5), and needs to scroll it too: "I will need to be able to scroll both sides, left side and right side, in different situations." The operator added "maybe that's for a later milestone."
- **Context:** the phone side is small: `PointerHoming` takes a target, so the right panel is a nudge to the right half (~1320–1440 pt on 1920×1080). The cost is the control. A second strip on the right edge would squeeze the token keys to ~37 dp (too narrow). Cheaper shapes:
  - (a) one strip with a left/right target switch (◧/◨) on it;
  - (b) the strip follows context: after a send (Docs shown) it scrolls the right panel, after an agent tile the left;
  - (c) a layout rework for two strips.
- **Suggested action:** at Phase 2 verify-human, once the operator has felt the left strip, ask whether to build it in WP3 and which shape. Draw a mockup if the operator wants (a) vs (c).
- **Priority:** medium
- **Status:** planned — M5 WBS WP7 (7.3, the ◧/◨ toggle) (2026-12-18); resolved when that WP ships

## SURFACE-2026-12-16-SCROLL-STRIP-DEFERRED-TO-M5
- **Source:** operator (M4 WP3 Phase 2 verify-human, 2026-12-16)
- **Target level:** product:wbs (M5: the network link)
- **Type:** new-work
- **Summary:** WP3 built a scroll strip that scrolls Claude Code's output by sending mouse-wheel reports. Before each gesture it homes the Mac pointer top-left and nudges it into the left panel (`PointerHoming`). The operator turned it down: "the jump is terrible … I'd need to scroll it x times to get somewhere, then if every time it needs to reset the pointer, it's a very frustrating UX … for now can we just disable the scroll?" The strip is hidden behind `CompanionTuning.SCROLL_STRIP` (off). Its code, tests and the driver's `scroll` mode are kept.
- **Context, for when it returns:**
  - **M5's clean fix:** Claudesk scrolls a panel on command over the companion link, with no pointer, so either side can be scrolled (SURFACE-2026-12-16-SCROLL-THE-RIGHT-PANEL-TOO).
  - **Before M5:** the jump can be cut to once per session. With no physical mouse (travel), the pointer stays where homing left it, so home only on the first scroll, and again after the phone's own trackpad has moved the pointer.
  - **Speed:** it must "feel similar to the two-finger scroll in trackpad mode". It already uses the same `ScrollMapper` (16 dp per notch), so tune by feel then.
  - **Margin:** flush with the 16 dp padding (operator: "remove the margin"); the default inset is now 0. Exclusion from the back gesture is honoured for ≤ 200 dp of the strip, and a flush drag in the zone scrolled with no back navigation (WP3 verify-self).
- **Suggested action:** at M5's planning, design both-panel scrolling through Claudesk's listener; if it's wanted sooner, the once-per-session homing variant above.
- **Priority:** medium
- **Status:** planned — M5 WBS WP7 (7.3) (2026-12-18); resolved when that WP ships

## Code-quality findings — m4-wp3-companion-keys (2026-12-16)
- **Pointer:** 3 open findings in [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md) (the CRITICAL `| grep -q`, the 3 MAJORs and the `Mode.Lookup` comment MINOR were fixed in WP3's refactor; the enum-ordinal MINOR in WP9):
  - 3 MINOR: the pop-up restore's trap order (lib-adb-guard.sh); `SendOutcome.sent` used only by a test; `CompanionTuning` living in `SendSwipe.kt`.
- **Priority:** low (all)
- **Status:** deferred — carry to next cycle (M4 closed 2026-12-18)
- **Pickup shape:** the tuning-location item fits M5's touch of the strip and keys; the trap-order item fits the next guard-lib change; each is a few lines with its test.

## Code-quality findings — m4-wp5-dictation (2026-12-16)
- **Pointer:** 1 open finding in [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md) (the CRITICAL and 5 MINORs were fixed in the refactor):
  - 1 MINOR: debug-only switches as public vars in main (`HidHub.debugDropNextTextRun`, `DictationHub.audioOverride`), the `debugDryRun` pattern.
- **Priority:** low (all)
- **Status:** deferred — carry to next cycle (M4 closed 2026-12-18)
- **Pickup shape:** one small paydown task across HidHub and DictationHub (an `internal` debug-hook holder).

## Code-quality findings — m4-wp4-text-run (2026-12-16)
- **Pointer:** 1 open finding in [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md) (the CRITICAL, the MAJOR and 5 MINORs were fixed in the refactor):
  - 1 MINOR: the Off state recognises a run-end notice by its wording (`isRunEndNotice` prefix match).
- **Priority:** low (all)
- **Status:** deferred — carry to next cycle (M4 closed 2026-12-18)
- **Pickup shape:** WP5 didn't touch the strip notices; a few lines with its StripViewTest case, in the next strip or notice change.

## SURFACE-2026-12-16-CLAUDE-MD-OVER-40K
- **Source:** feature:finalize (M4 WP5)
- **Target level:** product:finalize (M4 cycle close)
- **Type:** debt
- **Summary:** the project-root `CLAUDE.md` is ~42.5k characters, over the harness's 40k warning threshold. The bulk is per-WP "Current Milestone" detail (M2–M4 WP lines, driver usage) and long Dev Environment gotchas.
- **Suggested action:** run `/util-prune-claude-md` at the M4 cycle close: move closed milestones' WP detail and driver usage into `docs/lessons/` or `arch.md`, keep the rules and pointers.
- **Priority:** low
- **Status:** deferred — carry to next cycle (M4 closed 2026-12-18)

## SURFACE-2026-12-17-M4-DOGFOOD-DAY-VERDICT
- **Source:** feature:build (M4 WP6 Phase 2, 2026-12-17)
- **Target level:** product:wbs (M4 acceptance; read at M5 planning)
- **Type:** gap
- **Summary:** M4's exit criterion, one real working (or conference) day driving Claudesk from the release app with prompts by dictation and no headset or physical keyboard, hadn't happened when WP6 closed. The release build is installed and live: b43c124 on 2026-12-17, then **774ee2c (WP7–WP9) on 2026-12-18** (`probes.md` §M4 acceptance). M4 is **go, provisional** (operator, 2026-12-18: closed before the day) until the operator reports the day.
- **What to collect when the day happens:**
  - the Usage view's **Copy** (⋯ → Usage → Copy: one `name count` line per key, zeros included). **It is cumulative since the first release run (2026-12-17)**: take a baseline Copy before the day, or read the day as a difference;
  - what was missed or awkward, and any moment a keyboard or headset was needed;
  - notable mishearings, for `VocabularyFixups`;
  - optionally, the passive capture's counts if it was still streaming: `probes/m4wp6/run-2026-12-18/companion.log` (gitignored, started 11:12 on 2026-12-18; the 2026-12-17 one died with the Mac's restart). Use `grep -c 'companion key='` and the `dictation:` / `text: N keys` lines: key names and counts only, never dictated text.
- **Suggested action:** record the report in `probes.md` §M4 acceptance (day, used / never touched, missed, dictation notes) and set the verdict to go, final (or name the fix). Feed the button-set part into SURFACE-2026-12-17-M5-BUTTON-SET-FINDINGS. Stop the capture when done if it's still running.
- **Priority:** medium
- **Status:** deferred — carry to next cycle (M4 closed 2026-12-18)

## SURFACE-2026-12-17-M5-BUTTON-SET-FINDINGS
- **Source:** feature:build (M4 WP6 task 6.4, 2026-12-17)
- **Target level:** product:wbs (M5: the network link)
- **Type:** new-work
- **Summary:** The input for M5's planning of the Companion key set: which keys earn their place, which are never touched, and which candidates were missed. **Seeded before the dogfood day**; the usage counts and the missed list arrive with SURFACE-2026-12-17-M4-DOGFOOD-DAY-VERDICT.
- **Known so far:**
  - **The key set (WP3, 29 keys; 30 since WP8, with the + New workspace tile):** shortcut row Esc, ⌘Tab, ⌘Space, ⌃↑, ⌘C, ⌘V, ⌘Z; agent tiles 1–9 (⌘⇧1–9); tokens 1–5, A, B, C; ⏎; arrows ← ↑ ↓ →; Dictate; Send (swipe up on Dictate = ⌘↵ then ⌘⇧K), `sendShort`. The operator kept the shortcut set and the tile style "for now" (WP3 verify-human, 2026-12-16).
  - **Scrolling** was built and turned off (SURFACE-2026-12-16-SCROLL-STRIP-DEFERRED-TO-M5, SURFACE-2026-12-16-SCROLL-THE-RIGHT-PANEL-TOO): M5's listener can scroll a panel with no pointer.
  - **Candidates to check against the day:** Stage (⇧⌘↵), hold-to-talk on Dictate, an Approve key. (New workspace ⌘⇧N moved into M4 as WBS WP8: the operator asked for it after the first release run, 2026-12-17.)
  - **For M5 from the first release run (operator, 2026-12-17):** after New workspace opens Claudesk's project picker, **pick the project with the phone's ↑/↓ keys and ⏎**. That needs a Claudesk change, so it waits for M5's `feature-request` rather than changing Claudesk for this alone.
  - **Built in M4 after the first run (WP7–WP9):** Gboard's mic in Keyboard & mouse, the New workspace + tile, the Dictate key's colour by state, swipe-while-dictating = stop + send, punctuation. Check on the day that each earns its place.
  - **Pending from the day:** used / never touched (from the Usage Copy; `dictateSend` is new since WP9), the missed list.
- **Suggested action:** at M5's WBS, keep the keys the day used, drop or demote the never-touched ones, and add the missed candidates. Most M5 additions (workspace list, live status, focus, scrolling) come through Claudesk's companion listener, not new hotkeys.
- **Priority:** medium
- **Status:** planned — M5 WBS WP7 (7.1) (2026-12-18); resolved when that WP ships

## SURFACE-2026-12-17-DICTATION-OTHER-LANGUAGES-ZH
- **Source:** operator (M4 WP6/WP7, 2026-12-17, dictated): "Can we add support for other languages … at the moment it's just primarily Chinese, Simplified Chinese."
- **Target level:** product:wbs (M5 WP8)
- **Type:** new-work
- **Summary:** Dictate (and Gboard voice typing in Keyboard & mouse mode) in Simplified Chinese, beside English.
- **Resolved part (M5 WP1, 2026-12-18; CHANGELOG):** recognition on the phone is a go. The on-device recognizer's tag is `cmn-Hans-CN` (both recognizers refuse `zh-CN`); its model downloads in ~4 min; mean CER is 5.8 % on TTS prompts (`probes.md` §M5 WP1).
- **Open work (M5 WP8.2):** a language switch on the Dictate key (English / 中文); `AndroidRecognizer` takes the locale (the recognizer's own tag, read from `checkRecognitionSupport`); the model check/download before the first 中文 use; delivery over the link (`deliver_text`, UTF-8), which removes the HID typing blocker.
- **Priority:** medium
- **Status:** planned — M5 WBS WP8 (8.2); resolved when WP8 ships
## Code-quality findings — m4-wp7-plain-text-field (2026-12-17)
- **Pointer:** 5 open MINOR findings from the WP7 code-quality review, see [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md) → `# m4-wp7-plain-text-field — 2026-12-17`.
  - 5 MINOR: the IME override's lifetime doc; a mixed-flags test fixture; the voice-key exact match unpinned offline; the tab tap aborts check-ime-bridge's retry loop; check-ime-bridge leaves the debug HID service live.
- **Priority:** low (all)
- **Status:** deferred — carry to next cycle (M4 closed 2026-12-18)
- **Pickup shape:** the four script/test items are one small `check-ime-bridge` touch; the KDoc is a one-liner. (The arch-line finding was fixed at WP7 finalize.)

## Code-quality findings — m4-wp9-dictate-colour-swipe-send-punctuation (2026-12-18)
- **Pointer:** 6 open MINOR findings from the WP9 code-quality review, see [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md) → `# m4-wp9-dictate-colour-swipe-send-punctuation — 2026-12-18`.
  - 6 MINOR: no error tone on the Dictate key; `dictateSend` counts arms, not sends; duplicate punctuation constants; `dropsend`'s stream not killed by the EXIT trap; `tapcancel` exposed to the ring buffer; stale tone samples.
- **Priority:** low (all)
- **Status:** deferred — carry to next cycle (M4 closed 2026-12-18)
- **Pickup shape:** two small app touches (`DictateFace`/`DictationSession`/`CompanionKeys`) and one `drive-dictation.sh` robustness pass (a shared stream helper for the long legs, trap cleanup, per-run tone samples).

## SURFACE-2026-12-18-GUARD-SUITE-NEAR-BASH-CAP
- **Source:** feature:finalize (M5 WP3)
- **Target level:** product:wbs
- **Type:** tech-debt
- **Summary:** `bash probes/test-check-probes.sh` now takes 401–429 s (96 cases, +~90 s from the stand-in's self-test since M5 WP1); the registry's 1.5× + 60 s rule gives ~700 s, past the Bash tool's 600 s cap, so the timeout is clamped and a slow run will auto-background.
- **Context:** CLAUDE.md asks for a full run after any product-doc rewording, and every last-phase codify runs it; one more WP's self-test will push a typical run past 10 minutes.
- **Suggested action:** run the guard self-tests in parallel groups (they use separate temp dirs and random ports), or split the suite into `fast` (pins) and `slow` (servers, stubs) with the slow half run only at codify; measure before and after in `runtimes.md`.
- **Priority:** medium
- **Status:** pending

## SURFACE-2026-12-19-LINK-KEY-UNLOCKED-DEVICE-REQUIRED
- **Source:** feature:build (M5 WP4 Phase 3, device run)
- **Target level:** product:arch
- **Type:** gap
- **Summary:** The link key's `setUnlockedDeviceRequired(true)` (arch → Pairing and authentication; Claudesk's M21 ask) made every TLS handshake fail with keystore2 `Required super decryption key is not in memory … Error::Rc(LOCKED)` while the phone counted as unlocked (`dumpsys trust`: `deviceLocked=0`, no trust agent trusted), twice after the operator's ordinary unlocks; after a lock + PIN unlock the link came up in 143 ms.
- **Context:** If the operator's usual unlock (face, fingerprint, Active Unlock) doesn't restore the unlocked-device super key, the link stays down all day until a PIN unlock. The app currently reads the failure as a network error (`SSLHandshakeException`) and would retry with backoff, never saying why. WP1's probe keys didn't set the flag, so this was untested.
- **Decided 2026-12-19 (operator: "test, then decide", then **A** at Phase 3 verify-human):** PIN, fingerprint and face each unlocked the key in a test; the two failures didn't reproduce. The flag stays; a refused key is now classified `Refused(key_locked)` (no backoff retry), built in M5 WP4 Phase 3 (P3.8).
- **Suggested action (remaining):** at the M5 dogfood/acceptance day (WP10), count `key_locked` refusals and the `why=` chains, to learn which unlocks leave the key locked. (The strip's words and the arch line shipped in M5 WP4 Phase 5.)
- **Priority:** medium
- **Status:** pending (WP10)

## SURFACE-2026-12-19-FAKE-CLAUDESK-SELFTEST-FLAKY-IN-SUITE
- **Source:** feature:build (M5 WP4 Phase 3, F9b re-verify)
- **Target level:** product:wbs
- **Type:** tech-debt
- **Summary:** `probes/m5wp3/test-fake-claudesk.sh` (110 cases) failed once inside the guard suite (`bash probes/test-check-probes.sh`, 475 s) and then passed 6 times: 2 alone, 4 as two concurrent copies. Which case failed is unknown: the suite sent its output to /dev/null.
- **Context:** The suite is near the Bash 600 s cap already (SURFACE-2026-12-18-GUARD-SUITE-NEAR-BASH-CAP); a flaky case in it costs a full re-run. Likely suspects are the timing cases (ping-timeout drop, the 50-connect hello-first race, a random-port collision).
- **Suggested action:** the suite now keeps this self-test's output and prints its FAIL lines (probes/test-check-probes.sh:237); on the next failure, fix the named case (widen its timing, or retry its port).
- **Priority:** low
- **Status:** pending


## SURFACE-2026-12-19-LINK-NEEDS-HID-FGS-IN-BACKGROUND
- **Source:** feature:verify-self → build (M5 WP4 Phase 4, F9b)
- **Target level:** product:arch
- **Type:** gap
- **Summary:** Android 17 blocks a backgrounded app's network (`dumpsys netpolicy`: firewall rule `<uid>-background-default`, blocked reason `APP_BACKGROUND`) a few seconds after the UI leaves, unless a foreground service holds the process. The link's 10-minute idle stop (arch → `LinkHub`: "inside the existing process, no new foreground-service type") therefore holds only while `HidService`'s `connectedDevice` FGS runs. Measured: with the FGS (a paired Mac, even unreachable) the link stayed up until the idle stop closed it; without it (HID disconnected, no paired Mac, Bluetooth off) it dropped `SocketException` 6.6–10 s after the UI left, logged `ui=away`, not retried until the UI returned (up again in ~100 ms).
- **Context:** In everyday use the HID service is up, so nothing changes. It matters when HID is off and for M7 (remote over Tailscale, Mac out of Bluetooth range: the HID FGS still runs while a Mac is paired). The cost of the gap is a ~100 ms reconnect and a fresh snapshot on return, never a wrong action.
- **Suggested action:** keep as-built (recommended: the reconnect on return is ~100 ms and the strip will say "connecting…"); revisit at M7 or if dogfooding shows stale tiles after a return. The alternative is for `LinkHub` to hold `HidService`'s FGS (same `connectedDevice` type, so arch's "no new type" stands) while the link is up. Operator question at WP4 Phase 4 verify-human; arch's `LinkHub` line now states the dependency.
- **Priority:** low
- **Decided 2026-12-19 (operator, WP4 Phase 4 verify-human): A, keep as built.** The link holds no foreground service of its own.
- **Status:** deferred: revisit at M7 (remote), or earlier if dogfooding shows stale tiles after a return

## Code-quality findings — m5-wp5-pairing (2026-12-21)
- **Pointer:** 7 open findings from the M5 WP5 code-quality review, see [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md) → `# m5-wp5-pairing — 2026-12-21`.
  - 3 MAJOR: a cancel during the tailnet attempt doesn't stop the pairing thread (it can go on to the Wi-Fi leg and send `pair`); the panel infers "Paired" from the link state, so a first pairing reads "Paired with Claudesk"; the control-error recovery doesn't reset the pairing fields (a throw can leave pairing stuck).
  - 4 MINOR: pairing end states never clear; `connect()` after pairing skips the hold check; `openPairing` duplicates `open()`'s handshake; two unused seams (`scanQr` default, `engine` var). (The fifth, CLAUDE.md's WP5 status drift, was fixed at WP5's finalize.)
- **Priority:** medium (the MAJORs), low (the rest)
- **Status:** pending
- **Pickup shape:** one pairing robustness pass in `LinkHub` (a per-attempt cancel checked by the pairing thread, pairing fields in `onControlError`, an engine `paired` flag from the pins for the panel), each with a `LinkHubTest`/`ClaudeskPanelModelTest` case; best as WP6's first phase, as WP5 did with WP4's findings.

## SURFACE-2026-12-21-LEG-RACE-VS-CLAUDESK-ONE-CONNECTION
- **Source:** feature:build (M5 WP6 Phase 3 verify-human back-loop)
- **Target level:** product:arch
- **Type:** bug
- **Summary:** Against the real Claudesk with both legs reachable, the link flaps forever: the phone races tailnet + Wi-Fi and keeps the first `hello` (arch D-e), but both legs authenticate and Claudesk replaces the older connection with the newer one (its companion-link.md §B "One phone, one live connection"), so the winner is dropped and the phone closes the loser.
- **Context:** Latent since WP4: the stand-in accepts concurrent connections. Seen 2026-12-21 14:12 on Claudesk (dev) (`up leg=wifi … drop reason=eof up_ms=33`, backoff growing). Workaround in place: the debug app's ACCESS_LOCAL_NETWORK revoked (tailnet leg only).
- **Suggested action:** stagger the legs (one leg first, the other only if it hasn't produced `hello` within a short delay or failed; never open the second after a win), and when both still authenticate, keep the newest; plus a stand-in mode that replaces the older connection like Claudesk, with a drive-link case. Operator decision pending (WP6 F26).
- **Priority:** high
- **Status:** pending

## SURFACE-2026-12-21-LINK-DRIVERS-DONT-RESTORE-PAIRING
- **Source:** feature:verify-codify (M5 WP6 Phase 3)
- **Target level:** product:wbs
- **Type:** tech-debt
- **Summary:** `probes/m5wp4/drive-link.sh` and `probes/m5wp5/drive-{pair,panel,allow}.sh` seed or pair stand-ins and leave them, so after any run the debug app has lost the operator's real pairing (Claudesk (dev)) and asks to pair again.
- **Context:** WP6 added the debug extras `linkPinsSave` / `linkPinsRestore` and `probes/m5wp6/drive-companion-link.sh` uses them (save before the first seed, restore at exit; verified 2026-12-21). drive-pair/drive-panel also unpair, which deletes the link key: those need a key-preserving variant or must say so up front.
- **Suggested action:** call `linkPinsSave` before the first seed and `linkPinsRestore` in each exit trap of drive-link.sh; for the pairing drivers, document (and warn at start) that a re-pair follows, or avoid `linkForget` when the operator's pairing is live.
- **Priority:** medium
- **Status:** pending

## SURFACE-2026-12-21-QUALITY-STANDIN-PAIR-REPLACE-FLAKY
- **Source:** feature:build (M5 WP6 Phase 4)
- **Target level:** product:wbs
- **Type:** tech-debt
- **Summary:** `probes/m5wp3/test-fake-claudesk.sh`'s "a new pairing replaces the old pin and drops the old phone's connection" (and its follow-up) failed once in three runs on 2026-12-21; the next two passed.
- **Context:** The case starts the old phone's client in the background and pairs a new one after a fixed `sleep 1`; on a loaded Mac the old client may not be authenticated yet, so nothing is replaced.
- **Suggested action:** wait for the old client's `got hello` (poll its output) instead of sleeping, as the --one-connection case could too.
- **Priority:** low
- **Status:** pending

## Code-quality findings — m5-wp6-companion-over-the-link (2026-12-21)
- **Pointer:** 12 open findings from the M5 WP6 code-quality review, see [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md) → `# m5-wp6-companion-over-the-link — 2026-12-21`.
  - 2 MAJOR: the one-leg engine still carries the race code, and its docs still describe racing both legs (the behaviour the operator rejected); the debug pairing backup is overwritten on every save and the restore is unchecked, so a failed restore can lose the operator's real pairing.
  - 10 MINOR, the most useful two: a network change while the UI is away leaves a stale Wi-Fi question; Pair again after Use tailnet keeps skipping Wi-Fi. The other eight are a keys-queue safety net, stale names and docs, dead code, a hidden default, a leaking driver loop, a brittle source test, and a doc placement.
- **Priority:** medium (the MAJORs), low (the rest)
- **Status:** pending
- **Pickup shape:** WP7's first phase, before it adds to `LinkEngine`. Do one engine pass: one-leg docs, `LegRace` reduced to a single-leg verdict, the two leg-choice resets (each with a `LinkHubTest` case). Then make `linkPinsSave` refuse to overwrite and the driver check the restore, then the MINOR tidy-ups.

