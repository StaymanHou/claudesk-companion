#!/usr/bin/env bash
# M5 WP9.3: the debug app against the REAL Claudesk dev build, on one leg: link up, dictate a harmless prompt from an
# audio file (nothing is played aloud), Send, and find it in the scratch session's own Claude Code transcript.
#
#   bash probes/m5wp9/drive-real.sh <wifi|moved|tailnet> <out>
#     wifi      the phone's Wi-Fi switched off and on (a network change); the link must come up on the Wi-Fi leg by itself
#     moved     as if the Mac had moved, with Tailscale off: the last code's address is a wrong one, first on this network,
#               then on another; both times the phone finds the Mac by its name at once, trying no wrong address and
#               asking nothing. Sends nothing to Claudesk
#     tailnet   the phone's Wi-Fi switched OFF for the run (cellular; Tailscale must be on): it must ask, then come up
#               after a tap on Use tailnet. Wi-Fi is switched on again at exit
#
# It sends one short prompt to a real Claude Code session, so it refuses unless Claudesk is the dev build and the
# center-stage workspace is a scratch one (SCRATCH, default "claudesk-scratch scratch-a scratch-b scratch-c").
# Touches only through dry_tap / dry_drag, HID off and in the dry run; it never seeds, pairs or forgets. Needs the phone
# on USB, unlocked, already paired with Claudesk Dev; at least one scratch workspace open.
# Exit: 0 pass · 1 a check failed · 2 usage · 3 lost focus · 4 the link or the app never came up · 5 phone locked or
# the release app in front · 6 hygiene.
# shellcheck disable=SC2319,SC2154,SC2034
set -uo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../.." && pwd)"
leg="${1:-}" out="${2:-}"
[[ "$leg" == wifi || "$leg" == moved || "$leg" == tailnet ]] && [[ -n "$out" ]] || { echo "usage: $0 wifi|moved|tailnet <out>" >&2; exit 2; }
SCRATCH="${SCRATCH:-claudesk-scratch scratch-a scratch-b scratch-c}"
# shellcheck source=../../scripts/lib-adb-guard.sh
. "$root/scripts/lib-adb-guard.sh"
# shellcheck source=../lib-link-hygiene.sh
. "$here/../lib-link-hygiene.sh"
# shellcheck source=../lib-companion-link.sh
. "$here/../lib-companion-link.sh"
mkdir -p "$out"; out="$(cd "$out" && pwd)"

