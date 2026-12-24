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

# m2-wp2-ime-bridge-probe — 2026-12-09

## SURFACE-2026-12-09-QUALITY-PROBE-HOOKS-IN-MAIN
- **Source:** feature:review-quality (ship 646a112)
- **Severity:** MINOR
- **Location:** ProbeClip.kt:23, ui/keyboard/KeyboardMode.kt:47
- **Summary:** The probe hook and debug switches live in `src/main`, gated by a runtime `FLAG_DEBUGGABLE` check duplicated in two places, rather than in a `src/debug` source set or behind `BuildConfig.DEBUG`.
- **Why it matters:** Release ships a dead hook, and the check is copy-pasted; a debug source set fits the security-minimal posture.
- **Suggested action:** Move ProbeClip (and any surviving probe UI) to `src/debug`, or one shared `isDebuggable()` helper.
- **Priority:** low
- **Status:** pending

# m4-wp5-dictation — 2026-12-16

## SURFACE-2026-12-16-QUALITY-DEBUG-HOOKS-IN-MAIN
- **Source:** feature:review-quality (ship 154d1c3)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/hid/HidHub.kt (`debugDryRun`), companion/Dictation.kt (`DictationHub.audioOverride`), companion/CompanionTuning.kt (`debugFlingDpPerSec`)
- **Summary:** Two more debug-only switches live as public mutable vars in the main source set (only `src/debug` writes them; release has no writer), following the existing `debugDryRun` / `debugFakePairedMac` pattern.
- **Why it matters:** each one erodes the "debug extras go in src/debug" rule a little; a release-build writer could appear by accident.
- **Suggested action:** gather the debug switches into one `internal` debug-hook object whose setters only `src/debug` calls (or a build-config-gated holder), across HidHub and DictationHub at once.
- **Priority:** low

