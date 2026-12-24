#!/usr/bin/env bash
# Self-test for probes/check-probes.sh. It runs the check against a scratch copy
# of the notes, so the real repo is never modified. It needs no device: the
# account name stands in for "a real name" because it is always present at
# runtime. Exit 0 = all cases pass.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
repo="$(cd "$here/.." && pwd)"
check="$here/check-probes.sh"
acct="$(id -un)"
pass=0 failn=0

pool="" pool_pid=""
trap 'kill "$pool_pid" 2>/dev/null; rm -rf "$pool"' EXIT

fresh() {
  find "${scratch:?}" -mindepth 1 -delete  # dot-directories too: a leftover .gradle leaked into the next case
  mkdir -p "$scratch/workflow-system/product"
  # Without the gitignored bulk data (TTS audio, soak captures): regenerable, and copying it per case
  # more than doubled this test's runtime (M4 WP2).
  rsync -a --exclude 'm4wp2/audio/' --exclude 'run-*/' "$repo/probes/" "$scratch/probes/"
  cp "$repo/workflow-system/product/probes.md" "$scratch/workflow-system/product/probes.md"
  cp "$repo/workflow-system/product/arch.md" "$repo/workflow-system/product/roadmap.md" "$scratch/workflow-system/product/"
  cp "$repo/CLAUDE.md" "$scratch/CLAUDE.md"
  mkdir -p "$scratch/scripts"; cp -p "$repo/scripts/"* "$scratch/scripts/"
  # The name scan lists files through git, so the copy is a repository with the same ignore rules (nothing committed).
  cp "$repo/.gitignore" "$scratch/.gitignore"; git -C "$scratch" init -q
}
# stub <tool> <shell line>: puts a fake <tool> first on PATH for `stubbed` runs, outside the scanned copy
stub() { mkdir -p "$pool/stub.$1"; printf '#!/bin/sh\n%s\n' "$2" >"$pool/stub.$1/$1"; chmod +x "$pool/stub.$1/$1"; }
stubbed() { local t="$1"; shift; PATH="$pool/stub.$t:$PATH" run "$@"; }
run() { CHECK_PROBES_ROOT="$scratch" "$check" "$@"; }
expect() { # <name> <want-exit> <got-exit> [extra-condition-result]
  if [[ "$2" == "$3" && "${4:-0}" == 0 ]]; then echo "ok   - $1"; pass=$((pass + 1)); else
    echo "FAIL - $1 (want exit $2, got $3)"; failn=$((failn + 1)); fi
}

