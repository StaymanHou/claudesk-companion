#!/usr/bin/env bash
# On-device layout guard: every text-bearing or clickable node of the app lies inside the safe area
# (below the status bar / cutout, above the navigation / gesture bar, between side cutouts and bars in landscape), and the expected texts are on
# screen. A modal sheet's full-width "Close sheet" scrim is exempt (it covers the screen by design). Edge-to-edge is enforced from target SDK 36, so a control under a system bar is easy to
# ship by accident (M2 WP1).
#
#   scripts/check-ui-safe-area.sh <package> [expected-text ...]
#       live: needs one adb device, unlocked, with <package> in the foreground (start it first)
#   scripts/check-ui-safe-area.sh --from-files <ui.xml> <dumpsys-window.txt> <package> [expected-text ...]
#       offline: checks a saved `uiautomator dump` + `dumpsys window` (self-test)
#
# Exit codes: 0 ok, 1 a node outside the safe area or an expected text missing, 2 usage / environment
# (no device, phone locked, nothing dumped).
set -uo pipefail

usage() { sed -n '2,13p' "$0" >&2; exit 2; }
[[ $# -ge 1 ]] || usage

if [[ "$1" == "--from-files" ]]; then
  [[ $# -ge 4 && -f "$2" && -f "$3" ]] || usage
  ui="$2" win="$3"; shift 3
else
  work="$(mktemp -d "${TMPDIR:-/tmp}/check-ui-safe-area.XXXXXX")"
  trap 'rm -rf "$work"' EXIT
  ui="$work/ui.xml" win="$work/window.txt"
  state="$(adb get-state </dev/null 2>&1)" || {
    case "$state" in
      *"more than one"*) echo "adb: more than one device: set ANDROID_SERIAL" >&2 ;;
      *unauthorized*) echo "adb: the phone hasn't authorized this Mac" >&2 ;;
      *) echo "adb: no device" >&2 ;;
    esac
    exit 2
  }
  adb shell dumpsys window </dev/null >"$win" 2>/dev/null || { echo "adb: dumpsys window failed" >&2; exit 2; }
  if grep -q 'isKeyguardShowing=true' "$win"; then
    echo "the phone is locked (secure keyguard): unlock it and bring the app to the foreground" >&2; exit 2
  fi
  adb shell uiautomator dump /sdcard/check-ui-safe-area.xml </dev/null >/dev/null 2>&1
  adb pull /sdcard/check-ui-safe-area.xml "$ui" </dev/null >/dev/null 2>&1 || { echo "uiautomator dump failed" >&2; exit 2; }
  adb shell rm -f /sdcard/check-ui-safe-area.xml </dev/null >/dev/null 2>&1
fi

python3 -I - "$ui" "$win" "$@" <<'PY'
import re, sys
import xml.etree.ElementTree as ET

ui_path, win_path, pkg, expected = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4:]
B = re.compile(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]")

def box(s):
    m = B.search(s or "")
    return tuple(map(int, m.groups())) if m else None

try:
    root = ET.parse(ui_path).getroot()
except ET.ParseError as e:
    print(f"cannot parse {ui_path}: {e}", file=sys.stderr); sys.exit(2)
nodes = list(root.iter("node"))
if not nodes:
    print("empty UI dump", file=sys.stderr); sys.exit(2)
# The display's size comes from `dumpsys window` ("DisplayFrames w=… h=…", rotation-aware), not from the
# dump's first node: with a dialog or bottom sheet open the dump roots at that window, so its first node is
# the dialog, and a control under the navigation bar would have been checked against the wrong bottom
# (SURFACE-2026-12-11-SAFE-AREA-GUARD-DIALOG-ROOT). Old captures without the line fall back to the first node.
win_text = open(win_path).read()
frames = re.search(r"DisplayFrames w=(\d+) h=(\d+)", win_text)
if frames:
    width, height = int(frames.group(1)), int(frames.group(2))
else:
    screen = box(nodes[0].get("bounds"))
    if not screen:
        print("no display size: no DisplayFrames, and the first node has no bounds", file=sys.stderr); sys.exit(2)
    width, height = screen[2], screen[3]

# Insets: the deepest top inset (status bar, cutout) and the highest bottom one (navigation bar).
# In landscape a cutout or a button bar can be a full-height strip on the left or right.
top, bottom, left, right = 0, height, 0, width
for kind, frame in re.findall(r"type=(statusBars|displayCutout|navigationBars) frame=(\[[^]]*\]\[[^]]*\])", win_text):
    l, t, r, b = box(frame)
    if r - l <= 0 or b - t <= 0:
        continue  # an empty source: not on screen
    if t == 0 and b == height and r - l < width / 2:
        if l == 0:
            left = max(left, r)
        elif r == width:
            right = min(right, l)
    elif t == 0 and b < height / 2:
        top = max(top, b)
    elif b == height and t > height / 2:
        bottom = min(bottom, t)

fail = 0
mine = [n for n in nodes if n.get("package") == pkg]
if not mine:
    print(f"FAIL: no node of {pkg} on screen (is it in the foreground?)"); sys.exit(1)
# A modal sheet's dismiss scrim is a clickable full-width node that covers the screen behind the sheet,
# under the system bars by design (tapping anywhere outside the sheet closes it). It is not a control
# anyone aims at, so it's exempt, but only under its exact label and only when it spans the full width
# (M2 WP3 Phase 2: the Mac panel's Material 3 ModalBottomSheet).
SCRIMS = {"Close sheet"}
checked = 0
for n in mine:
    label = n.get("text") or n.get("content-desc") or ""
    # Compose's selectable and toggleable controls report clickable="false", so checkable counts as a control too.
    if not label and n.get("clickable") != "true" and n.get("checkable") != "true":
        continue  # containers legitimately span the screen edge-to-edge
    bb = box(n.get("bounds"))
    if not bb:
        print(f"malformed dump: {label or n.get('class')!r} has no bounds", file=sys.stderr); sys.exit(2)
    if n.get("content-desc") in SCRIMS and not n.get("text") and bb and bb[0] == 0 and bb[2] == width:
        continue
    checked += 1
    l, t, r, b = bb
    if t < top or b > bottom or l < left or r > right:
        print(f"FAIL: {label or n.get('class')!r} at [{l},{t}][{r},{b}] is outside the safe area x {left}-{right} y {top}-{bottom}")
        fail = 1
texts = [n.get("text") or "" for n in mine] + [n.get("content-desc") or "" for n in mine]
for want in expected:
    if not any(want in t for t in texts):
        print(f"FAIL: expected text not on screen: {want!r}"); fail = 1

print(f"checked {checked} node(s) of {pkg} against safe area x {left}-{right} y {top}-{bottom} (screen {width}x{height})")
print("OK" if not fail else "check-ui-safe-area: FAILED")
sys.exit(fail)
PY
