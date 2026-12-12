#!/usr/bin/env bash
# M2 WP6 soak instrument: counts the release app's link wakes and failures over an hour of real use.
# Read-only on the phone (logcat + `dumpsys battery`); sends no input anywhere.
#
#   probes/m2wp6/soak.sh start <out-dir> [package]
#       Records <out>/battery-start.txt (epoch, level, power source), then streams the app's own
#       `Companion` log lines (`adb logcat --uid=<app uid>`, threadtime) into <out>/logcat.txt in the
#       background. If adb drops (cable out, wireless debugging reconnect), the stream waits for the device
#       and resumes from the last line's time, so short gaps are back-filled from the phone's buffer.
#       The stream's pid is in <out>/stream.pid. Package defaults to the release app, com.claudesk.companion.
#       SOAK_SINCE='MM-DD hh:mm:ss.mmm' starts the stream from that phone time instead of now (back-fills a
#       late start from the phone's log buffer, which holds only the last few minutes on a busy phone).
#   probes/m2wp6/soak.sh stop <out-dir>
#       Stops the stream, records <out>/battery-end.txt, and prints the count (below) plus the battery
#       line: drain in % over the minutes, or "n/a" when the phone was powered at either end.
#   probes/m2wp6/soak.sh count <logcat-file>
#       Prints one `key=value` per line from the app's wake log (LinkController/HidService lines):
#         lines            the app's lines read (duplicates from a resumed stream dropped)
#         minutes          first → last line
#         wakes            the link became ready: requested + mac_initiated
#         requested        "HID connect requested → ready in N ms" (the app asked; Reconnect, UI in front)
#         mac_initiated    "HID link ready (Mac-initiated)"
#         ready_ms_max     the slowest requested wake, ms (0 if none)
#         ready_ms_median  the median requested wake, ms
#         drops            "HID conn state=disconnected" (the link went down, for any reason)
#         failed_wakes     "HID connect failed after N ms" (the 5 s connect timeout: the strip offers Reconnect)
#         final            the link's state when the log ends: connected, registered (up, no link: e.g. dropped
#                          while the app was in the background, which reconnects only with its UI in front),
#                          connecting, error, starting, or stopped(<reason>) after a service stop (the stop path
#                          detaches before teardown, so it logs no last "HID state" line: the stop lines tell it)
#         connecting_at_end 1 if the log ends mid-connect (a requested wake that never resolved)
#         refused          "HID input refused" (input pressed while not ready: blocked, never buffered)
#         pointer_refused  "HID pointer refused"
#         send_failed      "HID send failed" (a report the stack wouldn't take)
#         stops            "HID service stopping (<reason>)" reasons, comma-separated ("-" if none)
#       A soak passes when failed_wakes=0, connecting_at_end=0 and send_failed=0. `final` is context, not a
#       verdict: registered or stopped(…) at the end is normal in unscripted use.
#
# bash 3.2 compatible. Exit codes: 0 ok, 2 usage / environment.
set -uo pipefail

