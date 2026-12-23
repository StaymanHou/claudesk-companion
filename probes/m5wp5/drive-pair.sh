#!/usr/bin/env bash
# M5 WP5 Phase 2: drives the debug app's pairing (link/PairingFlow, LinkHub.pairUri / unpair) against the WP3 stand-in
# in pairing mode (probes/m5wp3/fake-claudesk.py --pair), with the scan bypassed by the debug `pairPayload` extra.
#
#   bash probes/m5wp5/drive-pair.sh <mode> <out>
#     ok           --pair --confirm yes → connecting(tailnet) → awaiting_confirm → paired → link up on the SAME
#                  connection (the stand-in saw one pairing connection carry on, no second one); then the stand-in is
#                  restarted without --pair (its pins kept) and a reconnect comes up: both sides kept their pins
#     declined     --confirm no → pair: state=declined
#     wrong        the URI's code altered → the stand-in closes with no result → pair: state=code_refused
#     not-pairing  a stand-in with no pairing open → it refuses the unpinned phone → pair: state=not_pairing
#     unreachable  a port nothing listens on → pair: state=unreachable within 12 s
#     mismatch     the URI's fp altered → pair: state=key_mismatch, nothing sent to the stand-in
#     replace      paired to A; a re-pair with C declined → up on A again (D-f, the old pins); a re-pair with B
#                  confirmed → up on B
#     unpair       paired, then the debug linkForget (LinkHub.unpair) → the stand-in answers one `unpair`, the phone
#                  logs `link: unpaired pins=cleared key=deleted` and `link: state=not_paired`
#     lan-only     (M5 WP6, Claudesk M21 WP5) a stand-in on the Mac's Wi-Fi address with a Wi-Fi-only code (`lan=`, no
#                  `ts=`) → connecting(wifi) with no tailnet attempt → paired → up on the Wi-Fi leg; then a reconnect
#                  with the stored Wi-Fi-only pins tries the Wi-Fi leg alone. Grants ACCESS_LOCAL_NETWORK for the run
#                  (restored at exit); needs the phone and the Mac on one network
#     all          every mode above in order (under 2 min on the Pixel, 2026-12-21)
#   env: PORT (default random 20000-39999; never 47823/47824), UP_WAIT=25 (s), APK, STAMP
#   Self-test (stub adb, no phone): probes/m5wp5/test-drive-pair.sh
#
# Each run: preflight (one phone, unlocked, the release app not in front), install the debug APK if it changed, start
# the debug app with the HID link off (`--ez hidDisconnect true`: nothing reaches the Mac), start a stand-in bound to
# the Mac's ONE tailnet address, and hand the phone its payload.uri inside the `pairPayload` extra. Assertions read
# the phone's log buffer from a mark on the phone's clock. Every saved log is checked with link_hygiene (no address,
# .local name or fingerprint) plus a grep for the pairing code and the phone's label, which may appear nowhere.
#
# Safety: no `adb shell input` (intents only), no Mac focus, no typing on the Mac. The URI reaches the phone only in
# the extra; nothing here prints it. Raw results: <out>/ (keep it under the gitignored probes/m5wp5/run-*/). At exit
# the stand-ins are killed and the real pairing is put back (probes/lib-link-pins.sh) unless KEEP_LINK=1. `unpair` (and
# so `all`) deletes the link key, which only a re-pair by the operator repairs: both need ALLOW_REPAIR=1.
# Exit: 0 pass, 1 a check failed, 2 usage/setup, 3 install blocked, 4 the app never answered, 5 phone locked or busy,
# 6 hygiene failed.
# SC2319: `[[ … ]]; check "…" $?` passes the test's own result on purpose.
# shellcheck disable=SC2319
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=../lib-link-hygiene.sh
. "$here/../lib-link-hygiene.sh"
# shellcheck source=../lib-link-pins.sh
. "$here/../lib-link-pins.sh"
: "${pins_saved:=0}" # set by link_pins_save
root="$(cd "$here/../.." && pwd)"
pkg=com.claudesk.companion.debug
act="$pkg/com.claudesk.companion.MainActivity"
release=com.claudesk.companion
apk="${APK:-$root/app/build/outputs/apk/debug/app-debug.apk}"
INSTALL_TIMEOUT="${INSTALL_TIMEOUT:-45}"
UP_WAIT="${UP_WAIT:-25}"
FIXTURE="$root/probes/m5wp3/fixtures/static.json"
MODES="ok declined wrong not-pairing unreachable mismatch replace unpair lan-only"

