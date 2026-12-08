---
drive_mode: autopilot
---

# Feature: WP1 probe: the Pixel as a Bluetooth keyboard and mouse (FileVault screen first)

**Workflow:** feature
**State:** Completed 2026-12-07 (ship 1d84a88; finalize archived)
**Created:** 2026-12-07
**WBS:** Milestone 1 → WP1 (`workflow-system/product/wbs.md`)

## Problem Statement
The whole product assumes the Pixel 8a can act as a Classic-Bluetooth HID keyboard + mouse for the Mac mini (macOS 27.2.1). The premise that matters most is the FileVault unlock screen after a cold boot: does the phone type there? The operator's travel keyboard already does on this Mac, and serves as the positive control on the same boot. Once logged in, the phone must type Claudesk's hotkeys and prompt text faithfully, reconnect after a reboot without re-pairing, and stay connected. This probe uses an **off-the-shelf** HID app (no code of ours) and records evidence and verdicts in `workflow-system/product/probes.md` §WP1. Its FileVault verdict decides whether WP2 (pre-boot SSH) runs at all. No product code is written. The only artifacts are probe notes, a text corpus, and small read-only helper scripts under `probes/wp1/`.

**Plan-level decisions** (each can be overridden at verify-human):
- **The real Mac password never goes through the third-party app.** At the FileVault screen the phone types a few throwaway characters (dots appear or not), they're cleared, and the operator **unlocks with the travel keyboard**. WBS 1.2(iii) allows either device; we pick the one that doesn't hand the password to an unaudited app. `[PRIOR: never-trade-mac-security-for-convenience]` agrees with common sense here (rule 2), and CLAUDE.md says never to put the real password in a probe.
- **The agent gets typed text back without UI scraping:** TextEdit in plain-text mode is saved to `tmp/` (gitignored). In Claudesk's Prompt panel the phone sends ⌘A ⌘C and the agent reads `pbpaste`. That also exercises two more chords.
- **Name hygiene is checked mechanically.** A helper reads the machine's real names at runtime (computer/host name, account, paired Bluetooth device names) and greps `probes.md` and `probes/` for them, so the real names never have to be written into the repo.
- **The reboot ends the agent's session.** Before the cold boot, the agent writes the step list to `probes/wp1/cold-boot-steps.md` and offers a session handoff. The result is recorded afterwards from what the operator reports.

## Work Tree

