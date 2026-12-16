#!/usr/bin/env bash
# Self-test for probes/m4wp5/drive-dictation.sh and its logcheck.py. No device.
# Exit 0 = all pass.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
pass=0 failn=0
scratch="$(mktemp -d "${TMPDIR:-/tmp}/drive-dictation-test.XXXXXX")"
trap 'rm -rf "$scratch"' EXIT
expect() { # <name> <want-exit> <got-exit>
  if [[ "$2" == "$3" ]]; then echo "ok   - $1"; pass=$((pass + 1)); else echo "FAIL - $1 (want exit $2, got $3)"; failn=$((failn + 1)); fi
}
lc() { python3 -I "$here/logcheck.py" "$1" >"$scratch/lc.out" 2>&1; }

# ---------- logcheck.py ----------
L="12-16 18:00:00.000  1  2 I Companion:"
good() {
  cat <<EOF
$L HID dry-run: 1 items (keys=0 chords=1 waits=0 pointers=0)
$L dictation: listening
$L companion key=dictate
$L dictation: start recognizer=ondevice
$L dictation: segment 1 keys=40 fixups=1
$L HID dry-run: text: 40 keys
$L dictation: waiting=1
$L HID dry-run: text: typed 40/40
$L dictation: segment 2 keys=31 fixups=0
$L HID dry-run: text: 31 keys
$L companion key=dictate
$L dictation: stop
$L HID dry-run: text: typed 31/31
$L dictation: segment 3 keys=12 fixups=0
$L HID dry-run: text: 12 keys
$L HID dry-run: text: typed 12/12
$L dictation: recognizer destroyed
$L dictation: idle
EOF
}
good >"$scratch/good.log"
lc "$scratch/good.log"; expect "logcheck: a clean dictation passes" 0 $?
grep -qx "recognizer=ondevice segments=3 fixups=1 after_stop=1 stop=yes idle=yes" "$scratch/lc.out"; expect "…and its summary counts segments, fixups and the final words after stop" 0 $?

good | sed 's/chords=1 waits=0 pointers=0)$/chords=1 waits=0 pointers=0)\n'"$L"' HID dry-run: 1 items (keys=0 chords=1 waits=0 pointers=0)/' >"$scratch/twofocus.log"
lc "$scratch/twofocus.log"; expect "logcheck: two cmd-shift-O chords before listening fail" 1 $?

good | grep -v "text: 31 keys" >"$scratch/missing.log"
lc "$scratch/missing.log"; expect "logcheck: a segment without its text run fails" 1 $?

good | sed 's/text: 12 keys/text: 13 keys/' >"$scratch/count.log"
lc "$scratch/count.log"; expect "logcheck: a run whose key count differs from its segment fails" 1 $?

good | sed 's/segment 2 keys/segment 4 keys/' >"$scratch/order.log"
lc "$scratch/order.log"; expect "logcheck: segment numbers out of order fail" 1 $?

{ good; echo "$L HID dry-run: text: 9 keys"; } >"$scratch/afteridle.log"
lc "$scratch/afteridle.log"; expect "logcheck: a text run after idle fails" 1 $?

good | sed 's/typed 31\/31/dropped 5\/31/' >"$scratch/short.log"
lc "$scratch/short.log"; expect "logcheck: a run that ended short fails" 1 $?

good | grep -v "dictation: idle" >"$scratch/noidle.log"
lc "$scratch/noidle.log"; expect "logcheck: no idle line fails" 1 $?

good | grep -v "companion key=dictate$" >"$scratch/notap.log"
lc "$scratch/notap.log"; expect "logcheck: no Dictate tap line fails" 1 $?

python3 -I "$here/logcheck.py" >/dev/null 2>&1; expect "logcheck: no argument is usage, exit 2" 2 $?

# ---------- face.py ----------
P=com.claudesk.companion.debug
cat >"$scratch/face.xml" <<EOF
<hierarchy><window><node package="$P" content-desc="" text="Dry run — nothing reaches the Mac" bounds="[42,331][720,393]"/>
<node package="$P" content-desc="Dictate" text="" bounds="[42,1906][1038,2137]">
<node package="$P" content-desc="" text="tap: stop" bounds="[463,2096][618,2126]"/>
<node package="$P" content-desc="" text="Listening · on-device" bounds="[320,1917][761,1990]"/>
<node package="$P" content-desc="" text="words in flight" bounds="[74,1990][1006,2096]"/></node>
<node package="$P" content-desc="" text="Off — keyboard link stopped" bounds="[42,2227][594,2289]"/></window></hierarchy>
EOF
got="$(python3 -I "$here/face.py" "$scratch/face.xml" "$P")"
[[ "$got" == "$(printf 'Listening · on-device\nwords in flight\ntap: stop')" ]]; expect "face.py: the key's texts top to bottom, nothing outside the key" 0 $?
python3 -I "$here/face.py" "$scratch/face.xml" other.pkg >/dev/null; expect "face.py: no Dictate node of the package, exit 1" 1 $?

# ---------- the driver's safety shape ----------
mkdir -p "$scratch/bin"
printf '#!/bin/sh\necho called >>"%s/adb-calls"\nexit 0\n' "$scratch" >"$scratch/bin/adb"
chmod +x "$scratch/bin/adb"
PATH="$scratch/bin:$PATH" bash "$here/drive-dictation.sh" dry com.claudesk.companion "$scratch/out-rel" >/dev/null 2>&1
expect "the release app is refused with exit 2" 2 $?
[[ ! -e "$scratch/adb-calls" ]]; expect "…before any adb call" 0 $?
bash "$here/drive-dictation.sh" >/dev/null 2>&1; expect "no arguments: usage, exit 2" 2 $?
d="$here/drive-dictation.sh"
starts="$(grep -cE '^[^#]*relaunch "\$pkg" --ez hidDryRun true --ez hidDisconnect true' "$d")"
others="$(grep -E '^[^#]*relaunch "\$pkg"' "$d" | grep -v '^trap ' | grep -cv -- '--ez hidDryRun true --ez hidDisconnect true')"
[[ "$starts" -ge 1 && "$others" == 0 ]]; expect "every relaunch outside the exit trap runs the dry run with the HID service stopped" 0 $?
! grep -nE 'adb shell input (text|keyevent)' "$d" >/dev/null; expect "no input text / keyevent" 0 $?
taps="$(grep -cE '^[^#]*adb shell input' "$d")"
[[ "$taps" == 0 ]]; expect "no raw adb input: every touch goes through dry_tap" 0 $?
grep -E "^trap 'relaunch \"\\\$pkg\" --ez hidDryRun false --es dictationAudio" "$d" >/dev/null; expect "the exit trap turns the dry run off and the microphone back" 0 $?
grep -F 'adb logcat -d' "$d" >/dev/null; expect "assertions read the phone's buffer (logcat -d)" 0 $?
played() { grep -vE '^[[:space:]]*#' "$1" | grep -E '(^|[;&|(]|then|do)[[:space:]]*(say|afplay)[[:space:]]' >/dev/null; }  # as a command, not in a string
! played "$d"; expect "nothing is played aloud (no say / afplay command)" 0 $?
printf '%s\n' 'x=1; say -v Samantha hello' >"$scratch/loud.sh"
played "$scratch/loud.sh"; expect "a say command is caught" 0 $?

echo "test-drive-dictation: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
