#!/usr/bin/env bash
# Self-test for probes/m2wp6/soak.sh: `count` over fixture logs (no device needed), and `start`/`stop`
# against a stub `adb` (no device touched). bash 3.2 compatible. Exit 0 when every case passes.
set -uo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
soak="$here/soak.sh"
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
pass=0 fail=0
ok() { echo "ok   - $1"; pass=$((pass + 1)); }
no() { echo "FAIL - $1"; fail=$((fail + 1)); }
L() { printf '12-12 %s  1234  5678 I Companion: %s\n' "$1" "$2"; }  # <hh:mm:ss.mmm> <message>

expect() { # <case> <file> <key=value>...
  local name="$1" f="$2" out kv; shift 2
  out="$(bash "$soak" count "$f")"
  for kv in "$@"; do
    grep -qx -- "$kv" <<<"$out" || { no "$name: want $kv, got: $(tr '\n' ' ' <<<"$out")"; return; }
  done
  ok "$name"
}

# 1. A clean hour: one wake at the start, nothing else.
{
  L 10:00:00.000 "HID state Registered"
  L 10:00:00.010 "HID connect requested ok=true"
  L 10:00:01.900 "HID conn state=connected host=computer"
  L 10:00:02.200 "HID connect requested → ready in 2190 ms"
  L 10:00:02.201 "HID state Connected"
  L 11:00:30.000 "HID state Connected"
} >"$tmp/clean.txt"
expect "clean hour" "$tmp/clean.txt" lines=6 minutes=60 wakes=1 requested=1 mac_initiated=0 ready_ms_max=2190 \
  ready_ms_median=2190 drops=0 failed_wakes=0 final=connected connecting_at_end=0 refused=0 send_failed=0 stops=-

# 2. Three forced drops, all recovered (two by Connect, one by the Mac after its sleep).
{
  L 10:00:02.200 "HID connect requested → ready in 1200 ms"
  L 10:00:02.201 "HID state Connected"
  L 10:10:00.000 "HID service stopping (user disconnect)"
  L 10:10:00.040 "HID service stopped"
  L 10:10:00.050 "HID conn state=disconnected host=computer"
  L 10:10:00.060 "HID unregistered and proxy closed"
  L 10:10:04.000 "HID service started"
  L 10:10:04.100 "HID state Registered"
  L 10:10:05.000 "HID connect requested → ready in 900 ms"
  L 10:10:05.001 "HID state Connected"
  L 10:20:00.000 "HID conn state=disconnected host=computer"
  L 10:20:00.010 "HID state Registered"
  L 10:25:00.000 "HID link ready (Mac-initiated)"
  L 10:25:00.001 "HID state Connected"
  L 10:30:00.000 "HID conn state=disconnected host=computer"
  L 10:30:00.010 "HID state Registered"
  L 10:30:01.000 "HID connect requested → ready in 3000 ms"
  L 10:30:01.001 "HID state Connected"
} >"$tmp/drops.txt"
expect "three drops recovered" "$tmp/drops.txt" wakes=4 requested=3 mac_initiated=1 ready_ms_max=3000 \
  ready_ms_median=1200 drops=3 failed_wakes=0 final=connected connecting_at_end=0 "stops=user disconnect"

# 3. A reconnect that never completes: the 5 s timeout fails it and the log ends with the link down.
{
  L 10:00:02.201 "HID state Connected"
  L 10:05:00.000 "HID conn state=disconnected host=computer"
  L 10:05:00.010 "HID state Registered"
  L 10:05:01.000 "HID state Connecting"
  L 10:05:06.000 "HID connect failed after 5000 ms"
  L 10:05:06.001 "HID state Registered"
} >"$tmp/stuck.txt"
expect "reconnect never completes" "$tmp/stuck.txt" wakes=0 drops=1 failed_wakes=1 final=registered connecting_at_end=0

# 3b. The log ends mid-connect: a requested wake that never resolved.
{
  L 10:00:02.201 "HID state Connected"
  L 10:05:00.000 "HID conn state=disconnected host=computer"
  L 10:05:00.010 "HID state Registered"
  L 10:05:01.000 "HID state Connecting"
} >"$tmp/pending.txt"
expect "log ends mid-connect" "$tmp/pending.txt" final=connecting connecting_at_end=1 failed_wakes=0

