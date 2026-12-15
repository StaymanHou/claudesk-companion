# shellcheck shell=bash
# Mac-side safety for scripts that make the phone SEND HID input (M2 WP3 on). Source it; don't run it.
# bash 3.2 compatible (macOS /bin/bash).
#
# Why: the phone is the Mac's keyboard, and HID input lands in whatever window has focus on the Mac:
# often Claudesk, where this very agent session runs (a stray ⌘↵ would send another session's draft).
# So every tap on a phone button that sends HID input goes through `hid_tap`, which first checks that
# a scratch TextEdit document is the Mac's frontmost window. scripts/check-adb-input-safety.sh pins
# this on every script that names an HID-sending button.
#
# The Mac is shared (operator, 2026-12-11; CLAUDE.md "The Mac is shared"): the operator works on it
# alongside other agents. Taking focus or typing on it needs the operator's greenlight for that run,
# so `mac_focus_scratch` and `hid_tap` refuse (exit 4) unless MAC_GREENLIGHT=1 is set.
#
#   mac_focus_scratch <file>
#       Empties <file> (create it under the repo's gitignored tmp/), closes any TextEdit window on
#       it without saving, opens it in TextEdit and brings TextEdit to the front. STATE-CHANGING on the
#       Mac: it takes focus from whatever the operator was using. Returns non-zero if the scratch
#       document isn't frontmost after ~5 s.
#   mac_guard
#       Returns if the scratch document is the Mac's frontmost window. Otherwise prints what is in front
#       and EXITS THE SCRIPT with code 3, so the phone sends nothing.
#   mac_scratch_text
#       Prints the scratch document's current text (unsaved edits included).
#   mac_scratch_settled <secs>
#       (M4 WP1, moved from drive-keyboard.sh) Waits until the scratch document's text is non-empty and
#       unchanged for 2 s, checking once a second for at most <secs>. Non-zero if it never settles.
#   mac_subst_off
#       (moved from drive-keyboard.sh) Best effort, needs UI scripting: turns the scratch document's
#       Edit → Substitutions (smart quotes, smart dashes, text replacement) off. Non-zero if it can't.
#   mac_guard_app <AppName>
#       (M4 WP1) Returns if <AppName> is the Mac's frontmost app (case-blind). Otherwise prints what is in front and EXITS
#       THE SCRIPT with code 3, so the phone sends nothing. Read-only.
#   hid_tap <pkg> <x> <y>
#       mac_guard, then the phone-side guard (lib-adb-guard.sh), then the tap.
#   hid_move <pkg> <x1> <y1> <x2> <y2> <ms> [steps]
#       (M2 WP5) mac_guard, then the phone-side guard, then a one-finger touch stream on the trackpad:
#       down at (x1,y1), [steps] (default 8) MOVEs over <ms> to (x2,y2), up. It MOVES THE MAC'S POINTER
#       (no click), so it needs the same greenlight as hid_tap.

# shellcheck source=lib-adb-guard.sh
. "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/lib-adb-guard.sh"  # guard, relaunch

MAC_SCRATCH_NAME=""

_mac_front() { # prints "<frontmost process>|<TextEdit front document or ->"
  local app doc="-"
  app="$(osascript -e 'tell application "System Events" to get name of first application process whose frontmost is true' 2>/dev/null)"
  if [[ "$app" == "TextEdit" ]]; then
    doc="$(osascript -e 'tell application "TextEdit" to get name of front document' 2>/dev/null)"
  fi
  echo "${app:-?}|${doc:--}"
}

_mac_greenlit() {
  [[ "${MAC_GREENLIGHT:-}" == 1 ]] && return 0
  echo "REFUSED: this run would take the Mac's focus and type on it; ask the operator for a greenlight (and say for how long), then rerun with MAC_GREENLIGHT=1" >&2
  exit 4
}

