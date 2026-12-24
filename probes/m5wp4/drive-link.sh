#!/usr/bin/env bash
# M5 WP4: drives the debug app's Claudesk link (link/LinkHub) against the WP3 stand-in (probes/m5wp3/fake-claudesk.py).
#
#   bash probes/m5wp4/drive-link.sh export <out>    # the link key + its certificate export (no network)
#   bash probes/m5wp4/drive-link.sh tailnet <out>   # stand-in on the Mac's tailnet address; the phone, seeded with its
#                                                   # pins, connects on the tailnet leg: up, hello, workspaces, focus
#   Phase 4 modes (each starts its own stand-in on a new port, seeds the phone, asserts, stops it):
#     wifi        stand-in on the Mac's Wi-Fi address only; the tailnet pin points at a dead port → up on the Wi-Fi leg
#     both        one stand-in on both addresses (one key, --one-connection like Claudesk) → only the Wi-Fi leg is tried, up once, held 30 s (M5 WP6 Phase 4)
#     lan-learn   seeded without lan=, the hello carries one → after a reconnect the Wi-Fi leg alone (M5 WP6 Phase 4)
#     drop        --fault drop-after=1 → reconnects, backoff 1000, 2000, 4000 ms
#     silent      --fault no-pong → dropped as silent 25 ± 3 s after the last line, then a retry
#     pong        the stand-in pings every 1 s and drops a silent phone after 4 s → still up after 13 s
#     version     --fault version=2 → refused (protocol), no new attempt for VERSION_WAIT (60) s
#     pair-again  a rotated Claudesk key, then a Claudesk that no longer pins the phone → refused (pair_again) both
#     request     debug linkRequest: 65 keys refused locally, a malformed picker → bad_request, activate → ok;
#     slow        (M5 WP6) the stand-in on `--fault slow=4`, three focus_workspace back to back: all three ok, none timed
#                 out (the third answers ~12 s after its send: the phone's clock starts at the head of the line);
#                 with the link down → refused (not the stand-in)
#     idle        --ei idleStopSec 20, the launcher in front (HOME intent), twice: with HidService's foreground service
#                 (debug fake Mac, dry run) the link stays up until the idle stop closes it; with none, Android 17
#                 cuts the network a few seconds in (drop ui=away, no retry). Back in front → up again, both times
#     restart     the day fixture's Claudesk restart → the phone reconnects and gets a fresh snapshot
#   Phase 5 modes (read-only uiautomator dumps of the app's own window, no taps; the mode is picked with the debug
#   `--es uiMode` extra):
#     local-network  ACCESS_LOCAL_NETWORK revoked with a Wi-Fi address known → the Wi-Fi leg is skipped, the tailnet
#                 leg comes up, the strip shows the notice and Allow; granted + reconnect → Wi-Fi first, notice gone
#     strip       the strip's link line beside the HID line in Keyboard & mouse and Companion, for: up (stand-in),
#                 down (stand-in stopped: "connecting…", a retry is always due), off (linkOff), refused (rotated key),
#                 not paired (linkForget: clears the pins and the key)
#                 → strip.tsv + one screenshot per state and mode
#   WP5 Phase 1 modes:
#     many        the many.json fixture (11 workspaces: slot null from the 10th) → workspaces n=11, nothing malformed
#     reset       --fault reset-before-hello (a TCP RST after the handshake, before hello) → a network failure and a
#                 retry, never "pair again"
#     all         every mode above in order (~6 min)
#   The Wi-Fi modes need the phone and the Mac on one Wi-Fi network; they grant ACCESS_LOCAL_NETWORK to the debug app
#   for the run and revoke it at exit if it wasn't granted before.
#     env: PORT (default: random 20000-39999; never 47823/47824, Claudesk's own), UP_WAIT=25 (s), FIXTURE
#          (default probes/m5wp3/fixtures/static.json), APK (default the debug APK), KEEP_LINK=1 leaves the link up,
#          STAMP (the install stamp's path; the self-test points it at a temp file)
#   Self-test (stub adb, no phone): probes/m5wp4/test-drive-link.sh
#
# Each run: preflight (one phone, unlocked, the release app not in front: the operator may be using it), install the
# debug APK if it changed (Play Protect timeout as M4 WP2), start the debug app with the HID link stopped
# (`--ez hidDisconnect true`: nothing reaches the Mac), export the phone's link certificate into the stand-in's pins
# dir, start the stand-in bound to the ONE tailnet address, seed the phone's pins with `--es linkSeed`, wait for the
# app's `link: state=up leg=tailnet`, and check the session lines. Assertions read the phone's log buffer
# (`adb logcat -d`, from a mark taken on the phone's clock), never a streamed file (CLAUDE.md). At exit the
# stand-in is killed and the real pairing is put back (probes/lib-link-pins.sh) unless KEEP_LINK=1. `strip` (and so
# `all`) deletes the link key, which only a re-pair by the operator repairs: both need ALLOW_REPAIR=1.
#
# Safety: no `adb shell input` (intents only), no Mac focus, no typing on the Mac (the HID link stays off; the one
# exception, `idle`'s fgs pass, starts HidService only against the debug fake Mac 00:00:00:00:00:01 in HID dry run, so
# no Bluetooth link to the real Mac and no report leaves the phone, and clears both before it returns). The
# address, port and pin reach the phone only inside the linkSeed extra; nothing here prints them. Every saved log is
# checked with link_hygiene (no address, .local name or fingerprint). Raw results: <out>/ (keep it under the
# gitignored probes/m5wp4/run-*/).
# Exit: 0 pass, 1 a check failed, 2 usage/setup, 3 install blocked, 4 the app never answered, 5 phone locked or busy,
# 6 hygiene failed.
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
FIXTURE="${FIXTURE:-$root/probes/m5wp3/fixtures/static.json}"

