#!/usr/bin/env bash
# Self-test for scripts/check-hid-hello.sh --check-log (saved logcat fixtures; no device). Exit 0 = all pass.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
check="$here/check-hid-hello.sh"
pass=0 failn=0
scratch="$(mktemp -d "${TMPDIR:-/tmp}/check-hid-hello-test.XXXXXX")"
trap 'rm -rf "$scratch"' EXIT
log="$scratch/log.txt"

expect() { # <name> <want-exit> <got-exit>
  if [[ "$2" == "$3" ]]; then echo "ok   - $1"; pass=$((pass + 1)); else
    echo "FAIL - $1 (want exit $2, got $3)"; failn=$((failn + 1)); fi
}
line() { printf '12-11 10:00:0%s.000  1234  5678 I Companion: %s\n' "$1" "$2" >>"$log"; }

: >"$log"; line 1 'HID connect requested ok=true'; line 2 'HID connect requested → ready in 912 ms'
"$check" --check-log "$log" --expect-wake >/dev/null; expect "one wake line passes --expect-wake" 0 $?
"$check" --check-log "$log" >/dev/null; expect "a wake line is fine without --expect-wake" 0 $?
: >"$log"; line 1 'HID state Connected'
"$check" --check-log "$log" --expect-wake >/dev/null; expect "no wake line fails --expect-wake" 1 $?
"$check" --check-log "$log" >/dev/null; expect "no wake line passes without --expect-wake" 0 $?
line 2 'HID connect requested → ready in 5 ms'; line 3 'HID connect requested → ready in 7 ms'
"$check" --check-log "$log" --expect-wake >/dev/null; expect "two wake lines fail --expect-wake" 1 $?
: >"$log"; line 1 'HID connect failed after 3001 ms'
"$check" --check-log "$log" >/dev/null; expect "a failed connect fails" 1 $?
: >"$log"; line 1 'HID send failed (link down)'
"$check" --check-log "$log" >/dev/null; expect "a send failure fails" 1 $?
: >"$log"; line 1 'HID input refused (not ready, 10 reports)'
"$check" --check-log "$log" >/dev/null; expect "refused input fails" 1 $?
: >"$log"; line 1 'HID pairedMac adopted host=AA:BB:CC:dd:ee:01'
"$check" --check-log "$log" >"$scratch/out"; rc=$?; expect "a Bluetooth address in logcat fails" 1 $rc
grep -q 'AA:BB' "$scratch/out"; r=$?; expect "the failure message redacts the address" 1 $r
: >"$log"; printf '12-11 10:00:01.000  1 2 I Other: AA:BB:CC:DD:EE:01\n' >>"$log"
"$check" --check-log "$log" >/dev/null; expect "another tag's lines are not checked" 0 $?
"$check" --check-log "$scratch/missing" >/dev/null 2>&1; expect "a missing capture is a usage error" 2 $?
"$check" >/dev/null 2>&1; expect "no arguments is a usage error" 2 $?
"$check" pkg bogus >/dev/null 2>&1; expect "an unknown button is a usage error" 2 $?

echo "test-check-hid-hello: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
