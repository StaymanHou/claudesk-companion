#!/usr/bin/env bash
# Self-test for probes/m4wp2/score-punct.py (M4 WP9). No device. Exit 0 = all pass.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
scratch="$(mktemp -d "${TMPDIR:-/tmp}/score-punct-test.XXXXXX")"
trap 'rm -rf "$scratch"' EXIT
pass=0 failn=0
expect() { # <name> <condition-exit>
  if [[ "$2" == 0 ]]; then echo "ok   - $1"; pass=$((pass + 1)); else echo "FAIL - $1"; sed 's/^/       /' "$scratch/out"; failn=$((failn + 1)); fi
}
sp() { python3 -I "$here/score-punct.py" "$@" >"$scratch/out" 2>&1; }

printf '%s\n' 'Check the build, then run the tests. [[slnc 1000]] Did it pass?' '' 'Keep it short.' >"$scratch/ref.txt"
L="PROBE dictate network=cfg recognizer=ondevice seg=audio bias=false offline=false fmt=quality voice=s"
{
  echo "$L idx=1 ms=1 heard=true err=none text=Check_the_build,_then_run_the_tests._Did_it_pass?"
  echo "$L idx=2 ms=1 heard=true err=none text=keep_it_short"
} >"$scratch/fmt.log"
sp "$scratch/ref.txt" "$scratch/fmt.log"; expect "runs on a results log" $?
grep -qx 'cfg  prompts=2  wer=0.0%  .=1/2/1  ,=1/1/1  ?=1/1/1' "$scratch/out"; expect "marks matched/reference/heard, WER with punctuation stripped; slnc and blank lines skipped" $?

echo "$L idx=1 ms=1 heard=true err=none text=Check_the_build_then,_run_the_tests_Did_it_pass." >"$scratch/off.log"
sp "$scratch/ref.txt" "$scratch/off.log"
grep -q ',=0/1/1' "$scratch/out" && grep -q '\.=0/1/1' "$scratch/out" && grep -q '?=0/1/0' "$scratch/out"; expect "a mark after the wrong word isn't matched" $?

echo "$L idx=1 ms=1 heard=true err=none text=Check_a_build_then_run_tests_did_it_pass" >"$scratch/wer.log"
sp "$scratch/ref.txt" "$scratch/wer.log"
grep -q 'wer=20.0%' "$scratch/out"; expect "WER counts a substitution and a deletion over 10 reference words" $?

sp "$scratch/ref.txt"; [[ $? == 2 ]]; expect "no log is usage, exit 2" $?
sp "$scratch/missing.txt" "$scratch/fmt.log"; [[ $? == 2 ]]; expect "an unreadable prompts file, exit 2" $?

echo "test-score-punct: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
