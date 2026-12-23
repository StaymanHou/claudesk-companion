#!/usr/bin/env bash
# M5 WP8: dictation and Send over the Claudesk link, on the phone, against the WP3 stand-in (never the real Claudesk).
# Nothing is spoken or played aloud: `--es dictationAudio` feeds a WP2 `say -o` file to the recognizer in real time.
#
#   bash probes/m5wp8/drive-dictation-link.sh <mode> <out>
#     gates      with the HID link and the dry run off, Dictate is enabled (the link carries it) while ⌘Tab is disabled;
#                the stand-in stopped → Dictate disabled. Taps nothing
#     english    tap Dictate: before any words land `Type 1` is disabled (the target is the terminal); the face reads
#                "Listening · English · on-device" over a partial; the tiles, New and Clear are off, ⌘Tab isn't; the safe-area guard passes; once a
#                segment has landed `Type 1` is on (target-prompt). A second tap stops. Every segment arrived once, in
#                order, for ws-1, the same size at both ends; no send_prompt; nothing over HID; "file vault" → FileVault
#                and the recognizer's punctuation counted; idle again, with the keys back
#     chinese    holding Dictate switches to 中文 and starts nothing; the app started again still shows it; three zh TTS
#                prompts with pauses are heard as cmn-Hans-CN, arrive like the English ones, and score a character error
#                rate <= 10 % (the text is kept only in the gitignored <out>); holding again goes back to English. The
#                operator's own language is read before the run and put back at exit
#     stopsend   (answers 7 s late) a swipe up mid-speech: "Sending after the last words…", then exactly one
#                send_prompt after the last text
#     pinned     fixture companion-dictation: center stage moves to beta while alpha is dictated to → the words and the
#                Send still go to alpha (ws-1), and so does the Docs tab after it
#     tapcancel  (answers 8 s late: a guarded tap takes ~4 s to land) a swipe, then a tap: the words land, nothing is sent, "Not sent · tap: dictate"
#     left       the Keyboard & mouse tab while listening stops the dictation; nothing is sent
#     drop       (answers 6 s late) the stand-in dies with a segment on its way → the red key says the words may have
#                arrived; the stand-in back, nothing is delivered until the next tap, which starts a new dictation
#     refused    the stand-in refuses deliver_text → "Not typed — say it again:" with Claudesk's words above, one request
#     swipe      idle: 150 dp up → one send_prompt for center stage; 75 dp → sendShort, nothing sent; with
#                `--ei sendSwipeDp 60`, 75 dp sends
#     all        every mode above in order
#   env: PORT, UP_WAIT, APK, STAMP as in probes/lib-companion-link.sh
#   Self-test (no phone): probes/m5wp8/test-drive-dictation-link.sh
#
# Setup, safety and exit codes: probes/lib-companion-link.sh and probes/m5wp6/drive-companion-link.sh. In short: the debug
# app only, in the HID dry run with the HID link off; touches only through dry_tap / dry_drag; the operator's real pairing
# is set aside and put back at exit, and so is the microphone. Needs the WP2 audio (`bash probes/m4wp2/make-audio.sh`).
# SC2319: `[[ … ]]; check "…" $?` passes the test's own result on purpose. SC2154: the lib sets pkg, up_mark, spid, …
# SC2034: the lib reads CL_UP_ARGS and CL_EXIT_ARGS.
# shellcheck disable=SC2319,SC2154,SC2034
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../.." && pwd)"
# shellcheck source=../../scripts/lib-adb-guard.sh
. "$root/scripts/lib-adb-guard.sh"
# shellcheck source=../lib-link-hygiene.sh
. "$here/../lib-link-hygiene.sh"
# shellcheck source=../lib-link-pins.sh
. "$here/../lib-link-pins.sh"
# shellcheck source=../lib-companion-link.sh
. "$here/../lib-companion-link.sh"
MODES="gates english chinese stopsend pinned tapcancel left drop refused swipe"

