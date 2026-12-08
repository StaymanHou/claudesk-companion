#!/usr/bin/env bash
# Probe-harness permission guard (read-only). Fails if the built harness APK's merged
# manifest requests a permission outside the allowlist, and always fails on INTERNET.
# The allowlist is CLAUDE.md's Milestone 1-4 list plus the APK's own AndroidX
# DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION (signature-level, declared by androidx.core).
# Harness only (WP4): the legacy BLUETOOTH / BLUETOOTH_ADMIN pair is accepted only when
# capped with maxSdkVersion <= 30, so HID can be probed on the Android 9 test phone.
# The product allowlist is unchanged until the WP5 minSdk decision.
# Both `uses-permission:` and `uses-permission-sdk-23:` lines are checked.
#
#   probes/harness/check-permissions.sh                    # checks the debug APK (build it first)
#   probes/harness/check-permissions.sh <apk>              # checks another APK (e.g. release)
#   probes/harness/check-permissions.sh --from-dump <file> # checks saved `aapt2 dump permissions` output (self-test)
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
)

if [[ "${1:-}" == "--from-dump" ]]; then
  [[ -f "${2:-}" ]] || { echo "usage: $0 --from-dump <file>" >&2; exit 2; }
  dump="$(cat "$2")"
else
  apk="${1:-$here/app/build/outputs/apk/debug/app-debug.apk}"
  [[ -f "$apk" ]] || { echo "no APK at $apk (run ./gradlew assembleDebug first)" >&2; exit 2; }
  sdk="${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}"
  aapt2="$(find "$sdk/build-tools" -name aapt2 -type f 2>/dev/null | sort -V | tail -1)"
  [[ -x "$aapt2" ]] || { echo "aapt2 not found under $sdk/build-tools" >&2; exit 2; }
  dump="$("$aapt2" dump permissions "$apk")" || { echo "aapt2 failed on $apk" >&2; exit 2; }
fi

pkg="$(printf '%s\n' "$dump" | sed -n 's/^package: //p' | head -1)"
[[ -n "$pkg" ]] || { echo "no 'package:' line in the dump" >&2; exit 2; }
allowed+=("$pkg.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")

legacy_capped=(
  android.permission.BLUETOOTH
  android.permission.BLUETOOTH_ADMIN
)

fail=0 n=0
# Each record is "<name> <maxSdkVersion or ->".
while read -r perm maxsdk; do
  [[ -z "$perm" ]] && continue
  n=$((n + 1))
  ok=0 legacy=0
  for a in "${allowed[@]}"; do [[ "$perm" == "$a" ]] && ok=1; done
  for a in "${legacy_capped[@]}"; do [[ "$perm" == "$a" ]] && legacy=1; done
  if [[ "$perm" == "android.permission.INTERNET" ]]; then
    echo "FAIL: INTERNET is forbidden (arch: only if D1 picks SSH)"; fail=1
  elif [[ $legacy -eq 1 ]]; then
    if [[ "$maxsdk" =~ ^[0-9]+$ ]] && ((maxsdk <= 30)); then :; else
      echo "FAIL: $perm must be capped with maxSdkVersion <= 30 (got: $maxsdk)"; fail=1
    fi
  elif [[ $ok -eq 0 ]]; then
    echo "FAIL: not on the allowlist: $perm"; fail=1
  fi
done < <(printf '%s\n' "$dump" | sed -nE \
  -e "s/^uses-permission(-sdk-23)?: name='([^']+)'.*maxSdkVersion='([^']+)'.*/\2 \3/p" \
  -e "t" \
  -e "s/^uses-permission(-sdk-23)?: name='([^']+)'.*/\2 -/p")

echo "checked $n requested permission(s) for $pkg"
[[ $fail -eq 0 ]] && echo "OK" || echo "check-permissions: FAILED"
exit "$fail"
