#!/usr/bin/env bash
# Self-test of run-self-tests.sh on a scratch folder: a failing test must fail the run and show why.
set -uo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
d="$(mktemp -d "${TMPDIR:-/tmp}/run-self-tests-test.XXXXXX")"; trap 'rm -rf "$d"' EXIT
pass=0 failn=0
ok() { if [[ $2 == 0 ]]; then pass=$((pass + 1)); else failn=$((failn + 1)); echo "FAIL - $1"; fi; }
run() { "$here/run-self-tests.sh" "$d" >"$d/out" 2>&1; }
run; [[ $? == 2 ]]; ok "no tests found exits 2" $?
echo 'exit 0' >"$d/test-a.sh"; run; ok "a passing test passes" $?
echo 'echo the reason; exit 1' >"$d/test-b.sh"; run; [[ $? == 1 ]]; ok "one failing test fails the run" $?
grep -F 'the reason' "$d/out" >/dev/null; ok "and its output is shown" $?
echo 'kill -9 $PPID; kill -9 $$' >"$d/test-b.sh"; run; [[ $? == 1 ]]; ok "a killed test fails the run" $?
echo "test-run-self-tests: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
