#!/usr/bin/env bash
# M4 WP1 device driver: which chord sequence leaves the caret in Claudesk's Prompt editor, is Return a newline
# there, and does a long burst arrive intact? It sends input only through the debug app's HidProbeActivity
# (`am start` extras): no taps, no Gboard, no `input`. Each step is its own subcommand, so the agent reads one
# result before it sends the next.
#
#   probes/m4wp1/drive-focus.sh dry <package> <out-dir>
#       PHONE ONLY (the debug app's dry run: nothing reaches the Mac, the debug HID service isn't started).
#       Each candidate chord spec, the marker (+ Return) and the burst (no pace, then 15 ms) log their
#       `PROBE hid…` lines; a spec with Return in it is refused; no marker or corpus text appears in logcat.
#
#   MAC_GREENLIGHT=1 probes/m4wp1/drive-focus.sh setup <package> <out-dir>
#       Refuses while the release app's HID service runs (one app's HID service at a time). Starts the probe
#       with the dry run off and waits for the debug link to be ready. Sends nothing to the Mac.
#   MAC_GREENLIGHT=1 probes/m4wp1/drive-focus.sh focus <package> <out-dir> <A|B|C|D> <setup-spec|-> <candidate>
#       TYPES ON THE MAC (Claudesk, the scratch workspace). Sends <setup-spec> (unless -), reads where focus is
#       and checks it is the named starting state (A: Prompt panel in front, CC pane focused; B: another panel
#       in front; C: the Prompt editor focused; D: not checked). Then sends <candidate> and reads focus again.
#       Only when focus is in the Prompt editor does it type a marker (no Return) and read it back.
#   MAC_GREENLIGHT=1 probes/m4wp1/drive-focus.sh newline <package> <out-dir> <scratch-workspace-dir>
#       TYPES ON THE MAC. With focus in the Prompt editor: marker, Return, marker. The editor must hold one
#       line more, and the workspace's Claude Code transcripts must not grow (nothing was sent).
#   MAC_GREENLIGHT=1 probes/m4wp1/drive-focus.sh clear <package> <out-dir>
#       TYPES ON THE MAC. With focus in the Prompt editor: ⌘A, ⌫. The editor must be empty.
#   MAC_GREENLIGHT=1 probes/m4wp1/drive-focus.sh burst <package> <out-dir> [paceMs]
#       TAKES THE MAC'S FOCUS AND TYPES ON IT: a scratch TextEdit document (lib-mac-focus.sh), the burst corpus
#       typed into it at [paceMs] (default 0: M2's timing), read back and diffed (diff_burst.py). The document
#       is closed unsaved at the end.
#   probes/m4wp1/drive-focus.sh finish <package> <out-dir>
#       PHONE ONLY. Stops the debug HID service (`hidDisconnect true`) and brings the release app back.
#
# Every send to Claudesk is preceded by claudesk_guard: Claudesk must be the Mac's frontmost app and its
# center-stage workspace a scratch one (its tile title starts with "scratch-", read from the accessibility
# tree). The chords are HidProbeActivity's allow-list (ProbeChordSpec: never ⌘↵, ⇧⌘↵ or Return).
# Results are appended to <out-dir>/results.tsv. Needs one adb device (ANDROID_SERIAL honoured), unlocked,
# the debug build installed. bash 3.2 compatible. Exit codes: 0 done, 1 a check failed, 2 usage / environment,
# 3 aborted by a guard (nothing was sent), 4 no MAC_GREENLIGHT.
set -uo pipefail

usage() { sed -n '2,37p' "$0" >&2; exit 2; }
[[ $# -ge 3 ]] || usage
mode="$1" pkg="$2" out="$3"
shift 3
here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../.." && pwd)"
# shellcheck source=../../scripts/lib-mac-focus.sh
. "$root/scripts/lib-mac-focus.sh"  # defines functions only; nothing runs at source time
case "$mode" in
  setup | focus | newline | clear | burst) _mac_greenlit ;;  # before any trap and any Mac or phone call
  dry | finish) ;;
  *) usage ;;
