#!/usr/bin/env bash
# Self-test for probes/m3wp3/drive-sheet.sh's offline parts (no device): its usage exits and the FLAG_SECURE
# window counter (secure_windows.py) over saved `dumpsys window` shapes. Exit 0 = all pass.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
pass=0 failn=0
scratch="$(mktemp -d "${TMPDIR:-/tmp}/test-drive-sheet.XXXXXX")"
trap 'rm -rf "$scratch"' EXIT
debug=com.claudesk.companion.debug release=com.claudesk.companion

expect() { # <name> <want> <got>
  if [[ "$2" == "$3" ]]; then echo "ok   - $1"; pass=$((pass + 1)); else
    echo "FAIL - $1 (want $2, got $3)"; failn=$((failn + 1)); fi
}
count() { python3 -I "$here/secure_windows.py" "$1" <"$scratch/win"; }
w() { # <header-tail> <fl flags>: one window block as dumpsys prints it
  printf '  Window #%s Window{%s u0 %s}:\n    mDisplayId=0 rootTaskId=1\n    mAttrs={(0,0)(fillxfill) ty=BASE_APPLICATION fmt=TRANSLUCENT\n      fl=%s\n      pfl=FORCE_DRAW_STATUS_BAR_BACKGROUND}\n    Requested w=1080 h=2400\n' \
    "$((RANDOM % 20))" "$((RANDOM))" "$1" "$2"
}

{ echo "WINDOW MANAGER WINDOWS (dumpsys window windows)"
  w "$debug" "LAYOUT_IN_SCREEN SECURE SPLIT_TOUCH"
  w "$debug/com.claudesk.companion.MainActivity" "LAYOUT_IN_SCREEN LAYOUT_INSET_DECOR SECURE HARDWARE_ACCELERATED"
  w "InputMethod" "NOT_FOCUSABLE LAYOUT_IN_SCREEN"; } >"$scratch/win"
expect "the sheet's and the activity's windows both count" 2 "$(count "$debug")"

{ w "$debug/com.claudesk.companion.MainActivity" "LAYOUT_IN_SCREEN LAYOUT_INSET_DECOR HARDWARE_ACCELERATED"
  w "$release/com.claudesk.companion.MainActivity" "LAYOUT_IN_SCREEN SECURE"; } >"$scratch/win"
expect "no SECURE on the debug app after the sheet closed" 0 "$(count "$debug")"
expect "the release package doesn't match the debug app's windows" 1 "$(count "$release")"

{ w "$release/com.claudesk.companion.MainActivity" "LAYOUT_IN_SCREEN SECURE"
  w "${debug}2/x.Main" "SECURE"; } >"$scratch/win"
expect "a longer package name sharing the prefix is not counted" 0 "$(count "$debug")"

{ w "$debug/com.claudesk.companion.MainActivity" "LAYOUT_IN_SCREEN NOT_SECURE_LOOKING_FLAG"; } >"$scratch/win"
expect "SECURE must be a whole flag" 0 "$(count "$debug")"

{ w "$debug/com.claudesk.companion.MainActivity" "LAYOUT_IN_SCREEN"
  printf '    mLastSecureFlag=SECURE (a different field)\n'; } >"$scratch/win"
expect "SECURE outside fl= doesn't count" 0 "$(count "$debug")"

bash "$here/drive-sheet.sh" >/dev/null 2>&1; expect "no arguments is a usage error" 2 $?
bash "$here/drive-sheet.sh" bogus "$debug" "$scratch/o" >/dev/null 2>&1; expect "an unknown mode is a usage error" 2 $?

echo "test-drive-sheet: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
