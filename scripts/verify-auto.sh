#!/usr/bin/env bash
# The per-phase verify-auto gate (CLAUDE.md: run this one command, not a remembered list).
#   1. ktlint, Android Lint (warnings are errors), JVM unit tests (JUnit 5), debug APK
#   2. the merged-manifest permission guard on that APK (its allow-list)
#   3. the input-safety pins on every script that sends `adb shell input` (focus guard, no injection)
#   4. no check in a driver or self-test that loses its status and so can't fail, and no pipe into an early-exit grep
#   5. the self-tests of these guards (scripts/test-*.sh), side by side: a weakened guard fails the gate
# Needs JAVA_HOME / ANDROID_HOME from the login profile: from the agent's shell, run it as
#   zsh -lc './scripts/verify-auto.sh'
# Exit code: non-zero on the first failing step.
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root"

echo "== gradle: ktlintCheck lintDebug testDebugUnitTest assembleDebug"
./gradlew --console=plain ktlintCheck lintDebug testDebugUnitTest assembleDebug

echo "== merged-manifest permission guard"
./scripts/check-manifest-permissions.sh app/build/outputs/apk/debug/app-debug.apk

echo "== input-safety pins (scripts that send adb input)"
./scripts/check-adb-input-safety.sh

echo "== checks that can't fail (a status lost to a substitution in the message)"
./scripts/check-lost-status.sh

echo "== pipes into a grep that exits early"
./scripts/check-early-exit-pipes.sh

echo "== the guards' self-tests"
./scripts/run-self-tests.sh

echo "verify-auto: OK"