# 0. The guards' and drivers' own self-tests. Each has its own temp folder and a stub adb, so they share nothing and run
# POOL at a time in the background while the numbered cases below run (2026-12-23: the suite had reached 568 s, close to
# the Bash tool's 600 s cap). Every one still runs, and one that leaves no exit code fails.
POOL="${POOL:-4}"
pool="$(mktemp -d "${TMPDIR:-/tmp}/check-probes-pool.XXXXXX")"
names=() count=0
queue() { # <script> <name>
  printf '%s\n' "$1" >"$pool/$count.script"; names+=("$2"); count=$((count + 1))
}
report() { # <index>: its verdict, with its FAIL lines when it failed
  local rc="no exit code"
  [[ -s "$pool/$1.rc" ]] && rc="$(cat "$pool/$1.rc")"
  [[ "$rc" == 0 ]] || grep -E -A15 '^FAIL' "$pool/$1.out" 2>/dev/null | sed -n 's/^/       /;1,40p'
  expect "${names[$1]}" 0 "$rc"
}
# The two longest first (tls-echo mostly waits out 10 s client timeouts).
queue "$here/m5wp1/test-tls-echo.sh" "m5wp1: test-tls-echo.sh passes (no wildcard bind, mutual TLS with a pinned client certificate, no address printed)"
queue "$here/../scripts/test-check-adb-input-safety.sh" "input safety: test-check-adb-input-safety.sh passes"
queue "$here/../scripts/test-check-manifest-permissions.sh" "perm: test-check-manifest-permissions.sh passes"
queue "$here/../scripts/test-verify-auto.sh" "gate: test-verify-auto.sh passes"
queue "$here/../scripts/test-check-lost-status.sh" "checks: test-check-lost-status.sh passes (a check that loses its status is caught)"
queue "$here/../scripts/test-check-early-exit-pipes.sh" "checks: test-check-early-exit-pipes.sh passes (a pipe into grep -q / -m is caught)"
queue "$here/../scripts/test-run-self-tests.sh" "gate: test-run-self-tests.sh passes (a failing self-test fails the run)"
queue "$here/../scripts/test-check-ui-safe-area.sh" "ui: test-check-ui-safe-area.sh passes"
queue "$here/../scripts/test-check-ime-bridge.sh" "ime: test-check-ime-bridge.sh passes"
queue "$here/../scripts/test-check-hid-hello.sh" "hid: test-check-hid-hello.sh passes"
queue "$here/../scripts/test-check-vault-selftest.sh" "vault: test-check-vault-selftest.sh passes"
queue "$here/m3wp3/test-drive-sheet.sh" "m3wp3: test-drive-sheet.sh passes"
queue "$here/m3wp4/test-drive-unlock.sh" "m3wp4: test-drive-unlock.sh passes (release app refused before any adb call)"
queue "$here/wp4/test-score-dictation.sh" "dictation: test-score-dictation.sh passes"
queue "$here/m2wp4/test-drive-keyboard.sh" "m2wp4: test-drive-keyboard.sh passes"
queue "$here/m2wp5/test-drive-pointer.sh" "m2wp5: test-drive-pointer.sh passes (mac refuses before any call)"
queue "$here/m4wp2/test-score-all.sh" "m4wp2: test-score-all.sh passes (matrix table + product-term misses)"
queue "$here/m4wp2/test-run-probe.sh" "m4wp2: test-run-probe.sh passes (Play Protect abort, no-start abort, install once, LANG_TAG + download)"
queue "$here/m4wp1/test-drive-focus.sh" "m4wp1: test-drive-focus.sh passes (greenlight first, Claudesk scratch guard, AX parser, burst diff)"
queue "$here/m4wp3/test-drive-companion.sh" "m4wp3: test-drive-companion.sh passes (Compose control nodes, log checks, usage sheet + DataStore decoder, driver shape)"
queue "$here/m5wp8/test-drive-dictation-link.sh" "m5wp8: test-drive-dictation-link.sh passes (check-delivery pairs segments with deliver_text, face and tone readers, locked phone and release app refused before any intent, nothing played aloud, the dry run off only where nothing is touched)"
queue "$here/m4wp2/test-score-punct.sh" "m4wp2: test-score-punct.sh passes (M4 WP9 punctuation scorer: marks after aligned words, WER without punctuation)"
queue "$here/m5wp1/test-score-cer.sh" "m5wp1: test-score-cer.sh passes (zh CER: punctuation-blind, missing = 1.0, heard counts transcripts)"
queue "$here/test-lib-link-hygiene.sh" "lib-link-hygiene: test-lib-link-hygiene.sh passes (missing/empty files fail, IPv4/IPv6/.local/64-hex leaks fail, clock times pass)"
queue "$here/m5wp4/test-drive-link.sh" "m5wp4: test-drive-link.sh passes (usage, Claudesk's ports, two phones, locked phone and release app in front refused before any intent; export's StrongBox/unlocked/P-256 checks; hygiene; hidDisconnect on every start, no adb input)"
queue "$here/m5wp5/test-drive-pair.sh" "m5wp5: test-drive-pair.sh passes (usage, Claudesk's ports, two phones, locked phone and release app in front refused before any intent; no adb input, hidDisconnect on every start, the URI never echoed)"
queue "$here/m5wp5/test-drive-panel.sh" "m5wp5: test-drive-panel.sh passes (usage, ports, two phones, locked phone and release app refused before any intent; dry_tap only, relaunch only with hidDisconnect, dry run off at exit, no screenshot of the scanner)"
queue "$here/m5wp6/test-drive-companion-link.sh" "m5wp6: test-drive-companion-link.sh passes (usage, ports, two phones, locked phone and release app refused before any intent; nodes.py reads merged tiles, keys' states and the notice, refuses a missing dump; dry_tap only, relaunch only with hidDisconnect + hidDryRun, one tailnet bind, link_up proves the stand-in got the phone)"
queue "$here/m5wp5/test-drive-allow.sh" "m5wp5: test-drive-allow.sh passes (usage, two phones, locked phone and release app in front refused before any change; one dry_tap, TEST-NET seed, the grant and user-fixed flag restored at exit)"
queue "$here/m6wp2/test-drive-rc.sh" "m6wp2: test-drive-rc.sh passes (usage, ports, two phones, locked phone and release app refused before any intent; real only with ALLOW_OPEN=1 and an ID file, never in all; the open recorded, not done)"
queue "$here/m5wp7/test-count-short-replies.sh" "m5wp7: test-count-short-replies.sh passes (only the operator's own turns, folded, once per uuid; single-session phrases never printed; output gitignored)"
queue "$here/m5wp9/test-check-refusals.sh" "m5wp9: test-check-refusals.sh passes (an unpaired client that gets data or an open connection fails, nothing listening proves nothing, wildcard listeners fail)"
queue "$here/m5wp9/test-drive-real.sh" "m5wp9: test-drive-real.sh passes (usage, two phones, adb over Wi-Fi, locked phone and release app refused before anything is done; dev build and scratch workspace checked before Dictate)"
queue "$here/m5wp10/test-day.sh" "m5wp10: test-day.sh passes (the day's link counts, every counted line has a producer, a leaked address fails)"
queue "$here/m5wp1/test-manifest-sources.sh" "m5wp1: test-manifest-sources.sh passes (who adds each permission; stripped ones marked; CAMERA printed)"
i=0
while [[ $i -lt $count ]]; do echo "$i"; i=$((i + 1)); done |
  POOL_DIR="$pool" xargs -P "$POOL" -n 1 bash -c '"$(cat "$POOL_DIR/$0.script")" >"$POOL_DIR/$0.out" 2>&1 </dev/null; echo $? >"$POOL_DIR/$0.rc"; echo "${SECONDS}s $(basename "$(cat "$POOL_DIR/$0.script")")" >"$POOL_DIR/$0.took"' &
pool_pid=$!

