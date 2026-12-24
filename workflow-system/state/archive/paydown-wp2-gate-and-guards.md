---
workflow: task
state: close (completed 2026-12-24)
created: 2026-12-24
docs-only: false
drive_mode: autopilot
---

# Task: Paydown WP2 — the gate and its guards

**Workflow:** task
**State:** close (completed 2026-12-24)
**Created:** 2026-12-24

## Problem Statement
`verify-auto.sh` doesn't run its own guards' self-tests, nothing enforces the `| grep -q` rule, and the safe-area guard has blind spots, so a weakened guard could go unnoticed day to day.

## Context
- `workflow-system/product/paydown-2026-12-wbs.md` → WP2; finding bodies in the two backlog files
- `scripts/verify-auto.sh`, `scripts/test-*.sh`, `scripts/check-ui-safe-area.sh`, `probes/test-check-probes.sh`

## Work Tree

- [x] T1 Split `test-check-adb-input-safety.sh` into groups run side by side; same cases, same count
- [x] T2 `check-early-exit-pipes.sh` + self-test; fix every site
- [x] T3 Safe-area guard: side insets, checkable nodes, exit contract; fixtures
- [x] T4 `fresh()` clears dot entries
- [x] T5 The gate runs `scripts/test-*.sh` side by side and the new check; pinned in `test-verify-auto.sh`
- [x] T6 Docs: CLAUDE.md gate line, `runtimes.md`

## Current Node
- **Path:** Task > closed
- **Active scope:** all complete
- **Blocked:** none
- **Open discoveries:** none

## Discoveries

## Verification Observable

**Observable:** weakening any of three guards in a scratch copy makes the gate's self-test step fail, and the full gate and guard suite pass on the real tree.
**Verification command:** `scripts/run-self-tests.sh` in mutated copies; `./scripts/verify-auto.sh`; `bash probes/test-check-probes.sh`
**Expected result:** exit 1 naming the guard's test for each mutation; exit 0 for both real runs

## Verification Result

**Status:** PASS
**Date:** 2026-12-24
**Evidence:** mutations of the input-safety, early-exit-pipe and safe-area guards each failed on their own test; `verify-auto: OK`; `108 passed, 0 failed in 114s`. The split self-test has the same 104 cases as the version before it (diffed).

## Retrospect
- **What changed in our understanding:** 40 of the slow self-test's 57 s were real sleeps against a fake phone.
- **Assumptions that held:** the self-tests are independent enough to run at once.
- **Assumptions that were wrong:** the backlog counted 8 early-exit pipes; there were 17.
- **Approach delta:** no allow-list was needed; every site had a plain fix.

**Closure notice:** Paydown WP2 is complete: the gate checks its own guards. Requester = operator, closure notice for self-record.