[[ "$(adb devices </dev/null | awk 'NR>1 && $2=="device"' | wc -l | tr -d ' ')" == 1 ]] || { echo "ABORT: exactly one phone, please" >&2; exit 2; }
adb devices </dev/null | awk 'NR>1 {print $1}' | grep : >/dev/null && { echo "ABORT: adb over Wi-Fi; the run switches Wi-Fi off" >&2; exit 2; }
grep -E 'isKeyguardShowing=true' >/dev/null <<<"$(ash dumpsys window)" && { echo "ABORT: the phone is locked" >&2; exit 5; }
[[ "$(front)" == "$release"/* ]] && { echo "ABORT: the release app is in front" >&2; exit 5; }

wifi0="$(ash settings get global wifi_on | tr -d '\r')"
cleanup() {
  [[ "$wifi0" != 0 ]] && ash svc wifi enable >/dev/null 2>&1
  relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun false --es dictationAudio "''" --ei sendSwipeDp 0 >/dev/null 2>&1
}
trap cleanup EXIT

if [[ "$leg" == moved ]]; then
  grep -F 'ni{VPN' <<<"$(ash dumpsys connectivity)" >/dev/null && { echo "ABORT: Tailscale is on; this shows the link without it" >&2; exit 2; }
  on=1
  for _ in 1 2 3 4 5 6 7 8 9 10; do ash ip -4 addr show wlan0 | grep 'inet ' >/dev/null && { on=0; break; }; sleep 1; done
  [[ $on == 0 ]] || { echo "ABORT: the phone isn't connected to Wi-Fi" >&2; exit 2; }
  start() { relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun true --es uiMode Companion "$@" >/dev/null 2>&1; }
  m0="$(mark)"
  ifc="$(route -n get default | awk '$1 == "interface:" {print $2}')"
  own="$(ipconfig getifaddr "$ifc")" near=""
  # The code's address goes back to the Mac's own at exit, whatever happens in between.
  trap 'start --es linkStaleLan "$own:47824"; cleanup' EXIT
  start --ez linkReconnect true || { echo "ABORT: the app never took focus" >&2; exit 4; }
  wait_line "$m0" 'link: mac name known=true' 15 >/dev/null; check "the Mac's name is learned while connected" $?
  # An address on this network nobody answers at: the Mac's own with another last number.
  for n in 251 252 253 241 242 243; do
    ping -c 1 -t 1 "${own%.*}.$n" >/dev/null 2>&1 || { near="${own%.*}.$n"; break; }
  done
  for case in "near:$near" "elsewhere:192.0.2.1"; do # 192.0.2.0/24: documentation only
    m="$(mark)"
    start --es linkStaleLan "${case#*:}:47824"
    got="$(wait_line "$m" 'link: state=up leg=' 15)"
    lines="$(since "$m")"; lines="${lines#*debug stale lan}" # what the app did with the old address
    [[ "$got" == *leg=wifi* ]] && grep -E 'link: look-up found=[1-9]' <<<"$lines" >/dev/null &&
      ! grep -E 'ask_leg|leg=tailnet|leg failed' <<<"$lines" >/dev/null
    st=$?; check "a wrong address in the code (${case%%:*}): found by name, up on Wi-Fi, nothing asked (${got##*leg=})" $st
    sleep 1
  done
  since "$m0" >"$out/moved.logcat"
  link_hygiene "$out/moved.logcat" || exit 6
  echo "drive-real: moved, $fails failed"
  exit $((fails > 0))
fi

say -v Samantha -o "$out/p.aiff" -- "Please reply with only the word pineapple. Do not change any files." &&
  afconvert -f WAVE -d LEI16@16000 -c 1 "$out/p.aiff" "$out/p.wav" || { echo "ABORT: no audio" >&2; exit 2; }
python3 -I -c 'import sys, wave; w = wave.open(sys.argv[1]); d = w.readframes(w.getnframes()); open(sys.argv[2], "wb").write(d + bytes(64000))' \
  "$out/p.wav" "$out/wp9.pcm"
adb push "$out/wp9.pcm" /data/local/tmp/wp9.pcm </dev/null >/dev/null 2>&1 &&
  ash "run-as $pkg sh -c 'mkdir -p files/speech && cp /data/local/tmp/wp9.pcm files/speech/wp9.pcm'" >/dev/null 2>&1 ||
  { echo "ABORT: the audio didn't reach the debug app" >&2; exit 2; }
ash rm -f /data/local/tmp/wp9.pcm >/dev/null 2>&1

# Off, and on again for the Wi-Fi leg: a network change, as on arriving somewhere.
ash svc wifi disable; sleep 3
if [[ "$leg" == wifi ]]; then
  ash svc wifi enable
  for _ in $(seq 1 20); do ash ip -4 addr show wlan0 | grep 'inet ' >/dev/null && break; sleep 1; done
  sleep 2
fi
m0="$(mark)"
relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun true --es uiMode Companion --ez linkReconnect true --es dictationAudio wp9.pcm \
  --ei sendSwipeDp 0 --es dictationLang en-US >/dev/null 2>&1 || { echo "ABORT: the app never took focus" >&2; exit 4; }
if [[ "$leg" == tailnet ]]; then
  # The strip, not the log: the app may have been asking since before this start, and a kept state logs nothing.
  asks=1
  for _ in 1 2 3; do dump && [[ "$(row strip-link | cut -f3)" == "Can't reach Claudesk" ]] && { asks=0; break; }; done
  check "off Wi-Fi the strip asks" "$asks"
  if grep -F 'connecting leg=tailnet' <<<"$(since "$m0")" >/dev/null; then false; else true; fi
  check "… and doesn't go to the tailnet by itself" $?
  { open_panel && tap claudesk-panel-usetailnet; } || check "Use tailnet was on screen" 1
fi
up="$(wait_line "$m0" "link: state=up leg=$leg" 20)"; check "the link is up on the $leg leg (${up##*leg=})" $?
[[ -n "$up" ]] || exit 4
wait_line "$m0" 'link: hello protocol=1 identity=dev' 5 >/dev/null || { echo "ABORT: not Claudesk's dev build" >&2; exit 4; }
hello="$(wait_line "$m0" 'link: hello ' 1)"; echo "note: hello ${hello##*link: hello }"

dump
centre_tile="$(awk -F'\t' '$1 ~ /^tile-[0-9]+-.*-center$/ {print $3; exit}' "$out/nodes.txt")"
[[ -n "$centre_tile" && " $SCRATCH " == *" $centre_tile "* ]] || { echo "ABORT: the center-stage workspace isn't a scratch one; nothing sent" >&2; exit 4; }

t0="$(date -u +%Y-%m-%dT%H:%M:%S)"
tap Dictate || { check "the Dictate key was on screen" 1; exit 1; }
wait_line "$m0" 'dictation: start recognizer=ondevice' 10 >/dev/null; check "the on-device recognizer listens" $?
sleep 7
dump; tap Dictate # stop
wait_line "$m0" 'dictation: idle' 30 >/dev/null; check "the dictation ends" $?
wait_line "$m0" 'link: result type=deliver_text ok=true' 5 >/dev/null; check "deliver_text ok" $?
m1="$(mark)"
dump; read -r x y <<<"$(centre Dictate)"
dens="$(ash wm density | awk -F': ' '/density/ {d = $2} END {print d + 0}')"
dry_drag "$pkg" "$x" "$y" "$x" $((y - 150 * dens / 160)) 400 10
wait_line "$m1" 'link: result type=send_prompt ok=true' 15 >/dev/null; check "send_prompt ok" $?
wait_line "$m1" 'link: result type=run_command ok=true' 10 >/dev/null; check "show_docs ok" $?

found=1
for _ in $(seq 1 20); do
  python3 -I - "$t0" "$HOME/.claude/projects" <<'PY' && { found=0; break; }
import glob, json, sys
t0, base = sys.argv[1:]
for f in glob.glob(base + "/*claudesk-scratch*/*.jsonl"):
    for line in open(f, errors="replace"):
        if "pineapple" not in line.lower():
            continue
        try:
            r = json.loads(line)
        except ValueError:
            continue
        if r.get("type") == "user" and r.get("timestamp", "") >= t0:
            sys.exit(0)
sys.exit(1)
PY
  sleep 1
done
check "the prompt is in a scratch session's transcript" "$found"

since "$m0" >"$out/$leg.logcat"
link_hygiene "$out/$leg.logcat" || exit 6
if grep -iE "pineapple|$centre_tile" "$out/$leg.logcat" >/dev/null; then false; else true; fi
check "no dictated word or workspace name in the phone's log" $?
echo "drive-real: $leg, $fails failed"
exit $((fails > 0))
