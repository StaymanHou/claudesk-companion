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
#         - punctuation (M4 WP9): the segments' `marks=` counts sum to >= 2 (the recognizer's formatting is on);
#         - hygiene: no log line holds a word of the prompt.
#       And while it listens (Phase 2): the Dictate key's face reads "Listening · on-device" over a non-empty
#       partial and "tap: stop · swipe up: stop + send"; Workspace 1, Workspace new and Shortcut ⌘Tab are disabled
#       (focus-moving keys), and enabled again once idle; a swipe up (dry_drag, 150 dp) once idle sends;
#       `scripts/check-ui-safe-area.sh` passes. Phase 2 of M4 WP9: the key's tone tag (its resource-id, tone.py)
#       reads dictate:idle before the tap, dictate:listening while listening and dictate:idle again after; a
#       screenshot per state samples the key's fill (`<out>/tone-*.png`, `.rgb`), and the samples differ pairwise.
#   probes/m4wp5/drive-dictation.sh stopsend <package> <out-dir>
#       M4 WP9: a swipe up halfway through the audio stops and sends once the last words have typed. The key reads
#       "Sending after the last words…" while they type; logcheck.py --send: `companion key=dictateSend`,
#       `dictation: send armed`, `dictation: stop reason=send`, the final segments typed in full, then
#       `dictation: idle`, `dictation: send` and exactly two chords (⌘↵, ⌘⇧K), and no text run after them.
#   probes/m4wp5/drive-dictation.sh dropsend <package> <out-dir>
#       M4 WP9: with `--ez dictationDropNext true`, a swipe right after listening starts arms the send, and the
#       first segment's run drops: `dictation: send cancelled reason=drop`, no chord after the ⌘⇧O within 10 s
#       of idle (logcheck.py --cancelled drop), and the key reads "Not typed — say it again:".
#   probes/m4wp5/drive-dictation.sh tapcancel <package> <out-dir>
#       M4 WP9: a swipe halfway, then a tap while "Sending after the last words…" shows: `dictation: send
#       cancelled reason=tap`, the last words still type, no chord after the ⌘⇧O (logcheck.py --cancelled tap),
#       and the idle key reads "Not sent · tap: dictate". The tone reads dictate:sendarmed before the tap and
#       dictate:typing after it, each with a screenshot sample, compared with the dry run's when `all` runs both.
#   probes/m4wp5/drive-dictation.sh drop <package> <out-dir>
#       With `--ez dictationDropNext true` the first segment's dry-run run ends Dropped after half its keys: the
#       log shows `dictation: dropped unsent=K keys` (K > 0) and idle with no later text run; the key reads
#       "Not typed — say it again:" over the words, still there 3 s later; the next tap starts a new dictation
#       and clears them (then a tap stops it).
#   probes/m4wp5/drive-dictation.sh left <package> <out-dir>
#       While listening, the "Keyboard & mouse" mode tab (dry_tap) stops dictation: `dictation: stop reason=left`,
#       then `dictation: recognizer destroyed` and idle. Ends back in Companion mode.
#   probes/m4wp5/drive-dictation.sh all <package> <out-dir>      dry, stopsend, dropsend, tapcancel, drop, left.
# Every run ends by relaunching the app with the dry run off and the microphone back (its HID service stays
# stopped until Connect). The audio file stays in the app's files/speech/ (as WP2's do).
#
# Needs one adb device (ANDROID_SERIAL honoured), unlocked, the debug build installed, and the WP2 audio
# (`bash probes/m4wp2/make-audio.sh`; generated, gitignored). bash 3.2 compatible.
# The release app is refused before any adb call: it has no file-audio path, and it must never be driven.
# Exit codes: 0 all checks passed, 1 a check failed, 2 usage / environment, 3 aborted by a guard (nothing sent).
set -uo pipefail

