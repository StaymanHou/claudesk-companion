#!/usr/bin/env bash
# Self-test for probes/m5wp7/count-short-replies.py on its synthetic transcripts (probes/m5wp7/fixtures: made up, never
# the operator's). Pins: only the operator's own turns count (no tool result, meta, sidechain, slash command, task
# notification, interrupted marker, pasted block or `claude --print` run); case, commas and trailing punctuation fold;
# a message copied into a resumed session counts once; a phrase from one session is never printed; the real output's
# folder is gitignored. Exit 0 = all pass.
# shellcheck disable=SC2319
set -uo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
pass=0 failn=0
ok() { if [[ "$2" == 0 ]]; then echo "ok   - $1"; pass=$((pass + 1)); else echo "FAIL - $1"; failn=$((failn + 1)); fi; }
got="$(python3 -I "$here/count-short-replies.py" --root "$here/fixtures" --today 2026-12-23)"; rc=$?
want="$(printf '# own messages=10 sessions=2 short(<=6 words)=9\nphrase\tcount\tsessions\tshare_of_sessions\tlast_90_days\nyes\t3\t2\t100.0%%\t2\nok\t2\t2\t100.0%%\t2\nyes continue\t2\t2\t100.0%%\t2')"
[[ $rc == 0 && "$got" == "$want" ]]; ok "the fixture's counts" $?
[[ "$got" == "$want" ]] || diff <(echo "$want") <(echo "$got")
if grep -F 'only here' <<<"$got" >/dev/null; then false; else true; fi; ok "a phrase from a single session is never printed" $?
python3 -I "$here/count-short-replies.py" --root "$here/nothing-here" >/dev/null 2>&1; [[ $? == 2 ]]; ok "no transcripts → exit 2" $?
(cd "$here" && git check-ignore -q run-x/short-replies.tsv); ok "run-*/ is gitignored" $?
echo "test-count-short-replies: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
