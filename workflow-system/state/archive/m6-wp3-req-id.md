---
workflow: task
state: close (completed 2026-12-24)
created: 2026-12-24
docs-only: false
drive_mode: autopilot
---

# Task: The phone matches a pushed session on `req_id` (M6 WBS 3.0)

**Workflow:** task
**State:** close (completed 2026-12-24)
**Created:** 2026-12-24

## Problem Statement
A `remote_session` push that comes after the phone's 25 s limit is taken as the answer to a second tap in the same workspace. Claudesk now sends the `req_id` each push answers; the phone must match on it.

## Context
- `workflow-system/product/arch.md` → Milestone 6 design detail; `2026-12-24-claudesk-remote-session-req-id-agreed.md`
- `link/LinkEngine.kt`, `link/LinkProtocol.kt`, `companion/SessionHandoff.kt`, `companion/LinkClaudeskActions.kt`; `probes/m5wp3/fake-claudesk.py`, `probes/m6wp2/drive-rc.sh`

## Work Tree

- [x] T1 The engine names a request's `req_id` to its caller just before sending it
- [x] T2 `Inbound.RemoteSession` carries `req_id` (required); the RC wait matches on it
- [x] T3 The stand-in sends it; the driver taps again before a late push
- [x] T4 Gate, self-tests, the driver on the phone

## Current Node
- **Path:** Task > closed
- **Active scope:** all complete
- **Blocked:** none
- **Open discoveries:** none

## Discoveries

## Verification Observable

**Observable:** on the Pixel, a push for a timed-out tap that arrives while the next tap waits is ignored, and the next tap's own push opens the session.
**Verification command:** `bash probes/m6wp2/drive-rc.sh outcomes <out>` (and `away`); `./scripts/verify-auto.sh`
**Expected result:** exit 0

## Verification Result

**Status:** PASS
**Date:** 2026-12-24
**Evidence:** outcomes exit 0 (31 checks), away exit 0 (5); the log reads `outcome=timed_out`, `push ignored`, `outcome=opening`; `verify-auto: OK`; stand-in self-test 136 passed.
**Notes:** against the stand-in, which now sends `req_id` and `session_…` as Claudesk does. The real Claudesk is WBS 3.1.

## Retrospect
- **What changed in our understanding:** the engine names the id on the thread that also reads pushes, so the wait always knows its id first; no push can be missed.
- **Assumptions that held:** a push that beats the `ok` still opens.
- **Assumptions that were wrong:** none.
- **Approach delta:** `req_id` is required, so a push without one is dropped as malformed; no released Claudesk sends one without it.
