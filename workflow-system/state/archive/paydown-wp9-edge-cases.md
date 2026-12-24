---
workflow: task
state: close (completed 2026-12-24)
created: 2026-12-24
docs-only: false
drive_mode: autopilot
---

# Task: Paydown WP9 — Bluetooth, link and vault edge cases

**Workflow:** task
**State:** close (completed 2026-12-24)
**Created:** 2026-12-24

## Problem Statement
Seven rare paths end in the wrong state or the wrong message: pairing a second Mac, a link drop with dictated text waiting, a changed timeout, and four around the password prompt.

## Context
- `workflow-system/product/paydown-2026-12-wbs.md` → WP9

## Work Tree

- [x] T1 HostPolicy: the old Mac doesn't use up a pairing window; one Mac at a time
- [x] T2 Link state reaches Companion's keys in order with the results
- [x] T3 LinkController keeps the attempt's own timeout
- [x] T4 Password: a deadline with its own words and a run that stops; no-gate, distinct codes, honest "no biometric"

## Current Node
- **Path:** Task > closed
- **Active scope:** all complete
- **Blocked:** none
- **Open discoveries:** none

## Discoveries

## Verification Observable

**Observable:** the new tests fail with the old behaviour put back, and pass with the fixes.
**Verification command:** the four test classes with the old lines restored; then `./scripts/verify-auto.sh` and `bash probes/test-check-probes.sh`
**Expected result:** four failures, then exit 0 for both

## Verification Result

**Status:** PASS (off the phone)
**Date:** 2026-12-24
**Evidence:** `78 tests completed, 4 failed` with the old lines (HostPolicy, LinkController, SecretRun, LinkHub), then gate rc=0 and `132 passed, 0 failed in 62s`.
**Notes:** not tried on the device: pairing a second Mac (there is only one), and the password paths (they need the operator's biometric).

## Retrospect
- **What changed in our understanding:** the link race wasn't only threads: a text asked for while the link drops is answered after the drop, so the state change has to queue behind it.
- **Assumptions that held:** the seven were independent.
- **Assumptions that were wrong:** none.
- **Approach delta:** a pairing window that ends with the old Mac still paired now says so.

**Closure notice:** Paydown WP9 is complete. Requester = operator, closure notice for self-record.
