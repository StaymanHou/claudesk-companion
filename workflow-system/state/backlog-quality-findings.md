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

# m6-wp2-rc-key — 2026-12-24

## SURFACE-2026-12-24-QUALITY-RC-PUSH-LISTENER-UNGUARDED
- **Source:** feature:review-quality (`6535091`)
- **Severity:** MINOR
- **Where:** link/LinkEngine.kt (`onLine`)
- **Finding:** `onRemoteSession(m)` is called bare, while request callbacks go through `settle`, which catches and logs. An unexpected exception from opening the Claude app would close a healthy link, drop the requests in flight, and show no notice.
- **Suggested action:** Guard the listener as `settle` does, with a `LinkHubTest` case for a listener that throws. Do it first, in WP3.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-24-QUALITY-RC-TIMER-DEFAULT-NOOP
- **Source:** feature:review-quality (`6535091`)
- **Severity:** MINOR
- **Where:** companion/LinkClaudeskActions.kt (constructor)
- **Finding:** `timer` defaults to a no-op and `opener` to `SessionOpener.None`, so a call site that forgets the timer compiles and loses the 25 s limit.
- **Suggested action:** Make both parameters required; keep the fakes in the tests.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-24-QUALITY-RC-ONLINKDOWN-THREE-LOCKS
- **Source:** feature:review-quality (`6535091`)
- **Severity:** MINOR
- **Where:** companion/SessionHandoff.kt (`onLinkDown`)
- **Finding:** It takes the lock three times and is correct only because results and link changes share the control thread, which the class doesn't say.
- **Suggested action:** Read both fields in one block, or state the threading contract on the class.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-24-QUALITY-RC-DRIVER-ID-CHECK-SKIPS-LINES
- **Source:** feature:review-quality (`6535091`)
- **Severity:** MINOR
- **Where:** probes/m6wp2/drive-rc.sh (session-ID check)
- **Finding:** It drops every line that contains `session_restore`, so a real ID on such a line would pass.
- **Suggested action:** Remove the known token from the line before matching, instead of the line.
- **Priority:** low
- **Status:** pending