usage() { awk 'NR > 1 && /^#/ { print; next } NR > 1 { exit }' "$0" >&2; exit 2; }
[[ $# -ge 2 ]] || usage
cmd="$1" arg="$2"

count() { # <logcat-file>
  [[ -r "$1" ]] || { echo "no log at $1" >&2; exit 2; }
  awk '!seen[$0]++' "$1" | awk '
    !/ Companion: / { next }  # only the Companion tag counts
    {
      lines++
      t = $2; sub(/\..*/, "", t); split(t, h, ":"); s = h[1] * 3600 + h[2] * 60 + h[3]
      if (first == "") first = s
      if (s < last_s) day += 86400  # past midnight
      last_s = s; last = s + day
    }
    /HID connect requested → ready in [0-9]+ ms/ {
      requested++; v = $0; sub(/.*ready in /, "", v); sub(/ ms.*/, "", v); ms[requested] = v + 0
    }
    /HID link ready \(Mac-initiated\)/ { mac++ }
    /HID conn state=disconnected/ { drops++ }
    /HID connect failed after/ { failed++ }
    /HID state / { st = $0; sub(/.*HID state /, "", st); sub(/\(.*/, "", st); final = tolower(st) }
    /HID service started/ { final = "starting"; reason = "" }
    /HID service stopped/ || /HID unregistered and proxy closed/ { final = "stopped(" (reason == "" ? "?" : reason) ")" }
    /HID input refused/ { refused++ }
    /HID pointer refused/ { prefused++ }
    /HID send failed/ { sendfail++ }
    /HID service stopping \(/ { r = $0; sub(/.*stopping \(/, "", r); sub(/\).*/, "", r); stops = stops (stops == "" ? "" : ",") r; reason = r }
    END {
      n = requested + 0
      # insertion sort (n is small) for the median and max
      for (i = 2; i <= n; i++) { v = ms[i]; j = i - 1; while (j >= 1 && ms[j] > v) { ms[j + 1] = ms[j]; j-- } ms[j + 1] = v }
      med = 0; if (n > 0) med = (n % 2) ? ms[(n + 1) / 2] : int((ms[n / 2] + ms[n / 2 + 1]) / 2)
      printf "lines=%d\n", lines
      printf "minutes=%d\n", (lines > 0 ? int((last - first) / 60) : 0)
      printf "wakes=%d\n", n + mac
      printf "requested=%d\nmac_initiated=%d\n", n, mac
      printf "ready_ms_max=%d\nready_ms_median=%d\n", (n > 0 ? ms[n] : 0), med
      printf "drops=%d\nfailed_wakes=%d\n", drops, failed
      printf "final=%s\n", (final == "" ? "-" : final)
      printf "connecting_at_end=%d\n", (final == "connecting") ? 1 : 0
      printf "refused=%d\npointer_refused=%d\nsend_failed=%d\n", refused, prefused, sendfail
      printf "stops=%s\n", (stops == "" ? "-" : stops)
    }'
}

battery() { # <file>: epoch, level, powered (any power source on)
  local b
  b="$(adb shell dumpsys battery </dev/null 2>/dev/null)" || return 1
  {
    echo "epoch=$(date +%s)"
    echo "level=$(awk -F': ' '/^ *level:/ { print $2 + 0; exit }' <<<"$b")"
    if grep -E '(AC|USB|Wireless|Dock) powered: true' <<<"$b" >/dev/null; then echo "powered=1"; else echo "powered=0"; fi
  } >"$1"
}

val() { sed -n "s/^$1=//p" "$2"; }  # <key> <file>

is_stream() { # <pid>: true only if it is alive and is a `soak.sh start` process (a stale pid file can name anything)
  local c
  c="$(ps -p "$1" -o command= 2>/dev/null)" || return 1
  [[ "$c" == *"soak.sh start"* ]]
}

start() { # <out> [pkg]
  local out="$1" pkg="${2:-com.claudesk.companion}" uid
  mkdir -p "$out" || exit 2
  [[ -f "$out/stream.pid" ]] && is_stream "$(cat "$out/stream.pid")" && { echo "a stream is already running for $out" >&2; exit 2; }
  uid="$(adb shell cmd package list packages -U "$pkg" </dev/null 2>/dev/null | awk -v p="package:$pkg" '$1 == p { sub(/uid:/, "", $2); print $2 }' | tr -d '\r')"
  [[ -n "$uid" ]] || { echo "$pkg isn't installed (or no device)" >&2; exit 2; }
  battery "$out/battery-start.txt" || { echo "can't read the battery (no device?)" >&2; exit 2; }
  local since
  since="${SOAK_SINCE:-$(adb shell "date +'%m-%d %H:%M:%S.000'" </dev/null | tr -d '\r')}"  # one arg: the device shell re-parses it
  [[ "$since" =~ ^[0-9]{2}-[0-9]{2}\ [0-9:.]+$ ]] || { echo "can't read the phone's clock (got '$since')" >&2; exit 2; }
  : >>"$out/logcat.txt"
  (
    child=""
    trap '[[ -n "$child" ]] && kill "$child" 2>/dev/null; exit 0' TERM INT
    while :; do
      adb wait-for-device </dev/null >/dev/null 2>&1 &
      child=$!
      wait "$child"
      last="$(tail -n 1 "$out/logcat.txt" | awk '/ Companion: / { print $1 " " $2 }')"
      adb logcat -v threadtime --uid="$uid" -T "${last:-$since}" -s 'Companion:*' </dev/null >>"$out/logcat.txt" 2>/dev/null &
      child=$!
      wait "$child"
      sleep 2 &  # every wait is a background child + `wait`, so TERM is handled at once
      child=$!
      wait "$child"
    done
  ) </dev/null >/dev/null 2>&1 &  # detached from the caller's stdout, so `$(soak.sh start …)` returns
  echo $! >"$out/stream.pid"
  echo "soak started: $pkg (uid $uid) → $out/logcat.txt, battery $(val level "$out/battery-start.txt")% powered=$(val powered "$out/battery-start.txt")"
}

stop() { # <out>
  local out="$1" pid mins drain
  [[ -f "$out/stream.pid" ]] || { echo "no stream.pid in $out" >&2; exit 2; }
  pid="$(cat "$out/stream.pid")"
  if is_stream "$pid"; then
    kill "$pid" 2>/dev/null  # its trap kills the current child (logcat, wait-for-device or the pause)
    for _ in 1 2 3 4 5; do kill -0 "$pid" 2>/dev/null || break; sleep 0.2; done
    pkill -TERM -P "$pid" 2>/dev/null  # belt and braces for a child the trap missed
  else
    echo "stream.pid ($pid) isn't a running soak stream (already gone, or the Mac restarted): nothing killed" >&2
  fi
  rm -f "$out/stream.pid"
  battery "$out/battery-end.txt" || echo "can't read the battery at stop" >&2
  count "$out/logcat.txt"
  if [[ -f "$out/battery-end.txt" ]]; then
    mins=$(( ($(val epoch "$out/battery-end.txt") - $(val epoch "$out/battery-start.txt")) / 60 ))
    if [[ "$(val powered "$out/battery-start.txt")" == 0 && "$(val powered "$out/battery-end.txt")" == 0 ]]; then
      drain=$(( $(val level "$out/battery-start.txt") - $(val level "$out/battery-end.txt") ))
      echo "battery=${drain}% over ${mins} min (unplugged)"
    else
      echo "battery=n/a (powered at start or end; ${mins} min)"
    fi
  fi
}

case "$cmd" in
  start) start "$arg" "${3:-}" ;;
  stop) stop "$arg" ;;
  count) count "$arg" ;;
  *) usage ;;
esac
