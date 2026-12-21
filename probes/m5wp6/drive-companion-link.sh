#!/usr/bin/env bash
# M5 WP6: Companion over the Claudesk link, on the phone, against the WP3 stand-in (never the real Claudesk).
#
#   bash probes/m5wp6/drive-companion-link.sh <mode> <out>
#     tiles       fixture companion-tiles (alpha idle, beta running at center stage, gamma awaiting_input): the
#                 tiles read tile-1-idle, tile-2-running-center, tile-3-awaiting_input, their names, tiles 4–9 empty and
#                 disabled; then the fixture's status push (alpha → background_work, 20 s) and reorder (gamma, alpha,
#                 beta; 22 s) → the tiles follow
#     keys-tiles  dry_tap tile 3, New, Focus Claudesk → the stand-in logs focus_workspace ws-3, new_workspace,
#                 activate, in that order; the outline moves to tile 3; logcat names keys only (no name, no id)
#     down        the stand-in stopped → within 30 s every tile, New and Focus Claudesk read disabled while the
#                 shortcut row stays enabled (the HID dry run); a tap on a disabled tile adds no request
#     surface     the stand-in answers activate with surface_absent → the Companion screen shows its words
#                 (companion-notice) and logcat carries only code=surface_absent
#     nine        fixture companion-nine (ten 40-character names): nine tiles, no 10th; the safe-area guard passes;
#                 a screenshot (tiles.png) for the clipping look
#     all         every mode above in order
#   env: PORT (default random 20000-39999; never 47823/47824), UP_WAIT=25 (s), APK, STAMP
#   Self-test (stub adb, no phone): probes/m5wp6/test-drive-companion-link.sh
#
# Each run: preflight (one phone, unlocked, the release app not in front), install the debug APK if it changed, export
# the phone's link certificate (the stand-ins pin it), then per mode start a stand-in bound to the Mac's ONE tailnet
# address and seed the phone's pins with it (`--es linkSeed`, which replaces any pairing, e.g. Claudesk's dev build),
# and ABORT unless the stand-in logged the phone's connection: nothing here can reach the real Claudesk. The app runs in
# the HID dry run with the HID link off (`--ez hidDisconnect true --ez hidDryRun true`): nothing reaches the Mac.
# Mid-run assertions read the phone's log buffer (`adb logcat -d`), marked by the phone's clock.
#
# Safety: taps only through dry_tap (lib-adb-guard: the dry-run banner on the app's own window, then guard); starts
# only the app's MainActivity, with relaunch; no text, no keys, no Mac focus. At exit the stand-ins are killed, the dry
# run is turned off and the link held off (`linkOff`). Raw results: <out>/ (keep it under the gitignored
# probes/m5wp6/run-*/). Logs are hygiene-checked (no address, .local name or fingerprint; no workspace name).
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
pkg=com.claudesk.companion.debug
release=com.claudesk.companion
apk="${APK:-$root/app/build/outputs/apk/debug/app-debug.apk}"
INSTALL_TIMEOUT="${INSTALL_TIMEOUT:-45}"
UP_WAIT="${UP_WAIT:-25}"
FIX="$root/probes/m5wp3/fixtures"
MODES="tiles keys-tiles down surface nine"

mode="${1:-}"; out="${2:-}"
case " $MODES all " in *" $mode "*) ;; *) mode="" ;; esac
[[ -n "$mode" && -n "$out" ]] || { echo "usage: $0 ${MODES// /|}|all <out>" >&2; exit 2; }
PORT="${PORT:-$((20000 + RANDOM % 20000))}"
case "$PORT" in 47823 | 47824) echo "refusing Claudesk's own port $PORT" >&2; exit 2 ;; esac
mkdir -p "$out"
out="$(cd "$out" && pwd)"

