---
workflow: task
state: close (completed 2026-12-24)
created: 2026-12-24
docs-only: false
drive_mode: autopilot
---

# Task: Paydown WP4 — the name scan covers what the rule covers

**Workflow:** task
**State:** close (completed 2026-12-24)
**Created:** 2026-12-24

## Problem Statement
The repo's rule bans real names in docs, notes, code and commits, but the scan reads only `probes.md` and `probes/`, and says OK when it couldn't read the names.

## Context
- `probes/check-probes.sh` → "2. hygiene"; `probes/test-check-probes.sh`
- A masked trial scan: 25 hits in 20 files, all the account name (home-folder paths in saved messages, one release link)

## Work Tree

- [x] T1 Scrub the 20 files
- [x] T2 Scan every file git tracks or would track, and the commit messages
- [x] T3 More name sources (tailnet, attached phones); a source that fails, fails the check
- [x] T4 Self-tests; CLAUDE.md line; faster `check-adb-input-safety.sh` and `test-tls-echo.sh`

## Current Node
- **Path:** Task > closed
- **Active scope:** all complete
- **Blocked:** none
- **Open discoveries:** none

## Discoveries

## Verification Observable

**Observable:** the scan passes on the real repo and catches a planted name in a new note, a tracked build file and a commit message; a failing source fails it.
**Verification command:** `probes/check-probes.sh`; `bash probes/test-check-probes.sh`; `./scripts/verify-auto.sh`
**Expected result:** exit 0 for all three

## Verification Result

**Status:** PASS
**Date:** 2026-12-24
**Evidence:** `checked 15 runtime names … OK`; `120 passed, 0 failed in 74s`; gate rc=0.
**Notes:** the old OnePlus serial in commit 3e96d8c stays deferred to the first push. The scan reads commit messages, not old file contents.

## Retrospect
- **What changed in our understanding:** nothing but the account name had leaked, all of it in saved cross-workspace messages.
- **Assumptions that held:** git's own file list is the right scope.
- **Assumptions that were wrong:** made-up names written out in the test file are themselves in the scanned copy, which made the new cases pass for the wrong reason until they were built at run time.
- **Approach delta:** none.

**Closure notice:** Paydown WP4 is complete: a real name can't slip into a note or a commit message unnoticed. Requester = operator, closure notice for self-record.
