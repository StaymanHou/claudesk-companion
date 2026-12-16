---
drive_mode: autopilot
---

# Feature: M4 WP1 — Probe: Prompt focus and long HID text runs on the Mac

**Workflow:** feature
**State:** Completed 2026-12-16
**Created:** 2026-12-15
**WBS:** M4 WP1 (probe, size S)

## Problem Statement

M4's Deliver types a dictated draft into Claudesk's Prompt panel. Two things about the Mac side are unknown, and WP3 (`focusPrompt()`) and WP4 (`HidItem.TextRun`'s pace) are waiting on them.

1. **Which chord sequence puts the caret in the Prompt editor from every starting state?** A bare ⌘⇧O only focuses the editor when the Prompt panel *becomes* the front one (`autoFocus` fires on the change), and an agent key focuses the CC terminal. So right after an agent key, text could land in CC's own input line.
2. **Is a plain Return in the Prompt editor a newline, not a Send?**
3. **Does a ~1,500-character ASCII + Option-layer burst arrive intact** at M2's key timing (press, 12 ms, release, 12 ms), or does it need a pace between keys?

The answers go into `probes.md` §M4 WP1. Claudesk chords, verified 2026-12-15 in `../claudesk/src/components/workspace/chordRegistry.ts`: ⌘⇧O shows Prompt, ⌘⇧D shows Diff, ⌘⇧T shows Terminal, ⌘⇧E shows Editor, ⌘↵ sends a staged prompt **and submits it**.

**Readback (decided at plan time, 2026-12-15).** The WBS assumed a silent `screencapture -x`. It fails here ("could not create image from display": the agent has no Screen Recording permission). The macOS **accessibility tree** is readable, though: System Events reads Claudesk's window elements without taking focus. So the driver reads **where keyboard focus sits** (`AXFocusedUIElement`, its role and DOM classes: CodeMirror's `cm-content` for the Prompt editor, xterm's helper textarea for a terminal) right after each chord sequence, **before typing anything**. It types a marker only when focus is in the Prompt editor, and then reads the editor's AX value back to confirm the marker arrived. When focus isn't in the Prompt editor, the driver records the failure and types nothing, so nothing ever lands in a CC input line and the operator has nothing to clear. If the AX focus reads come back empty while Claudesk is in front (it read `missing value` with Claudesk in the background), the fallback is the operator saying where the caret is, as the WBS planned.

**Safety envelope for the sitting** (CLAUDE.md "The Mac is shared", `lib-mac-focus.sh`):
- `_mac_greenlit` comes first, before any trap or any Mac or phone call. `MAC_GREENLIGHT=1` is set only after the operator's greenlight for this sitting (~5 min).
- A new Claudesk-side guard sends nothing unless Claudesk is the Mac's frontmost app.
- The center-stage workspace must be the scratch one (`../claudesk-scratch/scratch-a`). Claudesk's window title doesn't name the workspace, so the operator confirms it at the start.
- **Chords sent to Claudesk are only ⌘⇧O / ⌘⇧D / ⌘⇧T**, plus one agent key (⌘⇧N, the scratch tile's number as the operator gives it), which builds starting state A. **Never ⌘↵ or ⇧⌘↵.** Focus-check markers carry **no Return**. The one Return (task 1.2) is typed only after AX confirms that focus is in the Prompt editor.
- The burst goes to a scratch TextEdit document through the existing `mac_focus_scratch` / `hid_tap` path, never to Claudesk.

**Starting state D** (a workspace whose only panel is Prompt) is the remote-workspace case (Claudesk M17 WP6). It can be built locally only if a remote workspace exists. If not, it's recorded as **not covered**, and Deliver's copy names the assumption (arch's outcome rule).

**Probes this depends on:** none external. M2's HID link and the dry run, `ProbeClip`, `lib-mac-focus.sh`, `lib-adb-guard.sh` and `probes/wp1/diff-corpus.sh` all exist. Claudesk is the operator's own app, read in `../claudesk`.

## Work Tree

- [x] Phase 1: Probe tooling, built and checked without touching the Mac
  **Observable outcomes:**
  - CLI: `./scripts/verify-auto.sh` exits 0. That includes `check-adb-input-safety.sh` pinning the new driver: the guard before every tap, and no `input text` / `keyevent`.
  - CLI: `zsh -lc './gradlew :app:processReleaseManifest'` and the merged-manifest guard show the debug probe activity **absent from the release manifest**, and the permission allowlist unchanged (`scripts/check-manifest-permissions.sh` exits 0).
  - CLI (state-changing, phone: installs the debug APK and runs it in the dry run, nothing reaches the Mac): `bash probes/m4wp1/drive-focus.sh dry com.claudesk.companion.debug <out>` starts the debug probe activity with `hidDryRun true`. For each candidate sequence (`O`, `D,O`, `T,O`, `D,w150,O`, `T,w150,O`) logcat shows one `probe chords:` summary naming exactly those chords and waits. The burst hook logs `text: N keys` with N equal to the corpus's key count, and once more with a pace of 15 ms (`pace=15`). **No corpus text and no marker text appears in logcat** (counts and key names only, the M4 hygiene rule).
  - CLI: `MAC_GREENLIGHT= bash probes/m4wp1/drive-focus.sh focus …` exits 4 before any `osascript`, `open` or `adb` call. The self-test `bash probes/m4wp1/test-drive-focus.sh` proves this with stub binaries that record every call. It also proves the Claudesk guard aborts (exit 3, nothing sent) when the stub reports another app in front, and that the driver's chord vocabulary can't contain ⌘↵ / ⇧⌘↵ (a `send_chords` with either refuses).
  - CLI: `bash probes/m4wp1/test-drive-focus.sh` runs `probes/m4wp1/ax-focus.sh`'s parser against two recorded AX outputs (a `cm-content` element → `prompt`, an xterm helper textarea → `terminal`) and an empty one (`unknown`).
  - CLI: the burst corpus `probes/m4wp1/burst-corpus.txt` is ≥ 1,500 characters across several lines, holds every character of `probes/m2wp4/us-option-layer.tsv`, and `KeyMapper` maps all of it (a unit test asserts no untypable character). The diff tool, run on the corpus against itself, prints PASS. Against a copy with one dropped and one doubled character it prints FAIL and names both positions.
  - CLI: `bash probes/check-probes.sh` exits 0 (hygiene: no real device or host names).
  **Alignment questions:**
  - none (no operator-held result until the sitting)
  - [x] P1.1 Debug probe hooks in `src/debug`: a `HidProbeActivity`, modelled on `SpeechProbeActivity` and absent from release. It takes `--es probeChords "O|D,O|T,w150,O|agent3|…"` (parsed by a small pure `ProbeChordSpec` with an allow-list: O, D, T, E, agent1–9, wN waits; anything else, ⌘↵ included, is refused), `--es probeTextB64 <base64>` with `--ei probePaceMs N`, and `--es probeMarker <ascii>` with `--ez probeReturn true`. It calls `HidHub.uiStarted()` / `uiStopped()` so the link comes up while it's in front, and goes through `HidHub.send` / `sendText`. Logs carry counts and chord names only. If a pace isn't expressible with today's items, the activity interleaves `HidItem.Wait`s, which is enough for the probe; the real `TextRun` is WP4's.
  - [x] P1.2 `ProbeChordSpec` unit tests: the allow-list, refusal of ⌘↵ / ⇧⌘↵ / anything unknown, wait parsing, agent 1–9 only.
  - [x] P1.3 `probes/m4wp1/ax-focus.sh` (read-only, no focus change): prints `prompt|terminal|other|unknown` plus the role and classes of Claudesk's `AXFocusedUIElement`, and with `value` prints the Prompt editor's text **length and whether it contains a given marker** (never the text itself into a committed file). Its parser is a pure function, testable on recorded output.
  - [x] P1.4 `scripts/lib-mac-focus.sh` gains `mac_guard_app <AppName>`: exit 3 with what's in front unless that app is frontmost. The existing TextEdit `mac_guard` is unchanged.
  - [x] P1.5 `probes/m4wp1/drive-focus.sh dry|focus|newline|burst`:
    - `_mac_greenlit` first.
    - `focus <tile> <state> <candidate>` sends one candidate, reads `ax-focus.sh`, and types the marker only on `prompt`.
    - `newline` sends the marker with a Return in the Prompt editor and checks the AX value is two lines and that CC's turn count didn't change (the scratch session's transcript line count, read-only).
    - `burst [paceMs]` types the corpus into a scratch TextEdit and diffs it.
    - Steps are separate subcommands, so the agent reads each result before the next.
    - Every phone tap goes through the guards, and the dry run is used where possible.
  - [x] P1.6 `probes/m4wp1/burst-corpus.txt` (≥ 1,500 characters: the WP1 corpus lines, prose of the operator's prompt style from `probes/wp4/assets/dictation-prompts.txt`, the whole Option layer, several lines, no emoji) + a burst diff (extend `probes/wp1/diff-corpus.sh` with a `--exact` mode, or a sibling `diff-burst.py`) that reports dropped, doubled and swapped characters by position.
  - [x] P1.7 `probes/m4wp1/test-drive-focus.sh`: stub binaries for `osascript` / `adb` / `open` and recorded AX samples. It pins the greenlight-first rule, the Claudesk guard, the chord allow-list and the parser.
  - [x] verify-auto
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK" (ktlint, lintDebug, testDebugUnitTest incl. ProbeChordSpecTest 7/7, HidProbePaceTest 2/2, BurstCorpusTest 3/3, assembleDebug; merged-manifest guard "checked 8 requested permission(s) … OK"; input-safety pins OK)
    — evidence: `./gradlew :app:processReleaseManifest` → the release merged manifest names neither HidProbeActivity nor SpeechProbeActivity (0 matches); the debug one names HidProbeActivity (1)
    — evidence: `bash probes/m4wp1/test-drive-focus.sh` → "22 passed, 0 failed" (run at build, unchanged since)
  - [x] verify-self (subagent, 8/8 PASS; no integration boundary beyond drive-keyboard.sh's moved helpers, which was checked)
    - [x] gate — evidence: `./scripts/verify-auto.sh` → exit 0 "verify-auto: OK"; drive-focus.sh has no `input` line (0 SENDS/TAPS matches), so the tap guards apply to nothing
    - [x] release manifest — evidence: `processReleaseManifest` → 0 matches for HidProbe/debugprobe; `check-manifest-permissions.sh` → exit 0; allowlist unchanged since fd1093d
    - [x] dry run — evidence: `drive-focus.sh dry … tmp/m4wp1-verify-self` → exit 0, 15 ok; one `PROBE hidchords names=<spec>` + one `HID dry-run` line per candidate; `O,enter`/`cmdEnter`/`w5000` refused; `hidtext keys=1749 pace=0 items=1749` and `pace=15 items=3498` (1749 matches an independent key count); 0 marker/corpus text in logcat; no "HID service started", no debug service running
    - [x] greenlight + guard — evidence: `test-drive-focus.sh` → 22/22 (exit 4 with no call for 5 Mac modes; exit 3 with no `am start` for another app in front or a non-scratch workspace); ProbeChordSpecTest 7/7 refuses ⌘↵/⇧⌘↵/Return
    - [x] AX parser — evidence: fixtures → focus=prompt / cc / terminal-panel; no-window → exit 2 (the plan's "unknown" is spelled `none`)
    - [x] corpus + diff — evidence: 1709 chars, 15 lines, all 149 single-code-point Option chars; BurstCorpusTest 3/3; diff PASS on itself, FAIL naming 3:26 (dropped) and 12:111 (doubled) on a mutated copy
    - [x] hygiene — evidence: `probes/check-probes.sh` → exit 0
    - [x] boundary: drive-keyboard.sh — evidence: test-drive-keyboard.sh 12/12; lib functions present (`type -t` ×3); no bare `settled`; test-check-adb-input-safety.sh 81/81
  - [x] verify-human — zero admissible leaves (F11)
  - [x] verify-codify
    Test scope: full — suite not long (runtimes.md: verify-auto.sh cached ~18 s; test-check-probes.sh 146–196 s, under 300 s)
    — existing coverage kept: ProbeChordSpecTest 7, HidProbePaceTest 2, BurstCorpusTest 3, test-drive-focus.sh (registered in probes/test-check-probes.sh)
    — added: 3 structural pins in test-drive-focus.sh (driver log marks by time `-T`, not line count; HidProbeActivity `singleTop`; HidService started only from startLink() on hidDryRun=false), each shown to fail on a violating copy → 25/25
    — triaged: test-verify-auto.sh's WP2 "no HID code in src/debug" pin, obsolete (see ## Test Triage): narrowed to the speech probe + new "HID probe in the debug manifest only" pin → 31/31
    — evidence: `./scripts/verify-auto.sh` → exit 0 "verify-auto: OK"; `bash probes/test-check-probes.sh` → exit 0 "81 passed, 0 failed" (196 s)

- [x] Phase 2: The greenlit Mac sitting (~5 min) and the verdicts
  **Relevance check (before Phase 2):**
  - Requester still needs this: yes — the operator said "start wp1" today; WP3's `focusPrompt()` and WP4's pace wait on it
  - Requirements unchanged: yes — WBS WP1's three questions
  - Solution still feasible: yes — the tooling is built and dry-run verified; the AX readback replaces screencapture
  - No superior alternative discovered: yes — a Claudesk-side fix is out of M4 scope (no Claudesk change)
  **Verdict:** proceed
  **Preconditions read 2026-12-15 (read-only):** phone Bluetooth **off** (`bluetooth_on=0`); the release app's HID service not running; Claudesk in a PiP layout with no filmstrip in its AX tree, so the scratch tile is found only once the operator returns Claudesk to its normal layout.
  **State A, corrected (Claudesk `Workspace.tsx` QoL-WP3):** CC focus fires only on a workspace's *becoming visible* edge, so the scratch tile's own agent key does nothing while scratch is already center stage. State A is built as `O,w400,agent<other>,w600,agent<scratch>`: Prompt in front in scratch, another workspace shown for ~0.6 s (a promotion only, no keys typed there), then scratch again. That is exactly what an agent-key tap from another workspace does on the phone. If the operator prefers, they click into scratch's CC pane instead and the step runs with setup `-`.
  **Observable outcomes:**
  - CLI (state-changing, **the operator's Mac: needs the greenlight for this sitting**, ~5 min: chords to Claudesk's scratch workspace, a marker in its Prompt editor, a corpus into a scratch TextEdit): for each starting state, A (CC terminal focused, Prompt in front; built with the scratch tile's agent key), B (Diff or Terminal in front) and C (Prompt editor already focused), plus D when a remote workspace exists, `drive-focus.sh focus` records each candidate's AX result (`prompt` / `terminal` / `other`). Where it reads `prompt`, the editor's value contains the marker. At least one candidate reads `prompt` in A, B and C, or the state with none is recorded by name.
  - CLI (state-changing, same sitting): `drive-focus.sh newline` → the Prompt editor's value has the marker on two lines, and the scratch CC session's transcript gained no turn (nothing was sent).
  - CLI (state-changing, same sitting): `drive-focus.sh burst` at the M2 timing → the burst diff prints PASS (0 dropped / doubled / swapped). If it prints FAIL, re-run at 10, 15, then 20 ms until PASS, and record the smallest clean pace.
  - CLI: `probes.md` has a §M4 WP1 section with the chosen `focusPrompt()` sequence and the states it covers, any uncovered state (with the Deliver copy it implies), the newline verdict, the burst diff and the pace constant. `bash probes/check-probes.sh` exits 0.
  - CLI: after the sitting, the scratch TextEdit documents are closed unsaved, the scratch Prompt draft is cleared (⌘A, ⌫ in the verified Prompt editor), the debug HID service is stopped (`hidDisconnect true`), and the release app is back in front with its link ready (logcat `ready`).
  **Alignment questions:**
  - (decision) If no candidate works from state A without a visible side effect (e.g. ⌘⇧D,⌘⇧O flashes the Diff panel for 150 ms): is a brief panel flash acceptable on every Deliver, or do you prefer Deliver's copy naming the assumption ("click into the Prompt panel first")? Asked only if it arises.
  - [x] P2.1 Ask the operator for the greenlight: ~5 min, `scratch-a` center stage in Claudesk, its tile number, and a scratch CC session idle in it. — greenlit 2026-12-15 ("go. you can have the next 5 min"), production Claudesk, scratch-a = tile 4, Bluetooth on
  - [x] P2.2 Run the focus matrix (most likely winner first in A, B, C; fall back to the other candidates only where it fails), then the newline check, then the burst (and pace retries if needed). — 18:57–19:02: ⌘⇧D,⌘⇧O → Prompt in A, B, C; bare ⌘⇧O from A → stays in CC; Return = line break, draft kept; burst pace 0 → PASS-AUTOCORRECT (no key lost). The guard first refused scratch-a: the tile's title is "Switch to scratch-a"; the name is AXHelp → ax-dump.js fixed in-sitting
  - [x] P2.3 Clean up (TextEdit scratch closed, Prompt draft cleared, debug HID stopped, release app in front). — draft cleared (AX len 1 = empty CodeMirror), no TextEdit document open, `finish` → "debug HID service stopped", "release app in front, link ready"
  - [x] P2.4 Record `probes.md` §M4 WP1. Fill in arch's `focusPrompt()` row only as "chosen by WP1: <sequence>" (WP3 and WP4 put the values into code, per WBS 1.4). Mark WP1 shipped in `wbs.md` at finalize. — probes.md §M4 WP1 written; arch rows: focusPrompt() = ⌘⇧D,⌘⇧O, TextRun pace 0 ms
  - [x] verify-auto
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0 "verify-auto: OK" (after adc53f8)
    — evidence: `bash probes/m4wp1/test-drive-focus.sh` → "28 passed, 0 failed" (+3 auto-correct diff cases); `bash -n drive-focus.sh` → 0; `py_compile` diff_burst.py, ax_focus.py → 0; `ax-dump.js` runs read-only → 0
    — evidence: `bash probes/check-probes.sh` → exit 0 (probes.md §M4 WP1 has no real names)
  - [x] verify-self (subagent, 5/5 PASS from the sitting's recorded evidence + read-only re-checks; the Mac wasn't re-driven after the greenlight ended)
    - [x] focus — evidence: results.tsv: ⌘⇧D,⌘⇧O → focus=prompt, marker=1 in A (18:58:30), B (Docs in front, 18:57:55), C (18:59:02); marker lengths 15/30/45/60 add up; control bare ⌘⇧O from A → focus=cc, nothing typed (18:59:26); D (remote) recorded "not covered"
    - [x] newline — evidence: driver output: len 60 → 83 (+21 typed, +2 CodeMirror separators), lines 1 → 4, second marker in the draft (a Send empties it); ProbeChordSpec can't send ⌘↵/⇧⌘↵. The transcript check had nothing to compare (0 → 0), and the newline result never reached results.tsv (the set -u bug, since fixed)
    - [x] burst — evidence: `diff_burst.py corpus tmp/m4wp1-sitting/burst-typed-0.txt` → exit 0 "PASS-AUTOCORRECT chars=1708 words=7"; independent check: 315/315 words, only the 7 swaps differ; all 150 non-ASCII/Option chars match in order; non-letter diffs only Claude's apostrophe + osascript's trailing newline → pace 0 clean
    - [x] records — evidence: probes.md §M4 WP1 complete (sequence, states, D uncovered + Deliver copy, newline, burst, pace 0); arch.md lines 84, 282, 292 agree; `check-probes.sh` → exit 0
    - [x] cleanup — evidence: TextEdit has no documents; recorded clear `prompt_len=1 marker=0`; debug app has no services ("HID unregistered and proxy closed" 19:02:05); release HidService foreground, MainActivity focused, "ready in 1055 ms" 19:02:07
    - [x] align: (decision) Diff-panel flash on every Deliver — evidence: it arises. ⌘⇧D,⌘⇧O was the only sequence that worked from A, and bare ⌘⇧O failed. The flash is inferred from the chords, not observed (no Screen Recording). A workspace with no Diff panel (remote) keeps its panel on ⌘⇧D (panelHost.ts selectPanel), so it never flashes but isn't covered either
  - [x] verify-human (both decisions resolved by Claudesk v0.11.3, re-checked 2026-12-16)
    - [x] P2.verify-human.1: (decision) the Diff-panel flash on every Deliver — moot. The operator first asked Claudesk to fix ⌘⇧O (2026-12-15, outbox `2026-12-15-claudesk-companion-cmd-shift-o-always-focuses-prompt.md`). Claudesk shipped v0.11.3, and the 2026-12-16 sitting found a bare ⌘⇧O focuses the Prompt editor from A, B and C in scratch-a → `focusPrompt()` = ⌘⇧O, no flash. The operator's design correction (spoken corrections; streaming into the Prompt box) went to backlog SURFACE-2026-12-15-M4-DICTATION-STREAM-TO-PROMPT and design prior `spoken-corrections-over-manual-edits`.
    - [x] P2.verify-human.2: (decision) remote coverage — operator chose "test it" (2B) on a Docker ssh host. 2026-12-16: a bare ⌘⇧O in `scratch-remote` right after an agent key → Prompt editor, marker landed (active tile read back as scratch-remote). Covered; no Deliver caveat.
  - [x] verify-codify
    Test scope: full — last phase
    — added: 5 stub cases in test-drive-focus.sh for the sitting's driver fixes (newline: a relative line check passes, no new line fails, absent transcripts reported as proving nothing; clear: an empty CodeMirror (len 1) counts as cleared, leftover text fails), plus the earlier 3 diff cases (auto-correct accepted, a key lost or repeated in a word still FAIL) → 33/33. The device and Mac behaviour itself (bare ⌘⇧O focus on Claudesk ≥ 0.11.3, burst fidelity) is a probe result in probes.md, not CI-testable; the driver re-runs it.
    — evidence: `./scripts/verify-auto.sh` → exit 0 "verify-auto: OK"; `bash probes/test-check-probes.sh` → exit 0 "81 passed, 0 failed" (172 s)

## Current Node
- **Path:** Feature > finalize (complete)
- **Active scope:** none
- **Blocked:** none
- **Unvisited:** none
- **Open discoveries:** SURFACE-2026-12-15-DRIVE-UNLOCK-LINE-COUNT-LOG-MARKS, SURFACE-2026-12-15-M4-DICTATION-STREAM-TO-PROMPT, code-quality findings m4-wp1 (backlog). Probe host removed 2026-12-16: `~/.ssh/config` restored byte-for-byte from its backup; container, image and throwaway key deleted.

## Ship
- Full suite: reused the last-phase codify run (`Test scope: full — last phase`; `verify-auto.sh` → OK, `test-check-probes.sh` → 81 passed, 0 failed). Nothing changed since 559eb00.
- Cleanup: working tree clean; no TODO/FIXME in WP1's files; captures live in gitignored `tmp/` (m4wp1-sitting, m4wp1-sitting2, m4wp1-remote).
- Release: local repo, no remote; commits go straight to `main`, no push (the adb serial in df59a1f is still to be scrubbed before any first push). The deliverable is probe evidence + debug-only tooling; the release APK is unchanged (the probe activity is debug-only).

## Test Triage — test-verify-auto.sh: "debug probe: no HID code (a probe run never touches the Mac link)"
Classification: Obsolete test — the new feature intentionally supersedes what the test checked. The M4 WP2 pin greps all of `app/src/debug/java` for `companion.hid|HidHub|HidService`; its intent (its own comment: "the debug speech probe stays isolated") is that the *speech* probe never touches the Mac link. M4 WP1 deliberately adds a debug HID probe (`HidProbeActivity`, `ProbeChordSpec`) to the same source set.
Confidence: high
Evidence: `scripts/test-verify-auto.sh:59-60` scans every file under `app/src/debug/java`; the only matches are `HidProbeActivity.kt` and `ProbeChordSpec.kt` (WP1's).
Action: narrowed the pin to the speech probe's files (`SpeechProbe*.kt`, `AudioFeeder.kt`, `ProbeLog.kt`), and added a pin that `HidProbeActivity` is declared in the debug manifest only (absent from src/main's).

## Code-Quality Review
Reviewer subagent, ship d2738ce, range fd1093d..d2738ce. 0 CRITICAL, 2 MAJOR, 4 MINOR. drive_mode=autopilot, so all were auto-backlogged (F39): `backlog-quality-findings.md` → `# m4-wp1-prompt-focus-and-burst-probe — 2026-12-16`, with one pointer in `backlog.md`.

### Strengths
- Several independent safety layers that each fail closed: greenlight first, the scratch-workspace guard before every Claudesk send, a whole-spec allow-list, and an intent validated before any of it is sent.
- The self-test checks the safety properties directly (exit 4 before any call, exit 3 with no `am start`, every `am start` after an AX read) and pins the two build-time failures (`singleTop`, the explicit live start).
- Log handling follows CLAUDE.md: `logcat -d` with phone-clock `-T` marks, here-string greps, no pipe into `grep -q`.
- The AX focus readback prints only counts, booleans and class names, with offline fixtures.
- The TextEdit helpers were consolidated into `lib-mac-focus.sh`; the pure seams (`ProbeChordSpec`, `paced`, `diff_burst.py` with `hid_shaped`) are unit-tested.

### Issues
**CRITICAL**
- (none)

**MAJOR**
- [app/src/debug/AndroidManifest.xml:15-18] `HidProbeActivity` is exported with no permission: any installed app could make the debug build type text, Return included, on the Mac → SURFACE-2026-12-16-QUALITY-EXPORTED-HID-PROBE-NO-PERMISSION (high)
- [ProbeChordSpec.kt:17-19] KDoc "the probe's only Return is the marker's" is false: the text path sends Return per newline → SURFACE-2026-12-16-QUALITY-PROBE-CHORDSPEC-ONLY-RETURN-DOC-FALSE

**MINOR**
- [drive-focus.sh:261-262] `newline`'s second marker doesn't re-check `focus=prompt`
- [test-verify-auto.sh:61] the speech-probe pin is a file list, not "everything but the HID probe"
- [test-drive-focus.sh:90] `seq()` shadows `/usr/bin/seq`
- [drive-focus.sh:207-213] the start-retry loop is duplicated in `dry` and `setup`

### Assessment
Well-built probe tooling with layered, fail-closed protection for the shared Mac and a self-test that checks the safety properties themselves. The main debt is on the app side: the debug activity trusts its caller (exported, no permission, types any text including newlines). That's acceptable for a one-off sitting, but should be fixed before WP4/WP5 reuse it or while the debug build stays installed.

### If you disagree
Mark a finding `[DISMISSED]` here before finalize archives this file.

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->
[SURFACED-2026-12-15] Phase 1 / P1.5 — `adb logcat -d` marks by line count skip new lines once a busy phone's ring buffer wraps (the first dry run failed every wait). drive-focus.sh marks by the phone's clock (`logcat -T`); `probes/m3wp4/drive-unlock.sh` still marks by line count → SURFACE-2026-12-15-DRIVE-UNLOCK-LINE-COUNT-LOG-MARKS.
[SURFACED-2026-12-15] Phase 1 / P1.1 — two Android launch facts, fixed in the probe and worth a CLAUDE.md line at finalize: (a) `am start` to a standard activity already in front only brings it forward and drops the new extras ("intent has been delivered to currently running top-most instance", no onNewIntent), so the probe is `singleTop`; (b) after `adb install -r` the Pixel relaunches the top activity without its extras (package-update flow), swallowing the first intent, so the probe starts the debug HID service only on an explicit `hidDryRun false` and the driver retries its first intent once.
[SURFACED-2026-12-15] Problem Statement / readback — `screencapture -x` fails without Screen Recording permission; Claudesk's AX tree (System Events, read-only, works with Claudesk in the background) gives the focused element and the Prompt editor's value length instead. Built as planned.
[SURFACED-2026-12-15] Phase 2 / sitting — four driver fixes from the live run, all offline after the Mac was released: (1) the workspace name is the tile's AXHelp; the title is "Switch to <name>" (fixed in-sitting, so the guard first refused scratch-a, safely); (2) CodeMirror's AX value: an empty editor is "\n" and one Return added 3 separators, so `newline`/`clear` now check relatively, with len ≤ 1 counting as empty; (3) `${t0}→` broke bash under `set -u` (a multibyte char read as part of the name); (4) TextEdit auto-corrects whole words with Substitutions off, so diff_burst.py reports PASS-AUTOCORRECT, but never for a word with one key lost or repeated.

## Retrospect
- **What changed in our understanding:**
  - The operator corrects dictation by **speaking the correction**, never by editing. So the phone-draft + Deliver design rested on a wrong assumption, and WP5 will reconsider streaming finished segments into the Prompt box (design prior `spoken-corrections-over-manual-edits`).
  - A Claudesk-side fix turned out cheap and fast (requested 2026-12-15, shipped in v0.11.3 the next morning). That beat a phone-side workaround that flashed a panel and couldn't cover remote workspaces.
- **Assumptions that held:**
  - After an agent key, a bare ⌘⇧O left focus in the CC pane (the control reproduced it).
  - Return in the Prompt editor is a newline.
  - Switching away and back re-fired the focus.
  - The ~1,700-character burst needed no pace at M2's timing.
- **Assumptions that were wrong:**
  - `screencapture -x` as the readback: there's no Screen Recording permission. The accessibility tree replaced it and was better, since it reads focus before anything is typed.
  - Workspace identity from the tile title: the name is in AXHelp; the title is "Switch to <name>".
  - CodeMirror's AX value counting lines 1:1.
  - TextEdit with Substitutions off typing text verbatim: it still auto-corrects words.
  - `am start` delivering extras to an activity already in front: it doesn't, so the probe is singleTop.
  - Line-count logcat marks surviving a busy phone's ring buffer: they don't.
  - Remote workspaces being untestable without a real host: a Docker ssh host on 127.0.0.1 works, once Alpine's `AllowTcpForwarding no` is lifted for Claudesk's hook socket.
- **Approach delta:**
  - Two sittings instead of one: 2026-12-15 settled ⌘⇧D,⌘⇧O; 2026-12-16 re-checked on Claudesk 0.11.3, so `focusPrompt()` is a bare ⌘⇧O.
  - The plan's state-A builder (the scratch tile's own agent key) couldn't fire Claudesk's visible-edge focus, so state A switched between two tiles instead.
  - One process slip: a `replace("")` corrupted the WIP (repaired in e51b73b; the memory rule was updated).
- **Closure (communicate):** Requester = operator — closure notice for self-record. **Feature complete:** M4 WP1 (Prompt focus + long HID text runs) has shipped. Delivering text into Claudesk's Prompt box needs only a bare ⌘⇧O first (Claudesk ≥ 0.11.3), Return is a newline, and long text needs no pace. The evidence is in `probes.md` §M4 WP1, and `probes/m4wp1/drive-focus.sh` re-runs the check under a greenlight.

## Refactor (F18, 2026-12-16)
All 6 review findings fixed: the debug probe activities require `android.permission.DUMP`; the `ProbeChordSpec` KDoc is corrected; `NEED_FOCUS=prompt` is checked on every marker/clear send; the speech-probe pin uses an exclusion list; `seq` → `ax_seq`; `probe_start` holds the start retry. Found while verifying: a debug activity on top of the debug task swallowed `am start` intents ("delivered to currently running top-most instance"), so `probe_am` now passes `-f 0x24000000` (CLEAR_TOP|SINGLE_TOP), pinned. Evidence: `verify-auto.sh` → OK (test-verify-auto 32/32 incl. the DUMP pin, shown failing on a violating manifest); `test-drive-focus.sh` 35/35; `test-check-probes.sh` 81/81 (176 s); phone dry run 15 ok; the built APK's manifest shows `android:permission=android.permission.DUMP` on both probe activities, and `am start` from adb still reaches both.
