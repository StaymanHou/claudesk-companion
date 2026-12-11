#!/usr/bin/env bash
# Offline safety pins (no device) for every script that injects input into the phone.
#
# `adb shell input` goes to whatever window has focus, and Gboard is shared by every app
# (2026-12-09: a probe driver's keystrokes left a draft in a chat app that came to the front). So
# every non-test *.sh under scripts/ and probes/ that runs `input …` must:
#   1. source scripts/lib-adb-guard.sh and not define its own guard();
#   2. never inject text or keys (input text / keyevent / keycombination / swipe / press / roll /
#      draganddrop): only taps and touch streams on labelled nodes;
#   3. never `am force-stop` (relaunch with the lib's clear-task `relaunch`, so nothing else surfaces);
#   4. start no activity but the app's own MainActivity;
#   5. guard every `input tap` and `input motionevent DOWN`, whatever the prefix (`sh`, `adb shell`,
#      `adb -s X shell`): `guard …;` earlier on the same line as the last statement before it, or
#      `guard …` alone on the previous non-blank line. (MOVE/UP need none: Android delivers the rest
#      of a touch stream to the window that got the DOWN.)
# Rules 3 and 4 also apply to scripts/lib-adb-guard.sh itself. Full-line comments are ignored;
# anything else that reads like an input command (even in a message string) counts, on the safe side.
#
#   scripts/check-adb-input-safety.sh [root]     # root defaults to this repo
#
# Prints one `path:line: reason` per hit. Exit codes: 0 ok, 1 a pin failed, 2 usage.
set -uo pipefail

[[ $# -le 1 ]] || { sed -n '2,22p' "$0" >&2; exit 2; }
root="${1:-$(cd "$(dirname "$0")/.." && pwd)}"
[[ -d "$root/scripts" ]] || { echo "no scripts/ under $root" >&2; exit 2; }
lib="$root/scripts/lib-adb-guard.sh"

SENDS='(^|[^[:alnum:]_.-])input[[:space:]]+(tap|text|keyevent|keycombination|swipe|press|roll|motionevent|draganddrop)([[:space:]]|$)'

fail=0
hit() { echo "$1"; fail=1; }

# Non-comment lines of <file>, numbered "N:line".
code() { grep -n '' "$1" | grep -vE '^[0-9]+:[[:space:]]*#'; }

check_launch() { # <file> <rel>: rules 3 and 4
  local n l
  while IFS=: read -r n l; do hit "$2:$n: force-stops an app (use relaunch from lib-adb-guard.sh)"; done \
    < <(code "$1" | grep -E 'am[[:space:]]+force-stop')
  while IFS=: read -r n l; do hit "$2:$n: starts an activity other than com.claudesk.companion.MainActivity"; done \
    < <(code "$1" | grep -E 'am[[:space:]]+start' | grep -v 'com\.claudesk\.companion\.MainActivity')
}

[[ -f "$lib" ]] && check_launch "$lib" "scripts/lib-adb-guard.sh"

scanned=0
while IFS= read -r f; do
  code "$f" | grep -qE "$SENDS" || continue
  rel="${f#"$root"/}"
  scanned=$((scanned + 1))
  # 1. the shared guard, not a local copy
  code "$f" | grep -qE '(^[0-9]+:|[;&|][[:space:]]*)[[:space:]]*(\.|source)[[:space:]]+[^;]*lib-adb-guard\.sh' \
    || hit "$rel: sends input but doesn't source scripts/lib-adb-guard.sh"
  while IFS=: read -r n l; do hit "$rel:$n: defines its own guard() (use the one in lib-adb-guard.sh)"; done \
    < <(code "$f" | grep -E '^[0-9]+:[[:space:]]*(function[[:space:]]+)?guard[[:space:]]*\(\)')
  # 2. no text or key injection
  while IFS=: read -r n l; do hit "$rel:$n: injects text or keys (only guarded taps / touch streams are allowed)"; done \
    < <(code "$f" | grep -E '(^|[^[:alnum:]_.-])input[[:space:]]+(text|keyevent|keycombination|swipe|press|roll|draganddrop)([[:space:]]|$)')
  # 3, 4
  check_launch "$f" "$rel"
  # 5. every tap / touch-down guarded
  while IFS= read -r n; do hit "$rel:$n: a tap or touch-down not directly preceded by guard"; done < <(awk '
    /^[[:space:]]*#/ { next }
    /(^|[^[:alnum:]_.-])input[[:space:]]+(tap|motionevent[[:space:]]+DOWN)([[:space:]]|$)/ {
      line = $0
      sub(/input[[:space:]]+(tap|motionevent[[:space:]]+DOWN).*/, "", line)
      k = split(line, seg, ";")
      # the statement before it is a guard call, possibly opening a { group or after then / do / else
      ok = (k >= 2 && seg[k - 1] ~ /^[[:space:]]*((.*\{|then|do|else)[[:space:]]+)?guard([[:space:]]|$)/)
      if (!ok && prev ~ /^[[:space:]]*guard([[:space:]].*)?$/) ok = 1
      if (!ok) print NR
    }
    NF { prev = $0 }' "$f")
done < <(find "$root/scripts" "$root/probes" -type f -name '*.sh' ! -name 'test-*.sh' 2>/dev/null | sort)

echo "check-adb-input-safety: $scanned input-sending script(s) checked"
[[ $fail -eq 0 ]] && echo "OK" || echo "check-adb-input-safety: FAILED"
exit $fail
