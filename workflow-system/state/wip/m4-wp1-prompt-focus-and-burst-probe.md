---
drive_mode: autopilot
---

# Feature: M4 WP1 — Probe: Prompt focus and long HID text runs on the Mac

**Workflow:** feature
**State:** plan (complete)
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

- [ ] Phase 1: Probe tooling, built and checked without touching the Mac  <!-- status: in-progress -->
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
  - [ ] verify-auto  <!-- status: NOT-STARTED -->
  - [ ] verify-self  <!-- status: NOT-STARTED -->
  - [ ] verify-human  <!-- status: NOT-STARTED -->
  - [ ] verify-codify  <!-- status: NOT-STARTED -->

- [ ] Phase 2: The greenlit Mac sitting (~5 min) and the verdicts  <!-- status: NOT-STARTED; depends on Phase 1 -->
  **Observable outcomes:**
  - CLI (state-changing, **the operator's Mac: needs the greenlight for this sitting**, ~5 min: chords to Claudesk's scratch workspace, a marker in its Prompt editor, a corpus into a scratch TextEdit): for each starting state, A (CC terminal focused, Prompt in front; built with the scratch tile's agent key), B (Diff or Terminal in front) and C (Prompt editor already focused), plus D when a remote workspace exists, `drive-focus.sh focus` records each candidate's AX result (`prompt` / `terminal` / `other`). Where it reads `prompt`, the editor's value contains the marker. At least one candidate reads `prompt` in A, B and C, or the state with none is recorded by name.
  - CLI (state-changing, same sitting): `drive-focus.sh newline` → the Prompt editor's value has the marker on two lines, and the scratch CC session's transcript gained no turn (nothing was sent).
  - CLI (state-changing, same sitting): `drive-focus.sh burst` at the M2 timing → the burst diff prints PASS (0 dropped / doubled / swapped). If it prints FAIL, re-run at 10, 15, then 20 ms until PASS, and record the smallest clean pace.
  - CLI: `probes.md` has a §M4 WP1 section with the chosen `focusPrompt()` sequence and the states it covers, any uncovered state (with the Deliver copy it implies), the newline verdict, the burst diff and the pace constant. `bash probes/check-probes.sh` exits 0.
  - CLI: after the sitting, the scratch TextEdit documents are closed unsaved, the scratch Prompt draft is cleared (⌘A, ⌫ in the verified Prompt editor), the debug HID service is stopped (`hidDisconnect true`), and the release app is back in front with its link ready (logcat `ready`).
  **Alignment questions:**
  - (decision) If no candidate works from state A without a visible side effect (e.g. ⌘⇧D,⌘⇧O flashes the Diff panel for 150 ms): is a brief panel flash acceptable on every Deliver, or do you prefer Deliver's copy naming the assumption ("click into the Prompt panel first")? Asked only if it arises.
  - [ ] P2.1 Ask the operator for the greenlight: ~5 min, `scratch-a` center stage in Claudesk, its tile number, and a scratch CC session idle in it.  <!-- status: NOT-STARTED -->
  - [ ] P2.2 Run the focus matrix (most likely winner first in A, B, C; fall back to the other candidates only where it fails), then the newline check, then the burst (and pace retries if needed).  <!-- status: NOT-STARTED -->
  - [ ] P2.3 Clean up (TextEdit scratch closed, Prompt draft cleared, debug HID stopped, release app in front).  <!-- status: NOT-STARTED -->
  - [ ] P2.4 Record `probes.md` §M4 WP1. Fill in arch's `focusPrompt()` row only as "chosen by WP1: <sequence>" (WP3 and WP4 put the values into code, per WBS 1.4). Mark WP1 shipped in `wbs.md` at finalize.  <!-- status: NOT-STARTED -->
  - [ ] verify-auto  <!-- status: NOT-STARTED -->
  - [ ] verify-self  <!-- status: NOT-STARTED -->
  - [ ] verify-human  <!-- status: NOT-STARTED -->
  - [ ] verify-codify  <!-- status: NOT-STARTED -->

## Current Node
- **Path:** Feature > Phase 1 > verify-auto
- **Active scope:** Phase 1 verify-auto
- **Blocked:** Phase 2 waits on the operator's greenlight for a ~5 min Mac sitting (asked at P2.1, not before). **The phone's Bluetooth was off on 2026-12-15** (`bluetooth_on=0`, debug HID state `Error(BluetoothOff)`): the operator turns it on before the sitting.
- **Unvisited:** Phase 2
- **Open discoveries:** SURFACE-2026-12-15-DRIVE-UNLOCK-LINE-COUNT-LOG-MARKS (backlog)

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->
[SURFACED-2026-12-15] Phase 1 / P1.5 — `adb logcat -d` marks by line count skip new lines once a busy phone's ring buffer wraps (the first dry run failed every wait). drive-focus.sh marks by the phone's clock (`logcat -T`); `probes/m3wp4/drive-unlock.sh` still marks by line count → SURFACE-2026-12-15-DRIVE-UNLOCK-LINE-COUNT-LOG-MARKS.
[SURFACED-2026-12-15] Phase 1 / P1.1 — two Android launch facts, fixed in the probe and worth a CLAUDE.md line at finalize: (a) `am start` to a standard activity already in front only brings it forward and drops the new extras ("intent has been delivered to currently running top-most instance", no onNewIntent), so the probe is `singleTop`; (b) after `adb install -r` the Pixel relaunches the top activity without its extras (package-update flow), swallowing the first intent, so the probe starts the debug HID service only on an explicit `hidDryRun false` and the driver retries its first intent once.
[SURFACED-2026-12-15] Problem Statement / readback — `screencapture -x` fails without Screen Recording permission; Claudesk's AX tree (System Events, read-only, works with Claudesk in the background) gives the focused element and the Prompt editor's value length instead. Built as planned.
