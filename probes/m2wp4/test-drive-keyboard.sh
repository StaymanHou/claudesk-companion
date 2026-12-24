#!/usr/bin/env bash
# Self-test for probes/m2wp4/ui_nodes.py (drive-keyboard.sh's UI lookups), on synthetic dumps, no device.
# The two bugs M2 WP4 Phase 3 verify-self found lived here: arguments in the wrong order (every lookup
# "succeeded" with no output) and the row check reading the labelled child instead of its clickable control.
set -uo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
nodes() { python3 -I "$here/ui_nodes.py" "$@"; }
pass=0 failn=0
expect() { # <name> <want-exit> <got-exit> [want-out got-out]
  if [[ "$2" == "$3" && "${4-}" == "${5-}" ]]; then echo "ok   - $1"; pass=$((pass + 1)); else
    echo "FAIL - $1 (want $2 '${4-}', got $3 '${5-}')"; failn=$((failn + 1)); fi
}
scratch="$(mktemp -d "${TMPDIR:-/tmp}/test-drive-keyboard.XXXXXX")"
trap 'rm -rf "$scratch"' EXIT
P=com.example.app G=com.google.android.inputmethod.latin

row() { # <enabled true|false> <height px> [omit-label] → a dump with the 12 keys + Launch Claudesk
  local en="$1" h="$2" skip="${3:-}" l y=0
  { echo "<hierarchy><node package=\"$P\" bounds=\"[0,0][1080,2400]\" clickable=\"false\" enabled=\"true\">"
    for l in "⌘ off" "⌥ off" "⌃ off" "⇧ off" "Esc key" "Tab key" "Left arrow key" "Up arrow key" "Down arrow key" "Right arrow key" "Delete key" "Return key" "Launch Claudesk"; do
      [[ "$l" == "$skip" ]] && continue
      y=$((y + 200))
      echo "  <node package=\"$P\" bounds=\"[0,$y][150,$((y + h))]\" clickable=\"true\" enabled=\"$en\" text=\"\" content-desc=\"\">"
      echo "    <node package=\"$P\" bounds=\"[10,$((y + 10))][140,$((y + 60))]\" clickable=\"false\" enabled=\"true\" text=\"\" content-desc=\"$l\" />"
      echo "  </node>"
    done
    echo "  <node package=\"$G\" bounds=\"[0,2000][1080,2100]\" clickable=\"true\" enabled=\"true\" text=\"the quick brown fox jumps\" content-desc=\"\" />"
    echo "</node></hierarchy>"; } >"$scratch/ui.xml"
}

row true 137
out="$(nodes "$scratch/ui.xml" $P check-row 126)"; expect "check-row: controls enabled and tall enough pass" 0 $?
grep -q "ok: ⌘ off control enabled=true height=137px" <<<"$out"; expect "check-row reads the clickable control, not the labelled child" 0 $?
nodes "$scratch/ui.xml" $P check-row 138 >/dev/null; expect "check-row: a control under the minimum height fails" 1 $?
row false 137; nodes "$scratch/ui.xml" $P check-row 126 >/dev/null; expect "check-row: disabled controls fail" 1 $?
row true 137 "Launch Claudesk"; out="$(nodes "$scratch/ui.xml" $P check-row 126)"; rc=$?
expect "check-row: a missing control fails" 1 $rc; grep -q "missing: Launch Claudesk" <<<"$out"; expect "check-row names what's missing" 0 $?

row true 137
out="$(nodes "$scratch/ui.xml" $P exact "Launch Claudesk")"; expect "exact: the labelled node's centre" 0 $? "75 2635" "$out"
out="$(nodes "$scratch/ui.xml" $P exact "Nope")"; expect "exact: a missing label exits 1 with no output" 1 $? "" "$out"
nodes "$scratch/ui.xml" $G exact "Launch Claudesk" >/dev/null; expect "exact: another package's nodes don't count" 1 $?
out="$(nodes "$scratch/ui.xml" $G prefix "the quick brown")"; expect "prefix: Gboard's clip found by its first words" 0 $? "540 2050" "$out"
nodes "$scratch/ui.xml" $G prefix "quick" >/dev/null; expect "prefix: only a real prefix matches" 1 $?
nodes "$scratch/ui.xml" $P "Launch Claudesk" exact >/dev/null 2>&1; expect "arguments in the wrong order (the Phase 3 bug) fail loudly" 2 $?

# mac / launch without the greenlight: refused before any Mac or phone call (their EXIT trap could start TextEdit).
bin="$scratch/bin"; mkdir -p "$bin"
for t in adb osascript open; do printf '#!/bin/sh\necho "%s $*" >>"$STUB_LOG"\n' "$t" >"$bin/$t"; chmod +x "$bin/$t"; done
export STUB_LOG="$scratch/calls.log"
for m in mac launch; do
  : >"$STUB_LOG"; env -u MAC_GREENLIGHT PATH="$bin:/usr/bin:/bin" bash "$here/drive-keyboard.sh" $m com.example.app "$scratch/o" >"$scratch/out" 2>&1
  expect "$m without MAC_GREENLIGHT exits 4" 4 $?
  [[ ! -s "$STUB_LOG" ]]; expect "$m without MAC_GREENLIGHT: no adb / osascript / open call at all" 0 $?
done

echo "test-drive-keyboard: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
