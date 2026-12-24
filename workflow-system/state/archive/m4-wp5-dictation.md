---
drive_mode: autopilot
---

# Feature: M4 WP5 — Dictation, near-streaming into the Prompt panel

**Workflow:** feature
**State:** Completed 2026-12-16 (finalized)
**Created:** 2026-12-16
**Entry:** spec (complex feature)
**WBS:** `workflow-system/product/wbs.md` → WP5 (size M). Design: `arch.md` → "Milestone 4 design detail" → Dictation.

## Problem Statement

Companion mode (WP3) has a Dictate/Send key whose tap does nothing yet ("Dictation comes with WP5"). The operator travels with no keyboard and dictates long prompts (median ~100 words), and they correct misrecognitions **by speaking the fix while watching the Mac**, never by editing (prior `spoken-corrections-over-manual-edits`). So the Dictate tap must:
- focus Claudesk's Prompt editor once;
- listen continuously across pauses (WP2: our own `AudioRecord` piped into the on-device recognizer as `EXTRA_AUDIO_SOURCE`, in a segmented session that ends when the pipe closes);
- type each finished segment into the Prompt panel as one `HidItem.TextRun` (WP4) while the operator keeps talking.

The phone shows only what an input device needs: listening state, the live partial, segments waiting, the recognizer and its errors. A second tap stops listening, and the final segment still types. **Send is always a separate, deliberate gesture** (swipe up on the same key, WP3).

## User Stories

- As the operator with no keyboard, I want to tap Dictate and talk, and see my words appear in the front workspace's Prompt panel a few seconds behind my speech, so that I can catch a wrong word and say the correction right away.
- As the operator, I want product terms (Tailscale, logcat, FileVault, Claudesk, …) fixed on the phone before they're typed, so that I don't spend a correction on the same mishearing every day.
- As the operator, I want to tap `1`–`5`, `A`–`C` and ⏎ between sentences while dictating, so that answers and line breaks land where my speech does.
- As the operator, I want to tap Dictate again to stop, watch the last words arrive, then swipe up to send, so that nothing reaches a yolo-mode CC session before I've seen it.
- As the operator, if the Bluetooth link drops mid-dictation, I want to be told plainly, with no surprise typing later, and to see the words that didn't get typed, so that I can dictate them again.

## Acceptance Criteria

**Starting and stopping**
1. **Dictate tap (idle, link ready):**
   - The first tap ever asks for `RECORD_AUDIO` (system dialog). Denied → the strip names it ("Microphone permission needed for Dictate"), and nothing is sent or recorded.
   - With the permission: `focusPrompt()` (⌘⇧O) is sent **once**, then listening starts. A `Reject` haptic and nothing more if ⌘⇧O wasn't sent (refused or no link).
2. **Recognizer:** the on-device recognizer (`createOnDeviceSpeechRecognizer`), else the default one only when on-device is unavailable. Capture is our own `AudioRecord` (16 kHz mono PCM) piped in as `EXTRA_AUDIO_SOURCE`, in a segmented session ended by its audio source. Partials on, no biasing strings. Which recognizer ran is shown and logged.
3. **Second Dictate tap (listening):** the pipe closes and listening stops. Segments still coming from the recognizer, up to `onEndOfSegmentedSession`, are typed (they're what the operator said). Then dictation is idle. The recognizer is destroyed on every exit path (end of session, error, a timeout waiting for the end, leaving the mode).

**Delivery, segment by segment**
4. Each committed segment, after `VocabularyFixups`, goes out as one `ClaudeskActions.deliverText` → one `HidHub.sendTextRun`.
   - A segment that arrives while the previous one types waits on the phone, in order, and is sent from the previous run's `onResult` (never queued in the hub).
5. **Spacing:**
   - A segment is joined to the text before it by one space.
   - No space after a ⏎ typed during this dictation, and none at the very start of a dictation when the phone knows the Prompt is empty: the companion's own Send went out after the last dictation, and nothing has been typed since.
   - The recognizer's text is otherwise typed as given (its capitalization and punctuation).
6. **Untypable characters** in a segment are named on the strip ("Not sent: …"), and the rest of the segment is typed (the existing `sendTextRun` behaviour).
7. **Token keys and ⏎ while dictating** type at the caret as today. They are refused (with `Reject`) while a segment types **or waits**, so they never jump ahead of speech already recognized.
8. **Keys that would move the Mac's focus out of the Prompt editor are disabled while dictation is active** (listening, or segments typing or waiting): agent keys 1–9, ⌘Tab, ⌘Space, Mission Control (⌃↑), Esc. Arrows and ⌘C/⌘V/⌘Z stay enabled (they act inside the Prompt editor) and are refused only while a segment types, as today. **This settles arch's open question 2:** an agent key can't fire mid-dictation, so no segment ever needs to re-run `focusPrompt()`.
9. **Send while dictation is active is refused:** the swipe up on Dictate is not armed (and the accessibility "Send ⌘↵" action returns false) until dictation is idle, so the final segment is always seen on the Mac before a Send. When idle, the swipe sends ⌘↵ then ⌘⇧K exactly as in WP3. **There is never an automatic Send** (Key Decision).

**Link drop and errors**
10. **Link drop mid-dictation:** if a segment's run ends `Dropped`, `Refused` or `NotRunning`, or the link is no longer ready:
    - listening stops at once and the recognizer is destroyed;
    - the strip notice from WP4 stays ("Link dropped after N of M keys — the rest wasn't sent");
    - nothing is queued or retried later (prior `visible-block-over-silent-buffer`).
    **This settles arch's open question 1 (show, don't retry):** the Dictate key's face shows the words that weren't typed (the rest of the dropped segment, from the first unsent character, plus the waiting segments), read-only, labelled "Not typed — say it again:". They stay there until the next Dictate tap, and are never typed and never logged.
11. **Recognizer errors** end listening and are named on the key face/strip by their `SpeechRecognizer` error name (`NO_MATCH`, `LANGUAGE_UNAVAILABLE`, `SERVER_DISCONNECTED`, `CLIENT`, …). A segment already typing finishes.

