#!/usr/bin/env bash
# M5 WP5 Phase 3: the Claudesk panel and the strip's Pair, on the phone, in the debug app's HID dry run.
#
#   bash probes/m5wp5/drive-panel.sh panel <out>
#
# 1. Not paired (`linkForget` = unpair): the strip's link line reads "Claudesk link: not paired" and offers Pair and
#    Claudesk.
# 2. dry_tap Pair → Google's scanner opens (a com.google.android.gms window has focus; log `pair: scanner opened`);
#    the app is relaunched clear-task (nothing is typed or tapped in the scanner) and is back in front.
# 3. A first pairing with a stand-in (`--pair --confirm stdin --identity dev`) through the debug `pairPayload` extra,
#    its Confirm held back: dry_tap Claudesk while it waits → the panel reads "Not paired with Claudesk" and "Click
#    Pair on the Mac to finish." with Cancel only, never "Paired" (M5 WP6 Phase 1, WP5 review MAJOR
#    PANEL-PAIRED-FROM-LINK-STATE). Then the Confirm → the panel reads "Paired with Claudesk (dev build)" with Pair
#    again and Unpair; the safe-area guard passes with it open (scripts/check-ui-safe-area.sh).
# 4. dry_tap Pair again → its dialog shows and nothing reaches the stand-in (no new connection); its Cancel closes it.
# 5. dry_tap Unpair → its dialog → dry_tap its Unpair → the stand-in answers one `unpair`, the phone logs `link:
#    unpaired pins=cleared key=deleted` and `link: state=not_paired`; `linkExportCert` then makes a NEW key (`gen_ms=`
#    is a number, not "existing"), so the old one was deleted.
# Screenshots of the strip, the panel and each dialog go to <out> (clipping check by eye); never of the scanner,
# which shows the camera's view of the room (the camera is on for ~3 s, nothing is captured or scanned).
#
# Safety: taps only through dry_tap (the dry-run banner on the app's own window or its sheet/dialog, then guard);
# starts only the app's MainActivity, with `relaunch` (clear-task); no text, no keys, no Mac focus, nothing reaches the
# Mac (HID link off, dry run). The pairing URI reaches the phone only in the extra. Logs are hygiene-checked.
# It unpairs, which deletes the link key: only a re-pair by the operator repairs that, so it needs ALLOW_REPAIR=1. The
# pins themselves are put back at exit (probes/lib-link-pins.sh).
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
apk="${APK:-$root/app/build/outputs/apk/debug/app-debug.apk}"
INSTALL_TIMEOUT="${INSTALL_TIMEOUT:-45}"
UP_WAIT="${UP_WAIT:-25}"

