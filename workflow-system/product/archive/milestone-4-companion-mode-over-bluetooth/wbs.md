---
stage: wbs
state: complete
updated: 2026-12-18
---

# WBS — Milestone 4: Companion mode over Bluetooth

**Scope:** Milestone 4 only. Milestones 5–7 are tracked in `roadmap.md` and are decomposed just-in-time when M4 closes.

**Output of the whole milestone:** a **Companion** mode in the app that drives Claudesk through its existing hotkeys over the M2 HID link, with no Claudesk change:
- agent keys 1–9 (⌘⇧1–9);
- Prompt, Send (⌘↵), arrows, Enter, Esc;
- a **Dictate** key: **near-streaming** dictation. Each finished segment is typed into the Prompt panel as the operator speaks, they read it on the Mac and correct it by dictating, and Send stays a separate press (revised 2026-12-16, operator; it replaces the phone draft + Deliver);
- a usage record that says which buttons were used, missed or never touched.

**Exit (roadmap M4):** one real working day (or a conference day) driving Claudesk from the phone, prompts entered by dictation, without a headset or physical keyboard.

**Inputs:** `research.md` (M4, 2026-12-13) and `arch.md` → "Milestone 4 design detail". Backlog SURFACE-2026-12-08-M4-DICTATION-DESIGN-INPUTS (token keys, streaming, fix-up map, never auto-send) is folded into WP2 and WP5 and resolved when WP5 ships.

**Revised 2026-12-16 (operator): dictation is near-streaming.** The operator's 2026-12-15 correction (they fix dictation by speaking while watching the Mac) was first parked in the backlog for WP5's spec; it is now applied here and in arch. WP4 loses its on-screen progress and Stop, and WP5 loses the draft panel, Deliver, Discard and the 60 s Send offer, and shrinks from L to M.