mode="${1:-}"; out="${2:-}"
case "$mode" in export | tailnet | wifi | both | lan-learn | drop | silent | pong | version | pair-again | request | slow | idle | restart | local-network | strip | many | reset | all) ;; *) mode="" ;; esac
[[ -n "$mode" && -n "$out" ]] || { echo "usage: $0 export|tailnet|wifi|both|lan-learn|drop|silent|pong|version|pair-again|request|slow|idle|restart|local-network|strip|many|reset|all <out>" >&2; exit 2; }
PORT="${PORT:-$((20000 + RANDOM % 20000))}"
case "$PORT" in 47823 | 47824) echo "refusing Claudesk's own port $PORT" >&2; exit 2 ;; esac
link_pins_repair_gate "$mode" strip all
mkdir -p "$out"
out="$(cd "$out" && pwd)"

ash() { adb shell "$@" </dev/null; }

front() {
  local w c
  w="$(ash dumpsys window)"
  c="$(grep -m1 mCurrentFocus <<<"$w" | grep -m1 -oE '[A-Za-z0-9_.]+/[A-Za-z0-9_.$]+')" || true
  echo "${c:-unknown}"
}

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

# The phone's clock, as logcat's -T wants it (CLAUDE.md: mark by the phone's clock, never by line count).
mark() { ash "date +'%m-%d %H:%M:%S.%N'" | cut -c1-18; }
# This run's app lines since mark $1.
since() { adb logcat -d -s 'Companion:*' -T "$1" </dev/null 2>/dev/null | grep -F 'link: ' || true; }

# Waits up to $3 s for a line matching $2 (extended regex) since mark $1; prints it.
wait_link() {
  local m="$1" pat="$2" limit="$3" t=0 lines hit
  while ((t < limit)); do
    lines="$(since "$m")"
    hit="$(grep -E "$pat" <<<"$lines" | tail -1)" || true
    if [[ -n "$hit" ]]; then echo "$hit"; return 0; fi
    sleep 1; t=$((t + 1))
  done
  return 1
}

app_am() { ash am start -f 0x10008000 -n "$act" "$@" >/dev/null 2>&1; }

fails=0
check() { if [[ "$2" == 0 ]]; then echo "ok   - $1"; else echo "FAIL - $1"; fails=$((fails + 1)); fi; }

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
m0="$(mark)"
app_am --ez hidDisconnect true --ez linkExportCert true
wait_link "$m0" 'link: cert exported' 20 >/dev/null || {
  app_am --ez hidDisconnect true --ez linkExportCert true # the first intent after an install can be swallowed
  wait_link "$m0" 'link: cert exported' 20 >/dev/null || { echo "ABORT: no 'link: cert exported' (front: $(front))" >&2; exit 4; }
}
keyline="$(since "$m0" | grep -E 'link: key level=' | tail -1)" || true
echo "${keyline#*link: }"
mkdir -p "$out/pins"
adb exec-out run-as "$pkg" cat files/link/client.pem >"$out/pins/phone.pem" </dev/null 2>/dev/null
txt="$(openssl x509 -in "$out/pins/phone.pem" -noout -text 2>/dev/null)" || txt=""
grep -F 'prime256v1' >/dev/null <<<"$txt" && grep -F 'id-ecPublicKey' >/dev/null <<<"$txt"
check "the exported link certificate is an EC P-256 certificate" $?
grep -E 'level=strongbox' >/dev/null <<<"$keyline"
check "the link key is in StrongBox (${keyline##*level=})" $?
grep -E 'unlocked_required=true' >/dev/null <<<"$keyline"
check "the link key requires an unlocked device" $?

if [[ "$mode" == export ]]; then
  since "$m0" >"$out/logcat.txt"
  link_hygiene "$out/logcat.txt" || { echo "hygiene failed" >&2; exit 6; }
  exit $((fails > 0))
fi

# --- the network modes ---
tsbin=/Applications/Tailscale.app/Contents/MacOS/Tailscale
addrs="$({ [[ -x "$tsbin" ]] && "$tsbin" ip -4; } 2>/dev/null || tailscale ip -4 2>/dev/null || true)"
addr="$(sed -n 1p <<<"$addrs")"
[[ -n "$addr" ]] || { echo "ABORT: no tailnet address on the Mac (is Tailscale up?)" >&2; exit 2; }
lan=""
need_lan() {
  local wifi_if
  wifi_if="${MAC_IF:-$(networksetup -listallhardwareports 2>/dev/null | awk '/Hardware Port: Wi-Fi/ { getline; print $2; exit }')}"
  lan="$(ipconfig getifaddr "${wifi_if:-en1}" 2>/dev/null || true)"
  [[ -n "$lan" ]] || { echo "ABORT: no Wi-Fi address on the Mac (the Wi-Fi leg needs the phone and the Mac on one network)" >&2; exit 2; }
}

