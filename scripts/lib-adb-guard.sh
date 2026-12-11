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
