---
drive_mode: autopilot
---

# Feature: M5 WP8 — Dictation over the link + 中文

**Workflow:** feature
**State:** Completed 2026-12-23
**Created:** 2026-12-23
**WBS:** `workflow-system/product/wbs.md` → WP8 (8.1–8.3)

## Problem Statement

Dictate and Send are the last Companion keys still typed over Bluetooth: they need the HID link, they land in whatever has the Mac's focus, and HID can't type Chinese. This feature moves them onto the Claudesk link (`deliver_text`, `send_prompt`, pinned to one workspace), retires the HID text path, and adds a 中文 switch on the Dictate key. First comes a cleanup phase for WP7's review findings, because this work edits the same files.

**Boundaries and decisions taken at plan time (disclosed):**
- **One ordered queue.** `deliver_text` and `send_prompt` join the queue that `keys` and `run_command` already share, so a Send can't overtake a token pressed just before it. A failed *key* drops the keys and any Send behind it, but not dictated text. A failed *delivery* drops everything behind it.
- **Pinned workspace.** Dictate pins the center-stage workspace when it starts, and a Send armed while dictating goes there. **A swipe while idle sends the center-stage workspace's draft**, the one the phone's target line names (WBS 8.1 says "the pinned workspace"; the two differ only if center stage moved after the dictation).
- **Unknown outcomes are named.** If the link drops or Claudesk times out with a segment in flight, that text may have arrived. The key then says so ("check the Mac") instead of claiming "Not typed", so the operator doesn't dictate it twice.
- **No empty `deliver_text` to focus the Prompt.** Claudesk treats it as a no-op (`linkBridge.ts`), so ⌘⇧O has no link twin. Until the first segment lands, `keys` could still go to the terminal, so **while dictating, the `keys` keys are on only when Claudesk reports the pinned workspace's target as `prompt`**.
- **The jump to the Docs tab after Send goes away.** M4's ⌘⇧K is HID, protocol v1 has no equivalent, and sending it over HID would break `companion-talks-to-claudesk-not-the-os` (it would land in whichever app is in front). Whether to ask Claudesk for it is an Alignment question.
- **Joining:** Claudesk appends exactly what it gets, so the phone still adds the space between segments. None is added next to a Chinese character or before Chinese closing punctuation. "The caret follows a line break" is remembered per workspace.
- **中文 is on-device only**, tag `cmn-Hans-CN`. `VocabularyFixups` and the `marks=` count stay English-only.
- **Long-press switches language only while idle.** While dictating, a long hold stays what it is today, a tap on release.
- **3rd-party probe:** done. `workflow-system/product/probes.md` §M5 WP1 covers the zh recognizer (go, 5.8 % CER). The protocol is Claudesk's own spec, mirrored by the WP3 stand-in.
- **Backlog:** no high-priority item. SURFACE-2026-12-17-DICTATION-OTHER-LANGUAGES-ZH closes with Phase 3. SURFACE-2026-12-23-LINKHUBTEST-LOG-RACE joins Phase 1, since it makes the gate flaky.

## Work Tree

