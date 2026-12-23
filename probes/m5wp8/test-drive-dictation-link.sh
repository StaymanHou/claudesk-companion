#!/usr/bin/env bash
# Self-test for probes/m5wp8/drive-dictation-link.sh, its check-delivery.py, face.py and tone.py. No phone, no stand-in.
# Exit 0 = all cases pass.
# shellcheck disable=SC2016
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
drv="$here/drive-dictation-link.sh"
scratch="$(mktemp -d "${TMPDIR:-/tmp}/m5wp8-drive-test.XXXXXX")"
trap 'rm -rf "$scratch"' EXIT
pass=0 failn=0
expect() { if [[ "$2" == "$3" ]]; then echo "ok   - $1"; pass=$((pass + 1)); else echo "FAIL - $1 (want $2, got $3)"; failn=$((failn + 1)); fi; }
P=com.claudesk.companion.debug

# ---------- check-delivery.py ----------
L='12-23 10:00:00.000 I Companion: '
good_log() {
  printf '%s\n' "${L}companion key=dictate" "${L}dictation: segment 1 bytes=20 fixups=1 marks=1" \
    "${L}dictation: stop" "${L}dictation: segment 2 bytes=7 fixups=0 marks=2" "${L}dictation: idle"
}
req() { printf '{"type": "%s", "ws": "%s", "text_bytes": %s, "ok": %s}\n' "$@"; }
cd_() { python3 -I "$here/check-delivery.py" "$scratch/log" "$scratch/req" "$@" >"$scratch/cd.out" 2>&1; }
good_log >"$scratch/log"
{ req deliver_text ws-1 20 true; req deliver_text ws-1 7 true; req ping ws-1 0 true; } >"$scratch/req"
cd_; expect "check-delivery: both segments arrived in order" 0 $?
[[ "$(cat "$scratch/cd.out")" == "segments=2 after_stop=1 fixups=1 marks=3 delivered=2 sends=0" ]]; expect "check-delivery: the counts" 0 $?
cd_ --min-segments 3; expect "check-delivery: too few segments fail" 1 $?
cd_ --sends 1; expect "check-delivery: a missing send fails" 1 $?
cd_ --ws ws-2; expect "check-delivery: the wrong workspace fails" 1 $?
{ req deliver_text ws-1 20 true; req deliver_text ws-1 7 true; req send_prompt ws-1 0 true; } >"$scratch/req"
cd_ --sends 1; expect "check-delivery: a send after the last text passes" 0 $?
cd_; expect "check-delivery: an unwanted send fails" 1 $?
docs() { printf '{"type": "run_command", "command": "show_docs", "ws": "%s", "ok": true}\n' "$1"; }
{ req deliver_text ws-1 20 true; req deliver_text ws-1 7 true; req send_prompt ws-1 0 true; docs ws-1; } >"$scratch/req"
cd_ --sends 1 --docs 1; expect "check-delivery: Docs after the send passes" 0 $?
cd_ --sends 1; expect "check-delivery: an unexpected Docs fails" 1 $?
{ req deliver_text ws-1 20 true; req deliver_text ws-1 7 true; req send_prompt ws-1 0 true; docs ws-2; } >"$scratch/req"
cd_ --sends 1 --docs 1; expect "check-delivery: Docs for another workspace fails" 1 $?
{ req deliver_text ws-1 20 true; req deliver_text ws-1 7 true; docs ws-1; req send_prompt ws-1 0 true; } >"$scratch/req"
cd_ --sends 1 --docs 1; expect "check-delivery: Docs before the send fails" 1 $?
{ req deliver_text ws-1 20 true; req send_prompt ws-1 0 true; req deliver_text ws-1 7 true; } >"$scratch/req"
cd_ --sends 1; expect "check-delivery: a send before the last text fails" 1 $?
{ req deliver_text ws-1 7 true; req deliver_text ws-1 20 true; } >"$scratch/req"
cd_; expect "check-delivery: segments out of order fail" 1 $?
{ req deliver_text ws-1 20 true; req deliver_text ws-1 20 true; req deliver_text ws-1 7 true; } >"$scratch/req"
cd_; expect "check-delivery: a segment delivered twice fails" 1 $?
req deliver_text ws-1 20 true >"$scratch/req"
cd_; expect "check-delivery: a lost segment fails" 1 $?
cd_ --lost 1; expect "check-delivery: … unless one may be lost" 0 $?
{ req deliver_text ws-1 20 true; req deliver_text ws-1 7 true; req keys ws-1 0 true; } >"$scratch/req"
cd_; expect "check-delivery: another request type fails" 1 $?
{ req deliver_text ws-1 20 true; req deliver_text ws-1 7 true; } >"$scratch/req"
echo "${L}HID dry-run: 1 items (keys=0 chords=1 waits=0 pointers=0)" >>"$scratch/log"
cd_; expect "check-delivery: anything over HID fails" 1 $?
python3 -I "$here/check-delivery.py" "$scratch/none" "$scratch/req" >/dev/null 2>&1; expect "check-delivery: a missing log exits 2" 2 $?

