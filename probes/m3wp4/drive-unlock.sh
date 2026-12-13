#!/usr/bin/env bash
# M3 WP4 device driver: the Unlock key in Keyboard & mouse mode, checked on the Pixel. PHONE ONLY: every tap
# is a banner-gated `dry_tap`, nothing reaches the Mac, and no real password is involved (the debug app holds
# a dummy the operator set). The agent never passes a biometric.
#
#   probes/m3wp4/drive-unlock.sh keys <package> <out-dir>
#       Needs a dummy stored in the debug app (Mac panel → Mac password). Relaunches it in the dry run and
#       checks:
#         - "Unlock" sits next to "Launch Claudesk" (same row);
#         - with the link down (`--ez hidDisconnect true`) and a password stored, Unlock is disabled;
#         - the safe-area guard (check-ui-safe-area.sh) passes on Keyboard & mouse mode;
#         - with the link up (`--ez hidDisconnect false`; the debug HID service connects, the dry run sends
#           nothing) Unlock becomes enabled, and no prompt opens by itself for 5 s after that (no
#           `prompt result=` line, nothing biometric in focus);
#         - the key doesn't offer "⏎ Log in" when nothing was typed;
#         - a tap on Unlock opens the system biometric prompt (read, never tapped; saved as prompt.xml) with
#           "Unlock the Mac" and "Types your Mac password. No Enter."; relaunching the app closes it:
#           `prompt result=dropped (closed)`, and no secret was sent.
#       The dummy stays stored.
#   probes/m3wp4/drive-unlock.sh empty <package> <out-dir>
#       STATE-CHANGING (the debug app's own vault): deletes the dummy through the sheet's Delete dialog, then
#       checks that a tap on Unlock with nothing stored opens the Mac password sheet ("Not set") with no prompt.
#   probes/m3wp4/drive-unlock.sh capture <package> <out-dir>
#       The operator's dry-run unlock. Needs a dummy stored. Relaunches the debug app in the dry run with the
#       link up, waits for Unlock to be enabled, then waits (up to 120 s) while the OPERATOR taps Unlock and
#       passes a fingerprint or face. Checks: exactly one `HID dry-run: secret: N keys` line, a
#       `prompt result=authenticated` line, the strip reads "Password typed (N characters)…", and no logcat
#       line carries a length or, when the operator passes it as DUMMY=<dummy>, the dummy itself. Then the key
#       reads "⏎ Log in": the script taps it (dry_tap, still the dry run) and checks one Return was sent
#       (`HID dry-run: 1 items (keys=1 …)`) and the key reads "Unlock" again. Its only tap is that one. If the
#       operator taps "⏎ Log in" first, the same one-Return check runs on their tap instead.
#
# Both modes end by relaunching the debug app with the dry run off and its HID service stopped (hidDisconnect),
# and bring the release app back to the front if it had focus before. Needs one adb device (ANDROID_SERIAL
# honoured), unlocked, the release app not running (one HID service at a time). bash 3.2 compatible. Exit codes:
# 0 all checks passed, 1 a check failed, 2 usage / environment, 3 aborted by a guard (nothing was sent).
set -uo pipefail