mode="${1:-}"; out="${2:-}"
case " $MODES all " in *" $mode "*) ;; *) mode="" ;; esac
[[ -n "$mode" && -n "$out" ]] || { echo "usage: $0 ${MODES// /|}|all <out>" >&2; exit 2; }
PORT="${PORT:-$((20000 + RANDOM % 20000))}"
case "$PORT" in 47823 | 47824) echo "refusing Claudesk's own port $PORT" >&2; exit 2 ;; esac
audio="$root/probes/m4wp2/audio/p07.pcm" # 36 s; says "file vault"
prompt_words="automatic sensitive biometric FileVault" # words of that prompt, which must reach no log
[[ -s "$audio" ]] || { echo "no $audio; run: bash probes/m4wp2/make-audio.sh" >&2; exit 2; }
mkdir -p "$out"
out="$(cd "$out" && pwd)"
for f in "$out"/*.log "$out"/*.logcat "$out"/*/requests.jsonl; do [[ -f "$f" ]] && rm -f "$f"; done

UNCONFIRMED="May have arrived — check the Mac:"
NOT_TYPED="Not typed — say it again:"
SENDING="Sending after the last words…"
LISTEN_HINT="tap: stop · swipe up: stop + send"
CL_UP_ARGS=(--es dictationAudio p07.pcm --ei sendSwipeDp 0 --es dictationLang en-US)
CL_EXIT_ARGS=(--es dictationAudio "''" --ei sendSwipeDp 0)

cl_preflight
dump || { echo "ABORT: the Companion screen never showed" >&2; exit 4; }
lang0=en-US
[[ "$(python3 -I "$here/face.py" "$out/ui.xml" "$pkg" 2>/dev/null | sed -n 1p)" == *中文* ]] && lang0=cmn-Hans-CN
CL_EXIT_ARGS+=(--es dictationLang "$lang0") # the operator's own language, put back at exit
# The zh audio: prompts 1, 3 and 5 (M5 WP1's TTS), 1.2 s of silence between them (16 kHz mono s16le).
zh="$root/probes/m4wp2/audio"
if [[ "$mode" == chinese || "$mode" == all ]]; then
  [[ -s "$zh/z01.pcm" && -s "$zh/z03.pcm" && -s "$zh/z05.pcm" ]] || { echo "no zh audio; run: bash probes/m4wp2/make-audio.sh" >&2; exit 2; }
  { cat "$zh/z01.pcm"; head -c 38400 /dev/zero; cat "$zh/z03.pcm"; head -c 38400 /dev/zero; cat "$zh/z05.pcm"; } >"$out/zh.pcm"
  adb push "$out/zh.pcm" /data/local/tmp/wp8-zh.pcm </dev/null >/dev/null 2>&1 &&
    ash "run-as $pkg sh -c 'mkdir -p files/speech && cp /data/local/tmp/wp8-zh.pcm files/speech/zh.pcm'" >/dev/null 2>&1 ||
    { echo "ABORT: the zh audio didn't reach the debug app" >&2; exit 2; }
  ash rm -f /data/local/tmp/wp8-zh.pcm >/dev/null 2>&1
fi
adb push "$audio" /data/local/tmp/wp8-p07.pcm </dev/null >/dev/null 2>&1 &&
  ash "run-as $pkg sh -c 'mkdir -p files/speech && cp /data/local/tmp/wp8-p07.pcm files/speech/p07.pcm'" >/dev/null 2>&1 ||
  { echo "ABORT: the audio file didn't reach the debug app" >&2; exit 2; }
ash rm -f /data/local/tmp/wp8-p07.pcm >/dev/null 2>&1

