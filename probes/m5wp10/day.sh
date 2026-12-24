#!/usr/bin/env bash
# M5 WP10: the acceptance day's passive capture. Counts what the Claudesk link did over a working day.
# Read-only on the phone (logcat + `dumpsys battery`, through probes/m2wp6/soak.sh's stream); sends no input anywhere.
#
#   bash probes/m5wp10/day.sh start <out> [package]   # default: the release app, com.claudesk.companion
#   bash probes/m5wp10/day.sh stop <out>              # stop the stream, print the counts, check hygiene
#   bash probes/m5wp10/day.sh count <logcat-file>     # one key=value per line:
#     lines, minutes          the app's lines (duplicates of a resumed stream dropped), first → last
#     up_wifi, up_tailnet     the link came up, by leg
#     drops, drops_front      an established link lost; of those, with the app in front
#     drop_reasons            reason:count, comma-separated ("-" if none)
#     recover_s_max           longest wait from a drop with the app in front to the next up, seconds
#     unrecovered             1 if the last drop with the app in front has no up after it
#     leg_failed              connection attempts that failed
#     asked, tailnet_taps     the strip asked for a leg; Use tailnet was tapped
#     tailnet_untapped        tailnet ups in a run with no tap since the last Wi-Fi up (must be 0)
#     refused                 link: state=refused (pair again, key locked, …)
#     status, workspaces      status and workspace-list messages from Claudesk
#     ok, not_ok, timed_out   request results
#     refused_locally         requests the phone refused itself
#     dictations, sends       dictations started; send_prompt ok
#     control_errors          link: control / callback errors
#     final                   the link's state when the log ends
# A gap in the capture (cable out) is back-filled from the phone's small log buffer only: read `minutes` beside it.
#
# bash 3.2 compatible. Exit codes: 0 ok, 2 usage / environment, 6 hygiene.
set -uo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=../lib-link-hygiene.sh
. "$here/../lib-link-hygiene.sh"
soak="$here/../m2wp6/soak.sh"
usage() { awk 'NR > 1 && /^#/ { print; next } NR > 1 { exit }' "$0" >&2; exit 2; }
[[ $# -ge 2 ]] || usage

count() { # <logcat-file>
  [[ -r "$1" ]] || { echo "no log at $1" >&2; exit 2; }
  awk '!seen[$0]++' "$1" | awk '
    !/ Companion: / { next }
    {
      lines++
      t = $2; split(t, h, ":"); s = h[1] * 3600 + h[2] * 60 + h[3]
      if (lines == 1) first = s
      if (s < last_s) day += 86400  # past midnight
      last_s = s; now = s + day
    }
    /link: state=up leg=/ {
      if (/leg=wifi/) { wifi++; tapped = 0 } else { tail++; if (!tapped) untapped++ }
      if (down) { w = now - down; if (w > rec) rec = w; down = 0 }
    }
    /link: drop leg=/ {
      drops++
      r = $0; sub(/.* reason=/, "", r); sub(/ lines=.*/, "", r)
      if (!(r in why)) order[++n] = r
      why[r]++
      if (/ui=front/) { front++; if (!down) down = now }
    }
    /link: leg failed / { failed++ }
    /link: state=ask_leg/ { asked++ }
    /link: leg choice=use_tailnet/ { taps++; tapped = 1 }
    /link: state=refused / { refused++ }
    /link: status state=/ { status++ }
    /link: workspaces n=/ { wss++ }
    /link: result type=.* ok=true/ { ok++ }
    /link: result type=.* ok=false/ { notok++ }
    /link: request timed out/ { late++ }
    /link: request refused locally/ { local_ref++ }
    /dictation: start recognizer=/ { dict++ }
    /link: result type=send_prompt ok=true/ { sends++ }
    /link: (control|callback) error/ { errs++ }
    /link: state=/ { f = $0; sub(/.*link: state=/, "", f); sub(/ ms=.*/, "", f); gsub(/ /, "_", f); final = f }
    END {
      reasons = ""
      for (i = 1; i <= n; i++) reasons = reasons (i > 1 ? "," : "") order[i] ":" why[order[i]]
      printf "lines=%d\nminutes=%d\n", lines, (lines ? int((now - first) / 60) : 0)
      printf "up_wifi=%d\nup_tailnet=%d\n", wifi, tail
      printf "drops=%d\ndrops_front=%d\ndrop_reasons=%s\n", drops, front, (reasons == "" ? "-" : reasons)
      printf "recover_s_max=%d\nunrecovered=%d\n", rec, (down ? 1 : 0)
      printf "leg_failed=%d\nasked=%d\ntailnet_taps=%d\ntailnet_untapped=%d\n", failed, asked, taps, untapped
      printf "refused=%d\nstatus=%d\nworkspaces=%d\n", refused, status, wss
      printf "ok=%d\nnot_ok=%d\ntimed_out=%d\nrefused_locally=%d\n", ok, notok, late, local_ref
      printf "dictations=%d\nsends=%d\ncontrol_errors=%d\n", dict, sends, errs
      printf "final=%s\n", (final == "" ? "-" : final)
    }'
}

case "$1" in
  start) bash "$soak" start "$2" "${3:-com.claudesk.companion}" ;;
  stop)
    bash "$soak" stop "$2" >"$2/hid-counts.txt" || exit 2
    counts="$(count "$2/logcat.txt")" || exit 2
    tee "$2/link-counts.txt" <<<"$counts"
    link_hygiene "$2/logcat.txt" || exit 6
    ;;
  count) count "$2" ;;
  *) usage ;;
esac
