#!/usr/bin/env bash
# M2 WP5 device driver: the pointer pad (trackpad, Left/Right click), checked on the Pixel.
#
#   probes/m2wp5/drive-pointer.sh dry <package> <out-dir>
#       PHONE ONLY. Relaunches the debug app in its dry run (`--ez hidDryRun true`: nothing reaches the
#       Mac; every touch on the pad is a `dry_tap` / `dry_hold` / `dry_drag`, which refuse unless the app
#       shows its dry-run banner) and checks, from a logcat stream and UI dumps:
#         - the pad shows with the keyboard down: Trackpad, Left click, Right click, Type here (no
#           Trackpoint, no scroll strip);
#         - an 80 dp one-finger move → one `HID dry-run: pointer gesture` line, motion 100–340 counts;
#         - a resting finger (1 s) and a tap on the pad → no gesture line at all (they send nothing);
#         - a Left click tap → one gesture of 2 reports, 1 with buttons (press, then buttons-up);
#         - a Right click tap → the same.
#         - (WP6) a Left hold whose thumb slides off the button onto the pad (a 2.4 s `dry_drag`) keeps
#           the press until the lift: exactly one gesture, 2 reports, 1 with buttons, no motion (the pad
#           never sees that finger), and its logged length ms >= 2000 (an early release reads ~500).
#       Two-finger scroll can't be driven (adb `input` is one finger): unit tests and the Mac check cover it.
#       Ends by relaunching with the dry run off.
#   probes/m2wp5/drive-pointer.sh disabled <package> <out-dir>
#       PHONE ONLY, no taps at all. Dry run off, link up: the pad is enabled. Then the debug extra
#       `--ez hidDisconnect true` (the Mac panel's Disconnect) and a fresh dump: Trackpad, Left click and
#       Right click are enabled=false. Then `--ez hidDisconnect false` (Connect) and it waits for
#       "Connected to the Mac" again.
#   probes/m2wp5/drive-pointer.sh speed <package> <out-dir>
#       PHONE ONLY, dry run. STATE-CHANGING on the app's own DataStore (the pointer speed): it
#       ends at the default, 1.00×, whatever it was before, also when the run stops early. Opens the Speed panel, sets the slider to its minimum and then its maximum (a dry_drag
#       to each end of the slider), repeats the same 80 dp move after each, and checks the maximum
#       moves more. Relaunches the app and checks the panel still reads the maximum (persisted), then
#       taps "Default speed" and checks "1.00×".
#   MAC_GREENLIGHT=1 probes/m2wp5/drive-pointer.sh mac <package> <out-dir>
#       MOVES THE MAC'S POINTER (the operator's greenlight, ~1 min). No clicks or keys. Opens a scratch
#       TextEdit document (lib-mac-focus.sh) so the guard has a known front window. Reads the pointer
#       position (read-only), makes a 120 dp one-finger move on the trackpad with `hid_move`, and
#       samples `ioreg` during it. Checks the pointer moved and that the phone shows on the Mac as a
#       Bluetooth HID device (vendor 0x00E0) with the mouse usage pair (1,2). Closes the scratch
#       document unsaved.
#
# Needs one adb device (ANDROID_SERIAL honoured), unlocked, the debug build; `disabled` and `mac` need
# the link up. bash 3.2 compatible. Exit codes: 0 all checks passed, 1 a check failed, 2 usage /
# environment, 3 aborted by a guard (nothing was sent), 4 no MAC_GREENLIGHT.
set -uo pipefail