cases_a() {
# 1. The real notes pass, with every approved phase enforced.
"$check" >/dev/null; expect "real notes pass" 0 $?

# 2. A planted real name is caught, and the report never prints the name.
fresh; printf 'leak: %s\n' "$acct" >>"$scratch/probes/wp1/cold-boot-steps.md"
out="$(run)"; rc=$?
grep -qF -- "$acct" <<<"$out"; leaked=$?
grep -q 'probes/wp1/cold-boot-steps.md:' <<<"$out"; located=$?
expect "planted name caught" 1 $rc
expect "report names file:line" 0 $located
expect "report does not print the name" 1 $leaked

# 2b. Gitignored build output is skipped; the same name in tracked harness source is caught.
fresh; mkdir -p "$scratch/probes/harness/app/build/tmp" "$scratch/probes/harness/.gradle" "$scratch/probes/harness/app/src"
printf 'path: /Users/%s/x\n' "$acct" >"$scratch/probes/harness/app/build/tmp/out.txt"
printf 'path: /Users/%s/x\n' "$acct" >"$scratch/probes/harness/.gradle/cache.txt"
printf 'sdk.dir=/Users/%s/sdk\n' "$acct" >"$scratch/probes/harness/local.properties"
printf 'PK\003\004\000\000binary' >"$scratch/probes/harness/${acct}-wrapper.jar"
run >/dev/null; expect "build output / local.properties / binary files skipped" 0 $?
printf '// %s\n' "$acct" >"$scratch/probes/harness/app/src/Main.kt"
out="$(run)"; rc=$?
grep -q 'probes/harness/app/src/Main.kt:' <<<"$out"; expect "name in tracked harness source caught" 1 $rc $?

# 3. A <placeholder> equal to a real name is allowed.
fresh; printf 'host: <%s>\n' "$acct" >>"$scratch/workflow-system/product/probes.md"
run >/dev/null; expect "<placeholder> allowed" 0 $?

# 4. An approved phase's verdict can't be silently dropped.
fresh; sed -i '' '/^\*\*FileVault verdict:\*\*/d' "$scratch/workflow-system/product/probes.md"
run >/dev/null; expect "dropped wp1-p1 verdict caught" 1 $?

# 4b. WP3 Phase 1: the toolchain record can't revert to the stub.
fresh; sed -i '' 's/^- \*\*Toolchain:\*\* .*/- **Toolchain:** _recorded in WP3.1_./' "$scratch/workflow-system/product/probes.md"
run >/dev/null; expect "reverted wp3-p1 toolchain line caught" 1 $?

# 4c. WP4 Phase 1: the Pixel deferral and the <oneplus> PROBE record can't be dropped.
fresh; sed -i '' '/^- \*\*Pixel 8a:\*\* deferred to Milestone 3/d' "$scratch/workflow-system/product/probes.md"
run --complete wp4-p1 >/dev/null; expect "dropped wp4-p1 Pixel deferral caught" 1 $?
# The backtick is a literal Markdown code span, not an expansion.
fresh
# shellcheck disable=SC2016
sed -i '' 's/`PROBE keystore sdk=28 /`keystore sdk=28 /' "$scratch/workflow-system/product/probes.md"
run --complete wp4-p1 >/dev/null; expect "mangled wp4-p1 PROBE line caught" 1 $?

# 4d. WP4 Phase 2: the dictation table must match what the scorer computes from the saved results.
fresh; sed -i '' 's/| \*\*14\.2 %\*\* |/| **9.9 %** |/' "$scratch/workflow-system/product/probes.md"
run --complete wp4-p2 >/dev/null; expect "edited wp4-p2 WER (≠ scorer) caught" 1 $?
fresh; sed -i '' '/^- \*\*Offline (airplane mode/d' "$scratch/workflow-system/product/probes.md"
run --complete wp4-p2 >/dev/null; expect "dropped wp4-p2 offline verdict caught" 1 $?

# 4e. WP4 Phase 3: the HID finding and the streaming WER can't drift.
fresh
# shellcheck disable=SC2016  # literal Markdown backticks
sed -i '' 's/no `HidDeviceService`/a HidDeviceService/' "$scratch/workflow-system/product/probes.md"
run --complete wp4-p3 >/dev/null; expect "softened wp4-p3 HID finding caught" 1 $?
fresh; sed -i '' 's/lenient WER 16\.7 %/lenient WER 6.7 %/' "$scratch/workflow-system/product/probes.md"
run --complete wp4-p3 >/dev/null; expect "edited wp4-p3 streaming WER caught" 1 $?
fresh; junk="$(printf 'junk %.0s' $(seq 1 60))"; sed -i '' -E "s/(text=).*/\1$junk/" "$scratch/probes/wp4/results-2026-12-08.log"
out="$(run --complete wp4-p2)"; rc=$?; grep -E 'online WER differs .*scorer: [1-9][0-9]{2}\.[0-9] %' <<<"$out" >/dev/null
expect "a WER of 100 % or more is computed, not read as none" 1 $rc $?
}

