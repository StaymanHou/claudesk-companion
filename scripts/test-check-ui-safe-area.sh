#!/usr/bin/env bash
# Self-test for scripts/check-ui-safe-area.sh, from synthetic dumps (no device). Exit 0 = all pass.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
check="$here/check-ui-safe-area.sh"
pass=0 failn=0
scratch="$(mktemp -d "${TMPDIR:-/tmp}/check-ui-safe-area-test.XXXXXX")"
trap 'rm -rf "$scratch"' EXIT
pkg=com.example.app

# A 1080x2400 portrait phone: status bar + cutout to y 121, navigation bar from y 2337.
cat >"$scratch/win" <<'W'
      InsetsSource id=1 type=navigationBars frame=[0,2337][1080,2400] visible=true
      InsetsSource id=2 type=displayCutout frame=[0,0][1080,121] visible=true
      InsetsSource id=3 type=statusBars frame=[0,0][1080,121] visible=true
      InsetsSource id=4 type=ime frame=[0,0][0,0] visible=false
W

ui() { # <child node lines...>: a dump whose full-screen root container is the app's
  { echo "<?xml version='1.0' encoding='UTF-8' standalone='yes' ?><hierarchy rotation=\"0\">"
    echo "<node text=\"\" package=\"$pkg\" clickable=\"false\" bounds=\"[0,0][1080,2400]\">"
    printf '%s\n' "$@"
    echo "</node></hierarchy>"; } >"$scratch/ui"
}
n() { # <text> <bounds> [clickable]
  echo "<node text=\"$1\" content-desc=\"\" package=\"${pkg_override:-$pkg}\" clickable=\"${3:-false}\" bounds=\"$2\" />"
}
case_() { # <name> <want-exit> [expected-text ...]
  local name="$1" want="$2"; shift 2
  "$check" --from-files "$scratch/ui" "$scratch/win" "$pkg" "$@" >"$scratch/out" 2>&1
  local got=$?
  if [[ "$got" == "$want" ]]; then echo "ok   - $name"; pass=$((pass + 1)); else
    echo "FAIL - $name (want exit $want, got $got)"; sed 's/^/       /' "$scratch/out"; failn=$((failn + 1)); fi
}

ui "$(n 'Mode' '[391,175][757,237]')" "$(n 'Not connected' '[42,2243][1038,2305]')"
case_ "shell inside the safe area passes (full-screen root container ignored)" 0 "Mode" "Not connected"
case_ "a missing expected text fails" 1 "Trackpoint"

ui "$(n 'Mode' '[391,60][757,120]')"
case_ "text under the status bar fails" 1

ui "$(n 'Not connected' '[42,2300][1038,2360]')"
case_ "text over the navigation bar fails" 1

ui "$(n '' '[0,2340][200,2400]' true)"
case_ "an unlabelled clickable node over the navigation bar fails" 1

ui "$(n 'edge' '[0,121][1080,2337]')"
case_ "a node exactly on the safe-area edges passes" 0

pkg_override=com.android.systemui; clock="$(n 'Clock' '[0,0][200,100]')"; unset pkg_override
ui "$clock" "$(n 'Mode' '[391,175][757,237]')"
case_ "other packages' nodes are ignored" 0 "Mode"

ui
pkg=com.other.app case_ "the app absent from the dump fails" 1
pkg=com.example.app

printf 'not xml' >"$scratch/ui"
case_ "an unparseable dump is a usage error" 2
"$check" --from-files >/dev/null 2>&1; got=$?
if [[ $got == 2 ]]; then echo "ok   - usage error → exit 2"; pass=$((pass + 1)); else echo "FAIL - usage error → exit 2 (got $got)"; failn=$((failn + 1)); fi

# A modal sheet's dismiss scrim (M2 WP3 Phase 2): exempt only as a full-width "Close sheet" node.
nd() { # <content-desc> <bounds> [clickable]
  echo "<node text=\"\" content-desc=\"$1\" package=\"$pkg\" clickable=\"${3:-true}\" bounds=\"$2\" />"
}
ui "$(nd 'Close sheet' '[0,0][1080,1490]')" "$(n 'Disconnect' '[63,1800][1017,1900]' true)"
case_ "a full-width 'Close sheet' scrim under the status bar is exempt" 0 "Disconnect"
ui "$(nd 'Close sheet' '[0,0][900,1490]')"
case_ "a 'Close sheet' node that isn't full width is still checked" 1
ui "$(nd 'Dismiss' '[0,0][1080,1490]')"
case_ "another full-width clickable under the status bar still fails" 1
ui "$(n 'Close sheet' '[0,0][1080,1490]' true)"
case_ "the exemption is for the content-desc, not a visible text" 1

