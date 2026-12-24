#!/usr/bin/env bash
# M4 WP2: scores every probes/m4wp2/results/<config>.log that has 10 prompt lines and prints the
# table that goes into probes.md §M4 WP2:
#   config | WER raw | WER lenient | product terms right/15 | segments/prompt | partials/s | first partial | errors
# WER comes from probes/wp4/score-dictation.sh (the WP4 scorer, unchanged). Product terms are the
# project words in the prompt set; for each miss, the aligned recognizer output is listed (the
# VocabularyFixups candidates).
#
#   bash probes/m4wp2/score-all.sh [results-dir]
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
dir="${1:-$here/results}"
prompts="$here/../wp4/assets/dictation-prompts.txt"
scorer="$here/../wp4/score-dictation.sh"

printf '| config | WER raw | WER lenient | product terms | segments/prompt | partials/s | first partial (median) | errors |\n'
printf '|---|---|---|---|---|---|---|---|\n'
misses="" prose=""
for f in "$dir"/*.log; do
  n="$(grep -c 'PROBE dictate .* idx=' "$f" || true)"
  [[ "$n" -eq 10 ]] || continue
  raw="$(bash "$scorer" "$prompts" "$f" | awk '/^condition=/{sub(/.*wer=/,""); sub(/ .*/,""); print}')"
  len="$(bash "$scorer" --lenient "$prompts" "$f" | awk '/^condition=/{sub(/.*wer=/,""); sub(/ .*/,""); print}')"
  row="$(python3 -I - "$prompts" "$f" <<'PY'
import re, sys, statistics, difflib
TERMS = ["claudesk", "filevault", "tailscale", "adb", "oneplus", "pixel", "logcat", "keystore", "trackpoint", "handoff"]
refs = [l.strip() for l in open(sys.argv[1]) if l.strip()]
def words(s):
    return re.sub(r"[^a-z0-9' ]", " ", s.lower().replace("_", " ")).split()
segs, partials, rates, firsts, errs, right, total, miss = [], [], [], [], 0, 0, 0, []
mean = lambda v: statistics.mean(v) if v else 0
for line in open(sys.argv[2]):
    m = re.search(r"PROBE dictate .* idx=(\d+) ", line)
    if not m:
        continue
    f = dict(kv.split("=", 1) for kv in line.split("text=")[0].split() if "=" in kv)
    hyp = line.split("text=", 1)[1].strip() if "text=" in line else ""
    if f.get("err") != "none":
        errs += 1
    # An error line can lack the figures (`no-audio-file`): it counts as an error, and its words as misses.
    if int(f.get("audioMs", 0)) > 0:
        segs.append(int(f.get("segments", 0)))
        partials.append(int(f.get("partials", 0)))
        rates.append(partials[-1] / (int(f["audioMs"]) / 1000))
    if int(f.get("firstPartialMs", -1)) >= 0:
        firsts.append(int(f["firstPartialMs"]))
    r, h = words(refs[int(m.group(1)) - 1]), words(hyp)
    sm = difflib.SequenceMatcher(a=r, b=h, autojunk=False)
    for i, w in enumerate(r):
        if w not in TERMS:
            continue
        total += 1
        got = None
        for tag, a0, a1, b0, b1 in sm.get_opcodes():
            if a0 <= i < a1:
                got = w if tag == "equal" else " ".join(h[b0:b1]) or "(dropped)"
        if got == w:
            right += 1
        else:
            miss.append(f"{w} → {got}")
print(f"{right}/{total}|{mean(segs):.1f}|{mean(rates):.1f}|{(statistics.median(firsts)/1000 if firsts else -1):.1f} s|{errs}")
if firsts:  # the prose figures of probes.md §M4 WP2 "Partials per prompt"
    print(f"PROSE {mean(partials):.0f} {min(firsts):,}–{max(firsts):,} {statistics.median(firsts):,.0f}")
print("MISSES " + "; ".join(miss))
PY
)"
  label="$(basename "$f" .log)"
  IFS='|' read -r terms seg rate first errs <<<"$(head -1 <<<"$row")"
  printf '| %s | %.1f %% | %.1f %% | %s | %s | %s | %s | %s |\n' "$label" "$(bc -l <<<"$raw*100")" "$(bc -l <<<"$len*100")" "$terms" "$seg" "$rate" "$first" "$errs"
  p="$(sed -n 's/^PROSE //p' <<<"$row")"; [[ -n "$p" ]] && prose+="PROSE $label $p"$'\n'
  misses+="$label: $(tail -1 <<<"$row" | sed 's/^MISSES //')"$'\n'
done
printf '\nProduct-term misses (reference → recognizer output):\n%s\n%s' "$misses" "$prose"