cases_names() {
# 2c. The scan covers everything git tracks or would track, and commit messages; not only probes/.
fresh; mkdir -p "$scratch/workflow-system/state/wip"; printf 'seen on %s\n' "$acct" >"$scratch/workflow-system/state/wip/x.md"
out="$(run)"; rc=$?; grep -F 'workflow-system/state/wip/x.md:1' <<<"$out" >/dev/null; expect "a name in a new WIP note caught" 1 $rc $?
fresh; mkdir -p "$scratch/app/build"; printf '%s\n' "$acct" >"$scratch/app/build/kept.txt"; git -C "$scratch" add -f app/build/kept.txt
out="$(run)"; rc=$?; grep -F 'app/build/kept.txt:1' <<<"$out" >/dev/null; expect "a name in a tracked file under an ignored folder caught" 1 $rc $?
fresh; git -C "$scratch" -c user.name=t -c user.email=t@t commit -q --allow-empty -m "fix" -m "seen on $acct"
out="$(run)"; rc=$?; grep -E 'appears at commit [0-9a-f]+:3' <<<"$out" >/dev/null; expect "a name in a commit message caught" 1 $rc $?
grep -qF -- "$acct" <<<"$out"; expect "and the report doesn't print it" 1 $?
fresh; printf 'https://github.com/%s/x\n' "$acct" >"$scratch/link.md"
run >/dev/null; expect "the owner in a GitHub link is allowed" 0 $?
printf 'https://github.com/%s/x by %s\n' "$acct" "$acct" >"$scratch/link.md"
run >/dev/null; expect "… but not the same name beside it" 1 $?
# A name that was in one commit only: today's files are clean, but a push would publish it.
fresh; local g=(git -C "$scratch" -c user.name=t -c user.email=t@t)
"${g[@]}" commit -q --allow-empty -m base; "${g[@]}" update-ref refs/remotes/origin/main HEAD
printf 'one\nseen on %s\n' "$acct" >"$scratch/gone.md"; "${g[@]}" add gone.md; "${g[@]}" commit -q -m "add" -- gone.md
"${g[@]}" rm -q gone.md; "${g[@]}" commit -q -m "remove" -- gone.md
run >/dev/null; expect "a name only in an older commit passes the plain check" 0 $?
out="$(run --pushing HEAD)"; rc=$?
[[ "$(grep -c 'appears at' <<<"$out")" == 1 ]] && grep -E 'appears at commit [0-9a-f]+ gone\.md:2$' <<<"$out" >/dev/null; expect "… and --pushing catches it, with its commit, file and line" 1 $rc $?
"${g[@]}" update-ref refs/remotes/origin/main HEAD; run --pushing HEAD >/dev/null; expect "--pushing leaves alone what the remote already has" 0 $?
"${g[@]}" tag -a t1 -m "from $acct"; run --pushing t1 >/dev/null; expect "a name in a pushed tag's text caught" 1 $?
run --pushing nosuch >/dev/null; expect "--pushing an unknown revision fails" 1 $?
fresh; rm -rf "$scratch/.git"; run >/dev/null; expect "no file list (not a git repository) fails" 1 $?
# 2d. The name sources: the tailnet and an attached phone count, and a source that can't be read fails. The made-up names
# are built at run time: written out, this file (it is in the scanned copy) would hold them itself.
local suffix="tail$$.ts.example" peer="peerhost-$$" serial="SERIAL$$" t
caught() { # <stubbed tool> <name of the case>: exactly a.md:1 is reported
  out="$(stubbed "$1")"; rc=$?
  [[ "$(grep -c 'appears at' <<<"$out")" == 1 ]] && grep -F 'appears at a.md:1' <<<"$out" >/dev/null; expect "$2" 1 $rc $?
}
fresh; stub tailscale "echo '{\"Self\":{\"HostName\":\"self-$$-x\"},\"MagicDNSSuffix\":\"$suffix\",\"Peer\":{\"k\":{\"HostName\":\"$peer\"}}}'"
stubbed tailscale >/dev/null; expect "stubbed tailnet, clean notes: passes" 0 $?
echo "via x.$suffix" >"$scratch/a.md"; caught tailscale "the tailnet's suffix caught"
echo "from $(tr p P <<<"$peer")" >"$scratch/a.md"; caught tailscale "another machine on the tailnet caught, whatever its case"
stub adb "printf 'List of devices attached\\n$serial\\tdevice\\n\\n'"
echo "phone $serial" >"$scratch/a.md"; caught adb "an attached phone's serial caught"
rm "$scratch/a.md"; for t in tailscale jq system_profiler; do
  stub "$t" 'exit 1'; out="$(stubbed "$t")"; rc=$?; grep -F "they weren't checked" <<<"$out" >/dev/null; expect "a failing $t fails the check and says why" 1 $rc $?
done
}