face() { python3 -I "$here/face.py" "$out/ui.xml" "$pkg" 2>/dev/null; } # the Dictate key's lines in the last dump
tone() { python3 -I "$here/tone.py" tag "$out/ui.xml" "$pkg" 2>/dev/null; }
wait_tone() { # <tag> <dumps>
  local _
  for _ in $(seq 1 "$2"); do dump && [[ "$(tone)" == "$1" ]] && return 0; done
  return 1
}
px() { echo $(($1 * $(ash wm density | awk -F': ' '/density/ { d = $2 } END { print d + 0 }') / 160)); }
swipe_up() { # <dp>
  local xy x y
  dump; xy="$(centre Dictate)"
  [[ -n "$xy" ]] || return 1
  read -r x y <<<"$xy"
  dry_drag "$pkg" "$x" "$y" "$x" $((y - $(px "$1"))) 400 10
}
# begin <mode>: tap Dictate and wait until the recognizer listens; $dm marks the tap, $t0 the start of the audio
dm="" t0=0
begin() {
  dump && [[ "$(state Dictate)" == enabled ]]; check "$1: Dictate is enabled" $?
  dm="$(mark)"
  tap Dictate || { check "$1: the Dictate key was on screen" 1; return 1; }
  wait_line "$dm" 'dictation: start recognizer=ondevice' 10 >/dev/null; local st=$?
  t0=$(date +%s)
  check "$1: the on-device recognizer listens" $st
  return $st
}
at_second() { local left=$(($1 - ($(date +%s) - t0))); ((left > 0)) && sleep "$left"; return 0; } # of the audio
no_leak() { # <mode>: neither end's log holds a word of the prompt
  local w leaked=""
  for w in $prompt_words; do
    grep -iF "$w" "$out/$1.logcat" "$out/$1.log" "$out/$1/requests.jsonl" >/dev/null 2>&1 && leaked="$leaked $w"
  done
  grep -E "检查|测试|文档" "$out/$1.logcat" "$out/$1.log" "$out/$1/requests.jsonl" >/dev/null 2>&1 && leaked="$leaked zh"
  [[ -s "$out/$1.logcat" && -z "$leaked" ]]; check "$1: no word of the prompt in either log (leaked:${leaked:- none})" $?
}
finish() { # <mode> <check-delivery args…>: wait for idle, then compare both ends
  local name="$1" sum st; shift
  wait_line "$dm" 'dictation: idle' 40 >/dev/null; check "$name: the dictation ends (idle)" $?
  sleep 2
  since "$dm" >"$out/$name.logcat"
  sum="$(python3 -I "$here/check-delivery.py" "$out/$name.logcat" "$out/$name/requests.jsonl" "$@")"; st=$?
  check "$name: both ends agree: $(tr '\n' ' ' <<<"$sum")" $st
  delivery="$sum"
  no_leak "$name"
}
delivery=""
count_of() { grep -oE "$1=[0-9]+" <<<"$delivery" | cut -d= -f2; }

mode_gates() {
  standin gates companion-commands.json
  link_up gates
  relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun false --es uiMode Companion >/dev/null 2>&1
  local _
  for _ in 1 2 3 4 5; do dump && [[ "$(state 'Type 1')" == enabled ]] && break; sleep 1; done
  [[ "$(state Dictate)" == enabled && "$(state 'Shortcut ⌘Tab')" == disabled ]]
  st=$?; check "gates: without Bluetooth, Dictate is $(state Dictate) and ⌘Tab $(state 'Shortcut ⌘Tab')" $st
  stop_standin
  for _ in 1 2 3 4 5 6 7 8; do dump && [[ "$(state Dictate)" == disabled ]] && break; sleep 2; done
  [[ "$(state Dictate)" == disabled ]]; check "gates: the link down → Dictate disabled" $?
  next_port
}

