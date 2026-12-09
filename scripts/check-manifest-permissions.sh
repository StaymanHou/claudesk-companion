#!/usr/bin/env bash
# Merged-manifest permission guard (read-only). Fails if the built APK's merged manifest
# requests a permission outside the allowlist, and always fails on INTERNET. The APK's
# manifest is the merged one, so permissions injected by libraries are caught too.
# The allowlist is CLAUDE.md's Milestone 1-4 list plus the APK's own AndroidX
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
# Each record is "<name> <maxSdkVersion or ->".
while read -r perm _maxsdk; do  # maxSdkVersion is parsed but no longer used (no capped legacy permissions at minSdk 31)
  [[ -z "$perm" ]] && continue
  n=$((n + 1))
  ok=0
  for a in "${allowed[@]}"; do [[ "$perm" == "$a" ]] && ok=1; done
  if [[ "$perm" == "android.permission.INTERNET" ]]; then
    echo "FAIL: INTERNET is forbidden through M4 (arch: D1 = Bluetooth HID)"; fail=1
  elif [[ $ok -eq 0 ]]; then
    echo "FAIL: not on the allowlist: $perm"; fail=1
  fi
done < <(printf '%s\n' "$dump" | sed -nE \
  -e "s/^uses-permission(-sdk-23)?: name='([^']+)'.*maxSdkVersion='([^']+)'.*/\2 \3/p" \
  -e "t" \
  -e "s/^uses-permission(-sdk-23)?: name='([^']+)'.*/\2 -/p")

echo "checked $n requested permission(s) for $pkg"
[[ $fail -eq 0 ]] && echo "OK" || echo "check-manifest-permissions: FAILED"
exit "$fail"
