# shellcheck shell=bash
# Sourced by the drivers that run Companion against the WP3 stand-in (probes/m5wp6/drive-companion-link.sh,
# probes/m5wp8/drive-dictation-link.sh): one phone, one stand-in on the Mac's tailnet address, the HID dry run on.
# bash 3.2-safe. The driver sources scripts/lib-adb-guard.sh, lib-link-hygiene.sh and lib-link-pins.sh first (its taps are
# dry_tap's; the guard is sourced here too, for the taps below), sets $root, $out (absolute, existing) and $PORT, then calls `cl_preflight` once before its first stand-in.
# Optional: CL_UP_ARGS / CL_EXIT_ARGS, extra `am start` arguments for every link_up and for the exit trap's start.
#
#   cl_preflight                      phone checks, install, the exit trap, the phone's certificate, the real pairing saved
#   standin <name> <fixture> <args…>  start one; link_up <name>: seed the phone with it; stop_standin; next_port
#   open_panel                        the strip's Claudesk → its panel in nodes.txt (a sheet: the dump then holds only it)
#   dump / row / state / centre / tap the Companion screen; mark / since / wait_line: the phone's log
#   requests <name>                   what the stand-in was asked
#   cl_finish <driver> <mode>         the log and hygiene checks every run ends with; exits
# shellcheck disable=SC2034,SC2154 # read or set by the driver that sources this
# shellcheck source=../scripts/lib-adb-guard.sh
. "$root/scripts/lib-adb-guard.sh"
: "${pins_saved:=0}" # set by link_pins_save
pkg=com.claudesk.companion.debug
release=com.claudesk.companion
apk="${APK:-$root/app/build/outputs/apk/debug/app-debug.apk}"
INSTALL_TIMEOUT="${INSTALL_TIMEOUT:-45}"
UP_WAIT="${UP_WAIT:-25}"
FIX="$root/probes/m5wp3/fixtures"
ash() { adb shell "$@" </dev/null; }
front() {
  local w c
  w="$(ash dumpsys window)"
  c="$(grep -m1 mCurrentFocus <<<"$w" | grep -oE '[A-Za-z0-9_.]+/[A-Za-z0-9_.$]+')" || true
  echo "${c:-unknown}"
}
mark() { ash "date +'%m-%d %H:%M:%S.%N'" | cut -c1-18; }
since() { adb logcat -d -s 'Companion:*' -T "$1" </dev/null 2>/dev/null | grep -E 'link: |companion |pair: |dictation: |HID ' || true; }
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
  local stamp="${STAMP:-$root/probes/m5wp6/.installed-debug-apk.sha256}" sum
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
    if python3 -I "$root/probes/m5wp6/nodes.py" "$out/ui.xml" "$pkg" >"$out/nodes.txt" 2>/dev/null &&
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
open_panel() {
  local _
  tap 'strip-link-claudesk' || return 1
  for _ in 1 2 3 4 5; do
    ash rm -f /sdcard/wp6-ui.xml >/dev/null 2>&1
    ash uiautomator dump /sdcard/wp6-ui.xml >/dev/null 2>&1
    adb exec-out cat /sdcard/wp6-ui.xml </dev/null >"$out/ui.xml" 2>/dev/null
    if python3 -I "$root/probes/m5wp6/nodes.py" "$out/ui.xml" "$pkg" >"$out/nodes.txt" 2>/dev/null &&
      [[ -n "$(row 'claudesk-panel-status')" ]]; then return 0; fi
    sleep 1
  done
  return 1
}
tap2() { # <desc>: two taps within Clear's window
  local xy x y
  xy="$(centre "$1")"
  [[ -n "$xy" ]] || return 1
  read -r x y <<<"$xy"
  dry_tap2 "$pkg" "$x" "$y"
}
not_in_state() { # <state> <desc…>: the descriptions whose key isn't in <state>
  local want="$1" k; shift
  for k in "$@"; do [[ "$(state "$k")" == "$want" ]] || printf ' [%s]' "$k"; done
}


cl_preflight() {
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
  perm=android.permission.ACCESS_LOCAL_NETWORK
  grant0="$(ash dumpsys package "$pkg" | grep -oE "$perm: granted=(true|false)" | sed -n 1p)"
  cleanup() {
    for p in "${pids[@]:-}"; do [[ -n "$p" ]] && kill "$p" 2>/dev/null; done
    # legs grants the local-network permission: back to what it was before the run.
    if [[ "$grant0" == *granted=false* ]]; then ash pm revoke "$pkg" "$perm" >/dev/null 2>&1; fi
    if [[ $pins_saved == 1 ]]; then
      link_pins_restore relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun false ${CL_EXIT_ARGS[@]+"${CL_EXIT_ARGS[@]}"}
    else
      relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun false --ez linkOff true ${CL_EXIT_ARGS[@]+"${CL_EXIT_ARGS[@]}"} >/dev/null 2>&1
    fi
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
  # The operator's real pairing (e.g. Claudesk (dev)), set aside before the first seed; the exit trap puts it back.
  link_pins_save relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun true --es uiMode Companion || exit 4

  port="$PORT"
}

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
  relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun true --es uiMode Companion ${CL_UP_ARGS[@]+"${CL_UP_ARGS[@]}"} \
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
    keys = (" " + ",".join(r["keys"])) if "keys" in r else ""
    keys += "".join(" " + str(r[k]) for k in ("command", "action") if r.get(k))
    print(r.get("type"), r.get("ws", "-"), "ok" if r.get("ok") else "code=" + str(r.get("code")), end=keys + "\n")
PY
}

cl_finish() { # <driver> <mode>
  since "$m0" >"$out/logcat-all.txt"
  logs=("$out/logcat-all.txt")
  for f in "$out"/*.log "$out"/*.logcat; do [[ -f "$f" ]] && logs+=("$f"); done
  link_hygiene "${logs[@]}" || { echo "hygiene failed" >&2; exit 6; }
  if grep -E 'alpha|beta|gamma|workspace-[0-9]' "$out/logcat-all.txt" >/dev/null; then false; else true; fi
  check "no workspace name in the phone's log" $?
  echo "$1: $2, $fails failed"
  exit $((fails > 0))
}
