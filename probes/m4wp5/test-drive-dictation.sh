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
grep -qx "recognizer=ondevice segments=3 fixups=1 marks=0 after_stop=1 stop=yes idle=yes" "$scratch/lc.out"; expect "…and its summary counts segments, fixups and the final words after stop" 0 $?

good | sed 's/fixups=1$/fixups=1 marks=2/; s/keys=31 fixups=0$/keys=31 fixups=0 marks=1/' >"$scratch/marks.log"
lc "$scratch/marks.log"; grep -q " marks=3 " "$scratch/lc.out"; expect "logcheck: sums the segments' marks= counts (M4 WP9 formatting)" 0 $?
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

# ---------- logcheck.py --send / --cancelled (M4 WP9) ----------
C="HID dry-run: 1 items (keys=0 chords=1 waits=0 pointers=0)"
stopsend() {
  cat <<EOF
$L $C
$L dictation: listening
$L companion key=dictate
$L dictation: start recognizer=ondevice
$L dictation: segment 1 keys=40 fixups=1
$L HID dry-run: text: 40 keys
$L HID dry-run: text: typed 40/40
$L dictation: send armed
$L dictation: stop reason=send
$L companion key=dictateSend
$L dictation: segment 2 keys=12 fixups=0
$L HID dry-run: text: 12 keys
$L HID dry-run: text: typed 12/12
$L dictation: recognizer destroyed
$L dictation: idle
$L dictation: send
$L $C
$L $C
$L companion key=send
EOF
}
lcs() { python3 -I "$here/logcheck.py" "$@" >"$scratch/lc.out" 2>&1; }
stopsend >"$scratch/ss.log"
lcs "$scratch/ss.log" --send; expect "logcheck --send: a clean stop-then-send passes" 0 $?
stopsend | grep -v "dictation: send$" >"$scratch/ss-nosend.log"
lcs "$scratch/ss-nosend.log" --send; expect "logcheck --send: no 'dictation: send' fails" 1 $?
stopsend | awk -v c="$L $C" '{ print } /dictation: send armed/ { print c }' >"$scratch/ss-early.log"
lcs "$scratch/ss-early.log" --send; expect "logcheck --send: a chord before the clean end fails" 1 $?
stopsend | awk -v c="$L $C" '{ print } /companion key=send$/ { print c }' >"$scratch/ss-three.log"
lcs "$scratch/ss-three.log" --send; expect "logcheck --send: a third chord after the send fails" 1 $?
stopsend | awk '/dictation: idle/ { idle = $0; next } { print } /dictation: send$/ { print idle }' >"$scratch/ss-order.log"
lcs "$scratch/ss-order.log" --send; expect "logcheck --send: the send before idle fails" 1 $?
stopsend | grep -v "companion key=dictateSend" >"$scratch/ss-noswipe.log"
lcs "$scratch/ss-noswipe.log" --send; expect "logcheck --send: no dictateSend line fails" 1 $?
cancelled() { # <reason>: the stop-send log cut before its send, with the cancel line before the recognizer's end
  stopsend | sed '/dictation: send$/,$d' | awk -v c="$L dictation: send cancelled reason=$1" '/dictation: recognizer destroyed/ { print c } { print }'
}
cancelled tap >"$scratch/tc.log"
lcs "$scratch/tc.log" --cancelled tap; expect "logcheck --cancelled tap: a cancelled send passes" 0 $?
lcs "$scratch/tc.log" --cancelled drop; expect "logcheck --cancelled: the wrong reason fails" 1 $?
{ cancelled tap; echo "$L $C"; } >"$scratch/tc-chord.log"
lcs "$scratch/tc-chord.log" --cancelled tap; expect "logcheck --cancelled: a chord after listening fails" 1 $?
{ cancelled tap; echo "$L dictation: send"; } >"$scratch/tc-sent.log"
lcs "$scratch/tc-sent.log" --cancelled tap; expect "logcheck --cancelled: a 'dictation: send' line fails" 1 $?
cancelled drop | sed 's/typed 12\/12/dropped 6\/12/' >"$scratch/dc.log"
lcs "$scratch/dc.log" --cancelled drop; expect "logcheck --cancelled drop: a short run is expected, passes" 0 $?
lcs "$scratch/dc.log" --cancelled tap; expect "…but fails the plain checks under another reason" 1 $?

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

