#!/usr/bin/env bash
# Merged-manifest permission guard (read-only). Fails if the built APK's merged manifest
# requests a permission outside the allowlist, and always fails on CAMERA (M5: the QR scanner
# runs in Play services, so no library may bring the camera in). The APK's manifest is the
# merged one, so permissions injected by libraries are caught too.
# The allowlist is CLAUDE.md's M5 list (M1-M4's seven + INTERNET, ACCESS_NETWORK_STATE and
# ACCESS_LOCAL_NETWORK for the Claudesk link, since M5 WP4) plus the APK's own AndroidX
# DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION (signature-level, declared by androidx.core).
# The product's minSdk is 31 (WP5, 2026-12-09), so the legacy BLUETOOTH / BLUETOOTH_ADMIN
# pair the M1 probe harness (minSdk 28) needed is no longer accepted.
# Both `uses-permission:` and `uses-permission-sdk-23:` lines are checked.
# Moved from probes/harness/check-permissions.sh at WBS WP5.4 (tag m1-probe-harness).
#
#   scripts/check-manifest-permissions.sh                    # checks the product debug APK (build it first)
#   scripts/check-manifest-permissions.sh <apk>              # checks another APK (e.g. release)
#   scripts/check-manifest-permissions.sh --from-dump <file> # checks saved `aapt2 dump permissions` output (self-test)
#
# Exit codes: 0 ok, 1 forbidden permission found, 2 usage / missing input.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
allowed=(
  android.permission.BLUETOOTH_CONNECT
  android.permission.BLUETOOTH_ADVERTISE
  android.permission.RECORD_AUDIO
  android.permission.USE_BIOMETRIC
  android.permission.FOREGROUND_SERVICE
  android.permission.FOREGROUND_SERVICE_CONNECTED_DEVICE
  android.permission.POST_NOTIFICATIONS
  # M5 WP4: the Claudesk link.
  android.permission.INTERNET
  android.permission.ACCESS_NETWORK_STATE
  android.permission.ACCESS_LOCAL_NETWORK
)

if [[ "${1:-}" == "--from-dump" ]]; then
  [[ -f "${2:-}" ]] || { echo "usage: $0 --from-dump <file>" >&2; exit 2; }
  dump="$(cat "$2")"
else
  apk="${1:-$here/../app/build/outputs/apk/debug/app-debug.apk}"
  [[ -f "$apk" ]] || { echo "no APK at $apk (run ./gradlew assembleDebug first)" >&2; exit 2; }
  sdk="${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}"
  aapt2="$(find "$sdk/build-tools" -name aapt2 -type f 2>/dev/null | sort -V | tail -1)"
  [[ -x "$aapt2" ]] || { echo "aapt2 not found under $sdk/build-tools" >&2; exit 2; }
  dump="$("$aapt2" dump permissions "$apk")" || { echo "aapt2 failed on $apk" >&2; exit 2; }
fi

pkg="$(printf '%s\n' "$dump" | sed -n 's/^package: //p' | head -1)"
[[ -n "$pkg" ]] || { echo "no 'package:' line in the dump" >&2; exit 2; }
allowed+=("$pkg.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")

fail=0 n=0
# One permission name per line (maxSdkVersion isn't needed: at minSdk 31 no capped legacy permission is accepted).
while read -r perm; do
  [[ -z "$perm" ]] && continue
  n=$((n + 1))
  ok=0
  for a in "${allowed[@]}"; do [[ "$perm" == "$a" ]] && ok=1; done
  if [[ "$perm" == "android.permission.CAMERA" ]]; then
    echo "FAIL: CAMERA is forbidden (M5: the QR scanner runs in Play services, arch → Pairing)"; fail=1
  elif [[ $ok -eq 0 ]]; then
    echo "FAIL: not on the allowlist: $perm"; fail=1
  fi
done < <(printf '%s\n' "$dump" | sed -nE "s/^uses-permission(-sdk-23)?: name='([^']+)'.*/\2/p")

echo "checked $n requested permission(s) for $pkg"
[[ $fail -eq 0 ]] && echo "OK" || echo "check-manifest-permissions: FAILED"
exit "$fail"