**Lifecycle**
12. **The mic runs only while Companion mode is in front.** Leaving the mode or the app (`ON_STOP`) does what a stop tap does: the pipe closes, and the remaining segments still type (Mac focus didn't change). There is no microphone foreground service, so the merged-manifest guard is unchanged.

**The phone view (the Dictate key's own face; no other part of the screen changes)**
13. While dictating, the key face shows:
    - "Listening" and the recognizer ("on-device" or "default");
    - the live partial: the last 2 lines, auto-scrolled, bounded to the key, never growing the layout (backlog (7) UX lesson);
    - "N waiting" when segments are queued behind a typing run.
    Nothing on it is editable. A `VirtualKey` haptic marks start and stop. `check-ui-safe-area.sh` passes while dictating.

**Fixups**
14. `VocabularyFixups` (pure) applies `probes.md` §M4 WP2's starting list (log cut/logcut/log code/log cart → logcat; tail scale → Tailscale; track point → trackpoint; file vault/file world/profile vault/profile world → FileVault; key store → keystore; cloud desk/claude desk/clone disk → Claudesk; hand off → handoff; a tv → adb). Matching is whole-word and case-insensitive. The replacement keeps the term's own casing, except that a sentence-initial lowercase term is capitalized. The list is a constant.

**Hygiene and checks**
15. **Logs carry counts and states only:** `dictation: start recognizer=ondevice`, `dictation: segment 3 keys=87`, `dictation: waiting=2`, `dictation: stop`, `dictation: error=NO_MATCH`, `dictation: dropped unsent=…keys`. Never partial or segment text. The usage record counts `dictate` taps (start and stop).
16. **verify-auto** (`./scripts/verify-auto.sh`) is green. New unit tests cover `DictationSession` over fake recognizer events and a fake text sink:
    - segments in order behind a typing run;
    - partials;
    - stop while listening;
    - the final segment after stop;
    - spacing (including after ⏎ and after a Send);
    - a drop clears the waiting segments and exposes the unsent text;
    - errors;
    - leaving the mode;
    - tokens refused while segments wait.
    Plus `VocabularyFixups`, and the key-gating rules (AC 7–9) in `CompanionController`.
17. **verify-self (agent, phone only, debug dry run):** `probes/m4wp5/drive-dictation.sh` uses a debug-only `--es dictationAudio <file>` (in `src/debug`) to swap the mic for a WP2 `say -o` file, and taps Dictate through `dry_tap`. It asserts from `adb logcat -d`, with marks taken from the phone's clock:
    - one `HID dry-run: text: N keys` per segment, in order;
    - a fixup applied (a prompt containing "tail scale" yields the fixed key count);
    - the partial visible on the key face (uiautomator dump);
    - the final segment typed after the stop tap, and nothing after it;
    - agent keys disabled while listening;
    - the swipe refused while listening;
    - no dictated text in the log.
18. **verify-human (operator, `../claudesk-scratch`):**
    - dictate a long prompt and watch it arrive segment by segment;
    - correct a misrecognition by dictating the fix;
    - tap a token and ⏎ between sentences;
    - stop, then swipe up to send;
    - judge the latency and the haptics.
    This is also the WP4 greenlit real-run check that "rides with WP5".
19. Backlog SURFACE-2026-12-08-M4-DICTATION-DESIGN-INPUTS is resolved at finalize: each of its seven inputs is marked built or overridden, with reasons (3: the editable draft → near-streaming; 4: "offline: unavailable" → recognizer name + named errors).

## Out of Scope

- **Restart-per-segment capture.** The `RecognizerPort` keeps the seam, but WP2 showed the audio-ended segmented session works on both recognizers. So WBS 5.1's "restart loop" test is dropped and only built if dogfooding shows the segmented session failing.
- `EXTRA_BIASING_STRINGS` (WP2: no effect).
- An editable phone draft, Deliver, Discard, a Stop button, a progress line (near-streaming; operator 2026-12-15/16).
- **A one-tap retry after a link drop** (AC 10 chooses show-for-re-dictation).
- Re-focusing the Prompt mid-dictation, or dictation following an agent key into another workspace (AC 8 makes it impossible instead).
- A user-editable fixups list (constant in v1; the dogfood day feeds additions).
- Driving Claudesk's own "mark as dictated" Prompt toggle (`promptDictatedWrap`, Claudesk paydown WP10). It's the operator's Mac-side setting and applies to whatever is sent, so the phone needn't know about it.
- A `say`-aloud fallback for verify-self (file input works, WP2).
- The WP2 probe-script MINORs (backlog `m4-wp2-recognizer-probe`), unless WP5 edits those files anyway.

## Technical Constraints

- **3rd-party/platform probe:** the platform `SpeechRecognizer` is covered by a completed probe (WBS WP2 ✅, `probes.md` §M4 WP2):
  - file/pipe input works only with the `<queries>` entry for `RecognitionService` (already in the main manifest);
  - accept the first `ok` from `checkRecognitionSupport`;
  - the silence-ended segmented mode is unusable.
  No unprobed dependency.
- **Built on WP4:** `HidHub.sendTextRun(text, onResult)`, one run at a time (chain from `onResult`), `stopTextRun()`, `TextResult` (`Typed` / `Stopped` / `Dropped` / `Refused` / `NotRunning`). `NotRunning` from the safety deadline means "sent count unknown", so never resend on it (AC 10 shows the text, never resends). Other input is already refused while a run types ("Typing the prompt — nothing else sent").
- **The seam:** Companion UI calls only `ClaudeskActions` / `CompanionController`. Dictation reaches HID only through `ClaudeskActions.deliverText` (add a result callback to it) and `focusPrompt()`. `DictationSession` is pure (no Android imports) and unit-tested. `AndroidRecognizer` is main-thread-only, the `AudioRecord` → pipe writer runs on its own thread, and the recognizer is destroyed on every exit.
- **Permissions:** no new ones. `RECORD_AUDIO` is on the allow-list and asked at the first Dictate tap. No `FOREGROUND_SERVICE_MICROPHONE` (the mic stops with the mode). `INTERNET` stays forbidden. The merged-manifest guard stays as it is.
- **Debug hooks go in `src/debug`** (`dictationAudio` reuses `debugprobe/AudioFeeder.kt`'s real-time file → pipe feeder, or a slim copy). The release build has no file-audio path.
- **Device drivers:** source `lib-adb-guard.sh`, run the debug app in the dry run with `--ez hidDisconnect true` (so the strip is Off: assert notices from the log), take log marks from the phone's clock, read mid-run assertions from `adb logcat -d`, and start activities with `-f 0x24000000` where repeated intents are sent. Install only a changed APK, with a timeout (Play Protect).
- **The Mac is shared:** no agent-side check types on the Mac. Real deliveries go to verify-human (or a greenlight with a time estimate).
- **Claudesk ≥ v0.11.3** (⌘⇧O always focuses the Prompt editor, caret at the end). Return in the Prompt editor is a newline.

## Open Questions

- [x] (arch open 1) Unsent words after a link drop: **shown on the key face for re-dictation; no retry** (AC 10). Assumed, flag at review.
- [x] (arch open 2) `focusPrompt()` after an agent key mid-dictation: **moot, because focus-moving keys are disabled while dictating** (AC 8). Assumed, flag at review.
- None needing research. WP2 answered the recognizer unknowns, and WP4 built the delivery primitive.

## Asked

None. Both arch-flagged questions are rare paths (the link stays up while the UI is in front: M2 soak, 0 drops in 176 min). Each is cheap to change after dogfooding, so they're taken as defaults below and flagged for this review instead of interrogated.

## Assumed

1. **AC 8 (disable focus-moving keys while dictating)** instead of re-running ⌘⇧O after them. Re-focusing after ⌘Tab/⌘Space would send ⌘⇧O to another app (e.g. a browser's bookmarks manager), and after an agent key it would carry the dictation into a different workspace mid-sentence. `[PRIOR: visible-block-over-silent-buffer]` agrees (block visibly). Cost: one stop tap before switching workspace.
2. **AC 10 (show the unsent words, no retry).** A retry would type stale text after a reconnect, when the caret may have moved, and `Dropped` can overstate delivery by one key (backlog m3-wp5 MINOR). `[PRIOR: visible-block-over-silent-buffer]` and `[PRIOR: spoken-corrections-over-manual-edits]` agree. The words shown on the phone are a failure-path exception to `input-device-first`, because they exist nowhere else.
3. **AC 9:** Send is refused while dictation is active, so the final segment is seen first. `[PRIOR: next-step-under-the-thumb]` agrees: the same key sends once idle.
4. **AC 7:** tokens and ⏎ are refused while a segment waits (not only while it types), so a tap can't jump ahead of recognized speech.
5. **AC 12:** leaving the mode or the app = a stop tap (remaining segments still type). The Mac's focus is unaffected by the phone leaving the app.
6. **AC 5:** the leading space is decided by phone-known state only (after ⏎, or right after the companion's own Send → no space). Otherwise one space, because a stray leading space in a prompt is harmless.
7. **AC 13:** the dictation view lives in the Dictate key's own face (88 dp, 2 lines of partial plus a status line), so the WP3 layout doesn't shift. No mockup: one element, one obvious place.
8. **AC 14:** fixups are case-insensitive whole-word matches, the replacement keeps its own casing, and a sentence-initial one is capitalized.
9. A **timeout waiting for `onEndOfSegmentedSession`** after stop (a few seconds, set in the plan). It destroys the recognizer and drops nothing already received.
10. Restart-per-segment is **not built** (Out of Scope). The port keeps the seam.
11. The `dictate` usage count counts every tap (start and stop), not sessions.
12. `ClaudeskActions.deliverText` gains a result callback (`(TextResult) -> Unit`) so the session can chain. M5's link implementation will need the same shape.

## Work Tree

- [x] Phase 1: Engine and streaming delivery on the Dictate tap  <!-- status: done -->
  Spec AC 1–6, 14, 15, 16 (engine half), 17 (delivery half). The key face is minimal here ("Listening" / idle); the full view, gating, drop and lifecycle are Phase 2.
  **Observable outcomes:**
  - CLI: `./scripts/verify-auto.sh` exits 0, and `zsh -lc './gradlew testDebugUnitTest --tests "*DictationSession*" --tests "*VocabularyFixups*" --tests "*HidClaudeskActions*"'` reports the new tests passing: segments in order behind a typing run, the final segment after stop, spacing (one space; none after ⏎, none after the companion's own Send), stop while listening, an error ends listening, a dropped run exposes the unsent text and clears the waiting segments, the stop timeout destroys the recognizer; every fixup in the starting list, whole-word only ("tail scales" untouched), sentence-initial capitalized; `deliverText` → one `HidItem.TextRun`, never followed by ⌘↵.
  - CLI (state-changing, phone: installs the debug APK, pushes a WP2 `say -o` audio file into the debug app's own files dir, grants `RECORD_AUDIO` with `pm grant`): `bash probes/m4wp5/drive-dictation.sh dry com.claudesk.companion.debug <out>` exits 0. From `adb logcat -d` (clock-marked), it asserts:
    - after one `dry_tap` on Dictate: `companion key=dictate`, then the dry-run chord for ⌘⇧O exactly once, then `dictation: start recognizer=ondevice`;
    - one `HID dry-run: text: N keys` per `dictation: segment` line, in order, with N equal to the segment's logged `keys=`;
    - for the prompt containing "tail scale", the fixed segment's key count matches the fixed text's length (the driver computes it from the known prompt);
    - after the second `dry_tap`: `dictation: stop`, the final segment's text run, then `dictation: idle`, and no `HID dry-run: text:` line after it for 10 s;
    - no prompt word appears anywhere in the log (grep for 5 distinctive words of the prompt file).
  - CLI: `bash scripts/check-adb-input-safety.sh` exits 0 with `probes/m4wp5/drive-dictation.sh` among the pinned scripts (it sources `lib-adb-guard.sh`, taps only through `dry_tap`).
  **Alignment questions:**
  - none (no real delivery yet: the Mac-side look of segments arriving, spacing included, is Phase 2's verify-human)
  - [x] P1.1 `speech/VocabularyFixups` (pure, constant list from `probes.md` §M4 WP2): whole-word, case-insensitive, keeps the term's casing, capitalizes a sentence-initial one. Unit tests.  <!-- status: done -->
  - [x] P1.2 `speech/RecognizerPort` (start(onEvent), stop(), destroy(); events: Ready(recognizer), Partial(text), Segment(text), End, Error(name)) and `speech/DictationSession` (pure): states Idle / Listening(partial, waiting) / Finishing / Failed(reason) / Dropped(unsent); a `TextSink` port (`deliver(text, onResult)`); the one-run-at-a-time pipeline chained from `onResult`; spacing state (after ⏎ via `noteNewline()`, after Send via `notePromptSent()`); fixups applied per segment; stop → `Finishing` until End or the timeout event; any non-`Typed` result → `Dropped(unsent = rest of the segment from the first unsent char + waiting)` and the port stopped. Counts-only log lines through an injected logger. Unit tests over fake events (spec AC 16 list).  <!-- status: done -->
  - [x] P1.3 `ClaudeskActions.deliverText(text, onResult: (TextResult) -> Unit): Press` + `HidClaudeskActions` over `HidHub.sendTextRun` (Refused while a secret/text run types, NotSent with no link); the `TextSink` adapter. Unit tests in `HidClaudeskActionsTest`.  <!-- status: done -->
  - [x] P1.4 `speech/AndroidRecognizer` (main thread): on-device (`createOnDeviceSpeechRecognizer`, availability via `isOnDeviceRecognitionAvailable`), else the default one; segmented session ended by the audio source; partials on; no biasing; first `ok` from `checkRecognitionSupport`; `destroy()` on every exit. An `AudioSource` interface writes 16 kHz mono PCM into the pipe's write end on its own thread: `MicSource` (`AudioRecord`, `VOICE_RECOGNITION`) in main. Error names reuse the probe's `errorName` mapping (moved to main).  <!-- status: done -->
  - [x] P1.5 Wiring: a `DictationHub` (process-wide, like `CompanionHub`) owning one session; the Dictate tap (`CompanionController.dictate()`): first tap ever asks `RECORD_AUDIO` through an activity-result launcher (denied → strip notice "Microphone permission needed for Dictate", nothing sent); granted → `focusPrompt()` once (not sent → `Reject`, no listening), then start; a tap while active → stop. The swipe's Send calls `notePromptSent()`; ⏎ calls `noteNewline()`. Usage count `dictate` per tap. Replace `DICTATE_LATER`. Minimal key face: "Listening" while active.  <!-- status: done -->
  - [x] P1.6 Debug `--es dictationAudio <name>` (src/debug, `CompanionDebugExtras`): the next Dictate tap uses a `FileSource` reading `<filesDir>/<name>` (raw 16 kHz s16le) in real time instead of the mic, then silence until stop (a quiet mic), not end-of-stream. Logged as `dictation: audio=file`. Release twin ignores it.  <!-- status: done -->
  - [x] P1.7 `probes/m4wp5/drive-dictation.sh dry <pkg> <out>` (+ `test-drive-dictation.sh` self-test of its parsers and refusals): installs only a changed APK with a timeout, aborts on a missing start line within ~20 s, relaunches with `hidDryRun true` + `hidDisconnect true`, pushes the audio (reusing `probes/m4wp2/make-audio.sh` output; generated audio stays gitignored), marks by the phone's clock, taps via `dry_tap`, asserts from `adb logcat -d`, streams the full log to `<out>` as the record.  <!-- status: done -->
  - [x] verify-auto  <!-- status: done -->
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK" (ktlintCheck, lintDebug, testDebugUnitTest, assembleDebug; merged-manifest guard "checked 8 requested permission(s)… OK"; input-safety pins "10 input-sending script(s) checked… OK", drive-dictation.sh among them)
    — evidence: `./gradlew testDebugUnitTest --tests "*DictationSession*" "*VocabularyFixups*" "*HidClaudeskActions*" "*DictationController*" "*CompanionController*"` → exit 0, 75 tests, 0 failures
    — evidence: `bash probes/m4wp5/test-drive-dictation.sh` → exit 0, "20 passed, 0 failed" (logcheck fixtures + the driver's safety shape)
  - [x] verify-self  <!-- status: done -->
    - [x] O1 gate + targeted tests — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK"; `gradlew testDebugUnitTest --rerun` (DictationSession 22/22, VocabularyFixups 10/10, HidClaudeskActions 22/22, 0 failures); every listed behaviour has a named test (e.g. "the tail scales are fine" untouched; the drop keeps "world second part third")
    - [x] O2 the Dictate key on the Companion screen (integration boundary) — evidence: `bash probes/m4wp5/drive-dictation.sh dry com.claudesk.companion.debug <out>` → exit 0 in 61 s, "recognizer=ondevice segments=5 fixups=1 after_stop=1 stop=yes idle=yes"; the runner's own read of all.log: one ⌘⇧O chord, then 5 segments (keys=123/98/142/95/14), each followed by its own "text: N keys" and typed N/N, segment 5 after the stop, then idle, nothing in the next 10 s; none of prompt 7's 33 distinct 5+-letter words in the log. Refinements accepted (fixups≥1 is a little weaker than key-count arithmetic; the spelling is unit-tested)
    - [x] O3 input-safety pins — evidence: `bash scripts/check-adb-input-safety.sh` → exit 0, "10 input-sending script(s) checked … OK"; the driver sources lib-adb-guard.sh and taps only via dry_tap (lines 92, 102)
    - [x] align: none
  - [x] verify-human  <!-- status: done --> — zero admissible leaves (F11); advanced per drive_mode=autopilot (the Mac-side flow is Phase 2's verify-human)
  - [x] verify-codify  <!-- status: done -->
    Test scope: full — suite not long (runtimes.md: gate 4–53 s + `bash probes/test-check-probes.sh` 232 s < 300 s)
    — evidence: new `CompanionDictationFlowTest` (the consuming surface: the Dictate key through the real CompanionController → DictationController → DictationSession → HidClaudeskActions, faking only the HID queue, the run slot and the recognizer): one ⌘⇧O per dictation, segments typed in order with fixups and spacing (after ⏎, after a token, after Send), never a ⌘↵, a tap during the final run refused; 3/3 pass
    — evidence: `probes/test-check-probes.sh` now runs `m4wp5/test-drive-dictation.sh`; full run → exit 0, "84 passed, 0 failed" (246 s)
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK"

- [x] Phase 2: The phone view, key gating, link drop and lifecycle  <!-- status: done -->
  Spec AC 7–13, 15–18.
  **Relevance check (before Phase 2):**
  - Requester still needs this: yes — WP5 is on M4's critical path to the dogfood day (WP6)
  - Requirements unchanged: yes — the spec's AC 7–13 stand; Phase 1 changed nothing they rely on
  - Solution still feasible: yes — Phase 1 proved the pipeline on the Pixel (5 segments, on-device, fixups, final after stop)
  - No superior alternative discovered: yes — none
  **Verdict:** proceed
  **Observable outcomes:**
  - CLI: `./scripts/verify-auto.sh` exits 0, with new `CompanionController` tests: while dictation is active, agent keys / ⌘Tab / ⌘Space / ⌃↑ / Esc report disabled and a press is refused without a send; tokens and ⏎ are refused while a segment types or waits; `swipeSend()` is refused while active; arrows and ⌘C/⌘V/⌘Z still send between segments.
  - CLI (state-changing, phone: as Phase 1): `bash probes/m4wp5/drive-dictation.sh all com.claudesk.companion.debug <out>` exits 0 and adds:
    - **view:** a `uiautomator dump` while listening shows the Dictate node with "Listening", "on-device", and non-empty partial text; "N waiting" appears at least once in the dumps taken during the run (or the log's `dictation: waiting=` is ≥ 1 when it appears);
    - **gating:** while listening, the Workspace 1 and Shortcut ⌘Tab nodes are `enabled=false`; after `dictation: idle` they are `enabled=true`;
    - **send refused:** the accessibility custom action "Send ⌘↵" while listening logs a refusal and no `⌘↵` dry-run chord; after idle it sends;
    - **drop:** with the debug `--ez dictationDropNext true` (the next text run ends `Dropped` after half its keys, dry run only), the log shows `dictation: dropped unsent=K keys`, `dictation: idle` with no further text runs, and the Dictate node shows "Not typed — say it again:" and stays until the next tap;
    - **lifecycle:** while listening, `relaunch` to the Keyboard & mouse mode (debug `--es mode` or the mode tab via `dry_tap`) logs `dictation: stop reason=left`, the remaining segments type, and the recognizer is destroyed (`dictation: recognizer destroyed`);
    - no prompt word in the log.
  - CLI: `scripts/check-ui-safe-area.sh com.claudesk.companion.debug "Listening"` exits 0 while dictating (the driver runs it mid-session).
  - CLI: `scripts/check-manifest-permissions.sh` still passes (no new permission, no microphone service type).
  **Alignment questions:**
  - Happy path in `../claudesk-scratch` (real Mac, you drive): tap Dictate, dictate a long prompt with pauses; do segments arrive in the Prompt panel near-streaming, with sensible spacing between them? Does the latency feel right?
  - Correct a misrecognition by dictating the fix, tap `1` and ⏎ between sentences, tap Dictate to stop, then swipe up to send: does the whole flow feel right, haptics included?
  - The Dictate key's face while dictating (Listening, recognizer, 2 lines of partial, "N waiting"): readable at a glance? (Assumed 7)
  - Disabled agent keys and shortcuts while dictating, now that you see it: still what you want, or should an agent key stop dictation instead? (spec AC 8 / Assumed 1)
  - Swipe-to-send refused until you stop: still what you want? (AC 9 / Assumed 3)
  - The "Not typed — say it again:" words after a link drop (shown from the debug drop screenshot, no real drop needed): still show-not-retry? (AC 10 / Assumed 2)
  - [x] P2.1 Gating in `CompanionController` (pure, tested) + the screen: `dictationActive` flow from `DictationHub`; focus-moving keys disabled (visibly) and refused; tokens/⏎ refused while typing or waiting (`Reject`); the swipe not armed and the accessibility Send returning false while active.  <!-- status: done -->
  - [x] P2.2 The key face: "Listening · on-device|default", the partial (last 2 lines, auto-scrolled, bounded to the 88 dp key), "N waiting", errors by name, "Not typed — say it again:" + the unsent words (read-only, scrollable, cleared by the next tap); `VirtualKey` haptic at start and stop.  <!-- status: done -->
  - [x] P2.3 Link drop and errors end-to-end: a link-not-ready transition while active stops the session (`HidHub.state`); `Dropped`/`Refused`/`NotRunning` from a segment → `Dropped(unsent)`; the WP4 strip notice stays; recognizer errors end listening with the name shown. Debug `--ez dictationDropNext true` (src/debug, dry run only, refused and logged otherwise) makes the next dry-run text run end `Dropped` after half its keys.  <!-- status: done -->
  - [x] P2.4 Lifecycle: `ON_STOP` or leaving Companion mode = stop (remaining segments still type); the end-of-session timeout destroys the recognizer; the mic never runs with Companion out of front.  <!-- status: done -->
  - [x] P2.5 Driver `all`: the view, gating, send-refused, drop, lifecycle and safe-area checks above; self-test updated.  <!-- status: done -->
  - [x] P2.6 Close the loop on SURFACE-2026-12-08-M4-DICTATION-DESIGN-INPUTS: note per input (1)–(7) built or overridden, with reasons, ready for finalize's `**Backlog resolved:**` line.  <!-- status: done -->
  - [x] verify-auto  <!-- status: done -->
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK" (merged-manifest guard "checked 8 requested permission(s)… OK": no new permission; input-safety pins "10 input-sending script(s) checked… OK")
    — evidence: `./gradlew testDebugUnitTest --rerun` CompanionController, DictateFace, DictationController, HidHub → exit 0, 74 tests, 0 failures (gating, face, link watch, drop hook)
    — evidence: `bash probes/m4wp5/test-drive-dictation.sh` → exit 0, "23 passed, 0 failed" (logcheck, face.py, driver safety shape)
  - [x] verify-self  <!-- status: done -->
    - [x] O1 gating unit tests in the gate — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK"; CompanionControllerTest 20/20 (focus-moving keys refused + disabled, tokens/⏎ refused while a segment types or waits, Send refused while active, arrows and ⌘C/⌘V/⌘Z still send)
    - [x] O2 the Companion screen's keys and Dictate key (integration boundary) — evidence: `bash probes/m4wp5/drive-dictation.sh all com.claudesk.companion.debug <out>` → exit 0, "drive-dictation all: 0 failure(s)", 173–175 s, rerun after the layout fix → exit 0 in 174 s
      - view: face "Listening · on-device" / partial / "tap: stop" (dump); `dictation: waiting=1` in the log at the stop tap (no dump caught "N waiting" on the face; unit-tested)
      - gating: Workspace 1 + Shortcut ⌘Tab disabled while listening, enabled once idle (dumps)
      - send refused: a real 150 dp swipe up while listening → "companion key=send refused", no chord; once idle → ⌘↵ + Docs chord
      - drop: "HID dry-run: text: dropped 61/122", "dictation: dropped unsent=61 keys", idle at once, 1 run only; face "Not typed — say it again:", still there 3 s later, cleared by the next tap
      - left: Keyboard & mouse tab → "dictation: stop reason=left", "recognizer destroyed", the remaining segment (43 keys) typed in full, idle
      - hygiene: no prompt word in the 84-line log of all three modes
    - [x] O3 safe area while dictating — evidence: `check-ui-safe-area.sh` mid-session → "checked 81 node(s) … OK" (it can't see text clipped inside a key: that was caught by screenshot, below)
    - [x] O4 merged-manifest guard — evidence: `zsh -lc './scripts/check-manifest-permissions.sh'` → exit 0, "checked 8 requested permission(s) … OK"; foregroundServiceType="connectedDevice" only
    - [x] O5 the key face fits (was FAILED-cosmetic: hint clipped under a two-line partial, and under the untyped words) — fixed in place (SHORTCUT below), re-verified by two fresh subagents: listening frame /private/tmp/claude-501/s/110859450081/scratchpad/wp5-p2/reverify2/listen-keyfull-05.png and drop view /private/tmp/claude-501/s/110859450081/scratchpad/wp5-p2/reverify2/drop-keyfull.png show title, two whole body lines and the full hint inside the key
    - [x] align: happy-path latency (phone side, dry run) — evidence: /private/tmp/claude-501/s/110859450081/scratchpad/wp5-p2/verify-self/drv/all.log: tap → first segment 8.4 s (TTS sentence), each run starts ≤ 2 ms after its commit, ~25 ms/key (123 keys 3.1 s, 98 in 2.5 s, 142 in 3.6 s); the final segment typed 1.6 s after the stop tap. Mac-side feel and spacing: operator
    - [x] align: correct by dictation / tokens / stop / swipe, haptics — operator-only, nothing captured
    - [x] align: key face readable — evidence: /private/tmp/claude-501/s/110859450081/scratchpad/wp5-p2/reverify2/listen-keyfull-05.png (listening), /private/tmp/claude-501/s/110859450081/scratchpad/wp5-p2/verify-self/cap2/s1-face.png ("Typing… / the last words" after stop)
    - [x] align: disabled keys while dictating — evidence: /private/tmp/claude-501/s/110859450081/scratchpad/wp5-p2/verify-self/cap/listening.png vs /private/tmp/claude-501/s/110859450081/scratchpad/wp5-p2/verify-self/cap/drop.png (Esc/⌘Tab/⌘Space/⌃↑ dimmed; agent tiles are blank, so their dimming is hard to see)
    - [x] align: Send refused until stop — evidence: drv/all.log "companion key=send refused", then "companion key=send" once idle
    - [x] align: show-not-retry after a drop — evidence: /private/tmp/claude-501/s/110859450081/scratchpad/wp5-p2/reverify2/drop-keyfull.png (key) and /private/tmp/claude-501/s/110859450081/scratchpad/wp5-p2/verify-self/cap/drop.png (full screen, strip "Link dropped after 61 of 123 keys — the rest wasn't sent")
  - [x] verify-human  <!-- status: done --> — operator approved all 6 leaves ("all good", 2026-12-16)
    - [x] P2.verify-human.1 happy path on the real Mac in ../claudesk-scratch (first tap's mic dialog; long prompt with pauses; segments near-streaming, spacing; correct by dictating; `1` and ⏎ between sentences; stop; swipe up to send; haptics) — also WP4's greenlit real run  <!-- status: done -->
      - evidence (2026-12-16): the operator dictated a test prompt from the debug app into this workspace's Prompt panel and sent it with the swipe: segments in order joined by single spaces; ⏎ + token + dictated words gave "1 As more…" / "A Abc…" lines; Claudesk's dictated wrap around it; a leading space on the first segment (Assumed 6). Operator: "all good" (2026-12-16).
    - [x] P2.verify-human.2 the key face while dictating readable at a glance (Assumed 7)  <!-- status: done -->
    - [x] P2.verify-human.3 focus-moving keys disabled while dictating — still what you want? (AC 8 / Assumed 1)  <!-- status: done -->
    - [x] P2.verify-human.4 swipe-to-send refused until you stop — still what you want? (AC 9 / Assumed 3)  <!-- status: done -->
    - [x] P2.verify-human.5 "Not typed — say it again:" after a drop, no retry — still what you want? (AC 10 / Assumed 2)  <!-- status: done -->
    - [x] P2.verify-human.6 (decision) accept the evidence gap: "N waiting" never caught on the face on the device (log + unit tests only)  <!-- status: done -->
  - [x] verify-codify  <!-- status: done -->
    Test scope: full — last phase
    — evidence: `CompanionDictationFlowTest` grown to 6 (the consuming surface, the Companion screen's keys and Dictate key, through the real CompanionController → DictationController → DictationSession → HidClaudeskActions): while dictating an agent key and ⌘Tab queue nothing, arrows still go, Send is refused, the agent key works again once idle; a link drop ends it, keeps "there waiting words", types nothing more, and the next tap sends one fresh ⌘⇧O; leaving the mode stops listening and what was said still types. 6/6 pass
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK"; 769 unit tests, 0 failures
    — evidence: `bash probes/test-check-probes.sh` → exit 0, "84 passed, 0 failed" (236 s; runs `m4wp5/test-drive-dictation.sh`, now 23 checks incl. face.py)

## Build notes (Phase 1)
- P1.4: `checkRecognitionSupport` is not called. WP2's dictate runs never needed it; `isOnDeviceRecognitionAvailable` picks on-device vs default. `EXTRA_AUDIO_SOURCE` needs API 33, so below that the port reports `ANDROID_TOO_OLD` (minSdk stays 31; the Pixel is API 37).
- P1.7: the driver needs the debug build installed (as WP4's does) instead of installing a changed APK itself. The WP3 driver no longer taps Dictate (a tap now starts dictation and could open the microphone dialog); its Dictate coverage moved here. A `uiautomator` dump once came back with every text attribute empty mid-dictation, so `tap_dictate` waits for a dump that shows the banner before `dry_tap`. The tap's `companion key=dictate` line follows its ⌘⇧O chord (the controller records a press after it returns).
- P1.6/P1.7: the driver can't see the recognized text, so instead of key-count arithmetic each segment logs a counts-only `fixups=N` (`dictation: segment 3 keys=87 fixups=1`), and the driver asserts ≥ 1 fixup on a prompt whose TTS audio is known to come out as "file vault" (p07).

## Build notes (Phase 2)
- P2.1: gating lives in `CompanionController` (`FOCUS_MOVING`, `TYPING`, `enabled(key, active)`); the screen disables the focus-moving keys and the agent tiles while dictation is active; a press that arrives anyway is refused (logged, not counted). The swipe neither fills nor arms while dictating, and `swipeSend()` refuses.
- P2.2: the face is a pure `dictateFace(view, armed)` (unit-tested): the partial is its tail (≤ 80 chars, about two lines), untyped words scroll inside the key (≤ 36 dp).
- P2.3: `DictationHub` watches `HidState.Connected || dryRun`; going false calls `session.linkLost()`. Debug `--ez dictationDropNext true` sets `HidHub.debugDropNextTextRun` (dry run only): the next dry-run run fails its sends from half its presses on.
- P2.4: `MainActivity.onStop` and Companion mode leaving composition (`DisposableEffect`) both call `dictation.leave()`.
- P2.5: driver modes `dry` (now with the listening/idle checks), `drop`, `left`, `all`; `face.py` reads the key's texts. `all` passes 28/28 on the Pixel in 175 s.

## Backlog SURFACE-2026-12-08-M4-DICTATION-DESIGN-INPUTS — disposition (for finalize)
1. **Continuous capture** — built: our own `AudioRecord` piped in as `EXTRA_AUDIO_SOURCE`, one segmented session ended by its audio source (WP2's choice), not restart-per-segment (kept as a seam only).
2. **Fix-up map + biasing** — map built (`VocabularyFixups`, WP2's list); `EXTRA_BIASING_STRINGS` overridden (WP2: no effect on-device, worse on the default recognizer).
3. **Editable draft before a separate Send** — overridden by near-streaming (operator, 2026-12-15/16: corrections are spoken while watching the Mac). The safety half stands: never auto-sent; Send is refused while dictating and is its own swipe.
4. **"Offline: unavailable" state** — overridden: the recognizer's name and its errors by name (`ACCESS_NETWORK_STATE` isn't on the allow-list; the recognizer's own error says the same).
5. **Re-measure on the Pixel** — done in WP2 (on-device 1.8 % vs default 6.4 % WER on TTS).
6. **Token keys** — built in WP3: `1`–`5`, `A`–`C`, ⏎ (a newline in the Prompt editor, never Send); `vh` dropped by the operator (2026-12-16: a bare "1" is read as vh1 in context).
7. **Streaming in a bounded view** — built: segments stream into the Prompt panel as they commit; the live partial shows on the Dictate key, bounded to its tail (two lines), so nothing grows the layout.

## Ship (2026-12-16)
- Cleanup: tree clean, no TODO/FIXME in the new files, no scratch files tracked (device captures live in the session scratchpad).
- Full suite: reused the last-phase codify run (`Test scope: full — last phase`: 769 unit tests, 0 failures; `bash probes/test-check-probes.sh` 84 passed, 0 failed). Linters re-run at ship: `./scripts/verify-auto.sh` → "verify-auto: OK"; input-safety pins OK.
- Release: committed on `main`; the repo is local with no remote (private/local per CLAUDE.md), so there is no push.

## Current Node
- **Path:** Feature > done (archived)
- **Active scope:** none
- **Blocked:** none
- **Unvisited:** none
- **Open discoveries:** 1 (arch.md size guard, backlogged)

## Retrospect
- **What changed in our understanding:** the dictation design held, but two details only showed up on the device: Claudesk's own "mark as dictated" wrap goes around whatever the phone types (no phone change needed), and the key face needs real room. Two body lines plus a hint overflow an 88 dp key at default sizes (caught by screenshot, not by the safe-area guard, which can't see clipping inside a node). The review found what no test had covered: a timer from one dictation outliving it into the next. Back-to-back dictations are exactly the operator's correction pattern.
- **Assumptions that held:** WP2's capture choice (our `AudioRecord` → `EXTRA_AUDIO_SOURCE`, audio-ended segmented session) worked first time on the device, on-device, with partials and segments as probed; WP4's one-run-at-a-time `TextRun` chained cleanly from `onResult`; the debug file-audio path made the whole flow agent-verifiable with no sound and no Mac; the spec's defaults (disable focus-moving keys, show-not-retry, Send refused while dictating) were confirmed at verify-human unchanged.
- **Assumptions that were wrong:** the plan's fixup check by key-count arithmetic was impossible by design (the driver can't see recognized text), so it became a counts-only `fixups=N` log field; `companion key=dictate` logs after its own ⌘⇧O chord (the controller records a press once it returns); a `uiautomator` dump can come back with every text empty, and a face dump can land on the partial's empty moment at a segment commit, so the driver waits/retries; `checkRecognitionSupport` wasn't needed.
- **Approach delta:** two phases as planned. Additions: the WP3 driver stopped tapping Dictate (a tap now starts dictation and could open the mic dialog); a pure `DictateFace` for the key's text; `HidHub.debugDropNextTextRun` to drive the drop path in the dry run; the layout fix via the in-place shortcut (two fresh re-verifications); review fixes: a generation number per dictation for the end timeout, `askMic` ownership, `DictationHub` built once, a pipe failure as `Error(PIPE)`, the untyped rest cut by key count. Restart-per-segment wasn't built.

## Closure
> **Feature complete:** M4 WP5 Dictation has shipped. Tapping Dictate on the Companion screen focuses Claudesk's Prompt panel and types what you say, segment by segment, while you keep talking; tap again to stop, swipe up to send. Seen in the operator's own test dictation sent from the phone on 2026-12-16; agent-side, `probes/m4wp5/drive-dictation.sh all` checks it on the Pixel in the dry run.
Requester = operator — closure notice for self-record.

## Code-Quality Review — m4-wp5-dictation (2026-12-16, ship b8184de)

### Strengths
- `DictationSession` is pure and well documented: single-thread contract, re-entrant `pump()` (tested with a synchronous sink), the `typing !== text` stale-result guard, and "destroyed once per dictation" pinned by tests.
- Log hygiene holds end to end: counts/states/error names only; a unit test and the device driver both check it.
- Seams respected: `deliverText` → `HidHub.sendTextRun`; key gating enforced on screen and in `CompanionController.blocked`; Send refused while dictating keeps never-auto-send.
- The device driver follows the shell rules (release refused before any adb call, banner-gated touches, no `| grep -q`, clock-marked logs) and is wired into `probes/test-check-probes.sh`.
- `RecognizerErrors` shared with the probe; the WP3 driver's stale Dictate checks removed.

### Issues
**CRITICAL**
- [Dictation.kt:141-144, DictationSession.kt:84-90] An earlier dictation's end-timeout timer (8 s, `main.postDelayed`) is never cancelled and isn't tied to its dictation; `endTimeout()` only checks `phase == Finishing`. A quick second dictation stopped within 8 s of the first stop has its recognizer destroyed before its final segment arrives, silently losing the last words. No test covers back-to-back dictations. Fix: a generation token (or a cancel handle) + a back-to-back test.

**MAJOR**
- (none)

**MINOR**
- [MainActivity.kt:87-88] `onDestroy` nulls `DictationHub.askMic` without an ownership check; a clear-task relaunch can run the new `onCreate` before the old `onDestroy`, so a first Dictate tap shows "Microphone permission needed" instead of the dialog.
- [Dictation.kt:181-211] `DictationHub.controller()` is public and each call builds a session and an uncancelled `HidHub.state` collector; only `CompanionHub`'s `lazy` keeps it single.
- [AndroidRecognizer.kt:58] `ParcelFileDescriptor.createPipe()` can throw `IOException`, uncaught on the main thread; every other failure becomes `RecognizerEvent.Error`.
- [DictationSession.kt:207-218] `rest()`'s comment says keys map one-to-one to characters, but `KeyMapper` types dead-key accents as two keys; the unsent cut can shift for accented words.
- [HidHub.kt:196-202, Dictation.kt:165-167] Two more debug-only public vars in main (`debugDropNextTextRun` + `droppingLink`, `DictationHub.audioOverride`), following the `debugDryRun` pattern; erodes "debug extras in src/debug".
- [HidHub.kt:343-351, HidItem.kt:85-86] `stopTextRun()` / `TextRun.cancel` documented "for Dictation's own use", but WP5 never calls them.

### Refactor (F40, 2026-12-16)
- **CRITICAL — fixed:** `DictationSession.generation` (bumped by `start()`); `endTimeout(generation)` ignores a stale timer; the controller schedules `endTimeout(gen)` with the stopped dictation's generation. New tests: "an earlier dictation's end timeout doesn't end a later one" (session) and "back to back - the first stop's timer, firing during the second stop, loses none of the second's words" (controller).
- **MINOR askMic — fixed:** `MainActivity.onDestroy` clears `DictationHub.askMic` only if it still holds its own `micHook`.
- **MINOR controller() — fixed:** `DictationHub.controller` is `@Synchronized` and refuses a second call (`check(!built)`).
- **MINOR createPipe — fixed:** an `IOException` destroys the recognizer and emits `Error("PIPE")`.
- **MINOR rest() — fixed:** the untyped rest is cut by `keyCount` per character (a two-key accent or a skipped character no longer shifts it); comment corrected; test added.
- **MINOR stopTextRun docs — fixed:** reworded as a reserved API (no caller since WP5).
- **MINOR debug hooks in main — backlogged:** SURFACE-2026-12-16-QUALITY-DEBUG-HOOKS-IN-MAIN (pointer in backlog.md).
- **Driver hardening:** a post-refactor `drive-dictation.sh all` run had 1 failure whose line wasn't kept; its saved logs show every logged step correct, so it was a stdout-only check, most likely the face check landing on the partial's empty moment at a segment commit (inferred, not observed). That check now retries up to 5 dumps. Then: `all` → 0 failures; `dry` → 0 failures; gate OK; 23/23 self-test.

### Assessment
Well built: a pure core cleanly split from the Android adapter, segment chaining/drop/destroy easy to follow and well tested; it mostly adds durable structure (`deliverText`, controller gating, `RecognizerErrors`). One real defect: the uncorrelated end timeout can silently lose a later dictation's last words; needs a generation token and a back-to-back test. The rest is lifecycle hygiene on the process-wide hubs and doc drift.

### If you disagree
Mark a finding `[DISMISSED]` in this section before `feature-finalize` archives the WIP.

## Discoveries
- [SHORTCUT-2026-12-16] P2.2 (verify-self O5) — the Dictate key face clipped its hint under two body lines: tightened the face Column written in P2.2 (title 14 sp, body 13/16 sp with `weight(1f, fill = false)`, hint 11 sp, untyped-words box 36 dp); re-verified by two fresh verify-self subagents with phone screenshots (listening + drop view) and a full `drive-dictation.sh all` run (0 failures).
- [SURFACED-2026-12-16] feature-spec — arch.md exceeds size guard (479 lines), truncated to first 100 (plus the "Milestone 4 design detail" section, read on purpose). Consider summarizing.