# ---------- tone.py (M4 WP9 Phase 2) ----------
cat >"$scratch/tone.xml" <<EOF
<hierarchy><window><node package="$P" content-desc="" text="Dry run — nothing reaches the Mac" bounds="[0,0][100,10]"/>
<node package="$P" content-desc="Dictate" resource-id="dictate:listening" text="" bounds="[10,20][90,60]">
<node package="$P" content-desc="" text="Listening" bounds="[30,30][70,40]"/></node></window></hierarchy>
EOF
got="$(python3 -I "$here/tone.py" tag "$scratch/tone.xml" "$P")"
[[ "$got" == "dictate:listening" ]]; expect "tone.py tag: the Dictate key's resource-id" 0 $?
python3 -I "$here/tone.py" tag "$scratch/tone.xml" other.pkg >/dev/null; expect "tone.py tag: no Dictate node of the package, exit 1" 1 $?
cat >"$scratch/tone-wrap.xml" <<EOF
<hierarchy><window><node package="$P" resource-id="" bounds="[0,0][100,80]">
<node package="$P" resource-id="dictate:typing" content-desc="" bounds="[10,20][90,60]">
<node package="$P" content-desc="Dictate" resource-id="" bounds="[10,20][90,60]"/></node></node></window></hierarchy>
EOF
[[ "$(python3 -I "$here/tone.py" tag "$scratch/tone-wrap.xml" "$P")" == "dictate:typing" ]]; expect "tone.py tag: the tag on Compose's same-bounds wrapper node" 0 $?
sed 's/ resource-id="dictate:listening"//' "$scratch/tone.xml" >"$scratch/tone-notag.xml"
python3 -I "$here/tone.py" tag "$scratch/tone-notag.xml" "$P" >/dev/null; expect "tone.py tag: a key without a tone tag, exit 1" 1 $?
# A 100x80 bottom-up 24-bit BMP: grey everywhere, red at the sample point (x1+30=40, centre y=40), and a
# top-down 32-bit copy of the same picture: both must read the red pixel there.
python3 -I - "$scratch/t24.bmp" "$scratch/t32.bmp" <<'PY'
import struct, sys
W, H = 100, 80
def px(x, y):
    return (217, 83, 79) if (x, y) == (40, 40) else (40, 40, 40)
def write(path, bpp, top_down):
    row = ((W * bpp + 31) // 32) * 4
    body = bytearray()
    for r in range(H):
        y = r if top_down else H - 1 - r
        line = bytearray()
        for x in range(W):
            R, G, B = px(x, y)
            line += bytes([B, G, R] + ([255] if bpp == 32 else []))
        body += line + b"\0" * (row - len(line))
    hdr = struct.pack("<2sIHHI", b"BM", 54 + len(body), 0, 0, 54)
    dib = struct.pack("<IiiHHIIiiII", 40, W, -H if top_down else H, 1, bpp, 0, len(body), 2835, 2835, 0, 0)
    open(path, "wb").write(hdr + dib + body)
write(sys.argv[1], 24, False)
write(sys.argv[2], 32, True)
PY
[[ "$(python3 -I "$here/tone.py" px "$scratch/tone.xml" "$P" "$scratch/t24.bmp")" == "217 83 79" ]]; expect "tone.py px: the sample inside the key's left edge (24-bit, bottom-up)" 0 $?
[[ "$(python3 -I "$here/tone.py" px "$scratch/tone.xml" "$P" "$scratch/t32.bmp")" == "217 83 79" ]]; expect "tone.py px: …and 32-bit, top-down" 0 $?
[[ "$(python3 -I "$here/tone.py" dist "217 83 79" "40 40 40")" == "259" ]]; expect "tone.py dist: summed channel distance" 0 $?
python3 -I "$here/tone.py" >/dev/null 2>&1; expect "tone.py: no argument is usage, exit 2" 2 $?
d="$here/drive-dictation.sh"
grep -E 'screencap -p' "$d" >/dev/null && ! grep -nE 'adb shell input' "$d" >/dev/null; expect "the driver's tone screenshots are screencap reads, no input" 0 $?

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
