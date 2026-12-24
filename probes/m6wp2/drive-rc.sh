#!/usr/bin/env bash
# M6 WP2: the RC key on the phone, against the WP3 stand-in (never the real Claudesk).
#
#   bash probes/m6wp2/drive-rc.sh <mode> <out>
#     outcomes  one stand-in, one tap per outcome (--fault remote-session=<list>): on, slow, failed, bad-id, waiting,
#               silent, late. Each ends with its log line (`companion rc outcome=…`) and its notice (none for an open),
#               and RC is enabled again. While slow waits: RC reads "RC…" and is off, and the key 1 still goes out. A push
#               that comes after the 25 s limit, while the next tap waits, is ignored. The Claude app never opens (`--ez rcRecordOpen true`).
#     look      alpha offers RC, gamma doesn't → no RC key; the safe-area guard passes with "RC" and with "RC…", and
#               screenshots of both and of the longest notice (rc.png, rc-waiting.png, rc-notice.png) for the clipping look; the stand-in stopped → RC there, off
#     away      RC tapped, then the phone's home screen before the push (3 s) → nothing opens, the log says
#               not_in_front, and nothing opens on the return
#     all       outcomes, look, away
#     real      ONLY with the operator's OK (ALLOW_OPEN=1) and SESSION_ID_FILE=<file with the ID of a session of ours
#               with Remote Control on>: one tap opens it in the Claude app, which is then in front. Not part of `all`
#   env: as probes/lib-companion-link.sh (PORT, UP_WAIT, APK, STAMP). Self-test: probes/m6wp2/test-drive-rc.sh
#
# Safety, setup and exit codes: probes/m5wp6/drive-companion-link.sh's, through the shared library (dry_tap only, the
# HID dry run on and the HID link off, the operator's pairing set aside and put back). SESSION_ID_FILE is read by the
# stand-in and never printed; the log check fails on any session ID.
# SC2319: `[[ … ]]; check "…" $?` passes the test's own result on purpose. SC2154: the library sets pkg, up_mark, …
# shellcheck disable=SC2319,SC2154
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../.." && pwd)"
# shellcheck source=../../scripts/lib-adb-guard.sh
. "$root/scripts/lib-adb-guard.sh"
# shellcheck source=../lib-link-hygiene.sh
. "$here/../lib-link-hygiene.sh"
# shellcheck source=../lib-link-pins.sh
. "$here/../lib-link-pins.sh"
# shellcheck source=../lib-companion-link.sh
. "$here/../lib-companion-link.sh"
MODES="outcomes look away"
CLAUDE=com.anthropic.claude

mode="${1:-}"; out="${2:-}"
case " $MODES all real " in *" $mode "*) ;; *) mode="" ;; esac
[[ -n "$mode" && -n "$out" ]] || { echo "usage: $0 ${MODES// /|}|all|real <out>" >&2; exit 2; }
if [[ "$mode" == real ]]; then
  [[ "${ALLOW_OPEN:-0}" == 1 ]] || { echo "real opens the Claude app on the operator's phone: ask first, then ALLOW_OPEN=1" >&2; exit 2; }
  [[ -s "${SESSION_ID_FILE:-}" ]] || { echo "real needs SESSION_ID_FILE" >&2; exit 2; }
fi
PORT="${PORT:-$((20000 + RANDOM % 20000))}"
case "$PORT" in 47823 | 47824) echo "refusing Claudesk's own port $PORT" >&2; exit 2 ;; esac
mkdir -p "$out"
out="$(cd "$out" && pwd)"
for f in "$out"/*.log "$out"/*/requests.jsonl; do [[ -f "$f" ]] && rm -f "$f"; done
record=true; [[ "$mode" == real ]] && record=false
CL_UP_ARGS=(--ez rcRecordOpen "$record")
CL_EXIT_ARGS=(--ez rcRecordOpen false)
cl_preflight