perm=android.permission.ACCESS_LOCAL_NETWORK
grant0="$(ash dumpsys package "$pkg" | grep -oE "$perm: granted=(true|false)" | sed -n 1p)"
pids=()
spid=""
cleanup() {
  for p in "${pids[@]:-}"; do [[ -n "$p" ]] && kill "$p" 2>/dev/null; done
  # Back to what it was before the run, either way (local-network revokes it on purpose).
  if [[ "$grant0" == *granted=false* ]]; then ash pm revoke "$pkg" "$perm" >/dev/null 2>&1; fi
  if [[ "$grant0" == *granted=true* ]]; then ash pm grant "$pkg" "$perm" >/dev/null 2>&1; fi
  ash "am start -f 0x10008000 -n $act --ei idleStopSec 0" >/dev/null 2>&1
  if [[ -n "${KEEP_LINK:-}" ]]; then
    echo "KEEP_LINK: the stand-in's pins stay; the next run puts the real pairing back"
  elif [[ $pins_saved == 1 ]]; then
    link_pins_restore app_am --ez hidDisconnect true
  else
    app_am --ez hidDisconnect true --ez linkOff true
  fi
  return 0
}
trap cleanup EXIT
link_pins_save app_am --ez hidDisconnect true || exit 4
grant() { ash pm grant "$pkg" "$perm" >/dev/null 2>&1; }

# standin <name> <args…>: one stand-in with run dir $out/<name> and the phone's pin; sets fp and spid. Every mode
# uses a new port (PORT, PORT+2, …), so a listener still closing from one mode never answers for the next.
standin() {
  local name="$1"; shift
  local ready="${out:?}/${name:?}.ready"
  [[ -f "$ready" ]] && rm -f "$ready"
  python3 -I "$root/probes/m5wp3/fake-claudesk.py" --port "$port" --dir "$out/$name" \
    --pins "${PINS:-$out/pins}" --fixture "${SFIX:-$FIXTURE}" --ready-file "$ready" "$@" >>"$out/$name.log" 2>&1 &
  local pid=$!
  pids+=("$pid")
  for _ in $(seq 1 100); do [[ -f "$ready" ]] && break; kill -0 "$pid" 2>/dev/null || break; sleep 0.05; done
  [[ -f "$ready" ]] || { echo "ABORT: the stand-in '$name' never became ready (see $out/$name.log)" >&2; exit 2; }
  fp="$(cat "$out/$name/server.sha256")"
  spid=$pid
}
stop_standin() { kill "$spid" 2>/dev/null; wait "$spid" 2>/dev/null; return 0; }
# The URI goes inside single quotes: the device shell re-parses `adb shell` arguments, and '&' would split it.
seed() { ash "am start -f 0x10008000 -n $act --ez hidDisconnect true --es linkSeed '$1'" >/dev/null 2>&1; }
uri() { # <ts host:port> [<lan host:port>] (fp from the last standin)
  local u="claudesk-companion://pair?v=1&ts=$1"
  [[ -n "${2:-}" ]] && u="$u&lan=$2"
  echo "$u&fp=$fp"
}
next_port() { port=$((port + 2)); }
# Lines since mark $1 matching $2, one per line, timestamps kept.
lines() { since "$1" | grep -E "$2" || true; }
secs() { # "12-19 10:00:01.250 …" → seconds since midnight
  awk '{ split($2, t, ":"); printf "%.3f\n", t[1] * 3600 + t[2] * 60 + t[3] }' <<<"$1"
}

port="$PORT"

mode_tailnet() {
  standin tailnet --bind "$addr"
  local m up; m="$(mark)"
  seed "$(uri "$addr:$port")"
  up="$(wait_link "$m" 'link: state=up leg=' "$UP_WAIT")" || up=""
  sleep 1
  since "$m" >"$out/tailnet.logcat"
  grep -E 'link: state=up leg=tailnet ms=[0-9]+' >/dev/null <<<"$up"
  check "tailnet: the link comes up on the tailnet leg (${up#*link: })" $?
  grep -F 'link: seeded lan=no' "$out/tailnet.logcat" >/dev/null; check "tailnet: the seed was taken (no lan= in it)" $?
  grep -E 'link: hello protocol=1 identity=dev lan=no' "$out/tailnet.logcat" >/dev/null; check "tailnet: hello protocol 1, identity dev, no lan" $?
  grep -E 'link: workspaces n=3' "$out/tailnet.logcat" >/dev/null; check "tailnet: workspaces, the fixture's 3" $?
  grep -E 'link: focus panel=terminal active=true ws=true' "$out/tailnet.logcat" >/dev/null; check "tailnet: focus terminal, Claudesk in front" $?
  grep -F 'conn open authenticated' "$out/tailnet.log" >/dev/null; check "tailnet: the stand-in saw an authenticated connection" $?
  stop_standin; next_port
}

mode_wifi() {
  need_lan; grant
  standin wifi --bind "$lan"
  local m up; m="$(mark)"
  # The tailnet address with a port nobody listens on: only the Wi-Fi leg can come up.
  seed "$(uri "$addr:$((port + 1))" "$lan:$port")"
  up="$(wait_link "$m" 'link: state=up leg=' "$UP_WAIT")" || up=""
  since "$m" >"$out/wifi.logcat"
  grep -E 'link: state=up leg=wifi' >/dev/null <<<"$up"; check "wifi: the link comes up on the Wi-Fi leg (${up#*link: })" $?
  if grep -F 'link: connecting leg=tailnet' "$out/wifi.logcat" >/dev/null; then false; else true; fi; check "wifi: the tailnet leg was never tried" $?
  stop_standin; next_port
}