mode="${1:-}"; out="${2:-}"
case " $MODES all " in *" $mode "*) ;; *) mode="" ;; esac
[[ -n "$mode" && -n "$out" ]] || { echo "usage: $0 ${MODES// /|}|all <out>" >&2; exit 2; }
PORT="${PORT:-$((20000 + RANDOM % 20000))}"
case "$PORT" in 47823 | 47824) echo "refusing Claudesk's own port $PORT" >&2; exit 2 ;; esac
link_pins_repair_gate "$mode" unpair all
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
# This run's app lines (link and pairing) since mark $1.
since() { adb logcat -d -s 'Companion:*' -T "$1" </dev/null 2>/dev/null | grep -E 'link: |pair: ' || true; }
# Waits up to $3 s for a line matching $2 (extended regex) since mark $1; prints it.
wait_line() {
  local m="$1" pat="$2" limit="$3" t=0 lines hit
  while ((t < limit)); do
    lines="$(since "$m")"
    hit="$(grep -E "$pat" <<<"$lines" | tail -1)" || true
    if [[ -n "$hit" ]]; then echo "$hit"; return 0; fi
    sleep 1; t=$((t + 1))
  done
  return 1
}
app_am() { ash am start -f 0x10008000 -n "$act" --ez hidDisconnect true "$@" >/dev/null 2>&1; }
# The URI goes inside single quotes: the device shell re-parses `adb shell` arguments, and '&' would split it.
pair() { ash "am start -f 0x10008000 -n $act --ez hidDisconnect true --es pairPayload '$1'" >/dev/null 2>&1; }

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
lan=""
need_lan() {
  local wifi_if
  wifi_if="${MAC_IF:-$(networksetup -listallhardwareports 2>/dev/null | awk '/Hardware Port: Wi-Fi/ { getline; print $2; exit }')}"
  lan="$(ipconfig getifaddr "${wifi_if:-en1}" 2>/dev/null || true)"
  [[ -n "$lan" ]] || { echo "ABORT: no Wi-Fi address on the Mac (lan-only needs the phone and the Mac on one network)" >&2; exit 2; }
}
perm=android.permission.ACCESS_LOCAL_NETWORK
grant0="$(ash dumpsys package "$pkg" | grep -oE "$perm: granted=(true|false)" | sed -n 1p)"

# Did the app answer? linkReconnect always logs `link: debug reconnect` (and clears a previous run's linkOff hold); a
# bare start may log nothing when the link's state doesn't change (a held-off link stays Off, silently).
m0="$(mark)"
app_am --ez linkReconnect true
wait_line "$m0" 'link: debug reconnect' 20 >/dev/null || { app_am --ez linkReconnect true; wait_line "$m0" 'link: debug reconnect' 20 >/dev/null; } ||
  { echo "ABORT: the app never answered (no 'link: debug reconnect'; front: $(front))" >&2; exit 4; }

pids=()
spid=""
cleanup() {
  for p in "${pids[@]:-}"; do [[ -n "$p" ]] && kill "$p" 2>/dev/null; done
  # lan-only grants the local-network permission: back to what it was before the run.
  if [[ "$grant0" == *granted=false* ]]; then ash pm revoke "$pkg" "$perm" >/dev/null 2>&1; fi
  if [[ -n "${KEEP_LINK:-}" ]]; then
    echo "KEEP_LINK: the stand-in's pins stay; the next run puts the real pairing back"
  elif [[ $pins_saved == 1 ]]; then
    link_pins_restore app_am
  else
    app_am --ez linkOff true
  fi
  return 0
}
trap cleanup EXIT
link_pins_save app_am || exit 4

port="$PORT"
next_port() { port=$((port + 2)); }
# standin <name> <args…>: a stand-in with run dir $out/<name> on the tailnet address (or $BIND) and $port; sets spid, fp.
standin() {
  local name="$1"; shift
  local ready="${out:?}/${name:?}.ready"
  [[ -f "$ready" ]] && rm -f "$ready"
  python3 -I "$root/probes/m5wp3/fake-claudesk.py" --bind "${BIND:-$addr}" --port "$port" --dir "$out/$name" \
    --fixture "$FIXTURE" --ready-file "$ready" "$@" >>"$out/$name.log" 2>&1 &
  local pid=$!
  pids+=("$pid")
  for _ in $(seq 1 100); do [[ -f "$ready" ]] && break; kill -0 "$pid" 2>/dev/null || break; sleep 0.05; done
  [[ -f "$ready" ]] || { echo "ABORT: the stand-in '$name' never became ready (see $out/$name.log)" >&2; exit 2; }
  fp="$(cat "$out/$name/server.sha256")"
  spid=$pid
}
stop_standin() { kill "$spid" 2>/dev/null; wait "$spid" 2>/dev/null; return 0; }
payload() { cat "$out/$1/payload.uri"; }
# The pairing code of a URI (for the hygiene grep only; never printed).
code_of() { sed -n 's/.*[?&]code=\([^&]*\).*/\1/p' <<<"$1"; }
codes=()