ash() { adb shell "$@" </dev/null; }
front() {
  local w c
  w="$(ash dumpsys window)"
  c="$(grep -m1 mCurrentFocus <<<"$w" | grep -m1 -oE '[A-Za-z0-9_.]+/[A-Za-z0-9_.$]+')" || true
  echo "${c:-unknown}"
}
mark() { ash "date +'%m-%d %H:%M:%S.%N'" | cut -c1-18; }
since() { adb logcat -d -s 'Companion:*' -T "$1" </dev/null 2>/dev/null | grep -E 'link: |companion |pair: ' || true; }
wait_line() { # <mark> <regex> <secs>: prints the last matching line
  local m="$1" pat="$2" limit="$3" t=0 lines hit
  while ((t < limit)); do
    lines="$(since "$m")"
    hit="$(grep -E "$pat" <<<"$lines" | tail -1)" || true
    if [[ -n "$hit" ]]; then echo "$hit"; return 0; fi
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

# dump: the screen's nodes (nodes.py: tag, description, text, state, centre) into $out/nodes.txt; retried until the
# Companion screen is in it (a blank or stale dump never passes as "nothing there"; memory uiautomator-blank-dumps).
dump() {
  local t
  for t in 1 2 3 4 5 6; do
    ash rm -f /sdcard/wp6-ui.xml >/dev/null 2>&1
    ash uiautomator dump /sdcard/wp6-ui.xml >/dev/null 2>&1
    adb exec-out cat /sdcard/wp6-ui.xml </dev/null >"$out/ui.xml" 2>/dev/null
    if python3 -I "$here/nodes.py" "$out/ui.xml" "$pkg" >"$out/nodes.txt" 2>/dev/null &&
      grep -F $'\tFocus Claudesk\t' "$out/nodes.txt" >/dev/null; then
      return 0
    fi
    sleep 1
  done
  return 1
}
# row <tag-regex|desc>: the first node line whose tag matches (^…$) or whose description equals it
row() { awk -F'\t' -v k="$1" '($1 ~ "^" k "$") || $2 == k { print; exit }' "$out/nodes.txt"; }
centre() { row "$1" | cut -f5; }
state() { row "$1" | cut -f4; }
tap() { # <tag-regex|desc>: dry_tap its centre
  local xy x y
  xy="$(centre "$1")"
  [[ -n "$xy" ]] || return 1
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

pids=()
spid=""
cleanup() {
  for p in "${pids[@]:-}"; do [[ -n "$p" ]] && kill "$p" 2>/dev/null; done
  relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun false --ez linkOff true >/dev/null 2>&1
  return 0
}
trap cleanup EXIT

# The phone's link certificate, for the stand-ins' pins (linkExportCert writes files/link/client.pem).
m0="$(mark)"
relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun true --es uiMode Companion --ez linkExportCert true >/dev/null 2>&1 ||
  { echo "ABORT: the app never took focus (front: $(front))" >&2; exit 4; }
wait_line "$m0" 'link: cert exported' 20 >/dev/null || {
  relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun true --es uiMode Companion --ez linkExportCert true >/dev/null 2>&1
  wait_line "$m0" 'link: cert exported' 20 >/dev/null || { echo "ABORT: no 'link: cert exported' (front: $(front))" >&2; exit 4; }
}
mkdir -p "$out/pins"
adb exec-out run-as "$pkg" cat files/link/client.pem >"$out/pins/phone.pem" </dev/null 2>/dev/null
[[ -s "$out/pins/phone.pem" ]] || { echo "ABORT: the phone's link certificate didn't export" >&2; exit 4; }

port="$PORT"
# standin <name> <fixture> <args…>: a stand-in on the tailnet address and $port, pinning the phone; sets spid, fp.
standin() {
  local name="$1" fixture="$2"; shift 2
  local ready="${out:?}/${name:?}.ready"
  [[ -f "$ready" ]] && rm -f "$ready"
  python3 -I "$root/probes/m5wp3/fake-claudesk.py" --bind "$addr" --port "$port" --dir "$out/$name" \
    --pins "$out/pins" --fixture "$FIX/$fixture" --ready-file "$ready" "$@" >>"$out/$name.log" 2>&1 &
  local pid=$!
  pids+=("$pid")
  for _ in $(seq 1 100); do [[ -f "$ready" ]] && break; kill -0 "$pid" 2>/dev/null || break; sleep 0.05; done
  [[ -f "$ready" ]] || { echo "ABORT: the stand-in '$name' never became ready (see $out/$name.log)" >&2; exit 2; }
  fp="$(cat "$out/$name/server.sha256")"
  spid=$pid
}
stop_standin() { kill "$spid" 2>/dev/null; wait "$spid" 2>/dev/null; return 0; }
next_port() { port=$((port + 2)); }
# link_up <name>: seed the phone with the running stand-in, then wait until the phone is up on it AND the stand-in
# logged the phone's authenticated connection (else ABORT: the phone may be talking to something else). Sets $up_mark
# (never call it inside $(…): its exit would leave only the subshell).
up_mark=""
link_up() {
  local name="$1" m
  m="$(mark)"
  relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun true --es uiMode Companion \
    --es linkSeed "'claudesk-companion://pair?v=1&ts=$addr:$port&fp=$fp'" >/dev/null 2>&1
  wait_line "$m" 'link: state=up leg=tailnet' "$UP_WAIT" >/dev/null &&
    wait_line "$m" 'link: workspaces n=' 10 >/dev/null || { echo "ABORT: the link never came up on the stand-in '$name'" >&2; exit 4; }
  grep -E '^conn open authenticated' "$out/$name.log" >/dev/null ||
    { echo "ABORT: the stand-in '$name' saw no authenticated connection: the phone isn't talking to it" >&2; exit 4; }
  up_mark="$m"
}
requests() { # <name>: the stand-in's request types (and ws), one per line, pings and pongs left out
  python3 -I - "$out/$1/requests.jsonl" <<'PY' 2>/dev/null || true
import json, sys
for l in open(sys.argv[1]):
    r = json.loads(l)
    if r.get("type") in ("ping", "pong"):
        continue
    print(r.get("type"), r.get("ws", "-"), "ok" if r.get("ok") else "code=" + str(r.get("code")))
PY
}

mode_tiles() {
  standin tiles companion-tiles.json
  link_up tiles
  local m="$up_mark"
  dump || { check "tiles: the Companion screen was dumped" 1; stop_standin; next_port; return; }
  cp "$out/nodes.txt" "$out/tiles-before.txt"
  [[ -n "$(row 'tile-1-idle')" && -n "$(row 'tile-2-running-center')" && -n "$(row 'tile-3-awaiting_input')" ]]
  check "tiles: slot 1 alpha idle, slot 2 beta running at center stage, slot 3 gamma awaiting input" $?
  [[ "$(row 'tile-1-idle' | cut -f3)" == *alpha* && "$(row 'tile-2-running-center' | cut -f3)" == *beta* && "$(row 'tile-3-awaiting_input' | cut -f3)" == *gamma* ]]
  check "tiles: each tile shows its workspace's name ($(row 'tile-1-idle' | cut -f3) / $(row 'tile-2-running-center' | cut -f3) / $(row 'tile-3-awaiting_input' | cut -f3))" $?
  local n bad=0
  for n in 4 5 6 7 8 9; do [[ "$(state "tile-$n-empty")" == disabled ]] || bad=1; done
  for n in 1 2 3; do [[ "$(state "tile-$n-[a-z_]+(-center)?")" == enabled ]] || bad=1; done
  [[ $bad == 0 ]]; check "tiles: tiles 1–3 enabled, 4–9 empty and disabled" $?
  [[ "$(state 'Workspace new')" == enabled && "$(state 'Focus Claudesk')" == enabled ]]; check "tiles: New and Focus Claudesk enabled" $?
  shot tiles-before
  wait_line "$m" 'link: status state=background_work' 30 >/dev/null; local r1=$?
  sleep 3
  dump
  cp "$out/nodes.txt" "$out/tiles-after.txt"
  [[ $r1 == 0 && -n "$(row 'tile-1-awaiting_input')" && -n "$(row 'tile-2-background_work')" && -n "$(row 'tile-3-running-center')" ]]
  check "tiles: after the status push and the reorder → gamma, alpha (background work), beta (center)" $?
  [[ "$(row 'tile-2-background_work' | cut -f3)" == *alpha* ]]; check "tiles: the renamed slot shows alpha's name" $?
  shot tiles-after
  since "$m" >"$out/tiles.logcat"
  stop_standin; next_port
}

mode_keys_tiles() {
  standin keystiles companion-tiles.json
  link_up keystiles
  local m="$up_mark"
  dump || { check "keys-tiles: the Companion screen was dumped" 1; stop_standin; next_port; return; }
  local mk; mk="$(mark)"
  tap 'tile-3-awaiting_input' || check "keys-tiles: tile 3 was on screen" 1
  wait_line "$mk" 'companion key=agent3' 10 >/dev/null
  tap 'Workspace new' || check "keys-tiles: New was on screen" 1
  wait_line "$mk" 'companion key=newWorkspace' 10 >/dev/null
  tap 'Focus Claudesk' || check "keys-tiles: Focus Claudesk was on screen" 1
  wait_line "$mk" 'link: result type=activate' 10 >/dev/null
  sleep 1
  requests keystiles >"$out/keystiles-requests.txt"
  [[ "$(cat "$out/keystiles-requests.txt")" == "$(printf 'focus_workspace ws-3 ok\nnew_workspace - ok\nactivate - ok')" ]]
  check "keys-tiles: the stand-in got focus_workspace ws-3, new_workspace, activate, in order ($(tr '\n' ';' <"$out/keystiles-requests.txt"))" $?
  since "$mk" >"$out/keystiles.logcat"
  grep -F 'companion key=agent3' "$out/keystiles.logcat" >/dev/null && grep -F 'companion key=newWorkspace' "$out/keystiles.logcat" >/dev/null &&
    grep -F 'companion key=focusClaudesk' "$out/keystiles.logcat" >/dev/null
  check "keys-tiles: logcat names the keys (agent3, newWorkspace, focusClaudesk)" $?
  if grep -E 'alpha|beta|gamma|ws-[0-9]' "$out/keystiles.logcat" >/dev/null; then false; else true; fi
  check "keys-tiles: no workspace name or id in logcat" $?
  sleep 1
  dump
  [[ -n "$(row 'tile-3-awaiting_input-center')" && -z "$(row 'tile-2-running-center')" ]]; check "keys-tiles: the outline moved to tile 3 (Claudesk's new center stage)" $?
  stop_standin; next_port
}

mode_down() {
  standin down companion-tiles.json
  link_up down
  local m="$up_mark"
  stop_standin
  local t=0 n bad
  while ((t < 30)); do
    dump
    bad=0
    for n in 1 2 3; do [[ "$(state "tile-$n-[a-z_]+(-center)?")" == disabled || -n "$(row "tile-$n-empty")" ]] || bad=1; done
    [[ "$(state 'Workspace new')" == disabled && "$(state 'Focus Claudesk')" == disabled ]] || bad=1
    [[ $bad == 0 ]] && break
    sleep 2; t=$((t + 2))
  done
  [[ $bad == 0 ]]; check "down: the stand-in stopped → every tile, New and Focus Claudesk disabled (~${t}s)" $?
  [[ "$(state 'Shortcut ⌘Tab')" == enabled && "$(state 'Esc key')" == enabled ]]; check "down: the shortcut row stays enabled (HID dry run)" $?
  local before after
  before="$(wc -l <"$out/down/requests.jsonl" 2>/dev/null || echo 0)"
  tap 'Workspace new' || true # disabled: dry_tap still touches; the app must send nothing
  sleep 2
  after="$(wc -l <"$out/down/requests.jsonl" 2>/dev/null || echo 0)"
  [[ "$before" == "$after" ]]; check "down: a tap on a disabled link key adds no request ($before → $after)" $?
  shot down
  since "$m" >"$out/down.logcat"
  next_port
}

mode_surface() {
  standin surface companion-tiles.json --fault reject=activate:surface_absent
  link_up surface
  local m="$up_mark"
  dump
  local mk; mk="$(mark)"
  tap 'Focus Claudesk' || check "surface: Focus Claudesk was on screen" 1
  wait_line "$mk" 'link: result type=activate ok=false code=surface_absent' 10 >/dev/null; check "surface: the phone logged activate → code=surface_absent" $?
  sleep 1
  dump
  local words
  words="$(row 'companion-notice' | cut -f3)"
  [[ "$words" == "That isn't available in this workspace right now." ]]; check "surface: the notice shows Claudesk's own words (\"$words\")" $?
  shot surface-notice
  since "$mk" >"$out/surface.logcat"
  if grep -F "available in this workspace" "$out/surface.logcat" >/dev/null; then false; else true; fi
  check "surface: Claudesk's message never reaches logcat (code only)" $?
  sleep 6
  dump
  [[ "$(row 'companion-notice' | cut -f3)" == - ]]; check "surface: the notice clears after ~6 s" $?
  stop_standin; next_port
}

mode_nine() {
  standin nine companion-nine.json
  link_up nine
  local m="$up_mark"
  dump
  local n bad=0
  for n in 1 2 3 4 5 6 7 8 9; do [[ -n "$(row "tile-$n-[a-z_]+(-center)?")" && -z "$(row "tile-$n-empty")" ]] || bad=1; done
  [[ $bad == 0 ]]; check "nine: nine full tiles (the 10th workspace, slot null, has none)" $?
  "$root/scripts/check-ui-safe-area.sh" "$pkg" "Focus Claudesk" >"$out/safe-area.txt" 2>&1
  check "nine: every node inside the safe area ($(tail -1 "$out/safe-area.txt"))" $?
  shot tiles-nine
  stop_standin; next_port
}

case "$mode" in
  all) for f in $MODES; do "mode_${f//-/_}"; done ;;
  *) "mode_${mode//-/_}" ;;
esac
since "$m0" >"$out/logcat-all.txt"
logs=("$out/logcat-all.txt")
for f in "$out"/*.log "$out"/*.logcat; do [[ -f "$f" ]] && logs+=("$f"); done
link_hygiene "${logs[@]}" || { echo "hygiene failed" >&2; exit 6; }
if grep -E 'alpha|beta|gamma|workspace-[0-9]' "$out/logcat-all.txt" >/dev/null; then false; else true; fi
check "no workspace name in the phone's log" $?
echo "drive-companion-link: $mode, $fails failed"
exit $((fails > 0))