mode_both() {
  # M5 WP6 Phase 4 (operator, 2026-12-21): one leg at a time, Wi-Fi first. The stand-in keeps one connection per phone
  # like Claudesk (--one-connection), so a race of two legs would show as a replaced connection and a flapping link.
  need_lan; grant
  standin both --bind "$addr" --bind "$lan" --lan "$lan:$port" --one-connection
  local m ups opens; m="$(mark)"
  seed "$(uri "$addr:$port" "$lan:$port")"
  wait_link "$m" 'link: state=up leg=' "$UP_WAIT" >/dev/null
  sleep 30 # a flapping link (the WP4 race against Claudesk's rule) drops within ms; this one must hold
  since "$m" >"$out/both.logcat"
  ups="$(grep -cE 'link: state=up leg=' "$out/both.logcat" || true)"
  opens="$(grep -cE 'conn open authenticated listener=[12]' "$out/both.log" || true)"
  [[ "$ups" == 1 ]] && grep -F 'link: state=up leg=wifi' "$out/both.logcat" >/dev/null
  st=$?; check "both: up once, on the Wi-Fi leg ($(grep -oE 'state=up leg=[a-z]+' "$out/both.logcat" | tr '\n' ' '))" $st
  grep -F 'link: connecting leg=wifi' "$out/both.logcat" >/dev/null && ! grep -F 'link: connecting leg=tailnet' "$out/both.logcat" >/dev/null
  check "both: only the Wi-Fi leg was tried, never two at once" $?
  [[ "$opens" == 1 ]] && ! grep -F 'replaced_by_new_connection' "$out/both.log" >/dev/null
  check "both: the stand-in saw one authenticated connection, none replaced ($opens)" $?
  if grep -F 'link: drop ' "$out/both.logcat" >/dev/null; then false; else true; fi; check "both: no drop in 30 s" $?
  stop_standin; next_port
}

mode_lan_learn() {
  # Seeded without lan=: connected on the tailnet, the phone learns the Mac's name from the hello's lan; after a reconnect
  # it looks the Mac up and goes over Wi-Fi alone (M5 WP9; no address is remembered).
  need_lan; grant
  standin lanlearn --bind "$addr" --bind "$lan" --lan "$lan:$port" --one-connection
  local m m2; m="$(mark)"
  seed "$(uri "$addr:$port")" # no lan: the hello must teach it
  wait_link "$m" 'link: state=up leg=tailnet' "$UP_WAIT" >/dev/null
  wait_link "$m" 'link: mac name known=true' 10 >/dev/null; check "lan-learn: the Mac's name is learned" $?
  m2="$(mark)"
  app_am --ez hidDisconnect true --ez linkReconnect true
  wait_link "$m2" 'link: state=up leg=' "$UP_WAIT" >/dev/null
  since "$m" >"$out/lanlearn.logcat"
  since "$m2" >"$out/lanlearn-after.logcat"
  grep -F 'link: hello protocol=1 identity=dev lan=yes' "$out/lanlearn.logcat" >/dev/null; check "lan-learn: the hello carried lan=" $?
  grep -E 'link: look-up found=[1-9]' "$out/lanlearn-after.logcat" >/dev/null && grep -F 'link: connecting leg=wifi' "$out/lanlearn-after.logcat" >/dev/null && grep -F 'link: state=up leg=wifi' "$out/lanlearn-after.logcat" >/dev/null &&
    ! grep -F 'link: connecting leg=tailnet' "$out/lanlearn-after.logcat" >/dev/null
  check "lan-learn: after the reconnect, Wi-Fi first and alone" $?
  stop_standin; next_port
}

mode_drop() {
  standin drop --bind "$addr" --fault drop-after=1 --ping-interval 1
  local m b; m="$(mark)"
  seed "$(uri "$addr:$port")"
  sleep "${DROP_WAIT:-14}"
  since "$m" >"$out/drop.logcat"
  b="$(grep -oE 'retry backoff_ms=[0-9]+' "$out/drop.logcat" | sed 's/.*=//' | sed -n 1,3p | tr '\n' ' ')"
  grep -E 'link: drop leg=tailnet reason=eof' "$out/drop.logcat" >/dev/null; check "drop: the drop is seen (reason=eof)" $?
  [[ "$b" == "1000 2000 4000 " ]]; check "drop: backoff 1000, 2000, 4000 ms across repeated short drops ($b)" $?
  [[ "$(grep -cE 'link: state=up leg=tailnet' "$out/drop.logcat")" -ge 3 ]]; check "drop: it reconnects after each drop" $?
  stop_standin; next_port
}

