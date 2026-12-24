#!/usr/bin/env bash
# On-device: installing the debug app over itself, in front, must not bring its HID service up beside the release app's
# (one HID service at a time). Android's system UI relaunches the app after the install with an empty intent, before any
# driver's `--ez hidDisconnect true` can arrive (2026-12-24). PHONE ONLY, no input sent.
#   scripts/check-debug-install-quiet.sh [apk]     # default: the debug build output
# Leaves the debug app in front with its HID service off. Exit: 0 ok, 1 it connected or never relaunched, 2 environment.
set -uo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
. "$here/lib-adb-guard.sh"
apk="${1:-$here/../app/build/outputs/apk/debug/app-debug.apk}"
pkg=com.claudesk.companion.debug
[[ -f "$apk" ]] || { echo "no APK at $apk" >&2; exit 2; }
relaunch "$pkg" --ez hidDisconnect true || { echo "cannot start $pkg (installed? phone unlocked?)" >&2; exit 2; }
m="$(log_mark)"
timeout 45 adb install -r "$apk" </dev/null >/dev/null 2>&1 || { echo "the install failed or a dialog blocks it" >&2; exit 2; }
sleep 5
log="$(log_since "$m")"
# The relaunch must have happened, or "no connect line" would prove nothing.
grep -F 'debug bare start: HID service left off' <<<"$log" >/dev/null || { echo "FAIL: no relaunch seen after the install"; exit 1; }
if grep -E 'HID (service started|connect requested)' <<<"$log"; then echo "FAIL: the debug HID service came up"; exit 1; fi
echo "OK: relaunched by Android after the install, HID service off"
