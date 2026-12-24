#!/usr/bin/env bash
# M3 WP3 device driver: the Mac password sheet, checked on the Pixel. PHONE ONLY: nothing reaches the
# Mac and no real password is involved.
#
#   probes/m3wp3/drive-sheet.sh sheet <package> <out-dir>
#       Relaunches the debug app with `--ez hidDisconnect true --ez hidDryRun true` in one intent (its HID
#       service never starts beside the release app's; every tap is a banner-gated `dry_tap`) and checks:
#         - the Mac panel shows the dry-run banner and a "Mac password" button; the sheet opens from it
#           (the panel's dump and a screenshot are saved as mac-panel.xml / mac-panel.png);
#         - the sheet shows the banner, "Mac password", the state line "Not set", a secure field, and
#           Set and Delete both disabled (empty field, nothing stored);
#         - FLAG_SECURE: `dumpsys window` lists at least two windows of <package> with SECURE in fl= while
#           the sheet is open (the activity's and the sheet's);
#         - the safe-area guard (check-ui-safe-area.sh) passes with the sheet open;
#       then STATE-CHANGING (the debug app's own Keystore: one key generated in the free vault slot):
#         - types the dummy "aaa" with three taps on Gboard's "a" (dry_tap), and Set becomes enabled;
#         - taps Set: the system biometric prompt takes focus (`mCurrentFocus`); its window (read, never
#           tapped; saved as prompt.xml) shows the title "Save the Mac password", a Cancel, and "Verify another
#           way", behind which API 37.2 lists our "Cancel" / "Try face again"; and logcat has one
#           `vault key security=STRONGBOX perUse=true authType=BIOMETRIC_STRONG invalidateOnEnroll=true
#           unlockedDeviceRequired=true` line;
#         - relaunches the app (clear-task), which closes the sheet and its prompt: logcat has
#           `prompt result=dropped (closed)` (the launcher's callback leaves with the sheet, so no
#           library result follows);
#         - reopens the sheet: still "Not set"; `run-as` shows no vault-*.bin in no_backup/;
#         - after the sheet closes, no window of <package> keeps SECURE;
#         - no logcat line carries the typed dummy ("aaa") or a password length.
#       Ends by relaunching with the dry run off (still hidDisconnect, so no HID service), and brings the
#       release app back to the front if it had focus before.
#
# Needs one adb device (ANDROID_SERIAL honoured), unlocked, Gboard as the keyboard, the debug build with
# nothing stored. bash 3.2 compatible. Exit codes: 0 all checks passed, 1 a check failed, 2 usage /
# environment, 3 aborted by a guard (nothing was sent).
set -uo pipefail

