#!/usr/bin/env bash
# Self-test for probes/m2wp5/drive-pointer.sh, no device and no Mac: stub `adb`, `osascript` and `open`
# go first on PATH and log every call.
# Pins the M2 WP5 Phase 3 verify-self finding: `mac` without MAC_GREENLIGHT=1 must refuse (exit 4)
# before ANY Mac or phone call. Its EXIT trap (`tell application "TextEdit" …`) once ran on that refusal
# and could start TextEdit on the shared Mac.
set -uo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
drv="$here/drive-pointer.sh"
pass=0 failn=0
expect() { # <name> <want-exit> <got-exit> [extra-condition-result, 0 = ok]
  if [[ "$2" == "$3" && "${4:-0}" == 0 ]]; then echo "ok   - $1"; pass=$((pass + 1)); else
    echo "FAIL - $1 (want exit $2, got $3${4:+, extra condition $4})"; failn=$((failn + 1)); fi
}
scratch="$(mktemp -d "${TMPDIR:-/tmp}/test-drive-pointer.XXXXXX")"
trap 'rm -rf "$scratch"' EXIT
bin="$scratch/bin"; mkdir -p "$bin"
for t in adb osascript open; do
  printf '#!/bin/sh\necho "%s $*" >>"$STUB_LOG"\nexit 0\n' "$t" >"$bin/$t"
  chmod +x "$bin/$t"
done
export STUB_LOG="$scratch/calls.log"
run() { env -u MAC_GREENLIGHT PATH="$bin:/usr/bin:/bin" bash "$drv" "$@" >"$scratch/out" 2>&1; }

: >"$STUB_LOG"; run mac com.example.app "$scratch/o"; rc=$?
[[ ! -s "$STUB_LOG" ]]; expect "mac without MAC_GREENLIGHT: exit 4 and no adb / osascript / open call at all" 4 $rc $?
grep -q 'greenlight' "$scratch/out"; expect "the refusal says to ask for a greenlight" 0 $?
: >"$STUB_LOG"; run bogus com.example.app "$scratch/o"; rc=$?
[[ ! -s "$STUB_LOG" ]]; expect "an unknown mode: usage (exit 2), nothing called" 2 $rc $?
run mac only-two-args; expect "wrong argument count: usage (exit 2)" 2 $?

echo "test-drive-pointer: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