cases_b() {
# 4f. WP4b Phase 1: the Pixel 8a record can't drift from the saved raw lines or lose a verdict.
fresh; sed -i '' '/^### Pixel 8a catch-up/,/^### /s/security=STRONGBOX insideSecureHw/security=TRUSTED_ENVIRONMENT insideSecureHw/' "$scratch/workflow-system/product/probes.md"
run --complete wp4b-p1 >/dev/null; expect "edited wp4b-p1 keystore value (≠ raw log) caught" 1 $?
fresh; sed -i '' 's/result=ok enUS=installed installed=1 pending=0 supported=36 online=0/result=ok enUS=installed installed=1 pending=0 supported=99 online=0/' "$scratch/workflow-system/product/probes.md"
run --complete wp4b-p1 >/dev/null; expect "edited wp4b-p1 speech-support value (≠ raw log) caught" 1 $?
fresh; sed -i '' 's/\*\*No prompt\*\*/a prompt/' "$scratch/workflow-system/product/probes.md"
run --complete wp4b-p1 >/dev/null; expect "dropped wp4b-p1 no-prompt verdict caught" 1 $?
# 4g. WP4b Phase 2: the Pixel 8a column can't fall back to "deferred", and the counters must match the raw log.
fresh; sed -i '' 's/^| Key invalidated by new enrollment | n\/a (no key) | \*\*supported\*\*/| Key invalidated by new enrollment | n\/a (no key) | deferred to M3/' "$scratch/workflow-system/product/probes.md"
run --complete wp4b-p2 >/dev/null; expect "wp4b-p2 Pixel cell back to 'deferred to M3' caught" 1 $?
fresh; sed -i '' 's/\(Crypto.\) 5 → 6/\1 5 → 7/g' "$scratch/workflow-system/product/probes.md"
run --complete wp4b-p2 >/dev/null; expect "edited wp4b-p2 face counter (≠ raw log END) caught" 1 $?
fresh; sed -i '' '/^| Key invalidated by new enrollment |/d' "$scratch/workflow-system/product/probes.md"
run --complete wp4b-p2 >/dev/null; expect "dropped wp4b-p2 invalidation row caught" 1 $?
fresh; sed -i '' '/^# END fingerprints=/d' "$scratch/probes/wp4b/results-2026-12-09.log"
out="$(run --complete wp4b-p2)"; rc=$?; grep -F 'lacks the sitting' <<<"$out" >/dev/null; expect "wp4b-p2 raw log without its END line caught" 1 $rc $?
fresh; sed -i '' 's/^# END \(.*\) faceAcceptCrypto=6/# END \1 faceAcceptCrypto=60/' "$scratch/probes/wp4b/results-2026-12-09.log"
run --complete wp4b-p2 >/dev/null; expect "wp4b-p2 changed END face counter caught" 1 $?
fresh; sed -i '' 's/\(Crypto.\) 5 → 6/\1 5 → 60/g' "$scratch/workflow-system/product/probes.md"
run --complete wp4b-p2 >/dev/null; expect "wp4b-p2 a longer number starting with the right digit caught" 1 $?
fresh; rm "$scratch/probes/wp4b/results-2026-12-09.log"
out="$(run --complete wp4b-p2)"; rc=$?; grep -F 'missing probes/wp4b/results-2026-12-09.log' <<<"$out" >/dev/null; expect "wp4b-p2 missing raw log is named as missing" 1 $rc $?
# 4g2. The release-cert pin must exist and be a full SHA-256 (an empty pin used to match anything).
fresh; : >"$scratch/scripts/release-cert.sha256"
run --complete wp3-p3 >/dev/null; expect "wp3-p3 empty release-cert pin caught" 1 $?
# 4h. WP5 Phase 1: the Milestone 1 verdict table keeps its rows, vocabulary, links and overall line.
fresh; run --complete wp5-p1 >/dev/null; expect "wp5-p1 on the real notes passes" 0 $?
fresh; sed -i '' '/^| 7 | ESP32-S3/d' "$scratch/workflow-system/product/probes.md"
run --complete wp5-p1 >/dev/null; expect "dropped wp5-p1 premise row caught" 1 $?
fresh; sed -i '' 's/^\(| 9 | Text typed over HID survives intact | \)\*\*workaround\*\*/\1**mostly fine**/' "$scratch/workflow-system/product/probes.md"
run --complete wp5-p1 >/dev/null; expect "wp5-p1 verdict outside the vocabulary caught" 1 $?
fresh; sed -i '' 's/(#text-fidelity)/(#text-fidelty)/' "$scratch/workflow-system/product/probes.md"
run --complete wp5-p1 >/dev/null; expect "wp5-p1 broken evidence link caught" 1 $?
fresh; sed -i '' '/^\*\*Milestone 1 verdict: go\.\*\*/d' "$scratch/workflow-system/product/probes.md"
run --complete wp5-p1 >/dev/null; expect "dropped wp5-p1 overall verdict caught" 1 $?
}

cases_c() {
# 4i. WP5 Phase 2: D1 + minSdk stay decided and consistent across arch, roadmap and CLAUDE.md.
fresh; run --complete wp5-p2 >/dev/null; expect "wp5-p2 on the real docs passes" 0 $?
# Insert right under the heading, so the case holds whatever section follows Open decisions.
fresh; sed -i '' '/^## Open decisions/a\
- **D1 — FileVault unlock path** (open)
' "$scratch/workflow-system/product/arch.md"
run --complete wp5-p2 >/dev/null; expect "wp5-p2 D1 back under Open decisions caught" 1 $?
fresh; sed -i '' 's/^\(- \*\*Build:\*\*.*\)\*\*minSdk 31\*\*/\1**minSdk 28**/' "$scratch/workflow-system/product/arch.md"
run --complete wp5-p2 >/dev/null; expect "wp5-p2 arch minSdk drift caught" 1 $?
fresh
# Append rather than rewrite a sentence: arch.md's prose changes as milestones close (the M5
# arch reworded "is forbidden through M4"), and a sed that no longer matches plants nothing, so
# the case would fail for the wrong reason. The check greps the whole file, so no anchor is
# needed; the planted line is also checked, and a fixture that planted nothing fails as such.
# shellcheck disable=SC2016 # the backticks are literal markdown, not command substitution
printf '%s\n' '**`INTERNET` is forbidden unless D1 = SSH.**' >>"$scratch/workflow-system/product/arch.md"
grep -qF 'forbidden unless D1 = SSH' "$scratch/workflow-system/product/arch.md"; planted=$?
run --complete wp5-p2 >/dev/null; expect "wp5-p2 INTERNET conditional on D1 again caught" 1 $? "$planted"
fresh; sed -i '' 's/\*\*Path (D1): Bluetooth HID\.\*\*//' "$scratch/workflow-system/product/roadmap.md"
run --complete wp5-p2 >/dev/null; expect "wp5-p2 roadmap M3 path dropped caught" 1 $?
# 4j. WP5 Phase 3: the harness stays archived; the reused guards stay in scripts/.
fresh; run --complete wp5-p3 >/dev/null; expect "wp5-p3 on the real tree passes" 0 $?
fresh; mkdir -p "$scratch/probes/harness"; : >"$scratch/probes/harness/settings.gradle.kts"
run --complete wp5-p3 >/dev/null; expect "wp5-p3 harness back in the tree caught" 1 $?
fresh; rm "$scratch/scripts/check-release-signing.sh"
run --complete wp5-p3 >/dev/null; expect "wp5-p3 missing scripts/ guard caught" 1 $?
fresh; sed -i '' '/^- \*\*Tag:\*\* .m1-probe-harness./d' "$scratch/workflow-system/product/probes.md"
run --complete wp5-p3 >/dev/null; expect "wp5-p3 dropped tag line caught" 1 $?

}

