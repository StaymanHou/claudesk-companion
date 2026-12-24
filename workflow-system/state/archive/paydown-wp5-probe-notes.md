---
workflow: task
state: close (completed 2026-12-24)
created: 2026-12-24
docs-only: false
drive_mode: autopilot
---

# Task: Paydown WP5 — probe notes, scorers and the speech probe

**Workflow:** task
**State:** close (completed 2026-12-24)
**Created:** 2026-12-24

## Problem Statement
Twelve small gaps let the probe tools give a wrong or misleading answer: an unguarded figure, a scorer that dies on an error line, a hand-typed log read as tool output.

## Context
- `workflow-system/product/paydown-2026-12-wbs.md` → WP5
- `probes/check-probes.sh`, `probes/m4wp2/`, `probes/wp1/`, `probes/wp4b/`, `app/src/debug/…/SpeechProbe.kt`

## Work Tree

- [x] T1 check-probes: usage exit, one WER helper, wp4b gaps, cache only on success, wider row match, prose figures guarded
- [x] T2 diff-corpus and bt-snapshot
- [x] T3 score-all and the speech probe
- [x] T4 Notes: the full speech quote; the sitting log says it is a transcript
- [x] T5 Self-tests

## Current Node
- **Path:** Task > closed
- **Active scope:** all complete
- **Blocked:** none
- **Open discoveries:** none

## Discoveries

## Verification Observable

**Observable:** each fixed gap has a self-test case that fails without the fix's behaviour, and the real notes still pass.
**Verification command:** `bash probes/test-check-probes.sh`; `./scripts/verify-auto.sh`
**Expected result:** exit 0 for both

## Verification Result

**Status:** PASS
**Date:** 2026-12-24
**Evidence:** `132 passed, 0 failed in 78s` beside the gate; gate rc=0. The two speech-probe changes compile; they were not run on the phone.

## Retrospect
- **What changed in our understanding:** the prose figures were right all along; now a slip would be caught.
- **Assumptions that held:** nothing needed the archived harness.
- **Assumptions that were wrong:** none.
- **Approach delta:** the input-safety result is remembered by content, so a repeat check takes 1.9 s instead of 3.3 s.

**Closure notice:** Paydown WP5 is complete. Requester = operator, closure notice for self-record.