# ---------- face.py ----------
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

# ---------- the driver's safety shape ----------
mkdir -p "$scratch/bin"
cat >"$scratch/bin/adb" <<'STUB'
#!/usr/bin/env bash
echo "$*" >>"$STUB_DIR/calls"
case "$*" in
  devices) printf 'List of devices attached\nSERIAL\tdevice\n' ;;
  "shell dumpsys window")
    echo "  mCurrentFocus=Window{1 u0 ${STUB_FRONT:-a.b/a.b.C}}"
    echo "    isKeyguardShowing=${STUB_LOCKED:-false}" ;;
esac
exit 0
STUB
chmod +x "$scratch/bin/adb"
printf apk >"$scratch/app.apk"
run() { rm -f "$scratch/calls"; PATH="$scratch/bin:$PATH" STUB_DIR="$scratch" APK="$scratch/app.apk" STAMP="$scratch/stamp" bash "$drv" "$@" >"$scratch/out" 2>&1; }
untouched() { ! grep -E 'install|push|am start' "$scratch/calls" >/dev/null 2>&1; }
run; expect "usage: no mode, exit 2" 2 $?
run bogus "$scratch/o"; expect "usage: unknown mode, exit 2" 2 $?
PORT=47824 run gates "$scratch/o"; expect "Claudesk's own port, exit 2" 2 $?
[[ ! -e "$scratch/calls" ]]; expect "… all before any adb call" 0 $?
if [[ -s "$here/../m4wp2/audio/p07.pcm" ]]; then
  STUB_LOCKED=true run gates "$scratch/o"; expect "a locked phone, exit 5" 5 $?
  untouched; expect "… before any install, push or intent" 0 $?
  STUB_FRONT=com.claudesk.companion/com.claudesk.companion.MainActivity run gates "$scratch/o"; expect "the release app in front, exit 5" 5 $?
  untouched; expect "… before any install, push or intent" 0 $?
fi
src="$(grep -vE '^[[:space:]]*#' "$drv")"
if grep -E 'adb shell input|am start|force-stop' <<<"$src" >/dev/null; then false; else true; fi; expect "no raw input and no direct am start" 0 $?
rel="$(grep -E '^[[:space:]]*relaunch "\$pkg"' <<<"$src")"
[[ -n "$rel" ]] && ! grep -vF -- '--ez hidDisconnect true' <<<"$rel" >/dev/null; expect "every relaunch keeps the HID link off" 0 $?
gates="$(sed -n '/^mode_gates() {/,/^}/p' "$drv")"
[[ "$(grep -c -- '--ez hidDryRun false' <<<"$src")" == 1 ]] && grep -F -- '--ez hidDryRun false' <<<"$gates" >/dev/null &&
  ! grep -E '(^|[^_])(tap|dry_tap|swipe_up|begin) ' <<<"$gates" >/dev/null
expect "the dry run is off only in gates, which touches nothing" 0 $?
lang0_at="$(grep -n '^CL_EXIT_ARGS+=(--es dictationLang "$lang0")' "$drv" | cut -d: -f1)"
set_at="$(grep -nE '^ *link_up |^mode_' "$drv" | head -1 | cut -d: -f1)"
[[ -n "$lang0_at" && "$lang0_at" -lt "$set_at" ]]; expect "the operator's language is read before any mode sets one, and put back at exit" 0 $?
[[ "$(grep -c -- '--text-out' <<<"$src")" == 1 ]]; expect "delivered text is kept only by chinese, for scoring our own fixture" 0 $?
grep -F "CL_EXIT_ARGS=(--es dictationAudio \"''\"" <<<"$src" >/dev/null; expect "the exit trap gives the microphone back" 0 $?
if grep -E '(^|[;&|(]|then|do)[[:space:]]*(say|afplay)[[:space:]]' <<<"$src" >/dev/null; then false; else true; fi; expect "nothing is played aloud" 0 $?
modes="$(sed -n 's/^MODES="\(.*\)"$/\1/p' "$drv")"
missing=""; for m in $modes; do grep -E "^mode_$m\(\)" "$drv" >/dev/null || missing="$missing $m"; done
[[ -n "$modes" && -z "$missing" ]]; expect "every listed mode has its function" 0 $?
S="$here/../../app/src/main/java/com/claudesk/companion/ui/companion/DictateFace.kt"
bad=""; for v in UNCONFIRMED NOT_TYPED SENDING; do
  grep -F "$(sed -n "s/^$v=\(\".*\"\)$/\1/p" "$drv")" "$S" >/dev/null || bad="$bad $v"; done
[[ -z "$bad" ]]; expect "the driver's face texts are the app's (differs:${bad:- none})" 0 $?

echo "test-drive-dictation-link: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
