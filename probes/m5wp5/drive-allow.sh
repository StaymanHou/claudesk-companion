#!/usr/bin/env bash
# M5 WP5 Phase 1: the strip's local-network Allow after the system has stopped asking (review MAJOR
# SURFACE-2026-12-19-QUALITY-LOCAL-NETWORK-ALLOW-NO-SETTINGS-FALLBACK). The HID Allow opens the app's settings page
# once Android no longer shows the dialog; the Wi-Fi Allow must do the same.
#
#   bash probes/m5wp5/drive-allow.sh denied|allowed <out>
#
# allowed: a pairing that failed for lack of the grant moves on once it is given ("Allowed. Scan the code again."). The
# grant comes from adb while the panel still offers "Allow local network access", so the tap on it is answered at once
# and Android shows no dialog (the agent never taps one). The pairing code is made up (TEST-NET address): nothing is reached.
#
# denied, steps: preflight (one phone, unlocked, the release app not in front), install the debug APK if it changed, revoke
# ACCESS_LOCAL_NETWORK from the debug app and flag it user-fixed (as after "Don't allow" twice: no dialog), seed pins
# that carry a Wi-Fi address (TEST-NET addresses 192.0.2.x and an all-zero pin: nothing listens, nothing is reached),
# start the app in its HID dry run with the HID link off, wait for the strip's Allow, tap it with dry_tap (only while
# the dry-run banner shows; lib-adb-guard.sh), and check: the log says `link: local network grant=no` then
# `link: local network settings opened`, and the system's app-info page for the debug app has focus. Then the app is
# relaunched (clear-task: it comes back without touching the settings page), the permission flag and grant are put
# back as they were, and so is the real pairing (probes/lib-link-pins.sh).
#
# Safety: one tap, on the app's own node, through dry_tap (banner + guard); no text, no keys, no other app touched (the
# settings page is only read from `dumpsys window`, then left by relaunching the app); no Mac focus, nothing reaches
# the Mac (HID off and dry run). Logs are checked with link_hygiene. Raw results: <out>/ (keep it under a gitignored
# probes/m5wp5/run-*/).
# Exit: 0 pass, 1 a check failed, 2 usage/setup, 3 install blocked or a guard refused, 4 the app never answered,
# 5 phone locked or busy, 6 hygiene failed.
# SC2319: `[[ … ]]; check "…" $?` passes the test's own result on purpose.
# shellcheck disable=SC2319
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../.." && pwd)"
# shellcheck source=../../scripts/lib-adb-guard.sh
. "$root/scripts/lib-adb-guard.sh"
# shellcheck source=../lib-link-hygiene.sh
. "$here/../lib-link-hygiene.sh"
# shellcheck source=../lib-link-pins.sh
. "$here/../lib-link-pins.sh"
: "${pins_saved:=0}" # set by link_pins_save
pkg=com.claudesk.companion.debug
release=com.claudesk.companion
perm=android.permission.ACCESS_LOCAL_NETWORK
apk="${APK:-$root/app/build/outputs/apk/debug/app-debug.apk}"
INSTALL_TIMEOUT="${INSTALL_TIMEOUT:-45}"

mode="${1:-}"; out="${2:-}"
[[ ("$mode" == denied || "$mode" == allowed) && -n "$out" ]] || { echo "usage: $0 denied|allowed <out>" >&2; exit 2; }
mkdir -p "$out"
out="$(cd "$out" && pwd)"

ash() { adb shell "$@" </dev/null; }
front() {
  local w c
  w="$(ash dumpsys window)"
  c="$(grep -m1 mCurrentFocus <<<"$w" | grep -oE '[A-Za-z0-9_.]+/[A-Za-z0-9_.$]+')" || true
  echo "${c:-unknown}"
}
mark() { ash "date +'%m-%d %H:%M:%S.%N'" | cut -c1-18; }
since() { adb logcat -d -s 'Companion:*' -T "$1" </dev/null 2>/dev/null | grep -E 'link: |pair: ' || true; }
wait_link() { # <mark> <regex> <secs>
  local t=0 lines
  while ((t < $3)); do
    lines="$(since "$1")"
    grep -E "$2" >/dev/null <<<"$lines" && return 0
    sleep 1; t=$((t + 1))
  done
  return 1
}
fails=0
check() { if [[ "$2" == 0 ]]; then echo "ok   - $1"; else echo "FAIL - $1"; fails=$((fails + 1)); fi; }