mode="${1:-}"; out="${2:-}"
[[ "$mode" == panel && -n "$out" ]] || { echo "usage: $0 panel <out>" >&2; exit 2; }
PORT="${PORT:-$((20000 + RANDOM % 20000))}"
case "$PORT" in 47823 | 47824) echo "refusing Claudesk's own port $PORT" >&2; exit 2 ;; esac
link_pins_repair_gate "$mode" panel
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
wait_line() { # <mark> <regex> <secs>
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
shot() { adb exec-out screencap -p >"$out/$1.png" 2>/dev/null </dev/null; }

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

# node <tag>: "x y<TAB>text" of the node tagged <tag> in a fresh dump of every window, or nothing.
node() {
  ash rm -f /sdcard/wp5-panel.xml >/dev/null 2>&1
  ash uiautomator dump --windows /sdcard/wp5-panel.xml >/dev/null 2>&1 || ash uiautomator dump /sdcard/wp5-panel.xml >/dev/null 2>&1
  adb exec-out cat /sdcard/wp5-panel.xml 2>/dev/null >"$out/last.xml" </dev/null
  python3 -I - "$out/last.xml" "$1" <<'PY' 2>/dev/null || true
import re, sys, xml.etree.ElementTree as ET
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    sys.exit(0)
for n in root.iter("node"):
    if n.get("resource-id") == sys.argv[2]:
        b = [int(v) for v in re.findall(r"\d+", n.get("bounds", ""))]
        text = n.get("text", "") or "".join(c.get("text", "") for c in n.iter("node"))
        if len(b) == 4:
            print(f"{(b[0] + b[2]) // 2} {(b[1] + b[3]) // 2}\t{text}")
        break
PY
}
# wait_node <tag> <secs>: prints the node line once it appears.
wait_node() {
  local t=0 n
  while ((t < $2)); do
    n="$(node "$1")"
    if [[ -n "$n" ]]; then echo "$n"; return 0; fi
    sleep 1; t=$((t + 1))
  done
  return 1
}
tap_tag() { # <tag>: dry_tap its centre
  local n xy x y
  n="$(wait_node "$1" 10)" || return 1
  xy="${n%%$'\t'*}"
  read -r x y <<<"$xy"
  dry_tap "$pkg" "$x" "$y"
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

tsbin=/Applications/Tailscale.app/Contents/MacOS/Tailscale
addrs="$({ [[ -x "$tsbin" ]] && "$tsbin" ip -4; } 2>/dev/null || tailscale ip -4 2>/dev/null || true)"
addr="$(sed -n 1p <<<"$addrs")"
[[ -n "$addr" ]] || { echo "ABORT: no tailnet address on the Mac (is Tailscale up?)" >&2; exit 2; }

spid=""
cleanup() {
  [[ -n "$spid" ]] && kill "$spid" 2>/dev/null
  : >"$out/confirm.go" # ends the background Confirm loop if the run stopped before it
  if [[ $pins_saved == 1 ]]; then
    link_pins_restore relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun false
  else
    relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun false --ez linkOff true >/dev/null 2>&1
  fi
  return 0
}
trap cleanup EXIT
link_pins_save relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun true || exit 4

# 1. not paired
m0="$(mark)"
relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun true --es uiMode KeyboardMouse --ez linkForget true ||
  { echo "ABORT: the app never took focus (front: $(front))" >&2; exit 4; }
wait_line "$m0" 'link: unpaired pins=cleared key=deleted' 20 || { echo "ABORT: no 'link: unpaired' (front: $(front))" >&2; exit 4; }
sleep 1
line="$(wait_node strip-link 10)"; txt="${line#*$'\t'}"
[[ "$txt" == "Claudesk link: not paired" ]]; check "not paired: the link line reads \"$txt\"" $?
[[ -n "$(node strip-link-pair)" && -n "$(node strip-link-claudesk)" ]]; check "not paired: the line offers Pair and Claudesk" $?
shot strip-not-paired

# 2. Pair opens Google's scanner (nothing is done inside it)
m="$(mark)"
tap_tag strip-link-pair || check "scanner: Pair was on screen" 1
wait_line "$m" 'pair: scanner (opened|module=missing)' 20; s=$?
sleep 3
f="$(front)"
# No screenshot here: the scanner shows the camera's view of the room.
[[ $s == 0 && "$f" == com.google.android.gms/* ]]; check "scanner: Pair opens Google's code scanner (front: $f)" $?
relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun true >/dev/null 2>&1
[[ "$(front)" == "$pkg"/* ]]; check "scanner: the app is back in front after a clear-task relaunch" $?
since "$m" >"$out/scanner.logcat"

# 3. paired with a stand-in, the panel
# The Mac's Confirm is a stdin line, written only once $out/confirm.go exists (after the panel was read mid-pairing).
rm -f "$out/confirm.go"
(while [[ ! -f "$out/confirm.go" ]]; do sleep 0.2; done; echo y) |
  python3 -I "$root/probes/m5wp3/fake-claudesk.py" --bind "$addr" --port "$PORT" --dir "$out/standin" \
    --fixture "$root/probes/m5wp3/fixtures/static.json" --identity dev --pair --confirm stdin \
    --ready-file "$out/standin.ready" >>"$out/standin.log" 2>&1 &
spid=$!
for _ in $(seq 1 100); do [[ -f "$out/standin.ready" ]] && break; sleep 0.05; done
[[ -f "$out/standin.ready" ]] || { echo "ABORT: the stand-in never became ready" >&2; exit 2; }
m="$(mark)"
relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun true --es pairPayload "'$(cat "$out/standin/payload.uri")'" >/dev/null 2>&1
wait_line "$m" 'pair: state=awaiting_confirm' 20; check "first pairing: waiting for the Mac's Confirm" $?
tap_tag strip-link-claudesk || check "first pairing: Claudesk was on screen" 1
line="$(wait_node claudesk-panel-status 10)"; txt="${line#*$'\t'}"
step="$(node claudesk-panel-step)"; step="${step#*$'\t'}"
[[ "$txt" == "Not paired with Claudesk" && "$step" == "Click Pair on the Mac to finish." ]]
check "first pairing: the panel reads \"$txt\" / \"$step\", never Paired before the Confirm" $?
[[ -n "$(node claudesk-panel-cancel)" && -z "$(node claudesk-panel-unpair)" ]]; check "first pairing: Cancel only" $?
shot panel-first-pairing
touch "$out/confirm.go"
wait_line "$m" 'link: state=up leg=tailnet' "$UP_WAIT"; check "paired: the link is up after the Confirm" $?
sleep 1
line="$(wait_node claudesk-panel-status 10)"; txt="${line#*$'\t'}"
if [[ "$txt" != "Paired with Claudesk (dev build)" ]]; then
  tap_tag strip-link-claudesk || check "panel: Claudesk was on screen" 1
  line="$(wait_node claudesk-panel-status 10)"; txt="${line#*$'\t'}"
fi
[[ "$txt" == "Paired with Claudesk (dev build)" ]]; check "panel: \"$txt\"" $?
[[ -n "$(node claudesk-panel-pairagain)" && -n "$(node claudesk-panel-unpair)" ]]; check "panel: Pair again and Unpair are offered" $?
shot panel-paired
"$root/scripts/check-ui-safe-area.sh" "$pkg" "Paired with Claudesk (dev build)" >"$out/safe-area.txt" 2>&1
st=$?; check "panel: every node inside the safe area ($(tail -1 "$out/safe-area.txt"))" $st

# 4. Pair again asks first, and sends nothing
opens0="$(grep -cE '^conn open' "$out/standin.log" || true)"
tap_tag claudesk-panel-pairagain || check "pair again: the button was on screen" 1
[[ -n "$(wait_node pair-again-confirm 10)" ]]; check "pair again: its dialog shows" $?
shot dialog-pair-again
sleep 1
opens1="$(grep -cE '^conn open' "$out/standin.log" || true)"
[[ "$opens0" == "$opens1" ]]; check "pair again: nothing reached the stand-in ($opens0 → $opens1 connections)" $?
tap_tag pair-again-confirm-cancel || check "pair again: Cancel was on screen" 1
sleep 1
[[ -z "$(node pair-again-confirm)" ]]; check "pair again: Cancel closes the dialog" $?

# 5. Unpair asks first, then tells Claudesk and deletes the pins and the key
m="$(mark)"
[[ -n "$(node claudesk-panel-unpair)" ]] || tap_tag strip-link-claudesk
tap_tag claudesk-panel-unpair || check "unpair: the button was on screen" 1
[[ -n "$(wait_node unpair-confirm 10)" ]]; check "unpair: its dialog shows" $?
shot dialog-unpair
tap_tag unpair-confirm || check "unpair: the dialog's Unpair was on screen" 1
wait_line "$m" 'link: state=not_paired' "$UP_WAIT"; check "unpair: the link reads not paired" $?
since "$m" >"$out/unpair.logcat"
grep -E 'link: result type=unpair ok=true' "$out/unpair.logcat" >/dev/null && grep -F 'link: unpaired pins=cleared key=deleted' "$out/unpair.logcat" >/dev/null
check "unpair: Claudesk answered it, then the pins and the key were deleted" $?
grep -F 'unpaired: pin removed, server key replaced' "$out/standin.log" >/dev/null; check "unpair: the stand-in removed the pin" $?
shot panel-unpaired
m="$(mark)"
relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun true --ez linkExportCert true >/dev/null 2>&1
wait_line "$m" 'link: cert exported' 20
key="$(grep -m1 -oE 'gen_ms=[a-z0-9]+' <<<"$(since "$m")")" || key=""
[[ "$key" =~ ^gen_ms=[0-9]+$ ]]; check "unpair: the next key is a new one ($key)" $?

since "$m0" >"$out/logcat-all.txt"
link_hygiene "$out/logcat-all.txt" "$out/standin.log" || { echo "hygiene failed" >&2; exit 6; }
echo "drive-panel: $mode, $fails failed"
exit $((fails > 0))
