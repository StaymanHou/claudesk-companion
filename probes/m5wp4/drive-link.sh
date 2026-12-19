#!/usr/bin/env bash
# M5 WP4: drives the debug app's Claudesk link (link/LinkHub) against the WP3 stand-in (probes/m5wp3/fake-claudesk.py).
#
#   bash probes/m5wp4/drive-link.sh export <out>    # the link key + its certificate export (no network)
#   bash probes/m5wp4/drive-link.sh tailnet <out>   # stand-in on the Mac's tailnet address; the phone, seeded with its
#                                                   # pins, connects on the tailnet leg: up, hello, workspaces, focus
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
# (`adb logcat -d`, from a mark taken on the phone's clock), never a streamed file (CLAUDE.md). At exit the link is
# stopped (`linkOff`) unless KEEP_LINK=1, and the stand-in is killed.
#
# Safety: no `adb shell input` (intents only), no Mac focus, no typing on the Mac (the HID link stays off). The
# address, port and pin reach the phone only inside the linkSeed extra; nothing here prints them. Every saved log is
# checked with link_hygiene (no address, .local name or fingerprint). Raw results: <out>/ (keep it under the
# gitignored probes/m5wp4/run-*/).
# Exit: 0 pass, 1 a check failed, 2 usage/setup, 3 install blocked, 4 the app never answered, 5 phone locked or busy,
# 6 hygiene failed.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=../lib-link-hygiene.sh
. "$here/../lib-link-hygiene.sh"
root="$(cd "$here/../.." && pwd)"
pkg=com.claudesk.companion.debug
act="$pkg/com.claudesk.companion.MainActivity"
release=com.claudesk.companion
apk="${APK:-$root/app/build/outputs/apk/debug/app-debug.apk}"
INSTALL_TIMEOUT="${INSTALL_TIMEOUT:-45}"
UP_WAIT="${UP_WAIT:-25}"
FIXTURE="${FIXTURE:-$root/probes/m5wp3/fixtures/static.json}"

mode="${1:-}"; out="${2:-}"
case "$mode" in export | tailnet) ;; *) mode="" ;; esac
[[ -n "$mode" && -n "$out" ]] || { echo "usage: $0 export|tailnet <out>" >&2; exit 2; }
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

# --- tailnet ---
tsbin=/Applications/Tailscale.app/Contents/MacOS/Tailscale
addrs="$({ [[ -x "$tsbin" ]] && "$tsbin" ip -4; } 2>/dev/null || tailscale ip -4 2>/dev/null || true)"
addr="$(sed -n 1p <<<"$addrs")"
[[ -n "$addr" ]] || { echo "ABORT: no tailnet address on the Mac (is Tailscale up?)" >&2; exit 2; }

spid=""
cleanup() {
  [[ -n "$spid" ]] && kill "$spid" 2>/dev/null
  [[ -z "${KEEP_LINK:-}" ]] && app_am --ez hidDisconnect true --ez linkOff true
  return 0
}
trap cleanup EXIT

python3 -I "$root/probes/m5wp3/fake-claudesk.py" --bind "$addr" --port "$PORT" --dir "$out/stand-in" \
  --pins "$out/pins" --fixture "$FIXTURE" --ready-file "$out/ready" >"$out/stand-in.log" 2>&1 &
spid=$!
for _ in $(seq 1 100); do [[ -f "$out/ready" ]] && break; kill -0 "$spid" 2>/dev/null || break; sleep 0.05; done
[[ -f "$out/ready" ]] || { echo "ABORT: the stand-in never became ready (see $out/stand-in.log)" >&2; exit 2; }
fp="$(cat "$out/stand-in/server.sha256")"
uri="claudesk-companion://pair?v=1&ts=$addr:$PORT&fp=$fp"

m1="$(mark)"
# The URI goes inside single quotes: the device shell re-parses `adb shell` arguments, and '&' would split it.
ash "am start -f 0x10008000 -n $act --ez hidDisconnect true --es linkSeed '$uri'" >/dev/null 2>&1
up="$(wait_link "$m1" 'link: state=up leg=' "$UP_WAIT")" || up=""
sleep 1
since "$m1" >"$out/logcat.txt"
grep -E 'link: state=up leg=tailnet ms=[0-9]+' >/dev/null <<<"$up"
check "the link comes up on the tailnet leg (${up#*link: })" $?
grep -F 'link: seeded lan=no' "$out/logcat.txt" >/dev/null
check "the seed was taken (no lan= in it)" $?
grep -E 'link: hello protocol=1 identity=dev lan=no' "$out/logcat.txt" >/dev/null
check "hello: protocol 1, identity dev, no lan" $?
grep -E 'link: workspaces n=3' "$out/logcat.txt" >/dev/null
check "workspaces: the fixture's 3" $?
grep -E 'link: focus panel=terminal active=true ws=true' "$out/logcat.txt" >/dev/null
check "focus: terminal, Claudesk in front, a center-stage workspace" $?
grep -F 'conn open authenticated' "$out/stand-in.log" >/dev/null
check "the stand-in saw an authenticated connection" $?
since "$m0" >"$out/logcat-all.txt"
link_hygiene "$out/logcat.txt" "$out/logcat-all.txt" "$out/stand-in.log" || { echo "hygiene failed" >&2; exit 6; }
echo "drive-link: $mode, $fails failed"
exit $((fails > 0))
