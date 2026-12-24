#!/usr/bin/env bash
# Self-test for probes/m5wp10/day.sh: `count` over fixture logs, every counted line has a producer in the app, and
# `start`/`stop` against a stub adb (no device touched). bash 3.2 compatible. Exit 0 when every case passes.
set -uo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../.." && pwd)"
day="$here/day.sh"
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
fail=0
ok() { echo "ok   - $1"; }
no() { echo "FAIL - $1"; fail=1; }
D=12-26
L() { printf '%s %s  1234  5678 I Companion: %s\n' "$D" "$1" "$2"; }
expect() { # <case> <file> <key=value>...
  local name="$1" f="$2" out kv; shift 2
  out="$(bash "$day" count "$f")"
  for kv in "$@"; do
    grep -qxF -- "$kv" <<<"$out" || { no "$name: want $kv, got: $(tr '\n' ' ' <<<"$out")"; return; }
  done
  ok "$name"
}

{
  L 09:00:00.000 "link: state=connecting"
  L 09:00:01.000 "link: state=up leg=wifi ms=400"
  L 09:00:01.100 "link: workspaces n=3"
  L 09:00:02.000 "link: status state=running"
  L 09:00:02.000 "link: status state=running"   # a resumed stream repeats it: dropped
  L 09:00:03.000 "link: status state=idle"
  L 09:10:00.000 "dictation: start recognizer=ondevice"
  L 09:10:05.000 "link: result type=deliver_text ok=true"
  L 09:10:06.000 "link: result type=send_prompt ok=true"
  L 09:10:07.000 "link: result type=run_command ok=false code=bad_request"
  L 09:20:00.000 "link: drop leg=wifi reason=eof lines=9 up_ms=1000 ui=front"
  L 09:20:00.001 "link: state=off"
  L 09:20:01.000 "link: leg failed leg=wifi failure=Network why=timeout"
  L 09:20:12.000 "link: state=up leg=wifi ms=300"
  L 10:00:00.000 "link: drop leg=wifi reason=read timeout lines=9 up_ms=1000 ui=away"
  L 10:30:00.000 "link: state=ask_leg"
  L 10:30:05.000 "link: leg choice=use_tailnet"
  L 10:30:06.000 "link: state=up leg=tailnet ms=900"
  L 10:31:00.000 "link: request timed out type=keys"
  L 10:32:00.000 "link: request refused locally type=keys reason=link_off"
} >"$tmp/day.txt"
expect "a day" "$tmp/day.txt" lines=19 minutes=92 up_wifi=2 up_tailnet=1 drops=2 drops_front=1 \
  "drop_reasons=eof:1,read timeout:1" recover_s_max=12 unrecovered=0 leg_failed=1 asked=1 tailnet_taps=1 \
  tailnet_untapped=0 refused=0 status=2 workspaces=1 ok=2 not_ok=1 timed_out=1 refused_locally=1 dictations=1 \
  sends=1 control_errors=0 final=up_leg=tailnet

{
  L 23:59:50.000 "link: state=up leg=tailnet ms=9"
  L 23:59:55.000 "link: drop leg=tailnet reason=eof lines=9 up_ms=5 ui=front"
  D=12-27
  L 00:01:00.000 "link: control error err=IOException"
  L 00:01:01.000 "link: state=refused reason=pair_again"
} >"$tmp/bad.txt"
expect "a bad night: untapped tailnet, a drop never recovered, a refusal, past midnight" "$tmp/bad.txt" minutes=1 \
  tailnet_untapped=1 unrecovered=1 refused=1 control_errors=1 final=refused_reason=pair_again

D=12-26
{
  L 09:00:00.000 "link: leg choice=use_tailnet"
  L 09:00:01.000 "link: state=up leg=tailnet ms=9"
  L 09:10:00.000 "link: network change what=lost"
  L 09:10:01.000 "link: state=up leg=tailnet ms=9"
  L 09:20:00.000 "link: leg choice=retry_wifi"
  L 09:20:01.000 "link: state=up leg=tailnet ms=9"
  D=12-28
  L 09:30:00.000 "link: state=off"
  L 09:29:59.999 "link: state=connecting"
} >"$tmp/roam.txt"
expect "a tap dropped by a Wi-Fi retry or a network change, two days, a line out of order" "$tmp/roam.txt" \
  minutes=2909 up_tailnet=3 tailnet_taps=1 tailnet_untapped=1 tailnet_after_change=1