has_id() { # <file>: a session ID in it? Only the app's own word is taken out, never the rest of its line.
  sed -E 's/session_restore([^A-Za-z0-9_]|$)/\1/g' "$1" | grep -E '(cse|session)_[A-Za-z0-9]+|not/a session' >/dev/null
}

cap() { # the RC key's caption: the first text inside its bounds (a key's own row carries none)
  python3 -I - "$out/ui.xml" <<'PY'
import re, sys, xml.etree.ElementTree as ET
def box(n):
    m = re.findall(r"-?\d+", n.get("bounds", ""))
    return [int(x) for x in m] if len(m) == 4 else None
nodes = list(ET.parse(sys.argv[1]).iter("node"))
rc = next((box(n) for n in nodes if n.get("content-desc") == "Command RC"), None)
for n in nodes if rc else []:
    b = box(n)
    if n.get("text") and b and b[0] >= rc[0] and b[1] >= rc[1] and b[2] <= rc[2] and b[3] <= rc[3]:
        print(n.get("text"))
        break
PY
}

# one <name> <outcome in the log> <notice, or -> <secs>: tap RC, wait for its end, read the notice and the key
one() {
  local name="$1" want="$2" words="$3" limit="$4" mk line text
  dump || { check "$name: the Companion screen was dumped" 1; return; }
  mk="$(mark)"
  tap 'Command RC' || { check "$name: RC was on screen" 1; return; }
  [[ "$name" == slow ]] && while_waiting
  line="$(wait_line "$mk" 'companion rc outcome=' "$limit")"
  dump
  text="$(row companion-notice | cut -f3)"
  [[ "$line" == *"outcome=$want ms="* ]]; check "$name: ends as $want (${line##*companion })" $?
  if [[ "$words" == - ]]; then [[ "$text" == - || "$text" == *" → "* ]]; else [[ "$text" == "$words"* ]]; fi
  check "$name: the notice (\"$text\")" $?
  [[ "$(state 'Command RC')" == enabled && "$(cap)" == RC ]]; check "$name: RC works again" $?
}
while_waiting() {
  local mk; mk="$(mark)"
  dump
  [[ "$(state 'Command RC')" == disabled && "$(cap)" == "RC…" ]]
  st=$?; check "slow: while it waits RC reads \"$(cap)\" and is $(state 'Command RC')" $st
  tap 'Type 1'
  wait_line "$mk" 'link: result type=keys ok=true' 5 >/dev/null; check "slow: … and the key 1 still goes out" $?
}

mode_outcomes() {
  # slow: long enough for a dump and a tap. late: 40 s, so its push comes while the next tap waits
  # (that tap comes a few seconds after the 25 s limit, and its own push 20 s later).
  standin outcomes companion-rc.json --fault remote-session=on,slow:9,failed,bad-id,waiting,silent,late:40,slow:20
  link_up outcomes
  local m="$up_mark" mk
  one on opening - 10
  one slow opening - 20
  one failed failed "Remote Control didn't connect." 10
  one bad-id bad_id "Claudesk sent a session this phone can't open." 10
  one waiting refused "The session is waiting for an answer. Answer it first." 10
  one silent timed_out "Claudesk didn't open Remote Control in time." 35
  mk="$(mark)"
  one late timed_out "Claudesk didn't open Remote Control in time." 35
  one again opening - 35
  since "$mk" >"$out/late.logcat"
  [[ "$(grep -oE 'outcome=(timed_out|opening)|push ignored' "$out/late.logcat" | tr '\n' ' ')" == "outcome=timed_out push ignored outcome=opening " ]]
  check "late: its push comes while the next tap waits and is ignored; that tap's own push opens" $?
  since "$m" >"$out/outcomes.logcat"
  [[ "$(grep -c 'companion rc open recorded' "$out/outcomes.logcat" || true)" == 3 ]]; check "outcomes: three opens recorded (on, slow, again), no more" $?
  [[ "$(requests outcomes | grep -c '^run_command ws-1 .*remote_session')" == 8 ]]; check "outcomes: eight taps, eight requests, all for alpha" $?
  stop_standin; next_port
}

