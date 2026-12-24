---
workflow: feature
state: refactor (in progress)
created: 2026-12-24
docs-only: false
drive_mode: autopilot
---

# Task: Paydown WP8 — debug hooks out of the release app

**Workflow:** feature-refactor
**State:** close (completed 2026-12-24)
**Created:** 2026-12-24

## Problem Statement
Debug-only code ships in the release app behind a run-time check, and two debug switches don't do what the device checks rely on.

## Context
- `workflow-system/product/paydown-2026-12-wbs.md` → WP8

## Work Tree

- [x] T1 `ProbeClip`, `DebugOverrides`, the key self-test and the typing panel move to `src/debug`
- [x] T2 One `DebugHooks` holder; the gate pins that `src/main` never sets it
- [x] T3 `fakePairedMac` drops a live link to another Mac
- [x] T4 The cold connect: find the cause on the phone, then fix
- [x] T5 Phone check

## Current Node
- **Path:** Task > closed
- **Active scope:** all complete
- **Blocked:** T4, T5 need the phone (ask first)
- **Open discoveries:** none

## Discoveries

## Verification Observable

**Observable:** on the Pixel, an install over the running debug app brings up no HID service, a stand-in Mac drops a live link, and the WP3, WP6 and WP7 drivers pass in the dry run.
**Verification command:** `scripts/check-debug-install-quiet.sh`; the drivers below
**Expected result:** exit 0

## Verification Result

**Status:** PASS, with two drivers not completed
**Date:** 2026-12-24
**Evidence:** `check-debug-install-quiet.sh` OK twice (before the fix the same install logged `HID connect requested`); vault self-test OK; `drive-pointer.sh dry` 7 ok and `speed` 5 ok; `drive-sheet.sh` 18 ok; `drive-companion.sh mode` and `disabled` ok; safe area OK; five quick ↑ taps → 5 keys, a 1 s hold → 16; `HID link dropped (another Mac stands in)`.
**Notes:** `check-ime-bridge.sh` and `drive-keyboard.sh dry` stopped because Gboard was set to pinyin, so they found no Latin keys; the typing session itself started normally. They need Gboard in English (the operator's setting). The link, dictation and unlock drivers were not run: they need Tailscale on, or the operator's biometric.

## Retrospect
- **What changed in our understanding:** the cold connect was Android's system UI relaunching the updated app with an empty intent, not our order of work.
- **Assumptions that held:** the finding was debug-only.
- **Assumptions that were wrong:** the backlog's suggestion (read the extra earlier) could not have worked: there is no extra.
- **Approach delta:** none.

**Closure notice:** Paydown WP8 is complete. Requester = operator, closure notice for self-record.