[[ $# -eq 3 && ( "$1" == keys || "$1" == capture || "$1" == empty ) ]] || { awk 'NR > 1 && /^#/ { print; next } NR > 1 { exit }' "$0" >&2; exit 2; }
mode="$1" pkg="$2" out="$3"
here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../.." && pwd)"
# shellcheck source=../../scripts/lib-adb-guard.sh
. "$root/scripts/lib-adb-guard.sh"  # guard, relaunch, dry_tap
mkdir -p "$out" || exit 2
RELEASE=com.claudesk.companion
fails=0
ok() { echo "ok   - $1"; }
no() { echo "FAIL - $1"; fails=$((fails + 1)); }

win() { adb shell dumpsys window </dev/null 2>/dev/null; }
ui() { # fresh dump of every window → $out/ui.xml
  grep -q 'isKeyguardShowing=true' <<<"$(win)" && { echo "the phone is locked" >&2; exit 2; }
  adb shell rm -f /sdcard/drive-unlock.xml </dev/null >/dev/null 2>&1
  adb shell uiautomator dump --windows /sdcard/drive-unlock.xml </dev/null >/dev/null 2>&1
  adb pull /sdcard/drive-unlock.xml "$out/ui.xml" </dev/null >/dev/null 2>&1
}
at() { python3 -I "$root/probes/m2wp4/ui_nodes.py" "$out/ui.xml" "${2:-$pkg}" exact "$1" 2>/dev/null; }  # <label> [pkg] → "x y"
has() { at "$1" >/dev/null; }
control() { # <label> → "enabled top bottom" of the clickable control holding <label> (Compose puts it on a child)
  python3 -I - "$out/ui.xml" "$pkg" "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
path, pkg, label = sys.argv[1:4]
root = ET.parse(path).getroot()
parent = {c: p for p in root.iter() for c in p}
for n in root.iter("node"):
    if n.get("package") == pkg and label == (n.get("text") or ""):
        c = n
        while c is not None and c.get("clickable") != "true":
            c = parent.get(c)
        c = c if c is not None else n
        b = list(map(int, re.findall(r"-?\d+", c.get("bounds") or "")))
        print(c.get("enabled"), b[1], b[3])
        sys.exit(0)
print("missing 0 0")
PY
}
enabled_of() { local e _t _b; read -r e _t _b <<<"$(control "$1")"; echo "$e"; }
tap_label() { # <label>: dry_tap the node named <label>, or record a FAIL and stop (no empty taps)
  local xy
  xy="$(at "$1")" || { no "'$1' is not on screen"; echo "drive-unlock: stopped ($fails check(s) failed)"; exit 1; }
  dry_tap "$pkg" $xy
}
wait_for() { # <label> <secs>: poll fresh dumps until <label> shows
  local _
  for _ in $(seq 1 $(( $2 * 2 ))); do ui; has "$1" && return 0; sleep 0.5; done
  return 1
}
wait_enabled() { # <label> <secs>
  local _
  for _ in $(seq 1 "$2"); do ui; [[ "$(enabled_of "$1")" == true ]] && return 0; sleep 1; done
  return 1
}
focus() { grep -E 'mCurrentFocus=' <<<"$(win)"; }
stored() { grep -q 'vault-' <<<"$(adb shell run-as "$pkg" ls no_backup/ </dev/null 2>&1)"; }

log_start() { adb logcat -c </dev/null; adb logcat -s 'Companion:*' >"$out/logcat.txt" 2>/dev/null & LOGCAT=$!; sleep 0.5; }
log_stop() { [[ -n "${LOGCAT:-}" ]] && { kill "$LOGCAT" 2>/dev/null; wait "$LOGCAT" 2>/dev/null; }; LOGCAT=""; }
# Waits read the phone's buffer (`logcat -d`), not the streamed file: `adb logcat >file` can hold a few quiet
# lines unflushed until it is stopped (M3 WP4 verify-human: a capture missed its one secret line that way).
# log_start clears the buffer, and these runs last minutes, well inside it. The streamed file is the record.
dump() { adb logcat -d -s 'Companion:*' </dev/null 2>/dev/null; }
mark() { dump | wc -l | tr -d ' '; }
since() { dump | tail -n "+$(( $1 + 1 ))"; }

case "$pkg" in *.debug) ;; *) echo "drive-unlock runs on the debug app only (the release app holds the real password)" >&2; exit 2 ;; esac
release_had_focus=0
grep -F " $RELEASE/" <<<"$(focus)" >/dev/null && release_had_focus=1
finish() {
  log_stop
  relaunch "$pkg" --ez hidDryRun false --ez hidDisconnect true >/dev/null 2>&1
  [[ $release_had_focus -eq 1 ]] && adb shell am start -n "$RELEASE/com.claudesk.companion.MainActivity" </dev/null >/dev/null 2>&1
}
trap finish EXIT

start_app() { # <hidDisconnect true|false>: relaunch in the dry run and wait for the banner and the Unlock key
  relaunch "$pkg" --ez hidDisconnect "$1" --ez hidDryRun true || { echo "cannot start $pkg" >&2; exit 2; }
  wait_for "$DRY_RUN_BANNER" 8 || { no "no dry-run banner within 8 s"; exit 1; }
  wait_for Unlock 5 || { no "no 'Unlock' key in Keyboard & mouse mode"; exit 1; }
}

