---
workflow: task
state: close (complete)
completed: 2026-12-11
created: 2026-12-11
drive_mode: autopilot
docs-only: false
---

# Task: Share the adb focus guard and pin it on every script that injects input

**Workflow:** task
**State:** Completed (2026-12-11)
**Created:** 2026-12-11

## Problem Statement
`scripts/check-ime-bridge.sh` taps the phone without the focus guard and relaunches with force-stop, so injected input can reach another app (the 2026-12-09 incident class). The safety pins only scan `probes/m2wp2/drive-gboard.sh`, and only for the `sh input` prefix.

## Context
- Backlog: SURFACE-2026-12-09-QUALITY-IME-CHECK-UNGUARDED-TAPS (MAJOR, high) and SURFACE-2026-12-09-QUALITY-GUARD-PIN-PREFIX (MINOR), in `workflow-system/state/backlog-quality-findings.md`; the pointer stub is in `backlog.md` § "Code-quality findings — m2-wp2-ime-bridge-probe".
- `scripts/check-ime-bridge.sh:104-123`: force-stop + `am start -W`, then two unguarded `adb shell input tap`.
- `probes/m2wp2/drive-gboard.sh:57-64`: `guard()` (keyguard + `mCurrentFocus` must be `$pkg`, else exit 3); `:214` the clear-task relaunch `-f 0x10008000`.
- `probes/check-probes.sh:266-285` (m2wp2-p2): the driver-only pins: no text/key injection, no other activity, the guard-adjacency awk (only `sh input …`).
- `probes/test-check-probes.sh:154-159`: the driver pin self-tests (the line-154 sed matches the current `guard; sh input tap` text, so it has to change with the driver).
- `scripts/verify-auto.sh`: the gate (Gradle + the manifest guard); it doesn't run any device-script pin yet.
- CLAUDE.md → Verification: the injected-input rule ends "`scripts/check-ime-bridge.sh` doesn't guard yet"; Project Structure lists `scripts/`.
- Only two scripts send `adb shell input` today: `check-ime-bridge.sh` and `drive-gboard.sh` (grep, 2026-12-11).