esac
[[ "$pkg" == com.claudesk.companion.debug ]] || { echo "the probe activity exists only in the debug app (com.claudesk.companion.debug)" >&2; exit 2; }
mkdir -p "$out" || exit 2
PROBE="$pkg/com.claudesk.companion.debugprobe.HidProbeActivity"
RELEASE=com.claudesk.companion
CORPUS="$here/burst-corpus.txt"
fails=0
ok() { echo "ok   - $1"; }
no() { echo "FAIL - $1"; fails=$((fails + 1)); }
record() { printf '%s\t%s\n' "$(date +%H:%M:%S)" "$*" >>"$out/results.tsv"; }

# ---------------------------------------------------------------- phone
phone_ready() {
  local w
  w="$(adb shell dumpsys window </dev/null 2>/dev/null)" || { echo "no adb device" >&2; exit 2; }
  grep -q 'isKeyguardShowing=true' <<<"$w" && { echo "the phone is locked: unlock it first" >&2; exit 2; }
  adb shell pm path "$pkg" </dev/null 2>/dev/null | grep 'package:' >/dev/null || { echo "$pkg is not installed" >&2; exit 2; }
}

front_pkg() { adb shell dumpsys window </dev/null 2>/dev/null | sed -n 's/.*mCurrentFocus=Window{[^ ]* [^ ]* \([^/}]*\).*/\1/p' | head -1; }

release_hid_running() { # the release app's HidService has a live process
  local s
  s="$(adb shell dumpsys activity services "$RELEASE" </dev/null 2>/dev/null)"
  grep -A3 "ServiceRecord.*$RELEASE/.hid.HidService" <<<"$s" | grep 'app=ProcessRecord' >/dev/null
}

# CLEAR_TOP|SINGLE_TOP (0x24000000): bring the probe to the top of the debug app's task and hand it the intent.
# Without it, another debug activity on top of that task (e.g. the speech probe) silently takes the intent:
# am says "delivered to currently running top-most instance" and the probe never sees it (2026-12-16).
probe_am() { adb shell am start -f 0x24000000 -n "$PROBE" "$@" </dev/null >/dev/null 2>&1; }

# Log marks are the phone's clock, not line counts: a busy phone's ring buffer drops old lines within minutes,
# so a line-count mark skips new lines once it wraps (it did, on this driver's first dry run).
logs() { adb logcat -d -s 'Companion:*' </dev/null 2>/dev/null; }
mark() { adb shell "date +'%m-%d %H:%M:%S.%N'" </dev/null 2>/dev/null | cut -c1-18; }  # "MM-DD hh:mm:ss.mmm"
logs_since() { adb logcat -d -s 'Companion:*' -T "$1" </dev/null 2>/dev/null; }

wait_for() { # <mark> <pattern> <secs>: a log line since <mark> matching <pattern>; prints the newest
  local i l
  for i in $(seq 1 $(( $3 * 2 ))); do
    l="$(logs_since "$1" | grep -E -- "$2" | tail -1)"
    [[ -n "$l" ]] && { echo "$l"; return 0; }
    sleep 0.5
  done
  return 1
}

# ---------------------------------------------------------------- Mac (read-only reads)
ax() { "$here/ax-focus.sh" "$@"; }   # [marker] → "front=… tile=… focus=… slot=… prompt_len=… prompt_lines=… marker=…"
field() { sed -n "s/.* $1=\([^ ]*\).*/\1/p" <<<" $2"; }  # <key> <ax line>

claudesk_guard() { # [focus] — before every send to Claudesk; exits 3 (nothing sent) unless the scratch workspace
  # is in front and, when [focus] is given (e.g. prompt), the keyboard focus is there too
  _mac_greenlit
  mac_guard_app claudesk
  local a
  a="$(ax)" || { echo "ABORT: couldn't read Claudesk's accessibility tree; the phone sent nothing" >&2; exit 3; }
  if [[ "$(field front "$a")" != 1 || "$(field tile "$a")" != scratch ]]; then
    echo "ABORT: Claudesk's center-stage workspace isn't a scratch one ($a); the phone sent nothing" >&2
    exit 3
  fi
  if [[ -n "${1:-}" && "$(field focus "$a")" != "$1" ]]; then
    echo "ABORT: the focus isn't in the $1 ($a); the phone sent nothing" >&2
    exit 3
  fi
}