if [[ "$mode" != empty ]]; then
  stored || { echo "no dummy stored in $pkg: set one first (Mac panel → Mac password)" >&2; exit 2; }
fi
log_start

if [[ "$mode" == capture ]]; then
  start_app false
  wait_enabled Unlock 20 || { no "Unlock never became enabled (is the link up?)"; exit 1; }
  ok "Unlock is enabled (link up, dry run)"
  echo ">>> Now tap Unlock on the phone and pass a fingerprint or face. Waiting up to 120 s…"
  m=$(mark) got=""
  for _ in $(seq 1 240); do
    got="$(grep -F 'HID dry-run: secret:' <<<"$(since "$m")")" && break
    sleep 0.5
  done
  [[ -n "$got" ]] || { no "no 'HID dry-run: secret:' line within 120 s"; exit 1; }
  sleep 1.5
  n="$(grep -cF 'HID dry-run: secret:' <<<"$(since "$m")")"
  [[ "$n" -eq 1 ]] && ok "exactly one line: ${got##*Companion: }" || no "$n secret lines, want 1"
  grep -F 'prompt result=authenticated' <<<"$(since "$m")" >/dev/null && ok "logcat: prompt result=authenticated" || no "no 'prompt result=authenticated' line"
  keys="$(sed -nE 's/.*secret: ([0-9]+) keys.*/\1/p' <<<"$got" | head -1)"
  ui
  has "Password typed ($keys characters). Press ⏎ to log in." && ok "the strip reads 'Password typed ($keys characters). Press ⏎ to log in.'" \
    || no "the strip doesn't read 'Password typed ($keys characters)…'"
  if [[ -n "${DUMMY:-}" && "$keys" != "${#DUMMY}" ]]; then no "the line counts $keys keys, the dummy has ${#DUMMY}"; fi
  # The operator may tap "⏎ Log in" themselves before this dump (M3 WP4 verify-human): then exactly one
  # Return already follows the secret line, and the key reads "Unlock" again.
  ret='HID dry-run: 1 items (keys=1 chords=0 waits=0 pointers=0)'
  if [[ "$(grep -cF "$ret" <<<"$(since "$m")")" -eq 1 ]] && has Unlock; then
    ok "the operator tapped '⏎ Log in': one Return (dry run), and the key reads 'Unlock' again"
  elif has "⏎ Log in" && [[ "$(enabled_of "⏎ Log in")" == true ]]; then
    ok "the key now offers '⏎ Log in'"
    m=$(mark)
    tap_label "⏎ Log in"
    sleep 1.5
    n="$(grep -cF "$ret" <<<"$(since "$m")")"
    [[ "$n" -eq 1 ]] && ok "a tap on '⏎ Log in' sends one Return (dry run)" || no "'⏎ Log in' sent $n key lines, want 1"
    ui
    has Unlock && ok "the key reads 'Unlock' again after the tap" || no "the key didn't go back to 'Unlock'"
  else
    no "the key doesn't offer '⏎ Log in' after a typed password"
  fi
  log_stop
  if grep -E 'length|len=' "$out/logcat.txt" >/dev/null; then no "logcat carries a length"; else ok "logcat carries no length"; fi
  if [[ -n "${DUMMY:-}" ]]; then
    grep -F -- "$DUMMY" "$out/logcat.txt" >/dev/null && no "logcat carries the dummy" || ok "logcat carries no dummy characters"
  fi
  echo "drive-unlock capture: $([[ $fails -eq 0 ]] && echo OK || echo "$fails check(s) failed")"
  [[ $fails -eq 0 ]]
  exit
fi

# ------------------------------------------------------------------ empty: Unlock with nothing stored
if [[ "$mode" == empty ]]; then
  start_app false
  if stored; then
    tap_label Mac
    wait_for "Mac password" 5 || { no "the Mac panel has no 'Mac password' button"; exit 1; }
    tap_label "Mac password"
    wait_for Delete 5 || { no "the sheet did not open"; exit 1; }
    tap_label Delete
    wait_for "Delete the Mac password?" 5 || { no "the Delete dialog didn't open"; exit 1; }
    xy="$(python3 -I - "$out/ui.xml" "$pkg" <<'PY'