## Design
_Act note (2026-12-11): a guard may also open a `{ … }` group or follow `then`/`do`/`else` (the fixture `tap() { guard "$pkg"; sh input tap …`). Any non-comment text that reads like an input command counts, even inside a message string: false alarms land on the safe side, so the two checkers word their messages to avoid it._
- **`scripts/lib-adb-guard.sh`** (sourced, bash 3.2): `guard <pkg>` (phone unlocked and `<pkg>`'s window focused, else print the focused window and `exit 3`; no input sent); `relaunch <pkg> [am args…]` (`am start -W -f 0x10008000 -n <pkg>/com.claudesk.companion.MainActivity …`, then wait up to ~5 s, read-only, for `<pkg>` to hold focus; non-zero if it never does). Every `adb shell` gets `</dev/null`.
- **`scripts/check-adb-input-safety.sh [root]`** (offline, no device): finds every non-test `*.sh` under `scripts/` and `probes/` that sends `input …` (comments ignored), and for each requires: no `input text|keyevent|keycombination|swipe|press|roll`; no `am force-stop`; no `am start` other than the app's MainActivity; every `input tap` / `input motionevent DOWN`, **whatever the prefix** (`sh`, `adb shell`, `adb -s X shell`), preceded on the same line by `guard …;` or on the previous non-blank line by `guard …`. Prints `file:line` per hit; exit 0/1/2.
- Wiring: `verify-auto.sh` runs it after the manifest guard; check-probes m2wp2-p2 delegates its driver pins to it (scratch root), so the probe check keeps the same coverage.
- `check-ime-bridge.sh` gains exit code 3 (aborted: another window had focus), the same as the driver.

## Work Tree

- [x] T1 Write `scripts/lib-adb-guard.sh` (`guard`, `relaunch`)
- [x] T2 `drive-gboard.sh`: source the lib, drop its own `guard()`, call `guard "$pkg"`, relaunch via `relaunch`
- [x] T3 `check-ime-bridge.sh`: source the lib, `relaunch` instead of force-stop + start, `guard "$pkg"` before each tap, document exit 3
- [x] T4 Write `scripts/check-adb-input-safety.sh` + `scripts/test-check-adb-input-safety.sh` (fixtures: real tree passes; unguarded `sh input tap`; unguarded `adb shell input tap` (the prefix MINOR); unguarded `motionevent DOWN`; guard on the previous line passes; text injection; force-stop; another activity; a commented-out tap is ignored; a test-*.sh fixture file is not scanned). The same self-test drives `guard` against a stub `adb` on PATH (canned `dumpsys window`): our window focused → 0; another app focused → exit 3; keyguard showing → exit 3; the stub records that no `input` call was made
- [x] T5 Wire it: `verify-auto.sh` step; check-probes m2wp2-p2 delegates to it; update `test-check-probes.sh` cases 154-159 for the new driver text
- [x] T6 Docs: CLAUDE.md (Verification rule: the lib + the check, drop "doesn't guard yet"; Project Structure `scripts/` list; the self-test command list)
- [x] T7 Run the checks
  - [x] T7a Offline: `bash probes/test-check-probes.sh` 67/67 (chains the new self-test 37/37, `test-check-ime-bridge.sh` 13/13, `test-verify-auto.sh` 26/26); `zsh -lc './scripts/verify-auto.sh'` OK, with the new step reporting 2 input-sending scripts checked (2026-12-11)
  - [x] T7b On the Pixel (unlocked, Gboard default): `scripts/check-ime-bridge.sh com.claudesk.companion.debug` passes (`relaunch` + `guard` on the real `dumpsys`), and `bash -c '. scripts/lib-adb-guard.sh; guard com.example.absent'` exits 3 (read-only: it sends nothing). Done at `/task-verify` (PASS 2026-12-11)

## Current Node
- **Path:** Task > close (complete)
- **Active scope:** none (archived)
- **Blocked:** none
- **Open discoveries:** none

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->

## Verification Observable

**Observable:** On the Pixel, the IME bridge check, now guarded and using clear-task, still passes end to end, and the shared `guard` aborts with exit 3 when the named package doesn't hold focus.
**Verification command:** `scripts/check-ime-bridge.sh com.claudesk.companion.debug; echo rc=$?`, then `bash -c '. scripts/lib-adb-guard.sh; guard com.example.absent; echo reached'; echo rc=$?` (read-only: dumpsys only)
**Expected result:** the first prints `OK` and `rc=0`; the second prints `ABORT: com.example.absent is not the focused window …`, no `reached`, and `rc=3`

## Verification Result

**Status:** PASS
**Date:** 2026-12-11
**Evidence:** `scripts/check-ime-bridge.sh com.claudesk.companion.debug` → `checked 11 IME line(s)` / `OK` / `rc=0`. `guard com.example.absent` → `ABORT: com.example.absent is not the focused window, or the phone is locked (mCurrentFocus=Window{… u0 com.claudesk.companion.debug/com.claudesk.companion.MainActivity}); no input sent`, no `reached`, `rc=3`.
**Notes:** The guarded, clear-task check still drives Gboard into our InputConnection on the real phone; the shared guard refuses a window it wasn't given and names the actual focus. Offline: T7a.

## Retrospect
- **What changed in our understanding:** A prefix-agnostic text scan can't tell an input command from a message string that mentions one, so the checker's own messages and check-probes' old pin tripped it. Kept on the safe side (false alarms, never misses) by rewording the messages rather than loosening the match.
- **Assumptions that held:** Only two scripts send input; the lib's `guard` keeps the driver's exact semantics (exit 3, keyguard + `mCurrentFocus`); a clear-task `relaunch` plus a read-only focus wait is enough for `check-ime-bridge.sh` on the real Pixel (PASS first run).
- **Assumptions that were wrong:** The same-line guard rule needed to accept a guard that opens a `{ … }` group (`tap() { guard "$pkg"; sh input tap`), which the old driver-only awk accepted only by accident, because that line carried `local xy; …` before it.
- **Approach delta:** As planned, plus: the gate's self-test now pins the new gate step; the lib's own `am start` is pinned too; the stub-adb tests also cover `relaunch` (clear-task args, no force-stop, focus timeout).

## Closure
Requester = operator — closure notice for self-record.
> **Closure notice:** Every script that taps the phone now goes through the shared `scripts/lib-adb-guard.sh` (`guard` before each tap or touch-down, clear-task `relaunch`, never force-stop), and `scripts/check-adb-input-safety.sh` pins that on all such scripts at every gate run. `scripts/check-ime-bridge.sh` is safe to run again, and passed on the Pixel 2026-12-11.
