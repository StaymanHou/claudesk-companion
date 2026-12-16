#!/usr/bin/env bash
# Self-test for probes/m4wp1/drive-focus.sh and its pure parts, no device and no Mac: stub `adb`, `osascript`
# and `open` go first on PATH and log every call. Pins:
#   - every mode that touches the Mac refuses without MAC_GREENLIGHT=1 (exit 4) before ANY call;
#   - the release app is refused (exit 2) before any call: the probe activity is debug-only;
#   - claudesk_guard: another app in front, or a non-scratch workspace at center stage → exit 3, no `am start`;
#   - a starting state that isn't reached sends no candidate;
#   - with the guard satisfied, every `am start` is preceded by an accessibility read (the guard);
#   - ax_focus.py classifies the recorded accessibility dumps; diff_burst.py passes / fails as it should.
set -uo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
drv="$here/drive-focus.sh"
fx="$here/fixtures"
pass=0 failn=0
expect() { # <name> <want-exit> <got-exit> [extra-condition-result, 0 = ok]
  if [[ "$2" == "$3" && "${4:-0}" == 0 ]]; then echo "ok   - $1"; pass=$((pass + 1)); else
    echo "FAIL - $1 (want exit $2, got $3${4:+, extra condition $4})"; failn=$((failn + 1)); fi
}
scratch="$(mktemp -d "${TMPDIR:-/tmp}/test-drive-focus.XXXXXX")"
trap 'rm -rf "$scratch"' EXIT
bin="$scratch/bin"; mkdir -p "$bin"
cat >"$bin/adb" <<'SH'
#!/bin/sh
echo "adb $*" >>"$STUB_LOG"
case "$*" in
  *"dumpsys window"*) echo "isKeyguardShowing=false" ;;
  *"pm path"*) echo "package:/data/app/x/base.apk" ;;
  *date*) echo "12-15 18:00:00.000000000" ;;
  *logcat*) printf '%s\n' "I Companion: PROBE hidchords names=O items=1" "I Companion: PROBE hidmarker chars=5 return=false" ;;
esac
exit 0
SH
cat >"$bin/osascript" <<'SH'
#!/bin/sh
echo "osascript $*" >>"$STUB_LOG"
case "$*" in
  *"-l JavaScript"*)                         # ax-dump.js: a recorded dump, or the next of a sequence
    if [ -n "${AX_SEQ:-}" ] && n="$(ls "$AX_SEQ" 2>/dev/null | sort | head -1)" && [ -n "$n" ]; then
      cat "$AX_SEQ/$n"; rm -f "$AX_SEQ/$n"
    else cat "$AX_FIXTURE"; fi ;;
  *frontmost*) echo "$FRONT_APP" ;;          # _mac_front