mode_silent() {
  standin silent --bind "$addr" --fault no-pong
  local m last drop d; m="$(mark)"
  seed "$(uri "$addr:$port")"
  wait_link "$m" 'link: drop leg=tailnet' 40 >/dev/null
  since "$m" >"$out/silent.logcat"
  # The last line received before the drop: the retry that follows reconnects and logs a new `focus`, which may already
  # be in the capture.
  drop="$(grep -E 'link: silent for 25s' "$out/silent.logcat" | sed -n 1p)"
  last="$(awk '/link: silent for 25s/ { exit } /link: focus / { l = $0 } END { print l }' "$out/silent.logcat")"
  d="$(awk -v a="$(secs "$last")" -v b="$(secs "$drop")" 'BEGIN { printf "%.1f", b - a }')"
  [[ -n "$drop" ]] && awk -v d="$d" 'BEGIN { exit !(d >= 22 && d <= 28) }'
  check "silent: dropped as silent ${d}s after the last line (25 ± 3)" $?
  grep -E 'link: drop leg=tailnet reason=silent ' "$out/silent.logcat" >/dev/null; check "silent: the drop line names it (reason=silent)" $?
  grep -E 'retry backoff_ms=' "$out/silent.logcat" >/dev/null; check "silent: a retry follows" $?
  stop_standin; next_port
}

mode_pong() {
  # The stand-in pings every second and drops a phone silent for 4 s: only the phone's pongs keep it up.
  standin pong --bind "$addr" --ping-interval 1 --ping-timeout 4
  local m; m="$(mark)"
  seed "$(uri "$addr:$port")"
  wait_link "$m" 'link: state=up leg=' "$UP_WAIT" >/dev/null
  sleep 13
  since "$m" >"$out/pong.logcat"
  if grep -F 'reason=silent' "$out/pong.log" >/dev/null; then false; else true; fi
  check "pong: the phone answers the stand-in's pings (not dropped as silent in 13 s)" $?
  grep -F '"type": "ping"' "$out/pong/requests.jsonl" >/dev/null 2>&1; check "pong: the phone's own ping (every 10 s) reached the stand-in" $?
  if grep -F 'link: drop' "$out/pong.logcat" >/dev/null; then false; else true; fi; check "pong: no drop on the phone" $?
  stop_standin; next_port
}

mode_version() {
  standin version --bind "$addr" --fault version=2
  local m; m="$(mark)"
  seed "$(uri "$addr:$port")"
  wait_link "$m" 'link: state=refused' "$UP_WAIT" >/dev/null
  sleep "${VERSION_WAIT:-60}"
  since "$m" >"$out/version.logcat"
  grep -F 'link: state=refused reason=protocol' "$out/version.logcat" >/dev/null; check "version: refused (protocol)" $?
  [[ "$(grep -c 'conn open authenticated' "$out/version.log")" == 1 ]]
  check "version: no further connect attempts in ${VERSION_WAIT:-60} s" $?
  stop_standin; next_port
}

mode_pair_again() {
  standin pairagain --bind "$addr"
  local old="$fp" m
  stop_standin
  standin pairagain --bind "$addr" --fault rotate-key # the same run dir, a new server key
  fp="$old"
  m="$(mark)"
  seed "$(uri "$addr:$port")"
  wait_link "$m" 'link: state=refused' "$UP_WAIT" >/dev/null
  since "$m" >"$out/pairagain.logcat"
  grep -F 'link: state=refused reason=pair_again' "$out/pairagain.logcat" >/dev/null; check "pair-again: a rotated Claudesk key → refused (pair_again)" $?
  grep -F 'why=server_not_pinned' "$out/pairagain.logcat" >/dev/null; check "pair-again: classified as the server's pin" $?
  stop_standin; next_port
  mkdir -p "$out/nopins"
  PINS="$out/nopins" standin unpinned --bind "$addr"
  m="$(mark)"
  seed "$(uri "$addr:$port")"
  wait_link "$m" 'link: state=refused' "$UP_WAIT" >/dev/null
  since "$m" >"$out/unpinned.logcat"
  grep -F 'link: state=refused reason=pair_again' "$out/unpinned.logcat" >/dev/null; check "pair-again: Claudesk no longer pins the phone → refused (pair_again)" $?
  stop_standin; next_port
}

mode_request() {
  standin request --bind "$addr"
  local m m2; m="$(mark)"
  seed "$(uri "$addr:$port")"
  wait_link "$m" 'link: state=up leg=' "$UP_WAIT" >/dev/null
  app_am --ez hidDisconnect true --es linkRequest keys-over-limit
  wait_link "$m" 'debug request kind=keys-over-limit' 10 >/dev/null
  app_am --ez hidDisconnect true --es linkRequest picker-bad
  wait_link "$m" 'link: result unmatched' 10 >/dev/null
  app_am --ez hidDisconnect true --es linkRequest activate
  wait_link "$m" 'debug request kind=activate' 10 >/dev/null
  since "$m" >"$out/request.logcat"
  grep -F 'debug request kind=keys-over-limit outcome=refused_locally reason=too_large' "$out/request.logcat" >/dev/null
  check "request: 65 keys refused locally (too_large)" $?
  if grep -F '"type": "keys"' "$out/request/requests.jsonl" >/dev/null 2>&1; then false; else true; fi
  check "request: nothing keys-shaped reached the stand-in" $?
  grep -F 'link: result unmatched ok=false code=bad_request' "$out/request.logcat" >/dev/null; check "request: a malformed picker → bad_request" $?
  grep -F 'debug request kind=activate outcome=ok' "$out/request.logcat" >/dev/null && grep -F '"type": "activate"' "$out/request/requests.jsonl" >/dev/null
  check "request: activate → ok, logged by the stand-in" $?
  stop_standin
  m2="$(mark)"
  wait_link "$m2" 'link: (drop|state=connecting)' 10 >/dev/null
  app_am --ez hidDisconnect true --es linkRequest activate
  wait_link "$m2" 'link: request refused \(not the stand-in\)' 10 >/dev/null
  check "request: with the link down the debug request is refused (not the stand-in)" $?
  next_port
}

