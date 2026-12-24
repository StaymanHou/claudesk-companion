#!/usr/bin/env bash
# On-device check of the soft-keyboard bridge (M2 WP2, WP4): tapping the Keyboard & mouse mode's
# "Type here" surface opens a text input session on OUR InputConnection with the pinned EditorInfo
# flags, a real Gboard key tap reaches it as a one-character commit, and the bridge hands it to the
# HID layer as one key. Since WP4 that key would be typed on the (shared) Mac, so the run uses the
# debug app's dry run (`--ez hidDryRun true`): the HID layer logs a summary and sends nothing. The log
# never carries the typed text (`commitText(len=1, 1)`), and the check fails if it does. Keys are
# found by their accessibility labels (`uiautomator dump --windows` lists Gboard's keys by
# content-desc), never by hard-coded coordinates.
#
#   scripts/check-ime-bridge.sh <package>
#       live: one adb device, unlocked, Gboard as the keyboard, a debug build. Relaunches <package>
#       fresh in dry run (clear-task, never force-stop), taps "Type here", then Gboard's "a" key, and
#       checks logcat (tag Companion). On exit it leaves the dry run off and the debug HID service stopped (one HID service at a time). Every tap is a
#       `dry_tap` (scripts/lib-adb-guard.sh): it taps only while the app shows its dry-run banner and
#       holds focus; otherwise the run aborts with exit 3 and sends no input.
#   scripts/check-ime-bridge.sh --find <ui.xml> <package> <label>
#       prints "x y", the centre of the smallest node of <package> whose text or content-desc is
#       exactly <label> (exit 1 if none). Reused by the WP2 probe driver.
#   scripts/check-ime-bridge.sh --check-log <logcat.txt>
#       checks a saved `adb logcat -d -s 'Companion:*'` capture (self-test).
#
# Exit codes: 0 ok, 1 check failed, 2 usage / environment (no device, phone locked, no Gboard),
# 3 aborted: another window had focus.
set -uo pipefail

INPUT_TYPE=0x80001      # EditorFlags.INPUT_TYPE (pinned by EditorFlagsTest; plain text since M4 WP7)
IME_OPTIONS=0x10000001  # EditorFlags.IME_OPTIONS (learning allowed since M4 WP7: Gboard's mic needs it)
VOICE_KEY="Use voice typing"  # Gboard's mic key label when enabled (disabled: "…, Voice input not supported here")
GBOARD=com.google.android.inputmethod.latin