**Revised 2026-12-17 (operator, WP6's first release run): three follow-up WPs before M4 closes.** After the first real use of the release app the operator asked for four changes and chose to build them in M4 ("before M4 closes, replan the wbs"), with WP6 held open so the dogfood day runs on the fixed build:
- Keyboard & mouse mode uses the plain text field, so Gboard's mic (voice typing) and glide work; auto-correct and the missing number row are accepted (WP7; reverses M2 WP2's visible-password choice).
- A **New workspace** key (⌘⇧N) in Companion (WP8). Arrow-key picking in Claudesk's project picker waits for M5, so Claudesk isn't changed for it alone.
- The Dictate key shows listening vs idle by colour; a **swipe up while dictating stops and sends** (tap still stops without sending); dictated text gets **punctuation** (WP9; the swipe reverses WP5's "Send refused while dictating").

**Design priors consulted:**
- `[PRIOR: one-interface-no-app-switching]` agrees with Companion as a mode of the one app (WP3) and Dictate inside it rather than Gboard's voice typing (WP5).
- `[PRIOR: visible-block-over-silent-buffer]` agrees with:
  - every companion key disabled until the link is ready (WP3);
  - other input refused while a text run types (WP4);
  - nothing queued for later.
- `[PRIOR: next-step-under-the-thumb]` agrees with Send as a swipe up on the Dictate key, the thumb's resting place after a dictation (WP3, used by WP5).
- `[PRIOR: confirm-destructive-actions]` doesn't govern Enter or an agent key (undone by the next keystroke), so those get no dialog (over-infer guard). Near-streaming has no draft to discard, so no dialog in WP5 either.
- `[PRIOR: input-device-first]` agrees with near-streaming: the phone shows only controls, the live partial and the recognizer state; the dictated text and Claude Code's output are read on the Mac.
- **Operator time** (memory `operator-time-lead-with-agent-evidence`):
  - The recognizer probe (WP2) uses macOS `say -o` **files** fed to the recognizer, with no sound, no Mac focus and no operator.
  - The one Mac-side probe (WP1) is a single greenlit sitting of about 5 min.
  - Acceptance (WP6) is dogfood feedback plus the passive usage record, as for M2.

**Hygiene (all WPs):**
- **No typed or dictated text in logcat**, only counts and key names (`companion key=agent3`, `text: N keys`).
- **Debug-only hooks go in `src/debug`**, not `src/main` (backlog MINOR from M2 WP2).
- **Any script that types on the Mac** calls `_mac_greenlit` first, before any trap (CLAUDE.md, M2 WP5 rule). It needs `MAC_GREENLIGHT=1` for that run and an operator greenlight with a time estimate.
- New device drivers read mid-run assertions from `adb logcat -d`, not from the streamed file (CLAUDE.md, M3 WP4 rule).
- No real hostnames, device names or account names.

---

### WP1: Probe — Prompt focus and long HID text runs on the Mac ✅ SHIPPED 2026-12-16 (commit aa4b095)
**Type:** probe
**Milestone:** 4
**Dependencies:** none (M2's HID link and the debug app's dry run and clipboard hooks exist)
**Size:** S
**Learning objective:**
1. Which chord sequence leaves the caret in Claudesk's **Prompt editor** from every starting state? A bare ⌘⇧O focuses it only when the panel *becomes* the front one, and an agent key focuses the CC terminal (`research.md` → Claudesk facts).
2. Is a plain Return in the Prompt editor a newline, not Send?
3. Does a long burst (~1,500 characters, ASCII + Option layer) arrive intact at the M2 key timing (press, 12 ms, release, 12 ms), or does it need a pace between keys?

**Timebox:** half a day of agent time, plus **one greenlit Mac sitting of about 5 min** in `../claudesk-scratch` and a scratch TextEdit.
**Success criterion:** `probes.md` §M4 WP1 records:
- the chosen `focusPrompt()` sequence and the starting states it covers (CC terminal focused with Prompt in front; another panel in front; the Prompt editor already focused; a workspace whose only panel is Prompt);
- any state with no working sequence, which Deliver's copy will then name (arch → outcome rule);
- the newline verdict;
- the burst diff (`probes/wp1/diff-corpus.sh`) and the text-run pace constant.

**Tasks:**
- [x] 1.1 A greenlit driver `probes/m4wp1/drive-focus.sh`:
  - It calls `_mac_greenlit` first.
  - For each starting state, it sends the candidate sequence from the debug app (debug extras in `src/debug`: `--es probeChords …`, no taps on Gboard), then types a short marker.
  - Candidates: ⌘⇧O; ⌘⇧D then ⌘⇧O; ⌘⇧T then ⌘⇧O; each also with a `Wait` of 150 ms.
  - It reads back where the marker landed with a silent `screencapture -x` after each state (no focus change), which the agent reads; otherwise the operator says where it landed. If the marker lands in CC's input line, the operator clears it. **Never in a real project's session.**
- [x] 1.2 The newline check: the marker includes a Return; confirm it's a line break in the Prompt editor and that nothing was sent to CC.
- [x] 1.3 The burst: the debug clipboard hook seeds a ~1,500-character corpus (ASCII + Option layer, several lines), sent as one `sendText` into a scratch TextEdit file, then diffed. If it isn't intact, retry with a 10–20 ms pace and record the smallest clean value.
- [x] 1.4 Record in `probes.md` §M4 WP1. The arch's `focusPrompt()` row and the text-run pace get their values at WP3 and WP4 build time.

**WP1 → WP2 rationale:** both are probes and they run in parallel. WP1 is listed first because its answer changes the delivery design (a sequence, or copy that names the assumption) and because it needs a greenlight that should be asked for early. WP2 needs no operator.

**Outcome (2026-12-16, `probes.md` §M4 WP1):** `focusPrompt()` = a **bare ⌘⇧O**, on Claudesk ≥ v0.11.3 (fixed at the operator's request during WP1; local and remote checked). Return in the Prompt editor is a newline. The text-run pace is **0 ms** (1,749 keys intact at M2's timing). Dictation's delivery shape (phone draft + Deliver vs streaming finished segments into the Prompt box) is reopened for WP5's spec: backlog SURFACE-2026-12-15-M4-DICTATION-STREAM-TO-PROMPT.

### WP2: Probe — the Pixel's recognizer for long dictation ✅ SHIPPED 2026-12-13 (commit c0b18af)
**Type:** probe
**Milestone:** 4
**Dependencies:** none (parallel with WP1)
**Size:** M
**Learning objective:**
- On the Pixel's **on-device** recognizer and on the **default** one, does `EXTRA_SEGMENTED_SESSION` hold one session across pauses?
- How often do `EXTRA_PARTIAL_RESULTS` arrive?
- Do `EXTRA_BIASING_STRINGS` fix the product terms?
- Does `EXTRA_AUDIO_SOURCE` accept a file? If it does, debug builds can test dictation silently.
- How do the two recognizers compare on the WP4 prompt set, online and in airplane mode?

**Timebox:** one day.
**Success criterion:** `probes.md` §M4 WP2 records:
- per recognizer: segmented (yes/no), partial rate, biasing effect, file input (yes/no), and WER on the TTS prompt set, online and offline;
- the choice for WP5: which recognizer is primary, and segmented session or restart-per-segment;
- the starting `VocabularyFixups` list (the product terms the recognizers still get wrong).

The WER here is **relative** (a TTS voice, not the operator's); the operator's real accuracy comes from dogfooding.

**Tasks:**
- [x] 2.1 Audio set, made silently: `say -o` renders each line of `probes/wp4/assets/dictation-prompts.txt` to a file (no sound played, no Mac focus), converted to 16 kHz mono WAV (`afconvert`). Add natural pauses between sentences (`[[slnc 1200]]`) so segmentation is tested. Generated audio stays gitignored, and the generator script is committed.
- [x] 2.2 A debug-only speech probe in `src/debug` (`--ez speechProbe true --es audio <file> --es recognizer ondevice|default --ez segmented true|false --ez biasing true|false`):
  - It logs `PROBE` lines: support check, segments, partial count, final text.
  - It creates the recognizer once per run and destroys it on every exit (the WP4b MINOR: the old probe destroyed it on its first callback).
  - It accepts the first `ok` from `checkRecognitionSupport`.
  - Results come off the phone with `adb logcat -d`. Probe output may contain the TTS prompt text, which is ours, not the operator's.
- [x] 2.3 Run the matrix: recognizer × segmented × biasing, online and in airplane mode (switched by the agent and restored). Score it with `probes/wp4/score-dictation.sh`.
  - **If `EXTRA_AUDIO_SOURCE` is refused** by a recognizer, ask the operator for an OK to play the files aloud with `say` near the phone (sound only, no focus), or fall back to measuring that recognizer in WP5's verify-human.
- [x] 2.4 Record in `probes.md` §M4 WP2: the choices, the fixups list, and whether `dictationAudio` can be WP5's silent verify-self path.

**WP2 → WP3 rationale:** WP3 doesn't depend on WP2. It's listed after the probes so both probes start first, then WP3 can run alongside them. WP2 gates only WP5.

**As shipped:** the on-device recognizer is primary (1.8 % vs 6.4 % WER on TTS; Reed 7.4 % vs 17.5 %). Capture is our own `AudioRecord` piped in as `EXTRA_AUDIO_SOURCE` in an audio-ended segmented session. Biasing is off, and the fixups list is in `probes.md` §M4 WP2. Re-scoped: offline was measured as on-device + `preferOffline`, not airplane mode on the operator's main phone (operator accepted). Restart and silence-ended modes can't be measured with file audio. The silent `dictationAudio` path works for WP5's verify-self. The driver was hardened after a Play Protect dialog blocked `adb install` (the operator turned *Verify apps over USB* off until the final milestone).


### WP3: Companion mode — keys and `HidClaudeskActions` ✅ SHIPPED 2026-12-16 (commit 6e88ee2)
**Description:** the control surface with no dictation yet:
- `Mode.Companion` with a remembered last mode (`CompanionSettings.lastMode`, giving `Mode.fromName` its production caller);
- the 3×3 agent-key grid, the nav cluster (arrows with repeat, Enter, Esc), and the Prompt / Send row (Dictate a disabled placeholder until WP5);
- `HidClaudeskActions` with WP1's `focusPrompt()`;
- link-ready gating, haptics, and the usage record (counts, `companion key=<name>` log lines, Usage view with Copy).

**Milestone:** 4
**Dependencies:** WP1 for `focusPrompt()` only (built last in this WP; everything else can start at once).
**Size:** M
**Tasks:**
- [x] 3.1 The layout: decide the arrangement of the grid, nav cluster and Prompt row with the operator. If the options are spatial, use `/util-option-mockup` at feature-spec (a decision tool, not a WP). Then `Mode.Companion`, the mode memory and the frame. `check-ui-safe-area.sh` passes for Companion.
- [x] 3.2 `ClaudeskActions` (the M2 seam) + `HidClaudeskActions`: pure key sequences, unit-tested (⌘⇧1–9, ⌘↵, arrows, Enter, Esc, `focusPrompt()`). Companion UI calls only `ClaudeskActions`.
- [x] 3.3 Gating and feedback:
  - keys disabled until ready and refused while a secret runs (and, after WP4, while a text run types);
  - `LocalHapticFeedback` (`VirtualKey` / `Reject`);
  - arrows repeat via `KeyRepeat.during`, cancelled in a `finally`;
  - the merged-manifest guard shows no `VIBRATE`.
- [x] 3.4 The usage record: per-key counts in DataStore, `companion key=<name>` log lines, and a Usage view with Copy. Unit-tested counting.
- [x] 3.5 Device checks:
  - `probes/m4wp3/drive-companion.sh dry` (banner-gated `dry_tap`): every key's dry-run summary, the disabled state with the link down, the counts;
  - safe-area check;
  - **verify-human** in `../claudesk-scratch`: agent keys promote the right tiles, and the nav keys answer an `AskUserQuestion` right after an agent key.

**WP3 → WP4 rationale:** WP4 changes the HID layer under a surface that already exists, so its refusal and progress UI has a screen to show on. WP4 is independent of WP3's UI and can run in parallel if convenient.

### WP4: `HidItem.TextRun` — a run of text as one stoppable item ✅ SHIPPED 2026-12-16 (commit 5c95c23; review fixes c280bba)
**Description:** generalize `SecretRun`'s loop into `KeyRun` and add `HidItem.TextRun`, the unit WP5 types each dictated segment with:
- one queue item, paced by WP1's constant;
- progress on a `StateFlow`, a cancel flag checked between keys (`stopTextRun()`, for WP5's own use), and a stop at the first failed `sendReport`;
- finishes exactly once (`Typed` / `Stopped(n)` / `Dropped(n)` / `Refused` / `NotRunning`); one run at a time;
- other input refused while it types ("Typing the prompt — nothing else sent");
- counts-only logs, and a dry run that walks the keys at real timing and logs `text: N keys`.

**No progress line and no Stop on screen** (operator, 2026-12-16: near-streaming, so the text is read on the Mac and Dictate is the one control). A run that ends short leaves a strip notice ("Link dropped after N of M keys — the rest wasn't sent"). Untypable characters are found before the run and reported (the `TypeResult` rule).
**Milestone:** 4
**Dependencies:** WP1 (the pace constant). The secret path must behave exactly as before.
**Size:** S
**Tasks:**
- [x] 4.1 `KeyRun` (shared loop) + `HidItem.TextRun`, with `HidItem.Secret` moved onto it. M3's `SecretRun` tests stay green unchanged, and new tests cover progress, cancel, drop, refusal, finish-once and the redacted `toString`.
- [x] 4.2 `HidHub`: `sendTextRun(text, onResult)`, `stopTextRun()`, the generalized refusal, and the run-end notices. The secret's safety deadline is unchanged; a text run gets its own (size × pace + grace).
- [x] 4.3 Device check (dry run): a debug extra seeds a text run; another key tapped mid-run is refused; the run ends `HID dry-run: text: typed N/N`; no log line spells the text. A greenlit real run is optional, and it rides with WP5's verify-human.

**Outcome (2026-12-16):** `KeyRun` is the shared loop (`SecretRun` on it, M3's tests unchanged); `HidHub.sendTextRun(text, onResult)` types one `TextRun` at 0 ms, refuses other input ("Typing the prompt — nothing else sent"), and leaves `Stopped/Link dropped after N of M keys — the rest wasn't sent` when it ends short (kept in the Off state, cleared by the next input); `stopTextRun()` is Dictation's cancel; no progress or Stop UI (near-streaming). Debug: `--ei textRunDemo N` (dry run only); a dry-run run walks the keys at real timing and `deliver` never queues during a dry run. Device check: `probes/m4wp4/drive-textrun.sh dry` (7 checks, ~45 s).

**WP4 → WP5 rationale:** each dictated segment is one `TextRun`, typed while the operator keeps talking, so the run (with its refusal and drop handling) must exist first. WP2's choices decide the recognizer half.

### WP5: Dictation — near-streaming into the Prompt panel ✅ SHIPPED 2026-12-16 (commit b8184de; review fixes a2357a4)
**Description:** everything in arch → "Dictation":
- `DictationSession` (pure) over `RecognizerPort`, and `AndroidRecognizer` (WP2's recognizer and capture strategy, sparse partials, destroy on every exit);
- `VocabularyFixups` (WP2's list), applied to each segment before it is typed;
- delivery segment by segment: Dictate focuses the Prompt editor once (⌘⇧O); each committed segment becomes one `TextRun` at the caret, joined with a space; segments that arrive while one types wait on the phone, in order; the final segment types after the stop tap;
- the phone view: listening state, the live partial, the count of segments waiting, the recognizer's name and its errors by name; nothing editable, no draft panel;
- Send: a swipe up on Dictate (WP3) or the Send key, never automatic;
- a link drop mid-dictation: the strip names it, listening stops, nothing is queued for later (the spec settles whether the unsent words are shown or retried);
- the mic only while Companion mode is in front;
- `RECORD_AUDIO` asked at the first Dictate tap.

**Milestone:** 4
**Dependencies:** WP2, WP3, WP4
**Size:** M (the feature plan splits it into phases: engine, then streaming delivery + the phone view)
**Tasks:**
- [x] 5.1 Engine: `DictationSession`, `RecognizerPort`, `AndroidRecognizer`, `VocabularyFixups`. Unit tests over fake events: segments, partials, restart loop, errors, stop while listening, fixups, segments in order behind a typing run, the final segment after stop, spacing, a drop drops the pending ones.
- [x] 5.2 Streaming delivery and the phone view: focus once, one `TextRun` per segment chained from the previous result, untypable characters named on the strip, the listening/partial/pending view, the mic tied to the mode's lifecycle. `check-ui-safe-area.sh` passes while dictating.
- [x] 5.3 Device checks:
  - **verify-self:** silent dictation through the debug `dictationAudio` extra (WP2 showed file input works): one `HID dry-run: text: N keys` per segment, in order, fixups applied, the partial on the phone, nothing sent after the stop's final segment; `probes/m4wp5/drive-dictation.sh`.
  - **verify-human** in `../claudesk-scratch`: dictate a long prompt and watch it arrive segment by segment, correct a misrecognition by dictating the fix, stop, swipe up to send; judge the latency and the haptics.
- [x] 5.4 Resolve backlog SURFACE-2026-12-08-M4-DICTATION-DESIGN-INPUTS: its seven inputs are built or overridden with reasons (the "offline: unavailable" wording → which recognizer + named errors; the editable draft → near-streaming; arch disclosure).

**Outcome (2026-12-16):** dictation streams into the Prompt panel as designed (operator's real run, verify-human "all good"). The spec settled arch's two open questions: after a link drop the untyped words are **shown** on the Dictate key ("Not typed — say it again:"), never retried; and the focus-moving keys (agents, ⌘Tab, ⌘Space, ⌃↑, Esc) are **disabled** while dictating, so no segment re-focuses. Send is refused while dictating. Restart-per-segment wasn't built (the segmented session works), so 5.1's "restart loop" test was dropped. The view is the Dictate key's face. Debug `--es dictationAudio`, `--ez dictationDropNext`; driver `probes/m4wp5/drive-dictation.sh dry|drop|left|all` (28 checks, ~3 min). Review: 1 CRITICAL (a stale end timeout could cut a later dictation short) fixed with a per-dictation generation; 1 MINOR backlogged.

**WP5 → WP6 rationale:** acceptance needs the whole surface in a release build and a real day of use. Everything before it is checked on the phone or in the scratch workspace.

### WP6: Acceptance — a working day from the phone (release build) ✅ CLOSED 2026-12-18 — go, provisional (commit 0570e98)
**Description:** the M4 exit criterion in normal use: the release build on the phone, then one real working (or conference) day driving Claudesk with prompts by dictation, no headset or physical keyboard. Like M2, the verdict comes from **dogfood feedback** plus passive evidence (the usage record and logs), not a scheduled session.
**Milestone:** 4
**Dependencies:** WP5; since 2026-12-17 also WP7, WP8, WP9 (held open by the operator; the first release run on 2026-12-17 produced their findings)
**Size:** S
**Progress (2026-12-17):** the release build of a2357a4 is installed and live, `probes.md` §M4 acceptance has the day's instructions, and the M5 and dogfood-day backlog items are seeded (WIP `m4-wp6-acceptance.md`). After WP7–WP9 ship, 6.1 is re-run on the new release build before the day. **2026-12-18:** after WP7–WP9 shipped, 6.1 was re-run: the release build of 7341f63 installed in place (ready in 1070 ms), and the capture restarted (`run-2026-12-18`).
**Tasks:**
- [x] 6.1 Release build: `check-release-signing.sh`, the merged-manifest guard (still the M2–M4 allow-list, no `INTERNET`), install over adb. The release app keeps the bonded Mac and the stored password (same key, so no uninstall).
- [x] 6.2 Tell the operator what to do and what to report: use it for a day; afterwards, Copy the Usage view (or let the agent read the `companion key=` counts) and say what was missed or awkward.
- [x] 6.3 Record in `probes.md` §M4 acceptance:
  - the day (yes/no, with any moments a keyboard or headset was needed);
  - the usage counts: used, never touched;
  - the missed list;
  - dictation notes (recognizer, notable mishearings for the fixups list);
  - the verdict: go, or go provisional with a backlog item if the day hasn't happened by close.
- [x] 6.4 The button-set findings feed M5's planning: which keys earn a place, which candidates (Stage ⇧⌘↵, New workspace ⌘⇧N, hold-to-talk, an Approve key) were missed. Record them as a backlog item targeting M5's WBS.

**Outcome (2026-12-18): M4: go, provisional.** The operator closed WP6 before the dogfood day ("just do it then"), as M2 and M3 did.
- **Built and installed:** every M4 deliverable is built, verified on the phone and installed in the release app (7341f63).
- **Real use so far:** the 2026-12-17 first release run (its feedback became WP7–WP9) and the WP9 sitting.
- **Carried:** the day (6.2–6.3's report, usage and missed list) is carried by backlog SURFACE-2026-12-17-M4-DOGFOOD-DAY-VERDICT. The Usage Copy is cumulative since 2026-12-17, so read the day as a difference.
- **For M5:** the button-set input is SURFACE-2026-12-17-M5-BUTTON-SET-FINDINGS (6.4).

---

### WP7: Keyboard & mouse — the plain text field (Gboard's mic) ✅ SHIPPED 2026-12-17 (commit 247b806)
**Description:** the "Type here" surface drops `TYPE_TEXT_VARIATION_VISIBLE_PASSWORD`, so Gboard shows its mic (voice typing) and glide typing. Operator, 2026-12-17: "since now we have the unlock feature … I prefer the other mode … because [it] offers the dictation feature". Accepted costs (M2 WP2 config B): Gboard auto-corrects (it sends `deleteSurroundingText` + `commitCorrection` + `commitText`, which the bridge already turns into Backspaces + text), the number row goes, and long-press `e` gives a digit.
**Milestone:** 4
**Dependencies:** none
**Size:** S
**Tasks:**
- [x] 7.1 `EditorFlags.INPUT_TYPE` = `TYPE_CLASS_TEXT | TYPE_TEXT_FLAG_NO_SUGGESTIONS` (no visible-password); update the flags' unit test. **Found at build (2026-12-17):** Gboard's mic also needs `IME_FLAG_NO_PERSONALIZED_LEARNING` dropped (incognito), so `IME_OPTIONS` = `0x10000001` (operator: "drop it, get the mic"; `probes.md` §M4 WP7).
- [x] 7.2 Check the bridge against the new call shapes: `ImeTranslator` handles `commitCorrection` (ignored; the following `commitText` carries the text), `finishComposingText` with nothing composing, glide's leading-space `commitText`, and voice typing's `setComposingText` → `commitText` (only committed text is sent). Unit tests for each.
- [x] 7.3 Device check in the dry run with `probes/m2wp2`-style Gboard taps (debug app, banner-gated): the `session start` line shows the new flags; typed letters and a typo + space produce the expected HID summary. Voice typing itself needs the operator's voice (verify-human).

### WP8: Companion — a New workspace key (⌘⇧N) ✅ SHIPPED 2026-12-17 (commit a77d984)
**Description:** a key that opens Claudesk's project picker for a new workspace (⌘⇧N, verified in `../claudesk` `newWorkspaceChord.ts`; gated there on an open workspace). It counts in the usage record. Choosing the project still happens on the Mac; arrow-key picking in the picker is an M5 request to Claudesk (backlog SURFACE-2026-12-17-M5-BUTTON-SET-FINDINGS).
**Milestone:** 4
**Dependencies:** none
**Size:** S
**Tasks:**
- [x] 8.1 `ClaudeskActions.newWorkspace()` = ⌘⇧N in `HidClaudeskActions` (unit-tested sequence); a `CompanionKey` with its usage name; a focus-moving key, so disabled while dictating.
- [x] 8.2 Placement with the function keys (prior `group-keys-by-effect`); `drive-companion.sh` and the safe-area guard updated.

### WP9: Dictate — state colour, swipe up stops and sends, punctuation ✅ SHIPPED 2026-12-18 (commit e90dd63)
**Description:** three changes to the Dictate key from the first release run (operator, 2026-12-17):
- **Colour:** listening vs idle is clear at a glance ("currently it's not as easy to tell").
- **Swipe up while dictating = stop, then send:** listening stops, the last words still type, and ⌘↵ (+ ⌘⇧K, as today) goes out only after every segment has typed in full. A link drop or an untyped rest cancels the send. A tap still stops without sending ("in case I'm just in the middle and going somewhere"). It's still never automatic: the swipe is the deliberate Send gesture (prior `next-step-under-the-thumb`). This reverses WP5's "Send refused while dictating".
- **Punctuation:** periods and commas in dictated text. First a silent probe on WP2's `say -o` files of the on-device recognizer's `EXTRA_ENABLE_FORMATTING` (API 33+); if it isn't honoured, spoken "period" / "comma" as `VocabularyFixups` entries, with the operator's OK.
**Milestone:** 4
**Dependencies:** none (after WP8, since both touch the Companion keys)
**Size:** M
**Tasks:**
- [x] 9.1 Punctuation probe (silent, `probes/m4wp2`-style): formatting on/off × the WP2 files; result in `probes.md`; then apply the winner in `AndroidRecognizer` / `VocabularyFixups`, with segment joining that keeps the spacing right around punctuation.
- [x] 9.2 Swipe up while dictating: `DictationController` stop-then-send (send after the last `TextRun` succeeds; cancelled on a drop or an untyped rest); unit tests; `drive-dictation.sh` covers it in the dry run.
- [x] 9.3 The key's colour by state (idle / listening / typing); a screenshot checked; the safe-area guard.

**Outcome (2026-12-18):** shipped as planned in three phases. The operator approved it at one sitting: the swipe "works as meant", and the punctuation is "good enough, keep it".
- **Swipe while dictating:** stops listening and arms one send. It runs only at a clean end: the recognizer finished, every segment typed in full and none waits. A drop, a recognizer error, the 8 s end timeout, a tap or leaving Companion mode each cancel it (operator-confirmed). Usage counts `dictateSend` for the swipe, and its ⌘↵ counts as `send`.
- **Colour by state:** idle grey outline, listening blue, the last words typing amber, a send waiting green. **Red is for errors only** (operator, after a first palette with red for listening): untyped words get a red edge and title.
- **Punctuation:** from the on-device recognizer's own `EXTRA_ENABLE_FORMATTING` (`probes.md` §M4 WP9: periods 34/43, commas 26/58, same WER and latency). Spoken "comma"/"period" aren't converted, so there are no fixups. A segment always ends with a mark (accepted quirk).
- **Also paid:** WP8's three MINORs and the tile-corner nit.
- **Review:** 0 CRITICAL, 0 MAJOR, 9 MINOR (6 backlogged, 3 doc drifts fixed at finalize).
- **New debug and probe tooling:** `--ei dryRunTextScale N`; drivers `drive-dictation.sh stopsend|dropsend|tapcancel` with tone checks; `run-probe.sh FORMATTING=`; `score-punct.py`.

---

## Dependency map

```
WP1 (probe: focus + burst, one greenlit Mac sitting) ──┬──→ WP3 (Companion keys; focusPrompt last) ──┐
                                                        └──→ WP4 (TextRun, pace constant) ───────────┤
WP2 (probe: Pixel recognizer, silent TTS files) ───────────────────────────────────────────────────┴→ WP5 (Dictation) → WP6 (acceptance, dogfood day)
```

- **Since 2026-12-17:** WP7, WP8 and WP9 come before WP6's day; WP6 re-runs 6.1 on their release build. Order: WP7 → WP8 → WP9 → WP6 (WP7 is independent; WP8 before WP9 because both touch the Companion keys). WP7–WP9 shipped 2026-12-17/18; WP6 (re-run 6.1 on the new release build, then the day) is next.
- **Critical path:** WP2 → WP5 → WP6. WP2 is the longest probe, and WP5 is the largest build.
- **Parallel:** WP1 and WP2 start together. WP3 starts at once (only its `focusPrompt()` waits on WP1). WP4 starts once WP1 sets the pace.
- **Operator touch points:**
  - a greenlight for WP1's Mac sitting (~5 min);
  - WP3.1's layout choice;
  - WP3's short scratch check;
  - WP5's dictation check in the scratch workspace;
  - WP6's working day (dogfood) and feedback.
  - Optionally, an OK for `say` aloud if file input fails in WP2.
- **Nothing in M4 goes to Claudesk**, with one exception: the Prompt-focus fix, which the operator asked for during WP1 (2026-12-15). Claudesk shipped it in v0.11.3. The rest waits for M5's `feature-request` (arch → Forward compatibility).