[[ $# -eq 3 ]] || { awk 'NR > 1 && /^#/ { print; next } NR > 1 { exit }' "$0" >&2; exit 2; }  # the whole header
mode="$1" pkg="$2" out="$3"
here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../.." && pwd)"
# shellcheck source=../../scripts/lib-mac-focus.sh
. "$root/scripts/lib-mac-focus.sh"  # guard, relaunch, dry_tap, dry_drag (lib-adb-guard.sh) + hid_move, mac_*
mkdir -p "$out" || exit 2
fails=0
ok() { echo "ok   - $1"; }
no() { echo "FAIL - $1"; fails=$((fails + 1)); }

ui() { # fresh dump of every window → $out/ui.xml
  local w
  w="$(adb shell dumpsys window </dev/null 2>/dev/null)"
  grep -q 'isKeyguardShowing=true' <<<"$w" && { echo "the phone is locked" >&2; exit 2; }
  adb shell rm -f /sdcard/drive-pointer.xml </dev/null >/dev/null 2>&1
  adb shell uiautomator dump --windows /sdcard/drive-pointer.xml </dev/null >/dev/null 2>&1
  adb pull /sdcard/drive-pointer.xml "$out/ui.xml" </dev/null >/dev/null 2>&1
}
at() { python3 -I "$root/probes/m2wp4/ui_nodes.py" "$out/ui.xml" "$pkg" exact "$1" 2>/dev/null; }  # <label> → "x y"
has() { at "$1" >/dev/null; }
box() { # <label> → "x1 y1 x2 y2" of the smallest node named <label>
  python3 -I - "$out/ui.xml" "$pkg" "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
path, pkg, label = sys.argv[1:4]
best = None
for n in ET.parse(path).getroot().iter("node"):
    if n.get("package") != pkg or label not in ((n.get("text") or ""), (n.get("content-desc") or "")):
        continue
    b = tuple(map(int, re.findall(r"-?\d+", n.get("bounds") or "")))
    if len(b) == 4 and (b[2] - b[0]) * (b[3] - b[1]) > 0 and (best is None or (b[2] - b[0]) * (b[3] - b[1]) < best[0]):
        best = ((b[2] - b[0]) * (b[3] - b[1]), b)
if best is None:
    sys.exit(1)
print(*best[1])
PY
}
enabled_of() { # <label> → "true"/"false": the enabled flag of the smallest node named <label>
  python3 -I - "$out/ui.xml" "$pkg" "$1" <<'PY'
import sys, xml.etree.ElementTree as ET
path, pkg, label = sys.argv[1:4]
hits = [n for n in ET.parse(path).getroot().iter("node") if n.get("package") == pkg and label in ((n.get("text") or ""), (n.get("content-desc") or ""))]
print(hits[-1].get("enabled") if hits else "missing")
PY
}

log_start() { adb logcat -c </dev/null; adb logcat -s 'Companion:*' >"$out/logcat.txt" 2>/dev/null & LOGCAT=$!; sleep 0.5; }
log_stop() { kill "$LOGCAT" 2>/dev/null; wait "$LOGCAT" 2>/dev/null; }
mark() { log_mark; }
since() { log_since "$1"; }
gesture_line() { # <mark> <secs>: the first pointer-gesture summary since <mark>
  local _ l
  for _ in $(seq 1 $(( $2 * 4 ))); do
    l="$(grep -m1 -F 'HID dry-run: pointer gesture' <<<"$(since "$1")")"
    [[ -n "$l" ]] && { echo "${l#*HID dry-run: pointer gesture }"; return 0; }
    sleep 0.25
  done
  return 1
}
dp() { # <dp> → px on this phone
  local dpi
  dpi="$(adb shell wm density </dev/null | awk -F': ' '/density/ { d = $2 } END { print d + 0 }')"
  echo $(( $1 * dpi / 160 ))
}
field() { sed -nE "s/.*$1=([0-9]+).*/\\1/p" <<<"$2"; }  # <name> <summary>

dry() {
  trap 'log_stop; relaunch "$pkg" --ez hidDryRun false >/dev/null 2>&1' EXIT
  log_start
  relaunch "$pkg" --ez hidDryRun true || { echo "cannot start $pkg" >&2; exit 2; }
  local _ l n b x1 y1 x2 y2 cx cy dx m motion
  for _ in $(seq 1 16); do sleep 0.5; ui; has "Dry run — nothing reaches the Mac" && break; done
  has "Dry run — nothing reaches the Mac" || { no "no dry-run banner within 8 s of the relaunch"; return; }
  local missing=""
  for l in Trackpad "Left click" "Right click" "Type here"; do has "$l" || missing="$missing '$l'"; done
  [[ -z "$missing" ]] && ok "pad shown with the keyboard down (Trackpad, Left/Right click, Type here)" || { no "missing on screen:$missing"; return; }
  has Trackpoint && no "the old Trackpoint is still on screen"
  has Scroll && no "the old scroll strip is still on screen"

  dx="$(dp 80)"  # an 80 dp finger move
  b="$(box Trackpad)" || { no "no Trackpad bounds in the dump"; return; }
  read -r x1 y1 x2 y2 <<<"$b"; cx=$(( (x1 + x2) / 2 )); cy=$(( (y1 + y2) / 2 ))
  m=$(mark); dry_drag "$pkg" $(( cx - dx / 2 )) "$cy" $(( cx + dx / 2 )) "$cy" 800 12
  if l="$(gesture_line "$m" 5)"; then
    motion="$(field motion "$l")"
    # 80 dp × 2 counts/dp × a gain of 1–2 (adb's MOVEs are slow, so mostly 1×), less the 3 dp slop.
    if [[ "$motion" -ge 100 && "$motion" -le 340 ]]; then ok "80 dp finger move → motion $motion counts ($l)"; else no "80 dp finger move → motion $motion, want 100–340 ($l)"; fi
  else
    no "finger move: no pointer-gesture line"
  fi

  m=$(mark); dry_hold "$pkg" "$cx" "$cy" 1000
  if l="$(gesture_line "$m" 2)"; then no "a resting finger moved the pointer ($l)"; else ok "a resting finger (1 s) sends nothing"; fi
  m=$(mark); dry_tap "$pkg" "$cx" "$cy"
  if l="$(gesture_line "$m" 2)"; then no "a tap on the pad sent something ($l)"; else ok "a tap on the pad sends nothing"; fi

  for b in "Left click" "Right click"; do
    m=$(mark); dry_tap "$pkg" $(at "$b")
    if l="$(gesture_line "$m" 5)"; then
      if [[ "${l%% reports*}" == 2 && "$(field buttons "$l")" == 1 ]]; then ok "$b tap → press + buttons-up ($l)"; else no "$b tap → $l (want 2 reports, buttons=1)"; fi
    else
      no "$b tap: no pointer-gesture line"
    fi
  done
  slide_off "$cy"
  grep -q 'HID input refused\|HID pointer refused' <<<"$(adb logcat -d -s 'Companion:*' </dev/null)" && no "logcat shows refused input in the dry run"
}

slide_off() { # <pad-centre-y>: a Left hold that slides off the button onto the pad keeps the press until the lift
  local x1 y1 x2 y2 lx ly m l n held b
  # Capture first: `read <<<"$(box …)"` always succeeds (a here-string gives read a line), so a missing node
  # would become a touch stream from (0,0) instead of a failure.
  b="$(box "Left click")" || { no "slide-off: no Left click on screen"; return; }
  read -r x1 y1 x2 y2 <<<"$b"
  lx=$(( (x1 + x2) / 2 )); ly=$(( (y1 + y2) / 2 ))
  # A 2.4 s drag (12 steps; adb's per-call overhead makes it longer) from the button's centre to the pad's
  # centre: the finger leaves the button within the first ~0.5 s and stays down on the pad until the lift.
  # The sink logs the gesture's length (open → close = press → lift) as ms=: a hold that ended when the
  # finger left the button would read ~500, one that lasts to the lift reads >= the drag's 2400 ms.
  m=$(mark); dry_drag "$pkg" "$lx" "$ly" "$lx" "$1" 2400 12
  if l="$(gesture_line "$m" 3)"; then
    n="$(grep -c -F 'HID dry-run: pointer gesture' <<<"$(since "$m")")"
    held="$(field ms "$l")"
    if [[ "$n" == 1 && "${l%% reports*}" == 2 && "$(field buttons "$l")" == 1 && "$(field motion "$l")" == 0 && "${held:-0}" -ge 2000 ]]; then
      ok "slide-off: the press lasted to the lift, ${held} ms ($l)"
    else
      no "slide-off: $n gesture line(s), first $l (want 1: 2 reports, buttons=1, motion=0, ms >= 2000)"
    fi
  else
    no "slide-off: no pointer-gesture line after the lift"
  fi
}

disabled() {
  local _ l bad=""
  trap 'relaunch "$pkg" --ez hidDisconnect false >/dev/null 2>&1' EXIT
  relaunch "$pkg" --ez hidDryRun false || { echo "cannot start $pkg" >&2; exit 2; }
  for _ in $(seq 1 12); do sleep 0.5; ui; has "Connected to the Mac" && break; done
  has "Connected to the Mac" || { no "the link isn't up (strip doesn't read 'Connected to the Mac')"; return; }
  for l in Trackpad "Left click" "Right click"; do [[ "$(enabled_of "$l")" == true ]] || bad="$bad '$l'=$(enabled_of "$l")"; done
  [[ -z "$bad" ]] && ok "link up: the pad is enabled" || no "link up, but not enabled:$bad"
  bad=""
  relaunch "$pkg" --ez hidDisconnect true || { echo "cannot start $pkg" >&2; exit 2; }
  sleep 1.5; ui
  for l in Trackpad "Left click" "Right click"; do [[ "$(enabled_of "$l")" == false ]] || bad="$bad '$l'=$(enabled_of "$l")"; done
  [[ -z "$bad" ]] && ok "after Disconnect: Trackpad and Left/Right click are disabled" || no "after Disconnect, not disabled:$bad"
  relaunch "$pkg" --ez hidDisconnect false || { echo "cannot start $pkg" >&2; exit 2; }
  for _ in $(seq 1 20); do sleep 0.5; ui; has "Connected to the Mac" && break; done
  has "Connected to the Mac" && ok "Connect: the link is back up" || no "the link didn't come back within 10 s of Connect"
}

move80() { # <mark-var>: an 80 dp move across the trackpad's centre (dry run); prints the gesture's motion
  local dx x1 y1 x2 y2 cx cy m l b
  dx="$(dp 80)"
  ui; b="$(box Trackpad)" || return 1
  read -r x1 y1 x2 y2 <<<"$b"; cx=$(( (x1 + x2) / 2 )); cy=$(( (y1 + y2) / 2 ))
  m=$(mark); dry_drag "$pkg" $(( cx - dx / 2 )) "$cy" $(( cx + dx / 2 )) "$cy" 800 12
  l="$(gesture_line "$m" 5)" || return 1
  field motion "$l"
}

speed_to() { # <min|max>: open the Speed panel and tap that end of the slider
  local x1 y1 x2 y2 _ b
  ui; has Speed || { no "no Speed key on screen"; return 1; }
  dry_tap "$pkg" $(at Speed)
  for _ in 1 2 3 4 5 6; do sleep 0.5; ui; has "Pointer speed slider" && break; done
  b="$(box "Pointer speed slider")" || { no "the Speed panel has no slider"; return 1; }
  read -r x1 y1 x2 y2 <<<"$b"
  # A drag to that end (a plain tap on the track doesn't move this slider inside the sheet).
  if [[ "$1" == min ]]; then
    dry_drag "$pkg" $(( (x1 + x2) / 2 )) $(( (y1 + y2) / 2 )) $(( x1 + 4 )) $(( (y1 + y2) / 2 )) 400 6
  else
    dry_drag "$pkg" $(( (x1 + x2) / 2 )) $(( (y1 + y2) / 2 )) $(( x2 - 4 )) $(( (y1 + y2) / 2 )) 400 6
  fi
  sleep 0.8
}

speed_default() { # the EXIT trap's: a run that stopped early must not leave the trackpad at 0.25× or 4×
  [[ "${speed_dirty:-0}" == 1 ]] || return 0
  relaunch "$pkg" --ez hidDryRun true >/dev/null; sleep 2; ui
  has "Pointer speed slider" || { dry_tap "$pkg" $(at Speed); sleep 1; ui; }
  dry_tap "$pkg" $(at "Default speed"); sleep 0.8; ui
  has "1.00×" || echo "WARNING: the debug app's pointer speed was not put back to 1.00× (Speed → Default speed)" >&2
}

speedrun() {
  trap '(speed_default); log_stop; relaunch "$pkg" --ez hidDryRun false >/dev/null 2>&1' EXIT
  log_start
  local slow fast _ want
  relaunch "$pkg" --ez hidDryRun true || { echo "cannot start $pkg" >&2; exit 2; }
  for _ in $(seq 1 16); do sleep 0.5; ui; has "Dry run — nothing reaches the Mac" && break; done
  has "Dry run — nothing reaches the Mac" || { no "no dry-run banner"; return; }
  speed_dirty=1
  speed_to min || return; ui
  has "0.25×" && ok "slider minimum → 0.25×" || no "slider minimum doesn't read 0.25×"
  relaunch "$pkg" --ez hidDryRun true >/dev/null; sleep 2
  slow="$(move80)" || { no "no gesture at minimum speed"; return; }
  speed_to max || return; ui
  want="$(python3 -I -c 'print("%.2f×" % 4)')"
  has "$want" && ok "slider maximum → $want" || no "slider maximum doesn't read $want"
  relaunch "$pkg" --ez hidDryRun true >/dev/null; sleep 2
  fast="$(move80)" || { no "no gesture at maximum speed"; return; }
  if [[ "$fast" -gt $(( slow * 4 )) ]]; then ok "same 80 dp move: motion $slow at 0.25× → $fast at 4×"; else no "speed barely changed the motion: $slow → $fast"; fi
  # Persisted across a relaunch, then back to the default.
  dry_tap "$pkg" $(at Speed)
  for _ in 1 2 3 4 5 6; do sleep 0.5; ui; has "Pointer speed slider" && break; done
  has "$want" && ok "after a relaunch the panel still reads $want (saved)" || no "the speed wasn't saved across a relaunch"
  dry_tap "$pkg" $(at "Default speed"); sleep 0.8; ui
  has "1.00×" && speed_dirty=0
  [[ $speed_dirty == 0 ]] && ok "Default speed → 1.00×" || no "Default speed didn't reset to 1.00×"
}

mouse_at() { osascript -l JavaScript -e 'ObjC.import("AppKit"); var p = $.NSEvent.mouseLocation; Math.round(p.x) + " " + Math.round(p.y)' 2>/dev/null; }

screen_w() { osascript -l JavaScript -e 'ObjC.import("AppKit"); Math.round($.NSScreen.mainScreen.frame.size.width)' 2>/dev/null; }

macrun() {
  local before after dx x1 y1 x2 y2 cx cy probe from to sw b
  # The greenlight first, before any trap or Mac/phone call: without it nothing at all happens
  # (a trap set earlier would run `tell application "TextEdit"` on exit and start TextEdit).
  _mac_greenlit
  trap 'osascript -e "tell application \"TextEdit\" to close (every document whose name starts with \"m2wp5-\") saving no" >/dev/null 2>&1' EXIT
  relaunch "$pkg" --ez hidDryRun false || { echo "cannot start $pkg" >&2; exit 2; }
  sleep 1.5; ui
  has "Connected to the Mac" || { no "the link isn't up (strip doesn't read 'Connected to the Mac')"; return; }
  has Trackpad || { no "no Trackpad on screen (is the keyboard up?)"; return; }
  dx="$(dp 120)"
  b="$(box Trackpad)" || { no "no Trackpad bounds in the dump"; return; }
  read -r x1 y1 x2 y2 <<<"$b"; cx=$(( (x1 + x2) / 2 )); cy=$(( (y1 + y2) / 2 ))
  mac_focus_scratch "$root/tmp/m2wp5-pointer.txt" || { no "scratch TextEdit document didn't come to the front"; return; }
  before="$(mouse_at)"
  # Move toward the middle of the screen, so a pointer parked at an edge still visibly moves.
  sw="$(screen_w)"; from=$(( cx - dx / 2 )); to=$(( cx + dx / 2 ))
  if [[ -n "$sw" && -n "$before" && "${before%% *}" -gt $(( sw / 2 )) ]]; then from=$(( cx + dx / 2 )); to=$(( cx - dx / 2 )); fi
  ( for _ in 1 2 3 4 5 6; do ioreg -a -r -c IOHIDDevice; sleep 0.3; done >"$out/ioreg.xml" ) &
  probe=$!
  hid_move "$pkg" "$from" "$cy" "$to" "$cy" 1200 12
  wait "$probe"
  after="$(mouse_at)"
  if [[ -n "$before" && -n "$after" && "$before" != "$after" ]]; then ok "the Mac pointer moved: ($before) → ($after)"; else no "the Mac pointer didn't move: ($before) → ($after)"; fi
  if python3 -I - "$out/ioreg.xml" <<'PY'
import plistlib, sys
raw = open(sys.argv[1], "rb").read()
found = False
for chunk in raw.split(b"<?xml")[1:]:
    try:
        devs = plistlib.loads(b"<?xml" + chunk)
    except Exception:
        continue
    for d in devs if isinstance(devs, list) else [devs]:
        if d.get("Transport") == "Bluetooth" and d.get("VendorID") == 0xE0:
            pairs = {(p.get("DeviceUsagePage"), p.get("DeviceUsage")) for p in d.get("DeviceUsagePairs", [])}
            if (1, 2) in pairs:
                found = True
sys.exit(0 if found else 1)
PY
  then ok "ioreg during the move: a Bluetooth HID device, vendor 0x00E0, with mouse usage (1,2)"; else no "ioreg during the move: no Bluetooth vendor-0x00E0 device with usage (1,2) (see $out/ioreg.xml)"; fi
}

case "$mode" in
  dry) dry ;;
  disabled) disabled ;;
  speed) speedrun ;;
  mac) macrun ;;
  *) sed -n '2,36p' "$0" >&2; exit 2 ;;
esac
echo "drive-pointer $mode: $fails failure(s)"
[[ $fails -eq 0 ]]
