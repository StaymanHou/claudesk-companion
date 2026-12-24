#!/usr/bin/env bash
# Self-test for scripts/check-ime-bridge.sh's offline modes (--find, --check-log), from synthetic
# dumps and logs (no device). Exit 0 = all pass.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
check="$here/check-ime-bridge.sh"
pass=0 failn=0
scratch="$(mktemp -d "${TMPDIR:-/tmp}/check-ime-bridge-test.XXXXXX")"
trap 'rm -rf "$scratch"' EXIT
G=com.google.android.inputmethod.latin

expect() { # <name> <want-exit> <got-exit> [want-stdout got-stdout]
  if [[ "$2" == "$3" && "${4-}" == "${5-}" ]]; then echo "ok   - $1"; pass=$((pass + 1)); else
    echo "FAIL - $1 (want exit $2 '${4-}', got $3 '${5-}')"; failn=$((failn + 1)); fi
}

# A windows dump: our app's "Type here", and Gboard's "a" key twice (the key and its smaller label).
cat >"$scratch/ui.xml" <<X
<?xml version='1.0' encoding='UTF-8' standalone='yes' ?><hierarchy rotation="0">
<node text="" package="com.example.app" bounds="[0,0][1080,2400]">
  <node text="Type here" content-desc="" package="com.example.app" bounds="[432,1105][648,1177]" />
</node>
<node text="" content-desc="" package="$G" bounds="[0,1487][1080,2400]">
  <node text="" content-desc="a" package="$G" bounds="[5,1869][165,1996]" />
  <node text="" content-desc="a" package="$G" bounds="[66,1869][158,1973]" />
  <node text="" content-desc="Shift" package="$G" bounds="[5,1996][165,2123]" />
  <node text="" content-desc="aa" package="$G" bounds="[0,0][10,10]" />
</node>
</hierarchy>
X
out="$("$check" --find "$scratch/ui.xml" com.example.app "Type here")"; expect "find: app text node centre" 0 $? "540 1141" "$out"
out="$("$check" --find "$scratch/ui.xml" $G a)"; expect "find: smallest exact-label Gboard node" 0 $? "112 1921" "$out"
out="$("$check" --find "$scratch/ui.xml" com.example.app a)"; expect "find: a label in another package is not ours" 1 $? "" "$out"
out="$("$check" --find "$scratch/ui.xml" $G z)"; expect "find: missing label exits 1" 1 $? "" "$out"
"$check" --find "$scratch/nope.xml" $G a >/dev/null 2>&1; expect "find: unreadable dump exits 2" 2 $?

# The mic key: a disabled one's label starts with the enabled one's, so only an exact match tells them apart.
voice() { printf '<hierarchy><node text="" content-desc="%s" package="%s" bounds="[0,0][10,10]" /></hierarchy>\n' "$1" $G >"$scratch/voice.xml"; }
voice "Use voice typing"; "$check" --find "$scratch/voice.xml" $G "Use voice typing" >/dev/null; expect "find: Gboard's enabled mic key" 0 $?
voice "Use voice typing, Voice input not supported here"; "$check" --find "$scratch/voice.xml" $G "Use voice typing" >/dev/null
expect "find: a disabled mic key is not the enabled one" 1 $?

log() { printf '12-09 13:17:10.536 27550 27550 D Companion: %s\n' "$@" >"$scratch/log.txt"; }
run_log() { "$check" --check-log "$scratch/log.txt" >"$scratch/out" 2>&1; }
S="IME session start inputType=0x80001 imeOptions=0x10000001"
D="HID dry-run: 1 items (keys=1 chords=0 waits=0 pointers=0)"

log "$S" 'IME getTextBeforeCursor(600, 1) -> len=0' 'IME commitText(len=1, 1)' "$D" "IME -> updateSelection(0, 0)"
run_log; expect "log: pinned session start, the redacted commit, then one dry-run key passes" 0 $?
log "IME session start inputType=0x4001 imeOptions=0x10000001" 'IME commitText(len=1, 1)' "$D"
run_log; expect "log: other inputType fails" 1 $?
grep -q "saw instead: .*inputType=0x4001" "$scratch/out"; expect "log: the failure names what it saw" 0 $?
log "IME session start inputType=0x80091 imeOptions=0x11000001" 'IME commitText(len=1, 1)' "$D"
run_log; expect "log: the old visible-password flags (pre M4 WP7) fail" 1 $?
grep -q "saw instead: .*inputType=0x80091" "$scratch/out"; expect "log: the old-flags failure names them" 0 $?
log "IME session start inputType=0x80001 imeOptions=0x11000001" 'IME commitText(len=1, 1)' "$D"
run_log; expect "log: incognito imeOptions (Gboard's mic off) fail" 1 $?
grep -q "saw instead: .*imeOptions=0x11000001" "$scratch/out"; expect "log: the incognito failure names what it saw" 0 $?
log "$S" 'IME setComposingText(len=1, 1)' "$D"
run_log; expect "log: composing instead of commit fails" 1 $?
log 'IME commitText(len=1, 1)' "$D" "$S"
run_log; expect "log: a commit before the session start doesn't count" 1 $?
log "$S" 'IME commitText(len=1, 1)'
run_log; expect "log: a commit that never reaches the HID layer fails" 1 $?
log "$S" 'IME commitText(len=1, 1)' "HID dry-run: 2 items (keys=2 chords=0 waits=0 pointers=0)"
run_log; expect "log: a one-character commit sent as two keys fails" 1 $?
log "$S" 'IME commitText("a", 1)' 'IME commitText(len=1, 1)' "$D"
run_log; expect "log: typed text in the log fails" 1 $?
grep -q "typed text in the log" "$scratch/out"; expect "log: the leak failure says so" 0 $?
log "IME session start inputType=0x80001 imeOptions=0x10000001 probe=off" 'IME commitText(len=1, 1)' "$D"
run_log; expect "log: a session start with an extra (WP2 probe) field doesn't match" 1 $?
"$check" --check-log "$scratch/none.txt" >/dev/null 2>&1; expect "log: unreadable capture exits 2" 2 $?
"$check" --bogus >/dev/null 2>&1; expect "usage: unknown flag exits 2" 2 $?

echo "test-check-ime-bridge: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
