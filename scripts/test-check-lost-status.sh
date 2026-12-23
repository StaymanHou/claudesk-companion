#!/usr/bin/env bash
# Self-test of check-lost-status.sh on a scratch tree.
set -uo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
d="$(mktemp -d "${TMPDIR:-/tmp}/lost-status.XXXXXX")"; trap 'rm -rf "$d"' EXIT
mkdir -p "$d/scripts" "$d/probes/x"
pass=0 failn=0
t() { # <want exit> <name>: the line on stdin, as a script
  cat >"$d/probes/x/a.sh"
  "$here/check-lost-status.sh" "$d" >"$d/out" 2>&1; local got=$?
  if [[ $got == "$1" ]]; then pass=$((pass + 1)); else failn=$((failn + 1)); echo "FAIL - $2 (exit $got)"; fi
}
t 1 "a substitution in the message" <<'S'
[[ a == b ]]; check "x ($(echo hi))" $?
S
t 1 "with quotes inside the substitution" <<'S'
  check "x ($(tr '\n' ';' <"$out/a b"))" $?
S
t 1 "after a passing check on the same line" <<'S'
true; ok "fine" $?; [[ a == b ]]; ok "x $(echo hi)" $?
S
t 0 "the status saved first" <<'S'
[[ a == b ]]; st=$?; check "x ($(echo hi))" $st
S
t 0 "a substitution in the test, not the message" <<'S'
[[ "$(echo hi)" == hi ]]; check "x" $?
S
t 0 "arithmetic keeps the status" <<'S'
[[ a == b ]]; check "x $((1 + 2)) s" $?
S
t 0 "single quotes and an escaped substitution are text" <<'S'
false; ok 'never in $(…)' $?; false; ok "never in \$(…)" $?
S
t 0 "ok as another command's argument" <<'S'
end="$(pair_end ok "$(payload ok)" x 40)"; r=$?
S
t 1 "after then" <<'S'
if true; then check "x $(echo hi)" $?; fi
S
t 0 "a substitution after the status" <<'S'
false; expect "x" 1 $? "$(echo hi)"
S
"$here/check-lost-status.sh" "$d/none" >/dev/null 2>&1; [[ $? == 2 ]] && pass=$((pass + 1)) || { failn=$((failn + 1)); echo "FAIL - a missing root"; }
"$here/check-lost-status.sh" >/dev/null; [[ $? == 0 ]] && pass=$((pass + 1)) || { failn=$((failn + 1)); echo "FAIL - the real tree has none"; }
grep -F './scripts/check-lost-status.sh' "$here/verify-auto.sh" >/dev/null && pass=$((pass + 1)) || { failn=$((failn + 1)); echo "FAIL - the gate runs it"; }
echo "test-check-lost-status: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