- [x] Phase 1: WP7 review fixes
  **Observable outcomes:**
  - CLI: `zsh -lc './scripts/verify-auto.sh'` exits 0.
  - CLI: a new pure `ScrollGesture` class has JVM tests for: a press stops a running fling and opens no session; the session opens with the first line; a refused begin is reported once and nothing scrolls until the next press; a release below the minimum speed closes, above it hands over to the fling; the debug velocity is used once; a cancelled gesture closes its session. `CompanionMode.kt` holds only the Compose glue for it.
  - CLI: `LinkClaudeskActionsTest` gains: a late refusal for the left panel leaves the right panel's pending lines and direction alone; Clear armed on ws-1 with center stage now ws-2 sends nothing.
  - CLI: `PinsBackupTest` gains: a real pairing removes the leftover backup, a stand-in pairing doesn't.
  - CLI: a JVM test derives each phrase key's cap, description and action from its `Phrase`; `bash probes/m5wp6/test-drive-companion-link.sh` passes with the driver reading its phrase list from `probes/m4wp3/keys.tsv`.
  - CLI: `grep -rn 'with both legs' app/src` and `grep -n 'hasTarget' workflow-system/product/arch.md` print nothing.
  - CLI: `LinkHubTest` run 20 times in a row passes each time.
  - CLI (state-changing, phone: debug app installed, pins set aside and restored): `bash probes/m5wp6/drive-companion-link.sh scroll <out>`, then `phrases` and `commands`, pass.
  **Alignment questions:**
  - none (no behaviour change is intended)
  - [x] P1.1 MAJOR SCROLL-GESTURE-UNTESTED: extract `ScrollGesture` (pure, in the style of `SendSwipe`) with tests first; `scrollGestures`/`fling` keep only pointer events and the decay animation
  - [x] P1.2 MAJOR PHRASE-SWAP-NOT-ONE-LINE: `CompanionKey` takes a `phrase`; cap, description and `act()` come from it; the driver reads `keys.tsv`; correct the comment to name what a swap really touches
  - [x] P1.3 SCROLL-REFUSAL-NOT-PER-TARGET: pending sum and stuck direction keyed by `ScrollTarget`
  - [x] P1.4 CLEAR-TARGET-REREAD: `runCommand` takes the armed workspace id and refuses if it left center stage
  - [x] P1.5 PINS-BACKUP-SURVIVES-REPAIR: a real pairing deletes the leftover backup
  - [x] P1.6 Wording: `CompanionMode` KDoc, "both legs" (5 places), the gate source test's comment and allow-list, arch's enable-rule signature
  - Build notes: a leftover pins backup is replaced only when the current pin isn't one a debug extra stored (`files/link/debug-pins`); with no such record it is kept. A phrase swap is now two lines: its `Phrase` entry and its `keys.tsv` row, held together by a unit test.
  - Build evidence: `LinkHubTest` 20/20; `drive-companion-link.sh scroll`, `phrases`, `commands` → 0 failed each, pairing restored (`run-2026-12-23-wp8p1`); `test-drive-companion-link.sh` 44 passed.
  - [x] P1.7 LINKHUBTEST-LOG-RACE: wait for the log line; check the file's other log assertions for the same shape
  - [x] verify-auto
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0 (ktlint, lint, unit tests, assembleDebug, permission guard, input-safety pins, lost-status 0)
    — evidence: `test-drive-companion-link.sh` → 44 passed, 0 failed
  - [x] verify-self (runner subagent, 2026-12-23; boundary: Companion mode's strip, phrase and Clear keys, driven on the phone)
    - [x] gate — evidence: `verify-auto.sh` → exit 0
    - [x] `ScrollGesture` tests assert each listed behaviour, and the diff shows no behaviour change — evidence: ScrollGestureTest 7, 0 failures
    - [x] per-panel refusal; Clear only on its armed workspace — evidence: LinkClaudeskActionsTest 28, 0 failures
    - [x] a real re-pair replaces the leftover pins backup, a stand-in's doesn't — evidence: PinsBackupTest 4, 0 failures
    - [x] phrase keys derive from `Phrase` — evidence: DriverKeyTableTest 3, 0 failures; `test-drive-companion-link.sh` → 44 passed
    - [x] wording — evidence: both greps print nothing
    - [x] LinkHubTest stable — evidence: 20/20 (build) and 5/5 (runner), uncached
    - [x] phone drivers — evidence: `drive-companion-link.sh` scroll, phrases, commands → exit 0, 0 failed, pairing back after each (`run-2026-12-23-wp8p1v`)
  - [x] verify-human — zero admissible leaves (F11)
  - [x] verify-codify — the phase's tests were written with the fixes; added: a confirmed Clear carries its armed workspace (`CompanionControllerTest`). Consuming surface: `drive-companion-link.sh` scroll/phrases/commands on the phone.
    - Test scope: full — suite not long (runtimes.md: gate 17s, guard suite 125s)
    - evidence: `verify-auto.sh` → exit 0; `test-check-probes.sh` → 104 passed, 0 failed (126s)

- [x] Phase 2: Dictation and Send over the link; the HID text path retires (WBS 8.1, 8.3 English)
  **Relevance check (before Phase 2):**
  - Requester still needs this: yes — "start wp8", today
  - Requirements unchanged: yes — WBS 8.1 as planned
  - Solution still feasible: yes — Claudesk's `linkBridge.ts` answers `deliver_text` and `send_prompt`
  - No superior alternative discovered: yes
  **Verdict:** proceed
  **Observable outcomes:**
  - CLI: `zsh -lc './scripts/verify-auto.sh'` exits 0. JVM tests cover: the workspace is pinned at start and stays pinned when center stage moves; one `deliver_text` in flight, the next on its `ok`; text over 16 KiB of UTF-8 is split at a character boundary, no piece over the limit, and the pieces join back to the original; token, segment, Send leave in press order; each failure kind (refused, link off, timeout, dropped) ends the dictation with the right words kept and marked either not sent or unconfirmed; an armed Send runs only after the last `ok`.
  - CLI: `grep -rnE 'TextRun|textRunDemo|dictationDropNext|dryRunTextScale|FOCUS_PROMPT|SEND_PROMPT|SHOW_DOCS' app/src` prints nothing: Companion's only HID items are the shortcut row's chords.
  - CLI (state-changing, phone + stand-in on the tailnet address): `bash probes/m5wp8/drive-dictation-link.sh english <out>` plays `p07.pcm` through `--es dictationAudio`. The stand-in logs one `deliver_text` per `dictation: segment` line, in order, all to the pinned workspace, with matching byte counts; there is no `send_prompt` and no HID item in logcat.
  - CLI (same setup): mode `stopsend` logs exactly one `send_prompt` to the pinned workspace, after the last `deliver_text`; `tapcancel` and `left` log none.
  - CLI (same setup): mode `drop` stops the stand-in mid-dictation. The key's tag reads `dictate:nottyped`, its words stay on screen, and after the stand-in is back no `deliver_text` arrives until the next tap. Mode `refused` (`--fault reject=deliver_text:surface_absent`) shows Claudesk's words and sends nothing more.
  - CLI (same setup): with the HID link off and the dry run off, a read-only dump shows Dictate enabled with the link up. With the stand-in stopped it is disabled.
  - CLI (same setup): from the Dictate tap until the first segment lands, `Type 1` is disabled while the target is `terminal`; it is enabled once the stand-in reports `prompt`.
  - CLI: no word of the dictated prompt appears in logcat or in the stand-in's log. `scripts/check-ui-safe-area.sh` passes in Companion mode.
  **Alignment questions:**
  - Dictate a real prompt into a scratch workspace on Claudesk Dev with another app in front, correct it by speaking, then swipe to send: does it feel as good as the Bluetooth version?
  - (decision) After Send, Claudesk no longer jumps to the Docs tab. Should I send Claudesk a request to add that to the link, or is it fine without?
  - (decision) Dictated text now goes to its own workspace whatever has the Mac's focus. Should ⌘Tab, ⌘Space and ⌃↑ become available while dictating (they are off today, as in M4)?
  - (decision) When the link drops mid-segment, the key says the text may have arrived and to check the Mac. Are the words clear?
  - [x] P2.1 `DictationSession` delivers through a port with its own result type (delivered / not sent / unconfirmed); drop `hid.TextResult`, `keyCount` and the partial-run arithmetic; per-workspace "after a break" memory; the 16 KiB splitter (pure)
  - [x] P2.2 `LinkClaudeskActions`: `deliverText(workspaceId, …)` and `sendPrompt(workspaceId)` in the ordered queue with per-item results and the drop rules above; `onLinkState` settles a delivery whose callback was lost
  - [x] P2.3 `DictationController`/`DictationHub`: pin at start (no workspace or the picker open → refused), the link instead of HID as "usable", Send to the pinned or center-stage workspace
  - [x] P2.4 The enable rules: Dictate on the link (a running dictation can always be stopped); the `keys` keys while dictating follow the reported target; the faces and wording (no "⌘↵"; the unconfirmed state)
  - [x] P2.5 Retire the HID text path: `CompanionActions`, `HidClaudeskActions` (its shortcut chords become a small `ShortcutKeys` class), `TextRun`/`TextRunner`/`sendTextRun`, their debug extras and tests, `probes/m4wp4/drive-textrun.sh`; keep `KeyRun` for `SecretRun`; update the probe checks and docs that name them
  - Build notes:
    - The stand-in plumbing moved out of `drive-companion-link.sh` into `probes/lib-companion-link.sh`, shared with the new driver. `drive-companion.sh`'s `swipe` mode went to the new driver too (Send is a link key now).
    - "Microphone permission needed" now shows on Companion's own notice line, since the strip hides notices while Bluetooth is off.
    - The spacing after a Send is reset only once Claudesk answers `ok`, so a refused Send keeps the space.
    - Backlog items this phase makes moot, to close at finalize: RUN-END-NOTICE-BY-PREFIX, DROPSEND-STREAM-ORPHAN, TAPCANCEL-RING-BUFFER, TONE-SAMPLES-STALE; DEBUG-HOOKS-IN-MAIN and SENDOUTCOME-SENT-TEST-ONLY need rewording.
  - [x] P2.6 `probes/m5wp8/drive-dictation-link.sh` + self-test, taking over `drive-dictation.sh`'s face, tone and log checks (the old driver goes); it uses `lib-link-pins.sh`, `lib-link-hygiene.sh` and `dry_tap`
  - [x] verify-auto
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0 (ktlint, lint, unit tests, assembleDebug, permission guard, input-safety pins, lost-status 0)
    — evidence: self-tests, 0 failed: drive-dictation-link 40, drive-companion-link 44, drive-companion 52
  - [x] verify-self (runner subagent, 2026-12-23; boundary: Companion mode's Dictate/Send key, driven on the phone against the stand-in)
    - [x] gate + the tests assert each listed behaviour — evidence: `verify-auto.sh` → exit 0; DictationSessionTest 40, DictationControllerTest 15, CompanionDictationFlowTest 11, LinkClaudeskActionsTest 36, TextPiecesTest 2, 0 failures
    - [x] the HID text path is gone — evidence: the grep prints nothing
    - [x] `drive-dictation-link.sh english` — evidence: 3 segments = 3 `deliver_text` (124, 201, 59 bytes) to ws-1, no send, nothing over HID, Type 1 off until the first words land
    - [x] `stopsend`, `pinned`, `tapcancel`, `left`, `swipe` — evidence: 0 failed each; one `send_prompt` after the last text, none after a tap or on leaving; ws-1 kept after center stage moved
    - [x] `drop`, `refused` — evidence: 0 failed; nothing resent after the link came back
    - [x] `gates` — evidence: Dictate enabled without Bluetooth, disabled with the link down
    - [x] no word of the prompt in either log; safe area — evidence: every dictating mode's leak check (added to `drop` and `refused` after the run); "checked 106 node(s) … OK"
    - [x] regression — evidence: `drive-companion-link.sh` tiles/keys/commands/picker and `drive-companion.sh` dry/usage/disabled → 0 failed
    - [x] cosmetic, fixed: the drop notice was cut off; now "The link dropped, no answer." — evidence: `run-2026-12-23-p2c/drop.png`
    - [ ] cosmetic: kept words longer than two lines scroll on the key with no sign that there is more  <!-- status: FAILED-cosmetic -->
    - [x] align: are the "May have arrived — check the Mac:" words clear? — evidence: `probes/m5wp8/run-2026-12-23-p2c/drop.png`
  - [x] verify-human (operator, 2026-12-23)
    - [x] P2.verify-human.1 real dictation on Claudesk Dev — operator: "good"
    - [x] P2.verify-human.2 (decision) Docs after Send — operator: yes, ask. Sent: `outbox/2026-12-23-claudesk-companion-show-docs-command.md`; phone side = SURFACE-2026-12-23-SHOW-DOCS-AFTER-SEND-AWAITS-CLAUDESK
    - [x] P2.verify-human.3 (decision) the shortcut row while dictating — operator: yes. ⌘Tab, ⌘Space, ⌃↑ stay on while dictating — evidence: `drive-dictation-link.sh english` → "⌘Tab stays on", 0 failed
    - [x] P2.verify-human.4 (decision) the wording — operator: keep
    - [x] P2.verify-human.5 (decision) two lines, the rest scrolls — operator: accept
  - [x] verify-codify — every approved behaviour has a test: `CompanionDictationFlowTest` (the Dictate/Send key end to end on the JVM), `CompanionControllerTest` (the shortcut row while dictating) and, on the consuming surface, `drive-dictation-link.sh`'s nine modes.
    - Test scope: full — suite not long (runtimes.md: gate 17s, guard suite 126s)
    - evidence: `verify-auto.sh` → exit 0; `test-check-probes.sh` → 103 passed, 0 failed (112s)

- [x] Phase 3: 中文 on the Dictate key (WBS 8.2, 8.3 中文)
  **Relevance check (before Phase 3):**
  - Requester still needs this: yes — WBS 8.2; Phase 2 approved today ("1 good")
  - Requirements unchanged: yes
  - Solution still feasible: yes — `cmn-Hans-CN` is installed on the Pixel (WP1), and the link carries UTF-8
  - No superior alternative discovered: yes
  **Verdict:** proceed
  **Observable outcomes:**
  - CLI: `zsh -lc './scripts/verify-auto.sh'` exits 0. JVM tests cover: a long press while idle switches the language and never starts, stops or sends; a hold that moved is still a swipe; the language survives a restart; segment joining for English–English, 中文–中文 and mixed; fixups skipped for 中文; the model states (ready, downloading, download failed, not supported) and what Dictate does in each, through a fake port.
  - CLI (state-changing, phone + stand-in): `bash probes/m5wp8/drive-dictation-link.sh chinese <out>` holds the Dictate key (`dry_hold`), the face shows 中文, and a zh audio file (`z01.pcm`) is dictated. The recognizer logs `lang=cmn-Hans-CN`; the stand-in logs `deliver_text` in order, with byte counts equal to the app's; the delivered text scores a character error rate ≤ 10 % against `zh-prompts.txt` (`score-cer.py`; the text is kept only in the gitignored run directory).
  - CLI (same setup): the app relaunched still shows 中文, and holding again returns to English. The driver leaves the operator's language as it found it.
  - CLI: `scripts/check-ui-safe-area.sh` passes with the 中文 face showing, and a screenshot has no clipped text.
  **Alignment questions:**
  - Dictate a real Chinese prompt into a scratch workspace on Claudesk Dev: is it accurate enough to use?
  - Long-press to switch, with the language shown on the key: easy to find, and never triggered by accident?
  - (decision) The first 中文 use on a phone without the model starts a download (about 4 minutes) at the switch, with progress on the key. Is starting it without asking right?
  - [x] P3.1 `DictationLanguage` (English `en-US`, 中文 `cmn-Hans-CN`), persisted in `CompanionSettings`; `AndroidRecognizer` takes it at each start and logs the tag
  - [x] P3.2 The model check and download behind a port (`checkRecognitionSupport`, `triggerModelDownload`), run when switching to 中文 and again before a start if not known ready
  - [x] P3.3 Long press in the key's gesture class, a haptic, and an accessibility action; the language and the model state on the face
  - [x] P3.4 Joining rules for Chinese characters and punctuation; fixups by language
  - Build notes:
    - The saved language is shown at once after a restart; its model is looked for at the first tap, which then starts by itself. After a download nothing starts by itself.
    - The live partial counts a Chinese character as two places, so the newest words stay on the key (found in the screenshots).
    - Not tried on the phone: the download itself (the model is already installed). Its states are unit-tested through a fake port.
  - [x] P3.5 Driver mode `chinese` + self-test; a stand-in option that writes delivered text to a mode-600 file in the run directory for scoring (off by default)
  - [x] verify-auto
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0
    — evidence: self-tests, 0 failed: drive-dictation-link 42, fake-claudesk 125
  - [x] verify-self (runner subagent, 2026-12-23; boundary: Companion mode's Dictate/Send key, driven on the phone against the stand-in)
    - [x] gate + the tests assert each listed behaviour — evidence: `verify-auto.sh` → exit 0; 1013 tests, 0 failures
    - [x] `drive-dictation-link.sh chinese` — evidence: 0 failed; `lang=cmn-Hans-CN`; 162 + 144 bytes at both ends; CER 0.011; the operator's language (English) back after the run
    - [x] safe area and screenshots with the 中文 face — evidence: "checked 136 node(s) … OK"; the partial shows its newest words
    - [x] regression: the other nine modes — evidence: 0 failed each
    - [x] regression: the stand-in and `drive-companion-link.sh hold` — evidence: 125 passed; hold 0 failed
    - [x] align: easy to find? — evidence: `probes/m5wp8/run-2026-12-23-p3v/chinese-idle.png`, `english-idle.png`
    - [x] real Chinese speech; accidental holds — by the operator at verify-human
  - [x] verify-human (operator, 2026-12-23: "all good and keep")
    - [x] P3.verify-human.1 a real Chinese prompt on Claudesk Dev — operator: good
    - [x] P3.verify-human.2 the hold — operator: good
    - [x] P3.verify-human.3 (decision) a missing model downloads as soon as 中文 is chosen, without asking — operator: keep
  - [x] verify-codify — added: a tap where 中文 isn't supported, and after a failed check (`DictationControllerTest`). Consuming surface: `drive-dictation-link.sh chinese`.
    - Test scope: full — last phase
    - evidence: `verify-auto.sh` → exit 0; `test-check-probes.sh` → 0 failed

- [x] Phase 4: The Docs tab after Send (added 2026-12-23; operator: "now")
  **Relevance check (before Phase 4):**
  - Requester still needs this: yes — asked for today, routed here by the operator
  - Requirements unchanged: yes — Claudesk built `run_command show_docs` as proposed (`959ca2c`; `inbox/archive/2026-12-23-claudesk-show-docs-command-built.md`)
  - Solution still feasible: yes
  - No superior alternative discovered: yes
  **Verdict:** proceed
  **Observable outcomes:**
  - CLI: `zsh -lc './scripts/verify-auto.sh'` exits 0. JVM tests cover: `show_docs` goes out only after `send_prompt`'s `ok`, for the workspace that was sent, only if that workspace lists it; a refused Send isn't followed by it; its own failure shows nothing and drops no key.
  - CLI (state-changing, phone + stand-in): `drive-dictation-link.sh pinned` → `deliver_text`…, `send_prompt`, `run_command show_docs`, all for ws-1 while ws-2 is at center stage; `stopsend` (a workspace without a Docs tab) → no `run_command`.
  **Alignment questions:**
  - none (the operator asked for exactly this jump; Claudesk's running dev build doesn't have the command yet, so the real one is seen at WP9)
  - [x] P4.1 `Command.ShowDocs`; `LinkClaudeskActions` sends it after a Send's `ok`
  - [x] P4.2 The stand-in and `check-delivery.py` know the command; `pinned` and `stopsend` check it
  - [x] verify-auto
    — evidence: `verify-auto.sh` → exit 0; self-tests, 0 failed: drive-dictation-link 46, fake-claudesk 125
  - [x] verify-self (runner subagent, 2026-12-23; boundary: the Dictate/Send key on the phone)
    - [x] the three Docs tests assert each case — evidence: LinkClaudeskActionsTest 39, 0 failures
    - [x] `pinned` — evidence: 3 `deliver_text`, `send_prompt`, `run_command show_docs`, all ws-1, ws-2 at center stage
    - [x] `stopsend`, `swipe` — evidence: 0 failed, no `run_command`
  - [x] verify-human — zero admissible leaves (F11)
  - [x] verify-codify — the phase's tests came with the code; on the consuming surface, `drive-dictation-link.sh pinned` and `stopsend`
    - Test scope: full — last phase
    - evidence: `verify-auto.sh` → exit 0; `test-check-probes.sh` → 103 passed, 0 failed (112s)

- [x] ship — on `main` (no remote). Full suite: reused the last-phase codify run (`Test scope: full — last phase`, 0 failed). The release build assembles, signed with the operator's key; it isn't installed on the phone.

## Code-Quality Review — m5-wp8-dictation-over-the-link

(code-quality-reviewer subagent, 2026-12-23, window b908561..447b787; it read the code only)

### Strengths
- One ordered queue carries keys, commands, text and Send, with the per-kind drop rules in one place.
- `Delivery.Unconfirmed` separates "never went out" from "may have arrived" all the way to the key's face.
- `DictationSession` handles its lifetimes well, and link results are posted to the main thread first.
- The HID text path was removed, not left behind as a fallback.
- `ScrollGesture`, `Joining`, `TextPieces` and `lib-companion-link.sh` make the logic testable apart from Compose.

### Issues
**CRITICAL**
- (none)

**MAJOR** (both fixed after the review)
- [speech/LanguageModels.kt] A hold and then a tap before the model check answers lost the tap: the tap's callback was discarded while checking. FIXED: `DictationController` owns the pending start, and every path to it goes through `modelChanged`; tests for hold-then-tap.
- [companion/Dictation.kt `begin`] After a missing-language error every further tap restarted the check and could start another download, and the error hid the progress. FIXED: the error is cleared once, when it is acted on; test with repeated taps.

**MINOR**
- [companion/Dictation.kt] The workspace was pinned after the model check, not at the tap. FIXED, with a test.
- [speech/AndroidLanguageModels.kt] A download had no timeout. FIXED: 10 minutes of silence ends it as failed, and a tap looks again (adapter code, not unit-tested).
- [companion/LinkClaudeskActions.kt `showDocs`] A timed-out Docs request held that workspace's keys. FIXED in `KeyHold`, with a test.
- [companion/LinkClaudeskActions.kt `onLinkState`] It runs on another thread than the results, so a narrow race can call unsent text "may have arrived". BACKLOGGED: SURFACE-2026-12-23-QUALITY-LINK-STATE-RACES-RESULTS.
- [companion/ClaudeskActions.kt] The `Press.Refused` doc named text runs. FIXED.

### Assessment
Well built: the move from HID to the link is complete, the thread handover is deliberate, and unclear outcomes are modelled. The weak spot was the language-model start path, whose pending tap had no single owner; that is what the fixes give it. `LinkClaudeskActions` is nearly 500 lines, and its scroll half is a natural split if it grows again.

**After the fixes:** `verify-auto.sh` → exit 0; `test-check-probes.sh` → 103 passed; `drive-dictation-link.sh` `chinese` and `pinned` → 0 failed (`run-2026-12-23-rq`).

## Current Node
- **Path:** Feature > done (archived)
- **Active scope:** none
- **Blocked:** none
- **Unvisited:** none
- **Open discoveries:** none

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->

## Retrospect
- **What changed in our understanding:** the link made dictation safer than Bluetooth, not just equal to it: words pinned to a workspace can't be misplaced, so the shortcut row could be freed while dictating. An outcome can also be unknown, which HID never showed us, and that needed its own words on the key.
- **Assumptions that held:** Claudesk's ordering guarantee, `cmn-Hans-CN` and its accuracy (1.1 % CER on three TTS prompts, against 5.8 % on WP1's five), and M4's near-streaming design, which moved over almost unchanged.
- **Assumptions that were wrong:** that an empty `deliver_text` could focus the Prompt (Claudesk treats it as a no-op), and that the jump to Docs was lost until WP9: Claudesk built the command within the hour.
- **Approach delta:** a fourth phase (Docs after Send) was added on the day. The review found a lost tap on the most natural first use of 中文; it was fixed before closing instead of being backlogged as autopilot's default would have it.

**Feature complete:** M5 WP8 has shipped. Dictate and Send now go over the Claudesk link into the workspace you started in, in English or 中文, with no Bluetooth needed. Try it in the debug app against Claudesk Dev. Requester = operator — closure notice for self-record.
