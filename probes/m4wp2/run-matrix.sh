#!/usr/bin/env bash
# M4 WP2 Phase 2: runs the recognizer matrix over all 10 prompts, one configuration after another
# (the phone is one exclusive resource: never run two of these at once), then brings the release
# app back to the front. While the probe is in front, the release app's UI is gone, so its HID link
# idle-stops after 10 min (by design, M2 WP3); reopening the app reconnects it in ~2 s.
#
#   bash probes/m4wp2/run-matrix.sh [config ...]     # default: the five main configurations
#   config = <label>:<recognizer>:<biasing>:<preferOffline>:<audio-prefix>   (all segmented, audio-ended)
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
configs=("$@")
if [[ ${#configs[@]} -eq 0 ]]; then
  configs=(
    ondevice-seg-nobias:ondevice:false:false:p
    ondevice-seg-bias:ondevice:true:false:p
    default-seg-nobias:default:false:false:p
    default-seg-bias:default:true:false:p
    default-seg-nobias-offline:default:false:true:p
  )
fi

rc=0
for c in "${configs[@]}"; do
  IFS=: read -r label rec bias off audio <<<"$c"
  echo "== $label ($(date +%H:%M:%S))"
  bash "$here/run-probe.sh" dictate "$label" "$rec" true "$bias" "$off" "$audio" 1 10 | tail -1 || rc=1
done

adb shell am start -f 0x10008000 -n com.claudesk.companion/.MainActivity </dev/null >/dev/null 2>&1 || true
echo "== done ($(date +%H:%M:%S)) rc=$rc; release app brought back to the front"
exit "$rc"