D=12-31
{ L 23:59:00.000 "link: state=off"; D=01-01; L 00:01:00.000 "link: state=off"; } >"$tmp/newyear.txt"
expect "past New Year" "$tmp/newyear.txt" minutes=2
D=12-26

: >"$tmp/empty.txt"
expect "an empty log" "$tmp/empty.txt" lines=0 minutes=0 drop_reasons=- final=-
bash "$day" count "$tmp/none.txt" >/dev/null 2>&1; [[ $? == 2 ]] && ok "a missing log exits 2" || no "a missing log exits 2"

# Every counted line has a producer, so a reworded log can't turn a count into a silent zero.
src="$(cat "$root"/app/src/main/java/com/claudesk/companion/link/*.kt "$root"/app/src/main/java/com/claudesk/companion/speech/*.kt)"
for s in 'log("link: state=$name' '"up leg=${s.leg.wire}"' '"refused reason=${s.reason.wire}"' '"ask_leg"' \
  'link: drop leg=${l.c.leg.wire} reason=' 'ui=$ui' '"front" else "away"' 'link: leg failed leg=' 'link: leg choice=use_tailnet' \
  'link: leg choice=retry_wifi' 'link: network change what=' \
  'link: status state=' 'link: workspaces n=' 'link: result type=${o.pending.request.type} ok=${m.ok}' \
  'link: request timed out type=' 'link: request refused locally type=' 'dictation: start recognizer=' \
  'link: control error err=' 'link: callback error err=' 'link: listener error err='; do
  grep -F -- "$s" <<<"$src" >/dev/null && ok "producer: $s" || no "no producer in the app for: $s"
done

# start/stop: a stub adb streams one capture; a leaked address fails the stop.
mkdir "$tmp/bin"
cat >"$tmp/bin/adb" <<'S'
#!/usr/bin/env bash
echo "$*" >>"$ADB_LOG"
case "$*" in
  *"list packages"*) echo "package:com.claudesk.companion uid:10123" ;;
  *"dumpsys battery"*) printf '  USB powered: true\n  level: 80\n' ;;
  *"date +"*) echo "12-26 09:00:00.000" ;;
  "logcat "*) cat "$ADB_FEED"; exec sleep 30 ;;
esac
S
chmod +x "$tmp/bin/adb"
run() { # <feed> <out>: start, wait for the feed, stop
  export ADB_FEED="$1" ADB_LOG="$tmp/adb.log"; : >"$ADB_LOG"
  PATH="$tmp/bin:$PATH" bash "$day" start "$2" >/dev/null || return 9
  for _ in $(seq 1 50); do [[ -s "$2/logcat.txt" ]] && break; sleep 0.1; done
  PATH="$tmp/bin:$PATH" bash "$day" stop "$2" 2>/dev/null
}
out="$(run "$tmp/day.txt" "$tmp/o1")"; st=$?
[[ $st == 0 ]] && grep -qx up_wifi=2 <<<"$out" && ok "start then stop counts the stream" || no "start then stop (exit $st)"
[[ ! -e "$tmp/o1/stream.pid" ]] && ok "no stream left" || no "a stream was left"
grep -E 'input |am start|install' "$tmp/adb.log" >/dev/null && no "it sent something to the phone" || ok "it sends nothing to the phone"
{ cat "$tmp/day.txt"; L 10:33:00.000 "link: oops 10.1.2.3"; } >"$tmp/leak.txt"
run "$tmp/leak.txt" "$tmp/o2" >/dev/null; st=$?
[[ $st == 6 ]] && ok "an address in the capture exits 6" || no "a leaked address: exit $st, want 6"
exit $fail
