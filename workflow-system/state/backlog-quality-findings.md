# Code-quality findings

Full bodies of findings auto-backlogged by `feature-review-quality`. Each feature gets a `# <feature> — <date>` section; `backlog.md` carries one pointer per feature. On resolve, delete the body here **and** its pointer stub in `backlog.md`, in the same commit as the `**Backlog resolved:**` CHANGELOG line.

# wp3-android-toolchain-and-harness — 2026-12-08

## SURFACE-2026-12-08-QUALITY-ADB-SERIAL-IN-WIP
- **Source:** feature:review-quality (ship df59a1f)
- **Severity:** MAJOR
- **Location:** WIP wp3-android-toolchain-and-harness (verify-self O4 and other evidence lines); commit df59a1f
- **Summary:** The test phone's real adb serial (a unique hardware identifier) was recorded verbatim. It was redacted to `<oneplus-serial>` in the WIP at finalize, but the ship commit df59a1f (local-only, never pushed) still contains it.
- **Why it matters:** the repo-hygiene convention (public-ready) bans device identifiers the same way it bans Bluetooth device names, and the hygiene scan doesn't cover the WIP (see SURFACE-2026-12-07-QUALITY-HYGIENE-SCAN-SCOPE).
- **Suggested action:** before any first push, rewrite or squash df59a1f (or accept it, since a phone serial is low-sensitivity). Widen the hygiene scan to the WIP/archive and add `adb get-serialno` to its runtime name sources.
- **Priority:** medium
- **Status:** deferred — carry to next cycle (M1 closed 2026-12-09)

