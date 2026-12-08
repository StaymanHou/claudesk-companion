#!/usr/bin/env bash
# Self-test for probes/harness/check-permissions.sh. It feeds saved
# `aapt2 dump permissions` output through --from-dump, so it needs no APK or device.
# Exit 0 = all cases pass.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
check="$here/check-permissions.sh"
pass=0 failn=0

scratch="$(mktemp -d "${TMPDIR:-/tmp}/check-permissions-test.XXXXXX")"
trap 'rm -rf "$scratch"' EXIT

pkg="package: com.claudesk.companion.probe.debug"
dyn="uses-permission: name='com.claudesk.companion.probe.debug.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'"

case_() { # <name> <want-exit> <dump lines...>
  local name="$1" want="$2"; shift 2
  printf '%s\n' "$pkg" "$@" >"$scratch/dump"
  "$check" --from-dump "$scratch/dump" >"$scratch/out" 2>&1
  local got=$?
  if [[ "$got" == "$want" ]]; then echo "ok   - $name"; pass=$((pass + 1)); else
    echo "FAIL - $name (want exit $want, got $got)"; sed 's/^/       /' "$scratch/out"; failn=$((failn + 1)); fi
}

case_ "allowlisted permissions pass" 0 \
  "$dyn" \
  "uses-permission: name='android.permission.USE_BIOMETRIC'" \
  "uses-permission: name='android.permission.BLUETOOTH_CONNECT'"
case_ "INTERNET fails" 1 \
  "uses-permission: name='android.permission.INTERNET'"
case_ "(a) sdk-23 INTERNET fails" 1 \
  "uses-permission-sdk-23: name='android.permission.INTERNET'"
case_ "sdk-23 unlisted permission fails" 1 \
  "uses-permission-sdk-23: name='android.permission.CAMERA'"
case_ "(b) BLUETOOTH without maxSdkVersion fails" 1 \
  "uses-permission: name='android.permission.BLUETOOTH'"
case_ "(c) BLUETOOTH with maxSdkVersion 31 fails" 1 \
  "uses-permission: name='android.permission.BLUETOOTH' maxSdkVersion='31'"
case_ "(d) BLUETOOTH + BLUETOOTH_ADMIN capped at 30 pass" 0 \
  "$dyn" \
  "uses-permission: name='android.permission.BLUETOOTH' maxSdkVersion='30'" \
  "uses-permission: name='android.permission.BLUETOOTH_ADMIN' maxSdkVersion='30'"
case_ "unlisted permission with maxSdkVersion still fails" 1 \
  "uses-permission: name='android.permission.ACCESS_FINE_LOCATION' maxSdkVersion='30'"
case_ "INTERNET with maxSdkVersion still fails" 1 \
  "uses-permission: name='android.permission.INTERNET' maxSdkVersion='28'"

echo "$pass passed, $failn failed"
[[ $failn -eq 0 ]]