send_claudesk() { # <what> <extras…>: guard, send, wait for the probe's line; fails on a refusal.
  # NEED_FOCUS=prompt send_claudesk … also requires the Prompt editor focused at the guard (every marker send).
  local what="$1" m l
  shift
  claudesk_guard "${NEED_FOCUS:-}"
  m="$(mark)"
  probe_am "$@"
  l="$(wait_for "$m" "PROBE $what " 12)" || { no "no 'PROBE $what' line within 12 s"; return 1; }
  grep -q 'refused=' <<<"$l" && { no "probe refused: $l"; return 1; }
  return 0
}

# Start the probe in the dry run (true) or live (false); print the log mark of the start that took.
# Twice at most: the first intent after an install can be lost while the system relaunches the activity without
# its extras (seen 2026-12-15; CLAUDE.md, M4 WP2 / WP1).
probe_start() { # <true|false>
  local try m
  for try in 1 2; do
    m="$(mark)"
    probe_am --ez hidDryRun "$1"
    wait_for "$m" "PROBE hiddry on=$1" 8 >/dev/null && { echo "$m"; return 0; }
  done
  return 1
}

# ---------------------------------------------------------------- modes
dry() {
  phone_ready
  local was m l spec b64
  was="$(front_pkg)"
  probe_start true >/dev/null || { no "dry run not confirmed (twice)"; return; }
  ok "probe started in the dry run"
  for spec in O D,O T,O D,w150,O T,w150,O agent3 selall,bksp; do
    m="$(mark)"
    probe_am --es probeChords "$spec"
    l="$(wait_for "$m" 'PROBE hidchords ' 10)" || { no "$spec: no probe line"; continue; }
    if grep -q "names=$spec " <<<"$l " && wait_for "$m" 'HID dry-run: ' 3 >/dev/null; then ok "$spec → one dry-run send ($l)"; else no "$spec → $l"; fi
  done
  for spec in 'O,enter' 'cmdEnter' 'w5000'; do
    m="$(mark)"
    probe_am --es probeChords "$spec"
    l="$(wait_for "$m" 'PROBE hidchords ' 10)" || { no "$spec: no probe line"; continue; }
    grep -q 'refused=' <<<"$l" && ok "$spec refused" || no "$spec not refused: $l"
  done
  m="$(mark)"
  probe_am --es probeMarker wp1-dryrun --ez probeReturn true
  l="$(wait_for "$m" 'PROBE hidmarker ' 10)" || no "marker: no probe line"
  grep -q 'chars=10 return=true' <<<"${l:-}" && ok "marker + Return → $l" || no "marker → ${l:-none}"
  b64="$(base64 <"$CORPUS" | tr -d '\n')"
  local keys0="" pace chars
  chars="$(python3 -I -c 'import sys; print(len(open(sys.argv[1], encoding="utf-8").read().rstrip("\n")))' "$CORPUS")"  # every character is at least one key
  for pace in 0 15; do
    m="$(mark)"
    probe_am --es probeTextB64 "$b64" --ei probePaceMs "$pace"
    l="$(wait_for "$m" 'PROBE hidtext ' 15)" || { no "burst pace=$pace: no probe line"; continue; }
    local k items
    k="$(sed -n 's/.*keys=\([0-9]*\).*/\1/p' <<<"$l")"; items="$(sed -n 's/.*items=\([0-9]*\).*/\1/p' <<<"$l")"
    [[ "$pace" == 0 ]] && keys0="$k"
    if [[ -n "$k" && "$k" -ge "$chars" ]] \
      && { [[ "$pace" == 0 && "$items" == "$k" ]] || [[ "$pace" != 0 && "$items" == $((2 * k)) && "$k" == "$keys0" ]]; }; then
      ok "burst pace=$pace → $l"
    else
      no "burst pace=$pace → $l"
    fi
  done
  # Hygiene: counts and key names only, never the marker or the corpus text.
  local all
  all="$(logs)"
  if grep -F -e wp1-dryrun -e 'quick brown' -e 'indented two' <<<"$all" >/dev/null; then no "marker or corpus text found in logcat"; else ok "no marker or corpus text in logcat"; fi
  if [[ "$was" == "$RELEASE" ]]; then adb shell am start -n "$RELEASE/.MainActivity" </dev/null >/dev/null 2>&1; else adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME </dev/null >/dev/null 2>&1; fi
}

