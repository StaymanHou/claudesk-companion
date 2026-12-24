#!/usr/bin/env bash
# Runs every self-test in scripts/ (test-*.sh) side by side; the gate's last step. Each has its own scratch folder and
# a stub adb, so they share nothing and need no phone. Prints one line per test, and the whole output of one that fails.
#   scripts/run-self-tests.sh [dir]     # dir defaults to scripts/
# Exit: 0 all passed, 1 one failed or left no exit code, 2 none found.
set -uo pipefail
dir="${1:-$(cd "$(dirname "$0")" && pwd)}"
out="$(mktemp -d "${TMPDIR:-/tmp}/self-tests.XXXXXX")"; trap 'rm -rf "$out"' EXIT
tests=()
for t in "$dir"/test-*.sh; do [[ -f "$t" ]] && tests+=("$t"); done
[[ ${#tests[@]} -gt 0 ]] || { echo "run-self-tests: no test-*.sh in $dir" >&2; exit 2; }
for t in "${tests[@]}"; do
  n="$(basename "$t")"
  { bash "$t" >"$out/$n.out" 2>&1 </dev/null; echo $? >"$out/$n.rc"; } &
done
wait
fail=0
for t in "${tests[@]}"; do
  n="$(basename "$t")"
  rc="$(cat "$out/$n.rc" 2>/dev/null)"
  if [[ "$rc" == 0 ]]; then echo "ok   - $n"; else
    echo "FAIL - $n (exit ${rc:-none})"; sed 's/^/       /' "$out/$n.out"; fail=1
  fi
done
echo "run-self-tests: ${#tests[@]} self-test(s)"
exit $fail