usage() { sed -n '2,20p' "$0" >&2; exit 2; }
[[ $# -ge 1 ]] || usage

find_node() { # <ui.xml> <package> <label>
  python3 -I - "$1" "$2" "$3" <<'PY'
import re, sys
import xml.etree.ElementTree as ET
path, pkg, label = sys.argv[1:4]
try:
    root = ET.parse(path).getroot()
except (ET.ParseError, OSError) as e:
    print(f"cannot read {path}: {e}", file=sys.stderr); sys.exit(2)
B = re.compile(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]")
best = None
for n in root.iter("node"):
    if n.get("package") != pkg or label not in (n.get("text"), n.get("content-desc")):
        continue
    m = B.search(n.get("bounds") or "")
    if not m:
        continue
    l, t, r, b = map(int, m.groups())
    area = (r - l) * (b - t)
    if area > 0 and (best is None or area < best[0]):
        best = (area, (l + r) // 2, (t + b) // 2)
if best is None:
    sys.exit(1)
print(best[1], best[2])
PY
}

check_log() { # <logcat.txt>
  python3 -I - "$1" "$INPUT_TYPE" "$IME_OPTIONS" <<'PY'
import re, sys
path, itype, iopts = sys.argv[1:4]
try:
    lines = [l for l in open(path, encoding="utf-8", errors="replace") if " Companion: " in l]
except OSError as e:
    print(f"cannot read {path}: {e}", file=sys.stderr); sys.exit(2)
fail = 0
start = next((i for i, l in enumerate(lines)
              if re.search(rf"IME session start inputType={itype} imeOptions={iopts}\s*$", l)), None)
if start is None:
    print(f"FAIL: no 'IME session start inputType={itype} imeOptions={iopts}' line"); fail = 1
    others = [l.strip() for l in lines if "IME session start" in l]
    if others:
        print(f"      saw instead: {others[0]}")
else:
    after = lines[start + 1:]
    commit = next((i for i, l in enumerate(after) if "IME commitText(len=1, 1)" in l), None)
    if commit is None:
        print("FAIL: no IME commitText(len=1, 1) after the session start"); fail = 1
    elif not any("HID dry-run: 1 items (keys=1 " in l for l in after[commit + 1:]):
        print("FAIL: the commit didn't reach the HID layer as one key (no 'HID dry-run: 1 items (keys=1')"); fail = 1
# The typed text must never reach the log (SURFACE-2026-12-09-M2-WP4-TYPED-TEXT-IN-LOGCAT).
leaks = [l.strip() for l in lines if re.search(r'IME \w+\("', l)]
if leaks:
    print(f"FAIL: typed text in the log: {leaks[0]}"); fail = 1
print(f"checked {len(lines)} Companion line(s)")
print("OK" if not fail else "check-ime-bridge: FAILED")
sys.exit(fail)
PY
}

case "$1" in
  --find) [[ $# -eq 4 ]] || usage; find_node "$2" "$3" "$4"; exit $? ;;
  --check-log) [[ $# -eq 2 ]] || usage; check_log "$2"; exit $? ;;
  -*) usage ;;
esac
[[ $# -eq 1 ]] || usage
pkg="$1"
# shellcheck source=lib-adb-guard.sh
. "$(cd "$(dirname "$0")" && pwd)/lib-adb-guard.sh"  # guard, relaunch, dry_tap

work="$(mktemp -d "${TMPDIR:-/tmp}/check-ime-bridge.XXXXXX")"
trap 'rm -rf "$work"' EXIT

dump() { # <out.xml> [--windows]
  adb shell uiautomator dump ${2:-} /sdcard/check-ime-bridge.xml </dev/null >/dev/null 2>&1
  adb pull /sdcard/check-ime-bridge.xml "$1" </dev/null >/dev/null 2>&1
  local rc=$?
  adb shell rm -f /sdcard/check-ime-bridge.xml </dev/null >/dev/null 2>&1
  return $rc
}

adb shell dumpsys window </dev/null >"$work/window.txt" 2>/dev/null || { echo "adb: no device" >&2; exit 2; }
if grep -q 'isKeyguardShowing=true' "$work/window.txt"; then
  echo "the phone is locked (secure keyguard): unlock it first" >&2; exit 2
fi
ime="$(adb shell settings get secure default_input_method </dev/null 2>/dev/null)"
grep -q "^$GBOARD/" <<<"$ime" \
  || { echo "Gboard is not the default keyboard" >&2; exit 2; }

relaunch "$pkg" --ez hidDryRun true || { echo "cannot start $pkg" >&2; exit 2; }
# However the run ends: the dry run off (it lives in the app's memory) and the debug app's HID service stopped, so the
# release app's is the only one (CLAUDE.md: one HID service at a time).
trap 'relaunch "$pkg" --ez hidDryRun false --ez hidDisconnect true >/dev/null 2>&1; rm -rf "$work"' EXIT
adb logcat -c </dev/null

target=""
for _ in 1 2 3 4 5 6 7 8; do
  # Tap nothing until the banner shows: dry_tap aborts the run without it, and a cold start or a blank dump only
  # needs another try.
  dump "$work/app.xml" && find_node "$work/app.xml" "$pkg" "$DRY_RUN_BANNER" >/dev/null || { sleep 1; continue; }
  target="$(find_node "$work/app.xml" "$pkg" "Type here")" && break
  # The app reopens in the mode it was last left in (M4): switch to Keyboard & mouse first.
  if tab="$(find_node "$work/app.xml" "$pkg" "Keyboard & mouse")"; then
    dry_tap "$pkg" $tab  # taps only while the dry-run banner shows: nothing reaches the Mac
  fi
  sleep 1
done
[[ -n "$target" ]] || { echo "FAIL: 'Type here' not on screen"; exit 1; }
dry_tap "$pkg" $target  # taps only while the dry-run banner shows: nothing reaches the Mac

key=""
for _ in 1 2 3 4 5; do
  sleep 1
  dump "$work/all.xml" --windows && key="$(find_node "$work/all.xml" "$GBOARD" "a")" && break
done
[[ -n "$key" ]] || { echo "FAIL: Gboard did not come up, or not in English (no 'a' key on screen)"; exit 1; }
# M4 WP7: Gboard offers its mic (voice typing) in this field. The label is exact only when enabled.
voice_ok=0
find_node "$work/all.xml" "$GBOARD" "$VOICE_KEY" >/dev/null && voice_ok=1
dry_tap "$pkg" $key  # taps only while the dry-run banner shows: nothing reaches the Mac
sleep 1
adb logcat -d -s 'Companion:*' </dev/null >"$work/log.txt" 2>/dev/null
rc=0
check_log "$work/log.txt" || rc=1
if [[ $voice_ok -eq 1 ]]; then echo "Gboard voice key: '$VOICE_KEY' (enabled)"; else echo "FAIL: Gboard's '$VOICE_KEY' key is missing or disabled"; rc=1; fi
exit $rc