- [x] Phase 1: Pairing + FileVault cold-boot verdict (WBS 1.1, 1.2)  <!-- done 2026-12-07: control passes, phone passes → WP2 skipped -->
  **Observable outcomes:**
  - CLI: `probes/wp1/bt-snapshot.sh` (read-only wrapper over `system_profiler SPBluetoothDataType -json`) exits 0. After pairing, its output lists exactly one new device (vs. the pre-pairing baseline saved in `tmp/wp1-bt-baseline.json`) with HID keyboard and/or pointer minor type, state Connected. The printed name is redacted to `<pixel>`.
    _[Corrected 2026-12-07, verify-self: the plan assumed macOS would show a keyboard/pointer **minor type** and a steady **Connected** state. macOS actually reports minor type `Mobile Phone`, and the link is **on demand** (it connects when the phone sends input, ~1 s, and idles to not_connected). The script prints `<new-device>` with no name at all, which is stricter than `<pixel>`. The substantive check is now: while the phone app is sending, `ioreg -r -c IOHIDDevice` shows one Bluetooth-transport device with usage pairs (1,6) keyboard and (1,2) mouse, and `bt-snapshot.sh` shows it connected.]_
  - CLI: `probes/check-probes.sh` exits 0. `workflow-system/product/probes.md` exists, with a `## WP1` section holding the subsections `Pairing`, `FileVault screen`, `Lock screen after sleep`, and the app's identity (package id + requested permissions). The machine's real computer name, LocalHostName, account name and paired Bluetooth device names appear nowhere in `probes.md` or `probes/` (exit 1 names the file:line, never the value).
  - CLI: `probes/wp1/cold-boot-steps.md` exists and contains the control (i), subject (ii) and unlock (iii) steps, the "unlock with the travel keyboard" instruction, and a results table with blank cells for: control dots y/n, phone dots y/n, phone shown connected y/n, seconds from power-on to phone usable.
  - CLI: after the operator reports back, the `FileVault screen` subsection of `probes.md` holds one of the three WBS verdicts verbatim (`control passes, phone passes` / `control passes, phone fails` / `control fails`) and an explicit WP2 consequence line (`WP2: skipped` or `WP2: required`).
  **Alignment questions:**
  - The cold-boot result itself: only the operator sees the FileVault screen. Did dots appear for the travel keyboard and for the phone, and how many seconds after power-on was the phone usable? (The agent records it; the operator's report is the evidence.)
  - (decision) Unlocking with the travel keyboard so the real password never passes through the third-party app. Still what you want, or will you accept one phone-typed unlock to test it end to end?
  - (decision) If the Pixel lacks the HID-device role, wait for the OnePlus, or record "no-go on Pixel 8a" and move on?
  - [x] P1.1 Capture the pre-pairing Bluetooth baseline (`tmp/wp1-bt-baseline.json`). Write `probes/wp1/bt-snapshot.sh` (read-only, redacts names) and `probes/check-probes.sh` (section + name-hygiene check, reading real names at runtime).  <!-- done 2026-12-07: baseline saved (4 known devices, none connected); bt-snapshot.sh + check-probes.sh pass shellcheck; hygiene check verified against a planted leak -->
  - [x] P1.2 Create `workflow-system/product/probes.md` (frontmatter `stage: probes`, `state: in-progress`) with a `## Environment` stub and the `## WP1` skeleton (all subsections, blank tables).  <!-- done 2026-12-07 -->
  - [x] P1.3 Operator installs the off-the-shelf HID app (chosen by quick-research 2026-12-07: **Bluetooth Remote**, `io.github.jqssun.btremote`, F-Droid, GPL-3.0, no `INTERNET`, lists macOS as a host; fallback `io.appground.blek` (Play Store, has ads/trackers, never type a password through it)), and pairs it with the Mac (Mac: System Settings → Bluetooth; Pixel: app → add device). The agent confirms pairing with `bt-snapshot.sh` against the baseline and records the pairing steps, any code prompt, the app package and its permissions. If the HID role is missing, record it and stop the phase (alignment decision above).  <!-- done 2026-12-07: Mac-initiated pairing; HID role yes (keyboard+mouse+consumer usages); minor type 'Mobile Phone'; app has NO ⌘ key → Phase 2 risk -->
  - [x] P1.4 Quick logged-in sanity check before the reboot: the phone types `hello` into a TextEdit doc saved to `tmp/wp1-sanity.txt`, and the agent reads it back. This makes sure a FileVault failure isn't really a basic pairing failure.  <!-- done 2026-12-07: 'Hello world 123' exact bar IME auto-cap; touchpad works; earlier repeated chars noted for WP1.4 -->
  - [x] P1.5 Write `probes/wp1/cold-boot-steps.md` (control → subject → clear → unlock with the travel keyboard; results table; also "lock screen after sleep: wake, type from the phone, dots y/n"). Offer a `/session-handoff` before the operator reboots.  <!-- done 2026-12-07: steps opened for the operator; handoff declined (operator used /resume) -->
  - [x] P1.6 After the reboot: record the operator's results, the travel keyboard's make/model (no device names), the lock-screen-after-sleep result, the verdict line and the WP2 consequence in `probes.md` §WP1.  <!-- done 2026-12-07: control passes, phone passes → WP2 skipped; lock screen pass (~1 s reconnect lag); unlock device + timing to confirm at verify-human -->
  - [x] verify-auto  <!-- done 2026-12-07 -->
    — evidence: `shellcheck probes/check-probes.sh probes/wp1/bt-snapshot.sh` → exit 0, no findings
    — evidence: `bash -n` on both scripts → exit 0
    — evidence: `probes/check-probes.sh --complete wp1-p1` → exit 0, "checked 9 runtime names … OK"
    — evidence: usage errors → `bt-snapshot.sh /nonexistent` exit 2; `check-probes.sh --bogus` exit 2
    — evidence: `git check-ignore tmp/wp1-bt-baseline.json` → ignored (baseline + sanity files stay out of git)
  - [x] verify-self  <!-- done 2026-12-07 (runner subagent); 3/4 outcomes PASS, outcome 1 partial (plan-assumption error, live part needs the operator) -->
    - [x] O1 bt-snapshot: one new device, redacted  <!-- closed at verify-human.3 with live capture -->
      — evidence: `probes/wp1/bt-snapshot.sh tmp/wp1-bt-baseline.json` → exit 0; exactly 1 new device "<new-device> not_connected … Mobile Phone"; baseline 4 unchanged; no names printed. Minor-type/Connected clauses: plan assumption wrong (see corrected outcome). Live HID usages: `ioreg` shows 0 Bluetooth HID devices while idle; build-time capture (phone active) showed (12,1),(1,6),(1,2),(1,1), vendor 0x00E0
    - [x] O2 check-probes  — evidence: `probes/check-probes.sh` → exit 0, "checked 9 runtime names … OK"; WP1 has App (package id + permissions), Pairing, FileVault screen, Lock screen after sleep. Note: the stock model name is allow-listed in `probes/.hygiene-allow`
    - [x] O3 cold-boot-steps.md  — evidence: `cat -n probes/wp1/cold-boot-steps.md` → steps (i)/(ii)/(iii), "unlock with the travel keyboard" (l.5), blank result cells (l.35–38)
    - [x] O4 verdict lines  — evidence: `probes/check-probes.sh --complete wp1-p1` → exit 0; probes.md:60 "control passes, phone passes", :61 "WP2: skipped"
    - [x] align: cold-boot result — evidence: probes.md:47–56, 63–72 (operator report); `sysctl kern.boottime` → 19:54:43 today (cold boot confirmed)
    - [x] align: unlock device (decision) — evidence: plan + steps say travel keyboard; probes.md:54 unconfirmed; probes.md:58 says phone typing of the password "works but is fiddly", so it may have been typed through the app
    - [x] align: no HID role (decision) — evidence: moot; HID role present (vendor 0x00E0)
  - [x] verify-human  <!-- done 2026-12-07 (F13) -->
    - [x] P1.verify-human.1: confirm the recorded cold-boot table — operator: accurate; app showed connected at FileVault (recorded)
    - [x] P1.verify-human.2: (decision) real password typed on the K380; phone typed only a same-shaped throwaway string → plan stance held (no secret through the third-party app)
    - [x] P1.verify-human.3: operator OK'd + dragged the touchpad — evidence: watcher → LINK UP 20:04:35; ioreg vendor 0x00E0 product 0x410F usages [(12,1),(1,6),(1,2),(1,1)] descLen 121; bt-snapshot → '<new-device> connected … Mobile Phone'
  - [x] verify-codify  <!-- done 2026-12-07 -->
    Test scope: full — suite not long (no runtime data; whole probe suite runs in seconds)
    — evidence: `probes/completed-phases` lists `wp1-p1`; `probes/check-probes.sh` now enforces it by default (+ live-HID-capture and unlock-device rows) → exit 0
    — evidence: new `probes/test-check-probes.sh` (scratch copy, never touches the repo) → 7 passed, 0 failed: real notes pass; planted name caught at file:line without printing it; <placeholder> allowed; dropped verdict caught; bad phase id → exit 2
    — evidence: `shellcheck probes/*.sh probes/wp1/*.sh` → exit 0

- [x] Phase 2: Logged-in fidelity: Claudesk hotkeys + text corpus (WBS 1.3, 1.4)  <!-- done 2026-12-07: ASCII faithful; non-ASCII not deliverable via HID app; hotkeys by equivalence → WP4.4 -->
  **Relevance check (before Phase 2):**
  - Requester still needs this: yes. WP1.3/1.4 test whether the Mac and Claudesk accept HID chords and text from a phone, which M2–M4 rely on
  - Requirements unchanged: yes
  - Solution still feasible: yes. Risk: the app lacks ⌘; the fallback app covers it
  - No superior alternative discovered: yes. WP4.4 (our own HID code) needs WP3 first
  **Verdict:** proceed
  **Observable outcomes:**
  - [x] App has no ⌘ key (found in P1.3) — operator confirmed 2026-12-07: no Win/Meta/Super/⊞ either → P2.4 (hotkeys) runs on the fallback app `io.appground.blek`; P2.3 text stays on Bluetooth Remote
  - CLI: `probes/wp1/corpus.txt` exists and contains the WBS 1.4 corpus. Each class sits on its own line with a class tag: letters, digits, every printable ASCII symbol in the WBS list, a 3-line block, and the non-ASCII sample `é — “” 🙂`.
  - CLI (state-changing, `tmp/` only): `probes/wp1/diff-corpus.sh probes/wp1/corpus.txt tmp/wp1-textedit.txt` exits 0 and prints a per-class PASS/FAIL table plus the exact differing characters. The same holds for `tmp/wp1-prompt.txt` (the Prompt-panel text, captured by the agent with `pbpaste > tmp/wp1-prompt.txt` after the phone sends ⌘A ⌘C).
  - CLI: before the typing run, `defaults read -g NSAutomaticQuoteSubstitutionEnabled` / `NSAutomaticDashSubstitutionEnabled` and TextEdit's `SmartQuotes`/`SmartDashes` are read (read-only) and recorded, so substitution artifacts are attributed to macOS and not to HID. The agent does not change them; disabling them is the operator's call.
  - CLI: `probes.md` §WP1 `Hotkeys` holds a table with one row per chord (⌘⇧1 … ⌘⇧9, ⌘⇧O, ⌘↵, ⌘A, ⌘C, ↑ ↓ ← →, Enter, Esc) and per context (workspace picker, CC `AskUserQuestion` menu, Prompt panel). Every row has PASS/FAIL/N-A, and the ⌘⇧O row states explicitly whether the editor gets **focus**. `probes/check-probes.sh` exits 0.
  - CLI: every hotkey FAIL row has a `screencapture` file under `tmp/wp1-shots/` taken by the agent at the moment of the test (gitignored; referenced by filename only).
  **Alignment questions:**
  - Claudesk's reaction to each chord happens on the Mac screen, in the scratch workspace (`../claudesk-scratch/`). Does what you saw match the hotkey table the agent recorded? (The agent takes screenshots; the operator's eyes are the ground truth for things like "editor focused".)
  - (decision) If ⌘⇧O switches tabs but doesn't focus the editor: is that a Milestone 4 blocker (send a Claudesk `feature-request` at M5), or is it acceptable to work around it with an extra click/Tab chord?
  - [x] P2.1 Write `probes/wp1/corpus.txt` and `probes/wp1/diff-corpus.sh` (pure: two files in, per-class table out; non-zero only on usage error).  <!-- done 2026-12-07: shellcheck clean; identical → all PASS; simulated dup/auto-cap/smart-quote/dropped-emoji all detected; usage → exit 2 -->
  - [x] P2.2 Record the macOS and TextEdit substitution settings (read-only) in §WP1.  <!-- done 2026-12-07: auto-cap on, period-substitution on, smart quotes/dashes/spelling at default (on) -->
  - [x] P2.3 Text fidelity: the operator types the corpus from the phone into (a) a plain-text TextEdit doc saved as `tmp/wp1-textedit.txt` and (b) Claudesk's Prompt panel in the scratch workspace, ending with ⌘A ⌘C. The agent captures, diffs and records the results, and notes any editor auto-pairing.  <!-- done 2026-12-07: (a) TextEdit: ASCII all exact bar macOS auto-cap; non-ASCII not offered / emoji dropped. (b) Prompt panel: SKIPPED by operator decision; auto-pairing ruled out from Claudesk source (basicSetup=false, no closeBrackets, pinned by its test) -->
  - [x] P2.4 Hotkeys: in the scratch workspace (a CC session there asks a throwaway `AskUserQuestion` for the menu test; never a real project's session), the operator sends each chord from the phone while the agent takes screenshots and fills in the table.  <!-- closed 2026-12-07 by operator decision: not run from the phone (app lacks ⌘); recorded by HID equivalence; ⌘⇧O focus from source (autoFocus on panelFront); phone-side chords moved to WBS WP4.4 -->
  - [x] verify-auto  <!-- done 2026-12-07 -->
    — evidence: `shellcheck probes/wp1/diff-corpus.sh` → exit 0
    — evidence: `diff-corpus.sh corpus corpus` → "overall PASS" (self-diff)
    — evidence: `diff-corpus.sh corpus tmp/wp1-textedit.txt` → digits/symbols-1/symbols-2 PASS; letters/multi-line FAIL (first-letter caps, tagged substitution?); non-ascii FAIL (missing), matching probes.md
    — evidence: `check-probes.sh --complete wp1-p2` → exit 0; `test-check-probes.sh` → 7 passed, 0 failed
    — evidence: `grep` wbs.md WP4.4 → the deferred chord line is present (1 hit)
  - [x] verify-self  <!-- done 2026-12-07 (runner subagent): 0 BLOCKING; 2 FAILED-cosmetic; 1 UNVERIFIED (operator skip) -->
    - [ ] O1 corpus  <!-- status: FAILED-cosmetic: no inline class tags; classes by line position in diff-corpus.sh CLASSES (guarded) -->
      — evidence: code-point dump → line 8 U+00E9 U+2014 U+201C U+201D U+1F642; all 32 WBS symbols present ("missing: []"); CLASSES 8 entries for 8 lines
    - [ ] O2 diffs  <!-- status: UNVERIFIED: undrivable — Prompt-panel run skipped by operator decision (tmp/wp1-prompt.txt absent) -->
      — evidence: TextEdit half: `diff-corpus.sh corpus tmp/wp1-textedit.txt` → exit 0; digits/symbols PASS; letters/multi-line first-letter caps (tagged substitution?); non-ascii MISSING. Auto-pairing risk ruled out from ../claudesk source (PromptPanel.tsx:419 basicSetup={false}; no closeBrackets; pinned by promptExtensions.test.ts:226)
    - [x] O3 substitution settings  — evidence: `defaults read -g` → quote/dash unset (default on), auto-cap 1, period-subst 1; TextEdit domain absent; matches probes.md
    - [ ] O4 hotkey table  <!-- status: FAILED-cosmetic: 2 rows (all chords N/A in one row; ⌘⇧O focus row cites source instead of PASS/FAIL/N-A), per operator's equivalence decision -->
      — evidence: probes.md §Hotkeys; `check-probes.sh` + `--complete wp1-p2` → exit 0
    - [x] O5 screenshots  — evidence: no FAIL rows → none required; tmp/wp1-shots absent (consistent)
    - [x] align: hotkey table vs screen — evidence: none to judge (no chords sent from the phone, by decision); deferred to WBS WP4.4 (wbs.md:110)
    - [x] align: (decision) ⌘⇧O no-focus → M4 blocker? — evidence: premise not observed; source says it autofocuses (PromptPanel.tsx:420–422), medium confidence; WP4.4 tests it
  - [x] verify-human  <!-- done 2026-12-07 (F13) -->
    - [x] P2.verify-human.1: (decision) accept Phase 2 as recorded: corpus classes by position (cosmetic), 2-row N/A hotkey table (cosmetic), Prompt-panel gap (operator skip, already decided); and ⌘⇧O-no-focus decision deferred to WP4.4, when it can be seen — operator: yes
  - [x] verify-codify  <!-- done 2026-12-07 -->
    Test scope: full — suite not long (no runtime data; whole probe suite runs in seconds)
    — evidence: `probes/completed-phases` += `wp1-p2` → `check-probes.sh` enforces Phase 2 verdict lines by default
    — evidence: `probes/test-check-probes.sh` → 12 passed, 0 failed (new: diff identical → PASS; doubled key caught; smart quote tagged substitution; missing line reported; usage → exit 2)
    — evidence: `shellcheck probes/*.sh probes/wp1/*.sh` → exit 0

- [x] Phase 3: Reconnect, soak, pointer baseline (WBS 1.5, 1.6, 1.7)  <!-- done 2026-12-07: reconnect go (from Phase 1); soak + pointer deferred to M2 -->
  **Relevance check (before Phase 3):**
  - Requester still needs this: partly. 1.5 reconnect: already answered by the Phase 1 cold boot (the phone typed at FileVault with no re-pair; ~1 s wake at the lock screen). 1.7 pointer feel: still wanted, ~2 min, operator-only
  - Requirements unchanged: **no.** The 1.6 soak assumed a steady connected link and counts disconnects/hour, but Phase 1 showed the link is **on demand** (it idles to not_connected and wakes in ~1 s on input), so an idle disconnect is normal behaviour, not a failure. The question that matters ("does it wake reliably when I type?") is better asked of our own `HidService` in M2, where reconnect handling is built
  - Solution still feasible: yes
  - No superior alternative discovered: **no.** Soak the M2 app instead (same hour, measures the code that ships)
  **Verdict:** pause-and-reassess → operator chose "Close WP1 now" (2026-12-07): reconnect from the Phase 1 evidence, soak + pointer deferred to M2 (backlog SURFACE-2026-12-07-M2-HID-SOAK-AND-POINTER-BASELINE)
  **Observable outcomes:**
  - CLI: `probes/wp1/soak-count.sh <minutes>` (read-only `log stream --predicate 'subsystem == "com.apple.bluetooth"'`, filtered to the phone's address) runs for the given duration, writes `tmp/wp1-soak.log`, and prints `disconnects=<N> reconnects=<M> minutes=<T>`. A 1-minute dry run exits 0 before the real 60-minute run.
  - CLI: `probes.md` §WP1 `Soak` holds the 60-minute numbers and the disconnects/hour figure. `Reconnect` records reconnect y/n without re-pairing, the seconds until the phone typed after a hand login, and whether the operator had to touch the phone app. `Pointer baseline` holds a bullet list of what felt wrong, tagged as M2 input (not pass/fail).
  - CLI: `probes/check-probes.sh` exits 0, and §WP1 has a one-line verdict (go / no-go / workaround) for each WBS 1.x item.
  **Alignment questions:**
  - Reconnect after a reboot is operator-run (another host reboot). Did the phone come back as a keyboard on its own, and after how long? (The agent records it.)
  - Pointer baseline: what felt wrong with the off-the-shelf touchpad? Only you can judge feel.
  - [x] P3.1 Write `probes/wp1/soak-count.sh` and dry-run it for 1 minute.  <!-- dropped 2026-12-07 by operator decision: soak deferred to M2 -->
  - [x] P3.2 Soak: 60 minutes connected, with occasional typing by the operator. Run in the background (`run_in_background`), then record the numbers.  <!-- dropped 2026-12-07: deferred to M2 (backlog) -->
  - [x] P3.3 Reconnect: append the steps to `probes/wp1/cold-boot-steps.md` (reboot, log in by hand, time until the phone types). Offer a handoff, then record the operator's result.  <!-- done 2026-12-07 from Phase 1 cold-boot evidence (no re-pair; on-demand ~1 s wake); no extra reboot -->
  - [x] P3.4 Pointer baseline: the operator uses the app's touchpad for a few minutes, and the agent records their notes.  <!-- dropped 2026-12-07: deferred to M2 (backlog) -->
  - [x] P3.5 Write the §WP1 per-item verdict lines and the WP1 summary verdict.  <!-- done 2026-12-07: per-item verdicts + WP1 verdict: go -->
  - [x] verify-auto  <!-- done 2026-12-07 -->
    — evidence: `shellcheck probes/check-probes.sh` → exit 0
    — evidence: `check-probes.sh --complete wp1-p3` → exit 0 (Reconnect verdict go; Soak deferred to M2; WP1 verdict go)
    — evidence: `test-check-probes.sh` → 12 passed, 0 failed
    — evidence: backlog.md has SURFACE-2026-12-07-M2-HID-SOAK-AND-POINTER-BASELINE (1 hit)
  - [x] verify-self  <!-- done 2026-12-07 (runner subagent): 0 BLOCKING; 2 FAILED-cosmetic (N/A by decision + one unrecorded reconnect detail) -->
    - [ ] O1 soak-count.sh  <!-- status: FAILED-cosmetic: N/A by the operator's "Close WP1 now"; script/log absent as expected; deferral recorded in 4 places -->
      — evidence: `ls probes/wp1/soak-count.sh tmp/wp1-soak.log` → absent; WIP deviation + relevance check; backlog SURFACE-2026-12-07-M2-HID-SOAK-AND-POINTER-BASELINE (open)
    - [ ] O2 Soak/Reconnect/Pointer sections  <!-- status: FAILED-cosmetic: soak numbers + pointer list deferred (recorded); Reconnect doesn't say whether the operator had to touch the app; power-on timing not measured -->
      — evidence: probes.md:114–129; supporting :51–56, :67–72, :37 (first-connect gotcha)
    - [x] O3 check-probes + verdict lines  — evidence: `check-probes.sh` and `--complete wp1-p3` → exit 0; `test-check-probes.sh` → 12 passed; probes.md:133–141 one line per WBS 1.1–1.7 + "WP1 verdict: go"
    - [x] align: reconnect after reboot — evidence: Phase 1 cold boot only (no re-pair, app connected; timing unmeasured; post-login ~1 s wake); "had to touch the app?" unrecorded
    - [x] align: pointer feel — evidence: none (deferred to M2); touchpad moves pointer; mouse usage (1,2)
  - [x] verify-human  <!-- done 2026-12-07 (F13) -->
    - [x] P3.verify-human.1: at the cold boot, did the phone reconnect on its own or did you tap the app first? + accept the Phase 3 deferral wording (soak/pointer N/A; power-on timing unmeasured) — operator: "don't remember" → recorded as unknown in probes.md §Reconnect; deferral wording accepted
  - [x] verify-codify  <!-- done 2026-12-07 -->
    Test scope: full — last phase
    — evidence: `probes/completed-phases` += `wp1-p3` → default `check-probes.sh` enforces all three phases → exit 0, OK
    — evidence: `probes/test-check-probes.sh` → 12 passed, 0 failed; `shellcheck probes/*.sh probes/wp1/*.sh` → exit 0

**verify-auto for this feature:** `scripts/verify-auto.sh` doesn't exist until Milestone 2. Until then, verify-auto here = `shellcheck probes/**/*.sh` (if shellcheck is installed; otherwise `bash -n`) plus `probes/check-probes.sh`.
**verify-codify for this feature:** there is no product code to codify. Codify = `probes/check-probes.sh` pins each completed phase's sections and verdict lines, so a later edit can't silently drop evidence.

## Retrospect
- **What changed in our understanding:** The phone types at the FileVault screen, so research's forum-based worry didn't apply to this Mac, and the travel-keyboard control made the result unambiguous. Bluetooth HID is now D1's leading path and the SSH probe (and Remote Login) is unnecessary. macOS treats the phone as an **on-demand** HID link (idles off, wakes in ~1 s) with minor type "Mobile Phone", not a steady "Keyboard". A plain HID keyboard app can't deliver non-ASCII (`é — “”` not offered; emoji silently dropped), which is a concrete requirement for M2's `KeyMapper`/`TypeResult`.
- **Assumptions that held:** pairing works with no Mac software; printable ASCII arrives faithfully; Claudesk's Prompt editor doesn't auto-pair (confirmed from its source); the cold boot is operator-run and the result is recorded afterwards.
- **Assumptions that were wrong:** the plan expected a keyboard minor type and a steady Connected state (corrected at verify-self); expected the off-the-shelf app to have ⌘ (it didn't, so hotkeys were recorded by equivalence and moved to WP4.4); expected a 1-hour disconnect soak to be meaningful (it isn't for an on-demand link, so it was deferred to M2's own `HidService`); expected first-letter differences to be HID loss (they were macOS auto-capitalisation).
- **Approach delta:** the operator trimmed the phone-side work three times for time (Prompt-panel corpus, second-app hotkeys, soak/pointer), each replaced by cheaper evidence (Claudesk source, HID equivalence, Phase 1 cold-boot data) and recorded as a dated deviation. The hygiene check grew placeholder stripping, a stock-name allow-list and a `completed-phases` ratchet; the code-quality review flagged its scope as narrower than the convention (backlogged).

## Closure
> **Feature complete:** WP1 (Pixel 8a as a Bluetooth keyboard + mouse) is done: verdict **go**. The phone types at the Mac's FileVault screen after a cold boot, so the SSH unlock probe is skipped and Remote Login stays off. Evidence: `workflow-system/product/probes.md` §WP1; `probes/check-probes.sh` re-checks it.

Requester = operator — closure notice for self-record.

## Code-Quality Review

### Code-Quality Review — wp1-phone-bt-keyboard-probe (2026-12-07, ship 1d84a88, drive_mode=autopilot)

**Strengths:** name-hygiene design (runtime names, file:line-only reporting, ENVIRON-passed needle, line-text-only match, self-tested non-printing); `completed-phases` ratchet; self-test on a scratch copy (mktemp + trap + `${scratch:?}`); bash-3.2 care (empty-array expansion under `set -u`, `--` before patterns, whitespace-excluding placeholder strip); `diff-corpus` code-point output, CLASSES/line-count guard, `python3 -I`.

**CRITICAL:** none

**MAJOR**
- [probes/check-probes.sh:110-112] The hygiene scan covers only probes.md + probes/; the WIP/archive, backlog and commit messages (where raw command output lands) aren't scanned. They're clean today (reviewer counted matches without printing). → backlog SURFACE-2026-12-07-QUALITY-HYGIENE-SCAN-SCOPE

**MINOR**
- [probes/check-probes.sh:93-100] Fails open when name sources (jq/system_profiler/tailscale) fail; only the "checked N names" count hints at it. → backlog
- [probes/check-probes.sh:98-100] Tailscale: Self.HostName only, not the tailnet suffix or peers (matters from M7). → backlog
- [probes/wp1/diff-corpus.sh:48-55] `substitution?` tag ignores insert/delete opcodes, so it can hide a doubled key on a line that also has a smart quote; the case-flip rule isn't anchored to line start. → backlog
- [probes/check-probes.sh:32] `--complete` with no argument exits 1 (check-failed), not 2 (usage). → backlog
- [probes/wp1/bt-snapshot.sh:14-17,39] A malformed baseline is silently treated as empty (every device shows as "new"); a missing address prints `XX:XX:XX:XX::`. → backlog
- [WIP Current Node] Stale "Open discoveries" pointer. **[RESOLVED in place 2026-12-07]**: Current Node rewritten before finalize.

**Assessment:** well built for throwaway M1 probe helpers; the hygiene guard is deliberately designed and self-tested. Its main debt is coverage that is narrower than the convention, and failing open on name sources. Cheap fixes that matter as it becomes the standing gate for WP3/WP4. The `diff-corpus` mis-tag should be fixed before reuse for M2 `KeyMapper`/`TypeResult` validation. Net: adds useful infrastructure, not debt.

**If you disagree:** mark a finding `[DISMISSED]` here before finalize archives this file.

## Current Node
- **Path:** Feature > complete (archived)
- **Active scope:** none
- **Blocked:** none
- **Unvisited:** none
- **Open discoveries:** none (⌘-key gap settled in Phase 2: hotkeys by equivalence, phone-side test moved to WBS WP4.4; soak + pointer → backlog SURFACE-2026-12-07-M2-HID-SOAK-AND-POINTER-BASELINE)

## Discoveries
[PLAN-CORRECTION-2026-12-07] Phase 1 O1: outcome assumed a keyboard minor type and a steady Connected state; macOS reports 'Mobile Phone' and an on-demand link. Corrected in place (dated); the substantive HID check moves to a live ioreg capture at verify-human.
[DEVIATION-2026-12-07] P2.3(b) Prompt-panel corpus run skipped by operator decision; replaced by source evidence for the auto-pairing risk. Outcome 2's `tmp/wp1-prompt.txt` diff will be UNVERIFIED: operator-skipped.
[DEVIATION-2026-12-07] P2.4 hotkeys not run from the phone (operator: not worth a second app); recorded by HID equivalence + Claudesk source; phone-side ⌘⇧O/⌘↵ added to WBS WP4.4. Outcomes 4–5 (hotkey table PASS/FAIL per row, screenshots) are N/A by decision.
[DEVIATION-2026-12-07] P2.1 corpus has no inline class tags (the operator types it verbatim); classes are assigned by line position in diff-corpus.sh's CLASSES list, with a count guard.
[DEVIATION-2026-12-07] Phase 3: soak (1.6) and pointer baseline (1.7) deferred to M2 by operator decision; reconnect (1.5) recorded from Phase 1 evidence. check-probes' soak needle now accepts an explicit 'deferred to M2'. Outcome 1 (soak-count.sh) and the 60-min numbers are N/A.
[SURFACED-2026-12-07] Phase 3 → product:wbs (M2): HID soak + pointer baseline → backlog SURFACE-2026-12-07-M2-HID-SOAK-AND-POINTER-BASELINE
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->