mode_english() {
  standin english companion-commands.json
  link_up english
  begin english || { stop_standin; next_port; return; }
  dump
  [[ "$(row 'target-terminal')" != "" && "$(state 'Type 1')" == disabled ]] && ! since "$dm" | grep -F 'dictation: segment' >/dev/null
  st=$?; check "english: before any words land the keys are off (Type 1 $(state 'Type 1'), target still the terminal)" $st
  local _ lines="" n=0
  for _ in 1 2 3 4 5; do # the partial is empty for a moment each time a segment commits
    lines="$(face)"; n="$(grep -c . <<<"$lines")"
    [[ "$n" -ge 3 ]] && break
    dump
  done
  [[ "$(sed -n 1p <<<"$lines")" == "Listening · English · on-device" && "$n" -ge 3 ]] && grep -Fx "$LISTEN_HINT" <<<"$lines" >/dev/null
  check "english: the face reads 'Listening · English · on-device', a partial, '$LISTEN_HINT'" $?
  [[ "$(tone)" == dictate:listening ]]; check "english: the key's tone is listening" $?
  [[ "$(state 'Workspace 1')$(state 'Workspace new')$(state 'Command Clear')$(state 'Shortcut ⌘Tab')" == disableddisableddisabledenabled ]]
  check "english: a tile, New and Clear are off while dictating, ⌘Tab stays on" $?
  "$root/scripts/check-ui-safe-area.sh" "$pkg" "$LISTEN_HINT" >"$out/safe-area.txt" 2>&1; check "english: the safe area while dictating" $?
  wait_line "$dm" 'dictation: segment 1 ' 20 >/dev/null; sleep 1; dump
  [[ -n "$(row 'target-prompt')" && "$(state 'Type 1')" == enabled && "$(state 'Esc key')" == disabled ]]
  st=$?; check "english: once words landed the keys go to the Prompt (Type 1 $(state 'Type 1'))" $st
  at_second 22
  tap Dictate || check "english: the Dictate key was on screen (stop)" 1
  finish english --min-segments 2
  [[ "$(count_of after_stop)" -ge 1 ]]; check "english: the words after the stop tap still landed" $?
  [[ "$(count_of fixups)" -ge 1 && "$(count_of marks)" -ge 2 ]]; check "english: fixups and the recognizer's punctuation counted" $?
  dump
  [[ "$(tone)" == dictate:idle && "$(state 'Workspace 1')" == enabled ]]; check "english: idle again, the keys are back" $?
  shot english-idle
  stop_standin; next_port
}

hold_dictate() { # a 1 s press on the Dictate key
  local xy x y
  dump; xy="$(centre Dictate)"
  [[ -n "$xy" ]] || return 1
  read -r x y <<<"$xy"
  dry_hold "$pkg" "$x" "$y" 1000
}

mode_chinese() {
  local m cer st ref
  CL_UP_ARGS=(--es dictationAudio zh.pcm --ei sendSwipeDp 0 --es dictationLang en-US)
  standin chinese companion-commands.json --text-out "$out/zh-heard.txt"
  link_up chinese
  m="$(mark)"
  hold_dictate || check "chinese: the Dictate key was on screen" 1
  wait_line "$m" 'companion key=dictateLang$' 5 >/dev/null; check "chinese: a hold switches the language" $?
  # The hint offers a tap only once the model is there (looked for once per process, so there may be no log line).
  local _
  for _ in 1 2 3 4; do dump && face | grep -F 'swipe up: send' >/dev/null && break; done
  [[ "$(face | sed -n 1p)" == "Dictate · 中文" ]] && face | grep -Fx "tap: dictate · hold: English · swipe up: send" >/dev/null
  st=$?; check "chinese: the key says '$(face | sed -n 1p)', its model on the phone" $st
  ! since "$m" | grep -E 'dictation: listening|companion key=(dictate|send|sendShort)$' >/dev/null; check "chinese: … and the hold starts and sends nothing" $?
  "$root/scripts/check-ui-safe-area.sh" "$pkg" "Dictate · 中文" >"$out/safe-area-zh.txt" 2>&1; check "chinese: the safe area with the 中文 face" $?
  shot chinese-idle
  # Started again (a new activity, no language extra): the choice was saved.
  relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun true --es uiMode Companion --es dictationAudio zh.pcm >/dev/null 2>&1
  dump; [[ "$(face | sed -n 1p)" == "Dictate · 中文" ]]; check "chinese: still 中文 after the app is started again" $?
  adb exec-out run-as "$pkg" cat files/datastore/settings.preferences_pb </dev/null 2>/dev/null | grep -a cmn-Hans-CN >/dev/null; check "chinese: … and on disk, for a restart of the process" $?
  wait_line "$m" 'link: state=up' 15 >/dev/null; sleep 1
  begin chinese || { stop_standin; next_port; return; }
  wait_line "$dm" 'dictation: lang=cmn-Hans-CN' 5 >/dev/null; check "chinese: the recognizer listens in cmn-Hans-CN" $?
  at_second 14; dump; [[ "$(face | sed -n 1p)" == "Listening · 中文 · on-device" ]]; check "chinese: the face while listening" $?
  shot chinese-listening
  at_second 31
  hold_dictate || check "chinese: the Dictate key was on screen (stop)" 1
  wait_line "$dm" 'dictation: stop$' 5 >/dev/null && ! since "$dm" | grep -F 'dictateLang' >/dev/null
  check "chinese: a long hold while dictating is still a stop, not a switch" $?
  finish chinese --min-segments 2
  [[ "$(count_of fixups)" == 0 ]]; check "chinese: no English fix-up applied" $?
  ref="$(sed -n '1p;3p;5p' "$root/probes/m5wp1/zh-prompts.txt" | tr -d '\n')"
  printf '%s\n' "$ref" >"$out/zh-ref.txt"
  printf 'PROBE dictate idx=1 text=%s\n' "$(tr '\n' ' ' <"$out/zh-heard.txt")" >"$out/zh-scored.txt"
  cer="$(python3 -I "$root/probes/m5wp1/score-cer.py" "$out/zh-ref.txt" "$out/zh-scored.txt" | sed -n 's/^mean_cer=\([0-9.]*\).*/\1/p')"
  awk -v c="${cer:-1}" 'BEGIN { exit !(c <= 0.10) }'; st=$?; check "chinese: character error rate ${cer:-?} <= 0.100" $st
  ! grep -F ' ' "$out/zh-heard.txt" >/dev/null; check "chinese: the segments joined without spaces" $?
  m="$(mark)"
  hold_dictate || check "chinese: the Dictate key was on screen (back)" 1
  wait_line "$m" 'dictation: language=en-US' 5 >/dev/null; check "chinese: holding again goes back to English" $?
  CL_UP_ARGS=(--es dictationAudio p07.pcm --ei sendSwipeDp 0 --es dictationLang en-US)
  stop_standin; next_port
}