mode_slow() {
  standin slow --bind "$addr" --fault slow=4
  local m n_ok n_to; m="$(mark)"
  seed "$(uri "$addr:$port")"
  wait_link "$m" 'link: state=up leg=' "$UP_WAIT" >/dev/null
  app_am --ez hidDisconnect true --es linkRequest focus-ws1x3
  local t=0
  while ((t < 25)); do
    n_ok="$(since "$m" | grep -c 'debug request kind=focus-ws1x3 outcome=' || true)"
    ((n_ok >= 3)) && break
    sleep 1; t=$((t + 1))
  done
  since "$m" >"$out/slow.logcat"
  n_ok="$(grep -c 'debug request kind=focus-ws1x3 outcome=ok' "$out/slow.logcat" || true)"
  n_to="$(grep -c 'link: request timed out' "$out/slow.logcat" || true)"
  [[ "$n_ok" == 3 && "$n_to" == 0 ]]
  check "slow: 3 requests queued behind a 4 s Claudesk all answer ok, none timed out (ok=$n_ok timed_out=$n_to, ~${t}s)" $?
  [[ "$(grep -c '"type": "focus_workspace"' "$out/slow/requests.jsonl" 2>/dev/null || true)" == 3 ]]
  check "slow: the stand-in answered all three" $?
  stop_standin; next_port
}

mode_idle() {
  idle_pass fgs   # real use: HidService's foreground service (here for the debug fake Mac, dry run) holds the process
  idle_pass nofgs # the HID service stopped: nothing holds the process once the UI leaves
}

# One idle run: the link up, the launcher in front (HOME intent), --ei idleStopSec 20.
# fgs:   the link must stay up until the idle stop closes it (no drop before `idle stop`, `closed … reason=idle_stop`,
#        an orderly close at the stand-in).
# nofgs: Android 17 cuts a background process's network a few seconds after the UI leaves (P4 verify-self,
#        2026-12-19): the drop must say `ui=away`, come before the idle stop, and not be retried while away.
# Both: back in front, the link comes up again.
idle_pass() {
  local kind="$1" n="idle-$1" m mh mb stopped back d hid before
  standin "$n" --bind "$addr"
  m="$(mark)"
  seed "$(uri "$addr:$port")" # the seed intent carries hidDisconnect true, so the HID choice comes after it
  wait_link "$m" 'link: state=up leg=' "$UP_WAIT" >/dev/null
  hid="--ez hidDisconnect true"
  [[ $kind == fgs ]] && hid="--es fakePairedMac 00:00:00:00:00:01 --ez hidDryRun true --ez hidDisconnect false"
  ash "am start -f 0x10008000 -n $act $hid --ei idleStopSec 20" >/dev/null 2>&1
  sleep 3
  ash dumpsys activity services "$pkg" >"$out/$n.services" 2>&1
  mh="$(mark)"
  ash am start -a android.intent.action.MAIN -c android.intent.category.HOME >/dev/null 2>&1
  wait_link "$mh" 'link: idle stop' 35 >/dev/null; stopped=$?
  mb="$(mark)"
  if [[ $kind == fgs ]]; then
    ash "am start -f 0x10008000 -n $act --ez hidDisconnect true --es fakePairedMac '' --ez hidDryRun false --ei idleStopSec 0" >/dev/null 2>&1
  else
    app_am --ez hidDisconnect true --ei idleStopSec 0
  fi
  wait_link "$mb" 'link: state=up leg=' "$UP_WAIT" >/dev/null; back=$?
  since "$m" >"$out/$n.logcat"
  # The app's lines from the HOME intent up to the idle stop.
  before="$(since "$mh" | awk '/link: idle stop/ { exit } { print }')"
  d="$(awk -v a="$(secs "$mh")" -v b="$(secs "$(lines "$mh" 'link: idle stop' | sed -n 1p)")" 'BEGIN { printf "%.0f", b - a }')"
  [[ $stopped == 0 ]]; check "idle ($kind): the idle stop fires after the UI left (~${d}s after the launcher came forward)" $?
  if [[ $kind == fgs ]]; then
    grep -E 'isForeground=true' "$out/$n.services" >/dev/null && grep -F 'hid.HidService' "$out/$n.services" >/dev/null
    check "idle (fgs): HidService runs as a foreground service" $?
    ! grep -F 'link: drop' <<<"$before" >/dev/null; check "idle (fgs): the link stays up until the idle stop (no drop before it)" $?
    lines "$mh" 'link: closed leg=[a-z]+ reason=idle_stop' | grep -F 'reason=idle_stop' >/dev/null
    check "idle (fgs): the idle stop closes the live link" $?
    grep -E 'conn closed reason=eof' "$out/$n.log" >/dev/null && ! grep -F 'read_error' "$out/$n.log" >/dev/null
    check "idle (fgs): the stand-in saw an orderly close" $?
  else
    grep -E 'link: drop leg=[a-z]+ reason=.* ui=away' <<<"$before" >/dev/null
    check "idle (nofgs): the platform's background cut is logged as a drop with ui=away, before the idle stop" $?
    ! grep -F 'retry backoff_ms=' <<<"$before" >/dev/null; check "idle (nofgs): no retry while the UI is away" $?
  fi
  [[ $back == 0 ]]; check "idle ($kind): back in front, the link comes up again" $?
  stop_standin; next_port
}

