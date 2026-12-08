#!/usr/bin/env bash
# Scores WP4.3 dictation: the harness's `PROBE dictate … text=…` logcat lines against
# the intended prompts. Word error rate (WER) = word-level edit distance (substitutions
# + insertions + deletions) / reference words, per network condition.
#
#   probes/wp4/score-dictation.sh [--lenient] probes/wp4/assets/dictation-prompts.txt <logcat-dump>
#
# --lenient also folds spelling-only variants on both sides ("one plus" = "oneplus",
# "track point", "hand off", "key store", "file vault", "tail scale", "log in",
# "okay" = "ok", "we will" = "we'll", "i will" = "i'll", "logcats" = "logcat").
#
# Normalization (both sides): lower-case; punctuation → space (apostrophes kept);
# digit tokens 0-20 → number words; the harness's `_` (its space encoding) → space.
# A recognizer error scores as every reference word missed.
#
# Output: one `condition=<network> n= words= edits= wer= exact= errors=` line per
# condition, then one `miss <network> idx=<i> …` line per non-exact prompt.
# Exit codes: 0 scored, 1 no PROBE dictate result lines, 2 usage / missing input.
set -uo pipefail

lenient=0
if [[ "${1:-}" == "--lenient" ]]; then lenient=1; shift; fi
[[ $# -eq 2 && -f "$1" && -f "$2" ]] || { echo "usage: $0 [--lenient] <prompts.txt> <logcat-dump>" >&2; exit 2; }

grep -q 'PROBE dictate .* idx=[0-9]' "$2" || { echo "no PROBE dictate result lines in $2" >&2; exit 1; }

awk -v lenient="$lenient" '
function fold(s) {
  s = " " s " "
  gsub(/ one plus /, " oneplus ", s); gsub(/ track point /, " trackpoint ", s)
  gsub(/ hand off /, " handoff ", s); gsub(/ key store /, " keystore ", s)
  gsub(/ file vault /, " filevault ", s); gsub(/ tail scale /, " tailscale ", s)
  gsub(/ log in /, " login ", s); gsub(/ okay /, " ok ", s); gsub(/ logcats /, " logcat ", s)
  gsub(/ we will /, " we'"'"'ll ", s); gsub(/ i will /, " i'"'"'ll ", s)
  sub(/^ /, "", s); sub(/ $/, "", s)
  return s
}
function norm(s,   n, i, w, out, nums) {
  split("zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen twenty", nums, " ")
  s = tolower(s)
  gsub(/_/, " ", s)
  gsub(/[^a-z0-9'"'"' ]/, " ", s)
  n = split(s, w, " ")
  out = ""
  for (i = 1; i <= n; i++) {
    if (w[i] ~ /^[0-9]+$/ && w[i] + 0 <= 20) w[i] = nums[w[i] + 1]
    out = out (out == "" ? "" : " ") w[i]
  }
  return lenient ? fold(out) : out
}
# Word-level Levenshtein distance.
function dist(a, b,   na, nb, x, y, i, j, d, c) {
  na = split(a, x, " "); nb = split(b, y, " ")
  for (i = 0; i <= na; i++) d[i, 0] = i
  for (j = 0; j <= nb; j++) d[0, j] = j
  for (i = 1; i <= na; i++)
    for (j = 1; j <= nb; j++) {
      c = d[i - 1, j - 1] + (x[i] != y[j])
      if (d[i - 1, j] + 1 < c) c = d[i - 1, j] + 1
      if (d[i, j - 1] + 1 < c) c = d[i, j - 1] + 1
      d[i, j] = c
    }
  return d[na, nb]
}
FNR == NR { if ($0 ~ /[^[:space:]]/) ref[++nref] = norm($0); next }
/PROBE dictate / && / idx=[0-9]/ {
  net = $0; sub(/.* network=/, "", net); sub(/ .*/, "", net)
  idx = $0; sub(/.* idx=/, "", idx); sub(/ .*/, "", idx); idx += 0
  err = $0; sub(/.* err=/, "", err); sub(/ .*/, "", err)
  hyp = ""; if ($0 ~ / text=/) { hyp = $0; sub(/.* text=/, "", hyp) }
  if (!(idx in ref)) next
  r = ref[idx]; nw = split(r, tmp, " ")
  if (err != "none") { e = nw; errors[net]++ } else { h = norm(hyp); e = dist(r, h) }
  if (!(net in n)) order[++nnet] = net
  n[net]++; words[net] += nw; edits[net] += e
  if (e == 0 && err == "none") exact[net]++
  else misses[++nmiss] = sprintf("miss %s idx=%d err=%s edits=%d ref=\"%s\" got=\"%s\"", net, idx, err, e, r, (err == "none" ? h : ""))
}
END {
  for (k = 1; k <= nnet; k++) {
    c = order[k]
    printf "condition=%s n=%d words=%d edits=%d wer=%.3f exact=%d errors=%d\n", c, n[c], words[c], edits[c], (words[c] ? edits[c] / words[c] : 0), exact[c] + 0, errors[c] + 0
  }
  for (k = 1; k <= nmiss; k++) print misses[k]
}
' "$1" "$2"