# 3c. The service stops at the end (idle stop): no last state line from it, the stop lines tell it.
{
  L 10:00:02.201 "HID state Connected"
  L 10:20:00.000 "HID service stopping (idle 10 min)"
  L 10:20:00.040 "HID service stopped"
  L 10:20:00.050 "HID conn state=disconnected host=computer"
  L 10:20:00.060 "HID unregistered and proxy closed"
} >"$tmp/idlestop.txt"
expect "idle stop at the end" "$tmp/idlestop.txt" "final=stopped(idle 10 min)" connecting_at_end=0 drops=1 failed_wakes=0

# 3d. A drop while the app is in the background: it stays Registered (reconnects only with its UI in
#     front). Context, not a failure.
{
  L 10:00:02.201 "HID state Connected"
  L 10:30:00.000 "HID conn state=disconnected host=computer"
  L 10:30:00.010 "HID state Registered"
} >"$tmp/bgdrop.txt"
expect "background drop" "$tmp/bgdrop.txt" final=registered connecting_at_end=0 failed_wakes=0 drops=1

# 4. Input pressed while the link is down: refused (blocked, never buffered), counted.
{
  L 10:00:02.201 "HID state Connected"
  L 10:01:00.000 "HID conn state=disconnected host=computer"
  L 10:01:00.010 "HID state Registered"
  L 10:01:01.000 "HID input refused (NotReady, 1 reports)"
  L 10:01:01.500 "HID input refused (NotReady, 2 reports)"
  L 10:01:01.600 "HID pointer refused (not ready, 40 more reports)"
  L 10:01:02.000 "HID connect requested → ready in 1500 ms"
  L 10:01:02.001 "HID state Connected"
  L 10:01:03.000 "HID send failed (link down)"
} >"$tmp/refused.txt"
expect "refused input while down" "$tmp/refused.txt" refused=2 pointer_refused=1 send_failed=1 wakes=1 final=connected

# 5. A resumed stream repeats its last line: duplicates are dropped; a run past midnight keeps counting.
{
  L 23:50:00.000 "HID connect requested → ready in 1000 ms"
  L 23:50:00.001 "HID state Connected"
  L 23:50:00.001 "HID state Connected"
  printf '12-13 00:20:00.000  1234  5678 I Companion: HID state Connected\n'
} >"$tmp/resume.txt"
expect "resumed stream de-duplicated, past midnight" "$tmp/resume.txt" lines=3 minutes=30 wakes=1

# 6. Lines from other tags are ignored; an empty log counts zeros.
{
  printf '12-12 10:00:00.000  1  2 I Other: HID state Connecting\n'
  printf '12-12 10:00:01.000  1  2 I Other: HID connect failed after 5000 ms\n'
  printf '12-12 10:00:02.000  1  2 I Other: HID input refused (NotReady, 1 reports)\n'
} >"$tmp/other.txt"
expect "other tags ignored" "$tmp/other.txt" lines=0 wakes=0 final=- connecting_at_end=0 failed_wakes=0 refused=0
: >"$tmp/empty.txt"
expect "empty log" "$tmp/empty.txt" lines=0 minutes=0 wakes=0

# 7. start/stop against a stub adb: files written, battery n/a when powered, the stream stopped.
mkdir -p "$tmp/bin"
cat >"$tmp/bin/adb" <<'STUB'
#!/usr/bin/env bash
case "$*" in
  "shell cmd package list packages -U com.claudesk.companion") echo "package:com.claudesk.companion uid:10395,1010395" ;;
  "shell dumpsys battery") printf '  AC powered: %s\n  level: 88\n' "${STUB_POWERED:-true}" ;;
  "shell date"*) echo "12-12 10:00:00.000" ;;
  "wait-for-device") exit 0 ;;
  logcat*) echo "12-12 10:00:01.000  1  2 I Companion: HID state Connected"; sleep 30 ;;
  *) echo "stub adb: unexpected: $*" >&2; exit 9 ;;
esac
STUB
chmod +x "$tmp/bin/adb"
out="$(PATH="$tmp/bin:$PATH" bash "$soak" start "$tmp/run" 2>&1)"
sleep 1
if [[ -f "$tmp/run/battery-start.txt" && -f "$tmp/run/stream.pid" ]] && grep -q "uid 10395,1010395" <<<"$out"; then
  ok "start: battery snapshot + stream pid ($out)"
