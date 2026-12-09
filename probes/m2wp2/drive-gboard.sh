#!/usr/bin/env bash
# M2 WP2 probe driver: drives Gboard on the Pixel against the app's logging HidInputConnection and
# saves the call log. Every keystroke is bracketed by a `MARK <config>/<step>` line the driver writes
# into logcat (tag Companion), so the call-log table in probes.md is built from the log, not memory.
#
# Keys are found by their accessibility labels in `uiautomator dump --windows`
# (scripts/check-ime-bridge.sh --find); taps, long-presses and glides are real touch events
# (`input tap` / `input motionevent`) on Gboard's own window, so Gboard handles them as keystrokes.
#
# SAFETY: `adb shell input` types into whatever window has focus, and Gboard is shared by every app.
# So every input action first checks that the app's own window has focus (`dumpsys window` →
# mCurrentFocus) and aborts the whole run (exit 3) if not. The driver never opens another app: the
# clipboard for the paste step is filled by the debug app itself (`am start … --es probeClip <text>`).
# (2026-12-09: an earlier version filled it via the Settings search field, and its keystrokes left a
# draft in a chat app that came to the front.)
#
#   probes/m2wp2/drive-gboard.sh <package> <out.log> [configs]
#       configs: any of A B C (default ABC). DRIVE_GBOARD_KEEP=<dir> keeps the UI dump of a refused
#       emoji step there (debugging).
#
# Runs three configurations (debug switches in the app, set by tapping their rows):
#   A  design flags        (visible-password variation on,  sentinel off)
#   B  no password variant (visible-password variation off, sentinel off): what that variation costs
#   C  sentinel            (visible-password variation on,  sentinel on): empty-editor Backspace
# Needs: one adb device (ANDROID_SERIAL honoured), unlocked, Gboard as the keyboard, the debug build.
# bash 3.2 compatible (macOS /bin/bash). Exit codes: 0 ok, 1 a step failed, 2 usage / environment,
# 3 aborted: another window had focus.
set -uo pipefail

