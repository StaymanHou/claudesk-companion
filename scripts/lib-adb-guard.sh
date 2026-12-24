# shellcheck shell=bash
# Shared safety helpers for every script that injects input into the phone with `adb shell input`.
# Source it; don't run it. bash 3.2 compatible (macOS /bin/bash).
#
# Why: `adb shell input` goes to whatever window has focus, and Gboard is shared by every app.
# (2026-12-09: a probe driver's keystrokes left a draft in a chat app that came to the front.)
# So every input tap / touch-down is preceded by `guard <pkg>`, and the app is (re)started only with
# `relaunch <pkg>`, never force-stop + start, which briefly surfaces whatever app is behind.
# scripts/check-adb-input-safety.sh pins both rules on every script that sends input.
#
#   guard <pkg>
#       Returns if the phone is unlocked and <pkg>'s own window has focus. Otherwise it prints the
#       focused window and EXITS THE SCRIPT with code 3 ("aborted: another window had focus"), so
#       no input is sent.
#       (M4 WP3, operator 2026-12-16) Its first call in a script also pauses heads-up notification
#       pop-ups (`settings global heads_up_notifications_enabled` → 0; notifications still arrive in
#       the shade) and chains a restore of the operator's value into the script's EXIT trap (re-chained
#       on every call, so a script that sets its trap later keeps it). Why: a pop-up slides over the
#       top of the app without taking focus, and a guarded tap opened another app's notification.
#   dry_tap <pkg> <x> <y>
#       (M2 WP4) Taps only while <pkg> shows its dry-run banner ("Dry run — nothing reaches the Mac",
#       debug builds started with `--ez hidDryRun true`), read from a fresh UI dump, so the tap can't
#       type on the Mac; then `guard`, then the tap. Without the banner it EXITS THE SCRIPT with code 3
#       and sends nothing. (M4 WP3) The same dump must show no other app's node over (x,y) (Gboard's
#       keys excepted: drivers tap them on purpose); otherwise exit 3 as well. Since WP4 a Gboard key, a modifier-row key or Launch Claudesk types on the
#       Mac when the link is up, so phone-side checks tap those with dry_tap.
#   dry_tap2 <pkg> <x> <y>
#       (M5 WP7) Two taps on one point, about a second apart, each right after its own guard, behind one banner
#       check: for a key that asks for a second tap within a few seconds (Clear), which two dry_taps are too slow for.
#   dry_hold <pkg> <x> <y> <ms>
#       (M2 WP4) Like dry_tap, but presses for <ms> before lifting: a long press (a sticky modifier's
#       lock) or a held key (hold-to-repeat). Same banner check and guard; a touch stream, not a swipe.
#   dry_drag <pkg> <x1> <y1> <x2> <y2> <ms> [steps]
#       (M2 WP5) Like dry_hold, but the finger moves: down at (x1,y1), then [steps] (default 8) MOVEs
#       spread over <ms> to (x2,y2), then up there. A one-finger trackpad move. Same banner check
#       and guard; a touch stream (motionevent), never `input swipe`. One finger only (adb `input` has no
#       multi-touch), so two-finger scroll and a Left-click hold *during* a move are unit-test and
#       Mac-side checks, not this.
#   relaunch <pkg> [am start args…]
#       Starts <pkg>'s MainActivity with NEW_TASK | CLEAR_TASK (-f 0x10008000), which recreates it
#       fresh without stopping it first, then waits (read-only, up to ~5 s) for MainActivity itself to
#       take focus and keep it for a second; if it doesn't, sends the start again, up to 3 times in all
#       (a swallowed first intent, or an activity brought back on top, after an install).
#       Returns non-zero if a start fails or MainActivity never gets focus.