install_if_changed() {
  local stamp="${STAMP:-$here/.installed-debug-apk.sha256}" sum
  sum="$(shasum -a 256 "$apk" | cut -d' ' -f1)"
  if [[ -f "$stamp" && "$(cat "$stamp")" == "$sum" && "$(ash pm path "$pkg")" == *package:* ]]; then return 0; fi
  adb install -r "$apk" >/dev/null 2>&1 &
  local pid=$! t=0
  while kill -0 "$pid" 2>/dev/null; do
    if ((t >= INSTALL_TIMEOUT)); then
      local f; f="$(front)"
      kill "$pid" 2>/dev/null
      if [[ "$f" == *PlayProtect* || "$f" == com.android.vending/* ]]; then
        echo "ABORT: Play Protect is asking on the phone ('Send app for a security check?'). Ask the operator to tap 'Don't send', then re-run." >&2
      else
        echo "ABORT: adb install still running after ${INSTALL_TIMEOUT}s (front: $f)" >&2
      fi
      exit 3
    fi
    sleep 2; t=$((t + 2))
  done
  wait "$pid" || { echo "ABORT: adb install failed" >&2; exit 3; }
  echo "$sum" >"$stamp"
}

# The centre "x y" of the node tagged $1 in a fresh dump of the app's window, or nothing.
node_center() {
  ash rm -f /sdcard/wp5-allow.xml >/dev/null 2>&1
  ash uiautomator dump /sdcard/wp5-allow.xml >/dev/null 2>&1
  adb exec-out cat /sdcard/wp5-allow.xml 2>/dev/null >"$out/last.xml" </dev/null
  python3 -I - "$out/last.xml" "$1" <<'PY' 2>/dev/null || true
import re, sys, xml.etree.ElementTree as ET
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    sys.exit(0)
for n in root.iter("node"):
    if n.get("resource-id") == sys.argv[2]:
        b = [int(v) for v in re.findall(r"\d+", n.get("bounds", ""))]
        if len(b) == 4:
            print((b[0] + b[2]) // 2, (b[1] + b[3]) // 2)
        break
PY
}

# tap_tag <tag>: dry_tap its centre once it is on screen; 1 if it never shows.
tap_tag() {
  local xy="" x y
  for _ in $(seq 1 10); do
    xy="$(node_center "$1")"
    [[ -n "$xy" ]] && break
    sleep 1
  done
  [[ -n "$xy" ]] || return 1
  read -r x y <<<"$xy"
  dry_tap "$pkg" "$x" "$y"
}
# wait_text <tag> <text> <secs>: the node's text becomes <text>; the last one read is in $seen.
seen=""
wait_text() {
  local t=0
  while ((t < $3)); do
    node_center "$1" >/dev/null
    seen="$(python3 -I -c 'import sys, xml.etree.ElementTree as ET
for n in ET.parse(sys.argv[1]).getroot().iter("node"):
    if n.get("resource-id") == sys.argv[2]: print(n.get("text") or "".join(c.get("text", "") for c in n.iter("node"))); break' "$out/last.xml" "$1" 2>/dev/null)"
    [[ "$seen" == "$2" ]] && return 0
    sleep 1; t=$((t + 1))
  done
  return 1
}

# --- preflight ---
[[ -f "$apk" ]] || { echo "build the debug APK first: zsh -lc './gradlew assembleDebug'" >&2; exit 2; }
ndev="$(adb devices </dev/null | awk 'NR>1 && $2=="device"' | wc -l | tr -d ' ')"
[[ "$ndev" == 1 || -n "${ANDROID_SERIAL:-}" ]] || { echo "ABORT: $ndev phones attached; set ANDROID_SERIAL" >&2; exit 2; }
kg="$(ash dumpsys window)"
grep -E 'isKeyguardShowing=true|mDreamingLockscreen=true' >/dev/null <<<"$kg" && { echo "ABORT: the phone is locked; ask the operator to unlock it" >&2; exit 5; }
front0="$(front)"
echo "front before the run: $front0"
if [[ "$front0" == "$release"/* ]]; then
  echo "ABORT: the release app is in front: the operator may be using it (dictating). Ask before taking the phone." >&2
  exit 5
fi
install_if_changed

grant0="$(ash dumpsys package "$pkg" | grep -oE "$perm: granted=(true|false)" | sed -n 1p)"
restore() {
  ash pm clear-permission-flags "$pkg" "$perm" user-fixed >/dev/null 2>&1
  if [[ "$grant0" == *granted=true* ]]; then ash pm grant "$pkg" "$perm" >/dev/null 2>&1; fi
  if [[ "$mode" == allowed && "$grant0" != *granted=true* ]]; then ash pm revoke "$pkg" "$perm" >/dev/null 2>&1; fi
  if [[ $pins_saved == 1 ]]; then
    link_pins_restore relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun false
  else
    relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun false --ez linkOff true >/dev/null 2>&1
  fi
  return 0
}
trap restore EXIT
link_pins_save relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun true || exit 4

# Revoking a runtime permission ends the app's process; the relaunch below brings it back without the grant.
ash pm revoke "$pkg" "$perm" >/dev/null 2>&1
[[ "$mode" == denied ]] && ash pm set-permission-flags "$pkg" "$perm" user-fixed >/dev/null 2>&1
flags="$(grep -m1 -E "$perm: granted=" <<<"$(ash dumpsys package "$pkg")")" || flags=""
if [[ "$mode" == denied ]]; then
  [[ "$flags" == *granted=false* && "$flags" == *USER_FIXED* ]]
  check "the debug app's local-network grant is revoked and user-fixed (${flags##*flags=})" $?
else
  [[ "$flags" == *granted=false* ]]; check "the debug app's local-network grant is revoked" $?
fi

zeros="$(printf '0%.0s' $(seq 1 64))"
seedu="claudesk-companion://pair?v=1&ts=192.0.2.1:9&lan=192.0.2.2:9&fp=$zeros"
m="$(mark)"
relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun true --es linkSeed "'$seedu'" ||
  { echo "ABORT: the app never took focus (front: $(front))" >&2; exit 4; }
wait_link "$m" 'link: seeded lan=yes' 20 || { echo "ABORT: no 'link: seeded' (front: $(front))" >&2; exit 4; }

if [[ "$mode" == allowed ]]; then
  m="$(mark)"
  relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun true --es pairPayload "'claudesk-companion://pair?v=1&lan=192.0.2.2:9&fp=$zeros&code=none'"
  wait_link "$m" 'pair: state=local_network' 20; check "a pairing without the grant ends for lack of it" $?
  tap_tag strip-link-claudesk; check "the strip opens the panel" $?
  wait_text claudesk-panel-step "Allowed. Scan the code again." 1; [[ $? != 0 && -n "$seen" ]]; check "before the grant the panel asks for it (\"$seen\")" $?
  adb exec-out screencap -p >"$out/panel-asks.png" 2>/dev/null </dev/null
  ash pm grant "$pkg" "$perm" >/dev/null 2>&1
  m="$(mark)"
  tap_tag claudesk-panel-allowlocalnetwork; check "the panel offers Allow" $?
  wait_link "$m" 'link: local network grant=yes' 10; check "already granted: the answer is yes, with no dialog" $?
  wait_text claudesk-panel-step "Allowed. Scan the code again." 10; check "the panel moves on (\"$seen\")" $?
  adb exec-out screencap -p >"$out/panel-allowed.png" 2>/dev/null </dev/null
  [[ "$(front)" == "$pkg"/* ]]; check "the app kept the screen" $?
  since "$m" >"$out/allow.logcat"
  link_hygiene "$out/allow.logcat" || { echo "hygiene failed" >&2; exit 6; }
  echo "drive-allow: $mode, $fails failed"
  exit $((fails > 0))
fi

m="$(mark)"
tap_tag strip-link-allow; st=$?; check "the strip offers Allow for the Wi-Fi leg" $st
[[ $st == 0 ]] || exit 1
wait_link "$m" 'link: local network settings opened' 10; s=$?
sleep 2
f="$(front)"
echo "front after the tap: $f"
since "$m" >"$out/allow.logcat"
grep -F 'link: local network grant=no' "$out/allow.logcat" >/dev/null; check "Allow, with no dialog left: the answer is no" $?
[[ $s == 0 ]]; check "… so the app opens its settings page (log)" $?
[[ "$f" == com.android.settings/* || "$f" == *AppInfo* || "$f" == *ApplicationDetails* || "$f" == com.google.android.permissioncontroller/* ]]
check "… and a system settings window has focus ($f)" $?
adb exec-out screencap -p >"$out/after-allow.png" 2>/dev/null </dev/null

relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun false --ez linkOff true >/dev/null 2>&1 || true
[[ "$(front)" == "$pkg"/* ]]; check "the app is back in front after the relaunch" $?

link_hygiene "$out/allow.logcat" || { echo "hygiene failed" >&2; exit 6; }
echo "drive-allow: $mode, $fails failed"
exit $((fails > 0))
