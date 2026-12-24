---
workflow: feature
state: refactor (in progress)
created: 2026-12-24
docs-only: false
drive_mode: autopilot
---

# Task: Paydown WP8 — debug hooks out of the release app

**Workflow:** feature-refactor
**State:** plan (complete)
**Created:** 2026-12-24

## Problem Statement
Debug-only code ships in the release app behind a run-time check, and two debug switches don't do what the device checks rely on.

## Context
- `workflow-system/product/paydown-2026-12-wbs.md` → WP8

## Work Tree

- [ ] T1 `ProbeClip`, `DebugOverrides`, the key self-test and the typing panel move to `src/debug`  <!-- status: NOT-STARTED -->
- [ ] T2 One `DebugHooks` holder; the gate pins that `src/main` never sets it  <!-- status: NOT-STARTED -->
- [ ] T3 `fakePairedMac` drops a live link to another Mac  <!-- status: NOT-STARTED -->
- [ ] T4 The cold connect: find the cause on the phone, then fix  <!-- status: NOT-STARTED -->
- [ ] T5 Phone check  <!-- status: NOT-STARTED -->

## Current Node
- **Path:** Task > T1
- **Active scope:** T1
- **Blocked:** T4, T5 need the phone (ask first)
- **Open discoveries:** none

## Discoveries
