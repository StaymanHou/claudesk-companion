#!/usr/bin/env bash
# Self-test for probes/m5wp1/score-cer.py: identical → 0, one substitution in 10 characters → 0.1,
# an empty transcript → 1.0, a missing prompt → 1.0 and named, punctuation/underscores/case ignored.
set -uo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
d="$(mktemp -d)"; trap 'rm -rf "$d"' EXIT
fail=0
printf '%s\n' '一二三四五六七八九十。' '你好，世界！' 'Fix the README 文件' '缺少的一句' >"$d/p.txt"
cat >"$d/r.log" <<'L'
PROBE dictate network=t lang=zh-CN idx=1 err=none text=一二三四五六七八九拾
PROBE dictate network=t lang=zh-CN idx=2 err=none text=
PROBE dictate network=t lang=zh-CN idx=3 err=none text=fix_the_readme_文件。
L
out="$(python3 -I "$here/score-cer.py" "$d/p.txt" "$d/r.log")"; rc=$?
check() { if grep -F -- "$1" >/dev/null <<<"$out"; then echo "ok   $2"; else echo "FAIL $2"; fail=1; fi; }
[[ $rc == 0 ]] && echo "ok   exit 0" || { echo "FAIL exit $rc"; fail=1; }
check "idx=1 ref_chars=10 cer=0.100" "one substitution in 10 chars = 0.1"
check "idx=2 ref_chars=4 cer=1.000" "empty transcript = 1.0"
check "idx=3 ref_chars=14 cer=0.000" "punctuation, underscores and case ignored"
check "idx=4 ref_chars=5 cer=1.000 missing" "missing prompt = 1.0, named"
check "mean_cer=0.525 prompts=4 lines=3 heard=2" "mean over all prompts; heard counts non-empty transcripts only"
printf '%s\n' 'abc' >"$d/p1.txt"; echo 'PROBE dictate network=t idx=1 text=abc' >"$d/r1.log"
o1="$(python3 -I "$here/score-cer.py" "$d/p1.txt" "$d/r1.log")"
grep -F "cer=0.000" >/dev/null <<<"$o1" && echo "ok   identical = 0" || { echo "FAIL identical"; fail=1; }
python3 -I "$here/score-cer.py" "$d/p.txt" >/dev/null 2>&1; [[ $? == 2 ]] && echo "ok   usage exit 2" || { echo "FAIL usage"; fail=1; }
[[ $fail == 0 ]] && echo "test-score-cer: PASS" || echo "test-score-cer: FAILED"
exit "$fail"