# Dialog- and sheet-rooted dumps (SURFACE-2026-12-11-SAFE-AREA-GUARD-DIALOG-ROOT): with a dialog or bottom
# sheet open, uiautomator's dump roots at that window, so the screen must come from dumpsys's DisplayFrames.
cp "$scratch/win" "$scratch/win-legacy"
echo "  DisplayFrames w=1080 h=2400 r=0" >>"$scratch/win"
rooted() { # <root bounds> <child node lines...>: a dump whose root is a dialog/sheet window of the app
  local root="$1"; shift
  { echo "<?xml version='1.0' encoding='UTF-8' standalone='yes' ?><hierarchy rotation=\"0\">"
    echo "<node text=\"\" package=\"$pkg\" clickable=\"false\" bounds=\"$root\">"
    printf '%s\n' "$@"
    echo "</node></hierarchy>"; } >"$scratch/ui"
}
rooted '[60,397][1020,2004]' "$(n 'Delete' '[700,1880][980,1980]' true)"
case_ "a dialog-rooted dump is checked against the display, not the dialog" 0 "Delete"
grep -q 'screen 1080x2400' "$scratch/out"; r=$?
if [[ $r == 0 ]]; then echo "ok   - the dialog-rooted run reports the display size"; pass=$((pass + 1)); else
  echo "FAIL - the dialog-rooted run reports the display size"; sed 's/^/       /' "$scratch/out"; failn=$((failn + 1)); fi
rooted '[0,1300][1080,2400]' "$(n 'Set' '[63,2340][1017,2400]' true)"
case_ "a sheet control over the navigation bar fails" 1
rooted '[0,1300][1080,2400]' "$(n 'Set' '[63,2200][1017,2300]' true)"
case_ "a sheet control above the navigation bar passes" 0 "Set"
cp "$scratch/win-legacy" "$scratch/win"

# Side insets: landscape, a cutout strip on the left and a button bar on the right.
cp "$scratch/win" "$scratch/win-portrait"
cat >"$scratch/win" <<'W'
  DisplayFrames w=2400 h=1080 r=1
      InsetsSource id=1 type=navigationBars frame=[2274,0][2400,1080] visible=true
      InsetsSource id=2 type=displayCutout frame=[0,0][121,1080] visible=true
      InsetsSource id=3 type=statusBars frame=[0,0][2400,63] visible=true
W
rooted '[0,0][2400,1080]' "$(n 'Mode' '[130,100][757,200]')"
case_ "landscape: a node between the side insets passes" 0 "Mode"
rooted '[0,0][2400,1080]' "$(n 'Mode' '[60,100][757,200]')"
case_ "landscape: a node under the left cutout fails" 1
rooted '[0,0][2400,1080]' "$(n 'Mode' '[2000,100][2300,200]')"
case_ "landscape: a node under a right-hand button bar fails" 1
cp "$scratch/win-portrait" "$scratch/win"

ui '<node text="" content-desc="" package="com.example.app" clickable="false" checkable="true" bounds="[0,2340][200,2400]" />'
case_ "an unlabelled checkable control over the navigation bar fails" 1
ui '<node text="Mode" content-desc="" package="com.example.app" clickable="true" />'
case_ "a control without bounds is a malformed dump (exit 2), not a layout failure" 2

# The live path's adb diagnosis, with a stub adb.
mkdir -p "$scratch/bin"
printf '#!/bin/sh\necho "$STUB_ERR" >&2; exit 1\n' >"$scratch/bin/adb"; chmod +x "$scratch/bin/adb"
live() { # <name> <adb error> <expected words>
  local out got
  out="$(STUB_ERR="$2" PATH="$scratch/bin:$PATH" "$check" "$pkg" 2>&1)"; got=$?
  if [[ $got == 2 && "$out" == *"$3"* ]]; then echo "ok   - $1"; pass=$((pass + 1)); else echo "FAIL - $1 (exit $got: $out)"; failn=$((failn + 1)); fi
}
live "several devices: says to set ANDROID_SERIAL" "error: more than one device/emulator" "set ANDROID_SERIAL"
live "no device: says so" "error: no devices/emulators found" "no device"

echo "$pass passed, $failn failed"
[[ $failn -eq 0 ]]