# 0 if <pkg> holds focus on an unlocked phone; else 1. Prints the focused window on stdout.
_adb_guard_focus() { # <pkg>
  local w
  w="$(adb shell dumpsys window </dev/null 2>/dev/null)"
  grep -m1 -o 'mCurrentFocus=[^ ]* [^ ]* [^ ]*' <<<"$w"
  grep -q 'isKeyguardShowing=true' <<<"$w" && return 1
  grep -qE "mCurrentFocus=Window\{[^}]* $1/" <<<"$w"
}

# Heads-up pop-ups off for the rest of this script, the operator's value restored at exit (see guard).
_ADB_HUN_KEY=heads_up_notifications_enabled
_popups_hold() {
  if [[ -z "${_ADB_HUN_PREV:-}" ]]; then
    _ADB_HUN_LEVEL=$BASH_SUBSHELL
    _ADB_HUN_PREV="$(adb shell settings get global "$_ADB_HUN_KEY" </dev/null 2>/dev/null | tr -d '\r')"
    [[ -n "$_ADB_HUN_PREV" ]] || _ADB_HUN_PREV=null
    if [[ "$_ADB_HUN_PREV" == 0 ]]; then
      echo "note: the phone's pop-up notifications were already off (a killed run can leave them off); left as they are" >&2
    else
      adb shell settings put global "$_ADB_HUN_KEY" 0 </dev/null >/dev/null 2>&1
    fi
  fi
  _popups_chain
}
# Puts the restore in front of whatever EXIT trap is set now. Only in the shell level that paused the pop-ups: a
# subshell (`$(…)`) must not restore them while the script is still running.
_popups_chain() {
  [[ -n "${_ADB_HUN_PREV:-}" && "$BASH_SUBSHELL" == "${_ADB_HUN_LEVEL:-0}" ]] || return 0
  local t rest
  t="$(builtin trap -p EXIT)"
  [[ "$t" == *_popups_release* ]] && return 0
  _ADB_PREV_TRAP=""
  if [[ -n "$t" ]]; then
    rest="${t#trap -- }"
    rest="${rest% EXIT}"
    eval "_ADB_PREV_TRAP=$rest"
  fi
  # Twice: the script's own cleanup may call guard, which pauses the pop-ups again.
  builtin trap '_popups_release; eval "$_ADB_PREV_TRAP"; _popups_release' EXIT
}
# A script that sets its EXIT trap after its last guard would drop the restore and leave the phone's pop-ups off for
# good, so `trap` itself re-chains it (SURFACE-2026-12-16-QUALITY-POPUPS-RESTORE-TRAP-ORDER).
trap() {
  builtin trap "$@" || return
  [[ "${1:-}" == -* ]] || _popups_chain
}
_popups_release() {
  [[ -n "${_ADB_HUN_PREV:-}" ]] || return 0
  if [[ "$_ADB_HUN_PREV" == null ]]; then
    adb shell settings delete global "$_ADB_HUN_KEY" </dev/null >/dev/null 2>&1
  elif [[ "$_ADB_HUN_PREV" != 0 ]]; then
    adb shell settings put global "$_ADB_HUN_KEY" "$_ADB_HUN_PREV" </dev/null >/dev/null 2>&1
  fi
  _ADB_HUN_PREV=""
}

guard() { # <pkg>
  local f
  [[ -n "${1:-}" ]] || { echo "guard: no package given" >&2; exit 2; }
  _popups_hold
  if ! f="$(_adb_guard_focus "$1")"; then
    echo "ABORT: $1 is not the focused window, or the phone is locked (${f:-no focus}); no input sent" >&2
    exit 3
  fi
}

# 0 if <pkg>'s MainActivity itself holds focus (not just any window of the package).
_main_focused() { # <pkg>
  local w
  w="$(adb shell dumpsys window </dev/null 2>/dev/null)"
  grep -q 'isKeyguardShowing=true' <<<"$w" && return 1
  grep -qE "mCurrentFocus=Window\{[^}]* $1/com\.claudesk\.companion\.MainActivity\}" <<<"$w"
}

