#!/usr/bin/env bash
# Self-test for probes/m4wp2/score-all.sh on synthetic probe logs (no device): a perfect transcript
# scores 0 % and 15/15 product terms; one with WP4's known mishearings scores worse and lists each
# miss as "reference → output"; a log without 10 prompt lines is skipped. Exit 0 = all cases pass.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
prompts="$here/../wp4/assets/dictation-prompts.txt"
pass=0 failn=0
d="$(mktemp -d "${TMPDIR:-/tmp}/score-all-test.XXXXXX")"
trap 'rm -rf "$d"' EXIT

expect() { # <name> <condition-exit>
  if [[ "$2" == 0 ]]; then echo "ok   - $1"; pass=$((pass + 1)); else echo "FAIL - $1"; failn=$((failn + 1)); fi
}

i=0
while IFS= read -r l; do
  [[ -z "$l" ]] && continue
  i=$((i + 1))
  base="recognizer=x seg=audio bias=false offline=false voice=p idx=$i ms=1 audioMs=10000"
  printf 'PROBE dictate network=perfect %s segments=2 empties=0 lostMs=0 partials=50 firstPartialMs=900 heard=true lastPartialWords=1 err=none text=%s\n' \
    "$base" "$(tr -s ' ' '_' <<<"$l")" >>"$d/perfect.log"
  printf 'PROBE dictate network=mangled %s segments=1 empties=0 lostMs=0 partials=40 firstPartialMs=1200 heard=true lastPartialWords=1 err=none text=%s\n' \
    "$base" "$(sed -E 's/Claudesk/cloud desk/g; s/FileVault/profile vault/g' <<<"$l" | tr -s ' ' '_')" >>"$d/mangled.log"
done <"$prompts"
head -3 "$d/perfect.log" >"$d/short.log"
{ head -9 "$d/perfect.log"; echo 'PROBE dictate network=perfect idx=10 err=no-audio-file text='; } >"$d/noaudio.log"

out="$(bash "$here/score-all.sh" "$d")"; rc=$?
expect "exits 0" "$rc"
grep -qxF '| perfect | 0.0 % | 0.0 % | 15/15 | 2.0 | 5.0 | 0.9 s | 0 |' <<<"$out"; expect "perfect row: 0 %, 15/15, 2 segments, 5 partials/s, 0.9 s" $?
grep -qE '^\| mangled \| 0\.9 % \| 0\.9 % \| 11/15 \|' <<<"$out"; expect "mangled row: worse WER, 11/15 terms" $?
grep -qF 'claudesk → cloud desk' <<<"$out" && grep -qF 'filevault → profile vault' <<<"$out"; expect "misses listed as reference → output" $?
! grep -q '^| short ' <<<"$out"; expect "a log without 10 prompt lines is skipped" $?

grep -qE '^\| noaudio \| .* \| 2\.0 \| 5\.0 \| 0\.9 s \| 1 \|$' <<<"$out"; expect "an error line without figures counts as one error and doesn't stop the scorer" $?
grep -qxF 'PROSE mangled 40 1,200–1,200 1,200' <<<"$out"; expect "the prose figures: mean partials, first-partial range and median" $?

echo "test-score-all: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