else
  no "start: $out"
fi
spid="$(cat "$tmp/run/stream.pid" 2>/dev/null)"
out="$(PATH="$tmp/bin:$PATH" bash "$soak" stop "$tmp/run" 2>&1)"
if grep -qx "wakes=0" <<<"$out" && grep -q "^battery=n/a (powered" <<<"$out" && grep -qx "connecting_at_end=0" <<<"$out"; then
  ok "stop: count + battery n/a while powered"
else
  no "stop: $out"
fi
sleep 0.5
if [[ -n "$spid" ]] && kill -0 "$spid" 2>/dev/null; then no "stop: the stream ($spid) is still running"; kill "$spid"; else ok "stop: the stream is gone"; fi

# 8. Unplugged at both ends: a drain figure.
STUB_POWERED=false PATH="$tmp/bin:$PATH" bash "$soak" start "$tmp/run2" >/dev/null 2>&1; sleep 0.5
out="$(STUB_POWERED=false PATH="$tmp/bin:$PATH" bash "$soak" stop "$tmp/run2" 2>&1)"
grep -q "^battery=0% over 0 min (unplugged)" <<<"$out" && ok "unplugged: drain reported" || no "unplugged: $out"

# 8b. A stale stream.pid naming some other process: stop kills nothing (a pid can be reused after a reboot).
mkdir -p "$tmp/run3"; sleep 30 & other=$!
echo "$other" >"$tmp/run3/stream.pid"; printf 'epoch=1\nlevel=50\npowered=1\n' >"$tmp/run3/battery-start.txt"; : >"$tmp/run3/logcat.txt"
out="$(PATH="$tmp/bin:$PATH" bash "$soak" stop "$tmp/run3" 2>&1)"
if kill -0 "$other" 2>/dev/null && grep -q "isn't a running soak stream" <<<"$out"; then ok "stale pid: another process is left alone"; else no "stale pid: $out"; fi
kill "$other" 2>/dev/null; wait "$other" 2>/dev/null

# 9. Usage.
bash "$soak" >/dev/null 2>&1; [[ $? -eq 2 ]] && ok "no arguments: usage (exit 2)" || no "no arguments: not exit 2"
bash "$soak" count "$tmp/nope.txt" >/dev/null 2>&1; [[ $? -eq 2 ]] && ok "count of a missing file: exit 2" || no "count of a missing file: not exit 2"

# 10. Every log line `count` matches is still produced by the app (a renamed line would make the soak
#     count zero, silently). The patterns are the app's literal strings, as they appear in the source.
src="$here/../../app/src/main/java/com/claudesk/companion/hid"
missing=""
for p in 'HID connect requested → ready in ' 'HID link ready (Mac-initiated)' 'HID conn state=' \
  'HID connect failed after ' 'HID state ' 'HID input refused' 'HID pointer refused' 'HID send failed' \
  'HID service stopping ('; do
  grep -rqF -- "$p" "$src" || missing="$missing '$p'"
done
grep -qF '"disconnected"' "$src/HidService.kt" || missing="$missing 'stateName → \"disconnected\"'"
[[ -z "$missing" ]] && ok "every counted log line has a producer in app/…/hid/" || no "no producer in the app for:$missing"
# …and every one of those patterns is one `count` actually uses (as written in its awk regexes).
body="$(sed -n '/^count()/,/^}/p' "$soak")"  # the awk program only, not the header that names the same lines
[[ -n "$body" ]] || no "can't find count() in soak.sh"
gone=""
for p in 'HID connect requested → ready in' 'HID link ready \(Mac-initiated\)' 'HID conn state=disconnected' \
  'HID connect failed after' 'HID state ' 'HID input refused' 'HID pointer refused' 'HID send failed' \
  'HID service stopping \('; do
  grep -qF -- "$p" <<<"$body" || gone="$gone '$p'"
done
[[ -z "$gone" ]] && ok "soak.sh still matches each of them" || no "soak.sh no longer matches:$gone"

echo "test-soak: $pass passed, $fail failed"
[[ $fail -eq 0 ]]