[[ $# -eq 2 || $# -eq 3 ]] || { sed -n '2,28p' "$0" >&2; exit 2; }
pkg="$1" out="$2" configs="${3:-ABC}"
here="$(cd "$(dirname "$0")" && pwd)"
find_node="$here/../../scripts/check-ime-bridge.sh"
G=com.google.android.inputmethod.latin
work="$(mktemp -d "${TMPDIR:-/tmp}/drive-gboard.XXXXXX")"
trap 'rm -rf "$work"' EXIT

sh() { adb shell "$@" </dev/null; }
# Single-quoted for the device shell, which re-parses the line ('(' and '->' would break it).
mark() { sh log -p i -t Companion "'MARK $1'" >/dev/null; echo "  $1"; }
# A fresh UI dump or none: the old files are removed first, so a dump that fails mid-transition can't
# leave a stale tree behind (that once made a switch look already set). Retries a few times.
dump() { # [--windows] -> $work/ui.xml
  local _
  for _ in 1 2 3 4; do
    rm -f "$work/ui.xml"
    sh rm -f /sdcard/drive-gboard.xml
    sh uiautomator dump ${1:-} /sdcard/drive-gboard.xml >/dev/null 2>&1
    adb pull /sdcard/drive-gboard.xml "$work/ui.xml" </dev/null >/dev/null 2>&1 && return 0
    sleep 0.5
  done
  echo "FAIL: no UI dump" >&2; return 1
}
at() { "$find_node" --find "$work/ui.xml" "$1" "$2"; } # <package> <label> -> "x y"

# Before any input: the app's own window must have focus, and the phone must be unlocked.
guard() {
  local w
  w="$(sh dumpsys window 2>/dev/null)"
  if grep -q 'isKeyguardShowing=true' <<<"$w" || ! grep -qE "mCurrentFocus=Window\{[^}]* $pkg/" <<<"$w"; then
    echo "ABORT: $pkg is not the focused window ($(grep -m1 -o 'mCurrentFocus=[^ ]* [^ ]* [^ ]*' <<<"$w")); no input sent" >&2
    exit 3
  fi
}

# A Gboard key by label, from a fresh windows dump (layers change, so never cached across layers).
key() {
  local xy
  dump --windows
  xy="$(at "$G" "$1")" || { echo "FAIL: Gboard key '$1' not on screen" >&2; return 1; }
  echo "$xy"
}
tap() { local xy; xy="$(key "$1")" || return 1; guard; sh input tap $xy; sleep 0.5; }

# Long-press <label>; optionally slide to alternate <pick> in the popup before releasing.
long_press() {
  local xy pick="${2:-}" pxy
  xy="$(key "$1")" || return 1
  guard
  sh input motionevent DOWN $xy
  # MOVE/UP need no guard: Android delivers the rest of a touch stream to the window that got the DOWN.
  sleep 1.2
  if [[ -n "$pick" ]]; then
    dump --windows
    if pxy="$(at "$G" "$pick")"; then sh input motionevent MOVE $pxy; sleep 0.2; xy="$pxy"
    else echo "  (alternate '$pick' not found; releasing in place)"; fi
  fi
  sh input motionevent UP $xy
  sleep 0.6
}

# One finger through the labelled keys, with interpolated moves (glide typing).
glide() {
  local pts=() l xy x0 y0 x1 y1 s
  dump --windows
  # shellcheck disable=SC2206  # "x y" splits into two coordinates on purpose
  for l in "$@"; do xy="$(at "$G" "$l")" || { echo "FAIL: no key '$l'" >&2; return 1; }; pts+=($xy); done
  guard
  sh input motionevent DOWN ${pts[0]} ${pts[1]}
  local i n=$((${#pts[@]} / 2))
  for ((i = 1; i < n; i++)); do
    x0=${pts[$(((i - 1) * 2))]} y0=${pts[$(((i - 1) * 2 + 1))]} x1=${pts[$((i * 2))]} y1=${pts[$((i * 2 + 1))]}
    for s in 1 2 3 4; do sh input motionevent MOVE $((x0 + (x1 - x0) * s / 4)) $((y0 + (y1 - y0) * s / 4)); done
  done
  sh input motionevent UP ${pts[$(((n - 1) * 2))]} ${pts[$(((n - 1) * 2 + 1))]}
  sleep 1.5
}

# The emoji panel: open it; if it opens, tap 😀 and go back to letters. The emoji key is the bottom
# row's "Emoji button" when there is one (config B), else the toolbar's "Emoji keyboard…" key, whose
# label varies with the field ("…, This app does not support images here"). Emoji are labelled
# "<char> emoji". Only the 😀 label is ever tapped (the Smileys grid, or Recents once it's there), so
# no other emoji from the operator's own history can reach the log.
emoji() {
  local xy
  dump --windows
  xy="$(at "$G" "Emoji button")" || xy="$(python3 -I - "$work/ui.xml" "$G" <<'PY'
import re, sys, xml.etree.ElementTree as ET
B = re.compile(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]")
for n in ET.parse(sys.argv[1]).getroot().iter("node"):
    if n.get("package") == sys.argv[2] and (n.get("content-desc") or "").startswith("Emoji keyboard"):
        l, t, r, b = map(int, B.search(n.get("bounds")).groups()); print((l + r) // 2, (t + b) // 2); break
PY
)"
  [[ -n "$xy" ]] || { mark "$cfg/emoji-key-absent"; return 0; }
  guard
  sh input tap $xy
  local found=""
  for _ in 1 2 3 4; do sleep 1; dump --windows; xy="$(at "$G" "😀 emoji")" && found=1 && break; done
  if [[ -n "$found" ]]; then
    mark "$cfg/emoji-panel-opened"; guard; sh input tap $xy; sleep 0.6; tap "ABC" || return 1
  else
    mark "$cfg/emoji-panel-refused"
    [[ -z "${DRIVE_GBOARD_KEEP:-}" ]] || cp "$work/ui.xml" "$DRIVE_GBOARD_KEEP/emoji-refused-$cfg.xml"
  fi
}

# Set a debug switch (a toggleable row, found by its text) to on|off, with the IME hidden, and check
# that it took.
switch_state() { # <label> -> on|off|?
  dump || { echo "?"; return; }
  python3 -I - "$work/ui.xml" "$pkg" "$1" <<'PY'
import sys, xml.etree.ElementTree as ET
path, pkg, label = sys.argv[1:4]
root = ET.parse(path).getroot()
parent = {c: p for p in root.iter() for c in p}
for n in root.iter("node"):
    if n.get("package") == pkg and label in (n.get("text"), n.get("content-desc")):
        # the label is a child of the toggleable row, which carries checkable/checked
        m = n
        while m is not None and m.get("checkable") != "true":
            m = parent.get(m)
        if m is not None:
            print("on" if m.get("checked") == "true" else "off"); sys.exit(0)
print("?")
PY
}
switch() { # <label> <on|off>
  local _ xy
  [[ "$(switch_state "$1")" == "$2" ]] && return 0
  for _ in 1 2; do
    xy="$(at "$pkg" "$1")" || { echo "FAIL: switch '$1' not on screen" >&2; return 1; }
    guard
    sh input tap $xy
    # One tap, then wait for it to show: tapping again before the state reads back would flip it back.
    for _ in 1 2 3 4 5 6; do sleep 0.5; [[ "$(switch_state "$1")" == "$2" ]] && return 0; done
  done
  echo "FAIL: switch '$1' did not turn $2" >&2; return 1
}

# The session the keyboard opened must carry the configuration's flags (from our own log line).
expect_session() { # <inputType> <sentinel on|off>
  local last
  sleep 0.5
  last="$(grep 'IME session start' "$work/log.txt" | tail -1)"
  [[ "$last" == *"inputType=$1 "*"sentinel=$2"* ]] && return 0
  echo "FAIL: expected a session with inputType=$1 sentinel=$2, got: ${last#*IME }" >&2; return 1
}

open_keyboard() {
  local xy
  dump
  xy="$(at "$pkg" "Type here")" || xy="$(at "$pkg" "Typing goes to the Mac")" || { echo "FAIL: no typing surface" >&2; return 1; }
  guard
  sh input tap $xy
  for _ in 1 2 3 4 5; do sleep 1; dump --windows; at "$G" "a" >/dev/null && return 0; done
  echo "FAIL: Gboard did not come up" >&2; return 1
}

# Paste from Gboard's clipboard: the clip in Gboard's toolbar when it's offered (seen in config A),
# else in the clipboard panel (seen in config B), closed again afterwards. Only the probe's own clip
# is ever tapped (exact label), never another clip in the panel.
paste() {
  local xy panel=""
  dump --windows
  if ! xy="$(at "$G" "pasted-probe-$cfg")"; then
    tap Clipboard || return 1
    panel=1
    sleep 1; dump --windows
    xy="$(at "$G" "pasted-probe-$cfg")" || { echo "FAIL: clip 'pasted-probe-$cfg' not offered" >&2; return 1; }
  fi
  guard
  sh input tap $xy; sleep 0.6
  [[ -z "$panel" ]] || tap "Hide clipboard" || return 1
}

configure() { # <cfg> <visible-password on|off> <sentinel on|off>
  cfg="$1"
  echo "== config $cfg (visible-password $2, sentinel $3)"
  # The debug app copies "pasted-probe-<cfg>" to the clipboard itself (ProbeClip); the paste step
  # then takes it from Gboard's clipboard (see paste()).
  # NEW_TASK | CLEAR_TASK (0x10008000) relaunches the app fresh (switches back to their defaults)
  # without stopping it first, so no other app is brought to the front in between.
  sh am start -W -f 0x10008000 -n "$pkg/com.claudesk.companion.MainActivity" --es probeClip "pasted-probe-$cfg" >/dev/null || return 1
  sleep 2  # let the relaunch transition finish before dumping (the old window can linger)
  switch "Visible-password variation" "$2" || return 1
  switch "Empty-editor sentinel" "$3" || return 1
  mark "$cfg/config visible-password=$2 sentinel=$3"
  open_keyboard || return 1
  if [[ "$2" == on ]]; then expect_session 0x80091 "$3"; else expect_session 0x80001 "$3"; fi
}

full_list() {
  # Backspace first: the session is fresh and nothing has been typed, so this is the real
  # empty-editor case (any earlier commit would leave Gboard remembering text it just typed).
  mark "$cfg/backspace-empty"; tap Delete || return 1
  mark "$cfg/paste from the clipboard bar"; paste || return 1
  mark "$cfg/letters h i"; tap h && tap i || return 1
  mark "$cfg/shift a"; tap Shift && tap A || return 1  # after Shift the keys are labelled in upper case
  # Without the visible-password variation Gboard drops its number row: "1"/"2" then match the digit
  # hints on q/w, and the log shows q w. That is the finding, not a driver error.
  mark "$cfg/digits 1 2"; tap 1 && tap 2 || return 1
  mark "$cfg/symbols @ #"; tap "Symbol keyboard" && tap "@" && tap "#" && tap "Letter keyboard" || return 1
  mark "$cfg/space"; tap Space || return 1
  mark "$cfg/backspace-after-x"; tap x && tap Delete || return 1
  mark "$cfg/enter"; tap Enter || return 1
  mark "$cfg/period"; tap Period || return 1
  mark "$cfg/double-space"; tap Space && tap Space || return 1
  mark "$cfg/typo t e h space"; tap t && tap e && tap h && tap Space || return 1
  mark "$cfg/long-press e (default alternate)"; long_press e || return 1
  mark "$cfg/long-press e -> è"; long_press e "è" || return 1
  mark "$cfg/emoji"; emoji || return 1
  mark "$cfg/glide hello"; glide h e l o || return 1
  mark "$cfg/glide then space"; tap Space || return 1
  mark "$cfg/end"
}

short_list() {
  mark "$cfg/backspace-empty"; tap Delete || return 1
  mark "$cfg/letters h i"; tap h && tap i || return 1
  mark "$cfg/backspace-after-i"; tap Delete || return 1
  mark "$cfg/backspace-again"; tap Delete || return 1
  mark "$cfg/end"
}

# ---- preconditions ----
sh dumpsys window >"$work/win.txt" 2>/dev/null || { echo "adb: no device" >&2; exit 2; }
grep -q 'isKeyguardShowing=true' "$work/win.txt" && { echo "the phone is locked: unlock it first" >&2; exit 2; }
sh settings get secure default_input_method 2>/dev/null | grep -q "^$G/" || { echo "Gboard is not the default keyboard" >&2; exit 2; }

sh logcat -c
# Stream the log while the run goes: the device's ring buffer overflows during a several-minute run.
adb logcat -s 'Companion:*' </dev/null >"$work/log.txt" 2>/dev/null &
logcat_pid=$!
trap 'kill $logcat_pid 2>/dev/null; rm -rf "$work"' EXIT
sleep 1
mark "run start $(date +%Y-%m-%dT%H:%M:%S)"
rc=0
[[ "$configs" == *A* ]] && { configure A on off && full_list || rc=1; }
[[ "$configs" == *B* ]] && { configure B off off && full_list || rc=1; }
[[ "$configs" == *C* ]] && { configure C on on && short_list || rc=1; }
mark "run end"
sleep 2
kill $logcat_pid 2>/dev/null; wait $logcat_pid 2>/dev/null

{
  echo "# M2 WP2 Gboard call log (probes/m2wp2/drive-gboard.sh), $(date +%Y-%m-%d)"
  echo "# Gboard $(sh dumpsys package "$G" | sed -n 's/.*versionName=//p' | head -1 | tr -d '\r')"
  echo "# Android $(sh getprop ro.build.version.release | tr -d '\r'), $(sh getprop ro.product.model | tr -d '\r')"
  grep -v '^--------- beginning' "$work/log.txt"
} >"$out"
echo "saved $(grep -c ' Companion: ' "$out") log line(s) to $out"
exit $rc