mode_stopsend() {
  standin stopsend companion-commands.json --fault slow=7
  link_up stopsend
  begin stopsend || { stop_standin; next_port; return; }
  at_second 12
  swipe_up 150 || check "stopsend: the Dictate key was on screen" 1
  wait_tone dictate:sendarmed 4 && [[ "$(face | sed -n 1p)" == "$SENDING" ]]; check "stopsend: the key waits: '$SENDING'" $?
  wait_line "$dm" 'companion key=send$' 30 >/dev/null; check "stopsend: the send went out by itself after the last words" $?
  local _
  for _ in $(seq 1 12); do requests stopsend | grep -F send_prompt >/dev/null && break; sleep 1; done # it answers late too
  finish stopsend --sends 1
  stop_standin; next_port
}

mode_pinned() {
  standin pinned companion-dictation.json
  link_up pinned
  begin pinned || { stop_standin; next_port; return; }
  at_second 17
  dump; [[ "$(row 'tile-2-idle-center')" != "" ]]; check "pinned: center stage moved to the second workspace meanwhile" $?
  swipe_up 150 || check "pinned: the Dictate key was on screen" 1
  wait_line "$dm" 'companion key=send$' 30 >/dev/null; check "pinned: the send went out" $?
  finish pinned --sends 1 --ws ws-1 --min-segments 2 --docs 1
  stop_standin; next_port
}

mode_tapcancel() {
  standin tapcancel companion-commands.json --fault slow=8
  link_up tapcancel
  begin tapcancel || { stop_standin; next_port; return; }
  at_second 12
  swipe_up 150 || check "tapcancel: the Dictate key was on screen" 1
  tap Dictate || check "tapcancel: the Dictate key was on screen (tap)" 1
  wait_line "$dm" 'dictation: send cancelled reason=tap' 5 >/dev/null; check "tapcancel: the tap cancels the armed send" $?
  finish tapcancel
  dump; face | grep -Fx "Not sent · tap: dictate" >/dev/null; check "tapcancel: the key says 'Not sent · tap: dictate'" $?
  stop_standin; next_port
}

mode_left() {
  standin left companion-commands.json
  link_up left
  begin left || { stop_standin; next_port; return; }
  at_second 4
  local xy x y
  xy="$(python3 -I "$root/probes/m2wp4/ui_nodes.py" "$out/ui.xml" "$pkg" exact "Keyboard & mouse")"
  read -r x y <<<"$xy"
  [[ -n "$xy" ]] && dry_tap "$pkg" "$x" "$y"
  wait_line "$dm" 'dictation: stop reason=left' 5 >/dev/null; check "left: leaving Companion mode stops listening" $?
  finish left --min-segments 0
  since "$dm" | grep -F 'dictation: recognizer destroyed' >/dev/null; check "left: the recognizer is released" $?
  stop_standin; next_port
}