# The strip, read from a uiautomator dump of the app's window (no taps): the node with test tag $1 (resource-id).
# Prints its text, or nothing. A failed dump leaves the old file, so it is deleted first (CLAUDE.md).
strip_text() {
  ash rm -f /sdcard/wp4-strip.xml >/dev/null 2>&1
  ash uiautomator dump /sdcard/wp4-strip.xml >/dev/null 2>&1
  adb exec-out cat /sdcard/wp4-strip.xml 2>/dev/null >"$out/strip-last.xml" </dev/null
  python3 -I - "$out/strip-last.xml" "$1" <<'PY' 2>/dev/null || true
import sys, xml.etree.ElementTree as ET
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    sys.exit(0)
for n in root.iter("node"):
    if n.get("resource-id") == sys.argv[2]:
        # The tag can sit on a same-bounds wrapper whose child holds the text (memory uiautomator-no-state-description).
        print(n.get("text", "") or "".join(c.get("text", "") for c in n.iter("node")))
        break
PY
}
# Waits up to $3 s until strip_text $1 matches $2 (extended regex); prints the last text seen.
wait_strip() {
  local tag="$1" pat="$2" limit="$3" t=0 txt=""
  while ((t < limit)); do
    txt="$(strip_text "$tag")"
    if [[ -n "$txt" ]] && grep -Eq -- "$pat" <<<"$txt"; then echo "$txt"; return 0; fi
    sleep 1; t=$((t + 2))
  done
  echo "$txt"; return 1
}
# Opens the app in mode $1 (KeyboardMouse | Companion) without a tap: the debug uiMode extra saves it as the last
# mode and the clear-task start recreates the activity in it. The HID link stays off (nothing reaches the Mac).
open_mode() { ash "am start -f 0x10008000 -n $act --ez hidDisconnect true --es uiMode $1" >/dev/null 2>&1; sleep 2; }

# One strip state in both modes: the link line reads $2, the HID line is there too; a screenshot of each.
strip_both() { # <state name> <expected link text regex> <label>
  local st="$1" pat="$2" label="$3" md txt hid
  for md in KeyboardMouse Companion; do
    open_mode "$md"
    txt="$(wait_strip strip-link "$pat" 20)"; local r=$?
    hid="$(strip_text strip-hid)"
    printf '%s\t%s\t%s\t%s\n' "$st" "$md" "$txt" "$hid" >>"$out/strip.tsv"
    adb exec-out screencap -p >"$out/strip-$st-$md.png" 2>/dev/null </dev/null
    [[ $r == 0 && -n "$hid" ]]; check "strip ($st, $md): the link line reads \"$label\" beside the HID line (\"$txt\" / \"$hid\")" $?
  done
}

mode_strip() {
  : >"$out/strip.tsv"
  standin strip --bind "$addr"
  local m; m="$(mark)"
  seed "$(uri "$addr:$port")"
  wait_link "$m" 'link: state=up leg=' "$UP_WAIT" >/dev/null
  strip_both up '^Link: tailnet \(dev build\)$' 'Link: tailnet (dev build)'
  # Claudesk down with the UI in front: a retry is always scheduled, and LinkHub counts the backoff wait as
  # Connecting, so the line reads "connecting…" throughout (it reads "off" only when nothing retries).
  stop_standin
  strip_both down '^Claudesk link: connecting…$' 'Claudesk link: connecting…'
  # Nothing retrying (the debug linkOff holds it, like the idle stop): "off".
  app_am --ez hidDisconnect true --ez linkOff true
  strip_both off '^Claudesk link: off$' 'Claudesk link: off'
  # A rotated Claudesk key: the pin is the first stand-in's, the server's key is new (as pair-again does it).
  local old="$fp"
  standin strip-rotated --bind "$addr" --fault rotate-key
  fp="$old"
  m="$(mark)"
  seed "$(uri "$addr:$port")"
  wait_link "$m" 'link: state=refused reason=pair_again' "$UP_WAIT" >/dev/null
  strip_both refused '^Link refused: pair again$' 'Link refused: pair again'
  stop_standin; next_port
  app_am --ez hidDisconnect true --ez linkForget true
  strip_both notpaired '^Claudesk link: not paired$' 'Claudesk link: not paired'
  # No address, .local name or fingerprint on the strip either.
  link_hygiene "$out/strip.tsv" >/dev/null 2>&1; check "strip: hygiene clean on every strip line" $?
}

