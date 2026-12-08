#!/usr/bin/env bash
# Self-test for probes/wp4/score-dictation.sh on synthetic prompts + PROBE lines.
# Needs no device. Exit 0 = all cases pass.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
score="$here/score-dictation.sh"
pass=0 failn=0
scratch="$(mktemp -d "${TMPDIR:-/tmp}/score-dictation-test.XXXXXX")"
trap 'rm -rf "$scratch"' EXIT

expect() { # <name> <want> <got>
  if [[ "$2" == "$3" ]]; then echo "ok   - $1"; pass=$((pass + 1)); else
    echo "FAIL - $1 (want '$2', got '$3')"; failn=$((failn + 1)); fi
}
line() { # <network> <idx> <err> <text>
  printf '12-08 10:00:00.000 1 1 I Companion: PROBE dictate recognizer=default network=%s idx=%s ms=900 conf=0.9 err=%s text=%s\n' "$@"
}
summary() { grep "^condition=$1 " "$scratch/out"; }
field() { sed -nE "s/.* $1=([^ ]+).*/\1/p"; }

printf 'run the five tests now\nshow me the git diff\nshow me the last three commits\n' >"$scratch/prompts"

# Online: prompt 1 identical except case/punctuation; 2 one substitution in 5 words; 3 digits for a number word.
{
  line online 1 none 'Run_the_five_tests,_now.'
  line online 2 none 'show_me_the_get_diff'
  line online 3 none 'show_me_the_last_3_commits'
  # Airplane: one recognizer error (counts as every reference word missed).
  line airplane 1 NETWORK ''
  # Noise that must be ignored.
  printf '12-08 10:00:00.000 1 1 I Companion: PROBE dictate network=online done=3/3\n'
  printf '12-08 10:00:00.000 1 1 I Companion: PROBE speech-caps available=true\n'
} >"$scratch/results"

"$score" "$scratch/prompts" "$scratch/results" >"$scratch/out"; rc=$?
expect "exits 0" 0 "$rc"
expect "online: 3 prompts scored" 3 "$(summary online | field n)"
expect "online: 16 reference words" 16 "$(summary online | field words)"
expect "online: 1 edit (get≠git; case, punctuation and 3=three ignored)" 1 "$(summary online | field edits)"
expect "online: 2 exact matches" 2 "$(summary online | field exact)"
expect "online: WER 1/16" 0.062 "$(summary online | field wer)"
expect "airplane: error counted as all words missed" 5 "$(summary airplane | field edits)"
expect "airplane: 1 error" 1 "$(summary airplane | field errors)"
expect "airplane: WER 1.000" 1.000 "$(summary airplane | field wer)"
grep -q '^miss online idx=2 ' "$scratch/out"; expect "misrecognition listed" 0 $?

# One substitution in 5 words → 0.200.
printf 'a b c d e\n' >"$scratch/p5"
line online 1 none 'a_b_x_d_e' >"$scratch/r5"
"$score" "$scratch/p5" "$scratch/r5" >"$scratch/out"
expect "one substitution in 5 words → 0.200" 0.200 "$(summary online | field wer)"

# Insertions and deletions count too: "a b c" vs "a c d d" → 1 deletion (b) + 2 insertions = 3.
printf 'a b c\n' >"$scratch/p3"
line online 1 none 'a_c_d_d' >"$scratch/r3"
"$score" "$scratch/p3" "$scratch/r3" >"$scratch/out"
expect "insertions + deletions → 3 edits" 3 "$(summary online | field edits)"

# --lenient folds spelling-only variants; the default doesn't.
printf 'check the oneplus and the trackpoint\n' >"$scratch/pl"
line online 1 none 'check_the_one_plus_and_the_track_point' >"$scratch/rl"
"$score" "$scratch/pl" "$scratch/rl" >"$scratch/out"
expect "raw: split compounds count as edits" 4 "$(summary online | field edits)"
"$score" --lenient "$scratch/pl" "$scratch/rl" >"$scratch/out"
expect "--lenient: split compounds fold to 0 edits" 0 "$(summary online | field edits)"

# Usage errors.
"$score" >/dev/null 2>&1; expect "no args → exit 2" 2 $?
"$score" "$scratch/prompts" /nonexistent >/dev/null 2>&1; expect "missing results → exit 2" 2 $?
: >"$scratch/empty"
"$score" "$scratch/prompts" "$scratch/empty" >/dev/null 2>&1; expect "no PROBE dictate lines → exit 1" 1 $?

echo "$pass passed, $failn failed"
[[ $failn -eq 0 ]]
