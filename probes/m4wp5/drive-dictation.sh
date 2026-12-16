#!/usr/bin/env bash
# M4 WP5 device driver: near-streaming dictation checked on the Pixel in the debug dry run, without speaking.
# PHONE ONLY: nothing reaches the Mac (the dry run sends nothing), and nothing is played aloud: the debug extra
# `--es dictationAudio` feeds a WP2 `say -o` file to the recognizer in real time in place of the microphone.
#
#   probes/m4wp5/drive-dictation.sh dry <package> <out-dir>
#       Pushes probes/m4wp2/audio/p07.pcm (a prompt with "FileVault", which the on-device recognizer hears as
#       "file vault") into the debug app's files/speech/, relaunches it in the dry run with its HID service
#       stopped, selects Companion mode, sets the file as the audio, then:
#         - taps Dictate (dry_tap), waits until ~70 % of the audio has played, taps Dictate again;
#         - from `adb logcat -d` (marked by the phone's clock), via logcheck.py: the tap, exactly one ⌘⇧O dry-run
#           chord, then `dictation: start recognizer=ondevice`; one `HID dry-run: text: N keys` per
#           `dictation: segment k keys=N`, in order, each typed N/N; `dictation: stop`, at least one segment
#           after it (the final words), then `dictation: idle` and no text run for 10 s after it;
#         - fixups: at least one segment counted `fixups>=1` ("file vault" → FileVault);
#         - hygiene: no log line holds a word of the prompt.
# Every run ends by relaunching the app with the dry run off and the microphone back (its HID service stays
# stopped until Connect). The audio file stays in the app's files/speech/ (as WP2's do).
#
# Needs one adb device (ANDROID_SERIAL honoured), unlocked, the debug build installed, and the WP2 audio
# (`bash probes/m4wp2/make-audio.sh`; generated, gitignored). bash 3.2 compatible.
# The release app is refused before any adb call: it has no file-audio path, and it must never be driven.
# Exit codes: 0 all checks passed, 1 a check failed, 2 usage / environment, 3 aborted by a guard (nothing sent).
set -uo pipefail