[[ $# -eq 3 && "$1" == sheet ]] || { awk 'NR > 1 && /^#/ { print; next } NR > 1 { exit }' "$0" >&2; exit 2; }
pkg="$2" out="$3"
here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../.." && pwd)"
# shellcheck source=../../scripts/lib-adb-guard.sh
. "$root/scripts/lib-adb-guard.sh"  # guard, relaunch, dry_tap
mkdir -p "$out" || exit 2
GBOARD=com.google.android.inputmethod.latin
RELEASE=com.claudesk.companion
fails=0
ok() { echo "ok   - $1"; }
no() { echo "FAIL - $1"; fails=$((fails + 1)); }

win() { adb shell dumpsys window </dev/null 2>/dev/null; }
ui() { # fresh dump of every window → $out/ui.xml
  grep -q 'isKeyguardShowing=true' <<<"$(win)" && { echo "the phone is locked" >&2; exit 2; }
  adb shell rm -f /sdcard/drive-sheet.xml </dev/null >/dev/null 2>&1
  adb shell uiautomator dump --windows /sdcard/drive-sheet.xml </dev/null >/dev/null 2>&1
  adb pull /sdcard/drive-sheet.xml "$out/ui.xml" </dev/null >/dev/null 2>&1
}
at() { python3 -I "$root/probes/m2wp4/ui_nodes.py" "$out/ui.xml" "${2:-$pkg}" exact "$1" 2>/dev/null; }  # <label> [pkg] → "x y"
has() { at "$1" >/dev/null; }
enabled_of() { # <label> → the enabled flag of the clickable control holding <label> (Compose puts it on a child)
  python3 -I - "$out/ui.xml" "$pkg" "$1" <<'PY'
import sys, xml.etree.ElementTree as ET
path, pkg, label = sys.argv[1:4]
root = ET.parse(path).getroot()
parent = {c: p for p in root.iter() for c in p}
for n in root.iter("node"):
    if n.get("package") == pkg and label in ((n.get("text") or ""), (n.get("content-desc") or "")):
        c = n
        while c is not None and c.get("clickable") != "true":
            c = parent.get(c)
        print((c if c is not None else n).get("enabled"))
        break
else:
    print("missing")
PY
}
field_at() { # centre "x y" of the app's text field (an EditText)
  python3 -I - "$out/ui.xml" "$pkg" <<'PY'
import re, sys, xml.etree.ElementTree as ET
path, pkg = sys.argv[1:3]
for n in ET.parse(path).getroot().iter("node"):
    if n.get("package") == pkg and n.get("class") == "android.widget.EditText":
        b = list(map(int, re.findall(r"-?\d+", n.get("bounds") or "")))
        print((b[0] + b[2]) // 2, (b[1] + b[3]) // 2)
        sys.exit(0)
sys.exit(1)
PY
}
secure_windows() { # how many windows of <pkg> carry FLAG_SECURE (fl=… SECURE …)
  win | python3 -I "$here/secure_windows.py" "$pkg"
}
tap_label() { # <label>: dry_tap the smallest node named <label>, or record a FAIL and stop (no empty taps)
  local xy
  xy="$(at "$1")" || { no "'$1' is not on screen"; echo "drive-sheet: stopped ($fails check(s) failed)"; exit 1; }
  dry_tap "$pkg" $xy
}
wait_for() { # <label> <secs>: poll fresh dumps until <label> shows
  local _
  for _ in $(seq 1 $(( $2 * 2 ))); do ui; has "$1" && return 0; sleep 0.5; done
  return 1
}

log_start() { adb logcat -c </dev/null; adb logcat -s 'Companion:*' >"$out/logcat.txt" 2>/dev/null & LOGCAT=$!; sleep 0.5; }
log_stop() { kill "$LOGCAT" 2>/dev/null; wait "$LOGCAT" 2>/dev/null; }

release_had_focus=0
grep -E 'mCurrentFocus=' <<<"$(win)" | grep -F " $RELEASE/" >/dev/null && release_had_focus=1
finish() {
  log_stop
  relaunch "$pkg" --ez hidDryRun false --ez hidDisconnect true >/dev/null 2>&1
  [[ $release_had_focus -eq 1 ]] && adb shell am start -n "$RELEASE/com.claudesk.companion.MainActivity" </dev/null >/dev/null 2>&1
}
trap finish EXIT

open_sheet() {
  wait_for "$DRY_RUN_BANNER" 8 || { no "no dry-run banner within 8 s"; return 1; }
  tap_label Mac
  wait_for "Mac password" 5 || { no "the Mac panel has no 'Mac password' button"; return 1; }
  # Evidence for the operator (where the sheet opens from): the panel's dump and a screenshot. Read-only;
  # the panel isn't FLAG_SECURE, the sheet is.
  cp "$out/ui.xml" "$out/mac-panel.xml"
  adb exec-out screencap -p </dev/null >"$out/mac-panel.png" 2>/dev/null
  tap_label "Mac password"
  wait_for Delete 5 || { no "the sheet did not open (no Delete button)"; return 1; }
}

# A dummy left stored by an earlier hand check (verify-human): delete it through the sheet's own dialog so
# the run starts from "Not set". STATE-CHANGING on the debug app's own vault, and only ever in a .debug
# package: the real password lives only in the release app (M3 rule) and this never touches it.
clear_stored() {
  has "Not set" && return 0
  case "$pkg" in *.debug) ;; *) no "something is stored in $pkg and it isn't a debug package: not deleting"; exit 1 ;; esac
  tap_label Delete
  wait_for "Delete the Mac password?" 5 || { no "the Delete dialog didn't open"; exit 1; }
  # The dialog's confirm button and the sheet's button share the label "Delete": tap the one inside the
  # window that holds the dialog's title (`--windows` dumps keep each window as its own subtree).
  local xy
  xy="$(python3 -I - "$out/ui.xml" "$pkg" <<'PY'
import re, sys, xml.etree.ElementTree as ET
path, pkg = sys.argv[1:3]
root = ET.parse(path).getroot()
for win in list(root):
    texts = [(n.get("text") or "") for n in win.iter("node") if n.get("package") == pkg]
    if "Delete the Mac password?" not in texts:
        continue
    for n in win.iter("node"):
        if n.get("package") == pkg and (n.get("text") or "") == "Delete":
            b = list(map(int, re.findall(r"-?\d+", n.get("bounds") or "")))
            print((b[0] + b[2]) // 2, (b[1] + b[3]) // 2)
            sys.exit(0)
sys.exit(1)
PY
)" || { no "no Delete confirm button in the dialog"; exit 1; }
  dry_tap "$pkg" $xy
  wait_for "Not set" 5 && ok "cleared a stored dummy first (debug app): the sheet reads 'Not set'" || { no "still stored after Delete"; exit 1; }
}

log_start
relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun true || { echo "cannot start $pkg" >&2; exit 2; }
open_sheet || exit 1
ok "the Mac panel's 'Mac password' button opens the sheet"
clear_stored
missing=""
for l in "$DRY_RUN_BANNER" "Mac password" "Not set" Set Delete; do has "$l" || missing="$missing '$l'"; done
[[ -z "$missing" ]] && ok "sheet shows the banner, title, 'Not set', Set and Delete" || no "missing in the sheet:$missing"
field_at >/dev/null && ok "the sheet has a text field" || no "no text field in the sheet"
[[ "$(enabled_of Set)" == false ]] && ok "Set is disabled with the field empty" || no "Set enabled with an empty field ($(enabled_of Set))"
[[ "$(enabled_of Delete)" == false ]] && ok "Delete is disabled with nothing stored" || no "Delete enabled with nothing stored ($(enabled_of Delete))"
n="$(secure_windows)"
[[ "$n" -ge 2 ]] && ok "FLAG_SECURE on $n windows of $pkg while the sheet is open" || no "FLAG_SECURE on $n window(s) of $pkg (want >= 2)"
"$root/scripts/check-ui-safe-area.sh" "$pkg" "Mac password" >"$out/safe-area.txt" 2>&1 \
  && ok "safe area: $(tail -2 "$out/safe-area.txt" | head -1)" || { no "safe-area guard"; sed 's/^/       /' "$out/safe-area.txt"; }

# STATE-CHANGING (declared): type a dummy, tap Set → a key is made in the debug app's free vault slot.
dry_tap "$pkg" $(field_at)
key=""
for _ in 1 2 3 4 5 6; do sleep 0.5; ui; key="$(at a "$GBOARD")" && break; done
[[ -n "$key" ]] || { no "Gboard did not come up (no 'a' key)"; exit 1; }
for _ in 1 2 3; do dry_tap "$pkg" $key; done
ui
[[ "$(enabled_of Set)" == true ]] && ok "Set is enabled after typing a dummy" || no "Set still disabled after typing ($(enabled_of Set))"
tap_label Set
prompt=""
for _ in $(seq 1 12); do
  sleep 0.5
  prompt="$(grep -E 'mCurrentFocus=' <<<"$(win)")"
  grep -qi 'biometric' <<<"$prompt" && break
done
grep -qi 'biometric' <<<"$prompt" && ok "the biometric prompt took focus: ${prompt##*mCurrentFocus=}" || no "no biometric prompt in focus (${prompt##*mCurrentFocus=})"
# (M3 WP3 Phase 3) Read the prompt's own window, read-only, no tap: it offers both options (API 36.1+).
sleep 1
ui
cp "$out/ui.xml" "$out/prompt.xml"
# On API 37.2 the first screen shows the system's X (Cancel) and "Verify another way", behind which the
# prompt lists our two options; the system's biometric icon is the one-tap face retry (operator, WP3 vh2).
for opt in "Save the Mac password" "Verify another way"; do
  grep -F "text=\"$opt\"" "$out/prompt.xml" >/dev/null && ok "the prompt shows '$opt'" || no "the prompt doesn't show '$opt'"
done
grep -E '(text|content-desc)="Cancel"' "$out/prompt.xml" >/dev/null && ok "the prompt offers Cancel" || no "the prompt offers no Cancel"
grep -F 'vault key security=STRONGBOX perUse=true authType=BIOMETRIC_STRONG invalidateOnEnroll=true unlockedDeviceRequired=true' <<<"$(adb logcat -d -s 'Companion:*' </dev/null)" >/dev/null \
  && ok "logcat: the new key's line (StrongBox, per-use, strong biometric, invalidate-on-enroll, unlocked-device)" \
  || no "no 'vault key security=STRONGBOX …' line"

# Close the prompt by recreating the app (clear-task): the sheet goes away and cancels its prompt.
relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun true || no "the app did not take focus back after the prompt"
sleep 1
grep -F 'prompt result=dropped (closed)' <<<"$(adb logcat -d -s 'Companion:*' </dev/null)" >/dev/null && ok "logcat: prompt result=dropped (closed)" || no "no 'prompt result=dropped (closed)' line"
[[ "$(secure_windows)" == 0 ]] && ok "no window of $pkg keeps FLAG_SECURE after the sheet closed" || no "FLAG_SECURE left on $(secure_windows) window(s)"
open_sheet && { has "Not set" && ok "after the cancelled Set the sheet still reads 'Not set'" || no "the sheet doesn't read 'Not set' after a cancelled Set"; }
blobs="$(adb shell run-as "$pkg" ls no_backup/ </dev/null 2>&1)"; rc=$?
if [[ $rc != 0 || "$blobs" == run-as:* ]]; then no "can't list no_backup/ (run-as: ${blobs:-exit $rc})"
else grep -q 'vault-' <<<"$blobs" && no "a vault blob exists after a cancelled Set: $blobs" || ok "no vault-*.bin in no_backup/"; fi
log_stop
if grep -E 'aaa|length|len=' "$out/logcat.txt" >/dev/null; then no "logcat carries the dummy or a length:"; grep -E 'aaa|length|len=' "$out/logcat.txt"; else ok "logcat carries no dummy characters or length"; fi
LOGCAT=""

echo "drive-sheet: $([[ $fails -eq 0 ]] && echo OK || echo "$fails check(s) failed")"
[[ $fails -eq 0 ]]