[[ $# -eq 3 ]] || { sed -n '2,53p' "$0" >&2; exit 2; }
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
LISTEN_HINT="tap: stop · swipe up: stop + send"
SENDING="Sending after the last words…"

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

start_dry() { # [extra am args…]: relaunch in the dry run, HID service stopped, file audio; wait for the banner
  local m
  m="$(mark)"
  # dryRunTextScale is in memory only: every start sets it (1 = real timing unless the caller passes another).
  relaunch "$pkg" --ez hidDryRun true --ez hidDisconnect true --es dictationAudio p07.pcm --ei dryRunTextScale 1 "$@" || { echo "cannot start $pkg" >&2; exit 2; }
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

face() { ui; python3 -I "$here/face.py" "$out/ui.xml" "$pkg" 2>/dev/null; }  # the Dictate key's lines (never saved)
px() { echo $(( $1 * $(adb shell wm density </dev/null | awk -F': ' '/density/ { d = $2 } END { print d + 0 }') / 160 )); }
gate_tsv() { printf 'agent1\tWorkspace 1\tchord\nnewWorkspace\tWorkspace new\tchord\ncmdTab\tShortcut ⌘Tab\tchord\n' >"$out/gate.tsv"; }
keys_state() { python3 -I "$root/probes/m4wp3/companion_nodes.py" "$out/ui.xml" "$pkg" "$out/gate.tsv" "$1" 1 >/dev/null 2>&1; }  # enabled|disabled

# ---------- M4 WP9 Phase 2: the key's colour by state ----------
tone_tag() { ui; python3 -I "$here/tone.py" tag "$out/ui.xml" "$pkg" 2>/dev/null; }  # the key's tag (resource-id)
tone_shot() { # <name>: a screenshot and the key's fill sample → $out/tone-<name>.png / .rgb (uses $out/ui.xml)
  adb exec-out screencap -p </dev/null >"$out/tone-$1.png" 2>/dev/null
  sips -s format bmp "$out/tone-$1.png" --out "$out/tone-$1.bmp" >/dev/null 2>&1
  python3 -I "$here/tone.py" px "$out/ui.xml" "$pkg" "$out/tone-$1.bmp" >"$out/tone-$1.rgb" 2>/dev/null
  rm -f "$out/tone-$1.bmp"
}
tone_check() { # <name> <want tag> [dumps]: the tag reads <want> (dumping until it does), then the screenshot
  local _ t=""
  for _ in $(seq 1 "${3:-6}"); do t="$(tone_tag)"; [[ "$t" == "$2" ]] && break; done
  if [[ "$t" == "$2" ]]; then ok "tone $1: the key's tag reads '$2'"; tone_shot "$1"; else no "tone $1: the key's tag reads '$t', want '$2'"; fi
}
tone_compare() { # every pair of samples taken so far differs by >= 60 (summed RGB)
  local a b d n=0
  for a in idle listening typing sendarmed; do
    for b in idle listening typing sendarmed; do
      [[ "$a" < "$b" && -s "$out/tone-$a.rgb" && -s "$out/tone-$b.rgb" ]] || continue
      d="$(python3 -I "$here/tone.py" dist "$(cat "$out/tone-$a.rgb")" "$(cat "$out/tone-$b.rgb")")"
      n=$((n + 1))
      if [[ "${d:-0}" -ge 60 ]]; then ok "tone: $a vs $b fills differ by $d"; else no "tone: $a vs $b fills too close (${d:-?} < 60)"; fi
    done
  done
  [[ $n -gt 0 ]] || no "tone: no two fill samples to compare"
}

swipe_up() { # 150 dp drag up from the Dictate key's centre (dry_drag: banner-gated)
  local b x1 y1 x2 y2 cx cy
  ui
  b="$(python3 -I "$root/probes/m4wp3/node_box.py" "$out/ui.xml" "$pkg" Dictate)" || { no "no Dictate/Send key box"; return 1; }
  read -r x1 y1 x2 y2 <<<"$b"
  cx=$(( (x1 + x2) / 2 )) cy=$(( (y1 + y2) / 2 ))
  wait_label "$BANNER" 10 || { no "no dry-run banner before the swipe"; return 1; }
  dry_drag "$pkg" "$cx" "$cy" "$cx" $(( cy - $(px 150) )) 400 10
}

listening_checks() { # while listening: the face, the disabled keys, the safe area
  local lines _
  # The partial is empty for a moment each time a segment commits, so a single dump can catch the face with no
  # partial line (once in a refactor run): take up to 5 dumps until it shows one.
  for _ in 1 2 3 4 5; do
    lines="$(face)"
    [[ "$(wc -l <<<"$lines" | tr -d ' ')" -ge 3 ]] && break
    sleep 0.5
  done
  if [[ "$(head -1 <<<"$lines")" == "Listening · on-device" ]] && [[ "$(wc -l <<<"$lines" | tr -d ' ')" -ge 3 ]] && grep -qx "$LISTEN_HINT" <<<"$lines"; then
    ok "face while listening: 'Listening · on-device', a partial line, '$LISTEN_HINT'"
  else
    no "face while listening: want 'Listening · on-device' / partial / '$LISTEN_HINT', got $(wc -l <<<"$lines" | tr -d ' ') line(s) titled '$(head -1 <<<"$lines")'"
  fi
  tone_check listening dictate:listening
  gate_tsv
  if keys_state disabled; then ok "focus-moving keys disabled while listening (Workspace 1, Workspace new, Shortcut ⌘Tab)"; else no "Workspace 1 / Workspace new / Shortcut ⌘Tab not disabled while listening"; fi
  if bash "$root/scripts/check-ui-safe-area.sh" "$pkg" "$LISTEN_HINT" >"$out/safe-area.txt" 2>&1; then ok "safe area while dictating (check-ui-safe-area.sh)"; else no "safe area while dictating: $(tail -1 "$out/safe-area.txt")"; fi
}

idle_checks() { # once idle: the keys come back, and Send works
  local m
  ui
  if keys_state enabled; then ok "focus-moving keys enabled again once idle"; else no "Workspace 1 / Workspace new / Shortcut ⌘Tab still disabled after idle"; fi
  m="$(mark)"
  swipe_up || return
  if wait_log "$m" "companion key=send" 8 && grep -E 'HID dry-run: 1 items \(keys=0 chords=1' "$out/last.log" >/dev/null && ! grep -F "companion key=send refused" "$out/last.log" >/dev/null; then
    ok "swipe up once idle → Send goes out (dry-run chords)"
  else
    no "swipe once idle: no clean send (see $out/last.log)"
  fi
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
  tone_check idle dictate:idle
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
  local t0
  t0=$(date +%s)
  sleep 6  # a partial on the face
  listening_checks
  local left=$(( stop_after - ($(date +%s) - t0) ))
  [[ $left -gt 0 ]] && sleep "$left"
  tap_dictate || return
  if wait_log "$first" "dictation: idle" 40; then ok "stop tap → the last segments type, then idle"; else no "no 'dictation: idle' within 20 s of the stop tap (see $out/last.log)"; fi
  sleep 10
  since "$first" >"$out/all.log"
  tone_check idle-again dictate:idle
  tone_compare
  idle_checks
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
  local marks
  marks="$(sed -n 's/.* marks=\([0-9]*\).*/\1/p' <<<"$summary" | head -1)"
  [[ "${marks:-0}" -ge 2 ]] && ok "punctuation from the recognizer's formatting: $marks mark(s) across the segments (M4 WP9)" || no "punctuation: ${marks:-0} mark(s), want >= 2 (formatting off?)"
  local w leaked=""
  for w in $prompt_words; do grep -iwF "$w" "$out/all.log" >/dev/null && leaked="$leaked $w"; done
  [[ -z "$leaked" ]] && ok "hygiene: no prompt word in the log ($(wc -l <"$out/all.log" | tr -d ' ') lines read)" || no "hygiene: prompt word(s) in the log:$leaked"
}

drop() {
  push_audio
  local m first lines
  m="$(mark)"
  relaunch "$pkg" --ez hidDryRun true --ez hidDisconnect true --es dictationAudio p07.pcm --ei dryRunTextScale 1 --ez dictationDropNext true || { echo "cannot start $pkg" >&2; exit 2; }
  wait_label "$BANNER" 16 || { no "drop: no dry-run banner"; return; }
  if wait_log "$m" "dictation: dropNext=true" 10; then ok "drop: the next dry-run text run will drop (debug hook on)"; else no "drop: no 'dictation: dropNext=true' (see $out/last.log)"; return; fi
  to_companion || return
  first="$(mark)"
  tap_dictate || return
  if wait_log "$first" "dictation: dropped unsent=" 60; then
    line="$(grep -F "dictation: dropped unsent=" "$out/last.log" | head -1)"
    ok "drop: '${line##*Companion: }'"
  else
    no "drop: no 'dictation: dropped unsent=' within 30 s (see $out/last.log)"; return
  fi
  grep -E 'dictation: dropped unsent=[1-9]' "$out/last.log" >/dev/null && ok "drop: untyped keys counted (> 0)" || no "drop: unsent count is 0"
  grep -F "HID dry-run: text: dropped" "$out/last.log" >/dev/null && ok "drop: the run ended Dropped (the strip's 'Link dropped after …' notice)" || no "drop: no 'HID dry-run: text: dropped' line"
  wait_log "$first" "dictation: idle" 10 && ok "drop: listening ended at once (idle)" || no "drop: no idle after the drop"
  lines="$(face)"
  if [[ "$(head -1 <<<"$lines")" == "Not typed — say it again:" && "$(wc -l <<<"$lines" | tr -d ' ')" -ge 3 ]]; then ok "drop: the key reads 'Not typed — say it again:' over the words"; else no "drop: face titled '$(head -1 <<<"$lines")', want 'Not typed — say it again:'"; fi
  sleep 3
  [[ "$(face | head -1)" == "Not typed — say it again:" ]] && ok "drop: still shown 3 s later" || no "drop: the untyped words went away by themselves"
  local runs
  since "$first" >"$out/drop.log"
  runs="$(grep -c 'HID dry-run: text: [0-9]* keys' "$out/drop.log")"
  [[ "$runs" == 1 ]] && ok "drop: nothing typed or retried after the drop (1 run)" || no "drop: $runs text runs (want 1: nothing after the drop)"
  m="$(mark)"
  tap_dictate || return
  if wait_log "$m" "dictation: start recognizer=" 20 && [[ "$(face | head -1)" == Listening* ]]; then ok "drop: the next tap starts a new dictation and clears the words"; else no "drop: the next tap didn't start listening (see $out/last.log)"; fi
  tap_dictate || return
  wait_log "$m" "dictation: idle" 40 || no "drop: the cleanup dictation didn't end"
  local w leaked=""
  since "$first" >"$out/drop.log"
  for w in $prompt_words; do grep -iwF "$w" "$out/drop.log" >/dev/null && leaked="$leaked $w"; done
  [[ -z "$leaked" ]] && ok "drop: hygiene, no prompt word in the log" || no "drop: prompt word(s) in the log:$leaked"
}

# ---------- M4 WP9: a swipe while dictating stops, then sends ----------

listen_from() { # tap Dictate, wait for listening; sets $first (the log mark) and $t0 (when listening began)
  first="$(mark)"
  tap_dictate || return 1
  wait_log "$first" "dictation: start recognizer=" 20 || { no "$1: dictation didn't start (see $out/last.log)"; return 1; }
  t0=$(date +%s)
}

sleep_to() { # <seconds of audio since $t0>
  local left=$(( $1 - ($(date +%s) - t0) ))
  [[ $left -gt 0 ]] && sleep "$left"
  return 0
}

wait_face() { # <title> <tries of ~0.5 s>: 0 once the Dictate key's title reads <title>
  local _
  for _ in $(seq 1 "$2"); do [[ "$(face | head -1)" == "$1" ]] && return 0; done
  return 1
}

leg_check() { # <name> <log> <logcheck option…>
  local name="$1" log="$2" summary rc line
  shift 2
  summary="$(python3 -I "$here/logcheck.py" "$log" "$@")"; rc=$?
  if [[ $rc -eq 0 ]]; then ok "$name: logcheck $* holds"; else
    while IFS= read -r line; do [[ "$line" == FAIL:* ]] && no "$name: logcheck: ${line#FAIL: }"; done <<<"$summary"
  fi
}

stopsend() {
  push_audio
  start_dry || return
  to_companion || return
  local first t0 secs
  secs=$(( $(wc -c <"$audio" | tr -d ' ') / 32000 ))
  listen_from stopsend || return
  sleep_to $(( secs / 2 ))
  swipe_up || return
  if wait_face "$SENDING" 8; then ok "stopsend: the key reads '$SENDING' while the last words type"; else no "stopsend: never saw '$SENDING' after the swipe"; fi
  if wait_log "$first" "companion key=send" 60; then ok "stopsend: the send went out after the last words"; else no "stopsend: no 'companion key=send' within 30 s of the swipe (see $out/last.log)"; fi
  sleep 3
  since "$first" >"$out/stopsend.log"
  leg_check stopsend "$out/stopsend.log" --send
  local w leaked=""
  for w in $prompt_words; do grep -iwF "$w" "$out/stopsend.log" >/dev/null && leaked="$leaked $w"; done
  [[ -z "$leaked" ]] && ok "stopsend: hygiene, no prompt word in the log" || no "stopsend: prompt word(s) in the log:$leaked"
}

dropsend() {
  push_audio
  local m first t0 spid
  m="$(mark)"
  relaunch "$pkg" --ez hidDryRun true --ez hidDisconnect true --es dictationAudio p07.pcm --ei dryRunTextScale 20 --ez dictationDropNext true || { echo "cannot start $pkg" >&2; exit 2; }
  wait_label "$BANNER" 16 || { no "dropsend: no dry-run banner"; return; }
  wait_log "$m" "dictation: dropNext=true" 10 || { no "dropsend: no 'dictation: dropNext=true' (see $out/last.log)"; return; }
  to_companion || return
  # At 20x the leg can outlast the phone's log ring buffer (verify-self 2026-12-18: `logcat -d -T <mark>` then began
  # at the drop), so the whole leg is also streamed to a file; the final logcheck reads that file once the stream
  # has stopped (stopped, so nothing is left unflushed). Mid-run waits still read `logcat -d`.
  adb logcat -s 'Companion:*' -T "$(mark)" </dev/null >"$out/dropsend.stream" 2>/dev/null &
  spid=$!
  listen_from dropsend || { kill "$spid" 2>/dev/null; return; }
  # The first segment arrives ~8 s in, and its run (at 20x, ~30 s) drops halfway: swipe at once, so the swipe
  # (~3–5 s of dumps first) lands while that run types, never after the drop (an idle swipe sends at once).
  swipe_up || { kill "$spid" 2>/dev/null; return; }
  if wait_log "$first" "dictation: send cancelled reason=" 120; then ok "dropsend: the drop cancelled the armed send"; else no "dropsend: no 'dictation: send cancelled' within 60 s (see $out/last.log)"; kill "$spid" 2>/dev/null; return; fi
  wait_log "$first" "dictation: idle" 20 || no "dropsend: no idle after the drop"
  sleep 10
  since "$first" >"$out/dropsend.log"
  kill "$spid" 2>/dev/null; wait "$spid" 2>/dev/null
  leg_check dropsend "$out/dropsend.stream" --cancelled drop
  [[ "$(face | head -1)" == "Not typed — say it again:" ]] && ok "dropsend: the key reads 'Not typed — say it again:'" || no "dropsend: face titled '$(face | head -1)'"
}

tapcancel() {
  push_audio
  # Text runs at 6x their time: the armed window (the last segment typing, ~2.5 s at real timing) must outlast
  # tap_dictate's ~3 s of dumps before the touch.
  start_dry --ei dryRunTextScale 6 || return
  to_companion || return
  local first t0 secs lines
  secs=$(( $(wc -c <"$audio" | tr -d ' ') / 32000 ))
  listen_from tapcancel || return
  sleep_to $(( secs / 2 ))
  swipe_up || return
  wait_face "$SENDING" 8 || { no "tapcancel: never saw '$SENDING' after the swipe"; return; }
  tone_check sendarmed dictate:sendarmed 2
  tap_dictate || return
  if wait_log "$first" "dictation: send cancelled reason=" 20; then ok "tapcancel: the tap cancelled the armed send"; else no "tapcancel: no 'dictation: send cancelled' (see $out/last.log)"; fi
  tone_check typing dictate:typing
  tone_compare
  wait_log "$first" "dictation: idle" 160 || no "tapcancel: no idle within 80 s of the cancel (text runs at 6x)"
  sleep 5
  since "$first" >"$out/tapcancel.log"
  leg_check tapcancel "$out/tapcancel.log" --cancelled tap
  lines="$(face)"
  if [[ "$(head -1 <<<"$lines")" == "Dictate" ]] && grep -qx "Not sent · tap: dictate" <<<"$lines"; then ok "tapcancel: the idle key reads 'Not sent · tap: dictate'"; else no "tapcancel: idle face '$(tr '\n' '/' <<<"$lines")'"; fi
}

left() {
  push_audio
  start_dry || return
  to_companion || return
  local m xy
  m="$(mark)"
  tap_dictate || return
  wait_log "$m" "dictation: start recognizer=" 20 || { no "left: dictation didn't start (see $out/last.log)"; return; }
  sleep 4
  ui
  xy="$(at "Keyboard & mouse")" || { no "left: no 'Keyboard & mouse' mode tab"; return; }
  dry_tap "$pkg" $xy
  if wait_log "$m" "dictation: stop reason=left" 10; then ok "left: leaving Companion mode stops listening ('dictation: stop reason=left')"; else no "left: no 'dictation: stop reason=left' (see $out/last.log)"; fi
  if wait_log "$m" "dictation: idle" 40 && grep -F "dictation: recognizer destroyed" "$out/last.log" >/dev/null; then ok "left: the recognizer is destroyed and dictation is idle"; else no "left: no 'recognizer destroyed' + idle (see $out/last.log)"; fi
  to_companion || return
}

trap 'relaunch "$pkg" --ez hidDryRun false --es dictationAudio "'"''"'" --ei dryRunTextScale 1 >/dev/null 2>&1' EXIT
case "$mode" in
  dry) dry ;;
  drop) drop ;;
  left) left ;;
  stopsend) stopsend ;;
  dropsend) dropsend ;;
  tapcancel) tapcancel ;;
  all) dry; stopsend; dropsend; tapcancel; drop; left ;;
  *) sed -n '2,53p' "$0" >&2; exit 2 ;;
esac
echo "drive-dictation $mode: $fails failure(s)"
[[ $fails -eq 0 ]]
