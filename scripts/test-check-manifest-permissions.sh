#!/usr/bin/env bash
# Self-test for scripts/check-manifest-permissions.sh. It feeds saved
# `aapt2 dump permissions` output through --from-dump, so it needs no APK or device.
# Exit 0 = all cases pass.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
check="$here/check-manifest-permissions.sh"
pass=0 failn=0

scratch="$(mktemp -d "${TMPDIR:-/tmp}/check-manifest-permissions-test.XXXXXX")"
trap 'rm -rf "$scratch"' EXIT

pkg="package: com.claudesk.companion"
dyn="uses-permission: name='com.claudesk.companion.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'"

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
case_ "all 7 M1-M4 permissions pass" 0 \
  "$dyn" \
  "uses-permission: name='android.permission.BLUETOOTH_CONNECT'" \
  "uses-permission: name='android.permission.BLUETOOTH_ADVERTISE'" \
  "uses-permission: name='android.permission.RECORD_AUDIO'" \
  "uses-permission: name='android.permission.USE_BIOMETRIC'" \
  "uses-permission: name='android.permission.FOREGROUND_SERVICE'" \
  "uses-permission: name='android.permission.FOREGROUND_SERVICE_CONNECTED_DEVICE'" \
  "uses-permission: name='android.permission.POST_NOTIFICATIONS'"
case_ "INTERNET fails" 1 \
  "uses-permission: name='android.permission.INTERNET'"
case_ "(a) sdk-23 INTERNET fails" 1 \
  "uses-permission-sdk-23: name='android.permission.INTERNET'"
case_ "sdk-23 unlisted permission fails" 1 \
  "uses-permission-sdk-23: name='android.permission.CAMERA'"
case_ "sdk-23 allowlisted permission passes (name parsed from the sdk-23 form)" 0 \
  "$dyn" \
  "uses-permission-sdk-23: name='android.permission.BLUETOOTH_CONNECT'"
case_ "USE_FINGERPRINT fails (androidx.biometric injects it; M3 must strip it with tools:node=remove)" 1 \
  "uses-permission: name='android.permission.USE_FINGERPRINT'"
case_ "(b) BLUETOOTH without maxSdkVersion fails" 1 \
  "uses-permission: name='android.permission.BLUETOOTH'"
case_ "(c) BLUETOOTH with maxSdkVersion 31 fails" 1 \
  "uses-permission: name='android.permission.BLUETOOTH' maxSdkVersion='31'"
case_ "(d) legacy BLUETOOTH + BLUETOOTH_ADMIN capped at 30 now fail (minSdk 31)" 1 \
  "uses-permission: name='android.permission.BLUETOOTH' maxSdkVersion='30'" \
  "uses-permission: name='android.permission.BLUETOOTH_ADMIN' maxSdkVersion='30'"
case_ "unlisted permission with maxSdkVersion still fails" 1 \
  "uses-permission: name='android.permission.ACCESS_FINE_LOCATION' maxSdkVersion='30'"
case_ "INTERNET with maxSdkVersion still fails" 1 \
  "uses-permission: name='android.permission.INTERNET' maxSdkVersion='28'"

echo "$pass passed, $failn failed"
[[ $failn -eq 0 ]]
