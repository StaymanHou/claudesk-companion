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

## SURFACE-2026-12-13-RESTORE-PIXEL-DEV-SETTINGS
- **Source:** feature:build (M4 WP2 Phase 2), operator request
- **Target level:** product:finalize (the **final** roadmap milestone's cycle close, currently M7)
- **Type:** gap
- **Summary:** For development, the operator turned **off** Developer options → *Verify apps over USB* on the Pixel 8a (2026-12-13), after Play Protect's "Send app for a security check?" dialog silently blocked a driver's `adb install` for ~30 min. USB debugging is on as well. Both are loosened only while development lasts.
- **Context:** the Pixel is the operator's main phone too. Operator: "when we reach the final milestone, remind me to turn it back on and disable the usb debugging". Memory `restore-pixel-security-at-final-milestone`.
- **Suggested action:** at the final milestone's `/product-finalize`, remind the operator to (1) turn *Verify apps over USB* back on and (2) turn USB debugging off (and Wireless debugging, if on). The operator changes both settings; the agent never does.
- **Priority:** medium
- **Status:** deferred — open on purpose until the final milestone closes

## Code-quality findings — m3-wp3-biometric-prompt-and-sheet (2026-12-12)
- **Pointer:** 3 open findings from the WP3 (biometric prompt + Mac password sheet) code-quality review, see [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md) → `# m3-wp3-biometric-prompt-and-sheet — 2026-12-12`. The 2 MAJORs and 3 MINORs (STALE, public cancel, the composition write) were resolved by M3 WP4 Phase 1.
  - 3 MINOR: `generate`'s broad NO_BIOMETRIC mapping; narrow Invalidated copy; `NO_CRYPTO` double meaning.
- **Priority:** low
- **Status:** deferred — carry to next cycle (M3 closed 2026-12-13)
- **Pickup shape:** small; fold into any later `secrets/` change.

## Code-quality findings — m3-wp2-password-vault-core (2026-12-12)
- **Pointer:** 1 open finding from the WP2 (PasswordVault core) code-quality review, see [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md) → `# m3-wp2-password-vault-core — 2026-12-12`. The 4 MAJORs and 2 MINORs were resolved by M3 WP3; the arch-drift MINOR by WP2's finalize.
  - 1 MINOR: a test idiom. (Newer-blob-by-mtime is under Buried, below.)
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
- **Pointer:** 1 open finding from the WP5 (trackpad) code-quality review, see [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md) → `# m2-wp5-trackpoint — 2026-12-12`. Both MAJORs (the vision.md wording, the button hold ending on slide-off) and the driver usage-range MINOR were resolved by M2 WP6.
  - 1 MINOR: leftover trackpoint/nub names.
- **Priority:** low (all)
- **Status:** deferred — carry to next cycle (M2 closed 2026-12-12)
- **Pickup shape:** the MINORs fit any later pointer touch.

## Code-quality findings — m2-wp4-keyboard-mode (2026-12-11)
- **Pointer:** 6 MINOR findings from the WP4 code-quality review (KDoc accuracy ×2, a partial-batch notice, an API visibility, the enum-name ↔ shell-pin coupling, KeyMapperTest's relative paths). See [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md) → `# m2-wp4-keyboard-mode — 2026-12-11`. The CRITICAL and 2 MAJORs were fixed in WP4's refactor.
- **Priority:** low (all)
- **Status:** deferred — carry to next cycle (M2 closed 2026-12-12)
- **Pickup shape:** one small paydown task, or folded into WP5 when it touches the same files.

## SURFACE-2026-12-11-FAKE-PAIRED-MAC-KEEPS-LIVE-LINK
- **Source:** feature:verify-self (M2 WP4 Phase 2)
- **Target level:** product:wbs
- **Type:** gap
- **Summary:** The debug extra `--es fakePairedMac 00:00:00:00:00:01` only changes which Mac a *new* connect targets. When the link to the real Mac is already up, the app stays "Connected to the Mac", so a check that relies on the fake Mac to make input refusable would still type on the shared Mac.
- **Context:** M2 WP4 Phase 2 verify-self, 2026-12-11. The runner noticed the strip still read Connected after the relaunch and didn't tap. It got a refusing state with Disconnect → Connect (the new service tries the fake Mac and fails after 5 s). From WP4 on, a Gboard tap with a live link types on the Mac.
- **Suggested action:** Make `fakePairedMac=set` drop a live link to any other host (`dropLink` + disconnect), or have it refuse while connected. Note the caveat next to the extras in CLAUDE.md. Meanwhile, device checks that tap keys use `--ez hidDryRun true`.
- **Priority:** medium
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
- **Pointer:** 2 open findings: 1 MAJOR (the adb serial is in commit df59a1f) and 1 MINOR (the hygiene exclusion matches names not gitignore). Two more MINORs (stale WIP lines, the open adb tcpip port) were resolved at WP3 finalize, the sdk-23 MAJOR by WP4, the empty-pin MINOR by WP5, and the `*.p12` MAJOR by M2 WP1. Details in [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md).
- **Priority:** medium (MAJOR), low (rest)
- **Status:** deferred — carry to next cycle (M1 closed 2026-12-09)
- **Pickup shape:** the serial in df59a1f needs a decision before any first push.

## Code-quality findings — wp4b-pixel-8a-catch-up-probes (2026-12-09)
- **Pointer:** 3 open findings in [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md):
  - 1 MAJOR: the biometric sitting's counter lines in the raw log were typed in, so `wp4b-p2` checks the doc against the agent's own transcript.
  - 2 MINOR: a default-recognizer quote isn't verbatim, so the guard skips it; small wp4b-p2 guard gaps.
- **Priority:** medium (MAJOR), low (rest)
- **Status:** deferred — carry to next cycle (M1 closed 2026-12-09)
- **Pickup shape:** one small task before M3 re-runs the sitting: driver `tee`s a machine-readable log, `wp4b-p2` parses it, plus the guard gaps and the quote fix.

## Code-quality findings — wp4-phone-platform-capabilities (2026-12-08)
- **Pointer:** 1 open MINOR finding (a duplicated WER-to-percent helper in check-probes.sh; the HID thread-confinement finding was resolved by M2 WP3, 2026-12-11) in [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md). The MAJOR (CLAUDE.md contradictions) and 3 doc MINORs were fixed before finalize.
- **Priority:** low (all)
- **Status:** deferred — carry to next cycle (M1 closed 2026-12-09)
- **Pickup shape:** one small task before the M3/M4 dictation reruns.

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

## Code-quality findings — m4-wp3-companion-keys (2026-12-16)
- **Pointer:** 1 open finding in [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md) (the CRITICAL `| grep -q`, the 3 MAJORs and the `Mode.Lookup` comment MINOR were fixed in WP3's refactor; the enum-ordinal MINOR in WP9):
  - 1 MINOR: `SendOutcome.sent` used only by a test.
- **Priority:** low (all)
- **Status:** deferred — carry to next cycle (M4 closed 2026-12-18)
- **Pickup shape:** a few lines.

## Code-quality findings — m4-wp5-dictation (2026-12-16)
- **Pointer:** 1 open finding in [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md) (the CRITICAL and 5 MINORs were fixed in the refactor):
  - 1 MINOR: debug-only switches as public vars in main (`DictationHub.audioOverride`, `CompanionTuning.debugFlingDpPerSec`), the `debugDryRun` pattern.
- **Priority:** low (all)
- **Status:** deferred — carry to next cycle (M4 closed 2026-12-18)
- **Pickup shape:** one small paydown task across HidHub, DictationHub and CompanionTuning (an `internal` debug-hook holder).

## SURFACE-2026-12-16-CLAUDE-MD-OVER-40K
- **Source:** feature:finalize (M4 WP5)
- **Target level:** product:finalize (M4 cycle close)
- **Type:** debt
- **Summary:** the project-root `CLAUDE.md` is ~61k characters (2026-12-24; ~42.5k when first logged), over the harness's 40k warning threshold. The bulk is per-WP "Current Milestone" detail (M2–M5 WP lines, driver usage) and long Dev Environment gotchas.
- **Suggested action:** run `/util-prune-claude-md` before the M6 cycle opens: move closed milestones' WP detail and driver usage into `docs/lessons/` or `arch.md`, keep the rules and pointers.
- **Priority:** medium
- **Status:** deferred — carry to next cycle (M5 closed 2026-12-24)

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
- **Source:** feature:build (M4 WP6 task 6.4, 2026-12-17); rewritten 2026-12-23 after M5 WP7 built the M5 layout
- **Target level:** product:wbs
- **Type:** new-work
- **Summary:** Revisit Companion's key set once real use has been counted: drop or demote the keys nobody touches, and add what was missed.
- **Context:** The key set is M5 WP7's layout A (arch → "Phone side"). Every key has a usage count (⋯ → Usage → Copy), including the eight short replies. Candidates never tried: Stage (⇧⌘↵) and hold-to-talk on Dictate.
- **Suggested action:** read the Usage Copy from SURFACE-2026-12-17-M4-DOGFOOD-DAY-VERDICT, or from SURFACE-2026-12-24-M5-DOGFOOD-DAY-VERDICT, and propose the changes.
- **Priority:** low
- **Status:** deferred — carry to next cycle (M5 closed 2026-12-24): waits for the Usage Copy

## Code-quality findings — m4-wp7-plain-text-field (2026-12-17)
- **Pointer:** 2 open MINOR findings from the WP7 code-quality review, see [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md) → `# m4-wp7-plain-text-field — 2026-12-17`.
  - 2 MINOR: the IME override's lifetime doc; a mixed-flags test fixture.
- **Priority:** low (all)
- **Status:** deferred — carry to next cycle (M4 closed 2026-12-18)
- **Pickup shape:** both are one-liners. (The arch-line finding was fixed at WP7 finalize.)

## Code-quality findings — m4-wp9-dictate-colour-swipe-send-punctuation (2026-12-18)
- **Pointer:** 2 open MINOR findings from the WP9 code-quality review, see [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md) → `# m4-wp9-dictate-colour-swipe-send-punctuation — 2026-12-18`.
  - 2 MINOR: no error tone on the Dictate key; `dictateSend` counts arms, not sends. (The other four went with M5 WP8.)
- **Priority:** low (all)
- **Status:** deferred — carry to next cycle (M4 closed 2026-12-18)
- **Pickup shape:** two small app touches (`DictateFace`, `DictationSession`/`CompanionKeys`).

## SURFACE-2026-12-19-LINK-KEY-UNLOCKED-DEVICE-REQUIRED
- **Source:** feature:build (M5 WP4 Phase 3, device run)
- **Target level:** product:arch
- **Type:** gap
- **Summary:** The link key's `setUnlockedDeviceRequired(true)` (arch → Pairing and authentication; Claudesk's M21 ask) made every TLS handshake fail with keystore2 `Required super decryption key is not in memory … Error::Rc(LOCKED)` while the phone counted as unlocked (`dumpsys trust`: `deviceLocked=0`, no trust agent trusted), twice after the operator's ordinary unlocks; after a lock + PIN unlock the link came up in 143 ms.
- **Context:** If the operator's usual unlock (face, fingerprint, Active Unlock) doesn't restore the unlocked-device super key, the link stays down all day until a PIN unlock. The app currently reads the failure as a network error (`SSLHandshakeException`) and would retry with backoff, never saying why. WP1's probe keys didn't set the flag, so this was untested.
- **Decided 2026-12-19 (operator: "test, then decide", then **A** at Phase 3 verify-human):** PIN, fingerprint and face each unlocked the key in a test; the two failures didn't reproduce. The flag stays; a refused key is now classified `Refused(key_locked)` (no backoff retry), built in M5 WP4 Phase 3 (P3.8).
- **Suggested action (remaining):** in the dogfood capture (SURFACE-2026-12-24-M5-DOGFOOD-DAY-VERDICT), count `key_locked` refusals and the `why=` chains, to learn which unlocks leave the key locked. (The strip's words and the arch line shipped in M5 WP4 Phase 5.)
- **Priority:** medium
- **Status:** deferred — carry to next cycle (M5 closed 2026-12-24): read with the dogfood capture

## SURFACE-2026-12-19-FAKE-CLAUDESK-SELFTEST-FLAKY-IN-SUITE
- **Source:** feature:build (M5 WP4 Phase 3); reworded 2026-12-24 (paydown WP3)
- **Target level:** product:wbs
- **Type:** tech-debt
- **Summary:** very rarely, a correct pairing in `probes/m5wp3/test-fake-claudesk.sh` ends with `closed reason=eof (no result)`: the stand-in closed the connection without answering.
- **Context:** seen three times: once unnamed (2026-12-19), and twice on 2026-12-24, in "neither of those spent the code" and in "a Wi-Fi-only code pairs" (which uses the default 10 s pair wait, so the short wait isn't the cause). Not reproduced in 230 repeats of the exchange under load, nor in three whole copies at once. Only the stand-in and its test client take part, so it isn't the app.
- **Suggested action:** a failing case now prints the last lines of the server's log, and an `openssl` failure has its own line. On the next failure, read the reason there and fix that.
- **Priority:** low
- **Status:** deferred: waits for the next occurrence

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

## SURFACE-2026-12-23-RIGHT-PANEL-NAVIGATION
- **Source:** feature:verify-human (M5 WP7 Phase 3)
- **Target level:** product:wbs
- **Type:** new-work
- **Summary:** From the phone, pick a document in the Docs tab's list (the panel's top half), and later work the other right-panel tabs (Prompt, Editor, Diff, Terminal).
- **Context:** The scroll strip moves the document only. The operator, 2026-12-23: "how to interact with the top half can be something we tackle later. I don't need to use it that often. and how to interact with the other tabs can be even much much later." Both need new Claudesk link commands.
- **Suggested action:** weigh the Docs list at the next milestone's planning; leave the other tabs until asked.
- **Priority:** low
- **Status:** deferred — carry to next cycle (M5 closed 2026-12-24)

## Code-quality findings — m5-wp8-dictation-over-the-link (2026-12-23)
- **Pointer:** 1 open finding from the M5 WP8 code-quality review, see [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md) → `# m5-wp8-dictation-over-the-link — 2026-12-23` (its 2 MAJOR and 4 other MINOR were fixed right after the review).
  - 1 MINOR: the link's state change and its results arrive on different threads, a narrow race.
- **Priority:** low (all)
- **Status:** deferred — carry to next cycle (M5 closed 2026-12-24)
- **Pickup shape:** one small change in `LinkClaudeskActions` with its test, next time it is edited.

## SURFACE-2026-12-24-ALLOW-LOCAL-NETWORK-LOOKS-DEAD-AFTER-THE-GRANT
- **Source:** feature:verify-human (M5 WP10 Phase 2, operator)
- **Target level:** product:wbs
- **Type:** bug
- **Summary:** After a first scan fails for lack of `ACCESS_LOCAL_NETWORK`, tapping **Allow local network access** in the Claudesk panel appears to do nothing. The grant succeeds (`link: local network grant=yes`, twice), but the panel keeps the old "Tap Allow, then scan again" message and the Allow button.
- **Context:** Android granted it at once with no dialog, most likely because the app already holds a permission of the same group (Bluetooth, nearby devices). `claudeskPanelView` shows Allow for as long as the pairing's end is `Failed(LocalNetwork)`, and `LinkHub.restart` after a grant doesn't clear that end. It happens once per install.
- **Suggested action:** on a grant, clear a `LocalNetwork` pairing end (`clearPairingEnd`), so the panel offers Pair with Claudesk, with a line such as "Allowed. Scan the code again." While there, reorder the Pair again text to lead with the case that applies, since no code shows while a phone is paired (WP10 review MINOR; the operator approved the current text). Test it in `ClaudeskPanelModelTest` / `LinkHubTest`.
- **Priority:** medium
- **Status:** deferred — carry to next cycle (M5 closed 2026-12-24)

## SURFACE-2026-12-24-M5-DOGFOOD-DAY-VERDICT
- **Source:** feature:ship (M5 WP10)
- **Target level:** product:wbs (M5 acceptance)
- **Type:** gap
- **Summary:** M5's exit criterion, a working day in which the phone's agent keys agree with Claudesk's filmstrip at all times, hadn't been run when WP10 closed. M5 is **go, provisional** (operator, 2026-12-24) until the operator reports.
- **What to collect:**
  - any tile whose name, order or dot was wrong, and when;
  - moving between home and office with Tailscale off (Wi-Fi with no tap; the office network needs Trust once); off Wi-Fi, the strip offers Use tailnet and never takes it (WBS 10.0);
  - what was missed or awkward in the button set (for M6), and the Usage view's Copy, which also serves SURFACE-2026-12-17-M4-DOGFOOD-DAY-VERDICT;
  - the capture: `bash probes/m5wp10/day.sh stop probes/m5wp10/run-day` (started 2026-12-24 10:52; it dies with a Mac restart). A pass has `tailnet_untapped=0` (and any `tailnet_after_change` read by hand), `refused=0`, `control_errors=0`, and every drop recovered or explained.
- **Suggested action:** record the report in `probes.md` §M5 acceptance and set the verdict to go, final (or name the fix). Stop the capture.
- **Priority:** medium
- **Status:** deferred — carry to next cycle (M5 closed 2026-12-24): waits for the operator

## Buried

Not planned; kept for the record.

### SURFACE-2026-12-12-QUALITY-VAULT-NEWER-BY-MTIME
- **Source:** feature:review-quality (ship 7b897e8)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/secrets/PasswordVault.kt:68
- **Summary:** "Newer blob wins" uses file mtimes: equal times keep slot A (maybe the older one), and a phone clock change can flip the order. Crash recovery only; worst case the old password survives.
- **Suggested action:** a generation counter in the blob header (a v2 format) makes the choice deterministic.
- **Priority:** low
- **Status:** buried 2026-12-24 (backlog paydown): the fix changes the stored password's file format, for a crash-recovery case whose worst outcome is that the old password survives
