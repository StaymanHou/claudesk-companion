---
drive_mode: autopilot
---

# Feature: M5 WP8 — Dictation over the link + 中文

**Workflow:** feature
**State:** verify-codify (phase 1 complete)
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

- [ ] Phase 2: Dictation and Send over the link; the HID text path retires (WBS 8.1, 8.3 English)  <!-- status: in-progress -->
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
  - [ ] P2.1 `DictationSession` delivers through a port with its own result type (delivered / not sent / unconfirmed); drop `hid.TextResult`, `keyCount` and the partial-run arithmetic; per-workspace "after a break" memory; the 16 KiB splitter (pure)  <!-- status: NOT-STARTED -->
  - [ ] P2.2 `LinkClaudeskActions`: `deliverText(workspaceId, …)` and `sendPrompt(workspaceId)` in the ordered queue with per-item results and the drop rules above; `onLinkState` settles a delivery whose callback was lost  <!-- status: NOT-STARTED -->
  - [ ] P2.3 `DictationController`/`DictationHub`: pin at start (no workspace or the picker open → refused), the link instead of HID as "usable", Send to the pinned or center-stage workspace  <!-- status: NOT-STARTED -->
  - [ ] P2.4 The enable rules: Dictate on the link (a running dictation can always be stopped); the `keys` keys while dictating follow the reported target; the faces and wording (no "⌘↵"; the unconfirmed state)  <!-- status: NOT-STARTED -->
  - [ ] P2.5 Retire the HID text path: `CompanionActions`, `HidClaudeskActions` (its shortcut chords become a small `ShortcutKeys` class), `TextRun`/`TextRunner`/`sendTextRun`, their debug extras and tests, `probes/m4wp4/drive-textrun.sh`; keep `KeyRun` for `SecretRun`; update the probe checks and docs that name them  <!-- status: NOT-STARTED -->
  - [ ] P2.6 `probes/m5wp8/drive-dictation-link.sh` + self-test, taking over `drive-dictation.sh`'s face, tone and log checks (the old driver goes); it uses `lib-link-pins.sh`, `lib-link-hygiene.sh` and `dry_tap`  <!-- status: NOT-STARTED -->
  - [ ] verify-auto  <!-- status: NOT-STARTED -->
  - [ ] verify-self  <!-- status: NOT-STARTED -->
  - [ ] verify-human  <!-- status: NOT-STARTED -->
  - [ ] verify-codify  <!-- status: NOT-STARTED -->

- [ ] Phase 3: 中文 on the Dictate key (WBS 8.2, 8.3 中文)  <!-- status: NOT-STARTED; depends on Phase 2 -->
  **Observable outcomes:**
  - CLI: `zsh -lc './scripts/verify-auto.sh'` exits 0. JVM tests cover: a long press while idle switches the language and never starts, stops or sends; a hold that moved is still a swipe; the language survives a restart; segment joining for English–English, 中文–中文 and mixed; fixups skipped for 中文; the model states (ready, downloading, download failed, not supported) and what Dictate does in each, through a fake port.
  - CLI (state-changing, phone + stand-in): `bash probes/m5wp8/drive-dictation-link.sh chinese <out>` holds the Dictate key (`dry_hold`), the face shows 中文, and a zh audio file (`z01.pcm`) is dictated. The recognizer logs `lang=cmn-Hans-CN`; the stand-in logs `deliver_text` in order, with byte counts equal to the app's; the delivered text scores a character error rate ≤ 10 % against `zh-prompts.txt` (`score-cer.py`; the text is kept only in the gitignored run directory).
  - CLI (same setup): the app relaunched still shows 中文, and holding again returns to English. The driver leaves the operator's language as it found it.
  - CLI: `scripts/check-ui-safe-area.sh` passes with the 中文 face showing, and a screenshot has no clipped text.
  **Alignment questions:**
  - Dictate a real Chinese prompt into a scratch workspace on Claudesk Dev: is it accurate enough to use?
  - Long-press to switch, with the language shown on the key: easy to find, and never triggered by accident?
  - (decision) The first 中文 use on a phone without the model starts a download (about 4 minutes) at the switch, with progress on the key. Is starting it without asking right?
  - [ ] P3.1 `DictationLanguage` (English `en-US`, 中文 `cmn-Hans-CN`), persisted in `CompanionSettings`; `AndroidRecognizer` takes it at each start and logs the tag  <!-- status: NOT-STARTED -->
  - [ ] P3.2 The model check and download behind a port (`checkRecognitionSupport`, `triggerModelDownload`), run when switching to 中文 and again before a start if not known ready  <!-- status: NOT-STARTED -->
  - [ ] P3.3 Long press in the key's gesture class, a haptic, and an accessibility action; the language and the model state on the face  <!-- status: NOT-STARTED -->
  - [ ] P3.4 Joining rules for Chinese characters and punctuation; fixups by language  <!-- status: NOT-STARTED -->
  - [ ] P3.5 Driver mode `chinese` + self-test; a stand-in option that writes delivered text to a mode-600 file in the run directory for scoring (off by default)  <!-- status: NOT-STARTED -->
  - [ ] verify-auto  <!-- status: NOT-STARTED -->
  - [ ] verify-self  <!-- status: NOT-STARTED -->
  - [ ] verify-human  <!-- status: NOT-STARTED -->
  - [ ] verify-codify  <!-- status: NOT-STARTED -->

## Current Node
- **Path:** Feature > Phase 2 > P2.1
- **Active scope:** P2.1 (`DictationSession` behind a delivery port)
- **Blocked:** none
- **Unvisited:** Phase 3
- **Open discoveries:** none

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->
