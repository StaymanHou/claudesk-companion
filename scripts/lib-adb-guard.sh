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
#   dry_tap <pkg> <x> <y>
#       (M2 WP4) Taps only while <pkg> shows its dry-run banner ("Dry run — nothing reaches the Mac",
#       debug builds started with `--ez hidDryRun true`), read from a fresh UI dump, so the tap can't
#       type on the Mac; then `guard`, then the tap. Without the banner it EXITS THE SCRIPT with code 3
#       and sends nothing. Since WP4 a Gboard key, a modifier-row key or Launch Claudesk types on the
#       Mac when the link is up, so phone-side checks tap those with dry_tap.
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
#       fresh without stopping it first, then waits (read-only, up to ~5 s) for its window to take
#       focus. Returns non-zero if the start fails or focus never arrives.

# 0 if <pkg> holds focus on an unlocked phone; else 1. Prints the focused window on stdout.
_adb_guard_focus() { # <pkg>
  local w
  w="$(adb shell dumpsys window </dev/null 2>/dev/null)"
  grep -m1 -o 'mCurrentFocus=[^ ]* [^ ]* [^ ]*' <<<"$w"
  grep -q 'isKeyguardShowing=true' <<<"$w" && return 1
  grep -qE "mCurrentFocus=Window\{[^}]* $1/" <<<"$w"
}

guard() { # <pkg>
  local f
  [[ -n "${1:-}" ]] || { echo "guard: no package given" >&2; exit 2; }
  if ! f="$(_adb_guard_focus "$1")"; then
    echo "ABORT: $1 is not the focused window, or the phone is locked (${f:-no focus}); no input sent" >&2
    exit 3
  fi
}

relaunch() { # <pkg> [extra start args…]
  local pkg="$1" _
  shift
  adb shell am start -W -f 0x10008000 -n "$pkg/com.claudesk.companion.MainActivity" "$@" </dev/null >/dev/null 2>&1 || return 1
  for _ in 1 2 3 4 5 6 7 8 9 10; do
    _adb_guard_focus "$pkg" >/dev/null && return 0
    sleep 0.5
  done
  echo "relaunch: $pkg did not take focus" >&2
  return 1
}

DRY_RUN_BANNER='Dry run — nothing reaches the Mac'  # HidHub.DRY_RUN_BANNER

# 0 if <pkg>'s window shows the dry-run banner in a fresh UI dump (all windows, so it works with Gboard up).
_dry_run_shown() { # <pkg>
  local x nodes rc
  x="$(mktemp "${TMPDIR:-/tmp}/dry-tap.XXXXXX")" || return 1
  adb shell rm -f /sdcard/dry-tap.xml </dev/null >/dev/null 2>&1
  adb shell uiautomator dump --windows /sdcard/dry-tap.xml </dev/null >/dev/null 2>&1
  adb pull /sdcard/dry-tap.xml "$x" </dev/null >/dev/null 2>&1
  nodes="$(grep -o '<node [^>]*>' "$x" 2>/dev/null)"
  rm -f "$x"
  grep -F "text=\"$DRY_RUN_BANNER\"" <<<"$nodes" | grep -F "package=\"$1\"" >/dev/null
  rc=$?
  return $rc
}

dry_tap() { # <pkg> <x> <y>
  [[ $# -eq 3 ]] || { echo "dry_tap: usage: dry_tap <pkg> <x> <y>" >&2; exit 2; }
  if ! _dry_run_shown "$1"; then
    echo "ABORT: $1 isn't showing its dry-run banner ('$DRY_RUN_BANNER'); the tap could type on the Mac, so nothing was sent" >&2
    exit 3
  fi
  guard "$1"
  adb shell input tap "$2" "$3" </dev/null
}

dry_hold() { # <pkg> <x> <y> <ms>
  [[ $# -eq 4 ]] || { echo "dry_hold: usage: dry_hold <pkg> <x> <y> <ms>" >&2; exit 2; }
  if ! _dry_run_shown "$1"; then
    echo "ABORT: $1 isn't showing its dry-run banner ('$DRY_RUN_BANNER'); the press could type on the Mac, so nothing was sent" >&2
    exit 3
  fi
  guard "$1"
  adb shell input motionevent DOWN "$2" "$3" </dev/null
  sleep "$(awk -v ms="$4" 'BEGIN { printf "%.3f", ms / 1000 }')"
  adb shell input motionevent UP "$2" "$3" </dev/null
}

dry_drag() { # <pkg> <x1> <y1> <x2> <y2> <ms> [steps]
  [[ $# -eq 6 || $# -eq 7 ]] || { echo "dry_drag: usage: dry_drag <pkg> <x1> <y1> <x2> <y2> <ms> [steps]" >&2; exit 2; }
  if ! _dry_run_shown "$1"; then
    echo "ABORT: $1 isn't showing its dry-run banner ('$DRY_RUN_BANNER'); the drag could reach the Mac, so nothing was sent" >&2
    exit 3
  fi
  local steps="${7:-8}" i x y pause
  pause="$(awk -v ms="$6" -v n="$steps" 'BEGIN { printf "%.3f", ms / 1000 / n }')"
  guard "$1"
  adb shell input motionevent DOWN "$2" "$3" </dev/null
  for i in $(seq 1 "$steps"); do
    x=$(( $2 + ($4 - $2) * i / steps )); y=$(( $3 + ($5 - $3) * i / steps ))
    adb shell input motionevent MOVE "$x" "$y" </dev/null
    sleep "$pause"
  done
  adb shell input motionevent UP "$4" "$5" </dev/null
}