esac
exit 0
SH
printf '#!/bin/sh\necho "open $*" >>"$STUB_LOG"\nexit 0\n' >"$bin/open"
chmod +x "$bin"/*
export STUB_LOG="$scratch/calls.log"
run() { env -u MAC_GREENLIGHT PATH="$bin:/usr/bin:/bin" bash "$drv" "$@" >"$scratch/out" 2>&1; }
glrun() { env MAC_GREENLIGHT=1 PATH="$bin:/usr/bin:/bin" bash "$drv" "$@" >"$scratch/out" 2>&1; }
D=com.claudesk.companion.debug

# --- greenlight first
for m in setup focus newline clear burst; do
  : >"$STUB_LOG"; run "$m" "$D" "$scratch/o" A - O; rc=$?
  [[ ! -s "$STUB_LOG" ]]; expect "$m without MAC_GREENLIGHT: exit 4 and no adb / osascript / open call" 4 $rc $?
done
grep -q greenlight "$scratch/out"; expect "the refusal says to ask for a greenlight" 0 $?

# --- debug app only
: >"$STUB_LOG"; run dry com.claudesk.companion "$scratch/o"; rc=$?
[[ ! -s "$STUB_LOG" ]]; expect "the release app: exit 2, nothing called" 2 $rc $?
: >"$STUB_LOG"; run bogus "$D" "$scratch/o"; rc=$?
[[ ! -s "$STUB_LOG" ]]; expect "an unknown mode: usage (exit 2), nothing called" 2 $rc $?

# --- claudesk_guard
export AX_FIXTURE="$fx/ax-prompt.txt"
: >"$STUB_LOG"; FRONT_APP="Google Chrome" glrun focus "$D" "$scratch/o" C - O; rc=$?
! grep -q 'am start' "$STUB_LOG"; expect "another app in front: exit 3, no am start" 3 $rc $?
sed 's/tile=scratch/tile=other/' "$fx/ax-prompt.txt" >"$scratch/ax-prompt-other.txt"   # Prompt focused, another workspace
export AX_FIXTURE="$scratch/ax-prompt-other.txt"
: >"$STUB_LOG"; FRONT_APP=claudesk glrun focus "$D" "$scratch/o" C - O; rc=$?
! grep -q 'am start' "$STUB_LOG"; expect "Claudesk in front but not a scratch workspace: exit 3, no am start" 3 $rc $?

# --- a starting state that isn't reached sends nothing
export AX_FIXTURE="$fx/ax-prompt-front-cc-focused.txt"   # scratch, Prompt in front, CC focused (= state A)
: >"$STUB_LOG"; FRONT_APP=claudesk glrun focus "$D" "$scratch/o" C - O; rc=$?
! grep -q 'am start' "$STUB_LOG"; expect "state C asked, state A found: exit 1, no candidate sent" 1 $rc $?

# --- guard satisfied: every am start follows an accessibility read
export AX_FIXTURE="$fx/ax-prompt.txt"   # scratch, Prompt editor focused, marker=1
: >"$STUB_LOG"; FRONT_APP=claudesk glrun focus "$D" "$scratch/o" C - O; rc=$?
n_am=$(grep -c 'am start' "$STUB_LOG")
guarded=$(awk '/osascript -l JavaScript/ { ax = 1 } /am start/ { if (!ax) bad = 1; ax = 0 } END { print bad ? 1 : 0 }' "$STUB_LOG")
expect "state C + O: exit 0, candidate and marker sent ($n_am am start), each after a guard read" 0 $rc "$( [[ $n_am == 2 && $guarded == 0 ]] && echo 0 || echo 1)"
grep -q 'probeChords O' "$STUB_LOG" && grep -q 'probeMarker wp1-C-O-' "$STUB_LOG"; expect "the candidate and a marker without Return went out" 0 $?
! grep -q 'probeReturn' "$STUB_LOG"; expect "a focus step never sends a Return" 0 $?

# --- Phase 2 sitting fixes (2026-12-16): CodeMirror's AX value doesn't count lines 1:1, and an empty editor is "\n"
mk() { sed -e "s/len=21 lines=2 marker=1/$2/" "$fx/ax-prompt.txt" >"$1"; }   # <out> <len/lines/marker fields>
ax_seq() { rm -rf "$scratch/seq"; mkdir -p "$scratch/seq"; local i=0 f; for f in "$@"; do i=$((i + 1)); cp "$f" "$scratch/seq/$(printf %02d $i)"; done; }
mk "$scratch/p1.txt" "len=60 lines=1 marker=0"
mk "$scratch/p4.txt" "len=83 lines=4 marker=1"
mk "$scratch/empty.txt" "len=1 lines=2 marker=0"
ax_seq "$scratch/p1.txt" "$scratch/p1.txt" "$scratch/p1.txt" "$scratch/p4.txt"   # a0, guard, guard, a1
: >"$STUB_LOG"; AX_SEQ="$scratch/seq" FRONT_APP=claudesk glrun newline "$D" "$scratch/o" "$scratch/no-such-workspace"; rc=$?
grep -q "Return is a line break" "$scratch/out" && grep -q "probeReturn true" "$STUB_LOG"; expect "newline: more lines than before with the marker kept → ok (relative check), Return sent once" 0 $rc $?
grep -q "proves nothing" "$scratch/out"; expect "newline: no transcripts on disk is reported as proving nothing, not as a pass" 0 $?
ax_seq "$scratch/p1.txt" "$scratch/p1.txt" "$scratch/p1.txt" "$scratch/p1.txt"
: >"$STUB_LOG"; AX_SEQ="$scratch/seq" FRONT_APP=claudesk glrun newline "$D" "$scratch/o" "$scratch/no-such-workspace"; rc=$?
expect "newline: no new line (or the marker gone) → FAIL" 1 $rc
ax_seq "$scratch/p1.txt" "$scratch/p1.txt" "$scratch/empty.txt"                    # a0, guard, a1
: >"$STUB_LOG"; AX_SEQ="$scratch/seq" FRONT_APP=claudesk glrun clear "$D" "$scratch/o"; rc=$?
grep -q "probeChords selall,bksp" "$STUB_LOG"; expect "clear: ⌘A ⌫ sent, an empty CodeMirror (len 1) counts as cleared" 0 $rc $?
ax_seq "$scratch/p1.txt" "$scratch/p1.txt" "$scratch/p1.txt"
: >"$STUB_LOG"; AX_SEQ="$scratch/seq" FRONT_APP=claudesk glrun clear "$D" "$scratch/o"; rc=$?
expect "clear: text still there → FAIL" 1 $rc

# Review MINOR (2026-12-16): every marker send re-checks that the Prompt editor still has the focus.
ax_seq "$scratch/p1.txt" "$fx/ax-prompt-front-cc-focused.txt"                    # a0 (prompt), guard (CC focused)
: >"$STUB_LOG"; AX_SEQ="$scratch/seq" FRONT_APP=claudesk glrun newline "$D" "$scratch/o" "$scratch/no-such-workspace"; rc=$?
! grep -q 'probeMarker' "$STUB_LOG"; expect "a marker send with the focus gone from the Prompt editor: exit 3, no marker sent" 3 $rc $?

grep -q 'am start -f 0x24000000 -n "$PROBE"' "$drv"; expect "probe_am brings the probe to the top (CLEAR_TOP|SINGLE_TOP), so another debug activity can't take its intent" 0 $?

# --- structural pins from the Phase 1 build (2026-12-15)
# Log marks by the phone's clock: a line-count mark over `logcat -d` skips new lines once the ring buffer wraps.
grep -q "logcat -d -s 'Companion:\*' -T" "$drv" && ! grep -qE 'logs \| wc -l|tail -n "\+' "$drv"; expect "the driver marks the log by time (-T), not by line count" 0 $?
# singleTop: `am start` to a standard activity already in front drops the new extras (no onNewIntent).
python3 -I - "$here/../../app/src/debug/AndroidManifest.xml" <<'PY'; expect "HidProbeActivity is singleTop in the debug manifest" 0 $?
import sys, xml.etree.ElementTree as ET
A = "{http://schemas.android.com/apk/res/android}"
acts = [a for a in ET.parse(sys.argv[1]).iter("activity") if a.get(A + "name", "").endswith("HidProbeActivity")]
sys.exit(0 if len(acts) == 1 and acts[0].get(A + "launchMode") == "singleTop" else 1)
PY
# The debug HID service starts only on an explicit live intent, never in onStart (a bare relaunch).
act="$here/../../app/src/debug/java/com/claudesk/companion/debugprobe/HidProbeActivity.kt"
python3 -I - "$act" <<'PY'; expect "HidProbeActivity starts HidService only from startLink(), called on hidDryRun=false" 0 $?
import re, sys
src = open(sys.argv[1], encoding="utf-8").read()
on_start = re.search(r"override fun onStart\(\) \{(.*?)\n    \}", src, re.S).group(1)
ok = ("HidService.start" not in on_start
      and src.count("HidService.start(") == 1
      and re.search(r"if \(!HidHub\.debugDryRun\) startLink\(\)", src) is not None)
sys.exit(0 if ok else 1)
PY

# --- ax_focus.py on the recorded dumps
ax() { python3 -I "$here/ax_focus.py" <"$fx/$1"; }
[[ "$(ax ax-cc.txt)" == "front=1 tile=other focus=cc slot=editor prompt_len=- prompt_lines=- marker=-" ]]; expect "ax: CC pane focused, Editor in front (the live dump)" 0 $?
[[ "$(ax ax-prompt.txt)" == "front=1 tile=scratch focus=prompt slot=prompt prompt_len=21 prompt_lines=2 marker=1" ]]; expect "ax: Prompt editor focused, marker present" 0 $?
[[ "$(ax ax-prompt-front-cc-focused.txt)" == *"focus=cc slot=prompt"* ]]; expect "ax: Prompt in front but CC focused (state A)" 0 $?
[[ "$(ax ax-terminal-panel.txt)" == *"focus=terminal-panel slot=terminal"* ]]; expect "ax: the Terminal panel's terminal is not the CC pane" 0 $?
ax ax-no-window.txt >/dev/null; expect "ax: no window → exit 2" 2 $?

# --- diff_burst.py
c="$here/burst-corpus.txt"
python3 -I "$here/diff_burst.py" "$c" "$c" >"$scratch/d"; expect "diff: the corpus against itself → PASS" 0 $?
python3 -I - "$c" "$scratch/bad.txt" <<'PY'
import sys
t = open(sys.argv[1], encoding="utf-8").read()
t = t[:100] + t[101:]            # one dropped character
t = t[:500] + t[500] + t[500:]   # one doubled character
open(sys.argv[2], "w", encoding="utf-8").write(t)
PY
python3 -I "$here/diff_burst.py" "$c" "$scratch/bad.txt" >"$scratch/d"; rc=$?
grep -q 'dropped=1 doubled=1 inserted=0 replaced=0' "$scratch/d"; expect "diff: one dropped + one doubled → FAIL naming both" 1 $rc $?
sed -e '1s/^the /The /' -e 's/logcat/logical/' "$c" >"$scratch/ac.txt"
python3 -I "$here/diff_burst.py" "$c" "$scratch/ac.txt" >"$scratch/d"; rc=$?
grep -q '^PASS-AUTOCORRECT chars=1708 words=2' "$scratch/d"; expect "diff: TextEdit whole-word auto-correct (the → The, logcat → logical) → PASS-AUTOCORRECT" 0 $rc $?
sed -e 's/quick brown/quck brown/' "$c" >"$scratch/lost.txt"
python3 -I "$here/diff_burst.py" "$c" "$scratch/lost.txt" >/dev/null; expect "diff: a key lost inside a word (quick → quck) is still FAIL, not auto-correct" 1 $?
sed -e 's/quick brown/quickk brown/' "$c" >"$scratch/dup.txt"
python3 -I "$here/diff_burst.py" "$c" "$scratch/dup.txt" >/dev/null; expect "diff: a key repeated inside a word (quick → quickk) is still FAIL" 1 $?
printf '%s' "$(cat "$c")" | tr '\n' '\r' >"$scratch/cr.txt"
python3 -I "$here/diff_burst.py" "$c" "$scratch/cr.txt" >/dev/null; expect "diff: CR line ends and no final newline (TextEdit) → PASS" 0 $?

echo "test-drive-focus: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