mode_local_network() {
  need_lan
  standin localnet --bind "$addr" --bind "$lan"
  local m txt note allow
  grant
  m="$(mark)"
  seed "$(uri "$addr:$port" "$lan:$port")"
  wait_link "$m" 'link: state=up leg=' "$UP_WAIT" >/dev/null
  # Revoking a runtime permission ends the app's process; the start below brings it back without the grant.
  ash pm revoke "$pkg" "$perm" >/dev/null 2>&1
  sleep 1
  m="$(mark)"
  open_mode Companion
  wait_link "$m" 'link: state=ask_leg' "$UP_WAIT" >/dev/null; local asks=$?
  note="$(wait_strip strip-link-notice '^Direct Wi-Fi to Claudesk needs local network access$' 20)"; local n=$?
  allow="$(strip_text strip-link-allow)"
  txt="$(strip_text strip-link)"
  adb exec-out screencap -p >"$out/strip-local-network.png" 2>/dev/null </dev/null
  since "$m" >"$out/localnet.logcat"
  grep -F 'link: wifi leg skipped reason=permission' "$out/localnet.logcat" >/dev/null; check "local-network: no grant → the Wi-Fi leg is skipped" $?
  [[ $asks == 0 ]] && ! grep -F 'link: connecting leg=tailnet' "$out/localnet.logcat" >/dev/null
  st=$?; check "local-network: it asks and never goes to the tailnet by itself (\"$txt\")" $st
  [[ $n == 0 ]]; check "local-network: the strip shows the notice (\"$note\")" $?
  [[ "$allow" == *Allow* ]]; check "local-network: … with Allow (\"$allow\")" $?
  grant
  m="$(mark)"
  app_am --ez hidDisconnect true --ez linkReconnect true
  wait_link "$m" 'link: connecting leg=wifi' "$UP_WAIT" >/dev/null; check "local-network: granted, a reconnect tries Wi-Fi first" $?
  wait_link "$m" 'link: state=up leg=' "$UP_WAIT" >/dev/null
  if wait_strip strip-link-notice '.' 4 >/dev/null; then false; else true; fi; check "local-network: granted, the notice is gone" $?
  stop_standin; next_port
}

mode_restart() {
  SFIX="$root/probes/m5wp3/fixtures/day.json" standin restart --bind "$addr"
  local m after; m="$(mark)"
  seed "$(uri "$addr:$port")"
  wait_link "$m" 'link: state=up leg=' "$UP_WAIT" >/dev/null
  sleep 8
  since "$m" >"$out/restart.logcat"
  grep -F 'conn closed reason=claudesk_restart' "$out/restart.log" >/dev/null; check "restart: the stand-in restarted (connections dropped)" $?
  [[ "$(grep -cE 'link: state=up leg=tailnet' "$out/restart.logcat")" -ge 2 ]]; check "restart: the phone reconnected" $?
  after="$(awk '/link: drop/ { seen = 1 } seen && /link: workspaces n=/ { print; exit }' "$out/restart.logcat")"
  [[ -n "$after" ]]; check "restart: a fresh workspaces snapshot after the reconnect (${after##*link: })" $?
  stop_standin; next_port
}

mode_many() {
  SFIX="$root/probes/m5wp3/fixtures/many.json" standin many --bind "$addr"
  local m; m="$(mark)"
  seed "$(uri "$addr:$port")"
  wait_link "$m" 'link: workspaces n=' "$UP_WAIT" >/dev/null
  sleep 1
  since "$m" >"$out/many.logcat"
  grep -F 'link: workspaces n=11' "$out/many.logcat" >/dev/null
  st=$?; check "many: all 11 workspaces kept (slot null from the 10th) ($(grep -m1 -oE 'workspaces n=[0-9]+' "$out/many.logcat"))" $st
  if grep -F 'link: malformed line ignored' "$out/many.logcat" >/dev/null; then false; else true; fi
  check "many: no line dropped as malformed" $?
  stop_standin; next_port
}

mode_reset() {
  standin reset --bind "$addr" --fault reset-before-hello
  local m why; m="$(mark)"
  seed "$(uri "$addr:$port")"
  wait_link "$m" 'link: retry backoff_ms=' "$UP_WAIT" >/dev/null
  sleep 12
  since "$m" >"$out/reset.logcat"
  why="$(grep -m1 -oE 'link: leg failed leg=tailnet failure=[A-Za-z]+ why=[^ ]+' "$out/reset.logcat")" || why=""
  [[ "$why" == *failure=Network* ]]; check "reset: a RST before hello is a network failure (${why#link: })" $?
  grep -F 'link: retry backoff_ms=1000' "$out/reset.logcat" >/dev/null; check "reset: … and is retried (backoff 1000 ms)" $?
  if grep -F 'reason=pair_again' "$out/reset.logcat" >/dev/null; then false; else true; fi
  check "reset: never refused as pair_again" $?
  grep -F 'conn reset reason=fault_reset_before_hello' "$out/reset.log" >/dev/null; check "reset: the stand-in reset the connection" $?
  stop_standin; next_port
}

case "$mode" in
  # strip runs last: its final state (not paired) deletes the link key, and the stand-ins pin the key exported at the start.
  all) for f in tailnet wifi both lan_learn drop silent pong version pair_again request slow idle restart local_network many reset strip; do "mode_$f"; done ;;
  *) "mode_${mode//-/_}" ;;
esac
since "$m0" >"$out/logcat-all.txt"
logs=("$out/logcat-all.txt")
for f in "$out"/*.log; do [[ -f "$f" ]] && logs+=("$f"); done
link_hygiene "${logs[@]}" || { echo "hygiene failed" >&2; exit 6; }
echo "drive-link: $mode, $fails failed"
exit $((fails > 0))
