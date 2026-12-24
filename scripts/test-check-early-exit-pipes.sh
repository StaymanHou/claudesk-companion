#!/usr/bin/env bash
# Self-test of check-early-exit-pipes.sh on a scratch tree.
set -uo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
d="$(mktemp -d "${TMPDIR:-/tmp}/early-exit.XXXXXX")"; trap 'rm -rf "$d"' EXIT
mkdir -p "$d/scripts" "$d/probes/x"
pass=0 failn=0
ok() { # <name> <status>
  if [[ $2 == 0 ]]; then pass=$((pass + 1)); else failn=$((failn + 1)); echo "FAIL - $1"; fi
}
t() { # <want exit> <name>: the script on stdin
  cat >"$d/probes/x/a.sh"
  "$here/check-early-exit-pipes.sh" "$d" >"$d/out" 2>&1; local got=$?
  [[ $got == "$1" ]]; ok "$2 (exit $got)" $?
}
t 1 "a pipe into grep -q" <<<'adb logcat -d | grep -q foo'
t 1 "a negated pin" <<<'! cat x | grep -Eq foo; ok "pin" $?'
t 1 "the flag after another one" <<<'x | grep -i -F -q foo'
t 1 "grep -m1" <<<'x | grep -m1 -oE foo'
t 1 "--quiet" <<<'x | grep --quiet foo'
t 1 "inside a substitution" <<<'v="$(x | grep -m 1 foo)"'
t 1 "a pipe at the end of the line" <<'S'
x |
  grep -q foo
S
t 1 "a backslash before the pipe" <<'S'
x \
  | grep -q foo
S
grep -F 'probes/x/a.sh:1: ' "$d/out" >/dev/null; ok "a joined line is reported at its start" $?
t 0 "an or-list isn't a pipe" <<<'a || grep -q foo <<<"$x"'
t 0 "a here-string" <<<'grep -q foo <<<"$x"'
t 0 "a pipe into a grep that reads everything" <<<'x | grep foo >/dev/null'
t 0 "a pattern that starts with -q is after --" <<<'x | grep -F -- -q >/dev/null'
t 0 "a comment" <<<'# x | grep -q foo'
"$here/check-early-exit-pipes.sh" "$d/none" >/dev/null 2>&1; [[ $? == 2 ]]; ok "a missing root exits 2" $?
"$here/check-early-exit-pipes.sh" >"$d/out"; ok "the real tree has none" $?
echo "test-check-early-exit-pipes: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
