---
workflow: task
state: close (complete)
completed: 2026-12-13
created: 2026-12-13
docs-only: false
drive_mode: autopilot
---

# Task: SecretRun's drop guard rests on a failed send, not a per-key check

**Workflow:** task
**State:** Completed 2026-12-13
**Created:** 2026-12-13

## Problem Statement
`SecretRun` checks `link.ready()` before each password key, but that check can never see a mid-run drop (the profile callbacks are posted to the HID thread the run is blocking), so the docs and a test describe a guard the device can't exercise; the real guard is `sendReport` returning false.

## Context
- Backlog: SURFACE-2026-12-12-QUALITY-LINK-CHECK-CANT-SEE-MIDRUN-DROP (`backlog-quality-findings.md` → `# m3-wp4-unlock-key — 2026-12-12`; pointer stub in `backlog.md` → "Code-quality findings — m3-wp4-unlock-key"). Must land before WP5's release build.
- `app/src/main/java/com/claudesk/companion/hid/SecretRun.kt` — `SecretLink.ready()` and the per-key check (line 76).
- `app/src/main/java/com/claudesk/companion/hid/HidService.kt` — `execSecret` KDoc (565), `secretLink.ready()` (576). Callbacks run via `executor = Executor { handler.post(it) }` (118), i.e. on the HID thread.
- `app/src/main/java/com/claudesk/companion/hid/HidItem.kt` — `Secret` KDoc ("checking the link before each"), `SecretResult.Dropped` KDoc.
- `app/src/test/java/com/claudesk/companion/hid/SecretRunTest.kt` — `FakeLink.ready()`/`downBeforeKey`, the `readyChecks` assertion, the "link down before key k" test.
- `workflow-system/product/arch.md` → Unlocker (line 216 "checks the link before each key", 220 the as-built note pointing at the backlog item).

**Decision (the two options the finding offers):** remove the check and reword, rather than a volatile flag written from a callback on a binder thread.
- Why: everything that changes `link.phase` or `host` mid-run (Pair a Mac, Forget, Disconnect, the profile callbacks) is posted to the same blocked HID thread, so it can't land mid-run. The one outside signal is the Bluetooth stack's own state. `BluetoothHidDevice.sendReport` returns false once the stack no longer has that device connected, and the stack tracks that on its own threads, not on ours. A callback-written flag would only repeat that signal one hop later, and it would break the service's thread-confinement rule (arch, `HidService` KDoc).
- The refusal *before* a run stays: `SecretRun.dispatch` refuses the whole secret when `LinkController` says the link isn't ready.

## Work Tree

- [x] T1 `SecretRun.kt`: drop `SecretLink.ready()` and the per-key check; KDoc says the run stops at the first failed send, which is what a drop looks like from the HID thread, and why a per-key check couldn't see more.
- [x] T2 `HidService.kt`: remove `secretLink.ready()`; reword `execSecret` / `secretLink` KDocs (refused up front if not ready; then stopped by the first failed `sendReport`).
- [x] T3 `HidItem.kt`: reword `Secret` and `SecretResult.Dropped` KDocs to match.
- [x] T4 `SecretRunTest.kt`: remove `ready()`/`downBeforeKey`/`readyChecks`; replace "link down before key k" with "a send failing at key k stops there: nothing more is sent after the failure" (asserts the exact report count and no further sleeps/sends).
- [x] T5 `arch.md` Unlocker: line 216 and the as-built "What stops a dropped run" bullet state the real guarantee (no backlog pointer).
- [x] T6 `./scripts/verify-auto.sh` green.

## Current Node
- **Path:** Task > close (complete)
- **Active scope:** none (archived)
- **Blocked:** none
- **Open discoveries:** none

## Verification Observable

**Observable:** With the per-key check gone, the device's `secretLink` still compiles, a run whose send fails at key k reports `Dropped(k-1… )` and sends nothing after the failure, and no code KDoc or arch line still claims a per-key link check.
**Verification command:** `zsh -lc './scripts/verify-auto.sh'` (full gate; compiles `HidService.secretLink` against the narrowed `SecretLink`), then `./gradlew testDebugUnitTest --tests com.claudesk.companion.hid.SecretRunTest --rerun-tasks`, then `grep -rn -i "before each key\|checked before each\|checking the link before\|fun ready()" app/src/main workflow-system/product/arch.md`
**Expected result:** gate prints `verify-auto: OK`; SecretRunTest `failures="0" errors="0"` with the new drop test present; the grep finds nothing (exit 1).
**Not agent-drivable:** a real mid-run Bluetooth drop needs a stored password, a biometric and a locked Mac (CLAUDE.md M3 rules: never test Unlock on the logged-in Mac). The device behaviour this rests on (`sendReport` false once the stack has dropped the device) is unchanged by this task; the next real exercise is WP5's acceptance unlock.

## Verification Result

**Status:** PASS
**Date:** 2026-12-13
**Evidence:** `verify-auto: OK` (BUILD SUCCESSFUL in 24s; manifest guard OK; input-safety pins OK). Rerun: `tests="11" skipped="0" failures="0" errors="0"`, including `a drop at key k (its press fails) stops there, reports k of N zeroed, and nothing follows the failure()`. Stale-claim grep: no output, `grep exit=1`.
**Notes:** The guard the code and docs describe is now the one the device actually has.

## Retrospect
- **What changed in our understanding:** Every write to `host`, `hid` and `link.phase` runs on the HID thread (the callbacks, Pair, Forget, Disconnect, teardown), so a password run sees a consistent snapshot of our own state for its whole length. The only live signal mid-run is the Bluetooth stack's answer to `sendReport`.
- **Assumptions that held:** Removing the check was safe, because `dispatch` already refuses a secret up front when the link isn't ready.
- **Assumptions that were wrong:** None in the code. The backlog stub had miscounted the MINORs (6 vs 7); fixed in the rewrite.
- **Approach delta:** The plan matched. The callback-written flag was rejected in the plan, and the reason is recorded in arch.md.

**Closure notice:** Requester = operator — closure notice for self-record. The WP4 review MAJOR is fixed: `SecretRun` no longer pretends to check the link per key, and the docs, arch.md and a new test pin "the first failed send stops the run, nothing after it". `./scripts/verify-auto.sh` is green.

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->
