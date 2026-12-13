#!/usr/bin/env bash
# M4 WP2: runs the debug speech probe on the phone and saves its result lines.
#
#   bash probes/m4wp2/run-probe.sh caps
#   bash probes/m4wp2/run-probe.sh dictate <label> <recognizer> <segmented> <biasing> <preferOffline> <audio> <from> <to>
#     e.g. dictate ondevice-seg-nobias ondevice true false false p 1 10
#   env: SEGMODE=audio|silence (what ends a segmented session), SILENCE_MS=4000, TRACE=true (callback lines)
#
# The probe is a debug-only activity (app/src/debug), so it never starts the debug app's HID service
# and the release app keeps the Mac link. It sends no input to the phone (no `adb shell input`).
# Audio comes from probes/m4wp2/make-audio.sh (raw PCM), copied into the debug app's files/speech/.
# Results: the probe's own files/probe.log (it outlives logcat's ring buffer), filtered to this run,
# saved to probes/m4wp2/results/<label>.log. Those lines carry the recognizers' transcript of our own
# TTS fixture only. Exit: 0 done, 1 timed out, 2 usage/setup.
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../.." && pwd)"
pkg=com.claudesk.companion.debug
act="$pkg/com.claudesk.companion.debugprobe.SpeechProbeActivity"
apk="$root/app/build/outputs/apk/debug/app-debug.apk"
results="$here/results"

ash() { adb shell "$@" </dev/null; }

setup() {
  [[ -f "$apk" ]] || { echo "build the debug APK first" >&2; exit 2; }
  adb install -r "$apk" >/dev/null
  ash pm grant "$pkg" android.permission.RECORD_AUDIO
  ash rm -rf /data/local/tmp/m4wp2
  ash mkdir -p /data/local/tmp/m4wp2
  local f
  for f in "$here"/audio/*.pcm; do adb push "$f" /data/local/tmp/m4wp2/ >/dev/null 2>&1 || { echo "push failed: $f" >&2; exit 2; }; done
  # adb shell joins its arguments into one remote command line, so the inner script is one quoted string.
  ash "run-as $pkg sh -c 'mkdir -p files/speech && cp /data/local/tmp/m4wp2/*.pcm files/speech/ && rm -f files/probe.log'"
  ash rm -rf /data/local/tmp/m4wp2
}

# Waits for a probe.log line matching $1 (extended regex), up to $2 seconds.
wait_for() {
  local pat="$1" limit="$2" t=0 log
  while ((t < limit)); do
    log="$(ash run-as "$pkg" cat files/probe.log 2>/dev/null || true)"
    if grep -E "$pat" >/dev/null <<<"$log"; then return 0; fi
    sleep 5
    t=$((t + 5))
  done
  return 1
}

save() {
  local label="$1" since="$2"
  mkdir -p "$results"
  ash run-as "$pkg" cat files/probe.log | awk -v s="$since" '$1 >= s { sub(/^[0-9]+ /, ""); print }' >"$results/$label.log"
  echo "saved $results/$label.log ($(grep -c 'PROBE dictate .* idx=' "$results/$label.log" || true) prompt lines)"
}

[[ $# -ge 1 ]] || { echo "usage: $0 caps | dictate <label> <recognizer> <seg> <bias> <offline> <audio> <from> <to>" >&2; exit 2; }
setup
since="$(($(date +%s) * 1000))"
case "$1" in
  caps)
    ash am start -W -f 0x10008000 -n "$act" --es probe caps >/dev/null
    sleep 8
    save caps "$since"
    cat "$results/caps.log"
    ;;
  dictate)
    [[ $# -eq 9 ]] || { echo "dictate needs 8 arguments" >&2; exit 2; }
    label="$2"
    # Audio seconds for the range bound the wait: real-time playback plus slack per prompt.
    secs=0
    for ((i = $8; i <= $9; i++)); do
      f="$here/audio/$7$(printf '%02d' "$i").pcm"
      [[ -f "$f" ]] && secs=$((secs + $(wc -c <"$f") / 32000 + 50))
    done
    ash am start -W -f 0x10008000 -n "$act" --es probe dictate --es label "$label" --es recognizer "$3" \
      --ez segmented "$4" --ez biasing "$5" --ez preferOffline "$6" --es audio "$7" --ei from "$8" --ei to "$9" \
      --es segMode "${SEGMODE:-audio}" --ei silenceMs "${SILENCE_MS:-4000}" --ez trace "${TRACE:-false}" >/dev/null
    if wait_for "PROBE dictate network=$label done=" "$secs"; then rc=0; else rc=1; echo "timed out after ${secs}s" >&2; fi
    save "$label" "$since"
    ash am start -n "$act" --es probe stop >/dev/null || true
    exit "$rc"
    ;;
  *) echo "unknown probe $1" >&2; exit 2 ;;
esac
