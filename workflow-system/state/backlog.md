# Backlog

## Code-quality findings — m4-wp2-recognizer-probe (2026-12-13)
- **Pointer:** 5 open MINOR findings from the WP2 code-quality review, see [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md) → `# m4-wp2-recognizer-probe — 2026-12-13`. Its CRITICAL (a negated pipe-into-`grep -q` pin that passed when it should fail) and MAJOR (the same pattern in `run-probe.sh`) were fixed in the F40 refactor.
  - 5 MINOR: `fail()` logs no start line; caps recognizers can leak; `score-all.sh` dies on an error line; the guard caches partial output and its row regex is narrow; prose figures unguarded.
- **Priority:** low (all)
- **Status:** pending
- **Pickup shape:** fold the probe/scorer items into WP5's dictation work (it reuses the probe); the guard items are a small `check-probes.sh` task.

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

## SURFACE-2026-12-15-M4-DICTATION-STREAM-TO-PROMPT
- **Source:** feature:verify-human (M4 WP1 Phase 2)
- **Target level:** product:arch (M4 WP5 design, settle at WP5's spec)
- **Type:** gap
- **Summary:** arch's M4 Dictation design drafts on the phone and types the whole draft into the Prompt panel only on **Deliver**, on the assumption that the operator fixes misrecognitions by editing the phone draft. The operator corrected that assumption (2026-12-15): "when dictating, I don't fix anything by typing, I only fix by dictating the correction, when I see the wrong text being entered". They expect the text to stream into Claudesk's Prompt box while they speak, and to read it on the Mac.
- **Context:** the phone-draft design was chosen because recognizer *partials* revise themselves, which over HID would mean backspace rewrites, and a mid-stream link drop leaves half a prompt. Streaming only **finished segments** (partials shown on the phone) avoids the rewrites, and a dropped link leaves only a draft in the Prompt box (Send stays a separate press, so nothing is sent). The prior `input-device-first` (the phone is the input device when the Mac's screen is in view) also leans toward streaming. WP1 found the focus grab (⌘⇧D,⌘⇧O) is needed once, before the first text, in either design.
- **Suggested action:** at WP5's `/feature-spec`, decide between phone draft + Deliver and streaming finished segments into the Prompt box (with partials on the phone, a Stop, and Send a separate press). Update arch → "Milestone 4 design detail" (Dictation, `deliverText`, `TextRun` use) and CLAUDE.md's Key Decision "M4 dictation drafts on the phone and delivers once" to match.
- **Priority:** high
- **Status:** pending

## SURFACE-2026-12-15-DRIVE-UNLOCK-LINE-COUNT-LOG-MARKS
- **Source:** feature:build (M4 WP1 Phase 1)
- **Target level:** product:wbs (a small paydown task)
- **Type:** bug
- **Summary:** `probes/m3wp4/drive-unlock.sh` marks the phone's log by line count (`mark() { dump | wc -l; }`, `since() { dump | tail -n +N; }` over `adb logcat -d`). Once a busy phone's ring buffer wraps (minutes), old lines drop, the count shrinks, and `since` skips the new lines, so a wait times out or an absence check passes vacuously.
- **Context:** M4 WP1's driver had the same shape and failed every wait on its first dry run (2026-12-15); it now marks by the phone's clock: `adb shell "date +'%m-%d %H:%M:%S.%N'" | cut -c1-18`, then `adb logcat -d -s 'Companion:*' -T "$mark"`.
- **Suggested action:** switch drive-unlock.sh's `mark`/`since` to the clock form (copy from `probes/m4wp1/drive-focus.sh`), and pin it in its self-test. Consider amending CLAUDE.md's "mid-run log assertions read the phone's buffer" rule with "mark by time (`-T`), not line count".
- **Priority:** medium
- **Status:** pending

## SURFACE-2026-12-15-COMMON-MACOS-SHORTCUTS
- **Source:** operator (2026-12-15, session restore)
- **Target level:** product:roadmap (a later milestone, or a small feature after M4)
- **Type:** feature-idea
- **Summary:** add common macOS shortcuts to the app as one-tap keys (e.g. ⌘Tab, ⌘Space, ⌘C/⌘V, ⌘W, Mission Control). Operator: "I'd love to add some common MacOS shortcuts down the line, but not urgent."
- **Context:** Keyboard & mouse mode has sticky ⌘ ⌥ ⌃ ⇧ and a Launch Claudesk macro, so any chord is already typeable in several taps. This is about one-tap convenience. Which shortcuts, and where they live (Keyboard & mouse mode or Companion), is open.
- **Suggested action:** after M4, ask the operator which shortcuts they reach for, then plan a small feature. The keys go through `HidService`'s single queue like Launch Claudesk.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-13-PIPE-INTO-GREP-Q-NEEDS-A-PIN
- **Source:** feature:refactor (M4 WP2 review CRITICAL)
- **Target level:** product:wbs (a small guard task, any milestone)
- **Type:** tech-debt
- **Summary:** CLAUDE.md bans piping into `grep -q` / `grep -m` under `pipefail`, but nothing enforces it. M4 WP2 shipped two negated pins in `scripts/test-verify-auto.sh` that falsely passed (8/8 on a 109 KB input), and the pre-existing "dark only" pin had the same shape over all of `src/main`. All were fixed in the F40 refactor. One pre-existing hit remains: `probes/wp4b/biometric-sitting.sh:27` (`printf … | grep -qE`, an M1 driver).
- **Context:** the reviewer's assessment: "the pattern keeps recurring, so a mechanical pin is worth considering".
- **Suggested action:** extend `scripts/check-adb-input-safety.sh` (or add `scripts/check-shell-pitfalls.sh`, run by the gate) to flag `| grep -q…` and `| grep -m…` in non-comment lines of `scripts/` and `probes/` `*.sh`, with an allow-list for reviewed exceptions; fix `biometric-sitting.sh:27`; self-test it.
- **Priority:** medium
- **Status:** pending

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
- **WP2 (2026-12-13) settled part of this:** (5) re-measured on the Pixel: the on-device recognizer is chosen, 1.8 % WER on TTS against the default's 6.4 % (`probes.md` §M4 WP2). (2) is settled: no `EXTRA_BIASING_STRINGS` (no effect); the fix-up map stays, and its starting list is in probes.md. (1) is decided: continuous capture = our own `AudioRecord` → `EXTRA_AUDIO_SOURCE` in an audio-ended segmented session (arch → Dictation). (4) becomes "which recognizer + its named errors" (arch). **Still open, for WP5 to build:** (1) the capture itself, (2) the fix-up map, (3) editable draft + separate Send, (4) the recognizer/error state, (6) token keys, (7) streaming in a bounded view.
- **Status:** deferred — open until WP5 ships (partially resolved by WP2)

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

## SURFACE-2026-12-16-ARCH-MD-SIZE-GUARD
- **Source:** feature:spec (M4 WP3)
- **Target level:** product:arch (next `/product-finalize` resync)
- **Type:** debt
- **Summary:** `arch.md` is 478 lines, over the 300-line eager-read guard: spec reads truncate it to 100 lines, which would miss the milestone design-detail sections a WP spec needs. The bulk is closed milestones' design detail (M2, M3) and nine dated Revision blocks.
- **Suggested action:** at M4's `/product-finalize`, move the M2/M3 design detail and the Revision log to `workflow-system/product/archive/` (or `arch/` sub-docs, as Claudesk does), keeping arch.md to the durable design plus the active milestone.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-16-ADB-GUARD-MISSES-HEADS-UP-NOTIFICATIONS
- **Source:** feature:build (M4 WP3 Phase 1, F9b re-verify)
- **Target level:** product:wbs (a tooling fix, before any further device driver run)
- **Type:** bug
- **Summary:** `scripts/lib-adb-guard.sh`'s `guard` (and so `dry_tap` / `dry_hold` / `dry_drag`) checks only that the app's window has focus. A heads-up notification draws over the top of the screen without taking focus, so a guarded tap in the top ~300 px can land on another app's notification. 2026-12-16: `probes/m4wp3/drive-companion.sh dry`'s ⌘Z tap opened a chat app from its notification (a tap only; nothing typed).
- **Context:** the CLAUDE.md rule "injected adb input goes to whatever window has focus … it never routes input through another app" assumed focus covers it. Every driver that taps near the top edge is exposed (M2 modifier row is lower; Companion's shortcut row and agent tiles are high).
- **Suggested action:** (a) during a driver run, keep heads-up notifications from appearing (operator's choice of mechanism, restored at exit); (b) in the lib, check from a fresh `uiautomator dump --windows` that no other package's node covers the tap point, right before the tap; (c) a pin in `check-adb-input-safety.sh` + self-test.
- **Priority:** high
- **Status:** pending

## SURFACE-2026-12-16-KEYREPEAT-QUICK-TAP-CAN-DROP-THE-PRESS
- **Source:** feature:build (M4 WP3 Phase 1, F9b re-verify)
- **Target level:** product:wbs (a small fix to Keyboard & mouse mode)
- **Type:** bug
- **Summary:** `KeyRepeat.during` sends a repeating key's first press from a coroutine it has just launched. A quick tap can lift the finger, which cancels that coroutine, before it runs, so the press is lost. M4 WP3's Companion arrows hit it on the Pixel (an adb ↑ tap logged nothing) and now send on touch-down. M2's `ModifierRow` (← ↑ ↓ → ⌫) still uses the old shape (`ModifierRow.kt` `RowKeyCap`).
- **Context:** M2's driver only tests a 1 s hold (`drive-keyboard.sh dry`), never a quick tap, so this was never exercised. On the operator's thumb, an occasional dead arrow / backspace tap would look like a missed touch.
- **Suggested action:** make `KeyRepeat.during` (or `RowKeyCap`) send the first press synchronously on touch-down and schedule only the repeats; add a quick-tap case to `drive-keyboard.sh dry`; a unit test on the schedule.
- **Priority:** medium
- **Status:** pending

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
- **Status:** pending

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
- **Status:** pending

## Code-quality findings — m4-wp3-companion-keys (2026-12-16)
- **Pointer:** 4 open findings in [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md) (the CRITICAL `| grep -q`, the 3 MAJORs and the `Mode.Lookup` comment MINOR were fixed in WP3's refactor):
  - 4 MINOR: the pop-up restore's trap order (lib-adb-guard.sh); `SendOutcome.sent` used only by a test; `CompanionKey.workspace` derived from the enum ordinal; `CompanionTuning` living in `SendSwipe.kt`.
- **Priority:** low (all)
- **Status:** pending
- **Pickup shape:** the ordinal and tuning-location items fit M5's touch of the strip and keys; the trap-order item fits the next guard-lib change; each is a few lines with its test.
