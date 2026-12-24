#!/bin/bash
# WP4b Phase 2: the one-sitting biometric run. It drives the M1 probe harness, which left the tree at tag
# m1-probe-harness, so it runs only against a build from there. It prints to the terminal and saves nothing: the START /
# after / END counter lines in results-2026-12-09.log were typed in from its output. The agent fires each
# probe and waits for its result line in the harness's files/probe.log; the operator only touches /
# enrolls. Which modality unlocked the key comes from the per-modality acceptCrypto counters.
# Usage: probes/wp4b/biometric-sitting.sh (one phone on adb, debug harness installed, key created).
set -u
A=/opt/homebrew/bin/adb
P=com.claudesk.companion.probe.debug
M=$P/com.claudesk.companion.probe.MainActivity

log() { echo "[$(date +%H:%M:%S)] $*"; }
plog() { $A shell run-as $P cat files/probe.log </dev/null | cut -d' ' -f2-; }
nlines() { plog | wc -l | tr -d ' '; }
fire() { $A shell am start -n $M --es probe "$1" ${2:+--es regen "$2"} </dev/null >/dev/null 2>&1; }
fpcount() { $A shell dumpsys fingerprint </dev/null | grep -o -E '"count":[0-9]+' | head -1 | cut -d: -f2; }
counters() {
  local fp face
  fp=$($A shell dumpsys fingerprint </dev/null | grep -o -E '"acceptCrypto":[0-9]+' | head -1 | cut -d: -f2)
  face=$($A shell dumpsys face </dev/null | grep -o -E '"acceptCrypto":[0-9]+' | head -1 | cut -d: -f2)
  echo "fpAcceptCrypto=${fp:-?} faceAcceptCrypto=${face:-?}"
}
# wait_for <baseline-line-count> <egrep pattern> <timeout s>: prints the new lines once one matches
wait_for() {
  local base=$1 pat=$2 t=$3 i=0 new
  while ((i < t)); do
    new=$(plog | tail -n +$((base + 1)))
    if grep -qE "$pat" <<<"$new"; then printf '%s\n' "$new"; return 0; fi
    sleep 2; i=$((i + 2))
  done
  log "TIMEOUT waiting for /$pat/"; printf '%s\n' "$new"; return 1
}
wait_fp() { # wait_fp <count> <timeout>
  local want=$1 t=$2 i=0
  while ((i < t)); do [[ "$(fpcount)" == "$want" ]] && return 0; sleep 3; i=$((i + 3)); done
  log "TIMEOUT waiting for fingerprint count $want (now $(fpcount))"; return 1
}

log "START fingerprints=$(fpcount) $(counters)"

log "STEP A (fingerprint): crypt-reset + crypt -> 2 prompts (encrypt, decrypt)"
b=$(nlines); fire crypt-reset; sleep 1; fire crypt
wait_for "$b" 'PROBE crypt step=decrypt|result=(error|invalidated|init-error|no-key)' 240
log "after A: $(counters)"

log "STEP B (face): crypt -> 1 prompt (decrypt)"
sleep 3; b=$(nlines); fire crypt
wait_for "$b" 'PROBE crypt step=decrypt|result=(error|invalidated|init-error|no-key)' 240
log "after B: $(counters)"

base_fp=$(fpcount)
log "STEP C: waiting for a test fingerprint to be enrolled (count $base_fp -> $((base_fp + 1)))"
wait_fp $((base_fp + 1)) 900 && {
  log "enrolled: fingerprints=$(fpcount); firing crypt (expect invalidated, no prompt)"
  b=$(nlines); fire crypt
  wait_for "$b" 'PROBE crypt .*result=' 60
}

log "STEP D: waiting for the test fingerprint to be removed (count back to $base_fp)"
wait_fp "$base_fp" 900 && {
  log "removed: fingerprints=$(fpcount); keystore regen + crypt-reset + crypt -> 2 prompts"
  b=$(nlines); fire keystore true
  wait_for "$b" 'PROBE keystore' 30
  sleep 1; b=$(nlines); fire crypt-reset; sleep 1; fire crypt
  wait_for "$b" 'PROBE crypt step=decrypt|result=(error|invalidated|init-error|no-key)' 240
}
log "END fingerprints=$(fpcount) $(counters)"