mode_drop() {
  standin drop companion-commands.json --fault slow=6
  link_up drop
  begin drop || { stop_standin; next_port; return; }
  wait_line "$dm" 'dictation: segment 1 ' 25 >/dev/null; check "drop: a segment is on its way" $?
  stop_standin
  wait_line "$dm" 'dictation: dropped unsent=[1-9][0-9]* bytes unconfirmed' 20 >/dev/null; check "drop: the drop ends it, and the outcome is unknown" $?
  dump
  [[ "$(tone)" == dictate:nottyped && "$(face | sed -n 1p)" == "$UNCONFIRMED" && "$(state Dictate)" == disabled ]]
  st=$?; check "drop: the key says '$(face | sed -n 1p)', and is $(state Dictate) while the link is down" $st
  shot drop
  local m; m="$(mark)"
  standin drop companion-commands.json
  wait_line "$m" 'link: state=up leg=tailnet' 40 >/dev/null; check "drop: the link comes back" $?
  sleep 5; dump
  ! requests drop | grep -F deliver_text >/dev/null && [[ "$(face | sed -n 1p)" == "$UNCONFIRMED" && "$(state Dictate)" == enabled ]]
  check "drop: nothing is resent, and the words stay until the next tap" $?
  begin drop && { dump; [[ "$(face | sed -n 1p)" == Listening* ]]; check "drop: the next tap starts afresh" $?; tap Dictate; }
  wait_line "$dm" 'dictation: idle' 20 >/dev/null; check "drop: … and stops" $?
  since "$up_mark" >"$out/drop.logcat"
  no_leak drop
  stop_standin; next_port
}

mode_refused() {
  standin refused companion-commands.json --fault reject=deliver_text:surface_absent
  link_up refused
  begin refused || { stop_standin; next_port; return; }
  wait_line "$dm" 'dictation: dropped unsent=[1-9][0-9]* bytes$' 25 >/dev/null; check "refused: a refusal ends it, the text known not to have arrived" $?
  dump
  [[ "$(row 'companion-notice' | cut -f3)" == "That isn't available"* && "$(face | sed -n 1p)" == "$NOT_TYPED" ]]
  st=$?; check "refused: Claudesk's words above, '$(face | sed -n 1p)' on the key" $st
  sleep 4
  [[ "$(requests refused)" == "deliver_text - code=surface_absent" ]]; check "refused: one request, nothing after it" $?
  since "$dm" >"$out/refused.logcat"
  no_leak refused
  stop_standin; next_port
}

mode_swipe() {
  standin swipe companion-commands.json
  link_up swipe
  local m; m="$(mark)"
  swipe_up 150 || check "swipe: the Dictate key was on screen" 1
  wait_line "$m" 'companion key=send$' 5 >/dev/null; check "swipe: 150 dp → send" $?
  m="$(mark)"; swipe_up 75
  wait_line "$m" 'companion key=sendShort' 5 >/dev/null; check "swipe: 75 dp → sendShort" $?
  CL_UP_ARGS=(--ei sendSwipeDp 60)
  link_up swipe
  m="$(mark)"; swipe_up 75
  wait_line "$m" 'companion key=send$' 5 >/dev/null; check "swipe: with a 60 dp threshold, 75 dp sends" $?
  sleep 1
  [[ "$(requests swipe)" == $'send_prompt ws-1 ok\nsend_prompt ws-1 ok' ]]; check "swipe: two send_prompt for center stage, none for the short one" $?
  since "$m" >"$out/swipe.logcat"
  CL_UP_ARGS=(--es dictationAudio p07.pcm --ei sendSwipeDp 0 --es dictationLang en-US)
  stop_standin; next_port
}

case "$mode" in
  all) for f in $MODES; do "mode_$f"; done ;;
  *) "mode_$mode" ;;
esac
cl_finish drive-dictation-link "$mode"
