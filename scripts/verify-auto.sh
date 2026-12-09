#!/usr/bin/env bash
# The per-phase verify-auto gate (CLAUDE.md: run this one command, not a remembered list).
#   1. ktlint, Android Lint (warnings are errors), JVM unit tests (JUnit 5), debug APK
#   2. the merged-manifest permission guard on that APK (INTERNET forbidden through M4)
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

echo "verify-auto: OK"