setup() {
  phone_ready
  if release_hid_running; then
    echo "the release app's HID service is running: tap Disconnect in the release app (or wait for its idle stop), then rerun" >&2
    exit 2
  fi
  local m l
  m="$(probe_start false)" || { no "the probe didn't confirm the live mode (twice)"; return; }
  l="$(wait_for "$m" 'ready in [0-9]+ ms|HID link ready' 20)" || { no "the debug link didn't become ready within 20 s"; return; }
  ok "debug link ready ($l)"
  record "setup	ready"
}

state_ok() { # <A|B|C|D> <ax line>
  local f s
  f="$(field focus "$2")" s="$(field slot "$2")"
  case "$1" in
    A) [[ "$s" == prompt && "$f" == cc ]] ;;
    B) [[ "$s" != prompt && "$s" != none ]] ;;
    C) [[ "$f" == prompt ]] ;;
    D) true ;;
    *) return 1 ;;
  esac
}

focus() {
  [[ $# -eq 3 ]] || usage
  local st="$1" setup_spec="$2" cand="$3" a0 a1 a2 marker
  phone_ready
  if [[ "$setup_spec" != - ]]; then
    send_claudesk hidchords --es probeChords "$setup_spec" || return
    sleep 1
  fi
  a0="$(ax)"
  if ! state_ok "$st" "$a0"; then
    no "state $st not reached after '$setup_spec' ($a0): candidate not sent"
    record "focus	$st	$setup_spec	$cand	state-not-reached	$a0"
    return
  fi
  send_claudesk hidchords --es probeChords "$cand" || return
  sleep 1.5
  a1="$(ax)"
  if [[ "$(field focus "$a1")" != prompt ]]; then
    no "state $st + $cand → focus=$(field focus "$a1") slot=$(field slot "$a1") (nothing typed)"
    record "focus	$st	$setup_spec	$cand	not-prompt	$a1"
    return
  fi
  marker="wp1-$st-$(tr -cd 'A-Za-z0-9' <<<"$cand")-$(date +%H%M%S)"
  NEED_FOCUS=prompt send_claudesk hidmarker --es probeMarker "$marker" || return
  sleep 1
  a2="$(ax "$marker")"
  if [[ "$(field marker "$a2")" == 1 ]]; then
    ok "state $st + $cand → Prompt editor focused; the marker landed there ($a2)"
    record "focus	$st	$setup_spec	$cand	prompt+marker	$a2"
  else
    no "state $st + $cand → AX says Prompt editor, but the marker isn't in its value ($a2): ask the operator where it landed"
    record "focus	$st	$setup_spec	$cand	prompt-no-marker	$a2"
  fi
}

transcript_lines() { # <workspace dir> → total lines of its Claude Code transcripts (0 if none)
  local real slug d
  real="$(cd "$1" 2>/dev/null && pwd -P)" || { echo 0; return; }
  slug="$(sed 's#[/.]#-#g' <<<"$real")"
  d="$HOME/.claude/projects/$slug"
  if ls "$d"/*.jsonl >/dev/null 2>&1; then cat "$d"/*.jsonl | wc -l | tr -d ' '; else echo 0; fi
}

newline() {
  [[ $# -eq 1 ]] || usage
  local ws="$1" a0 a1 t0 t1 l0
  phone_ready
  a0="$(ax)"
  [[ "$(field focus "$a0")" == prompt ]] || { no "focus isn't in the Prompt editor ($a0): run a working focus step first"; return; }
  l0="$(field prompt_lines "$a0")"
  [[ "$l0" =~ ^[0-9]+$ ]] || l0=0
  t0="$(transcript_lines "$ws")"
  NEED_FOCUS=prompt send_claudesk hidmarker --es probeMarker wp1-nl-one --ez probeReturn true || return
  NEED_FOCUS=prompt send_claudesk hidmarker --es probeMarker wp1-nl-two || return
  sleep 3
  a1="$(ax wp1-nl-two)"
  t1="$(transcript_lines "$ws")"
  # CodeMirror's AX value doesn't count lines 1:1 (an empty editor reads "\n"; the 2026-12-15 sitting saw one
  # Return add 3 separators), so the check is relative: more lines than before, and the second marker is in the
  # draft. A Send would have emptied the draft, so the marker still being there is the "not sent" evidence.
  local l1
  l1="$(field prompt_lines "$a1")"
  [[ "$l1" =~ ^[0-9]+$ ]] || l1=0
  if [[ "$(field marker "$a1")" == 1 && "$l1" -gt "$l0" ]]; then ok "Return is a line break in the Prompt editor, and the draft was kept (not sent) ($a1)"; else no "Return: want more than $l0 lines with the marker still in the draft ($a1)"; fi
  if [[ "$t0" == 0 && "$t1" == 0 ]]; then echo "note: the workspace has no Claude Code transcripts here, so the transcript check proves nothing"
  elif [[ "$t0" == "$t1" ]]; then ok "nothing reached Claude Code (transcripts ${t0} → ${t1} lines)"; else no "the transcripts grew (${t0} → ${t1} lines): something was sent"; fi
  record "newline	$a1	transcripts ${t0}->${t1}"
}

clear_prompt() {
  local a0 a1
  phone_ready
  a0="$(ax)"
  [[ "$(field focus "$a0")" == prompt ]] || { no "focus isn't in the Prompt editor ($a0): not clearing"; return; }
  NEED_FOCUS=prompt send_claudesk hidchords --es probeChords selall,bksp || return
  sleep 1.5
  a1="$(ax)"
  # An empty CodeMirror editor's AX value is "\n" (length 1), seen 2026-12-15.
  local len
  len="$(field prompt_len "$a1")"
  [[ "$len" =~ ^[0-9]+$ && "$len" -le 1 ]] && ok "Prompt draft cleared" || no "Prompt draft not empty ($a1)"
  record "clear	$a1"
}

burst() {
  local pace="${1:-0}" m l keys secs typed
  [[ "$pace" =~ ^[0-9]+$ ]] || usage
  phone_ready
  trap 'osascript -e "tell application \"TextEdit\" to close (every document whose name starts with \"m4wp1-\") saving no" >/dev/null 2>&1' EXIT
  mac_focus_scratch "$root/tmp/m4wp1-burst-$pace.txt" || { no "the scratch TextEdit document didn't come to the front"; return; }
  mac_subst_off && echo "note: TextEdit substitutions off" || echo "note: UI scripting not allowed; substitutions stay on (the diff tags them)"
  mac_guard
  m="$(mark)"
  probe_am --es probeTextB64 "$(base64 <"$CORPUS" | tr -d '\n')" --ei probePaceMs "$pace"
  l="$(wait_for "$m" 'PROBE hidtext ' 15)" || { no "no 'PROBE hidtext' line"; return; }
  grep -q 'refused=' <<<"$l" && { no "probe refused: $l"; return; }
  keys="$(sed -n 's/.*keys=\([0-9]*\).*/\1/p' <<<"$l")"
  secs=$(( keys * (24 + pace) / 1000 + 30 ))
  mac_scratch_settled "$secs" || no "the scratch document was still changing after $secs s"
  typed="$out/burst-typed-$pace.txt"
  mac_scratch_text >"$typed"
  python3 -I "$here/diff_burst.py" "$CORPUS" "$typed" >"$out/burst-diff-$pace.txt"
  local rc=$?
  head -1 "$out/burst-diff-$pace.txt"
  if [[ $rc -eq 0 ]]; then ok "burst at pace $pace ms: intact ($keys keys)"; else no "burst at pace $pace ms: see $out/burst-diff-$pace.txt"; fi
  record "burst	pace=$pace	$(head -1 "$out/burst-diff-$pace.txt")"
}

finish() {
  local m
  m="$(mark)"
  adb shell am start -n "$pkg/com.claudesk.companion.MainActivity" -f 0x10008000 --ez hidDisconnect true </dev/null >/dev/null 2>&1
  wait_for "$m" 'HID unregistered and proxy closed' 10 >/dev/null && ok "debug HID service stopped" || echo "note: no 'unregistered' line (the debug service may not have been running)"
  m="$(mark)"
  adb shell am start -n "$RELEASE/.MainActivity" </dev/null >/dev/null 2>&1
  wait_for "$m" 'ready in [0-9]+ ms|HID link ready' 20 >/dev/null && ok "release app in front, link ready" || no "the release app's link didn't report ready within 20 s"
}

case "$mode" in
  dry) dry ;;
  setup) setup ;;
  focus) focus "$@" ;;
  newline) newline "$@" ;;
  clear) clear_prompt ;;
  burst) burst "$@" ;;
  finish) finish ;;
esac
[[ $fails -eq 0 ]] || exit 1
exit 0
