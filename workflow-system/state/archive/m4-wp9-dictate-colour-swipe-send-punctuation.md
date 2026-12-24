---
drive_mode: autopilot
---

# Feature: M4 WP9 — Dictate: state colour, swipe up stops and sends, punctuation

**Workflow:** feature
**State:** finalize (complete)
**Completed:** 2026-12-18
**Created:** 2026-12-17

## Problem Statement
The first release run (operator, 2026-12-17) found three gaps in the Dictate key:
- **State isn't readable at a glance.** Listening and idle look alike: "currently it's not as easy to tell".
- **Sending after a dictation takes two moves.** You tap to stop, wait for the last words, then swipe. WP5 refused the swipe while dictating.
- **Dictated text has no periods or commas.** The on-device recognizer, as configured in WP5, returns unpunctuated text. WP2's transcripts show capitals at segment starts but no punctuation.

WBS WP9 asks for three changes:
- the key's colour by state;
- **a swipe up while dictating = stop, then send** once every segment has typed in full; a link drop or an untyped rest cancels the send, and a tap still only stops;
- punctuation, decided by a silent probe of `EXTRA_ENABLE_FORMATTING` on WP2's `say -o` files, with spoken "period"/"comma" fixups as the fallback (the operator's OK needed for the fallback).

Never an automatic Send: the swipe is the deliberate Send gesture (prior `next-step-under-the-thumb`). This reverses WP5's "Send refused while dictating", so arch → Dictation and CLAUDE.md's WP5 line change with it (memory `propagate-design-corrections-immediately`). WP9 also clears WP8's three MINOR review findings on the way, since it touches the same Companion key code.

Problem statement unchanged (F12 from P2.verify-human.1, 2026-12-18): the state must still read at a glance. The operator added a palette rule: **red only for errors**; listening, the dominant state, is **blue**; the other states are adjusted around it.

**Third-party check:** no third-party service. The platform `SpeechRecognizer` was probed in WP2 (complete). Phase 3 re-probes one extra (`EXTRA_ENABLE_FORMATTING`) before using it.

**Plan decisions (no spec; WBS WP9 is the spec). Each one is raised again as an Alignment question where it first shows:**
- **D1. A swipe while dictation is active arms "send when done"**, whether listening or already stopped with segments still typing. While listening, the swipe also stops. It is the same gesture in both cases; while idle, it sends at once as today.
- **D2. The armed send fires only on a clean end:**
  - the recognizer's `End` arrived;
  - every segment typed `Typed`;
  - nothing is waiting.
  It is cancelled, and named on the key, by any of these:
  - a link drop or a short run (an untyped rest);
  - a recognizer error;
  - the 8 s end timeout. The recognizer never finished, so the last words may be missing; sending a truncated prompt into a yolo session is the expensive case.
- **D3. A tap while the send is armed cancels the send.** Typing continues and nothing is sent. This keeps "a tap never sends". Today a tap while typing is refused.
- **D4. Leaving Companion mode (or the app) while a send is armed cancels the send.** The segments still finish typing, as in WP5. Nothing sends while the operator isn't looking at the phone's mode.
- **D5. Usage and logs:**
  - the gesture logs and counts `companion key=dictateSend`;
  - the ⌘↵ it later sends logs `dictation: send` and counts `send`, as the idle swipe does;
  - a cancelled send logs `dictation: send cancelled reason=<drop|error|timeout|tap|left>`.
  No text in any of them (M4 rule).
- **D6. Colour states:** idle, listening, finishing/typing, send armed, and not typed/error. Each state has its own fill and edge, and a matching accessibility `stateDescription` ("idle", "listening", "typing", "sending after the last words", "not typed"), so device checks read the state from a uiautomator dump as well as from pixels. Dark only.

## Work Tree