cases_d() {
# M2 WP2 (m2wp2-p2): the bridge probe's section, verdict, rows, and table <-> raw-log cross-check.
fresh; run --complete m2wp2-p2 >/dev/null; expect "m2wp2-p2 on the real tree passes" 0 $?
fresh; sed -i '' 's/^\*\*Verdict:\*\* design A works\./**Verdict:** maybe./' "$scratch/workflow-system/product/probes.md"
run --complete m2wp2-p2 >/dev/null; expect "m2wp2-p2 verdict outside the vocabulary caught" 1 $?
fresh; sed -i '' '/^| glide (/d' "$scratch/workflow-system/product/probes.md"
run --complete m2wp2-p2 >/dev/null; expect "m2wp2-p2 missing keystroke row caught" 1 $?
fresh; sed -i '' 's/`commitText("A", 1)`/`commitText("Z", 1)`/' "$scratch/workflow-system/product/probes.md"
run --complete m2wp2-p2 >/dev/null; expect "m2wp2-p2 table call absent from the raw log caught" 1 $?
fresh; rm "$scratch/probes/m2wp2/calls-2026-12-09.log"
run --complete m2wp2-p2 >/dev/null; expect "m2wp2-p2 missing raw log caught" 1 $?
fresh; sed -i '' '/^\*\*Operator (2026-12-09, WP2 verify-human)/d' "$scratch/workflow-system/product/probes.md"
run --complete m2wp2-p2 >/dev/null; expect "m2wp2-p2 missing operator decision line caught" 1 $?
# The driver pins are scripts/check-adb-input-safety.sh's (its own self-test has the full set); these
# cases check that m2wp2-p2 still enforces them on the driver.
# (Since M2 WP4 the driver is a stub at commit 3b78b2f's path; the cases plant input lines into it.)
fresh; printf '%s\n' 'tap() { sh input tap 1 2; }' >>"$scratch/probes/m2wp2/drive-gboard.sh"
grep -q '^tap() { sh input tap 1 2; }$' "$scratch/probes/m2wp2/drive-gboard.sh"; planted=$?
run --complete m2wp2-p2 >/dev/null; expect "m2wp2-p2 unguarded tap in the driver caught" 1 $? $planted
fresh; printf '%s\n' 'adb shell input tap 1 2 </dev/null' >>"$scratch/probes/m2wp2/drive-gboard.sh"
run --complete m2wp2-p2 >/dev/null; expect "m2wp2-p2 unguarded 'adb shell input tap' in the driver caught" 1 $?
fresh; printf '%s\n' 'sh input text "x"' >>"$scratch/probes/m2wp2/drive-gboard.sh"
run --complete m2wp2-p2 >/dev/null; expect "m2wp2-p2 text injection in the driver caught" 1 $?
fresh; printf '%s\n' 'guard "$pkg"; sh input tap 1 2' 'sh am start -a android.settings.SETTINGS' >>"$scratch/probes/m2wp2/drive-gboard.sh"
run --complete m2wp2-p2 >/dev/null; expect "m2wp2-p2 another app launched by the driver caught" 1 $?
fresh; rm "$scratch/scripts/check-adb-input-safety.sh"
run --complete m2wp2-p2 >/dev/null; expect "m2wp2-p2 missing input-safety check caught" 1 $?
}