# pair_end <name> <uri> <expected end regex> <secs> → saves <name>.logcat, prints the end line
pair_end() {
  local name="$1" u="$2" want="$3" secs="$4" m line
  codes+=("$(code_of "$u")")
  m="$(mark)"
  pair "$u"
  line="$(wait_line "$m" 'pair: state=(paired|cancelled|invalid|unreachable|key_mismatch|not_pairing|code_refused|declined|timed_out|dropped|key_locked|local_network|other)' "$secs")" || line=""
  sleep 2
  since "$m" >"$out/$name.logcat"
  echo "${line#*pair: }"
  [[ "$line" =~ $want ]]
}

mode_ok() {
  standin ok --pair --confirm yes
  local end opens
  end="$(pair_end ok "$(payload ok)" 'pair: state=paired' 40)"; local r=$?
  [[ $r == 0 ]]; check "ok: paired ($end)" $?
  grep -E 'pair: state=connecting leg=tailnet' "$out/ok.logcat" >/dev/null &&
    grep -E 'pair: state=awaiting_confirm' "$out/ok.logcat" >/dev/null
  check "ok: connecting on the tailnet leg, then awaiting the Mac's Confirm" $?
  grep -E 'link: state=up leg=tailnet' "$out/ok.logcat" >/dev/null; check "ok: the link is up on the tailnet leg" $?
  grep -F 'pairing: confirmed, phone pinned; the connection carries on authenticated' "$out/ok.log" >/dev/null
  check "ok: the stand-in confirmed and carried the same connection on" $?
  opens="$(grep -cE '^conn open (pairing|authenticated)' "$out/ok.log" || true)"
  [[ "$opens" == 1 ]]; check "ok: one connection in all (no reconnect after pairing: $opens)" $?
  grep -E 'link: hello protocol=1 identity=dev' "$out/ok.logcat" >/dev/null && grep -E 'link: workspaces n=3' "$out/ok.logcat" >/dev/null
  check "ok: hello and the snapshot arrived on it" $?
  # Both sides kept their pins: the stand-in again without --pair (same dir and port), and a reconnect.
  stop_standin
  standin ok
  local m; m="$(mark)"
  app_am --ez linkReconnect true
  wait_line "$m" 'link: state=up leg=tailnet' "$UP_WAIT" >/dev/null; check "ok: after a restart without --pair, a reconnect comes up (pins kept on both sides)" $?
  stop_standin; next_port
}

mode_declined() {
  standin declined --pair --confirm no
  local end; end="$(pair_end declined "$(payload declined)" 'pair: state=declined' 40)"
  check "declined: --confirm no → declined ($end)" $?
  stop_standin; next_port
}

mode_wrong() {
  standin wrong --pair --confirm yes
  local u; u="$(payload wrong)"
  u="$(sed 's/\([?&]code=\)[^&]*/\1ZZZZZZZZZZZZZZZZZZZZZZZZZZ/' <<<"$u")"
  local end; end="$(pair_end wrong "$u" 'pair: state=code_refused' 40)"
  check "wrong: an altered code → code_refused ($end)" $?
  grep -F 'pairing: a pairing attempt failed' "$out/wrong.log" >/dev/null; check "wrong: the stand-in spent the code and closed" $?
  stop_standin; next_port
}

mode_not_pairing() {
  standin notpairing
  local u="claudesk-companion://pair?v=1&ts=$addr:$port&fp=$fp&code=NOTPAIRINGNOTPAIRINGNOTPAI"
  local end; end="$(pair_end notpairing "$u" 'pair: state=not_pairing' 40)"
  check "not-pairing: no pairing open → not_pairing ($end)" $?
  grep -E 'pair: attempt leg=tailnet why=refused:' "$out/notpairing.logcat" >/dev/null; check "not-pairing: classified as Claudesk's refusal (an alert)" $?
  stop_standin; next_port
}

mode_unreachable() {
  local dead=$((port + 1))
  local abfp u
  abfp="$(printf 'ab%.0s' $(seq 1 32))"
  u="claudesk-companion://pair?v=1&ts=$addr:$dead&fp=$abfp&code=UNREACHABLEUNREACHABLEUNRE"
  local t0 t1 end; t0=$(date +%s)
  end="$(pair_end unreachable "$u" 'pair: state=unreachable' 15)"; local r=$?
  t1=$(date +%s)
  [[ $r == 0 && $((t1 - t0)) -le 17 ]]; check "unreachable: nothing listening → unreachable ($end, ~$((t1 - t0)) s incl. the 2 s settle)" $?
  next_port
}

mode_mismatch() {
  standin mismatch --pair --confirm yes
  local u; u="$(payload mismatch)"
  u="$(sed "s/fp=[0-9a-f]*/fp=$(printf '0%.0s' $(seq 1 64))/" <<<"$u")"
  local end; end="$(pair_end mismatch "$u" 'pair: state=key_mismatch' 30)"
  check "mismatch: an altered fp → key_mismatch ($end)" $?
  if grep -F 'pairing: confirmed' "$out/mismatch.log" >/dev/null; then false; else true; fi
  check "mismatch: the stand-in never paired" $?
  stop_standin; next_port
}