- [x] Phase 1: Swipe up while dictating stops, then sends
  **Observable outcomes:**
  - CLI: `./scripts/verify-auto.sh` exits 0. New unit tests cover:
    - the swipe while listening → stop, then exactly one `sendPrompt` + `showDocs` after the last segment's `Typed`;
    - the swipe while typing after a tap stop → the same;
    - no send on a drop mid-segment, on a waiting segment dropped, on a recognizer error, on the end timeout (generation-safe), on a tap while armed, or on leave while armed;
    - the idle swipe unchanged (sends at once);
    - `notePromptSent` after the armed send;
    - usage: `dictateSend` counted on the gesture, `send` counted only when ⌘↵ went out.
  - CLI (phone, debug dry run, nothing reaches the Mac): `probes/m4wp5/drive-dictation.sh dry com.claudesk.companion.debug <out>` still passes. Its old "swipe while listening is refused" check is gone, and a new **`stopsend`** mode carries the stop-send check (build, 2026-12-17: a separate mode, so `dry` keeps covering the tap-stop path). `dry_drag` 150 dp up on Dictate mid-audio, then from `adb logcat -d`, in order:
    1. `dictation: send armed` and `dictation: stop reason=send`, then `companion key=dictateSend` in the same millisecond (the controller records a press after its call returns; wording fixed at verify-self, which saw this order);
    2. (merged into 1);
    3. one or more `HID dry-run: text: N keys`;
    4. `dictation: idle`;
    5. exactly one `chord ⌘↵`, then one `chord ⌘⇧K`, both after the last text run's summary;
    6. no text run after the ⌘↵.
  - CLI (phone, debug dry run): a new `drive-dictation.sh dropsend` mode. `--ez dictationDropNext true` with text runs at 20× (`--ei dryRunTextScale 20`, a new debug extra), then a swipe right after listening starts, so it lands while the first segment's run types: `dictation: send cancelled reason=drop`, **no** `chord ⌘↵` within 10 s of idle, and the key reads "Not typed — say it again:".
  - CLI (phone, debug dry run): a new `drive-dictation.sh tapcancel` mode, with text runs at 6× so the armed window (~2.5 s at real timing) outlasts `dry_tap`'s ~3 s of dumps. Swipe mid-audio, then tap Dictate while "sending after the last words" shows: `dictation: send cancelled reason=tap`, the remaining segments still type, and no `chord ⌘↵`.
  - CLI: `bash probes/m4wp5/test-drive-dictation.sh` and `bash probes/test-check-probes.sh` pass.
  **Alignment questions:**
  - D1 in action, in `../claudesk-scratch` (operator's own dictation on the Mac): dictate a sentence and swipe up mid-speech. Did the last words land and then the prompt send, in one move? Still what you want?
  - (decision) D3: a tap while "sending after the last words" shows cancels the send. Is that right, or should the tap be ignored?
  - (decision) D2: the send is cancelled when the recognizer times out after the stop (8 s), even though the segments already received have typed. Cancel, or send what typed?
  - (decision) D4: leaving Companion mode while a send is armed cancels it. Agreed?
  - [x] P1.1 `DictationSession`/`DictationController`: an armed send (D1–D4) with one completion point.
    - Send only after `End` + last `Typed` + nothing waiting.
    - Cancel on drop, error, timeout, tap or leave, each logged with its reason.
    - `DictationView` gains `sendArmed` and a `sendCancelled` reason, shown until the next start.
    - The controller sends through `ClaudeskActions.sendPrompt()` then `showDocs()`, and calls `notePromptSent()`.
    <!-- status: done -->
  - [x] P1.2 `CompanionController.swipeSend()`:
    - while active → `dictation.stopAndSend()` (logged/counted `dictateSend`; `Refused` only when nothing could arm, e.g. already dropped);
    - idle → unchanged;
    - the armed send's ⌘↵ counts `send` (D5);
    - the accessibility custom action "Send ⌘↵" follows the same path.
    <!-- status: done -->
  - [x] P1.3 `DictateSendKey`:
    - the swipe fills and arms while dictating too (the `active` gate goes);
    - the haptic is Confirm on arming, Reject on refusal;
    - `dictateFace`: armed → "Sending after the last words…" / "tap: don't send"; cancelled → its reason in the detail line, until the next tap;
    - the idle hint stays "tap: dictate · swipe up: send ⌘↵", and the listening hint becomes "tap: stop · swipe up: stop + send";
    - `DictateFaceTest` updated.
    <!-- status: done -->
  - [x] P1.4 Unit tests (`DictationSessionTest`, `DictationControllerTest`, `CompanionControllerTest`, `DictateFaceTest`) for every case in the first outcome.
    <!-- status: done -->
  - [x] P1.5 `probes/m4wp5/drive-dictation.sh`: the swipe check becomes stop-send; add the `dropsend` and `tapcancel` modes (also in `all`); update `logcheck.py`, the self-test and the header.
    <!-- status: done -->
  - [x] P1.6 WP8 MINORs in the touched code:
    - an explicit `workspace` constructor field on `CompanionKey` (SURFACE-2026-12-17-QUALITY-WORKSPACE-BY-ORDINAL);
    - `UsageNames.top()` = `SHORTCUTS + TILES` (SURFACE-2026-12-17-QUALITY-USAGE-TOP-RESTATES-TILES);
    - existing tests pin both.
    <!-- status: done -->
  - [x] verify-auto  <!-- status: done 2026-12-17 -->
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0 ("verify-auto: OK"; ktlint, lint 0 errors / 0 warnings, 813 unit tests / 0 failures, merged-manifest permission guard OK, input-safety pins: 10 scripts OK). First run exit 1: one test name over ktlint's 140-character limit (`UsageCountsTest.kt:27`), shortened and re-run (F9 → build → F8, same session).
    — evidence: `bash probes/m4wp5/test-drive-dictation.sh` → exit 0 ("35 passed, 0 failed", including 12 new `logcheck.py --send/--cancelled` cases).
    — evidence: `bash probes/test-check-probes.sh` → exit 0 ("84 passed, 0 failed").
  - [x] verify-self  <!-- status: done 2026-12-17 (subagent run; 0 BLOCKING, 1 COSMETIC) -->
    - [x] unit-test outcome — evidence: verify-auto (813/0); on the phone the Usage sheet shows `dictateSend 6` and `send 20` as separate rows (`…/scratchpad/vs1/dc/usage-after.txt`).
    - [x] dry + stopsend — evidence: `drive-dictation.sh all` → dry 13/13 ok (listening hint "tap: stop · swipe up: stop + send", safe area OK while listening); stopsend 4/4 ok: "Sending after the last words…" shown, last segment typed 95/95, `dictation: idle` → `dictation: send` → exactly two single-chord items → `companion key=send`, nothing after. Swipe → send 2.9 s.  <!-- status: FAILED-cosmetic: the outcome listed `companion key=dictateSend` before `dictation: stop`; it is logged after it in the same ms (press recorded after the call returns). Behaviour correct; outcome wording fixed. -->
    - [x] dropsend — evidence: `dropsend` 3/3 ok: run dropped 61/122 → `dictation: send cancelled reason=drop` → idle; logcheck `--cancelled drop` held (no chord after ⌘⇧O within 10 s); face "Not typed — say it again:".
    - [x] tapcancel — evidence: `tapcancel` 3/3 ok: tap while "Sending after the last words…" → `send cancelled reason=tap`; segments 3–4 still typed in full (142/142, 95/95); no chord; idle face "Not sent · tap: dictate".
    - [x] self-tests — evidence: 35/0 and 84/0 (verify-auto).
    - [x] Usage rows — evidence: `drive-companion.sh usage` → exit 0, "Usage sheet: 34 rows", Copy logged lines=34.
    - [x] extra: `left` 3/3 ok (run alone); `drop` 10/10 on a re-run. Inside `all`, `drop` aborted before its first tap (exit 3, "isn't showing its dry-run banner … nothing was sent"), although the dump saved just after showed the banner: the known blank-dump flake (memory `uiautomator-blank-dumps-and-clipping`). Idle safe area: `check-ui-safe-area.sh … "Dictate"` → OK (65 nodes).
    - [x] align: D1 (swipe = stop + send) — evidence: `…/scratchpad/vs1/dd/stopsend.log` (swipe 20:13:04.859 → send 20:13:07.746), idle screenshot `…/scratchpad/vs1/idle.png`. Mac side is the operator's.
    - [x] align: D3 (tap cancels an armed send) — evidence: `…/scratchpad/vs1/dd/tapcancel.log`, idle face "Not sent · tap: dictate".
    - [x] align: D2 (timeout cancels) — evidence: unit tests only (no driver triggers the 8 s end timeout); nearest device path: dropsend's cancel.
    - [x] align: D4 (leaving cancels) — evidence: unit tests; device `left` covers leaving while listening, not while armed.
  - [x] verify-human  <!-- status: done 2026-12-17 (operator answered the decisions; the Mac check carried to P3.verify-human by the operator's choice) -->
    - [x] P1.verify-human.1: D1 in action on the Mac — **carried to P3.verify-human.1** (operator, 2026-12-17: "At the WP9 sitting")
    - [x] P1.verify-human.2: (decision) D3 — operator: **a tap cancels the armed send** (as built)
    - [x] P1.verify-human.3: (decision) D2 — operator: **the 8 s timeout cancels the send** (as built)
    - [x] P1.verify-human.4: (decision) D4 — operator: **leaving Companion mode cancels an armed send** (as built)
  - [x] verify-codify  <!-- status: done 2026-12-17 -->
    Test scope: full — suite not long (runtimes.md `./scripts/verify-auto.sh` Last: 53s)
    — evidence: `CompanionDictationFlowTest` gained two consuming-surface tests (`CompanionController.swipeSend` → real `DictationController`/`DictationSession`/`HidClaudeskActions`): the end timeout cancels the send (operator D2) and a recognizer error cancels it; drop, tap (D3) and leave (D4) were already pinned there in build. `zsh -lc './scripts/verify-auto.sh'` → exit 0, 815 tests / 0 failures (first run: one test name over ktlint's 140-character limit, shortened).

- [x] Phase 2: The Dictate key's colour by state
  **Relevance check (before Phase 2):**
  - Requester still needs this: yes — the operator asked for it in the first release run (WBS WP9)
  - Requirements unchanged: yes — Phase 1's decisions (all as built) add only the armed state, which the plan already lists
  - Solution still feasible: yes
  - No superior alternative discovered: yes
  **Verdict:** proceed
  **Observable outcomes:**
  - CLI: `./scripts/verify-auto.sh` exits 0. A pure `DictateTone` (idle / listening / typing / sendArmed / notTyped) comes from `DictationView` in `dictateFace`, and its unit tests cover each state and the precedence: armed beats typing, and not typed beats idle.
  - CLI (phone, debug dry run): `drive-dictation.sh dry` reads the Dictate key's state from the uiautomator dump in each phase. Build, 2026-12-17: a dump has no state-description attribute, so the key's **test tag** (`dictate:idle|listening|typing|sendarmed|nottyped`, exported as `resource-id` on Compose's same-bounds wrapper node) carries it; `stateDescription` stays for TalkBack. Phases:
    - `idle` before the tap;
    - `listening` mid-audio;
    - `typing` and `sendarmed`: read in `tapcancel` (text runs at 6×, so the states last long enough to dump and screenshot) rather than `dry`;
    - `idle` again.
  - CLI (phone, debug dry run): a screenshot per state (`adb exec-out screencap -p`), then `sips` to BMP and a pure-Python pixel sample at the key's centre-left. The idle, listening, typing and armed fills differ pairwise by ≥ 60 in summed RGB distance, and the listening fill isn't the screen background. Screenshots are saved to `<out>/tone-*.png` as evidence.
  - CLI (phone): `scripts/check-ui-safe-area.sh com.claudesk.companion.debug "Dictate"` passes while listening and while idle.
  **Alignment questions:**
  - D6 in action (screenshots `tone-idle/listening/typing/armed.png`, then live on the phone): can you tell listening from idle at a glance, even in your peripheral vision while looking at the Mac? Are the colours what you want?
  - [x] P2.1 `DictateTone` (pure) in `DictateFace.kt`, plus tests. <!-- status: done -->
  - [x] P2.2 `DictateSendKey`:
    - the background and edge come from the tone (Material 3 dark scheme roles: listening a strong `primaryContainer`-family fill, typing a quieter `secondaryContainer` fill, armed `tertiaryContainer`, not typed an `error` edge);
    - the text colour follows each role's `on*` colour;
    - the swipe fill still shows on top;
    - `stateDescription` semantics carry the tone.
    <!-- status: done -->
  - [x] P2.3 Per-key enabled in `AgentTiles` (`enabled && controller.enabled(k, dictating)`, SURFACE-2026-12-17-QUALITY-TILE-GRID-ENABLED-NOT-PER-KEY), and the tile title-bar clipped to `TILE_SHAPE` (SURFACE-2026-12-17-TILE-TITLEBAR-HAIRLINE, low, same file; checked in the screenshot). <!-- status: done -->
  - [x] P2.4 `drive-dictation.sh`: `stateDescription` checks per phase and the tone screenshots with the pixel sample (a small `tone.py` beside `face.py`, plus a self-test on a synthetic BMP). <!-- status: done -->
  - [x] verify-auto  <!-- status: done 2026-12-17 -->
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0 ("verify-auto: OK"; lint 0 errors / 0 warnings; 818 unit tests / 0 failures including the 3 new `DictateFaceTest` tone cases; manifest guard and input-safety pins OK).
    — evidence: `bash probes/m4wp5/test-drive-dictation.sh` → exit 0 ("44 passed, 0 failed", including 9 new `tone.py` cases: tag on the key and on Compose's same-bounds wrapper, 24/32-bit BMP samples, dist, no-input pin).
    — evidence (after the F12 palette fix, 2026-12-18): `zsh -lc './scripts/verify-auto.sh'` → exit 0, 818 tests / 0 failures, lint 0 errors / 0 warnings.
  - [x] verify-self  <!-- status: done 2026-12-17 (subagent run; 0 BLOCKING, 0 COSMETIC) -->
    - [x] unit-test outcome — evidence: verify-auto (818/0, incl. the 3 tone cases).
    - [x] tone tags — evidence: `drive-dictation.sh dry` → 0 failures: dictate:idle → dictate:listening → dictate:idle; `tapcancel` → 0 failures: dictate:sendarmed, dictate:typing; `dropsend` → 0 failures, and `tone.py tag …/vs2/drop/ui.xml` → dictate:nottyped.
    - [x] fill samples — evidence: idle 18/18/20 (= background), listening 86/40/40, typing 33/54/89, armed 41/72/36; pairs 110/120/93/116/81/79 (all ≥ 60); crops show grey outline / red / blue / green, text readable, nothing clipped (`…/scratchpad/vs2/tone-*.png`, `crop-*.png`).
    - [x] safe area — evidence: while listening 84 nodes OK; at rest 67 nodes OK (the key showed the not-typed face then, taller than idle, still inside the safe area).
    - [x] P2.3 — evidence: tile corner crops show the hairline inside the rounded corners; dry: Workspace 1 / Workspace new / ⌘Tab disabled while listening, enabled once idle.
    - [x] align: D6 colours — evidence: `…/scratchpad/vs2/tone-{idle,listening,typing,sendarmed}.png`, `crop-nottyped.png`. Runner notes for the operator: the not-typed face survives an app relaunch (the process keeps the dictation, as WP5 designed: shown until the next tap), and with the link down the whole key is dimmed, so its error edge reads grey rather than red.
    - [x] re-verify after the F12 palette fix (subagent, 2026-12-18) — evidence: tags idle → listening → idle (dry), sendarmed + typing (tapcancel), nottyped (after a drop, dry-run relaunch); samples idle 18/18/20, listening 35/60/102 (blue-dominant), typing 90/65/33, armed 36/72/32; pairs 141/132/84/129/83/62 (closest armed–typing 62, ≥ 60); safe area 83 nodes (listening) and 99 (at rest) OK; crops looked at: red only on the not-typed crop (`…/scratchpad/vs3/crop-*.png`).
    - [x] dropsend's log checks lost to the ring buffer (fixed in codify: the leg is streamed and checked after the stream stops)  <!-- status: was SURFACED: at 20× text runs the dropsend leg outlasts the phone's 256 KiB main log buffer, so `adb logcat -d -T <mark>` began at the drop (4 logcheck lines missing: tap, start, dictateSend, send armed); the app's behaviour checks passed. Fix in Phase 2 codify: a lower scale (the drop only needs the swipe to land before half of segment 1) or a bigger buffer for the run. -->
  - [x] verify-human  <!-- status: done 2026-12-18 (operator approved the palette from screenshots) -->
    - [x] P2.verify-human.1: the colours — first look FAILED (operator 2026-12-18: "avoid red, reserve it for errors only; listening … blue"); palette fixed (c6fefc8) and re-verified; operator on the new crops: **"Yes, keep it"** (listening blue, typing amber, armed green, red only for untyped words)
  - [x] verify-codify  <!-- status: done 2026-12-18 -->
    Test scope: full — suite not long (runtimes.md `./scripts/verify-auto.sh` Last: 53s)
    — evidence: the palette moved into the pure `DictatePalette` (`DictateFace.kt`); `DictateFaceTest` pins the operator's rule: red only on the untyped-words edge (hue check over every fill and edge), listening blue and the strongest fill, composited fills ≥ 60 apart pairwise incl. idle, untyped words edge-only. `drive-dictation.sh dropsend` now streams its leg to a file and logchecks it after the stream stops (re-run on the phone: 0 failures, no stray logcat). `zsh -lc './scripts/verify-auto.sh'` → exit 0, 822 tests / 0 failures; `bash probes/test-check-probes.sh` → 85 passed.

- [x] Phase 3: Punctuation — probe, then apply
  **Relevance check (before Phase 3):** requester still needs it: yes (WBS WP9, first release run); requirements unchanged: yes; feasible: yes (probe below); no superior alternative: yes. **Verdict:** proceed.
  **Probe result (2026-12-18, `probes.md` §M4 WP9):** case **(a)** — formatting is honoured: periods 34/43 matched, commas 26/58, question marks 2/4, WER 1.8 % unchanged, latency unchanged; spoken "comma"/"period" are not converted either way. So no spoken-punctuation fixups, and the case-(b) decision below is moot.
  **Observable outcomes:**
  - CLI (phone, silent; the debug speech probe, which never starts the HID service): `probes/m4wp2/run-probe.sh dictate ondevice-seg-fmt ondevice true false false p 1 10` with a new `FORMATTING=quality` env exits 0. The saved `results/ondevice-seg-fmt.log` has 10 prompt lines with `fmt=quality` and `err=none`. Plus the baseline re-run (`ondevice-seg-nobias`, formatting off) on the same build.
  - CLI: a new `probes/m4wp2/score-punct.py` compares each run's text with `probes/wp4/assets/dictation-prompts.txt` and prints, per config:
    - periods, commas and question marks (reference vs heard, matched by position after word alignment);
    - WER with punctuation stripped (formatting must not raise it by more than 1 point over the baseline).
    It has a self-test.
  - CLI (phone, silent): a spoken-punctuation fixture (`make-audio.sh` on a new `probes/m4wp9/spoken-punct.txt`: sentences with "period", "comma", "question mark", "new line" spoken), run with formatting on and off, shows whether the recognizer turns spoken punctuation into marks by itself.
  - `probes.md` gains §M4 WP9 punctuation: the method, the table and the choice.
  - CLI: `./scripts/verify-auto.sh` exits 0. Unit tests cover whichever is applied:
    - **(a) formatting honoured:** `AndroidRecognizer`'s intent carries `EXTRA_ENABLE_FORMATTING`; `DictationSession` joins without a space before a segment that starts with `.,;:?!`; fixups still match next to punctuation ("Log cut." → "Logcat.");
    - **(b) not honoured:** `VocabularyFixups`-style spoken-punctuation rules ("comma" → ",", "period"/"full stop" → ".", "question mark" → "?"), attached to the previous word, the next word capitalised after `.`/`?`, never applied inside a word ("periodic").
  - CLI (phone, debug dry run): `drive-dictation.sh dry` passes, and the punctuation arrives. Build, 2026-12-18: rather than compare key totals against a formatting-off run, each `dictation: segment k keys=N fixups=F` log line gains `marks=M` (a count of `.,;:?!`, never text), and the driver asserts the segments' marks sum to ≥ 2.
  **Alignment questions:**
  - Punctuation in action in `../claudesk-scratch`: dictate a two-sentence prompt with a pause, then read it on the Mac. Are the periods and commas where you'd put them, and is the spacing right between segments?
  - ~~(decision, only if case b) spoken "period"/"comma" as marks~~ — moot: the probe chose case (a).
  - The one WP9 sitting also asks Phase 1's and Phase 2's Alignment questions (swipe = stop + send; colours), on one debug install in `../claudesk-scratch`, ~5 min.
  - [x] P3.1 Probe support: `SpeechProbe`/`run-probe.sh` gain a `formatting` option (`EXTRA_ENABLE_FORMATTING` = `FORMATTING_OPTIMIZE_QUALITY`, API 33) logged as `fmt=`, plus a test-run-probe case. `make-audio.sh` takes a prompts-file argument for the spoken-punctuation fixture. <!-- status: done -->
  - [x] P3.2 Run the matrix (formatting off/on × p1–10; formatting off/on × the spoken fixture); write `score-punct.py` + its self-test; record §M4 WP9 in `probes.md`. <!-- status: done -->
  - [x] P3.3 Apply the winner: (a) the intent extra + punctuation-aware joining, or (b) spoken-punctuation rules, but only after the operator's OK (ask at this node in autopilot; it's a product decision). Unit tests either way. Update arch → Dictation (`EXTRA_ENABLE_FORMATTING` or the spoken rules). <!-- status: done -->
  - [x] P3.4 `drive-dictation.sh`: the punctuation-key assertion. <!-- status: done -->
  - [x] verify-auto  <!-- status: done 2026-12-18 -->
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0 ("verify-auto: OK"), 824 unit tests / 0 failures (incl. the leading-mark joining and `marks=` log tests).
    — evidence: `bash probes/m4wp5/test-drive-dictation.sh` → 45 passed; `bash probes/m4wp2/test-score-punct.sh` → 6 passed; `bash probes/m4wp2/test-run-probe.sh` → 13 passed (FORMATTING default off and passed through).
  - [x] verify-self  <!-- status: done 2026-12-18 (subagent; 7/7 PASS, 0 BLOCKING, 0 COSMETIC) -->
    - [x] probe runs — evidence: committed raw logs: `ondevice-seg-p-fmt-quality.log` 10 lines fmt=quality, all err=none; `ondevice-seg-p-off.log` 10 lines fmt=off, all err=none.
    - [x] scorer — evidence: re-scored = probes.md table: p-off WER 1.8 % `.=0/43/0 ,=0/58/0 ?=0/4/0`; p-fmt-quality WER 1.8 % `.=34/43/55 ,=26/58/46 ?=2/4/4` (formatting adds 0 WER points).
    - [x] spoken fixture — evidence: s-off / s-fmt-quality WER 40.5 % both, 0 spoken marks converted either way.
    - [x] probes.md §M4 WP9 — evidence: line 628, method, table (matches the re-score), the boundary quirk, the choice.
    - [x] case (a) code — evidence: `AndroidRecognizer.kt:164` puts `EXTRA_ENABLE_FORMATTING` = `FORMATTING_OPTIMIZE_QUALITY`; gate 824/0.
    - [x] punctuation on the phone — evidence: `drive-dictation.sh dry` → 0 failures, "9 mark(s)" (segments marks=2, 2, 1, 4); the live partial in `tone-listening.png` shows punctuation.
    - [x] last-phase regression — evidence: `drive-dictation.sh` dry, stopsend, dropsend, tapcancel, drop, left → each exit 0, 0 failures (first run, no flake); `drive-companion.sh dry` → exit 0, 30 keys incl. Workspace new, 31 checks.
    - [x] align: punctuation in action — evidence: probe counts above, the dry run's marks, the segment-boundary quirk (probes.md §M4 WP9).
  - [x] verify-human  <!-- status: done 2026-12-18 (the WP9 sitting: operator's own dictation, debug app live over HID) -->
    - [x] P3.verify-human.1: (carried from P1) swipe up mid-speech = stop, the last words land, then send — operator: **"Yes, works as meant"**. Phone log (counts only): segments 1–2 typed while speaking (24/24, 31/31); swipe → `send armed`, `stop reason=send`, `companion key=dictateSend`; segment 3 typed 27/27; `idle` → `dictation: send` → `companion key=send`. The prompt was sent to the operator's own Claudesk workspace (this repo's session) rather than `claudesk-scratch`: harmless.
    - [x] P3.verify-human.2: punctuation in action — operator: **"Good enough, keep it"** (marks per segment 1, 2, 3; the boundary quirk accepted).
  - [x] verify-codify  <!-- status: done 2026-12-18 -->
    Test scope: full — last phase
    — evidence: new tests: `CompanionDictationFlowTest` (consuming surface: punctuated segments through `CompanionController` → the real session → `HidClaudeskActions` type verbatim, a leading comma joins the word before, marks counted, text never logged); `VocabularyFixupsTest` (fixups next to punctuation); `RecognizerFormattingPinTest` (the intent keeps `EXTRA_ENABLE_FORMATTING` = quality, no biasing, no spoken-punctuation fixups). `zsh -lc './scripts/verify-auto.sh'` → exit 0, 828 tests / 0 failures.

## Current Node
- **Path:** Feature > complete (archived)
- **Active scope:** none
- **Blocked:** none
- **Unvisited:** none
- **Open discoveries:** none
- **Build notes (Phase 1):**
  - The armed send lives in `DictationSession` (`armSend` / `cancelSend`, `DictationView.sendArmed` / `sendCancelled`), and the send itself is `CompanionController.sendNow` (⌘↵ + ⌘⇧K, counted `send`).
  - The swipe logs and counts `dictateSend`, so the Usage sheet has 34 rows (`drive-companion.sh` updated).
  - A new debug extra, `--ei dryRunTextScale N` (`HidHub.debugDryRunTextScale`, read only by the dry-run links), slows dry-run text runs for `tapcancel` and `dropsend`.
  - On the phone, `stopsend`, `dropsend` and `tapcancel` each passed (tapcancel's idle wait was widened for 6× runs).
  - `stopsend`'s timing: the armed window was 2.6 s; `dictation: send` came 2 ms after idle; ⌘↵ and ⌘⇧K followed within 1 ms.
- **Build notes (Phase 3):**
  - `AndroidRecognizer` sets `EXTRA_ENABLE_FORMATTING` = `FORMATTING_OPTIMIZE_QUALITY`.
  - `DictationSession` joins a segment that starts with `.,;:?!` with no space, and its segment log line counts `marks=` (counts only).
  - Probe tooling: `run-probe.sh FORMATTING=`, `make-audio.sh <voice> <prefix> <prompts-file>`, `probes/m4wp9/spoken-punct*.txt`, `score-punct.py` + `test-score-punct.sh` (in the guard runner).
  - On the phone, `drive-dictation.sh dry` saw 10 marks across 4 segments, and the FileVault fixup still applied.
  - `bash probes/check-probes.sh` now takes over 300 s (it moved to the background once); its runtimes.md entry was added.
- **Build notes (Phase 2):**
  - **Superseded by the F12 palette fix (2026-12-18, operator: red for errors only):** the shipped palette is listening blue `#3D7BE0` 40 %, typing amber `#E69A3C` 34 %, armed green `#4CC23A` 30 %, untyped words a red `#E5534B` edge + title (`DictatePalette`). The first build's palette, kept for the record: listening red `#D9534F` 34 %, typing blue 34 %, armed green `#5CC24A` 30 %, untyped words an error edge. Edges are 2 dp, idle 1 dp.
  - (First build, superseded.) Typing in amber sat 42 from red, so it became blue; those samples read every pair ≥ 79. Shipped palette samples: idle 18/18/20, listening 35/60/102, typing 90/65/33, armed 36/72/32, closest pair 62 (armed–typing).
  - The tag needed `testTagsAsResourceId` on an ancestor (Companion mode's root column), and it appears on a wrapper node one level above the Dictate node; `tone.py` searches same-bounds ancestors.
  - The tile clip fixes the hairline at the rounded corners (screenshot checked).
  - Backlog items to close at finalize: SURFACE-2026-12-17-TILE-TITLEBAR-HAIRLINE and the three WP8 MINORs (QUALITY-TILE-GRID-ENABLED-NOT-PER-KEY, -USAGE-TOP-RESTATES-TILES, -WORKSPACE-BY-ORDINAL).

## Ship (2026-12-18)
- Cleanup: no scratch files in the repo, no TODO/FIXME in the changed code, tree clean.
- Full suite: reused the last-phase codify run (`Test scope: full — last phase`, `./scripts/verify-auto.sh` → 828 tests / 0 failures); nothing changed since.
- Fast checks re-run: `ktlintCheck lintDebug` → exit 0; `check-adb-input-safety.sh` → OK (10 scripts); `check-manifest-permissions.sh` → OK.
- Release process: local repo, no remote; the ship commit is on `main`. The release build + install is WP6's 6.1 (next).

## Code-Quality Review

### Code-Quality Review — m4-wp9-dictate-colour-swipe-send-punctuation (2026-12-18, ship e90dd63)

#### Strengths
- The armed send is entirely inside the pure `DictationSession`: one clean-end check at the tail of `pump()` (cleared before `publish()`, run after), so it fires at most once. Every cancel goes through `dropSend(reason)` and is logged, and the generation-safe end timeout is kept.
- Tests are layered at the session, the controller and the consuming surface (`CompanionDictationFlowTest` through the real controller, session and HID actions), with every cancel path covered. `RecognizerFormattingPinTest` guards the intent extra.
- The palette is pulled out into the pure `DictatePalette`, and tests pin "red only for errors", listening as the strongest blue fill, and composited fills at least 60 apart.
- The project rules hold: `marks=` is a count, the debug extra lives in `src/debug` and is clamped, drivers read `logcat -d` mid-run, `dropsend` streams its long leg, and no `grep -q` reads a pipe.
- The three WP8 debts are paid. The new log checks and `tone.py` come with negative self-tests.

#### Issues
**CRITICAL** — none. **MAJOR** — none.
**MINOR**
1. `DictateFace.kt:82-104`: no error tone. A recognizer failure maps to `Idle`, although D6 named "not typed/error" and the palette doc says "red is for errors". → backlog `SURFACE-2026-12-18-QUALITY-NO-ERROR-TONE`
2. `CompanionKeys.kt:158-163` / `DictationSession.kt:110`: `dictateSend` counts arms, not sends (Confirm haptic even if the send is later cancelled), and a second swipe while armed counts again. → backlog `SURFACE-2026-12-18-QUALITY-DICTATESEND-COUNTS-ARMS`
3. `DictationSession.kt:322-325`: `CLOSING_PUNCTUATION` and `MARKS` duplicate `".,;:?!"`. → backlog `SURFACE-2026-12-18-QUALITY-DUPLICATE-PUNCTUATION-SETS`
4. `drive-dictation.sh:361`: `dropsend`'s background logcat stream isn't killed by the EXIT trap (a guard abort inside `swipe_up` orphans it). → backlog `SURFACE-2026-12-18-QUALITY-DROPSEND-STREAM-ORPHAN`
5. `drive-dictation.sh:395`: `tapcancel` (6×, up to 160 s) still logchecks from `logcat -d`, exposed to the ring-buffer wrap `dropsend` hit. → backlog `SURFACE-2026-12-18-QUALITY-TAPCANCEL-RING-BUFFER`
6. `drive-dictation.sh:147-158`: `tone_compare` compares stale `tone-*.rgb` from an earlier run in the same out-dir, and `tone_shot` swallows capture errors. → backlog `SURFACE-2026-12-18-QUALITY-TONE-SAMPLES-STALE`
7. WIP Build notes (Phase 2) still describe the pre-F12 palette. → **fixed in finalize** (marked superseded; the shipped samples added)
8. `arch.md:327`: the "view on the key's face" bullet lacks WP9's faces and lists only "a drop or an untyped rest" as cancelling. → **fixed in finalize**
9. `runtimes.md:77`: `>300s` doesn't fit the registry shape, and the parenthetical's Bash default is wrong (120 s, not 300 s). → **fixed in finalize** (wording corrected; measure on the next run)

#### Assessment
The implementation is well built. Stop-then-send is a small, well-bounded addition to the pure session, covered at three test layers, keeping the generation-safe timeout and the no-automatic-Send rule. The colour decisions moved into a pure, test-pinned palette, and the WP8 cleanups cut existing debt. What's left is small and at the edges: the meaning of a `Press` result for an armed send, a missing error tone, duplicated constants, driver robustness, and a little doc drift. None of it changes correctness at the ship SHA. `drive-dictation.sh` keeps growing as one multi-mode script, and it's where the next debt will collect.

#### If you disagree
Mark a finding `[DISMISSED]` in this section before `feature-finalize` archives the WIP.

## Retrospect
- **What changed in our understanding:**
  - The on-device recognizer punctuates well when asked (`EXTRA_ENABLE_FORMATTING`), at no accuracy or latency cost, so the planned spoken-word fallback wasn't needed.
  - A uiautomator dump has no state-description attribute, so a device check reads UI state from a test tag exported as a resource-id. The tag lands on a same-bounds wrapper node one level up, and it needs `testTagsAsResourceId` on an ancestor.
  - At slowed (N×) dry-run timing, a device leg can outlast the phone's 256 KiB log ring buffer, so long legs must stream their log.
- **Assumptions that held:**
  - The armed send fit the pure session as one nullable callback with a single clean-end check.
  - Each cancel default (tap, timeout, leave) was confirmed as built.
  - The swipe needed no new gesture code beyond lifting the "active" gate.
  - One verify-human sitting for all three phases saved operator time.
- **Assumptions that were wrong:**
  - The palette. Red for listening (the recording convention) clashed with the operator's rule that red means errors only, and the first try's amber sat too close to red.
  - The armed window at real timing (~2.6 s) is shorter than `dry_tap`'s ~3 s of dumps, so the tap-cancel check needed a slowed dry run (`dryRunTextScale`).
  - The plan expected the drop check at 20× to fit the log buffer.
- **Approach delta:**
  - Stop-send got its own driver mode (`stopsend`) instead of replacing `dry`'s swipe check.
  - The state is read from a test tag rather than `stateDescription`.
  - Punctuation is checked through a `marks=` count in the segment log, not a key-total comparison.
  - One F12 back-loop for the palette.
  - The Phase 1 and 2 human checks were carried to the WP9 sitting, by the operator's choice (the colours were judged from screenshots, which were captured twice after the scratchpad was cleared).

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->
- [SURFACED-2026-12-17] feature-plan — no backlog item is high priority for WP9. Related medium item: SURFACE-2026-12-12-DRIVERS-READ-UNFLUSHED-LOGCAT-FILE (`drive-dictation.sh`'s `logcheck.py` reads the streamed file and flaked once at WP8). P1.5 touches that driver, so its new checks read `adb logcat -d`. Moving `logcheck.py` off the streamed file is in scope only if it flakes again during WP9.