[[ $# -eq 3 ]] || { sed -n '2,24p' "$0" >&2; exit 2; }
mode="$1" pkg="$2" out="$3"
[[ "$pkg" == *.debug ]] || { echo "drive-dictation: debug app only (got '$pkg'); nothing run" >&2; exit 2; }
here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../.." && pwd)"
audio="$root/probes/m4wp2/audio/p07.pcm"
prompt_words="automatic sensitive biometric FileVault"  # words of prompt 7 (probes/wp4/assets/dictation-prompts.txt)
[[ -s "$audio" ]] || { echo "drive-dictation: no $audio; run: bash probes/m4wp2/make-audio.sh" >&2; exit 2; }
# shellcheck source=../../scripts/lib-adb-guard.sh
. "$root/scripts/lib-adb-guard.sh"  # guard, relaunch, dry_tap
mkdir -p "$out" || exit 2
fails=0
ok() { echo "ok   - $1"; }
no() { echo "FAIL - $1"; fails=$((fails + 1)); }
BANNER="Dry run — nothing reaches the Mac"

ui() { # fresh dump of every window → $out/ui.xml (a failed dump leaves the old file, so delete it first)
  local w
  w="$(adb shell dumpsys window </dev/null 2>/dev/null)"  # a variable, not a pipe into grep -q (pipefail + SIGPIPE)
  grep -q 'isKeyguardShowing=true' <<<"$w" && { echo "the phone is locked" >&2; exit 2; }
  rm -f "$out/ui.xml"
  adb shell rm -f /sdcard/drive-dictation.xml </dev/null >/dev/null 2>&1
  adb shell uiautomator dump --windows /sdcard/drive-dictation.xml </dev/null >/dev/null 2>&1
  adb pull /sdcard/drive-dictation.xml "$out/ui.xml" </dev/null >/dev/null 2>&1
  [[ -s "$out/ui.xml" ]] || : >"$out/ui.xml"
}
at() { python3 -I "$root/probes/m2wp4/ui_nodes.py" "$out/ui.xml" "$pkg" exact "$1" 2>/dev/null; }  # <label> → "x y"
has() { at "$1" >/dev/null; }
wait_label() { # <label> <tries of 0.5 s>
  local _
  for _ in $(seq 1 "$2"); do ui; has "$1" && return 0; sleep 0.5; done
  return 1
}

# Log marks by the phone's clock (CLAUDE.md): a line-count mark skips lines once the ring buffer wraps.
mark() { adb shell "date +'%m-%d %H:%M:%S.%N'" </dev/null | cut -c1-18; }
since() { adb logcat -d -s 'Companion:*' -T "$1" </dev/null 2>/dev/null; }  # <mark>
wait_log() { # <mark> <fixed text> <tries of 0.5 s> → the log since <mark> in $out/last.log; 0 when it holds the text
  local _
  for _ in $(seq 1 "$3"); do
    since "$1" >"$out/last.log"
    grep -F "$2" "$out/last.log" >/dev/null && return 0
    sleep 0.5
  done
  return 1
}

push_audio() { # the WP2 file into the debug app's own files/speech/ (run-as: the debug app only)
  adb shell mkdir -p /data/local/tmp/m4wp5 </dev/null >/dev/null 2>&1
  adb push "$audio" /data/local/tmp/m4wp5/p07.pcm </dev/null >/dev/null 2>&1 || { echo "push failed" >&2; exit 2; }
  adb shell "run-as $pkg sh -c 'mkdir -p files/speech && cp /data/local/tmp/m4wp5/p07.pcm files/speech/'" </dev/null >/dev/null 2>&1 \
    || { echo "run-as copy failed (is $pkg installed and debuggable?)" >&2; exit 2; }
}

start_dry() { # relaunch in the dry run, HID service stopped, file audio; wait for the banner
  local m
  m="$(mark)"
  relaunch "$pkg" --ez hidDryRun true --ez hidDisconnect true --es dictationAudio p07.pcm || { echo "cannot start $pkg" >&2; exit 2; }
  wait_label "$BANNER" 16 || { no "no dry-run banner within 8 s of the relaunch"; return 1; }
  if wait_log "$m" "dictation: audio=file" 10; then ok "the debug app reads p07.pcm in place of the microphone"; else no "no 'dictation: audio=file' line (see $out/last.log)"; return 1; fi
}

to_companion() { # select Companion mode (a mode tab sends nothing, but dry_tap is the only tap this driver uses)
  ui; has "Workspace 1" && return 0
  local xy
  xy="$(at "Companion")" || { no "no Companion tab in the mode switcher"; return 1; }
  dry_tap "$pkg" $xy
  wait_label "Workspace 1" 8 || { no "Companion mode didn't show its keys after tapping the tab"; return 1; }
}

tap_dictate() {
  local xy
  # A uiautomator dump now and then comes back with every text attribute empty (seen once mid-dictation), and
  # dry_tap would then abort the run for a missing banner: wait for a dump that shows it before tapping.
  wait_label "$BANNER" 10 || { no "no dry-run banner in 5 s of dumps before the Dictate tap"; return 1; }
  xy="$(at "Dictate")" || { no "no Dictate key on screen"; return 1; }
  dry_tap "$pkg" $xy
}

dry() {
  push_audio
  start_dry || return
  to_companion || return
  local first stop_after secs line
  secs=$(( $(wc -c <"$audio" | tr -d ' ') / 32000 ))
  stop_after=$(( secs * 7 / 10 ))
  first="$(mark)"
  tap_dictate || return
  if wait_log "$first" "dictation: start recognizer=" 20; then
    line="$(grep -F "dictation: start recognizer=" "$out/last.log" | head -1)"
    ok "listening: '${line##*Companion: }'"
  else
    no "no 'dictation: start recognizer=' within 10 s of the tap (see $out/last.log)"; return
  fi
  grep -F "dictation: start recognizer=ondevice" "$out/last.log" >/dev/null && ok "the on-device recognizer runs" || no "not the on-device recognizer"
  # Wall-clock pacing here is fine: it only decides *when* to stop (mid-speech), and the app logs what happened.
  sleep "$stop_after"
  tap_dictate || return
  if wait_log "$first" "dictation: idle" 40; then ok "stop tap → the last segments type, then idle"; else no "no 'dictation: idle' within 20 s of the stop tap (see $out/last.log)"; fi
  sleep 10
  since "$first" >"$out/all.log"
  local summary rc
  summary="$(python3 -I "$here/logcheck.py" "$out/all.log")"; rc=$?
  echo "     $(head -1 <<<"$summary")"
  if [[ $rc -eq 0 ]]; then ok "logcheck: one cmd-shift-O, then one text run per segment in order, each typed in full, nothing after idle"; else
    while IFS= read -r line; do [[ "$line" == FAIL:* ]] && no "logcheck: ${line#FAIL: }"; done <<<"$summary"
  fi
  local after fix
  after="$(sed -n 's/.* after_stop=\([0-9]*\).*/\1/p' <<<"$summary" | head -1)"
  fix="$(sed -n 's/.* fixups=\([0-9]*\).*/\1/p' <<<"$summary" | head -1)"
  [[ "${after:-0}" -ge 1 ]] && ok "the final words typed after the stop tap ($after segment(s))" || no "no segment typed after the stop tap (stopped at ${stop_after}s of ${secs}s)"
  [[ "${fix:-0}" -ge 1 ]] && ok "fixups applied ($fix): 'file vault' → FileVault" || no "no fixup counted (want 'file vault' → FileVault)"
  local w leaked=""
  for w in $prompt_words; do grep -iwF "$w" "$out/all.log" >/dev/null && leaked="$leaked $w"; done
  [[ -z "$leaked" ]] && ok "hygiene: no prompt word in the log ($(wc -l <"$out/all.log" | tr -d ' ') lines read)" || no "hygiene: prompt word(s) in the log:$leaked"
}

trap 'relaunch "$pkg" --ez hidDryRun false --es dictationAudio "'"''"'" >/dev/null 2>&1' EXIT
case "$mode" in
  dry) dry ;;
  *) sed -n '2,24p' "$0" >&2; exit 2 ;;
esac
echo "drive-dictation $mode: $fails failure(s)"
[[ $fails -eq 0 ]]