mode_replace() {
  standin repA --pair --confirm yes
  local pa=$spid
  local end; end="$(pair_end repA "$(payload repA)" 'pair: state=paired' 40)"; check "replace: paired to A ($end)" $?
  next_port
  standin repC --pair --confirm no
  local pc=$spid m; m="$(mark)"
  end="$(pair_end repC "$(payload repC)" 'pair: state=declined' 40)"; check "replace: a re-pair declined by C ($end)" $?
  wait_line "$m" 'link: state=up leg=tailnet' "$UP_WAIT" >/dev/null; check "replace: … the link comes back on A's pins (D-f)" $?
  [[ "$(grep -cE '^conn open authenticated' "$out/repA.log" || true)" -ge 1 ]]; check "replace: … A saw the reconnect" $?
  kill "$pc" 2>/dev/null
  next_port
  standin repB --pair --confirm yes
  end="$(pair_end repB "$(payload repB)" 'pair: state=paired' 40)"; check "replace: a re-pair confirmed by B ($end)" $?
  grep -F 'link: closed leg=tailnet reason=pairing' "$out/repB.logcat" >/dev/null; check "replace: … the link to A closed for it" $?
  kill "$pa" 2>/dev/null; stop_standin; next_port
}

mode_unpair() {
  standin unpair --pair --confirm yes
  local end m; end="$(pair_end unpair "$(payload unpair)" 'pair: state=paired' 40)"; check "unpair: paired first ($end)" $?
  m="$(mark)"
  app_am --ez linkForget true
  wait_line "$m" 'link: state=not_paired' "$UP_WAIT" >/dev/null; local r=$?
  since "$m" >"$out/unpair-forget.logcat"
  [[ $r == 0 ]]; check "unpair: the link reads not paired" $?
  grep -E 'link: unpair up=true' "$out/unpair-forget.logcat" >/dev/null && grep -F 'link: unpaired pins=cleared key=deleted' "$out/unpair-forget.logcat" >/dev/null
  check "unpair: sent while up, then the pins and the key deleted" $?
  grep -E 'link: result type=unpair ok=true' "$out/unpair-forget.logcat" >/dev/null; check "unpair: Claudesk answered it ok" $?
  grep -F 'unpaired: pin removed, server key replaced' "$out/unpair.log" >/dev/null; check "unpair: the stand-in removed the pin" $?
  stop_standin; next_port
}

mode_lan_only() {
  need_lan
  ash pm grant "$pkg" "$perm" >/dev/null 2>&1
  BIND="$lan" standin lanonly --pair --confirm yes --lan-only
  local u end m; u="$(payload lanonly)"
  [[ "$u" == *"&lan="* && "$u" != *"ts="* ]]; check "lan-only: the stand-in's code has lan= and no ts=" $?
  end="$(pair_end lanonly "$u" 'pair: state=paired' 40)"; check "lan-only: paired ($end)" $?
  grep -E 'pair: state=connecting leg=wifi' "$out/lanonly.logcat" >/dev/null &&
    ! grep -E 'pair: state=connecting leg=tailnet' "$out/lanonly.logcat" >/dev/null
  check "lan-only: straight to the Wi-Fi leg, no tailnet attempt" $?
  grep -E 'link: state=up leg=wifi' "$out/lanonly.logcat" >/dev/null; check "lan-only: the link is up on the Wi-Fi leg" $?
  # The stored pins have no tailnet address: a reconnect tries the Wi-Fi leg alone.
  stop_standin
  BIND="$lan" standin lanonly
  m="$(mark)"
  app_am --ez linkReconnect true
  wait_line "$m" 'link: state=up leg=wifi' "$UP_WAIT" >/dev/null; local r=$?
  since "$m" >"$out/lanonly-reconnect.logcat"
  [[ $r == 0 ]] && grep -F 'link: connecting leg=wifi' "$out/lanonly-reconnect.logcat" >/dev/null &&
    ! grep -F 'link: connecting leg=tailnet' "$out/lanonly-reconnect.logcat" >/dev/null
  check "lan-only: a reconnect on the stored Wi-Fi-only pins tries the Wi-Fi leg alone and comes up" $?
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
leak=0
for c in "${codes[@]:-}"; do [[ -n "$c" ]] && grep -rF -- "$c" "${logs[@]}" >/dev/null && leak=1; done
grep -F 'Pixel' "$out/logcat-all.txt" >/dev/null && leak=1
[[ $leak == 0 ]]; check "no pairing code or phone label in any log" $?
echo "drive-pair: $mode, $fails failed"
exit $((fails > 0))