safe() { # <name>
  "$root/scripts/check-ui-safe-area.sh" "$pkg" "Focus Claudesk" >"$out/$1.txt" 2>&1
  local st=$?; check "look: every node inside the safe area, $1 ($(tail -1 "$out/$1.txt"))" $st
}
mode_look() {
  standin look companion-rc.json --fault remote-session=waiting,silent
  link_up look
  dump || { check "look: the Companion screen was dumped" 1; stop_standin; next_port; return; }
  [[ "$(state 'Command RC')" == enabled && "$(cap)" == RC ]]; check "look: alpha offers it → RC on" $?
  safe rc-row; shot rc
  local mk; mk="$(mark)" # the longest notice, for the clipping look
  tap 'Command RC' || check "look: RC was on screen" 1
  wait_line "$mk" 'companion rc outcome=refused' 10 >/dev/null; check "look: refused, its notice on screen" $?
  shot rc-notice
  tap 'Command RC' || check "look: RC was on screen" 1
  sleep 1; shot rc-waiting; safe rc-row-waiting
  tap 'tile-3-idle' || check "look: tile 3 was on screen" 1
  sleep 2; dump
  [[ -n "$(row 'tile-3-idle-center')" && -z "$(row 'Command RC')" && -n "$(row 'Command Clear')" ]]
  check "look: gamma doesn't offer it → no RC key" $?
  stop_standin
  local t=0
  while ((t < 30)); do dump; [[ "$(state 'Command RC')" == disabled ]] && break; sleep 2; t=$((t + 2)); done
  [[ "$(state 'Command RC')" == disabled ]]; check "look: the link down → RC there and off (~${t}s)" $?
  next_port
}

mode_away() {
  standin away companion-rc.json --fault remote-session=slow:3
  link_up away
  local mk; mk="$(mark)"
  dump
  tap 'Command RC' || check "away: RC was on screen" 1
  wait_line "$mk" 'link: result type=run_command ok=true' 5 >/dev/null; check "away: accepted while Companion was in front" $?
  ash am start -a android.intent.action.MAIN -c android.intent.category.HOME >/dev/null 2>&1
  local line; line="$(wait_line "$mk" 'companion rc outcome=' 15)"
  [[ "$line" == *outcome=not_in_front* ]]; check "away: the push came with the home screen up (${line##*companion })" $?
  relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun true --es uiMode Companion --ez rcRecordOpen true >/dev/null 2>&1
  sleep 4
  since "$mk" >"$out/away.logcat"
  if grep -F 'companion rc open' "$out/away.logcat" >/dev/null; then false; else true; fi
  check "away: nothing opened, then or on the return" $?
  stop_standin; next_port
}

mode_real() {
  standin real companion-rc.json --session-id-file "$SESSION_ID_FILE"
  link_up real
  local mk; mk="$(mark)"
  dump
  tap 'Command RC' || check "real: RC was on screen" 1
  wait_line "$mk" 'companion rc open sent' 10 >/dev/null; check "real: the app sent the open" $?
  sleep 3
  local f; f="$(front)"
  [[ "$f" == "$CLAUDE"/* ]]; check "real: the Claude app is in front (${f%%/*})" $?
  sleep 5 # the session loads
  echo "look at the phone: is it the right session? (no screenshot: it is the operator's app)"
  sleep "${LOOK_SECS:-20}" # then the exit trap brings our app back
  stop_standin; next_port
}

case "$mode" in
  all) for f in $MODES; do "mode_$f"; done ;;
  *) "mode_$mode" ;;
esac
since "$m0" >"$out/ids.txt"
! has_id "$out/ids.txt"
check "no session ID in the app's log" $?
cl_finish drive-rc "$mode"