relaunch() { # <pkg> [extra start args…]
  local pkg="$1" _ try
  shift
  # Wait for MainActivity itself: right after an `adb install -r` the Pixel's package-update flow relaunches
  # the activity that was on top and swallows the next intent (CLAUDE.md), and a debug probe activity of the
  # same package (M4 WP1's "HID probe (debug)", which also shows the dry-run banner) then kept focus while a
  # driver's checks ran against it (M4 WP3). So the start is sent once more if MainActivity doesn't come up.
  # Focus must also HOLD: the package-update flow can bring the old activity back on top a moment after
  # MainActivity first got focus (M4 WP3, twice after an install), so it is checked again 1 s later.
  for try in 1 2 3; do
    adb shell am start -W -f 0x10008000 -n "$pkg/com.claudesk.companion.MainActivity" "$@" </dev/null >/dev/null 2>&1 || return 1
    for _ in 1 2 3 4 5 6 7 8 9 10; do
      if _main_focused "$pkg"; then
        sleep 1
        _main_focused "$pkg" && return 0
        break
      fi
      sleep 0.5
    done
  done
  echo "relaunch: $pkg's MainActivity did not take focus" >&2
  return 1
}

# The app's log since a moment, for a driver's mid-run checks: from the phone's buffer, by the phone's clock. Never by
# line count (the buffer wraps, and the count then skips new lines), and never from the file `adb logcat >file` streams
# to (it can hold the newest lines back): either way an absence check can pass on nothing.
log_mark() { # prints "MM-DD hh:mm:ss.mmm"
  local m
  m="$(adb shell "date +'%m-%d %H:%M:%S.%N'" </dev/null 2>/dev/null | tr -d '\r' | cut -c1-18)"
  printf '%s\n' "$m"
}
log_since() { # <mark>; a mark that isn't a time stops the whole script (callers run this in `$(…)`)
  if [[ ! "${1:-}" =~ ^[0-9]{2}-[0-9]{2}\ [0-9]{2}:[0-9]{2}:[0-9]{2}\.[0-9]{3}$ ]]; then
    echo "ABORT: no usable log mark ('${1:-}'): is the phone still connected?" >&2
    kill -TERM $$; return 1
  fi
  adb logcat -d -s 'Companion:*' -T "$1" </dev/null 2>/dev/null
}

DRY_RUN_BANNER='Dry run — nothing reaches the Mac'  # HidHub.DRY_RUN_BANNER

IME_PKG=com.google.android.inputmethod.latin  # Gboard: drivers tap its keys on purpose

# One fresh UI dump (all windows, so it works with Gboard up): 0 if <pkg> shows the dry-run banner and,
# given (x,y), no node of another package (but the IME) covers that point; 1 no banner; 4 covered
# (prints the covering package on stderr).
_dry_run_shown() { # <pkg> [x y]
  local x nodes rc
  x="$(mktemp "${TMPDIR:-/tmp}/dry-tap.XXXXXX")" || return 1
  adb shell rm -f /sdcard/dry-tap.xml </dev/null >/dev/null 2>&1
  adb shell uiautomator dump --windows /sdcard/dry-tap.xml </dev/null >/dev/null 2>&1
  adb pull /sdcard/dry-tap.xml "$x" </dev/null >/dev/null 2>&1
  nodes="$(grep -o '<node [^>]*>' "$x" 2>/dev/null)"
  rm -f "$x"
  grep -F "text=\"$DRY_RUN_BANNER\"" <<<"$nodes" | grep -F "package=\"$1\"" >/dev/null || return 1
  [[ $# -ge 3 ]] || return 0
  _covered_by_other "$1" "$2" "$3" <<<"$nodes" && return 4
  return 0
}

# 0 if a node (one `<node …>` per line on stdin) of a package other than <pkg> and the IME holds (x,y).
_covered_by_other() { # <pkg> <x> <y>
  awk -v pkg="$1" -v ime="$IME_PKG" -v px="$2" -v py="$3" '
    {
      if (!match($0, /package="[^"]*"/)) next
      p = substr($0, RSTART + 9, RLENGTH - 10)
      if (p == pkg || p == ime) next
      if (!match($0, /bounds="\[-?[0-9]+,-?[0-9]+\]\[-?[0-9]+,-?[0-9]+\]"/)) next
      b = substr($0, RSTART + 8, RLENGTH - 9); gsub(/[\[\]]/, " ", b); gsub(/,/, " ", b)
      split(b, c, " ")
      if (px >= c[1] && px < c[3] && py >= c[2] && py < c[4]) { print p > "/dev/stderr"; found = 1; exit }
    }
    END { exit found ? 0 : 1 }'
}

# The dry-run gate shared by dry_tap / dry_hold / dry_drag: banner shown, nothing else over the point.
_dry_gate() { # <what> <pkg> <x> <y>
  local rc=0 who
  who="$(_dry_run_shown "$2" "$3" "$4" 2>&1 >/dev/null)" || rc=$?
  case $rc in
    0) return 0 ;;
    4) echo "ABORT: another app's window ($who) covers ($3,$4); the $1 could reach it, so nothing was sent" >&2 ;;
    *) echo "ABORT: $2 isn't showing its dry-run banner ('$DRY_RUN_BANNER'); the $1 could type on the Mac, so nothing was sent" >&2 ;;
  esac
  exit 3
}