import re, sys, xml.etree.ElementTree as ET
path, pkg = sys.argv[1:3]
for win in list(ET.parse(path).getroot()):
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
    wait_for "Not set" 5 && ok "deleted the dummy (debug app): the sheet reads 'Not set'" || { no "still stored after Delete"; exit 1; }
    start_app false
  fi
  m=$(mark)
  tap_label Unlock
  wait_for "Not set" 5 && ok "nothing stored: a tap on Unlock opens the Mac password sheet ('Not set')" || no "Unlock with nothing stored didn't open the sheet"
  grep -F 'prompt result=' <<<"$(since "$m")" >/dev/null && no "a prompt opened with nothing stored" || ok "no prompt with nothing stored"
  log_stop
  echo "drive-unlock empty: $([[ $fails -eq 0 ]] && echo OK || echo "$fails check(s) failed")"
  [[ $fails -eq 0 ]]
  exit
fi

# ------------------------------------------------------------------ keys: agent-only checks
start_app true
read -r ue ut ub <<<"$(control Unlock)"
read -r _le lt lb <<<"$(control "Launch Claudesk")"
if [[ "$ue" != missing && "$_le" != missing && $(( (ut + ub) / 2 )) -ge "$lt" && $(( (ut + ub) / 2 )) -le "$lb" ]]; then
  ok "Unlock sits next to Launch Claudesk (same row)"
else
  no "Unlock is not on Launch Claudesk's row (Unlock y $ut-$ub, Launch Claudesk y $lt-$lb)"
fi
[[ "$ue" == false ]] && ok "a password stored, the link down: Unlock is disabled" || no "Unlock enabled with the link down ($ue)"
"$root/scripts/check-ui-safe-area.sh" "$pkg" Unlock >"$out/safe-area.txt" 2>&1 \
  && ok "safe area: $(tail -2 "$out/safe-area.txt" | head -1)" || { no "safe-area guard"; sed 's/^/       /' "$out/safe-area.txt"; }

start_app false
wait_enabled Unlock 20 && ok "the link up: Unlock becomes enabled" || { no "Unlock never became enabled with the link up"; exit 1; }
has "⏎ Log in" && no "the key offers '⏎ Log in' with nothing typed" || ok "no '⏎ Log in' offer with nothing typed"
m=$(mark)
sleep 5
if grep -F 'prompt result=' <<<"$(since "$m")" >/dev/null || grep -qi biometric <<<"$(focus)"; then
  no "a prompt opened without a tap"
else
  ok "no prompt opened by itself in the 5 s after the link was ready"
fi

m=$(mark)
tap_label Unlock
prompt=""
for _ in $(seq 1 12); do sleep 0.5; prompt="$(focus)"; grep -qi biometric <<<"$prompt" && break; done
grep -qi biometric <<<"$prompt" && ok "a tap on Unlock opens the biometric prompt: ${prompt##*mCurrentFocus=}" || no "no biometric prompt after the tap (${prompt##*mCurrentFocus=})"
sleep 1
ui
cp "$out/ui.xml" "$out/prompt.xml"
for t in "Unlock the Mac" "Types your Mac password. No Enter."; do
  grep -F "text=\"$t\"" "$out/prompt.xml" >/dev/null && ok "the prompt shows '$t'" || no "the prompt doesn't show '$t'"
done
start_app false  # clear-task: the key leaves the screen and cancels its prompt
sleep 1
grep -F 'prompt result=dropped (closed)' <<<"$(since "$m")" >/dev/null && ok "logcat: prompt result=dropped (closed)" || no "no 'prompt result=dropped (closed)' line"
grep -iE 'secret' <<<"$(since "$m")" >/dev/null && no "a secret line appeared without a biometric" || ok "no secret sent without a biometric"

log_stop
if grep -E 'length|len=' "$out/logcat.txt" >/dev/null; then no "logcat carries a length"; else ok "logcat carries no length"; fi
echo "drive-unlock keys: $([[ $fails -eq 0 ]] && echo OK || echo "$fails check(s) failed")"
[[ $fails -eq 0 ]]
