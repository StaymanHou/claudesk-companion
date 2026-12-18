#!/usr/bin/env bash
# M4 WP2: renders the WP4 dictation prompts to raw PCM for the Pixel's recognizers, silently.
#
#   bash probes/m4wp2/make-audio.sh [voice] [prefix] [prompts-file]
#     voice   a macOS `say` voice (default Samantha); prefix = file prefix (default p)
#     prompts-file  one prompt per line (default the WP4 prompts; M4 WP9 passes probes/m4wp9/spoken-punct.txt)
#
# `say -o` writes to a file: no sound is played and no app is activated (the Mac is shared).
# A 1.2 s silence ([[slnc 1200]]) follows each sentence, so the recognizers meet real pauses,
# as in the operator's long, paused dictation. Output: probes/m4wp2/audio/<prefix>NN.pcm,
# 16 kHz mono signed 16-bit little-endian, no header (EXTRA_AUDIO_SOURCE's raw PCM). The
# directory is gitignored; this script is the record of how the audio was made.
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
voice="${1:-Samantha}"
prefix="${2:-p}"
prompts="${3:-$here/../wp4/assets/dictation-prompts.txt}"
out="$here/audio"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
mkdir -p "$out"

[[ -f "$prompts" ]] || { echo "missing $prompts" >&2; exit 2; }
say -v "$voice" -o "$tmp/check.aiff" "check" || { echo "voice '$voice' unavailable" >&2; exit 2; }

i=0
while IFS= read -r line || [[ -n "$line" ]]; do
  [[ -z "${line// /}" ]] && continue
  i=$((i + 1))
  n="$(printf '%02d' "$i")"
  # A pause after each sentence end (. ? !) followed by a space, and (M5 WP1) after a full-width
  # Chinese one (。？！), which no space follows. Alternation, not a bracket: these are multibyte.
  text="$(sed -E 's/([.?!]) +/\1 [[slnc 1200]] /g; s/(。|？|！)/\1 [[slnc 1200]] /g' <<<"$line")"
  say -v "$voice" -o "$tmp/$n.aiff" -- "$text"
  afconvert -f WAVE -d LEI16@16000 -c 1 "$tmp/$n.aiff" "$tmp/$n.wav"
  python3 -I - "$tmp/$n.wav" "$out/$prefix$n.pcm" <<'PY'
import sys, wave
with wave.open(sys.argv[1], "rb") as w:
    assert w.getnchannels() == 1 and w.getsampwidth() == 2 and w.getframerate() == 16000, w.getparams()
    frames = w.readframes(w.getnframes())
open(sys.argv[2], "wb").write(frames)
print(f"{sys.argv[2].rsplit('/', 1)[-1]} {len(frames) / 32000:.1f}s")
PY
done <"$prompts"

echo "voice=$voice files=$i dir=$out"