dry_tap() { # <pkg> <x> <y>
  [[ $# -eq 3 ]] || { echo "dry_tap: usage: dry_tap <pkg> <x> <y>" >&2; exit 2; }
  _dry_gate tap "$1" "$2" "$3"
  guard "$1"
  adb shell input tap "$2" "$3" </dev/null
}

dry_tap2() { # <pkg> <x> <y>
  [[ $# -eq 3 ]] || { echo "dry_tap2: usage: dry_tap2 <pkg> <x> <y>" >&2; exit 2; }
  _dry_gate tap "$1" "$2" "$3"
  guard "$1"
  adb shell input tap "$2" "$3" </dev/null
  guard "$1"
  adb shell input tap "$2" "$3" </dev/null
}

dry_hold() { # <pkg> <x> <y> <ms>
  [[ $# -eq 4 ]] || { echo "dry_hold: usage: dry_hold <pkg> <x> <y> <ms>" >&2; exit 2; }
  _dry_gate press "$1" "$2" "$3"
  guard "$1"
  adb shell input motionevent DOWN "$2" "$3" </dev/null
  sleep "$(awk -v ms="$4" 'BEGIN { printf "%.3f", ms / 1000 }')"
  adb shell input motionevent UP "$2" "$3" </dev/null
}

dry_drag() { # <pkg> <x1> <y1> <x2> <y2> <ms> [steps]
  [[ $# -eq 6 || $# -eq 7 ]] || { echo "dry_drag: usage: dry_drag <pkg> <x1> <y1> <x2> <y2> <ms> [steps]" >&2; exit 2; }
  _dry_gate drag "$1" "$2" "$3"
  guard "$1"
  adb shell input motionevent DOWN "$2" "$3" </dev/null
  _touch_moves "${@:2}"
}

# The rest of a touch stream whose guarded DOWN was just sent (dry_drag, and hid_move in lib-mac-focus.sh).
_touch_moves() { # <x1> <y1> <x2> <y2> <ms> [steps]
  local steps="${6:-8}" i x y pause
  pause="$(awk -v ms="$5" -v n="$steps" 'BEGIN { printf "%.3f", ms / 1000 / n }')"
  for i in $(seq 1 "$steps"); do
    x=$(( $1 + ($3 - $1) * i / steps )); y=$(( $2 + ($4 - $2) * i / steps ))
    adb shell input motionevent MOVE "$x" "$y" </dev/null
    sleep "$pause"
  done
  adb shell input motionevent UP "$3" "$4" </dev/null
}