cases_e() {
# 5. Unknown phase id is a usage error.
fresh; run --complete nope >/dev/null 2>&1; expect "unknown phase id → usage error" 2 $?
run --complete >/dev/null 2>&1; expect "--complete without a phase id → usage error" 2 $?
# M4 WP2's scorer and prose figures.
fresh; sed -i '' 's/on-device \*\*192\*\*/on-device **195**/' "$scratch/workflow-system/product/probes.md"
out="$(run)"; rc=$?; grep -F "'Partials per prompt' differs" <<<"$out" >/dev/null; expect "an edited partials-per-prompt figure caught" 1 $rc $?
fresh; printf '%s\n' 'echo "| half | a |"; exit 1' >"$scratch/probes/m4wp2/score-all.sh"
for i in 1 2; do out="$(run)"; rc=$?; grep -F 'score-all.sh failed' <<<"$out" >/dev/null; expect "a failing scorer says so (run $i: half a table isn't cached)" 1 $rc $?; done
# bt-snapshot.sh: a bad baseline is a usage error; a device without an address says so and isn't "new".
stub system_profiler "echo '{\"SPBluetoothDataType\":[{\"device_connected\":[{\"a\":{\"device_minorType\":\"Mouse\"}}]}]}'"
echo '{}' >"$pool/base.json"; PATH="$pool/stub.system_profiler:$PATH" "$here/wp1/bt-snapshot.sh" "$pool/base.json" >/dev/null 2>&1; expect "bt-snapshot: a malformed baseline → exit 2" 2 $?
echo '{"SPBluetoothDataType":[{}]}' >"$pool/base.json"; out="$(PATH="$pool/stub.system_profiler:$PATH" "$here/wp1/bt-snapshot.sh" "$pool/base.json")"; rc=$?
grep -F '(no address)' <<<"$out" >/dev/null && grep -F '(none)' <<<"$out" >/dev/null; expect "bt-snapshot: a device without an address" 0 $rc $?

# 6–10. diff-corpus.sh (WP1.4) on synthetic typed files.
dc="$here/wp1/diff-corpus.sh"; corpus="$here/wp1/corpus.txt"
grep -q '^overall *PASS' <<<"$("$dc" "$corpus" "$corpus")"; expect "diff: identical → overall PASS" 0 $?
python3 -I - "$corpus" "$scratch/typed.txt" <<'PY'
import sys
l = open(sys.argv[1], encoding="utf-8").read().split("\n")
l[1] = "0" + l[1]                       # doubled key
l[3] = l[3].replace("'", "\u2019")     # smart quote
open(sys.argv[2], "w", encoding="utf-8").write("\n".join(l[:7]))  # line 8 missing
PY
out="$("$dc" "$corpus" "$scratch/typed.txt")"
grep -q '^digits *FAIL' <<<"$out"; expect "diff: doubled key caught" 0 $?
grep -q 'symbols-2\] line 4:  substitution?' <<<"$out"; expect "diff: smart quote tagged substitution" 0 $?
grep -q 'line 8: MISSING' <<<"$out"; expect "diff: missing line reported" 0 $?
python3 -I - "$corpus" "$scratch/typed2.txt" <<'PY'
import sys
l = open(sys.argv[1], encoding="utf-8").read().split("\n")
l[3] = l[3][0] + l[3].replace("'", "\u2019")    # a smart quote AND a doubled key
i = next(k for k, c in enumerate(l[4]) if k > 2 and c.islower() and l[4][k - 1].isalpha())
l[4] = l[4][:i] + l[4][i].upper() + l[4][i + 1:]  # a capital inside a word: not auto-capitalisation
open(sys.argv[2], "w", encoding="utf-8").write("\n".join(l))
PY
out="$("$dc" "$corpus" "$scratch/typed2.txt")"; grep -E 'line [45]:$' <<<"$out" | grep -c . >"$scratch/n"; [[ "$(cat "$scratch/n")" == 2 ]]
expect "diff: a lost key beside a smart quote, or a stray capital, isn't called a substitution" 0 $?
"$dc" "$corpus" >/dev/null 2>&1; expect "diff: usage error → exit 2" 2 $?

# 11–14. Merged-manifest permission guard (WP3.3; scripts/ since WP5.4) on synthetic aapt2 dumps.
cp="$here/../scripts/check-manifest-permissions.sh"
printf "package: x.probe\nuses-permission: name='x.probe.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'\nuses-permission: name='android.permission.RECORD_AUDIO'\n" >"$scratch/ok.dump"
"$cp" --from-dump "$scratch/ok.dump" >/dev/null; expect "perm: allowlisted only → ok" 0 $?
# M5 WP4: INTERNET is allowed (the Claudesk link); CAMERA is the one always refused, by name.
printf "package: x.probe\nuses-permission: name='x.probe.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'\nuses-permission: name='android.permission.INTERNET'\n" >"$scratch/net.dump"
"$cp" --from-dump "$scratch/net.dump" >/dev/null; expect "perm: INTERNET allowed (M5 WP4)" 0 $?
printf "package: x.probe\nuses-permission: name='android.permission.CAMERA'\n" >"$scratch/cam.dump"
out="$("$cp" --from-dump "$scratch/cam.dump")"; rc=$?
grep -F 'CAMERA is forbidden' >/dev/null <<<"$out"; expect "perm: CAMERA caught, by name" 1 $rc $?
printf "package: x.probe\nuses-permission: name='android.permission.ACCESS_FINE_LOCATION'\n" >"$scratch/loc.dump"
"$cp" --from-dump "$scratch/loc.dump" >/dev/null; expect "perm: off-allowlist caught" 1 $?
"$cp" --from-dump /nonexistent >/dev/null 2>&1; expect "perm: usage error → exit 2" 2 $?

# M4 WP2 (m4wp2-p2): the recognizer section, the three WP5 choices, and matrix rows <-> raw logs.
fresh; run --complete m4wp2-p2 >/dev/null; expect "m4wp2-p2 on the real tree passes" 0 $?
fresh; sed -i '' 's/^| ondevice-seg-nobias | 1.8 %/| ondevice-seg-nobias | 1.7 %/' "$scratch/workflow-system/product/probes.md"
run --complete m4wp2-p2 >/dev/null; expect "m4wp2-p2 matrix figure drifted from the raw logs caught" 1 $?
fresh; sed -i '' '/^\*\*Choice for WP5 — capture:\*\*/d' "$scratch/workflow-system/product/probes.md"
run --complete m4wp2-p2 >/dev/null; expect "m4wp2-p2 missing capture choice caught" 1 $?
fresh; rm "$scratch/probes/m4wp2/results/default-seg-nobias.log"
run --complete m4wp2-p2 >/dev/null; expect "m4wp2-p2 quoted row without its raw log caught" 1 $?

# M5 WP1 (m5wp1-p5): the link probe's section, its six go verdicts and the facts WP4/WP5/WP8 build on.
fresh; run --complete m5wp1-p5 >/dev/null; expect "m5wp1-p5 on the real tree passes" 0 $?
fresh; sed -i '' '/^6\. \*\*zh-CN: go\*\*/d' "$scratch/workflow-system/product/probes.md"
run --complete m5wp1-p5 >/dev/null; expect "m5wp1-p5 missing verdict caught" 1 $?
fresh; sed -i '' 's/\*\*`cmn-Hans-CN`\*\*/**`zh-CN`**/' "$scratch/workflow-system/product/probes.md"
run --complete m5wp1-p5 >/dev/null; expect "m5wp1-p5 Mandarin tag reverted to zh-CN caught" 1 $?
fresh; sed -i '' "s/\*\*The tailnet leg doesn't\*\*/The tailnet leg also does/" "$scratch/workflow-system/product/probes.md"
run --complete m5wp1-p5 >/dev/null; expect "m5wp1-p5 tailnet-permission verdict dropped caught" 1 $?
fresh; sed -i '' 's/Bonjour first; if it finds nothing/Discovery; if it finds nothing/' "$scratch/workflow-system/product/probes.md"
run --complete m5wp1-p5 >/dev/null; expect "m5wp1-p5 operator's Wi-Fi address order (Bonjour first) dropped caught" 1 $?

# 15–18. Release-signing guard (WP3.4) on synthetic apksigner output.
rs="$here/../scripts/check-release-signing.sh"
pin="$(tr -d '[:space:]' <"$here/../scripts/release-cert.sha256")"
printf 'Verifies\nV2 Signer: certificate DN: CN=x\nV2 Signer: certificate SHA-256 digest: %s\n' "$pin" >"$scratch/good.sig"
"$rs" --from-output "$scratch/good.sig" >/dev/null; expect "sig: pinned key → ok" 0 $?
printf 'Verifies\nV2 Signer: certificate SHA-256 digest: %064d\n' 0 >"$scratch/other.sig"
out="$("$rs" --from-output "$scratch/other.sig")"; rc=$?
grep -q 'different key' <<<"$out"; expect "sig: other key caught" 1 $rc $?
printf 'DOES NOT VERIFY\n' >"$scratch/bad.sig"
"$rs" --from-output "$scratch/bad.sig" >/dev/null; expect "sig: unverifiable APK caught" 1 $?
printf 'Verifies\nV2 Signer: certificate SHA-256 digest: %s\nV2 Signer: certificate SHA-256 digest: %064d\n' "$pin" 1 >"$scratch/two.sig"
"$rs" --from-output "$scratch/two.sig" >/dev/null; expect "sig: two signers caught" 1 $?
}

