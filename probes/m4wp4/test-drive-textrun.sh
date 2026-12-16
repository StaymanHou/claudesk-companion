#!/usr/bin/env bash
# Self-test for probes/m4wp4/drive-textrun.sh: its strip-text helper on fixtures, and the driver's safety shape
# (release app refused before any adb call; the seed only ever travels with the dry run on). No device.
# Exit 0 = all pass.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
pass=0 failn=0
scratch="$(mktemp -d "${TMPDIR:-/tmp}/drive-textrun-test.XXXXXX")"
trap 'rm -rf "$scratch"' EXIT
expect() { # <name> <want-exit> <got-exit>
  if [[ "$2" == "$3" ]]; then echo "ok   - $1"; pass=$((pass + 1)); else echo "FAIL - $1 (want exit $2, got $3)"; failn=$((failn + 1)); fi
}
P=com.claudesk.companion.debug

# ---------- strip_text.py ----------
dump() { # <text> [package]
  printf '<?xml version="1.0"?><hierarchy rotation="0"><node package="%s" text="%s" bounds="[0,0][9,9]"/></hierarchy>\n' "${2:-$P}" "$1" >"$scratch/ui.xml"
}
st() { python3 -I "$here/strip_text.py" "$scratch/ui.xml" "$P" "$@" >"$scratch/out" 2>/dev/null; }
dump "Typing the prompt — 340/1500"; st progress 1500; expect "the progress line is found" 0 $?
[[ "$(cat "$scratch/out")" == "340" ]]; expect "it prints n" 0 $?
dump "Typing the prompt — 340/200"; st progress 1500; expect "another run's total is not this run's progress" 1 $?
dump "Typing the prompt — nothing else sent"; st progress 1500; expect "the refusal notice is not a progress line" 1 $?
dump "Typing the prompt — 340/1500" other.app; st progress 1500; expect "another app's text is ignored" 1 $?
: >"$scratch/ui.xml"; st progress 1500; expect "an empty (failed) dump finds nothing" 1 $?
dump "x"; st nonsense 1500; expect "an unknown mode exits 2" 2 $?

# ---------- the driver's safety shape ----------
mkdir -p "$scratch/bin"
printf '#!/bin/sh\necho called >>"%s/adb-calls"\nexit 0\n' "$scratch" >"$scratch/bin/adb"
chmod +x "$scratch/bin/adb"
PATH="$scratch/bin:$PATH" bash "$here/drive-textrun.sh" dry com.claudesk.companion "$scratch/out-rel" >/dev/null 2>&1
expect "the release app is refused with exit 2" 2 $?
[[ ! -e "$scratch/adb-calls" ]]; expect "…before any adb call" 0 $?
bash "$here/drive-textrun.sh" >/dev/null 2>&1; expect "no arguments: usage, exit 2" 2 $?
d="$here/drive-textrun.sh"
# Every seed goes out with the dry run on, or else with the HID service stopped in the same start (the
# refusal check: even a broken guard couldn't reach the Mac). The app also refuses textRunDemo with the dry run off.
seed_lines() { grep -E '^[^#]*--ei textRunDemo' "$1"; }
unsafe_seeds() { seed_lines "$1" | grep -v -- '--ez hidDryRun true' | grep -cv -- '--ez hidDisconnect true'; }
seeds="$(seed_lines "$d" | grep -c .)"
[[ "$seeds" -ge 2 && "$(unsafe_seeds "$d")" == 0 ]]; expect "every textRunDemo start passes --ez hidDryRun true or --ez hidDisconnect true ($seeds starts)" 0 $?
printf '%s\n' 'relaunch "$pkg" --ez hidDryRun false --ei textRunDemo 9' >"$scratch/bad.sh"
[[ "$(unsafe_seeds "$scratch/bad.sh")" == 1 ]]; expect "a seed with neither the dry run nor a stopped service is caught" 0 $?
! grep -nE 'adb shell input (text|keyevent)' "$d" >/dev/null; expect "no input text / keyevent" 0 $?
taps="$(grep -cE '^[^#]*adb shell input' "$d")"
[[ "$taps" == 0 ]]; expect "no raw adb input: every touch goes through dry_tap" 0 $?
grep -E "^trap 'relaunch \"\\\$pkg\" --ez hidDryRun false" "$d" >/dev/null; expect "the exit trap turns the dry run off" 0 $?
grep -F 'adb logcat -d' "$d" >/dev/null; expect "mid-run assertions read the phone's buffer (logcat -d)" 0 $?

echo "test-drive-textrun: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
