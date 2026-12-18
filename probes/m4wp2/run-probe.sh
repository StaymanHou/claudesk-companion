#!/usr/bin/env bash
# M4 WP2: runs the debug speech probe on the phone and saves its result lines.
#
#   bash probes/m4wp2/run-probe.sh caps
#   bash probes/m4wp2/run-probe.sh download            (M5 WP1: fetch LANG_TAG's on-device model, API 34+)
#   bash probes/m4wp2/run-probe.sh dictate <label> <recognizer> <segmented> <biasing> <preferOffline> <audio> <from> <to>
#     e.g. dictate ondevice-seg-nobias ondevice true false false p 1 10
#   env: SEGMODE=audio|silence (what ends a segmented session), SILENCE_MS=4000, TRACE=true (callback lines),
#        FORMATTING=off|quality|latency (M4 WP9: EXTRA_ENABLE_FORMATTING; logged as fmt=)
#        LANG_TAG=en-US (M5 WP1: EXTRA_LANGUAGE for caps/download/dictate, e.g. zh-CN; logged as lang=)
#
# The probe is a debug-only activity (app/src/debug), so it never starts the debug app's HID service
# and the release app keeps the Mac link. It sends no input to the phone (no `adb shell input`).
# Audio comes from probes/m4wp2/make-audio.sh (raw PCM), copied into the debug app's files/speech/.
# Results: the probe's own files/probe.log (it outlives logcat's ring buffer), filtered to this run,
# saved to probes/m4wp2/results/<label>.log. Those lines carry the recognizers' transcript of our own
# TTS fixture only. Exit: 0 done, 1 timed out, 2 usage/setup, 3 install blocked or failed (Play Protect
# dialog named), 4 the probe never started the run. INSTALL_TIMEOUT (s, default 45) bounds the install;
# START_WAIT (s, default 20) bounds the wait for the start line. APK, RESULTS_DIR and STAMP override
# paths (probes/m4wp2/test-run-probe.sh runs the driver against a stub adb in a scratch dir).
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../.." && pwd)"
pkg=com.claudesk.companion.debug
act="$pkg/com.claudesk.companion.debugprobe.SpeechProbeActivity"
apk="${APK:-$root/app/build/outputs/apk/debug/app-debug.apk}"
results="${RESULTS_DIR:-$here/results}"
START_WAIT="${START_WAIT:-20}"
LANG_TAG="${LANG_TAG:-en-US}"
DOWNLOAD_WAIT="${DOWNLOAD_WAIT:-600}"
INSTALL_TIMEOUT="${INSTALL_TIMEOUT:-45}"

ash() { adb shell "$@" </dev/null; }

# What's in front on the phone (component only), for the abort messages.
# The dump is captured first: piping it into `grep -m1` under pipefail would SIGPIPE adb and fire the
# fallback after the component was already printed (M4 WP2 review).
front() {
  local w c
  w="$(ash dumpsys window)"
  c="$(grep -m1 mCurrentFocus <<<"$w" | grep -oE '[A-Za-z0-9_.]+/[A-Za-z0-9_.$]+' | head -1)" || true
  echo "${c:-unknown}"
}

# Installs the debug APK only when it changed since this driver last installed it. An adb install of
# a new APK can wait on Play Protect's "Send app for a security check?" dialog (2026-12-13: a run hung
# 30 min on it), so the install gets a timeout and names the dialog instead of hanging silently.
install_if_changed() {
  local stamp="${STAMP:-$here/.installed-apk.sha256}" sum
  sum="$(shasum -a 256 "$apk" | cut -d' ' -f1)"
  if [[ -f "$stamp" && "$(cat "$stamp")" == "$sum" && "$(ash pm path "$pkg")" == *package:* ]]; then
    return 0
  fi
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
    sleep 2
    t=$((t + 2))
  done
  wait "$pid" || { echo "ABORT: adb install failed" >&2; exit 3; }
  echo "$sum" >"$stamp"
}

setup() {
  [[ -f "$apk" ]] || { echo "build the debug APK first" >&2; exit 2; }
  install_if_changed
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

[[ $# -ge 1 ]] || { echo "usage: $0 caps | download | dictate <label> <recognizer> <seg> <bias> <offline> <audio> <from> <to>" >&2; exit 2; }
setup
since="$(($(date +%s) * 1000))"
case "$1" in
  caps)
    ash am start -W -f 0x10008000 -n "$act" --es probe caps --es lang "$LANG_TAG" >/dev/null
    sleep 8
    label=caps; [[ "$LANG_TAG" != en-US ]] && label="caps-$LANG_TAG"
    save "$label" "$since"
    cat "$results/$label.log"
    ;;
  download)
    ash am start -W -f 0x10008000 -n "$act" --es probe download --es lang "$LANG_TAG" >/dev/null
    if ! wait_for "PROBE speech-download lang=$LANG_TAG result=start" "$START_WAIT"; then
      echo "ABORT: the probe never started the download (front: $(front))" >&2
      exit 4
    fi
    if wait_for "PROBE speech-download lang=$LANG_TAG result=(success|scheduled|error|ondevice-unavailable)" "$DOWNLOAD_WAIT"; then rc=0; else rc=1; echo "timed out after ${DOWNLOAD_WAIT}s" >&2; fi
    save "download-$LANG_TAG" "$since"
    cat "$results/download-$LANG_TAG.log"
    exit "$rc"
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
      --es segMode "${SEGMODE:-audio}" --ei silenceMs "${SILENCE_MS:-4000}" --ez trace "${TRACE:-false}" \
      --es formatting "${FORMATTING:-off}" --es lang "$LANG_TAG" >/dev/null
    # The probe logs a start line at once; without it the intent never landed (e.g. the activity was
    # recreated without extras behind another app), so abort now instead of waiting out the whole run.
    if ! wait_for "PROBE dictate network=$label start=" "$START_WAIT"; then
      echo "ABORT: the probe never started '$label' (front: $(front))" >&2
      exit 4
    fi
    if wait_for "PROBE dictate network=$label done=" "$secs"; then rc=0; else rc=1; echo "timed out after ${secs}s" >&2; fi
    save "$label" "$since"
    ash am start -n "$act" --es probe stop >/dev/null || true
    exit "$rc"
    ;;
  *) echo "unknown probe $1" >&2; exit 2 ;;
esac