mac_focus_scratch() { # <file>
  local f="$1" _
  _mac_greenlit
  MAC_SCRATCH_NAME="$(basename "$f")"
  osascript -e "tell application \"TextEdit\" to close (every document whose name is \"$MAC_SCRATCH_NAME\") saving no" >/dev/null 2>&1
  mkdir -p "$(dirname "$f")" && : >"$f" || return 1
  open -a TextEdit "$f" || return 1
  osascript -e 'tell application "TextEdit" to activate' >/dev/null 2>&1
  for _ in 1 2 3 4 5 6 7 8 9 10; do
    [[ "$(_mac_front)" == "TextEdit|$MAC_SCRATCH_NAME" ]] && return 0
    sleep 0.5
  done
  echo "mac_focus_scratch: $MAC_SCRATCH_NAME did not come to the front ($(_mac_front))" >&2
  return 1
}

mac_guard() {
  local f
  f="$(_mac_front)"
  if [[ -z "$MAC_SCRATCH_NAME" || "$f" != "TextEdit|$MAC_SCRATCH_NAME" ]]; then
    echo "ABORT: the Mac's frontmost window is not the scratch TextEdit document ($f); the phone sent nothing" >&2
    exit 3
  fi
}

mac_scratch_text() {
  osascript -e "tell application \"TextEdit\" to get text of document \"$MAC_SCRATCH_NAME\"" 2>/dev/null
}

mac_scratch_settled() { # <secs>
  local last="" now _ same=0
  for _ in $(seq 1 "$1"); do
    sleep 1; now="$(mac_scratch_text)"
    if [[ -n "$now" && "$now" == "$last" ]]; then same=$((same + 1)); [[ $same -ge 2 ]] && return 0; else same=0; fi
    last="$now"
  done
  return 1
}

mac_subst_off() { # best effort (UI scripting): the scratch document's Edit → Substitutions items off
  osascript >/dev/null 2>&1 <<'AS'
tell application "System Events" to tell process "TextEdit"
  set m to menu 1 of menu item "Substitutions" of menu "Edit" of menu bar 1
  repeat with nm in {"Smart Quotes", "Smart Dashes", "Text Replacement"}
    if exists menu item nm of m then
      if value of attribute "AXMenuItemMarkChar" of menu item nm of m is not missing value then click menu item nm of m
    end if
  end repeat
end tell
AS
}

mac_guard_app() { # <AppName>
  local f
  f="$(_mac_front)"
  # Process names differ in case from app names (Claudesk's process is "claudesk"), so compare case-blind.
  if [[ "$(tr '[:upper:]' '[:lower:]' <<<"${f%%|*}")" != "$(tr '[:upper:]' '[:lower:]' <<<"$1")" ]]; then
    echo "ABORT: the Mac's frontmost app is not $1 ($f); the phone sent nothing" >&2
    exit 3
  fi
}

hid_tap() { # <pkg> <x> <y>
  _mac_greenlit
  mac_guard
  guard "$1"; adb shell input tap "$2" "$3" </dev/null
}

hid_move() { # <pkg> <x1> <y1> <x2> <y2> <ms> [steps]
  [[ $# -eq 6 || $# -eq 7 ]] || { echo "hid_move: usage: hid_move <pkg> <x1> <y1> <x2> <y2> <ms> [steps]" >&2; exit 2; }
  _mac_greenlit
  local steps="${7:-8}" i x y pause
  pause="$(awk -v ms="$6" -v n="$steps" 'BEGIN { printf "%.3f", ms / 1000 / n }')"
  mac_guard
  guard "$1"; adb shell input motionevent DOWN "$2" "$3" </dev/null
  for i in $(seq 1 "$steps"); do
    x=$(( $2 + ($4 - $2) * i / steps )); y=$(( $3 + ($5 - $3) * i / steps ))
    adb shell input motionevent MOVE "$x" "$y" </dev/null
    sleep "$pause"
  done
  adb shell input motionevent UP "$4" "$5" </dev/null
}