# The numbered cases run as six groups at once, each on its own scratch copy; their output is printed in order below.
group() { # <function>
  (
    scratch="$(mktemp -d "${TMPDIR:-/tmp}/check-probes-test.XXXXXX")"
    trap 'rm -rf "$scratch"' EXIT
    pass=0 failn=0 SECONDS=0
    "$1"
    echo "${SECONDS}s $1" >"$pool/$1.took"
    echo "$pass $failn" >"$pool/$1.count"
  ) >"$pool/$1.txt" 2>&1
}
group_pids=()
for g in cases_a cases_names cases_b cases_c cases_d cases_e; do group "$g" & group_pids+=("$!"); done
wait "${group_pids[@]}"
for g in cases_a cases_names cases_b cases_c cases_d cases_e; do
  cat "$pool/$g.txt"
  if [[ -s "$pool/$g.count" ]]; then
    read -r p f <"$pool/$g.count"; pass=$((pass + p)) failn=$((failn + f))
  else
    expect "$g ran to its end" 0 "no count"
  fi
done

wait "$pool_pid"
echo "pool and groups done at ${SECONDS}s; slowest: $(cat "$pool"/*.took | sort -rn | sed -n 1,8p | tr '\n' ',')"
i=0
while [[ $i -lt $count ]]; do report "$i"; i=$((i + 1)); done
# These three time real processes and sockets, so they start only once everything above is done (test-fake-claudesk.sh
# failed once under the old suite's load and passed alone, M5 WP4). They mostly wait, so they run side by side.
quiet_pids=() quiet_from=$count
alone() { # <script> <name>
  local n=$count
  queue "$1" "$2"
  { "$1" >"$pool/$n.out" 2>&1 </dev/null; echo $? >"$pool/$n.rc"; } &
  quiet_pids+=("$!")
}
alone "$here/m2wp6/test-soak.sh" "m2wp6: test-soak.sh passes (counts + every counted log line has a producer)"
alone "$here/m5wp1/test-drive-link.sh" "m5wp1: test-drive-link.sh passes (positive control before any denied cell, grant restored, locked phone refused, hygiene, scanner mode)"
alone "$here/m5wp3/test-fake-claudesk.sh" "m5wp3: test-fake-claudesk.sh passes (stand-in Claudesk: one-address bind, pinned P-256 mutual TLS 1.3, protocol v1 as adopted: limits, error codes, key target, order, timeline, faults, unpair, log hygiene)"

wait "${quiet_pids[@]}"
i=$quiet_from
while [[ $i -lt $count ]]; do report "$i"; i=$((i + 1)); done

echo "$pass passed, $failn failed in ${SECONDS}s"
[[ $failn -eq 0 ]]
