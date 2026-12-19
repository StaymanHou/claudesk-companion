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
case_ "all 10 M5 permissions pass (M1-M4's seven + the link's three, M5 WP4)" 0 \
  "$dyn" \
  "uses-permission: name='android.permission.BLUETOOTH_CONNECT'" \
  "uses-permission: name='android.permission.BLUETOOTH_ADVERTISE'" \
  "uses-permission: name='android.permission.RECORD_AUDIO'" \
  "uses-permission: name='android.permission.USE_BIOMETRIC'" \
  "uses-permission: name='android.permission.FOREGROUND_SERVICE'" \
  "uses-permission: name='android.permission.FOREGROUND_SERVICE_CONNECTED_DEVICE'" \
  "uses-permission: name='android.permission.POST_NOTIFICATIONS'" \
  "uses-permission: name='android.permission.INTERNET'" \
  "uses-permission: name='android.permission.ACCESS_NETWORK_STATE'" \
  "uses-permission: name='android.permission.ACCESS_LOCAL_NETWORK'"
case_ "INTERNET passes since M5 WP4" 0 \
  "$dyn" \
  "uses-permission: name='android.permission.INTERNET'"
case_ "(a) sdk-23 INTERNET passes since M5 WP4" 0 \
  "$dyn" \
  "uses-permission-sdk-23: name='android.permission.INTERNET'"
case_ "CAMERA fails (the QR scanner runs in Play services)" 1 \
  "$dyn" \
  "uses-permission: name='android.permission.INTERNET'" \
  "uses-permission: name='android.permission.CAMERA'"
case_ "CAMERA with maxSdkVersion still fails" 1 \
  "uses-permission: name='android.permission.CAMERA' maxSdkVersion='28'"
case_ "a near-miss of an allowed name fails (ACCESS_LOCAL_NETWORK_STATE)" 1 \
  "uses-permission: name='android.permission.ACCESS_LOCAL_NETWORK_STATE'"
case_ "ACCESS_WIFI_STATE (not on the list) fails" 1 \
  "uses-permission: name='android.permission.ACCESS_WIFI_STATE'"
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
case_ "INTERNET with maxSdkVersion passes since M5 WP4" 0 \
  "$dyn" \
  "uses-permission: name='android.permission.INTERNET' maxSdkVersion='28'"

# A dump larger than the 64 KB pipe buffer with CAMERA early (CLAUDE.md: a guard's negative test must use input past
# the buffer with the violation first, or a reader that stops early passes its own test).
big=("$dyn" "uses-permission: name='android.permission.CAMERA'")
for i in $(seq 1 1500); do big+=("uses-permission: name='com.claudesk.companion.filler.PERMISSION_NUMBER_$i'"); done
printf '%s\n' "$pkg" "${big[@]}" >"$scratch/bigdump"
[[ "$(wc -c <"$scratch/bigdump")" -gt 65536 ]] || { echo "FAIL - the big dump is under 64 KB"; failn=$((failn + 1)); }
"$check" --from-dump "$scratch/bigdump" >"$scratch/out" 2>&1; got=$?
if [[ "$got" == 1 ]] && grep -F 'FAIL: CAMERA is forbidden' "$scratch/out" >/dev/null; then
  echo "ok   - CAMERA early in a dump past 64 KB fails, named"; pass=$((pass + 1))
else
  echo "FAIL - CAMERA early in a dump past 64 KB (want exit 1 + the CAMERA line, got $got)"; failn=$((failn + 1))
fi

echo "$pass passed, $failn failed"
[[ $failn -eq 0 ]]
